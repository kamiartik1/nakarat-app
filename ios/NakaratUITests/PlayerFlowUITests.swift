import XCTest

final class PlayerFlowUITests: XCTestCase {
    override func setUp() {
        super.setUp()
        continueAfterFailure = false
    }

    func testAppLaunchesToAVisibleRootScreen() {
        let app = XCUIApplication()
        app.launchArguments = ["-ui-testing"]
        app.launch()

        let play = app.buttons["home-play"]
        XCTAssertTrue(play.waitForExistence(timeout: 8), "Home did not appear after launch")
        XCTAssertTrue(app.staticTexts["home-version"].waitForExistence(timeout: 2))
        XCTAssertTrue(play.isHittable)
    }

    func testPauseProgressAndRescanResetOnTheRealPlayerScreen() {
        let app = XCUIApplication()
        app.launchArguments = ["-ui-testing"]
        app.launch()

        let play = app.buttons["home-play"]
        XCTAssertTrue(play.waitForExistence(timeout: 8))
        XCTAssertTrue(app.staticTexts["home-version"].waitForExistence(timeout: 2))
        play.tap()

        let scanA = app.buttons["uitest-scan-a"]
        XCTAssertTrue(scanA.waitForExistence(timeout: 4))
        scanA.tap()

        let toggle = app.buttons["player-toggle"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 6))
        let status = app.descendants(matching: .any)["player-status"]
        XCTAssertTrue(status.waitForExistence(timeout: 4))

        let progress = app.staticTexts["player-progress"]
        XCTAssertTrue(progress.waitForExistence(timeout: 4))
        let duration = app.staticTexts["player-duration"]
        XCTAssertTrue(duration.waitForExistence(timeout: 4))
        XCTAssertEqual(duration.label, "3:28")

        let firstProgress = progress.label
        let moved = expectation(description: "progress moves")
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.4) {
            if progress.label != firstProgress && progress.label != "0:00" {
                moved.fulfill()
            }
        }
        wait(for: [moved], timeout: 3)
        XCTAssertNotEqual(progress.label, firstProgress)

        toggle.tap()
        let paused = NSPredicate(format: "label CONTAINS %@", "DURAKLATILDI")
        let pausedExpectation = XCTNSPredicateExpectation(predicate: paused, object: status)
        wait(for: [pausedExpectation], timeout: 4)

        let pausedProgress = progress.label
        let stayed = expectation(description: "progress stays paused")
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) {
            if progress.label == pausedProgress {
                stayed.fulfill()
            }
        }
        wait(for: [stayed], timeout: 2)
        let pausedSeconds = Self.seconds(pausedProgress)

        let scanNext = app.buttons["player-scan-next"]
        XCTAssertTrue(scanNext.waitForExistence(timeout: 2))
        scanNext.tap()

        let scanB = app.buttons["uitest-scan-b"]
        XCTAssertTrue(scanB.waitForExistence(timeout: 4))
        scanB.tap()

        XCTAssertTrue(toggle.waitForExistence(timeout: 6))
        XCTAssertTrue(progress.waitForExistence(timeout: 4))
        // A new card restarts the clock. It must be back near the beginning, not still at the paused song.
        XCTAssertLessThan(Self.seconds(progress.label), max(2, pausedSeconds))
        XCTAssertLessThanOrEqual(Self.seconds(progress.label), 2)

        let playing = NSPredicate(format: "label CONTAINS %@", "ÇALIYOR")
        let playingExpectation = XCTNSPredicateExpectation(predicate: playing, object: status)
        wait(for: [playingExpectation], timeout: 4)
        XCTAssertEqual(duration.label, "3:28")
    }

    func testDetailedRulesLinksOpenTheURLAndKeepTheScreen() {
        let app = XCUIApplication()
        app.launchArguments = ["-ui-testing"]
        app.launch()

        let rulesURL = "https://nakarat-6317.apps.grok.bot/nasil-oynanir"
        let play = app.buttons["home-play"]
        XCTAssertTrue(play.waitForExistence(timeout: 8))
        XCTAssertFalse(app.buttons["home-rules-link"].exists)
        XCTAssertTrue(app.buttons["Kurallar ve Daha Fazlası"].exists)

        app.buttons["Kurallar ve Daha Fazlası"].tap()
        let fullRules = app.buttons["rules-full"]
        XCTAssertTrue(fullRules.waitForExistence(timeout: 3))
        fullRules.tap()
        XCTAssertEqual(app.staticTexts["opened-rules-url"].label, rulesURL)
        XCTAssertTrue(fullRules.exists)
        app.buttons["chevron.left"].firstMatch.tap()

        app.buttons["gearshape"].tap()
        let settingsRules = app.buttons["settings-full-rules"]
        XCTAssertTrue(settingsRules.waitForExistence(timeout: 3))
        settingsRules.tap()
        XCTAssertEqual(app.staticTexts["opened-rules-url"].label, rulesURL)
        XCTAssertTrue(settingsRules.exists)
        app.buttons["chevron.left"].firstMatch.tap()

        play.tap()
        let scanA = app.buttons["uitest-scan-a"]
        XCTAssertTrue(scanA.waitForExistence(timeout: 4))
        scanA.tap()
        let playerRules = app.buttons["player-rules"]
        XCTAssertTrue(playerRules.waitForExistence(timeout: 6))
        let status = app.descendants(matching: .any)["player-status"]
        XCTAssertTrue(status.waitForExistence(timeout: 4))
        playerRules.tap()
        XCTAssertEqual(app.staticTexts["opened-rules-url"].label, rulesURL)
        XCTAssertTrue(playerRules.exists)
        XCTAssertTrue(status.label.contains("ÇALIYOR"))
    }

    func testPlayNowReturnsToTheLoadedPlayerAndScannerWhenTheSongEnds() {
        let app = XCUIApplication()
        app.launchArguments = ["-ui-testing"]
        app.launch()

        let play = app.buttons["home-play"]
        XCTAssertTrue(play.waitForExistence(timeout: 8))
        play.tap()
        let scanA = app.buttons["uitest-scan-a"]
        XCTAssertTrue(scanA.waitForExistence(timeout: 4))
        scanA.tap()

        let toggle = app.buttons["player-toggle"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 6))
        let status = app.descendants(matching: .any)["player-status"]
        let progress = app.staticTexts["player-progress"]
        XCTAssertTrue(progress.waitForExistence(timeout: 4))
        let playing = NSPredicate(format: "label CONTAINS %@", "ÇALIYOR")
        wait(for: [XCTNSPredicateExpectation(predicate: playing, object: status)], timeout: 4)

        let beforeClose = Self.seconds(progress.label)
        app.buttons["player-close"].tap()
        XCTAssertTrue(play.waitForExistence(timeout: 4))
        play.tap()
        XCTAssertTrue(toggle.waitForExistence(timeout: 6))
        XCTAssertTrue(status.label.contains("ÇALIYOR"))
        XCTAssertGreaterThanOrEqual(Self.seconds(progress.label), beforeClose)
        XCTAssertTrue(toggle.exists)

        toggle.tap()
        let paused = NSPredicate(format: "label CONTAINS %@", "DURAKLATILDI")
        wait(for: [XCTNSPredicateExpectation(predicate: paused, object: status)], timeout: 4)
        let pausedAt = progress.label
        app.buttons["player-close"].tap()
        XCTAssertTrue(play.waitForExistence(timeout: 4))
        play.tap()
        XCTAssertTrue(toggle.waitForExistence(timeout: 6))
        XCTAssertTrue(status.label.contains("DURAKLATILDI"))
        XCTAssertEqual(progress.label, pausedAt)
        toggle.tap()
        wait(for: [XCTNSPredicateExpectation(predicate: playing, object: status)], timeout: 4)

        app.buttons["player-scan-next"].tap()
        let scanB = app.buttons["uitest-scan-b"]
        XCTAssertTrue(scanB.waitForExistence(timeout: 4))
        scanB.tap()
        XCTAssertTrue(toggle.waitForExistence(timeout: 6))
        wait(for: [XCTNSPredicateExpectation(predicate: playing, object: status)], timeout: 4)
        XCTAssertLessThanOrEqual(Self.seconds(progress.label), 2)

        app.buttons["uitest-finish-track"].tap()
        app.buttons["player-close"].tap()
        XCTAssertTrue(play.waitForExistence(timeout: 4))
        play.tap()
        XCTAssertTrue(scanA.waitForExistence(timeout: 6))
        XCTAssertFalse(toggle.exists)
    }

    func testPlayNowAfterBackgroundStillOpensTheLoadedPlayer() {
        let app = XCUIApplication()
        app.launchArguments = ["-ui-testing"]
        app.launch()

        let play = app.buttons["home-play"]
        XCTAssertTrue(play.waitForExistence(timeout: 8))
        play.tap()
        let scanA = app.buttons["uitest-scan-a"]
        XCTAssertTrue(scanA.waitForExistence(timeout: 4))
        scanA.tap()
        let toggle = app.buttons["player-toggle"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 6))
        app.buttons["player-close"].tap()
        XCTAssertTrue(play.waitForExistence(timeout: 4))

        XCUIDevice.shared.press(.home)
        app.activate()
        XCTAssertTrue(play.waitForExistence(timeout: 6))
        play.tap()
        XCTAssertTrue(toggle.waitForExistence(timeout: 8))
        let status = app.descendants(matching: .any)["player-status"]
        XCTAssertTrue(status.label.contains("ÇALIYOR"))
    }

    func testSameCardRescanRestartsProgressAndDifferentCardSwitches() {
        let app = XCUIApplication()
        app.launchArguments = ["-ui-testing"]
        app.launch()

        let play = app.buttons["home-play"]
        XCTAssertTrue(play.waitForExistence(timeout: 8))
        play.tap()
        let scanA = app.buttons["uitest-scan-a"]
        XCTAssertTrue(scanA.waitForExistence(timeout: 4))
        scanA.tap()

        let progress = app.staticTexts["player-progress"]
        let duration = app.staticTexts["player-duration"]
        XCTAssertTrue(progress.waitForExistence(timeout: 6))
        XCTAssertTrue(duration.waitForExistence(timeout: 4))
        let durationReady = NSPredicate(format: "label == %@", "3:28")
        wait(for: [XCTNSPredicateExpectation(predicate: durationReady, object: duration)], timeout: 3)

        let moved = expectation(description: "progress leaves the start")
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.6) {
            if Self.seconds(progress.label) >= 1 { moved.fulfill() }
        }
        wait(for: [moved], timeout: 3)

        app.buttons["player-scan-next"].tap()
        XCTAssertTrue(scanA.waitForExistence(timeout: 4))
        scanA.tap()
        XCTAssertTrue(progress.waitForExistence(timeout: 6))
        XCTAssertLessThanOrEqual(Self.seconds(progress.label), 2)
        XCTAssertEqual(duration.label, "3:28")

        app.buttons["player-scan-next"].tap()
        let scanB = app.buttons["uitest-scan-b"]
        XCTAssertTrue(scanB.waitForExistence(timeout: 4))
        scanB.tap()
        XCTAssertTrue(progress.waitForExistence(timeout: 6))
        XCTAssertLessThanOrEqual(Self.seconds(progress.label), 2)
        let status = app.descendants(matching: .any)["player-status"]
        XCTAssertTrue(status.label.contains("ÇALIYOR"))
    }

    func testVideoSequenceReplayFromTheScreenRecording() {
        let app = XCUIApplication()
        app.launchArguments = ["-ui-testing"]
        app.launch()

        let play = app.buttons["home-play"]
        XCTAssertTrue(play.waitForExistence(timeout: 8))
        play.tap()

        let scanA = app.buttons["uitest-scan-a"]
        XCTAssertTrue(scanA.waitForExistence(timeout: 4))
        scanA.tap()
        let success = app.descendants(matching: .any)["scan-success"]
        let sawSuccessCheck = success.waitForExistence(timeout: 1)

        let progress = app.staticTexts["player-progress"]
        let duration = app.staticTexts["player-duration"]
        let status = app.descendants(matching: .any)["player-status"]
        XCTAssertTrue(status.waitForExistence(timeout: 6))
        XCTAssertTrue(sawSuccessCheck || (status.value as? String) == "scan-success", "scan success check")
        let vinyl = app.descendants(matching: .any)["player-vinyl"]
        XCTAssertTrue(progress.waitForExistence(timeout: 6))
        XCTAssertTrue(duration.waitForExistence(timeout: 4))
        let durationReady = NSPredicate(format: "label == %@", "3:28")
        wait(for: [XCTNSPredicateExpectation(predicate: durationReady, object: duration)], timeout: 2)
        XCTAssertEqual(duration.label, "3:28")
        XCTAssertTrue(status.label.contains("ÇALIYOR"))
        XCTAssertTrue(vinyl.waitForExistence(timeout: 2))
        XCTAssertEqual(vinyl.value as? String, "spinning")

        app.buttons["uitest-seek-17"].tap()
        let nearSeventeen = NSPredicate(format: "label == %@ OR label == %@", "0:17", "0:18")
        wait(for: [XCTNSPredicateExpectation(predicate: nearSeventeen, object: progress)], timeout: 3)

        app.buttons["player-toggle"].tap()
        let paused = NSPredicate(format: "label CONTAINS %@", "DURAKLATILDI")
        wait(for: [XCTNSPredicateExpectation(predicate: paused, object: status)], timeout: 4)
        let pausedAt = Self.seconds(progress.label)
        XCTAssertGreaterThanOrEqual(pausedAt, 17)
        XCTAssertLessThanOrEqual(pausedAt, 18)
        XCTAssertEqual(vinyl.value as? String, "held")

        app.buttons["player-toggle"].tap()
        let playing = NSPredicate(format: "label CONTAINS %@", "ÇALIYOR")
        wait(for: [XCTNSPredicateExpectation(predicate: playing, object: status)], timeout: 4)
        XCTAssertLessThanOrEqual(Self.seconds(progress.label), pausedAt + 1)
        XCTAssertGreaterThanOrEqual(Self.seconds(progress.label), pausedAt)
        XCTAssertEqual(vinyl.value as? String, "spinning")

        app.buttons["player-scan-next"].tap()
        XCTAssertTrue(scanA.waitForExistence(timeout: 4))
        scanA.tap()
        XCTAssertTrue(success.waitForExistence(timeout: 1) || (status.value as? String) == "scan-success")
        XCTAssertTrue(progress.waitForExistence(timeout: 6))
        XCTAssertLessThanOrEqual(Self.seconds(progress.label), 2)
        XCTAssertEqual(duration.label, "3:28")

        app.buttons["player-scan-next"].tap()
        let scanB = app.buttons["uitest-scan-b"]
        XCTAssertTrue(scanB.waitForExistence(timeout: 4))
        scanB.tap()
        XCTAssertTrue(success.waitForExistence(timeout: 1) || (status.value as? String) == "scan-success")
        XCTAssertTrue(progress.waitForExistence(timeout: 6))
        XCTAssertLessThanOrEqual(Self.seconds(progress.label), 2)
        wait(for: [XCTNSPredicateExpectation(predicate: durationReady, object: duration)], timeout: 2)
        XCTAssertEqual(duration.label, "3:28")

        app.buttons["player-toggle"].tap()
        wait(for: [XCTNSPredicateExpectation(predicate: paused, object: status)], timeout: 4)
        let pausedB = progress.label
        app.buttons["player-toggle"].tap()
        wait(for: [XCTNSPredicateExpectation(predicate: playing, object: status)], timeout: 4)
        XCTAssertLessThanOrEqual(Self.seconds(progress.label), Self.seconds(pausedB) + 1)
        XCTAssertGreaterThanOrEqual(Self.seconds(progress.label), Self.seconds(pausedB))

        app.buttons["player-scan-next"].tap()
        let scanC = app.buttons["uitest-scan-c"]
        XCTAssertTrue(scanC.waitForExistence(timeout: 4))
        scanC.tap()
        XCTAssertTrue(success.waitForExistence(timeout: 1) || (status.value as? String) == "scan-success")
        XCTAssertTrue(progress.waitForExistence(timeout: 6))
        XCTAssertLessThanOrEqual(Self.seconds(progress.label), 2)
        XCTAssertTrue(status.label.contains("ÇALIYOR"))
        XCTAssertEqual(vinyl.value as? String, "spinning")
    }

    private static func seconds(_ label: String) -> Int {
        let parts = label.split(separator: ":").compactMap { Int($0) }
        guard parts.count == 2 else { return -1 }
        return parts[0] * 60 + parts[1]
    }
}
