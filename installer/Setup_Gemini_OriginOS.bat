@echo off
setlocal
chcp 65001 >nul
title Gemini by kaiser — Мастер настройки OriginOS (Vivo / iQOO)

set "SCRIPT_PS1=%~dp0Setup_Gemini_OriginOS.ps1"
if exist "%SCRIPT_PS1%" goto run_ps

echo [KAI Studio] Локальный Setup_Gemini_OriginOS.ps1 не найден рядом.
echo Загружаем актуальный модуль мастера с https://kaistudio.ru/dl/Setup_Gemini_OriginOS.ps1 ...
set "WORK_DIR=%TEMP%\GeminiByKaiserSetup"
if not exist "%WORK_DIR%" mkdir "%WORK_DIR%"
set "SCRIPT_PS1=%WORK_DIR%\Setup_Gemini_OriginOS.ps1"

powershell -NoProfile -ExecutionPolicy Bypass -Command "[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -UseBasicParsing -Uri 'https://kaistudio.ru/dl/Setup_Gemini_OriginOS.ps1' -OutFile '%SCRIPT_PS1%'"
if errorlevel 1 (
    echo.
    echo [ОШИБКА] Не удалось скачать Setup_Gemini_OriginOS.ps1 с kaistudio.ru.
    echo Проверьте подключение к интернету или скачайте полный архив с GitHub:
    echo https://github.com/kaiser10669-svg/gemini-origin-os
    echo.
    pause
    exit /b 1
)

:run_ps
powershell -NoProfile -ExecutionPolicy Bypass -File "%SCRIPT_PS1%" %*
set "EXIT_CODE=%ERRORLEVEL%"
if not "%EXIT_CODE%"=="0" (
    echo.
    echo Мастер завершился с кодом %EXIT_CODE%.
    pause
)
exit /b %EXIT_CODE%
