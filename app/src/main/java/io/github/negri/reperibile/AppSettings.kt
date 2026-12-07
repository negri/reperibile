package io.github.negri.reperibile

import android.content.Context

/**
 * Impostazioni dell'app, salvate nelle SharedPreferences.
 * Le persone prioritarie NON stanno qui: sono i contatti con la stella nella rubrica.
 */
class AppSettings(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Rifiuta in silenzio le chiamate da numeri che non sono in rubrica. */
    var rejectUnknownCallers: Boolean
        get() = prefs.getBoolean(KEY_REJECT_UNKNOWN, true)
        set(value) = prefs.edit().putBoolean(KEY_REJECT_UNKNOWN, value).apply()

    /** Rifiuta anche i numeri nascosti (privati). */
    var rejectHiddenNumbers: Boolean
        get() = prefs.getBoolean(KEY_REJECT_HIDDEN, true)
        set(value) = prefs.edit().putBoolean(KEY_REJECT_HIDDEN, value).apply()

    /** Lascia traccia delle chiamate rifiutate nel registro chiamate del telefono. */
    var logRejectedCalls: Boolean
        get() = prefs.getBoolean(KEY_LOG_REJECTED, false)
        set(value) = prefs.edit().putBoolean(KEY_LOG_REJECTED, value).apply()

    /** Suona l'allarme anche quando il telefono squillerebbe comunque. */
    var alarmAlways: Boolean
        get() = prefs.getBoolean(KEY_ALARM_ALWAYS, false)
        set(value) = prefs.edit().putBoolean(KEY_ALARM_ALWAYS, value).apply()

    /** Volume minimo del flusso sveglia durante l'allarme, in percentuale. */
    var alarmVolumePercent: Int
        get() = prefs.getInt(KEY_ALARM_VOLUME, 80)
        set(value) = prefs.edit().putInt(KEY_ALARM_VOLUME, value.coerceIn(10, 100)).apply()

    /** Quante volte suona il suono di un messaggio (da 1 a 5), nei pochi secondi del richiamo. */
    var messageRepeats: Int
        get() = prefs.getInt(KEY_MESSAGE_REPEATS, 1)
        set(value) = prefs.edit().putInt(KEY_MESSAGE_REPEATS, value.coerceIn(1, 5)).apply()

    /**
     * Nomi in più da trattare come prioritari (per esempio i nomi utente di Discord,
     * che non coincidono con il nome in rubrica). Uno per riga.
     */
    var extraNames: List<String>
        get() = splitLines(prefs.getString(KEY_EXTRA_NAMES, "") ?: "")
        set(value) = prefs.edit().putString(KEY_EXTRA_NAMES, value.joinToString("\n")).apply()

    /** Pacchetti delle app di messaggi sorvegliate. */
    var watchedPackages: List<String>
        get() = splitLines(prefs.getString(KEY_WATCHED_PACKAGES, null) ?: DEFAULT_WATCHED_PACKAGES.joinToString("\n"))
        set(value) = prefs.edit().putString(KEY_WATCHED_PACKAGES, value.joinToString("\n")).apply()

    /** Espressione regolare sull'id del canale ntfy: le notifiche che corrispondono fanno suonare l'allarme. */
    var ntfyChannelPattern: String
        get() = prefs.getString(KEY_NTFY_PATTERN, DEFAULT_NTFY_PATTERN) ?: DEFAULT_NTFY_PATTERN
        set(value) = prefs.edit().putString(KEY_NTFY_PATTERN, value.trim()).apply()

    /**
     * Pausa totale: fino a questo istante (millisecondi epoch) nessun allarme suona,
     * nemmeno per le persone prioritarie. 0 = nessuna pausa; Long.MAX_VALUE = finché non la si toglie.
     * Le chiamate sconosciute continuano a essere rifiutate.
     */
    var pausedUntil: Long
        get() = prefs.getLong(KEY_PAUSED_UNTIL, 0L)
        set(value) = prefs.edit().putLong(KEY_PAUSED_UNTIL, value).apply()

    val isPaused: Boolean
        get() = System.currentTimeMillis() < pausedUntil

    fun pauseFor(minutes: Long) {
        pausedUntil = System.currentTimeMillis() + minutes * 60_000L
    }

    fun pauseIndefinitely() {
        pausedUntil = Long.MAX_VALUE
    }

    fun resume() {
        pausedUntil = 0L
    }

    private fun splitLines(text: String): List<String> =
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val PREFS_NAME = "reperibile"
        const val NTFY_PACKAGE = "io.heckel.ntfy"
        val DEFAULT_WATCHED_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b", "com.discord")
        // ntfy chiama i canali "ntfy-max", oppure "ntfy-subscription-<id>-max" con i canali dedicati:
        // l'id è un numero casuale, quindi il pattern guarda solo il suffisso della priorità
        const val DEFAULT_NTFY_PATTERN = "-max$"

        private const val KEY_REJECT_UNKNOWN = "reject_unknown"
        private const val KEY_REJECT_HIDDEN = "reject_hidden"
        private const val KEY_LOG_REJECTED = "log_rejected"
        private const val KEY_ALARM_ALWAYS = "alarm_always"
        private const val KEY_ALARM_VOLUME = "alarm_volume"
        private const val KEY_MESSAGE_REPEATS = "message_repeats"
        private const val KEY_EXTRA_NAMES = "extra_names"
        private const val KEY_WATCHED_PACKAGES = "watched_packages"
        private const val KEY_NTFY_PATTERN = "ntfy_pattern"
        private const val KEY_PAUSED_UNTIL = "paused_until"
    }
}
