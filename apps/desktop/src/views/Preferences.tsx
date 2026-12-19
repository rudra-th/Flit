import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type FormEvent,
  type ReactNode,
} from "react";

import { CopyButton } from "../components/CopyButton";
import {
  AlertIcon,
  CloseIcon,
  DeviceIcon,
  DownloadIcon,
  MessageIcon,
  PulseIcon,
  SendIcon,
  StarIcon,
} from "../components/Icons";
import { hostPart, percent, shortFingerprint, bytes } from "../lib/format";
import type { Prefs, ThemeChoice } from "../lib/prefs";
import type {
  Device,
  DeviceType,
  Doctor,
  ReceivingPolicy,
  Settings,
  Status,
  UpdateState,
} from "../lib/types";
import { DoctorView } from "./DoctorView";

/** Longest name the shell will announce or a peer list can show. */
const MAX_NAME = 32;

const SOURCE_URL = "https://github.com/rudra-th/Flit";
const ISSUE_URL = `${SOURCE_URL}/issues/new`;

/** The six places Preferences can be. Fewer, clearer groups: one for the
 * device and its look, one for how transfers behave, and the rest for the
 * things you change rarely. */
export type Category =
  | "general"
  | "transfers"
  | "network"
  | "updates"
  | "privacy"
  | "about";

const CATEGORIES: {
  id: Category;
  label: string;
  icon: (props: { size?: number }) => ReactNode;
  lede: string;
}[] = [
  {
    id: "general",
    label: "General",
    icon: DeviceIcon,
    lede: "Name this device and choose how Flit looks.",
  },
  {
    id: "transfers",
    label: "Transfers",
    icon: SendIcon,
    lede: "Decide how Flit asks, accepts and saves what arrives.",
  },
  {
    id: "network",
    label: "Network",
    icon: PulseIcon,
    lede: "Discovery, ports and the checks that keep devices talking.",
  },
  {
    id: "updates",
    label: "Updates",
    icon: DownloadIcon,
    lede: "Check for new versions only when you want them.",
  },
  {
    id: "privacy",
    label: "Privacy",
    icon: StarIcon,
    lede: "What Flit remembers on this device, and what it never sends.",
  },
  {
    id: "about",
    label: "About",
    icon: MessageIcon,
    lede: "Version, license and where the source lives.",
  },
];

const THEMES: { id: ThemeChoice; label: string }[] = [
  { id: "system", label: "System" },
  { id: "light", label: "Light" },
  { id: "dark", label: "Dark" },
];

/** One line for the state of discovery, in the words a person would use. */
function verdict(status: Status | null): string {
  if (status === null) return "Starting";
  if (status.discovery.state === "running") return "Ready on this Wi-Fi";
  if (status.discovery.state === "off") return "Discovery is off";
  return "Multicast is blocked";
}

/** What this device calls itself in other people's lists. */
const KINDS: { kind: DeviceType; label: string }[] = [
  { kind: "phone", label: "Phone" },
  { kind: "tablet", label: "Tablet" },
  { kind: "laptop", label: "Laptop" },
  { kind: "desktop", label: "Desktop" },
];

/** The device class, as four choices rather than a dropdown: there are only
 * four, and the current one should be visible without opening anything. */
function DeviceTypeRow({
  current,
  onChoose,
}: {
  current: DeviceType;
  onChoose: (kind: DeviceType) => void;
}) {
  return (
    <div className="setting-row setting-block">
      <span className="setting-label">Device type</span>
      <div className="segmented" role="group" aria-label="Device type">
        {KINDS.map(({ kind, label }) => (
          <button
            key={kind}
            type="button"
            className="segment"
            aria-pressed={current === kind}
            onClick={() => {
              if (current !== kind) onChoose(kind);
            }}
          >
            {label}
          </button>
        ))}
      </div>
    </div>
  );
}

/** A line of facts: a label, a value, and whatever acts on it. */
function Row({
  label,
  value,
  mono,
  children,
}: {
  label: string;
  value: string | null;
  mono?: boolean;
  children?: ReactNode;
}) {
  return (
    <div className="setting-row">
      <div className="setting-body">
        <span className="setting-label">{label}</span>
        {value !== null ? (
          <span className={mono ? "setting-value mono" : "setting-value"}>
            {value}
          </span>
        ) : null}
      </div>
      {children}
    </div>
  );
}

/** A setting that is on or off, with one sentence saying what it does. */
function SwitchRow({
  label,
  detail,
  checked,
  onChange,
}: {
  label: string;
  detail: string;
  checked: boolean;
  onChange: (enabled: boolean) => void;
}) {
  return (
    <div className="setting-row">
      <div className="setting-body">
        <span className="setting-label">{label}</span>
        <span className="setting-value">{detail}</span>
      </div>
      <button
        type="button"
        role="switch"
        aria-checked={checked}
        aria-label={label}
        className="switch"
        onClick={() => onChange(!checked)}
      >
        <span className="switch-knob" aria-hidden />
      </button>
    </div>
  );
}

/** Three or four mutually exclusive choices, all visible. */
function ChoiceRow<T extends string>({
  label,
  value,
  choices,
  onChange,
}: {
  label: string;
  value: T;
  choices: { id: T; label: string }[];
  onChange: (choice: T) => void;
}) {
  return (
    <div className="setting-row setting-block">
      <span className="setting-label">{label}</span>
      <div className="segmented" role="group" aria-label={label}>
        {choices.map((choice) => (
          <button
            key={choice.id}
            type="button"
            className="segment"
            aria-pressed={value === choice.id}
            onClick={() => {
              if (value !== choice.id) onChange(choice.id);
            }}
          >
            {choice.label}
          </button>
        ))}
      </div>
    </div>
  );
}

/** The name, with the control that changes it. Saving restarts the shell,
 * because the announce is fixed when the receiver starts. */
function NameHead({
  status,
  onRename,
}: {
  status: Status | null;
  onRename: (name: string) => Promise<void>;
}) {
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState("");
  const [saving, setSaving] = useState(false);

  if (editing) {
    const submit = async (event: FormEvent) => {
      event.preventDefault();
      setSaving(true);
      try {
        await onRename(draft);
        setEditing(false);
      } catch {
        setSaving(false);
      }
    };

    return (
      <form className="name-form" onSubmit={submit}>
        <label className="setting-label" htmlFor="prefs-device-name">
          Name
        </label>
        <span className="name-form-row">
          <input
            id="prefs-device-name"
            value={draft}
            maxLength={MAX_NAME}
            autoFocus
            onChange={(event) => setDraft(event.target.value)}
          />
          <button
            type="submit"
            className="btn"
            disabled={saving || draft.trim().length === 0}
          >
            {saving ? "Saving" : "Save"}
          </button>
          <button
            type="button"
            className="btn btn-quiet"
            disabled={saving}
            onClick={() => setEditing(false)}
          >
            Cancel
          </button>
        </span>
      </form>
    );
  }

  return (
    <div className="identity-head">
      <span className="identity-display">{status?.alias ?? "This device"}</span>
      {status !== null ? (
        <button
          type="button"
          className="btn btn-quiet"
          onClick={() => {
            setDraft(status.alias);
            setEditing(true);
          }}
        >
          Change
        </button>
      ) : null}
    </div>
  );
}

/** The two ports, under Advanced.
 *
 * They are one form because they are one restart: saving the control port and
 * then the discovery port would restart twice for a single decision. */
function Ports({
  settings,
  onSave,
}: {
  settings: Settings;
  onSave: (control: number, discovery: number) => void;
}) {
  const [control, setControl] = useState(String(settings.controlPort));
  const [discovery, setDiscovery] = useState(String(settings.discoveryPort));
  const [error, setError] = useState<string | null>(null);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    const nextControl = Number(control);
    const nextDiscovery = Number(discovery);
    const bad = (value: number) =>
      !Number.isInteger(value) || value < 1 || value > 65_535;
    if (bad(nextControl) || bad(nextDiscovery)) {
      setError("Ports are whole numbers between 1 and 65535.");
      return;
    }
    if (nextControl === 47822 || nextDiscovery === 47822) {
      setError("47822 is kept for browser shares. Choose another port.");
      return;
    }
    if (
      nextControl === settings.controlPort &&
      nextDiscovery === settings.discoveryPort
    ) {
      setError(null);
      return;
    }
    setError(null);
    onSave(nextControl, nextDiscovery);
  };

  return (
    <form className="ports" onSubmit={submit}>
      <label className="setting-row">
        <span className="setting-body">
          <span className="setting-label">Control port</span>
        </span>
        <input
          className="mono port-input"
          inputMode="numeric"
          value={control}
          aria-label="Control port"
          onChange={(event) => {
            setControl(event.target.value);
            setError(null);
          }}
        />
      </label>
      <label className="setting-row">
        <span className="setting-body">
          <span className="setting-label">Discovery port</span>
        </span>
        <input
          className="mono port-input"
          inputMode="numeric"
          value={discovery}
          aria-label="Discovery port"
          onChange={(event) => {
            setDiscovery(event.target.value);
            setError(null);
          }}
        />
      </label>
      <p className="setting-note">
        Other devices find the port automatically. Change this only if another
        program needs the default.
      </p>
      {error !== null ? (
        <p className="address-error" role="alert">
          {error}
        </p>
      ) : null}
      <button type="submit" className="btn">
        Save ports
      </button>
    </form>
  );
}

/** A destructive choice stays inline until it is answered: a second dialog
 * over a dialog would put two focus traps on one keyboard. */
function ConfirmAction({
  question,
  confirm,
  onConfirm,
  onCancel,
}: {
  question: string;
  confirm: string;
  onConfirm: () => void;
  onCancel: () => void;
}) {
  return (
    <div className="confirm-row">
      <p>{question}</p>
      <div className="confirm-actions">
        <button type="button" className="btn btn-quiet" onClick={onCancel}>
          Cancel
        </button>
        <button type="button" className="btn btn-danger" onClick={onConfirm}>
          {confirm}
        </button>
      </div>
    </div>
  );
}

/** One rounded group of related settings inside a pane. */
function Card({
  title,
  children,
}: {
  title?: string;
  children: ReactNode;
}) {
  return (
    <section className="prefs-card">
      {title ? <h4 className="prefs-card-title">{title}</h4> : null}
      {children}
    </section>
  );
}

function PaneHead({ title, lede }: { title: string; lede: string }) {
  return (
    <header className="prefs-pane-head">
      <h3 className="prefs-pane-title">{title}</h3>
      <p className="prefs-pane-lede">{lede}</p>
    </header>
  );
}

function Trusted({ policy, devices, onForget }: {
  policy: ReceivingPolicy;
  devices: Device[];
  onForget: (fingerprint: string) => void;
}) {
  if (policy.trusted.length === 0) {
    return (
      <p className="setting-note">
        None yet. Tick &ldquo;Always accept from this device&rdquo; on a transfer
        to add one.
      </p>
    );
  }

  return (
    <ul className="trusted">
      {policy.trusted.map((fingerprint) => {
        // A remembered name is the current one, which is easier to recognise
        // than a key and grants nothing on its own.
        const known = devices.find(
          (device) =>
            device.fingerprint.toLowerCase() === fingerprint.toLowerCase(),
        );
        return (
          <li key={fingerprint}>
            <span className="trusted-name">
              {known?.alias ?? "Trusted device"}
            </span>
            <span className="trusted-key" title={fingerprint}>
              {shortFingerprint(fingerprint)}&hellip;
            </span>
            <button
              type="button"
              className="btn btn-quiet"
              onClick={() => onForget(fingerprint)}
            >
              Forget
            </button>
          </li>
        );
      })}
    </ul>
  );
}

/** The words for an update check, kept out of the pane so the markup stays a
 * list of rows rather than a tree of conditions. */
function updateWords(
  update: UpdateState,
  version: string | null,
): { headline: string; detail: string | null } {
  if (update.state === "checking") {
    return { headline: "Checking\u2026", detail: null };
  }
  if (update.state === "newest") {
    return {
      headline: `Flit ${version ?? "this build"} is the newest version.`,
      detail: null,
    };
  }
  if (update.state === "found") {
    return {
      headline: `Flit ${update.info.version} is available.`,
      detail: "Nothing downloads until you choose Install.",
    };
  }
  if (update.state === "downloading") {
    const { downloaded, total } = update.progress;
    return {
      headline: "Downloading the update",
      detail:
        total === null
          ? bytes(downloaded)
          : `${bytes(downloaded)} of ${bytes(total)} \u00b7 ${percent(downloaded, total)}%`,
    };
  }
  if (update.state === "failed") {
    return { headline: "The check did not finish.", detail: update.reason };
  }
  return {
    headline: "New versions",
    detail: "Check when you like. Nothing runs without your choice.",
  };
}

function diagnostics(
  status: Status | null,
  settings: Settings | null,
  doctor: Doctor | null,
  prefs: Prefs,
  update: UpdateState,
): string {
  const lines = [
    `Flit ${status?.version ?? "unknown"} (protocol ${status?.proto ?? "unknown"})`,
    `Device: ${status?.alias ?? "unknown"} \u00b7 ${settings?.deviceType ?? "unknown"}`,
    `Platform: ${platformName()}`,
    `Fingerprint: ${status?.fingerprint ?? "unknown"}`,
    `Listening: ${status?.addr ?? "unknown"}`,
    `Receive folder: ${status?.root ?? "unknown"}`,
    `Discovery: ${verdict(status)}`,
    `Ports: ${
      settings === null
        ? "unknown"
        : `${settings.controlPort} control, ${settings.discoveryPort} discovery`
    }`,
    `Updates: ${settings?.updates ? "on" : "off"} \u00b7 ${update.state}`,
    `Appearance: ${prefs.theme} \u00b7 motion ${prefs.reduceMotion ? "reduced" : "full"}`,
    `Keeps running in the tray when closed: ${
      settings?.keepRunning === false ? "no" : "yes"
    }`,
    `Sending: ${prefs.askBeforeSending ? "asks first" : "sends at once"} \u00b7 ${
      prefs.rememberDevice ? "remembers the last device" : "does not remember"
    }`,
    `Opens the folder after a receive: ${
      prefs.openFolderAfterReceive ? "yes" : "no"
    }`,
  ];

  if (doctor !== null) {
    lines.push("", "Network checks:");
    for (const check of doctor.checks) {
      lines.push(
        `- ${check.name}: ${check.state} \u2014 ${check.detail}${
          check.sub === null ? "" : ` (${check.sub})`
        }`,
      );
    }
  }

  return lines.join("\n");
}

/** A short OS name for issue reports, read from the user agent already in
 * the webview. Nothing is sent anywhere until the person submits the issue. */
function platformName(): string {
  if (typeof navigator === "undefined") return "unknown";
  const agent = navigator.userAgent;
  if (/Android/i.test(agent)) return "Android";
  if (/Windows/i.test(agent)) return "Windows";
  if (/Mac OS X|Macintosh/i.test(agent)) return "macOS";
  if (/Linux/i.test(agent)) return "Linux";
  return "unknown";
}

/** A GitHub new-issue link with the template already filled in. The person
 * still writes the details and presses Submit on GitHub; Flit only opens the
 * page in the default browser. */
function feedbackUrl(
  kind: "feature" | "bug",
  version: string,
  report: string,
): string {
  const params = new URLSearchParams();
  if (kind === "feature") {
    params.set("title", "[Feature] ");
    params.set(
      "body",
      [
        "## What would make Flit better?",
        "",
        "",
        "## How would you use it?",
        "",
        "",
        "---",
        `Flit ${version} · ${platformName()}`,
      ].join("\n"),
    );
    params.set("labels", "enhancement");
  } else {
    params.set("title", "[Bug] ");
    params.set(
      "body",
      [
        "## What happened?",
        "",
        "",
        "## Steps to reproduce",
        "1. ",
        "2. ",
        "",
        "## What did you expect?",
        "",
        "",
        "## Diagnostics",
        "```",
        report,
        "```",
      ].join("\n"),
    );
    params.set("labels", "bug");
  }
  return `${ISSUE_URL}?${params.toString()}`;
}

export function Preferences({
  status,
  policy,
  devices,
  settings,
  doctor,
  prefs,
  update,
  initialCategory = "general",
  onRefreshDoctor,
  onRename,
  onAutoAccept,
  onForget,
  onDeviceType,
  onDiscovery,
  onPorts,
  onNotifications,
  onKeepRunning,
  onUpdates,
  onEditPrefs,
  onCheckUpdate,
  onInstallUpdate,
  onOpenFolder,
  onChangeFolder,
  onClearHistory,
  onOpenUrl,
  onClose,
}: {
  status: Status | null;
  policy: ReceivingPolicy;
  devices: Device[];
  settings: Settings | null;
  doctor: Doctor | null;
  prefs: Prefs;
  update: UpdateState;
  /** Where the window opens: the identity chip asks for General, the update
   * chip for Updates, a network hint for Network. */
  initialCategory?: Category;
  onRefreshDoctor: () => void;
  onRename: (name: string) => Promise<void>;
  onAutoAccept: (enabled: boolean) => void;
  onForget: (fingerprint: string) => void;
  onDeviceType: (kind: DeviceType) => void;
  onDiscovery: (enabled: boolean) => void;
  onPorts: (control: number, discovery: number) => void;
  onNotifications: (enabled: boolean) => void;
  onKeepRunning: (enabled: boolean) => void;
  onUpdates: (enabled: boolean) => void;
  onEditPrefs: (patch: Partial<Prefs>) => void;
  onCheckUpdate: () => void;
  onInstallUpdate: () => void;
  onOpenFolder: () => void;
  onChangeFolder: () => void;
  onClearHistory: () => void;
  /** Open a GitHub issue page in the default browser. */
  onOpenUrl: (url: string) => Promise<void>;
  onClose: () => void;
}) {
  const [category, setCategory] = useState<Category>(initialCategory);
  const [confirm, setConfirm] = useState<"history" | "trusted" | null>(null);
  const [opening, setOpening] = useState<"feature" | "bug" | null>(null);
  const [feedback, setFeedback] = useState<{
    tone: "ok" | "bad";
    text: string;
  } | null>(null);
  const panel = useRef<HTMLDivElement>(null);
  const closing = useRef(false);
  const closeRef = useRef(onClose);
  closeRef.current = onClose;

  const requestClose = useCallback(() => {
    if (closing.current) return;
    closing.current = true;
    const wait = window.matchMedia("(prefers-reduced-motion: reduce)").matches
      ? 0
      : 160;
    panel.current?.setAttribute("data-closing", "true");
    window.setTimeout(() => closeRef.current(), wait);
  }, []);

  useEffect(() => {
    const node = panel.current;
    if (!node) return;
    // The panel takes focus, not its first control: opening Preferences
    // should not put a ring on Close, which reads as an armed button.
    node.focus();

    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        requestClose();
        return;
      }
      if (event.key !== "Tab") return;
      // The pane remounts when the category changes, so the live list is
      // read on every press rather than captured once.
      const focusable = Array.from(
        node.querySelectorAll<HTMLElement>(
          'button, [href], input, select, textarea, [tabindex]:not([tabindex="-1"])',
        ),
      ).filter((element) => !element.hasAttribute("disabled"));
      if (focusable.length === 0) return;
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      if (event.shiftKey && (document.activeElement === first || document.activeElement === node)) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    };

    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [requestClose]);

  const current = CATEGORIES.find((entry) => entry.id === category) ?? CATEGORIES[0];
  const checking = update.state === "checking";
  const downloading = update.state === "downloading";
  const words = updateWords(update, status?.version ?? null);
  const version = status?.version ?? "1.0.0";
  const report = diagnostics(status, settings, doctor, prefs, update);

  const openIssue = async (kind: "feature" | "bug") => {
    if (opening !== null) return;
    setOpening(kind);
    setFeedback(null);
    try {
      await onOpenUrl(feedbackUrl(kind, version, report));
      setFeedback({ tone: "ok", text: "Opened on GitHub \u2014 finish and submit it there." });
    } catch {
      setFeedback({
        tone: "bad",
        text: "Could not open your browser. The link is in Diagnostics if you need it.",
      });
    } finally {
      setOpening(null);
    }
  };

  return (
    <div
      className="prefs-scrim"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) requestClose();
      }}
    >
      <div
        ref={panel}
        className="prefs"
        role="dialog"
        aria-modal="true"
        aria-labelledby="prefs-title"
        tabIndex={-1}
      >
        <header className="prefs-head">
          <div className="prefs-head-title">
            <h2 id="prefs-title">Settings</h2>
            <span className="prefs-head-sub">Flit {version}</span>
          </div>
          <button
            type="button"
            className="btn btn-icon"
            onClick={requestClose}
            aria-label="Close Settings"
          >
            <CloseIcon size={15} />
          </button>
        </header>

        <div className="prefs-ask">
          <div className="prefs-ask-copy">
            <span className="prefs-ask-title">Missing something, or found a bug?</span>
            <span className="prefs-ask-sub">
              Opens a pre-filled GitHub issue in your browser. You write the
              details and submit it there.
            </span>
          </div>
          <div className="prefs-ask-actions">
            <button
              type="button"
              className="btn btn-quiet"
              disabled={opening !== null}
              onClick={() => void openIssue("feature")}
            >
              <StarIcon size={13} />
              {opening === "feature" ? "Opening\u2026" : "Request a feature"}
            </button>
            <button
              type="button"
              className="btn btn-quiet"
              disabled={opening !== null}
              onClick={() => void openIssue("bug")}
            >
              <AlertIcon size={13} />
              {opening === "bug" ? "Opening\u2026" : "Submit an issue"}
            </button>
          </div>
          {feedback !== null ? (
            <p
              className={
                feedback.tone === "ok"
                  ? "prefs-ask-status"
                  : "prefs-ask-status is-bad"
              }
              role={feedback.tone === "bad" ? "alert" : "status"}
            >
              {feedback.text}
            </p>
          ) : null}
        </div>

        <div className="prefs-body">
          <nav className="prefs-rail" aria-label="Settings sections">
            {CATEGORIES.map((entry) => {
              const Icon = entry.icon;
              return (
                <button
                  key={entry.id}
                  type="button"
                  className="prefs-tab"
                  aria-current={entry.id === category ? "page" : undefined}
                  onClick={() => {
                    setCategory(entry.id);
                    setConfirm(null);
                  }}
                >
                  <Icon size={15} />
                  {entry.label}
                </button>
              );
            })}
          </nav>

          <div
            className="prefs-pane"
            role="region"
            aria-label={current.label}
            key={category}
          >
            <PaneHead title={current.label} lede={current.lede} />

            {category === "general" ? (
              <>
                <Card title="Identity">
                  <NameHead status={status} onRename={onRename} />

                  {settings !== null ? (
                    <DeviceTypeRow
                      current={settings.deviceType}
                      onChoose={onDeviceType}
                    />
                  ) : null}

                  <Row
                    label="Fingerprint"
                    value={
                      status === null
                        ? null
                        : `${shortFingerprint(status.fingerprint)}\u2026`
                    }
                    mono
                  >
                    {status !== null ? (
                      <CopyButton text={status.fingerprint} />
                    ) : null}
                  </Row>

                  <p className="setting-note">
                    Other devices see this name. Anyone can type any name, so
                    the fingerprint &mdash; not the name &mdash; is what Flit
                    pins on the first send.
                  </p>
                </Card>

                <Card title="Appearance">
                  <ChoiceRow
                    label="Theme"
                    value={prefs.theme}
                    choices={THEMES}
                    onChange={(theme) => onEditPrefs({ theme })}
                  />
                  <p className="setting-note">
                    System follows Windows and changes with it, even while the
                    window is open.
                  </p>

                  <SwitchRow
                    label="Reduce motion"
                    detail={prefs.reduceMotion ? "On" : "Off"}
                    checked={prefs.reduceMotion}
                    onChange={(enabled) =>
                      onEditPrefs({ reduceMotion: enabled })
                    }
                  />
                  <p className="setting-note">
                    Entrances become cuts and progress still moves; nothing
                    bounces. Windows&rsquo; own reduced-motion setting is
                    honoured whether this is on or off.
                  </p>
                </Card>

                <Card title="Window">
                  <SwitchRow
                    label="Keep running in the tray"
                    detail={
                      settings?.keepRunning === false
                        ? "Off \u2014 closing the window quits Flit"
                        : "On \u2014 closing the window hides it, still receiving"
                    }
                    checked={settings?.keepRunning ?? true}
                    onChange={onKeepRunning}
                  />
                  <p className="setting-note">
                    With this off, the close button quits Flit and other
                    devices can no longer send to it until you open it again.
                  </p>
                </Card>
              </>
            ) : null}

            {category === "transfers" ? (
              <>
                <Card title="Receiving">
                  <SwitchRow
                    label="Accept every device without asking"
                    detail={
                      policy.autoAccept
                        ? "On"
                        : policy.trusted.length > 0
                          ? `Asks first \u00b7 ${policy.trusted.length} trusted`
                          : "Asks first"
                    }
                    checked={policy.autoAccept}
                    onChange={onAutoAccept}
                  />
                  <p className="setting-note">
                    Off is the default. While it is off, Flit asks before each
                    transfer except for the devices you trust below.
                  </p>

                  <SwitchRow
                    label="Tell me when a file arrives"
                    detail={
                      settings?.notifications
                        ? "On"
                        : "Off \u2014 the window comes forward instead"
                    }
                    checked={settings?.notifications ?? true}
                    onChange={onNotifications}
                  />
                  <p className="setting-note">
                    One notification when a device asks to send something, and
                    one when a receive finishes. Nothing for progress you can
                    already see.
                  </p>
                </Card>

                <Card title="Trusted devices">
                  <Trusted
                    policy={policy}
                    devices={devices}
                    onForget={onForget}
                  />
                </Card>

                <Card title="Sending">
                  <SwitchRow
                    label="Ask before sending"
                    detail={
                      prefs.askBeforeSending
                        ? "On \u2014 names the items and the destination"
                        : "Off \u2014 one click sends"
                    }
                    checked={prefs.askBeforeSending}
                    onChange={(enabled) =>
                      onEditPrefs({ askBeforeSending: enabled })
                    }
                  />
                  <p className="setting-note">
                    The confirmation shows the items, where they are going and
                    how much is moving. Cancel leaves everything in the tray.
                  </p>

                  <SwitchRow
                    label="Remember the last device"
                    detail={
                      prefs.rememberDevice
                        ? "On \u2014 selected again when it is nearby"
                        : "Off"
                    }
                    checked={prefs.rememberDevice}
                    onChange={(enabled) =>
                      onEditPrefs({ rememberDevice: enabled })
                    }
                  />
                  <p className="setting-note">
                    Only the fingerprint is remembered, and only as a starting
                    point for the next send. The key is still what Flit pins.
                  </p>
                </Card>

                <Card title="Received files">
                  <Row label="Receive folder" value={status?.root ?? null} mono>
                    <button
                      type="button"
                      className="btn btn-quiet"
                      onClick={onChangeFolder}
                    >
                      Change
                    </button>
                    <button
                      type="button"
                      className="btn btn-quiet"
                      onClick={onOpenFolder}
                    >
                      Open
                    </button>
                  </Row>

                  <SwitchRow
                    label="Open the folder when a transfer finishes"
                    detail={prefs.openFolderAfterReceive ? "On" : "Off"}
                    checked={prefs.openFolderAfterReceive}
                    onChange={(enabled) =>
                      onEditPrefs({ openFolderAfterReceive: enabled })
                    }
                  />
                  <p className="setting-note">
                    Received files are already saved to this folder. This only
                    opens it once the last file is in place.
                  </p>
                </Card>
              </>
            ) : null}

            {category === "network" ? (
              <>
                <Card title="Connection">
                  <Row
                    label="This device"
                    value={
                      status === null
                        ? null
                        : `${verdict(status)} \u00b7 ${hostPart(status.addr)}`
                    }
                  />

                  {settings !== null ? (
                    <>
                      <SwitchRow
                        label="Discovery"
                        detail={
                          settings.discovery
                            ? "On \u00b7 announced to this network"
                            : "Off \u00b7 connect by address"
                        }
                        checked={settings.discovery}
                        onChange={onDiscovery}
                      />
                      <p className="setting-note">
                        Off means no announce and no listening for announces.
                        Addresses and pinned devices still work.
                      </p>
                    </>
                  ) : null}
                </Card>

                {settings !== null ? (
                  <Card title="Ports">
                    <Ports settings={settings} onSave={onPorts} />
                  </Card>
                ) : null}

                <Card title="Network checks">
                  <DoctorView
                    doctor={doctor}
                    onRefresh={onRefreshDoctor}
                    embedded
                  />
                </Card>
              </>
            ) : null}

            {category === "updates" ? (
              <>
                <Card title="New versions">
                  <SwitchRow
                    label="Look for new versions"
                    detail={
                      settings === null || settings.updates
                        ? "On"
                        : "Off \u2014 check yourself when you like"
                    }
                    checked={settings?.updates ?? true}
                    onChange={(enabled) => onUpdates(enabled)}
                  />
                  <p className="setting-note">
                    One check after the window opens, and never anything before
                    a launch. It carries no identifier and says nothing about
                    this device.
                  </p>

                  <div className="setting-row">
                    <div className="setting-body">
                      <span className="setting-label">{words.headline}</span>
                      {words.detail === null ? null : (
                        <span className="setting-value">{words.detail}</span>
                      )}
                    </div>
                    {update.state === "found" ? (
                      <button
                        type="button"
                        className="btn btn-accent"
                        onClick={onInstallUpdate}
                      >
                        Install and restart
                      </button>
                    ) : (
                      <button
                        type="button"
                        className="btn btn-quiet"
                        onClick={onCheckUpdate}
                        disabled={checking || downloading}
                      >
                        Check now
                      </button>
                    )}
                  </div>

                  <p className="setting-note">
                    A download is checked against Flit&rsquo;s own signature
                    before it runs. The Windows installer is not
                    Authenticode-signed, so SmartScreen may still warn on a
                    first install.
                  </p>
                </Card>
              </>
            ) : null}

            {category === "privacy" ? (
              <>
                <Card title="On this device">
                  {confirm === "history" ? (
                    <ConfirmAction
                      question="Remove every row from History? Files already received stay where they are."
                      confirm="Clear history"
                      onCancel={() => setConfirm(null)}
                      onConfirm={() => {
                        setConfirm(null);
                        onClearHistory();
                      }}
                    />
                  ) : (
                    <Row
                      label="History"
                      value="Received and sent rows in this window"
                    >
                      <button
                        type="button"
                        className="btn btn-quiet"
                        onClick={() => setConfirm("history")}
                      >
                        Clear
                      </button>
                    </Row>
                  )}

                  {confirm === "trusted" ? (
                    <ConfirmAction
                      question={`Forget all ${policy.trusted.length} trusted devices? They will ask again next time.`}
                      confirm="Forget all"
                      onCancel={() => setConfirm(null)}
                      onConfirm={() => {
                        setConfirm(null);
                        for (const fingerprint of policy.trusted) {
                          onForget(fingerprint);
                        }
                      }}
                    />
                  ) : (
                    <Row
                      label="Trusted devices"
                      value={
                        policy.trusted.length === 0
                          ? "None yet"
                          : `${policy.trusted.length} can send without asking`
                      }
                    >
                      <button
                        type="button"
                        className="btn btn-quiet"
                        disabled={policy.trusted.length === 0}
                        onClick={() => setConfirm("trusted")}
                      >
                        Forget all
                      </button>
                    </Row>
                  )}
                </Card>

                <Card title="Diagnostics">
                  <Row
                    label="Diagnostic report"
                    value="Version, identity and network checks in one copyable block"
                  >
                    <CopyButton text={report} label="Copy" />
                  </Row>
                  <p className="setting-note">
                    Flit keeps running in the tray when the window is closed,
                    so this device stays reachable. Nothing about it is sent to
                    a server.
                  </p>
                </Card>
              </>
            ) : null}

            {category === "about" ? (
              <>
                <Card title="Flit">
                  <Row
                    label="Version"
                    value={
                      status === null ? null : `Flit ${status.version}`
                    }
                  />
                  <Row
                    label="Protocol"
                    value={
                      status === null ? null : `Version ${status.proto}`
                    }
                  />
                  <Row label="License" value="MIT or Apache-2.0" />
                </Card>

                <Card title="Links">
                  <Row
                    label="Source code"
                    value={SOURCE_URL.replace("https://", "")}
                  >
                    <CopyButton text={SOURCE_URL} label="Copy link" />
                  </Row>
                  <p className="setting-note">
                    Files move over the local network and are pinned to keys,
                    not names. Nothing is uploaded, and there is no account.
                  </p>
                </Card>
              </>
            ) : null}
          </div>
        </div>
      </div>
    </div>
  );
}
