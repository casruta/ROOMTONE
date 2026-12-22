import Foundation
import Combine
import CoreBluetooth

/// All user interaction, timers and Bluetooth callbacks share the main queue.
/// The view owns this object. There is no account store or history database.
final class SessionModel: ObservableObject {
    enum Mode: String, CaseIterable { case notes = "Notes", presence = "Presence" }
    enum Role: String, CaseIterable { case host = "Host", join = "Join" }

    @Published var mode = Mode.notes
    @Published var role = Role.host
    @Published var messageTimer = MessageTimer.fifteen
    @Published var nudges = true
    @Published var name = ""
    @Published var partner = ""
    @Published var room = ""
    @Published private(set) var draft = ""
    @Published private(set) var oversizedEdit = false
    @Published var code = SignalCode.words
    @Published var letter = 1
    @Published private(set) var checking = false
    @Published private(set) var active = false
    @Published private(set) var listening = false
    @Published private(set) var measuring = false
    @Published private(set) var feedback = ""
    @Published private(set) var status = ""
    @Published private(set) var time = 0

    private(set) var notes: NoteSession?
    private(set) var sender = SignalSender()
    private(set) var reader = SignalReader()
    private(set) var meter = RangeMeter()
    private var link: BluetoothLink?
    private var timer: Timer?
    private var end = 0
    private let clock: () -> Int
    private let onIncoming: () -> Void

    init(onIncoming: @escaping () -> Void = {}, clock: (() -> Int)? = nil) {
        self.onIncoming = onIncoming
        let epoch = ContinuousClock.now
        self.clock = clock ?? {
            let parts = epoch.duration(to: .now).components
            return Int(parts.seconds) * 1_000 + Int(parts.attoseconds / 1_000_000_000_000_000)
        }
    }

    var needsPermission: Bool { CBManager.authorization == .notDetermined }
    var until: Int { notes?.deadline ?? end }
    var remaining: Int { max(0, until - time) }
    var roomTime: String {
        let seconds = (remaining + 999) / 1_000
        return String(format: "%d:%02d", seconds / 60, seconds % 60)
    }
    var controlling: Bool { listening && sender.idle }
    var seen: Bool { measuring ? meter.recent(time) : reader.recent(time) }
    var focusedPlan: SignalPlan? { measuring ? .train : code.plan(letter) }

    func checkBluetooth() {
        guard !active, !checking else { return }
        feedback = ""
        checking = true
        link = BluetoothLink(role: .check, clock: clock) { [weak self] in self?.handle($0) }
        link?.start()
    }

    func begin() {
        guard !active, !checking else { return }
        if needsPermission { checkBluetooth(); return }
        guard CBManager.authorization == .allowedAlways else {
            feedback = "Allow Roomtone under Settings › Privacy & Security › Bluetooth."
            return
        }
        let id: Identity
        do {
            id = try Identity(name, partner, code: room, for: mode == .presence ? .presence : .notes)
        } catch Identity.Invalid.names {
            feedback = "Choose two different names, each with a letter or digit and up to 24 characters."
            return
        } catch {
            feedback = "Enter the same six digits on both phones."
            return
        }
        name = id.mine
        partner = id.partner
        room = ""
        feedback = ""
        status = "Starting Bluetooth…"
        time = clock()
        end = time + 300_000
        let task: BluetoothLink.Role = mode == .presence ? .presence : (role == .host ? .host : .join)
        if mode == .notes {
            // The joiner accepts either duration, displayed before confirmation.
            notes = NoteSession(id, now: time, timer: role == .host ? messageTimer : .thirtyFive)
        }
        active = true
        link = BluetoothLink(role: task, local: id.transmit, remote: id.receive, clock: clock) {
            [weak self] in self?.handle($0)
        }
        let timer = Timer(timeInterval: 0.1, repeats: true) { [weak self] _ in self?.tick() }
        timer.tolerance = 0.01
        RunLoop.main.add(timer, forMode: .common)
        self.timer = timer
        link?.start()
    }

    private func handle(_ event: BluetoothLink.Event) {
        let now = clock()
        switch event {
        case .checked:
            link?.close()
            link = nil
            checking = false
            feedback = "Bluetooth is on. Start when your partner is ready."
        case .failure(let reason):
            if checking {
                link = nil
                checking = false
                feedback = reason
            } else if active { finish(reason) }
        default:
            guard active else { return }
            switch event {
            case .listening: listening = true; status = "Listening"
            case .hosting: status = "Waiting for \(partner)"
            case .searching: status = "Looking for \(partner)"
            case .connecting: status = "Opening the link…"
            case .connected: status = "Exchanging temporary keys…"
            case .seen:
                if measuring { meter.observe(now) } else { reader.observe(now) }
            case .onAir: perform(sender.didStart(now))
            case .packet(let data):
                if notes?.receive(data, at: now) == true && nudges { onIncoming() }
            default: break
            }
            tick(refresh: true)
        }
    }

    func tick(refresh: Bool = false) {
        guard active else { return }
        let now = clock()
        if now >= until || notes?.closed == true {
            finish(mode == .notes && notes?.ready != true
                ? "The meeting expired. Check the names, code and roles, then retry."
                : "Five minutes elapsed. Session cleared.")
            return
        }
        link?.checkProgress()
        guard active else { return }
        let before = sender.phase
        let lastResult = reader.result?.expires
        let visible = notes?.messages.count
        let delivery = notes?.delivery
        if let notes {
            notes.advance(now)
            if let link, link.canSend, let packet = notes.nextPacket(at: now) { link.send(packet) }
        } else {
            reader.advance(now)
            perform(sender.advance(now))
        }
        guard active else { return }
        if refresh || before != sender.phase || lastResult != reader.result?.expires
            || visible != notes?.messages.count
            || delivery != notes?.delivery || now / 250 != time / 250 {
            time = now
        }
    }

    private func perform(_ action: SignalSender.Action) {
        switch action {
        case .none: break
        case .start: link?.announce()
        case .stop: link?.quiet()
        case .failed: finish("Bluetooth didn’t start the burst in time. Trial cleared.")
        }
    }

    func switchRange(_ on: Bool) {
        guard active, controlling, measuring != on else { return }
        meter = RangeMeter()
        reader = SignalReader()
        feedback = ""
        measuring = on
    }

    func resetMeter() {
        guard measuring, controlling else { return }
        meter = RangeMeter()
        feedback = ""
        time = clock()
    }

    func transmit(_ plan: SignalPlan?) {
        guard active, listening, let plan else { return }
        let now = clock()
        let action = sender.begin(plan, now: now, until: end)
        guard action == .start else {
            feedback = "Wait for the current signal to finish, or start a fresh trial for more time."
            return
        }
        feedback = ""
        time = now
        perform(action)
    }

    func quiet() {
        let now = clock()
        perform(sender.stop(now))
        time = now
    }

    func resetCheck() {
        notes?.resetCheck()
        time = clock()
    }

    func confirm() {
        do {
            _ = try notes?.confirm(at: clock())
            tick(refresh: true)
        } catch { finish("Couldn’t verify this session. Please start again.") }
    }

    func editDraft(_ next: String) {
        guard active, notes?.ready == true else { return }
        guard NoteText.fits(next) else {
            oversizedEdit = true
            return
        }
        oversizedEdit = false
        draft = next
    }

    func keepDraft() { oversizedEdit = false }

    func send(_ text: String) {
        guard !oversizedEdit, let notes else { return }
        do {
            if try notes.send(text, at: clock()) {
                draft = ""
                feedback = ""
            } else {
                feedback = "Check the note length, remaining time and previous receipt."
            }
            tick(refresh: true)
        } catch { finish("Couldn’t send this note. Please start again.") }
    }

    func leave(background: Bool) {
        if active { finish("Session cleared when you left.") }
        else if background {
            if checking { link?.close(); link = nil; checking = false }
            name = ""
            partner = ""
            room = ""
            draft = ""
            oversizedEdit = false
        }
    }

    func finish(_ reason: String = "Session cleared.") {
        timer?.invalidate()
        timer = nil
        link?.close()
        link = nil
        notes?.close()
        notes = nil
        sender = SignalSender()
        reader = SignalReader()
        meter = RangeMeter()
        name = ""
        partner = ""
        room = ""
        draft = ""
        oversizedEdit = false
        status = ""
        listening = false
        active = false
        measuring = false
        checking = false
        messageTimer = .fifteen
        nudges = true
        code = .words
        letter = 1
        end = 0
        time = 0
        feedback = reason
    }
}
