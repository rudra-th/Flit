import { useState, type FormEvent, type ReactNode } from "react";

import { CopyButton } from "../components/CopyButton";
import { Sheet } from "../components/Sheet";
import { hostPart, shortFingerprint } from "../lib/format";
import type { Doctor, Peer, ReceivingPolicy, Status } from "../lib/types";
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
  peers,
  onAutoAccept,
  onForget,
}: {
  policy: ReceivingPolicy;
  peers: Peer[];
  onAutoAccept: (enabled: boolean) => void;
  onForget: (fingerprint: string) => void;
}) {
  const trusted = policy.trusted;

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

      <div className="sheet-subhead">Trusted devices</div>
      {trusted.length === 0 ? (
        <p className="setting-note">
          None yet. Tick &ldquo;Always accept from this device&rdquo; on a
          transfer to add one.
        </p>
      ) : (
        <ul className="trusted">
          {trusted.map((fingerprint) => {
            // A live peer name is the current one, which is easier to
            // recognise than a key and grants nothing on its own.
            const live = peers.find(
              (peer) =>
                peer.fingerprint.toLowerCase() === fingerprint.toLowerCase(),
            );
            return (
              <li key={fingerprint}>
                <span className="trusted-name">
                  {live?.alias ?? "Trusted device"}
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

/** Who this device is to everyone else: the name they see, the fingerprint
 * they pin, where it answers, and the network behind it. */
export function IdentitySheet({
  status,
  policy,
  peers,
  doctor,
  onRefreshDoctor,
  onRename,
  onAutoAccept,
  onForget,
  onOpenFolder,
  onChangeFolder,
  onClose,
}: {
  status: Status | null;
  policy: ReceivingPolicy;
  peers: Peer[];
  doctor: Doctor | null;
  onRefreshDoctor: () => void;
  onRename: (name: string) => Promise<void>;
  onAutoAccept: (enabled: boolean) => void;
  onForget: (fingerprint: string) => void;
  onOpenFolder: () => void;
  onChangeFolder: () => void;
  onClose: () => void;
}) {
  const [pane, setPane] = useState<Pane>("identity");

  const discovery =
    status === null
      ? null
      : status.discovery.state === "running"
        ? "On"
        : status.discovery.state === "off"
          ? "Off"
          : "Blocked";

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

            <Row label="Discovery" value={discovery} />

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
            peers={peers}
            onAutoAccept={onAutoAccept}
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
