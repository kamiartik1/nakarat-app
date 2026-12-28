import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, expect, it, vi } from "vitest";
import { t } from "../src/lib/i18n";
import { DETAILED_RULES_URL, openDetailedRules } from "../src/lib/rules";

describe("detailed rules", () => {
  it("keeps the rules URL in one constant", () => {
    expect(DETAILED_RULES_URL).toBe("https://nakarat-6317.apps.grok.bot/nasil-oynanir");
  });

  it("uses the shared Turkish and English wording", () => {
    expect(t("tr").readFullRules).toBe("Detaylı kuralları oku");
    expect(t("en").readFullRules).toBe("Read the full rules");
    expect(t("tr").homeRulesLink).toBe("Kurallar");
    expect(t("en").homeRulesLink).toBe("Rules");
    expect(t("tr").fullRules).toBe("Detaylı Kurallar");
    expect(t("en").fullRules).toBe("Full Rules");
  });

  it("opens the rules URL in a new tab", () => {
    const open = vi.fn();
    vi.stubGlobal("window", { open });
    openDetailedRules();
    expect(open).toHaveBeenCalledWith(DETAILED_RULES_URL, "_blank", "noopener");
    vi.unstubAllGlobals();
  });

  it("wires all four entry points to the same opener", () => {
    const source = readFileSync(path.resolve(__dirname, "../src/components/NakaratApp.tsx"), "utf8");
    expect(source).toContain('data-testid="rules-full"');
    expect(source).toContain('data-testid="home-rules-link"');
    expect(source).toContain('data-testid="player-rules"');
    expect(source).toContain('data-testid="settings-full-rules"');
    expect(source.match(/openDetailedRules\(\)/g)?.length).toBe(4);
  });
});
