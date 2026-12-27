import Foundation

enum AppPreferences {
    private static let defaults = UserDefaults.standard

    private enum Key {
        static let language = "nakarat.lang"
        static let onboarded = "nakarat.onboarded"
        static let gameMode = "nakarat.gameMode"
        static let demoMode = "nakarat.demoMode"
        static let accessToken = "nakarat.spotifyAccessToken"
        static let afterAuth = "nakarat.afterAuth"
    }

    static var language: AppLanguage {
        get { AppLanguage(rawValue: defaults.string(forKey: Key.language) ?? "tr") ?? .tr }
        set { defaults.set(newValue.rawValue, forKey: Key.language) }
    }

    static var onboarded: Bool {
        get { defaults.bool(forKey: Key.onboarded) }
        set { defaults.set(newValue, forKey: Key.onboarded) }
    }

    static var gameMode: GameMode {
        get { GameMode(rawValue: defaults.string(forKey: Key.gameMode) ?? "full") ?? .full }
        set { defaults.set(newValue.rawValue, forKey: Key.gameMode) }
    }

    static var demoMode: Bool {
        get { defaults.bool(forKey: Key.demoMode) }
        set { defaults.set(newValue, forKey: Key.demoMode) }
    }

    static var accessToken: String? {
        get {
            let value = defaults.string(forKey: Key.accessToken) ?? ""
            return value.isEmpty ? nil : value
        }
        set { defaults.set(newValue ?? "", forKey: Key.accessToken) }
    }

    static var afterAuth: Bool {
        get { defaults.bool(forKey: Key.afterAuth) }
        set { defaults.set(newValue, forKey: Key.afterAuth) }
    }

    static func clearSpotify() {
        accessToken = nil
        afterAuth = false
    }
}
