# Personal Copy Assistant

Zero-config Bluetooth clipboard sync from **any Android 9+ phone** directly to your **Mac (`Cmd+V`)** — **no Wi-Fi, no cloud, no pairing PIN**.

Security is handled natively by macOS & Android Bluetooth pairing + AES-CCM encryption: only a phone you explicitly paired with your Mac in Bluetooth Settings can connect.

---

## Download & Install (No Coding Required)

Grab the latest pre-built files from **[GitHub Releases](https://github.com/hemanthyadaav/personal-copy-assistant/releases/latest)**:

| File | Best For |
|---|---|
| **`PersonalCopyAssistant-v1.1.0.apk`** *(Recommended)* | **Standard Android APK** (~2 MB) — Only requests `BLUETOOTH_CONNECT` (no Accessibility Service, no Location, no Notifications). Installs cleanly without triggering Play Protect's Enhanced Fraud Protection block. Send copies via the app, Quick Settings tile (**Send to Mac**), or **Share → Send to Mac**. |
| **`PersonalCopyAssistant-v1.1.0-autosync.apk`** | **Auto-Sync Android APK** (~2 MB) — Everything in Standard **plus** automatic background copy sync via Android Accessibility Service (copy anything on Android → press **`Cmd+V`** on Mac). Includes a 1-tap **Open App Info** helper for Android 13–15 Restricted Settings. *(Install via `adb install` or temporarily pause Play Protect scanning during install.)* |
| **`PersonalCopyReceiver-macOS-v1.1.0.zip`** | **Mac Menu Bar Receiver** (~68 KB Universal binary for Apple Silicon M1–M4 & Intel Macs, macOS 13+). |

### 1. Pair Your Phone & Mac (Once)
Pair your Android phone with your Mac in **System Settings → Bluetooth** (if not already paired).

### 2. Run on Mac
1. Download and unzip **`PersonalCopyReceiver-macOS-v1.1.0.zip`**.
2. Open **`PersonalCopyReceiver.app`**:
   - First time on a new Mac, macOS Gatekeeper may warn about an unidentified developer: **Right-click → Open → Open** (or run `xattr -dr com.apple.quarantine PersonalCopyReceiver.app`).
   - Click **Allow** when macOS asks for Bluetooth permission.
3. A quiet **clipboard icon** appears in your Mac's top menu bar (`Listening over Bluetooth (Cmd+V ready)`).

### 3. Install & Use on Android (Android 9+)
1. Install **`PersonalCopyAssistant-v1.1.0.apk`** (or `-autosync.apk`), open it, and allow **Nearby Devices**.
2. Tap **Connect to Mac** — that's it!
3. **Standard APK:** Tap **Send Clipboard to Mac**, add the **Send to Mac** Quick Settings tile, or use **Share → Send to Mac** → press **`Cmd+V`** on your Mac.
4. **Auto-Sync APK:** Tap **1. Open App Info (Allow Restricted Settings)** → **⋮ → Allow restricted settings**, then **2. Enable Auto-Sync in Accessibility Settings**. Now every copy on your phone lands straight on your Mac clipboard for **`Cmd+V`**.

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
./gradlew testStandardDebugUnitTest testAutosyncDebugUnitTest assembleStandardRelease assembleAutosyncRelease
```

### Automated Tests & Live E2E Verification
Runs Android JVM unit tests, macOS Swift `FrameDecoder` tests, and live USB-connected Android → Mac Bluetooth `pbpaste` verification:

```bash
./scripts/e2e_verify.sh
```
