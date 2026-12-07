package io.github.negri.reperibile

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Schermata unica: pausa, permessi, opzioni, prova, storico degli allarmi e registro tecnico.
 * Interfaccia costruita in codice, senza librerie esterne.
 */
class MainActivity : Activity() {

    private lateinit var settings: AppSettings
    private lateinit var content: LinearLayout
    private lateinit var pauseStatus: TextView
    private lateinit var starredCount: TextView
    private val permissionRows = mutableListOf<PermissionRow>()
    private val logSections = mutableListOf<LogSection>()

    private lateinit var rejectUnknownSwitch: Switch
    private lateinit var rejectHiddenSwitch: Switch
    private lateinit var logRejectedSwitch: Switch
    private lateinit var alarmAlwaysSwitch: Switch
    private lateinit var volumeInput: EditText
    private lateinit var messageRepeatsInput: EditText
    private lateinit var extraNamesInput: EditText
    private lateinit var packagesInput: EditText
    private lateinit var ntfyPatternInput: EditText

    private class PermissionRow(val status: TextView, val button: Button, val isGranted: () -> Boolean)

    /** Un registro: mostra gli eventi più recenti, con un pulsante per caricarne altri a blocchi. */
    private class LogSection(val category: EventLog.Category, val text: TextView, val more: Button, val less: Button) {
        var limit = LOG_PAGE_ENTRIES
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        val scroll = ScrollView(this).apply { addView(content) }
        // Android 16+ disegna sotto le barre di sistema: si aggiunge il margine a mano
        scroll.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsets.CONSUMED
        }
        setContentView(scroll)

        buildHeader()
        buildPauseSection()
        buildPermissionsSection()
        buildOptionsSection()
        buildTestSection()
        buildLogSections()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    // ---- Sezioni ----

    private fun buildHeader() {
        content.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 26f
            setTypeface(typeface, Typeface.BOLD)
        })
        content.addView(TextView(this).apply {
            text = getString(R.string.app_subtitle)
            setPadding(0, 0, 0, dp(8))
        })
    }

    private fun buildPauseSection() {
        addSectionTitle(R.string.section_pause)
        pauseStatus = TextView(this).apply {
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        }
        content.addView(pauseStatus)
        content.addView(TextView(this).apply { text = getString(R.string.pause_explanation) })

        content.addView(buttonRow(
            button(R.string.pause_1h) { PauseControl.pauseFor(this, 60); refresh() },
            button(R.string.pause_2h) { PauseControl.pauseFor(this, 120); refresh() },
            button(R.string.pause_3h) { PauseControl.pauseFor(this, 180); refresh() },
        ))
        content.addView(buttonRow(
            button(R.string.pause_indefinite) { PauseControl.pauseIndefinitely(this); refresh() },
            button(R.string.pause_resume) { PauseControl.resume(this); refresh() },
        ))
    }

    private fun buildPermissionsSection() {
        addSectionTitle(R.string.section_permissions)

        addPermissionRow(R.string.perm_call_screening, {
            getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        }) {
            val roleManager = getSystemService(RoleManager::class.java)
            startActivityForResult(roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), REQUEST_ROLE)
        }

        val listener = ComponentName(this, PriorityNotificationListener::class.java)
        addPermissionRow(R.string.perm_notifications, {
            getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(listener)
        }) {
            startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener.flattenToString())
            )
        }

        addPermissionRow(R.string.perm_contacts_phone, {
            RUNTIME_PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        }) {
            requestPermissions(RUNTIME_PERMISSIONS, REQUEST_PERMISSIONS)
        }

        addPermissionRow(R.string.perm_dnd, {
            getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        }) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }

        addPermissionRow(R.string.perm_battery, {
            getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        }) {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        }

        content.addView(TextView(this).apply {
            text = getString(R.string.perm_restricted_hint)
            textSize = 12f
            setPadding(0, dp(4), 0, 0)
        })
        starredCount = TextView(this).apply { setPadding(0, dp(8), 0, 0) }
        content.addView(starredCount)
    }

    private fun buildOptionsSection() {
        addSectionTitle(R.string.section_options)
        rejectUnknownSwitch = addSwitch(R.string.opt_reject_unknown, settings.rejectUnknownCallers)
        rejectHiddenSwitch = addSwitch(R.string.opt_reject_hidden, settings.rejectHiddenNumbers)
        logRejectedSwitch = addSwitch(R.string.opt_log_rejected, settings.logRejectedCalls)
        alarmAlwaysSwitch = addSwitch(R.string.opt_alarm_always, settings.alarmAlways)

        volumeInput = addInput(R.string.opt_volume, settings.alarmVolumePercent.toString(), InputType.TYPE_CLASS_NUMBER)
        messageRepeatsInput = addInput(
            R.string.opt_message_repeats,
            settings.messageRepeats.toString(),
            InputType.TYPE_CLASS_NUMBER,
        )
        extraNamesInput = addInput(
            R.string.opt_extra_names,
            settings.extraNames.joinToString("\n"),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
        )
        packagesInput = addInput(
            R.string.opt_watched_packages,
            settings.watchedPackages.joinToString("\n"),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
        )
        ntfyPatternInput = addInput(
            R.string.opt_ntfy_pattern,
            settings.ntfyChannelPattern,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
        )

        content.addView(button(R.string.save) { saveOptions() })
    }

    private fun buildTestSection() {
        addSectionTitle(R.string.section_test)
        content.addView(buttonRow(
            button(R.string.test_alarm) {
                AlarmController.start(
                    this,
                    TEST_KEY,
                    AlarmController.Kind.ALERT,
                    getString(R.string.description_test),
                    force = true,
                )
                Handler(Looper.getMainLooper()).postDelayed({ AlarmController.stop(TEST_KEY); refresh() }, 5_000L)
                refresh()
            },
            button(R.string.stop_alarm) { AlarmController.stop(null) },
        ))
    }

    private fun buildLogSections() {
        addSectionTitle(R.string.section_history)
        content.addView(TextView(this).apply {
            text = getString(R.string.log_retention_hint)
            textSize = 12f
            setPadding(0, 0, 0, dp(8))
        })
        addLogSection(EventLog.Category.ALERT)

        addSectionTitle(R.string.section_rejected_calls)
        addLogSection(EventLog.Category.REJECTED_CALL)

        addSectionTitle(R.string.section_technical)
        addLogSection(EventLog.Category.TECHNICAL)
    }

    private fun addLogSection(category: EventLog.Category) {
        val section = LogSection(category, logTextView(), button(R.string.show_less) {}, button(R.string.show_less) {})
        section.more.setOnClickListener {
            section.limit += LOG_MORE_ENTRIES
            refresh()
        }
        section.less.setOnClickListener {
            section.limit = LOG_PAGE_ENTRIES
            refresh()
        }
        content.addView(section.text)
        content.addView(buttonRow(
            section.more,
            section.less,
            button(R.string.clear) {
                EventLog.clear(this, category)
                refresh()
            },
        ))
        logSections.add(section)
    }

    // ---- Stato ----

    private fun refresh() {
        pauseStatus.text = PauseControl.statusText(this)
        for (row in permissionRows) {
            val granted = row.isGranted()
            row.status.text = getString(if (granted) R.string.perm_granted else R.string.perm_missing)
            row.button.visibility = if (granted) View.GONE else View.VISIBLE
        }
        starredCount.text = getString(R.string.starred_count, countStarredContacts())
        for (section in logSections) {
            val total = EventLog.count(this, section.category)
            val entries = EventLog.read(this, section.category, section.limit)
            section.text.text = if (entries.isEmpty()) getString(R.string.empty_log) else entries.joinToString("\n")
            section.more.visibility = if (total > section.limit) View.VISIBLE else View.GONE
            section.more.text = getString(R.string.show_more, total - section.limit)
            section.less.visibility = if (section.limit > LOG_PAGE_ENTRIES) View.VISIBLE else View.GONE
        }
    }

    private fun saveOptions() {
        settings.rejectUnknownCallers = rejectUnknownSwitch.isChecked
        settings.rejectHiddenNumbers = rejectHiddenSwitch.isChecked
        settings.logRejectedCalls = logRejectedSwitch.isChecked
        settings.alarmAlways = alarmAlwaysSwitch.isChecked
        volumeInput.text.toString().toIntOrNull()?.let { settings.alarmVolumePercent = it }
        volumeInput.setText(settings.alarmVolumePercent.toString())
        messageRepeatsInput.text.toString().toIntOrNull()?.let { settings.messageRepeats = it }
        messageRepeatsInput.setText(settings.messageRepeats.toString())
        settings.extraNames = extraNamesInput.text.toString().lines()
        settings.watchedPackages = packagesInput.text.toString().lines()
        settings.ntfyChannelPattern = ntfyPatternInput.text.toString()
        Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
    }

    private fun countStarredContacts(): Int {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return 0
        return try {
            contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts._ID),
                "${ContactsContract.Contacts.STARRED} = 1",
                null,
                null,
            )?.use { it.count } ?: 0
        } catch (e: Exception) {
            0
        }
    }

    // ---- Costruzione dell'interfaccia ----

    private fun addSectionTitle(textRes: Int) {
        content.addView(TextView(this).apply {
            text = getString(textRes)
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(24), 0, dp(8))
        })
    }

    private fun addPermissionRow(labelRes: Int, isGranted: () -> Boolean, onGrant: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(this).apply { text = getString(labelRes) })
        val status = TextView(this).apply { setTypeface(typeface, Typeface.BOLD) }
        texts.addView(status)
        row.addView(texts)
        val grantButton = button(R.string.perm_grant) { onGrant() }
        row.addView(grantButton)
        content.addView(row)
        permissionRows.add(PermissionRow(status, grantButton, isGranted))
    }

    private fun addSwitch(textRes: Int, checked: Boolean): Switch {
        val switch = Switch(this).apply {
            text = getString(textRes)
            isChecked = checked
            setPadding(0, dp(6), 0, dp(6))
        }
        content.addView(switch)
        return switch
    }

    private fun addInput(labelRes: Int, value: String, type: Int): EditText {
        content.addView(TextView(this).apply {
            text = getString(labelRes)
            setPadding(0, dp(12), 0, 0)
        })
        val input = EditText(this).apply {
            inputType = type
            setText(value)
            if (type and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) minLines = 2
        }
        content.addView(input)
        return input
    }

    private fun button(textRes: Int, onClick: () -> Unit): Button =
        Button(this).apply {
            text = getString(textRes)
            isAllCaps = false
            setOnClickListener { onClick() }
        }

    private fun buttonRow(vararg buttons: Button): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            for (b in buttons) {
                b.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(b)
            }
        }

    private fun logTextView(): TextView =
        TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextIsSelectable(true)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_ROLE = 1
        private const val REQUEST_PERMISSIONS = 2
        private const val TEST_KEY = "prova"
        private const val LOG_PAGE_ENTRIES = 30
        private const val LOG_MORE_ENTRIES = 100
        private val RUNTIME_PERMISSIONS = arrayOf(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
        )
    }
}
