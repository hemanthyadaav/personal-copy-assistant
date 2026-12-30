import Foundation

enum FrameDecodeResult: Equatable {
    case ok(text: String)
    case wrongPin
    case malformed(reason: String)
}

final class FrameDecoder {
    static let ackOk: UInt8 = 0x00
    static let ackWrongPin: UInt8 = 0x01
    static let ackMalformed: UInt8 = 0x02
    static let maxFrameBytes = 1_048_576

    private var buffer = Data()

    func append(_ data: Data, expectedPin: String) -> [(ack: UInt8, result: FrameDecodeResult)] {
        buffer.append(data)
        var outputs: [(UInt8, FrameDecodeResult)] = []

        while buffer.count >= 4 {
            let b0 = UInt32(buffer[buffer.startIndex])
            let b1 = UInt32(buffer[buffer.startIndex + 1])
            let b2 = UInt32(buffer[buffer.startIndex + 2])
            let b3 = UInt32(buffer[buffer.startIndex + 3])
            let frameLen = Int((b0 << 24) | (b1 << 16) | (b2 << 8) | b3)

            if frameLen <= 0 || frameLen > Self.maxFrameBytes {
                buffer.removeAll()
                outputs.append((Self.ackMalformed, .malformed(reason: "Invalid frame length \(frameLen)")))
                break
            }

            if buffer.count < 4 + frameLen {
                break
            }

            let frameStart = buffer.index(buffer.startIndex, offsetBy: 4)
            let frameEnd = buffer.index(frameStart, offsetBy: frameLen)
            let frameData = buffer.subdata(in: frameStart..<frameEnd)
            buffer.removeSubrange(buffer.startIndex..<frameEnd)

            let parsed = parseFrame(frameData, expectedPin: expectedPin)
            outputs.append(parsed)
        }

        return outputs
    }

    func reset() {
        buffer.removeAll()
    }

    private func parseFrame(_ payload: Data, expectedPin: String) -> (UInt8, FrameDecodeResult) {
        guard let decoded = String(data: payload, encoding: .utf8),
              let newlineIdx = decoded.firstIndex(of: "\n") else {
            return (Self.ackMalformed, .malformed(reason: "Malformed clipboard frame"))
        }

        let receivedPin = String(decoded[..<newlineIdx])
        guard receivedPin == expectedPin else {
            return (Self.ackWrongPin, .wrongPin)
        }

        let textStart = decoded.index(after: newlineIdx)
        return (Self.ackOk, .ok(text: String(decoded[textStart...])))
    }
}
