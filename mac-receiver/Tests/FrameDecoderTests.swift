import Foundation

@main
struct FrameDecoderTestRunner {
    static func main() {
        testSingleChunkOtp()
        testSplitMultilineUtf8()
        testBackToBackFrames()
        testInvalidFrameLength()
        print("ALL 4 Swift FrameDecoder tests PASSED")
    }

    private static func encodeTestFrame(text: String) -> Data {
        let payload = Data(text.utf8)
        var len = UInt32(payload.count).bigEndian
        var frame = Data(bytes: &len, count: 4)
        frame.append(payload)
        return frame
    }

    private static func assertEqual<T: Equatable>(_ actual: T, _ expected: T, _ label: String) {
        if actual != expected {
            fputs("FAIL [\(label)]: expected \(expected), got \(actual)\n", stderr)
            exit(1)
        }
    }

    private static func testSingleChunkOtp() {
        let decoder = FrameDecoder()
        let out = decoder.append(encodeTestFrame(text: "482910"))
        assertEqual(out.count, 1, "single otp count")
        assertEqual(out[0].ack, FrameDecoder.ackOk, "single otp ack")
        assertEqual(out[0].result, .ok(text: "482910"), "single otp text")
    }

    private static func testSplitMultilineUtf8() {
        let decoder = FrameDecoder()
        let text = "RSA: 993841\nhttps://example.com?ok=1 🚀"
        let frame = encodeTestFrame(text: text)
        let part1 = frame.subdata(in: 0..<3)
        let part2 = frame.subdata(in: 3..<12)
        let part3 = frame.subdata(in: 12..<frame.count)

        assertEqual(decoder.append(part1).count, 0, "partial header")
        assertEqual(decoder.append(part2).count, 0, "partial payload")
        let out = decoder.append(part3)
        assertEqual(out.count, 1, "reassembled count")
        assertEqual(out[0].ack, FrameDecoder.ackOk, "reassembled ack")
        assertEqual(out[0].result, .ok(text: text), "reassembled text")
    }

    private static func testBackToBackFrames() {
        let decoder = FrameDecoder()
        var combined = encodeTestFrame(text: "111222")
        combined.append(encodeTestFrame(text: "333444"))
        let out = decoder.append(combined)
        assertEqual(out.count, 2, "coalesced frames count")
        assertEqual(out[0].result, .ok(text: "111222"), "first frame")
        assertEqual(out[1].result, .ok(text: "333444"), "second frame")
    }

    private static func testInvalidFrameLength() {
        let decoder = FrameDecoder()
        var badLen = UInt32(99_999_999).bigEndian
        let bad = Data(bytes: &badLen, count: 4)
        let out = decoder.append(bad)
        assertEqual(out.count, 1, "bad len count")
        assertEqual(out[0].ack, FrameDecoder.ackMalformed, "bad len ack")
    }
}
