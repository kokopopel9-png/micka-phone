package com.mickplus.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import com.mickplus.core.McpEngine
import com.mickplus.core.RelayClient
import kotlin.concurrent.thread

/** Foreground service that keeps the phone reachable through Micka's own relay. */
class RelayService : Service() {
    companion object {
        fun start(ctx: Context) {
            try {
                val intent = Intent(ctx, RelayService::class.java)
                if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(intent) else ctx.startService(intent)
            } catch (_: Exception) {}
        }
    }

    @Volatile private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try { startForeground(1, notification()) } catch (_: Exception) {}
        if (!running) {
            running = true
            thread(name = "mickplus-relay") { loop() }
        }
        return START_STICKY
    }

    private fun loop() {
        val engine = McpEngine(BuildConfig.VERSION_NAME, ToolEngine.tools(applicationContext))
        while (running) {
            try {
                val client = RelayClient(Prefs.RELAY_BASE, Prefs.key(applicationContext))
                val (req, idleMs) = client.poll(20)
                Prefs.online = true
                Prefs.lastError = ""
                if (req != null) {
                    val answer = try { engine.handle(req.body) } catch (e: Exception) { null }
                    client.reply(req.id, answer)
                } else if (idleMs > 0) {
                    Thread.sleep(idleMs.coerceIn(1000, 15000))
                }
            } catch (e: Exception) {
                Prefs.online = false
                Prefs.lastError = e.message ?: e.javaClass.simpleName
                Thread.sleep(5000)
            }
        }
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel("mickplus", "Mick Plus", NotificationManager.IMPORTANCE_LOW))
        }
        val builder = if (Build.VERSION.SDK_INT >= 26)
            Notification.Builder(this, "mickplus") else Notification.Builder(this)
        return builder
            .setContentTitle("Mick Plus")
            .setContentText("Muse နဲ့ ချိတ်ထားတယ် — online")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .build()
    }
}
