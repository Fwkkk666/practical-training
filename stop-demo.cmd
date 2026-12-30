@echo off
setlocal
cd /d "%~dp0"
docker compose -p portfolio-class stop
if errorlevel 1 pause
