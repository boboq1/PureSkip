package com.pureskip.k70.util

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * Redmi K70 / 小米 HyperOS 3.0 (Android 16) 后台保活与权限跳转辅助工具。
 */
object HyperOsHelper {

    fun isXiaomiDevice(): Boolean {
        val manufacturer = Build.MANUFACTURER.lowercase()
        val brand = Build.BRAND.lowercase()
        return manufacturer.contains("xiaomi") || brand.contains("redmi") || brand.contains("xiaomi")
    }

    @SuppressLint("PrivateApi")
    fun getHyperOsVersion(): String {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val getMethod = clazz.getMethod("get", String::class.java, String::class.java)
            val osName = getMethod.invoke(null, "ro.mi.os.version.name", "") as? String
            val inc = getMethod.invoke(null, "ro.build.version.incremental", "") as? String
            when {
                !inc.isNullOrBlank() && inc.startsWith("OS3") -> "HyperOS $inc"
                !osName.isNullOrBlank() -> "HyperOS $osName"
                else -> "Android ${Build.VERSION.RELEASE}"
            }
        } catch (_: Exception) {
            "Android ${Build.VERSION.RELEASE}"
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        if (isXiaomiDevice()) {
            try {
                val miuiIntent = Intent().apply {
                    component = ComponentName(
                        "com.miui.powerkeeper",
                        "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
                    )
                    putExtra("package_name", context.packageName)
                    putExtra("package_label", "纯净跳过")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(miuiIntent)
                return
            } catch (_: Exception) {
                // HyperOS 3 部分版本若包路径变更，回退到标准电池优化设置
            }
        }
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            openAppDetailsSettings(context)
        }
    }

    fun openAutoStartSettings(context: Context) {
        if (isXiaomiDevice()) {
            val candidates = listOf(
                ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                ),
                ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.MainAcitivty"
                )
            )
            for (cn in candidates) {
                try {
                    val intent = Intent().apply {
                        component = cn
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    return
                } catch (_: Exception) {
                    // 尝试下一个或回退
                }
            }
        }
        openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
