#!/bin/bash

echo "[$(date '+%Y-%m-%d %H:%M:%S')] Starting process..."

if [ -z "$1" ]; then
    echo "[cmd] No Parameters, Default Skip Compilation."
elif [ "$1" = "false" ]; then
    echo "[cmd] Skip Compilation."
elif [ "$1" = "cc" ]; then
    echo "[cmd] Only Compilation."
    git pull
    mvn clean compile
else
    echo "[cmd] Start Clean And Copy-dependencies Compilation."
    echo "[cmd] Delay 3s after rm -rf libs"
    echo "[cmd] 3s"
    sleep 1
    echo "[cmd] 2s"
    sleep 1
    echo "[cmd] 1s"
    sleep 1

    if [ -d libs ]; then
        rm -rf libs
    fi

    git pull
    mvn clean dependency:copy-dependencies -DoutputDirectory=libs compile
fi

java -Dfile.encoding=UTF-8 -cp "./target/classes:./libs/*" top.kloping.code.teonlineplay.TeonlineplayApplication --spring.profiles.active=run
