@echo off
setlocal
chcp 65001 >nul
title KaiAssist · Push & Permissions Unlocker (Vivo / OPPO / Xiaomi)
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0Fix_Push_Notifications.ps1" %*
set "EXIT_CODE=%errorlevel%"
echo.
if not "%~1"=="" exit /b %EXIT_CODE%
pause
exit /b %EXIT_CODE%
