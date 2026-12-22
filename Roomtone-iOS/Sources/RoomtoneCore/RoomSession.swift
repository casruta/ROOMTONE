import Foundation

/// Two people in one room, from the first key to the last message. It knows
/// nothing about Bluetooth, so the connection can drop and come back while
/// this carries on. Everything stays in memory.
final class RoomSession {
    enum State { case meeting, together, refused, over }
    /// How the other phone is doing, as far as it can tell us.
    enum Signal: UInt8 { case good, weak, away }
    enum Event: Equatable { case nothing, entered, refused, message, left }

    struct Message: Equatable, Identifiable {
        enum Delivery { case received, sending, slow, delivered, failed }
        let id: Int
        let sender: String
        let body: String
        let mine: Bool
        let at: Int
        var delivery: Delivery
    }

    let role: RoomRole
    let me: String
    let started: Int
    private(set) var state = State.meeting
    private(set) var partner: String?
    private(set) var messages: [Message] { didSet { revision += 1 } }
    /// Goes up whenever a message is added or its delivery changes.
    private(set) var revision = 0
    private(set) var partnerSignal = Signal.good
    var safetyNumber: String? { state == .together ? keys?.safetyNumber : nil }

    private var introduction: RoomKeys.Introduction?
    private var keys: RoomKeys?
    // What we send while meeting: our commitment, then our key, then our key and sealed name.
    private var offer: Data
    private var otherHello: Data?, answer: Data?, receipt: Data?, farewell: Data?
    private var answerDue = false, receiptDue = false, refusals = 0
    private var queue: [Int] = [], pending: Data?, lastVerified: Data?
    private var serial: UInt32 = 0, seen: UInt32 = 0
    private var offerAt = 0, retryAt = 0
    private var reported = Signal.good, signal: Data?, signalSends = 0, signalAt = 0
    private var signalSerial: UInt32 = 0, signalSeen: UInt32 = 0

    /// Messages from an earlier visit stay on screen. They are never sent again.
    init(_ room: Room, role: RoomRole, me: String, now: Int, history: [Message] = [], version: Int = 0) {
        self.role = role
        self.me = me
        started = now
        messages = history
        revision = version
        let intro = RoomKeys.Introduction(room, role: role)
        introduction = intro
        offer = intro.commitment
        giveUpOnUnsent()
    }

    private func mark(_ id: Int, _ delivery: Message.Delivery) {
        if let i = messages.lastIndex(where: { $0.id == id }) { messages[i].delivery = delivery }
    }

    private func giveUpOnUnsent() {
        for i in messages.indices where messages[i].delivery == .sending || messages[i].delivery == .slow {
            messages[i].delivery = .failed
        }
        queue = []
        pending = nil
    }

    /// Works while the connection is down too. Messages wait their turn.
    @discardableResult
    func send(_ text: String, at now: Int) -> Bool {
        let body = RoomText.clean(text)
        guard state == .together, !body.isEmpty, RoomText.fits(body), Int(serial) + queue.count < 65_000
        else { return false }
        let id = (messages.last?.id ?? 0) + 1
        messages.append(Message(id: id, sender: me, body: body, mine: true, at: now, delivery: .sending))
        queue.append(id)
        return true
    }

    /// The connection is new or back. Try again right away.
    func resume(at now: Int) {
        offerAt = now
        retryAt = now
        partnerSignal = .good
        reported = .good
        signalSends = 0
    }

    /// Let the other phone know about a weak signal, or that we are in another app.
    func report(_ value: Signal, at now: Int) {
        guard state == .together, value != reported, let keys else { return }
        signalSerial += 1
        guard let frame = try? keys.seal(Frame.signal, field: signalSerial, body: Data([value.rawValue])) else { return }
        reported = value
        signal = frame
        signalSends = 2 // in case one gets lost
        signalAt = now
    }

    func leave() {
        guard state == .together else { state = .over; return }
        farewell = try? keys?.seal(Frame.leave)
        state = .over
        giveUpOnUnsent()
    }

    private func reveal(at now: Int) {
        guard let hello = introduction?.revealed, offer != hello else { return }
        offer = hello
        offerAt = now
    }

    private func sealedName() throws -> Data? {
        guard let keys else { return nil }
        return offer + (try keys.seal(Frame.enter, body: Data(me.utf8)))
    }

    private func meet(_ data: Data, at now: Int) throws -> Event {
        let size = RoomKeys.helloLength
        guard data.count == size || data.count > size + RoomKeys.overhead else { return .nothing }
        let hello = Data(data.prefix(size))
        if introduction != nil {
            keys = try introduction?.accept(hello)
            reveal(at: now)
            otherHello = hello
            introduction = nil
            if role == .guest, let entry = try sealedName() {
                // The guest shows that it has the password first.
                offer = entry
                offerAt = now
            }
        }
        guard hello == otherHello, let keys, data.count > size else { return .nothing }
        let entry = Data(data.dropFirst(size))
        guard entry.first == Frame.enter, RoomKeys.field(entry) == 0 else { return .nothing }
        guard let plain = try? keys.open(entry), let text = String(data: plain, encoding: .utf8),
              let name = PersonName.clean(text) else {
            guard role == .host, state == .meeting else { return .nothing }
            state = .refused
            refusals = 3
            offerAt = now
            return .refused
        }
        if role == .host { answerDue = true }
        guard state == .meeting else { return .nothing }
        if role == .host { answer = try sealedName() }
        partner = name
        state = .together
        return .entered
    }

    private func acknowledge(_ number: UInt32) {
        guard number == serial, pending != nil, let id = queue.first else { return }
        mark(id, .delivered)
        queue.removeFirst()
        pending = nil
    }

    func receive(_ data: Data, at now: Int) -> Event {
        guard state != .over, let kind = data.first, data.count <= RoomKeys.maximum else { return .nothing }
        do {
            switch kind {
            case Frame.commitment:
                if introduction?.hold(data) == true { reveal(at: now) }
                return .nothing
            case Frame.hello:
                return try meet(data, at: now)
            case Frame.refused:
                guard role == .guest, state == .meeting, keys != nil, data.count == 1 else { return .nothing }
                state = .refused
                return .refused
            default: break
            }
            guard state == .together, let keys, data.count >= RoomKeys.overhead else { return .nothing }
            let field = RoomKeys.field(data)
            switch kind {
            case Frame.receipt:
                guard field == serial, pending != nil, try keys.open(data).isEmpty else { return .nothing }
                acknowledge(field)
            case Frame.signal:
                guard field > signalSeen, let raw = try keys.open(data).first, let value = Signal(rawValue: raw)
                else { return .nothing }
                signalSeen = field
                partnerSignal = value
            case Frame.leave:
                guard field == 0, try keys.open(data).isEmpty else { return .nothing }
                state = .over
                giveUpOnUnsent()
                return .left
            case Frame.text:
                let number = field >> 16
                guard number > 0, number >= seen else { return .nothing }
                if number == seen {
                    // Our receipt got lost. Repeat it, and never show the text twice.
                    if data == lastVerified { receiptDue = true }
                    return .nothing
                }
                guard let text = String(data: try keys.open(data), encoding: .utf8) else { return .nothing }
                let body = RoomText.clean(text)
                guard !body.isEmpty else { return .nothing }
                receipt = try keys.seal(Frame.receipt, field: number)
                acknowledge(field & 0xffff)
                seen = number
                lastVerified = data
                receiptDue = true
                messages.append(Message(id: (messages.last?.id ?? 0) + 1, sender: partner ?? "", body: body,
                                        mine: false, at: now, delivery: .received))
                return .message
            default: break
            }
        } catch {
            // Never show or acknowledge anything that did not verify.
        }
        return .nothing
    }

    /// Ask only when a whole frame can go out.
    func nextPacket(at now: Int) -> Data? {
        switch state {
        case .meeting:
            guard now >= offerAt else { return nil }
            offerAt = now + 1_400
            return offer
        case .refused:
            guard refusals > 0, now >= offerAt else { return nil }
            refusals -= 1
            offerAt = now + 300
            return Data([Frame.refused])
        case .over:
            defer { farewell = nil }
            return farewell
        case .together: break
        }
        if answerDue, let answer { answerDue = false; return answer }
        if signalSends > 0, now >= signalAt, let signal {
            signalSends -= 1
            signalAt = now + 2_000
            return signal
        }
        if receiptDue, let receipt { receiptDue = false; return receipt }
        if pending == nil, let id = queue.first, let keys,
           let text = messages.last(where: { $0.id == id })?.body {
            serial += 1
            pending = try? keys.seal(Frame.text, field: serial << 16 | seen, body: Data(text.utf8))
            retryAt = now
        }
        guard now >= retryAt, let pending else { return nil }
        retryAt = now + 2_000
        return pending
    }

    /// Say so when a message has been waiting a while. It still goes out when it can.
    func advance(_ now: Int) {
        guard state == .together else { return }
        for id in queue {
            if let i = messages.lastIndex(where: { $0.id == id }), messages[i].delivery == .sending,
               now - messages[i].at >= 9_000 { messages[i].delivery = .slow }
        }
    }
}
