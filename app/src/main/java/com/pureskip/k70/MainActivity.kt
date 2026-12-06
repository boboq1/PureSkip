package com.pureskip.k70

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.pureskip.k70.databinding.ActivityMainBinding
import com.pureskip.k70.engine.CustomRuleEngine
import com.pureskip.k70.engine.UserRuleStore
import com.pureskip.k70.service.AdSkipAccessibilityService
import com.pureskip.k70.service.KeepAliveForegroundService
import com.pureskip.k70.service.RuleCaptureOverlayService
import com.pureskip.k70.ui.ScreenshotRuleActivity
import com.pureskip.k70.util.HyperOsHelper
import com.pureskip.k70.util.PrivacyPrefs

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            KeepAliveForegroundService.start(this)
        } else {
            Toast.makeText(this, "未授予通知权限，保活通知可能不显示", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val osVer = HyperOsHelper.getHyperOsVersion()
        binding.tvDeviceInfo.text = "${Build.MODEL} · $osVer · 离线本地版"
        setupActions()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun setupActions() {
        binding.btnAccessibility.setOnClickListener {
            HyperOsHelper.openAccessibilitySettings(this)
        }

        binding.btnStartCaptureOverlay.setOnClickListener {
            if (!isAccessibilityServiceEnabled()) {
                Toast.makeText(this, "请先开启无障碍服务", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "请先授予“显示在其他应用上层”权限", Toast.LENGTH_LONG).show()
                HyperOsHelper.openOverlaySettings(this)
                return@setOnClickListener
            }
            RuleCaptureOverlayService.start(this)
            Toast.makeText(this, "悬浮采集球已开启，请切换到目标广告页点击“采集广告按钮”", Toast.LENGTH_LONG).show()
        }

        binding.btnScreenshotRule.setOnClickListener {
            startActivity(Intent(this, ScreenshotRuleActivity::class.java))
        }

        binding.btnManageUserRules.setOnClickListener {
            showManageUserRulesDialog()
        }

        binding.btnRestrictedSettings.setOnClickListener {
            HyperOsHelper.openAppDetailsSettings(this)
            Toast.makeText(this, "请在右上角菜单点击“允许受限设置”", Toast.LENGTH_LONG).show()
        }

        binding.btnKeepAliveService.setOnClickListener {
            PrivacyPrefs.setKeepAliveEnabled(this, true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                KeepAliveForegroundService.start(this)
                Toast.makeText(this, "已开启前台常驻保活", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnBatteryOptimization.setOnClickListener {
            HyperOsHelper.openBatteryOptimizationSettings(this)
        }

        binding.btnAutoStart.setOnClickListener {
            HyperOsHelper.openAutoStartSettings(this)
        }

        binding.switchEnabled.setOnCheckedChangeListener { _, isChecked ->
            PrivacyPrefs.setSkipEnabled(this, isChecked)
        }

        binding.switchCountEnabled.setOnCheckedChangeListener { _, isChecked ->
            PrivacyPrefs.setCountEnabled(this, isChecked)
        }

        binding.btnImportRules.setOnClickListener {
            showImportRulesDialog()
        }

        binding.btnResetCount.setOnClickListener {
            PrivacyPrefs.resetSkipCount(this)
            refreshUi()
        }

        binding.btnWhitelist.setOnClickListener {
            showWhitelistDialog()
        }
    }

    private fun refreshUi() {
        val active = isAccessibilityServiceEnabled()
        if (active) {
            binding.tvServiceStatus.text = "无障碍服务已开启 · 运行中"
            binding.tvServiceStatus.setBackgroundColor(
                ContextCompat.getColor(this, R.color.status_active_bg)
            )
            binding.tvServiceStatus.setTextColor(
                ContextCompat.getColor(this, R.color.status_active_fg)
            )
            binding.btnAccessibility.text = "无障碍服务设置"
        } else {
            binding.tvServiceStatus.text = "无障碍服务未开启"
            binding.tvServiceStatus.setBackgroundColor(
                ContextCompat.getColor(this, R.color.status_inactive_bg)
            )
            binding.tvServiceStatus.setTextColor(
                ContextCompat.getColor(this, R.color.status_inactive_fg)
            )
            binding.btnAccessibility.text = "前往开启无障碍服务"
        }

        val userRules = UserRuleStore.getAll(this)
        binding.tvUserRuleCount.text = "当前本机专属规则：${userRules.size} 条（全程本地采集，不存图、不上传）"
        binding.tvSkipCount.text = "本地已跳过广告：${PrivacyPrefs.getSkipCount(this)} 次"
        binding.switchEnabled.isChecked = PrivacyPrefs.isSkipEnabled(this)
        binding.switchCountEnabled.isChecked = PrivacyPrefs.isCountEnabled(this)
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
        val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_GENERIC)
        val targetId = "$packageName/${AdSkipAccessibilityService::class.java.name}"
        val shortTargetId = "$packageName/.service.AdSkipAccessibilityService"
        return enabledServices.any {
            it.id == targetId || it.id == shortTargetId || it.id.endsWith(AdSkipAccessibilityService::class.java.simpleName)
        }
    }

    private fun showManageUserRulesDialog() {
        val list = UserRuleStore.getAll(this)
        if (list.isEmpty()) {
            Toast.makeText(this, "暂无本机专属规则", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = list.map { it.describe() }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("点击可删除对应规则")
            .setItems(labels) { _, which ->
                val target = list[which]
                UserRuleStore.deleteRule(this, target.id)
                refreshUi()
                Toast.makeText(this, "已删除规则", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showImportRulesDialog() {
        val editText = EditText(this).apply {
            setText(PrivacyPrefs.getUserRulesJson(this@MainActivity))
            hint = "粘贴李跳跳自定义规则 JSON 数组，如 [{\"12345\":\"...\"}]"
            maxLines = 8
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(this)
            .setTitle("导入额外李跳跳规则")
            .setMessage("已内置 77 组广告关闭规则；你也可以在此追加粘贴自定义规则 JSON（仅存本地）：")
            .setView(editText)
            .setPositiveButton("保存并生效") { _, _ ->
                val raw = editText.text.toString().trim()
                if (raw.isEmpty()) {
                    PrivacyPrefs.setUserRulesJson(this, "")
                    CustomRuleEngine.init(this, forceReload = true)
                    Toast.makeText(this, "已清空额外规则，保留内置规则", Toast.LENGTH_SHORT).show()
                } else {
                    try {
                        PrivacyPrefs.setUserRulesJson(this, raw)
                        CustomRuleEngine.init(this, forceReload = true)
                        Toast.makeText(this, "规则导入成功", Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {
                        Toast.makeText(this, "JSON 格式不正确，未保存", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showWhitelistDialog() {
        val current = PrivacyPrefs.getUserWhitelist(this).sorted().joinToString("\n")
        val editText = EditText(this).apply {
            setText(current)
            hint = "每行输入一个应用包名，例如：\ncom.tencent.mm"
            setPadding(48, 32, 48, 32)
        }
        AlertDialog.Builder(this)
            .setTitle("应用白名单（不拦截）")
            .setMessage("输入需要跳过的软件包名，每行一个：")
            .setView(editText)
            .setPositiveButton("保存") { _, _ ->
                val list = editText.text.toString()
                    .lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .toSet()
                PrivacyPrefs.setUserWhitelist(this, list)
                Toast.makeText(this, "白名单已更新（仅存本地）", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }
}
