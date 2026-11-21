<#
.SYNOPSIS
    Installa Reperibile sul telefono collegato via ADB e concede tutti i permessi.

.DESCRIPTION
    Prima di tutto controlla che l'APK sia firmato con il certificato definitivo, la cui
    impronta SHA-256 sta in tools/release-certificate.sha256; altrimenti si ferma.

    Poi installa (o aggiorna) l'APK e, sempre via ADB:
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
    Scarica l'APK dell'ultima build riuscita di un push su main in GitHub Actions (mai quella
    di un pull request). Serve gh autenticato.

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

function Get-ApkCertificateSha256 {
    # Impronta SHA-256 del certificato di firma, letta dal blocco di firma APK (schema v3.1, v3 o v2).
    # Qui non si verifica la firma: lo fa Android all'installazione, e rifiuta un APK la cui firma
    # non corrisponde al certificato dichiarato.
    param([string] $Path)

    $bytes = [IO.File]::ReadAllBytes($Path)

    # Fine della directory centrale dello zip (EOCD), cercata a ritroso: il commento può essere lungo fino a 64 KiB
    $eocd = -1
    $lowest = [Math]::Max(0, $bytes.Length - 22 - 65535)
    for ($i = $bytes.Length - 22; $i -ge $lowest; $i--) {
        if ([BitConverter]::ToUInt32($bytes, $i) -eq 0x06054b50) {
            $eocd = $i
            break
        }
    }
    if ($eocd -lt 0) {
        throw "$Path non è un file zip valido."
    }
    [long] $centralDirectory = [BitConverter]::ToUInt32($bytes, $eocd + 16)

    # Il blocco di firma sta subito prima della directory centrale e finisce con "APK Sig Block 42"
    if ($centralDirectory -lt 32 -or
        [Text.Encoding]::ASCII.GetString($bytes, $centralDirectory - 16, 16) -ne 'APK Sig Block 42') {
        throw "$Path non ha un blocco di firma APK (schema v2 o successivo)."
    }
    [long] $blockSize = [BitConverter]::ToUInt64($bytes, $centralDirectory - 24)
    [long] $position = $centralDirectory - $blockSize
    [long] $pairsEnd = $centralDirectory - 24

    # Coppie id-valore, ognuna preceduta dalla sua lunghezza a 64 bit
    $values = @{}
    while ($position -lt $pairsEnd) {
        [long] $pairLength = [BitConverter]::ToUInt64($bytes, $position)
        $id = '{0:x8}' -f [BitConverter]::ToUInt32($bytes, $position + 8)
        $values[$id] = $position + 12
        $position += 8 + $pairLength
    }

    foreach ($scheme in '1b93ad61', 'f05368c0', '7109871a') {
        if (-not $values.ContainsKey($scheme)) { continue }
        # Firmatari > primo firmatario > dati firmati > digest (saltati) > certificati > primo certificato
        [long] $p = $values[$scheme] + 12
        $p += 4 + [BitConverter]::ToUInt32($bytes, $p)
        $p += 4
        [long] $certificateLength = [BitConverter]::ToUInt32($bytes, $p)
        $p += 4
        $sha256 = [Security.Cryptography.SHA256]::Create()
        try {
            $hash = $sha256.ComputeHash($bytes, [int] $p, [int] $certificateLength)
        }
        finally {
            $sha256.Dispose()
        }
        return [Convert]::ToHexString($hash).ToLowerInvariant()
    }
    throw "$Path non contiene firme v2 o v3."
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
    # Solo i push: un pull request da un fork con un ramo chiamato "main" passerebbe il filtro --branch
    $runId = gh run list --repo $repository --workflow build.yml --branch main --event push --status success --limit 1 --json databaseId --jq '.[0].databaseId'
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

# ---- Firma ----
$expectedCertificate = (Get-Content (Join-Path $PSScriptRoot 'release-certificate.sha256') -Raw).Trim().ToLowerInvariant()
$actualCertificate = Get-ApkCertificateSha256 $ApkPath
if ($actualCertificate -ne $expectedCertificate) {
    throw "L'APK non è firmato con il certificato definitivo (atteso $expectedCertificate, trovato $actualCertificate). Non lo installo."
}
Write-Host "Certificato di firma: $actualCertificate (quello atteso)"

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
