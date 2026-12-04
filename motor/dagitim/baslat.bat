@echo off
rem LivaNsCore baslatici (Windows). Sunucu kapanirsa/cokerse 10 sn sonra otomatik yeniden acilir.
rem Ayarlar: asagidaki 3 satiri sunucunuza gore degistirin.
set JAR=server.jar
set RAM=8000M
set BASLIK=Karma Sunucusu

chcp 65001 >nul
title %BASLIK%
cd /d "%~dp0"

where java >nul 2>nul || (echo [LivaNs] HATA: Java bulunamadi. Java 21 veya ustunu kurun. & pause & exit /b 1)
if not exist "%JAR%" (echo [LivaNs] HATA: %JAR% bulunamadi. Bat dosyasindaki JAR satirini duzeltin. & pause & exit /b 1)

:basla
cls
java -Xms%RAM% -Xmx%RAM% --add-modules=jdk.incubator.vector -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -XX:+UseG1GC -XX:ParallelGCThreads=4 -XX:ConcGCThreads=1 -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=100 -XX:+UnlockExperimentalVMOptions -XX:+DisableExplicitGC -XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=15 -XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4 -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 -XX:G1RSetUpdatingPauseTimePercent=5 -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1 -Dusing.aikars.flags=https://mcflags.emc.gs -Daikars.new.flags=true -jar "%JAR%" --nogui

echo.
rem /lvn restart: oyuncular bekleme sunucusunda bekliyor, hemen yeniden ac
if exist "livans\.hizli-baslat" (
    del "livans\.hizli-baslat" >nul 2>nul
    echo [LivaNs] Yeniden baslatiliyor...
    goto basla
)
echo [LivaNs] Sunucu kapandi (%date% %time%). 10 saniye icinde yeniden acilacak.
echo [LivaNs] Tamamen kapatmak icin bu pencereyi kapatin ya da Ctrl+C basin.
timeout /t 10
goto basla
