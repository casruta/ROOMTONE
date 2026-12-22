import Foundation
import XCTest
@testable import RoomtoneCore

final class RoomTests: XCTestCase {
    typealias Pair = (host: RoomSession, guest: RoomSession)

    func pair(_ host: Room? = nil, _ guest: Room? = nil) throws -> Pair {
        let room = try Room("Blue Tent", password: "pine")
        return (RoomSession(host ?? room, role: .host, me: "Sana", now: 0),
                RoomSession(guest ?? room, role: .guest, me: "Arun", now: 0))
    }

    /// Pass frames both ways until neither side has anything new to say.
    @discardableResult
    func exchange(_ p: Pair, from start: Int, for span: Int = 1_000) -> (host: [RoomSession.Event], guest: [RoomSession.Event]) {
        var host = [RoomSession.Event](), guest = [RoomSession.Event]()
        for t in stride(from: start, to: start + span, by: 100) {
            if let x = p.host.nextPacket(at: t) { guest.append(p.guest.receive(x, at: t)) }
            if let y = p.guest.nextPacket(at: t) { host.append(p.host.receive(y, at: t)) }
        }
        return (host.filter { $0 != .nothing }, guest.filter { $0 != .nothing })
    }

    func together() throws -> Pair {
        let p = try pair()
        let events = exchange(p, from: 0)
        XCTAssertEqual(events.host, [.entered])
        XCTAssertEqual(events.guest, [.entered])
        XCTAssertEqual(p.host.partner, "Arun")
        XCTAssertEqual(p.guest.partner, "Sana")
        XCTAssertEqual(p.host.safetyNumber?.count, 6)
        XCTAssertEqual(p.host.safetyNumber, p.guest.safetyNumber)
        return p
    }

    func testRoomNamesAreForgivingAndPasswordsAreExact() throws {
        let tent = try Room("Blue Tent")
        for same in ["blue tent", "BLUETENT", " Blue   tent ", "blue-tent", "Blue\nTent", "“Blue Tent”"] {
            XCTAssertEqual(try Room(same).id, tent.id, same)
        }
        XCTAssertEqual(try Room("Café").id, try Room("cafe\u{301}").id)
        XCTAssertEqual(try Room("Café").id, try Room("CAFE").id)
        XCTAssertEqual(try Room("🏕️").id, try Room(" 🏕️ ").id)
        XCTAssertNotEqual(try Room("🏕️").id, try Room("🌲").id)
        XCTAssertNotEqual(try Room("蓝色帐篷").id, try Room("红色帐篷").id)
        XCTAssertNotEqual(try Room("Tent 1").id, try Room("Tent 2").id)
        // The password never changes what nearby phones can see.
        XCTAssertEqual(try Room("Blue Tent", password: "pine").id, tent.id)
        XCTAssertEqual(try Room("x", password: " pine ").password, "pine")
        for bad in ["", "   ", "\n", String(repeating: "a", count: 41)] { XCTAssertThrowsError(try Room(bad)) }
        XCTAssertNoThrow(try Room(String(repeating: "a", count: 40)))
        XCTAssertThrowsError(try Room("a", password: String(repeating: "a", count: 65)))
        XCTAssertEqual(PersonName.clean("  Zoe \u{202E} A "), "Zoe A")
        XCTAssertNil(PersonName.clean("  "))
        XCTAssertNil(PersonName.clean(String(repeating: "a", count: 25)))
    }

    func testWrongOrMissingPasswordIsReported() throws {
        for (hostWord, guestWord) in [("pine", "oak"), ("pine", ""), ("", "oak"), ("pine", "Pine")] {
            let p = try pair(Room("Blue Tent", password: hostWord), Room("blue tent", password: guestWord))
            let events = exchange(p, from: 0)
            XCTAssertEqual(events.host, [.refused])
            XCTAssertEqual(events.guest, [.refused])
            XCTAssertNil(p.host.safetyNumber)
            XCTAssertNil(p.guest.partner) // the host's name stays private
            XCTAssertFalse(p.guest.send("Hi", at: 2_000))
            XCTAssertTrue(exchange(p, from: 2_000, for: 5_000) == ([], []))
        }
        let open = try pair(Room("Blue Tent"), Room("blue tent"))
        XCTAssertEqual(exchange(open, from: 0).guest, [.entered])
    }

    func testConversation() throws {
        let p = try together()
        XCTAssertTrue(p.host.send("  Meet at the café? ☁ 你好\n", at: 2_000))
        XCTAssertTrue(p.host.send("Second", at: 2_000)) // no need to wait for the first
        XCTAssertTrue(p.guest.send("Yes", at: 2_000))
        let events = exchange(p, from: 2_000)
        XCTAssertEqual(events.guest, [.message, .message])
        XCTAssertEqual(events.host, [.message])
        XCTAssertEqual(p.guest.messages.filter { !$0.mine }.map(\.body), ["Meet at the café? ☁ 你好", "Second"])
        XCTAssertEqual(p.host.messages.filter { !$0.mine }.map(\.sender), ["Arun"])
        XCTAssertTrue(p.host.messages.filter(\.mine).allSatisfy { $0.delivery == .delivered })
        XCTAssertTrue(p.guest.messages.filter(\.mine).allSatisfy { $0.delivery == .delivered })
        XCTAssertEqual(Set(p.host.messages.map(\.id)).count, 3)
        // Hours later everything is still there and the room still works.
        let later = 5 * 3_600_000
        p.host.advance(later)
        p.guest.advance(later)
        XCTAssertEqual(p.guest.messages.count, 3)
        XCTAssertTrue(p.guest.send("Still here", at: later))
        XCTAssertEqual(exchange(p, from: later).host, [.message])
    }

    func testMessageLimits() throws {
        let p = try together()
        for empty in ["", "   ", "\n\n", "\u{202E}"] { XCTAssertFalse(p.host.send(empty, at: 2_000)) }
        for full in [String(repeating: "a", count: 1_000), String(repeating: "🌳", count: 250)] {
            XCTAssertTrue(RoomText.fits(full))
            XCTAssertTrue(p.host.send(full, at: 2_000))
            XCTAssertEqual(exchange(p, from: 2_000).guest, [.message])
            XCTAssertEqual(p.guest.messages.last?.body, full)
            XCTAssertFalse(p.host.send(full + "!", at: 3_000))
        }
        XCTAssertFalse(p.host.send(String(repeating: "x", count: 1_000_000), at: 4_000))
        XCTAssertEqual(RoomText.clean("one\ntwo\tthree\u{0}\u{202E}!"), "one two three!")
    }

    func testDamagedLostAndRepeatedFrames() throws {
        let p = try together()
        XCTAssertTrue(p.host.send("Hello", at: 2_000))
        let frame = try XCTUnwrap(p.host.nextPacket(at: 2_000))
        for i in [0, 3, 5, frame.count - 1] {
            var damaged = frame
            damaged[i] ^= 1
            XCTAssertEqual(p.guest.receive(damaged, at: 2_100), .nothing)
        }
        XCTAssertTrue(p.guest.messages.isEmpty)
        XCTAssertNil(p.host.nextPacket(at: 3_999))
        XCTAssertEqual(p.host.nextPacket(at: 4_000), frame)
        XCTAssertEqual(p.guest.receive(frame, at: 4_000), .message)
        let receipt = try XCTUnwrap(p.guest.nextPacket(at: 4_000)) // lost
        XCTAssertNil(p.guest.nextPacket(at: 5_000))
        XCTAssertEqual(p.guest.receive(frame, at: 6_000), .nothing)
        XCTAssertEqual(p.guest.messages.count, 1)
        XCTAssertEqual(p.guest.nextPacket(at: 6_000), receipt)
        XCTAssertEqual(p.host.receive(receipt, at: 6_100), .nothing)
        XCTAssertEqual(p.host.messages.last?.delivery, .delivered)
        XCTAssertEqual(p.host.receive(frame, at: 6_200), .nothing) // our own frame reflected
        XCTAssertEqual(p.host.messages.count, 1)
        // Frames from one visit mean nothing in another.
        let q = try together()
        XCTAssertEqual(q.guest.receive(frame, at: 2_000), .nothing)
    }

    func testMessagesWaitOutALostConnection() throws {
        let p = try together()
        for i in 1...5 { XCTAssertTrue(p.guest.send("Note \(i)", at: 2_000 + i)) }
        _ = p.guest.nextPacket(at: 2_100) // goes nowhere
        p.guest.advance(5_000)
        XCTAssertEqual(p.guest.messages.map(\.delivery), Array(repeating: .sending, count: 5))
        p.guest.advance(20_000)
        XCTAssertEqual(p.guest.messages.map(\.delivery), Array(repeating: .slow, count: 5))
        p.guest.resume(at: 600_000)
        p.host.resume(at: 600_000)
        XCTAssertEqual(exchange(p, from: 600_000).host, Array(repeating: .message, count: 5))
        XCTAssertEqual(p.host.messages.map(\.body), (1...5).map { "Note \($0)" })
        XCTAssertEqual(p.guest.messages.map(\.delivery), Array(repeating: .delivered, count: 5))
    }

    func testSignalReports() throws {
        let p = try together()
        p.guest.report(.weak, at: 2_000)
        let weak = try XCTUnwrap(p.guest.nextPacket(at: 2_000))
        XCTAssertNil(p.guest.nextPacket(at: 3_900))
        XCTAssertEqual(p.guest.nextPacket(at: 4_000), weak) // once more in case it was lost
        XCTAssertNil(p.guest.nextPacket(at: 9_000))
        XCTAssertEqual(p.host.receive(weak, at: 4_000), .nothing)
        XCTAssertEqual(p.host.partnerSignal, .weak)
        p.guest.report(.weak, at: 9_000)
        XCTAssertNil(p.guest.nextPacket(at: 9_000)) // nothing new to say
        p.guest.report(.away, at: 9_000)
        exchange(p, from: 9_000)
        XCTAssertEqual(p.host.partnerSignal, .away)
        XCTAssertEqual(p.host.receive(weak, at: 11_000), .nothing) // an old report changes nothing
        XCTAssertEqual(p.host.partnerSignal, .away)
        p.host.resume(at: 12_000)
        XCTAssertEqual(p.host.partnerSignal, .good)
        XCTAssertTrue(p.host.messages.isEmpty)
    }

    func testLeaving() throws {
        let p = try together()
        XCTAssertTrue(p.host.send("Unsent", at: 2_000))
        p.host.leave()
        XCTAssertEqual(p.host.messages.last?.delivery, .failed)
        let farewell = try XCTUnwrap(p.host.nextPacket(at: 2_100))
        XCTAssertNil(p.host.nextPacket(at: 9_000))
        var damaged = farewell
        damaged[7] ^= 1
        XCTAssertEqual(p.guest.receive(damaged, at: 2_200), .nothing)
        XCTAssertEqual(p.guest.receive(farewell, at: 2_200), .left)
        XCTAssertFalse(p.guest.send("Gone", at: 2_300))
        // Someone new can come in, and the earlier messages stay on this phone.
        let room = try Room("Blue Tent", password: "pine")
        let old = [RoomSession.Message(id: 4, sender: "Arun", body: "Earlier", mine: false, at: 0, delivery: .received),
                   RoomSession.Message(id: 5, sender: "Sana", body: "Never sent", mine: true, at: 0, delivery: .slow)]
        let host = RoomSession(room, role: .host, me: "Sana", now: 0, history: old)
        let guest = RoomSession(room, role: .guest, me: "Mina", now: 0)
        exchange((host, guest), from: 0)
        XCTAssertEqual(host.partner, "Mina")
        XCTAssertEqual(host.messages.map(\.delivery), [.received, .failed])
        XCTAssertTrue(host.send("Hi Mina", at: 2_000))
        exchange((host, guest), from: 2_000)
        XCTAssertEqual(host.messages.map(\.id), [4, 5, 6])
        XCTAssertEqual(guest.messages.map(\.body), ["Hi Mina"])
    }

    func testKeyStaysHiddenUntilTheOtherKeyIsFixed() throws {
        let p = try pair()
        for now in stride(from: 0, to: 20_000, by: 1_400) {
            XCTAssertEqual(try XCTUnwrap(p.host.nextPacket(at: now)).count, RoomKeys.commitmentLength)
        }
        let own = try XCTUnwrap(p.host.nextPacket(at: 21_000))
        for bad in [own, own.prefix(32), own + Data([0])] { _ = p.host.receive(bad, at: 21_001) }
        XCTAssertEqual(p.host.nextPacket(at: 22_500), own)
        // One commitment is enough. The other phone answers it with its key.
        _ = p.guest.receive(own, at: 22_600)
        let shown = try XCTUnwrap(p.guest.nextPacket(at: 22_600))
        XCTAssertEqual(shown.count, RoomKeys.helloLength)
        _ = p.host.receive(shown, at: 22_700)
        XCTAssertEqual(try XCTUnwrap(p.host.nextPacket(at: 22_700)).count, RoomKeys.helloLength)
    }

    func testChangedKeyIsRefused() throws {
        let p = try pair()
        let room = try Room("Blue Tent", password: "pine")
        let a = try XCTUnwrap(p.host.nextPacket(at: 0)), b = try XCTUnwrap(p.guest.nextPacket(at: 0))
        _ = p.host.receive(b, at: 0)
        _ = p.guest.receive(a, at: 0)
        let promised = try XCTUnwrap(p.guest.nextPacket(at: 0)), seen = try XCTUnwrap(p.host.nextPacket(at: 0))
        // Someone who has now seen both keys tries another one of their own.
        var other = RoomKeys.Introduction(room, role: .guest)
        XCTAssertNil(other.revealed)
        XCTAssertTrue(other.hold(RoomKeys.commit(to: seen, from: .host, in: room)))
        XCTAssertFalse(other.hold(RoomKeys.commit(to: seen, from: .guest, in: room)))
        let changed = try XCTUnwrap(other.revealed)
        let keys = try other.accept(seen)
        let entry = changed + (try keys.seal(Frame.enter, body: Data("Arun".utf8)))
        for frame in [changed, other.commitment, changed, entry] {
            XCTAssertEqual(p.host.receive(frame, at: 1), .nothing)
        }
        XCTAssertEqual(p.host.state, .meeting)
        _ = p.host.receive(promised, at: 2)
        XCTAssertEqual(exchange(p, from: 100, for: 3_000).host, [.entered])
    }

    func testPartsOfEverySize() {
        for limit in [20, 21, 23, 48, 120, 182, 244, 512, 900] {
            for size in Array(1...300) + [511, 512, 513, 1_020, RoomKeys.maximum] {
                let data = Data((0..<size).map { UInt8(truncatingIfNeeded: $0) })
                let parts = LinkWire.fragments(data, id: 254, valueLimit: limit)
                XCTAssertTrue(parts.allSatisfy { (4...min(limit, 512)).contains($0.count) })
                var reader = FrameReader()
                XCTAssertEqual(parts.enumerated().compactMap { reader.receive($1, at: $0 * 3_900) }, [data])
            }
        }
        XCTAssertTrue(LinkWire.fragments(Data(), id: 0).isEmpty)
        XCTAssertTrue(LinkWire.fragments(Data(repeating: 0, count: RoomKeys.maximum + 1), id: 0).isEmpty)
        let data = Data(repeating: 4, count: RoomKeys.maximum), parts = LinkWire.fragments(data, id: 9)
        var reader = FrameReader()
        for i in parts.indices { // any missing part loses the frame, and the next frame still works
            for (j, part) in parts.enumerated() where j != i { XCTAssertNil(reader.receive(part, at: j)) }
        }
        XCTAssertNil(reader.receive(parts[0], at: 0))
        XCTAssertNil(reader.receive(parts[1], at: 4_000)) // too late
        for bad in [Data(), Data([1, 0, 1]), Data([1, 0, 0, 9]), Data([1, 5, 2, 9])] { XCTAssertNil(reader.receive(bad, at: 0)) }
        XCTAssertEqual(parts.compactMap { reader.receive($0, at: 0) }, [data])
    }
}
