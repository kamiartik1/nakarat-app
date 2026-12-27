import type { ReactNode } from "react";
import { useId } from "react";

type VinylProps = {
  spinning?: boolean;
  variant?: "label" | "player";
  children?: ReactNode;
};

export function Vinyl({ spinning = false, variant = "label", children }: VinylProps) {
  const uid = useId().replace(/:/g, "");
  const labelId = `vinylLabel-${uid}`;
  const discId = `vinylDisc-${uid}`;

  return (
    <div className={`vinyl-stage${variant === "player" ? " player" : ""}`}>
      <div className="vinyl-glow" />
      <div className={`vinyl${spinning ? " spinning" : ""}`} aria-hidden="true">
        <svg viewBox="0 0 320 320" className="vinyl-svg">
          <defs>
            <radialGradient id={labelId} cx="38%" cy="32%" r="70%">
              <stop offset="0%" stopColor="#ff7a45" />
              <stop offset="48%" stopColor="#e63956" />
              <stop offset="100%" stopColor="#f4a236" />
            </radialGradient>
            <radialGradient id={discId} cx="50%" cy="50%" r="50%">
              <stop offset="0%" stopColor="#1c1826" />
              <stop offset="72%" stopColor="#12101a" />
              <stop offset="100%" stopColor="#0b0911" />
            </radialGradient>
          </defs>
          <circle cx="160" cy="160" r="156" fill={`url(#${discId})`} />
          {Array.from({ length: 32 }).map((_, index) => (
            <circle
              key={index}
              cx="160"
              cy="160"
              r={150 - index * 2.85}
              fill="none"
              stroke={index % 5 === 0 ? "rgba(255,245,230,0.08)" : "rgba(255,255,255,0.035)"}
              strokeWidth="1"
            />
          ))}
          {variant === "player" && (
            <circle cx="160" cy="160" r="154" fill="none" stroke="rgba(244,162,54,0.42)" strokeWidth="2.2" />
          )}
          {variant === "label" && (
            <>
              <circle cx="160" cy="160" r="56" fill={`url(#${labelId})`} />
              <circle cx="160" cy="160" r="56" fill="none" stroke="rgba(14,12,21,0.22)" strokeWidth="5" />
              <text
                x="160"
                y="152"
                textAnchor="middle"
                fill="#fff"
                fontSize="13"
                fontWeight="700"
                letterSpacing="1.6"
                fontFamily="Poppins, sans-serif"
              >
                45 RPM
              </text>
              <circle cx="160" cy="160" r="7.5" fill="#0e0c15" />
              <text
                x="160"
                y="180"
                textAnchor="middle"
                fill="rgba(255,255,255,0.94)"
                fontSize="10.5"
                fontWeight="500"
                fontFamily="Poppins, sans-serif"
              >
                1950–2026
              </text>
            </>
          )}
          {variant === "player" && (
            <>
              <circle cx="160" cy="160" r="64" fill="none" stroke="rgba(244,162,54,0.5)" strokeWidth="1.6" />
              <circle cx="160" cy="160" r="52" fill="#e63956" />
            </>
          )}
        </svg>
      </div>
      {children}
    </div>
  );
}
