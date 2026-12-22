import SwiftUI

struct SetupView: View {
    @ObservedObject var model: SessionModel
    private enum Field: Hashable { case name, room, password }
    @FocusState private var focus: Field?

    var body: some View {
        VStack(alignment: .leading, spacing: 20) {
            VStack(alignment: .leading, spacing: 8) {
                Text("Talk without internet.").font(.title2.weight(.bold)).fixedSize(horizontal: false, vertical: true)
                Caption("Two nearby iPhones, connected over Bluetooth.")
            }
            if !model.notice.isEmpty {
                Text(model.notice).font(.subheadline.weight(.bold)).foregroundStyle(Ink.redText)
                    .fixedSize(horizontal: false, vertical: true)
            }
            HStack(spacing: 0) {
                choice("Create", hosting: true)
                choice("Join", hosting: false)
            }.border(Ink.text, width: 2)
            VStack(spacing: 16) {
                field("Your name") {
                    TextField("Your name", text: $model.saved.name)
                        .textInputAutocapitalization(.words).autocorrectionDisabled()
                        .focused($focus, equals: .name).submitLabel(.next).onSubmit { focus = .room }
                }
                field("Room name") {
                    TextField("Blue Tent", text: $model.saved.room)
                        .textInputAutocapitalization(.words).autocorrectionDisabled()
                        .focused($focus, equals: .room).submitLabel(.next).onSubmit { focus = .password }
                }
                field("Password") {
                    TextField("Optional", text: $model.saved.password)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                        .focused($focus, equals: .password).submitLabel(.go).onSubmit { enter() }
                }
            }
            Caption(model.hosting
                ? "Pick a room name and tell the other person before you’re offline. Add a password to keep others out. This phone remembers them."
                : "Enter the room name and password you were given. Capital letters and spaces in the room name don’t matter.")
            Button(model.hosting ? "Create room" : "Join room") { enter() }
                .buttonStyle(BlockStyle())
            if model.hosting, let invitation = model.invitation {
                ShareLink(item: invitation) {
                    Text("Share room details")
                }.buttonStyle(BlockStyle(fill: Ink.paper, label: Ink.text, edge: Ink.text))
            }
        }
    }

    private func choice(_ title: String, hosting: Bool) -> some View {
        let chosen = model.saved.hosting == hosting
        return Button { model.saved.hosting = hosting } label: {
            Text(title).font(.callout.weight(.bold)).textCase(.uppercase)
                .foregroundStyle(chosen ? Ink.paper : Ink.text)
                .frame(maxWidth: .infinity, minHeight: 46)
                .background(chosen ? Ink.text : Ink.paper)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(title) a room")
        .accessibilityAddTraits(chosen ? .isSelected : [])
    }

    private func enter() {
        focus = nil
        model.enter()
    }

    private func field<Content: View>(_ label: String, @ViewBuilder input: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label).font(.footnote.weight(.bold)).foregroundStyle(Ink.sub).accessibilityHidden(true)
            input().font(.title3).frame(minHeight: 40).accessibilityLabel(label)
            Rule()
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
        }
        .monospaced()
        .tint(Ink.redText)
    }

    private func item(_ title: String, _ description: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title).font(.headline)
            Text(description).font(.subheadline).foregroundStyle(Ink.sub)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}
