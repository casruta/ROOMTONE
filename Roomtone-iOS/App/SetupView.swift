import SwiftUI

struct SetupView: View {
    @ObservedObject var model: SessionModel
    private enum Field: Hashable { case name, room, password }
    @FocusState private var focus: Field?

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            VStack(alignment: .leading, spacing: 7) {
                Text("Talk without internet").font(.title.bold()).fixedSize(horizontal: false, vertical: true)
                Caption("Roomtone connects two nearby iPhones over Bluetooth.")
            }
            if !model.notice.isEmpty {
                Text(model.notice).font(.subheadline.weight(.medium)).foregroundStyle(Ink.accent)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Picker("Create or join", selection: $model.saved.hosting) {
                Text("Create a room").tag(true)
                Text("Join a room").tag(false)
            }.pickerStyle(.segmented)
            VStack(spacing: 0) {
                field("Your name") {
                    TextField("Your name", text: $model.saved.name)
                        .textInputAutocapitalization(.words).autocorrectionDisabled()
                        .focused($focus, equals: .name).submitLabel(.next).onSubmit { focus = .room }
                }
                Divider()
                field("Room name") {
                    TextField("Blue Tent", text: $model.saved.room)
                        .textInputAutocapitalization(.words).autocorrectionDisabled()
                        .focused($focus, equals: .room).submitLabel(.next).onSubmit { focus = .password }
                }
                Divider()
                field("Password") {
                    TextField("Optional", text: $model.saved.password)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                        .focused($focus, equals: .password).submitLabel(.go).onSubmit { enter() }
                }
            }
            .padding(.horizontal, 16)
            .background(Ink.panel, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            Caption(model.hosting
                ? "Pick a room name and tell the other person before you’re offline. Add a password to keep others out. This phone remembers them."
                : "Enter the room name and password you were given. Capital letters and spaces in the room name don’t matter.")
            Button(model.hosting ? "Create room" : "Join room") { enter() }
                .buttonStyle(ActionStyle())
            if model.hosting, let invitation = model.invitation {
                ShareLink(item: invitation) {
                    Label("Share room details", systemImage: "square.and.arrow.up")
                        .font(.subheadline.weight(.semibold)).frame(maxWidth: .infinity, minHeight: 44)
                }
            }
        }
    }

    private func enter() {
        focus = nil
        model.enter()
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
                    item("Before you’re offline", "Install Roomtone on both iPhones. Agree on a room name, and a password if you want one.")
                    item("Start talking", "Turn on Bluetooth. One person creates the room and the other joins it. Wi-Fi and phone service can be off, even in airplane mode with Bluetooth turned back on.")
                    item("Stay close", "Bluetooth reaches people nearby. Walls and pockets shorten the distance. Roomtone warns you when the signal gets weak, tells you when you’re out of range and reconnects when you’re close again.")
                    item("Keep the app open", "Messages arrive while Roomtone is on screen. If you switch to another app, the chat picks up when you come back.")
                    item("When you leave", "The conversation is gone from your phone once you leave the room. The room details stay for next time.")
                }.padding(22).frame(maxWidth: 560)
            }
            .background(Ink.paper)
            .foregroundStyle(Ink.text)
            .navigationTitle("How it works")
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
