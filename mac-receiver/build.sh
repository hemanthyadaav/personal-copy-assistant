#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_DIR="$SCRIPT_DIR/build/PersonalCopyReceiver.app"
MACOS_DIR="$APP_DIR/Contents/MacOS"
SOURCES=(
  "$SCRIPT_DIR/Sources/FrameDecoder.swift"
  "$SCRIPT_DIR/Sources/RfcommClipboardServer.swift"
  "$SCRIPT_DIR/Sources/AppDelegate.swift"
  "$SCRIPT_DIR/Sources/main.swift"
)

mkdir -p "$MACOS_DIR"
cp "$SCRIPT_DIR/Info.plist" "$APP_DIR/Contents/Info.plist"

if [[ "${UNIVERSAL:-0}" == "1" ]]; then
  TMP_DIR="$(mktemp -d /tmp/pcr_universal.XXXXXX)"
  trap 'rm -rf "$TMP_DIR"' EXIT

  swiftc -O -target arm64-apple-macos13.0 \
    -framework AppKit -framework IOBluetooth \
    -o "$TMP_DIR/PersonalCopyReceiver-arm64" "${SOURCES[@]}"

  swiftc -O -target x86_64-apple-macos13.0 \
    -framework AppKit -framework IOBluetooth \
    -o "$TMP_DIR/PersonalCopyReceiver-x86_64" "${SOURCES[@]}"

  lipo -create \
    "$TMP_DIR/PersonalCopyReceiver-arm64" \
    "$TMP_DIR/PersonalCopyReceiver-x86_64" \
    -output "$MACOS_DIR/PersonalCopyReceiver"
else
  swiftc -O \
    -framework AppKit -framework IOBluetooth \
    -o "$MACOS_DIR/PersonalCopyReceiver" "${SOURCES[@]}"
fi

# Ad-hoc sign so macOS remembers Bluetooth privacy permission cleanly across launches
codesign --force --deep --sign - "$APP_DIR" >/dev/null 2>&1 || true

echo "Built: $APP_DIR"
file "$MACOS_DIR/PersonalCopyReceiver"
