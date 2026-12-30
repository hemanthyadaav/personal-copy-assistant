# Keep Android components declared in manifests
-keep public class com.hemanthyadaav.personalcopyassistant.MainActivity
-keep public class com.hemanthyadaav.personalcopyassistant.QuickTypeActivity
-keep public class com.hemanthyadaav.personalcopyassistant.hid.HidKeyboardService
-keep public class com.hemanthyadaav.personalcopyassistant.tile.TypeClipboardTileService
-keep public class com.hemanthyadaav.personalcopyassistant.auto.ClipboardAutoSyncService

# Keep Bluetooth callbacks
-keep class android.bluetooth.** { *; }
