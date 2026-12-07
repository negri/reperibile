package io.github.negri.reperibile

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager

/**
 * Suona l'allarme sul flusso "sveglia", che passa anche quando la suoneria è in silenzioso
 * o in sola vibrazione. Registra ogni richiesta nello storico degli allarmi, con l'esito.
 */
object AlarmController {

    enum class Kind(val maxDurationMillis: Long, val loopVibration: Boolean) {
        /** Chiamata (telefono o WhatsApp): suona finché squilla, al massimo un minuto. */
        CALL(60_000L, true),

        /** Avviso di una macchina (ntfy): come una chiamata. */
        ALERT(60_000L, true),

        /** Messaggio: un breve richiamo. */
        MESSAGE(8_000L, false),
    }

    enum class Outcome { PLAYED, ALREADY_PLAYING, PAUSED, NOT_NEEDED, FAILED }

    private val handler = Handler(Looper.getMainLooper())
    private val stopRunnable = Runnable { stop(null) }

    private var appContext: Context? = null
    private var player: MediaPlayer? = null
    private var isActive = false
    private var activeKey: String? = null
    private var savedAlarmVolume: Int? = null
    private var savedInterruptionFilter: Int? = null

    /**
     * Chiede di suonare l'allarme.
     * @param key identifica l'origine (per esempio la chiave della notifica), per poterlo fermare.
     * @param description testo per lo storico, per esempio "Ana (WhatsApp, chiamata)".
     * @param force ignora pausa e condizioni (usato dal pulsante di prova).
     * @param phoneWouldRing il telefono squillerà comunque (per esempio il Non disturbare lascia passare i preferiti).
     */
    @Synchronized
    fun start(
        context: Context,
        key: String,
        kind: Kind,
        description: String,
        force: Boolean = false,
        phoneWouldRing: Boolean = false,
    ): Outcome {
        val ctx = context.applicationContext
        val settings = AppSettings(ctx)

        val outcome = when {
            !force && settings.isPaused -> Outcome.PAUSED
            isActive -> {
                if (kind != Kind.MESSAGE) {
                    activeKey = key
                    handler.removeCallbacks(stopRunnable)
                    handler.postDelayed(stopRunnable, kind.maxDurationMillis)
                }
                Outcome.ALREADY_PLAYING
            }
            !force && !settings.alarmAlways && !isAlarmNeeded(ctx, phoneWouldRing) -> Outcome.NOT_NEEDED
            play(ctx, kind, settings) -> {
                activeKey = key
                Outcome.PLAYED
            }
            else -> Outcome.FAILED
        }

        val label = when (outcome) {
            Outcome.PLAYED -> ctx.getString(R.string.outcome_played)
            Outcome.ALREADY_PLAYING -> ctx.getString(R.string.outcome_already_playing)
            Outcome.PAUSED -> ctx.getString(R.string.outcome_paused)
            Outcome.NOT_NEEDED -> ctx.getString(R.string.outcome_not_needed)
            Outcome.FAILED -> ctx.getString(R.string.outcome_failed)
        }
        EventLog.add(ctx, EventLog.Category.ALERT, "$label: $description")
        return outcome
    }

    /** Ferma l'allarme; con una chiave, solo se è quella che lo ha fatto partire. */
    @Synchronized
    fun stop(key: String?) {
        if (!isActive) return
        if (key != null && key != activeKey) return
        val ctx = appContext ?: return

        handler.removeCallbacks(stopRunnable)
        player?.let {
            try {
                it.stop()
            } catch (e: IllegalStateException) {
                // Già fermo
            }
            it.release()
        }
        player = null
        ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator?.cancel()

        val audio = ctx.getSystemService(AudioManager::class.java)
        savedAlarmVolume?.let {
            try {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, it, 0)
            } catch (e: SecurityException) {
                // Il volume resta com'è
            }
        }
        savedAlarmVolume = null

        val notificationManager = ctx.getSystemService(NotificationManager::class.java)
        savedInterruptionFilter?.let {
            // Ripristina il silenzio totale solo se nessuno ha cambiato il Non disturbare nel frattempo
            if (notificationManager.isNotificationPolicyAccessGranted &&
                notificationManager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALARMS
            ) {
                notificationManager.setInterruptionFilter(it)
            }
        }
        savedInterruptionFilter = null

        isActive = false
        activeKey = null
    }

    /**
     * Vero se il telefono, da solo, NON farebbe sentire la notifica:
     * suoneria non normale, oppure Non disturbare attivo (salvo che il telefono squilli comunque).
     */
    fun isAlarmNeeded(context: Context, phoneWouldRing: Boolean): Boolean {
        val audio = context.getSystemService(AudioManager::class.java)
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return true
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        if (notificationManager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) return false
        return !phoneWouldRing
    }

    /** Vero se il Non disturbare attuale lascia squillare le chiamate dei contatti con la stella. */
    fun dndAllowsStarredCalls(context: Context): Boolean {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val filter = notificationManager.currentInterruptionFilter
        if (filter == NotificationManager.INTERRUPTION_FILTER_ALL) return true
        if (filter != NotificationManager.INTERRUPTION_FILTER_PRIORITY) return false
        if (!notificationManager.isNotificationPolicyAccessGranted) return false
        val policy = notificationManager.notificationPolicy
        val callsAllowed = policy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_CALLS != 0
        return callsAllowed && policy.priorityCallSenders in setOf(
            NotificationManager.Policy.PRIORITY_SENDERS_ANY,
            NotificationManager.Policy.PRIORITY_SENDERS_CONTACTS,
            NotificationManager.Policy.PRIORITY_SENDERS_STARRED,
        )
    }

    private fun play(ctx: Context, kind: Kind, settings: AppSettings): Boolean {
        appContext = ctx
        val audio = ctx.getSystemService(AudioManager::class.java)
        val notificationManager = ctx.getSystemService(NotificationManager::class.java)

        // In silenzio totale tacciono anche le sveglie: si passa per un momento a "solo sveglie"
        if (notificationManager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE &&
            notificationManager.isNotificationPolicyAccessGranted
        ) {
            savedInterruptionFilter = NotificationManager.INTERRUPTION_FILTER_NONE
            notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
        }

        // Alza il volume della sveglia, se è troppo basso
        val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val targetVolume = (maxVolume * settings.alarmVolumePercent + 99) / 100
        val currentVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        if (currentVolume < targetVolume) {
            try {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, targetVolume, 0)
                savedAlarmVolume = currentVolume
            } catch (e: SecurityException) {
                // Senza permesso si suona al volume attuale
            }
        }

        val soundType = if (kind == Kind.MESSAGE) RingtoneManager.TYPE_NOTIFICATION else RingtoneManager.TYPE_RINGTONE
        // Le chiamate suonano in ciclo; i messaggi solo il numero di volte scelto (di default una)
        val repeats = if (kind == Kind.MESSAGE) settings.messageRepeats else null
        player = createPlayer(ctx, RingtoneManager.getDefaultUri(soundType), repeats)
            ?: createPlayer(ctx, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), repeats)

        val vibrator = ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        val pattern = longArrayOf(0L, 800L, 400L, 800L, 400L)
        val effect = VibrationEffect.createWaveform(pattern, if (kind.loopVibration) 1 else -1)
        vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))

        if (player == null && vibrator == null) return false
        isActive = true
        handler.removeCallbacks(stopRunnable)
        handler.postDelayed(stopRunnable, kind.maxDurationMillis)
        return true
    }

    private fun createPlayer(ctx: Context, uri: Uri?, repeats: Int?): MediaPlayer? {
        if (uri == null) return null
        val mediaPlayer = MediaPlayer()
        return try {
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mediaPlayer.setDataSource(ctx, uri)
            if (repeats == null) {
                mediaPlayer.isLooping = true
            } else {
                var remaining = repeats - 1
                mediaPlayer.setOnCompletionListener {
                    if (remaining-- > 0) it.start()
                }
            }
            mediaPlayer.prepare()
            mediaPlayer.start()
            mediaPlayer
        } catch (e: Exception) {
            mediaPlayer.release()
            null
        }
    }
}
