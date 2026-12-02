<#
.SYNOPSIS
  GAJOG TKD - Registra las tareas automáticas en el Programador de tareas de Windows
  (equivalente a cron en Windows).
.DESCRIPTION
  Mismo horario que /etc/crontab (scripts/linux/crontab.txt):
  GAJOG-Cron-Diario     todos los días a las 21:30  -> gajog-mantenimiento.bash        (30 21 * * *)
  GAJOG-Cron-Lunes      lunes a las 06:00           -> gajog-mantenimiento.bash completo (0 6 * * 1)
  GAJOG-Verificar-Salud cada 15 minutos             -> verificar-salud.ps1              (*/15 * * * *)
  El script .bash se ejecuta con el bash de Git for Windows.
  Usa -Quitar para eliminarlas y -Listar para ver su estado.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts\windows\programar-tareas.ps1
  powershell -ExecutionPolicy Bypass -File scripts\windows\programar-tareas.ps1 -Listar
  powershell -ExecutionPolicy Bypass -File scripts\windows\programar-tareas.ps1 -Quitar
#>
param(
    [switch]$Quitar,
    [switch]$Listar,
    [string]$HoraRespaldo = '21:30',
    [switch]$Demo,   # cada 2 minutos, para mostrarlo en clase
    [string]$Url = 'http://localhost:8080'
)
. "$PSScriptRoot\comun.ps1"

$nombres = @('GAJOG-Cron-Diario', 'GAJOG-Cron-Lunes', 'GAJOG-Verificar-Salud', 'GAJOG-Respaldo-BD')

if ($Listar) {
    Get-ScheduledTask -TaskName 'GAJOG-*' -ErrorAction SilentlyContinue | ForEach-Object {
        $info = $_ | Get-ScheduledTaskInfo
        [pscustomobject]@{ Tarea = $_.TaskName; Estado = $_.State; UltimaEjecucion = $info.LastRunTime;
                           Resultado = $info.LastTaskResult; Proxima = $info.NextRunTime }
    } | Format-Table -AutoSize
    exit 0
}

if ($Quitar) {
    foreach ($n in $nombres) { Unregister-ScheduledTask -TaskName $n -Confirm:$false -ErrorAction SilentlyContinue }
    Escribir-Log 'INFO' 'TAREAS eliminadas del Programador de tareas'
    exit 0
}

$ps = "$env:WINDIR\System32\WindowsPowerShell\v1.0\powershell.exe"
$ajustes = New-ScheduledTaskSettingsSet -StartWhenAvailable -DontStopIfGoingOnBatteries -AllowStartIfOnBatteries `
           -ExecutionTimeLimit (New-TimeSpan -Minutes 30)

# 1 y 2. El mismo script de cron (gajog-mantenimiento.bash) con bash de Git for Windows
$bash = @("$env:ProgramFiles\Git\bin\bash.exe", "${env:ProgramFiles(x86)}\Git\bin\bash.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
$script = (Join-Path $Proyecto 'scripts\linux\gajog-mantenimiento.bash') -replace '\\', '/'
if ($bash) {
    $accion = New-ScheduledTaskAction -Execute $bash -WorkingDirectory $Proyecto -Argument "`"$script`""
    if ($Demo) {
        $disparador = New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(1) -RepetitionInterval (New-TimeSpan -Minutes 2)
        Escribir-Log 'INFO' 'TAREA modo demostracion: GAJOG-Cron-Diario cada 2 minutos'
    } else {
        $disparador = New-ScheduledTaskTrigger -Daily -At $HoraRespaldo
    }
    Register-ScheduledTask -TaskName 'GAJOG-Cron-Diario' -Action $accion -Trigger $disparador -Settings $ajustes `
        -Description 'GAJOG TKD: respaldo diario (cron 30 21 * * *)' -Force | Out-Null
    Escribir-Log 'INFO' "TAREA registrada GAJOG-Cron-Diario (30 21 * * *) -> gajog-mantenimiento.bash"

    $accion = New-ScheduledTaskAction -Execute $bash -WorkingDirectory $Proyecto -Argument "`"$script`" completo"
    $disparador = New-ScheduledTaskTrigger -Weekly -DaysOfWeek Monday -At '06:00'
    Register-ScheduledTask -TaskName 'GAJOG-Cron-Lunes' -Action $accion -Trigger $disparador -Settings $ajustes `
        -Description 'GAJOG TKD: mantenimiento completo los lunes (cron 0 6 * * 1)' -Force | Out-Null
    Escribir-Log 'INFO' 'TAREA registrada GAJOG-Cron-Lunes (0 6 * * 1) -> gajog-mantenimiento.bash completo'
} else {
    # Sin Git Bash: respaldo con el script de PowerShell
    $accion = New-ScheduledTaskAction -Execute $ps -WorkingDirectory $Proyecto `
              -Argument "-NoProfile -ExecutionPolicy Bypass -File `"$PSScriptRoot\respaldo-bd.ps1`""
    $disparador = New-ScheduledTaskTrigger -Daily -At $HoraRespaldo
    Register-ScheduledTask -TaskName 'GAJOG-Respaldo-BD' -Action $accion -Trigger $disparador -Settings $ajustes `
        -Description 'GAJOG TKD: respaldo diario de la base de datos' -Force | Out-Null
    Escribir-Log 'INFO' "TAREA registrada GAJOG-Respaldo-BD diaria a las $HoraRespaldo"
}

# 2. Verificación de salud cada 15 minutos
$accion = New-ScheduledTaskAction -Execute $ps -WorkingDirectory $Proyecto `
          -Argument "-NoProfile -ExecutionPolicy Bypass -File `"$PSScriptRoot\verificar-salud.ps1`" -Url $Url"
$disparador = New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(1) `
              -RepetitionInterval (New-TimeSpan -Minutes 15)
Register-ScheduledTask -TaskName 'GAJOG-Verificar-Salud' -Action $accion -Trigger $disparador -Settings $ajustes `
    -Description 'GAJOG TKD: comprueba /actuator/health cada 15 minutos' -Force | Out-Null
Escribir-Log 'INFO' 'TAREA registrada GAJOG-Verificar-Salud cada 15 minutos'

Write-Host ''
Write-Host 'Listo. Para verlas: abre "Programador de tareas" de Windows o ejecuta este script con -Listar' -ForegroundColor Cyan
