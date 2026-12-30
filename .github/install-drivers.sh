#!/bin/bash
# Installs these packages, with which Minecraft draws without a screen and a graphics card. The copy of Ubuntu's packages
# that GitHub's runners use is sometimes so slow that 23 MB take minutes. After 40 seconds this goes to Ubuntu's own server.
set -euo pipefail
[ $# -gt 0 ] || { echo "Which packages?"; exit 1; }
# Only the download, because an installation must not be cut off.
download() {
    sudo timeout 40 apt-get update && sudo timeout 40 apt-get install -y --download-only "$@"
}
if ! download "$@"; then
    echo "Too slow, so on to Ubuntu's own server."
    sudo sed -i '/azure/d' /etc/apt/apt-mirrors.txt || true
    download "$@" || true
fi
sudo apt-get install -y "$@"
