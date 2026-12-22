import Foundation
#if canImport(CryptoKit)
import CryptoKit
#else
import Crypto
#endif

/// What two people agree on beforehand: a room name and, if they like, a password.
struct Room: Equatable {
    enum Invalid: Error { case name, password }
    static let nameLimit = 40, passwordLimit = 64

    let name: String
    let password: String
    /// Nearby phones advertise and look for this. It comes from the name alone,
    /// so a wrong password can be reported instead of looking like an empty room.
    let id: UUID

    init(_ name: String, password: String = "") throws {
        let shown = Self.tidy(name)
        guard (1...Self.nameLimit).contains(shown.count) else { throw Invalid.name }
        let secret = password.trimmingCharacters(in: .whitespacesAndNewlines).precomposedStringWithCanonicalMapping
        guard secret.count <= Self.passwordLimit else { throw Invalid.password }
        self.name = shown
        self.password = secret
        let source = Data("\(RoomKeys.domain) name\0\(Self.key(shown))".utf8)
        var b = Array(SHA256.hash(data: source).prefix(16))
        b[6] = (b[6] & 15) | 128
        b[8] = (b[8] & 63) | 128
        id = UUID(uuid: (b[0], b[1], b[2], b[3], b[4], b[5], b[6], b[7],
                         b[8], b[9], b[10], b[11], b[12], b[13], b[14], b[15]))
    }

    /// People pass room names on by voice, so "Blue Tent", "blue-tent" and
    /// "BLUETENT" are the same room. So are "Café" and "cafe".
    static func key(_ name: String) -> String {
        let lower = name.lowercased()
        var kept = String.UnicodeScalarView()
        for scalar in lower.decomposedStringWithCanonicalMapping.unicodeScalars {
            if (0x300...0x36F).contains(scalar.value) { continue }
            switch scalar.properties.generalCategory {
            case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter,
                 .nonspacingMark, .spacingMark, .enclosingMark, .decimalNumber, .letterNumber, .otherNumber:
                kept.append(scalar)
            default: break
            }
        }
        // A name made only of symbols or emoji still works.
        return kept.isEmpty ? lower.precomposedStringWithCanonicalMapping : String(kept)
    }

    /// One line, no hidden control characters, single spaces.
    static func tidy(_ text: String) -> String {
        RoomText.clean(text).split(separator: " ").joined(separator: " ")
    }
}

/// The name shown beside someone's messages. The two names can be the same.
enum PersonName {
    static let limit = 24
    static func clean(_ text: String) -> String? {
        let name = Room.tidy(text)
        return (1...limit).contains(name.count) && name.utf8.count <= 160 ? name : nil
    }
}

enum RoomText {
    /// Stop counting just past the limit, even when an entire document is pasted.
    static func fits(_ text: String) -> Bool {
        text.utf8.prefix(RoomKeys.capacity + 1).count <= RoomKeys.capacity
    }

    /// Line breaks become spaces. Characters that could hide or reorder text are dropped.
    static func clean(_ text: String) -> String {
        var kept = String.UnicodeScalarView()
        for scalar in text.unicodeScalars {
            switch scalar.value {
            case 9...13, 0x85, 0x2028, 0x2029: kept.append(" ")
            case 0...31, 127...159, 0x202A...0x202E, 0x2066...0x2069: break
            default: kept.append(scalar)
            }
        }
        return String(kept).trimmingCharacters(in: .whitespacesAndNewlines).precomposedStringWithCanonicalMapping
    }
}

extension UUID {
    var wireBytes: Data { withUnsafeBytes(of: uuid) { Data($0) } }
}
