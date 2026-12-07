package io.github.negri.reperibile

import android.app.Notification
import android.app.Person
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Legge le notifiche di WhatsApp, Discord (e delle altre app sorvegliate) e di ntfy.
 * - Messaggi e chiamate di una persona prioritaria: allarme.
 * - Avvisi ntfy su un canale "massima priorità": allarme.
 */
class PriorityNotificationListener : NotificationListenerService() {

    /** Ultimo allarme per chiave di notifica: WhatsApp ripubblica spesso la stessa notifica. */
    private val lastTriggered = HashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val settings = AppSettings(this)
        when (sbn.packageName) {
            AppSettings.NTFY_PACKAGE -> handleNtfy(sbn, settings)
            in settings.watchedPackages -> handleMessaging(sbn, settings)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        AlarmController.stop(sbn.key)
    }

    private fun handleMessaging(sbn: StatusBarNotification, settings: AppSettings) {
        val notification = sbn.notification
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        // Solo conversazioni a due: i gruppi non contano
        if (notification.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)) return

        val isCall = notification.category == Notification.CATEGORY_CALL
        if (isCall && !isIncomingCall(notification)) {
            // Chiamata risposta o in corso: niente allarme
            AlarmController.stop(sbn.key)
            return
        }

        val sender = findPrioritySender(notification, settings) ?: return
        if (isInCooldown(sbn.key)) return

        val description = getString(
            if (isCall) R.string.description_app_call else R.string.description_app_message,
            sender,
            appName(sbn.packageName),
        )
        val kind = if (isCall) AlarmController.Kind.CALL else AlarmController.Kind.MESSAGE
        AlarmController.start(this, sbn.key, kind, description)
    }

    private fun handleNtfy(sbn: StatusBarNotification, settings: AppSettings) {
        val notification = sbn.notification
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val channelId = notification.channelId ?: ""
        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        // Nel registro tecnico si vede il canale, per regolare l'espressione regolare
        EventLog.add(this, EventLog.Category.TECHNICAL, getString(R.string.log_ntfy_seen, channelId, title))

        val pattern = try {
            Regex(settings.ntfyChannelPattern)
        } catch (e: IllegalArgumentException) {
            EventLog.add(this, EventLog.Category.TECHNICAL, getString(R.string.log_bad_pattern, settings.ntfyChannelPattern))
            return
        }
        if (!pattern.containsMatchIn(channelId)) return
        if (isInCooldown(sbn.key)) return

        AlarmController.start(
            this,
            sbn.key,
            AlarmController.Kind.ALERT,
            getString(R.string.description_ntfy, title),
        )
    }

    /** Distingue la chiamata che squilla da quella già in corso. */
    private fun isIncomingCall(notification: Notification): Boolean {
        return when (notification.extras.getInt(Notification.EXTRA_CALL_TYPE, Notification.CallStyle.CALL_TYPE_UNKNOWN)) {
            Notification.CallStyle.CALL_TYPE_INCOMING -> true
            Notification.CallStyle.CALL_TYPE_ONGOING, Notification.CallStyle.CALL_TYPE_SCREENING -> false
            else -> notification.fullScreenIntent != null
        }
    }

    /**
     * Cerca nella notifica un mittente che sia un contatto con la stella o uno dei nomi in più.
     * Prova, nell'ordine: le persone collegate (URI del contatto), i mittenti dei messaggi, il titolo.
     */
    private fun findPrioritySender(notification: Notification, settings: AppSettings): String? {
        val extras = notification.extras
        val contacts = ContactDirectory(this)
        val candidateNames = mutableListOf<CharSequence>()

        val people = extras.getParcelableArrayList(Notification.EXTRA_PEOPLE_LIST, Person::class.java).orEmpty()
        for (person in people) {
            person.uri?.let { if (contacts.isStarredUri(Uri.parse(it))) return personLabel(person, contacts) }
            person.name?.let { candidateNames.add(it) }
        }

        extras.getParcelableArray(Notification.EXTRA_MESSAGES, Bundle::class.java)?.forEach { message ->
            message.getParcelable(MESSAGE_SENDER_PERSON, Person::class.java)?.let { person ->
                person.uri?.let { if (contacts.isStarredUri(Uri.parse(it))) return personLabel(person, contacts) }
                person.name?.let { candidateNames.add(it) }
            }
            message.getCharSequence(MESSAGE_SENDER)?.let { candidateNames.add(it) }
        }

        extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.let { candidateNames.add(it) }
        extras.getCharSequence(Notification.EXTRA_TITLE)?.let { candidateNames.add(it) }

        val priorityNames = contacts.starredNames() + settings.extraNames.map { ContactDirectory.normalizeName(it) }
        return candidateNames.firstOrNull { name ->
            val normalized = ContactDirectory.normalizeName(name)
            normalized.isNotEmpty() && normalized in priorityNames
        }?.toString()
    }

    /** Nome da mostrare nel registro: mai l'URI grezzo (codice illeggibile), al peggio un testo generico. */
    private fun personLabel(person: Person, contacts: ContactDirectory): String {
        person.name?.toString()?.takeIf { it.isNotBlank() }?.let { return it }
        person.uri?.let { contacts.displayNameForUri(Uri.parse(it)) }?.let { return it }
        return getString(R.string.unknown_contact)
    }

    private fun isInCooldown(key: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        val last = lastTriggered[key]
        if (last != null && now - last < COOLDOWN_MILLIS) return true
        if (lastTriggered.size > 200) lastTriggered.clear()
        lastTriggered[key] = now
        return false
    }

    private fun appName(packageName: String): String = when (packageName) {
        "com.whatsapp" -> "WhatsApp"
        "com.whatsapp.w4b" -> "WhatsApp Business"
        "com.discord" -> "Discord"
        else -> packageName
    }

    companion object {
        // Chiavi dei Bundle dei messaggi di Notification.MessagingStyle
        private const val MESSAGE_SENDER_PERSON = "sender_person"
        private const val MESSAGE_SENDER = "sender"
        private const val COOLDOWN_MILLIS = 20_000L
    }
}
