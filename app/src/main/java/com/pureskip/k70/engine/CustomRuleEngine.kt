package com.pureskip.k70.engine

import android.content.Context
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.pureskip.k70.util.PrivacyPrefs
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * 兼容李跳跳自定义规则格式（仅保留广告跳过/关闭类规则）：
 * 按 packageName.hashCode().toString() 建立索引，本地离线匹配。
 */
object CustomRuleEngine {

    private const val MAX_COLLECTED_NODES = 600
    private val ruleMap = ConcurrentHashMap<String, MutableList<PopupAdRule>>()

    @Volatile
    private var initialized = false

    fun init(context: Context, forceReload: Boolean = false) {
        if (initialized && !forceReload) return
        ruleMap.clear()

        try {
            val builtInJson = context.assets.open("ad_rules.json").bufferedReader().use { it.readText() }
            parseRuleArray(builtInJson)
        } catch (_: Exception) {
        }

        val userJson = PrivacyPrefs.getUserRulesJson(context)
        if (userJson.isNotBlank()) {
            try {
                parseRuleArray(userJson)
            } catch (_: Exception) {
            }
        }
        initialized = true
    }

    fun parseRuleArray(rawJson: String): Int {
        val arr = JSONArray(rawJson.trim())
        var count = 0
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val keys = item.keys()
            while (keys.hasNext()) {
                val pkgHash = keys.next()
                val innerStr = item.optString(pkgHash, "")
                if (innerStr.isBlank()) continue
                val innerObj = JSONObject(innerStr)
                val popupArr = innerObj.optJSONArray("popup_rules") ?: continue
                val list = ruleMap.getOrPut(pkgHash) { mutableListOf() }
                for (j in 0 until popupArr.length()) {
                    val r = popupArr.optJSONObject(j) ?: continue
                    val id = r.optString("id", "").trim()
                    val action = r.optString("action", "").trim()
                    if (id.isNotEmpty() && action.isNotEmpty()) {
                        list.add(PopupAdRule(id, action))
                        count++
                    }
                }
            }
        }
        return count
    }

    fun match(pkg: String, roots: List<AccessibilityNodeInfo>): RuleExecutionMatch? {
        val rules = ruleMap[pkg.hashCode().toString()] ?: return null
        if (rules.isEmpty() || roots.isEmpty()) return null

        val nodes = collectVisibleNodes(roots)
        if (nodes.isEmpty()) return null

        for (rule in rules) {
            if (matchesTrigger(rule.id, nodes)) {
                if (rule.action == "GLOBAL_ACTION_BACK") {
                    return RuleExecutionMatch.GlobalBack
                }
                val target = findActionTarget(rule.action, nodes)
                if (target != null) {
                    return RuleExecutionMatch.TapNode(target)
                }
            }
        }
        return null
    }

    private fun collectVisibleNodes(roots: List<AccessibilityNodeInfo>): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>(128)
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        for (root in roots) queue.add(root)

        while (queue.isNotEmpty() && result.size < MAX_COLLECTED_NODES) {
            val node = queue.removeFirst()
            val className = node.className?.toString().orEmpty()
            if (node.isPassword || className.contains("EditText", ignoreCase = true)) {
                continue
            }
            if (node.isVisibleToUser) {
                result.add(node)
            }
            val count = node.childCount
            for (i in 0 until count) {
                val child = node.getChild(i) ?: continue
                queue.add(child)
            }
        }
        return result
    }

    private fun matchesTrigger(idExpr: String, nodes: List<AccessibilityNodeInfo>): Boolean {
        if (idExpr.contains("&")) {
            val parts = idExpr.split("&").filter { it.isNotBlank() }
            return parts.all { part -> nodes.any { nodeMatchesPattern(it, part) } }
        }
        return nodes.any { nodeMatchesPattern(it, idExpr) }
    }

    private fun findActionTarget(actionExpr: String, nodes: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        val rect = Rect()
        for (node in nodes) {
            if (nodeMatchesPattern(node, actionExpr)) {
                node.getBoundsInScreen(rect)
                if (!rect.isEmpty) return node
            }
        }
        return null
    }

    private fun nodeMatchesPattern(node: AccessibilityNodeInfo, rawExpr: String): Boolean {
        val exact = rawExpr.startsWith("=")
        val target = if (exact) rawExpr.substring(1) else rawExpr
        if (target.isEmpty()) return false

        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val viewIdTail = node.viewIdResourceName?.substringAfterLast('/')?.trim().orEmpty()

        return if (exact) {
            text == target || desc == target || viewIdTail == target
        } else {
            text.contains(target) || desc.contains(target) || viewIdTail == target || viewIdTail.contains(target)
        }
    }
}
