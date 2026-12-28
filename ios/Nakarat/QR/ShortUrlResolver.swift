import Foundation

enum ShortUrlResolverError: Error {
    case invalid
    case unresolved
    case network
}

protocol ShortUrlResolving {
    func resolveToTrackId(_ rawURL: String) async throws -> String
}

final class ShortUrlResolver: ShortUrlResolving {
    private let session: URLSession
    private let maxHops = 8
    private let extraAllowedHosts: Set<String>

    init(session: URLSession = ShortUrlResolver.makeSession(), extraAllowedHosts: Set<String> = []) {
        self.session = session
        self.extraAllowedHosts = extraAllowedHosts
    }

    static func makeSession() -> URLSession {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 8
        config.timeoutIntervalForResource = 12
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        return URLSession(configuration: config, delegate: RedirectBlocker.shared, delegateQueue: nil)
    }

    func resolveToTrackId(_ rawURL: String) async throws -> String {
        var current = rawURL.trimmingCharacters(in: .whitespacesAndNewlines)
        if let id = QrTrackParser.parseTrackId(current) {
            return id
        }
        guard QrTrackParser.isShortLink(current) || QrTrackParser.isAllowedRedirect(current, extraHosts: extraAllowedHosts) else {
            throw ShortUrlResolverError.invalid
        }

        for _ in 0..<maxHops {
            guard let url = URL(string: current) else { throw ShortUrlResolverError.invalid }
            var request = URLRequest(url: url)
            request.httpMethod = "GET"
            request.setValue("NakaratIOS/0.1", forHTTPHeaderField: "User-Agent")
            request.setValue("text/html,application/json;q=0.9,*/*;q=0.8", forHTTPHeaderField: "Accept")

            let (_, response): (Data, URLResponse)
            do {
                (_, response) = try await session.data(for: request)
            } catch {
                throw ShortUrlResolverError.network
            }

            guard let http = response as? HTTPURLResponse else {
                throw ShortUrlResolverError.unresolved
            }

            if (300...399).contains(http.statusCode) {
                guard let location = http.value(forHTTPHeaderField: "Location"), !location.isEmpty else {
                    throw ShortUrlResolverError.unresolved
                }
                let resolved = QrTrackParser.resolveAgainst(baseURL: current, location: location)
                guard QrTrackParser.isAllowedRedirect(resolved, extraHosts: extraAllowedHosts) else {
                    throw ShortUrlResolverError.unresolved
                }
                if let id = QrTrackParser.parseTrackId(resolved) {
                    return id
                }
                current = resolved
                continue
            }

            if let finalURL = http.url?.absoluteString,
               QrTrackParser.isAllowedRedirect(finalURL, extraHosts: extraAllowedHosts),
               let id = QrTrackParser.parseTrackId(finalURL) {
                return id
            }
            throw ShortUrlResolverError.unresolved
        }

        if let id = QrTrackParser.parseTrackId(current) {
            return id
        }
        throw ShortUrlResolverError.unresolved
    }
}

private final class RedirectBlocker: NSObject, URLSessionTaskDelegate {
    static let shared = RedirectBlocker()

    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}
