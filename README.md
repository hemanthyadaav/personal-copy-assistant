# Personal Copy Assistant

Quickly send copied RSA auth codes, OTPs, URLs, and text from **any Android 9+ phone** to your **Mac** over Bluetooth — **no Wi-Fi required** — with two modes built into one app:

1. **Mac Clipboard (`Cmd+V` over Bluetooth RFCOMM) — Recommended:**
   - Runs a tiny, self-contained Swift menu bar receiver on your Mac (no installer, no admin/sudo, no Wi-Fi required).
   - Supports **Auto-Sync Every Copy** via an optional local Android Accessibility Service: copy an RSA code or any text on your phone → press **`Cmd+V`** on your Mac!
   - Protected by a 6-digit Pairing PIN shown in your Mac menu bar (entered once, saved permanently).
2. **Bluetooth Keyboard (HID) — Zero Mac Software:**
   - Works on locked-down Macs with **zero** Mac software installed.
   - Your phone acts as a Bluetooth keyboard and types copied codes straight at your Mac's cursor (~200 ms).

---

## Download & Install (No Coding Required)

Grab the latest pre-built files from **[GitHub Releases](https://github.com/hemanthyadaav/personal-copy-assistant/releases/latest)**:

### 1. Android Phone (`PersonalCopyAssistant-v1.0.0.apk`)
1. Download **`PersonalCopyAssistant-v1.0.0.apk`** on your Android phone (Android 9+) and tap to install.
   - If prompted, enable **Install unknown apps** for your browser/Files app.
2. Pair your Android phone with your Mac in **Bluetooth Settings** (if not already paired).
3. Open **Personal Copy Assistant** and grant **Nearby Devices** permission.

### 2. Mac Menu Bar Receiver (`PersonalCopyReceiver-macOS-v1.0.0.zip`) *(for `Cmd+V` clipboard mode)*
1. Download and unzip **`PersonalCopyReceiver-macOS-v1.0.0.zip`** (Universal binary — works on both Apple Silicon M1–M4 and Intel Macs, macOS 13+).
2. Open **`PersonalCopyReceiver.app`**:
   - First time on a new Mac, macOS Gatekeeper may warn about an unidentified developer: **Right-click → Open → Open** (or run `xattr -dr com.apple.quarantine PersonalCopyReceiver.app` in Terminal).
   - Click **Allow** when macOS asks for Bluetooth permission.
3. Click the **clipboard icon** in your Mac's top menu bar to view your **6-digit Pairing PIN**.

### 3. Connect & Enable Auto-Sync
1. Enter your Mac's **6-digit Pairing PIN** once in the Android app and tap **Scan & Connect Mac**.
2. *(Optional — for automatic copy sync)* Tap **Enable Auto-Sync in Accessibility Settings** and toggle **Personal Copy Assistant** ON.
   - **Android 13–15 sideload note:** If Android says *"Restricted setting"*, go to **Settings → Apps → Personal Copy Assistant → ⋮ (top right) → Allow restricted settings**, then toggle Accessibility ON.
3. Copy any RSA code or text on your phone → press **`Cmd+V`** on your Mac!

---

## Mode 2: Bluetooth Keyboard (HID — Zero Mac Software)
Switch to the **BT Keyboard** tab at the top of the Android app:
1. Tap **Make Discoverable**, then pair your phone from macOS **System Settings → Bluetooth**.
2. Select your Mac under **Paired Devices** and tap **Connect to Selected Mac**.
3. Use **Type Clipboard to Mac**, the **Send to Mac** Quick Settings tile, or the persistent notification button to type copied codes directly at your cursor.

---

## Building from Source

### Mac Menu Bar Receiver
No Xcode or external packages needed — uses macOS built-in `swiftc`:

```bash
./mac-receiver/build.sh                    # native build for this Mac
UNIVERSAL=1 ./mac-receiver/build.sh        # Universal binary (arm64 + x86_64)
open mac-receiver/build/PersonalCopyReceiver.app
```

### Android App
Requires Android SDK (`compileSdk 36`, `minSdk 28`) and JDK 17:

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=~/Library/Android/sdk
./gradlew testDebugUnitTest assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

### Automated Tests & Live E2E Verification
Runs Android JVM unit tests, macOS Swift `FrameDecoder` tests, and live USB-connected Android → Mac Bluetooth `pbpaste` verification:

```bash
./scripts/e2e_verify.sh
```
