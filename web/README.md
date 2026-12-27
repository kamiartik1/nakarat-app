# Nakarat

Mobile-first iPhone PWA companion for the Nakarat music timeline party game. Scan a card, play the track secretly through Spotify, and never show the title, artist, or year.

## Run

```bash
npm install
npm run icons
npm test
npm run dev
```

Open `http://127.0.0.1:3000`.

## Spotify setup

Nakarat uses Spotify PKCE automatically. The public Client ID `98021b29181148ebb7035661c4ba0ccb` and the live callback URL (`<origin>/callback`) stay in the app internals and are not shown in the consumer UI. The Spotify Developer app must already allow that callback URL.

## iPhone

In Safari: Share → Add to Home Screen.
