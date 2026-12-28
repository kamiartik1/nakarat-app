# Nakarat Beta (Android)

Native Android companion for **Nakarat**, a Turkish music timeline party game. This beta APK is meant for one-phone sideload playtesting. It is Spotify-only: no Apple Music, no other streaming services, and no in-app payments.

Scan a card and the song starts on this phone through the Spotify app. The hidden vinyl player never shows title, artist, album, or year.

## Install on one phone

1. Copy `nakarat-beta-v4.apk` to the phone (USB, Drive, or a local file transfer).
2. On the phone, open the APK. If Android asks, allow installs from that source.
3. Launch **Nakarat**.

The debug APK is signed with the pinned beta debug keystore at `android/keystore/nakarat-beta-debug.keystore`, so every machine produces the same SHA-1. It keeps application id `com.nakarat.beta`, so it updates over an existing Nakarat install.

## Spotify setup (already filled in)

The APK ships with this public Client ID:

```
98021b29181148ebb7035661c4ba0ccb
```

Redirect URI (must match the Spotify Developer Dashboard exactly):

```
nakarat://callback
```

Playback uses Spotify App Remote, the same path as the iPhone app. The consumer screens do not show the Client ID or the redirect URI.

On first launch:

1. Choose language (Türkçe is default) and continue.
2. Read the rules.
3. Tap **Spotify ile Bağlan** and approve access on Spotify's own page.
4. Pick a game mode, then scan a card. Camera permission is requested when the scanner opens.

If Spotify was fully closed, the next scan wakes Spotify with that card’s song and returns to Nakarat. You should not need to open Spotify yourself first.

Development-mode Spotify apps only allow accounts listed in the Developer Dashboard. Full-track playback also needs Spotify Premium.

### Dashboard values Kami needs for App Remote

In the [Spotify Developer Dashboard](https://developer.spotify.com/dashboard):

1. Open the existing Nakarat app.
2. Click **Settings**.
3. Keep redirect URI `nakarat://callback`.
4. Under **Android Packages**, add:
   - Package name: `com.nakarat.beta`
   - SHA-1 fingerprint of the **debug** signing key used by the current sideload APK:
     `27:E0:57:45:E3:10:2A:9E:14:A3:A5:F9:0F:4B:85:DA:12:0A:BA:7B`
   - Earlier APKs used this SHA-1, so keep it registered too:
     `AE:99:49:E5:38:AF:C7:C9:BB:1C:35:D9:C0:F1:8C:39:4F:D9:3F:06`

App Remote checks the package name and SHA-1. Without those two values, a scan can fail to connect even when Spotify is installed.

## Card QR formats

The scanner accepts:

- `https://open.spotify.com/track/<trackId>`
- `https://open.spotify.com/intl-tr/track/<trackId>`
- `spotify:track:<trackId>`
- `https://nakarat.s.gy/<code>` and `https://spotify.link/<code>` (redirects are resolved in the background)

The hidden player never shows title, artist, album art, or year.

## Build

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Gradle signs it with `keystore/nakarat-beta-debug.keystore` (store password `android`, alias `androiddebugkey`).
