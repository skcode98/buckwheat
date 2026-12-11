@echo off
rem Buckwheat Gradle flow wrapper (cmd / double-click). Same entry point as
rem gradle-flow.ps1 - see MASTER.md section 16. Exit code propagates.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0gradle-flow.ps1" %*
exit /b %ERRORLEVEL%
