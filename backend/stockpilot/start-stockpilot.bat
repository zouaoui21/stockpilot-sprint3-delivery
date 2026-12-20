@echo off
REM Double-clique ici pour demarrer MySQL (Docker) puis StockPilot
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-stockpilot.ps1" %*
