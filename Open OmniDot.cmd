@echo off
powershell.exe -NoProfile -File "%~dp0scripts\open-console.ps1"
if errorlevel 1 pause
