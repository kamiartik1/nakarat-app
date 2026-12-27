import { DEFAULT_SPOTIFY_CLIENT_ID, STORAGE_KEYS } from "./constants";

export type Lang = "tr" | "en";

export type SpotifyTokens = {
  accessToken: string;
  refreshToken: string;
  expiresAt: number;
  tokenType: string;
};

function canUseStorage(): boolean {
  return typeof window !== "undefined" && typeof window.localStorage !== "undefined";
}

export function readString(key: string, fallback = ""): string {
  if (!canUseStorage()) return fallback;
  return window.localStorage.getItem(key) ?? fallback;
}

export function writeString(key: string, value: string): void {
  if (!canUseStorage()) return;
  window.localStorage.setItem(key, value);
}

export function removeKey(key: string): void {
  if (!canUseStorage()) return;
  window.localStorage.removeItem(key);
}

export function getLang(): Lang {
  return readString(STORAGE_KEYS.lang, "tr") === "en" ? "en" : "tr";
}

export function setLang(lang: Lang): void {
  writeString(STORAGE_KEYS.lang, lang);
}

export function getClientId(): string {
  const stored = readString(STORAGE_KEYS.clientId, "").trim();
  if (!stored) {
    writeString(STORAGE_KEYS.clientId, DEFAULT_SPOTIFY_CLIENT_ID);
    return DEFAULT_SPOTIFY_CLIENT_ID;
  }
  return stored;
}

export function setClientId(clientId: string): void {
  writeString(STORAGE_KEYS.clientId, clientId.trim() || DEFAULT_SPOTIFY_CLIENT_ID);
}

export function getDemoMode(): boolean {
  return readString(STORAGE_KEYS.demoMode, "0") === "1";
}

export function setDemoMode(enabled: boolean): void {
  writeString(STORAGE_KEYS.demoMode, enabled ? "1" : "0");
}

export function isOnboarded(): boolean {
  return readString(STORAGE_KEYS.onboarded, "0") === "1";
}

export function setOnboarded(value: boolean): void {
  writeString(STORAGE_KEYS.onboarded, value ? "1" : "0");
}

export function getTokens(): SpotifyTokens | null {
  const raw = readString(STORAGE_KEYS.tokens, "");
  if (!raw) return null;
  try {
    const parsed = JSON.parse(raw) as SpotifyTokens;
    if (!parsed.accessToken || !parsed.refreshToken) return null;
    return parsed;
  } catch {
    return null;
  }
}

export function setTokens(tokens: SpotifyTokens): void {
  writeString(STORAGE_KEYS.tokens, JSON.stringify(tokens));
}

export function clearTokens(): void {
  removeKey(STORAGE_KEYS.tokens);
}

export function isSpotifyConnected(): boolean {
  return getTokens() !== null;
}

export type GameMode = "full" | "preview";

export function getGameMode(): GameMode {
  return readString(STORAGE_KEYS.gameMode, "full") === "preview" ? "preview" : "full";
}

export function setGameMode(mode: GameMode): void {
  writeString(STORAGE_KEYS.gameMode, mode);
}

export function setAfterAuth(value: boolean): void {
  writeString(STORAGE_KEYS.afterAuth, value ? "1" : "0");
}

export function consumeAfterAuth(): boolean {
  const pending = readString(STORAGE_KEYS.afterAuth, "0") === "1";
  if (pending) writeString(STORAGE_KEYS.afterAuth, "0");
  return pending;
}
