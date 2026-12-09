import type { ThemeChoice } from "./prefs";

const DARK_QUERY = "(prefers-color-scheme: dark)";

/** The window's chrome colour, kept in step with the ground token. */
const THEME_COLOR = { light: "#E7ECEF", dark: "#080A0C" } as const;

export function resolveTheme(choice: ThemeChoice): "light" | "dark" {
  if (choice !== "system") return choice;
  return window.matchMedia(DARK_QUERY).matches ? "dark" : "light";
}

/** Paint the chosen theme on the document root.
 *
 * Idempotent: applying the same theme twice writes the same value, so the
 * pre-paint script and the React effect can both run without a flash. */
export function applyTheme(choice: ThemeChoice): void {
  const resolved = resolveTheme(choice);
  const root = document.documentElement;
  if (root.dataset.theme !== resolved) root.dataset.theme = resolved;

  const meta = document.querySelector<HTMLMetaElement>(
    'meta[name="theme-color"]',
  );
  const colour = THEME_COLOR[resolved];
  if (meta !== null && meta.content !== colour) meta.content = colour;
}

/** The renderer's own reduced-motion switch, alongside the system one. */
export function applyReduceMotion(on: boolean): void {
  document.documentElement.classList.toggle("reduce-motion", on);
}
