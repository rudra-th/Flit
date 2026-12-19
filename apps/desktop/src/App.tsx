import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { getCurrentWindow, ProgressBarStatus } from "@tauri-apps/api/window";

import { DropIcon } from "./components/Icons";
import { AddressDialog, type AddressTarget } from "./components/AddressDialog";
import { IncomingDialog } from "./components/IncomingDialog";
import { MediaViewer } from "./components/MediaViewer";
import { TextViewer } from "./components/TextViewer";
import { TopBar, type View } from "./components/TopBar";
import {
  getBridge,
  runningInShell,
  watchDrag,
  type FlitBridge,
} from "./lib/bridge";
import { baseName, hostPart, percent, bytes } from "./lib/format";
import {
  collectReceivedMedia,
  forgetMedia,
  mediaKindFor,
  type ReceivedMediaItem,
} from "./lib/media";
import { loadPrefs, updatePrefs, type Prefs } from "./lib/prefs";
import { applyReduceMotion, applyTheme } from "./lib/theme";
import type {
  Doctor,
  Device,
  DeviceType,
  EngineEvent,
  HistoryEntry,
  HistoryItem,
  ItemOutcome,
  Offer,
  OpenTarget,
  Peer,
  ReceivingPolicy,
  Settings,
  Share,
  Status,
  Transfer,
  TrayEntry,
  UpdateState,
} from "./lib/types";
import { HistoryView } from "./views/HistoryView";
import { Preferences, type Category } from "./views/Preferences";
import { SendView } from "./views/SendView";

interface Toast {
  text: string;
  tone: "ok" | "bad";
}

/** The question on screen, and whether it has been answered.
 *
 * The same sheet stays up after Accept and becomes the progress for that
 * transfer, so accepting does not make the question vanish and the arrival
 * reappear somewhere else. */
interface Incoming {
  offer: Offer;
  accepted: boolean;
}

/** What the confirmation says before anything leaves the machine: the items,
 * where they are going and how much is moving. */
interface SendSummary {
  items: TrayEntry[];
  destinations: string[];
  bytes: number;
}

/** The receiving policy is two calls on the bridge; read them together so a
 * half-read state is never drawn. */
function readPolicy(live: FlitBridge): Promise<ReceivingPolicy> {
  return Promise.all([live.autoAccept(), live.trustedDevices()]).then(
    ([autoAccept, trusted]) => ({ autoAccept, trusted }),
  );
}

export default function App() {
  const [bridge, setBridge] = useState<FlitBridge | null>(null);
  const [status, setStatus] = useState<Status | null>(null);
  const [peers, setPeers] = useState<Record<string, Peer>>({});
  /** Remembered devices and live peers, pinned first. Rows read this; `peers`
   * is what a send can address right now. */
  const [devices, setDevices] = useState<Device[]>([]);
  const [history, setHistory] = useState<HistoryEntry[]>([]);
  const [doctor, setDoctor] = useState<Doctor | null>(null);
  const [transfers, setTransfers] = useState<Record<number, Transfer>>({});
  const [tray, setTray] = useState<TrayEntry[]>([]);
  const [selected, setSelected] = useState<string[]>([]);
  /** The question "send this?" is up, and what it is asking about. */
  const [confirmingSend, setConfirmingSend] = useState<SendSummary | null>(
    null,
  );
  /** A destination typed in while discovery had nothing to offer. It replaces
   * the selection: one send has one set of targets, chosen one way or another. */
  const [manual, setManual] = useState<AddressTarget | null>(null);
  /** The address form is open. */
  const [askingAddress, setAskingAddress] = useState(false);
  const [view, setView] = useState<View>(viewFromHash);
  /** The page title has scrolled under the bar, so the bar carries it. */
  const [collapsed, setCollapsed] = useState(false);
  /** Which category of Preferences is open, if any. It is not part of the URL:
   * the window is a detail, not a destination. */
  const [sheet, setSheet] = useState<Category | null>(null);
  const [dragging, setDragging] = useState(false);
  const [toast, setToast] = useState<Toast | null>(null);
  /** The sheet on screen: a question, or the progress of the transfer it
   * became once answered. */
  const [incoming, setIncoming] = useState<Incoming | null>(null);
  /** Transfers the stage is showing, oldest first. A finished stage stays
   * until Done rather than disappearing on its own. */
  const [stageIds, setStageIds] = useState<number[]>([]);
  /** A row a notification sent the person to, until it has been shown. */
  const [focusAt, setFocusAt] = useState<number | null>(null);
  /** The received text open in its sheet, if any. */
  const [textView, setTextView] = useState<{
    entry: HistoryEntry;
    item: HistoryItem;
  } | null>(null);
  /** The received photo or video open in the viewer, by path. */
  const [mediaPath, setMediaPath] = useState<string | null>(null);
  const mediaItems = useMemo(() => collectReceivedMedia(history), [history]);
  const mediaIndex =
    mediaPath === null
      ? -1
      : mediaItems.findIndex((item) => item.path === mediaPath);
  /** The browser share whose address is on screen, if one is open. */
  const [share, setShare] = useState<Share | null>(null);
  /** The share picker is being answered; a second click would open another. */
  const [sharing, setSharing] = useState(false);
  /** What this computer does when an offer arrives with nobody deciding. */
  const [policy, setPolicy] = useState<ReceivingPolicy>({
    autoAccept: false,
    trusted: [],
  });
  /** The shell's stored settings: device type, ports, discovery. */
  const [settings, setSettings] = useState<Settings | null>(null);
  /** What the last update check said, and how far a download has got. */
  const [update, setUpdate] = useState<UpdateState>({ state: "idle" });
  /** The renderer's own preferences: theme, motion and the conveniences the
   * window keeps for itself. They never cross the bridge, because the shell
   * has no opinion about how the window looks. */
  const [prefs, setPrefs] = useState(loadPrefs);
  const editPrefs = useCallback((patch: Partial<Prefs>) => {
    setPrefs(updatePrefs(patch));
  }, []);

  useEffect(() => applyTheme(prefs.theme), [prefs.theme]);
  useEffect(() => applyReduceMotion(prefs.reduceMotion), [prefs.reduceMotion]);

  // A viewer whose file disappeared (deleted, or history cleared) closes
  // instead of showing an empty stage.
  useEffect(() => {
    if (mediaPath !== null && mediaIndex < 0) setMediaPath(null);
  }, [mediaPath, mediaIndex]);

  // Follow the OS only while the choice is System. The listener is removed
  // when the choice is fixed, so a system change cannot override the person.
  useEffect(() => {
    if (prefs.theme !== "system") return;
    const media = window.matchMedia("(prefers-color-scheme: dark)");
    const onChange = () => applyTheme("system");
    media.addEventListener("change", onChange);
    return () => media.removeEventListener("change", onChange);
  }, [prefs.theme]);

  // Event handlers run outside React's render, so they read live values from
  // refs instead of from a closure captured at subscribe time.
  const peersRef = useRef(peers);
  peersRef.current = peers;
  const selectedRef = useRef(selected);
  selectedRef.current = selected;
  const manualRef = useRef(manual);
  manualRef.current = manual;
  const trayRef = useRef(tray);
  trayRef.current = tray;
  const prefsRef = useRef(prefs);
  prefsRef.current = prefs;
  const statusRef = useRef(status);
  statusRef.current = status;
  /** The sheet on screen, for the notification handler: a click that lands
   * after the offer closed must say so instead of doing nothing. */
  const incomingRef = useRef(incoming);
  incomingRef.current = incoming;
  const transfersRef = useRef(transfers);
  transfersRef.current = transfers;
  const bridgeRef = useRef<FlitBridge | null>(null);
  bridgeRef.current = bridge;
  const toastTimer = useRef<number | undefined>(undefined);
  /** Bumped whenever a share is written from outside the poller. A poll that
   * started before the change carries the old number, so its answer cannot
   * erase a share that opened while it was in flight. */
  const shareEpoch = useRef(0);
  /** Transfer ids with a cancel in flight, so a second click is not a second
   * request and a failure is reported once. */
  const cancelling = useRef(new Set<number>());
  /** How to start each lane again, by the lane it produced.
   *
   * The tray is empty by the time a send stalls, so Retry cannot read what was
   * being sent from the composer. The plan is recorded when the lane starts:
   * the same files to the same device, or the same address, in a new session.
   * The receiver kept its partial bytes and the open session, so the new send
   * resumes instead of starting over. */
  const retries = useRef(new Map<number, () => Promise<number>>());
  /** How many files ride behind a lane, waiting for its started event.
   *
   * A lane id is returned by the shell as soon as the send is queued, while the
   * event that creates the row travels a separate path to this window. The two
   * can arrive in either order, so the count waits here rather than being
   * dropped by a row that does not exist yet. */
  const pendingExtra = useRef(new Map<number, number>());
  /** Discovery is already known to be blocked; the warning is for the
   * transition, not for every repeat of the event. */
  const discoveryDown = useRef(false);

  const say = useCallback((text: string, tone: Toast["tone"] = "ok") => {
    setToast({ text, tone });
    window.clearTimeout(toastTimer.current);
    toastTimer.current = window.setTimeout(() => setToast(null), 4600);
  }, []);

  /** Stable media loader for the viewer and list thumbnails: the shell is read
   * through the ref, so the callback never changes and effects do not re-run. */
  const loadReceivedMedia = useCallback((path: string) => {
    const live = bridgeRef.current;
    return live
      ? live.readReceivedMedia(path)
      : Promise.reject(new Error("Flit is still starting."));
  }, []);

  const cancelSend = useCallback(
    (id: number) => {
      const live = bridgeRef.current;
      if (!live || cancelling.current.has(id)) return;
      cancelling.current.add(id);
      void live
        .cancel(id)
        .catch(() => {
          say(
            "That send could not be cancelled. It may have already finished.",
            "bad",
          );
        })
        .finally(() => {
          cancelling.current.delete(id);
        });
    },
    [say],
  );

  // The view lives in the hash: the tray can open straight onto History, and
  // a screenshot of one screen is a URL instead of a clicked path.
  const go = useCallback((next: View) => {
    setView(next);
    setSheet(null);
    const hash = `#${next}`;
    if (window.location.hash !== hash) window.location.hash = hash;
  }, []);

  const contentRef = useRef<HTMLElement>(null);

  // A page starts at its title. Leaving the scroll where the last page ended
  // would drop a person halfway down a list they have not read, and the bar
  // would start collapsed over a heading that was never seen.
  useEffect(() => {
    setCollapsed(false);
    contentRef.current?.scrollTo({ top: 0 });
  }, [view]);

  /**
   * A notification was clicked.
   *
   * The shell has already brought the window forward, so this is only where the
   * click lands: the row that arrived, or the question that is waiting. A toast
   * can outlive what it pointed at, and a click that does nothing is worse than
   * one that says why.
   */
  const openFromNotification = useCallback(
    (target: OpenTarget) => {
      if (target.target === "received" && typeof target.at === "number") {
        go("history");
        setFocusAt(target.at);
        return;
      }
      if (target.target === "offer") {
        const current = incomingRef.current;
        // An accepted sheet is already showing the arrival; a click on its
        // notification only brings the window forward. A question that closed
        // is worth saying so, because the click otherwise does nothing.
        if (current === null) say("That transfer already closed.", "bad");
      }
    },
    [go, say],
  );

  /** Save a new name. The shell restarts to announce it, so the toast is the
   * last thing this window says. */
  const rename = useCallback(
    async (name: string) => {
      const live = bridgeRef.current;
      if (!live) return;
      try {
        const saved = await live.rename(name);
        say(`This device is now ${saved}. Flit is restarting.`, "ok");
      } catch (error) {
        say(describe(error), "bad");
        throw error;
      }
    },
    [say],
  );

  /** Save a new receive folder. The shell restarts to use it, so the toast is
   * the last thing this window says about it. */
  const chooseReceiveFolder = useCallback(async () => {
    const live = bridgeRef.current;
    if (!live) return;
    try {
      const folder = await live.pickFolder("Choose where received files land");
      if (folder === null) return;
      const saved = await live.setReceiveFolder(folder);
      say(
        saved.restarting
          ? "Saved. Flit is restarting to use it."
          : "That folder is already in use.",
      );
    } catch (error) {
      say(describe(error), "bad");
    }
  }, [say]);

  useEffect(() => {
    const onHash = () => setView(viewFromHash());
    window.addEventListener("hashchange", onHash);
    return () => window.removeEventListener("hashchange", onHash);
  }, []);

  const reload = useCallback(async () => {
    const live = bridgeRef.current;
    if (!live) return;
    const [list, devices, sends, checks, receiving, stored] =
      await Promise.all([
        live.peers(),
        live.devices(),
        live.history(),
        live.doctor(),
        readPolicy(live),
        live.settings(),
      ]);
    setPeers(Object.fromEntries(list.map((peer) => [peer.deviceId, peer])));
    setDevices(devices);
    setHistory(sends);
    setDoctor(checks);
    setPolicy(receiving);
    setSettings(stored);
  }, []);

  /** Re-read the device rows after a pin, a trust change or an announce. */
  const refreshDevices = useCallback(async () => {
    const live = bridgeRef.current;
    if (!live) return;
    try {
      setDevices(await live.devices());
    } catch (error) {
      // A row list that cannot be read is not worth a toast over; the next
      // announce tries again.
      console.warn("devices could not be read", error);
    }
  }, []);

  // Multicast is the fast path, and on a network that filters it nobody is
  // listed and the window looks broken. One scan shortly after launch is the
  // fallback the protocol already defines. It is skipped when an announce has
  // already arrived, and the scan has its own budget, so this cannot become a
  // poll.
  const lookedOnStart = useRef(false);
  useEffect(() => {
    if (bridge === null || lookedOnStart.current) return;
    lookedOnStart.current = true;
    const timer = window.setTimeout(() => {
      const live = bridgeRef.current;
      if (live === null || Object.keys(peersRef.current).length > 0) return;
      void live
        .lookAround()
        .then((list) => {
          setPeers(Object.fromEntries(list.map((peer) => [peer.deviceId, peer])));
          return refreshDevices();
        })
        .catch((error) => console.warn("the scan could not run", error));
    }, 3_500);
    return () => window.clearTimeout(timer);
  }, [bridge, refreshDevices]);

  /** A burst of announces becomes one read, not one per device. */
  const deviceRefresh = useRef<number | undefined>(undefined);
  const scheduleDevices = useCallback(() => {
    window.clearTimeout(deviceRefresh.current);
    deviceRefresh.current = window.setTimeout(() => {
      void refreshDevices();
    }, 600);
  }, [refreshDevices]);

  const togglePin = useCallback(
    (device: Device, pinned: boolean) => {
      const live = bridgeRef.current;
      if (!live) return;
      void live
        .pinDevice(device, pinned)
        .then(refreshDevices)
        .catch((error) => say(describe(error), "bad"));
    },
    [refreshDevices, say],
  );

  const toggleTrust = useCallback(
    (device: Device, trusted: boolean) => {
      const live = bridgeRef.current;
      if (!live) return;
      void live
        .trustDevice(device, trusted)
        .then(async () => {
          await refreshDevices();
          setPolicy(await readPolicy(live));
        })
        .catch((error) => say(describe(error), "bad"));
    },
    [refreshDevices, say],
  );

  const chooseDeviceType = useCallback(
    (kind: DeviceType) => {
      const live = bridgeRef.current;
      if (!live) return;
      void live
        .setDeviceType(kind)
        .then((applied) => {
          setSettings((current) =>
            current === null ? current : { ...current, deviceType: kind },
          );
          if (applied.restarting) say("Saved. Flit is restarting to use it.");
        })
        .catch((error) => say(describe(error), "bad"));
    },
    [say],
  );

  const toggleDiscovery = useCallback(
    (enabled: boolean) => {
      const live = bridgeRef.current;
      if (!live) return;
      void live
        .setDiscovery(enabled)
        .then((applied) => {
          setSettings((current) =>
            current === null ? current : { ...current, discovery: enabled },
          );
          if (applied.restarting) say("Saved. Flit is restarting to use it.");
        })
        .catch((error) => say(describe(error), "bad"));
    },
    [say],
  );

  const savePorts = useCallback(
    (control: number, discovery: number) => {
      const live = bridgeRef.current;
      if (!live) return;
      void live
        .setPorts(control, discovery)
        .then((applied) => {
          setSettings((current) =>
            current === null
              ? current
              : { ...current, controlPort: control, discoveryPort: discovery },
          );
          if (applied.restarting) say("Saved. Flit is restarting to use it.");
        })
        .catch((error) => say(describe(error), "bad"));
    },
    [say],
  );

  /**
   * Turn operating-system notifications on or off.
   *
   * Drawn at once and undone if the shell refuses, for the same reason as the
   * switch above: the switch is the only feedback there is.
   */
  const toggleNotifications = useCallback(
    (enabled: boolean) => {
      const live = bridgeRef.current;
      if (!live) return;
      setSettings((current) =>
        current === null ? current : { ...current, notifications: enabled },
      );
      void live.setNotifications(enabled).catch((error) => {
        setSettings((current) =>
          current === null ? current : { ...current, notifications: !enabled },
        );
        say(describe(error), "bad");
      });
    },
    [say],
  );

  /**
   * Ask the release page whether it has something newer.
   *
   * A check in flight is not cancelled by a second press: the button is inert
   * while it runs, and two answers would race each other into the same row.
   */
  const checkForUpdate = useCallback(async () => {
    const live = bridgeRef.current;
    if (!live) return;
    setUpdate((current) => (current.state === "checking" ? current : { state: "checking" }));
    try {
      const info = await live.checkUpdate();
      setUpdate(info === null ? { state: "newest" } : { state: "found", info });
    } catch (error) {
      setUpdate({ state: "failed", reason: describe(error) });
    }
  }, []);

  /**
   * Download and install, then reopen.
   *
   * The shell restarts the app on success, so nothing after the await runs; the
   * catch is what the person sees when it does not.
   */
  const installUpdate = useCallback(async () => {
    const live = bridgeRef.current;
    if (!live) return;
    setUpdate({ state: "downloading", progress: { downloaded: 0, total: null } });
    try {
      await live.installUpdate();
    } catch (error) {
      setUpdate({ state: "failed", reason: describe(error) });
    }
  }, []);

  /**
   * Turn automatic update checks on or off.
   *
   * Turning it on checks at once, because a switch that appears to do nothing
   * is a switch people turn off again.
   */
  const toggleKeepRunning = useCallback(
    (enabled: boolean) => {
      const live = bridgeRef.current;
      if (!live) return;
      setSettings((current) =>
        current === null ? current : { ...current, keepRunning: enabled },
      );
      void live.setKeepRunning(enabled).catch((error) => {
        setSettings((current) =>
          current === null ? current : { ...current, keepRunning: !enabled },
        );
        say(describe(error), "bad");
      });
    },
    [say],
  );

  const toggleUpdates = useCallback(
    (enabled: boolean) => {
      const live = bridgeRef.current;
      if (!live) return;
      setSettings((current) =>
        current === null ? current : { ...current, updates: enabled },
      );
      void live.setUpdates(enabled).catch((error) => {
        setSettings((current) =>
          current === null ? current : { ...current, updates: !enabled },
        );
        say(describe(error), "bad");
      });
      if (enabled) void checkForUpdate();
    },
    [checkForUpdate, say],
  );

  const addPaths = useCallback(
    async (paths: string[]) => {
      const live = bridgeRef.current;
      if (!live || paths.length === 0) return;
      try {
        const entries = await live.inspect(paths);
        setTray((current) => {
          const known = new Set(current.map((entry) => entry.path));
          const added = entries.filter((entry) => !known.has(entry.path));
          return [...current, ...added];
        });
      } catch (error) {
        say(
          `Could not read those paths: ${describe(error)}`,
          "bad",
        );
      }
    },
    [say],
  );

  const addFolder = useCallback(async () => {
    const live = bridgeRef.current;
    if (!live) return;
    try {
      const folder = await live.pickFolder();
      if (folder !== null) await addPaths([folder]);
    } catch (error) {
      say(`Could not read that folder: ${describe(error)}`, "bad");
    }
  }, [addPaths, say]);

  /** Stage a typed or pasted message. The tray holds one, because two would
   * share the same offered label and one would be renamed for no reason a
   * person could explain; a second message replaces the first. The offered
   * label stays on the wire for older receivers; this build's receiver keeps
   * the text in its hidden inbox without creating a visible file. */
  const addText = useCallback((text: string, name = "message.txt") => {
    if (text.trim().length === 0) return;
    const size = new TextEncoder().encode(text).length;
    setTray((current) => [
      ...current.filter((entry) => entry.text === undefined),
      { path: "", name, isDir: false, files: 1, bytes: size, text },
    ]);
  }, []);

  const addClipboard = useCallback(async () => {
    const live = bridgeRef.current;
    if (!live) return;
    let text: string;
    try {
      text = await live.readClipboard();
    } catch (error) {
      say(describe(error), "bad");
      return;
    }
    // Whitespace decides whether there is anything to send; the payload itself
    // is handed over exactly as it was copied.
    if (text.trim().length === 0) {
      say("Your clipboard is empty.", "bad");
      return;
    }
    addText(text, "clipboard.txt");
  }, [addText, say]);

  /**
   * Pick files and hold them at an address a browser can read.
   *
   * The picker is its own act rather than a send of the tray: a browser share
   * is files only (a page of folder links says nothing useful), and starting
   * from the tray would quietly drop whatever else sat there.
   */
  const shareFiles = useCallback(async () => {
    const live = bridgeRef.current;
    if (!live) return;
    setSharing(true);
    try {
      const paths = await live.pickFiles("Share in a browser");
      if (paths.length === 0) return;
      const opened = await live.openShare(paths);
      shareEpoch.current += 1;
      setShare(opened);
    } catch (error) {
      say(describe(error), "bad");
    } finally {
      setSharing(false);
    }
  }, [say]);

  /** Stop the share. The panel goes at once; the address stops answering when
   * the shell says it did, and a failure puts the address back on screen. */
  const stopShare = useCallback(() => {
    const live = bridgeRef.current;
    shareEpoch.current += 1;
    setShare(null);
    if (!live) return;
    void live.closeShare().catch(async (error) => {
      say(describe(error), "bad");
      // The address may still be answering; if it is, it goes back on screen
      // rather than leaving a live capability with no way to stop it.
      const still = await live.share().catch(() => null);
      if (still !== null) {
        shareEpoch.current += 1;
        setShare(still);
      }
    });
  }, [say]);

  // A share ends on its own at ten minutes, and the panel is the only place
  // that says so. Polling while it is open keeps the countdown honest and
  // takes the address down when the engine has already closed it.
  const shareOpen = share !== null;
  useEffect(() => {
    if (!shareOpen) return;
    const timer = window.setInterval(() => {
      const live = bridgeRef.current;
      if (!live) return;
      const epoch = shareEpoch.current;
      void live
        .share()
        .then((current) => {
          if (epoch === shareEpoch.current) setShare(current);
        })
        .catch(() => undefined);
    }, 5_000);
    return () => window.clearInterval(timer);
  }, [shareOpen]);

  const handleEvent = useCallback(
    (event: EngineEvent) => {
      switch (event.kind) {
        case "peerSeen":
          setPeers((current) => ({
            ...current,
            [event.peer.deviceId]: event.peer,
          }));
          scheduleDevices();
          return;

        case "peerLost":
          setPeers((current) => {
            const next = { ...current };
            delete next[event.deviceId];
            return next;
          });
          scheduleDevices();
          return;

        case "discoveryUnavailable":
          setStatus((current) =>
            current === null
              ? current
              : {
                  ...current,
                  discovery: { state: "unavailable", reason: event.reason },
                },
          );
          if (!discoveryDown.current) {
            discoveryDown.current = true;
            say(
              "Multicast is blocked on this network. Send by address instead; receiving still works.",
              "bad",
            );
          }
          return;

        case "incomingOffer":
          setIncoming({
            offer: {
              id: event.id,
              sender: event.sender,
              fingerprint: event.fingerprint,
              items: event.items,
              bytes: event.bytes,
            },
            accepted: false,
          });
          return;

        case "offerClosed":
          // Only the question it names, and only while it is still a
          // question: an accepted sheet stays up as the arrival's progress.
          setIncoming((current) =>
            current !== null &&
            current.offer.id === event.id &&
            !current.accepted
              ? null
              : current,
          );
          return;

        case "transferStarted": {
          // A receive names the sender in the event, because its address has no
          // usable port to look up. A send is matched to the peer table so the
          // row shows a name rather than an address.
          const alias =
            event.direction === "receive"
              ? event.label
              : (Object.values(peersRef.current).find(
                  (peer) => peer.addr === event.peer,
                )?.alias ?? hostPart(event.peer));
          const extra = pendingExtra.current.get(event.id) ?? 0;
          pendingExtra.current.delete(event.id);
          setTransfers((current) => ({
            ...current,
            [event.id]: {
              id: event.id,
              peer: event.peer,
              peerAlias: alias,
              label: event.label,
              extra,
              files: event.files,
              bytes: event.bytes,
              sent: 0,
              total: event.bytes,
              filesDone: 0,
              state: "running",
              reason: null,
              startedAt: Date.now(),
              endedAt: null,
              rate: 0,
              direction: event.direction,
              phase: event.phase,
            },
          }));
          // Every transfer belongs on the stage, whichever way it moves. A
          // receive may have been answered through the sheet, and a send was
          // started from the tray; either way the same lane model draws it.
          setStageIds((current) =>
            current.includes(event.id) ? current : [...current, event.id],
          );
          return;
        }

        case "transferProgress":
          // The engine smoothed the rate. A second smoothing pass here would
          // drift from the number the other end is showing.
          setTransfers((current) => {
            const transfer = current[event.id];
            if (!transfer) return current;
            return {
              ...current,
              [event.id]: {
                ...transfer,
                sent: event.sent,
                total: event.total,
                filesDone: event.filesDone,
                phase: event.phase,
                rate: event.rateBps,
                // A resumed transfer is running again. Leaving the old
                // failure in place would draw a moving bar under "Failed".
                state: "running",
                reason: null,
                endedAt: null,
                // A resumed transfer runs a fresh clock; the engine reports a
                // new one when it finishes again.
                tookMs: undefined,
              },
            };
          });
          return;

        case "transferFinished": {
          // A finished send has nothing left to retry.
          retries.current.delete(event.id);
          const refused = event.items.filter((item) => item.error !== null);
          const saved = event.items.filter((item) => item.error === null);
          const savedBytes = saved.reduce((sum, item) => sum + item.bytes, 0);
          // A lane is done only when every item is. A batch the receiver
          // partly refused is a partial save, and "Saved" over it is the one
          // thing this row must never say.
          const outcome =
            refused.length === 0
              ? "done"
              : saved.length === 0
                ? "refused"
                : "partial";
          setTransfers((current) => {
            const transfer = current[event.id];
            if (!transfer) return current;
            return {
              ...current,
              [event.id]: {
                ...transfer,
                state: outcome,
                sent: outcome === "done" ? transfer.total : savedBytes,
                filesDone: outcome === "done" ? transfer.files : saved.length,
                phase: "finishing",
                endedAt: Date.now(),
                // The engine's clock starts at the receiver's answer, so the
                // wait on a consent sheet is not part of the reported time.
                tookMs: event.ms,
              },
            };
          });
          if (refused.length === 0) {
            say(savedNote(event.items));
          } else if (refused.length === event.items.length) {
            say(
              `Nothing was accepted. ${refused[0].error ?? "The receiver refused every item."}`,
              "bad",
            );
          } else {
            say(
              `The receiver refused ${refused.length} of ${event.items.length} items: ${
                refused[0].error ?? "the receiver said no"
              }`,
              "bad",
            );
          }
          if (
            transfersRef.current[event.id]?.direction === "receive" &&
            prefsRef.current.openFolderAfterReceive
          ) {
            void bridgeRef.current
              ?.openReceiveFolder()
              .catch(() => undefined);
          }
          void reload();
          return;
        }

        case "transferFailed":
          setTransfers((current) => {
            const transfer = current[event.id];
            if (!transfer) return current;
            return {
              ...current,
              [event.id]: {
                ...transfer,
                state: "failed",
                reason: event.reason,
                endedAt: Date.now(),
              },
            };
          });
          // A receive that was being watched in its sheet just stopped. The
          // sheet would otherwise keep a bar at the last byte with nothing
          // saying why; closing it leaves the failed lane, which names the
          // reason and offers the way back to the sender.
          if (
            incomingRef.current?.accepted === true &&
            incomingRef.current.offer.id === event.id
          ) {
            setIncoming(null);
          }
          say(event.reason, "bad");
          void reload();
          return;

        case "transferCancelled":
          retries.current.delete(event.id);
          setTransfers((current) => {
            const transfer = current[event.id];
            if (!transfer) return current;
            return {
              ...current,
              [event.id]: {
                ...transfer,
                state: "cancelled",
                endedAt: Date.now(),
              },
            };
          });
          say("Send cancelled. The receiver dropped its partial bytes.");
          void reload();
          return;

        case "received": {
          // The shell already wrote the row to disk; the window only has to
          // show it. Capped like the file, so a long session cannot grow the
          // list past what a restart would read.
          setHistory((current) => [event.entry, ...current].slice(0, 200));
          // Close the same row progress has been drawing. Without this the
          // stage would sit at 100% and the arrival would be announced twice.
          setTransfers((current) => {
            const transfer = current[event.id];
            if (!transfer) return current;
            return {
              ...current,
              [event.id]: {
                ...transfer,
                state: "done",
                sent: transfer.total,
                filesDone: transfer.files,
                phase: "finishing",
                endedAt: Date.now(),
              },
            };
          });
          return;
        }
      }
    },
    [reload, say],
  );

  useEffect(() => {
    let disposed = false;
    const cleanups: Array<() => void> = [];

    void (async () => {
      try {
        const live = await getBridge();
        if (disposed) return;
        setBridge(live);

        const [me, list, rows, sends, checks, receiving, stored, open] =
          await Promise.all([
            live.status(),
            live.peers(),
            live.devices(),
            live.history(),
            live.doctor(),
            readPolicy(live),
            live.settings(),
            live.share(),
          ]);
        if (disposed) return;

        setStatus(me);
        discoveryDown.current = me.discovery.state === "unavailable";
        setPeers(Object.fromEntries(list.map((peer) => [peer.deviceId, peer])));
        setDevices(rows);
        setHistory(sends);
        setDoctor(checks);
        setPolicy(receiving);
        setSettings(stored);
        setShare(open);

        cleanups.push(await live.subscribe(handleEvent));
        cleanups.push(await live.onOpen(openFromNotification));
        cleanups.push(
          await live.onUpdateProgress((progress) => {
            setUpdate((current) =>
              current.state === "downloading"
                ? { state: "downloading", progress }
                : current,
            );
          }),
        );
        cleanups.push(
          await watchDrag((event) => {
            if (event.type === "drop") {
              setDragging(false);
              if (event.paths && event.paths.length > 0) {
                void addPaths(event.paths);
              }
              return;
            }
            setDragging(event.type === "over");
          }),
        );
      } catch (error) {
        say(describe(error), "bad");
      }
    })();

    return () => {
      disposed = true;
      for (const off of cleanups) off();
    };
  }, [addPaths, handleEvent, openFromNotification, say]);

  /**
   * One check on start, when the person asked for them.
   *
   * Waits for the first frame rather than the first paint: the window should
   * look finished before anything reaches the network, and a check fired
   * before layout can race the material in. Once per session, because a window
   * reopened from the tray is not a new session and a check every time would
   * be a poll.
   *
   * The flag is spent the moment the stored preferences arrive, whether or not
   * checks are on. Turning the switch on later already checks at once, so a
   * second run here would be two requests for one decision. A failed check
   * stays quiet in the bar; the reason is in Preferences, where the switch is.
   */
  const checkedOnStart = useRef(false);
  useEffect(() => {
    if (settings === null || checkedOnStart.current) return;
    checkedOnStart.current = true;
    if (!settings.updates) return;
    // The frame is left to run rather than cancelled with the effect: toggling
    // any other preference inside those 16 ms would otherwise cancel the check
    // that launch had already decided on.
    requestAnimationFrame(() => void checkForUpdate());
  }, [settings, checkForUpdate]);

  const peerList = useMemo(
    () =>
      Object.values(peers).sort((left, right) =>
        left.alias.localeCompare(right.alias),
      ),
    [peers],
  );

  // Progressive disclosure: with one device there is nothing to choose, so
  // choosing it is not a step the user should have to take. A remembered
  // device is chosen first, because that is what remembering is for. A typed
  // address is already the target, so it is left alone.
  useEffect(() => {
    if (manual !== null) return;
    setSelected((current) => {
      const alive = current.filter((id) => peers[id] !== undefined);
      // The same selection must keep its identity, or every announce would
      // re-render the device list for nothing.
      if (alive.length === current.length && alive.length > 0) return current;
      const remembered = prefsRef.current;
      if (remembered.rememberDevice && remembered.lastDevice !== null) {
        const last = peerList.find(
          (peer) =>
            peer.fingerprint.toLowerCase() ===
            remembered.lastDevice?.toLowerCase(),
        );
        if (last !== undefined) return [last.deviceId];
      }
      return peerList.length === 1 ? [peerList[0].deviceId] : alive;
    });
  }, [manual, peerList, peers]);

  // Choice is one mode at a time: a nearby card and a typed address are both
  // "where this goes", and letting them accumulate would make the tray lie
  // about the target.
  const useAddress = useCallback((target: AddressTarget) => {
    setManual(target);
    setSelected([]);
    setAskingAddress(false);
  }, []);

  // Choosing is a toggle, because one send can go to several devices. The
  // last one chosen is also remembered, as a fingerprint: a name is a claim.
  const toggle = useCallback(
    (device: Device) => {
      const id = device.deviceId;
      if (id === null) return;
      setManual(null);
      const had = selectedRef.current.includes(id);
      setSelected((current) =>
        current.includes(id)
          ? current.filter((known) => known !== id)
          : [...current, id],
      );
      if (!had) {
        editPrefs({ lastDevice: device.fingerprint });
      } else if (
        prefsRef.current.lastDevice?.toLowerCase() ===
        device.fingerprint.toLowerCase()
      ) {
        editPrefs({ lastDevice: null });
      }
    },
    [editPrefs],
  );

  // An offline pin is the same decision as a typed address, already filled in:
  // the saved address, and the key that was pinned.
  const selectByAddress = useCallback(
    (device: Device) => {
      editPrefs({ lastDevice: device.fingerprint });
      useAddress({
        addr: device.lastAddr || device.addr,
        fingerprint: device.fingerprint,
        label: device.alias,
        pinned: true,
      });
    },
    [editPrefs, useAddress],
  );

  const performSend = useCallback(async () => {
    const live = bridgeRef.current;
    if (!live) return;
    // A typed address wins over ticked devices that happen to still be on
    // screen: it was the more deliberate choice.
    const typed = manualRef.current;
    const items = trayRef.current;
    const targets =
      typed === null
        ? selectedRef.current.filter(
            (id) => peersRef.current[id] !== undefined,
          )
        : [];
    if (typed === null && targets.length === 0) {
      say("Choose a device first.", "bad");
      return;
    }
    if (items.length === 0) {
      say("Choose something to send.", "bad");
      return;
    }

    // Files ride in one session per device. Text is its own item with no
    // bytes to stream, so it gets its own lane instead of joining the pile.
    const paths = items.flatMap((entry) =>
      entry.text === undefined ? [entry.path] : [],
    );
    const texts = items.filter((entry) => entry.text !== undefined);
    const extra = Math.max(0, paths.length - 1);

    // A multi-file send draws one lane, so the rest of the pile is attached
    // to it for the counter to say what is still to come.
    const noteExtra = (started: number) => {
      if (extra === 0) return;
      pendingExtra.current.set(started, extra);
      setTransfers((current) => {
        const transfer = current[started];
        if (!transfer) return current;
        pendingExtra.current.delete(started);
        return { ...current, [started]: { ...transfer, extra } };
      });
    };

    // One independent session per destination. A device that packed up
    // should not take the others down with it, and every session has its
    // own lane.
    const started: number[] = [];
    const jobs =
      typed === null
        ? targets.map((id) => ({
            label: peersRef.current[id]?.alias ?? id,
            run: async () => {
              if (paths.length > 0) {
                const lane = await live.sendToPeer(id, paths);
                started.push(lane);
                retries.current.set(lane, () => live.sendToPeer(id, paths));
                noteExtra(lane);
              }
              for (const entry of texts) {
                const lane = await live.sendTextToPeer(
                  id,
                  entry.text ?? "",
                  entry.name,
                );
                started.push(lane);
                retries.current.set(lane, () =>
                  live.sendTextToPeer(id, entry.text ?? "", entry.name),
                );
              }
            },
          }))
        : [
            {
              label: typed.label ?? typed.addr,
              run: async () => {
                if (paths.length > 0) {
                  const lane = await live.sendToAddress(
                    typed.addr,
                    typed.fingerprint,
                    paths,
                  );
                  started.push(lane);
                  retries.current.set(lane, () =>
                    live.sendToAddress(typed.addr, typed.fingerprint, paths),
                  );
                  noteExtra(lane);
                }
                for (const entry of texts) {
                  const lane = await live.sendTextToAddress(
                    typed.addr,
                    typed.fingerprint,
                    entry.text ?? "",
                    entry.name,
                  );
                  started.push(lane);
                  retries.current.set(lane, () =>
                    live.sendTextToAddress(
                      typed.addr,
                      typed.fingerprint,
                      entry.text ?? "",
                      entry.name,
                    ),
                  );
                }
              },
            },
          ];

    const results = await Promise.allSettled(jobs.map((job) => job.run()));
    const refused = results.flatMap((result, index) =>
      result.status === "rejected"
        ? [
            {
              alias: jobs[index].label,
              error: pinnedFailure(typed, result.reason),
            },
          ]
        : [],
    );

    // The composer becomes the stage the moment a send starts, so the same
    // slot that held the files now holds the track they are moving along.
    if (started.length > 0) {
      setTray([]);
      setStageIds((current) => [...new Set([...current, ...started])]);
    }

    if (refused.length === 0) return;

    // Nothing left the machine: the files go back where they were, ready to
    // try again. A partial refusal keeps the tray empty, because the items
    // that did land would be copied a second time by a retry.
    if (refused.length === jobs.length) {
      setTray((current) => (current.length === 0 ? items : current));
      say(
        jobs.length === 1
          ? refused[0].error
          : `Nothing left the machine. ${refused[0].alias}: ${refused[0].error}`,
        "bad",
      );
      return;
    }
    say(
      `Sent to ${jobs.length - refused.length} of ${jobs.length}. ${refused[0].alias}: ${refused[0].error}`,
      "bad",
    );
  }, [say]);

  /**
   * The Send button's one decision.
   *
   * When asking is on, the same validation the send body would do happens
   * here first, so an empty tray gets its toast instead of a confirmation of
   * nothing. The summary is a snapshot; the confirmation is the only thing
   * that calls the body, and Cancel leaves the tray exactly as it was.
   */
  const send = useCallback(() => {
    if (!prefsRef.current.askBeforeSending) {
      void performSend();
      return;
    }

    const typed = manualRef.current;
    const items = trayRef.current;
    const targets =
      typed === null
        ? selectedRef.current.filter(
            (id) => peersRef.current[id] !== undefined,
          )
        : [];
    if (typed === null && targets.length === 0) {
      void performSend();
      return;
    }
    if (items.length === 0) {
      void performSend();
      return;
    }

    const destinations =
      typed === null
        ? targets.map((id) => peersRef.current[id]?.alias ?? id)
        : [typed.label ?? typed.addr];
    setConfirmingSend({
      items,
      destinations,
      bytes: items.reduce((sum, entry) => sum + entry.bytes, 0),
    });
  }, [performSend]);

  /**
   * Start a failed lane again, in the slot it failed in.
   *
   * The receiver only closes a session when someone cancels, so a lane that
   * stalled left its partial bytes and its open session behind. Re-running the
   * same plan adopts that session and continues from the offset the receiver
   * reports, which is why this is a retry rather than a second full send.
   */
  const retrySend = useCallback(
    async (id: number) => {
      const plan = retries.current.get(id);
      if (plan === undefined) {
        say("That send cannot be retried. Choose the files again.", "bad");
        return;
      }
      const extra = transfersRef.current[id]?.extra ?? 0;
      try {
        const next = await plan();
        retries.current.set(next, plan);
        if (extra > 0) {
          // The new lane may already exist, or its event may still be on the
          // way; cover both the way `noteExtra` does for a first send.
          pendingExtra.current.set(next, extra);
          setTransfers((current) => {
            const fresh = current[next];
            if (!fresh) return current;
            pendingExtra.current.delete(next);
            return { ...current, [next]: { ...fresh, extra } };
          });
        }
        // Replace the failed lane where it stands, so a retry does not push a
        // second row under the failure it just replaced. The old row is done
        // and no event will touch it again, so it leaves the map with it.
        setStageIds((current) =>
          current.map((known) => (known === id ? next : known)),
        );
        setTransfers((current) => {
          const remaining = { ...current };
          delete remaining[id];
          return remaining;
        });
      } catch (error) {
        say(describe(error), "bad");
      }
    },
    [say],
  );

  const resend = useCallback(
    async (entry: HistoryEntry) => {
      const live = bridgeRef.current;
      if (!live) return;
      if (entry.paths.length === 0) {
        say("That send has nothing to send again.", "bad");
        return;
      }
      try {
        const lane = await live.sendToAddress(
          entry.addr,
          entry.fingerprint,
          entry.paths,
        );
        retries.current.set(lane, () =>
          live.sendToAddress(entry.addr, entry.fingerprint, entry.paths),
        );
        go("send");
      } catch (error) {
        const message = describe(error);
        // A resend dials the address this send used. If nothing answers there,
        // the device may simply have moved, and the two ways that still work
        // are worth naming. Every other failure is worth reading as it is.
        say(
          /could not reach/.test(message)
            ? "That device did not answer at its old address. Try Nearby, or send by address."
            : message,
          "bad",
        );
      }
    },
    [say],
  );

  /** Open a received item: text in its sheet, a photo or video in the viewer,
   * anything else in the desktop's default app. */
  const openReceived = useCallback(
    async (entry: HistoryEntry, item: HistoryItem | null) => {
      const live = bridgeRef.current;
      if (item?.kind === "text") {
        setTextView({ entry, item });
        return;
      }
      const path = item?.path ?? entry.paths[0];
      if (!path) {
        say("That transfer has no file to open.", "bad");
        return;
      }
      if (mediaKindFor(path) !== null) {
        setMediaPath(path);
        return;
      }
      if (!live) return;
      try {
        await live.openPath(path);
      } catch (error) {
        say(describe(error), "bad");
      }
    },
    [say],
  );

  /** Show a received file where it landed, so it can be moved or renamed. */
  const revealReceived = useCallback(
    async (entry: HistoryEntry, item: HistoryItem | null) => {
      const live = bridgeRef.current;
      const path = item?.path ?? entry.paths[0];
      if (!live || !path) {
        say("That transfer has no file to show.", "bad");
        return;
      }
      try {
        await live.revealPath(path);
      } catch (error) {
        say(describe(error), "bad");
      }
    },
    [say],
  );

  /** Save the text sheet's contents only when the person asked, through the
   * shell's save dialog. Cancel writes nothing and says nothing. */
  const saveText = useCallback(
    async (label: string, text: string) => {
      const live = bridgeRef.current;
      if (!live) return;
      try {
        const saved = await live.saveTextFile(label, text);
        if (saved !== null) say(`Saved as ${baseName(saved)}.`);
      } catch (error) {
        say(describe(error), "bad");
      }
    },
    [say],
  );

  /** Delete the hidden receipt for the text sheet on screen. */
  const deleteText = useCallback(async () => {
    const live = bridgeRef.current;
    if (!live || textView === null) return false;
    try {
      await live.deleteTextReceipt(textView.item.id);
      setTextView(null);
      await reload();
      say("Text deleted.");
      return true;
    } catch (error) {
      say(describe(error), "bad");
      return false;
    }
  }, [reload, say, textView]);

  /** Delete the file in the media viewer and move to its neighbor, or close
   * when it was the last one. */
  const deleteMedia = useCallback(
    async (item: ReceivedMediaItem) => {
      const live = bridgeRef.current;
      if (!live) return false;
      try {
        await live.deleteReceivedFile(item.path);
        forgetMedia(item.path);
        const index = mediaItems.findIndex((other) => other.path === item.path);
        const remaining = mediaItems.filter((other) => other.path !== item.path);
        if (remaining.length === 0) {
          setMediaPath(null);
        } else {
          setMediaPath(remaining[Math.min(index, remaining.length - 1)].path);
        }
        await reload();
        say("File deleted.");
        return true;
      } catch (error) {
        say(describe(error), "bad");
        return false;
      }
    },
    [mediaItems, reload, say],
  );

  /** Open the viewer's file in the desktop's default app. */
  const openMedia = useCallback(
    async (item: ReceivedMediaItem) => {
      const live = bridgeRef.current;
      if (!live) return;
      try {
        await live.openPath(item.path);
      } catch (error) {
        say(describe(error), "bad");
      }
    },
    [say],
  );

  /** Show the viewer's file in the file manager. */
  const revealMedia = useCallback(
    async (item: ReceivedMediaItem) => {
      const live = bridgeRef.current;
      if (!live) return;
      try {
        await live.revealPath(item.path);
      } catch (error) {
        say(describe(error), "bad");
      }
    },
    [say],
  );

  /** Hand the viewer's file to Flit's browser share, then show its address on
   * the Send screen where the existing share panel lives. */
  const shareMedia = useCallback(
    async (item: ReceivedMediaItem) => {
      const live = bridgeRef.current;
      if (!live) return;
      const opened = await live.shareReceivedFile(item.path);
      shareEpoch.current += 1;
      setShare(opened);
      setMediaPath(null);
      go("send");
    },
    [go],
  );

  const clearHistory = useCallback(async () => {
    const live = bridgeRef.current;
    if (!live) return;
    try {
      await live.clearHistory();
      setHistory([]);
      say(
        "History cleared. Files are still where they landed, and received texts stay in Flit.",
      );
    } catch (error) {
      say(describe(error), "bad");
    }
  }, [say]);

  const refreshDoctor = useCallback(() => {
    void (async () => {
      const live = bridgeRef.current;
      if (!live) return;
      setDoctor(null);
      try {
        setDoctor(await live.doctor());
      } catch (error) {
        // A check that could not run is itself a result. Showing it in the
        // list keeps "Check again" reachable and stops a rejection from
        // becoming a spinner with no end.
        setDoctor({
          checks: [
            {
              id: "doctor-unavailable",
              name: "The network check could not run",
              state: "bad",
              detail: error instanceof Error ? error.message : String(error),
              sub: "Check again. If it keeps failing, restart Flit.",
              value: null,
            },
          ],
          interfaces: [],
        });
      }
    })();
  }, []);

  /**
   * Answer the question on screen.
   *
   * It comes down first: the sender is blocked until this returns, and a person
   * who has already decided should not sit in front of a dead question while a
   * round trip finishes.
   */
  const answerOffer = useCallback(
    async (id: number, accept: boolean, remember: boolean) => {
      const live = bridgeRef.current;
      // Declining takes the sheet down. Accepting keeps it up: the same frame
      // becomes the progress for the transfer that was just allowed, so the
      // files do not vanish and reappear somewhere else.
      setIncoming((current) => {
        if (current === null || current.offer.id !== id) return current;
        return accept ? { ...current, accepted: true } : null;
      });
      if (!live) return;
      try {
        const answered = await live.answerOffer(id, accept, remember);
        if (!answered) {
          setIncoming((current) =>
            current !== null && current.offer.id === id ? null : current,
          );
          say("That transfer already closed.", "bad");
        } else if (accept && remember) {
          // The shell wrote the key before answering, but the panel was read
          // separately; refresh it so the new row is there when the question
          // comes down, not a reload later.
          void live
            .trustedDevices()
            .then((trusted) => setPolicy((current) => ({ ...current, trusted })))
            .catch(() => undefined);
        }
      } catch (error) {
        setIncoming((current) =>
          current !== null && current.offer.id === id ? null : current,
        );
        say(describe(error), "bad");
      }
    },
    [say],
  );

  /** Close the accepted sheet once the arrival is done. Its history row is
   * already on disk, so the stage does not need to keep it. */
  const doneIncoming = useCallback(() => {
    const current = incomingRef.current;
    if (current !== null) {
      const id = current.offer.id;
      setStageIds((ids) => ids.filter((known) => known !== id));
    }
    setIncoming(null);
  }, []);

  /** Clear the stage. The history rows stay. */
  const doneStage = useCallback(() => {
    setStageIds([]);
    // Dismissing the stage gives up on any failure still in it, so the plans
    // behind those lanes go with it.
    retries.current.clear();
  }, []);

  /**
   * Turn "accept every device" on or off.
   *
   * Drawn at once and undone if the shell refuses, because the switch is the
   * only feedback a person gets and waiting on a round trip makes it feel
   * broken.
   */
  const setAutoAccept = useCallback(
    (enabled: boolean) => {
      const live = bridgeRef.current;
      if (!live) return;
      setPolicy((current) => ({ ...current, autoAccept: enabled }));
      void live
        .setAutoAccept(enabled)
        .catch((error) => {
          setPolicy((current) => ({ ...current, autoAccept: !enabled }));
          say(describe(error), "bad");
        });
    },
    [say],
  );

  /** Forget a trusted key. The row goes when the shell says it did. */
  const forgetTrusted = useCallback(
    (fingerprint: string) => {
      const live = bridgeRef.current;
      if (!live) return;
      void (async () => {
        try {
          const forgotten = await live.forgetTrusted(fingerprint);
          if (!forgotten) return;
          setPolicy((current) => ({
            ...current,
            trusted: current.trusted.filter((key) => key !== fingerprint),
          }));
          say("That device will be asked again.");
        } catch (error) {
          say(describe(error), "bad");
        }
      })();
    },
    [say],
  );

  // How the tray names where this is going: one name, a count, or an address.
  const chosen = peerList.filter((peer) => selected.includes(peer.deviceId));
  const targetName =
    manual !== null
      ? manual.addr
      : chosen.length === 0
        ? null
        : chosen.length === 1
          ? chosen[0].alias
          : `${chosen.length} devices`;

  // The stage is the current batch plus any arrival that skipped the sheet. A
  // receive whose own sheet is up is drawn there instead, not twice.
  const stage = stageIds
    .map((id) => transfers[id])
    .filter((transfer): transfer is Transfer => transfer !== undefined)
    .filter(
      (transfer) => !(incoming?.accepted && incoming.offer.id === transfer.id),
    );

  // One number for the taskbar and the title: how far the whole running batch
  // has got. It reads the ids rather than the stage, because a receive whose
  // sheet is up is still running even though the stage is not drawing it. A
  // person who alt-tabs away should see the number without bringing the window
  // forward, and a finished batch should leave nothing behind.
  const runningAll = stageIds
    .map((id) => transfers[id])
    .filter((transfer): transfer is Transfer => transfer !== undefined)
    .filter((transfer) => transfer.state === "running");
  const overall = percent(
    runningAll.reduce((sum, transfer) => sum + transfer.sent, 0),
    runningAll.reduce((sum, transfer) => sum + transfer.total, 0),
  );
  const progressKey =
    runningAll.length === 0 ? "idle" : `${overall}|${runningAll.length}`;

  useEffect(() => {
    const title = progressKey === "idle" ? "Flit" : `${overall}% · Flit`;
    document.title = title;
    if (!runningInShell()) return;
    const current = getCurrentWindow();
    void current.setTitle(title).catch(() => undefined);
    void current
      .setProgressBar({
        status:
          progressKey === "idle"
            ? ProgressBarStatus.None
            : ProgressBarStatus.Normal,
        progress: overall,
      })
      .catch(() => undefined);
  }, [progressKey, overall]);

  return (
    <div className="app">
      <TopBar
        view={view}
        title={view === "send" ? "Send" : "History"}
        collapsed={collapsed}
        status={status}
        sheetOpen={sheet !== null}
        update={update}
        onChange={go}
        onOpenUpdate={() => setSheet("updates")}
        onOpenIdentity={() => setSheet("general")}
      />

      <main
        className="content"
        ref={contentRef}
        onScroll={(event) => {
          const next = event.currentTarget.scrollTop > 12;
          setCollapsed((current) => (current === next ? current : next));
        }}
      >
        {view === "send" ? (
          <SendView
            status={status}
            devices={devices}
            selected={selected}
            tray={tray}
            stage={stage}
            history={history}
            share={share}
            sharing={sharing}
            manual={manual}
            onSelect={toggle}
            onSelectByAddress={selectByAddress}
            onPin={togglePin}
            onTrust={toggleTrust}
            onOpenAddress={() => setAskingAddress(true)}
            onClearAddress={() => setManual(null)}
            onAdd={() => {
              void (async () => {
                const live = bridgeRef.current;
                if (!live) return;
                await addPaths(await live.pickFiles());
              })();
            }}
            onAddFolder={() => {
              void addFolder();
            }}
            onAddText={addText}
            onPaste={() => {
              void addClipboard();
            }}
            onShare={() => {
              void shareFiles();
            }}
            onStopShare={stopShare}
            onRemove={(removed) =>
              setTray((current) =>
                current.filter((entry) =>
                  removed.text === undefined
                    ? entry.path !== removed.path
                    : entry.text !== removed.text,
                ),
              )
            }
            onClear={() => setTray([])}
            onSend={() => {
              void send();
            }}
            onCancel={cancelSend}
            onRetry={(id) => {
              void retrySend(id);
            }}
            onDoneStage={doneStage}
            onResend={(entry) => {
              void resend(entry);
            }}
            onOpenHistory={() => go("history")}
            onOpenNetwork={() => setSheet("network")}
          />
        ) : (
          <HistoryView
            history={history}
            focus={focusAt}
            onFocused={() => setFocusAt(null)}
            loadMedia={loadReceivedMedia}
            onResend={(entry) => {
              void resend(entry);
            }}
            onOpen={(entry, item) => {
              void openReceived(entry, item);
            }}
            onReveal={(entry, item) => {
              void revealReceived(entry, item);
            }}
            onClear={() => {
              void clearHistory();
            }}
          />
        )}
      </main>

      {textView !== null ? (
        <TextViewer
          text={textView.item.text ?? ""}
          sender={
            textView.item.sender?.trim() || textView.entry.peer.trim() || null
          }
          at={textView.item.at > 0 ? textView.item.at : textView.entry.at}
          defaultName={textView.item.name || "message.txt"}
          onSave={saveText}
          onDelete={deleteText}
          onClose={() => setTextView(null)}
          onToast={say}
        />
      ) : null}

      {mediaPath !== null && mediaIndex >= 0 ? (
        <MediaViewer
          items={mediaItems}
          index={mediaIndex}
          onIndexChange={(next) =>
            setMediaPath(mediaItems[next]?.path ?? null)
          }
          onClose={() => setMediaPath(null)}
          onDelete={deleteMedia}
          onOpen={openMedia}
          onReveal={revealMedia}
          onShare={shareMedia}
          onToast={say}
          loadMedia={loadReceivedMedia}
        />
      ) : null}

      {sheet !== null ? (
        <Preferences
          status={status}
          policy={policy}
          devices={devices}
          settings={settings}
          doctor={doctor}
          prefs={prefs}
          update={update}
          initialCategory={sheet}
          onRefreshDoctor={refreshDoctor}
          onRename={rename}
          onAutoAccept={setAutoAccept}
          onForget={forgetTrusted}
          onDeviceType={chooseDeviceType}
          onDiscovery={toggleDiscovery}
          onPorts={savePorts}
          onNotifications={toggleNotifications}
          onKeepRunning={toggleKeepRunning}
          onUpdates={toggleUpdates}
          onEditPrefs={editPrefs}
          onCheckUpdate={() => {
            void checkForUpdate();
          }}
          onInstallUpdate={() => {
            void installUpdate();
          }}
          onOpenFolder={() => {
            void bridgeRef.current?.openReceiveFolder().catch((error) => {
              say(describe(error), "bad");
            });
          }}
          onChangeFolder={() => {
            void chooseReceiveFolder();
          }}
          onClearHistory={() => {
            void clearHistory();
          }}
          onOpenUrl={(url) =>
            bridgeRef.current === null
              ? Promise.reject(new Error("Flit is still starting."))
              : bridgeRef.current.openUrl(url)
          }
          onClose={() => setSheet(null)}
        />
      ) : null}

      {confirmingSend !== null ? (
        <SendConfirm
          summary={confirmingSend}
          onCancel={() => setConfirmingSend(null)}
          onConfirm={() => {
            setConfirmingSend(null);
            void performSend();
          }}
        />
      ) : null}

      {dragging ? (
        <div className="drop-veil" aria-hidden>
          <div className="drop-veil-inner">
            <DropIcon size={26} />
            <span>
              <strong>Drop to send</strong>
              <br />
              {targetName === null
                ? "Then choose the device it goes to."
                : `To ${targetName}.`}
            </span>
          </div>
        </div>
      ) : null}

      {toast ? (
        <div className="toast" data-tone={toast.tone} role="status">
          {toast.text}
        </div>
      ) : null}

      {incoming !== null ? (
        <IncomingDialog
          offer={incoming.offer}
          accepted={incoming.accepted}
          transfer={transfers[incoming.offer.id] ?? null}
          folder={status?.root ?? null}
          onAnswer={(accept, remember) => {
            void answerOffer(incoming.offer.id, accept, remember);
          }}
          onClose={() => {
            // An unanswered question is a decline; an accepted sheet only
            // closes once the arrival is done, which is what Done means.
            if (incoming.accepted) doneIncoming();
            else void answerOffer(incoming.offer.id, false, false);
          }}
        />
      ) : null}

      {askingAddress ? (
        <AddressDialog
          current={manual}
          onClose={() => setAskingAddress(false)}
          onUse={useAddress}
        />
      ) : null}
    </div>
  );
}

/** The one question between a person and the wire when asking is on.
 *
 * It repeats back exactly what will move and where, and the only control that
 * sends is its own. Escape and the scrim both cancel, leaving the tray as it
 * was. */
function SendConfirm({
  summary,
  onCancel,
  onConfirm,
}: {
  summary: SendSummary;
  onCancel: () => void;
  onConfirm: () => void;
}) {
  const panel = useRef<HTMLDivElement>(null);
  const cancelRef = useRef(onCancel);
  cancelRef.current = onCancel;

  useEffect(() => {
    panel.current?.focus();
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") cancelRef.current();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const shown = summary.items.slice(0, 5);
  const more = summary.items.length - shown.length;

  return (
    <div
      className="consent-veil"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onCancel();
      }}
    >
      <div
        ref={panel}
        className="consent"
        role="dialog"
        aria-modal="true"
        aria-labelledby="send-confirm-title"
        tabIndex={-1}
      >
        <p className="consent-kicker">Send</p>
        <h2 id="send-confirm-title">Send these items?</h2>
        <p className="consent-note">
          To {summary.destinations.join(", ")}.
        </p>

        <ul className="consent-files">
          {shown.map((entry, index) => (
            <li key={`${entry.path}-${index}`}>
              <span className="consent-name">
                {entry.text === undefined ? entry.name : "Text message"}
              </span>
              <span className="consent-size">
                {entry.text === undefined ? bytes(entry.bytes) : "text"}
              </span>
            </li>
          ))}
        </ul>
        {more > 0 ? (
          <p className="consent-more">
            and {more} more {more === 1 ? "item" : "items"}
          </p>
        ) : null}
        {summary.bytes > 0 ? (
          <p className="consent-more">{bytes(summary.bytes)} in total.</p>
        ) : null}

        <div className="consent-actions">
          <button type="button" className="btn btn-quiet" onClick={onCancel}>
            Cancel
          </button>
          <button type="button" className="btn btn-accent" onClick={onConfirm}>
            Send
          </button>
        </div>
      </div>
    </div>
  );
}

function describe(error: unknown): string {
  if (error instanceof Error) return error.message;
  if (typeof error === "string") return error;
  return "Something went wrong.";
}

/** The one failure a pinned device is expected to produce.
 *
 * A saved address is a guess about where a device still is. When nothing
 * answers there, "could not reach" is true but says nothing about why the row
 * was there; naming the Wi-Fi and the address it tried is what makes the next
 * step obvious. Every other failure is worth reading as it is. */
function pinnedFailure(target: AddressTarget | null, reason: unknown): string {
  const message = describe(reason);
  if (target?.pinned === true && /could not reach/i.test(message)) {
    return `Not on this Wi-Fi. Tried ${target.addr}.`;
  }
  return message;
}

/** What to say when everything arrived. Files are saved; text is delivered,
 * and never described as a named file because a new receiver keeps it inside
 * Flit rather than writing a visible `.txt`. */
function savedNote(items: ItemOutcome[]): string {
  const texts = items.filter((item) => item.path === "").length;
  const files = items.length - texts;
  if (files === 0) {
    return texts === 1 ? "Text delivered." : `${texts} texts delivered.`;
  }
  const filePart = files === 1 ? "File saved" : `${files} files saved`;
  if (texts === 0) return `${filePart} at the receiver.`;
  const textPart =
    texts === 1 ? "1 text delivered" : `${texts} texts delivered`;
  return `${filePart} and ${textPart}.`;
}

/** The screen is part of the URL, so a deep link from the tray and a screenshot
 * of one view are the same mechanism. Anything else lands on Send. */
function viewFromHash(): View {
  const hash = window.location.hash.replace(/^#/, "");
  return hash === "history" ? "history" : "send";
}
