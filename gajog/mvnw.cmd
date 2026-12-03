@REM ----------------------------------------------------------------------------
@REM GAJOG TKD - Maven Wrapper para Windows
@REM Descarga Maven (versión fijada en .mvn\wrapper\maven-wrapper.properties)
@REM la primera vez y luego lo ejecuta. Uso:  mvnw.cmd clean package
@REM ----------------------------------------------------------------------------
@echo off
setlocal
set "PROYECTO=%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "$ErrorActionPreference='Stop';" ^
  "$url = 'https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.11/apache-maven-3.9.11-bin.zip';" ^
  "$archivo = Join-Path '%PROYECTO%' '.mvn\wrapper\maven-wrapper.properties';" ^
  "if (Test-Path $archivo) { $m = [regex]::Match((Get-Content -Raw $archivo), 'distributionUrl=(\S+)'); if ($m.Success) { $url = $m.Groups[1].Value } }" ^
  "$nombre = [IO.Path]::GetFileNameWithoutExtension($url);" ^
  "$destino = Join-Path $env:USERPROFILE ('.m2\wrapper\dists\' + $nombre);" ^
  "if (-not (Test-Path (Join-Path $destino 'listo.txt'))) {" ^
  "  Write-Host ('Descargando ' + $url);" ^
  "  New-Item -ItemType Directory -Force $destino | Out-Null;" ^
  "  $zip = Join-Path $destino 'maven.zip';" ^
  "  [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12;" ^
  "  Invoke-WebRequest -UseBasicParsing $url -OutFile $zip;" ^
  "  Expand-Archive -Force $zip $destino; Remove-Item $zip;" ^
  "  Set-Content (Join-Path $destino 'listo.txt') 'ok' }" ^
  "$mvn = Get-ChildItem -Recurse -Filter mvn.cmd $destino | Select-Object -First 1;" ^
  "Set-Content (Join-Path $env:TEMP 'gajog-mvn.txt') $mvn.FullName"
if errorlevel 1 (
  echo No se pudo preparar Maven. Revisa tu conexion a internet.
  exit /b 1
)
set /p MVN_CMD=<"%TEMP%\gajog-mvn.txt"
call "%MVN_CMD%" -f "%PROYECTO%pom.xml" %*
exit /b %ERRORLEVEL%
