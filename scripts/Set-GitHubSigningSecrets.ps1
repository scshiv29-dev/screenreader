param(
    [string]$Repository = 'scshiv29-dev/screenreader',
    [string]$KeystorePath = "$env:USERPROFILE\.android\debug.keystore",
    [string]$KeyAlias = 'AndroidDebugKey',
    [string]$StorePassword = $(if ($env:READER_KEYSTORE_PASSWORD) { $env:READER_KEYSTORE_PASSWORD } else { 'android' }),
    [string]$KeyPassword = $(if ($env:READER_KEY_PASSWORD) { $env:READER_KEY_PASSWORD } else { $StorePassword })
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
if ($Repository -notmatch '^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$') { throw 'Use owner/repository.' }
if (-not (Test-Path -LiteralPath $KeystorePath -PathType Leaf)) { throw 'The signing keystore was not found.' }
$expectedPath = Join-Path $PSScriptRoot '..\config\signing-certificate.sha256'
$expected = [System.IO.File]::ReadAllText($expectedPath).Trim().ToLowerInvariant()
$previousPassword = $env:READER_LOCAL_STORE_PASSWORD
try {
    $env:READER_LOCAL_STORE_PASSWORD = $StorePassword
    $report = (& keytool -list -v -keystore $KeystorePath -alias $KeyAlias -storepass:env READER_LOCAL_STORE_PASSWORD) -join "`n"
    if ($LASTEXITCODE -ne 0) { throw 'Could not verify the local signing key.' }
    $match = [regex]::Match($report, 'SHA256:\s*([0-9A-Fa-f:]+)')
    $actual = $match.Groups[1].Value.Replace(':', '').ToLowerInvariant()
    if ($actual -ne $expected) { throw 'This key does not match the existing Reader APK. No secrets were changed.' }
    $values = @{
        ANDROID_KEYSTORE_BASE64 = [Convert]::ToBase64String([System.IO.File]::ReadAllBytes($KeystorePath))
        ANDROID_KEYSTORE_PASSWORD = $StorePassword
        ANDROID_KEY_ALIAS = $KeyAlias
        ANDROID_KEY_PASSWORD = $KeyPassword
    }
    foreach ($name in $values.Keys) {
        $values[$name] | & gh secret set $name --repo $Repository
        if ($LASTEXITCODE -ne 0) { throw "Could not configure signing secret $name." }
    }
    "Signing identity verified; four signing secrets configured for $Repository."
} finally {
    $env:READER_LOCAL_STORE_PASSWORD = $previousPassword
    if (Get-Variable values -ErrorAction SilentlyContinue) { $values.Clear() }
}
