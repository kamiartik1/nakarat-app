import Foundation

enum AppLanguage: String, Codable, CaseIterable {
    case tr
    case en
}

struct Copy {
    let brand: String
    let tagline: String
    let region: String
    let language: String
    let turkey: String
    let turkish: String
    let english: String
    let systemDefault: String
    let checkRegion: String
    let continueLabel: String
    let privacyLink: String
    let privacyTitle: String
    let privacyBody: String
    let firstTimeTitle: String
    let firstTimeLead: String
    let readRules: String
    let readFullRules: String
    let homeRulesLink: String
    let fullRules: String
    let howtoTitle: String
    let howtoLead: String
    let stepScanTitle: String
    let stepScanBody: String
    let stepListenTitle: String
    let stepListenBody: String
    let stepPlaceTitle: String
    let stepPlaceBody: String
    let spotifyTitle: String
    let spotifyLead: String
    let connectSpotify: String
    let skipSpotify: String
    let modeTitle: String
    let modeFullTitle: String
    let modeFullBody: String
    let modeFullNeed: String
    let modePreviewTitle: String
    let modePreviewBody: String
    let homePlay: String
    let homeRules: String
    let settingsTitle: String
    let spotifyStatus: String
    let connected: String
    let disconnected: String
    let disconnect: String
    let reconnect: String
    let homeTipsTitle: String
    let homeTip1: String
    let homeTip2: String
    let back: String
    let close: String
    let spotifyPillOn: String
    let spotifyPillOff: String
    let scannerHint: String
    let torch: String
    let scanError: String
    let resolving: String
    let hiddenPlaying: String
    let hiddenPaused: String
    let hiddenGuess: String
    let scanNext: String
    let play: String
    let pause: String
    let noDevice: String
    let premiumNeeded: String
    let networkError: String
    let authError: String
    let cameraDenied: String
    let spotifyMissing: String
    let playbackFailed: String
    let needSpotify: String
    let notAllowlisted: String
    let installSpotify: String

    static func of(_ language: AppLanguage) -> Copy {
        language == .en ? .english : .turkish
    }

    static let turkish = Copy(
        brand: "NAKARAT",
        tagline: "MÜZİK PARTİ OYUNU",
        region: "Bölge",
        language: "Dil",
        turkey: "Türkiye",
        turkish: "Türkçe",
        english: "English",
        systemDefault: "Sistem varsayılanı",
        checkRegion: "Lütfen bölge ve dil ayarlarını kontrol et.",
        continueLabel: "Devam Et",
        privacyLink: "Gizlilik Politikasını Oku",
        privacyTitle: "Gizlilik",
        privacyBody: "Nakarat şarkı adı, sanatçı, albüm ve yılı asla göstermez. Kamera yalnızca kart QR kodunu okumak için kullanılır. Görüntü kaydedilmez.",
        firstTimeTitle: "NAKARAT'I İLK KEZ Mİ OYNUYORSUN?",
        firstTimeLead: "Önce kurallara göz at, sonra ilk kartını taramaya hazırsın!",
        readRules: "Kuralları Oku",
        readFullRules: "Detaylı kuralları oku",
        homeRulesLink: "Kurallar",
        fullRules: "Detaylı Kurallar",
        howtoTitle: "NASIL OYNANIR",
        howtoLead: "Üç adımda zaman çizelgesine yerleş.",
        stepScanTitle: "Kartı Tara",
        stepScanBody: "Nakarat kartının arkasındaki QR kodu kamerayla tara.",
        stepListenTitle: "Şarkıyı Dinle",
        stepListenBody: "Şarkı gizli çalar. Adı, sanatçıyı ve yılı kimse görmez.",
        stepPlaceTitle: "Zaman Çizelgesine Yerleştir",
        stepPlaceBody: "Tahminini söyle ve kartı doğru yıl aralığına koy.",
        spotifyTitle: "MÜZİK SERVİSİNİ SEÇ",
        spotifyLead: "Spotify aboneliğin varsa Nakarat deneyimini tam şarkılarla yaşarsın.",
        connectSpotify: "Spotify ile Bağlan",
        skipSpotify: "Aboneliğim Yok",
        modeTitle: "OYUN MODUNU SEÇ",
        modeFullTitle: "Tam Şarkılar",
        modeFullBody: "Şarkılar baştan sona çalar.",
        modeFullNeed: "Spotify aboneliğini kullanır.",
        modePreviewTitle: "Kısa Önizlemeler",
        modePreviewBody: "Her şarkıdan kısa bir bölüm dinlersin.",
        homePlay: "Şimdi Oyna",
        homeRules: "Kurallar ve Daha Fazlası",
        settingsTitle: "Ayarlar",
        spotifyStatus: "Spotify",
        connected: "Bağlı",
        disconnected: "Bağlı değil",
        disconnect: "Bağlantıyı Kes",
        reconnect: "Spotify ile Bağlan",
        homeTipsTitle: "iPhone",
        homeTip1: "Spotify uygulaması bu iPhone'da yüklü ve Premium hesapla açık olmalı.",
        homeTip2: "Kartı tarayınca şarkı bu telefonda başlar. İlk bağlantıda Spotify bir kez açılıp Nakarat'a geri döner.",
        back: "Geri",
        close: "Kapat",
        spotifyPillOn: "Spotify Bağlı",
        spotifyPillOff: "Spotify Yok",
        scannerHint: "Sıradaki Nakarat kartının arkasını tara",
        torch: "Flaş",
        scanError: "Bu kod bir Nakarat kartı değil.",
        resolving: "Kart okunuyor…",
        hiddenPlaying: "GİZLİ MOD · ŞARKI ÇALIYOR",
        hiddenPaused: "GİZLİ MOD · DURAKLATILDI",
        hiddenGuess: "Şarkı bilgisi gizli — tahmin zamanı!",
        scanNext: "Sonraki Kartı Tara",
        play: "Çal",
        pause: "Duraklat",
        noDevice: "Spotify bu iPhone'da uyanamadı. Kartı yeniden tara.",
        premiumNeeded: "Tam şarkılar için Spotify Premium gerekir.",
        networkError: "Bağlantı kurulamadı. İnternetini kontrol edip tekrar dene.",
        authError: "Spotify girişi tamamlanamadı. Lütfen yeniden bağlan.",
        cameraDenied: "Kamera izni gerekli. Ayarlardan kamerayı açıp tekrar dene.",
        spotifyMissing: "Bu iPhone'da Spotify uygulaması yok. App Store'dan yükleyip tekrar dene.",
        playbackFailed: "Şarkı başlatılamadı. Kartı yeniden tara.",
        needSpotify: "Şarkıyı çalmak için Spotify'a bağlan.",
        notAllowlisted: "Bu Spotify hesabı henüz Nakarat beta listesinde değil.",
        installSpotify: "App Store'dan Yükle"
    )

    static let english = Copy(
        brand: "NAKARAT",
        tagline: "MUSIC PARTY GAME",
        region: "Region",
        language: "Language",
        turkey: "Türkiye",
        turkish: "Türkçe",
        english: "English",
        systemDefault: "System default",
        checkRegion: "Please check your region and language settings.",
        continueLabel: "Continue",
        privacyLink: "Read the Privacy Policy",
        privacyTitle: "Privacy",
        privacyBody: "Nakarat never shows song title, artist, album, or year. The camera is used only to read the card QR code. Frames are not saved.",
        firstTimeTitle: "PLAYING NAKARAT FOR THE FIRST TIME?",
        firstTimeLead: "Read the rules first, then you'll be ready to scan your first card!",
        readRules: "Read the Rules",
        readFullRules: "Read the full rules",
        homeRulesLink: "Rules",
        fullRules: "Full Rules",
        howtoTitle: "HOW TO PLAY",
        howtoLead: "Place the card on the timeline in three steps.",
        stepScanTitle: "Scan the Card",
        stepScanBody: "Scan the QR code on the back of the Nakarat card.",
        stepListenTitle: "Listen to the Song",
        stepListenBody: "The track plays in secret. Nobody sees title, artist, or year.",
        stepPlaceTitle: "Place on the Timeline",
        stepPlaceBody: "Say your guess and put the card in the right year slot.",
        spotifyTitle: "CHOOSE A MUSIC SERVICE",
        spotifyLead: "If you have Spotify, you can enjoy Nakarat with full songs.",
        connectSpotify: "Connect with Spotify",
        skipSpotify: "I Don't Have a Subscription",
        modeTitle: "CHOOSE A GAME MODE",
        modeFullTitle: "Full Songs",
        modeFullBody: "Songs play from start to finish.",
        modeFullNeed: "Uses your Spotify subscription.",
        modePreviewTitle: "Short Previews",
        modePreviewBody: "Hear a short clip from each song.",
        homePlay: "Play Now",
        homeRules: "Rules & More",
        settingsTitle: "Settings",
        spotifyStatus: "Spotify",
        connected: "Connected",
        disconnected: "Not connected",
        disconnect: "Disconnect",
        reconnect: "Connect with Spotify",
        homeTipsTitle: "iPhone",
        homeTip1: "The Spotify app must be installed on this iPhone and signed in with Premium.",
        homeTip2: "Scan a card and the song starts on this phone. The first connection may open Spotify once, then return here.",
        back: "Back",
        close: "Close",
        spotifyPillOn: "Spotify Connected",
        spotifyPillOff: "No Spotify",
        scannerHint: "Scan the back of the next Nakarat card",
        torch: "Flash",
        scanError: "This code is not a Nakarat card.",
        resolving: "Reading card…",
        hiddenPlaying: "SECRET MODE · SONG PLAYING",
        hiddenPaused: "SECRET MODE · PAUSED",
        hiddenGuess: "Song info hidden — guess time!",
        scanNext: "Scan Next Card",
        play: "Play",
        pause: "Pause",
        noDevice: "Spotify could not wake on this iPhone. Scan the card again.",
        premiumNeeded: "Full songs need Spotify Premium.",
        networkError: "Could not connect. Check your internet and try again.",
        authError: "Spotify login could not finish. Please connect again.",
        cameraDenied: "Camera permission is needed. Enable it in Settings and try again.",
        spotifyMissing: "The Spotify app is not installed on this iPhone. Install it from the App Store and try again.",
        playbackFailed: "The song could not start. Scan the card again.",
        needSpotify: "Connect Spotify to play songs.",
        notAllowlisted: "This Spotify account is not on the Nakarat beta list yet.",
        installSpotify: "Install from the App Store"
    )
}
