#!/usr/bin/env bash
set -euo pipefail

# Builds com.streamforge.webos_1.0.0_all.ipk using @webos-tools/cli (ares-package)
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT_DIR="${1:-$SCRIPT_DIR/dist}"
mkdir -p "$OUT_DIR"

if ! command -v ares-package >/dev/null 2>&1; then
  echo "ares-package not found. Install with: npm install -g @webos-tools/cli"
  exit 1
fi

ares-package "$SCRIPT_DIR" -o "$OUT_DIR" --no-minify
ls -lh "$OUT_DIR"/*.ipk
