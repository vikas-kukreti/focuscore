#!/usr/bin/env bash
# Regenerates the platform icons and the vector-rendered DMG artwork.
#
# Sources of truth are the SVG files in assets/:
#   assets/icon.svg           app icon (macOS, Windows, launcher previews)
#   assets/dmg-background.svg disk image background
#
# Requires Node (npx sharp-cli) and Python 3 + Pillow. Fonts are resolved via
# FONTCONFIG_FILE if set (the CI container has no system fonts).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
GEN="$ROOT/assets/generated"
TMP="$ROOT/.build/icons"
mkdir -p "$GEN" "$TMP" "$ROOT/clients/macos/Assets" "$ROOT/clients/windows/FocusCore.WinUI"

SHARP="npx --yes sharp-cli"

render() { # input output width height
  $SHARP -i "$1" -o "$2" resize "$3" "$4" >/dev/null
}

# --- app icon raster levels -------------------------------------------------
for size in 16 32 64 128 256 512 1024; do
  render "$ROOT/assets/icon.svg" "$GEN/icon-$size.png" "$size" "$size"
done

# --- Windows .ico -----------------------------------------------------------
python3 - "$GEN" "$ROOT/clients/windows/FocusCore.WinUI/FocusCore.ico" <<'PY'
import sys
from PIL import Image

src, dest = sys.argv[1], sys.argv[2]
img = Image.open(f"{src}/icon-256.png")
img.save(
    dest,
    format="ICO",
    sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)],
)
PY

# --- macOS .icns ------------------------------------------------------------
python3 - "$GEN" "$ROOT/clients/macos/Assets/FocusCore.icns" <<'PY'
import struct
import sys

src, dest = sys.argv[1], sys.argv[2]
# Apple icon element types -> rendered pixel size.
elements = [
    (b"icp4", 16),
    (b"icp5", 32),
    (b"icp6", 64),
    (b"ic07", 128),
    (b"ic08", 256),
    (b"ic09", 512),
    (b"ic10", 1024),
    (b"ic11", 32),
    (b"ic12", 64),
    (b"ic13", 256),
    (b"ic14", 512),
]

payload = b""
for kind, size in elements:
    data = open(f"{src}/icon-{size}.png", "rb").read()
    payload += kind + struct.pack(">I", len(data) + 8) + data

with open(dest, "wb") as fh:
    fh.write(b"icns" + struct.pack(">I", len(payload) + 8) + payload)
PY

# --- DMG background (1x + 2x, combined into a HiDPI TIFF at packaging time) --
render "$ROOT/assets/dmg-background.svg" "$GEN/dmg-background.png" 640 440
render "$ROOT/assets/dmg-background.svg" "$GEN/dmg-background@2x.png" 1280 880

echo "Rendered platform assets into $GEN"
