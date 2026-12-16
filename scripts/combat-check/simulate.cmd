@echo off
setlocal
"%~dp0semion-simulator.exe" --catalog "%~dp0catalog" %*
exit /b %errorlevel%
