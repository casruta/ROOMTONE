import Foundation
import Combine

/// What the phone remembers between visits, so a room agreed on beforehand is
/// ready when there is no internet.
struct SavedRoom: Equatable {
    var name = "", room = "", password = ""
    var hosting = true
}

/// The room the person is in. Taps, timers and Bluetooth all run on the main
/// queue. Messages live only here and are gone after leaving.
final class SessionModel: ObservableObject {
    enum Status: Equatable {
        case starting   // Bluetooth is getting ready
        case waiting    // nobody else here yet
        case joining    // found each other, opening the room
        case together
        case reconnecting
        case closed     // the host left
    }

    /// What to tell the person about the other phone.
    enum Range: Equatable { case good, weak, lost, away }

    @Published var saved: SavedRoom
    @Published var draft = ""
    @Published var taps = true
    @Published private(set) var tooLong = false
    @Published private(set) var room: Room?
    @Published private(set) var status = Status.starting
    @Published private(set) var messages: [RoomSession.Message] = []
    private(set) var revision = 0
    @Published private(set) var partner: String?
    @Published private(set) var safetyNumber: String?
    /// Something the person should read, on the first screen or in the room.
    @Published private(set) var notice = ""
    /// Bluetooth is off or not allowed. Clears by itself once that is fixed.
    @Published private(set) var problem: String?
    /// True after a while without finding anyone.
    @Published private(set) var stillLooking = false
    @Published private(set) var range = Range.good

    var hosting: Bool { saved.hosting }

    private var me = ""
    private var session: RoomSession?
    private var link: BluetoothLink?
    private var goodbye: (link: BluetoothLink, until: Int)?
    private var timer: Timer?
    private var lastDraft = ""
    private var freshLink = false
    private var linkedAt: Int?
    private var retryAt: Int?
    private var lookingSince = 0
    private var pausedAt: Int?
    private var lostAt: Int?
    private var strength: Double?
    private var weak = false
    private var measureAt = 0
    private let clock: () -> Int
    private let remember: (SavedRoom) -> Void
    private let onIncoming: () -> Void
    private let onRange: (Bool) -> Void

    init(saved: SavedRoom = SavedRoom(), remember: @escaping (SavedRoom) -> Void = { _ in },
         onIncoming: @escaping () -> Void = {}, onRange: @escaping (Bool) -> Void = { _ in }, clock: (() -> Int)? = nil) {
        self.saved = saved
        self.remember = remember
        self.onIncoming = onIncoming
        self.onRange = onRange
        let epoch = ContinuousClock.now
        self.clock = clock ?? {
            let parts = epoch.duration(to: .now).components
            return Int(parts.seconds) * 1_000 + Int(parts.attoseconds / 1_000_000_000_000_000)
        }
    }

    /// A message to send people beforehand. Nil until the room has a name.
    var invitation: String? {
        guard let room = room ?? (try? Room(saved.room, password: saved.password)) else { return nil }
        let password = room.password.isEmpty ? "" : "\nPassword: \(room.password)"
        return "Let’s talk on Roomtone. It works nearby without internet.\nRoom: \(room.name)\(password)\n"
            + "Open Roomtone, choose Join and enter these."
    }

    func enter() {
        guard room == nil else { return }
        guard let name = PersonName.clean(saved.name) else {
            notice = "Enter your name, up to \(PersonName.limit) characters."
            return
        }
        let next: Room
        do { next = try Room(saved.room, password: saved.password) }
        catch Room.Invalid.password {
            notice = "Use a password of up to \(Room.passwordLimit) characters."
            return
        } catch {
            notice = "Enter a room name, up to \(Room.nameLimit) characters."
            return
        }
        me = name
        saved.name = name
        saved.room = next.name
        saved.password = next.password
        remember(saved)
        finishGoodbye()
        room = next
        notice = ""
        status = .starting
        lookingSince = clock()
        startTimer()
        connect()
    }

    private func startTimer() {
        guard timer == nil else { return }
        // Sending and receiving happen right away. This only handles retries and
        // timeouts, so it can be slow and let the phone rest in between.
        let timer = Timer(timeInterval: 0.25, repeats: true) { [weak self] _ in self?.tick() }
        timer.tolerance = 0.1
        RunLoop.main.add(timer, forMode: .common)
        self.timer = timer
    }

    private func connect() {
        guard let room else { return }
        link?.close()
        retryAt = nil
        linkedAt = nil
        link = BluetoothLink(role: hosting ? .host : .guest, room: room.id, clock: clock) {
            [weak self] in self?.handle($0)
        }
        link?.start()
    }

    private func handle(_ event: BluetoothLink.Event) {
        guard let room else { return }
        let now = clock()
        switch event {
        case .waiting:
            problem = nil
            status = session?.state == .together ? .reconnecting : .waiting
        case .connecting:
            if session?.state != .together { status = .joining }
        case .connected:
            problem = nil
            linkedAt = now
            freshLink = true
            stillLooking = false
            lostAt = nil
            strength = nil
            weak = false
            if let session, session.state == .together {
                session.resume(at: now)
                status = .together
            } else {
                meet(in: room)
            }
        case .packet(let data):
            // After a break the other phone may have started over. Meet again.
            if freshLink, data.first == Frame.commitment, session?.state == .together { meet(in: room) }
            receive(data, at: now)
        case .strength(let value):
            measured(Double(value), at: now)
        case .lost(let reason):
            if session?.state == .together, lostAt == nil { lostAt = now }
            link = nil
            linkedAt = nil
            problem = reason
            retryAt = now + (reason == nil ? 300 : 2_000)
            if status != .closed { status = session?.state == .together ? .reconnecting : .waiting }
        }
        tick()
    }

    /// Smooth the readings, because one turn of the body can swing them a lot.
    private func measured(_ value: Double, at now: Int) {
        let average = strength.map { $0 * 0.6 + value * 0.4 } ?? value
        strength = average
        if average <= Self.weakBelow { weak = true } else if average >= Self.strongAbove { weak = false }
        // The app runs on for a few seconds in the background. Keep saying it is away.
        if pausedAt == nil { session?.report(weak ? .weak : .good, at: now) }
    }

    // Starting points for a phone in the hand. Tune them after trying real phones.
    static let weakBelow = -88.0, strongAbove = -82.0

    private func updateRange(_ now: Int) {
        var next = Range.good
        if status == .together || status == .reconnecting, problem == nil {
            if session?.partnerSignal == .away { next = .away }
            else if status == .reconnecting {
                // Short breaks fix themselves. Say something once it lasts.
                if let lostAt, now - lostAt >= 3_000 { next = .lost }
            } else if weak || session?.partnerSignal == .weak { next = .weak }
        }
        guard next != range else { return }
        let before = range
        range = next
        if taps, next == .lost { onRange(false) }
        if taps, before == .lost, status == .together { onRange(true) }
    }

    private func meet(in room: Room) {
        session = RoomSession(room, role: hosting ? .host : .guest, me: me, history: messages, version: revision + 1)
        status = .joining
    }

    private func receive(_ data: Data, at now: Int) {
        guard let session else { return }
        switch session.receive(data, at: now) {
        case .nothing: break
        case .entered:
            freshLink = false
            notice = ""
            status = .together
        case .message:
            freshLink = false
            if taps { onIncoming() }
        case .refused:
            if hosting {
                notice = "Someone tried to join with a different password."
            } else {
                let hint = saved.password.isEmpty ? "This room needs a password." : "That password doesn’t match this room."
                leave(hint)
            }
        case .left:
            let name = session.partner ?? "The other person"
            sync()
            self.session = nil
            if hosting {
                notice = "\(name) left the room."
                partner = nil
                lookingSince = now
                status = .waiting
                connect()
            } else {
                notice = "\(name) closed the room."
                status = .closed
                link?.close()
                link = nil
            }
        }
    }

    func tick() {
        let now = clock()
        if let goodbye, now >= goodbye.until { finishGoodbye() }
        guard room != nil else {
            if goodbye == nil { timer?.invalidate(); timer = nil }
            return
        }
        link?.checkProgress()
        if let retryAt, now >= retryAt, status != .closed { connect() }
        if let session {
            session.advance(now)
            if session.state == .meeting || session.state == .refused, let linkedAt, now - linkedAt >= 15_000 { connect() }
            else if let link, link.canSend, let packet = session.nextPacket(at: now) { link.send(packet) }
        }
        if status == .together, !hosting, now >= measureAt {
            measureAt = now + 2_000
            link?.measure()
        }
        updateRange(now)
        let alone = status == .waiting || status == .reconnecting
        if alone, now - lookingSince >= 20_000 { if !stillLooking { stillLooking = true } }
        else if !alone { lookingSince = now; if stillLooking { stillLooking = false } }
        sync()
    }

    /// Publish only what changed, so the screen redraws when it has to.
    private func sync() {
        guard let session else {
            if safetyNumber != nil { safetyNumber = nil }
            return
        }
        if revision != session.revision {
            revision = session.revision
            messages = session.messages
        }
        if let name = session.partner, partner != name { partner = name }
        if session.state != .meeting, safetyNumber != session.safetyNumber { safetyNumber = session.safetyNumber }
    }

    // MARK: Writing

    /// The Send key adds a line break to this kind of text field. Treat it as Send.
    func draftChanged(_ next: String) {
        guard next != lastDraft else { return }
        let breaks = next.filter(\.isNewline).count
        let joined = next.filter { !$0.isNewline }
        if breaks == 1, !lastDraft.isEmpty, joined == lastDraft || (next.last?.isNewline == true && abs(joined.count - lastDraft.count) < 20) {
            lastDraft = joined
            draft = joined
            send()
            return
        }
        guard RoomText.fits(next) else {
            tooLong = true
            draft = lastDraft
            return
        }
        tooLong = false
        lastDraft = breaks == 0 ? next : next.split(whereSeparator: \.isNewline).joined(separator: " ")
        if draft != lastDraft { draft = lastDraft }
    }

    var canSend: Bool {
        (status == .together || status == .reconnecting) && !RoomText.clean(draft).isEmpty
    }

    func send() {
        guard canSend, session?.send(draft, at: clock()) == true else { return }
        lastDraft = ""
        draft = ""
        tooLong = false
        tick()
    }

    // MARK: Leaving

    func leave(_ reason: String = "") {
        guard room != nil else { return }
        let now = clock()
        if let session, session.state == .together, let link, link.canSend {
            session.leave()
            if let farewell = session.nextPacket(at: now) { link.send(farewell) }
            // Give the last frame a moment to go out before closing.
            goodbye = (link, now + 500)
            startTimer()
        } else {
            link?.close()
        }
        link = nil
        session = nil
        room = nil
        messages = []
        revision = 0
        partner = nil
        safetyNumber = nil
        problem = nil
        draft = ""
        lastDraft = ""
        tooLong = false
        stillLooking = false
        retryAt = nil
        linkedAt = nil
        lostAt = nil
        weak = false
        range = .good
        freshLink = false
        status = .starting
        notice = reason
    }

    private func finishGoodbye() {
        goodbye?.link.close()
        goodbye = nil
    }

    // MARK: Switching apps

    /// The system pauses Bluetooth while another app is in front.
    func paused() {
        guard room != nil, pausedAt == nil else { return }
        pausedAt = clock()
        session?.report(.away, at: clock())
        tick()
    }

    /// Start a clean connection. The messages and the room are still here.
    func resumed() {
        guard let since = pausedAt else { return }
        pausedAt = nil
        guard room != nil, status != .closed else { return }
        guard clock() - since >= 1_000 else { session?.report(.good, at: clock()); return }
        lookingSince = clock()
        connect()
        if session?.state == .together {
            status = .reconnecting
            lostAt = clock()
        }
    }
}
