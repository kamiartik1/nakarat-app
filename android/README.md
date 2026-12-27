# Nakarat Beta (Android)

Native Android companion for **Nakarat**, a Turkish music timeline party game. This beta APK is meant for one-phone sideload playtesting. It is Spotify-only: no Apple Music, no other streaming services, and no in-app payments.

## Install on one phone

1. Copy `nakarat-beta.apk` to the phone (USB, Drive, or a local file transfer).
2. On the phone, open the APK. If Android asks, allow installs from that source.
3. Launch **Nakarat**.

The debug APK is signed with the standard Android debug key, which is enough for sideloading.

## Spotify setup (already filled in)

The APK ships with this public PKCE Client ID:

```
98021b29181148ebb7035661c4ba0ccb
```

Redirect URI (must match the Spotify Developer Dashboard exactly):

```
nakarat://callback
```

Demo Mode is **off** by default. The Client ID is built in; the consumer screens do not show developer fields.

On first launch:

1. Choose language (Türkçe is default) and continue.
2. Read the rules.
3. Tap **Spotify ile Bağlan** and approve access on Spotify's own page.
4. Pick a game mode, then scan a card. Camera permission is requested when the scanner opens.

If Spotify has no active device, open the Spotify app, play any song for one second, return to Nakarat, and retry.

Development-mode Spotify apps only allow accounts listed in the Developer Dashboard. Full-track playback also needs Spotify Premium.

## Card QR formats

The scanner accepts:

- `https://open.spotify.com/track/<trackId>`
- `https://open.spotify.com/intl-tr/track/<trackId>`
- `spotify:track:<trackId>`
- `https://nakarat.s.gy/<code>` (redirects are resolved in the background)

The hidden player never shows title, artist, album art, or year.

## Build

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
