import Foundation

/// Times in this module are monotonic milliseconds. Only the advertising
/// state varies during a message. No letter or sequence number goes on air.
enum SignalCode: String, CaseIterable {
    case count = "Count", morse = "Morse", checked = "Checked", words = "Words"

    static let alphabet = Array("ABCDEFGHIJKLMNOPQRSTUVWXYZ").map(String.init)
    static let wordsList = ["Here", "Yes", "No", "Wait"]
    fileprivate static let pairs = ["...", ".--", "--.", "-.-"]
    fileprivate static let morseList = [
        ".-", "-...", "-.-.", "-..", ".", "..-.", "--.", "....", "..", ".---", "-.-", ".-..",
        "--", "-.", "---", ".--.", "--.-", ".-.", "...", "-", "..-", "...-", ".--", "-..-", "-.--", "--.."
    ]
    var symbols: [String] { self == .words ? Self.wordsList : Self.alphabet }

    func plan(_ index: Int) -> SignalPlan? {
        guard symbols.indices.contains(index) else { return nil }
        let sequence: String
        switch self {
        case .count:
            sequence = String(repeating: ".", count: (index + 2) * 2 - 1)
        case .morse:
            sequence = Self.morseList[index].map(String.init).joined(separator: ".")
        case .checked:
            let bits = (0..<5).map { (index >> (4 - $0)) & 1 }
            let checks = [bits[1] ^ bits[3], bits[0] ^ bits[2] ^ bits[4]]
            sequence = (bits + checks).map { $0 == 1 ? "-" : "." }.joined()
        case .words:
            sequence = Self.pairs[index]
        }
        return SignalPlan(sequence, checked: self == .checked || self == .words)
    }
}

struct SignalPlan: Equatable {
    static let split = 2_000, finish = 8_000, retention = 15_000
    static let manual = SignalPlan(intervals: [6_000], manual: true)
    static let train = SignalPlan(String(repeating: ".", count: 19), checked: false)
    let intervals: [Int]
    let isManual: Bool
    var count: Int { (intervals.count + 1) / 2 }
    var duration: Int { intervals.reduce(Self.finish, +) }
    var budget: Int { duration + count * 600 }

    private init(intervals: [Int], manual: Bool) {
        self.intervals = intervals
        self.isManual = manual
    }

    fileprivate init(_ sequence: String, checked: Bool) {
        self.init(intervals: sequence.enumerated().map { i, bit in
            if i.isMultiple(of: 2) {
                if checked { return bit == "." ? 2_100 : 5_100 }
                return bit == "." ? 1_500 : 4_500
            }
            if checked { return bit == "." ? 2_500 : 4_700 }
            return 3_000
        }, manual: false)
    }

    static func mark(_ length: Int, gap: Bool = false) -> String {
        if (gap ? 2_000...4_000 : 500...2_500).contains(length) { return "." }
        if (gap ? 4_500...6_500 : 3_500...5_500).contains(length) { return "-" }
        return "?"
    }
}

struct Observation {
    let bursts: Int
    let expires: Int
    fileprivate let morse: String
    fileprivate let checked: String

    func value(_ code: SignalCode) -> String? {
        let index: Int?
        switch code {
        case .count:
            index = bursts - 2
        case .morse:
            index = SignalCode.morseList.firstIndex(of: morse)
        case .words:
            index = bursts == 2 ? SignalCode.pairs.firstIndex(of: checked) : nil
        case .checked:
            guard bursts == 4, checked.count == 7, !checked.contains("?") else { return nil }
            let bits = checked.map { $0 == "-" ? 1 : 0 }
            guard bits[0] ^ bits[2] ^ bits[4] == bits[6],
                  bits[1] ^ bits[3] == bits[5] else { return nil }
            index = bits.prefix(5).reduce(0) { $0 * 2 + $1 }
        }
        guard let i = index, code.symbols.indices.contains(i) else { return nil }
        return code.symbols[i]
    }
}

struct SignalReader {
    private var first = -1, last = -1, watermark = -1
    private var morse = "", checked = ""
    private(set) var bursts = 0
    private(set) var result: Observation?
    private var symbol: String { last - first >= 3_000 ? "-" : "." }
    func recent(_ now: Int) -> Bool { bursts > 0 && now - last < SignalPlan.split }
    func remaining(_ now: Int) -> Int { max(0, last + SignalPlan.finish - now) }

    mutating func observe(_ now: Int) {
        guard now > watermark else { return }
        watermark = now
        advance(now)
        if bursts == 0 {
            first = now
            bursts = 1
        } else if now - last >= SignalPlan.split {
            if bursts <= 27 { morse += symbol }
            if bursts <= 3 {
                checked += SignalPlan.mark(last - first) + SignalPlan.mark(now - last, gap: true)
            }
            bursts = min(28, bursts + 1)
            first = now
        }
        last = now
    }

    mutating func advance(_ now: Int) {
        if bursts > 0, remaining(now) == 0 {
            result = Observation(bursts: bursts, expires: last + SignalPlan.finish + SignalPlan.retention,
                                 morse: morse + symbol, checked: checked + SignalPlan.mark(last - first))
            bursts = 0
            morse = ""
            checked = ""
            first = -1
            last = -1
        }
        if let value = result, now >= value.expires { result = nil }
    }
}

/// Counts received reports and readable spans. No addresses or timing log.
struct RangeMeter {
    private var first = -1, last = -1, previous = 0
    private(set) var bursts = 0, reports = 0
    var readable: Int { previous + (first >= 0 && SignalPlan.mark(last - first) == "." ? 1 : 0) }
    func recent(_ now: Int) -> Bool { last >= 0 && now - last < SignalPlan.split }
    func busy(_ now: Int) -> Bool { last >= 0 && now - last < SignalPlan.finish }

    mutating func observe(_ now: Int) {
        guard now > last else { return }
        if last < 0 || now - last >= SignalPlan.split {
            previous = readable
            bursts += 1
            first = now
        }
        reports += 1
        last = now
    }
}
