import { describe, expect, it } from "vitest";
import {
  base64UrlEncode,
  buildSpotifyAuthorizeUrl,
  generateCodeChallenge,
  generateCodeVerifier,
  getRedirectUri,
} from "../src/lib/pkce";

describe("PKCE helper", () => {
  it("creates a verifier in the RFC 7636 length range", () => {
    const verifier = generateCodeVerifier();
    expect(verifier.length).toBeGreaterThanOrEqual(43);
    expect(verifier.length).toBeLessThanOrEqual(128);
    expect(verifier).toMatch(/^[A-Za-z0-9._~-]+$/);
  });

  it("creates a stable S256 challenge for a known verifier", async () => {
    const verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    const challenge = await generateCodeChallenge(verifier);
    expect(challenge).toBe("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
  });

  it("encodes bytes as unpadded base64url", () => {
    expect(base64UrlEncode(Uint8Array.from([251, 255, 254]))).toBe("-__-");
  });

  it("builds the callback redirect from the current origin", () => {
    expect(getRedirectUri("https://nakarat.example")).toBe("https://nakarat.example/callback");
    expect(getRedirectUri("https://nakarat.example/")).toBe("https://nakarat.example/callback");
  });

  it("includes PKCE and playback scopes in the authorize URL", () => {
    const url = new URL(
      buildSpotifyAuthorizeUrl({
        clientId: "98021b29181148ebb7035661c4ba0ccb",
        redirectUri: "https://nakarat.example/callback",
        codeChallenge: "abc",
        state: "xyz",
        scopes: "user-modify-playback-state user-read-playback-state user-read-currently-playing",
      }),
    );
    expect(url.origin + url.pathname).toBe("https://accounts.spotify.com/authorize");
    expect(url.searchParams.get("code_challenge_method")).toBe("S256");
    expect(url.searchParams.get("response_type")).toBe("code");
    expect(url.searchParams.get("redirect_uri")).toBe("https://nakarat.example/callback");
    expect(url.searchParams.get("scope")).toContain("user-modify-playback-state");
  });
});
