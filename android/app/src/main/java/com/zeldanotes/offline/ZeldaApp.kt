package com.zeldanotes.offline

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class ZeldaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        I18n.init(this)
        ensureChannel(this)
    }

    companion object {
        fun ensureChannel(context: android.content.Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            val ch = NotificationChannel(
                ZeldaServerService.CHANNEL_ID,
                I18n.s("Offline server status", "离线服务运行状态"),
                NotificationManager.IMPORTANCE_LOW
            )
            ch.description = I18n.s(
                "Shows startup progress and the running state of the local Zelda Notes server.",
                "显示 Zelda Notes 本地服务的启动进度和运行状态。"
            )
            ch.setShowBadge(false)
            ch.enableVibration(false)
            ch.setSound(null, null)
            nm.createNotificationChannel(ch)
        }
    }
}
