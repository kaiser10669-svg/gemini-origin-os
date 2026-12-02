@echo off
setlocal
chcp 65001 >nul
title OriginOS Debloat by kaiser (Vivo / iQOO)
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0Debloat_OriginOS.ps1" %*
set "EXIT_CODE=%errorlevel%"
echo.
if not "%~1"=="" exit /b %EXIT_CODE%
pause
exit /b %EXIT_CODE%
