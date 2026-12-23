package com.instinct.breakthrough.spike

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * The other half of the product: proves notification access can be granted.
 * Only counts what it sees. Nothing is stored but the count, nothing is sent.
 */
class NotifyListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        CallLog.event(this, "NOTIF", "listener connected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try {
            CallLog.bumpNotification(this)
            CallLog.event(this, "NOTIF", "notification posted, count " + CallLog.notificationCount(this))
        } catch (t: Throwable) { }
    }
}
