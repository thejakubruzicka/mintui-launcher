package cz.mintos.launcher

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotifService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName || sbn.isOngoing) return
        val n = sbn.notification
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val pm = packageManager
        val app = try { pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString() } catch (e: Exception) { sbn.packageName }
        val icon = try { pm.getApplicationIcon(sbn.packageName) } catch (e: Exception) { null }
        val reply = n.actions?.firstOrNull { it.remoteInputs?.isNotEmpty() == true }
        Notifs.add(NotifEntry(app, if (text.isNotEmpty()) "$title — $text" else title, icon, reply))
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
