package com.pureskip.k70.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.pureskip.k70.engine.SkipRuleEngine
import com.pureskip.k70.util.PrivacyPrefs

/**
 * 核心无障碍服务：仅在进入非白名单应用后的开屏窗口期（前 6 秒）查找并点击“跳过”按钮。
 * 严格隐私保护：
 * 1. 跳过所有输入框（EditText）与密码框（isPassword）。
 * 2. 不读取、不缓存、不上传任何页面文本或包名历史。
 */
class AdSkipAccessibilityService : AccessibilityService() {

    companion object {
        // 仅在切换进入新应用后的前 6000ms 内检测开屏广告，大幅降低耗电与正文误触
        private const val SPLASH_WINDOW_TIMEOUT_MS = 6000L
        // 两次跳过点击之间的最小冷却时间
        private const val CLICK_COOLDOWN_MS = 1000L
        // 两次内容遍历之间的最小节流间隔（适配 120Hz 高刷屏，避免高负载）
        private const val SCAN_THROTTLE_MS = 150L
        // 单次 BFS 最大遍历节点数，防止复杂页面卡顿
        private const val MAX_NODES_PER_SCAN = 150
    }

    private var activePackage: String = ""
    private var packageEnterTimeMs: Long = 0L
    private var lastClickTimeMs: Long = 0L
    private var lastScanTimeMs: Long = 0L

    private var screenWidth: Int = 1440
    private var screenHeight: Int = 3200

    override fun onServiceConnected() {
        super.onServiceConnected()
        updateScreenMetrics()
        if (PrivacyPrefs.isKeepAliveEnabled(this)) {
            KeepAliveForegroundService.start(this)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!PrivacyPrefs.isSkipEnabled(this)) return

        val pkg = event.packageName?.toString() ?: return
        if (pkg in SkipRuleEngine.SYSTEM_IGNORED_PACKAGES) return
        if (pkg in PrivacyPrefs.getUserWhitelist(this)) return

        val now = SystemClock.elapsedRealtime()

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (pkg != activePackage) {
                activePackage = pkg
                packageEnterTimeMs = now
            }
        }

        // 超出开屏窗口期后立即停止扫描，零多余开销
        if (now - packageEnterTimeMs > SPLASH_WINDOW_TIMEOUT_MS) return
        if (now - lastClickTimeMs < CLICK_COOLDOWN_MS) return
        if (now - lastScanTimeMs < SCAN_THROTTLE_MS) return

        lastScanTimeMs = now

        val root = rootInActiveWindow ?: return
        val skipNode = findSkipNode(root) ?: return

        val clicked = performNodeClickOrTap(skipNode)
        if (clicked) {
            lastClickTimeMs = SystemClock.elapsedRealtime()
            PrivacyPrefs.incrementSkipCount(this)
        }
    }

    override fun onInterrupt() {
        // 无需处理
    }

    private fun updateScreenMetrics() {
        val wm = getSystemService(WINDOW_SERVICE) as? WindowManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            screenWidth = bounds.width()
            screenHeight = bounds.height()
        } else {
            @Suppress("DEPRECATION")
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            screenWidth = dm.widthPixels
            screenHeight = dm.heightPixels
        }
    }

    private fun findSkipNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        val rect = Rect()

        while (queue.isNotEmpty() && visited < MAX_NODES_PER_SCAN) {
            val node = queue.removeFirst()
            visited++

            // 隐私保护：绝对跳过密码框与文本输入框
            val className = node.className?.toString().orEmpty()
            if (node.isPassword || className.contains("EditText", ignoreCase = true)) {
                continue
            }

            if (node.isVisibleToUser) {
                val textMatch = SkipRuleEngine.isSkipText(node.text)
                val descMatch = if (!textMatch.matched) {
                    SkipRuleEngine.isSkipText(node.contentDescription)
                } else {
                    textMatch
                }

                if (descMatch.matched) {
                    node.getBoundsInScreen(rect)
                    if (SkipRuleEngine.isValidButtonBounds(
                            rect.width(),
                            rect.height(),
                            screenWidth,
                            screenHeight
                        )
                    ) {
                        return node
                    }
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                val child = node.getChild(i) ?: continue
                queue.add(child)
            }
        }
        return null
    }

    private fun performNodeClickOrTap(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        for (depth in 0..3) {
            if (current == null) break
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            current = current.parent
        }

        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.isEmpty) return false

        val path = Path().apply {
            moveTo(rect.centerX().toFloat(), rect.centerY().toFloat())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 50L))
            .build()
        return dispatchGesture(gesture, null, null)
    }
}
