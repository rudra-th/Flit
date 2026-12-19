/** The one door between the UI and the engine.
 *
 * In the shell every call is a Tauri command; in a plain browser (design
 * review, `npm run dev`) a demo engine stands in, and only when the build is
 * a dev build. A production bundle has no demo code in it at all.
 */

import { invoke } from "@tauri-apps/api/core";
import { listen } from "@tauri-apps/api/event";
import { getCurrentWindow } from "@tauri-apps/api/window";
import { open } from "@tauri-apps/plugin-dialog";

import type {
  Applied,
  Device,
  DeviceType,
  Doctor,
  EngineEvent,
  HistoryEntry,
  MediaPayload,
  OpenTarget,
  Peer,
  Settings,
  SetFolder,
  Share,
  Status,
  TrayEntry,
  UpdateInfo,
  UpdateProgress,
} from "./types";

export interface FlitBridge {
  /** True when this is the browser stand-in, never in a shipped build. */
  readonly demo: boolean;
  status(): Promise<Status>;
  /** Show the receive folder in the system file manager. */
  openReceiveFolder(): Promise<void>;
  /** Choose where received files land. The shell restarts to use a new one. */
  setReceiveFolder(path: string): Promise<SetFolder>;
  /** The stored preferences, including the ports the listener uses. */
  settings(): Promise<Settings>;
  /** Change the announced device class. The shell restarts to announce it. */
  setDeviceType(kind: DeviceType): Promise<Applied>;
  /** Turn discovery on or off. The shell restarts to apply it. */
  setDiscovery(enabled: boolean): Promise<Applied>;
  /** Turn operating-system notifications on or off. Immediate. */
  setNotifications(enabled: boolean): Promise<void>;
  /** Keep Flit running in the tray when the window is closed. Immediate. */
  setKeepRunning(enabled: boolean): Promise<void>;
  /** Turn automatic update checks on or off. Persisted. */
  setUpdates(enabled: boolean): Promise<void>;
  /** Ask the release page whether it has something newer. `null` is "no". */
  checkUpdate(): Promise<UpdateInfo | null>;
  /** Download, verify and install it, then reopen. Does not return. */
  installUpdate(): Promise<void>;
  /** Save both ports at once, so one decision is one restart. */
  setPorts(control: number, discovery: number): Promise<Applied>;
  /** Change the name other devices see. The shell restarts to announce it. */
  rename(name: string): Promise<string>;
  peers(): Promise<Peer[]>;
  /** Scan the local subnets once, then return the devices that answered. */
  lookAround(): Promise<Peer[]>;
  /** Remembered devices and live peers, pinned first. */
  devices(): Promise<Device[]>;
  /** Pin or unpin a device. Pinning creates the record that outlives a restart. */
  pinDevice(device: Device, pinned: boolean): Promise<void>;
  /** Trust or stop trusting a device's key. */
  trustDevice(device: Device, trusted: boolean): Promise<void>;
  /** Remove a record that is neither pinned nor trusted. */
  forgetDevice(fingerprint: string): Promise<void>;
  history(): Promise<HistoryEntry[]>;
  /** Forget every row. The files on disk are untouched. */
  clearHistory(): Promise<void>;
  /** Open a received file with whatever the desktop uses for it. */
  openPath(path: string): Promise<void>;
  /** Show a received file in the system file manager. */
  revealPath(path: string): Promise<void>;
  /** Open a GitHub issue page in the default browser. Only the project's own
   * GitHub URLs are accepted by the shell. */
  openUrl(url: string): Promise<void>;
  /** Read a received photo or video as a data URL the viewer can show. */
  readReceivedMedia(path: string): Promise<MediaPayload>;
  /** Ask where to save a received text as `.txt`. Null when cancelled. */
  saveTextFile(label: string, text: string): Promise<string | null>;
  /** Delete one received file and drop it from history. */
  deleteReceivedFile(path: string): Promise<void>;
  /** Delete one received text receipt and drop it from history. */
  deleteTextReceipt(id: string): Promise<void>;
  /** Share one received file through the read-only browser page. */
  shareReceivedFile(path: string): Promise<Share>;
  doctor(): Promise<Doctor>;
  /** Expand dropped paths into what the tray shows. */
  inspect(paths: string[]): Promise<TrayEntry[]>;
  sendToPeer(deviceId: string, paths: string[]): Promise<number>;
  /** Offer text — a link, a note — as one item. `name` is the offered label
   * kept for older receivers; a new receiver keeps the text in Flit. */
  sendTextToPeer(deviceId: string, text: string, name: string): Promise<number>;
  sendToAddress(addr: string, fingerprint: string, paths: string[]): Promise<number>;
  /** Offer text to a typed address. The fingerprint still has to match. */
  sendTextToAddress(
    addr: string,
    fingerprint: string,
    text: string,
    name: string,
  ): Promise<number>;
  /** Whatever is on the system clipboard, as text. Empty means nothing there. */
  readClipboard(): Promise<string>;
  cancel(id: number): Promise<boolean>;
  pickFiles(title?: string): Promise<string[]>;
  /** One folder, or null when the dialog was dismissed. `inspect` walks it. */
  pickFolder(title?: string): Promise<string | null>;
  /** Offer files to a browser on this network, and return the address. */
  openShare(paths: string[]): Promise<Share>;
  /** Stop the browser share. The address stops answering at once. */
  closeShare(): Promise<void>;
  /** The browser share that is open, if any. `null` once it ended. */
  share(): Promise<Share | null>;
  /** Answer the question a device is asking. False when it already closed. */
  answerOffer(id: number, accept: boolean, remember: boolean): Promise<boolean>;
  autoAccept(): Promise<boolean>;
  setAutoAccept(enabled: boolean): Promise<void>;
  trustedDevices(): Promise<string[]>;
  forgetTrusted(fingerprint: string): Promise<boolean>;
  subscribe(handler: (event: EngineEvent) => void): Promise<() => void>;
  /** Where a clicked notification points. About the window, not a transfer,
   * so it is its own channel rather than a kind of engine event. */
  onOpen(handler: (target: OpenTarget) => void): Promise<() => void>;
  /** How far an update download has got. */
  onUpdateProgress(
    handler: (progress: UpdateProgress) => void,
  ): Promise<() => void>;
}

function inShell(): boolean {
  return typeof window !== "undefined" && "__TAURI_INTERNALS__" in window;
}

/** True when this UI is running inside the desktop shell, false in a browser
 * (design review, `npm run dev`). Window chrome and the picker only exist in
 * the shell. */
export function runningInShell(): boolean {
  return inShell();
}

const shell: FlitBridge = {
  demo: false,
  status: () => invoke<Status>("status"),
  openReceiveFolder: () => invoke<void>("open_receive_folder"),
  setReceiveFolder: (path) => invoke<SetFolder>("set_receive_folder", { path }),
  settings: () => invoke<Settings>("settings"),
  setDeviceType: (kind) => invoke<Applied>("set_device_type", { kind }),
  setDiscovery: (enabled) => invoke<Applied>("set_discovery", { enabled }),
  setPorts: (control, discovery) =>
    invoke<Applied>("set_ports", { control, discovery }),
  rename: (name) => invoke<string>("rename", { name }),
  peers: () => invoke<Peer[]>("peers"),
  lookAround: () => invoke<Peer[]>("look_around"),
  devices: () => invoke<Device[]>("devices"),
  pinDevice: (device, pinned) =>
    invoke<void>("pin_device", {
      fingerprint: device.fingerprint,
      alias: device.alias,
      addr: device.addr,
      pinned,
    }),
  trustDevice: (device, trusted) =>
    invoke<void>("trust_device", {
      fingerprint: device.fingerprint,
      alias: device.alias,
      addr: device.addr,
      trusted,
    }),
  forgetDevice: (fingerprint) =>
    invoke<void>("forget_device", { fingerprint }),
  history: () => invoke<HistoryEntry[]>("history"),
  clearHistory: () => invoke<void>("clear_history"),
  openPath: (path) => invoke<void>("open_path", { path }),
  revealPath: (path) => invoke<void>("reveal_path", { path }),
  openUrl: (url) => invoke<void>("open_url", { url }),
  readReceivedMedia: (path) =>
    invoke<MediaPayload>("read_received_media", { path }),
  saveTextFile: (label, text) =>
    invoke<string | null>("save_text_file", { label, text }),
  deleteReceivedFile: (path) =>
    invoke<void>("delete_received_file", { path }),
  deleteTextReceipt: (id) => invoke<void>("delete_text_receipt", { id }),
  shareReceivedFile: (path) =>
    invoke<Share>("share_received_file", { path }),
  doctor: () => invoke<Doctor>("doctor"),
  inspect: (paths) => invoke<TrayEntry[]>("inspect_paths", { paths }),
  sendToPeer: (deviceId, paths) =>
    invoke<number>("send_to_peer", { deviceId, paths }),
  sendTextToPeer: (deviceId, text, name) =>
    invoke<number>("send_text_to_peer", { deviceId, text, name }),
  sendToAddress: (addr, fingerprint, paths) =>
    invoke<number>("send_to_address", { addr, fingerprint, paths }),
  sendTextToAddress: (addr, fingerprint, text, name) =>
    invoke<number>("send_text_to_address", { addr, fingerprint, text, name }),
  readClipboard: () => invoke<string>("read_clipboard"),
  cancel: (id) => invoke<boolean>("cancel_transfer", { id }),
  openShare: (paths) => invoke<Share>("open_share", { paths }),
  closeShare: () => invoke<void>("close_share"),
  share: () => invoke<Share | null>("share"),
  answerOffer: (id, accept, remember) =>
    invoke<boolean>("answer_offer", { id, accept, remember }),
  autoAccept: () => invoke<boolean>("auto_accept"),
  setAutoAccept: (enabled) => invoke<void>("set_auto_accept", { enabled }),
  setNotifications: (enabled) => invoke<void>("set_notifications", { enabled }),
  setKeepRunning: (enabled) =>
    invoke<void>("set_keep_running", { enabled }),
  setUpdates: (enabled) => invoke<void>("set_updates", { enabled }),
  checkUpdate: () => invoke<UpdateInfo | null>("check_update"),
  installUpdate: () => invoke<void>("install_update"),
  trustedDevices: () => invoke<string[]>("trusted_devices"),
  forgetTrusted: (fingerprint) =>
    invoke<boolean>("forget_trusted", { fingerprint }),
  async pickFiles(title = "Send with Flit") {
    const picked = await open({
      multiple: true,
      title,
    });
    if (picked === null) return [];
    return Array.isArray(picked) ? picked : [picked];
  },
  async pickFolder(title = "Choose a folder to send") {
    const picked = await open({
      directory: true,
      multiple: false,
      title,
    });
    return typeof picked === "string" ? picked : null;
  },
  async subscribe(handler) {
    return listen<EngineEvent>("flit://event", (event) => handler(event.payload));
  },
  async onOpen(handler) {
    return listen<OpenTarget>("flit://open", (event) => handler(event.payload));
  },
  async onUpdateProgress(handler) {
    return listen<UpdateProgress>("flit://update-progress", (event) =>
      handler(event.payload),
    );
  },
};

let cached: Promise<FlitBridge> | null = null;

/** The bridge for this build, resolved once. */
export function getBridge(): Promise<FlitBridge> {
  if (cached === null) {
    cached = (async () => {
      if (inShell()) return shell;
      if (import.meta.env.DEV) {
        const { createDemo } = await import("./demo");
        return createDemo();
      }
      throw new Error(
        "Flit's engine is not reachable: this page must run inside the desktop shell.",
      );
    })();
  }
  return cached;
}

/** Drag state for the drop veil. The shell reports it; a browser has no such
 * event, so the demo path is a no-op. */
export async function watchDrag(
  handler: (event: { type: "over" | "drop" | "leave"; paths?: string[] }) => void,
): Promise<() => void> {
  if (!inShell()) return () => {};
  return getCurrentWindow().onDragDropEvent((event) => {
    const payload = event.payload;
    if (payload.type === "drop") {
      handler({ type: "drop", paths: payload.paths });
    } else if (payload.type === "over" || payload.type === "enter") {
      handler({ type: "over" });
    } else {
      handler({ type: "leave" });
    }
  });
}
