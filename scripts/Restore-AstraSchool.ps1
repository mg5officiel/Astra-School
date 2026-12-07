[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$BackupFile
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$BackupPath = (Resolve-Path -LiteralPath $BackupFile).Path
if (-not (Test-Path -LiteralPath $BackupPath -PathType Leaf)) { throw "Fichier de sauvegarde introuvable." }

Write-Warning "Cette opération remplace les données actuelles de la base Astra-School."
$confirmation = Read-Host "Pour continuer, tapez exactement RESTORE"
if ($confirmation -cne 'RESTORE') { throw "Restauration annulée." }

Push-Location $Root
try {
    if (-not (Test-Path '.env')) { throw "Fichier .env absent." }
    $values = @{}
    Get-Content '.env' | ForEach-Object {
        if ($_ -match '^\s*([A-Z0-9_]+)=(.*)$') { $values[$matches[1]] = $matches[2] }
    }
    $dbName = if ($values.POSTGRES_DB) { $values.POSTGRES_DB } else { 'astra_school' }
    $dbUser = if ($values.POSTGRES_USER) { $values.POSTGRES_USER } else { 'astra_school' }

    docker compose stop backend
    if ($LASTEXITCODE -ne 0) { throw "Impossible d'arrêter le backend." }
    try {
        $escapedFile = $BackupPath.Replace('"', '""')
        $command = 'docker exec -i astra-school-db pg_restore -U ' + $dbUser + ' -d ' + $dbName + ' --clean --if-exists --no-owner < "' + $escapedFile + '"'
        & $env:ComSpec /d /s /c $command
        if ($LASTEXITCODE -ne 0) { throw "pg_restore a échoué (code $LASTEXITCODE)." }
    }
    finally {
        docker compose start backend
        if ($LASTEXITCODE -ne 0) { Write-Warning "Le backend n'a pas redémarré automatiquement. Exécutez docker compose start backend." }
    }
    Write-Host "Restauration terminée. Vérifiez les journaux et les données avant de rouvrir l'application." -ForegroundColor Green
}
finally { Pop-Location }
