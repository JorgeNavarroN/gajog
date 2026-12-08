<#
.SYNOPSIS
  GAJOG TKD - Despliega gajog.war en Apache Tomcat 11.
.DESCRIPTION
  1. Detiene Tomcat.  2. Guarda el WAR anterior en webapps-respaldo\ (para volver atrás).
  3. Copia el WAR nuevo.  4. Inicia Tomcat.  5. Comprueba /gajog/actuator/health.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File despliegue\windows\desplegar-tomcat.ps1 -Tomcat "C:\tomcat\apache-tomcat-11.0.15"
#>
param(
    [Parameter(Mandatory = $true)][string]$Tomcat,
    [string]$War = '',
    [int]$Puerto = 8080
)
. "$PSScriptRoot\comun.ps1"

if (-not $War) { $War = Join-Path $Proyecto 'build\libs\gajog.war' }
if (-not (Test-Path $War)) { Escribir-Log 'ERROR' "DESPLIEGUE no existe $War. Ejecuta primero generar-war.ps1"; exit 1 }
$bin = Join-Path $Tomcat 'bin'
$webapps = Join-Path $Tomcat 'webapps'
if (-not (Test-Path (Join-Path $bin 'catalina.bat'))) { Escribir-Log 'ERROR' "DESPLIEGUE $Tomcat no es una carpeta de Tomcat"; exit 1 }
$env:CATALINA_HOME = $Tomcat

Escribir-Log 'INFO' "DESPLIEGUE iniciado tomcat=$Tomcat"
$ErrorActionPreference = 'Continue'
& (Join-Path $bin 'shutdown.bat') 2>$null | Out-Null
$ErrorActionPreference = 'Stop'
Start-Sleep -Seconds 5

# Respaldo del WAR anterior (rollback)
$respaldo = Join-Path $Tomcat 'webapps-respaldo'
New-Item -ItemType Directory -Force $respaldo | Out-Null
$anterior = Join-Path $webapps 'gajog.war'
if (Test-Path $anterior) {
    Copy-Item $anterior (Join-Path $respaldo ("gajog_{0}.war" -f (Get-Date -Format 'yyyyMMdd_HHmm')))
    Remove-Item $anterior
}
$carpetaExpandida = Join-Path $webapps 'gajog'
if (Test-Path $carpetaExpandida) { Remove-Item $carpetaExpandida -Recurse -Force }

Copy-Item $War $anterior
Escribir-Log 'INFO' "DESPLIEGUE copiado $(Split-Path $War -Leaf) a $webapps"
Start-Process -FilePath (Join-Path $bin 'startup.bat') -WorkingDirectory $bin

# Espera hasta 120 s a que la aplicación responda
$url = "http://localhost:$Puerto/gajog/actuator/health"
for ($i = 0; $i -lt 24; $i++) {
    Start-Sleep -Seconds 5
    try {
        $salud = Invoke-RestMethod $url -TimeoutSec 5
        if ($salud.status -eq 'UP') { Escribir-Log 'INFO' "DESPLIEGUE_OK $url status=UP"; exit 0 }
    } catch { }
}
Escribir-Log 'ERROR' "DESPLIEGUE_FALLIDO la aplicación no respondió en $url. Revisa $Tomcat\logs\catalina.*.log"
exit 1
