import SwiftUI

struct RoomView: View {
    @ObservedObject var model: SessionModel
    let room: Room
    @FocusState private var typing: Bool
    @State private var showingNumber = false

    var body: some View {
        VStack(spacing: 8) {
            header
            Divider()
            conversation
            if let warning { banner(warning) }
            if model.status != .closed && (model.partner != nil || !model.messages.isEmpty) { composer }
        }
        .padding(.horizontal, 16)
        .frame(maxWidth: 560)
        .alert("Safety number", isPresented: $showingNumber) {
            Button("Done", role: .cancel) {}
        } message: {
            Text("\(spaced(model.safetyNumber ?? ""))\n\nIf both phones show the same number, nobody is in between.")
        }
    }

    private var other: String { model.partner ?? "the other person" }

    private var headline: String {
        switch model.status {
        case .starting: return "Starting Bluetooth…"
        case .waiting: return model.hosting ? "Waiting for someone to join" : "Looking for the room…"
        case .joining: return "Connecting…"
        case .together:
            if model.range == .away { return "\(other) is in another app" }
            return model.range == .weak ? "Connected to \(other), weak signal" : "Connected to \(other)"
        case .reconnecting:
            switch model.range {
            case .lost: return "\(other) is out of range"
            case .away: return "\(other) is in another app"
            default: return "Reconnecting to \(other)…"
            }
        case .closed: return "Room closed"
        }
    }

    private var warning: (icon: String, text: String)? {
        switch model.range {
        case .good: return nil
        case .weak: return ("exclamationmark.circle", "The signal is getting weak. Stay closer to \(other) to keep talking.")
        case .away: return ("moon.zzz", "\(other) isn’t looking at Roomtone right now. Your messages arrive when they come back.")
        case .lost:
            return ("location.slash", model.stillLooking
                ? "\(other) is still out of range. If you’re already close, check that Roomtone is open on both phones."
                : "\(other) is out of range. Move closer together. Your messages send when you reconnect.")
        }
    }

    private func banner(_ warning: (icon: String, text: String)) -> some View {
        HStack(spacing: 10) {
            Image(systemName: warning.icon).accessibilityHidden(true)
            Text(warning.text).font(.footnote.weight(.medium)).fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
        .foregroundStyle(model.range == .away ? Ink.text : Ink.warning)
        .padding(12)
        .background(Ink.soft, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .accessibilityElement(children: .combine)
    }

    private var header: some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 3) {
                Text(room.name).font(.title3.bold()).lineLimit(1)
                Text(headline).font(.footnote.weight(.medium))
                    .foregroundStyle(model.range == .weak || model.range == .lost ? Ink.warning
                        : model.status == .together ? Ink.accent : Ink.sub)
            }
            Spacer(minLength: 4)
            Menu {
                Toggle("Tap on new messages", isOn: $model.taps)
                if model.safetyNumber != nil {
                    Button("Show safety number") { showingNumber = true }
                }
            } label: {
                Image(systemName: "ellipsis.circle").font(.title2).frame(width: 44, height: 44)
            }.accessibilityLabel("Room options")
            Button("Leave") { model.leave() }
                .font(.subheadline.bold())
                .padding(.horizontal, 14).frame(minHeight: 44)
                .background(Ink.soft, in: Capsule())
        }
        .padding(.top, 8)
    }

    private var conversation: some View {
        ScrollViewReader { proxy in
            ScrollView {
                VStack(spacing: 10) {
                    if model.messages.isEmpty { opening }
                    ForEach(model.messages) { message in
                        MessageBubble(message: message).id(message.id)
                    }
                    if let problem = model.problem { Caption(problem) }
                    if !model.notice.isEmpty { Caption(model.notice) }
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 6)
            }
            .scrollDismissesKeyboard(.interactively)
            .onChange(of: model.messages.last?.id) { id in
                if let id { withAnimation { proxy.scrollTo(id, anchor: .bottom) } }
            }
            .onChange(of: typing) { focused in
                if focused, let id = model.messages.last?.id { proxy.scrollTo(id, anchor: .bottom) }
            }
        }
    }

    /// Shown until the first message.
    private var opening: some View {
        VStack(spacing: 14) {
            RoomtoneMark().frame(width: 84, height: 84)
            if model.status == .together {
                Text("Say hello to \(other)").font(.headline)
            } else {
                VStack(spacing: 6) {
                    Text(room.name).font(.title2.bold()).multilineTextAlignment(.center)
                    if !room.password.isEmpty { Text("Password: \(room.password)").font(.body) }
                }
                Caption(hint).multilineTextAlignment(.center)
                if model.hosting, let invitation = model.invitation {
                    ShareLink(item: invitation) { Label("Share room details", systemImage: "square.and.arrow.up") }
                        .font(.subheadline.weight(.semibold))
                }
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 26)
    }

    private var hint: String {
        if model.stillLooking {
            return model.hosting
                ? "Still waiting. Check that the other phone is close by, chose Join and used this room name."
                : "Still looking. Check that the other phone is close by, chose Create and used this room name."
        }
        return model.hosting
            ? "The other person opens Roomtone, chooses Join and enters the same room name\(room.password.isEmpty ? "" : " and password")."
            : "Keep both phones close together with Roomtone open."
    }

    private var composer: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .bottom, spacing: 6) {
                TextField("Message", text: $model.draft, axis: .vertical)
                    .lineLimit(1...5).focused($typing).submitLabel(.send)
                    .onChange(of: model.draft) { model.draftChanged($0) }
                    .padding(.leading, 14).padding(.vertical, 14)
                Button { model.send() } label: {
                    Image(systemName: "arrow.up.circle.fill")
                        .font(.system(size: 35, weight: .medium))
                        .frame(width: 50, height: 50)
                }
                .accessibilityLabel("Send").disabled(!model.canSend)
            }
            .background(Ink.panel, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            if model.tooLong {
                Text("That’s too long for one message. Try sending it in parts.")
                    .font(.footnote.weight(.medium)).foregroundStyle(Ink.warning)
            }
        }
        .padding(.bottom, 6)
    }

    private func spaced(_ number: String) -> String { "\(number.prefix(3)) \(number.suffix(3))" }
}

struct MessageBubble: View {
    let message: RoomSession.Message

    private var status: String {
        switch message.delivery {
        case .received: return ""
        case .sending: return "Sending…"
        case .slow: return "Not delivered yet"
        case .delivered: return "Delivered"
        case .failed: return "Not delivered"
        }
    }

    var body: some View {
        HStack(spacing: 0) {
            if message.mine { Spacer(minLength: 40) }
            VStack(alignment: .leading, spacing: 5) {
                if !message.mine { Kicker(message.sender) }
                Text(verbatim: message.body).font(.body)
                    .fixedSize(horizontal: false, vertical: true)
                    .textSelection(.enabled)
                if message.mine {
                    Text(status).font(.caption)
                        .foregroundStyle(message.delivery == .failed ? Ink.warning : Ink.sub)
                }
            }
            .padding(13)
            .background(message.mine ? Ink.mint : Ink.panel,
                        in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            if !message.mine { Spacer(minLength: 40) }
        }
        .accessibilityElement(children: .combine)
    }
}
