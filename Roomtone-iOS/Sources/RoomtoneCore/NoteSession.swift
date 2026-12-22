import Foundation

/// Owned by a single foreground session on the main queue. The adapter calls
/// nextPacket only when it can start a whole transfer. No history or disk I/O.
final class NoteSession {
    enum Delivery: Equatable { case none, waiting, delivered, uncertain }
    struct Note: Equatable {
        let body: String
        let expires: Int
    }

    /// Counts actual user-initiated notes. No extra traffic, distance guesses,
    /// message bodies, history or radio addresses go into this meter.
    struct DeliveryCheck: Equatable {
        var sent = 0, confirmed = 0, received = 0
        var latestDelayMS: Int?
    }
    private(set) var check = DeliveryCheck()
    private var measuredAt: Int?

    func resetCheck() {
        guard ready, delivery != .waiting else { return }
        check = DeliveryCheck()
        measuredAt = nil
    }

    private let identity: Identity
    let started: Int
    var end: Int { started + 300_000 }
    var deadline: Int { ready ? end : started + 90_000 }
    private(set) var sent: Note?
    private(set) var received: Note?
    private(set) var delivery = Delivery.none
    private(set) var confirmed = false
    private(set) var partnerConfirmed = false
    private(set) var closed = false
    var ready: Bool { !closed && confirmed && partnerConfirmed }
    var digits: String? { keys?.digits }

    private var introduction: NoteKeys.Introduction?
    private var keys: NoteKeys?
    private var hello: Data, otherHello: Data?, approval: Data?, mutual: Data?
    private var lastVerified: Data?, pending: Data?, receipt: Data?
    private var sendReceipt = false, serial: UInt32 = 0, seen: UInt32 = 0
    private var helloDue = 0, mutualUntil = 0, retryAt = 0, giveUp = 0

    init(_ identity: Identity, now: Int) {
        self.identity = identity
        started = now
        let intro = NoteKeys.Introduction()
        introduction = intro
        hello = intro.hello
    }

    @discardableResult
    func confirm(at now: Int) throws -> Bool {
        advance(now)
        guard !closed, !confirmed, let keys else { return false }
        do {
            approval = hello + (try keys.seal(kind: NoteKeys.approved))
            mutual = hello + (try keys.seal(kind: NoteKeys.mutual))
        } catch {
            close()
            throw error
        }
        confirmed = true
        helloDue = now
        mutualUntil = now + 3_000
        return true
    }

    func canSend(_ text: String, at now: Int) -> Bool {
        ready && delivery != .waiting && serial < 65_535 && NoteText.valid(text)
            && end - now >= NoteText.lifetime(text)
    }

    @discardableResult
    func send(_ text: String, at now: Int) throws -> Bool {
        advance(now)
        guard canSend(text, at: now), let keys else { return false }
        serial += 1
        let field = serial << 16 | seen
        do {
            pending = try keys.seal(kind: NoteKeys.text, field: field, body: Data(text.utf8))
        } catch {
            close()
            throw error
        }
        delivery = .waiting
        measuredAt = now
        check.sent += 1
        sent = Note(body: text, expires: now + NoteText.lifetime(text))
        retryAt = now
        giveUp = now + 9_000
        return true
    }

    private func meet(_ data: Data, at now: Int) throws {
        let size = NoteKeys.introLength
        guard data.count == size || data.count == size + NoteKeys.overhead else { return }
        let key = Data(data.prefix(size))
        if let intro = introduction {
            keys = try intro.accept(key, identity: identity)
            otherHello = key
            introduction = nil
        }
        guard key == otherHello, let keys, data.count > size else { return }
        let proof = Data(data.dropFirst(size))
        guard proof.first == NoteKeys.approved || proof.first == NoteKeys.mutual,
              NoteKeys.field(proof) == 0, try keys.open(proof).isEmpty else { return }
        if !partnerConfirmed || proof.first == NoteKeys.approved {
            helloDue = now
            mutualUntil = now + 3_000
        }
        partnerConfirmed = true
    }

    private func acknowledge(_ number: UInt32, at now: Int) {
        if number == serial, delivery == .waiting || delivery == .uncertain {
            delivery = .delivered
            if let start = measuredAt {
                check.confirmed += 1
                check.latestDelayMS = max(0, now - start)
                measuredAt = nil
            }
            pending = nil
        }
    }

    func receive(_ data: Data, at now: Int) {
        advance(now)
        guard !closed, let kind = data.first, data.count <= NoteKeys.maximum else { return }
        do {
            if kind == NoteKeys.hello {
                try meet(data, at: now)
                return
            }
            guard ready, let keys, data.count >= NoteKeys.overhead else { return }
            let field = NoteKeys.field(data)
            if kind == NoteKeys.receipt {
                guard field == serial, delivery == .waiting || delivery == .uncertain,
                      data.count == NoteKeys.overhead,
                      try keys.open(data).isEmpty else { return }
                acknowledge(field, at: now)
                return
            }
            let number = field >> 16
            guard kind == NoteKeys.text, number > 0, number >= seen, data.count > NoteKeys.overhead
            else { return }
            if number == seen {
                if data == lastVerified, receipt != nil { sendReceipt = true }
                return
            }
            let plain = try keys.open(data)
            guard let body = String(data: plain, encoding: .utf8), NoteText.valid(body) else { return }
            let ack = try keys.seal(kind: NoteKeys.receipt, field: number)
            acknowledge(field & 0xffff, at: now)
            seen = number
            check.received += 1
            received = Note(body: body, expires: min(end, now + NoteText.lifetime(body)))
            lastVerified = data
            receipt = ack
            sendReceipt = true
        } catch {
            // Never display or acknowledge input which did not verify.
        }
    }

    /// Retrying an encrypted frame never changes its contents or lifetime.
    func nextPacket(at now: Int) -> Data? {
        advance(now)
        guard !closed else { return nil }
        if !ready {
            guard now >= helloDue else { return nil }
            // Once we have heard the peer, reduce repeats while the people compare.
            helloDue = now + (keys != nil && !confirmed ? 4_000 : 1_400)
            return confirmed ? approval : hello
        }
        if sendReceipt, let receipt {
            sendReceipt = false
            return receipt
        }
        if now >= helloDue, now < mutualUntil {
            helloDue = now + 1_400
            return mutual
        }
        if now >= retryAt, let pending {
            retryAt = now + 2_000
            return pending
        }
        return nil
    }

    func advance(_ now: Int) {
        guard !closed else { return }
        if now >= deadline { close(); return }
        if delivery == .waiting, now >= giveUp { delivery = .uncertain; pending = nil }
        if let value = sent, now >= value.expires { sent = nil; delivery = .none; measuredAt = nil }
        if let value = received, now >= value.expires {
            received = nil
            lastVerified = nil
            receipt = nil
            sendReceipt = false
        }
    }

    func close() {
        closed = true
        check = DeliveryCheck()
        measuredAt = nil
        sent = nil
        received = nil
        delivery = .none
        confirmed = false
        partnerConfirmed = false
        introduction = nil
        keys = nil
        hello = Data()
        otherHello = nil
        approval = nil
        mutual = nil
        lastVerified = nil
        pending = nil
        receipt = nil
        sendReceipt = false
    }
}
