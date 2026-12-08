<#
.SYNOPSIS
  GAJOG TKD - Compila, prueba y genera el archivo gajog.war.
.DESCRIPTION
  1. Usa el JDK 25 para ejecutar Gradle (si está instalado).
  2. Ejecuta las pruebas unitarias; si alguna falla, NO genera el WAR.
  3. Genera build\libs\gajog.war y una copia fechada en dist\ con su SHA-256.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File despliegue\windows\generar-war.ps1
  powershell -ExecutionPolicy Bypass -File despliegue\windows\generar-war.ps1 -Maven
#>
param(
    [switch]$Maven,       # usar Maven (mvnw.cmd) en lugar de Gradle
    [switch]$SinPruebas   # solo para emergencias
)
. "$PSScriptRoot\comun.ps1"
Set-Location $Proyecto

$jdk25 = Get-ChildItem 'C:\Program Files\Eclipse Adoptium\jdk-25*' -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
if ($jdk25) { $env:JAVA_HOME = $jdk25.FullName; Escribir-Log 'INFO' "BUILD usando JAVA_HOME=$($jdk25.FullName)" }

$inicio = Get-Date
Escribir-Log 'INFO' ("BUILD iniciado con " + ($(if ($Maven) { 'Maven' } else { 'Gradle' })))
$ErrorActionPreference = 'Continue'
if ($Maven) {
    $tareas = if ($SinPruebas) { @('clean', 'package', '-DskipTests') } else { @('clean', 'package') }
    & "$Proyecto\mvnw.cmd" @tareas
    $war = Join-Path $Proyecto 'target\gajog.war'
} else {
    $tareas = if ($SinPruebas) { @('clean', 'bootWar') } else { @('clean', 'test', 'bootWar') }
    & "$Proyecto\gradlew.bat" @tareas
    $war = Join-Path $Proyecto 'build\libs\gajog.war'
}
$codigo = $LASTEXITCODE
$ErrorActionPreference = 'Stop'

if ($codigo -ne 0 -or -not (Test-Path $war)) {
    Escribir-Log 'ERROR' "BUILD_FALLIDO codigo=$codigo (revisa las pruebas en build\reports\tests\test\index.html)"
    exit 1
}

$dist = Join-Path $Proyecto 'dist'
New-Item -ItemType Directory -Force $dist | Out-Null
$copia = Join-Path $dist ("gajog_{0}.war" -f (Get-Date -Format 'yyyyMMdd_HHmm'))
Copy-Item $war $copia
$hash = (Get-FileHash $copia -Algorithm SHA256).Hash
Set-Content "$copia.sha256" "$hash  $(Split-Path $copia -Leaf)"
$mb = [math]::Round((Get-Item $war).Length / 1MB, 1)
$seg = [math]::Round(((Get-Date) - $inicio).TotalSeconds)
Escribir-Log 'INFO' "BUILD_OK war=$war tamano=${mb}MB copia=$(Split-Path $copia -Leaf) duracion=${seg}s"
Escribir-Log 'INFO' "SHA-256 $hash"
