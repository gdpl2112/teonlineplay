@echo off
setlocal enabledelayedexpansion
title Madden Starter(Java)
chcp 65001

echo [%date% %time%] Starting process...

if "%~1"=="" (
    echo [cmd] No Parameters, Default Skip Compilation.
) else if "%~1"=="false" (
    echo [cmd] Skip Compilation.
) else if "%~1"=="cc" (
    echo [cmd] Only Compilation.
    call git pull
    call mvn clean compile
) else (
    echo [cmd] Start Clean And Copy-dependencies Compilation.
    echo [cmd] Delay 3s after rd /s /q libs
    echo [cmd] 3s
    timeout /t 1 /nobreak
    echo [cmd] 2s
    timeout /t 1 /nobreak
    echo [cmd] 1s
    timeout /t 1 /nobreak

    if exist libs\ (
        call rd /s /q libs
    )

    call git pull
    call mvn clean dependency:copy-dependencies -DoutputDirectory=libs compile
)

call java -Dfile.encoding=UTF-8 -cp "./target/classes;./libs/*" top.kloping.code.teonlineplay.TeonlineplayApplication --spring.profiles.active=run

endlocal

echo click any exit...
pause >nul