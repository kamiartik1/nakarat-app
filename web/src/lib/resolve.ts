import { NAKARAT_SHORT_HOST } from "./constants";
import { parseSpotifyTrackId } from "./qr";

export const MAX_RESOLVE_REDIRECTS = 5;
export const RESOLVE_TIMEOUT_MS = 6000;

export type AllowlistResult =
  | { ok: true; url: URL }
  | { ok: false; reason: string };

function isPrivateHostname(hostname: string): boolean {
  const host = hostname.toLowerCase().replace(/\.$/, "");
  if (
    host === "localhost" ||
    host.endsWith(".localhost") ||
    host.endsWith(".local") ||
    host === "0.0.0.0"
  ) {
    return true;
  }
  if (/^\d{1,3}(\.\d{1,3}){3}$/.test(host)) {
    const parts = host.split(".").map(Number);
    const [a, b] = parts;
    if (a === 10 || a === 127 || a === 0) return true;
    if (a === 169 && b === 254) return true;
    if (a === 172 && b !== undefined && b >= 16 && b <= 31) return true;
    if (a === 192 && b === 168) return true;
    if (a === 100 && b !== undefined && b >= 64 && b <= 127) return true;
  }
  if (host.includes(":")) return true;
  return false;
}

export function parseAllowlistedNakaratUrl(raw: string): AllowlistResult {
  if (typeof raw !== "string" || raw.length === 0 || raw.length > 2048) {
    return { ok: false, reason: "invalid_url" };
  }

  let url: URL;
  try {
    url = new URL(raw.trim());
  } catch {
    return { ok: false, reason: "invalid_url" };
  }

  if (url.protocol !== "https:") {
    return { ok: false, reason: "https_only" };
  }
  if (url.username || url.password) {
    return { ok: false, reason: "credentials_forbidden" };
  }
  if (url.port && url.port !== "443") {
    return { ok: false, reason: "port_forbidden" };
  }
  if (isPrivateHostname(url.hostname)) {
    return { ok: false, reason: "private_host" };
  }
  if (url.hostname.toLowerCase() !== NAKARAT_SHORT_HOST) {
    return { ok: false, reason: "host_not_allowed" };
  }
  if (!url.pathname || url.pathname === "/") {
    return { ok: false, reason: "missing_code" };
  }
  const code = url.pathname.replace(/^\/+/, "").split("/")[0] ?? "";
  if (!/^[A-Za-z0-9_-]{1,64}$/.test(code)) {
    return { ok: false, reason: "invalid_code" };
  }
  return { ok: true, url };
}

export function classifyRedirectTarget(location: string, base: string): {
  kind: "nakarat" | "spotify" | "rejected";
  url?: string;
  trackId?: string;
  reason?: string;
} {
  let next: URL;
  try {
    next = new URL(location, base);
  } catch {
    return { kind: "rejected", reason: "invalid_redirect" };
  }

  const trackId = parseSpotifyTrackId(next.toString());
  if (trackId) {
    return { kind: "spotify", url: next.toString(), trackId };
  }

  const allowed = parseAllowlistedNakaratUrl(next.toString());
  if (allowed.ok) {
    return { kind: "nakarat", url: allowed.url.toString() };
  }

  return { kind: "rejected", reason: allowed.reason };
}

export async function resolveNakaratShortUrl(
  raw: string,
  fetchImpl: typeof fetch = fetch,
): Promise<{ trackId: string; finalUrl: string }> {
  const start = parseAllowlistedNakaratUrl(raw);
  if (!start.ok) {
    throw Object.assign(new Error(start.reason), { status: 400, reason: start.reason });
  }

  let current = start.url.toString();

  for (let hop = 0; hop < MAX_RESOLVE_REDIRECTS; hop += 1) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), RESOLVE_TIMEOUT_MS);
    let response: Response;
    try {
      response = await fetchImpl(current, {
        method: "GET",
        redirect: "manual",
        signal: controller.signal,
        headers: {
          Accept: "text/html,application/json;q=0.9,*/*;q=0.8",
          "User-Agent": "NakaratResolver/1.0",
        },
      });
    } catch (error) {
      clearTimeout(timer);
      const aborted = error instanceof Error && error.name === "AbortError";
      throw Object.assign(new Error(aborted ? "timeout" : "network"), {
        status: 502,
        reason: aborted ? "timeout" : "network",
      });
    } finally {
      clearTimeout(timer);
    }

    if (response.status >= 300 && response.status < 400) {
      const location = response.headers.get("location");
      if (!location) {
        throw Object.assign(new Error("missing_location"), {
          status: 502,
          reason: "missing_location",
        });
      }
      const classified = classifyRedirectTarget(location, current);
      if (classified.kind === "spotify" && classified.trackId && classified.url) {
        return { trackId: classified.trackId, finalUrl: classified.url };
      }
      if (classified.kind === "nakarat" && classified.url) {
        current = classified.url;
        continue;
      }
      throw Object.assign(new Error(classified.reason ?? "redirect_not_allowed"), {
        status: 400,
        reason: classified.reason ?? "redirect_not_allowed",
      });
    }

    const fromCurrent = parseSpotifyTrackId(current);
    if (fromCurrent) {
      return { trackId: fromCurrent, finalUrl: current };
    }

    throw Object.assign(new Error("unresolved"), { status: 422, reason: "unresolved" });
  }

  throw Object.assign(new Error("too_many_redirects"), {
    status: 400,
    reason: "too_many_redirects",
  });
}
