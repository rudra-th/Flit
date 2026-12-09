export type ThemeChoice = "system" | "light" | "dark";

/** The look and the small conveniences the window remembers for itself. These
 * belong to the renderer: writing one never crosses the bridge, because the
 * shell has no opinion about how the window should look. */
export interface Prefs {
  theme: ThemeChoice;
  reduceMotion: boolean;
  askBeforeSending: boolean;
  rememberDevice: boolean;
  openFolderAfterReceive: boolean;
  lastDevice: string | null;
}

export const PREFS_KEY = "flit.prefs.v1";

export const DEFAULT_PREFS: Prefs = {
  theme: "system",
  reduceMotion: false,
  askBeforeSending: false,
  rememberDevice: false,
  openFolderAfterReceive: false,
  lastDevice: null,
};

const THEMES: readonly string[] = ["system", "light", "dark"];

function isTheme(value: unknown): value is ThemeChoice {
  return typeof value === "string" && THEMES.includes(value);
}

function bool(value: unknown, fallback: boolean): boolean {
  return typeof value === "boolean" ? value : fallback;
}

/** The stored preferences, merged over the defaults field by field.
 *
 * A blob that is missing, malformed or from another shape never throws and
 * never reaches the window half-applied: the fields that can be read are
 * read, and the rest fall back. */
export function loadPrefs(): Prefs {
  try {
    const raw = window.localStorage.getItem(PREFS_KEY);
    if (raw === null) return { ...DEFAULT_PREFS };
    const parsed: unknown = JSON.parse(raw);
    if (typeof parsed !== "object" || parsed === null) {
      return { ...DEFAULT_PREFS };
    }
    const stored = parsed as Record<string, unknown>;
    return {
      theme: isTheme(stored.theme) ? stored.theme : DEFAULT_PREFS.theme,
      reduceMotion: bool(stored.reduceMotion, DEFAULT_PREFS.reduceMotion),
      askBeforeSending: bool(
        stored.askBeforeSending,
        DEFAULT_PREFS.askBeforeSending,
      ),
      rememberDevice: bool(stored.rememberDevice, DEFAULT_PREFS.rememberDevice),
      openFolderAfterReceive: bool(
        stored.openFolderAfterReceive,
        DEFAULT_PREFS.openFolderAfterReceive,
      ),
      lastDevice:
        typeof stored.lastDevice === "string" ? stored.lastDevice : null,
    };
  } catch {
    return { ...DEFAULT_PREFS };
  }
}

/** Write the whole object. A window that cannot write, because the quota is
 * full or storage is blocked, still works for this session; the next edit
 * tries again. */
export function savePrefs(prefs: Prefs): void {
  try {
    window.localStorage.setItem(PREFS_KEY, JSON.stringify(prefs));
  } catch {
    // Preferences are a convenience, not state the app depends on.
  }
}

/** Merge one patch into what is stored now and return the result. */
export function updatePrefs(patch: Partial<Prefs>): Prefs {
  const next = { ...loadPrefs(), ...patch };
  savePrefs(next);
  return next;
}
