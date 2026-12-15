#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
INSTALL_DIR="${HOME}/.local/share/KAIROPlayer"
DESKTOP_DIR="${HOME}/.local/share/applications"

mkdir -p "${INSTALL_DIR}/ui" "${DESKTOP_DIR}"
cp -f "${SCRIPT_DIR}/KAIROPlayer" "${INSTALL_DIR}/KAIROPlayer"
chmod +x "${INSTALL_DIR}/KAIROPlayer"
cp -rf "${SCRIPT_DIR}/ui/." "${INSTALL_DIR}/ui/"

cat > "${DESKTOP_DIR}/kairo-player.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=KAIRO Player
Comment=Bit-Perfect PCM & Native DSD Audio Player
Exec=${INSTALL_DIR}/KAIROPlayer %F
Terminal=false
Categories=AudioVideo;Audio;Player;
MimeType=audio/flac;audio/wav;audio/x-dsf;audio/mpeg;audio/mp4;audio/ogg;
EOF

echo "Installed KAIRO Player to ${INSTALL_DIR}"
