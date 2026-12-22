#if os(macOS) || os(Linux)
import Foundation
import XCTest
@testable import RoomtoneCore

final class AndroidPeerTests: XCTestCase {
    func testSwiftAndJavaOverFragments() throws {
        guard let path = ProcessInfo.processInfo.environment["ROOMTONE_CLASS_PATH"] else {
            throw XCTSkip("Run bash Tools/check-android.sh to add the Java companion.")
        }
        let codes = (0..<32).map { String(format: "%06d", 29_573 + $0 * 1337) }
        let peer = Process(), input = Pipe(), output = Pipe()
        peer.executableURL = URL(fileURLWithPath: "/usr/bin/env")
        peer.arguments = ["java", "-cp", path, "roomtone.join.PhonePeer"] + codes
        peer.standardInput = input
        peer.standardOutput = output
        try peer.run()
        defer {
            try? input.fileHandleForWriting.close()
            if peer.isRunning { peer.terminate() }
        }
        func line() throws -> String {
            var text = Data()
            while let data = try output.fileHandleForReading.read(upToCount: 1), let byte = data.first {
                if byte == 10 { return String(decoding: text, as: UTF8.self) }
                text.append(byte)
            }
            throw NoteError.closed
        }
        func write(_ value: String) throws {
            try input.fileHandleForWriting.write(contentsOf: Data((value + "\n").utf8))
        }
        var reader = FrameReader(), transfer: UInt8 = 254
        func next() throws -> Data {
            let parts = try line().split(separator: " ")
            let frames = try parts.compactMap { string in
                reader.receive(try XCTUnwrap(Data(base64Encoded: String(string))), at: 10)
            }
            XCTAssertEqual(frames.count, 1)
            return try XCTUnwrap(frames.first)
        }
        func send(_ packet: Data?) throws {
            let chunks = LinkWire.fragments(try XCTUnwrap(packet), id: transfer)
            try write(chunks.map { $0.base64EncodedString() }.joined(separator: " "))
            transfer &+= 1
        }
        var orders = Set<Bool>()
        for (index,code) in codes.enumerated() {
            let id = try Identity("Arun","Sana",code:code,for:.notes)
            orders.insert(id.transmit.precedes(id.receive))
            let duration: MessageTimer = index.isMultiple(of: 2) ? .fifteen : .thirtyFive
            let app = NoteSession(id, now: 0, timer: duration)
            let wire = [id.transmit.uuidString, LinkWire.write, LinkWire.notify].joined(separator: " ")
            XCTAssertEqual(try line(), wire.lowercased())
            // Cover both orders: commit first, or answer with our key at once.
            let commitment = app.nextPacket(at: 40)
            XCTAssertEqual(commitment?.count, NoteKeys.commitmentLength)
            app.receive(try next(), at: 50)
            let bothCommit = index % 4 < 2
            if bothCommit { try send(commitment) } else { try send(app.nextPacket(at: 60)) }
            app.receive(try next(), at: 70)
            if bothCommit { try send(app.nextPacket(at: 80)) }
            let digits = try line()
            XCTAssertEqual(app.digits, digits)
            XCTAssertEqual(try line(), String(duration.seconds))
            try write("match")
            app.receive(try next(), at: 400)
            XCTAssertTrue(try app.confirm(at: 500))
            try send(app.nextPacket(at: 500))
            XCTAssertTrue(app.ready)
            app.receive(try next(), at: 4_100)
            XCTAssertEqual(app.received?.body, "Meet at the café?")
            XCTAssertEqual(app.received?.expires, 4_100 + duration.milliseconds)
            try send(app.nextPacket(at: 4_200))
            XCTAssertTrue(try app.send("Yes ☁", at: 4_300))
            try send(app.nextPacket(at: 4_400))
            app.receive(try next(), at: 4_600)
            XCTAssertEqual(app.delivery,.delivered)
            app.receive(try next(), at: 5_100)
            XCTAssertEqual(app.received?.body, String(repeating: "語", count: 53) + "?")
            _ = app.nextPacket(at: 5_150) // simulate loss of the separate receipt
            XCTAssertTrue(try app.send(String(repeating: "🌳", count: 40), at: 5_200))
            try send(app.nextPacket(at: 5_300))
            app.receive(try next(), at: 5_600)
            XCTAssertEqual(app.delivery, .delivered)
            XCTAssertEqual(app.messages.count, 4)
            app.close()
            XCTAssertTrue(app.messages.isEmpty)
        }
        XCTAssertEqual(orders.count, 2)
        peer.waitUntilExit()
        XCTAssertEqual(peer.terminationStatus, 0)
    }
}
#endif
