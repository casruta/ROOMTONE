import SwiftUI
import UIKit
import Combine

final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication,
                     shouldAllowExtensionPointIdentifier extensionPointIdentifier: UIApplication.ExtensionPointIdentifier) -> Bool {
        extensionPointIdentifier != .keyboard
    }
}

@main
struct RoomtoneApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate

    var body: some Scene {
        WindowGroup { HomeView() }
    }
}

struct HomeView: View {
    @Environment(\.scenePhase) private var scene
    // The Bluetooth delegates and this callback run on the main queue.
    // No sound, notification preview, vibration permission or message payload.
    @StateObject private var model = SessionModel(onIncoming: {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
    })
    @State private var captured = UIScreen.main.isCaptured
    @State private var help = false
    @State private var hidden = false

    var body: some View {
        ZStack {
            Ink.paper.ignoresSafeArea()
            if captured {
                VStack(spacing: 14) {
                    RoomtoneMark().frame(width: 76, height: 76)
                    Text("Screen sharing is on").font(.title2.bold())
                    Caption("Stop recording or mirroring to start a new session.")
                }.padding(24).multilineTextAlignment(.center)
            } else if scene == .active && !hidden {
                VStack(spacing: 0) {
                    header
                    if model.active && model.notes?.ready == true {
                        NotesView(model: model)
                            .padding(.horizontal, 16)
                            .frame(maxWidth: 560)
                    } else {
                        ScrollView {
                            Group {
                                if !model.active { SetupView(model: model) }
                                else if model.mode == .presence { PresenceView(model: model) }
                                else { NotesView(model: model) }
                            }
                            .padding(.horizontal, 20)
                            .padding(.top, 10)
                            .padding(.bottom, 32)
                            .frame(maxWidth: 560)
                            .frame(maxWidth: .infinity)
                        }
                        .scrollDismissesKeyboard(.interactively)
                        .id(model.active)
                    }
                }
            } else {
                RoomtoneMark().frame(width: 70, height: 70)
            }
        }
        .roundedIfAvailable()
        .foregroundStyle(Ink.text)
        .tint(Ink.accent)
        .sheet(isPresented: $help) { GuideView() }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willResignActiveNotification)) { _ in
            hidden = true
            model.leave(background: false)
        }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in
            updateCapture()
            hidden = false
        }
        .onReceive(NotificationCenter.default.publisher(for: UIScreen.capturedDidChangeNotification)) { _ in
            updateCapture()
        }
        .onChange(of: scene) { next in
            if next == .active { updateCapture(); hidden = false }
            else { model.leave(background: next == .background) }
        }
        .onChange(of: model.active) { active in UIApplication.shared.isIdleTimerDisabled = active }
        .onDisappear {
            UIApplication.shared.isIdleTimerDisabled = false
            model.leave(background: true)
        }
    }

    private func updateCapture() {
        captured = UIScreen.main.isCaptured
        if captured { model.leave(background: true) }
    }

    private var header: some View {
        HStack(spacing: 9) {
            RoomtoneMark().frame(width: 36, height: 36)
            Text("Roomtone").font(.title3.bold()).lineLimit(1).minimumScaleFactor(0.72)
            Spacer(minLength: 4)
            if model.active {
                Text(model.roomTime).font(.subheadline.weight(.semibold)).monospacedDigit()
                    .foregroundStyle(Ink.sub).accessibilityLabel("Time left \(model.roomTime)")
                Button("End") { model.finish() }
                    .font(.subheadline.bold())
                    .padding(.horizontal, 14).frame(minHeight: 44)
                    .background(Ink.soft, in: Capsule())
                    .accessibilityHint("Stops Bluetooth activity and clears this session")
            } else {
                Button { help = true } label: {
                    Image(systemName: "questionmark.circle").font(.title2)
                        .frame(width: 44, height: 44)
                }.accessibilityLabel("How to use Roomtone")
            }
        }
        .padding(.horizontal, 20).padding(.vertical, 8).frame(maxWidth: 560)
    }
}
