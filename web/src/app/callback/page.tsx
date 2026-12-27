"use client";

import { useEffect, useState } from "react";
import { t } from "@/lib/i18n";
import { exchangeAuthorizationCode } from "@/lib/spotify";
import { getLang, isOnboarded, setAfterAuth } from "@/lib/storage";

export default function CallbackPage() {
  const [message, setMessage] = useState("");

  useEffect(() => {
    const copy = t(getLang());
    setMessage(copy.callbackWorking);
    const params = new URLSearchParams(window.location.search);
    const code = params.get("code");
    const state = params.get("state");
    const error = params.get("error");

    if (error || !code) {
      setMessage(copy.authError);
      return;
    }

    void exchangeAuthorizationCode(code, state)
      .then(() => {
        if (!isOnboarded()) setAfterAuth(true);
        setMessage(copy.callbackDone);
        window.setTimeout(() => {
          window.location.replace("/");
        }, 500);
      })
      .catch(() => {
        setMessage(copy.authError);
      });
  }, []);

  return (
    <div className="app-shell">
      <div className="orb orb-a" />
      <div className="orb orb-b" />
      <section className="screen" style={{ justifyContent: "center" }}>
        <div className="brand-lockup">
          <h1>NAKARAT</h1>
          <div className="brand-bar" />
        </div>
        <p className="lead">{message}</p>
      </section>
    </div>
  );
}
