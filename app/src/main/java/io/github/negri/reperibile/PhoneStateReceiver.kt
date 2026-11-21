package io.github.negri.reperibile

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.telephony.TelephonyManager

/**
 * Chiamate telefoniche normali: se chiama un contatto con la stella e il telefono non squillerebbe
 * (silenzioso, vibrazione, Non disturbare), suona l'allarme finché la chiamata non viene risposta o chiusa.
 */
class PhoneStateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

        when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                // Il numero arriva solo con il permesso del registro chiamate
                @Suppress("DEPRECATION")
                val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) ?: return

                // Lo stesso squillo può arrivare più di una volta
                val now = SystemClock.elapsedRealtime()
                if (now - lastRingingAt < DUPLICATE_WINDOW_MILLIS) return
                lastRingingAt = now

                val lookup = ContactDirectory(context).lookupNumber(number)
                if (!lookup.isStarred) return

                val description = context.getString(
                    R.string.description_phone_call,
                    lookup.name ?: number,
                )
                AlarmController.start(
                    context,
                    CALL_KEY,
                    AlarmController.Kind.CALL,
                    description,
                    phoneWouldRing = AlarmController.dndAllowsStarredCalls(context),
                )
            }

            else -> {
                lastRingingAt = 0L
                AlarmController.stop(CALL_KEY)
            }
        }
    }

    companion object {
        private const val CALL_KEY = "telefono"
        private const val DUPLICATE_WINDOW_MILLIS = 5_000L
        private var lastRingingAt = 0L
    }
}
