@echo off
setlocal
cd /d "%~dp0"
chcp 65001 >nul
powershell.exe -NoLogo -NoProfile -File "%~dp0tools\desktop.ps1" start
if errorlevel 1 (
  pause
  exit /b 1
)
exit /b 0
