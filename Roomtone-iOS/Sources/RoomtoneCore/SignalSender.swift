/// One request at a time. Measure "on" from Core Bluetooth's start callback,
/// and "off" from the actual stop request. Never compress a late gap to catch up.
struct SignalSender {
    enum Phase { case idle, starting, on, gap, finishing }
    enum Action: Equatable { case start, stop, failed, none }

    private(set) var phase = Phase.idle
    private(set) var plan: SignalPlan?
    private(set) var due = 0
    private var index = 0
    var burst: Int { index / 2 + 1 }
    var idle: Bool { phase == .idle }
    var allowedManual: Bool { idle || (phase == .finishing && plan?.isManual == true) }
    var canStop: Bool { phase == .on || phase == .gap }

    mutating func begin(_ signal: SignalPlan, now: Int, until: Int) -> Action {
        guard idle || (signal.isManual && allowedManual),
              until - now >= (signal.isManual ? 6_000 : signal.budget) else { return .none }
        plan = signal
        index = 0
        phase = .starting
        due = now + 3_500
        return .start
    }

    mutating func didStart(_ now: Int) -> Action {
        guard phase == .starting, now < due, let signal = plan else { return .failed }
        phase = .on
        due = now + signal.intervals[index]
        return .none
    }

    mutating func stop(_ now: Int) -> Action {
        guard canStop else { return .none }
        let wasOn = phase == .on
        phase = .finishing
        due = now + SignalPlan.finish
        return wasOn ? .stop : .none
    }

    mutating func advance(_ now: Int) -> Action {
        guard now >= due, let signal = plan else { return .none }
        switch phase {
        case .idle: return .none
        case .starting: return .failed
        case .on:
            if index + 1 == signal.intervals.count { return stop(now) }
            index += 1
            phase = .gap
            due = now + signal.intervals[index]
            return .stop
        case .gap:
            index += 1
            phase = .starting
            due = now + 3_500
            return .start
        case .finishing:
            self = SignalSender()
            return .none
        }
    }
}
