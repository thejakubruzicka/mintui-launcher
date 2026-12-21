package cz.mintos.launcher

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotifService : NotificationListenerService() {
    companion object {
        /** The connected listener: the shade uses it to clear notifications on the phone. Null until access is granted and connected. */
        var instance: NotifService? = null
    }

    override fun onListenerConnected() { instance = this }
    override fun onListenerDisconnected() { if (instance === this) instance = null }
    override fun onNotificationRemoved(sbn: StatusBarNotification) { Notifs.clearLive(sbn.key); Notifs.remove(sbn.key) }

    private fun appName(pkg: String): String = try {
        val pm = packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { pkg }

    /** Title and text of an ongoing notification, for the island. */
    private fun liveText(sbn: StatusBarNotification): String? {
        val ex = sbn.notification.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return null
        val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val app = appName(sbn.packageName)
        return if (text.isNotEmpty()) "$app · $title — $text" else "$app · $title"
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        if (sbn.isOngoing) { liveText(sbn)?.let { Notifs.setLive(sbn.key, it) }; return }
        val n = sbn.notification
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return
        val icon = try { packageManager.getApplicationIcon(sbn.packageName) } catch (e: Exception) { null }
        val reply = n.actions?.firstOrNull { it.remoteInputs?.isNotEmpty() == true }
        Notifs.add(NotifEntry(appName(sbn.packageName), text, icon, reply, title = title, key = sbn.key, time = sbn.postTime, open = n.contentIntent))
    }
}

/** Sends a typed reply through the notification's own reply action. Returns false if the app refused it. */
fun sendReply(ctx: Context, e: NotifEntry, text: String): Boolean {
    val action = e.reply ?: return false
    val inputs = action.remoteInputs ?: return false
    return try {
        val bundle = Bundle()
        for (input in inputs) bundle.putCharSequence(input.resultKey, text)
        val intent = Intent()
        RemoteInput.addResultsToIntent(inputs, intent, bundle)
        action.actionIntent.send(ctx, 0, intent)
        Notifs.logOnly("Replied to ${e.app}")
        true
    } catch (ex: Exception) {
        Notifs.logOnly("Reply failed: $ex")
        false
    }
}
