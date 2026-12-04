package io.github.negri.reperibile

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Pausa totale degli allarmi, condivisa tra la schermata principale e il riquadro delle Impostazioni rapide.
 * Ogni cambio finisce nello storico degli allarmi.
 */
object PauseControl {

    fun pauseFor(context: Context, minutes: Long) {
        val settings = AppSettings(context)
        settings.pauseFor(minutes)
        afterChange(context, context.getString(R.string.history_pause_until, untilText(settings.pausedUntil)))
    }

    fun pauseIndefinitely(context: Context) {
        AppSettings(context).pauseIndefinitely()
        afterChange(context, context.getString(R.string.history_pause_indefinite))
    }

    fun resume(context: Context) {
        AppSettings(context).resume()
        afterChange(context, context.getString(R.string.history_pause_off))
    }

    fun toggle(context: Context) {
        if (AppSettings(context).isPaused) resume(context) else pauseIndefinitely(context)
    }

    /** Testo breve dello stato, per esempio "In pausa fino alle 18:30". */
    fun statusText(context: Context): String {
        val settings = AppSettings(context)
        return when {
            !settings.isPaused -> context.getString(R.string.pause_status_active)
            settings.pausedUntil == Long.MAX_VALUE -> context.getString(R.string.pause_status_indefinite)
            else -> context.getString(R.string.pause_status_until, untilText(settings.pausedUntil))
        }
    }

    private fun untilText(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()))

    private fun afterChange(context: Context, historyMessage: String) {
        if (AppSettings(context).isPaused) AlarmController.stop(null)
        EventLog.add(context, EventLog.Category.ALERT, historyMessage)
        TileService.requestListeningState(context, ComponentName(context, PauseTileService::class.java))
    }
}
