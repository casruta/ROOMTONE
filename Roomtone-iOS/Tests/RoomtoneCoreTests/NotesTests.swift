import Foundation
import XCTest
@testable import RoomtoneCore

final class NotesTests: XCTestCase {
    func pair(_ id: String = "029573", timer: MessageTimer = .fifteen) throws -> (NoteSession, NoteSession) {
        let a = NoteSession(try Identity("Arun", "Sana", code: id, for: .notes), now: 0, timer: timer)
        let b = NoteSession(try Identity("Sana", "Arun", code: id, for: .notes), now: 0, timer: .thirtyFive)
        return (a,b)
    }

    /// Both phones commit, then show their keys. Returns the two introductions.
    func reveal(_ a: NoteSession, _ b: NoteSession, at now: Int) throws -> (Data, Data) {
        let one = try XCTUnwrap(a.nextPacket(at: now)), two = try XCTUnwrap(b.nextPacket(at: now))
        XCTAssertEqual([one.count, two.count], [33, 33])
        XCTAssertEqual([one.first, two.first], [NoteKeys.commitment, NoteKeys.commitment])
        a.receive(two, at: now)
        b.receive(one, at: now)
        XCTAssertNil(a.digits)
        XCTAssertNil(b.digits)
        return (try XCTUnwrap(a.nextPacket(at: now)), try XCTUnwrap(b.nextPacket(at: now)))
    }

    func match(_ code: String = "029573", timer: MessageTimer = .fifteen) throws -> (NoteSession, NoteSession) {
        let (a,b) = try pair(code,timer:timer)
        XCTAssertFalse(try a.confirm(at: 0))
        XCTAssertFalse(try b.send("Not yet", at: 1))
        let (x,y) = try reveal(a, b, at: 2)
        XCTAssertEqual(x.count, 92)
        XCTAssertNotEqual(x,y)
        a.receive(x, at: 3)
        XCTAssertNil(a.digits)
        a.receive(y, at: 4)
        b.receive(x, at: 4)
        XCTAssertEqual(a.digits?.count, 6)
        XCTAssertEqual(a.digits, b.digits)
        XCTAssertEqual(a.timer, timer)
        XCTAssertEqual(b.timer, timer)
        XCTAssertTrue(try a.confirm(at: 10))
        let proof = try XCTUnwrap(a.nextPacket(at: 11))
        XCTAssertEqual(proof.count, 113)
        var damaged = proof
        damaged[100] ^= 1
        b.receive(damaged, at: 12)
        XCTAssertFalse(b.partnerConfirmed)
        b.receive(proof, at: 13)
        XCTAssertTrue(b.partnerConfirmed)
        XCTAssertFalse(b.ready || a.ready)
        XCTAssertFalse(try b.send("Still too early", at: 15))
        XCTAssertTrue(try b.confirm(at: 20))
        a.receive(try XCTUnwrap(b.nextPacket(at: 21)), at: 21)
        XCTAssertTrue(a.ready && b.ready)
        XCTAssertFalse(try a.confirm(at: 22))
        XCTAssertNil(a.nextPacket(at: 3_999))
        return (a,b)
    }

    func testRoundTrip() throws {
        let (a,b) = try match()
        let note = "Meet at the café? ☁ 你好"
        XCTAssertTrue(try a.send(note, at: 4_000))
        XCTAssertFalse(try a.send("Second", at: 4_001))
        let frame = try XCTUnwrap(a.nextPacket(at: 4_002))
        XCTAssertEqual(frame.count, 21 + note.utf8.count)
        var damaged = frame
        damaged[damaged.count - 1] ^= 1
        b.receive(damaged, at: 4_003)
        XCTAssertNil(b.received)
        XCTAssertNil(b.nextPacket(at: 4_004))
        b.receive(frame, at: 4_100)
        XCTAssertEqual(b.received?.body, note)
        let ack = try XCTUnwrap(b.nextPacket(at: 4_200))
        XCTAssertEqual(ack.count, 21)
        XCTAssertNil(a.nextPacket(at: 6_001))
        XCTAssertEqual(a.nextPacket(at: 6_002), frame)
        b.receive(frame, at: 6_030)
        XCTAssertEqual(b.received?.expires, 19_100)
        XCTAssertEqual(b.nextPacket(at: 6_040), ack)
        a.receive(ack, at: 6_050)
        XCTAssertEqual(a.delivery, .delivered)
        a.advance(18_999)
        XCTAssertEqual(a.sent?.body, note)
        a.advance(19_000)
        XCTAssertNil(a.sent)
        b.advance(19_100)
        b.receive(frame, at: 19_200)
        XCTAssertNil(b.received)
        XCTAssertNil(b.nextPacket(at: 19_201))
        XCTAssertTrue(try a.send("Again", at: 20_000))
        a.receive(ack, at: 20_500)
        XCTAssertEqual(a.delivery, .waiting)
        XCTAssertNil(a.nextPacket(at: 29_000))
        XCTAssertEqual(a.delivery, .uncertain)
        a.close()
        b.close()
        XCTAssertNil(a.digits)
        XCTAssertNil(a.sent)
        XCTAssertNil(a.nextPacket(at: 30_000))
        XCTAssertFalse(try b.send("Closed", at: 30_000))
        let (_,newPeer) = try match()
        newPeer.receive(frame, at: 5_000)
        XCTAssertNil(newPeer.received)
    }

    func testCrossingNotesAndCarriedReceipt() throws {
        let (a,b) = try match("811304")
        XCTAssertTrue(try a.send("Here?", at: 4_000))
        XCTAssertTrue(try b.send("Yes", at: 4_000))
        let first = try XCTUnwrap(a.nextPacket(at: 4_100)), second = try XCTUnwrap(b.nextPacket(at: 4_100))
        b.receive(first, at: 4_200)
        a.receive(second, at: 4_200)
        XCTAssertEqual(a.received?.body, "Yes")
        XCTAssertEqual(b.received?.body, "Here?")
        XCTAssertEqual(a.delivery, .waiting)
        b.receive(try XCTUnwrap(a.nextPacket(at: 4_300)), at: 4_300)
        XCTAssertEqual(b.delivery, .delivered)
        _ = b.nextPacket(at: 4_301) // drop the separate receipt
        XCTAssertTrue(try b.send("Outside", at: 5_000))
        a.receive(try XCTUnwrap(b.nextPacket(at: 5_000)), at: 5_020)
        XCTAssertEqual(a.delivery, .delivered)
        XCTAssertEqual(a.received?.body, "Outside")
        a.receive(second, at: 5_100)
        XCTAssertEqual(a.received?.body, "Outside")
    }

    func testByteBudget() throws {
        for exact in [String(repeating: "a", count: 160), String(repeating: "é", count: 80),
                      String(repeating: "🌳", count: 40), String(repeating: "語", count: 53) + "?"] {
            XCTAssertEqual(exact.utf8.count, 160)
            XCTAssertTrue(NoteText.fits(exact))
            XCTAssertTrue(NoteText.valid(exact))
            XCTAssertFalse(NoteText.fits(exact + "!"))
            XCTAssertFalse(NoteText.valid(exact + "!"))
        }
        let (a,b) = try match()
        for count in [161, 50_000, 75_000, 76_800, 1_000_000] {
            let tooLong = String(repeating: "x", count: count)
            XCTAssertFalse(try a.send(tooLong, at: 4_000))
            XCTAssertNil(a.nextPacket(at: 4_100))
            XCTAssertNil(a.sent)
            XCTAssertNil(b.received)
        }
        let full = String(repeating:"x", count:160)
        XCTAssertTrue(try a.send(full, at: 4_200))
        let frame = try XCTUnwrap(a.nextPacket(at: 4_200))
        let parts = LinkWire.fragments(frame, id: 0)
        XCTAssertEqual(frame.count, 181)
        XCTAssertEqual(parts.count, 11)
        XCTAssertEqual(parts.map(\.count).reduce(0,+), 203)
        XCTAssertTrue(parts.allSatisfy { $0.count <= 20 })
    }

    func testLimitsAndTimeouts() throws {
        let (a,b) = try pair()
        a.advance(90_000)
        XCTAssertTrue(a.closed)
        XCTAssertNil(b.nextPacket(at: 90_000))
        let (x,y) = try match()
        for value in ["", "   ", "\u{2001}", "nav\nline", "\u{202E}x", "x\u{007F}", String(repeating:"🌳",count:41)] {
            XCTAssertFalse(try x.send(value, at: 4_000))
        }
        let full = String(repeating: "🌳", count: 40)
        XCTAssertTrue(try x.send(full, at: 4_001))
        let packet = try XCTUnwrap(x.nextPacket(at: 4_100))
        XCTAssertEqual(packet.count, 181)
        y.receive(packet, at: 4_300)
        XCTAssertEqual(y.received?.body, full)
        XCTAssertFalse(try y.send("too late", at: 285_001))
        XCTAssertTrue(try x.send("end", at: 285_000))
        y.advance(300_000)
        XCTAssertTrue(y.closed)
        XCTAssertNil(y.received)
        XCTAssertNil(y.sent)
        XCTAssertNil(y.digits)
        XCTAssertNil(y.nextPacket(at: 300_001))
    }

    func testSeparateCountdownsAndOnlyNewMessagesSignalArrival() throws {
        for timer in MessageTimer.allCases {
            let (a,b) = try match(timer: timer)
            let body = String(repeating: "a ", count: 79) + "a"
            XCTAssertTrue(try a.send(body, at: 4_000))
            let frame = try XCTUnwrap(a.nextPacket(at: 4_000))
            var invalid = frame
            invalid[5] ^= 1
            XCTAssertFalse(b.receive(invalid, at: 4_050))
            XCTAssertTrue(b.receive(frame, at: 4_100))
            XCTAssertFalse(b.receive(frame, at: 4_101))
            XCTAssertFalse(a.receive(try XCTUnwrap(b.nextPacket(at: 4_200)), at: 4_300))
            XCTAssertTrue(try a.send(body, at: 6_000))
            let second = try XCTUnwrap(a.nextPacket(at: 6_000))
            XCTAssertTrue(b.receive(second, at: 6_100))
            XCTAssertEqual(b.messages.map(\.body), [body,body])
            XCTAssertEqual(b.messages.map(\.id), [1,2])
            XCTAssertEqual(a.messages.map(\.delivery), [.delivered,.waiting])
            XCTAssertEqual(b.messages.map(\.expires), [4_100 + timer.milliseconds,6_100 + timer.milliseconds])
            XCTAssertFalse(b.receive(frame, at: 6_200))
            XCTAssertFalse(a.receive(try XCTUnwrap(b.nextPacket(at: 6_210)), at: 6_220))
            XCTAssertEqual(a.messages.map(\.delivery), [.delivered,.delivered])
            b.advance(4_099 + timer.milliseconds)
            XCTAssertEqual(b.messages.count,2)
            b.advance(4_100 + timer.milliseconds)
            XCTAssertEqual(b.messages.map(\.id), [2])
            a.advance(6_000 + timer.milliseconds)
            XCTAssertTrue(a.messages.isEmpty)
            b.advance(6_100 + timer.milliseconds)
            XCTAssertTrue(b.messages.isEmpty)
            XCTAssertFalse(b.receive(second, at: 6_200 + timer.milliseconds))
            XCTAssertTrue(b.messages.isEmpty)
            XCTAssertTrue(try a.send("Bye", at: a.end - timer.milliseconds))
            XCTAssertFalse(try b.send("Too late", at: b.end - timer.milliseconds + 1))
            a.close()
            XCTAssertTrue(a.messages.isEmpty)
        }
    }

    func testLateArrivalGetsItsOwnCountdownWithinTheRoomDeadline() throws {
        for timer in MessageTimer.allCases {
            let (a,b) = try match(timer: timer)
            XCTAssertTrue(try a.send("Wait", at: 4_000))
            let frame = try XCTUnwrap(a.nextPacket(at: 4_000))
            XCTAssertTrue(b.receive(frame, at: 10_000))
            let expiry = 10_000 + timer.milliseconds
            a.advance(expiry - 6_000)
            b.advance(expiry - 6_000)
            XCTAssertNil(a.sent)
            XCTAssertEqual(b.received?.expires, expiry)
            XCTAssertFalse(b.receive(frame, at: expiry - 1))
            b.advance(expiry)
            XCTAssertTrue(b.messages.isEmpty)

            let lastStart = a.end - timer.milliseconds
            XCTAssertTrue(try a.send("Last", at: lastStart))
            let last = try XCTUnwrap(a.nextPacket(at: lastStart))
            XCTAssertTrue(b.receive(last, at: lastStart + 6_000))
            XCTAssertEqual(b.received?.expires, b.end)
            b.advance(b.end)
            XCTAssertTrue(b.closed && b.messages.isEmpty)
            XCTAssertFalse(b.receive(last, at: b.end + 1))
            XCTAssertTrue(b.messages.isEmpty)
        }
    }

    func testTimerIsBoundToApproval() throws {
        let (a,b) = try pair(timer:.thirtyFive)
        let (x,y) = try reveal(a, b, at: 0)
        var altered = x
        altered[0] = 22
        XCTAssertFalse(b.receive(altered, at: 1))
        XCTAssertNil(b.digits)
        altered[0] = 15
        XCTAssertFalse(a.receive(altered, at: 2)) // our own key with a changed timer
        XCTAssertNil(a.digits)
        XCTAssertFalse(b.receive(altered, at: 3))
        XCTAssertNil(b.digits) // the commitment covers the timer
        b.receive(x, at: 3)
        XCTAssertFalse(a.receive(y, at: 4))
        XCTAssertEqual(a.digits, b.digits)
        XCTAssertTrue(try a.confirm(at: 5))
        XCTAssertTrue(try b.confirm(at: 5))
        XCTAssertEqual(b.timer, .thirtyFive)
        var proof = try XCTUnwrap(a.nextPacket(at: 6))
        proof[0] = 15
        XCTAssertFalse(b.receive(proof, at: 7))
        XCTAssertFalse(b.partnerConfirmed || b.ready) // approval with a changed timer
        XCTAssertFalse(a.receive(try XCTUnwrap(b.nextPacket(at: 8)), at: 9))
        XCTAssertTrue(a.ready) // B's own approval was genuine
        XCTAssertFalse(b.ready)
        proof[0] = 35
        b.receive(proof, at: 10)
        XCTAssertTrue(b.ready)
    }

    func testKeyStaysHiddenUntilTheOtherKeyIsFixed() throws {
        let (a,b) = try pair()
        for now in stride(from: 0, to: 20_000, by: 1_400) {
            XCTAssertEqual(try XCTUnwrap(a.nextPacket(at: now)).count, NoteKeys.commitmentLength)
        }
        let own = try XCTUnwrap(a.nextPacket(at: 21_000))
        a.receive(own, at: 21_001) // our own commitment reflected
        a.receive(own.prefix(32), at: 21_002)
        a.receive(own + Data([0]), at: 21_003)
        XCTAssertEqual(a.nextPacket(at: 22_500), own)
        // One commitment is enough. The other phone answers it with its key.
        b.receive(own, at: 22_600)
        let shown = try XCTUnwrap(b.nextPacket(at: 22_600))
        XCTAssertEqual(shown.count, NoteKeys.introLength)
        XCTAssertNil(b.digits)
        a.receive(shown, at: 22_700)
        XCTAssertNotNil(a.digits)
        b.receive(try XCTUnwrap(a.nextPacket(at: 22_700)), at: 22_800)
        XCTAssertEqual(a.digits, b.digits)
    }

    func testChangedKeyIsRefused() throws {
        let (a,b) = try pair()
        let id = try Identity("Sana", "Arun", code: "029573", for: .notes)
        let (_,promised) = try reveal(a, b, at: 0)
        // Someone who has now seen both keys tries another one of their own.
        var other = NoteKeys.Introduction(id, timer: .thirtyFive)
        XCTAssertNil(other.revealed)
        XCTAssertTrue(other.hold(NoteKeys.commit(to: promised, from: id.receive)))
        XCTAssertFalse(other.hold(NoteKeys.commit(to: promised, from: id.transmit)))
        let changed = try XCTUnwrap(other.revealed)
        a.receive(changed, at: 1)
        XCTAssertNil(a.digits)
        a.receive(other.commitment, at: 2)
        a.receive(changed, at: 3)
        XCTAssertNil(a.digits)
        XCTAssertFalse(try a.confirm(at: 4))
        a.receive(promised, at: 5)
        XCTAssertNotNil(a.digits)
        let fixed = a.digits
        a.receive(changed, at: 6)
        XCTAssertEqual(a.digits, fixed)
    }

    func testDeliveryCheckCountsUniqueNotesAndNeverTransmitsByItself() throws {
        let (a,b) = try match()
        XCTAssertTrue(try a.send("OK",at:4_000))
        a.resetCheck()
        XCTAssertEqual(a.check.sent,1)
        let frame = try XCTUnwrap(a.nextPacket(at:4_010))
        b.receive(frame,at:4_050)
        b.receive(frame,at:4_060)
        XCTAssertEqual(b.check.received,1)
        let receipt = try XCTUnwrap(b.nextPacket(at:4_070))
        a.receive(receipt,at:4_140)
        a.receive(receipt,at:4_200)
        XCTAssertEqual(a.check.confirmed,1)
        XCTAssertEqual(a.check.latestDelayMS,140)
        a.advance(19_000)
        XCTAssertNil(a.sent)
        XCTAssertEqual(a.check.sent,1)
        a.resetCheck()
        XCTAssertEqual(a.check,NoteSession.DeliveryCheck())
        XCTAssertNil(a.nextPacket(at:19_010))
        XCTAssertTrue(try a.send("OK",at:20_000))
        b.receive(try XCTUnwrap(a.nextPacket(at:20_100)),at:20_100)
        let late = try XCTUnwrap(b.nextPacket(at:20_120))
        a.advance(29_500)
        a.resetCheck()
        a.receive(late,at:29_800)
        XCTAssertEqual(a.check.confirmed,0)
        XCTAssertEqual(a.check.sent,0)
        XCTAssertEqual(b.check.received,2)
        b.close()
        XCTAssertEqual(b.check,NoteSession.DeliveryCheck())
    }

    func testNegotiatedValues() throws {
        for limit in [20,21,22,23,48,97,120,180,181,182,244,512] {
            for size in 21...181 {
                let data = Data((0..<size).map { UInt8($0) })
                var read = FrameReader()
                let parts = LinkWire.fragments(data,id:89,valueLimit:limit)
                XCTAssertEqual(parts.count, size <= limit ? 1 : (size+17)/18)
                XCTAssertTrue(parts.allSatisfy { $0.count <= limit })
                XCTAssertEqual(parts.compactMap { read.receive($0,at:0) }, [data])
            }
        }
        let (a,b) = try match()
        try a.send("OK",at:4_000)
        let note = try XCTUnwrap(a.nextPacket(at:4_000))
        XCTAssertEqual(note.count,23)
        b.receive(note,at:4_100)
        let receipt = try XCTUnwrap(b.nextPacket(at:4_200))
        a.advance(13_000)
        XCTAssertEqual(a.delivery,.uncertain)
        a.receive(receipt,at:14_000)
        XCTAssertEqual(a.delivery,.delivered)
        XCTAssertEqual(a.sent?.expires,19_000)
        a.advance(19_000)
        a.receive(receipt,at:19_500)
        XCTAssertNil(a.sent)
        XCTAssertEqual(a.delivery,.none)
    }

    func testFragmentBoundariesAndRecovery() {
        var reader = FrameReader()
        XCTAssertTrue(LinkWire.fragments(Data(), id: 0).isEmpty)
        XCTAssertTrue(LinkWire.fragments(Data(repeating: 0, count: 182), id: 0).isEmpty)
        for n in 1...181 {
            let input = Data((0..<n).map { UInt8($0) })
            let chunks = LinkWire.fragments(input, id: UInt8(n))
            XCTAssertEqual(chunks.count, (n + 17) / 18)
            for (i,part) in chunks.enumerated() {
                XCTAssertTrue((3...20).contains(part.count))
                XCTAssertEqual(reader.receive(part, at: i), i == chunks.count - 1 ? input : nil)
            }
        }
        let largest = Data(repeating: 4, count: 181)
        let chunks = LinkWire.fragments(largest, id: 255)
        for i in chunks.indices {
            for (j,chunk) in chunks.enumerated() where j != i {
                XCTAssertNil(reader.receive(chunk, at: j))
            }
        }
        for (i,chunk) in chunks.enumerated() { XCTAssertNil(reader.receive(chunk, at: i * 600)) }
        for i in [0,1,2,182,512] { XCTAssertNil(reader.receive(Data(repeating: 0, count: i), at: 6_100)) }
        for (i,chunk) in chunks.enumerated() {
            XCTAssertEqual(reader.receive(chunk, at: 6_200 + i), i == 10 ? largest : nil)
        }
    }
}
