export const DEFAULT_SPOTIFY_CLIENT_ID = "98021b29181148ebb7035661c4ba0ccb";

export const SPOTIFY_SCOPES = [
  "user-modify-playback-state",
  "user-read-playback-state",
  "user-read-currently-playing",
].join(" ");

export const STORAGE_KEYS = {
  lang: "nakarat.lang",
  clientId: "nakarat.spotifyClientId",
  codeVerifier: "nakarat.spotifyCodeVerifier",
  oauthState: "nakarat.spotifyOauthState",
  tokens: "nakarat.spotifyTokens",
  onboarded: "nakarat.onboarded",
  demoMode: "nakarat.demoMode",
  cameraAsked: "nakarat.cameraAsked",
  gameMode: "nakarat.gameMode",
  afterAuth: "nakarat.afterAuth",
} as const;

export const NAKARAT_SHORT_HOST = "nakarat.s.gy";
