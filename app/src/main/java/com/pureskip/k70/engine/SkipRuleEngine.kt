package com.pureskip.k70.engine

/**
 * 纯本地开屏广告“跳过”按钮识别引擎（参考李跳跳核心思路）。
 * 仅做关键词与尺寸/位置防误触校验，不保存、不上传任何节点内容。
 */
object SkipRuleEngine {

    // 系统与 HyperOS 3.0 桌面/超级岛/系统组件默认忽略，防止误触系统界面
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

    // 高置信度“跳过”文本正则（严格限制长度，防止匹配正文段落）
    private val SKIP_PATTERNS: List<Regex> = listOf(
        Regex("^跳过$"),
        Regex("^跳过广告$"),
        Regex("^关闭广告$"),
        Regex("^点击跳过$"),
        Regex("^跳过\s*[\(（]?\s*\d{1,2}\s*[s秒]?\s*[\)）]?$"),
        Regex("^\d{1,2}\s*[s秒]?\s*跳过$"),
        Regex("^\d{1,2}\s*[s秒]\s*后?跳过$"),
        Regex("^(?i)skip(\s*ad)?$"),
        Regex("^(?i)skip\s*\d{1,2}s?$")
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

    /**
     * 适配 Redmi K70 (2K 1440x3200 及 FHD+ 缩放模式)：
     * 使用相对屏幕比例而非写死像素，确保按钮尺寸合理（不会点中全屏广告图）。
     */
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
