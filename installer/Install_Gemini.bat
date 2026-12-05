@echo off
setlocal
chcp 65001 >nul
title Установка Gemini by kaiser (Vivo / iQOO OriginOS)

if exist "%~dp0Setup_Gemini_OriginOS.bat" (
    call "%~dp0Setup_Gemini_OriginOS.bat" -Mode FullSetup
    pause
    exit /b %ERRORLEVEL%
)

echo [ОШИБКА] Не найден Setup_Gemini_OriginOS.bat рядом с Install_Gemini.bat!
pause
exit /b 1
