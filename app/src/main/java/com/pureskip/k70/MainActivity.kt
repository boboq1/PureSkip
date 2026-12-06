package com.pureskip.k70

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityManager
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.pureskip.k70.databinding.ActivityMainBinding
import com.pureskip.k70.service.AdSkipAccessibilityService
import com.pureskip.k70.service.KeepAliveForegroundService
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

        binding.tvSkipCount.text = "本地已跳过开屏广告：${PrivacyPrefs.getSkipCount(this)} 次"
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
