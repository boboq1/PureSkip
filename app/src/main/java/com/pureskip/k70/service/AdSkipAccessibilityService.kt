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
import com.pureskip.k70.engine.CapturedNodeInfo
import com.pureskip.k70.engine.CustomRuleEngine
import com.pureskip.k70.engine.RuleExecutionMatch
import com.pureskip.k70.engine.SkipRuleEngine
import com.pureskip.k70.engine.UserRuleStore
import com.pureskip.k70.util.PrivacyPrefs

class AdSkipAccessibilityService : AccessibilityService() {

    companion object {
        private const val CLICK_COOLDOWN_MS = 600L
        private const val SCAN_THROTTLE_MS = 50L
        private const val MAX_NODES_PER_SCAN = 800
        private const val COORD_RULE_WINDOW_MS = 4500L
        private const val COORD_RULE_MIN_DELAY_MS = 600L

        @Volatile
        var instance: AdSkipAccessibilityService? = null
            private set

        @Volatile
        var lastNonSystemPackage: String = ""
            private set
    }

    private var lastClickTimeMs: Long = 0L
    private var lastScanTimeMs: Long = 0L
    private var activePackage: String = ""
    private var packageEnterTimeMs: Long = 0L
    private var coordTappedForLaunch: Boolean = false

    private var screenWidth: Int = 1440
    private var screenHeight: Int = 3200

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        updateScreenMetrics()
        CustomRuleEngine.init(this)
        UserRuleStore.load(this)
        if (PrivacyPrefs.isKeepAliveEnabled(this)) {
            KeepAliveForegroundService.start(this)
        }
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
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
                coordTappedForLaunch = false
            }
            return
        }

        lastNonSystemPackage = pkg
        if (pkg in PrivacyPrefs.getUserWhitelist(this)) return

        if (pkg != activePackage) {
            activePackage = pkg
            packageEnterTimeMs = now
            coordTappedForLaunch = false
        }

        if (now - lastClickTimeMs < CLICK_COOLDOWN_MS) return
        if (now - lastScanTimeMs < SCAN_THROTTLE_MS) return
        lastScanTimeMs = now

        val roots = collectWindowRoots()
        if (roots.isEmpty()) return

        UserRuleStore.load(this)
        CustomRuleEngine.init(this)

        // 1. 用户通过悬浮采集球录制的本机专属控件规则（最高优先级）
        UserRuleStore.findMatchingNode(pkg, roots)?.let { userNode ->
            if (tapCenterOrActionClick(userNode)) {
                lastClickTimeMs = SystemClock.elapsedRealtime()
                PrivacyPrefs.incrementSkipCount(this)
            }
            return
        }

        // 2. 内置/导入的李跳跳广告规则（按包名哈希匹配）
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

        // 3. 通用“跳过”按钮快速识别（四角区域防误触）
        val skipNode = findSkipInRoots(roots)
        if (skipNode != null) {
            if (tapCenterOrActionClick(skipNode)) {
                lastClickTimeMs = SystemClock.elapsedRealtime()
                PrivacyPrefs.incrementSkipCount(this)
            }
            return
        }

        // 4. 用户通过“截屏选点”设置的纯坐标兜底规则（仅在冷/热启动进入的前 4.5 秒内触发一次）
        val coordRule = UserRuleStore.getCoordFallbackRule(pkg)
        if (coordRule != null && !coordTappedForLaunch) {
            val elapsed = now - packageEnterTimeMs
            if (elapsed in COORD_RULE_MIN_DELAY_MS..COORD_RULE_WINDOW_MS) {
                val tx = coordRule.rx * screenWidth
                val ty = coordRule.ry * screenHeight
                if (tapScreenCoord(tx, ty)) {
                    coordTappedForLaunch = true
                    lastClickTimeMs = SystemClock.elapsedRealtime()
                    PrivacyPrefs.incrementSkipCount(this)
                }
            }
        }
    }

    override fun onInterrupt() {
    }

    /**
     * 供悬浮采集球调用：仅在内存里临时抓取当前窗口可点击/可见小控件，不保存截图、不落盘。
     */
    fun captureVisibleNodes(): List<CapturedNodeInfo> {
        updateScreenMetrics()
        val roots = collectWindowRoots()
        if (roots.isEmpty()) return emptyList()

        val list = mutableListOf<CapturedNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        for (r in roots) queue.add(r)

        var visited = 0
        val rect = Rect()
        while (queue.isNotEmpty() && visited < MAX_NODES_PER_SCAN) {
            val node = queue.removeFirst()
            visited++
            val className = node.className?.toString().orEmpty()
            if (node.isPassword || className.contains("EditText", ignoreCase = true)) continue

            val pkg = node.packageName?.toString().orEmpty()
            if (pkg == packageName || pkg == "com.android.systemui") continue

            if (node.isVisibleToUser) {
                node.getBoundsInScreen(rect)
                val w = rect.width()
                val h = rect.height()
                if (!rect.isEmpty &&
                    w in 20..(screenWidth * 0.6f).toInt() &&
                    h in 20..(screenHeight * 0.25f).toInt()
                ) {
                    val viewIdTail = node.viewIdResourceName?.substringAfterLast('/')?.trim().orEmpty()
                    val text = node.text?.toString()?.trim().orEmpty()
                    val desc = node.contentDescription?.toString()?.trim().orEmpty()
                    if (node.isClickable || viewIdTail.isNotEmpty() || text.isNotEmpty() || desc.isNotEmpty()) {
                        list.add(
                            CapturedNodeInfo(
                                packageName = pkg,
                                viewIdTail = viewIdTail,
                                text = text.take(20),
                                contentDesc = desc.take(20),
                                bounds = Rect(rect),
                                screenWidth = screenWidth,
                                screenHeight = screenHeight
                            )
                        )
                    }
                }
            }

            val count = node.childCount
            for (i in 0 until count) {
                val c = node.getChild(i) ?: continue
                queue.add(c)
            }
        }
        return list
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

    private fun tapScreenCoord(x: Float, y: Float): Boolean {
        if (x <= 0f || x >= screenWidth || y <= 0f || y >= screenHeight) return false
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun tapCenterOrActionClick(node: AccessibilityNodeInfo): Boolean {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty && tapScreenCoord(rect.centerX().toFloat(), rect.centerY().toFloat())) {
            return true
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
