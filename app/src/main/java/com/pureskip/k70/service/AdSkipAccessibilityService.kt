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
import com.pureskip.k70.engine.CustomRuleEngine
import com.pureskip.k70.engine.RuleExecutionMatch
import com.pureskip.k70.engine.SkipRuleEngine
import com.pureskip.k70.util.PrivacyPrefs

class AdSkipAccessibilityService : AccessibilityService() {

    companion object {
        private const val CLICK_COOLDOWN_MS = 600L
        private const val SCAN_THROTTLE_MS = 50L
        private const val MAX_NODES_PER_SCAN = 800
    }

    private var lastClickTimeMs: Long = 0L
    private var lastScanTimeMs: Long = 0L

    private var screenWidth: Int = 1440
    private var screenHeight: Int = 3200

    override fun onServiceConnected() {
        super.onServiceConnected()
        updateScreenMetrics()
        CustomRuleEngine.init(this)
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
        if (now - lastClickTimeMs < CLICK_COOLDOWN_MS) return
        if (now - lastScanTimeMs < SCAN_THROTTLE_MS) return

        lastScanTimeMs = now

        val roots = collectWindowRoots()
        if (roots.isEmpty()) return

        // 1. 优先匹配内置/导入的李跳跳广告规则（按包名哈希精准匹配）
        CustomRuleEngine.init(this)
        when (val ruleMatch = CustomRuleEngine.match(pkg, roots)) {
            is RuleExecutionMatch.GlobalBack -> {
                if (performGlobalAction(GLOBAL_ACTION_BACK)) {
                    lastClickTimeMs = SystemClock.elapsedRealtime()
                    PrivacyPrefs.incrementSkipCount(this)
                }
                return
            }
            is RuleExecutionMatch.TapNode -> {
                if (tapCenterOrActionClick(ruleMatch.node)) {
                    lastClickTimeMs = SystemClock.elapsedRealtime()
                    PrivacyPrefs.incrementSkipCount(this)
                }
                return
            }
            null -> Unit
        }

        // 2. 回退到通用“跳过”按钮快速识别（四角区域防误触）
        val skipNode = findSkipInRoots(roots) ?: return
        if (tapCenterOrActionClick(skipNode)) {
            lastClickTimeMs = SystemClock.elapsedRealtime()
            PrivacyPrefs.incrementSkipCount(this)
        }
    }

    override fun onInterrupt() {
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

    private fun collectWindowRoots(): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { roots.add(it) }
        val winList = windows
        if (winList != null) {
            for (i in winList.indices.reversed()) {
                val r = winList[i].root ?: continue
                if (r !in roots) roots.add(r)
            }
        }
        return roots
    }

    private fun findSkipInRoots(roots: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        for (root in roots) {
            quickFindSkipNode(root)?.let { return it }
        }
        for (root in roots) {
            bfsFindSkipNode(root)?.let { return it }
        }
        return null
    }

    private fun quickFindSkipNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val candidates = mutableListOf<AccessibilityNodeInfo>()
        root.findAccessibilityNodeInfosByText("跳过")?.let { candidates.addAll(it) }
        root.findAccessibilityNodeInfosByText("skip")?.let { candidates.addAll(it) }

        val rect = Rect()
        for (node in candidates) {
            val className = node.className?.toString().orEmpty()
            if (node.isPassword || className.contains("EditText", ignoreCase = true)) continue
            if (!node.isVisibleToUser) continue

            val matched = SkipRuleEngine.isSkipText(node.text).matched ||
                SkipRuleEngine.isSkipText(node.contentDescription).matched
            if (!matched) continue

            node.getBoundsInScreen(rect)
            if (isValidSplashButtonRect(rect)) return node
        }
        return null
    }

    private fun bfsFindSkipNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        val rect = Rect()

        while (queue.isNotEmpty() && visited < MAX_NODES_PER_SCAN) {
            val node = queue.removeFirst()
            visited++

            val className = node.className?.toString().orEmpty()
            if (node.isPassword || className.contains("EditText", ignoreCase = true)) {
                continue
            }

            if (node.isVisibleToUser) {
                val matched = SkipRuleEngine.isSkipText(node.text).matched ||
                    SkipRuleEngine.isSkipText(node.contentDescription).matched ||
                    SkipRuleEngine.isSkipViewId(node.viewIdResourceName)

                if (matched) {
                    node.getBoundsInScreen(rect)
                    if (isValidSplashButtonRect(rect)) {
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

    private fun isValidSplashButtonRect(rect: Rect): Boolean {
        if (rect.isEmpty) return false
        val cx = rect.centerX()
        val cy = rect.centerY()
        if (cx <= 0 || cx >= screenWidth || cy <= 0 || cy >= screenHeight) return false
        val inCornerBand = cy <= screenHeight * 0.25f || cy >= screenHeight * 0.75f
        if (!inCornerBand) return false
        return SkipRuleEngine.isValidButtonBounds(
            rect.width(),
            rect.height(),
            screenWidth,
            screenHeight
        )
    }

    private fun tapCenterOrActionClick(node: AccessibilityNodeInfo): Boolean {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty && rect.centerX() in 1 until screenWidth && rect.centerY() in 1 until screenHeight) {
            val path = Path().apply {
                moveTo(rect.centerX().toFloat(), rect.centerY().toFloat())
            }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
                .build()
            if (dispatchGesture(gesture, null, null)) {
                return true
            }
        }

        var current: AccessibilityNodeInfo? = node
        for (depth in 0..3) {
            if (current == null) break
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            current = current.parent
        }
        return false
    }
}
