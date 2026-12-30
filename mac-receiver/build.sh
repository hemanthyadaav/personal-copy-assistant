#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_DIR="$SCRIPT_DIR/build/PersonalCopyReceiver.app"
MACOS_DIR="$APP_DIR/Contents/MacOS"

mkdir -p "$MACOS_DIR"
cp "$SCRIPT_DIR/Info.plist" "$APP_DIR/Contents/Info.plist"

swiftc \
  -O \
  -framework AppKit \
  -framework IOBluetooth \
  -o "$MACOS_DIR/PersonalCopyReceiver" \
  "$SCRIPT_DIR/Sources/FrameDecoder.swift" \
  "$SCRIPT_DIR/Sources/RfcommClipboardServer.swift" \
  "$SCRIPT_DIR/Sources/AppDelegate.swift" \
  "$SCRIPT_DIR/Sources/main.swift"

# Ad-hoc sign so macOS remembers Bluetooth privacy permission cleanly across launches
codesign --force --deep --sign - "$APP_DIR" >/dev/null 2>&1 || true

echo "Built: $APP_DIR"
