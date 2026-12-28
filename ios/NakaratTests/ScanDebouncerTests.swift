import XCTest
@testable import Nakarat

final class ScanDebouncerTests: XCTestCase {
    func testLocksUntilReleasedAndIgnoresDuplicateWindow() {
        var now = 1_000
        let debouncer = ScanDebouncer(windowMs: 2_000, clock: { now })

        XCTAssertTrue(debouncer.tryAcquire("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT"))
        XCTAssertFalse(debouncer.tryAcquire("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT"))

        debouncer.release()
        XCTAssertFalse(debouncer.tryAcquire("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT"))

        now = 3_100
        XCTAssertTrue(debouncer.tryAcquire("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT"))
    }

    func testResetClearsLock() {
        let debouncer = ScanDebouncer()
        XCTAssertTrue(debouncer.tryAcquire("one"))
        debouncer.reset()
        XCTAssertTrue(debouncer.tryAcquire("one"))
        XCTAssertFalse(debouncer.tryAcquire(""))
    }
}
