<#
.SYNOPSIS
    Installa Reperibile sul telefono collegato via ADB e concede tutti i permessi.

.DESCRIPTION
    Installa (o aggiorna) l'APK e, sempre via ADB:
    - concede rubrica, stato del telefono e registro chiamate;
    - assegna il ruolo di filtro delle chiamate;
    - abilita l'accesso alle notifiche e al Non disturbare;
    - toglie l'app dall'ottimizzazione della batteria;
    - apre l'app.

    Via ADB non scattano le "impostazioni con limitazioni" che Android impone alle app
    installate fuori dal Play Store.

    Alla fine ricorda di spegnere il debug USB: diverse app bancarie si rifiutano di aprire
    con le opzioni sviluppatore attive.

.PARAMETER ApkPath
    Percorso dell'APK. Se assente, usa la build locale (app/build/outputs/apk/release).

.PARAMETER FromGitHub
    Scarica l'APK dell'ultima build riuscita su GitHub Actions. Serve gh autenticato.

.PARAMETER DisableUsbDebugging
    Alla fine spegne il debug USB (la connessione ADB cade, ed è normale).

.EXAMPLE
    ./tools/Install-Reperibile.ps1 -FromGitHub -DisableUsbDebugging

.EXAMPLE
    ./tools/Install-Reperibile.ps1 -ApkPath ~/Downloads/app-release.apk
#>
[CmdletBinding()]
param(
    [string] $ApkPath,
    [switch] $FromGitHub,
    [switch] $DisableUsbDebugging
)
#Requires -Version 7.4

$ErrorActionPreference = 'Stop'
$package = 'io.github.negri.reperibile'
$repository = 'negri/reperibile'

function Invoke-Adb {
    # Esegue adb e si ferma se fallisce
    $output = & adb @args 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "adb $($args -join ' ') è fallito: $output"
    }
    $output
}

function Invoke-AdbOptional {
    # Passo non essenziale: in caso di errore avvisa e prosegue
    param([string] $Description)
    $output = & adb @args 2>&1
    if ($LASTEXITCODE -ne 0) {
        Write-Warning "$Description non riuscito: $output"
    }
    else {
        Write-Host "  $Description"
    }
}

if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    throw 'adb non trovato nel PATH. Installa gli Android Platform Tools (winget install Google.PlatformTools).'
}

# ---- Trova l'APK ----
if ($FromGitHub) {
    if (-not (Get-Command gh -ErrorAction SilentlyContinue)) {
        throw 'gh non trovato nel PATH. Installa GitHub CLI (winget install GitHub.cli) ed esegui gh auth login.'
    }
    $runId = gh run list --repo $repository --workflow build.yml --branch main --status success --limit 1 --json databaseId --jq '.[0].databaseId'
    if (-not $runId) {
        throw "Nessuna build riuscita trovata su $repository."
    }
    $downloadDir = Join-Path ([IO.Path]::GetTempPath()) "reperibile-$runId"
    Remove-Item $downloadDir -Recurse -Force -ErrorAction SilentlyContinue
    gh run download $runId --repo $repository --name reperibile-apk --dir $downloadDir
    if ($LASTEXITCODE -ne 0) {
        throw "Download dell'APK della build $runId non riuscito."
    }
    $ApkPath = (Get-ChildItem $downloadDir -Filter '*.apk' | Select-Object -First 1).FullName
}
elseif (-not $ApkPath) {
    $ApkPath = Join-Path $PSScriptRoot '..' 'app' 'build' 'outputs' 'apk' 'release' 'app-release.apk'
}

if (-not $ApkPath -or -not (Test-Path $ApkPath)) {
    throw "APK non trovato: $ApkPath"
}
Write-Host "APK: $ApkPath"

# ---- Telefono ----
$state = (& adb get-state 2>&1) -join ' '
if ($state -ne 'device') {
    throw "Nessun telefono pronto (adb get-state: $state). Collega il cavo, attiva il debug USB e autorizza questo computer."
}

Write-Host 'Installazione...'
Invoke-Adb install -r -g $ApkPath | Out-Null

Write-Host 'Permessi:'
foreach ($permission in 'READ_CONTACTS', 'READ_PHONE_STATE', 'READ_CALL_LOG') {
    Invoke-AdbOptional "permesso $permission" shell pm grant $package "android.permission.$permission"
}
Invoke-AdbOptional 'impostazioni con limitazioni consentite' shell appops set $package ACCESS_RESTRICTED_SETTINGS allow
Invoke-AdbOptional 'ruolo di filtro delle chiamate' shell cmd role add-role-holder android.app.role.CALL_SCREENING $package
Invoke-AdbOptional 'accesso alle notifiche' shell cmd notification allow_listener "$package/$package.PriorityNotificationListener"
Invoke-AdbOptional 'accesso al Non disturbare' shell cmd notification allow_dnd $package
Invoke-AdbOptional 'esclusione dall''ottimizzazione della batteria' shell dumpsys deviceidle whitelist "+$package"

Invoke-AdbOptional 'app aperta' shell am start -n "$package/.MainActivity"

Write-Host ''
Write-Host 'Fatto. Nell''app controlla che tutti i permessi risultino concessi.'
Write-Host 'Aggiungi il riquadro "Pausa Reperibile" alle Impostazioni rapide.'

if ($DisableUsbDebugging) {
    Write-Host 'Spengo il debug USB (la connessione ADB cadrà).'
    & adb shell settings put global adb_enabled 0 2>&1 | Out-Null
}
else {
    Write-Warning 'Ricordati di spegnere il debug USB (e le opzioni sviluppatore) prima di usare le app bancarie.'
}
