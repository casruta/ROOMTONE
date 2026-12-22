import Foundation
#if canImport(CryptoKit)
import CryptoKit
#else
import Crypto
#endif

/// Temporary, user-selected labels. The code filters discoveries. Only an
/// in-person check of a freshly derived number gives the users a way to verify.
struct Identity {
    enum Invalid: Error { case names, room }
    let mine: String
    let partner: String
    let transmit: UUID
    let receive: UUID

    enum Purpose { case presence, notes }

    init(_ mine: String, _ partner: String, code: String, for purpose: Purpose) throws {
        let local = Self.clean(mine)
        let remote = Self.clean(partner)
        guard Self.named(local), Self.named(remote), local.lowercased() != remote.lowercased()
        else { throw Invalid.names }
        guard code.utf8.count == 6, code.utf8.allSatisfy({ (48...57).contains($0) })
        else { throw Invalid.room }
        self.mine = local
        self.partner = remote
        func marker(from: String, to: String) -> UUID {
            // Keep both domain strings and the final NUL of Presence byte-for-byte
            // compatible with the Android experiments.
            let prefix = purpose == .notes ? "Roomtone Note v2" : "roomtone presence v1"
            let values = [prefix, code, from.lowercased(), to.lowercased()]
            let source = values.joined(separator: "\0") + (purpose == .presence ? "\0" : "")
            var b = Array(SHA256.hash(data: Data(source.utf8)).prefix(16))
            b[6] = (b[6] & 15) | 128
            b[8] = (b[8] & 63) | 128
            return UUID(uuid: (b[0], b[1], b[2], b[3], b[4], b[5], b[6], b[7],
                               b[8], b[9], b[10], b[11], b[12], b[13], b[14], b[15]))
        }
        transmit = marker(from: local, to: remote)
        receive = marker(from: remote, to: local)
        guard transmit != receive else { throw Invalid.names }
    }

    static func clean(_ text: String) -> String {
        // Match Java trim + NFC + ASCII whitespace collapsing.
        let trimmed = text.trimmingCharacters(in: CharacterSet(charactersIn: "\u{0}"..." "))
        return trimmed.precomposedStringWithCanonicalMapping
            .replacingOccurrences(of: "[\\x09-\\x0D ]+", with: " ", options: .regularExpression)
    }

    private static func named(_ text: String) -> Bool {
        guard (1...24).contains(text.utf16.count) else { return false }
        var hasLetterOrDigit = false
        for scalar in text.unicodeScalars {
            switch scalar.properties.generalCategory {
            case .control, .format: return false
            case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter,
                 .otherLetter, .decimalNumber: hasLetterOrDigit = true
            default: break
            }
        }
        return hasLetterOrDigit
    }
}

extension UUID {
    var wireBytes: Data { withUnsafeBytes(of: uuid) { Data($0) } }

    /// java.util.UUID orders each half as a signed, big-endian 64-bit integer.
    func precedes(_ other: UUID) -> Bool {
        func sortable(_ value: UUID) -> Data {
            var bytes = value.wireBytes
            bytes[0] ^= 0x80
            bytes[8] ^= 0x80
            return bytes
        }
        return sortable(self).lexicographicallyPrecedes(sortable(other))
    }
}
