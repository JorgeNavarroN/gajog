@echo off
REM =====================================================================
REM  GAJOG TKD - BACKUP DE LA BASE DE DATOS MYSQL  (backup-bd.bat)
REM
REM  Usa mysqldump con las opciones vistas en clase:
REM    mysqldump --opt --events --routines --triggers --default-character-set=utf8
REM  Genera:  backups\bd\bd_taekwondo_db_AAAAMMDD_HHMMSS.sql.gz
REM  Se programa cada 5 minutos con programar-backups.bat (Programador de tareas)
REM  Resultado de cada ejecucion: logs\backup.log
REM =====================================================================
setlocal EnableDelayedExpansion

REM ---------- 1. Configuracion (cambiar si tu MySQL es distinto) ----------
set "DB_HOST=localhost"
set "DB_PORT=3306"
set "DB_USER=root"
set "DB_PASS="
set "DB_NAME=taekwondo_db"
REM Cuantos respaldos se conservan (cada 5 min -> 288 = 1 dia)
set "CONSERVAR=288"

REM Las variables de entorno DB_PASSWORD / DB_USERNAME tienen prioridad
if defined DB_PASSWORD set "DB_PASS=%DB_PASSWORD%"
if defined DB_USERNAME set "DB_USER=%DB_USERNAME%"

REM ---------- 2. Carpetas y fecha ----------
cd /d "%~dp0..\.."
set "PROYECTO=%CD%"
set "CARPETA=%PROYECTO%\backups\bd"
set "LOG=%PROYECTO%\logs\backup.log"
if not exist "%CARPETA%" mkdir "%CARPETA%"
if not exist "%PROYECTO%\logs" mkdir "%PROYECTO%\logs"
for /f %%i in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd_HHmmss"') do set "FECHA=%%i"
for /f "delims=" %%i in ('powershell -NoProfile -Command "Get-Date -Format 'yyyy-MM-dd HH:mm:ss'"') do set "AHORA=%%i"
set "ARCHIVO=%CARPETA%\bd_%DB_NAME%_%FECHA%.sql"

REM ---------- 3. Buscar mysqldump (PATH, XAMPP o MySQL Server) ----------
set "MYSQLDUMP="
where mysqldump >nul 2>&1 && set "MYSQLDUMP=mysqldump"
if not defined MYSQLDUMP if exist "C:\xampp2\mysql\bin\mysqldump.exe" set "MYSQLDUMP=C:\xampp2\mysql\bin\mysqldump.exe"
if not defined MYSQLDUMP if exist "C:\xampp\mysql\bin\mysqldump.exe" set "MYSQLDUMP=C:\xampp\mysql\bin\mysqldump.exe"
if not defined MYSQLDUMP for /d %%d in ("C:\Program Files\MySQL\MySQL Server*") do if exist "%%d\bin\mysqldump.exe" set "MYSQLDUMP=%%d\bin\mysqldump.exe"
if not defined MYSQLDUMP (
    echo %AHORA% ^| ERROR ^| backup-bd ^| No se encontro mysqldump.exe >> "%LOG%"
    echo ERROR: no se encontro mysqldump.exe
    exit /b 1
)

REM ---------- 4. Backup con mysqldump ----------
echo Respaldando la base %DB_NAME% ...
set "MYSQL_PWD=%DB_PASS%"
"%MYSQLDUMP%" --opt --events --routines --triggers --default-character-set=utf8 ^
    --host=%DB_HOST% --port=%DB_PORT% -u %DB_USER% %DB_NAME% > "%ARCHIVO%" 2>> "%LOG%"
set "CODIGO=%ERRORLEVEL%"
set "MYSQL_PWD="

if not "%CODIGO%"=="0" (
    del "%ARCHIVO%" 2>nul
    echo %AHORA% ^| ERROR ^| backup-bd ^| BACKUP_BD_FALLIDO base=%DB_NAME% codigo=%CODIGO% >> "%LOG%"
    echo ERROR: el backup fallo. Revisa logs\backup.log
    exit /b 1
)

REM ---------- 5. Comprimir el .sql en .sql.gz (GZip de PowerShell) ----------
powershell -NoProfile -Command "$i=[IO.File]::OpenRead('%ARCHIVO%'); $o=[IO.File]::Create('%ARCHIVO%.gz'); $g=New-Object IO.Compression.GZipStream($o,[IO.Compression.CompressionMode]::Compress); $i.CopyTo($g); $g.Close(); $o.Close(); $i.Close()"
if exist "%ARCHIVO%.gz" del "%ARCHIVO%"
for %%f in ("%ARCHIVO%.gz") do set "TAMANO=%%~zf"

REM ---------- 6. Conservar solo los ultimos %CONSERVAR% respaldos ----------
powershell -NoProfile -Command "Get-ChildItem '%CARPETA%' -Filter 'bd_*.sql.gz' | Sort-Object LastWriteTime -Descending | Select-Object -Skip %CONSERVAR% | Remove-Item -Force"

echo %AHORA% ^| INFO  ^| backup-bd ^| BACKUP_BD_OK archivo=bd_%DB_NAME%_%FECHA%.sql.gz bytes=!TAMANO! >> "%LOG%"
echo Listo: backups\bd\bd_%DB_NAME%_%FECHA%.sql.gz  (!TAMANO! bytes)
exit /b 0
