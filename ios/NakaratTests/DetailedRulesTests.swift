import XCTest
@testable import Nakarat

@MainActor
final class DetailedRulesTests: XCTestCase {
    private let trackA = "4cOdK2wGLETKBW3PvgPWqT"

    override func setUp() {
        super.setUp()
        AppPreferences.accessToken = "saved-token"
        AppPreferences.demoMode = false
        AppPreferences.onboarded = true
        AppPreferences.afterAuth = false
    }

    override func tearDown() {
        AppPreferences.accessToken = nil
        super.tearDown()
    }

    func testRulesURLConstant() {
        XCTAssertEqual(DetailedRules.urlString, "https://nakarat-6317.apps.grok.bot/nasil-oynanir")
        XCTAssertEqual(DetailedRules.url.absoluteString, DetailedRules.urlString)
    }

    func testCopyMatchesAcrossLanguages() {
        XCTAssertEqual(Copy.turkish.readFullRules, "Detaylı kuralları oku")
        XCTAssertEqual(Copy.english.readFullRules, "Read the full rules")
        XCTAssertEqual(Copy.turkish.homeRulesLink, "Kurallar")
        XCTAssertEqual(Copy.english.homeRulesLink, "Rules")
        XCTAssertEqual(Copy.turkish.fullRules, "Detaylı Kurallar")
        XCTAssertEqual(Copy.english.fullRules, "Full Rules")
    }

    func testEachEntryPointOpensTheRulesURLAndKeepsTheScreen() {
        let model = AppModel()
        for screen in [Screen.rules, .home, .player, .settings] {
            model.screen = screen
            model.openDetailedRules()
            XCTAssertEqual(model.lastOpenedRulesURL, DetailedRules.url)
            XCTAssertEqual(model.screen, screen)
            XCTAssertTrue(model.rulesBrowseActive)
            model.rulesBrowserDismissed()
            XCTAssertEqual(model.screen, screen)
            XCTAssertFalse(model.rulesBrowseActive)
        }
    }

    func testOpeningRulesFromThePlayerDoesNotPauseOrDisconnect() async throws {
        let fake = FakeSpotifyTransport()
        fake.accessToken = "saved-token"
        let remote = SpotifyRemote(transport: fake, timing: .testing, accessToken: "saved-token")
        fake.connect()
        try await waitUntilConnected(fake)
        let model = AppModel(spotify: remote)
        model.demoMode = false
        model.screen = .scanner
        model.debouncer.reset()
        model.handleScan("https://open.spotify.com/track/\(trackA)")

        let deadline = Date().addingTimeInterval(3)
        while model.screen != .player && Date() < deadline {
            try await Task.sleep(nanoseconds: 50_000_000)
        }
        XCTAssertEqual(model.screen, .player)
        XCTAssertTrue(fake.isConnected)
        let pausesBefore = fake.pauseCount

        model.openDetailedRules()
        model.scenePhaseChanged(.inactive)
        model.scenePhaseChanged(.background)

        XCTAssertEqual(model.screen, .player)
        XCTAssertEqual(fake.pauseCount, pausesBefore)
        XCTAssertTrue(fake.isConnected)
        XCTAssertFalse(fake.isPaused)

        model.rulesBrowserDismissed()
        model.scenePhaseChanged(.active)
        XCTAssertEqual(model.screen, .player)
        XCTAssertEqual(fake.pauseCount, pausesBefore)
        XCTAssertTrue(fake.isConnected)
        XCTAssertTrue(model.player.isPlaying)
    }

    private func waitUntilConnected(_ fake: FakeSpotifyTransport) async throws {
        let deadline = Date().addingTimeInterval(2)
        while !fake.isConnected && Date() < deadline {
            try await Task.sleep(nanoseconds: 20_000_000)
        }
        XCTAssertTrue(fake.isConnected)
    }
}
