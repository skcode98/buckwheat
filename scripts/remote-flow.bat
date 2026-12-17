@echo off
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0remote-flow.ps1" %*
exit /b %ERRORLEVEL%
