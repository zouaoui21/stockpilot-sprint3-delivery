@echo off
REM Lance tous les tests (unitaires + integration MySQL) dans Docker
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-stockpilot.ps1" -TestsOnly
