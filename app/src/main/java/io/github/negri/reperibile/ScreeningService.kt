package io.github.negri.reperibile

import android.telecom.Call
import android.telecom.CallScreeningService

/**
 * Filtro delle chiamate: rifiuta in silenzio chi non è in rubrica (e, se richiesto, i numeri nascosti),
 * senza notifica e, salvo diversa impostazione, senza traccia nel registro chiamate.
 * Ogni chiamata rifiutata resta comunque nel registro dell'app (EventLog), per 30 giorni.
 * Richiede il ruolo di "app per il filtro delle chiamate".
 */
class ScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val allow = CallResponse.Builder().build()
        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(callDetails, allow)
            return
        }

        val settings = AppSettings(this)
        val number = callDetails.handle?.schemeSpecificPart
        val reject = if (number.isNullOrBlank()) {
            settings.rejectHiddenNumbers
        } else {
            settings.rejectUnknownCallers && !ContactDirectory(this).lookupNumber(number).isKnown
        }

        if (!reject) {
            respondToCall(callDetails, allow)
            return
        }

        val response = CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSkipCallLog(!settings.logRejectedCalls)
            .setSkipNotification(true)
            .build()
        respondToCall(callDetails, response)

        val shownNumber = if (number.isNullOrBlank()) getString(R.string.hidden_number) else number
        EventLog.add(this, EventLog.Category.REJECTED_CALL, shownNumber)
    }
}
