@echo off
chcp 65001 >nul
cd /d "%~dp0"
if not exist "backups" mkdir "backups"
for /f "tokens=1-3 delims=/- " %%a in ('date /t') do set D=%%a%%b%%c
for /f "tokens=1-2 delims=: " %%a in ('time /t') do set T=%%a%%b
set FILE=backups\kaoyan_os_%D%_%T%.sql
echo 正在导出 PostgreSQL 备份到 %FILE% ...
docker exec kaoyan-11408-pg pg_dump -U kaoyan -d kaoyan_os > "%FILE%"
if errorlevel 1 (
    echo [错误] 备份失败，请确认 kaoyan-11408-pg 容器正在运行。
    pause
    exit /b 1
)
echo 备份成功: %FILE%
pause
