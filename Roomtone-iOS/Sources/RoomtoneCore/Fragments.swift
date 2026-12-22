import Foundation

/// Every real envelope is at least 21 bytes. A value longer than 20 is
/// therefore an intact envelope. Smaller values use the baseline framing.
enum LinkWire {
    static let write = "D42A55AD-FFDA-4718-BB13-6E5C23908210"
    static let notify = "C87F4EBA-AED2-495B-8966-EF709E900DDD"
    static let part = 18
    static let limit = (NoteKeys.maximum + part - 1) / part

    /// Pass the complete sealed frame if it fits this direction of the link.
    /// In the fallback, byte 0 is a transfer ID, byte 1 holds count and index.
    static func fragments(_ packet: Data, id: UInt8, valueLimit: Int = 20) -> [Data] {
        guard (1...NoteKeys.maximum).contains(packet.count) else { return [] }
        if packet.count > 20 && packet.count <= valueLimit { return [packet] }
        let count = (packet.count + part - 1) / part
        return (0..<count).map { i in
            let header = Data([id, UInt8((count - 1) << 4 | i)])
            return header + packet.dropFirst(i * part).prefix(part)
        }
    }
}

struct FrameReader {
    private var transfer: UInt8 = 0
    private var total = 0, next = 0, expires = 0
    private var buffer = Data()

    mutating func receive(_ chunk: Data, at now: Int) -> Data? {
        if chunk.count > 20 {
            self = Self()
            return chunk.count <= NoteKeys.maximum ? chunk : nil
        }
        guard chunk.count >= 3 else { self = Self(); return nil }
        let id = chunk[chunk.startIndex]
        let info = chunk[chunk.startIndex + 1]
        let count = Int(info >> 4) + 1
        let i = Int(info & 15)
        if i == 0 {
            self = Self()
            transfer = id
            total = count
            expires = now + 4_000
        }
        guard now < expires, id == transfer, count == total, count <= LinkWire.limit,
              i == next, i < count, (i + 1 == count || chunk.count == 20),
              buffer.count + chunk.count - 2 <= NoteKeys.maximum else {
            self = Self()
            return nil
        }
        buffer.append(chunk.dropFirst(2))
        next += 1
        guard next == count else { return nil }
        let result = buffer
        self = Self()
        return result
    }
}
