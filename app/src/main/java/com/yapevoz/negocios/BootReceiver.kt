package com.yapevoz.negocios

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (Prefs.getMode(context) == "cashier" && Prefs.isCashierAutoStart(context)) {
                try {
                    val svc = Intent(context, CashierVoiceService::class.java)
                    ContextCompat.startForegroundService(context, svc)
                } catch (_: Exception) {
                }
            }
        }
    }
}
