@echo off
chcp 65001 >nul
echo === 停止 筑塔 · BoyaOS 数据库容器 ===
cd /d "%~dp0"
docker compose stop
echo 数据库容器已停止（请手动关闭前端与后端命令行窗口）。
