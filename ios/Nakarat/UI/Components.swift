import SwiftUI

struct NakaratBackground<Content: View>: View {
    var showOrbs: Bool = true
    @ViewBuilder var content: Content

    var body: some View {
        ZStack {
            Brand.canvas.ignoresSafeArea()
            if showOrbs {
                Circle()
                    .fill(
                        RadialGradient(
                            colors: [Color(red: 122 / 255, green: 62 / 255, blue: 42 / 255).opacity(0.55), .clear],
                            center: .center,
                            startRadius: 10,
                            endRadius: 180
                        )
                    )
                    .frame(width: 340, height: 340)
                    .offset(x: -150, y: -220)
                Circle()
                    .fill(
                        RadialGradient(
                            colors: [Brand.amber.opacity(0.16), .clear],
                            center: .center,
                            startRadius: 8,
                            endRadius: 160
                        )
                    )
                    .frame(width: 300, height: 300)
                    .offset(x: -140, y: 280)
                Circle()
                    .fill(
                        RadialGradient(
                            colors: [Brand.crimson.opacity(0.16), .clear],
                            center: .center,
                            startRadius: 8,
                            endRadius: 150
                        )
                    )
                    .frame(width: 280, height: 280)
                    .offset(x: 150, y: -40)
            }
            content
        }
        .preferredColorScheme(.dark)
    }
}

struct BrandLockup: View {
    var compact: Bool = false

    var body: some View {
        Image("LogoLockupStackedDark")
            .resizable()
            .scaledToFit()
            .frame(width: compact ? 156 : 196)
            .accessibilityLabel("NAKARAT")
    }
}

struct BrandIcon: View {
    var size: CGFloat = 240

    var body: some View {
        Image("LogoIconDark")
            .resizable()
            .scaledToFit()
            .frame(width: size, height: size)
            .accessibilityLabel("NAKARAT")
    }
}

struct TaglinePill: View {
    let text: String

    var body: some View {
        Text(text)
            .font(Poppins.bold(11))
            .tracking(1.8)
            .foregroundStyle(Brand.amber)
            .padding(.horizontal, 16)
            .padding(.vertical, 7)
            .background(Brand.card.opacity(0.72))
            .overlay(
                Capsule().stroke(Brand.amber.opacity(0.55), lineWidth: 1)
            )
            .clipShape(Capsule())
    }
}

struct PrimaryButton: View {
    let title: String
    var trailing: String? = nil
    var fill: Color = Brand.crimson
    var foreground: Color = .white
    var accessibilityID: String? = nil
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            ZStack {
                Text(title.uppercased())
                    .font(Poppins.bold(15))
                    .tracking(1.2)
                if let trailing {
                    HStack {
                        Spacer()
                        Text(trailing)
                            .font(Poppins.medium(20))
                            .padding(.trailing, 22)
                    }
                }
            }
            .foregroundStyle(foreground)
            .frame(maxWidth: .infinity)
            .frame(height: 58)
            .background(fill)
            .clipShape(Capsule())
            .shadow(color: fill.opacity(0.28), radius: 16, y: 8)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(accessibilityID ?? title)
    }
}

struct SecondaryButton: View {
    let title: String
    var trailing: String? = nil
    var accessibilityID: String? = nil
    var uppercase: Bool = true
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            ZStack {
                Text(uppercase ? title.uppercased() : title)
                    .font(Poppins.bold(14))
                    .tracking(1.0)
                if let trailing {
                    HStack {
                        Spacer()
                        Text(trailing)
                            .font(Poppins.medium(20))
                            .padding(.trailing, 22)
                    }
                }
            }
            .foregroundStyle(Brand.text)
            .frame(maxWidth: .infinity)
            .frame(height: 58)
            .background(Brand.surface)
            .overlay(Capsule().stroke(Brand.border, lineWidth: 1))
            .clipShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(accessibilityID ?? title)
    }
}

struct CircleIconButton: View {
    let systemName: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(Brand.text)
                .frame(width: 46, height: 46)
                .background(Brand.surface.opacity(0.92))
                .overlay(Circle().stroke(Brand.border, lineWidth: 1))
                .clipShape(Circle())
        }
        .buttonStyle(.plain)
    }
}

struct StatusPill: View {
    let text: String
    var active: Bool = true

    var body: some View {
        HStack(spacing: 8) {
            Circle()
                .fill(active ? Brand.teal : Brand.muted)
                .frame(width: 8, height: 8)
            Text(text)
                .font(Poppins.semibold(12))
                .foregroundStyle(Brand.text)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .background(Brand.card.opacity(0.92))
        .overlay(Capsule().stroke(Brand.border, lineWidth: 1))
        .clipShape(Capsule())
        .accessibilityElement(children: .combine)
    }
}

struct VinylView: View {
    var spinning: Bool = false
    var size: CGFloat = 286

    @State private var heldAngle: Double = 0
    @State private var spinStartedAt: Date?

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: !spinning)) { timeline in
            let angle = VinylSpin.angle(
                base: heldAngle,
                spinning: spinStartedAt != nil,
                elapsedSeconds: spinStartedAt.map { timeline.date.timeIntervalSince($0) } ?? 0
            )
            ZStack {
                Circle()
                    .fill(
                        RadialGradient(
                            colors: [
                                Color(red: 122 / 255, green: 62 / 255, blue: 42 / 255).opacity(0.55),
                                Brand.crimson.opacity(0.08),
                                .clear,
                            ],
                            center: .center,
                            startRadius: 20,
                            endRadius: size * 0.7
                        )
                    )
                    .frame(width: size * 1.2, height: size * 1.2)
                    .offset(y: 10)

                ZStack {
                    Circle()
                        .fill(
                            RadialGradient(
                                colors: [
                                    Color(red: 28 / 255, green: 24 / 255, blue: 38 / 255),
                                    Color(red: 18 / 255, green: 16 / 255, blue: 26 / 255),
                                    Color(red: 11 / 255, green: 9 / 255, blue: 17 / 255),
                                ],
                                center: .center,
                                startRadius: 10,
                                endRadius: size / 2
                            )
                        )
                    ForEach(0..<28, id: \.self) { index in
                        Circle()
                            .stroke(
                                index % 5 == 0 ? Color.white.opacity(0.08) : Color.white.opacity(0.035),
                                lineWidth: 1
                            )
                            .padding(CGFloat(10 + index * 5))
                    }
                    Circle()
                        .stroke(Brand.amber.opacity(0.42), lineWidth: 2.2)
                        .padding(4)
                    Circle()
                        .stroke(Brand.amber.opacity(0.5), lineWidth: 1.6)
                        .frame(width: size * 0.40, height: size * 0.40)
                    Circle()
                        .fill(Brand.crimson)
                        .frame(width: size * 0.325, height: size * 0.325)
                    Capsule()
                        .fill(Brand.amber.opacity(0.9))
                        .frame(width: 7, height: 18)
                        .offset(y: -(size * 0.42))
                }
                .frame(width: size, height: size)
                .rotationEffect(.degrees(angle))
                .shadow(color: .black.opacity(0.45), radius: 22, y: 16)
            }
            .frame(width: size, height: size)
        }
        .onAppear { syncSpin(spinning) }
        .onChangeCompat(of: spinning) { playing in
            if !playing {
                heldAngle = VinylSpin.angle(
                    base: heldAngle,
                    spinning: spinStartedAt != nil,
                    elapsedSeconds: spinStartedAt.map { Date().timeIntervalSince($0) } ?? 0
                )
            }
            syncSpin(playing)
        }
    }

    private func syncSpin(_ playing: Bool) {
        spinStartedAt = playing ? Date() : nil
    }
}

struct WaveformStrip: View {
    var colorfulLead: Bool
    var highlightWindow: Bool
    private let fullBars = [10, 16, 24, 30, 22, 34, 28, 18, 32, 26, 14, 22, 30, 20, 12, 26, 34, 18, 10, 24, 16, 28, 20, 12, 22, 14, 18, 10, 16, 8, 14, 10]
    private let previewBars = [8, 14, 20, 16, 26, 22, 12, 28, 24, 18, 32, 26, 16, 30, 22, 14, 26, 18, 12, 22, 16, 10, 18, 12, 8, 14, 10, 16, 12, 8, 12, 8]

    var body: some View {
        let bars = colorfulLead ? fullBars : previewBars
        ZStack {
            HStack(alignment: .bottom, spacing: 2) {
                ForEach(Array(bars.enumerated()), id: \.offset) { index, height in
                    Capsule()
                        .fill(barColor(index: index))
                        .frame(maxWidth: 4)
                        .frame(height: CGFloat(height))
                }
            }
            .frame(height: 42)
            if highlightWindow {
                RoundedRectangle(cornerRadius: 4)
                    .stroke(Brand.amber, lineWidth: 2)
                    .frame(width: 92, height: 38)
            }
        }
        .frame(height: 42)
    }

    private func barColor(index: Int) -> Color {
        if colorfulLead {
            if index < 5 { return Brand.crimson }
            if index < 10 { return Brand.amber }
            return Color(red: 58 / 255, green: 53 / 255, blue: 72 / 255)
        }
        if index >= 11 && index <= 20 {
            return Color(red: 217 / 255, green: 211 / 255, blue: 199 / 255)
        }
        return Color(red: 58 / 255, green: 53 / 255, blue: 72 / 255)
    }
}

struct EqualizerBars: View {
    var playing: Bool
    @State private var phase = false

    var body: some View {
        HStack(alignment: .bottom, spacing: 5) {
            ForEach(0..<11, id: \.self) { index in
                Capsule()
                    .fill(LinearGradient(colors: [Brand.amber, Brand.crimson], startPoint: .top, endPoint: .bottom))
                    .frame(width: 5, height: playing ? CGFloat(12 + ((index * 7) % 24) + (phase ? 8 : 0)) : 10)
                    .opacity(playing ? 1 : 0.45)
                    .animation(
                        playing
                            ? .easeInOut(duration: 0.9).repeatForever(autoreverses: true).delay(Double(index) * 0.08)
                            : .default,
                        value: phase
                    )
            }
        }
        .frame(height: 42)
        .onAppear { phase = true }
    }
}

struct ScanIntroArt: View {
    var body: some View {
        ZStack {
            Circle()
                .fill(
                    RadialGradient(
                        colors: [Color(red: 122 / 255, green: 62 / 255, blue: 42 / 255).opacity(0.55), .clear],
                        center: .center,
                        startRadius: 10,
                        endRadius: 140
                    )
                )
                .frame(width: 280, height: 280)
            VinylView(spinning: false, size: 168)
            viewfinder
        }
        .frame(width: 250, height: 250)
    }

    private var viewfinder: some View {
        ZStack {
            corner(.topLeading, Brand.crimson)
            corner(.topTrailing, Color(red: 1, green: 122 / 255, blue: 69 / 255))
            corner(.bottomLeading, Color(red: 1, green: 122 / 255, blue: 69 / 255))
            corner(.bottomTrailing, Brand.amber)
        }
    }

    private func corner(_ alignment: Alignment, _ color: Color) -> some View {
        RoundedRectangle(cornerRadius: 12)
            .trim(from: 0, to: 0.25)
            .stroke(color, style: StrokeStyle(lineWidth: 5, lineCap: .round))
            .frame(width: 38, height: 38)
            .rotationEffect(rotation(for: alignment))
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: alignment)
            .padding(8)
    }

    private func rotation(for alignment: Alignment) -> Angle {
        switch alignment {
        case .topLeading: return .degrees(180)
        case .topTrailing: return .degrees(270)
        case .bottomLeading: return .degrees(90)
        default: return .degrees(0)
        }
    }
}

struct SpotifyHero: View {
    var body: some View {
        ZStack {
            Circle()
                .fill(
                    RadialGradient(
                        colors: [Color(red: 122 / 255, green: 62 / 255, blue: 42 / 255).opacity(0.58), .clear],
                        center: .center,
                        startRadius: 8,
                        endRadius: 140
                    )
                )
                .frame(width: 280, height: 280)
            Image(systemName: "music.note")
                .font(.system(size: 54, weight: .light))
                .foregroundStyle(Brand.crimson)
                .offset(x: -70, y: -50)
            Image(systemName: "music.note")
                .font(.system(size: 28, weight: .light))
                .foregroundStyle(Brand.amber)
                .offset(x: 70, y: -70)
            Image(systemName: "music.quarternote.3")
                .font(.system(size: 26, weight: .light))
                .foregroundStyle(Brand.amber)
                .offset(x: -78, y: 58)
            Circle()
                .stroke(Brand.teal, lineWidth: 3)
                .frame(width: 92, height: 92)
                .overlay(
                    VStack(spacing: 6) {
                        Capsule().fill(Brand.teal).frame(width: 42, height: 3)
                        Capsule().fill(Brand.teal).frame(width: 34, height: 3)
                        Capsule().fill(Brand.teal).frame(width: 26, height: 3)
                    }
                )
                .offset(x: -28, y: 48)
            RoundedRectangle(cornerRadius: 22)
                .stroke(Color(red: 1, green: 93 / 255, blue: 122 / 255), lineWidth: 2.5)
                .frame(width: 78, height: 78)
                .overlay(
                    Image(systemName: "music.note")
                        .font(.system(size: 28))
                        .foregroundStyle(Brand.crimson)
                )
                .offset(x: 72, y: 42)
        }
        .frame(width: 260, height: 230)
    }
}

struct ViewfinderOverlay: View {
    @State private var scanUp = false

    var body: some View {
        ZStack {
            corner(.topLeading, Brand.crimson)
            corner(.topTrailing, Color(red: 1, green: 122 / 255, blue: 69 / 255))
            corner(.bottomLeading, Color(red: 1, green: 122 / 255, blue: 69 / 255))
            corner(.bottomTrailing, Brand.amber)
            RoundedRectangle(cornerRadius: 18)
                .fill(Brand.surface.opacity(0.78))
                .padding(42)
                .overlay(
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        ForEach(0..<4, id: \.self) { index in
                            RoundedRectangle(cornerRadius: 8)
                                .stroke(
                                    Brand.muted.opacity(0.35),
                                    style: StrokeStyle(lineWidth: 3, dash: index == 3 ? [5, 4] : [])
                                )
                                .frame(height: 48)
                        }
                    }
                    .padding(60)
                )
            Capsule()
                .fill(LinearGradient(colors: [.clear, Brand.crimson, Brand.amber, .clear], startPoint: .leading, endPoint: .trailing))
                .frame(height: 2)
                .padding(.horizontal, 28)
                .offset(y: scanUp ? -70 : 70)
                .shadow(color: Brand.crimson.opacity(0.55), radius: 8)
        }
        .frame(width: 250, height: 250)
        .onAppear {
            withAnimation(.easeInOut(duration: 2.2).repeatForever(autoreverses: true)) {
                scanUp = true
            }
        }
    }

    private func corner(_ alignment: Alignment, _ color: Color) -> some View {
        Path { path in
            switch alignment {
            case .topLeading:
                path.move(to: CGPoint(x: 0, y: 28))
                path.addLine(to: CGPoint(x: 0, y: 12))
                path.addQuadCurve(to: CGPoint(x: 12, y: 0), control: CGPoint(x: 0, y: 0))
                path.addLine(to: CGPoint(x: 28, y: 0))
            case .topTrailing:
                path.move(to: CGPoint(x: 222, y: 0))
                path.addLine(to: CGPoint(x: 238, y: 0))
                path.addQuadCurve(to: CGPoint(x: 250, y: 12), control: CGPoint(x: 250, y: 0))
                path.addLine(to: CGPoint(x: 250, y: 28))
            case .bottomLeading:
                path.move(to: CGPoint(x: 0, y: 222))
                path.addLine(to: CGPoint(x: 0, y: 238))
                path.addQuadCurve(to: CGPoint(x: 12, y: 250), control: CGPoint(x: 0, y: 250))
                path.addLine(to: CGPoint(x: 28, y: 250))
            default:
                path.move(to: CGPoint(x: 222, y: 250))
                path.addLine(to: CGPoint(x: 238, y: 250))
                path.addQuadCurve(to: CGPoint(x: 250, y: 238), control: CGPoint(x: 250, y: 250))
                path.addLine(to: CGPoint(x: 250, y: 222))
            }
        }
        .stroke(color, style: StrokeStyle(lineWidth: 4.5, lineCap: .round))
    }
}
