package com.instinct.breakthrough.spike

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * The other half of the product: proves notification access can be granted.
 * Only counts what it sees. Nothing is stored, nothing is sent.
 */
class NotifyListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try { CallLog.bumpNotification(this) } catch (t: Throwable) { }
    }
}
