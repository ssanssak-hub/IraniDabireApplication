@echo off
chcp 65001 >nul
cd /d "%~dp0.."
java tools\IconOptimizer.java app\app_icons --watch --state tools\.icon-optimizer-state
pause
