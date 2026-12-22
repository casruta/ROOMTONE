import SwiftUI

struct SetupView: View {
    @ObservedObject var model: SessionModel
    private enum Field: Hashable { case name, partner, code }
    @FocusState private var focus: Field?

    private var action: String {
        if model.checking { return "Checking Bluetooth…" }
        if model.needsPermission { return "Allow Bluetooth" }
        if model.mode == .presence { return "Start listening" }
        return model.role == .host ? "Host a room" : "Join a room"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Picker("Experiment", selection: $model.mode) {
                ForEach(SessionModel.Mode.allCases, id: \.self) { Text($0.rawValue).tag($0) }
            }.pickerStyle(.segmented)
            VStack(alignment: .leading, spacing: 7) {
                Text(model.mode == .presence ? "Two nearby phones" : "A room for two")
                    .font(.title.bold()).fixedSize(horizontal: false, vertical: true)
                Caption(model.mode == .presence
                    ? "Listen for each other over Bluetooth. You choose when to send a signal."
                    : "Send short, encrypted texts over Bluetooth. The room closes after five minutes or when you leave.")
            }
            if model.mode == .notes {
                VStack(alignment: .leading, spacing: 8) {
                    Picker("This phone", selection: $model.role) {
                        ForEach(SessionModel.Role.allCases, id: \.self) { Text($0.rawValue).tag($0) }
                    }.pickerStyle(.segmented)
                    if model.role == .host {
                        Caption("Choose Join on the other iPhone, or use Roomtone Join on Android.")
                        Kicker("Each message disappears after").padding(.top, 6)
                        Picker("Message timer", selection: $model.messageTimer) {
                            ForEach(MessageTimer.allCases, id: \.self) { duration in
                                Text("\(duration.seconds) seconds").tag(duration)
                            }
                        }.pickerStyle(.segmented)
                    } else {
                        Caption("Choose Host on the other iPhone. You’ll see its 15 or 35 second timer before you confirm.")
                    }
                    Toggle("Gentle tap on new messages", isOn: $model.nudges)
                        .font(.subheadline.weight(.medium)).padding(.top, 4)
                }
            }
            VStack(alignment: .leading, spacing: 10) {
                VStack(spacing: 0) {
                    field("Your name") {
                        TextField("Your name", text: $model.name).privateEntry()
                            .focused($focus, equals: .name).submitLabel(.next)
                            .onSubmit { focus = .partner }
                    }
                    Divider()
                    field("Their name") {
                        TextField("Their name", text: $model.partner).privateEntry()
                            .focused($focus, equals: .partner).submitLabel(.next)
                            .onSubmit { focus = .code }
                    }
                    Divider()
                    field("Room code") {
                        SecureField("Six digits", text: $model.room).privateEntry()
                            .keyboardType(.numberPad).focused($focus, equals: .code)
                    }
                }
                .padding(.horizontal, 16)
                .background(Ink.panel, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                Caption("Pick two different temporary names. Swap them on the second phone and enter the same six digits.")
            }
            .toolbar {
                ToolbarItemGroup(placement: .keyboard) {
                    Spacer()
                    Button("Done") { focus = nil }
                }
            }
            if !model.feedback.isEmpty {
                Text(model.feedback).font(.footnote.weight(.medium)).foregroundStyle(Ink.accent)
            }
            VStack(alignment: .leading, spacing: 12) {
                Button(action) {
                    focus = nil
                    model.begin()
                }
                .buttonStyle(ActionStyle())
                .disabled(model.checking)
                if model.needsPermission {
                    Caption("This check asks for Bluetooth access. It sends no signal.")
                } else {
                    Button {
                        focus = nil
                        model.checkBluetooth()
                    } label: {
                        Label("Check Bluetooth", systemImage: "antenna.radiowaves.left.and.right")
                            .font(.footnote.weight(.semibold)).frame(maxWidth: .infinity, minHeight: 44)
                    }.disabled(model.checking)
                }
            }
            VStack(alignment: .leading, spacing: 6) {
                Kicker("No saved chat history")
                Caption(model.mode == .presence
                    ? "Keep both apps open. Anyone nearby can notice or copy a signal. Use harmless test messages."
                    : "Keep both apps open. Leaving clears your session. Use harmless test notes only.")
            }
        }
    }

    private func field<Content: View>(_ label: String, @ViewBuilder input: () -> Content) -> some View {
        HStack(spacing: 12) {
            Text(label).font(.subheadline.weight(.semibold)).fixedSize(horizontal: false, vertical: true)
            input().multilineTextAlignment(.trailing).frame(minWidth: 90, minHeight: 54)
                .accessibilityLabel(label)
        }
    }
}

struct GuideView: View {
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 19) {
                    item("Set up both phones", "Turn on Bluetooth. Wi-Fi and phone service can be off. In airplane mode, turn Bluetooth back on where permitted. Start a metre apart with the screens unlocked.")
                    item("Try a silent signal", "On both phones choose Presence and start listening. Tap Announce on one, then Go quiet. Swap roles. A matching signal can be copied. Silence could simply mean a missed report.")
                    item("Send one word", "Select Words on both. Tap Here on one phone, then wait about 15 seconds. Each phone interprets on and off times using the selected code. A missing burst can produce a different letter.")
                    item("Test real notes", "In Notes, expand Delivery check on each phone. Reset at each distance, then send OK five times. Wait for each receipt. Swap directions. Counts include all notes and clear when the session ends.")
                    item("Measure presence", "Choose Range on both phones. Reset the receiving count and send ten bursts from the other phone. Swap roles, then increase the distance. The app doesn’t measure metres.")
                    item("Exchange notes", "One iPhone hosts, the other joins. Compare all six new digits in person. Both must confirm. End if they differ. The room code alone cannot identify your partner.")
                    item("Use an Android phone", "For signals, use Roomtone Presence in standard mode. For notes, host on this iPhone and open Roomtone Join on Android. The earlier Roomtone Note uses a different Bluetooth transport.")
                    item("Read in time", "The host chooses 15 or 35 seconds per message. Each countdown starts when that phone sends or receives the text. New messages get a gentle tap on supported iPhones when haptics are enabled. You can mute taps in the room.")
                    item("Leave no chat history", "The five-minute limit, End or leaving the app clears the room and any drafts. A receipt confirms arrival at the other phone. Screenshots, keyboards and copies are outside Roomtone’s control. Use harmless test messages.")
                }.padding(22).frame(maxWidth: 560)
            }
            .background(Ink.paper)
            .foregroundStyle(Ink.text)
            .navigationTitle("First trial")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }.tint(Ink.accent)
    }

    private func item(_ title: String, _ description: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title).font(.headline)
            Text(description).font(.subheadline).foregroundStyle(Ink.sub)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}
