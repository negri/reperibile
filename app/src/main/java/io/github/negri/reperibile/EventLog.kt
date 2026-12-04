package io.github.negri.reperibile

import android.content.ContentValues
import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Registri dell'app, mostrati nella schermata principale e salvati in un database SQLite locale
 * (niente backup, allowBackup è spento):
 * - lo storico degli allarmi: ogni notifica prioritaria, con l'esito, e i cambi di pausa;
 * - le chiamate rifiutate: separate dal resto, così le notifiche ntfy non le spingono fuori;
 * - il registro tecnico: canali ntfy visti, errori.
 * Ogni categoria conserva gli eventi per un certo numero di giorni.
 */
object EventLog {

    enum class Category(val key: String, val retentionDays: Long) {
        ALERT("alert", 365),
        REJECTED_CALL("rejected_call", 365),
        TECHNICAL("technical", 30),
    }

    // Data e ora nel formato della lingua corrente, con i secondi (per esempio "03/12/2026 23:46:14")
    private fun timeFormat(): DateTimeFormatter =
        DateTimeFormatter.ofLocalizedPattern("yMdjms").withLocale(Locale.getDefault())
    private val lineBreaks = Regex("""[\r\n]+""")

    private var helper: Database? = null

    @Synchronized
    private fun database(context: Context): SQLiteDatabase {
        val current = helper ?: Database(context.applicationContext).also { helper = it }
        return current.writableDatabase
    }

    /** Aggiunge un evento e toglie quelli della stessa categoria più vecchi del periodo di conservazione. */
    fun add(context: Context, category: Category, message: String) {
        val now = System.currentTimeMillis()
        val cutoff = now - category.retentionDays * DAY_MILLIS
        val db = database(context)
        db.beginTransaction()
        try {
            db.insert(TABLE, null, ContentValues().apply {
                put(COLUMN_TIME, now)
                put(COLUMN_CATEGORY, category.key)
                put(COLUMN_MESSAGE, lineBreaks.replace(message, " "))
            })
            db.delete(TABLE, "$COLUMN_CATEGORY = ? AND $COLUMN_TIME < $cutoff", arrayOf(category.key))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Righe già formattate, dalla più recente; con [limit] solo le prime. */
    fun read(context: Context, category: Category, limit: Int? = null): List<String> {
        val lines = mutableListOf<String>()
        val timeFormat = timeFormat()
        database(context).query(
            TABLE,
            arrayOf(COLUMN_TIME, COLUMN_MESSAGE),
            "$COLUMN_CATEGORY = ?",
            arrayOf(category.key),
            null,
            null,
            "$COLUMN_TIME DESC, $COLUMN_ID DESC",
            limit?.toString(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val time = Instant.ofEpochMilli(cursor.getLong(0)).atZone(ZoneId.systemDefault())
                lines.add("${time.format(timeFormat)}  ${cursor.getString(1)}")
            }
        }
        return lines
    }

    fun count(context: Context, category: Category): Long =
        DatabaseUtils.queryNumEntries(database(context), TABLE, "$COLUMN_CATEGORY = ?", arrayOf(category.key))

    fun clear(context: Context, category: Category) {
        database(context).delete(TABLE, "$COLUMN_CATEGORY = ?", arrayOf(category.key))
    }

    private class Database(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

        init {
            setWriteAheadLoggingEnabled(true)
        }

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE $TABLE (" +
                    "$COLUMN_ID INTEGER PRIMARY KEY, " +
                    "$COLUMN_TIME INTEGER NOT NULL, " +
                    "$COLUMN_CATEGORY TEXT NOT NULL, " +
                    "$COLUMN_MESSAGE TEXT NOT NULL)"
            )
            db.execSQL("CREATE INDEX ${TABLE}_category_time ON $TABLE ($COLUMN_CATEGORY, $COLUMN_TIME)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // Prima versione dello schema: niente da migrare
        }
    }

    private const val DATABASE_NAME = "events.db"
    private const val DATABASE_VERSION = 1
    private const val TABLE = "events"
    private const val COLUMN_ID = "id"
    private const val COLUMN_TIME = "time"
    private const val COLUMN_CATEGORY = "category"
    private const val COLUMN_MESSAGE = "message"
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000
}
