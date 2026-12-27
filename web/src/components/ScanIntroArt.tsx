export function ScanIntroArt() {
  return (
    <div className="scan-intro" aria-hidden="true">
      <div className="scan-intro-glow" />
      <span className="corner tl" />
      <span className="corner tr" />
      <span className="corner bl" />
      <span className="corner br" />
      <div className="scan-intro-vinyl">
        <svg viewBox="0 0 220 220">
          <circle cx="110" cy="110" r="104" fill="#14111c" />
          {Array.from({ length: 18 }).map((_, index) => (
            <circle
              key={index}
              cx="110"
              cy="110"
              r={98 - index * 3.6}
              fill="none"
              stroke="rgba(255,255,255,0.05)"
            />
          ))}
          <circle cx="110" cy="110" r="52" fill="none" stroke="#f4a236" strokeWidth="2.4" />
          <circle cx="110" cy="110" r="44" fill="none" stroke="#e63956" strokeWidth="1.6" opacity="0.75" />
          <circle cx="90" cy="94" r="11" fill="none" stroke="#f4a236" strokeWidth="3.2" />
          <circle cx="130" cy="94" r="11" fill="none" stroke="#f4a236" strokeWidth="3.2" />
          <circle cx="90" cy="94" r="4" fill="#e63956" />
          <circle cx="130" cy="94" r="4" fill="#e63956" />
          <rect x="74" y="118" width="24" height="4.5" rx="2" fill="#faf6f0" />
          <rect x="106" y="118" width="16" height="4.5" rx="2" fill="#faf6f0" />
          <rect x="130" y="118" width="20" height="4.5" rx="2" fill="#b3abc4" />
          <rect x="84" y="134" width="18" height="4.5" rx="2" fill="#f4a236" />
          <rect x="110" y="134" width="30" height="4.5" rx="2" fill="#faf6f0" />
        </svg>
      </div>
    </div>
  );
}
