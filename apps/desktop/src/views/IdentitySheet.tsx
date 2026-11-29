import { useState, type FormEvent, type ReactNode } from "react";

import { CopyButton } from "../components/CopyButton";
import { Sheet } from "../components/Sheet";
import { hostPart, percent, shortFingerprint, bytes } from "../lib/format";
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

/** The two panes behind the chip: what this device is, and why the network is
 * or is not working. Network is a detail of identity, so it lives a step in. */
type Pane = "identity" | "network";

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

/** The name as the sheet's one heading, with the control that changes it.
 * Saving restarts the shell, because the announce is fixed when the receiver
 * starts. */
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
        <label className="setting-label" htmlFor="device-name">
          Name
        </label>
        <span className="name-form-row">
          <input
            id="device-name"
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

/** The two rules receiving follows: one switch, and the keys the person chose
 * to trust. Off is the default and it is the honest one: a file that lands
 * cannot be taken back from here. */
function Receiving({
  policy,
  settings,
  devices,
  onAutoAccept,
  onNotifications,
  onForget,
}: {
  policy: ReceivingPolicy;
  settings: Settings | null;
  devices: Device[];
  onAutoAccept: (enabled: boolean) => void;
  onNotifications: (enabled: boolean) => void;
  onForget: (fingerprint: string) => void;
}) {
  const trusted = policy.trusted;
  const told = settings?.notifications ?? true;

  return (
    <section className="sheet-section" aria-label="Receiving">
      <h3 className="sheet-section-title">Receiving</h3>

      <div className="setting-row">
        <div className="setting-body">
          <span className="setting-label">Accept every device without asking</span>
          <span className="setting-value">
            {policy.autoAccept
              ? "On"
              : trusted.length > 0
                ? `Asks first · ${trusted.length} trusted`
                : "Asks first"}
          </span>
        </div>
        <button
          type="button"
          role="switch"
          aria-checked={policy.autoAccept}
          aria-label="Accept every device without asking"
          className="switch"
          onClick={() => onAutoAccept(!policy.autoAccept)}
        >
          <span className="switch-knob" aria-hidden />
        </button>
      </div>

      <p className="setting-note">
        Off is the default. While it is off, Flit asks before each transfer
        except for the devices you trust below.
      </p>

      <div className="setting-row">
        <div className="setting-body">
          <span className="setting-label">Tell me when a file arrives</span>
          <span className="setting-value">
            {told ? "On" : "Off — the window comes forward instead"}
          </span>
        </div>
        <button
          type="button"
          role="switch"
          aria-checked={told}
          aria-label="Tell me when a file arrives"
          className="switch"
          onClick={() => onNotifications(!told)}
        >
          <span className="switch-knob" aria-hidden />
        </button>
      </div>

      <p className="setting-note">
        One notification when a device asks to send something, and one when a
        receive finishes. Nothing for progress you can already see.
      </p>

      <div className="sheet-subhead">Trusted devices</div>
      {trusted.length === 0 ? (
        <p className="setting-note">
          None yet. Tick &ldquo;Always accept from this device&rdquo; on a
          transfer to add one.
        </p>
      ) : (
        <ul className="trusted">
          {trusted.map((fingerprint) => {
            // A remembered name is the current one, which is easier to
            // recognise than a key and grants nothing on its own.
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
      )}
    </section>
  );
}

/**
 * Looking for a newer version, and installing one.
 *
 * The switch and the button are separate on purpose: checking by hand must not
 * sign a person up for automatic checks. A switch that checks the moment it is
 * turned on is the only way to tell it took.
 */
function Updates({
  settings,
  version,
  update,
  onUpdates,
  onCheck,
  onInstall,
}: {
  settings: Settings | null;
  version: string | null;
  update: UpdateState;
  onUpdates: (enabled: boolean) => void;
  onCheck: () => void;
  onInstall: () => void;
}) {
  const auto = settings?.updates ?? false;
  const checking = update.state === "checking";
  const downloading = update.state === "downloading";

  let headline = "New versions";
  let detail: string | null = null;
  if (checking) {
    headline = "Checking\u2026";
  } else if (update.state === "newest") {
    headline = `Flit ${version ?? "this build"} is the newest version.`;
  } else if (update.state === "found") {
    headline = `Flit ${update.info.version} is available.`;
  } else if (downloading) {
    headline = "Downloading the update";
    const { downloaded, total } = update.progress;
    detail =
      total === null
        ? bytes(downloaded)
        : `${bytes(downloaded)} of ${bytes(total)} \u00b7 ${percent(downloaded, total)}%`;
  } else if (update.state === "failed") {
    headline = "The check did not finish.";
    detail = update.reason;
  }

  return (
    <section className="sheet-section" aria-label="Updates">
      <div className="sheet-subhead">Updates</div>

      <div className="setting-row">
        <div className="setting-body">
          <span className="setting-label">Look for new versions</span>
          <span className="setting-value">
            {auto ? "On" : "Off \u2014 check yourself when you like"}
          </span>
        </div>
        <button
          type="button"
          role="switch"
          aria-checked={auto}
          aria-label="Look for new versions"
          className="switch"
          onClick={() => onUpdates(!auto)}
        >
          <span className="switch-knob" aria-hidden />
        </button>
      </div>

      <div className="setting-row">
        <div className="setting-body">
          <span className="setting-label">{headline}</span>
          {detail === null ? null : (
            <span className="setting-value">{detail}</span>
          )}
        </div>
        {update.state === "found" ? (
          <button
            type="button"
            className="btn btn-accent"
            onClick={onInstall}
          >
            Install and restart
          </button>
        ) : (
          <button
            type="button"
            className="btn btn-quiet"
            onClick={onCheck}
            disabled={checking || downloading}
          >
            Check now
          </button>
        )}
      </div>

      <p className="setting-note">
        A download is checked against Flit's own signature before it runs. The
        Windows installer is not Authenticode-signed, so SmartScreen may still
        warn on a first install.
      </p>
    </section>
  );
}

/** Who this device is to everyone else: the name they see, the fingerprint
 * they pin, where it answers, and the network behind it. */
export function IdentitySheet({
  status,
  policy,
  devices,
  settings,
  doctor,
  initialPane = "identity",
  onRefreshDoctor,
  onRename,
  onAutoAccept,
  onForget,
  onDeviceType,
  onDiscovery,
  onPorts,
  onNotifications,
  onUpdates,
  update,
  onCheckUpdate,
  onInstallUpdate,
  onOpenFolder,
  onChangeFolder,
  onClose,
}: {
  status: Status | null;
  policy: ReceivingPolicy;
  devices: Device[];
  settings: Settings | null;
  doctor: Doctor | null;
  /** The pane to open on. "Check the network" asks for the network one. */
  initialPane?: Pane;
  onRefreshDoctor: () => void;
  onRename: (name: string) => Promise<void>;
  onAutoAccept: (enabled: boolean) => void;
  onForget: (fingerprint: string) => void;
  onDeviceType: (kind: DeviceType) => void;
  onDiscovery: (enabled: boolean) => void;
  onPorts: (control: number, discovery: number) => void;
  onNotifications: (enabled: boolean) => void;
  onUpdates: (enabled: boolean) => void;
  update: UpdateState;
  onCheckUpdate: () => void;
  onInstallUpdate: () => void;
  onOpenFolder: () => void;
  onChangeFolder: () => void;
  onClose: () => void;
}) {
  const [pane, setPane] = useState<Pane>(initialPane);

  return (
    <Sheet
      title={pane === "network" ? "Network" : "This device"}
      onClose={onClose}
    >
      {pane === "network" ? (
        <div className="sheet-pane">
          <button
            type="button"
            className="btn btn-quiet back-row"
            onClick={() => setPane("identity")}
          >
            <span aria-hidden>&lsaquo;</span> Back
          </button>

          {settings !== null ? (
            <section className="sheet-section" aria-label="Network settings">
              <div className="setting-row">
                <div className="setting-body">
                  <span className="setting-label">Discovery</span>
                  <span className="setting-value">
                    {settings.discovery
                      ? "On · announced to this network"
                      : "Off · connect by address"}
                  </span>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={settings.discovery}
                  aria-label="Discovery"
                  className="switch"
                  onClick={() => onDiscovery(!settings.discovery)}
                >
                  <span className="switch-knob" aria-hidden />
                </button>
              </div>
              <p className="setting-note">
                Off means no announce and no listening for announces. Addresses
                and pinned devices still work.
              </p>

              <details className="advanced">
                <summary>Advanced</summary>
                <Ports settings={settings} onSave={onPorts} />
              </details>
            </section>
          ) : null}

          <DoctorView doctor={doctor} onRefresh={onRefreshDoctor} embedded />
        </div>
      ) : (
        <>
          <section className="sheet-section" aria-label="Identity">
            <NameHead status={status} onRename={onRename} />
            <p className="setting-note">
              Other devices see this name. Anyone can type any name, so the
              fingerprint &mdash; not the name &mdash; is what Flit pins on the
              first send.
            </p>

            <Row
              label="Fingerprint"
              value={
                status === null
                  ? null
                  : `${shortFingerprint(status.fingerprint)}…`
              }
              mono
            >
              {status !== null ? <CopyButton text={status.fingerprint} /> : null}
            </Row>

            <Row label="Listening" value={status?.addr ?? null} mono>
              {status !== null ? <CopyButton text={status.addr} /> : null}
            </Row>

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
                Open folder
              </button>
            </Row>

            {settings !== null ? (
              <DeviceTypeRow
                current={settings.deviceType}
                onChoose={onDeviceType}
              />
            ) : null}

            <button
              type="button"
              className="setting-row interactive"
              onClick={() => setPane("network")}
              title="Check what the network is doing"
            >
              <span className="setting-body">
                <span className="setting-label">Network</span>
                <span className="setting-value">
                  {verdict(status)}
                  {status !== null ? ` · ${hostPart(status.addr)}` : ""}
                </span>
              </span>
              <span className="setting-chevron" aria-hidden>
                &rsaquo;
              </span>
            </button>

            <Updates
              settings={settings}
              version={status?.version ?? null}
              update={update}
              onUpdates={onUpdates}
              onCheck={onCheckUpdate}
              onInstall={onInstallUpdate}
            />

            <Row
              label="Build"
              value={
                status === null
                  ? null
                  : `Flit ${status.version} · protocol ${status.proto}`
              }
            />
          </section>

          <Receiving
            policy={policy}
            settings={settings}
            devices={devices}
            onAutoAccept={onAutoAccept}
            onNotifications={onNotifications}
            onForget={onForget}
          />

          <p className="sheet-foot">
            Flit keeps running in the tray when the window is closed, so this
            device stays reachable. Nothing about it is sent to a server.
          </p>
        </>
      )}
    </Sheet>
  );
}
