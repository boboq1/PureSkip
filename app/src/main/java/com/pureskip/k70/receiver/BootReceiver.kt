package com.pureskip.k70.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pureskip.k70.service.KeepAliveForegroundService
import com.pureskip.k70.util.PrivacyPrefs

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == "miui.intent.action.BOOT_COMPLETED"
        ) {
            if (PrivacyPrefs.isKeepAliveEnabled(context)) {
                KeepAliveForegroundService.start(context)
            }
        }
    }
}
