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
- **Chiamate rifiutate**: anche se non compaiono nel registro chiamate, restano nell'app per un
  anno, in un elenco a parte.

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
| Registri | `EventLog` | Allarmi e chiamate rifiutate (un anno), registro tecnico (30 giorni), in SQLite locale |

Il mittente di una notifica viene riconosciuto, nell'ordine, dall'URI del contatto collegato
alla notifica, dal nome del mittente del messaggio e dal titolo della notifica, confrontati
con i nomi dei contatti con la stella. Per Discord, dove il nome utente non coincide con il
nome in rubrica, ci sono i "nomi in più" nelle opzioni. Le conversazioni di gruppo non
contano.

Il numero di chi chiama viene cercato tra i contatti di tutti gli account del telefono (per
esempio un Google personale e un Google Workspace) e, se esiste, anche nel profilo di lavoro
di Android.

Per ntfy, di default suonano i canali di priorità massima: `ntfy-max`, oppure
`ntfy-subscription-<id>-max` per le iscrizioni con canali dedicati (espressione regolare `-max$`).
Il registro tecnico mostra l'id del canale di ogni notifica ricevuta, per regolare l'espressione
regolare.

## Installazione

Ogni push su `main` produce l'APK su GitHub Actions (artefatto `reperibile-apk`).

Con il telefono collegato via USB e il debug USB attivo:

```powershell
./tools/Install-Reperibile.ps1 -FromGitHub -DisableUsbDebugging
```

Lo script scarica l'APK dell'ultima build di un push su `main` (mai di un pull request),
controlla che sia firmato con il certificato definitivo e solo allora lo installa e concede via
ADB tutti i permessi, compresi quelli che Android nega alle app installate fuori dal Play Store
("impostazioni con limitazioni"). Alla fine spegne il debug USB: diverse app bancarie non aprono
con le opzioni sviluppatore attive.

Per compilare in locale servono il JDK 17 e l'Android SDK. `./gradlew assembleDebug` produce
un APK firmato con la chiave di debug standard, che non può aggiornare quello installato;
`./gradlew assembleRelease` firma solo con la chiave definitiva (vedi sotto), altrimenti
l'APK esce non firmato.

## Firma

La release è firmata con una chiave che non sta nel repository. In CI arriva dai segreti
`REPERIBILE_KEYSTORE_BASE64` (il keystore PKCS12 in base64) e `REPERIBILE_KEYSTORE_PASSWORD`,
e solo le build di `main` la usano. In locale la build la prende dalle variabili d'ambiente
`REPERIBILE_KEYSTORE` (percorso del keystore) e `REPERIBILE_KEYSTORE_PASSWORD`; l'alias è
`reperibile`, modificabile con `REPERIBILE_KEY_ALIAS`.

L'impronta SHA-256 del certificato sta in `tools/release-certificate.sha256`: la CI la confronta
con l'APK prima di pubblicarlo, e lo script di installazione prima di installarlo.

Chi perde la chiave non può più aggiornare l'app: deve disinstallarla e rifare tutto. Conserva
una copia del keystore e della password fuori da questo computer.

## Repository F-Droid

Ogni push su `main` pubblica anche un repository F-Droid su GitHub Pages, con l'APK già firmato
con la chiave di release (vedi sopra) e la descrizione in italiano, inglese, portoghese e
spagnolo. Per aggiungerlo in F-Droid: Impostazioni, Repository, Aggiungi, e inserisci

```
https://negri.github.io/reperibile/repo
```

Per verificare la chiave dell'indice, l'impronta SHA-256 sta in `fdroid/repo-certificate.sha256`
(F-Droid la mostra all'aggiunta del repository, oppure aggiungi `?fingerprint=<impronta>` all'indirizzo).
L'impronta dell'APK resta quella di `tools/release-certificate.sha256`.

Configurazione, una sola volta:

1. Abilita GitHub Pages nel repository (Settings, Pages, Source: GitHub Actions).
2. Lancia `./tools/New-FdroidRepoKey.ps1`: crea la chiave del repository, la mette nei segreti
   `FDROID_KEYSTORE_BASE64` e `FDROID_KEYSTORE_PASSWORD` e scrive l'impronta in
   `fdroid/repo-certificate.sha256`. Fai il commit di quel file e il push su `main`.
3. Conserva keystore e password fuori da questo computer: chi li perde deve rifare il repository
   e riaggiungerlo in F-Droid.

Progetto personale, nessuna garanzia: chi lo usa lo fa a proprio rischio.

## Licenza

GNU General Public License, versione 3 o successiva (vedi `LICENSE`). Nessuna garanzia: usalo a tuo rischio.
