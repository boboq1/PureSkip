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

class AdSkipAccessibilityService : AccessibilityService() {

    companion object {
        private const val SPLASH_WINDOW_TIMEOUT_MS = 8000L
        private const val CLICK_COOLDOWN_MS = 1000L
        private const val SCAN_THROTTLE_MS = 100L
        private const val MAX_NODES_PER_SCAN = 500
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
        val now = SystemClock.elapsedRealtime()

        if (pkg in SkipRuleEngine.SYSTEM_IGNORED_PACKAGES) {
            if (pkg == "com.miui.home" || pkg == "com.android.launcher") {
                activePackage = ""
                packageEnterTimeMs = 0L
            }
            return
        }
        if (pkg in PrivacyPrefs.getUserWhitelist(this)) return

        if (pkg != activePackage) {
            activePackage = pkg
            packageEnterTimeMs = now
        }

        if (now - packageEnterTimeMs > SPLASH_WINDOW_TIMEOUT_MS) return
        if (now - lastClickTimeMs < CLICK_COOLDOWN_MS) return
        if (now - lastScanTimeMs < SCAN_THROTTLE_MS) return

        lastScanTimeMs = now

        var skipNode: AccessibilityNodeInfo? = rootInActiveWindow?.let { findSkipNode(it) }
        if (skipNode == null) {
            val winList = windows
            if (winList != null) {
                for (i in winList.indices.reversed()) {
                    val winRoot = winList[i].root ?: continue
                    skipNode = findSkipNode(winRoot)
                    if (skipNode != null) break
                }
            }
        }
        if (skipNode == null) return

        val clicked = performNodeClickOrTap(skipNode)
        if (clicked) {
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

    private fun findSkipNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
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
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
            .build()
        return dispatchGesture(gesture, null, null)
    }
}
