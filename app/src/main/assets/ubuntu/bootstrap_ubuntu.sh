#!/data/data/com.termux/files/usr/bin/bash
set -e
echo "[C.A.P.I.T.A.I.N.] Preparando Ubuntu 24.04 real en Termux + PRoot..."
pkg update -y
pkg install -y proot-distro python git curl jq htop vim
proot-distro install ubuntu || true
echo "[OK] Ubuntu 24.04 instalado."
echo "Ejecuta: proot-distro login ubuntu"
echo "Dentro de Ubuntu puedes ejecutar: apt update && apt upgrade -y && apt install -y build-essential"
