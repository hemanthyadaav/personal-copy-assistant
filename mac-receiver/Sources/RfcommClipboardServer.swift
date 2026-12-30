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

    weak var delegate: ClipboardServerDelegate?
    var pairingPin: String

    private var sdpRecord: IOBluetoothSDPServiceRecord?
    private var incomingNotification: IOBluetoothUserNotification?
    private var channelDecoders: [ObjectIdentifier: FrameDecoder] = [:]
    private var activeChannels: [ObjectIdentifier: IOBluetoothRFCOMMChannel] = [:]

    init(pairingPin: String) {
        self.pairingPin = pairingPin
        super.init()
    }

    func start() {
        stop()

        let serviceUUID = IOBluetoothSDPUUID(bytes: Self.serviceUUIDBytes, length: 16)
        let l2capUUID = IOBluetoothSDPUUID(uuid16: 0x0100)
        let rfcommUUID = IOBluetoothSDPUUID(uuid16: 0x0003)
        let publicBrowseRoot = IOBluetoothSDPUUID(uuid16: 0x1002)

        let serviceDict: [AnyHashable: Any] = [
            "0001 - ServiceClassIDList": [serviceUUID],
            "0004 - ProtocolDescriptorList": [[l2capUUID], [rfcommUUID, NSNumber(value: 1)]],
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
            record.remove()
            sdpRecord = nil
            delegate?.serverDidUpdateState("Failed to listen on RFCOMM channel \(channelID)", isReady: false)
            return
        }

        print("RFCOMM clipboard receiver listening on channel \(channelID)")
        fflush(stdout)
        delegate?.serverDidUpdateState("Listening over Bluetooth (ch \(channelID) • Cmd+V ready)", isReady: true)
    }

    func stop() {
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
        let results = decoder.append(Data(bytes: ptr, count: dataLength), expectedPin: pairingPin)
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
            case .wrongPin:
                delegate?.serverDidRejectWrite("Rejected: PIN mismatch")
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
