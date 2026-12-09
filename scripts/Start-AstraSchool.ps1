[CmdletBinding()]
param([switch]$NoBuild)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
Push-Location $Root
try {
    if (-not (Test-Path '.env')) {
        throw "Fichier .env absent. Exécutez d'abord .\scripts\Initialize-AstraSchool.ps1"
    }
    docker info *> $null
    if ($LASTEXITCODE -ne 0) {
        throw "Docker n'est pas démarré. Lancez Docker Desktop et attendez que le moteur soit prêt."
    }
    docker compose config --quiet
    if ($LASTEXITCODE -ne 0) { throw "La configuration Docker Compose est invalide." }

    if ($NoBuild) {
        docker compose up -d --no-build
    } else {
        docker compose up -d --build
    }
    if ($LASTEXITCODE -ne 0) { throw "Le démarrage des services a échoué." }

    docker compose ps
    Write-Host "Astra-School est démarré. Adresse locale : http://localhost" -ForegroundColor Green
    Write-Host "Depuis les postes du LAN : http://IP-DU-SERVEUR"
}
finally {
    Pop-Location
}
