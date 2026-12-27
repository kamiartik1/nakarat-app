import XCTest
@testable import Nakarat

@MainActor
final class AppModelScanTests: XCTestCase {
    override func setUp() {
        super.setUp()
        AppPreferences.demoMode = true
        AppPreferences.onboarded = true
        AppPreferences.afterAuth = false
    }

    func testDemoScanOpensHiddenPlayerAndIgnoresImmediateRescan() async {
        let model = AppModel()
        model.demoMode = true
        model.screen = .scanner
        model.debouncer.reset()

        model.handleScan("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT")
        model.handleScan("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT")

        let deadline = Date().addingTimeInterval(2)
        while model.screen != .player && Date() < deadline {
            try? await Task.sleep(nanoseconds: 50_000_000)
        }

        XCTAssertEqual(model.screen, .player)
        XCTAssertTrue(model.player.isPlaying)
        XCTAssertEqual(model.player.durationMs, HiddenPlayerLogic.demoDurationMs)
        XCTAssertNil(model.error)
        XCTAssertTrue(
            HiddenPlayerLogic.visibleMetadata(
                title: "Hidden",
                artist: "Hidden",
                album: "Hidden",
                year: "1999"
            ).isEmpty
        )

        model.leavePlayer(to: .scanner)
        XCTAssertEqual(model.screen, .scanner)
        model.handleScan("spotify:track:4cOdK2wGLETKBW3PvgPWqT")
        let secondDeadline = Date().addingTimeInterval(2)
        while model.screen != .player && Date() < secondDeadline {
            try? await Task.sleep(nanoseconds: 50_000_000)
        }
        XCTAssertEqual(model.screen, .player)
    }

    func testUnknownScanStaysOnScannerAndCanRetry() async {
        let model = AppModel()
        model.demoMode = true
        model.screen = .scanner
        model.debouncer.reset()

        model.handleScan("https://example.com/not-a-card")
        let deadline = Date().addingTimeInterval(2)
        while model.error == nil && Date() < deadline {
            try? await Task.sleep(nanoseconds: 50_000_000)
        }

        XCTAssertEqual(model.screen, .scanner)
        XCTAssertEqual(model.error, .scan)

        model.handleScan("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT")
        let playDeadline = Date().addingTimeInterval(2)
        while model.screen != .player && Date() < playDeadline {
            try? await Task.sleep(nanoseconds: 50_000_000)
        }
        XCTAssertEqual(model.screen, .player)
    }
}
