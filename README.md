# Reperibile

App Android per chi deve essere sempre raggiungibile da poche persone (e da qualche server),
e da nessun altro.

- **Le persone prioritarie sono i contatti con la stella** nella rubrica. Le loro chiamate,
  e i loro messaggi e chiamate su WhatsApp e Discord, fanno suonare un allarme sul flusso
  "sveglia", che passa anche con la suoneria in silenzioso, in vibrazione o con il
  Non disturbare attivo.
- **Chi non è in rubrica non esiste**: la chiamata viene rifiutata in silenzio, senza notifica
  e (di default) senza traccia nel registro chiamate. Anche i numeri nascosti, se lo vuoi.
- **Avvisi delle macchine** via [ntfy](https://ntfy.sh): le notifiche ntfy su un canale di
  massima priorità suonano come una chiamata.
- **Pausa totale**: per 1, 2 o 3 ore, oppure finché non la togli, non suona niente, nemmeno
  per le persone prioritarie. C'è anche un riquadro nelle Impostazioni rapide.
- **Storico degli allarmi**: ogni notifica prioritaria resta registrata con l'esito
  (suonato, silenziato dalla pausa, non necessario perché il telefono suonava già).

Requisiti: Android 16 o superiore. Nessuna libreria esterna, nessun servizio Google, nessuna
connessione di rete.

## Come funziona

| Parte | Classe | Cosa fa |
|---|---|---|
| Filtro delle chiamate | `ScreeningService` | Rifiuta chi non è in rubrica (ruolo di filtro delle chiamate) |
| Chiamate telefoniche | `PhoneStateReceiver` | Allarme se chiama un contatto con la stella e il telefono non squillerebbe |
| Notifiche | `PriorityNotificationListener` | WhatsApp, Discord e ntfy: riconosce il mittente e fa suonare l'allarme |
| Allarme | `AlarmController` | Suoneria e vibrazione sul flusso sveglia, con volume minimo garantito |
| Pausa | `PauseControl`, `PauseTileService` | Pausa totale, dalla schermata o dalle Impostazioni rapide |

Il mittente di una notifica viene riconosciuto, nell'ordine, dall'URI del contatto collegato
alla notifica, dal nome del mittente del messaggio e dal titolo della notifica, confrontati
con i nomi dei contatti con la stella. Per Discord, dove il nome utente non coincide con il
nome in rubrica, ci sono i "nomi in più" nelle opzioni. Le conversazioni di gruppo non
contano.

Per ntfy, il registro tecnico mostra l'id del canale di ogni notifica ricevuta: serve per
regolare l'espressione regolare dei canali che fanno suonare l'allarme.

## Installazione

Ogni push su `main` produce l'APK su GitHub Actions (artefatto `reperibile-apk`).

Con il telefono collegato via USB e il debug USB attivo:

```powershell
./tools/Install-Reperibile.ps1 -FromGitHub -DisableUsbDebugging
```

Lo script installa l'APK e concede via ADB tutti i permessi, compresi quelli che Android
nega alle app installate fuori dal Play Store ("impostazioni con limitazioni"). Alla fine
spegne il debug USB: diverse app bancarie non aprono con le opzioni sviluppatore attive.

Per compilare in locale servono il JDK 17 e l'Android SDK:

```powershell
./gradlew assembleRelease
```

## Firma

L'APK è firmato con la chiave di sviluppo in un keystore di sviluppo (poi tolto dal repository), così ogni build aggiorna la precedente. **Prima di rendere pubblico il
repository** bisogna creare una chiave nuova, tenerla fuori dal repository e passarla alla
build con le variabili `REPERIBILE_KEYSTORE`, `REPERIBILE_KEYSTORE_PASSWORD`,
`REPERIBILE_KEY_ALIAS` e `REPERIBILE_KEY_PASSWORD` (in CI, come segreti).
