# Personal Copy Assistant

Quickly send copied RSA auth codes, OTPs, URLs, and text from **any Android 9+ phone** to your **Mac** over Bluetooth — **no Wi-Fi required** — with two modes built into one app:

1. **Mac Clipboard (`Cmd+V` over Bluetooth RFCOMM) — Recommended:**
   - Runs a tiny, self-contained Swift menu bar receiver on your Mac (no installer, no admin/sudo, no Wi-Fi required).
   - Protected by a 6-digit Pairing PIN shown in your Mac menu bar (entered once, saved permanently).
   - Optional **Auto-Sync Every Copy** edition automatically detects copies on your phone so you just press **`Cmd+V`** on your Mac.
2. **Bluetooth Keyboard (HID) — Zero Mac Software:**
   - Works on locked-down Macs with **zero** Mac software installed.
   - Your phone acts as a Bluetooth keyboard and types copied codes straight at your Mac's cursor (~200 ms).

---

## Download & Install (No Coding Required)

Grab the latest pre-built files from **[GitHub Releases](https://github.com/hemanthyadaav/personal-copy-assistant/releases/latest)**:

| File | Best For |
|---|---|
| **`PersonalCopyAssistant-v1.0.1.apk`** *(Recommended)* | **Standard Android APK** — Mac `Cmd+V` over Bluetooth + BT Keyboard (HID) + Quick Settings tile + Share menu. **No Accessibility Service**, so it installs cleanly without triggering Play Protect's Enhanced Fraud Protection block. |
| **`PersonalCopyAssistant-v1.0.1-autosync.apk`** | **Auto-Sync Android APK** — Everything in Standard **plus** automatic background copy sync via Android Accessibility Service. *(Because Android 14/15 Play Protect blocks browser-sideloaded Accessibility APKs, install via `adb install` or temporarily pause Play Protect scanning during install.)* |
| **`PersonalCopyReceiver-macOS-v1.0.1.zip`** | **Mac Menu Bar Receiver** (Universal binary for Apple Silicon M1–M4 & Intel Macs, macOS 13+) — required only for `Cmd+V` clipboard mode. |

### 1. Install on Android (Android 9+)
1. Download **`PersonalCopyAssistant-v1.0.1.apk`** on your phone and tap to install (allow **Install unknown apps** if prompted).
2. Pair your Android phone with your Mac in **Bluetooth Settings** (if not already paired).
3. Open **Personal Copy Assistant** and grant **Nearby Devices** permission.

### 2. Run on Mac *(for `Cmd+V` clipboard mode)*
1. Download and unzip **`PersonalCopyReceiver-macOS-v1.0.1.zip`**.
2. Open **`PersonalCopyReceiver.app`**:
   - First time on a new Mac, macOS Gatekeeper may warn about an unidentified developer: **Right-click → Open → Open** (or run `xattr -dr com.apple.quarantine PersonalCopyReceiver.app`).
   - Click **Allow** when macOS asks for Bluetooth permission.
3. Click the **clipboard icon** in your Mac's top menu bar to view your **6-digit Pairing PIN** and enter it once in the Android app.

### 3. Fast Everyday Triggers
- **Standard APK:** Pull down Quick Settings and add the **Send to Mac** tile (1-tap send from any app), or use **Share → Send to Mac**.
- **Auto-Sync APK:** Tap **Enable Auto-Sync in Accessibility Settings** and turn on **Personal Copy Assistant**.
  - *Android 13–15 sideload note:* If Android says *"Restricted setting"*, go to **Settings → Apps → Personal Copy Assistant → ⋮ (top right) → Allow restricted settings**, then enable Accessibility.

---

## Mode 2: Bluetooth Keyboard (HID — Zero Mac Software)
Switch to the **BT Keyboard** tab at the top of the Android app:
1. Tap **Make Discoverable**, then pair your phone from macOS **System Settings → Bluetooth**.
2. Select your Mac under **Paired Devices** and tap **Connect to Selected Mac**.
3. Use **Type Clipboard to Mac**, the **Send to Mac** Quick Settings tile, or the persistent notification button to type copied codes directly at your cursor.

---

## Building from Source

### Mac Menu Bar Receiver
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
./gradlew testStandardDebugUnitTest testAutosyncDebugUnitTest assembleStandardRelease assembleAutosyncRelease
```

### Automated Tests & Live E2E Verification
```bash
./scripts/e2e_verify.sh
```
