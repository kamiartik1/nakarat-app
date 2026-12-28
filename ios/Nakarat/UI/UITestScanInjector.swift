import SwiftUI

/// Scan injection for XCUITest. Compiled into the app, but shown only for `-ui-testing`.
struct UITestScanInjector: View {
    @EnvironmentObject private var model: AppModel

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Button("Scan A") {
                inject("4cOdK2wGLETKBW3PvgPWqT")
            }
            .accessibilityIdentifier("uitest-scan-a")
            Button("Scan B") {
                inject("11dFghVXANMlKmJXsNCbNl")
            }
            .accessibilityIdentifier("uitest-scan-b")
            Button("Scan C") {
                inject("7ouMYWpwJ422jRcDASZB7P")
            }
            .accessibilityIdentifier("uitest-scan-c")
            Button("Seek 17") {
                UITestSpotifyTransport.shared.jumpPlayback(toMs: 17_000)
            }
            .accessibilityIdentifier("uitest-seek-17")
            Button("Finish") {
                UITestSpotifyTransport.shared.finishTrack()
            }
            .accessibilityIdentifier("uitest-finish-track")
        }
        .font(.system(size: 11))
        .padding(6)
        .background(Color.black.opacity(0.35))
    }

    private func inject(_ trackId: String) {
        if model.screen == .player {
            model.leavePlayer(to: .scanner)
        }
        if model.screen != .scanner {
            model.openScanner()
        }
        model.debouncer.reset()
        model.handleScan("https://open.spotify.com/track/\(trackId)")
    }
}
