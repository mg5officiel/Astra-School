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

    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = 'docker'
    @('exec','astra-school-db','pg_dump','-U',$dbUser,'-d',$dbName,'-Fc') | ForEach-Object { [void]$psi.ArgumentList.Add($_) }
    $psi.UseShellExecute = $false
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $process = [System.Diagnostics.Process]::Start($psi)
    try {
        $stream = [System.IO.File]::Create($file)
        try { $process.StandardOutput.BaseStream.CopyTo($stream) } finally { $stream.Dispose() }
        $stderr = $process.StandardError.ReadToEnd()
        $process.WaitForExit()
        if ($process.ExitCode -ne 0) { Remove-Item $file -Force -ErrorAction SilentlyContinue; throw "pg_dump a échoué : $stderr" }
    } finally { $process.Dispose() }

    Write-Host "Sauvegarde créée : $file" -ForegroundColor Green
    Write-Warning "Copiez cette sauvegarde sur un support distinct et sécurisé."
}
finally { Pop-Location }
