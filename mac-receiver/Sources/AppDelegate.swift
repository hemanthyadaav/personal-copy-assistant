import AppKit
import Foundation

final class AppDelegate: NSObject, NSApplicationDelegate, ClipboardServerDelegate {
    private static let soundDefaultsKey = "play_sound_on_sync"

    private var statusItem: NSStatusItem!
    private var server: RfcommClipboardServer!

    private var statusMenuItem: NSMenuItem!
    private var lastSyncMenuItem: NSMenuItem!
    private var soundMenuItem: NSMenuItem!

    private var resetIconWorkItem: DispatchWorkItem?
    private var playSoundOnSync: Bool = true

    func applicationDidFinishLaunching(_ notification: Notification) {
        NSApp.setActivationPolicy(.accessory)

        playSoundOnSync = UserDefaults.standard.object(forKey: Self.soundDefaultsKey) as? Bool ?? true

        setupMenuBar()
        server = RfcommClipboardServer()
        server.delegate = self
        server.start()

        print("Personal Copy Receiver started (Bluetooth paired-device encryption active)")
        fflush(stdout)
    }

    func applicationWillTerminate(_ notification: Notification) {
        server?.stop()
    }

    private func setupMenuBar() {
        statusItem = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
        setMenuBarIcon(symbolName: "doc.on.clipboard", tooltip: "Personal Copy Receiver")

        let menu = NSMenu()

        statusMenuItem = NSMenuItem(title: "Starting Bluetooth receiver…", action: nil, keyEquivalent: "")
        statusMenuItem.isEnabled = false
        menu.addItem(statusMenuItem)

        lastSyncMenuItem = NSMenuItem(title: "Last synced: never", action: nil, keyEquivalent: "")
        lastSyncMenuItem.isEnabled = false
        menu.addItem(lastSyncMenuItem)

        menu.addItem(.separator())

        soundMenuItem = NSMenuItem(title: "Subtle sound on copy", action: #selector(toggleSound), keyEquivalent: "")
        soundMenuItem.target = self
        soundMenuItem.state = playSoundOnSync ? .on : .off
        menu.addItem(soundMenuItem)

        let restartItem = NSMenuItem(title: "Restart Bluetooth Listener", action: #selector(restartListener), keyEquivalent: "r")
        restartItem.target = self
        menu.addItem(restartItem)

        menu.addItem(.separator())

        let quitItem = NSMenuItem(title: "Quit Personal Copy Receiver", action: #selector(quitApp), keyEquivalent: "q")
        quitItem.target = self
        menu.addItem(quitItem)

        statusItem.menu = menu
    }

    private func setMenuBarIcon(symbolName: String, tooltip: String) {
        guard let button = statusItem.button else { return }
        if let image = NSImage(systemSymbolName: symbolName, accessibilityDescription: tooltip) {
            image.isTemplate = true
            button.image = image
            button.title = ""
        } else {
            button.title = "CP"
        }
        button.toolTip = tooltip
    }

    private func flashSyncedIcon() {
        resetIconWorkItem?.cancel()
        setMenuBarIcon(symbolName: "checkmark.circle.fill", tooltip: "Copied to Mac clipboard — press Cmd+V")
        let work = DispatchWorkItem { [weak self] in
            self?.setMenuBarIcon(symbolName: "doc.on.clipboard", tooltip: "Personal Copy Receiver (Ready)")
        }
        resetIconWorkItem = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.8, execute: work)
    }

    @objc private func toggleSound() {
        playSoundOnSync.toggle()
        UserDefaults.standard.set(playSoundOnSync, forKey: Self.soundDefaultsKey)
        soundMenuItem.state = playSoundOnSync ? .on : .off
    }

    @objc private func restartListener() {
        statusMenuItem.title = "Restarting Bluetooth listener…"
        server.start()
    }

    @objc private func quitApp() {
        NSApp.terminate(nil)
    }

    // MARK: - ClipboardServerDelegate

    func serverDidUpdateState(_ statusText: String, isReady: Bool) {
        DispatchQueue.main.async {
            self.statusMenuItem.title = statusText
            let symbol = isReady ? "doc.on.clipboard" : "exclamationmark.triangle"
            self.setMenuBarIcon(symbolName: symbol, tooltip: statusText)
        }
    }

    func serverDidReceiveClipboard(_ event: ReceivedClipboardEvent) {
        DispatchQueue.main.async {
            let pasteboard = NSPasteboard.general
            pasteboard.clearContents()
            pasteboard.setString(event.text, forType: .string)

            let formatter = DateFormatter()
            formatter.timeStyle = .medium
            let charCount = event.text.count
            self.lastSyncMenuItem.title = "Last synced: \(charCount) chars at \(formatter.string(from: event.receivedAt))"
            self.statusMenuItem.title = "Connected to \(event.deviceName) (Cmd+V ready)"

            self.flashSyncedIcon()
            if self.playSoundOnSync {
                NSSound(named: NSSound.Name("Pop"))?.play()
            }
        }
    }

    func serverDidRejectWrite(_ reason: String) {
        DispatchQueue.main.async {
            self.statusMenuItem.title = reason
        }
    }
}
