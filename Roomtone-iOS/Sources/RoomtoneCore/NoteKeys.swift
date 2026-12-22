import Foundation
#if canImport(CryptoKit)
import CryptoKit
#else
import Crypto
#endif

enum NoteError: Error { case invalid, closed }

/// The type byte on each introduction is the longest display time that
/// participant accepts. Both introductions are bound into the verified session.
enum MessageTimer: UInt8, CaseIterable {
    case fifteen = 15, thirtyFive = 35
    var seconds: Int { Int(rawValue) }
    var milliseconds: Int { seconds * 1_000 }
    func agreed(with other: Self) -> Self {
        self == .thirtyFive && other == .thirtyFive ? .thirtyFive : .fifteen
    }
}

/// The Roomtone Note v3 envelope. The phone uses CryptoKit. Swift Crypto
/// provides the same API for the Linux interoperability tests only.
struct NoteKeys {
    static let introLength = 92, overhead = 21, capacity = 160
    static let maximum = capacity + overhead
    static let approved: UInt8 = 2, mutual: UInt8 = 3, text: UInt8 = 4, receipt: UInt8 = 5
    static let domain = "Roomtone Note v3"
    private let transmit: SymmetricKey
    private let receive: SymmetricKey
    private let transcript: Data
    let digits: String

    struct Introduction {
        private let key = P256.KeyAgreement.PrivateKey()
        let timer: MessageTimer
        var hello: Data { Data([timer.rawValue]) + key.publicKey.derRepresentation }

        func accept(_ packet: Data, identity: Identity) throws -> NoteKeys {
            guard packet.count == introLength, let type = packet.first, MessageTimer(rawValue: type) != nil,
                  packet.dropFirst() != hello.dropFirst()
            else { throw NoteError.invalid }
            let encoded = Data(packet.dropFirst())
            let peer = try P256.KeyAgreement.PublicKey(derRepresentation: encoded)
            guard peer.derRepresentation == encoded else { throw NoteError.invalid }
            let secret = try key.sharedSecretFromKeyAgreement(with: peer)
            let first = identity.transmit.precedes(identity.receive)
            let a = identity.transmit.wireBytes + hello
            let b = identity.receive.wireBytes + packet
            let context = Data(domain.utf8) + (first ? a + b : b + a)
            return NoteKeys(secret: secret, transcript: Data(SHA256.hash(data: context)), first: first)
        }
    }

    private init(secret: SharedSecret, transcript: Data, first: Bool) {
        self.transcript = transcript
        func derive(_ purpose: String) -> SymmetricKey {
            secret.hkdfDerivedSymmetricKey(using: SHA256.self, salt: transcript,
                sharedInfo: Data("\(Self.domain) \(purpose)".utf8), outputByteCount: 32)
        }
        let lower = derive("lower to higher"), higher = derive("higher to lower")
        transmit = first ? lower : higher
        receive = first ? higher : lower
        let value = derive("compare").withUnsafeBytes { bytes in
            bytes.prefix(4).reduce(UInt32(0)) { ($0 << 8) | UInt32($1) }
        }
        digits = String(format: "%06d", Int(value % 1_000_000))
    }

    private func nonce(_ head: Data) throws -> AES.GCM.Nonce {
        try AES.GCM.Nonce(data: Data(repeating: 0, count: 7) + head)
    }

    /// Called exactly once for each outgoing (type, number) per direction.
    /// Retries always reuse the stored, sealed bytes.
    func seal(kind: UInt8, field: UInt32 = 0, body: Data = Data()) throws -> Data {
        guard body.count <= Self.capacity else { throw NoteError.invalid }
        var head = Data([kind])
        withUnsafeBytes(of: field.bigEndian) { head.append(contentsOf: $0) }
        let box = try AES.GCM.seal(body, using: transmit, nonce: nonce(head), authenticating: transcript + head)
        return head + box.ciphertext + box.tag
    }

    func open(_ packet: Data) throws -> Data {
        guard (Self.overhead...Self.maximum).contains(packet.count) else { throw NoteError.invalid }
        let head = Data(packet.prefix(5))
        let encrypted = packet.dropFirst(5).dropLast(16)
        let box = try AES.GCM.SealedBox(nonce: nonce(head), ciphertext: encrypted, tag: packet.suffix(16))
        return try AES.GCM.open(box, using: receive, authenticating: transcript + head)
    }

    static func field(_ packet: Data) -> UInt32 {
        packet.dropFirst().prefix(4).reduce(UInt32(0)) { ($0 << 8) | UInt32($1) }
    }
}

enum NoteText {
    // Stop counting at byte 161, even when an entire document is pasted.
    static func fits(_ text: String) -> Bool {
        text.utf8.prefix(NoteKeys.capacity + 1).count <= NoteKeys.capacity
    }

    static func valid(_ text: String) -> Bool {
        guard fits(text),
              !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return false }
        return text.unicodeScalars.allSatisfy { scalar in
            switch scalar.value {
            case 0...31, 127...159, 0x2028...0x202E, 0x2066...0x2069: return false
            default: return true
            }
        }
    }

}
