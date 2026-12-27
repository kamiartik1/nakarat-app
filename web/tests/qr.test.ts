import { describe, expect, it } from "vitest";
import { parseQrPayload, parseSpotifyTrackId } from "../src/lib/qr";

describe("QR URL parser", () => {
  it("parses a direct Spotify track URL", () => {
    expect(parseSpotifyTrackId("https://open.spotify.com/track/11dFghVXANMlKmJXsNCbNl")).toBe(
      "11dFghVXANMlKmJXsNCbNl",
    );
  });

  it("parses localized Spotify URLs and tracking query params", () => {
    expect(
      parseSpotifyTrackId(
        "https://open.spotify.com/intl-tr/track/11dFghVXANMlKmJXsNCbNl?si=abc123&utm_source=copy-link",
      ),
    ).toBe("11dFghVXANMlKmJXsNCbNl");
  });

  it("parses Spotify URIs", () => {
    expect(parseSpotifyTrackId("spotify:track:11dFghVXANMlKmJXsNCbNl")).toBe("11dFghVXANMlKmJXsNCbNl");
  });

  it("classifies Nakarat short URLs for server resolve", () => {
    expect(parseQrPayload("https://nakarat.s.gy/Ab12_x")).toEqual({
      kind: "nakarat",
      url: "https://nakarat.s.gy/Ab12_x",
    });
  });

  it("rejects unrelated payloads", () => {
    expect(parseQrPayload("https://example.com/track/11dFghVXANMlKmJXsNCbNl").kind).toBe("unknown");
    expect(parseQrPayload("not a url").kind).toBe("unknown");
    expect(parseSpotifyTrackId("https://open.spotify.com/album/11dFghVXANMlKmJXsNCbNl")).toBeNull();
  });
});
