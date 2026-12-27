import { NextRequest, NextResponse } from "next/server";
import { resolveNakaratShortUrl } from "@/lib/resolve";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

const hits = new Map<string, { count: number; resetAt: number }>();
const WINDOW_MS = 60_000;
const MAX_HITS = 30;

function rateLimit(key: string): boolean {
  const now = Date.now();
  const current = hits.get(key);
  if (!current || now > current.resetAt) {
    hits.set(key, { count: 1, resetAt: now + WINDOW_MS });
    return true;
  }
  if (current.count >= MAX_HITS) return false;
  current.count += 1;
  return true;
}

export async function GET(request: NextRequest) {
  const ip = request.headers.get("x-forwarded-for")?.split(",")[0]?.trim() || "local";
  if (!rateLimit(ip)) {
    return NextResponse.json({ error: "rate_limited" }, { status: 429 });
  }

  const url = request.nextUrl.searchParams.get("url");
  if (!url) {
    return NextResponse.json({ error: "missing_url" }, { status: 400 });
  }

  try {
    const result = await resolveNakaratShortUrl(url);
    return NextResponse.json({ trackId: result.trackId });
  } catch (error) {
    const status = typeof error === "object" && error && "status" in error ? Number(error.status) : 500;
    const reason =
      typeof error === "object" && error && "reason" in error ? String(error.reason) : "resolve_failed";
    return NextResponse.json({ error: reason }, { status: status >= 400 && status < 600 ? status : 500 });
  }
}
