import Foundation
#if canImport(CryptoKit)
import CryptoKit
#else
import Crypto
#endif

enum RoomError: Error { case invalid }

/// The first byte of everything the two phones send each other.
enum Frame {
    static let commitment: UInt8 = 1, hello: UInt8 = 2, enter: UInt8 = 3
    static let text: UInt8 = 4, receipt: UInt8 = 5, leave: UInt8 = 6, refused: UInt8 = 7
    static let signal: UInt8 = 8
}

/// Fresh keys for two phones in one room. Nobody using the app has to think
/// about this. The phone uses CryptoKit, and Swift Crypto provides the same
/// API for tests on Linux.
struct RoomKeys {
    static let helloLength = 92, commitmentLength = 33, overhead = 21, capacity = 1_000
    static let maximum = capacity + overhead
    static let domain = "Roomtone room v5"
    private let transmit: SymmetricKey
    private let receive: SymmetricKey
    private let transcript: Data
    /// The same on both phones only if they share keys and typed the same password.
    let safetyNumber: String

    /// A promise to use one exact key. The key is random, so the promise reveals nothing about it.
    static func commit(to hello: Data, from role: RoomRole, in room: Room) -> Data {
        let source = Data("\(domain) commit \(role.rawValue)".utf8) + room.id.wireBytes + hello
        return Data([Frame.commitment]) + Data(SHA256.hash(data: source))
    }

    /// Each phone first promises a key, and shows it only once the other
    /// phone's key can no longer change. Otherwise someone between the phones
    /// could search for keys that make both safety numbers match.
    struct Introduction {
        private let key = P256.KeyAgreement.PrivateKey()
        private let room: Room
        private let role: RoomRole
        private let hello: Data
        private var held: Data?
        let commitment: Data

        init(_ room: Room, role: RoomRole) {
            self.room = room
            self.role = role
            hello = Data([Frame.hello]) + key.publicKey.derRepresentation
            commitment = RoomKeys.commit(to: hello, from: role, in: room)
        }

        /// Nil until the other phone's key is fixed.
        var revealed: Data? { held == nil ? nil : hello }

        /// Keep the first commitment from the other phone. Later ones never replace it.
        mutating func hold(_ packet: Data) -> Bool {
            guard held == nil, packet.count == commitmentLength, packet.first == Frame.commitment,
                  packet != commitment else { return false }
            held = Data(packet)
            return true
        }

        mutating func accept(_ packet: Data) throws -> RoomKeys {
            guard packet.count == helloLength, packet.first == Frame.hello, packet != hello
            else { throw RoomError.invalid }
            let claim = RoomKeys.commit(to: packet, from: role.other, in: room)
            guard held == nil || held == claim else { throw RoomError.invalid }
            let encoded = Data(packet.dropFirst())
            let peer = try P256.KeyAgreement.PublicKey(derRepresentation: encoded)
            guard peer.derRepresentation == encoded else { throw RoomError.invalid }
            let secret = try key.sharedSecretFromKeyAgreement(with: peer)
            let host = role == .host ? hello : packet, guest = role == .host ? packet : hello
            let password = Data(SHA256.hash(data: Data("\(domain) password\0\(room.password)".utf8)))
            let context = Data(domain.utf8) + room.id.wireBytes + host + guest + password
            // With nothing held, our key is still hidden. A key that arrives first is fixed here instead.
            held = claim
            return RoomKeys(secret: secret, transcript: Data(SHA256.hash(data: context)), role: role)
        }
    }

    private init(secret: SharedSecret, transcript: Data, role: RoomRole) {
        self.transcript = transcript
        func derive(_ purpose: String) -> SymmetricKey {
            secret.hkdfDerivedSymmetricKey(using: SHA256.self, salt: transcript,
                sharedInfo: Data("\(Self.domain) \(purpose)".utf8), outputByteCount: 32)
        }
        let host = derive("from host"), guest = derive("from guest")
        transmit = role == .host ? host : guest
        receive = role == .host ? guest : host
        let value = derive("safety number").withUnsafeBytes { bytes in
            bytes.prefix(4).reduce(UInt32(0)) { ($0 << 8) | UInt32($1) }
        }
        safetyNumber = String(format: "%06d", Int(value % 1_000_000))
    }

    private func nonce(_ head: Data) throws -> AES.GCM.Nonce {
        try AES.GCM.Nonce(data: Data(repeating: 0, count: 7) + head)
    }

    /// Called exactly once for each outgoing (kind, field). Retries reuse the sealed bytes.
    func seal(_ kind: UInt8, field: UInt32 = 0, body: Data = Data()) throws -> Data {
        guard body.count <= Self.capacity else { throw RoomError.invalid }
        var head = Data([kind])
        withUnsafeBytes(of: field.bigEndian) { head.append(contentsOf: $0) }
        let box = try AES.GCM.seal(body, using: transmit, nonce: nonce(head), authenticating: transcript + head)
        return head + box.ciphertext + box.tag
    }

    func open(_ packet: Data) throws -> Data {
        guard (Self.overhead...Self.maximum).contains(packet.count) else { throw RoomError.invalid }
        let head = Data(packet.prefix(5))
        let box = try AES.GCM.SealedBox(nonce: nonce(head), ciphertext: packet.dropFirst(5).dropLast(16),
                                        tag: packet.suffix(16))
        return try AES.GCM.open(box, using: receive, authenticating: transcript + head)
    }

    static func field(_ packet: Data) -> UInt32 {
        packet.dropFirst().prefix(4).reduce(UInt32(0)) { ($0 << 8) | UInt32($1) }
    }
}

enum RoomRole: String {
    case host, guest
    var other: Self { self == .host ? .guest : .host }
}
