package io.github.negri.reperibile

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import java.text.Normalizer

/**
 * Accesso alla rubrica. Le persone prioritarie sono i contatti con la stella (preferiti):
 * la stessa lista che Android usa per il Non disturbare.
 */
class ContactDirectory(private val context: Context) {

    data class NumberLookup(val isKnown: Boolean, val isStarred: Boolean, val name: String?)

    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /**
     * Cerca un numero in rubrica: prima nel profilo personale (tutti gli account insieme) e, se non
     * lo trova, nel profilo di lavoro, se esiste e l'amministratore lo consente.
     * Se non si può leggere la rubrica, il numero viene considerato conosciuto:
     * meglio far passare uno spammer che bloccare la moglie.
     */
    fun lookupNumber(number: String): NumberLookup {
        if (!hasPermission()) return NumberLookup(isKnown = true, isStarred = false, name = null)
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.ENTERPRISE_CONTENT_FILTER_URI, Uri.encode(number))
        val projection = arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.STARRED)
        return try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return NumberLookup(isKnown = false, isStarred = false, name = null)
                var starred = false
                var name: String? = null
                do {
                    if (name == null) name = cursor.getString(0)
                    if (cursor.getInt(1) == 1) {
                        starred = true
                        name = cursor.getString(0)
                    }
                } while (cursor.moveToNext())
                NumberLookup(isKnown = true, isStarred = starred, name = name)
            } ?: NumberLookup(isKnown = true, isStarred = false, name = null)
        } catch (e: Exception) {
            NumberLookup(isKnown = true, isStarred = false, name = null)
        }
    }

    /** Nomi normalizzati di tutti i contatti con la stella. */
    fun starredNames(): Set<String> {
        if (!hasPermission()) return emptySet()
        val names = mutableSetOf<String>()
        try {
            context.contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts.DISPLAY_NAME),
                "${ContactsContract.Contacts.STARRED} = 1",
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.let { names.add(normalizeName(it)) }
                }
            }
        } catch (e: Exception) {
            // Rubrica non leggibile: nessun nome
        }
        return names
    }

    /** Nome visualizzato del contatto a cui punta l'URI (content://), o null se non si riesce a leggerlo. */
    fun displayNameForUri(uri: Uri): String? {
        if (!hasPermission() || uri.scheme != "content") return null
        return try {
            context.contentResolver.query(uri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null }
        } catch (e: Exception) {
            null
        }
    }

    /** Vero se l'URI (content:// di un contatto, oppure tel:) punta a un contatto con la stella. */
    fun isStarredUri(uri: Uri): Boolean {
        if (!hasPermission()) return false
        return when (uri.scheme) {
            "tel" -> lookupNumber(uri.schemeSpecificPart).isStarred
            "content" -> try {
                context.contentResolver.query(uri, arrayOf(ContactsContract.Contacts.STARRED), null, null, null)
                    ?.use { cursor -> cursor.moveToFirst() && cursor.getInt(0) == 1 } ?: false
            } catch (e: Exception) {
                false
            }
            else -> false
        }
    }

    companion object {
        private val countSuffix = Regex("""\s*\(\d+[^)]*\)\s*$""")
        private val diacritics = Regex("""\p{Mn}+""")

        /** Minuscole, senza accenti e senza il suffisso "(3 messaggi)" che WhatsApp aggiunge al titolo. */
        fun normalizeName(name: CharSequence): String {
            val withoutCount = countSuffix.replace(name.toString(), "")
            val decomposed = Normalizer.normalize(withoutCount, Normalizer.Form.NFD)
            return diacritics.replace(decomposed, "").trim().lowercase()
        }
    }
}
