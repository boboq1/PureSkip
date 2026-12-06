package com.pureskip.k70.util

import android.content.Context
import android.content.SharedPreferences

object PrivacyPrefs {
    private const val PREF_NAME = "pureskip_local_prefs"
    private const val KEY_ENABLED = "skip_enabled"
    private const val KEY_COUNT_ENABLED = "count_enabled"
    private const val KEY_SKIP_COUNT = "skip_count"
    private const val KEY_KEEP_ALIVE = "keep_alive_fgs"
    private const val KEY_WHITELIST = "whitelist_packages"
    private const val KEY_USER_RULES = "user_custom_rules_json"
    private const val KEY_USER_CAPTURED_RULES = "user_captured_ad_rules_json"

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }

    fun isSkipEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, true)

    fun setSkipEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun isCountEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_COUNT_ENABLED, true)

    fun setCountEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_COUNT_ENABLED, enabled).apply()
    }

    fun getSkipCount(context: Context): Long =
        prefs(context).getLong(KEY_SKIP_COUNT, 0L)

    fun incrementSkipCount(context: Context) {
        if (!isCountEnabled(context)) return
        val current = getSkipCount(context)
        prefs(context).edit().putLong(KEY_SKIP_COUNT, current + 1L).apply()
    }

    fun resetSkipCount(context: Context) {
        prefs(context).edit().putLong(KEY_SKIP_COUNT, 0L).apply()
    }

    fun isKeepAliveEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_KEEP_ALIVE, true)

    fun setKeepAliveEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEEP_ALIVE, enabled).apply()
    }

    fun getUserWhitelist(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_WHITELIST, emptySet()) ?: emptySet()

    fun setUserWhitelist(context: Context, packages: Set<String>) {
        prefs(context).edit().putStringSet(KEY_WHITELIST, packages).apply()
    }

    fun getUserRulesJson(context: Context): String =
        prefs(context).getString(KEY_USER_RULES, "") ?: ""

    fun setUserRulesJson(context: Context, json: String) {
        prefs(context).edit().putString(KEY_USER_RULES, json).apply()
    }

    fun getCapturedRulesJson(context: Context): String =
        prefs(context).getString(KEY_USER_CAPTURED_RULES, "[]") ?: "[]"

    fun setCapturedRulesJson(context: Context, json: String) {
        prefs(context).edit().putString(KEY_USER_CAPTURED_RULES, json).apply()
    }
}
