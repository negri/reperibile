package io.github.negri.reperibile

import android.content.Context
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Due registri, mostrati nella schermata principale:
 * - lo storico degli allarmi: ogni notifica prioritaria, con l'esito (suonato, in pausa, non necessario);
 * - il registro tecnico: chiamate rifiutate, canali ntfy visti, errori.
 */
object EventLog {

    enum class Category(val key: String, val maxEntries: Int) {
        ALERT("alert_history", 300),
        TECHNICAL("event_log", 80),
    }

    private val timeFormat = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")

    @Synchronized
    fun add(context: Context, category: Category, message: String) {
        val prefs = context.getSharedPreferences(AppSettings.PREFS_NAME, Context.MODE_PRIVATE)
        val line = "${LocalDateTime.now().format(timeFormat)}  ${message.replace('\n', ' ')}"
        val entries = listOf(line) + read(context, category).take(category.maxEntries - 1)
        prefs.edit().putString(category.key, entries.joinToString("\n")).apply()
    }

    fun read(context: Context, category: Category): List<String> {
        val prefs = context.getSharedPreferences(AppSettings.PREFS_NAME, Context.MODE_PRIVATE)
        val text = prefs.getString(category.key, "") ?: ""
        return text.lines().filter { it.isNotBlank() }
    }

    fun clear(context: Context, category: Category) {
        context.getSharedPreferences(AppSettings.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(category.key).apply()
    }
}
