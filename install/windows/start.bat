@echo off
chcp 65001 >nul
title Android TV Kit
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0..\..\toolkit\unbloat.ps1"
if errorlevel 1 pause
