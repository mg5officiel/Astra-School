[CmdletBinding()]
param([string]$BackupDirectory = '.\backups')

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
Push-Location $Root
try {
    if (-not (Test-Path '.env')) { throw "Fichier .env absent." }
    docker info *> $null
    if ($LASTEXITCODE -ne 0) { throw "Docker Desktop n'est pas démarré." }

    $values = @{}
    Get-Content '.env' | ForEach-Object {
        if ($_ -match '^\s*([A-Z0-9_]+)=(.*)$') { $values[$matches[1]] = $matches[2] }
    }
    $dbName = if ($values.POSTGRES_DB) { $values.POSTGRES_DB } else { 'astra_school' }
    $dbUser = if ($values.POSTGRES_USER) { $values.POSTGRES_USER } else { 'astra_school' }

    $destination = Join-Path $Root $BackupDirectory
    New-Item -ItemType Directory -Force -Path $destination | Out-Null
    $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
    $file = Join-Path $destination "astra-school-$stamp.dump"

    # cmd.exe redirige le flux binaire sans conversion en texte PowerShell.
    $escapedFile = $file.Replace('"', '""')
    $command = 'docker exec astra-school-db pg_dump -U ' + $dbUser + ' -d ' + $dbName + ' -Fc > "' + $escapedFile + '"'
    & $env:ComSpec /d /s /c $command
    if ($LASTEXITCODE -ne 0) {
        Remove-Item $file -Force -ErrorAction SilentlyContinue
        throw "pg_dump a échoué (code $LASTEXITCODE). Consultez les journaux Docker."
    }
    if ((Get-Item $file).Length -eq 0) {
        Remove-Item $file -Force
        throw 'La sauvegarde générée est vide.'
    }

    Write-Host "Sauvegarde créée : $file" -ForegroundColor Green
    Write-Warning "Copiez cette sauvegarde sur un support distinct et sécurisé."
}
finally { Pop-Location }
