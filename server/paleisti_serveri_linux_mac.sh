#!/usr/bin/env bash
set -e

echo "============================================================================"
echo "  TRASA - NUOSAVAS SERVERIS BE JOKIŲ LIMITŲ (OSRM + OVERPASS + PLYTELĖS)"
echo "============================================================================"
echo ""

if ! command -v docker >/dev/null 2>&1; then
  echo "[KLAIDA] Docker nerastas! Įdiekite Docker iš https://docs.docker.com/get-docker/"
  exit 1
fi

echo "[1/3] Paleidžiami TRASA serverio konteineriai..."
docker compose up -d

echo ""
echo "[2/3] Jūsų kompiuterio serverio adresas:"
echo "----------------------------------------------------------------------------"
LOCAL_IP=$(hostname -I 2>/dev/null | awk '{print $1}' || ipconfig getifaddr en0 2>/dev/null || echo "127.0.0.1")
echo "  Namų Wi-Fi / LAN adresas:   http://${LOCAL_IP}:8080"
echo "  Būsenos patikra:            http://localhost:8080/health"
echo "----------------------------------------------------------------------------"
echo ""
echo "[3/3] Atidarykite TRASA programėlę -> Garažas -> Admin -> skirtukas 'Serveris'"
echo "ir įrašykite: http://${LOCAL_IP}:8080"
echo ""
read -r -p "Ar paleisti nemokamą Cloudflare HTTPS tunelį mobiliesiems duomenims (4G/5G)? (t/n): " TUNNEL
if [[ "$TUNNEL" =~ ^[TtYy]$ ]]; then
  echo "Paleidžiamas Cloudflare Tunnel... Nukopijuokite https://....trycloudflare.com adresą į TRASA programėlę:"
  docker run --rm --network host cloudflare/cloudflared:latest tunnel --url http://127.0.0.1:8080
fi
