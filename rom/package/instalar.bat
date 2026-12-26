@echo off
rem Clique duas vezes. Extraia o zip antes.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0instalar.ps1" %*
pause
