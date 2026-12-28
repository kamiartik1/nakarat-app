import XCTest
@testable import Nakarat

final class QrTrackParserTests: XCTestCase {
    private let trackId = "4cOdK2wGLETKBW3PvgPWqT"

    func testParsesOpenSpotifyTrackURL() {
        XCTAssertEqual(
            QrTrackParser.parseTrackId("https://open.spotify.com/track/\(trackId)"),
            trackId
        )
    }

    func testParsesQueryAndIntlURLs() {
        XCTAssertEqual(
            QrTrackParser.parseTrackId("https://open.spotify.com/track/\(trackId)?si=abc123"),
            trackId
        )
        XCTAssertEqual(
            QrTrackParser.parseTrackId("https://open.spotify.com/intl-tr/track/\(trackId)?si=xyz"),
            trackId
        )
    }

    func testParsesSpotifyURI() {
        XCTAssertEqual(QrTrackParser.parseTrackId("spotify:track:\(trackId)"), trackId)
    }

    func testRejectsUnrelatedPayloads() {
        XCTAssertNil(QrTrackParser.parseTrackId("https://example.com/track/\(trackId)"))
        XCTAssertNil(QrTrackParser.parseTrackId("https://open.spotify.com/album/\(trackId)"))
        XCTAssertNil(QrTrackParser.parseTrackId("not a qr"))
        XCTAssertNil(QrTrackParser.parseTrackId(""))
        XCTAssertNil(QrTrackParser.parseTrackId(nil))
        XCTAssertEqual(QrTrackParser.parsePayload("https://example.com/x"), .unknown(raw: "https://example.com/x"))
    }

    func testRejectsEmbeddedAndShortIDs() {
        XCTAssertNil(QrTrackParser.parseTrackId("see spotify:track:\(trackId) please"))
        XCTAssertNil(QrTrackParser.parseTrackId("https://evil.example/redirect?u=https://open.spotify.com/track/\(trackId)"))
        XCTAssertNil(QrTrackParser.parseTrackId("track01xxxxxxxxxxxx"))
        XCTAssertNil(QrTrackParser.parseTrackId("spotify:track:track01xxxxxxxxxxxx"))
        XCTAssertNil(QrTrackParser.parseTrackId("https://open.spotify.com/track/track01xxxxxxxxxxxx"))
        XCTAssertFalse(QrTrackParser.isAllowedRedirect("https://evil.example/track/\(trackId)"))
        XCTAssertTrue(QrTrackParser.isAllowedRedirect("https://open.spotify.com/track/\(trackId)"))
        XCTAssertTrue(QrTrackParser.isAllowedRedirect("https://nakarat.s.gy/Ab12"))
    }

    func testClassifiesShortLinks() {
        XCTAssertEqual(
            QrTrackParser.parsePayload("https://nakarat.s.gy/Ab12_x"),
            .shortLink(url: "https://nakarat.s.gy/Ab12_x")
        )
        XCTAssertTrue(QrTrackParser.isShortLink("https://spotify.link/abc123"))
        XCTAssertFalse(QrTrackParser.isShortLink("https://open.spotify.com/track/\(trackId)"))
    }

    func testExtractsTrackIdFromRedirect() {
        XCTAssertEqual(
            QrTrackParser.extractTrackId(
                fromRedirect: "https://open.spotify.com/intl-tr/track/\(trackId)?si=fromshort",
                baseURL: "https://nakarat.s.gy/Ab12"
            ),
            trackId
        )
        XCTAssertEqual(
            QrTrackParser.extractTrackId(fromRedirect: "/track/\(trackId)", baseURL: "https://open.spotify.com"),
            trackId
        )
    }
}
