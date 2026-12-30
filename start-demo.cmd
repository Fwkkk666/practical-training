@echo off
setlocal
cd /d "%~dp0"
if not defined WEB_PORT set "WEB_PORT=8080"
docker compose -p portfolio-class up --build -d --wait --wait-timeout 240
if errorlevel 1 (
  echo Check Docker Desktop, network access and port %WEB_PORT%.
  docker compose -p portfolio-class ps
  pause
  exit /b 1
)
echo http://127.0.0.1:%WEB_PORT%/
if not defined NO_BROWSER start "" "http://127.0.0.1:%WEB_PORT%/"
