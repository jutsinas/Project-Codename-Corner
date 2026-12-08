@echo off
chcp 65001 >nul
title TRASA - Nuosavas Lietuvos Zemėlapiu ir Greicio Limitu Serveris
color 0A

echo ============================================================================
echo   TRASA - NUOSAVAS SERVERIS BE JOKIU LIMITU (OSRM + OVERPASS + PLYTELES)
echo ============================================================================
echo.

where docker >nul 2>nul
if %errorlevel% neq 0 (
    color 0C
    echo [KLAIDA] Docker Desktop nerastas!
    echo Atsisiuskite ir idiekite Docker Desktop is: https://www.docker.com/products/docker-desktop/
    echo.
    pause
    exit /b 1
)

echo [1/3] Paleidziami TRASA Docker konteineriai (pirmas paleidimas atsius ~130 MB Lietuvos zemelapi)...
docker compose up -d
if %errorlevel% neq 0 (
    color 0C
    echo [KLAIDA] Nepavyko paleisti Docker konteineriu. Isitikinkite, kad Docker Desktop yra ijungtas.
    pause
    exit /b 1
)

echo.
echo [2/3] Nustatomas jusu kompiuterio vietinis IP adresas...
echo ----------------------------------------------------------------------------
for /f "tokens=2 delims=:" %%a in ('ipconfig ^| findstr /c:"IPv4"') do (
    for /f "tokens=* delims= " %%b in ("%%a") do (
        echo   Namu Wi-Fi / LAN adresas:   http://%%b:8080
    )
)
echo ----------------------------------------------------------------------------
echo   Patikrinimas naršyklėje:    http://localhost:8080/health
echo.
echo [3/3] Kaip prijungti TRASA programele telefone:
echo   1. Atidarykite TRASA programele -> Garazas -> Admin skydelis -> skirtukas "Serveris".
echo   2. Irasykite virsuje parodyta adresa (pvz. http://192.168.1.50:8080).
echo   3. Jei norite, kad serveris veiktu ir isjungus namu Wi-Fi (su mobiliaisiais duomenimis 4G/5G):
echo      pasirinkite zemiau [T] ir mes sukursime nemokama Cloudflare HTTPS nuoroda!
echo.
set /p TUNNEL="Ar paleisti nemokama Cloudflare HTTPS tuneli mobiliesiems duomenims? (T/N): "
if /i "%TUNNEL%"=="T" (
    echo.
    echo Paleidziamas Cloudflare Tunnel... Nukopijuokite zemiau pasirodysanti https://....trycloudflare.com adresa i TRASA programele!
    docker run --rm cloudflare/cloudflared:latest tunnel --url http://host.docker.internal:8080
) else (
    echo.
    echo Serveris sekmingai veikia fone! Galite uzdaryti si langa.
    pause
)
