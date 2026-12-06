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

    private val SKIP_PATTERNS: List<Regex> = listOf(
        Regex("^跳过$"),
        Regex("^跳过广告$"),
        Regex("^关闭广告$"),
        Regex("^点击跳过$"),
        Regex("^跳过\\s*[\\(（]?\\s*\\d{1,2}\\s*[s秒]?\\s*[\\)）]?$"),
        Regex("^\\d{1,2}\\s*[s秒]?\\s*跳过$"),
        Regex("^\\d{1,2}\\s*[s秒]\\s*后?跳过$"),
        Regex("^(?i)skip(\\s*ad)?$"),
        Regex("^(?i)skip\\s*\\d{1,2}s?$")
    )

    private const val MAX_TEXT_LENGTH = 12

    fun isSkipText(rawText: CharSequence?): SkipMatchResult {
        if (rawText.isNullOrBlank()) return SkipMatchResult(false)
        val normalized = rawText.toString().trim()
            .replace("\n", "")
            .replace("\r", "")
        if (normalized.isEmpty() || normalized.length > MAX_TEXT_LENGTH) {
            return SkipMatchResult(false)
        }
        for (pattern in SKIP_PATTERNS) {
            if (pattern.matches(normalized)) {
                return SkipMatchResult(true, "regex")
            }
        }
        return SkipMatchResult(false)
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
