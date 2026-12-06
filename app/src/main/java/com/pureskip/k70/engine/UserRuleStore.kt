package com.pureskip.k70.engine

import android.content.Context
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.pureskip.k70.util.PrivacyPrefs
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 存储并匹配用户通过“悬浮采集球”或“截屏选点”生成的本机专属广告关闭规则。
 */
object UserRuleStore {

    private val rules = CopyOnWriteArrayList<UserAdRule>()

    @Volatile
    private var loaded = false

    fun load(context: Context, force: Boolean = false) {
        if (loaded && !force) return
        rules.clear()
        try {
            val arr = JSONArray(PrivacyPrefs.getCapturedRulesJson(context))
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                rules.add(
                    UserAdRule(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        packageName = obj.optString("pkg", ""),
                        viewIdTail = obj.optString("viewId", ""),
                        text = obj.optString("text", ""),
                        contentDesc = obj.optString("desc", ""),
                        rx = obj.optDouble("rx", -1.0).toFloat(),
                        ry = obj.optDouble("ry", -1.0).toFloat()
                    )
                )
            }
        } catch (_: Exception) {
        }
        loaded = true
    }

    fun getAll(context: Context): List<UserAdRule> {
        load(context)
        return rules.toList()
    }

    fun addRule(context: Context, rule: UserAdRule) {
        load(context)
        rules.add(rule)
        persist(context)
    }

    fun deleteRule(context: Context, id: String) {
        load(context)
        rules.removeAll { it.id == id }
        persist(context)
    }

    private fun persist(context: Context) {
        val arr = JSONArray()
        for (r in rules) {
            val obj = JSONObject()
                .put("id", r.id)
                .put("pkg", r.packageName)
                .put("viewId", r.viewIdTail)
                .put("text", r.text)
                .put("desc", r.contentDesc)
                .put("rx", r.rx.toDouble())
                .put("ry", r.ry.toDouble())
            arr.put(obj)
        }
        PrivacyPrefs.setCapturedRulesJson(context, arr.toString())
    }

    fun findMatchingNode(pkg: String, roots: List<AccessibilityNodeInfo>): AccessibilityNodeInfo? {
        val pkgRules = rules.filter { it.packageName == pkg && (it.viewIdTail.isNotBlank() || it.text.isNotBlank() || it.contentDesc.isNotBlank()) }
        if (pkgRules.isEmpty() || roots.isEmpty()) return null

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        for (r in roots) queue.add(r)
        var visited = 0
        val rect = Rect()

        while (queue.isNotEmpty() && visited < 600) {
            val node = queue.removeFirst()
            visited++
            val className = node.className?.toString().orEmpty()
            if (node.isPassword || className.contains("EditText", ignoreCase = true)) continue

            if (node.isVisibleToUser) {
                val viewIdTail = node.viewIdResourceName?.substringAfterLast('/')?.trim().orEmpty()
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()

                for (rule in pkgRules) {
                    val matched = (rule.viewIdTail.isNotBlank() && viewIdTail == rule.viewIdTail) ||
                        (rule.text.isNotBlank() && text == rule.text) ||
                        (rule.contentDesc.isNotBlank() && desc == rule.contentDesc)
                    if (matched) {
                        node.getBoundsInScreen(rect)
                        if (!rect.isEmpty) return node
                    }
                }
            }

            val count = node.childCount
            for (i in 0 until count) {
                val c = node.getChild(i) ?: continue
                queue.add(c)
            }
        }
        return null
    }

    fun getCoordFallbackRule(pkg: String): UserAdRule? {
        return rules.firstOrNull {
            it.packageName == pkg &&
                it.viewIdTail.isBlank() &&
                it.text.isBlank() &&
                it.contentDesc.isBlank() &&
                it.rx in 0f..1f &&
                it.ry in 0f..1f
        }
    }
}
