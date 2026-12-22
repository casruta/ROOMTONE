import SwiftUI

struct PresenceView: View {
    @ObservedObject var model: SessionModel
    private var transmitter: SignalSender { model.sender }

    var body: some View {
        VStack(alignment: .leading, spacing: 17) {
            Picker("Presence tool", selection: Binding(get: { model.measuring }, set: model.switchRange)) {
                Text("Signals").tag(false)
                Text("Range").tag(true)
            }.pickerStyle(.segmented).disabled(!model.controlling)
            if model.measuring { rangePanel } else { listeningPanel }
            if !model.feedback.isEmpty { Caption(model.feedback) }
            if !transmitter.idle { progress }
            if !model.measuring && transmitter.allowedManual {
                Button("Announce") { model.transmit(.manual) }
                    .buttonStyle(ActionStyle(.mint))
                    .disabled(!model.listening || model.remaining < 6_000)
                Caption("Send for up to 6 seconds. Tap Go quiet to stop sooner. Leave a 3-second gap to make a second burst.")
            }
            if model.measuring { rangeTools }
            else if transmitter.idle { signalTools }
            Caption("Only a matching Bluetooth signal is counted. Other radios can copy it. Silence can mean a missed signal.")
        }
    }

    private var listeningPanel: some View {
        VStack(alignment: .leading, spacing: 12) {
            Kicker("Listening for \(model.partner)")
            HStack(spacing: 10) {
                RoomtoneMark().frame(width: 53, height: 53).opacity(model.seen ? 1 : 0.32)
                VStack(alignment: .leading, spacing: 3) {
                    Text(!model.listening ? "Starting…" : (model.seen ? "Signal seen" :
                            (model.reader.bursts > 0 ? "Quiet so far" : "Listening")))
                        .font(.title2.bold())
                    Caption(reception)
                }
            }
            Divider()
            if let result = model.reader.result {
                let value = result.value(model.code)
                HStack {
                    Text(value ?? "Code didn’t fit").font(.title2.bold())
                        .foregroundStyle(value == nil ? Ink.warning : Ink.accent)
                    Spacer()
                    Caption("\(result.bursts) observed · \(secondsLeft(result.expires - model.time))")
                }
            } else {
                Caption("Waiting for a \(model.code == .words ? "word" : "letter") · \(model.code.rawValue)")
            }
        }.panel(model.seen ? Ink.mint : Ink.panel)
    }

    private var reception: String {
        if model.reader.bursts == 0 { return "No recent signal" }
        let count = model.reader.bursts
        let detail = model.seen ? "in the last 2 s" : "\(secondsLeft(model.reader.remaining(model.time))) to finish"
        return "\(count) \(count == 1 ? "burst" : "bursts") · \(detail)"
    }

    private var progress: some View {
        VStack(alignment: .leading, spacing: 10) {
            let n = transmitter.plan?.count ?? 1
            let count = "\(transmitter.burst) of \(n)"
            let seconds = secondsLeft(transmitter.due - model.time)
            switch transmitter.phase {
            case .starting: Text("Starting burst \(count)…").font(.headline)
            case .on:
                Text(transmitter.plan?.isManual == true ? "Announcing · \(seconds)" : "Burst \(count) · \(seconds)")
                    .font(.headline).monospacedDigit()
            case .gap: Text("Gap after \(count) · \(seconds)").font(.headline).monospacedDigit()
            case .finishing: Text("Quiet · \(seconds) to finish").font(.headline).monospacedDigit()
            case .idle: EmptyView()
            }
            if transmitter.canStop {
                Button(transmitter.plan?.isManual == true ? "Go quiet" : "Stop signal") { model.quiet() }
                    .buttonStyle(ActionStyle())
            }
            if transmitter.phase == .finishing {
                Caption("Eight quiet seconds end a pattern. The other phone may read an incomplete pattern if you stop early.")
            }
        }.panel()
    }

    private var signalTools: some View {
        VStack(alignment: .leading, spacing: 12) {
            Kicker("Choose the same code on both phones")
            Picker("Signal code", selection: $model.code) {
                ForEach(SignalCode.allCases, id: \.self) { code in Text(code.rawValue).tag(code) }
            }.pickerStyle(.segmented)
            if model.code == .words {
                QuickWords { model.transmit(SignalCode.words.plan($0)) }
                    .disabled(!model.controlling)
                Caption("Tap a word to send two bursts. The gap checks the timing. Allow 15–21 seconds.")
            } else if let plan = model.focusedPlan {
                HStack(spacing: 12) {
                    Picker("Letter", selection: $model.letter) {
                        ForEach(SignalCode.alphabet.indices, id: \.self) { i in
                            Text(SignalCode.alphabet[i]).tag(i)
                        }
                    }.pickerStyle(.menu).frame(minWidth: 76, minHeight: 49)
                        .background(Ink.panel, in: RoundedRectangle(cornerRadius: 16))
                    Button("Send \(SignalCode.alphabet[model.letter])") { model.transmit(plan) }
                        .buttonStyle(ActionStyle()).disabled(!model.controlling)
                }
                Caption("\(plan.count) \(plan.count == 1 ? "burst" : "bursts") · about \(secondsLeft(plan.duration)) including the final wait")
                Caption(model.code == .count
                    ? "A takes two bursts, B takes three. One missed burst can change the letter."
                    : model.code == .morse
                        ? "Short and long bursts are dots and dashes."
                        : "Four bursts and three gaps encode a letter with two timing checks.")
            }
            Caption("Two seconds separate bursts. Eight end a signal. Results clear after 15 seconds. There’s no delivery receipt.")
        }
    }

    private var rangePanel: some View {
        VStack(alignment: .leading, spacing: 12) {
            Kicker("From \(model.partner)")
            Text("\(model.meter.bursts) of 10 bursts").font(.title.bold()).monospacedDigit()
            ProgressView(value: min(1, Double(model.meter.bursts) / 10))
                .accessibilityLabel("Bursts detected")
            HStack {
                metric("Readable", model.meter.readable)
                Spacer()
                metric("Reports", model.meter.reports)
                Spacer()
            }
            Caption(model.meter.bursts > 10 ? "Extra bursts counted. Reset before testing again."
                : model.seen ? "Signal seen in the past two seconds."
                : model.meter.busy(model.time) ? "Quiet so far." : "Listening for a signal.")
        }.panel(model.seen ? Ink.mint : Ink.panel)
    }

    private func metric(_ label: String, _ count: Int) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Kicker(label)
            Text("\(count)").font(.title2.bold()).monospacedDigit()
        }
    }

    private var rangeTools: some View {
        VStack(alignment: .leading, spacing: 12) {
            if transmitter.idle {
                Button("Reset count") { model.resetMeter() }
                    .buttonStyle(ActionStyle(.soft)).disabled(!model.controlling)
                Button("Send 10 bursts") { model.transmit(.train) }
                    .buttonStyle(ActionStyle()).disabled(!model.controlling)
            }
            Caption("Choose Range on both phones. Reset the listener, then send from the other phone. Allow about 50 seconds. Swap roles and reset for each distance.")
            Caption("A single burst can produce several reports. A readable burst spans 0.5 to 2.5 seconds between the first and last reports. Counts clear when you leave Range.")
        }
    }
}
