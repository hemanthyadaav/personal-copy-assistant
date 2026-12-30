# Personal Copy Assistant

Quickly send copied RSA auth codes, OTPs, URLs, and text from your **Android phone** to your **Mac** over Bluetooth — with **two modes built into one app**:

1. **Mac Clipboard (`Cmd+V` over Bluetooth) — Recommended:**
   - Runs a tiny, self-contained Swift menu bar receiver on your Mac using Bluetooth Classic RFCOMM (no installer, no admin/sudo, no Wi-Fi required).
   - Supports **Auto-Sync Every Copy** via an optional local Android Accessibility Service: copy an RSA code or any text on your phone → press **`Cmd+V`** on your Mac!
   - Protected by a 6-digit Pairing PIN shown in your Mac menu bar.
2. **Bluetooth Keyboard (HID) — Zero Mac Software:**
   - Works on locked-down Macs with **zero** Mac software installed.
   - Your phone acts as a Bluetooth keyboard and types copied codes straight at your Mac's cursor (~200 ms).

---

## Mode 1: Mac Clipboard (`Cmd+V` over BLE)

### 1. Build & Launch the Mac Menu Bar Receiver
No Xcode or external packages needed — uses macOS built-in `swiftc`:

```bash
./mac-receiver/build.sh
open mac-receiver/build/PersonalCopyReceiver.app
```

- On first launch, macOS will ask for **Bluetooth permission** — click **Allow**.
- Click the **clipboard icon** in your Mac's top menu bar to see your **6-digit Pairing PIN**.

### 2. Connect from Your Android Phone
1. Open **Personal Copy Assistant** on your Android phone (default tab: **Mac Cmd+V (BLE)**).
2. Enter the **6-digit Pairing PIN** from your Mac menu bar.
3. Tap **Scan & Connect Mac** → test with **Fill 123456 → Copy This to Mac (Cmd+V)** → press **`Cmd+V`** on your Mac!

### 3. Enable Auto-Sync Every Copy (Optional)
1. In the app, tap **Enable Auto-Sync in Accessibility Settings**.
2. Find **Personal Copy Assistant** under Downloaded/Installed Apps and toggle it **ON**.
   *(On Android 13–15, if sideloaded via APK/adb and Android says "Restricted setting", open App Info for Personal Copy Assistant → tap the 3-dot menu top-right → **Allow restricted settings**, then enable the Accessibility service.)*
3. Now whenever you copy an RSA code or text in any app on your phone, it automatically lands on your Mac clipboard — just press **`Cmd+V`**.

---

## Mode 2: Bluetooth Keyboard (HID — Zero Mac Software)
Switch to the **BT Keyboard** tab at the top of the Android app:
1. Tap **Make Discoverable**, then pair your phone from macOS **System Settings → Bluetooth**.
2. Select your Mac under **Paired Devices** and tap **Connect to Selected Mac**.
3. Use **Type Clipboard to Mac**, the **Send to Mac** Quick Settings tile, or the persistent notification button to type copied codes directly at your cursor.

---

## Building the Android App
Requires Android SDK (`compileSdk 36`, `minSdk 28`) and JDK 17:

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=~/Library/Android/sdk
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
