package cz.mintos.launcher

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Counts each app's notifications for the dots on app icons, as Android's own launcher does.
 * Ongoing notifications and group summaries do not count.
 */
class NotifService : NotificationListenerService() {
    companion object { var instance: NotifService? = null }

    override fun onListenerConnected() { instance = this; recount() }
    override fun onListenerDisconnected() { if (instance === this) instance = null }
    override fun onNotificationPosted(sbn: StatusBarNotification) = recount()
    override fun onNotificationRemoved(sbn: StatusBarNotification) = recount()

    private fun recount() {
        val counts = HashMap<String, Int>()
        val active = try { activeNotifications } catch (e: Exception) { null } ?: return
        for (n in active) {
            if (!n.isClearable || (n.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
            counts[n.packageName] = (counts[n.packageName] ?: 0) + 1
        }
        Notifs.setCounts(counts)
    }
}
