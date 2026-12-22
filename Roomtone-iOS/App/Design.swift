import SwiftUI
import UIKit

/// Two flat colors and the red from the banner. Square edges, no shadows.
enum Ink {
    private static func pair(_ light: Int, _ dark: Int) -> Color {
        Color(uiColor: UIColor { trait in
            let rgb = trait.userInterfaceStyle == .dark ? dark : light
            return UIColor(red: CGFloat((rgb >> 16) & 255) / 255,
                           green: CGFloat((rgb >> 8) & 255) / 255,
                           blue: CGFloat(rgb & 255) / 255, alpha: 1)
        })
    }

    static let paper = pair(0xFFFFFF, 0x111111)
    static let text = pair(0x111111, 0xF2F2F2)
    static let sub = pair(0x595959, 0xA8A8A8)
    static let red = pair(0xD32F2F, 0xD32F2F)
    static let onRed = pair(0xFFFFFF, 0xFFFFFF)
    /// Red for words, light enough to read on black.
    static let redText = pair(0xC62828, 0xFF7A70)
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
            canvas.fill(squares, with: .color(Ink.onRed))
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
