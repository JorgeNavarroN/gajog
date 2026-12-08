<#
.SYNOPSIS
  GAJOG TKD - Verifica que el sistema esté en línea (monitoreo externo).
.DESCRIPTION
  Consulta /actuator/health. Si no responde o no está UP deja un ERROR en
  logs\mantenimiento.log. El Programador de tareas lo ejecuta cada 15 minutos.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File despliegue\windows\verificar-salud.ps1
  powershell -ExecutionPolicy Bypass -File despliegue\windows\verificar-salud.ps1 -Url http://localhost:8080/gajog
#>
param(
    [string]$Url = 'http://localhost:8080'
)
. "$PSScriptRoot\comun.ps1"

$inicio = Get-Date
try {
    $salud = Invoke-RestMethod "$Url/actuator/health" -TimeoutSec 10
    $ms = [math]::Round(((Get-Date) - $inicio).TotalMilliseconds)
    if ($salud.status -eq 'UP') {
        Escribir-Log 'INFO' "SALUD_EXTERNA OK url=$Url tiempo=${ms}ms"
        exit 0
    }
    Escribir-Log 'ERROR' "SALUD_EXTERNA ALERTA status=$($salud.status) url=$Url"
    exit 2
}
catch {
    Escribir-Log 'ERROR' "SALUD_EXTERNA SIN_RESPUESTA url=$Url motivo=$($_.Exception.Message)"
    exit 1
}
