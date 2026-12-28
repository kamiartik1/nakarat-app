import SwiftUI
import UIKit

struct RootView: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        let copy = model.copy
        Group {
            switch model.screen {
            case .welcome:
                WelcomeScreen()
            case .intro:
                IntroScreen()
            case .rules:
                RulesScreen()
            case .spotify:
                SpotifyScreen()
            case .mode:
                ModeScreen()
            case .home:
                HomeScreen()
            case .settings:
                SettingsScreen()
            case .scanner:
                ScannerScreen()
            case .player:
                PlayerScreen()
            }
        }
        .environment(\.copy, copy)
        .overlay(alignment: .trailing) {
            if UITestLaunch.isEnabled {
                UITestScanInjector()
            }
        }
        .overlay(alignment: .bottomLeading) {
            if model.screen == .player {
                Color.clear
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
                    .onLongPressGesture(minimumDuration: 0.6) {
                        model.diagnosticsOpen = true
                    }
                    .accessibilityIdentifier("player-diagnostics")
            }
        }
        .sheet(isPresented: $model.diagnosticsOpen) {
            DiagnosticsSheet()
                .environmentObject(model)
        }
        .sheet(isPresented: $model.privacyOpen) {
            PrivacySheet()
                .environmentObject(model)
        }
        .fullScreenCover(isPresented: $model.rulesBrowserPresented, onDismiss: {
            model.rulesBrowserDismissed()
        }) {
            SafariRulesView(url: DetailedRules.url)
                .ignoresSafeArea()
        }
        .overlay(alignment: .topTrailing) {
            if UITestLaunch.isEnabled, let url = model.lastOpenedRulesURL {
                Text(url.absoluteString)
                    .font(.system(size: 1))
                    .accessibilityIdentifier("opened-rules-url")
            }
        }
    }
}

private struct CopyKey: EnvironmentKey {
    static let defaultValue = Copy.turkish
}

extension EnvironmentValues {
    var copy: Copy {
        get { self[CopyKey.self] }
        set { self[CopyKey.self] = newValue }
    }
}

struct WelcomeScreen: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.copy) private var copy

    var body: some View {
        NakaratBackground {
            VStack(spacing: 0) {
                Spacer().frame(height: 56)
                BrandLockup()
                TaglinePill(text: copy.tagline)
                    .padding(.top, 14)
                VStack(spacing: 0) {
                    localeRow(label: copy.region, value: copy.turkey)
                    Divider().background(Brand.border)
                    Button {
                        model.setLanguage(model.language == .tr ? .en : .tr)
                    } label: {
                        localeRow(
                            label: copy.language,
                            value: model.language == .tr ? copy.turkish : copy.english
                        )
                    }
                    .buttonStyle(.plain)
                }
                .background(Brand.card)
                .overlay(RoundedRectangle(cornerRadius: 22).stroke(Brand.border, lineWidth: 1))
                .clipShape(RoundedRectangle(cornerRadius: 22))
                .padding(.top, 48)

                Text(copy.checkRegion)
                    .font(Poppins.regular(13))
                    .foregroundStyle(Brand.muted)
                    .multilineTextAlignment(.center)
                    .padding(.top, 14)

                Spacer()
                PrimaryButton(title: copy.continueLabel, trailing: "→") {
                    model.screen = .intro
                }
                Button(copy.privacyLink) {
                    model.privacyOpen = true
                }
                .font(Poppins.medium(13))
                .foregroundStyle(Brand.amber)
                .padding(.top, 16)
                .padding(.bottom, 8)
            }
            .padding(.horizontal, 24)
        }
    }

    private func localeRow(label: String, value: String) -> some View {
        HStack {
            Text(label)
                .font(Poppins.medium(16))
                .foregroundStyle(Brand.text)
            Spacer()
            VStack(alignment: .trailing, spacing: 2) {
                Text(value)
                    .font(Poppins.semibold(16))
                    .foregroundStyle(Brand.text)
                Text(copy.systemDefault)
                    .font(Poppins.regular(12))
                    .foregroundStyle(Brand.muted)
            }
            Text("›")
                .font(.system(size: 20))
                .foregroundStyle(Brand.muted)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 16)
    }
}

struct IntroScreen: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.copy) private var copy

    var body: some View {
        NakaratBackground {
            VStack(spacing: 0) {
                Spacer().frame(height: 36)
                Text(copy.firstTimeTitle)
                    .font(Poppins.extraBold(28))
                    .foregroundStyle(Brand.text)
                    .multilineTextAlignment(.center)
                Text(copy.firstTimeLead)
                    .font(Poppins.regular(15))
                    .foregroundStyle(Brand.muted)
                    .multilineTextAlignment(.center)
                    .padding(.top, 14)
                    .padding(.horizontal, 8)
                ScanIntroArt()
                    .padding(.top, 28)
                Spacer()
                PrimaryButton(title: copy.readRules) {
                    model.screen = .rules
                }
                SecondaryButton(title: copy.continueLabel, trailing: "→") {
                    model.screen = .spotify
                }
                .padding(.top, 12)
                .padding(.bottom, 8)
            }
            .padding(.horizontal, 24)
        }
    }
}

struct RulesScreen: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.copy) private var copy

    var body: some View {
        NakaratBackground {
            VStack(alignment: .leading, spacing: 0) {
                HStack {
                    CircleIconButton(systemName: "chevron.left") {
                        model.screen = model.onboarded ? .home : .intro
                    }
                    Spacer()
                    Text(copy.howtoTitle)
                        .font(Poppins.bold(16))
                        .foregroundStyle(Brand.text)
                    Spacer()
                    Color.clear.frame(width: 46, height: 46)
                }
                Text(copy.howtoLead)
                    .font(Poppins.regular(15))
                    .foregroundStyle(Brand.muted)
                    .frame(maxWidth: .infinity)
                    .padding(.top, 18)
                VStack(spacing: 12) {
                    step("1", copy.stepScanTitle, copy.stepScanBody)
                    step("2", copy.stepListenTitle, copy.stepListenBody)
                    step("3", copy.stepPlaceTitle, copy.stepPlaceBody)
                }
                .padding(.top, 22)
                Spacer()
                SecondaryButton(title: copy.readFullRules, accessibilityID: "rules-full", uppercase: false) {
                    model.openDetailedRules()
                }
                .padding(.bottom, 12)
                PrimaryButton(title: copy.continueLabel) {
                    model.screen = model.onboarded ? .home : .spotify
                }
                .padding(.bottom, 8)
            }
            .padding(.horizontal, 24)
            .padding(.top, 12)
        }
    }

    private func step(_ number: String, _ title: String, _ body: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Text(number)
                .font(Poppins.extraBold(18))
                .foregroundStyle(Brand.crimson)
                .frame(width: 48, height: 48)
                .background(Brand.crimson.opacity(0.14))
                .clipShape(RoundedRectangle(cornerRadius: 16))
            VStack(alignment: .leading, spacing: 4) {
                Text(title)
                    .font(Poppins.semibold(16))
                    .foregroundStyle(Brand.text)
                Text(body)
                    .font(Poppins.regular(13))
                    .foregroundStyle(Brand.muted)
            }
            Spacer()
        }
        .padding(18)
        .background(Brand.card)
        .overlay(RoundedRectangle(cornerRadius: 24).stroke(Brand.border, lineWidth: 1))
        .clipShape(RoundedRectangle(cornerRadius: 24))
    }
}

struct SpotifyScreen: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.copy) private var copy

    var body: some View {
        NakaratBackground {
            VStack(spacing: 0) {
                Spacer().frame(height: 28)
                Text(copy.spotifyTitle)
                    .font(Poppins.extraBold(28))
                    .foregroundStyle(Brand.text)
                    .multilineTextAlignment(.center)
                Text(copy.spotifyLead)
                    .font(Poppins.regular(15))
                    .foregroundStyle(Brand.muted)
                    .multilineTextAlignment(.center)
                    .padding(.top, 14)
                Spacer()
                SpotifyHero()
                Spacer()
                Button {
                    model.connectSpotify()
                } label: {
                    HStack(spacing: 10) {
                        Image(systemName: "waveform")
                        Text(copy.connectSpotify.uppercased())
                            .font(Poppins.bold(15))
                            .tracking(1.1)
                    }
                    .foregroundStyle(Color(red: 4 / 255, green: 20 / 255, blue: 10 / 255))
                    .frame(maxWidth: .infinity)
                    .frame(height: 58)
                    .background(Brand.spotify)
                    .clipShape(Capsule())
                    .shadow(color: Brand.spotify.opacity(0.28), radius: 16, y: 8)
                }
                .buttonStyle(.plain)
                SecondaryButton(title: copy.skipSpotify) {
                    model.skipSpotify()
                }
                .padding(.top, 12)
                if let error = model.error {
                    Text(error.message(copy))
                        .font(Poppins.regular(13))
                        .foregroundStyle(Brand.crimson)
                        .multilineTextAlignment(.center)
                        .padding(.top, 12)
                    if error == .spotifyMissing {
                        Button(copy.installSpotify) {
                            model.openSpotifyStore()
                        }
                        .font(Poppins.semibold(14))
                        .foregroundStyle(Brand.spotify)
                        .padding(.top, 8)
                    }
                }
                Spacer().frame(height: 8)
            }
            .padding(.horizontal, 24)
        }
    }
}

struct ModeScreen: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.copy) private var copy

    var body: some View {
        NakaratBackground {
            VStack(spacing: 0) {
                Spacer().frame(height: 28)
                Text(copy.modeTitle)
                    .font(Poppins.extraBold(28))
                    .foregroundStyle(Brand.text)
                    .multilineTextAlignment(.center)
                VStack(spacing: 14) {
                    modeCard(
                        title: copy.modeFullTitle,
                        body: copy.modeFullBody,
                        extra: copy.modeFullNeed,
                        selected: model.gameMode == .full,
                        colorful: true,
                        window: false
                    ) { model.setGameMode(.full) }
                    modeCard(
                        title: copy.modePreviewTitle,
                        body: copy.modePreviewBody,
                        extra: nil,
                        selected: model.gameMode == .preview,
                        colorful: false,
                        window: true
                    ) { model.setGameMode(.preview) }
                }
                .padding(.top, 28)
                Spacer()
                PrimaryButton(title: copy.continueLabel) {
                    model.completeOnboarding()
                }
                .padding(.bottom, 8)
            }
            .padding(.horizontal, 24)
        }
    }

    private func modeCard(
        title: String,
        body: String,
        extra: String?,
        selected: Bool,
        colorful: Bool,
        window: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(title)
                            .font(Poppins.bold(20))
                            .foregroundStyle(Brand.text)
                        Text(body)
                            .font(Poppins.regular(14))
                            .foregroundStyle(Brand.muted)
                        if let extra {
                            Text(extra)
                                .font(Poppins.semibold(13))
                                .foregroundStyle(Brand.spotify)
                        }
                    }
                    Spacer()
                    ZStack {
                        Circle()
                            .stroke(selected ? Brand.teal : Brand.muted.opacity(0.45), lineWidth: 1.5)
                            .frame(width: 26, height: 26)
                        if selected {
                            Circle()
                                .fill(Brand.teal.opacity(0.16))
                                .frame(width: 26, height: 26)
                            Text("✓")
                                .font(Poppins.bold(13))
                                .foregroundStyle(Brand.teal)
                        }
                    }
                }
                WaveformStrip(colorfulLead: colorful, highlightWindow: window)
                    .padding(.top, 16)
            }
            .padding(18)
            .background(Brand.card)
            .overlay(
                RoundedRectangle(cornerRadius: 24)
                    .stroke(
                        selected
                            ? LinearGradient(colors: [Brand.crimson, Brand.amber], startPoint: .topLeading, endPoint: .bottomTrailing)
                            : LinearGradient(colors: [Brand.border, Brand.border], startPoint: .leading, endPoint: .trailing),
                        lineWidth: 1.5
                    )
            )
            .clipShape(RoundedRectangle(cornerRadius: 24))
        }
        .buttonStyle(.plain)
    }
}

struct HomeScreen: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.copy) private var copy

    var body: some View {
        NakaratBackground {
            VStack(spacing: 0) {
                Spacer().frame(height: 18)
                BrandLockup(compact: true)
                TaglinePill(text: copy.tagline)
                    .padding(.top, 12)
                Spacer()
                BrandIcon(size: 240)
                Spacer()
                PrimaryButton(title: copy.homePlay, accessibilityID: "home-play") {
                    Task { await model.playNow() }
                }
                HStack(spacing: 10) {
                    SecondaryButton(title: copy.homeRules) {
                        model.screen = .rules
                    }
                    CircleIconButton(systemName: "gearshape") {
                        model.screen = .settings
                    }
                }
                .padding(.top, 12)
                .padding(.bottom, 8)
            }
            .padding(.horizontal, 24)
            .overlay(alignment: .bottomTrailing) {
                Text(AppVersionLabel.text)
                    .font(Poppins.regular(11))
                    .foregroundStyle(Brand.muted)
                    .padding(.trailing, 4)
                    .padding(.bottom, 2)
                    .accessibilityIdentifier("home-version")
                    .onLongPressGesture(minimumDuration: 0.6) {
                        model.diagnosticsOpen = true
                    }
            }
        }
    }
}

struct SettingsScreen: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.copy) private var copy

    var body: some View {
        NakaratBackground {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    HStack {
                        CircleIconButton(systemName: "chevron.left") {
                            model.screen = .home
                        }
                        Text(copy.settingsTitle)
                            .font(Poppins.bold(22))
                            .foregroundStyle(Brand.text)
                        Spacer()
                    }
                    VStack(alignment: .leading, spacing: 12) {
                        HStack {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(copy.spotifyStatus)
                                    .font(Poppins.medium(16))
                                    .foregroundStyle(Brand.text)
                                Text(model.connected ? copy.connected : copy.disconnected)
                                    .font(Poppins.regular(13))
                                    .foregroundStyle(Brand.muted)
                            }
                            Spacer()
                            Circle()
                                .fill(model.connected ? Brand.teal : Brand.muted)
                                .frame(width: 8, height: 8)
                        }
                        if model.connected {
                            SecondaryButton(title: copy.disconnect) {
                                model.disconnectSpotify()
                            }
                        } else {
                            PrimaryButton(title: copy.reconnect, fill: Brand.spotify, foreground: Color(red: 4 / 255, green: 20 / 255, blue: 10 / 255)) {
                                model.connectSpotify()
                            }
                        }
                    }
                    .padding(18)
                    .background(Brand.card)
                    .clipShape(RoundedRectangle(cornerRadius: 24))

                    Button {
                        model.screen = .mode
                    } label: {
                        HStack {
                            Text(copy.modeTitle)
                                .font(Poppins.medium(16))
                                .foregroundStyle(Brand.text)
                            Spacer()
                            Text("›").foregroundStyle(Brand.muted)
                        }
                        .padding(18)
                        .background(Brand.card)
                        .clipShape(RoundedRectangle(cornerRadius: 24))
                    }
                    .buttonStyle(.plain)

                    Button {
                        model.setLanguage(model.language == .tr ? .en : .tr)
                    } label: {
                        HStack {
                            Text(copy.language)
                                .font(Poppins.medium(16))
                                .foregroundStyle(Brand.text)
                            Spacer()
                            Text(model.language == .tr ? copy.turkish : copy.english)
                                .font(Poppins.semibold(16))
                                .foregroundStyle(Brand.text)
                        }
                        .padding(18)
                        .background(Brand.card)
                        .clipShape(RoundedRectangle(cornerRadius: 24))
                    }
                    .buttonStyle(.plain)

                    Button {
                        model.openDetailedRules()
                    } label: {
                        HStack {
                            Text(copy.fullRules)
                                .font(Poppins.medium(16))
                                .foregroundStyle(Brand.text)
                            Spacer()
                            Image(systemName: "arrow.up.right")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(Brand.muted)
                        }
                        .padding(18)
                        .background(Brand.card)
                        .clipShape(RoundedRectangle(cornerRadius: 24))
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("settings-full-rules")

                    VStack(alignment: .leading, spacing: 8) {
                        Text(copy.homeTipsTitle)
                            .font(Poppins.semibold(16))
                            .foregroundStyle(Brand.text)
                        Text(copy.homeTip1)
                            .font(Poppins.regular(13))
                            .foregroundStyle(Brand.muted)
                        Text(copy.homeTip2)
                            .font(Poppins.regular(13))
                            .foregroundStyle(Brand.muted)
                    }
                    .padding(18)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Brand.card)
                    .clipShape(RoundedRectangle(cornerRadius: 24))
                }
                .padding(24)
            }
        }
    }
}

struct ScannerScreen: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.copy) private var copy

    var body: some View {
        ZStack {
            Brand.canvas.ignoresSafeArea()
            QRScannerView(
                torchOn: model.torchOn,
                onCode: { value in
                    model.handleScan(value)
                },
                onAuthorization: { granted in
                    DispatchQueue.main.async {
                        model.cameraAuthorizationChanged(granted)
                    }
                }
            )
            .ignoresSafeArea()
            Brand.canvas.opacity(0.40).ignoresSafeArea()

            VStack {
                HStack {
                    StatusPill(
                        text: model.connected || model.demoMode ? copy.spotifyPillOn : copy.spotifyPillOff,
                        active: model.connected || model.demoMode
                    )
                    Spacer()
                    CircleIconButton(systemName: "xmark") {
                        model.screen = .home
                    }
                }
                Spacer()
                ViewfinderOverlay()
                Spacer()
                if model.scanConfirmed {
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 54, weight: .semibold))
                        .foregroundStyle(Brand.teal)
                        .accessibilityElement()
                        .accessibilityIdentifier("scan-success")
                        .accessibilityLabel("scan-success")
                }
                if !model.scanConfirmed {
                    Text(model.resolving ? copy.resolving : copy.scannerHint)
                        .font(Poppins.medium(16))
                        .foregroundStyle(Brand.text)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                }
                if model.cameraDenied {
                    Text(copy.cameraDenied)
                        .font(Poppins.regular(13))
                        .foregroundStyle(Brand.muted)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                        .padding(.top, 8)
                }
                if let error = model.error {
                    Text(error.message(copy))
                        .font(Poppins.regular(13))
                        .foregroundStyle(Color(red: 1, green: 213 / 255, blue: 220 / 255))
                        .padding(12)
                        .background(Brand.crimson.opacity(0.12))
                        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Brand.crimson.opacity(0.35), lineWidth: 1))
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                        .padding(.horizontal, 20)
                }
                Button {
                    model.torchOn.toggle()
                } label: {
                    VStack(spacing: 8) {
                        Image(systemName: "bolt.fill")
                            .foregroundStyle(Brand.amber)
                            .frame(width: 58, height: 58)
                            .background(model.torchOn ? Brand.amber.opacity(0.16) : Brand.surface.opacity(0.95))
                            .overlay(Circle().stroke(model.torchOn ? Brand.amber.opacity(0.45) : Brand.border, lineWidth: 1))
                            .clipShape(Circle())
                        Text(copy.torch)
                            .font(Poppins.regular(13))
                            .foregroundStyle(Brand.muted)
                    }
                }
                .buttonStyle(.plain)
                .padding(.top, 18)
                .padding(.bottom, 12)
            }
            .padding(.horizontal, 20)
            .padding(.top, 12)
        }
        .onAppear {
            DispatchQueue.main.async {
                model.refreshCameraPermission()
            }
        }
    }
}

struct PlayerScreen: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.copy) private var copy

    var body: some View {
        NakaratBackground {
            VStack(spacing: 0) {
                ZStack {
                    HStack {
                        CircleIconButton(systemName: "xmark") {
                            model.leavePlayer(to: .home)
                        }
                        .accessibilityIdentifier("player-close")
                        Spacer()
                        Button {
                            model.openDetailedRules()
                        } label: {
                            Text("?")
                                .font(Poppins.semibold(15))
                                .foregroundStyle(Brand.muted)
                                .frame(width: 32, height: 32)
                                .overlay(Circle().stroke(Brand.muted.opacity(0.55), lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(copy.homeRulesLink)
                        .accessibilityIdentifier("player-rules")
                    }
                    StatusPill(
                        text: HiddenPlayerLogic.statusLabel(
                            isPlaying: model.player.isPlaying,
                            playing: copy.hiddenPlaying,
                            paused: copy.hiddenPaused
                        ),
                        active: model.player.isPlaying
                    )
                    .accessibilityIdentifier("player-status")
                .accessibilityValue(model.lastScanSuccess ? "scan-success" : "")
                }
                Spacer()
                ZStack {
                    VinylView(spinning: model.player.isPlaying, size: 292)
                        .accessibilityIdentifier("player-vinyl")
                        .accessibilityValue(model.player.isPlaying ? "spinning" : "held")
                    Button {
                        model.togglePlay()
                    } label: {
                        Image(systemName: model.player.isPlaying ? "pause.fill" : "play.fill")
                            .font(.system(size: 28, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 96, height: 96)
                            .background(Brand.crimson)
                            .clipShape(Circle())
                            .shadow(color: Brand.crimson.opacity(0.4), radius: 12, y: 8)
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("player-toggle")
                    .simultaneousGesture(
                        TapGesture(count: 2).onEnded { model.restart() }
                    )
                }
                EqualizerBars(playing: model.player.isPlaying)
                    .padding(.top, 18)
                Text(copy.hiddenGuess)
                    .font(Poppins.regular(14))
                    .foregroundStyle(Brand.muted)
                    .padding(.top, 8)

                let fraction = HiddenPlayerLogic.progressFraction(model.player)
                VStack(spacing: 8) {
                    GeometryReader { geo in
                        ZStack(alignment: .leading) {
                            Capsule().fill(Color(red: 42 / 255, green: 36 / 255, blue: 56 / 255))
                            Capsule()
                                .fill(LinearGradient(colors: [Brand.crimson, Brand.amber], startPoint: .leading, endPoint: .trailing))
                                .frame(width: max(8, geo.size.width * fraction))
                            Circle()
                                .fill(Brand.amber)
                                .frame(width: 14, height: 14)
                                .offset(x: max(0, geo.size.width * fraction - 7))
                        }
                    }
                    .frame(height: 14)
                    HStack {
                        Text(HiddenPlayerLogic.formatTime(model.player.progressMs))
                            .accessibilityIdentifier("player-progress")
                        Spacer()
                        Text(model.player.durationMs > 0 ? HiddenPlayerLogic.formatTime(model.player.durationMs) : "--:--")
                            .accessibilityIdentifier("player-duration")
                    }
                    .font(Poppins.regular(12))
                    .foregroundStyle(Brand.muted)
                }
                .padding(.top, 12)

                if let error = model.error {
                    Text(error.message(copy))
                        .font(Poppins.regular(13))
                        .foregroundStyle(Color(red: 1, green: 213 / 255, blue: 220 / 255))
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Brand.crimson.opacity(0.12))
                        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Brand.crimson.opacity(0.35), lineWidth: 1))
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                        .padding(.top, 12)
                }

                Spacer()
                Button {
                    model.leavePlayer(to: .scanner)
                } label: {
                    HStack {
                        Image(systemName: "qrcode.viewfinder")
                        Spacer()
                        Text(copy.scanNext.uppercased())
                            .font(Poppins.semibold(14))
                            .tracking(0.8)
                        Spacer()
                    }
                    .foregroundStyle(Brand.text)
                    .padding(.horizontal, 22)
                    .frame(height: 58)
                    .background(Brand.surface)
                    .overlay(Capsule().stroke(Brand.border, lineWidth: 1))
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("player-scan-next")
                .padding(.bottom, 8)
            }
            .padding(.horizontal, 20)
            .padding(.top, 12)
        }
        .onAppear {
            DispatchQueue.main.async {
                if !model.demoMode {
                    model.resyncHiddenPlayer()
                }
            }
        }
    }
}

struct DiagnosticsSheet: View {
    @EnvironmentObject private var model: AppModel
    @ObservedObject private var diagnostics = PlaybackDiagnostics.shared

    var body: some View {
        NavigationStack {
            ScrollView {
                Text(diagnostics.text.isEmpty ? "No App Remote events yet." : diagnostics.text)
                    .font(.system(size: 12, design: .monospaced))
                    .foregroundStyle(Brand.text)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .textSelection(.enabled)
                    .padding(16)
            }
            .background(Brand.canvas)
            .navigationTitle("Diagnostics")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { model.diagnosticsOpen = false }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Copy") {
                        UIPasteboard.general.string = diagnostics.text
                    }
                }
            }
        }
    }
}

struct PrivacySheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.copy) private var copy

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text(copy.privacyTitle)
                .font(Poppins.bold(20))
                .foregroundStyle(Brand.text)
            Text(copy.privacyBody)
                .font(Poppins.regular(14))
                .foregroundStyle(Brand.muted)
            PrimaryButton(title: copy.close) {
                model.privacyOpen = false
            }
        }
        .padding(22)
        .background(Brand.card)
        .presentationDetents([.medium])
    }
}
