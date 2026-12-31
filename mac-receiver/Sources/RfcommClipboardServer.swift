import AppKit
import Foundation
import IOBluetooth

struct ReceivedClipboardEvent {
    let text: String
    let receivedAt: Date
    let byteCount: Int
    let deviceName: String
}

protocol ClipboardServerDelegate: AnyObject {
    func serverDidUpdateState(_ statusText: String, isReady: Bool)
    func serverDidReceiveClipboard(_ event: ReceivedClipboardEvent)
    func serverDidRejectWrite(_ reason: String)
}

final class RfcommClipboardServer: NSObject, IOBluetoothRFCOMMChannelDelegate {
    private static let serviceUUIDBytes: [UInt8] = [
        0x7E, 0x3B, 0x10, 0x00,
        0x4A, 0x2C,
        0x4F, 0x91,
        0x9D, 0x3E,
        0x8B, 0x5F, 0x2A, 0x1C, 0x00, 0x01
    ]

    private static let channelPool: [UInt8] = [19, 20, 21, 22, 23, 24, 25, 26, 27, 28]
    private static let lastChannelKey = "last_rfcomm_channel_idx"

    weak var delegate: ClipboardServerDelegate?

    private var sdpRecord: IOBluetoothSDPServiceRecord?
    private var incomingNotification: IOBluetoothUserNotification?
    private var channelDecoders: [ObjectIdentifier: FrameDecoder] = [:]
    private var activeChannels: [ObjectIdentifier: IOBluetoothRFCOMMChannel] = [:]
    private var pendingStartWork: DispatchWorkItem?
    private var retryCount = 0

    private func nextPreferredChannel() -> UInt8 {
        let nextIdx = (UserDefaults.standard.integer(forKey: Self.lastChannelKey) + 1) % Self.channelPool.count
        UserDefaults.standard.set(nextIdx, forKey: Self.lastChannelKey)
        return Self.channelPool[nextIdx]
    }

    override init() {
        super.init()
        NSWorkspace.shared.notificationCenter.addObserver(
            self,
            selector: #selector(handleSystemWake),
            name: NSWorkspace.didWakeNotification,
            object: nil
        )
    }

    deinit {
        NSWorkspace.shared.notificationCenter.removeObserver(self)
    }

    @objc private func handleSystemWake() {
        print("System woke from sleep — restarting Bluetooth RFCOMM listener")
        fflush(stdout)
        scheduleStart(delay: 1.5)
    }

    func start() {
        retryCount = 0
        // Touch the default host controller first so IOBluetoothCoreBluetoothCoordinator
        // completes TCC / XPC power-state initialization before we register RFCOMM notifications.
        _ = IOBluetoothHostController.default()
        scheduleStart(delay: 0.8)
    }

    private func scheduleStart(delay: TimeInterval) {
        pendingStartWork?.cancel()
        let work = DispatchWorkItem { [weak self] in
            self?.attemptStart()
        }
        pendingStartWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + delay, execute: work)
    }

    private func attemptStart() {
        stop(keepPendingWork: true)

        guard let controller = IOBluetoothHostController.default(),
              controller.powerState == kBluetoothHCIPowerStateON else {
            retryCount += 1
            let msg = "Waiting for Bluetooth to power on…"
            delegate?.serverDidUpdateState(msg, isReady: false)
            if retryCount <= 20 {
                scheduleStart(delay: 1.0)
            } else {
                delegate?.serverDidUpdateState("Bluetooth is Off — turn on Bluetooth and click Restart Listener", isReady: false)
            }
            return
        }

        let preferredChannel = nextPreferredChannel()
        let serviceUUID = IOBluetoothSDPUUID(bytes: Self.serviceUUIDBytes, length: 16)
        let l2capUUID = IOBluetoothSDPUUID(uuid16: 0x0100)
        let rfcommUUID = IOBluetoothSDPUUID(uuid16: 0x0003)
        let publicBrowseRoot = IOBluetoothSDPUUID(uuid16: 0x1002)

        let serviceDict: [AnyHashable: Any] = [
            "0001 - ServiceClassIDList": [serviceUUID],
            "0004 - ProtocolDescriptorList": [[l2capUUID], [rfcommUUID, NSNumber(value: preferredChannel)]],
            "0005 - BrowseGroupList": [publicBrowseRoot],
            "0100 - ServiceName*": "Personal Copy Receiver"
        ]

        guard let record = IOBluetoothSDPServiceRecord.publishedServiceRecord(with: serviceDict) else {
            delegate?.serverDidUpdateState("Failed to publish Bluetooth service (check Bluetooth permission)", isReady: false)
            return
        }

        var channelID: BluetoothRFCOMMChannelID = 0
        guard record.getRFCOMMChannelID(&channelID) == kIOReturnSuccess else {
            record.remove()
            delegate?.serverDidUpdateState("Failed to allocate Bluetooth RFCOMM channel", isReady: false)
            return
        }

        sdpRecord = record

        incomingNotification = IOBluetoothRFCOMMChannel.register(
            forChannelOpenNotifications: self,
            selector: #selector(newRFCOMMChannelOpened(_:channel:)),
            withChannelID: channelID,
            direction: kIOBluetoothUserNotificationChannelDirectionIncoming
        )

        if incomingNotification == nil {
            sdpRecord?.remove()
            sdpRecord = nil
            delegate?.serverDidUpdateState("Failed to listen on RFCOMM channel \(channelID)", isReady: false)
            return
        }

        print("RFCOMM clipboard receiver listening on channel \(channelID)")
        fflush(stdout)
        delegate?.serverDidUpdateState("Listening over Bluetooth (ch \(channelID) • Cmd+V ready)", isReady: true)
    }

    func stop(keepPendingWork: Bool = false) {
        if !keepPendingWork {
            pendingStartWork?.cancel()
            pendingStartWork = nil
        }

        for (_, ch) in activeChannels {
            ch.setDelegate(nil)
            ch.close()
        }
        activeChannels.removeAll()
        channelDecoders.removeAll()

        incomingNotification?.unregister()
        incomingNotification = nil

        sdpRecord?.remove()
        sdpRecord = nil
    }

    @objc private func newRFCOMMChannelOpened(
        _ notification: IOBluetoothUserNotification,
        channel: IOBluetoothRFCOMMChannel
    ) {
        let id = ObjectIdentifier(channel)
        activeChannels[id] = channel
        channelDecoders[id] = FrameDecoder()
        channel.setDelegate(self)
        let peer = channel.getDevice()?.name ?? "Android"
        print("RFCOMM client connected: \(peer)")
        fflush(stdout)
        delegate?.serverDidUpdateState("Connected to \(peer) (Cmd+V ready)", isReady: true)
    }

    func rfcommChannelData(
        _ rfcommChannel: IOBluetoothRFCOMMChannel!,
        data dataPointer: UnsafeMutableRawPointer!,
        length dataLength: Int
    ) {
        guard let channel = rfcommChannel, let ptr = dataPointer, dataLength > 0 else { return }
        let id = ObjectIdentifier(channel)
        let decoder = channelDecoders[id] ?? FrameDecoder()
        channelDecoders[id] = decoder

        let peer = channel.getDevice()?.name ?? "Phone"
        let results = decoder.append(Data(bytes: ptr, count: dataLength))
        for (ack, result) in results {
            switch result {
            case .ok(let text):
                let event = ReceivedClipboardEvent(
                    text: text,
                    receivedAt: Date(),
                    byteCount: text.utf8.count,
                    deviceName: peer
                )
                delegate?.serverDidReceiveClipboard(event)
            case .malformed(let reason):
                delegate?.serverDidRejectWrite(reason)
            }
            sendAck(ack, on: channel)
        }
    }

    func rfcommChannelClosed(_ rfcommChannel: IOBluetoothRFCOMMChannel!) {
        guard let channel = rfcommChannel else { return }
        let id = ObjectIdentifier(channel)
        activeChannels.removeValue(forKey: id)
        channelDecoders.removeValue(forKey: id)
        if activeChannels.isEmpty {
            delegate?.serverDidUpdateState("Listening over Bluetooth (Cmd+V ready)", isReady: true)
        }
    }

    private func sendAck(_ code: UInt8, on channel: IOBluetoothRFCOMMChannel) {
        var byte = code
        _ = channel.writeSync(&byte, length: 1)
    }
}
