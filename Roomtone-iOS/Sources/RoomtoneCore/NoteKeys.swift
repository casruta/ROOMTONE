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

/// The Roomtone Note v4 envelope. The phone uses CryptoKit. Swift Crypto
/// provides the same API for the Linux interoperability tests only.
struct NoteKeys {
    static let introLength = 92, commitmentLength = 33, overhead = 21, capacity = 160
    static let maximum = capacity + overhead
    static let commitment: UInt8 = 1, approved: UInt8 = 2, mutual: UInt8 = 3, text: UInt8 = 4, receipt: UInt8 = 5
    static let domain = "Roomtone Note v4"
    private let transmit: SymmetricKey
    private let receive: SymmetricKey
    private let transcript: Data
    let digits: String

    /// A promise to use one exact introduction. The public key inside is
    /// random, so the promise reveals nothing about it.
    static func commit(to hello: Data, from id: UUID) -> Data {
        let source = Data("\(domain) commit".utf8) + id.wireBytes + hello
        return Data([commitment]) + Data(SHA256.hash(data: source))
    }

    /// Six digits only detect someone between the phones if that person has to
    /// pick keys blind. So each phone first sends a commitment, and shows its
    /// own key only once the other phone's key can no longer change. An
    /// interceptor then gets one guess in a million, not a search.
    struct Introduction {
        private let key = P256.KeyAgreement.PrivateKey()
        private let identity: Identity
        private let hello: Data
        private var held: Data?
        let timer: MessageTimer
        let commitment: Data

        init(_ identity: Identity, timer: MessageTimer) {
            self.identity = identity
            self.timer = timer
            hello = Data([timer.rawValue]) + key.publicKey.derRepresentation
            commitment = NoteKeys.commit(to: hello, from: identity.transmit)
        }

        /// Nil until the other phone's key is fixed.
        var revealed: Data? { held == nil ? nil : hello }

        /// Keep the first commitment from the other phone. Later ones never replace it.
        mutating func hold(_ packet: Data) -> Bool {
            guard held == nil, packet.count == commitmentLength, packet.first == NoteKeys.commitment,
                  packet != commitment else { return false }
            held = Data(packet)
            return true
        }

        mutating func accept(_ packet: Data) throws -> NoteKeys {
            guard packet.count == introLength, let type = packet.first, MessageTimer(rawValue: type) != nil,
                  packet.dropFirst() != hello.dropFirst()
            else { throw NoteError.invalid }
            let claim = NoteKeys.commit(to: packet, from: identity.receive)
            guard held == nil || held == claim else { throw NoteError.invalid }
            let encoded = Data(packet.dropFirst())
            let peer = try P256.KeyAgreement.PublicKey(derRepresentation: encoded)
            guard peer.derRepresentation == encoded else { throw NoteError.invalid }
            let secret = try key.sharedSecretFromKeyAgreement(with: peer)
            let first = identity.transmit.precedes(identity.receive)
            let a = identity.transmit.wireBytes + hello
            let b = identity.receive.wireBytes + packet
            let context = Data(domain.utf8) + (first ? a + b : b + a)
            // With nothing held, our key is still hidden. A key that arrives first is fixed here instead.
            held = claim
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
