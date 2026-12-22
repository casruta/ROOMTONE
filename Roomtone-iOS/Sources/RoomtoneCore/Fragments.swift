import Foundation

/// Bluetooth carries small values, so longer frames travel in parts. Each part
/// starts with a transfer number, its position and how many parts there are.
enum LinkWire {
    static let write = "D42A55AD-FFDA-4718-BB13-6E5C23908210"
    static let notify = "C87F4EBA-AED2-495B-8966-EF709E900DDD"
    static let header = 3, smallest = 20, largest = 512

    static func fragments(_ packet: Data, id: UInt8, valueLimit: Int = smallest) -> [Data] {
        guard (1...RoomKeys.maximum).contains(packet.count) else { return [] }
        let part = min(max(valueLimit, smallest), largest) - header
        let count = (packet.count + part - 1) / part
        return (0..<count).map { i in
            Data([id, UInt8(i), UInt8(count)]) + packet.dropFirst(i * part).prefix(part)
        }
    }
}

struct FrameReader {
    private var transfer: UInt8 = 0
    private var total = 0, next = 0, expires = 0
    private var buffer = Data()

    mutating func receive(_ chunk: Data, at now: Int) -> Data? {
        guard chunk.count > LinkWire.header else { self = Self(); return nil }
        let head = Array(chunk.prefix(LinkWire.header))
        if head[1] == 0 {
            self = Self()
            transfer = head[0]
            total = Int(head[2])
        } else if now >= expires { self = Self(); return nil }
        guard head[0] == transfer, Int(head[1]) == next, Int(head[2]) == total, next < total,
              buffer.count + chunk.count - LinkWire.header <= RoomKeys.maximum else {
            self = Self()
            return nil
        }
        buffer.append(chunk.dropFirst(LinkWire.header))
        next += 1
        expires = now + 4_000
        guard next == total else { return nil }
        let result = buffer
        self = Self()
        return result
    }
}
