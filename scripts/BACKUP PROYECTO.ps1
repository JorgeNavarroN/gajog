param([switch]$Programar)
$ErrorActionPreference = 'Stop'
$Proyecto = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
if ($Programar) {
    $powershell = Join-Path $env:WINDIR 'System32\WindowsPowerShell\v1.0\powershell.exe'
    $argumentosTarea = '-NoProfile -ExecutionPolicy Bypass -File "{0}"' -f $PSCommandPath
    $accion = New-ScheduledTaskAction -Execute $powershell -Argument $argumentosTarea -WorkingDirectory $Proyecto
    $horario = New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(5) -RepetitionInterval (New-TimeSpan -Minutes 5)
    $ajustes = New-ScheduledTaskSettingsSet -StartWhenAvailable -MultipleInstances IgnoreNew
    Register-ScheduledTask -TaskName 'GAJOG BACKUP PROYECTO' -Action $accion -Trigger $horario -Settings $ajustes -Force | Out-Null
    Write-Host 'GAJOG BACKUP PROYECTO programado cada 5 minutos.'
    return
}
$carpeta = Join-Path $Proyecto 'backups\proyecto'
$logs = Join-Path $Proyecto 'logs'
New-Item -ItemType Directory -Force -Path $carpeta,$logs | Out-Null
$nombre = 'gajog_{0}_{1}.zip' -f (Get-Date -Format 'yyyyMMdd_HHmmss_fff'), [Guid]::NewGuid().ToString('N').Substring(0, 8)
$archivo = Join-Path $carpeta $nombre
$log = Join-Path $logs 'mantenimiento.log'
try {
    $tar = (Get-Command tar.exe -ErrorAction Stop).Source
    $argumentos = @('-a', '-c', '-f', $archivo,
        '--exclude=build', '--exclude=.gradle', '--exclude=bin', '--exclude=logs',
        '--exclude=backups', '--exclude=Respaldos', '--exclude=data', '--exclude=target',
        '--exclude=dist', '--exclude=*.log', '--exclude=application-local.properties',
        '--exclude=.vscode', '--exclude=.git', '--exclude=.env', '--exclude=.env.*',
        '--exclude=setenv.bat', '--exclude=setenv.sh', '-C', $Proyecto, '.')
    & $tar @argumentos
    if ($LASTEXITCODE -ne 0 -or !(Test-Path -LiteralPath $archivo) -or (Get-Item -LiteralPath $archivo).Length -eq 0) {
        throw 'No se pudo comprimir el proyecto.'
    }
    Get-ChildItem -LiteralPath $carpeta -Filter 'gajog_*.zip' |
        Sort-Object LastWriteTime -Descending | Select-Object -Skip 24 |
        Remove-Item -Force
    Add-Content -LiteralPath $log -Value "$(Get-Date -Format s) INFO RESPALDO_PROYECTO_OK archivo=$nombre"
    Get-Item -LiteralPath $archivo | Select-Object Name,Length
}
catch {
    Remove-Item -LiteralPath $archivo -ErrorAction SilentlyContinue
    Add-Content -LiteralPath $log -Value "$(Get-Date -Format s) ERROR RESPALDO_PROYECTO_FALLIDO"
    throw
}
