import { SPOTIFY_SCOPES, STORAGE_KEYS } from "./constants";
import {
  buildSpotifyAuthorizeUrl,
  generateCodeChallenge,
  generateCodeVerifier,
  generateOauthState,
  getRedirectUri,
} from "./pkce";
import {
  clearTokens,
  getClientId,
  getTokens,
  setTokens,
  type SpotifyTokens,
} from "./storage";

export class SpotifyError extends Error {
  status: number;
  code: string;

  constructor(message: string, status: number, code: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

type TokenResponse = {
  access_token: string;
  refresh_token?: string;
  expires_in: number;
  token_type: string;
};

function persistTokenResponse(data: TokenResponse, previousRefresh?: string): SpotifyTokens {
  const tokens: SpotifyTokens = {
    accessToken: data.access_token,
    refreshToken: data.refresh_token || previousRefresh || "",
    expiresAt: Date.now() + Math.max(30, data.expires_in - 60) * 1000,
    tokenType: data.token_type || "Bearer",
  };
  if (!tokens.refreshToken) {
    throw new SpotifyError("missing_refresh", 401, "auth");
  }
  setTokens(tokens);
  return tokens;
}

export async function beginSpotifyLogin(): Promise<void> {
  const verifier = generateCodeVerifier();
  const challenge = await generateCodeChallenge(verifier);
  const state = generateOauthState();
  window.localStorage.setItem(STORAGE_KEYS.codeVerifier, verifier);
  window.localStorage.setItem(STORAGE_KEYS.oauthState, state);
  const redirectUri = getRedirectUri(window.location.origin);
  const url = buildSpotifyAuthorizeUrl({
    clientId: getClientId(),
    redirectUri,
    codeChallenge: challenge,
    state,
    scopes: SPOTIFY_SCOPES,
  });
  window.location.assign(url);
}

export async function exchangeAuthorizationCode(code: string, state: string | null): Promise<void> {
  const expectedState = window.localStorage.getItem(STORAGE_KEYS.oauthState);
  const verifier = window.localStorage.getItem(STORAGE_KEYS.codeVerifier);
  if (!verifier) {
    throw new SpotifyError("missing_verifier", 400, "auth");
  }
  if (!state || !expectedState || state !== expectedState) {
    throw new SpotifyError("state_mismatch", 400, "auth");
  }

  const body = new URLSearchParams({
    grant_type: "authorization_code",
    code,
    redirect_uri: getRedirectUri(window.location.origin),
    client_id: getClientId(),
    code_verifier: verifier,
  });

  const response = await fetch("https://accounts.spotify.com/api/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body,
  });

  if (!response.ok) {
    throw new SpotifyError("token_exchange_failed", response.status, "auth");
  }

  const data = (await response.json()) as TokenResponse;
  persistTokenResponse(data);
  window.localStorage.removeItem(STORAGE_KEYS.codeVerifier);
  window.localStorage.removeItem(STORAGE_KEYS.oauthState);
}

export async function refreshAccessToken(): Promise<SpotifyTokens> {
  const current = getTokens();
  if (!current?.refreshToken) {
    clearTokens();
    throw new SpotifyError("not_connected", 401, "auth");
  }

  const body = new URLSearchParams({
    grant_type: "refresh_token",
    refresh_token: current.refreshToken,
    client_id: getClientId(),
  });

  const response = await fetch("https://accounts.spotify.com/api/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body,
  });

  if (!response.ok) {
    clearTokens();
    throw new SpotifyError("refresh_failed", response.status, "auth");
  }

  const data = (await response.json()) as TokenResponse;
  return persistTokenResponse(data, current.refreshToken);
}

async function getValidAccessToken(): Promise<string> {
  const tokens = getTokens();
  if (!tokens) {
    throw new SpotifyError("not_connected", 401, "auth");
  }
  if (Date.now() >= tokens.expiresAt) {
    const refreshed = await refreshAccessToken();
    return refreshed.accessToken;
  }
  return tokens.accessToken;
}

async function spotifyFetch(path: string, init: RequestInit = {}, retried = false): Promise<Response> {
  const token = await getValidAccessToken();
  let response: Response;
  try {
    response = await fetch(`https://api.spotify.com/v1${path}`, {
      ...init,
      headers: {
        Authorization: `Bearer ${token}`,
        ...(init.body ? { "Content-Type": "application/json" } : {}),
        ...init.headers,
      },
    });
  } catch {
    throw new SpotifyError("network", 0, "network");
  }

  if (response.status === 401 && !retried) {
    await refreshAccessToken();
    return spotifyFetch(path, init, true);
  }
  return response;
}

type Device = {
  id: string | null;
  is_active: boolean;
  type: string;
  name: string;
};

async function pickDeviceId(): Promise<string | null> {
  const response = await spotifyFetch("/me/player/devices");
  if (!response.ok) return null;
  const data = (await response.json()) as { devices?: Device[] };
  const devices = (data.devices ?? []).filter((device) => device.id);
  const phone = devices.find((device) => device.type.toLowerCase() === "smartphone");
  const active = devices.find((device) => device.is_active);
  return phone?.id || active?.id || devices[0]?.id || null;
}

async function playOnDevice(trackId: string | null, deviceId?: string | null): Promise<Response> {
  const query = deviceId ? `?device_id=${encodeURIComponent(deviceId)}` : "";
  const body = trackId ? JSON.stringify({ uris: [`spotify:track:${trackId}`] }) : undefined;
  return spotifyFetch(`/me/player/play${query}`, {
    method: "PUT",
    body,
  });
}

export async function playTrack(trackId: string): Promise<void> {
  let response = await playOnDevice(trackId);
  if (response.status === 404) {
    const deviceId = await pickDeviceId();
    if (!deviceId) {
      throw new SpotifyError("no_device", 404, "no_device");
    }
    response = await playOnDevice(trackId, deviceId);
  }
  if (response.status === 404) {
    throw new SpotifyError("no_device", 404, "no_device");
  }
  if (response.status === 403) {
    throw new SpotifyError("premium", 403, "premium");
  }
  if (!response.ok && response.status !== 204) {
    throw new SpotifyError("play_failed", response.status, "play");
  }
}

export async function pausePlayback(): Promise<void> {
  const response = await spotifyFetch("/me/player/pause", { method: "PUT" });
  if (response.status === 404) return;
  if (response.status === 403) {
    throw new SpotifyError("premium", 403, "premium");
  }
  if (!response.ok && response.status !== 204) {
    throw new SpotifyError("pause_failed", response.status, "play");
  }
}

export async function resumePlayback(): Promise<void> {
  let response = await playOnDevice(null);
  if (response.status === 404) {
    const deviceId = await pickDeviceId();
    if (!deviceId) {
      throw new SpotifyError("no_device", 404, "no_device");
    }
    response = await playOnDevice(null, deviceId);
  }
  if (response.status === 404) {
    throw new SpotifyError("no_device", 404, "no_device");
  }
  if (response.status === 403) {
    throw new SpotifyError("premium", 403, "premium");
  }
  if (!response.ok && response.status !== 204) {
    throw new SpotifyError("resume_failed", response.status, "play");
  }
}

export async function restartPlayback(): Promise<void> {
  const response = await spotifyFetch("/me/player/seek?position_ms=0", { method: "PUT" });
  if (response.status === 404) {
    throw new SpotifyError("no_device", 404, "no_device");
  }
  if (response.status === 403) {
    throw new SpotifyError("premium", 403, "premium");
  }
  if (!response.ok && response.status !== 204) {
    throw new SpotifyError("seek_failed", response.status, "play");
  }
}

export type SafePlaybackState = {
  isPlaying: boolean;
  progressMs: number;
  durationMs: number;
};

export async function readSafePlaybackState(): Promise<SafePlaybackState | null> {
  const response = await spotifyFetch("/me/player");
  if (response.status === 204 || response.status === 404) return null;
  if (!response.ok) return null;
  const data = (await response.json()) as {
    is_playing?: boolean;
    progress_ms?: number;
    item?: { duration_ms?: number };
  };
  return {
    isPlaying: Boolean(data.is_playing),
    progressMs: data.progress_ms ?? 0,
    durationMs: data.item?.duration_ms ?? 0,
  };
}

export function disconnectSpotify(): void {
  clearTokens();
}
