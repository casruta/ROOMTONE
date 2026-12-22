import Foundation
import XCTest
@testable import RoomtoneCore

/// A repeatable schedule of lost, late and repeated frames, with long gaps in
/// the connection. It checks the logic only and says nothing about real range.
final class InterruptionTests: XCTestCase {
    struct Schedule {
        private var seed: UInt64 = 52_953
        mutating func pick(_ bound: Int) -> Int {
            seed = seed &* 6_364_136_223_846_793_005 &+ 1_442_695_040_888_963_407
            return Int(seed >> 32) % bound
        }
    }

    func testEveryMessageArrivesOnceAndInOrder() throws {
        var schedule = Schedule()
        var total = 0
        for trial in 0..<128 {
            let room = try Room("Trial \(trial)", password: trial.isMultiple(of: 2) ? "" : "pine")
            let people = [RoomSession(room, role: .host, me: "Left", now: 0),
                          RoomSession(room, role: .guest, me: "Right", now: 0)]
            var sent = [[String]](repeating: [], count: 2), arrivals = [0, 0], down = 0
            var queued = [Int: [(Int, Data)]]()
            for t in stride(from: 0, through: 400_000, by: 200) {
                let quiet = t > 200_000 // a calm stretch at the end to catch up
                if schedule.pick(120) == 0, !quiet { down = t + schedule.pick(40) * 1_000 }
                for i in 0...1 {
                    people[i].advance(t)
                    if t < 150_000, people[i].state == .together, schedule.pick(20) == 0 {
                        let body = "\(trial)-\(i)-\(sent[i].count)." + String(repeating: "x", count: schedule.pick(900))
                        XCTAssertTrue(people[i].send(body, at: t))
                        sent[i].append(body)
                    }
                    guard let frame = people[i].nextPacket(at: t), quiet || (t >= down && schedule.pick(10) >= 3) else { continue }
                    queued[t + (quiet ? 0 : schedule.pick(10) * 200), default: []].append((1 - i, frame))
                    if schedule.pick(4) == 0 { queued[t + 200 + schedule.pick(40) * 200, default: []].append((1 - i, frame)) }
                }
                for (i, frame) in queued.removeValue(forKey: t) ?? [] {
                    if people[i].receive(frame, at: t) == .message { arrivals[i] += 1 }
                }
            }
            for i in 0...1 {
                XCTAssertEqual(people[i].state, .together)
                XCTAssertEqual(people[1 - i].messages.filter { !$0.mine }.map(\.body), sent[i])
                XCTAssertEqual(arrivals[1 - i], sent[i].count)
                XCTAssertTrue(people[i].messages.filter(\.mine).allSatisfy { $0.delivery == .delivered })
                total += sent[i].count
            }
        }
        XCTAssertGreaterThan(total, 1_000)
        print("128 rooms with dropouts · \(total) messages, each delivered once and in order")
    }
}
