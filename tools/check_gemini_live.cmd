@echo off
setlocal
cd /d "%~dp0"
if exist "%ProgramFiles%\PowerShell\7\pwsh.exe" (
    "%ProgramFiles%\PowerShell\7\pwsh.exe" -NoLogo -NoProfile -File "%~dp0check_gemini_live.ps1"
) else (
    powershell.exe -NoLogo -NoProfile -File "%~dp0check_gemini_live.ps1"
)
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo Gemini diagnostic did not finish. Please keep this window open.
pause
exit /b %result%
