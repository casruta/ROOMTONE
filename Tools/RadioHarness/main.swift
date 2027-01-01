import Foundation

func phone(_ name: String, _ hosting: Bool, room: String = "Blue Tent", password: String = "pine",
           onIncoming: @escaping () -> Void = {}, onRange: @escaping (Bool) -> Void = { _ in }) -> SessionModel {
    let app = SessionModel(saved: SavedRoom(name: name, room: room, password: password, hosting: hosting),
                           onIncoming: onIncoming, onRange: onRange, clock: { Air.now })
    app.enter()
    Air.drain()
    return app
}

func type(_ text: String, _ app: SessionModel) {
    app.draft = text
    app.draftChanged(text)
}

func say(_ text: String, _ app: SessionModel) {
    type(text, app)
    precondition(app.canSend)
    app.send()
    precondition(app.draft.isEmpty)
}

func texts(_ app: SessionModel) -> [String] { app.messages.map(\.body) }
func delivered(_ app: SessionModel) -> Bool { app.messages.filter(\.mine).allSatisfy { $0.delivery == .delivered } }

func cleared(_ app: SessionModel) {
    precondition(app.room == nil && app.messages.isEmpty && app.partner == nil && app.safetyNumber == nil)
    precondition(app.draft.isEmpty && app.problem == nil && !app.stillLooking)
}

func together(_ host: SessionModel, _ guest: SessionModel) {
    precondition(host.status == .together && guest.status == .together)
    precondition(host.partner == guest.saved.name && guest.partner == host.saved.name)
    precondition(host.safetyNumber != nil && host.safetyNumber == guest.safetyNumber)
}

func finish(_ apps: SessionModel...) {
    for app in apps { app.leave() }
    Air.drain()
    for _ in 0..<8 { Air.now += 100; for app in apps { app.tick() }; Air.drain() }
    apps.forEach(cleared)
    Air.reset()
}

func meeting() {
    var kept: SavedRoom?
    let host = SessionModel(saved: SavedRoom(name: " Sana ", room: "Blue  Tent", password: "pine "),
                            remember: { kept = $0 }, clock: { Air.now })
    precondition(host.invitation?.contains("Room: Blue Tent\nPassword: pine\n") == true)
    host.enter()
    precondition(kept == SavedRoom(name: "Sana", room: "Blue Tent", password: "pine", hosting: true))
    Air.step(60_000, host) // the host can wait as long as it takes
    precondition(host.status == .waiting && host.stillLooking && host.problem == nil)
    let stranger = phone("Mina", false, room: "Red Tent")
    Air.step(3_000, host, stranger)
    precondition(host.status == .waiting && stranger.status == .waiting)
    let guest = phone("Arun", false, room: "blue tent")
    Air.step(2_000, host, stranger, guest)
    together(host, guest)
    precondition(!host.stillLooking && stranger.status == .waiting)
    let extra = phone("Extra", false)
    Air.step(3_000, host, stranger, guest, extra)
    precondition(extra.status == .waiting) // a room holds two people
    finish(host, guest, stranger, extra)
    print("PASS  Saved details, invitation, long wait, similar spelling, another room and a third phone")
}

func passwords() {
    let host = phone("Sana", true)
    for (word, reply) in [("oak", "doesn’t match"), ("", "needs a password")] {
        let guest = phone("Arun", false, password: word)
        Air.step(1_500, host, guest)
        cleared(guest)
        precondition(guest.notice.contains(reply) && guest.saved.room == "Blue Tent")
        precondition(host.notice.contains("different password") && host.partner == nil)
        Air.step(1_500, host, guest)
        precondition(host.status == .waiting)
        guest.saved.password = "pine"
        guest.enter()
        Air.step(2_000, host, guest)
        together(host, guest)
        precondition(host.notice.isEmpty && guest.notice.isEmpty)
        guest.leave()
        Air.step(1_500, host, guest)
        precondition(host.status == .waiting && host.notice == "Arun left the room." && host.partner == nil)
    }
    finish(host)
    print("PASS  Wrong and missing passwords, a clear reason, and another try")
}

func chatting() {
    for limit in [20, 182] {
        var taps = 0
        Air.valueLimit = limit
        let host = phone("Sana", true, onIncoming: { taps += 1 }), guest = phone("Arun", false)
        Air.step(3_000, host, guest)
        together(host, guest)
        precondition(taps == 0)
        guest.draft = "nothing yet"
        guest.draftChanged(guest.draft)
        guest.draft = ""
        guest.draftChanged("")
        precondition(!guest.canSend)
        // The keyboard's Send key arrives as a line break.
        type("On my way", guest)
        type("On my way\n", guest)
        precondition(guest.draft.isEmpty && texts(guest) == ["On my way"])
        type("", guest)
        type("Two\nlines", guest) // pasted
        precondition(guest.draft == "Two lines")
        guest.send()
        Air.drops = limit == 20 ? 1 : 0
        let long = String(repeating: "🫖", count: 250)
        say(long, host)
        Air.step(6_000, host, guest)
        precondition(Set(texts(host)) == ["On my way", "Two lines", long] && Set(texts(guest)) == Set(texts(host)))
        precondition(delivered(host) && delivered(guest) && taps == 2)
        type("Keep me", host)
        type(String(repeating: "a", count: 75_000), host)
        precondition(host.draft == "Keep me" && host.tooLong)
        type("Keep me!", host)
        precondition(!host.tooLong)
        host.taps = false
        say("Quiet", guest)
        Air.step(1_000, host, guest)
        precondition(taps == 2 && texts(host).last == "Quiet")
        Air.step(600_000, host, guest) // ten minutes later nothing has expired
        precondition(host.messages.count == 4 && guest.messages.count == 4)
        together(host, guest)
        host.draft = "x"
        finish(host, guest)
    }
    print("PASS  Send key, pasted lines, longest message, lost parts, muting and an open-ended room")
}

func dropouts() {
    let host = phone("Sana", true), guest = phone("Arun", false)
    Air.step(3_000, host, guest)
    let number = host.safetyNumber
    say("Before", host)
    Air.step(1_000, host, guest)
    Air.outOfRange()
    precondition(host.status == .reconnecting && guest.status == .reconnecting)
    say("While apart 1", guest)
    say("While apart 2", guest)
    say("Me too", host)
    Air.step(1_500, host, guest)
    together(host, guest)
    precondition(host.safetyNumber == number)
    Air.step(3_000, host, guest)
    precondition(host.messages.count == 4 && guest.messages.count == 4 && delivered(host) && delivered(guest))

    // A long gap. Only one phone is near its room.
    Air.outOfRange()
    say("Anyone?", guest)
    Air.step(40_000, guest)
    precondition(guest.status == .reconnecting && guest.stillLooking && guest.messages.last?.delivery == .slow)
    Air.step(3_000, host, guest)
    precondition(!guest.stillLooking && delivered(guest) && texts(host).last == "Anyone?")

    // A transfer that stops moving is a lost connection too.
    Air.stall = true
    say("Stuck", guest)
    Air.step(4_500, host, guest)
    Air.stall = false
    Air.step(6_000, host, guest)
    together(host, guest)
    precondition(texts(host).last == "Stuck" && delivered(guest))

    // Someone looks at another app for a while.
    guest.paused()
    Air.now += 30_000
    guest.resumed()
    Air.drain()
    say("Back", guest)
    Air.step(5_000, host, guest)
    together(host, guest)
    precondition(texts(host).last == "Back" && delivered(guest))
    host.paused()
    Air.now += 500
    host.resumed() // too short to matter
    precondition(host.status == .together)
    finish(host, guest)
    print("PASS  Out of range, waiting messages, a stuck transfer and switching apps")
}

func range() {
    var nudges = [Bool]()
    let host = phone("Sana", true, onRange: { nudges.append($0) }), guest = phone("Arun", false)
    Air.step(3_000, host, guest)
    precondition(host.range == .good && guest.range == .good)
    Air.rssi = 127 // no reading
    Air.step(4_000, host, guest)
    Air.rssi = -90
    Air.step(2_100, host, guest)
    precondition(guest.range == .good) // one weak reading is not enough
    Air.step(12_000, host, guest)
    precondition(guest.range == .weak && host.range == .weak && host.status == .together)
    Air.rssi = -85 // in between, so nothing flickers
    Air.step(12_000, host, guest)
    precondition(guest.range == .weak && host.range == .weak)
    Air.outOfRange()
    Air.step(2_000, host)
    precondition(host.status == .reconnecting && host.range == .good) // too soon to say
    Air.step(1_500, host)
    precondition(host.range == .lost && nudges == [false])
    Air.step(20_000, host)
    precondition(host.range == .lost && host.stillLooking)
    Air.rssi = -60
    Air.step(3_000, host, guest)
    together(host, guest)
    precondition(host.range == .good && guest.range == .good && nudges == [false, true])
    // A short break passes without a warning.
    Air.outOfRange()
    Air.step(2_000, host, guest)
    precondition(host.range == .good && nudges.count == 2)
    // Another app or a locked screen is not the same as being out of range.
    for (away, here) in [(guest, host), (host, guest)] {
        away.paused()
        Air.step(300, host, guest)
        precondition(here.range == .away && here.status == .together)
        Air.outOfRange()
        Air.step(10_000, here)
        precondition(here.status == .reconnecting && here.range == .away)
        away.resumed()
        Air.step(3_000, host, guest)
        together(host, guest)
        precondition(host.range == .good && guest.range == .good)
        away.paused()
        Air.step(300, host, guest)
        precondition(here.range == .away)
        away.resumed()
        Air.step(300, host, guest)
        precondition(here.range == .good && here.status == .together)
        // The app keeps running for a few seconds. Measuring the signal must not say it is back.
        away.paused()
        Air.step(5_000, host, guest)
        precondition(here.range == .away && here.status == .together)
        Air.outOfRange()
        Air.step(5_000, here)
        precondition(here.range == .away)
        away.resumed()
        Air.step(3_000, host, guest)
        together(host, guest)
        precondition(host.range == .good && guest.range == .good)
    }
    precondition(nudges.count == 2)
    finish(host, guest)
    print("PASS  Weak signal, out of range, back in range, short breaks and another app in front")
}

func restarts() {
    for hostRestarts in [true, false] {
        var host = phone("Sana", true), guest = phone("Arun", false)
        Air.step(3_000, host, guest)
        say("Hello", host)
        say("Hi", guest)
        Air.step(1_000, host, guest)
        // One app is closed without leaving, then opened again.
        let gone = hostRestarts ? host : guest
        Air.outOfRange()
        gone.leave()
        if hostRestarts { host = phone("Sana", true) } else { guest = phone("Arun", false) }
        Air.step(4_000, host, guest, gone)
        together(host, guest)
        let kept = hostRestarts ? guest : host, fresh = hostRestarts ? host : guest
        precondition(kept.messages.count == 2 && fresh.messages.isEmpty)
        say("Again", fresh)
        say("Welcome back", kept)
        Air.step(2_000, host, guest)
        precondition(kept.messages.count == 4 && fresh.messages.count == 2 && delivered(kept) && delivered(fresh))
        precondition(Set(kept.messages.map(\.id)).count == 4)
        finish(host, guest)
    }
    print("PASS  Either app restarting, with the other phone keeping its messages")
}

func leaving() {
    var host = phone("Sana", true), guest = phone("Arun", false)
    Air.step(3_000, host, guest)
    say("Bye", host)
    Air.step(1_000, host, guest)
    host.leave()
    cleared(host)
    Air.step(1_500, host, guest)
    precondition(guest.status == .closed && guest.notice == "Sana closed the room." && texts(guest) == ["Bye"])
    precondition(!guest.canSend)
    finish(host, guest)
    // Leave, then straight back in.
    host = phone("Sana", true)
    guest = phone("Arun", false)
    Air.step(3_000, host, guest)
    guest.leave()
    guest.enter()
    Air.step(5_000, host, guest)
    together(host, guest)
    precondition(guest.messages.isEmpty)
    finish(host, guest)
    print("PASS  The host closing the room, the guest leaving and coming straight back")
}

func bluetooth() {
    Air.bluetoothOff = true
    let host = phone("Sana", true)
    precondition(host.room != nil && host.problem?.contains("Turn on Bluetooth") == true)
    Air.step(5_000, host)
    Air.bluetoothOff = false
    Air.step(2_500, host)
    precondition(host.status == .waiting && host.problem == nil)
    let guest = phone("Arun", false)
    Air.overflow = true
    Air.step(2_000, host, guest)
    together(host, guest)
    let radio = Air.hosts.last { $0.picked != nil }!, scan = Air.centrals.last { $0.linkedTo != nil }!
    let outsider = CBCentral(), first = radio.picked!, characteristics = radio.service!.characteristics!
    let rx = characteristics.first { $0.properties.contains(.write) }!
    let tx = characteristics.first { $0.properties.contains(.notify) }!
    radio.delegate?.peripheralManager(radio, central: outsider, didSubscribeTo: tx)
    let bad = CBATTRequest(central: outsider, characteristic: rx, offset: 0, value: Data([1, 0, 1, 1]))
    let prior = Air.responses
    radio.delegate?.peripheralManager(radio, didReceiveWrite: [bad, bad])
    precondition(radio.answer == .writeNotPermitted && Air.responses == prior + 1)
    let shifted = CBATTRequest(central: first, characteristic: rx, offset: 2, value: Data([1, 0, 1, 1]))
    radio.delegate?.peripheralManager(radio, didReceiveWrite: [shifted])
    precondition(radio.answer == .invalidOffset)
    radio.delegate?.peripheralManager(radio, central: outsider, didUnsubscribeFrom: tx)
    together(host, guest)
    // Bluetooth is switched off in the middle of a chat.
    scan.state = .poweredOff
    Air.bluetoothOff = true
    scan.delegate?.centralManagerDidUpdateState(scan)
    precondition(guest.problem != nil && guest.status == .reconnecting)
    Air.bluetoothOff = false
    Air.outOfRange()
    Air.step(5_000, host, guest)
    together(host, guest)
    precondition(guest.problem == nil)
    finish(host, guest)

    for bad in [SavedRoom(name: "", room: "A"), SavedRoom(name: "Sana", room: " "),
                SavedRoom(name: "Sana", room: "A", password: String(repeating: "x", count: 65))] {
        let app = SessionModel(saved: bad, clock: { Air.now })
        app.enter()
        precondition(app.room == nil && !app.notice.isEmpty && Air.hosts.isEmpty)
    }
    print("PASS  Bluetooth off and on, other devices kept out, and missing details explained")
}

meeting()
passwords()
chatting()
dropouts()
range()
restarts()
leaving()
bluetooth()
