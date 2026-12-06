package com.pureskip.k70.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.pureskip.k70.MainActivity
import com.pureskip.k70.R
import com.pureskip.k70.util.PrivacyPrefs

/**
 * 轻量级前台保活服务：在 HyperOS 3.0 (Android 16) 上通过低干扰常驻通知提升进程存活率。
 * 不执行任何后台网络、定位或统计任务。
 */
class KeepAliveForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "pureskip_keep_alive"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context): Boolean {
            if (!PrivacyPrefs.isKeepAliveEnabled(context)) return false
            val intent = Intent(context, KeepAliveForegroundService::class.java)
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (_: Throwable) {
                // Android 15/16 在未授予忽略电池优化时从后台拉起前台服务可能抛出 ForegroundServiceStartNotAllowedException
                false
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, KeepAliveForegroundService::class.java))
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "后台常驻保活",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "保持纯净跳过在 HyperOS 3.0 后台运行，不收集任何数据"
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_skip)
            .setContentTitle("纯净跳过运行中")
            .setContentText("仅本地拦截开屏广告 · 无任何信息收集")
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }
}
