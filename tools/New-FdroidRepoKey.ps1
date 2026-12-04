<#
.SYNOPSIS
    Crea la chiave del repository F-Droid di Reperibile e la mette nei segreti di GitHub.

.DESCRIPTION
    Il repository F-Droid ha una chiave sua, diversa da quella che firma l'APK: firma l'indice
    (l'elenco delle app), mentre l'APK resta firmato con la chiave di release. I client F-Droid
    ricordano l'impronta di questa chiave: se la perdi, devi rifare il repository e riaggiungerlo
    sul telefono.

    Lo script:
    - crea un keystore PKCS12 con una password casuale (fuori dal repository);
    - carica il keystore (base64) e la password nei segreti FDROID_KEYSTORE_BASE64 e
      FDROID_KEYSTORE_PASSWORD con gh;
    - scrive l'impronta SHA-256 del certificato in fdroid/repo-certificate.sha256, che la CI
      confronta con l'indice prima di pubblicarlo (poi basta un commit del file).

    Non sovrascrive un keystore esistente. Servono keytool (JDK) e gh autenticato.

.PARAMETER KeystorePath
    Dove salvare il keystore. Di default: ~/reperibile-fdroid-repo.p12.

.PARAMETER Repository
    Repository GitHub che riceve i segreti. Di default: negri/reperibile.

.EXAMPLE
    ./tools/New-FdroidRepoKey.ps1
#>
[CmdletBinding()]
param(
    [string] $KeystorePath = (Join-Path $HOME 'reperibile-fdroid-repo.p12'),
    [string] $Repository = 'negri/reperibile'
)
#Requires -Version 7.4

$ErrorActionPreference = 'Stop'
$alias = 'repo'

if (Test-Path $KeystorePath) {
    throw "Il keystore $KeystorePath esiste già: non lo sovrascrivo. Spostalo o scegli un altro -KeystorePath."
}

# Password casuale di 32 caratteri alfanumerici
$chars = [char[]]'abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789'
$password = -join (1..32 | ForEach-Object { $chars[[System.Security.Cryptography.RandomNumberGenerator]::GetInt32($chars.Length)] })

& keytool -genkeypair -keystore $KeystorePath -storetype PKCS12 -alias $alias `
    -keyalg RSA -keysize 4096 -validity 10000 `
    -dname 'CN=Reperibile F-Droid repository, O=Reperibile' `
    -storepass $password -keypass $password
if ($LASTEXITCODE -ne 0) { throw 'keytool non ha creato il keystore.' }

# Impronta SHA-256 del certificato, senza i due punti e in maiuscolo (formato di F-Droid)
$listing = & keytool -list -v -keystore $KeystorePath -storepass $password -alias $alias 2>&1 | Out-String
if ($listing -notmatch 'SHA256:\s*([0-9A-F:]+)') { throw "Non trovo l'impronta SHA-256 nell'output di keytool." }
$fingerprint = $Matches[1].Replace(':', '').ToUpperInvariant()

$base64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($KeystorePath))
$base64 | & gh secret set FDROID_KEYSTORE_BASE64 --repo $Repository
if ($LASTEXITCODE -ne 0) { throw 'gh non ha salvato FDROID_KEYSTORE_BASE64.' }
$password | & gh secret set FDROID_KEYSTORE_PASSWORD --repo $Repository
if ($LASTEXITCODE -ne 0) { throw 'gh non ha salvato FDROID_KEYSTORE_PASSWORD.' }

$fingerprintFile = Join-Path $PSScriptRoot '..' 'fdroid' 'repo-certificate.sha256'
Set-Content -Path $fingerprintFile -Value $fingerprint -NoNewline

Write-Host ''
Write-Host "Keystore:  $KeystorePath"
Write-Host "Password:  $password"
Write-Host "Impronta:  $fingerprint"
Write-Host ''
Write-Host 'Conserva keystore e password fuori da questo computer (per esempio nel gestore di password).'
Write-Host 'Ora fai il commit di fdroid/repo-certificate.sha256 e il push su main.'
