# Nakarat Beta (iPhone)

Native iPhone companion for **Nakarat**, a Turkish music timeline party game. Scan a card and the song starts on this iPhone through the Spotify app. The hidden vinyl player never shows title, artist, album, or year.

This build is meant to be installed **for free** from your own Mac with Xcode and a free Apple ID (Personal Team). You do not need a paid Apple Developer account.

## What you need

- A Mac with a recent macOS
- An iPhone running iOS 16 or later
- A USB cable
- The Spotify app installed on the iPhone, signed in with Spotify Premium
- A free Apple ID

## 1. Install Xcode

1. On the Mac, open the **App Store**.
2. Search for **Xcode**.
3. Click **Get** / **Install** and wait until it finishes. Xcode is large.
4. Open Xcode once. If it asks to install extra components, accept.
5. Open **Xcode → Settings → Accounts** and keep this window handy for the next step.

## 2. Open the Nakarat project

1. In Finder, open this repository.
2. Open the `ios` folder.
3. Double-click **`Nakarat.xcodeproj`**.
4. Wait while Xcode downloads the Spotify iOS SDK (Swift Package Manager). This happens the first time only. You should see “Resolving Package Graph” or similar in the top bar.
5. If Xcode asks to trust the project, click **Trust**.

You should not need CocoaPods, extra libraries, or a paid capability.

## 3. Sign in with your Apple ID

1. In Xcode, open **Xcode → Settings → Accounts**.
2. Click **+** and sign in with your Apple ID.
3. Close Settings.

## 4. Select your Personal Team

1. In the left sidebar, click the blue **Nakarat** project icon.
2. Under **TARGETS**, select **Nakarat**.
3. Open the **Signing & Capabilities** tab.
4. Leave **Automatically manage signing** checked.
5. In **Team**, choose your name with **Personal Team** in parentheses.
6. If Xcode shows a red error about the bundle identifier, change **Bundle Identifier** to something unique that still starts with your name, for example `com.yourname.nakarat`. Then also update the Spotify dashboard as in step 8.

The project ships with:

```
com.nakarat.beta
```

A free Personal Team can install this app. Do not add Push Notifications, iCloud, Associated Domains, or other paid capabilities.

## 5. Plug in the iPhone

1. Connect the iPhone to the Mac with the cable.
2. Unlock the iPhone. If it asks **Trust This Computer?**, tap **Trust**.
3. In the Xcode toolbar, click the device menu (it may say a simulator name) and choose your iPhone.

## 6. Turn on Developer Mode

On iOS 16 and later the iPhone must allow apps from Xcode:

1. On the iPhone open **Settings → Privacy & Security**.
2. Scroll down and tap **Developer Mode**.
3. Turn **Developer Mode** on.
4. Restart the iPhone when asked, then confirm **Turn On**.

If you do not see Developer Mode yet, press Run in Xcode once (step 7). iOS usually reveals the switch after the first install attempt.

## 7. Build and run

1. In Xcode, press the **Play** button (or **Product → Run**).
2. Wait for the build. The first build can take several minutes.
3. Nakarat should open on the iPhone.

If iOS blocks the launch, continue with step 8 of the phone setup below, then press Run again.

## 8. Trust the developer profile

The first time a free Apple ID installs an app:

1. On the iPhone open **Settings → General → VPN & Device Management** (older iOS: **Profiles & Device Management**).
2. Tap your Apple ID under **Developer App**.
3. Tap **Trust**.
4. Open **Nakarat** from the Home Screen.

## 9. Reinstall every 7 days

A free Personal Team signature expires after **7 days**. When Nakarat stops opening:

1. Plug the iPhone into the Mac.
2. Open `Nakarat.xcodeproj`.
3. Select your iPhone and press **Run** again.

Your language and Spotify connection usually stay on the phone. If Spotify asks to connect again, tap **Spotify ile Bağlan**.

## Spotify dashboard (owner)

Nakarat uses the public PKCE Client ID already registered for this project. The iPhone app never shows the Client ID or the redirect URI on screen.

In the [Spotify Developer Dashboard](https://developer.spotify.com/dashboard):

1. Open the existing Nakarat app.
2. Click **Settings**.
3. Under **Redirect URIs**, add this exact value and save:

```
nakarat-ios://callback
```

4. Under **Bundle IDs** (iOS), add:

```
com.nakarat.beta
```

If you changed the Xcode bundle identifier in step 4, put that same value in the dashboard instead.

5. Make sure the Spotify account on the iPhone is listed under **User Management** while the Spotify app is still in development mode.

Keep the existing web and Android redirect URIs. Adding the iOS URI does not replace them.

## First launch on the iPhone

1. Choose language (**Türkçe** is the default) and continue.
2. Read the rules if you want.
3. Tap **Spotify ile Bağlan**. Spotify may come to the front once so you can approve access, then iOS returns to Nakarat automatically.
4. Pick a game mode.
5. Tap **Şimdi Oyna** and allow the camera when asked.
6. Scan the QR code on the back of a card. The hidden vinyl screen opens and the song should start on this iPhone.

Later scans stay in Nakarat and start the next song immediately, as long as Spotify is still available in the background.

If Spotify was force-quit, the next scan wakes Spotify, starts that card’s song, and returns to Nakarat on its own. You should not need to open Spotify yourself first.

## Card QR formats

The scanner accepts:

- `https://open.spotify.com/track/<trackId>`
- `https://open.spotify.com/intl-tr/track/<trackId>`
- `spotify:track:<trackId>`
- short links such as `https://nakarat.s.gy/<code>` and `https://spotify.link/<code>`

## Build from Terminal (optional)

```bash
cd ios
xcodebuild -resolvePackageDependencies -project Nakarat.xcodeproj -scheme Nakarat
xcodebuild -project Nakarat.xcodeproj -scheme Nakarat -destination 'platform=iOS Simulator,name=iPhone 16' build
xcodebuild -project Nakarat.xcodeproj -scheme Nakarat -destination 'platform=iOS Simulator,name=iPhone 16' test
```

The Spotify app is not available in the simulator, so real playback has to be checked on a physical iPhone.
