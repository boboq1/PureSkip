package com.pureskip.k70.engine

object SkipRuleEngine {

    val SYSTEM_IGNORED_PACKAGES: Set<String> = setOf(
        "com.pureskip.k70",
        "com.miui.home",
        "com.android.systemui",
        "com.android.settings",
        "com.miui.securitycenter",
        "com.lbe.security.miui",
        "com.miui.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.xiaomi.xmsf",
        "com.xiaomi.aiasst.service",
        "com.miui.aod",
        "com.miui.tsmclient",
        "com.android.camera",
        "com.miui.securityinputmethod",
        "com.android.launcher",
        "com.android.incallui",
        "com.android.dialer"
    )

    private val NEGATIVE_KEYWORDS: List<String> = listOf(
        "跳过此步", "跳过引导", "跳过更新", "跳过登录", "跳过绑定", "暂不", "以后再说", "skip this"
    )

    private const val MAX_TEXT_LENGTH = 14

    fun isSkipText(rawText: CharSequence?): SkipMatchResult {
        if (rawText.isNullOrBlank()) return SkipMatchResult(false)
        val normalized = rawText.toString().trim()
            .replace("\n", "")
            .replace("\r", "")
        if (normalized.isEmpty() || normalized.length > MAX_TEXT_LENGTH) {
            return SkipMatchResult(false)
        }
        val lower = normalized.lowercase()
        for (neg in NEGATIVE_KEYWORDS) {
            if (lower.contains(neg)) return SkipMatchResult(false)
        }
        if (normalized.contains("跳过") || normalized == "关闭广告" || lower == "skip" || lower.contains("skip ad")) {
            return SkipMatchResult(true, "keyword")
        }
        return SkipMatchResult(false)
    }

    fun isSkipViewId(viewId: String?): Boolean {
        if (viewId.isNullOrBlank()) return false
        val idName = viewId.substringAfterLast('/').lowercase()
        if (idName.contains("login") || idName.contains("guide") || idName.contains("update")) {
            return false
        }
        return idName == "skip" ||
            idName.endsWith("_skip") ||
            idName.startsWith("skip_") ||
            idName.contains("splash_skip") ||
            idName.contains("ad_skip") ||
            idName.contains("skip_btn") ||
            idName.contains("skip_view")
    }

    fun isValidButtonBounds(
        width: Int,
        height: Int,
        screenWidth: Int,
        screenHeight: Int
    ): Boolean {
        if (width <= 0 || height <= 0 || screenWidth <= 0 || screenHeight <= 0) return false
        val maxBtnWidth = (screenWidth * 0.45f).toInt()
        val maxBtnHeight = (screenHeight * 0.18f).toInt()
        return width <= maxBtnWidth && height <= maxBtnHeight
    }
}
