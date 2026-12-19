/** A browser stand-in for the engine, loaded only by a dev build.
 *
 * It exists so the UI can be worked on and reviewed without a shell, and so
 * every state (empty, in flight, done, failed) can be seen on demand. Nothing
 * here is reachable from a production bundle: `bridge.ts` imports it behind
 * `import.meta.env.DEV`.
 */

import type { FlitBridge } from "./bridge";
import { baseName } from "./format";
import type {
  Check,
  Device,
  DeviceType,
  Doctor,
  EngineEvent,
  HistoryEntry,
  HistoryItem,
  ItemOutcome,
  MediaPayload,
  NetInterface,
  Offer,
  Offered,
  Peer,
  Settings,
  Share,
  Status,
  TrayEntry,
} from "./types";

const THIS_MACHINE: Status = {
  alias: "quiet heron",
  fingerprint:
    "8d2f5a7c9e1b4d6f8a0c3e5b7d92f4a6c8e0b2d4f6a8c1e3b5d7f9a0c2e4b6d8",
  addr: "192.168.1.18:47821",
  root: "C:\\Users\\rhea\\Flit",
  proto: 1,
  version: "1.0.0",
  discovery: { state: "running" },
};

const PEERS: Peer[] = [
  {
    deviceId: "dev_studio",
    alias: "copper fox",
    fingerprint:
      "3f9a1c74b8e25d06a4c7f13b9e8d2a5c60b4e17f9d3a8c2b5e6f0a9d4c7b1e83",
    deviceType: "desktop",
    addr: "192.168.1.24:47821",
    source: "multicast",
  },
  {
    deviceId: "dev_pixel",
    alias: "silk otter",
    fingerprint:
      "b71c4e9f2a6d8305c1e7b4a9d2f6c8e30a5b1d7f4c9e2a6b8d3f0c5a1e7b9d46",
    deviceType: "phone",
    addr: "192.168.1.31:47821",
    source: "multicast",
  },
  {
    deviceId: "dev_nas",
    alias: "slate otter",
    fingerprint:
      "c2e8b4a7d1f95036e2a8c5b7d9f1a4c60e3b8d2f5a7c9e1b4d6f8a0c3e5b7d92",
    deviceType: "headless",
    addr: "192.168.1.7:47821",
    source: "scan",
  },
];

/** A pinned device that is not on this network right now. It exists so the
 * Pinned section, and the send that dials a saved address, can be reviewed
 * without a second machine. */
const OFFLINE: Device = {
  fingerprint:
    "9d4e7a1c5b8f2036d9a6c4e8b1f5a7d30c2e9b6d4f8a1c5e7b3d0f2a6c9e4b71",
  alias: "linen wren",
  lastAddr: "192.168.1.44:47821",
  addr: "192.168.1.44:47821",
  deviceId: null,
  deviceType: "laptop",
  source: null,
  online: false,
  pinned: true,
  trusted: false,
};

const DEFAULT_SETTINGS: Settings = {
  version: 1,
  deviceType: "desktop",
  receiveDir: null,
  controlPort: 47821,
  discoveryPort: 47820,
  discovery: true,
  notifications: true,
  autostart: false,
  keepRunning: true,
  updates: true,
};

const FILES: Record<string, { bytes: number; files: number; isDir: boolean }> = {
  "C:/Users/rhea/Pictures/Q3 handover": {
    bytes: 186_400_000,
    files: 14,
    isDir: true,
  },
  "C:/Users/rhea/Pictures/Q3 handover/floorplan.pdf": {
    bytes: 2_480_000,
    files: 1,
    isDir: false,
  },
  "C:/Users/rhea/Music/session-raw.wav": {
    bytes: 412_000_000,
    files: 1,
    isDir: false,
  },
  "C:/Users/rhea/Desktop/handover-notes.md": {
    bytes: 8_900,
    files: 1,
    isDir: false,
  },
};

const INTERFACES: NetInterface[] = [
  { name: "Wi-Fi", addr: "192.168.1.18/24", loopback: false, up: true },
  { name: "Ethernet", addr: "10.0.2.15/24", loopback: false, up: true },
  { name: "Loopback", addr: "127.0.0.1/8", loopback: true, up: true },
];

const CHECKS: Check[] = [
  {
    id: "listen",
    name: "Receiving",
    state: "ok",
    detail: "Listening on all interfaces, port 47821.",
    sub: "A sender that knows this device's fingerprint can reach it now.",
    value: "0.0.0.0:47821",
  },
  {
    id: "discovery",
    name: "Multicast discovery",
    state: "ok",
    detail: "Announcing on 239.255.70.70:47844 every 2 s.",
    sub: "3 devices answered within the last minute.",
    value: "running",
  },
  {
    id: "folder",
    name: "Receive folder",
    state: "ok",
    detail: "Writable, 214 GB free.",
    sub: "Files are verified in .flit/parts and only then given their real name.",
    value: "C:\\Users\\rhea\\Flit",
  },
  {
    id: "firewall",
    name: "Firewall",
    state: "unknown",
    detail: "Not checked by this build.",
    sub: "The installer adds the rule. If a peer cannot connect, allow Flit on private networks.",
    value: null,
  },
];

const RECEIVED_TEXT_LINK =
  "https://example.com/q3-handover\n\nFloor plans, the shoot schedule and the vendor contacts are all in this folder. The gate code is 4471 — don't put it in the shared doc.";

const RECEIVED_TEXT_NOTES =
  "West entrance moves 2 m east.\n\n- Keep the ramp clear\n- Revised drawings by Thursday\n- Ask Rhea about the gate key";

/** Bytes a receiver would verify for text: its UTF-8 length. */
function textBytes(text: string): number {
  return new TextEncoder().encode(text).length;
}

/** A stable receipt id shaped like the shell's random hex ids. */
function receiptId(seed: string, salt: number): string {
  let hash = (2166136261 ^ salt) >>> 0;
  for (const ch of seed) {
    hash ^= ch.codePointAt(0) ?? 0;
    hash = Math.imul(hash, 16777619) >>> 0;
  }
  let second = Math.imul(hash ^ 0x9e3779b9, 2654435761) >>> 0;
  second = (second ^ (second >>> 13)) >>> 0;
  return (
    hash.toString(16).padStart(8, "0") +
    second.toString(16).padStart(8, "0")
  );
}

/** The text body a simulated offer carries. The real manifest includes the
 * text; the demo offer only names the item, so it supplies a stand-in. */
function demoOfferText(item: Offered): string {
  return item.name === "handover-link.txt"
    ? "https://example.com/q3-handover"
    : `This note arrived as text (${item.name}).`;
}

/** A stand-in image for demo media rows: the real shell reads bytes from disk,
 * the browser has none, so it draws a labelled plate instead. */
function demoMedia(name: string): MediaPayload {
  let hash = 0;
  for (const ch of name) {
    hash = (Math.imul(hash, 31) + (ch.codePointAt(0) ?? 0)) >>> 0;
  }
  const hueA = hash % 360;
  const hueB = (hueA + 48) % 360;
  const safe = name.replace(/[<>&"]/g, "");
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="800" viewBox="0 0 1280 800"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="hsl(${hueA} 32% 28%)"/><stop offset="1" stop-color="hsl(${hueB} 38% 54%)"/></linearGradient></defs><rect width="1280" height="800" fill="url(#g)"/><circle cx="1010" cy="190" r="120" fill="rgba(255,255,255,0.16)"/><circle cx="190" cy="640" r="170" fill="rgba(0,0,0,0.14)"/><text x="64" y="720" font-family="system-ui, sans-serif" font-size="40" fill="rgba(255,255,255,0.92)">${safe}</text></svg>`;
  return {
    mime: "image/svg+xml",
    data: `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`,
  };
}

function seedHistory(): HistoryEntry[] {
  const now = Date.now();
  const atSaved = now - 12 * 60_000;
  const atText = now - 5 * 60_000;
  const atMixed = now - 55 * 60_000;
  const atShoot = now - 3 * 60 * 60_000;
  const atFolder = now - 26 * 60 * 60_000;
  const atFailed = now - 8 * 24 * 60 * 60_000;

  const linkBytes = textBytes(RECEIVED_TEXT_LINK);
  const notesBytes = textBytes(RECEIVED_TEXT_NOTES);

  const mixedPaths = [
    "C:/Users/rhea/Downloads/Flit/site visit/plan-a.jpg",
    "C:/Users/rhea/Downloads/Flit/site visit/plan-b.jpg",
    "C:/Users/rhea/Downloads/Flit/site visit/walkthrough.mp4",
  ];
  const mixedBytes = 3_100_000 + 2_400_000 + 8_200_000 + notesBytes;
  const mixedItems: HistoryItem[] = [
    {
      kind: "file",
      name: "site visit/plan-a.jpg",
      text: null,
      sender: PEERS[0].alias,
      at: atMixed,
      bytes: 3_100_000,
      path: mixedPaths[0],
      id: "site visit/plan-a.jpg",
    },
    {
      kind: "file",
      name: "site visit/plan-b.jpg",
      text: null,
      sender: PEERS[0].alias,
      at: atMixed,
      bytes: 2_400_000,
      path: mixedPaths[1],
      id: "site visit/plan-b.jpg",
    },
    {
      kind: "file",
      name: "site visit/walkthrough.mp4",
      text: null,
      sender: PEERS[0].alias,
      at: atMixed,
      bytes: 8_200_000,
      path: mixedPaths[2],
      id: "site visit/walkthrough.mp4",
    },
    {
      kind: "text",
      name: "meeting-notes.txt",
      text: RECEIVED_TEXT_NOTES,
      sender: PEERS[0].alias,
      at: atMixed,
      bytes: notesBytes,
      path: null,
      id: receiptId("meeting-notes.txt", Math.floor(atMixed / 1000)),
    },
  ];

  const shootPaths = [
    "C:/Users/rhea/Downloads/Flit/studio shoot/one.jpg",
    "C:/Users/rhea/Downloads/Flit/studio shoot/two.jpg",
    "C:/Users/rhea/Downloads/Flit/studio shoot/three.jpg",
    "C:/Users/rhea/Downloads/Flit/studio shoot/four.jpg",
  ];
  const shootItems: HistoryItem[] = shootPaths.map((path, index) => ({
    kind: "file",
    name: `studio shoot/${["one", "two", "three", "four"][index]}.jpg`,
    text: null,
    sender: "Rhea – Pixel 9",
    at: atShoot,
    bytes: 6_600_000,
    path,
    id: `studio shoot/${["one", "two", "three", "four"][index]}.jpg`,
  }));

  const rows: HistoryEntry[] = [
    {
      at: atText,
      direction: "received",
      peer: "Rhea – Pixel 9",
      fingerprint: PEERS[1].fingerprint,
      addr: "",
      files: 0,
      bytes: linkBytes,
      ms: 0,
      ok: true,
      error: null,
      paths: [],
      items: [
        {
          kind: "text",
          name: "handover-link.txt",
          text: RECEIVED_TEXT_LINK,
          sender: "Rhea – Pixel 9",
          at: atText,
          bytes: linkBytes,
          path: null,
          id: receiptId("handover-link.txt", Math.floor(atText / 1000)),
        },
      ],
    },
    {
      at: atSaved,
      direction: "sent",
      peer: PEERS[0].alias,
      fingerprint: PEERS[0].fingerprint,
      addr: PEERS[0].addr,
      files: 1,
      bytes: 412_000_000,
      ms: 7_400,
      ok: true,
      error: null,
      paths: ["C:/Users/rhea/Music/session-raw.wav"],
      items: [
        {
          kind: "file",
          name: "session-raw.wav",
          text: null,
          sender: null,
          at: atSaved,
          bytes: 412_000_000,
          path: "C:/Users/rhea/Music/session-raw.wav",
          id: "",
        },
      ],
    },
    {
      at: atMixed,
      direction: "received",
      peer: PEERS[0].alias,
      fingerprint: PEERS[0].fingerprint,
      addr: "",
      files: 3,
      bytes: mixedBytes,
      ms: 0,
      ok: true,
      error: null,
      paths: mixedPaths,
      items: mixedItems,
    },
    {
      at: atShoot,
      direction: "received",
      peer: "Rhea – Pixel 9",
      fingerprint: PEERS[1].fingerprint,
      addr: "",
      files: 4,
      bytes: 26_400_000,
      ms: 0,
      ok: true,
      error: null,
      paths: shootPaths,
      items: shootItems,
    },
    {
      at: atFolder,
      direction: "sent",
      peer: "Rhea – Pixel 9",
      fingerprint: PEERS[1].fingerprint,
      addr: PEERS[1].addr,
      files: 6,
      bytes: 18_200_000,
      ms: 1_100,
      ok: true,
      error: null,
      paths: ["C:/Users/rhea/Pictures/Q3 handover"],
      items: [
        {
          kind: "file",
          name: "Q3 handover",
          text: null,
          sender: null,
          at: atFolder,
          bytes: 18_200_000,
          path: "C:/Users/rhea/Pictures/Q3 handover",
          id: "",
        },
      ],
    },
    {
      at: atFailed,
      direction: "sent",
      peer: PEERS[2].alias,
      fingerprint: PEERS[2].fingerprint,
      addr: PEERS[2].addr,
      files: 1,
      bytes: 2_100_000_000,
      ms: 38_000,
      ok: false,
      error: "the peer stopped answering after 38 s",
      paths: ["C:/Users/rhea/Q3 handover/floorplan.pdf"],
      items: [],
    },
    // The list is newest-first everywhere else, and a seed that is not is a
    // seed that teaches the wrong order to whoever reads the demo.
  ];
  return rows.sort((left, right) => right.at - left.at);
}

/** Timing of a simulated send: quick enough to watch, slow enough to read. */
const TICK_MS = 220;
const DURATION_MS = 6_800;

/** `?demo=lanes` paints a running, a saved and a failed send on load. Design
 * review needs all three states on one screen without waiting for three
 * transfers; a shipped build never loads this file at all. */
function lanesWanted(): boolean {
  if (typeof location === "undefined") return false;
  return new URLSearchParams(location.search).get("demo") === "lanes";
}

/** `?demo=offer` shows the question a device asks before it can send. */
function offerWanted(): boolean {
  if (typeof location === "undefined") return false;
  return new URLSearchParams(location.search).get("demo") === "offer";
}

/** `?demo=share` opens a browser share on load, so its panel can be reviewed
 * without picking files. */
function shareWanted(): boolean {
  if (typeof location === "undefined") return false;
  return new URLSearchParams(location.search).get("demo") === "share";
}

/** `?demo=focus` points at the newest receive the way a toast click would, so
 * the highlight can be reviewed without a notification to click. */
function focusWanted(): boolean {
  if (typeof location === "undefined") return false;
  return new URLSearchParams(location.search).get("demo") === "focus";
}

/** `?demo=update` makes the check find a version, so the one state that only
 * appears after a real release can be reviewed before there is one. */
function updateWanted(): boolean {
  if (typeof location === "undefined") return false;
  return new URLSearchParams(location.search).get("demo") === "update";
}

interface Runner {
  timer: number;
  cancelled: boolean;
}

export function createDemo(): FlitBridge {
  const listeners = new Set<(event: EngineEvent) => void>();
  const peers = new Map(PEERS.map((peer) => [peer.deviceId, peer]));
  const history = seedHistory();
  const runners = new Map<number, Runner>();
  let nextId = 1;
  /** Mirrors the shell's consent policy, so the panel behaves like it will. */
  const policy = { autoAccept: false, trusted: [] as string[] };
  /** Which keys the demo has pinned, by fingerprint. */
  const pinned = new Set<string>([OFFLINE.fingerprint]);
  /** Mirrors `settings.json`; a browser cannot restart, so nothing here does. */
  const settings: Settings = { ...DEFAULT_SETTINGS };
  /** The question on screen, if one is waiting for an answer. */
  let offer: Offer | null = null;
  /** The browser share, as its deadline; the panel reads the time left. */
  let opened: { files: number; deadline: number } | null = null;

  /** How long a demo share answers, matching the engine's ten minutes. */
  const SHARE_LIFETIME = 10 * 60_000;

  // `?demo=share` starts with an address on screen. It is set here, not when
  // the first listener arrives: the window reads the share before it
  // subscribes, exactly as the shell does when it opens onto an active one.
  if (shareWanted()) opened = { files: 4, deadline: Date.now() + SHARE_LIFETIME };

  const readShare = (): Share | null => {
    if (opened === null) return null;
    const left = opened.deadline - Date.now();
    if (left <= 0) {
      opened = null;
      return null;
    }
    return {
      url: "http://192.168.1.18:47822",
      files: opened.files,
      expiresIn: Math.ceil(left / 1000),
    };
  };

  const emit = (event: EngineEvent) => {
    for (const listener of listeners) listener(event);
  };

  /** Drop matching received items from history, the way the shell rewrites a
   * mixed row after one file or text receipt is deleted. */
  const removeReceivedItems = (matches: (item: HistoryItem) => boolean) => {
    for (let index = history.length - 1; index >= 0; index -= 1) {
      const entry = history[index];
      if (entry.direction !== "received") continue;
      const before = entry.items ?? [];
      let removedBytes = 0;
      const leftovers = before.filter((item) => {
        if (!matches(item)) return true;
        removedBytes += item.bytes;
        return false;
      });
      if (leftovers.length === before.length) continue;
      const paths = leftovers
        .filter((item) => item.kind === "file" && item.path !== null)
        .map((item) => item.path as string);
      if (leftovers.length === 0 && paths.length === 0) {
        history.splice(index, 1);
        continue;
      }
      history[index] = {
        ...entry,
        items: leftovers,
        paths,
        files: leftovers.filter((item) => item.kind === "file").length,
        bytes: Math.max(0, entry.bytes - removedBytes),
      };
    }
  };

  /** Remembered and live devices, pinned first, the way the shell builds them. */
  const deviceRows = (): Device[] => {
    const rows: Device[] = [...peers.values()].map((peer) => ({
      fingerprint: peer.fingerprint,
      alias: peer.alias,
      lastAddr: peer.addr,
      addr: peer.addr,
      deviceId: peer.deviceId,
      deviceType: peer.deviceType,
      source: peer.source,
      online: true,
      pinned: pinned.has(peer.fingerprint),
      trusted: policy.trusted.includes(peer.fingerprint),
    }));
    rows.push({
      ...OFFLINE,
      pinned: pinned.has(OFFLINE.fingerprint),
      trusted: policy.trusted.includes(OFFLINE.fingerprint),
    });
    return rows.sort(
      (left, right) =>
        Number(right.pinned) - Number(left.pinned) ||
        left.alias.localeCompare(right.alias),
    );
  };

  const run = (
    id: number,
    peer: Peer,
    label: string,
    paths: string[],
    bytes: number,
    files: number,
    outcomes: ItemOutcome[],
    duration = DURATION_MS,
  ) => {
    const started = Date.now();
    emit({
      kind: "transferStarted",
      id,
      direction: "send",
      phase: "preparing",
      label,
      files,
      bytes,
      peer: peer.addr,
    });

    let previousSent = 0;
    let previousAt = started;

    const runner: Runner = {
      cancelled: false,
      timer: window.setInterval(() => {
        if (runner.cancelled) return;
        const now = Date.now();
        const elapsed = now - started;
        const t = Math.min(1, elapsed / duration);
        // Real transfers slow near the end (small tail items). Easing here is
        // for the reviewer's eye, not a model of the wire.
        const eased = 1 - Math.pow(1 - t, 1.6);
        const sent = Math.round(bytes * eased);
        const seconds = Math.max(0.2, (now - previousAt) / 1000);
        const rateBps = Math.round((sent - previousSent) / seconds);
        previousSent = sent;
        previousAt = now;
        emit({
          kind: "transferProgress",
          id,
          direction: "send",
          phase: "streaming",
          sent,
          total: bytes,
          filesDone: t >= 1 ? files : Math.floor(files * t),
          filesTotal: files,
          rateBps,
        });

        if (t >= 1) {
          window.clearInterval(runner.timer);
          runners.delete(id);
          emit({ kind: "transferFinished", id, items: outcomes, ms: duration });
          const at = Date.now();
          const rowFiles = outcomes.every((item) => item.path === "") ? 0 : files;
          history.unshift({
            at,
            direction: "sent",
            peer: peer.alias,
            fingerprint: peer.fingerprint,
            addr: peer.addr,
            files: rowFiles,
            bytes,
            ms: duration,
            ok: true,
            error: null,
            paths,
            items: outcomes.map((item) => ({
              kind: item.path === "" ? "text" : "file",
              name: item.name,
              text: null,
              sender: null,
              at,
              bytes: item.bytes,
              path: item.path === "" ? null : item.path,
              id: "",
            })),
          });
        }
      }, TICK_MS),
    };
    runners.set(id, runner);
    return id;
  };

  /** The arrival an accepted offer becomes: the same lane, from the other
   * end. It is slower than the real thing only because it is watchable. */
  const receive = (waiting: Offer) => {
    const started = Date.now();
    const duration = 3_400;
    const files = waiting.items.length;
    emit({
      kind: "transferStarted",
      id: waiting.id,
      direction: "receive",
      phase: "waiting",
      label: waiting.sender,
      files,
      bytes: waiting.bytes,
      peer: waiting.sender,
    });

    let previousSent = 0;
    let previousAt = started;

    const timer = window.setInterval(() => {
      const now = Date.now();
      const t = Math.min(1, (now - started) / duration);
      if (t >= 1) {
        window.clearInterval(timer);
        const at = now;
        const items: HistoryItem[] = waiting.items.map((item) => {
          if (item.text) {
            return {
              kind: "text",
              name: item.name,
              text: demoOfferText(item),
              sender: waiting.sender,
              at,
              bytes: item.bytes,
              path: null,
              id: receiptId(item.name, Math.floor(at / 1000)),
            };
          }
          const path = `C:/Users/rhea/Downloads/Flit/${item.name}`;
          return {
            kind: "file",
            name: item.name,
            text: null,
            sender: waiting.sender,
            at,
            bytes: item.bytes,
            path,
            id: item.name,
          };
        });
        const paths = items
          .filter((item) => item.path !== null)
          .map((item) => item.path as string);
        const entry: HistoryEntry = {
          at,
          direction: "received",
          peer: waiting.sender,
          fingerprint: waiting.fingerprint,
          addr: "",
          files: items.filter((item) => item.kind === "file").length,
          bytes: waiting.bytes,
          ms: duration,
          ok: true,
          error: null,
          paths,
          items,
        };
        history.unshift(entry);
        emit({ kind: "received", id: waiting.id, entry });
        return;
      }
      const eased = 1 - Math.pow(1 - t, 1.6);
      const sent = Math.round(waiting.bytes * eased);
      const seconds = Math.max(0.2, (now - previousAt) / 1000);
      const rateBps = Math.round((sent - previousSent) / seconds);
      previousSent = sent;
      previousAt = now;
      emit({
        kind: "transferProgress",
        id: waiting.id,
        direction: "receive",
        phase: "streaming",
        sent,
        total: waiting.bytes,
        filesDone: Math.floor(files * t),
        filesTotal: files,
        rateBps,
      });
    }, TICK_MS);
  };

  /** The outcomes a file send ends with, one per path. */
  const fileOutcomes = (paths: string[], bytes: number): ItemOutcome[] =>
    paths.map((path) => ({
      path,
      name: baseName(path),
      savedAs: baseName(path),
      bytes: Math.round(bytes / paths.length),
      error: null,
    }));

  const describe = (paths: string[]) =>
    paths.map((path) => {
      const known = FILES[path];
      return {
        path,
        name: baseName(path),
        isDir: known?.isDir ?? false,
        files: known?.files ?? 1,
        bytes: known?.bytes ?? 1_240_000,
      };
    });

  // The three lane states, painted once the UI is listening.
  const seedLanes = () => {
    emit({
      kind: "transferStarted",
      id: 902,
      direction: "send",
      phase: "preparing",
      label: "session-raw.wav",
      files: 1,
      bytes: 412_000_000,
      peer: PEERS[0].addr,
    });
    emit({
      kind: "transferProgress",
      id: 902,
      direction: "send",
      phase: "streaming",
      sent: 188_400_000,
      total: 412_000_000,
      filesDone: 0,
      filesTotal: 1,
      rateBps: 62_400_000,
    });

    emit({
      kind: "transferStarted",
      id: 903,
      direction: "send",
      phase: "preparing",
      label: "floorplan.pdf",
      files: 1,
      bytes: 2_100_000_000,
      peer: PEERS[2].addr,
    });
    emit({
      kind: "transferProgress",
      id: 903,
      direction: "send",
      phase: "streaming",
      sent: 41_000_000,
      total: 2_100_000_000,
      filesDone: 0,
      filesTotal: 1,
      rateBps: 4_800_000,
    });
    emit({
      kind: "transferFailed",
      id: 903,
      reason: "the peer stopped answering after 38 s",
    });

    emit({
      kind: "transferStarted",
      id: 904,
      direction: "send",
      phase: "preparing",
      label: "Q3 handover",
      files: 14,
      bytes: 186_400_000,
      peer: PEERS[1].addr,
    });
    window.setTimeout(() => {
      emit({
        kind: "transferProgress",
        id: 904,
        direction: "send",
        phase: "finishing",
        sent: 186_400_000,
        total: 186_400_000,
        filesDone: 14,
        filesTotal: 14,
        rateBps: 30_000_000,
      });
      emit({
        kind: "transferFinished",
        id: 904,
        ms: 3_400,
        items: Array.from({ length: 14 }, (_, index) => ({
          path: `C:/Users/rhea/Pictures/Q3 handover/file-${index + 1}.jpg`,
          name: `Q3 handover/file-${index + 1}.jpg`,
          savedAs: `Q3 handover/file-${index + 1}.jpg`,
          bytes: 13_300_000,
          error: null,
        })),
      });
    }, 1_500);
  };

  let seeded = !lanesWanted();

  /** The peer a typed address stands for. A known address keeps its name; a
   * new one is labelled by what was typed and the key it was given. */
  const manualTarget = (addr: string, fingerprint: string): Peer =>
    [...peers.values()].find((entry) => entry.addr === addr) ?? {
      deviceId: "manual",
      alias: addr,
      fingerprint,
      deviceType: "desktop",
      addr,
      source: "manual",
    };

  return {
    demo: true,

    async status() {
      return THIS_MACHINE;
    },

    async openReceiveFolder() {
      // A browser has no file manager. The demo says nothing rather than
      // pretending a window opened.
    },

    async setReceiveFolder(path: string) {
      // A browser cannot restart the shell, so it never claims to. The row
      // updates and the next review sees the new folder.
      THIS_MACHINE.root = path;
      return { path, restarting: false };
    },

    async rename(name: string) {
      const clean = name.trim().split(/\s+/).join(" ");
      if (clean.length === 0 || clean.length > 32) {
        throw new Error("A name has to be 1 to 32 characters.");
      }
      THIS_MACHINE.alias = clean;
      return clean;
    },

    async peers() {
      return [...peers.values()];
    },

    async lookAround() {
      return [...peers.values()];
    },

    async devices() {
      return deviceRows();
    },

    async pinDevice(device: Device, want: boolean) {
      if (want) pinned.add(device.fingerprint);
      else pinned.delete(device.fingerprint);
    },

    async trustDevice(device: Device, want: boolean) {
      const at = policy.trusted.indexOf(device.fingerprint);
      if (want && at < 0) policy.trusted.push(device.fingerprint);
      if (!want && at >= 0) policy.trusted.splice(at, 1);
    },

    async forgetDevice(fingerprint: string) {
      // The shell refuses while a device is still pinned or trusted; the demo
      // is only reachable after both switches are off, so it just forgets.
      pinned.delete(fingerprint);
      const at = policy.trusted.indexOf(fingerprint);
      if (at >= 0) policy.trusted.splice(at, 1);
    },

    async settings() {
      return { ...settings };
    },

    async setDeviceType(kind: DeviceType) {
      settings.deviceType = kind;
      return { restarting: false };
    },

    async setDiscovery(enabled: boolean) {
      settings.discovery = enabled;
      THIS_MACHINE.discovery = enabled ? { state: "running" } : { state: "off" };
      return { restarting: false };
    },

    async setPorts(control: number, discovery: number) {
      settings.controlPort = control;
      settings.discoveryPort = discovery;
      return { restarting: false };
    },

    async history() {
      return [...history];
    },

    async clearHistory() {
      history.length = 0;
    },

    // The browser has no file manager and no default app, so the demo rows
    // still show the buttons and clicking one does nothing visible.
    async openPath() {},

    async revealPath() {},

    async openUrl(url: string) {
      // The browser demo cannot hand off to the OS, so a new tab is the
      // closest thing the dev preview has.
      window.open(url, "_blank", "noopener,noreferrer");
    },

    async readReceivedMedia(path: string): Promise<MediaPayload> {
      const known = history.some(
        (entry) =>
          entry.paths.includes(path) ||
          (entry.items ?? []).some((item) => item.path === path),
      );
      if (!known) throw new Error("That file is no longer there.");
      return demoMedia(baseName(path));
    },

    async saveTextFile(label: string, _text: string): Promise<string | null> {
      // A browser has no save dialog; report where a real save would land.
      const leaf = (baseName(label).trim() || "message").replace(
        /[<>:"|?*\u0000-\u001f]/g,
        "_",
      );
      const name = leaf.toLowerCase().endsWith(".txt") ? leaf : `${leaf}.txt`;
      return `C:/Users/rhea/Downloads/${name}`;
    },

    async deleteReceivedFile(path: string) {
      removeReceivedItems((item) => item.kind === "file" && item.path === path);
    },

    async deleteTextReceipt(id: string) {
      removeReceivedItems((item) => item.kind === "text" && item.id === id);
    },

    async shareReceivedFile(_path: string) {
      opened = { files: 1, deadline: Date.now() + SHARE_LIFETIME };
      return readShare()!;
    },

    async doctor(): Promise<Doctor> {
      return { checks: CHECKS, interfaces: INTERFACES };
    },

    async inspect(paths: string[]): Promise<TrayEntry[]> {
      return describe(paths);
    },

    async sendToPeer(deviceId, paths) {
      const peer = peers.get(deviceId);
      if (!peer) throw new Error(`no nearby device with id ${deviceId}`);
      const entries = describe(paths);
      const bits = entries.reduce((sum, entry) => sum + entry.bytes, 0);
      const files = entries.reduce((sum, entry) => sum + entry.files, 0);
      const id = nextId++;
      return run(
        id,
        peer,
        baseName(paths[0] ?? ""),
        paths,
        bits,
        files,
        fileOutcomes(paths, bits),
      );
    },

    // Text is one item with no bytes on the wire, so the lane is a blink rather
    // than a progress bar — the same shape a real send takes.
    async sendTextToPeer(deviceId, text, name) {
      const peer = peers.get(deviceId);
      if (!peer) throw new Error(`no nearby device with id ${deviceId}`);
      const bytes = new TextEncoder().encode(text).length;
      return run(
        nextId++,
        peer,
        name,
        [],
        bytes,
        1,
        [{ path: "", name, savedAs: name, bytes, error: null }],
        900,
      );
    },

    // Nothing to ask the system for in a browser: a paste is simulated with the
    // link the demo already uses for copy.
    async readClipboard() {
      return "https://example.com/q3-handover";
    },

    async sendToAddress(addr, fingerprint, paths) {
      const target = manualTarget(addr, fingerprint);
      const entries = describe(paths);
      const bits = entries.reduce((sum, entry) => sum + entry.bytes, 0);
      const files = entries.reduce((sum, entry) => sum + entry.files, 0);
      const id = nextId++;
      return run(
        id,
        target,
        baseName(paths[0] ?? ""),
        paths,
        bits,
        files,
        fileOutcomes(paths, bits),
      );
    },

    async sendTextToAddress(addr, fingerprint, text, name) {
      const target = manualTarget(addr, fingerprint);
      const bytes = new TextEncoder().encode(text).length;
      return run(
        nextId++,
        target,
        name,
        [],
        bytes,
        1,
        [{ path: "", name, savedAs: name, bytes, error: null }],
        900,
      );
    },

    async cancel(id) {
      const runner = runners.get(id);
      if (!runner) return false;
      runner.cancelled = true;
      window.clearInterval(runner.timer);
      runners.delete(id);
      emit({ kind: "transferCancelled", id });
      return true;
    },

    async pickFiles() {
      return [
        "C:/Users/rhea/Pictures/Q3 handover",
        "C:/Users/rhea/Desktop/handover-notes.md",
      ];
    },

    async pickFolder() {
      return "C:/Users/rhea/Pictures/Q3 handover";
    },

    async openShare(paths) {
      if (paths.length === 0) throw new Error("Choose at least one file.");
      opened = { files: paths.length, deadline: Date.now() + SHARE_LIFETIME };
      return readShare()!;
    },

    async closeShare() {
      opened = null;
    },

    async share() {
      return readShare();
    },

    async answerOffer(id, accept, remember) {
      const waiting = offer;
      if (waiting === null || waiting.id !== id) return false;
      offer = null;
      if (accept && remember && waiting.fingerprint !== "") {
        policy.trusted = [...new Set([...policy.trusted, waiting.fingerprint])]
          .sort();
      }
      if (accept) receive(waiting);
      emit({
        kind: "offerClosed",
        id,
        outcome: accept ? "accepted" : "declined",
      });
      return true;
    },

    async autoAccept() {
      return policy.autoAccept;
    },

    async setAutoAccept(enabled) {
      policy.autoAccept = enabled;
    },

    async setNotifications(enabled) {
      settings.notifications = enabled;
    },

    async setKeepRunning(enabled) {
      settings.keepRunning = enabled;
    },

    async setUpdates(enabled) {
      settings.updates = enabled;
    },

    /** A browser has no release page to ask, and pretending one exists would
     * make the demo claim a version it cannot install. */
    async checkUpdate() {
      if (!updateWanted()) return null;
      return { version: "1.1.0", current: "1.0.0" };
    },

    async installUpdate() {
      throw new Error("The demo cannot install an update.");
    },

    async trustedDevices() {
      return [...policy.trusted];
    },

    async forgetTrusted(fingerprint) {
      const before = policy.trusted.length;
      policy.trusted = policy.trusted.filter((key) => key !== fingerprint);
      return policy.trusted.length !== before;
    },

    async subscribe(handler) {
      listeners.add(handler);
      if (!seeded) {
        seeded = true;
        window.setTimeout(seedLanes, 120);
      }
      // A share opened for the review is the same object the picker path
      // writes, so the panel and its countdown behave identically.
      if (offerWanted() && offer === null) {
        const items = [
          { name: "Q3 handover/floorplan.pdf", bytes: 2_480_000, text: false },
          { name: "Q3 handover/wall-elevation.png", bytes: 14_200_000, text: false },
          { name: "Q3 handover/site-photo.jpg", bytes: 6_800_000, text: false },
          { name: "Q3 handover/schedule.csv", bytes: 42_000, text: false },
          { name: "Q3 handover/notes.md", bytes: 8_900, text: false },
          { name: "handover-link.txt", bytes: 96, text: true },
        ];
        const waiting: Offer = {
          id: 77,
          sender: PEERS[0].alias,
          fingerprint: PEERS[0].fingerprint,
          items,
          bytes: items.reduce((sum, item) => sum + item.bytes, 0),
        };
        offer = waiting;
        window.setTimeout(
          () =>
            emit({
              kind: "incomingOffer",
              id: waiting.id,
              sender: waiting.sender,
              fingerprint: waiting.fingerprint,
              items: waiting.items,
              bytes: waiting.bytes,
            }),
          900,
        );
      }
      return () => listeners.delete(handler);
    },

    /** A browser has no toasts to click, so nothing ever points anywhere —
     * except in `?demo=focus`, where the click is simulated once. */
    async onOpen(handler) {
      if (!focusWanted()) return () => {};
      const newest = history.find((entry) => entry.direction === "received");
      if (!newest) return () => {};
      const timer = window.setTimeout(
        () => handler({ target: "received", at: newest.at }),
        700,
      );
      return () => window.clearTimeout(timer);
    },

    async onUpdateProgress() {
      return () => {};
    },
  };
}
