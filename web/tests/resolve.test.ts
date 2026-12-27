import { describe, expect, it, vi } from "vitest";
import {
  classifyRedirectTarget,
  parseAllowlistedNakaratUrl,
  resolveNakaratShortUrl,
} from "../src/lib/resolve";

describe("/api/resolve allowlist", () => {
  it("accepts only https://nakarat.s.gy short codes", () => {
    expect(parseAllowlistedNakaratUrl("https://nakarat.s.gy/Ab12").ok).toBe(true);
    expect(parseAllowlistedNakaratUrl("http://nakarat.s.gy/Ab12").ok).toBe(false);
    expect(parseAllowlistedNakaratUrl("https://evil.example/Ab12").ok).toBe(false);
    expect(parseAllowlistedNakaratUrl("https://nakarat.s.gy.evil.com/Ab12").ok).toBe(false);
    expect(parseAllowlistedNakaratUrl("https://127.0.0.1/Ab12").ok).toBe(false);
    expect(parseAllowlistedNakaratUrl("https://nakarat.s.gy/").ok).toBe(false);
    expect(parseAllowlistedNakaratUrl("https://user:pass@nakarat.s.gy/Ab12").ok).toBe(false);
  });

  it("allows a redirect onto Spotify and extracts the track id", () => {
    const result = classifyRedirectTarget(
      "https://open.spotify.com/intl-tr/track/11dFghVXANMlKmJXsNCbNl?si=zz",
      "https://nakarat.s.gy/Ab12",
    );
    expect(result).toMatchObject({ kind: "spotify", trackId: "11dFghVXANMlKmJXsNCbNl" });
  });

  it("rejects redirects that leave the allowlist", () => {
    expect(
      classifyRedirectTarget("https://169.254.169.254/latest/meta-data", "https://nakarat.s.gy/Ab12")
        .kind,
    ).toBe("rejected");
    expect(classifyRedirectTarget("http://nakarat.s.gy/next", "https://nakarat.s.gy/Ab12").kind).toBe(
      "rejected",
    );
  });

  it("follows only allowlisted hops and returns the Spotify track id", async () => {
    const fetchImpl = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url === "https://nakarat.s.gy/Ab12") {
        return new Response(null, {
          status: 302,
          headers: { Location: "https://nakarat.s.gy/next" },
        });
      }
      if (url === "https://nakarat.s.gy/next") {
        return new Response(null, {
          status: 302,
          headers: { Location: "https://open.spotify.com/track/11dFghVXANMlKmJXsNCbNl" },
        });
      }
      throw new Error(`unexpected fetch ${url}`);
    }) as unknown as typeof fetch;

    await expect(resolveNakaratShortUrl("https://nakarat.s.gy/Ab12", fetchImpl)).resolves.toEqual({
      trackId: "11dFghVXANMlKmJXsNCbNl",
      finalUrl: "https://open.spotify.com/track/11dFghVXANMlKmJXsNCbNl",
    });
  });

  it("does not fetch a non-allowlisted URL", async () => {
    const fetchImpl = vi.fn() as unknown as typeof fetch;
    await expect(resolveNakaratShortUrl("https://example.com/secret", fetchImpl)).rejects.toMatchObject({
      reason: "host_not_allowed",
    });
    expect(fetchImpl).not.toHaveBeenCalled();
  });
});
