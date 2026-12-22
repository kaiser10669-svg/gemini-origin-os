@echo off
setlocal
chcp 65001 >nul
title KaiAssist - проверка службы жестов
set "ADB_EXE=adb.exe"
if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB_EXE=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if exist "%~dp0adb.exe" set "ADB_EXE=%~dp0adb.exe"
if not exist "%~dp0KaiAssist_Service_Check.sh" goto missing
"%ADB_EXE%" version >nul 2>nul
if errorlevel 1 goto noadb
set "ANDROID_SERIAL="
"%ADB_EXE%" get-state >nul 2>nul
if errorlevel 1 goto nodevice
echo KaiAssist  /  Проверка спецвозможностей
echo.
echo На телефоне откройте KaiAssist или страницу его службы в настройках.
echo Проверка займёт 45 секунд. Никакие настройки не меняются.
echo После старта подождите 3 секунды. Если служба уже включена,
echo нажмите «Домой», подождите 5 секунд и вернитесь в KaiAssist.
echo Если служба выключена, воспроизведите обычное ручное включение.
echo.
echo Для начала нажмите любую клавишу. Чтобы отменить, закройте окно.
pause >nul
set "REPORT=%~dp0KaiAssist-check-%RANDOM%-%RANDOM%.txt"
if exist "%REPORT%" goto failed
echo Идёт проверка. Воспроизведите сбой на телефоне.
"%ADB_EXE%" shell -T sh -s 45 < "%~dp0KaiAssist_Service_Check.sh" > "%REPORT%"
if errorlevel 1 goto failed
findstr /B /C:"end t_ms=" "%REPORT%" >nul
if errorlevel 1 goto failed
echo.
echo Готово. Перед отправкой проверьте содержимое отчёта.
echo "%REPORT%"
pause
exit /b 0
:missing
echo Распакуйте оба файла из ZIP в одну папку.
goto stop
:noadb
echo Не найден adb.exe. Поместите файлы проверки рядом с adb.exe из Android SDK Platform-Tools.
goto stop
:nodevice
echo Оставьте одно подключённое устройство с уже разрешённым ADB. Закройте эмуляторы.
goto stop
:failed
echo Проверка не завершена. Проверьте подключение, доступ к папке и наличие KaiAssist.
:stop
pause
exit /b 1
