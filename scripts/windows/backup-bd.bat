@echo off
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0respaldo-bd.ps1" -DiasRetencion 1
exit /b %ERRORLEVEL%
