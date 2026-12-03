@echo off
REM =====================================================================
REM  GAJOG TKD - BACKUP DE TODO EL PROYECTO (SISTEMA)  (backup-proyecto.bat)
REM
REM  Comprime la carpeta completa del sistema (codigo, plantillas, scripts,
REM  configuracion y documentacion) en:
REM      backups\proyecto\gajog_AAAAMMDD_HHMMSS.zip
REM  Se excluyen carpetas que se regeneran solas (build, .gradle, bin, logs,
REM  backups, data). Se programa cada 5 minutos con programar-backups.bat.
REM  Resultado de cada ejecucion: logs\backup.log
REM =====================================================================
setlocal EnableDelayedExpansion

REM Cuantos backups del proyecto se conservan (cada 5 min -> 24 = 2 horas)
set "CONSERVAR=24"

cd /d "%~dp0..\.."
set "PROYECTO=%CD%"
set "CARPETA=%PROYECTO%\backups\proyecto"
set "LOG=%PROYECTO%\logs\backup.log"
if not exist "%CARPETA%" mkdir "%CARPETA%"
if not exist "%PROYECTO%\logs" mkdir "%PROYECTO%\logs"
for /f %%i in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd_HHmmss"') do set "FECHA=%%i"
for /f "delims=" %%i in ('powershell -NoProfile -Command "Get-Date -Format 'yyyy-MM-dd HH:mm:ss'"') do set "AHORA=%%i"
set "ARCHIVO=%CARPETA%\gajog_%FECHA%.zip"

echo Respaldando el proyecto completo ...
REM tar.exe viene incluido en Windows 10/11 (-a = formato segun la extension .zip)
tar -a -c -f "%ARCHIVO%" ^
    --exclude=build --exclude=.gradle --exclude=bin --exclude=logs ^
    --exclude=backups --exclude=data --exclude=target --exclude=dist ^
    --exclude=*.log --exclude=application-local.properties --exclude=.vscode --exclude=.git --exclude=.env --exclude=.env.* --exclude=setenv.bat --exclude=setenv.sh ^
    -C "%PROYECTO%" .
set "CODIGO=%ERRORLEVEL%"

if not "%CODIGO%"=="0" (
    del "%ARCHIVO%" 2>nul
    echo %AHORA% ^| ERROR ^| backup-proyecto ^| BACKUP_PROYECTO_FALLIDO codigo=%CODIGO% >> "%LOG%"
    echo ERROR: el backup del proyecto fallo. Revisa logs\backup.log
    exit /b 1
)

for %%f in ("%ARCHIVO%") do set "TAMANO=%%~zf"
powershell -NoProfile -Command "Get-ChildItem '%CARPETA%' -Filter 'gajog_*.zip' | Sort-Object LastWriteTime -Descending | Select-Object -Skip %CONSERVAR% | Remove-Item -Force"

echo %AHORA% ^| INFO  ^| backup-proyecto ^| BACKUP_PROYECTO_OK archivo=gajog_%FECHA%.zip bytes=!TAMANO! >> "%LOG%"
echo Listo: backups\proyecto\gajog_%FECHA%.zip  (!TAMANO! bytes)
exit /b 0
