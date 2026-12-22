import Foundation

func phone(_ me: String, _ other: String, _ role: SessionModel.Role? = nil,
           code: String = "029573", timer: MessageTimer = .fifteen,
           onIncoming: @escaping () -> Void = {}) -> SessionModel {
    let app = SessionModel(onIncoming: onIncoming, clock: { Air.now })
    app.messageTimer = timer
    app.name = me
    app.partner = other
    app.room = code
    if let role { app.mode = .notes; app.role = role } else { app.mode = .presence }
    app.begin()
    Air.drain()
    return app
}

func cleared(_ app: SessionModel) {
    precondition(!app.active && !app.checking && app.notes == nil && app.name.isEmpty && app.partner.isEmpty)
    precondition(app.room.isEmpty && app.draft.isEmpty && app.reader.result == nil && app.sender.idle)
    precondition(app.messageTimer == .fifteen && app.nudges)
}

func presence() {
    let a = phone("Arun","Sana"), b = phone("Sana","Arun")
    let other = phone("Sana","Arun",code:"029574")
    precondition(a.listening && b.listening && other.listening)
    precondition(Air.hosts.allSatisfy { !$0.isAdvertising && $0.service == nil })
    a.transmit(.manual)
    Air.step(1_400,a,b,other)
    precondition(b.seen && !a.seen && !other.seen)
    a.quiet()
    Air.step(2_100,a,b,other)
    precondition(!b.seen && b.reader.bursts == 1)
    Air.step(6_100,a,b)
    Air.overflow = true
    b.transmit(.manual)
    Air.step(2_000,a,b)
    precondition(a.seen)
    Air.overflow = false
    Air.step(12_500,a,b)
    for code in SignalCode.allCases {
        let plan = code.plan(1)!
        a.transmit(plan)
        Air.step(plan.duration + 500,a,b)
        precondition(b.reader.result?.value(code) == code.symbols[1])
        precondition(a.sender.idle)
    }
    Air.step(16_000,a,b)
    precondition(b.reader.result == nil)
    a.switchRange(true)
    b.switchRange(true)
    a.transmit(.train)
    Air.step(51_000,a,b)
    precondition(b.meter.bursts == 10 && b.meter.readable == 10 && a.meter.bursts == 0)
    b.resetMeter()
    precondition(b.meter.bursts == 0)
    a.leave(background:true)
    b.finish()
    other.finish()
    precondition(Air.connections == 0)
    cleared(a); cleared(b); cleared(other)
    Air.reset()
    print("PASS  Presence, manual silence, wrong room, all four codes and ten bursts without a connection")
}

func linked(drop: Int = 0) -> (SessionModel, SessionModel) {
    let host = phone("Sana","Arun",.host), guest = phone("Arun","Sana",.join)
    Air.drops = drop
    Air.step(2_000,host,guest)
    let x = host.notes!, y = guest.notes!
    precondition(x.digits != nil && x.digits == y.digits && Air.connections == 1)
    precondition(!Air.hosts[0].isAdvertising && !Air.centrals[0].isScanning)
    precondition(!x.ready && !y.ready)
    host.confirm()
    Air.step(300,host,guest)
    precondition(!x.ready && !y.ready)
    guest.confirm()
    Air.step(3_500,host,guest)
    precondition(x.ready && y.ready)
    return (host,guest)
}

func notes() {
    let (host,guest) = linked(drop: 1)
    let radio = Air.hosts[0]
    let first = radio.picked!
    let outsider = CBCentral()
    let characteristics = radio.service!.characteristics!
    let rx = characteristics.first { $0.properties.contains(.write) }!
    let tx = characteristics.first { $0.properties.contains(.notify) }!
    radio.delegate?.peripheralManager(radio,central:outsider,didSubscribeTo:tx)
    let bad = CBATTRequest(central:outsider,characteristic:rx,offset:0,value:Data([1,0,1]))
    let prior = Air.responses
    radio.delegate?.peripheralManager(radio,didReceiveWrite:[bad,bad])
    precondition(radio.answer == .writeNotPermitted && Air.responses == prior+1)
    let invalid = CBATTRequest(central:first,characteristic:rx,offset:2,value:Data([1,0,1]))
    radio.delegate?.peripheralManager(radio,didReceiveWrite:[invalid])
    precondition(radio.answer == .invalidOffset)
    radio.delegate?.peripheralManager(radio,central:outsider,didUnsubscribeFrom:tx)
    precondition(host.active)
    Air.drops = 1
    let full = String(repeating:"🫖",count:40)
    host.send(full)
    Air.step(600,host,guest)
    precondition(guest.notes?.received == nil && host.notes?.delivery == .waiting)
    Air.step(2_000,host,guest)
    precondition(guest.notes?.received?.body == full && host.notes?.delivery == .delivered)
    guest.send("At the door")
    host.send("Here?")
    Air.step(500,host,guest)
    precondition(host.notes?.received?.body == "At the door" && guest.notes?.received?.body == "Here?")
    precondition(host.notes?.delivery == .delivered && guest.notes?.delivery == .delivered)
    precondition(Air.pauses > 0 && Air.writes > 0)
    Air.step(16_000,host,guest)
    precondition(host.notes?.sent == nil && host.notes?.received == nil && guest.notes?.received == nil)
    host.editDraft("Unsent")
    guest.editDraft("Not sent")
    host.editDraft(String(repeating: "a", count: 75_000))
    precondition(host.draft == "Unsent" && host.oversizedEdit)
    host.send(host.draft)
    Air.step(500,host,guest)
    precondition(guest.notes?.received == nil && host.notes?.sent == nil)
    host.keepDraft()
    host.editDraft(full)
    precondition(host.draft == full && !host.oversizedEdit)
    host.editDraft(full + "!")
    precondition(host.draft == full && host.oversizedEdit)
    host.editDraft("Unsent")
    precondition(!host.oversizedEdit)
    guest.leave(background:false)
    Air.drain()
    cleared(guest); cleared(host)
    Air.reset()
    print("PASS  Mutual comparison, drops, queue pressure, outsider rejection, simultaneous notes, expiry and exit")
}

func interruptions() {
    var (host,guest) = linked()
    Air.stall = true
    guest.send("At the door")
    Air.step(4_200,host,guest)
    cleared(guest); cleared(host)
    Air.reset()
    (host,guest) = linked()
    guest.send("Unfinished")
    host.finish()
    Air.drain()
    cleared(host); cleared(guest)
    Air.reset()
    let p = phone("A","B")
    Air.lateAd = true
    p.transmit(.manual)
    Air.step(3_600,p)
    cleared(p)
    Air.reset()
    let single = phone("A","B",.join)
    Air.step(90_000,single)
    cleared(single)
    Air.reset()
    let alone = phone("A","B")
    Air.step(300_000,alone)
    cleared(alone)
    Air.reset()
    let lost = phone("A","B")
    let scan = Air.centrals[0]
    scan.state = .poweredOff
    scan.isScanning = false
    scan.delegate?.centralManagerDidUpdateState(scan)
    cleared(lost)
    Air.reset()
    CBManager.authorization = .notDetermined
    let setup = phone("A","B")
    precondition(!setup.active && !setup.checking && !Air.centrals[0].isScanning)
    setup.leave(background:true)
    cleared(setup)
    Air.reset()
    CBManager.authorization = .denied
    let denied = phone("A","B")
    precondition(!denied.active && !denied.feedback.isEmpty && Air.centrals.isEmpty)
    CBManager.authorization = .allowedAlways
    print("PASS  Stalled write, host exit, missing advertising callback, timeouts, power loss and permission gate")
}


// Optional test connection to the actual Android activity under Robolectric.
// Operates only through standard input/output in a local test process.
func externalHost() {
    if CommandLine.arguments.contains("--wide") { Air.valueLimit = 182 }
    var taps = 0
    let app = phone("Arun","Sana",.host, timer: CommandLine.arguments.contains("--long") ? .thirtyFive : .fifteen,
                    onIncoming: { taps += 1 })
    let radio = Air.hosts[0]
    let subscriber = CBCentral()
    let chars = radio.service!.characteristics!
    let writer = chars.first { $0.properties.contains(.write) }!
    let notifier = chars.first { $0.properties.contains(.notify) }!
    var chunks = [String]()
    radio.external = { chunks.append($0.base64EncodedString()) }
    func emit(_ text: String) { FileHandle.standardOutput.write(Data((text + "\n").utf8)) }
    emit([radio.adID!.string,writer.uuid.string,notifier.uuid.string].joined(separator: " ").lowercased())
    while let instruction = readLine() {
        switch instruction {
        case "subscribe":
            radio.picked = subscriber
            radio.delegate?.peripheralManager(radio,central:subscriber,didSubscribeTo:notifier)
        case "digits": emit(app.notes?.digits ?? "none"); continue
        case "taps": emit(String(taps)); continue
        case "approve": app.confirm()
        case "send": app.send("Meet at the café?")
        case "delivery": emit(app.notes?.delivery == .delivered ? "yes" : "no"); continue
        case "received":
            if let value = app.notes?.received?.body { emit(Data(value.utf8).base64EncodedString()) }
            else { emit("none") }
            continue
        case "end": app.finish(); return
        default:
            precondition(instruction.hasPrefix("step"))
            Air.now += 100
            for chunk in instruction.split(separator:" ").dropFirst() {
                let data = Data(base64Encoded:String(chunk))!
                let request = CBATTRequest(central:subscriber,characteristic:writer,offset:0,value:data)
                radio.answer = nil
                radio.delegate?.peripheralManager(radio,didReceiveWrite:[request])
                precondition(radio.answer == .success)
            }
            app.tick()
        }
        Air.drain()
        emit(chunks.isEmpty ? "-" : chunks.joined(separator:" "))
        chunks.removeAll()
    }
}

func singleWrite() {
    Air.valueLimit = 182
    let (host,guest) = linked()
    let baseline = Air.writes
    guest.send("OK")
    Air.step(500,host,guest)
    precondition(host.notes?.received?.body == "OK" && guest.notes?.delivery == .delivered)
    precondition(Air.writes - baseline == 1)
    let before = Air.tx - Air.pauses
    host.send(String(repeating: "a", count: 160))
    Air.step(500,host,guest)
    precondition(host.notes?.delivery == .delivered && guest.notes?.received?.body.utf8.count == 160)
    precondition(Air.tx - Air.pauses - before == 1)
    host.finish()
    Air.drain()
    cleared(guest)
    Air.reset()
    print("PASS  One Bluetooth value for OK and for the 160-byte maximum on a 182-byte link")
}

func chat() {
    var onHost = 0, onGuest = 0
    let host = phone("Sana","Arun",.host,timer:.thirtyFive,onIncoming:{ onHost += 1 })
    let guest = phone("Arun","Sana",.join,onIncoming:{ onGuest += 1 })
    Air.step(2_000,host,guest)
    let a = host.notes!, b = guest.notes!
    precondition(a.timer == .thirtyFive && b.timer == .thirtyFive)
    host.confirm()
    guest.confirm()
    Air.step(3_500,host,guest)
    precondition(a.ready && b.ready && onHost == 0 && onGuest == 0)
    Air.drops = 1 // lose one part of the receipt to force a retransmission
    guest.send("OK")
    Air.step(600,host,guest)
    precondition(onHost == 1 && onGuest == 0 && b.delivery == .waiting)
    Air.step(2_000,host,guest)
    precondition(onHost == 1 && onGuest == 0 && b.delivery == .delivered)
    guest.send("OK")
    Air.step(600,host,guest)
    precondition(onHost == 2 && a.messages.count == 2)
    host.nudges = false
    host.resetCheck()
    guest.send("Muted")
    host.send("Yes")
    Air.step(500,host,guest)
    precondition(onHost == 2 && onGuest == 1 && a.messages.count == 4 && b.messages.count == 4)
    Air.step(31_500,host,guest)
    precondition(a.messages.count == 3 && b.messages.count == 3)
    Air.step(4_000,host,guest)
    precondition(a.messages.isEmpty && b.messages.isEmpty && onHost == 2 && onGuest == 1)
    host.nudges = true
    guest.send("Last")
    Air.step(500,host,guest)
    precondition(onHost == 3)
    host.editDraft("Typing")
    host.leave(background: true)
    Air.drain()
    precondition(a.messages.isEmpty && b.messages.isEmpty)
    cleared(host); cleared(guest)
    Air.reset()
    let (x,y) = linked()
    precondition(x.notes?.timer == .fifteen && y.notes?.timer == .fifteen)
    Air.step(300_000,x,y)
    cleared(x); cleared(y)
    Air.reset()
    print("PASS  Both timers, independent bubbles, one tap per arrival, muted taps, repeats, exit and automatic room expiry")
}

if CommandLine.arguments.contains("--peer") {
    externalHost()
} else {
    presence()
    notes()
    interruptions()
    singleWrite()
    chat()
}
