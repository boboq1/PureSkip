package com.pureskip.k70.engine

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
