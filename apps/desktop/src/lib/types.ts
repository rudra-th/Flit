/** The wire shape between the Rust shell and this UI. Mirrors the DTOs in
 * `src-tauri/src/dto.rs`; a field renamed on one side must be renamed on both,
 * and TypeScript will say so here first. */

export type DeviceType = "desktop" | "laptop" | "phone" | "tablet" | "headless";
export type PeerSource = "multicast" | "scan" | "manual";

/** Which way a transfer is moving, from this computer's point of view. */
export type TransferDirection = "send" | "receive";

/** How far a transfer has actually got. `preparing` and `waiting` are work a
 * byte count cannot show: hashing a large file, or a receiver deciding. */
export type Phase = "preparing" | "waiting" | "streaming" | "finishing";

export interface Peer {
  deviceId: string;
  alias: string;
  fingerprint: string;
  deviceType: DeviceType;
  addr: string;
  source: PeerSource;
}

export type DiscoveryState =
  | { state: "running" }
  | { state: "off" }
  | { state: "unavailable"; reason: string };

export interface Status {
  alias: string;
  fingerprint: string;
  addr: string;
  root: string;
  proto: number;
  version: string;
  discovery: DiscoveryState;
}

/** One folder chosen for received files. `restarting` is false when the folder
 * was already in use, because the shell only restarts for a real change. */
export interface SetFolder {
  path: string;
  restarting: boolean;
}

/** A saved setting was written and a restart will apply it. */
export interface Applied {
  restarting: boolean;
}

/** One device: what this computer remembers, and whether it is here now.
 *
 * A pinned device that is not announcing is still a destination: its row sends
 * to `lastAddr` and the engine refuses any key but `fingerprint`. */
export interface Device {
  fingerprint: string;
  alias: string;
  lastAddr: string;
  addr: string;
  deviceId: string | null;
  deviceType: DeviceType | null;
  source: PeerSource | null;
  online: boolean;
  pinned: boolean;
  trusted: boolean;
}

/** What this computer prefers. Mirrors `Settings` in `src-tauri/src/config.rs`. */
export interface Settings {
  version: number;
  deviceType: DeviceType;
  receiveDir: string | null;
  controlPort: number;
  discoveryPort: number;
  discovery: boolean;
  notifications: boolean;
  autostart: boolean;
  /** Closing the window hides Flit to the tray instead of quitting. */
  keepRunning: boolean;
  updates: boolean;
}

/** Where a clicked notification points.
 *
 * Written by the shell onto the toast, and handed back on the click. It names
 * a place in the window rather than carrying data, because the window already
 * knows everything the toast said. */
export interface OpenTarget {
  target?: "offer" | "received";
  /** The `at` of the row a received toast points at. */
  at?: number;
}

/** A newer version the update server is offering. `null` from the check is
 * "nothing newer", which is an answer, not an error. */
export interface UpdateInfo {
  version: string;
  current: string;
}

/** How far a download has got. `total` is null when the server did not say. */
export interface UpdateProgress {
  downloaded: number;
  total: number | null;
}

/** What the sheet's Updates group is showing.
 *
 * Not a wire shape: `newest` and `found` are answers a check produced, kept on
 * screen long enough to be read. `downloading` carries the last progress event.
 */
export type UpdateState =
  | { state: "idle" }
  | { state: "checking" }
  | { state: "newest" }
  | { state: "found"; info: UpdateInfo }
  | { state: "downloading"; progress: UpdateProgress }
  | { state: "failed"; reason: string };

/** What this computer does when another device asks to send something.
 *
 * Off is the default, and trust is always a fingerprint: a name is a claim, a
 * key is proof. Mirrors `Policy` in `src-tauri/src/state.rs`. */
export interface ReceivingPolicy {
  autoAccept: boolean;
  trusted: string[];
}

export interface ItemOutcome {
  path: string;
  name: string;
  savedAs: string | null;
  bytes: number;
  error: string | null;
}

/** One thing a device wants to send, as the question about it shows it. */
export interface Offered {
  name: string;
  bytes: number;
  /** True when it lands as text handed over in the manifest, not a file. */
  text: boolean;
}

/** A device asking to send something, and waiting for an answer. */
export interface Offer {
  id: number;
  /** The name it claims. Never proof of anything. */
  sender: string;
  /** The key it proved, or empty when it proved none. */
  fingerprint: string;
  items: Offered[];
  bytes: number;
}

/** What one item of a transfer was: a saved file, or first-class text. */
export type HistoryKind = "file" | "text";

/** One item inside a history row. Mirrors `HistoryItem` in `dto.rs`.
 *
 * Text is kept in the hidden inbox, never as a visible file, so a text item
 * has no `path`; its `id` is the receipt id. Files carry their visible path
 * and use their saved name as `id`. */
export interface HistoryItem {
  kind: HistoryKind;
  /** Name offered by the sender (the display label for text). */
  name: string;
  /** Full verified text for a text item; null for files and old rows. */
  text: string | null;
  /** Name the sender announced, when one was recorded. */
  sender: string | null;
  /** When the item landed, in milliseconds since the Unix epoch. */
  at: number;
  /** Payload bytes (UTF-8 bytes for text). */
  bytes: number;
  /** Visible file on disk for a file item; null for text. */
  path: string | null;
  /** Stable identity: hidden receipt id for text, saved name for files. */
  id: string;
}

export interface HistoryEntry {
  at: number;
  /** `sent` rows can be repeated; `received` rows can be opened. */
  direction: "sent" | "received";
  peer: string;
  fingerprint: string;
  addr: string;
  files: number;
  bytes: number;
  ms: number;
  ok: boolean;
  error: string | null;
  paths: string[];
  /** Per-item metadata. The shell fills this in for older rows on load, so
   * rows it returns always carry it; fixtures written before 1.0 may not. */
  items?: HistoryItem[];
}

/** A received photo or video, already encoded as a data URL the webview can
 * display directly. */
export interface MediaPayload {
  mime: string;
  data: string;
}

export interface Check {
  id: string;
  name: string;
  /** `wait` is a check still running; `unknown` is one this build cannot
   * read. They are different answers and must not share a colour. */
  state: "ok" | "bad" | "wait" | "unknown";
  detail: string;
  sub: string | null;
  value: string | null;
}

export interface NetInterface {
  name: string;
  addr: string;
  loopback: boolean;
  up: boolean;
}

export interface Doctor {
  checks: Check[];
  interfaces: NetInterface[];
}

/** A browser share that is open: one address, and how long it answers. */
export interface Share {
  /** The address to read out; it names the port that answered. */
  url: string;
  /** How many files the page lists. */
  files: number;
  /** Seconds left before the share closes on its own. */
  expiresIn: number;
}

export interface TrayEntry {
  path: string;
  name: string;
  isDir: boolean;
  files: number;
  bytes: number;
  /** Set when this row is typed or pasted text rather than a path. `name` is
   * still offered on the wire for older receivers; a new receiver keeps the
   * text in its hidden inbox without creating a visible file. Absent for files
   * and folders. */
  text?: string;
}

export type EngineEvent =
  | { kind: "peerSeen"; peer: Peer }
  | { kind: "peerLost"; deviceId: string }
  | { kind: "discoveryUnavailable"; reason: string }
  | {
      kind: "incomingOffer";
      id: number;
      sender: string;
      fingerprint: string;
      items: Offered[];
      bytes: number;
    }
  | { kind: "offerClosed"; id: number; outcome: "accepted" | "declined" | "timedOut" }
  | {
      kind: "transferStarted";
      id: number;
      direction: TransferDirection;
      phase: Phase;
      label: string;
      files: number;
      bytes: number;
      peer: string;
    }
  | {
      kind: "transferProgress";
      id: number;
      direction: TransferDirection;
      phase: Phase;
      sent: number;
      total: number;
      filesDone: number;
      filesTotal: number;
      /** Smoothed bytes per second, computed by the engine. */
      rateBps: number;
    }
  | {
      kind: "transferFinished";
      id: number;
      items: ItemOutcome[];
      /** How long the transfer itself took, from the receiver's answer. */
      ms: number;
    }
  | { kind: "transferFailed"; id: number; reason: string }
  | { kind: "transferCancelled"; id: number }
  | { kind: "received"; id: number; entry: HistoryEntry };

export interface Transfer {
  id: number;
  peer: string;
  peerAlias: string;
  /** First file or folder name, so the row says what is moving. */
  label: string;
  /** How many more items ride along with it. */
  extra: number;
  files: number;
  bytes: number;
  sent: number;
  total: number;
  filesDone: number;
  state: "running" | "done" | "partial" | "refused" | "failed" | "cancelled";
  reason: string | null;
  startedAt: number;
  endedAt: number | null;
  /** How long the transfer itself took, in milliseconds, once it finished.
   * Measured from the receiver's answer, so a person deciding whether to
   * accept is not counted. Absent for a receive, which has no such clock. */
  tookMs?: number;
  /** Bytes per second, smoothed by the engine. Zero until two samples exist. */
  rate: number;
  /** Which way it is moving. */
  direction: TransferDirection;
  /** What it is doing now. */
  phase: Phase;
}
