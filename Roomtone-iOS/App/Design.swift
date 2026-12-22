import SwiftUI
import UIKit

enum Ink {
    private static func pair(_ light: Int, _ dark: Int) -> Color {
        Color(uiColor: UIColor { trait in
            let rgb = trait.userInterfaceStyle == .dark ? dark : light
            return UIColor(red: CGFloat((rgb >> 16) & 255) / 255,
                           green: CGFloat((rgb >> 8) & 255) / 255,
                           blue: CGFloat(rgb & 255) / 255, alpha: 1)
        })
    }

    static let paper = pair(0xF4F6F1, 0x101B1C)
    static let panel = pair(0xFFFFFF, 0x1A2A2C)
    static let text = pair(0x102F31, 0xF0F7F2)
    static let sub = pair(0x47615E, 0xB1C9C5)
    static let action = pair(0x123B39, 0xBBF2DF)
    static let onAction = pair(0xFFFFFF, 0x102F31)
    static let accent = pair(0x116754, 0x90EACC)
    static let soft = pair(0xE1EBE5, 0x283E3D)
    static let mint = pair(0xC4F3E1, 0x15473E)
    static let warning = pair(0x95411F, 0xFFB893)
}

struct RoomtoneMark: View {
    var body: some View {
        Canvas { canvas, size in
            let r = min(size.width, size.height) / 100
            for side in [CGFloat(-1), CGFloat(1)] {
                let x = size.width / 2 + side * 15 * r
                let y = size.height / 2
                let dot = CGRect(x: x - 7*r, y: y - 7*r, width: 14*r, height: 14*r)
                canvas.fill(Path(ellipseIn: dot), with: .color(Ink.accent))
                for radius in [CGFloat(20), CGFloat(34)] {
                    var arc = Path()
                    let angle = side < 0 ? 180.0 : 0.0
                    arc.addArc(center: CGPoint(x: x, y: y), radius: r * radius,
                               startAngle: .degrees(angle - 60), endAngle: .degrees(angle + 60),
                               clockwise: false)
                    canvas.stroke(arc, with: .color(Ink.accent),
                                  style: StrokeStyle(lineWidth: 6*r, lineCap: .round))
                }
            }
        }
        .aspectRatio(1, contentMode: .fit)
        .accessibilityHidden(true)
    }
}

struct ActionStyle: ButtonStyle {
    enum Kind { case primary, soft, mint }
    var kind: Kind = .primary
    @Environment(\.isEnabled) private var enabled
    init(_ kind: Kind = .primary) { self.kind = kind }

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.body.weight(.semibold))
            .multilineTextAlignment(.center)
            .foregroundStyle(kind == .primary ? Ink.onAction : Ink.text)
            .padding(.horizontal, 10).padding(.vertical, 11)
            .frame(maxWidth: .infinity, minHeight: 49)
            .background(kind == .primary ? Ink.action : (kind == .mint ? Ink.mint : Ink.soft),
                        in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .opacity(enabled ? (configuration.isPressed ? 0.75 : 1) : 0.44)
            .contentShape(Rectangle())
    }
}

struct Caption: View {
    let title: String
    init(_ title: String) { self.title = title }
    var body: some View {
        Text(title).font(.footnote).foregroundStyle(Ink.sub)
            .fixedSize(horizontal: false, vertical: true)
    }
}

struct Kicker: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        Text(text.uppercased()).font(.caption2.weight(.bold)).tracking(1.1)
            .foregroundStyle(Ink.sub).fixedSize(horizontal: false, vertical: true)
    }
}

extension View {
    func panel(_ color: Color = Ink.panel) -> some View {
        self.padding(18).frame(maxWidth: .infinity, alignment: .leading)
            .background(color, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
    }
    @ViewBuilder func roundedIfAvailable() -> some View {
        if #available(iOS 16.1, *) { self.fontDesign(.rounded) } else { self }
    }
    @ViewBuilder func disableWritingTools() -> some View {
        #if compiler(>=6.0)
        if #available(iOS 18, *) { self.writingToolsBehavior(.disabled) } else { self }
        #else
        self
        #endif
    }
    func privateEntry() -> some View {
        autocorrectionDisabled()
            .textInputAutocapitalization(.never)
            .textContentType(nil)
            .disableWritingTools()
            .privacySensitive()
    }
}

struct QuickWords: View {
    let action: (Int) -> Void
    @Environment(\.dynamicTypeSize) private var size
    var body: some View {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: size >= .xLarge ? 2 : 4), spacing: 8) {
            ForEach(SignalCode.wordsList.indices, id: \.self) { index in
                Button(SignalCode.wordsList[index]) { action(index) }
                    .buttonStyle(ActionStyle(.soft))
            }
        }
    }
}

func secondsLeft(_ milliseconds: Int) -> String {
    "\(max(0, (milliseconds + 999) / 1_000)) s"
}
