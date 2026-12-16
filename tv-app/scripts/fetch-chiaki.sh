#!/usr/bin/env bash
# Fetch pinned chiaki-ng (with submodules, minus the ones we do not need) into tv-app/third_party/chiaki-ng.
set -euo pipefail
REF="${CHIAKI_REF:-v1.10.1}"
DEST="$(cd "$(dirname "$0")/.." && pwd)/third_party/chiaki-ng"
if [ -f "$DEST/CMakeLists.txt" ]; then echo "chiaki-ng present"; exit 0; fi
mkdir -p "$(dirname "$DEST")"
git clone --depth 1 --branch "$REF" https://github.com/streetpea/chiaki-ng.git "$DEST"
cd "$DEST"
git submodule update --init --depth 1 third-party/nanopb third-party/jerasure third-party/gf-complete third-party/curl
echo "chiaki-ng $REF ready"
