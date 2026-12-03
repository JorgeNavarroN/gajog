@echo off
REM =====================================================================
REM  GAJOG TKD - PROGRAMAR LOS BACKUPS CADA 5 MINUTOS
REM  Usa el Programador de tareas de Windows (schtasks), el equivalente a
REM  crontab en Windows. Es lo mismo que en Linux:
REM      */5 * * * *  root  backup-bd.bat
REM      */5 * * * *  root  backup-proyecto.bat
REM
REM  Uso:   programar-backups.bat            crea las tareas
REM         programar-backups.bat ver        muestra las tareas y su ultimo resultado
REM         programar-backups.bat quitar     elimina las tareas
REM =====================================================================
cd /d "%~dp0"
set "SCRIPTS=%CD%"

if /i "%1"=="ver" goto ver
if /i "%1"=="quitar" goto quitar

echo Creando tareas programadas (cada 5 minutos)...
schtasks /create /f /tn "GAJOG\Backup-BD-MySQL" /sc minute /mo 5 /tr "\"%SCRIPTS%\backup-bd.bat\""
schtasks /create /f /tn "GAJOG\Backup-Proyecto" /sc minute /mo 5 /tr "\"%SCRIPTS%\backup-proyecto.bat\""
echo.
echo Listo. Tambien puedes verlas en: Inicio ^> "Programador de tareas" ^> Biblioteca ^> GAJOG
goto ver

:ver
echo.
schtasks /query /tn "GAJOG\Backup-BD-MySQL" /v /fo list | findstr /i "Nombre TaskName Hora Next Ultimo Last Estado Status Resultado Result"
echo.
schtasks /query /tn "GAJOG\Backup-Proyecto" /v /fo list | findstr /i "Nombre TaskName Hora Next Ultimo Last Estado Status Resultado Result"
goto fin

:quitar
schtasks /delete /f /tn "GAJOG\Backup-BD-MySQL"
schtasks /delete /f /tn "GAJOG\Backup-Proyecto"
echo Tareas eliminadas.

:fin
