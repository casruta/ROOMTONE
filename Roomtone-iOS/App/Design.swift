import SwiftUI

/// Always dark. Plain black, white and the red from the banner, with no
/// images, shadows or animation to load or draw.
enum Ink {
    private static func hex(_ value: Int) -> Color {
        Color(red: Double(value >> 16 & 255) / 255, green: Double(value >> 8 & 255) / 255, blue: Double(value & 255) / 255)
    }

    static let paper = hex(0x000000)
    static let text = hex(0xF2F2F2)
    static let sub = hex(0xA0A0A0)
    static let red = hex(0xD32F2F)
    static let onRed = hex(0xFFFFFF)
    /// Red for words, light enough to read on black.
    static let redText = hex(0xFF6B60)
}

/// The banner's lettering, five by seven squares for each letter.
struct Wordmark: View {
    var cell: CGFloat = 4
    private static let rows = [
        "####....###....###...#...#..#####...###...#...#..#####",
        "#...#..#...#..#...#..##.##....#....#...#..#...#..#....",
        "#...#..#...#..#...#..#.#.#....#....#...#..##..#..#....",
        "####...#...#..#...#..#.#.#....#....#...#..#.#.#..####.",
        "#.#....#...#..#...#..#...#....#....#...#..#..##..#....",
        "#..#...#...#..#...#..#...#....#....#...#..#...#..#....",
        "#...#...###....###...#...#....#.....###...#...#..#####"
    ].map(Array.init)

    var body: some View {
        Canvas { canvas, _ in
            var squares = Path()
            for (y, row) in Self.rows.enumerated() {
                for (x, mark) in row.enumerated() where mark == "#" {
                    squares.addRect(CGRect(x: CGFloat(x) * cell, y: CGFloat(y) * cell, width: cell, height: cell))
                }
            }
            canvas.fill(squares, with: .color(Ink.red))
        }
        .frame(width: CGFloat(Self.rows[0].count) * cell, height: CGFloat(Self.rows.count) * cell)
        .accessibilityElement()
        .accessibilityLabel("Roomtone")
    }
}

/// Three blocks: all filled when connected, one when weak, none when lost.
struct SignalBlocks: View {
    let filled: Int
    var body: some View {
        HStack(alignment: .bottom, spacing: 2) {
            ForEach(1..<4) { step in
                Rectangle().stroke(lineWidth: 1.5)
                    .background(step <= filled ? Ink.text : Ink.paper)
                    .frame(width: 6, height: CGFloat(step) * 4 + 2)
            }
        }
        .accessibilityHidden(true)
    }
}

/// The waiting cursor. It holds still for people who prefer less motion.
struct BlockCursor: View {
    @Environment(\.accessibilityReduceMotion) private var still
    var body: some View {
        TimelineView(.periodic(from: .now, by: 0.6)) { timeline in
            let beat = Int(timeline.date.timeIntervalSinceReferenceDate / 0.6)
            Rectangle().frame(width: 11, height: 20).opacity(still || beat.isMultiple(of: 2) ? 1 : 0)
        }
        .accessibilityHidden(true)
    }
}

struct Rule: View {
    var body: some View { Rectangle().fill(Ink.text).frame(height: 2) }
}

/// A flat block. Pressing it swaps its colors.
struct BlockStyle: ButtonStyle {
    var wide = true
    var fill = Ink.red
    var label = Ink.onRed
    var edge: Color?
    @Environment(\.isEnabled) private var enabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.callout.weight(.bold))
            .textCase(.uppercase)
            .multilineTextAlignment(.center)
            .foregroundStyle(configuration.isPressed ? fill : label)
            .padding(.horizontal, 14).padding(.vertical, 10)
            .frame(maxWidth: wide ? .infinity : nil, minHeight: wide ? 52 : 44)
            .background(configuration.isPressed ? label : fill)
            .border(edge ?? fill, width: 2)
            .opacity(enabled ? 1 : 0.35)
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
