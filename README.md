# Nakarat

Monorepo for the Nakarat music timeline party game. Both apps share the same 7-screen Figma-aligned Turkish consumer flow: Spotify-only, with a zero-spoiler hidden vinyl player that never shows title, artist, or year.

## `web/`

Nakarat iPhone/mobile PWA built with Next.js, React, and TypeScript.

- Live: https://nakarat.apps.grok.bot
- Spotify PKCE redirect URI: `https://nakarat.apps.grok.bot/callback`

See [`web/README.md`](web/README.md) for local run instructions.

## `android/`

Nakarat Android Beta built with Kotlin, Jetpack Compose, CameraX, ML Kit, and the official Spotify App Remote SDK.

- Application id: `com.nakarat.beta`
- Spotify redirect URI: `nakarat://callback`

See [`android/README.md`](android/README.md) for sideload and build instructions.

## `ios/`

Nakarat native iPhone beta built with Swift, SwiftUI, AVFoundation, and the official Spotify iOS SDK (App Remote).

- Bundle ID: `com.nakarat.beta`
- Spotify redirect URI: `nakarat-ios://callback`

See [`ios/README.md`](ios/README.md) for free Personal Team install steps.
