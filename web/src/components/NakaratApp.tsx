"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { t } from "@/lib/i18n";
import { openDetailedRules } from "@/lib/rules";
import { parseQrPayload } from "@/lib/qr";
import {
  beginSpotifyLogin,
  disconnectSpotify,
  pausePlayback,
  playTrack,
  readSafePlaybackState,
  restartPlayback,
  resumePlayback,
  SpotifyError,
} from "@/lib/spotify";
import {
  consumeAfterAuth,
  getDemoMode,
  getGameMode,
  getLang,
  isOnboarded,
  isSpotifyConnected,
  setGameMode,
  setLang,
  setOnboarded,
  type GameMode,
  type Lang,
} from "@/lib/storage";
import { QrScanner } from "./QrScanner";
import { ScanIntroArt } from "./ScanIntroArt";
import { SpotifyHero } from "./SpotifyHero";
import { Vinyl } from "./Vinyl";

type Screen =
  | "welcome"
  | "intro"
  | "rules"
  | "spotify"
  | "mode"
  | "home"
  | "settings"
  | "scanner"
  | "player";

const FULL_BARS = [10, 16, 24, 30, 22, 34, 28, 18, 32, 26, 14, 22, 30, 20, 12, 26, 34, 18, 10, 24, 16, 28, 20, 12, 22, 14, 18, 10, 16, 8, 14, 10];
const PREVIEW_BARS = [8, 14, 20, 16, 26, 22, 12, 28, 24, 18, 32, 26, 16, 30, 22, 14, 26, 18, 12, 22, 16, 10, 18, 12, 8, 14, 10, 16, 12, 8, 12, 8];
const PREVIEW_MS = 30000;

function formatTime(ms: number): string {
  const total = Math.max(0, Math.floor(ms / 1000));
  const minutes = Math.floor(total / 60);
  const seconds = total % 60;
  return `${minutes}:${seconds.toString().padStart(2, "0")}`;
}

function friendlyError(error: unknown, copy: ReturnType<typeof t>): string {
  if (error instanceof SpotifyError) {
    if (error.code === "no_device") return copy.noDevice;
    if (error.code === "premium") return copy.premiumNeeded;
    if (error.code === "network") return copy.networkError;
    if (error.code === "auth") return copy.authError;
  }
  return copy.networkError;
}

function SpotifyIcon() {
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true">
      <circle cx="12" cy="12" r="11" fill="#04140a" />
      <path d="M6.4 9.3c3.6-1.1 7.6-.8 10.7.9" stroke="#1ed760" strokeWidth="1.7" strokeLinecap="round" fill="none" />
      <path d="M7.1 12.3c3-.9 6.3-.6 8.9.8" stroke="#1ed760" strokeWidth="1.7" strokeLinecap="round" fill="none" />
      <path d="M7.8 15.1c2.4-.7 5-.5 7.1.6" stroke="#1ed760" strokeWidth="1.7" strokeLinecap="round" fill="none" />
    </svg>
  );
}

function GearIcon() {
  return (
    <svg viewBox="0 0 24 24" width="22" height="22" fill="none" aria-hidden="true">
      <path
        d="M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4Z"
        stroke="currentColor"
        strokeWidth="1.7"
      />
      <path
        d="M19.4 13.1v-2.2l-2-.4a6.8 6.8 0 0 0-.6-1.4l1.2-1.7-1.6-1.6-1.7 1.2a6.8 6.8 0 0 0-1.4-.6l-.4-2h-2.2l-.4 2a6.8 6.8 0 0 0-1.4.6L7.2 5.8 5.6 7.4l1.2 1.7a6.8 6.8 0 0 0-.6 1.4l-2 .4v2.2l2 .4c.1.5.3 1 .6 1.4l-1.2 1.7 1.6 1.6 1.7-1.2c.4.3.9.5 1.4.6l.4 2h2.2l.4-2c.5-.1 1-.3 1.4-.6l1.7 1.2 1.6-1.6-1.2-1.7c.3-.4.5-.9.6-1.4l2-.4Z"
        stroke="currentColor"
        strokeWidth="1.7"
        strokeLinejoin="round"
      />
    </svg>
  );
}

function FlashIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
      <path d="M13 2 4.8 13.2h6.1L10.2 22 19.2 10.4h-6.3L13 2Z" fill="#F4A236" />
    </svg>
  );
}

function ScanIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
      <path d="M4 8V5.8A1.8 1.8 0 0 1 5.8 4H8" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      <path d="M16 4h2.2A1.8 1.8 0 0 1 20 5.8V8" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      <path d="M20 16v2.2A1.8 1.8 0 0 1 18.2 20H16" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      <path d="M8 20H5.8A1.8 1.8 0 0 1 4 18.2V16" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      <rect x="8" y="8" width="3.2" height="3.2" rx="0.6" stroke="currentColor" strokeWidth="1.5" />
      <rect x="12.8" y="8" width="3.2" height="3.2" rx="0.6" stroke="currentColor" strokeWidth="1.5" />
      <rect x="8" y="12.8" width="3.2" height="3.2" rx="0.6" stroke="currentColor" strokeWidth="1.5" />
      <path d="M13.2 14.4h2.6" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" />
    </svg>
  );
}

export function NakaratApp() {
  const [ready, setReady] = useState(false);
  const [lang, setLangState] = useState<Lang>("tr");
  const [screen, setScreen] = useState<Screen>("welcome");
  const [demoMode, setDemoModeState] = useState(false);
  const [connected, setConnected] = useState(false);
  const [gameMode, setGameModeState] = useState<GameMode>("full");
  const [error, setError] = useState("");
  const [playing, setPlaying] = useState(false);
  const [progressMs, setProgressMs] = useState(0);
  const [durationMs, setDurationMs] = useState(0);
  const [torchOn, setTorchOn] = useState(false);
  const [resolving, setResolving] = useState(false);
  const [privacyOpen, setPrivacyOpen] = useState(false);
  const scanLock = useRef(false);
  const previewTimer = useRef<number | null>(null);
  const copy = useMemo(() => t(lang), [lang]);

  useEffect(() => {
    const storedLang = getLang();
    setLangState(storedLang);
    setDemoModeState(getDemoMode());
    setConnected(isSpotifyConnected());
    setGameModeState(getGameMode());
    if (consumeAfterAuth()) setScreen("mode");
    else setScreen(isOnboarded() ? "home" : "welcome");
    const qa = new URLSearchParams(window.location.search).get("qa");
    if (qa === "welcome") setScreen("welcome");
    if (qa === "intro") setScreen("intro");
    if (qa === "spotify") setScreen("spotify");
    if (qa === "mode") setScreen("mode");
    if (qa === "home") {
      setOnboarded(true);
      setScreen("home");
    }
    if (qa === "scanner") {
      setOnboarded(true);
      setConnected(true);
      setScreen("scanner");
    }
    if (qa === "player") {
      setOnboarded(true);
      setDemoModeState(true);
      setConnected(true);
      setPlaying(true);
      setProgressMs(42000);
      setDurationMs(208000);
      setScreen("player");
    }
    setReady(true);
    if ("serviceWorker" in navigator) {
      navigator.serviceWorker.register("/sw.js").catch(() => undefined);
    }
  }, []);

  useEffect(() => {
    document.documentElement.lang = lang;
  }, [lang]);

  const changeLang = (next: Lang) => {
    setLang(next);
    setLangState(next);
  };

  const goHome = () => {
    setOnboarded(true);
    setScreen("home");
    setError("");
  };

  const clearPreviewTimer = () => {
    if (previewTimer.current) {
      window.clearTimeout(previewTimer.current);
      previewTimer.current = null;
    }
  };

  const armPreviewStop = () => {
    clearPreviewTimer();
    if (gameMode !== "preview") return;
    previewTimer.current = window.setTimeout(() => {
      if (!demoMode) void pausePlayback().catch(() => undefined);
      setPlaying(false);
    }, PREVIEW_MS);
  };

  const handleResolvedTrack = async (id: string) => {
    setError("");
    setProgressMs(0);
    setDurationMs(demoMode ? 208000 : 0);
    setScreen("player");
    if (demoMode) {
      setPlaying(true);
      armPreviewStop();
      return;
    }
    try {
      await playTrack(id);
      setPlaying(true);
      armPreviewStop();
    } catch (err) {
      setPlaying(false);
      setError(friendlyError(err, copy));
    }
  };

  const resolvePayload = async (raw: string) => {
    const parsed = parseQrPayload(raw);
    if (parsed.kind === "unknown") {
      setError(copy.scanError);
      scanLock.current = false;
      return;
    }
    setResolving(true);
    setError("");
    try {
      if (parsed.kind === "spotify") {
        await handleResolvedTrack(parsed.trackId);
        return;
      }
      const response = await fetch(`/api/resolve?url=${encodeURIComponent(parsed.url)}`);
      const data = (await response.json()) as { trackId?: string };
      if (!response.ok || !data.trackId) {
        throw new Error("resolve_failed");
      }
      await handleResolvedTrack(data.trackId);
    } catch {
      setError(copy.scanError);
      scanLock.current = false;
    } finally {
      setResolving(false);
    }
  };

  const onDetected = useCallback(
    (value: string) => {
      if (scanLock.current) return;
      scanLock.current = true;
      void resolvePayload(value);
    },
    // resolvePayload closes over latest copy/demoMode; scanner remounts per visit.
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [copy, demoMode, gameMode],
  );

  const onTorchSupport = useCallback((_supported: boolean) => {
    // Flash stays visible to match Figma even when the device has no torch.
  }, []);

  useEffect(() => {
    if (screen !== "scanner") {
      scanLock.current = false;
      setTorchOn(false);
    }
  }, [screen]);

  useEffect(() => {
    if (screen !== "player" || !playing) return;
    if (demoMode) {
      const timer = window.setInterval(() => {
        setProgressMs((value) => Math.min(durationMs || 208000, value + 500));
      }, 500);
      return () => window.clearInterval(timer);
    }
    const timer = window.setInterval(() => {
      void readSafePlaybackState().then((state) => {
        if (!state) return;
        setPlaying(state.isPlaying);
        setProgressMs(state.progressMs);
        if (state.durationMs) setDurationMs(state.durationMs);
      });
    }, 1000);
    return () => window.clearInterval(timer);
  }, [screen, playing, demoMode, durationMs]);

  useEffect(() => () => clearPreviewTimer(), []);

  const togglePlay = async () => {
    setError("");
    if (demoMode) {
      setPlaying((value) => {
        const next = !value;
        if (next) armPreviewStop();
        else clearPreviewTimer();
        return next;
      });
      return;
    }
    try {
      if (playing) {
        await pausePlayback();
        setPlaying(false);
        clearPreviewTimer();
      } else {
        await resumePlayback();
        setPlaying(true);
        armPreviewStop();
      }
    } catch (err) {
      setError(friendlyError(err, copy));
    }
  };

  const restart = async () => {
    setError("");
    setProgressMs(0);
    if (demoMode) {
      setPlaying(true);
      armPreviewStop();
      return;
    }
    try {
      await restartPlayback();
      if (!playing) await resumePlayback();
      setPlaying(true);
      armPreviewStop();
    } catch (err) {
      setError(friendlyError(err, copy));
    }
  };

  const leavePlayer = (next: Screen) => {
    clearPreviewTimer();
    if (!demoMode) void pausePlayback().catch(() => undefined);
    setPlaying(false);
    setScreen(next);
  };

  if (!ready) {
    return (
      <div className="app-shell">
        <div className="orb orb-a" />
        <div className="orb orb-b" />
      </div>
    );
  }

  const shellClass =
    screen === "scanner" ? "app-shell scanner-shell" : screen === "player" ? "app-shell player-shell" : "app-shell";
  const progressPct = durationMs ? Math.min(100, (progressMs / durationMs) * 100) : 8;

  return (
    <div className={shellClass}>
      {screen !== "scanner" && (
        <>
          <div className="orb orb-a" />
          <div className="orb orb-b" />
          <div className="orb orb-c" />
        </>
      )}

      {screen === "welcome" && (
        <section className="screen">
          <div className="brand-lockup" style={{ marginTop: 56 }}>
            <h1>{copy.brand}</h1>
            <div className="brand-bar" />
            <div className="tag-pill">{copy.tagline}</div>
          </div>
          <div className="locale-card">
            <div className="locale-row">
              <span className="locale-label">{copy.region}</span>
              <span className="locale-value">
                <span>
                  <strong>{copy.turkey}</strong>
                  <small>{copy.systemDefault}</small>
                </span>
                <span className="chevron">›</span>
              </span>
            </div>
            <button
              className="locale-row"
              onClick={() => changeLang(lang === "tr" ? "en" : "tr")}
              aria-label={copy.language}
            >
              <span className="locale-label">{copy.language}</span>
              <span className="locale-value">
                <span>
                  <strong>{lang === "tr" ? copy.turkish : copy.english}</strong>
                  <small>{copy.systemDefault}</small>
                </span>
                <span className="chevron">›</span>
              </span>
            </button>
          </div>
          <p className="hint">{copy.checkRegion}</p>
          <div className="spacer" />
          <button className="btn btn-primary" onClick={() => setScreen("intro")}>
            {copy.continue}
            <span className="btn-arrow">→</span>
          </button>
          <button className="privacy-link" onClick={() => setPrivacyOpen(true)}>
            {copy.privacyLink}
          </button>
        </section>
      )}

      {screen === "intro" && (
        <section className="screen">
          <div className="brand-lockup" style={{ marginTop: 36 }}>
            <h1 className="hero-title">
              {lang === "tr" ? (
                <>
                  NAKARAT&apos;I İLK KEZ Mİ
                  <br />
                  OYNUYORSUN?
                </>
              ) : (
                copy.firstTimeTitle
              )}
            </h1>
            <p className="lead">
              {lang === "tr" ? (
                <>
                  Önce kurallara göz at, sonra ilk kartını
                  <br />
                  taramaya hazırsın!
                </>
              ) : (
                copy.firstTimeLead
              )}
            </p>
          </div>
          <ScanIntroArt />
          <div className="spacer" />
          <div className="stack">
            <button className="btn btn-primary" onClick={() => setScreen("rules")}>
              {copy.readRules}
            </button>
            <button className="btn btn-secondary" onClick={() => setScreen("spotify")}>
              {copy.continue}
              <span className="btn-arrow">→</span>
            </button>
          </div>
        </section>
      )}

      {screen === "rules" && (
        <section className="screen">
          <div className="topbar">
            <button className="icon-btn" onClick={() => setScreen(isOnboarded() ? "home" : "intro")} aria-label={copy.back}>
              ←
            </button>
            <strong>{copy.howtoTitle}</strong>
            <span style={{ width: 46 }} />
          </div>
          <p className="lead">{copy.howtoLead}</p>
          <div className="steps">
            <article className="card step">
              <div className="step-num">1</div>
              <div>
                <h3>{copy.stepScanTitle}</h3>
                <p>{copy.stepScanBody}</p>
              </div>
            </article>
            <article className="card step">
              <div className="step-num">2</div>
              <div>
                <h3>{copy.stepListenTitle}</h3>
                <p>{copy.stepListenBody}</p>
              </div>
            </article>
            <article className="card step">
              <div className="step-num">3</div>
              <div>
                <h3>{copy.stepPlaceTitle}</h3>
                <p>{copy.stepPlaceBody}</p>
              </div>
            </article>
          </div>
          <div className="spacer" />
          <div className="stack">
            <button className="btn btn-secondary" data-testid="rules-full" onClick={() => openDetailedRules()}>
              {copy.readFullRules}
            </button>
            <button className="btn btn-primary" onClick={() => setScreen(isOnboarded() ? "home" : "spotify")}>
              {copy.continue}
            </button>
          </div>
        </section>
      )}

      {screen === "spotify" && (
        <section className="screen">
          <div className="brand-lockup" style={{ marginTop: 28 }}>
            <h1 className="hero-title">
              {lang === "tr" ? (
                <>
                  MÜZİK SERVİSİNİ
                  <br />
                  SEÇ
                </>
              ) : (
                copy.spotifyTitle
              )}
            </h1>
            <p className="lead">{copy.spotifyLead}</p>
          </div>
          <SpotifyHero />
          <div className="spacer" />
          <div className="stack">
            <button className="btn btn-spotify" onClick={() => void beginSpotifyLogin()}>
              <SpotifyIcon />
              {copy.connectSpotify}
            </button>
            <button className="btn btn-secondary" onClick={() => setScreen("mode")}>
              {copy.skipSpotify}
            </button>
          </div>
        </section>
      )}

      {screen === "mode" && (
        <section className="screen">
          <div className="brand-lockup" style={{ marginTop: 28 }}>
            <h1 className="hero-title">
              {lang === "tr" ? (
                <>
                  OYUN MODUNU
                  <br />
                  SEÇ
                </>
              ) : (
                copy.modeTitle
              )}
            </h1>
          </div>
          <div className="mode-list">
            <button
              className={`mode-card${gameMode === "full" ? " selected" : ""}`}
              onClick={() => {
                setGameMode("full");
                setGameModeState("full");
              }}
            >
              <span className="mode-check">✓</span>
              <h3>{copy.modeFullTitle}</h3>
              <p>{copy.modeFullBody}</p>
              <p className="mode-need">{copy.modeFullNeed}</p>
              <div className="wave wave-full" aria-hidden="true">
                {FULL_BARS.map((height, index) => (
                  <span key={index} className={index < 10 ? "hot" : ""} style={{ height }} />
                ))}
              </div>
            </button>
            <button
              className={`mode-card${gameMode === "preview" ? " selected" : ""}`}
              onClick={() => {
                setGameMode("preview");
                setGameModeState("preview");
              }}
            >
              <span className="mode-check">✓</span>
              <h3>{copy.modePreviewTitle}</h3>
              <p>{copy.modePreviewBody}</p>
              <div className="wave wave-preview" aria-hidden="true">
                {PREVIEW_BARS.map((height, index) => (
                  <span
                    key={index}
                    className={index >= 11 && index <= 20 ? "in-window" : ""}
                    style={{ height }}
                  />
                ))}
                <i className="wave-window" />
              </div>
            </button>
          </div>
          <div className="spacer" />
          <button className="btn btn-primary" onClick={goHome}>
            {copy.continue}
          </button>
        </section>
      )}

      {screen === "home" && (
        <section className="screen">
          <div className="brand-lockup" style={{ marginTop: 18 }}>
            <h1>{copy.brand}</h1>
            <div className="brand-bar" />
            <div className="tag-pill">{copy.tagline}</div>
          </div>
          <Vinyl />
          <div className="home-actions">
            <button
              className="btn btn-primary"
              onClick={() => {
                setError("");
                setScreen("scanner");
              }}
            >
              {copy.homePlay}
            </button>
            <button
              className="rules-help"
              data-testid="home-rules-link"
              aria-label={copy.homeRulesLink}
              onClick={() => openDetailedRules()}
            >
              ?
            </button>
            <div className="home-row">
              <button className="btn btn-secondary" onClick={() => setScreen("rules")}>
                {copy.homeRules}
              </button>
              <button className="icon-btn" onClick={() => setScreen("settings")} aria-label={copy.settingsTitle}>
                <GearIcon />
              </button>
            </div>
          </div>
        </section>
      )}

      {screen === "settings" && (
        <section className="screen">
          <div className="topbar">
            <button className="icon-btn" onClick={() => setScreen("home")} aria-label={copy.back}>
              ←
            </button>
            <strong>{copy.settingsTitle}</strong>
            <span style={{ width: 46 }} />
          </div>
          <div className="stack" style={{ marginTop: 22 }}>
            <div className="card">
              <div className="toggle">
                <div>
                  <div>{copy.spotifyStatus}</div>
                  <div className="hint" style={{ textAlign: "left", margin: "4px 0 0" }}>
                    {connected ? copy.connected : copy.disconnected}
                  </div>
                </div>
                <span className={`dot${connected ? "" : " off"}`} />
              </div>
              <div className="stack" style={{ marginTop: 14 }}>
                {connected ? (
                  <button
                    className="btn btn-secondary"
                    onClick={() => {
                      disconnectSpotify();
                      setConnected(false);
                    }}
                  >
                    {copy.disconnect}
                  </button>
                ) : (
                  <button className="btn btn-spotify" onClick={() => void beginSpotifyLogin()}>
                    {copy.reconnect}
                  </button>
                )}
              </div>
            </div>
            <button className="card locale-row" onClick={() => setScreen("mode")}>
              <span className="locale-label">{copy.modeTitle}</span>
              <span className="chevron">›</span>
            </button>
            <button
              className="card locale-row"
              onClick={() => changeLang(lang === "tr" ? "en" : "tr")}
            >
              <span className="locale-label">{copy.language}</span>
              <strong>{lang === "tr" ? copy.turkish : copy.english}</strong>
            </button>
            <button className="card locale-row" data-testid="settings-full-rules" onClick={() => openDetailedRules()}>
              <span className="locale-label">{copy.fullRules}</span>
              <span className="chevron" aria-hidden="true">↗</span>
            </button>
            <div className="card">
              <strong>{copy.homeTipsTitle}</strong>
              <p className="hint" style={{ textAlign: "left" }}>
                {copy.homeTip1}
              </p>
              <p className="hint" style={{ textAlign: "left" }}>
                {copy.homeTip2}
              </p>
            </div>
          </div>
        </section>
      )}

      {screen === "scanner" && (
        <section className="screen scanner-screen">
          <div className="topbar">
            <div className="status-pill">
              <span className={`dot${connected || demoMode ? "" : " off"}`} />
              {connected || demoMode ? copy.spotifyPillOn : copy.spotifyPillOff}
            </div>
            <button className="icon-btn" onClick={() => setScreen("home")} aria-label={copy.close}>
              ×
            </button>
          </div>
          <QrScanner
            active={screen === "scanner"}
            onDetected={onDetected}
            torchOn={torchOn}
            onTorchSupport={onTorchSupport}
          />
          <p className="scanner-hint">
            {resolving ? (
              copy.resolving
            ) : lang === "tr" ? (
              <>
                Sıradaki Nakarat kartının
                <br />
                arkasını tara
              </>
            ) : (
              copy.scannerHint
            )}
          </p>
          {error && <div className="error-banner">{error}</div>}
          <div className="flash-wrap">
            <button
              className={`flash-btn${torchOn ? " on" : ""}`}
              onClick={() => setTorchOn((value) => !value)}
              aria-label={copy.torch}
            >
              <FlashIcon />
            </button>
            <span>{copy.torch}</span>
          </div>
        </section>
      )}

      {screen === "player" && (
        <section className="screen player-screen">
          <div className="topbar">
            <button className="icon-btn" onClick={() => leavePlayer("home")} aria-label={copy.close}>
              ×
            </button>
            <div className="status-pill">
              <span className="dot" />
              {playing ? copy.hiddenPlaying : copy.hiddenPaused}
            </div>
            <button
              className="rules-help rules-help-player"
              data-testid="player-rules"
              aria-label={copy.homeRulesLink}
              onClick={() => openDetailedRules()}
            >
              ?
            </button>
          </div>
          <Vinyl spinning={playing} variant="player">
            <button
              className="play-fab"
              onClick={() => void togglePlay()}
              onDoubleClick={() => void restart()}
              aria-label={playing ? copy.pause : copy.play}
            >
              {playing ? (
                <svg viewBox="0 0 24 24" aria-hidden="true">
                  <rect x="6" y="5" width="4.2" height="14" rx="1.2" fill="white" />
                  <rect x="13.8" y="5" width="4.2" height="14" rx="1.2" fill="white" />
                </svg>
              ) : (
                <svg viewBox="0 0 24 24" aria-hidden="true">
                  <path d="M8 5.5v13l11-6.5L8 5.5Z" fill="white" />
                </svg>
              )}
            </button>
          </Vinyl>
          <div className={`eq${playing ? "" : " paused"}`} aria-hidden="true">
            {Array.from({ length: 11 }).map((_, index) => (
              <span key={index} style={{ animationDelay: `${index * 0.08}s`, height: 12 + ((index * 7) % 24) }} />
            ))}
          </div>
          <p className="player-copy">{copy.hiddenGuess}</p>
          <div className="progress">
            <div className="progress-bar">
              <i style={{ width: `${progressPct}%` }} />
              <span className="progress-thumb" style={{ left: `${progressPct}%` }} />
            </div>
            <div className="progress-times">
              <span>{formatTime(progressMs)}</span>
              <span>{durationMs ? formatTime(durationMs) : "--:--"}</span>
            </div>
          </div>
          {error && (
            <div className="error-banner">
              {error}{" "}
              {error === copy.noDevice && (
                <a href="spotify://" style={{ color: "white" }}>
                  {copy.openSpotify}
                </a>
              )}
            </div>
          )}
          <div className="spacer" />
          <button className="btn btn-secondary btn-scan" onClick={() => leavePlayer("scanner")}>
            <ScanIcon />
            {copy.scanNext}
          </button>
        </section>
      )}

      {privacyOpen && (
        <div className="sheet" onClick={() => setPrivacyOpen(false)}>
          <div className="sheet-card" onClick={(event) => event.stopPropagation()}>
            <h2>{copy.privacyTitle}</h2>
            <p>{copy.privacyBody}</p>
            <button className="btn btn-primary" onClick={() => setPrivacyOpen(false)}>
              {copy.close}
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
