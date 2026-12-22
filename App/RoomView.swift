import SwiftUI

struct RoomView: View {
    @ObservedObject var model: SessionModel
    let room: Room
    @FocusState private var typing: Bool
    @State private var showingNumber = false

    var body: some View {
        VStack(spacing: 0) {
            header
            conversation
            if let warning { banner(warning) }
            if model.status != .closed && (model.partner != nil || !model.messages.isEmpty) { composer }
        }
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

    private var warning: String? {
        switch model.range {
        case .good: return nil
        case .weak: return "The signal is getting weak. Stay closer to \(other) to keep talking."
        case .away: return "\(other) isn’t looking at Roomtone right now. Your messages arrive when they come back."
        case .lost:
            return model.stillLooking
                ? "\(other) is still out of range. If you’re already close, check that Roomtone is open on both phones."
                : "\(other) is out of range. Move closer together. Your messages send when you reconnect."
        }
    }

    private var blocks: Int {
        guard model.status == .together else { return 0 }
        return model.range == .weak ? 1 : 3
    }

    /// White on black turned inside out, so it stands out without another color.
    private func banner(_ text: String) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Text("!").font(.body.weight(.bold)).accessibilityHidden(true)
            Text(text).font(.footnote.weight(.semibold)).fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
        .foregroundStyle(Ink.paper)
        .padding(.horizontal, 16).padding(.vertical, 12)
        .background(Ink.text)
        .accessibilityElement(children: .combine)
    }

    private var header: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Text(room.name).font(.title3.weight(.bold)).lineLimit(1)
                Spacer(minLength: 4)
                Menu {
                    Toggle("Tap on new messages", isOn: $model.taps)
                    if model.safetyNumber != nil {
                        Button("Show safety number") { showingNumber = true }
                    }
                } label: {
                    Text("•••").font(.callout.weight(.bold)).frame(width: 44, height: 44)
                }.accessibilityLabel("Room options")
                Button("Leave") { model.leave() }
                    .buttonStyle(BlockStyle(wide: false, fill: Ink.paper, label: Ink.text, edge: Ink.text))
            }
            .padding(.horizontal, 16).padding(.top, 8)
            HStack(spacing: 10) {
                SignalBlocks(filled: blocks)
                Text(headline).font(.footnote.weight(.semibold)).fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 16).padding(.top, 2).padding(.bottom, 10)
            Rule()
        }
    }

    private var conversation: some View {
        ScrollViewReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if model.messages.isEmpty { opening }
                    MessageList(messages: model.messages, revision: model.revision).equatable()
                    if let problem = model.problem { Caption(problem) }
                    if !model.notice.isEmpty { Caption(model.notice) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
            }
            .scrollDismissesKeyboard(.interactively)
            .onChange(of: model.messages.last?.id) { id in
                if let id { proxy.scrollTo(id, anchor: .bottom) }
            }
            .onChange(of: typing) { focused in
                if focused, let id = model.messages.last?.id { proxy.scrollTo(id, anchor: .bottom) }
            }
        }
    }

    /// Shown until the first message.
    private var opening: some View {
        VStack(alignment: .leading, spacing: 16) {
            if model.status == .together {
                Text("Say hello to \(other).").font(.title3.weight(.bold))
            } else {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Room: \(room.name)")
                    if !room.password.isEmpty { Text("Password: \(room.password)") }
                }.font(.title3.weight(.bold))
                Caption(hint)
                BlockCursor()
                if model.hosting, let invitation = model.invitation {
                    ShareLink(item: invitation) { Text("Share room details") }
                        .buttonStyle(BlockStyle(fill: Ink.paper, label: Ink.text, edge: Ink.text))
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.vertical, 10)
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
        VStack(alignment: .leading, spacing: 0) {
            Rule()
            HStack(alignment: .bottom, spacing: 8) {
                Text(">").font(.body.weight(.bold)).foregroundStyle(Ink.redText)
                    .padding(.vertical, 14).accessibilityHidden(true)
                TextField("Message", text: $model.draft, axis: .vertical)
                    .lineLimit(1...5).focused($typing).submitLabel(.send)
                    .onChange(of: model.draft) { model.draftChanged($0) }
                    .padding(.vertical, 14)
                Button("Send") { model.send() }
                    .buttonStyle(BlockStyle(wide: false)).disabled(!model.canSend)
                    .padding(.vertical, 4)
            }
            .padding(.horizontal, 16)
            if model.tooLong {
                Text("That’s too long for one message. Try sending it in parts.")
                    .font(.footnote.weight(.semibold)).foregroundStyle(Ink.redText)
                    .padding(.horizontal, 16).padding(.bottom, 10)
            }
        }
    }

    private func spaced(_ number: String) -> String { "\(number.prefix(3)) \(number.suffix(3))" }
}

/// Typing redraws the screen on every key. This part sits still unless a
/// message changed, and only builds the lines that are in view.
struct MessageList: View, Equatable {
    let messages: [RoomSession.Message]
    let revision: Int

    static func == (a: Self, b: Self) -> Bool { a.revision == b.revision && a.messages.count == b.messages.count }

    var body: some View {
        LazyVStack(alignment: .leading, spacing: 14) {
            ForEach(messages) { MessageLine(message: $0).id($0.id) }
        }
    }
}

/// A line in the conversation, like a printout: who, what, and whether it arrived.
struct MessageLine: View {
    let message: RoomSession.Message

    private var sender: String { message.mine ? "You" : message.sender }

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
        VStack(alignment: .leading, spacing: 3) {
            Text("\(sender)>").font(.subheadline.weight(.bold))
                .foregroundStyle(message.mine ? Ink.sub : Ink.redText)
            Text(verbatim: message.body).font(.body)
                .fixedSize(horizontal: false, vertical: true)
                .textSelection(.enabled)
            if message.mine {
                Text(status).font(.caption)
                    .foregroundStyle(message.delivery == .failed ? Ink.redText : Ink.sub)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(sender): \(message.body). \(status)")
    }
}
