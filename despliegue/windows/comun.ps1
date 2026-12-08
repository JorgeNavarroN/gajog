# =====================================================================
# GAJOG TKD - Funciones comunes de los scripts de mantenimiento
# (se carga con:  . "$PSScriptRoot\comun.ps1")
# =====================================================================
$ErrorActionPreference = 'Stop'
$Proyecto = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$CarpetaLogs = Join-Path $Proyecto 'logs'
New-Item -ItemType Directory -Force $CarpetaLogs | Out-Null
$LogMantenimiento = Join-Path $CarpetaLogs 'mantenimiento.log'

# Escribe en pantalla y en logs/mantenimiento.log con el mismo formato de la app
function Escribir-Log([string]$Nivel, [string]$Mensaje) {
    $linea = '{0} | {1,-5} | script | {2} | {3}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss.fff'), $Nivel, $env:USERNAME, $Mensaje
    Add-Content -Path $LogMantenimiento -Value $linea -Encoding UTF8
    switch ($Nivel) {
        'ERROR' { Write-Host $linea -ForegroundColor Red }
        'WARN'  { Write-Host $linea -ForegroundColor Yellow }
        default { Write-Host $linea -ForegroundColor Green }
    }
}
