@echo off
REM GAJOG TKD - Menú de mantenimiento (doble clic para abrirlo)
cd /d "%~dp0..\.."
:menu
echo.
echo ==========================================
echo   GAJOG TKD - Mantenimiento del sistema
echo ==========================================
echo  1. Backup de la base MySQL ahora (backup-bd.bat)
echo  9. Backup de todo el proyecto ahora (backup-proyecto.bat)
echo 10. Programar backups cada 5 minutos (BD + proyecto)
echo  2. Verificar salud del sistema
echo  3. Generar archivo WAR (con pruebas)
echo  4. Programar tareas automaticas
echo  5. Ver tareas programadas
echo  6. Ver ultimas lineas del log de mantenimiento
echo  7. Ejecutar ahora el script de cron (gajog-mantenimiento.bash)
echo  8. Programar tareas en modo demostracion (cada 2 minutos)
echo  0. Salir
echo.
set /p op=Elige una opcion: 
if "%op%"=="1" call scripts\windows\backup-bd.bat
if "%op%"=="9" call scripts\windows\backup-proyecto.bat
if "%op%"=="10" call scripts\windows\programar-backups.bat
if "%op%"=="2" powershell -NoProfile -ExecutionPolicy Bypass -File scripts\windows\verificar-salud.ps1
if "%op%"=="3" powershell -NoProfile -ExecutionPolicy Bypass -File scripts\windows\generar-war.ps1
if "%op%"=="4" powershell -NoProfile -ExecutionPolicy Bypass -File scripts\windows\programar-tareas.ps1
if "%op%"=="5" powershell -NoProfile -ExecutionPolicy Bypass -File scripts\windows\programar-tareas.ps1 -Listar
if "%op%"=="6" powershell -NoProfile -Command "Get-Content logs\mantenimiento.log -Tail 20"
if "%op%"=="7" "%ProgramFiles%\Git\bin\bash.exe" scripts/linux/gajog-mantenimiento.bash
if "%op%"=="8" powershell -NoProfile -ExecutionPolicy Bypass -File scripts\windows\programar-tareas.ps1 -Demo
if "%op%"=="0" exit /b 0
goto menu
