import Foundation

/// Owned by a single foreground session on the main queue. The adapter calls
/// nextPacket only when it can start a whole transfer. No history or disk I/O.
final class NoteSession {
    enum Delivery: Equatable { case none, waiting, delivered, uncertain }
    struct Note: Equatable, Identifiable {
        // Separate ID spaces so simultaneous sends and identical text are distinct.
        let id: Int
        let body: String
        let created: Int
        let expires: Int
        var delivery: Delivery
        var mine: Bool { id < 0 }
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

    let started: Int
    var end: Int { started + 300_000 }
    var deadline: Int { ready ? end : started + 90_000 }
    private(set) var timer: MessageTimer
    private(set) var messages: [Note] = []
    var sent: Note? { messages.last(where: { $0.mine }) }
    var received: Note? { messages.last(where: { !$0.mine }) }
    var delivery: Delivery { sent?.delivery ?? .none }
    private func updateDelivery(_ status: Delivery) {
        if let i = messages.lastIndex(where: { $0.id == -Int(serial) }) {
            messages[i].delivery = status
        }
    }
    private(set) var confirmed = false
    private(set) var partnerConfirmed = false
    private(set) var closed = false
    var ready: Bool { !closed && confirmed && partnerConfirmed }
    var digits: String? { keys?.digits }

    private var introduction: NoteKeys.Introduction?
    private var keys: NoteKeys?
    // What we send before confirming: our commitment, then our key once the other phone's key is fixed.
    private var offer: Data
    private var otherHello: Data?, approval: Data?, mutual: Data?
    private var lastVerified: Data?, pending: Data?, receipt: Data?
    private var sendReceipt = false, serial: UInt32 = 0, seen: UInt32 = 0
    private var helloDue = 0, mutualUntil = 0, retryAt = 0, giveUp = 0

    init(_ identity: Identity, now: Int, timer: MessageTimer = .fifteen) {
        started = now
        self.timer = timer
        let intro = NoteKeys.Introduction(identity, timer: timer)
        introduction = intro
        offer = intro.commitment
    }

    @discardableResult
    func confirm(at now: Int) throws -> Bool {
        advance(now)
        guard !closed, !confirmed, let keys else { return false }
        do {
            approval = offer + (try keys.seal(kind: NoteKeys.approved))
            mutual = offer + (try keys.seal(kind: NoteKeys.mutual))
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
            && end - now >= timer.milliseconds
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
        measuredAt = now
        check.sent += 1
        messages.append(Note(id: -Int(serial), body: text, created: now,
                             expires: now + timer.milliseconds, delivery: .waiting))
        retryAt = now
        giveUp = now + 9_000
        return true
    }

    private func reveal(at now: Int) {
        guard let hello = introduction?.revealed, offer != hello else { return }
        offer = hello
        helloDue = now
    }

    private func meet(_ data: Data, at now: Int) throws {
        let size = NoteKeys.introLength
        guard data.count == size || data.count == size + NoteKeys.overhead else { return }
        let key = Data(data.prefix(size))
        if introduction != nil, let kind = key.first, let offered = MessageTimer(rawValue: kind) {
            keys = try introduction?.accept(key)
            reveal(at: now)
            timer = timer.agreed(with: offered)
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
            updateDelivery(.delivered)
            if let start = measuredAt {
                check.confirmed += 1
                check.latestDelayMS = max(0, now - start)
                measuredAt = nil
            }
            pending = nil
        }
    }

    /// True only for the first display of a verified message. Radio traffic,
    /// confirmation, delivery receipts and retransmissions are silent.
    @discardableResult
    func receive(_ data: Data, at now: Int) -> Bool {
        advance(now)
        guard !closed, let kind = data.first, data.count <= NoteKeys.maximum else { return false }
        do {
            if kind == NoteKeys.commitment {
                if introduction?.hold(data) == true { reveal(at: now) }
                return false
            }
            if MessageTimer(rawValue: kind) != nil {
                try meet(data, at: now)
                return false
            }
            guard ready, let keys, data.count >= NoteKeys.overhead else { return false }
            let field = NoteKeys.field(data)
            if kind == NoteKeys.receipt {
                guard field == serial, delivery == .waiting || delivery == .uncertain,
                      data.count == NoteKeys.overhead,
                      try keys.open(data).isEmpty else { return false }
                acknowledge(field, at: now)
                return false
            }
            let number = field >> 16
            guard kind == NoteKeys.text, number > 0, number >= seen, data.count > NoteKeys.overhead
            else { return false }
            if number == seen {
                if data == lastVerified, receipt != nil { sendReceipt = true }
                return false
            }
            let plain = try keys.open(data)
            guard let body = String(data: plain, encoding: .utf8), NoteText.valid(body) else { return false }
            let ack = try keys.seal(kind: NoteKeys.receipt, field: number)
            acknowledge(field & 0xffff, at: now)
            seen = number
            check.received += 1
            messages.append(Note(id: Int(number), body: body, created: now,
                                 expires: min(end, now + timer.milliseconds), delivery: .none))
            lastVerified = data
            receipt = ack
            sendReceipt = true
            return true
        } catch {
            // Never display or acknowledge input which did not verify.
            return false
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
            return confirmed ? approval : offer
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
        if delivery == .waiting, now >= giveUp { updateDelivery(.uncertain); pending = nil }
        if let oldest = messages.first, now >= oldest.expires {
            messages.removeAll { now >= $0.expires }
            if sent == nil { measuredAt = nil }
            if received == nil {
                lastVerified = nil
                receipt = nil
                sendReceipt = false
            }
        }
    }

    func close() {
        closed = true
        check = DeliveryCheck()
        measuredAt = nil
        messages.removeAll()
        timer = .fifteen
        confirmed = false
        partnerConfirmed = false
        introduction = nil
        keys = nil
        offer = Data()
        otherHello = nil
        approval = nil
        mutual = nil
        lastVerified = nil
        pending = nil
        receipt = nil
        sendReceipt = false
    }
}
