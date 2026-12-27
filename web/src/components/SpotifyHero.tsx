export function SpotifyHero() {
  return (
    <div className="spotify-hero" aria-hidden="true">
      <div className="spotify-hero-glow" />
      <svg className="float-note n1" viewBox="0 0 72 72" fill="none">
        <path d="M28 52c0 4.4-4 8-9 8s-9-3.6-9-8 4-8 9-8 9 3.6 9 8Z" stroke="#E63956" strokeWidth="3.4" />
        <path d="M28 52V16l28-6v36" stroke="#E63956" strokeWidth="3.4" strokeLinecap="round" />
        <path d="M56 46c0 4.4-4 8-9 8s-9-3.6-9-8 4-8 9-8 9 3.6 9 8Z" stroke="#E63956" strokeWidth="3.4" />
      </svg>
      <svg className="float-note n2" viewBox="0 0 48 64" fill="none">
        <path d="M30 46c0 3.6-3.4 6.5-7.5 6.5S15 49.6 15 46s3.4-6.5 7.5-6.5S30 42.4 30 46Z" stroke="#F4A236" strokeWidth="3.2" />
        <path d="M30 46V12c6.5 1.4 11 5.2 12.5 10.5" stroke="#F4A236" strokeWidth="3.2" strokeLinecap="round" />
      </svg>
      <svg className="float-note n3" viewBox="0 0 48 64" fill="none">
        <path d="M30 46c0 3.6-3.4 6.5-7.5 6.5S15 49.6 15 46s3.4-6.5 7.5-6.5S30 42.4 30 46Z" stroke="#F4A236" strokeWidth="3.2" />
        <path d="M30 46V12c6.5 1.4 11 5.2 12.5 10.5" stroke="#F4A236" strokeWidth="3.2" strokeLinecap="round" />
      </svg>
      <div className="spotify-badge">
        <svg viewBox="0 0 72 72" fill="none">
          <circle cx="36" cy="36" r="32" stroke="#2EC4B6" strokeWidth="3.2" />
          <path d="M20 29c10.5-3.4 22.4-2.6 31.6 2.4" stroke="#2EC4B6" strokeWidth="3.4" strokeLinecap="round" />
          <path d="M22.5 37.2c8.8-2.7 18.6-2 26.2 2" stroke="#2EC4B6" strokeWidth="3.4" strokeLinecap="round" />
          <path d="M25 45.2c7-2 14.6-1.4 20.6 1.6" stroke="#2EC4B6" strokeWidth="3.4" strokeLinecap="round" />
        </svg>
      </div>
      <div className="note-tile">
        <svg viewBox="0 0 48 64" fill="none">
          <path d="M30 46c0 3.6-3.4 6.5-7.5 6.5S15 49.6 15 46s3.4-6.5 7.5-6.5S30 42.4 30 46Z" stroke="#E63956" strokeWidth="3.2" />
          <path d="M30 46V12c6.5 1.4 11 5.2 12.5 10.5" stroke="#F4A236" strokeWidth="3.2" strokeLinecap="round" />
        </svg>
      </div>
    </div>
  );
}
