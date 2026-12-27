const SPOTIFY_TRACK_ID = /^[A-Za-z0-9]{16,32}$/;

export type ParsedQr =
  | { kind: "spotify"; trackId: string }
  | { kind: "nakarat"; url: string }
  | { kind: "unknown"; raw: string };

function extractTrackIdFromSpotifyUrl(url: URL): string | null {
  const host = url.hostname.toLowerCase();
  if (host !== "open.spotify.com" && host !== "play.spotify.com") {
    return null;
  }
  const parts = url.pathname.split("/").filter(Boolean);
  const trackIndex = parts.findIndex((part) => part === "track");
  if (trackIndex === -1 || trackIndex === parts.length - 1) {
    return null;
  }
  const trackId = parts[trackIndex + 1]!.split("?")[0]!;
  return SPOTIFY_TRACK_ID.test(trackId) ? trackId : null;
}

export function parseSpotifyTrackId(raw: string): string | null {
  const value = raw.trim();
  if (!value) return null;

  const uriMatch = value.match(/^spotify:track:([A-Za-z0-9]{16,32})$/i);
  if (uriMatch) return uriMatch[1]!;

  try {
    const url = new URL(value);
    if (url.protocol === "spotify:") {
      const combined = `${url.hostname}${url.pathname}`.replace(/^\/+/, "");
      const match = combined.match(/^track[:/]([A-Za-z0-9]{16,32})$/i);
      return match ? match[1]! : null;
    }
    if (url.protocol === "https:" || url.protocol === "http:") {
      return extractTrackIdFromSpotifyUrl(url);
    }
  } catch {
    return null;
  }
  return null;
}

export function isNakaratShortUrl(raw: string): boolean {
  try {
    const url = new URL(raw.trim());
    return (
      url.protocol === "https:" &&
      url.hostname.toLowerCase() === "nakarat.s.gy" &&
      !url.username &&
      !url.password &&
      (url.port === "" || url.port === "443") &&
      url.pathname.length > 1
    );
  } catch {
    return false;
  }
}

export function parseQrPayload(raw: string): ParsedQr {
  const value = raw.trim();
  const trackId = parseSpotifyTrackId(value);
  if (trackId) {
    return { kind: "spotify", trackId };
  }
  if (isNakaratShortUrl(value)) {
    return { kind: "nakarat", url: new URL(value).toString() };
  }
  return { kind: "unknown", raw: value };
}
