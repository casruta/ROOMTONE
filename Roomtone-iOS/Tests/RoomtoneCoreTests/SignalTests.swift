import Foundation
import XCTest
@testable import RoomtoneCore

final class SignalTests: XCTestCase {
    func testMatchingNames() throws {
        for (code, me, you, a, b) in [
            ("029573", "Arun", "Sana", "e330ed2d-7977-8ca7-91bf-c03d550f39ea", "ea9c22e4-f348-8057-919b-98776c725f1c"),
            ("385659", "  Zoe\u{308}   A ", "LIN", "5b03c103-4ff6-828e-acd5-277a0f73b7a9", "1e242fe7-d6e3-8b05-9c9e-53fb5100a894"),
            ("009015", "Անի", "高 李", "08abce5b-a2be-8e6c-b2db-bad546248b26", "65e1114e-9d2c-89d2-a9d8-2f1ca4a1b673")
        ] {
            let id = try Identity(me, you, code: code, for: .presence)
            XCTAssertEqual(id.transmit, UUID(uuidString: a))
            XCTAssertEqual(id.receive, UUID(uuidString: b))
            XCTAssertEqual(id.transmit, try Identity(you, me, code: code, for: .presence).receive)
            XCTAssertNotEqual(id.transmit, try Identity(me, you, code: code, for: .notes).transmit)
        }
        for bad in ["", "☺", " — ", "A\u{200D}B", "A\u{0001}B", "  LiN ", String(repeating: "a", count: 25)] {
            XCTAssertThrowsError(try Identity(bad, "Lin", code: "012345", for: .notes))
        }
        for bad in ["", "12345", "1234567", "１２３４５６", "١٢٣٤٥٦", "12345a"] {
            XCTAssertThrowsError(try Identity("A", "B", code: bad, for: .presence))
        }
    }

    /// Same artificial schedule as the independent Android Java SamplingStudy.
    private func sample(_ plan: SignalPlan, code: SignalCode, step: Int, phase: Int) -> String {
        var reader = SignalReader(), time = 0, last: Int?, output = ""
        func finish(_ at: Int) {
            reader.advance(at + 8_000)
            let value = reader.result?.value(code)
            output += value.flatMap { code.symbols.firstIndex(of: $0) }.map { SignalCode.alphabet[$0] } ?? "?"
        }
        for (i, span) in plan.intervals.enumerated() {
            if i.isMultiple(of: 2) {
                for t in stride(from: time, to: time + span, by: 100) where t % step == phase {
                    if let previous = last, t - previous >= 8_000 { finish(previous) }
                    reader.observe(t)
                    reader.observe(t)
                    reader.observe(t - 1)
                    last = t
                }
            }
            time += span
        }
        if let previous = last { finish(previous) }
        return output.isEmpty ? "_" : output
    }

    func testAll10742AndroidReadings() throws {
        let url = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
            .deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("Tools/AndroidReference/readings.txt")
        let rows = try String(contentsOf: url, encoding: .utf8).split(separator: "\n")
        var trials = 0
        for row in rows where row.first != "#" {
            let cells = row.split(separator: " ")
            let mode = SignalCode.allCases[try XCTUnwrap(Int(cells[0]))]
            let plan = try XCTUnwrap(mode.plan(try XCTUnwrap(Int(cells[1]))))
            XCTAssertEqual(plan.duration, Int(cells[2]))
            XCTAssertEqual(plan.intervals, cells[3].split(separator: ",").compactMap { Int($0) })
            for (i, step) in [100, 500, 1_000, 1_500, 2_000, 3_000, 5_000].enumerated() {
                let results = cells[4 + i].split(separator: ",")
                XCTAssertEqual(results.count, step / 100)
                for (phase, value) in results.enumerated() {
                    let swift = sample(plan, code: mode, step: step, phase: phase * 100)
                    XCTAssertEqual(swift, String(value), "\(mode) \(cells[1]) period \(step) phase \(phase * 100)")
                    trials += 1
                }
            }
        }
        XCTAssertEqual(trials, 10_742)
    }

    func testTimingBoundaries() {
        var reader = SignalReader()
        reader.observe(1)
        XCTAssertTrue(reader.recent(2_000))
        XCTAssertFalse(reader.recent(2_001))
        reader.observe(2_001)
        reader.advance(10_000)
        XCTAssertNil(reader.result)
        reader.advance(10_001)
        XCTAssertEqual(reader.result?.value(.count), "A")
        XCTAssertNil(reader.result?.value(.words))
        reader.advance(25_000)
        XCTAssertNotNil(reader.result)
        reader.advance(25_001)
        XCTAssertNil(reader.result)
        for i in 1...40 { reader.observe(30_000 + i * 3_000) }
        reader.advance(160_000)
        XCTAssertNil(reader.result?.value(.count))
        XCTAssertNil(reader.result?.value(.checked))
        XCTAssertEqual(SignalPlan.train.duration, 50_000)
        var meter = RangeMeter()
        for i in 0..<10 {
            let t = i * 4500
            meter.observe(t)
            meter.observe(t)
            if i != 3 { meter.observe(t + 900) }
        }
        XCTAssertEqual(meter.bursts, 10)
        XCTAssertEqual(meter.reports, 19)
        XCTAssertEqual(meter.readable, 9)
        XCTAssertTrue(meter.busy(42_000))
        XCTAssertFalse(meter.busy(54_000))
    }

    func testRealStartCallbackAndNoOverlap() throws {
        var s = SignalSender()
        let plan = try XCTUnwrap(SignalCode.count.plan(0))
        XCTAssertEqual(s.begin(plan, now: 0, until: 4_000), .none)
        XCTAssertEqual(s.begin(plan, now: 0, until: 60_000), .start)
        XCTAssertEqual(s.begin(.manual, now: 50, until: 60_000), .none)
        XCTAssertEqual(s.didStart(250), .none)
        XCTAssertEqual(s.advance(1_749), .none)
        XCTAssertEqual(s.advance(1_750), .stop)
        XCTAssertEqual(s.advance(4_749), .none)
        XCTAssertEqual(s.advance(4_750), .start)
        XCTAssertEqual(s.didStart(5_000), .none)
        XCTAssertEqual(s.advance(6_500), .stop)
        XCTAssertEqual(s.advance(14_499), .none)
        XCTAssertFalse(s.idle)
        XCTAssertEqual(s.advance(14_500), .none)
        XCTAssertTrue(s.idle)
        XCTAssertEqual(s.begin(.manual, now: 15_000, until: 60_000), .start)
        XCTAssertEqual(s.didStart(15_200), .none)
        XCTAssertEqual(s.stop(16_000), .stop)
        XCTAssertTrue(s.allowedManual)
        XCTAssertEqual(s.begin(.manual, now: 19_000, until: 60_000), .start)
        XCTAssertEqual(s.advance(22_500), .failed)
        XCTAssertEqual(s.didStart(22_600), .failed)
    }
}
