package com.zeldanotes.offline

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
                "android.intent.action.QUICKBOOT_POWERON"
            )) return
        val prefs = Prefs(context)
        if (!prefs.startOnBoot) return
        try {
            ZeldaServerService.start(context)
        } catch (t: Throwable) {
            Log.w("ZeldaBoot", "Unable to auto-start service: ${t.message}")
        }
    }
}
