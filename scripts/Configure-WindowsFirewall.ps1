# À exécuter dans PowerShell en tant qu'administrateur.
[CmdletBinding()]
param([ValidateRange(1,65535)][int]$WebPort = 80)

$ErrorActionPreference = 'Stop'
$ruleName = 'Astra-School-LAN-Web'
Get-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue | Remove-NetFirewallRule
New-NetFirewallRule -DisplayName $ruleName -Direction Inbound -Action Allow -Protocol TCP -LocalPort $WebPort -RemoteAddress LocalSubnet -Profile Private
Write-Host "Accès TCP $WebPort autorisé uniquement depuis le sous-réseau local (profil privé)." -ForegroundColor Green
Write-Host "N'ouvrez pas le port PostgreSQL 5432 sur le réseau."
