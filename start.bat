@echo off
chcp 65001 >nul
echo === 启动 筑塔 · BoyaOS 本地备考工作台 ===
cd /d "%~dp0"

echo [1/3] 启动 PostgreSQL 16 容器 (端口 5433)...
docker compose up -d
if errorlevel 1 (
    echo [错误] Docker 启动失败，请确认 Docker Desktop 正在运行。
    pause
    exit /b 1
)

echo [2/3] 启动 Spring Boot 后端 (端口 8080)...
start "BoyaOS Backend (8080)" cmd /k "cd /d %~dp0backend && mvn spring-boot:run"

echo [3/3] 启动 Vue 3 前端 (端口 5173)...
start "BoyaOS Frontend (5173)" cmd /k "cd /d %~dp0frontend && pnpm dev"

echo.
echo 已在后台窗口启动前后端！等待数秒后浏览器访问：
echo   http://localhost:5173
start "" "http://localhost:5173"
