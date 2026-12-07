[CmdletBinding()]
param(
    [ValidateRange(1,65535)]
    [int]$WebPort = 80
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$EnvFile = Join-Path $Root '.env'
$Example = Join-Path $Root '.env.example'

if (Test-Path $EnvFile) {
    throw "Le fichier .env existe déjà. Il n'a pas été modifié."
}
if (-not (Test-Path $Example)) {
    throw "Fichier .env.example introuvable : $Example"
}

function New-RandomHex([int]$Bytes) {
    $buffer = New-Object byte[] $Bytes
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($buffer) } finally { $rng.Dispose() }
    return ([BitConverter]::ToString($buffer).Replace('-', '').ToLowerInvariant())
}

function New-RandomBase64([int]$Bytes) {
    $buffer = New-Object byte[] $Bytes
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($buffer) } finally { $rng.Dispose() }
    return [Convert]::ToBase64String($buffer)
}

$content = Get-Content -Raw -Path $Example
$content = $content.Replace('WEB_PORT=80', "WEB_PORT=$WebPort")
$content = $content.Replace('POSTGRES_PASSWORD=CHANGE_ME_WITH_A_LONG_RANDOM_PASSWORD', "POSTGRES_PASSWORD=$(New-RandomHex 32)")
$content = $content.Replace('JWT_SECRET=CHANGE_ME_WITH_BASE64_RANDOM_SECRET_AT_LEAST_32_BYTES', "JWT_SECRET=$(New-RandomBase64 48)")
$bootstrapToken = New-RandomHex 32
$content = $content.Replace('ASTRA_BOOTSTRAP_TOKEN=CHANGE_ME_WITH_A_RANDOM_ONE_TIME_TOKEN', "ASTRA_BOOTSTRAP_TOKEN=$bootstrapToken")
Set-Content -Path $EnvFile -Value $content -Encoding utf8

Write-Host "Fichier .env créé avec des secrets aléatoires." -ForegroundColor Green
Write-Host "Conservez ce jeton temporaire pour créer le premier administrateur :" -ForegroundColor Yellow
Write-Host $bootstrapToken
Write-Host "Ne partagez pas le jeton et supprimez-le de l'environnement après la création du premier administrateur."
