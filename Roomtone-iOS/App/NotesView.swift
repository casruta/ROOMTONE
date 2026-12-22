import SwiftUI

struct NotesView: View {
    @ObservedObject var model: SessionModel
    @FocusState private var typing: Bool
    @State private var showingCheck = false

    var body: some View {
        if let notes = model.notes {
            if notes.ready {
                conversation(notes)
            } else {
                VStack(alignment: .leading, spacing: 16) {
                    introduction(notes)
                    if !model.feedback.isEmpty { Caption(model.feedback) }
                }
            }
        }
    }

    @ViewBuilder private func introduction(_ notes: NoteSession) -> some View {
        Kicker("\(model.role.rawValue) · \(model.name) and \(model.partner)")
        if let number = notes.digits {
            Text(notes.confirmed ? "Waiting for \(model.partner)" : "Check with \(model.partner)")
                .font(.title.bold())
            Caption("Compare all six digits on both screens in person. This new number comes from both phones’ temporary keys.")
            VStack(spacing: 12) {
                Kicker("Verification number")
                Text("\(number.prefix(3)) \(number.suffix(3))")
                    .font(.system(size: 43, weight: .bold, design: .monospaced))
                    .foregroundStyle(Ink.accent)
                    .lineLimit(1).minimumScaleFactor(0.6)
                    .accessibilityLabel(number.map(String.init).joined(separator: " "))
            }
            .frame(maxWidth: .infinity).padding(.vertical, 16).panel(Ink.mint)
            Label("Each message lasts \(notes.timer.seconds) seconds", systemImage: "timer")
                .font(.subheadline.weight(.semibold))
            Button(notes.confirmed ? "You confirmed" : "The numbers match") { model.confirm() }
                .buttonStyle(ActionStyle()).disabled(notes.confirmed)
            Button("Different or unsure · End") {
                model.finish("Numbers unconfirmed. Choose a fresh room code and try again.")
            }.buttonStyle(ActionStyle(.soft))
            Caption(notes.confirmed
                ? "Your partner also needs to confirm. End if you’re unsure."
                : "Both people must confirm before either can send a note. A name and a room code alone cannot verify a person.")
        } else {
            VStack(spacing: 14) {
                RoomtoneMark().frame(width: 89, height: 89)
                Text(model.status).font(.title2.bold()).multilineTextAlignment(.center)
                ProgressView().accessibilityLabel("Opening a Bluetooth link")
            }.padding(.vertical, 25).frame(maxWidth: .infinity).panel()
            Caption(model.role == .host
                ? "Choose Join on the other iPhone or open Roomtone Join on Android. Keep both apps open and close together."
                : "Choose Host on the other iPhone. Keep both apps open and close together.")
            Caption("Check for swapped names and a matching room code. The meeting closes after 90 seconds.")
        }
    }

    private func bubble(_ note: NoteSession.Note) -> some View {
        let fresh = !note.mine && model.time - note.created < 2_000
        let detail = note.mine ? delivery(note.delivery) : (fresh ? "New" : "Received")
        return HStack(spacing: 0) {
            if note.mine { Spacer(minLength: 26) }
            VStack(alignment: .leading, spacing: 5) {
                Kicker(note.mine ? "You" : model.partner)
                Text(verbatim: note.body).font(.title3.weight(.medium))
                    .fixedSize(horizontal: false, vertical: true)
                    .privacySensitive()
                Text("\(detail) · \(secondsLeft(note.expires - model.time)) left")
                    .font(.caption.weight(.medium)).monospacedDigit()
                    .foregroundStyle(fresh ? Ink.accent : Ink.sub)
            }
            .padding(13)
            .background(note.mine ? Ink.mint : Ink.panel,
                        in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            if !note.mine { Spacer(minLength: 26) }
        }
    }

    private func delivery(_ value: NoteSession.Delivery) -> String {
        switch value {
        case .none: return ""
        case .waiting: return "Awaiting receipt"
        case .delivered: return "Received by phone"
        case .uncertain: return "No receipt · delivery unknown"
        }
    }

    private func conversation(_ notes: NoteSession) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                VStack(alignment: .leading, spacing: 3) {
                    Label(model.partner, systemImage: "checkmark.shield")
                        .font(.headline).foregroundStyle(Ink.accent).lineLimit(1)
                    Text("Bluetooth · \(notes.timer.seconds) s per message")
                        .font(.caption).foregroundStyle(Ink.sub)
                }
                Spacer(minLength: 4)
                Button { model.nudges.toggle() } label: {
                    Label(model.nudges ? "Taps on" : "Taps off",
                          systemImage: model.nudges ? "iphone.radiowaves.left.and.right" : "iphone")
                        .font(.footnote.weight(.semibold))
                        .frame(minHeight: 44).padding(.horizontal, 10)
                        .background(Ink.soft, in: Capsule())
                }
                .accessibilityLabel(model.nudges ? "Mute incoming message taps" : "Enable incoming message taps")
            }
            Divider()
            ScrollViewReader { proxy in
                ScrollView {
                    VStack(spacing: 10) {
                        if !typing { deliveryPanel(notes) }
                        if notes.messages.isEmpty {
                            VStack(spacing: 10) {
                                RoomtoneMark().frame(width: 60, height: 60)
                                Text("Just the two of you").font(.headline)
                                Caption("Messages clear individually after \(notes.timer.seconds) seconds. End the room to clear everything now.")
                                    .multilineTextAlignment(.center)
                            }.padding(.vertical, 18)
                        }
                        ForEach(notes.messages, id: \.id) { message in
                            bubble(message).id(message.id)
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
                }
                .scrollDismissesKeyboard(.interactively)
                .onChange(of: notes.messages.last?.id) { id in
                    if let id { proxy.scrollTo(id, anchor: .bottom) }
                }
                .onChange(of: typing) { focused in
                    if focused, let id = notes.messages.last?.id { proxy.scrollTo(id, anchor: .bottom) }
                }
            }
            if !model.feedback.isEmpty { Caption(model.feedback) }
            composer(notes)
        }
    }

    private func composer(_ notes: NoteSession) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            let bytes = model.draft.utf8.count
            let valid = !model.oversizedEdit && notes.canSend(model.draft, at: model.time)
            HStack(alignment: .bottom, spacing: 6) {
                TextField("Write a short note", text: Binding(
                    get: { model.draft }, set: model.editDraft), axis: .vertical)
                    .id(model.oversizedEdit)
                    .lineLimit(1...4).privateEntry().focused($typing)
                    .submitLabel(.send)
                    .onSubmit { if valid { model.send(model.draft); typing = false } }
                    .padding(.leading, 14).padding(.vertical, 14)
                Button {
                    model.send(model.draft)
                    typing = false
                } label: {
                    Image(systemName: "arrow.up.circle.fill")
                        .font(.system(size: 35, weight: .medium))
                        .frame(width: 50, height: 50)
                }
                .accessibilityLabel("Send note").disabled(!valid)
            }
            .background(Ink.panel, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            HStack(alignment: .firstTextBaseline) {
                Text("\(bytes) / \(NoteKeys.capacity) bytes").monospacedDigit()
                    .foregroundStyle(bytes == NoteKeys.capacity ? Ink.warning : Ink.sub)
                Spacer()
                if model.remaining < notes.timer.milliseconds { Text("Room closing soon") }
                else if !model.draft.isEmpty && !NoteText.valid(model.draft) { Text("Use one short line") }
            }.font(.caption)
            if model.oversizedEdit {
                VStack(alignment: .leading, spacing: 7) {
                    Text("That edit exceeded \(NoteKeys.capacity) bytes. Your draft is unchanged.")
                        .font(.footnote.weight(.medium)).foregroundStyle(Ink.warning)
                    Button(model.draft.isEmpty ? "Dismiss" : "Keep this draft") { model.keepDraft() }
                        .buttonStyle(ActionStyle(.soft))
                }
            } else if !typing && model.draft.isEmpty {
                QuickWords { index in
                    model.send(SignalCode.wordsList[index])
                    typing = false
                }
                .disabled(!notes.canSend("Here", at: model.time))
            }
        }
        .padding(.bottom, 6)
        .toolbar {
            ToolbarItemGroup(placement: .keyboard) {
                Spacer()
                Button("Done") { typing = false }
            }
        }
    }

    private func deliveryPanel(_ notes: NoteSession) -> some View {
        let check = notes.check
        return VStack(alignment: .leading, spacing: 10) {
            Button {
                showingCheck.toggle()
                typing = false
            } label: {
                HStack {
                    Text("Delivery check").font(.subheadline.weight(.semibold))
                    Spacer()
                    Text("\(check.confirmed)/\(check.sent) confirmed").font(.footnote).monospacedDigit()
                    Image(systemName: showingCheck ? "chevron.up" : "chevron.down").font(.footnote)
                }.frame(minHeight: 44)
            }
            if showingCheck {
                Text("\(check.received) received here").font(.headline)
                if let delay = check.latestDelayMS {
                    Caption("Last receipt after \(delay) ms, including any retries.")
                }
                Caption("Reset at each distance. Tap Send OK five times, waiting for each receipt. Every note counts. Swap directions to test the return path.")
                HStack(spacing: 9) {
                    Button("Send OK") { model.send("OK") }
                        .buttonStyle(ActionStyle())
                        .disabled(!model.draft.isEmpty || model.oversizedEdit || !notes.canSend("OK", at: model.time))
                    Button("Reset") { model.resetCheck() }
                        .buttonStyle(ActionStyle(.soft)).disabled(notes.delivery == .waiting)
                }
                Caption("A missing receipt leaves delivery unknown. Counts disappear when this session ends.")
            }
        }.padding(.horizontal, 10).padding(.bottom, showingCheck ? 12 : 0)
            .background(Ink.soft, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}
