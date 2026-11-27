@echo off
REM ============================================================
REM 秒杀系统本地构建脚本
REM 用法：双击或在命令行执行 build.bat
REM ============================================================

cd /d "%~dp0"

echo Starting Maven build...
call mvn clean package -DskipTests

if %ERRORLEVEL% NEQ 0 (
    echo.
    echo [FAILED] Build exit code: %ERRORLEVEL%
    exit /b %ERRORLEVEL%
)

echo.
echo [OK] Build finished. Jar is under target\
