@echo off
setlocal
cd /d "%~dp0.."

if "%DISCORD_BOT_TOKEN%"=="" (
    if not exist "discord-bot\bot_token.txt" (
        echo.
        echo [Arhym Discord Bot] No bot token found.
        echo Set DISCORD_BOT_TOKEN or paste your Discord bot token into:
        echo   %~dp0bot_token.txt
        echo.
        pause
        exit /b 1
    )
)

set "BOT_EXE=%~dp0build\install\discord-bot\bin\discord-bot.bat"
if exist "%BOT_EXE%" (
    call "%BOT_EXE%"
) else (
    if "%JAVA_HOME%"=="" set "JAVA_HOME=C:\Users\Candy\.jdks\jbr-21.0.11"
    call gradlew.bat :discord-bot:run --no-daemon
)
