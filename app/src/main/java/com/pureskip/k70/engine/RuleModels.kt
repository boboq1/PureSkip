package com.pureskip.k70.engine

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

data class SkipMatchResult(
    val matched: Boolean,
    val reason: String = ""
)

data class PopupAdRule(
    val id: String,
    val action: String
)

sealed class RuleExecutionMatch {
    data class TapNode(val node: AccessibilityNodeInfo) : RuleExecutionMatch()
    data object GlobalBack : RuleExecutionMatch()
}

data class CapturedNodeInfo(
    val packageName: String,
    val viewIdTail: String,
    val text: String,
    val contentDesc: String,
    val bounds: Rect,
    val screenWidth: Int,
    val screenHeight: Int
)

data class UserAdRule(
    val id: String,
    val packageName: String,
    val viewIdTail: String = "",
    val text: String = "",
    val contentDesc: String = "",
    val rx: Float = -1f,
    val ry: Float = -1f
) {
    fun describe(): String {
        val target = when {
            viewIdTail.isNotBlank() -> "ID:$viewIdTail"
            text.isNotBlank() -> "文本:$text"
            contentDesc.isNotBlank() -> "描述:$contentDesc"
            else -> "坐标:(${(rx * 100).toInt()}%, ${(ry * 100).toInt()}%)"
        }
        return "$packageName [$target]"
    }
}
