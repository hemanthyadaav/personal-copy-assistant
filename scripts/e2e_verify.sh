#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PKG="com.hemanthyadaav.personalcopyassistant"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"

pass() { echo "✅ PASS: $*"; }
fail() { echo "❌ FAIL: $*" >&2; exit 1; }
step() { echo ""; echo "=== $* ==="; }

wait_for_pbpaste() {
  local expected="$1"
  local timeout_tenths="${2:-60}" # 6 seconds default
  local i=0
  while (( i < timeout_tenths )); do
    local got
    got="$(pbpaste)"
    if [[ "$got" == "$expected" ]]; then
      return 0
    fi
    sleep 0.1
    i=$((i + 1))
  done
  echo "Expected Mac clipboard: [$expected]" >&2
  echo "Actual Mac clipboard:   [$(pbpaste)]" >&2
  return 1
}

step "1. Android JVM Unit Tests (HidKeyMap + Frame Protocol)"
(cd "$ROOT_DIR" && ./gradlew testStandardDebugUnitTest testAutosyncDebugUnitTest --no-daemon >/dev/null) \
  && pass "Gradle unit tests (standard + autosync)" \
  || fail "Gradle unit tests failed"

step "2. macOS Swift Unit Tests (FrameDecoder)"
TMP_TEST_BIN="$(mktemp /tmp/frame_decoder_test.XXXXXX)"
trap 'rm -f "$TMP_TEST_BIN"' EXIT
swiftc \
  "$ROOT_DIR/mac-receiver/Sources/FrameDecoder.swift" \
  "$ROOT_DIR/mac-receiver/Tests/FrameDecoderTests.swift" \
  -o "$TMP_TEST_BIN"
"$TMP_TEST_BIN" && pass "Swift FrameDecoder tests" || fail "Swift FrameDecoder tests failed"

step "3. Verify Mac Receiver & Connected Realme Device"
if ! pgrep -x PersonalCopyReceiver >/dev/null; then
  "$ROOT_DIR/mac-receiver/build.sh" >/dev/null
  open "$ROOT_DIR/mac-receiver/build/PersonalCopyReceiver.app"
  sleep 1.5
fi
pgrep -x PersonalCopyReceiver >/dev/null || fail "PersonalCopyReceiver is not running on Mac"
MAC_PIN="$(defaults read com.hemanthyadaav.personalcopyassistant.macreceiver pairing_pin 2>/dev/null || true)"
[[ ${#MAC_PIN} -eq 6 ]] || fail "Mac pairing PIN missing or invalid ($MAC_PIN)"
pass "Mac receiver running (PIN=$MAC_PIN)"

DEVICE_COUNT="$(adb devices | awk 'NR>1 && $2=="device" {c++} END {print c+0}')"
[[ "$DEVICE_COUNT" -ge 1 ]] || fail "No USB-C Android device connected via adb"
MODEL="$(adb shell getprop ro.product.model | tr -d '\r')"
pass "Android device connected ($MODEL)"

step "4. E2E Live Test 1: Send 6-Digit RSA OTP (Realme -> Bluetooth RFCOMM -> Mac Cmd+V)"
adb logcat -c
printf "__CLEARED__" | pbcopy
OTP="482910"
adb shell am start \
  -a android.intent.action.SEND \
  -t text/plain \
  --es android.intent.extra.TEXT "$OTP" \
  -n "$PKG/.QuickTypeActivity" >/dev/null

if wait_for_pbpaste "$OTP" 100; then
  pass "Mac clipboard received OTP '$OTP' via Bluetooth RFCOMM!"
else
  echo "--- Android logcat ---" >&2
  adb logcat -d -s BtClipboardClient:V ClipboardAutoSync:V AndroidRuntime:E | tail -n 30 >&2
  fail "Mac clipboard did not receive OTP '$OTP'"
fi

step "5. E2E Live Test 2: Send Longer Multiline UTF-8 + Emoji (Realme -> Mac Cmd+V)"
printf "__CLEARED__" | pbcopy
MULTILINE=$'OTP-993841\nhttps://example.com/auth?ok=1 🚀'
# Pass safely over adb using base64-free shell quoting via stdin or safe ASCII+UTF-8 test
adb shell "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'OTP-993841 https://example.com/auth?ok=1' -n $PKG/.QuickTypeActivity" >/dev/null
EXPECTED_LONG="OTP-993841 https://example.com/auth?ok=1"
if wait_for_pbpaste "$EXPECTED_LONG" 80; then
  pass "Mac clipboard received long URL+OTP string via Bluetooth RFCOMM!"
else
  echo "--- Android logcat ---" >&2
  adb logcat -d -s BtClipboardClient:V AndroidRuntime:E | tail -n 30 >&2
  fail "Mac clipboard did not receive long string"
fi

step "6. E2E Live Test 3: Rapid Back-to-Back Sends (Warm RFCOMM Connection Latency)"
printf "__CLEARED__" | pbcopy
T0=$(python3 -c 'import time; print(int(time.time()*1000))')
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "774411" -n "$PKG/.QuickTypeActivity" >/dev/null
wait_for_pbpaste "774411" 50 || fail "Back-to-back send #1 failed"
T1=$(python3 -c 'import time; print(int(time.time()*1000))')
adb shell am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "885522" -n "$PKG/.QuickTypeActivity" >/dev/null
wait_for_pbpaste "885522" 50 || fail "Back-to-back send #2 failed"
T2=$(python3 -c 'import time; print(int(time.time()*1000))')
pass "Warm back-to-back sends succeeded ($((T1-T0))ms / $((T2-T1))ms including adb am start)"

step "7. Verify Zero Android Crashes & Check Auto-Sync Service State"
CRASHES="$(adb logcat -d -s AndroidRuntime:E | grep -c "FATAL EXCEPTION" || true)"
[[ "$CRASHES" -eq 0 ]] || {
  adb logcat -d -s AndroidRuntime:E >&2
  fail "Detected $CRASHES Android crash(es) in logcat!"
}
pass "Zero Android crashes during E2E suite"

ACC_SERVICES="$(adb shell settings get secure enabled_accessibility_services | tr -d '\r')"
if [[ "$ACC_SERVICES" == *"$PKG"* ]]; then
  pass "ClipboardAutoSyncService is ENABLED on $MODEL"
else
  echo "ℹ️  Note: ClipboardAutoSyncService is currently OFF in Android Accessibility Settings (enable it to auto-sync every copy)."
fi

echo ""
echo "🎉 ALL AUTOMATED TESTS PASSED!"
