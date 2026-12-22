import SwiftUI
import UIKit

@main
struct RoomtoneApp: App {
    var body: some Scene {
        WindowGroup { HomeView() }
    }
}

struct HomeView: View {
    @Environment(\.scenePhase) private var scene
    @StateObject private var model = SessionModel(saved: .load(), remember: { $0.save() }, onIncoming: {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
    }, onRange: { back in
        UINotificationFeedbackGenerator().notificationOccurred(back ? .success : .warning)
    })
    @State private var help = false

    var body: some View {
        ZStack {
            Ink.paper.ignoresSafeArea()
            if let room = model.room {
                RoomView(model: model, room: room)
            } else {
                VStack(spacing: 0) {
                    header
                    ScrollView {
                        SetupView(model: model)
                            .padding(.horizontal, 20)
                            .padding(.top, 10)
                            .padding(.bottom, 32)
                            .frame(maxWidth: 560)
                            .frame(maxWidth: .infinity)
                    }
                    .scrollDismissesKeyboard(.interactively)
                }
            }
        }
        .roundedIfAvailable()
        .foregroundStyle(Ink.text)
        .tint(Ink.accent)
        .sheet(isPresented: $help) { GuideView() }
        .onChange(of: scene) { next in
            if next == .background { model.paused() } else if next == .active { model.resumed() }
        }
        // Keep the screen on in a room, because messages only arrive while the app is open.
        .onChange(of: model.room != nil) { open in UIApplication.shared.isIdleTimerDisabled = open }
    }

    private var header: some View {
        HStack(spacing: 9) {
            RoomtoneMark().frame(width: 36, height: 36)
            Text("Roomtone").font(.title3.bold()).lineLimit(1).minimumScaleFactor(0.72)
            Spacer(minLength: 4)
            Button { help = true } label: {
                Image(systemName: "questionmark.circle").font(.title2)
                    .frame(width: 44, height: 44)
            }.accessibilityLabel("How it works")
        }
        .padding(.horizontal, 20).padding(.vertical, 8).frame(maxWidth: 560)
    }
}
