package com.mickplus.phone

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotifListener : NotificationListenerService() {
    companion object {
        @Volatile var instance: NotifListener? = null
        fun describe(): String {
            val svc = instance ?: return "Notification access is not enabled for Mick Plus."
            val list = try { svc.activeNotifications?.toList() ?: emptyList() } catch (e: Exception) { emptyList() }
            if (list.isEmpty()) return "No active notifications."
            return list.joinToString("\n") { sbn: StatusBarNotification ->
                val ex = sbn.notification.extras
                val title = ex.getCharSequence("android.title")?.toString() ?: ""
                val text = ex.getCharSequence("android.text")?.toString() ?: ""
                "- [${sbn.packageName}] $title: $text"
            }
        }
    }
    override fun onListenerConnected() { instance = this }
    override fun onListenerDisconnected() { if (instance === this) instance = null }
}
