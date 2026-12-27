"use client";

import { useEffect, useRef, useState } from "react";
import jsQR from "jsqr";

type QrScannerProps = {
  active: boolean;
  onDetected: (value: string) => void;
  torchOn: boolean;
  onTorchSupport: (supported: boolean) => void;
};

export function QrScanner({ active, onDetected, torchOn, onTorchSupport }: QrScannerProps) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const [hasFrame, setHasFrame] = useState(false);

  useEffect(() => {
    if (!active) return;

    let stream: MediaStream | null = null;
    let raf = 0;
    let stopped = false;
    let locked = false;
    const canvas = document.createElement("canvas");
    const context = canvas.getContext("2d", { willReadFrequently: true });

    async function start() {
      try {
        stream = await navigator.mediaDevices.getUserMedia({
          audio: false,
          video: { facingMode: { ideal: "environment" } },
        });
      } catch {
        onTorchSupport(false);
        return;
      }

      const video = videoRef.current;
      if (!video || stopped) {
        stream.getTracks().forEach((track) => track.stop());
        return;
      }

      video.srcObject = stream;
      video.setAttribute("playsinline", "true");
      video.muted = true;
      await video.play().catch(() => undefined);

      const track = stream.getVideoTracks()[0];
      const capabilities = track?.getCapabilities?.() as MediaTrackCapabilities & { torch?: boolean };
      onTorchSupport(Boolean(capabilities?.torch));

      const tick = () => {
        if (stopped || !videoRef.current || !context) return;
        const current = videoRef.current;
        if (current.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA && current.videoWidth > 0) {
          canvas.width = current.videoWidth;
          canvas.height = current.videoHeight;
          context.drawImage(current, 0, 0, canvas.width, canvas.height);
          const image = context.getImageData(0, 0, canvas.width, canvas.height);
          const result = jsQR(image.data, image.width, image.height, {
            inversionAttempts: "attemptBoth",
          });
          setHasFrame(true);
          if (result?.data && !locked) {
            locked = true;
            onDetected(result.data);
          }
        }
        raf = window.requestAnimationFrame(tick);
      };

      raf = window.requestAnimationFrame(tick);
    }

    void start();

    return () => {
      stopped = true;
      window.cancelAnimationFrame(raf);
      const video = videoRef.current;
      if (video) {
        video.pause();
        video.srcObject = null;
      }
      stream?.getTracks().forEach((track) => track.stop());
      setHasFrame(false);
    };
  }, [active, onDetected, onTorchSupport]);

  useEffect(() => {
    const video = videoRef.current;
    const stream = video?.srcObject;
    if (!(stream instanceof MediaStream)) return;
    const track = stream.getVideoTracks()[0];
    if (!track) return;
    track
      .applyConstraints({ advanced: [{ torch: torchOn } as MediaTrackConstraintSet] })
      .catch(() => undefined);
  }, [torchOn]);

  return (
    <>
      <video
        ref={videoRef}
        className="scanner-video"
        playsInline
        muted
        autoPlay
        style={{ opacity: hasFrame ? 1 : 0 }}
      />
      <div className="scanner-stage">
        <div className="viewfinder">
          {!hasFrame && (
            <div className="qr-ghost" aria-hidden="true">
              <i />
              <i />
              <i />
              <i />
            </div>
          )}
          <span className="corner tl" />
          <span className="corner tr" />
          <span className="corner bl" />
          <span className="corner br" />
          <span className="scan-line" />
        </div>
      </div>
    </>
  );
}
