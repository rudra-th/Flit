import { useEffect, useState } from "react";

import { DeviceRow } from "../components/DeviceRow";
import { HistoryHead, HistoryRow } from "../components/HistoryRow";
import {
  AddressIcon,
  AlertIcon,
  BrowserIcon,
  CopyIcon,
  PlusIcon,
} from "../components/Icons";
import { Lane } from "../components/Lane";
import { SharePanel } from "../components/SharePanel";
import { Tray } from "../components/Tray";
import { rate, shortFingerprint } from "../lib/format";
import type { AddressTarget } from "../components/AddressDialog";
import type {
  Device,
  HistoryEntry,
  Share,
  Status,
  Transfer,
  TrayEntry,
} from "../lib/types";

/** The screen answers one question first: where can this go, right now?
 *
 * Devices are the hero and the widest thing on the page. What you are sending
 * sits under them at the same width, so the two halves of the decision read as
 * one block. Transfers appear only while there is something to watch, and
 * recent sends only once there is history: an empty panel is not information. */
export function SendView({
  status,
  devices,
  selected,
  tray,
  transfers,
  history,
  share,
  sharing,
  manual,
  onSelect,
  onSelectByAddress,
  onPin,
  onTrust,
  onOpenAddress,
  onClearAddress,
  onAdd,
  onAddFolder,
  onAddText,
  onPaste,
  onShare,
  onStopShare,
  onRemove,
  onClear,
  onSend,
  onCancel,
  onResend,
  onOpenHistory,
  onOpenNetwork,
}: {
  status: Status | null;
  devices: Device[];
  selected: string[];
  tray: TrayEntry[];
  transfers: Transfer[];
  history: HistoryEntry[];
  share: Share | null;
  sharing: boolean;
  manual: AddressTarget | null;
  onSelect: (device: Device) => void;
  onSelectByAddress: (device: Device) => void;
  onPin: (device: Device, pinned: boolean) => void;
  onTrust: (device: Device, trusted: boolean) => void;
  onOpenAddress: () => void;
  onClearAddress: () => void;
  onAdd: () => void;
  onAddFolder: () => void;
  onAddText: (text: string) => void;
  onPaste: () => void;
  onShare: () => void;
  onStopShare: () => void;
  onRemove: (entry: TrayEntry) => void;
  onClear: () => void;
  onSend: () => void;
  onCancel: (id: number) => void;
  onResend: (entry: HistoryEntry) => void;
  onOpenHistory: () => void;
  onOpenNetwork: () => void;
}) {
  const [now, setNow] = useState(() => Date.now());

  // "Today 14:02" goes stale if the window is left open. One minute is enough
  // for a recency label and costs nothing.
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 60_000);
    return () => window.clearInterval(timer);
  }, []);

  const running = transfers.filter((transfer) => transfer.state === "running");
  const online = devices.filter((device) => device.online);
  const pinnedRows = devices.filter((device) => device.pinned);
  const nearbyRows = devices.filter((device) => device.online && !device.pinned);
  const chosen = devices.filter(
    (device) => device.deviceId !== null && selected.includes(device.deviceId),
  );
  const target =
    manual !== null
      ? (manual.label ?? manual.addr)
      : chosen.length === 1
        ? chosen[0].alias
        : chosen.length > 1
          ? `${chosen.length} devices`
          : null;
  const discovery = status?.discovery;

  const finding =
    discovery?.state === "unavailable" ? (
      <>
        Multicast is blocked here.{" "}
        <button type="button" className="link" onClick={onOpenAddress}>
          Send by address
        </button>{" "}
        instead. <strong>Receiving is not affected.</strong>
      </>
    ) : discovery?.state === "off" ? (
      <>
        Discovery is off.{" "}
        <button type="button" className="link" onClick={onOpenAddress}>
          Connect by address
        </button>
        .
      </>
    ) : online.length === 0 ? (
      <>
        No device has answered yet.{" "}
        <strong>Check the other device is running Flit.</strong>
      </>
    ) : (
      <>
        <strong>
          {online.length === 1 ? "1 device" : `${online.length} devices`}
        </strong>{" "}
        {discovery?.state === "running"
          ? "on the local network"
          : "already found"}
      </>
    );

  const row = (device: Device) => (
    <DeviceRow
      key={device.fingerprint}
      device={device}
      selected={device.deviceId !== null && selected.includes(device.deviceId)}
      onSelect={() =>
        device.online && device.deviceId !== null
          ? onSelect(device)
          : onSelectByAddress(device)
      }
      onPin={(pinned) => onPin(device, pinned)}
      onTrust={(trusted) => onTrust(device, trusted)}
    />
  );

  return (
    <div className="page">
      <header className="title-row">
        <div>
          <h1>Send</h1>
          <p className="title-note">{finding}</p>
        </div>
        <div className="title-actions">
          <button
            type="button"
            className="btn btn-quiet"
            onClick={onPaste}
            title="Send whatever is on your clipboard as text"
          >
            <CopyIcon size={13} />
            Paste
          </button>
          {share === null ? (
            <button
              type="button"
              className="btn btn-quiet"
              onClick={onShare}
              disabled={sharing}
              title="Show files at an address any browser on this network can open"
            >
              <BrowserIcon size={13} />
              {sharing ? "Opening…" : "Share in a browser"}
            </button>
          ) : null}
          <button type="button" className="btn" onClick={onAdd}>
            <PlusIcon size={14} />
            Add files
          </button>
        </div>
      </header>

      {share !== null ? (
        <SharePanel share={share} onStop={onStopShare} />
      ) : null}

      <section className="panel" aria-label="Devices">
        {pinnedRows.length > 0 ? (
          <>
            <div className="section-label">
              Pinned
              <span className="count">{pinnedRows.length}</span>
              <span className="right">kept, online or not</span>
            </div>
            <div className="devices">{pinnedRows.map(row)}</div>
          </>
        ) : null}

        {/* A typed address is not a nearby device, and counting it as one would
         * make the list's own number wrong. It gets its own group above them. */}
        {manual !== null ? (
          <>
            <div className="section-label">
              Address
              <span className="right">not announced nearby</span>
            </div>
            <div className="manual-target">
              <span className="manual-icon" aria-hidden>
                <AddressIcon size={16} />
              </span>
              <span className="manual-body">
                <span className="manual-name">
                  {manual.label ?? manual.addr}
                </span>
                <span className="manual-key">
                  {manual.label !== undefined ? (
                    <span className="mono">{manual.addr}</span>
                  ) : null}
                  {manual.label !== undefined ? " · " : null}
                  key {shortFingerprint(manual.fingerprint)}&hellip; ·{" "}
                  {manual.pinned === true
                    ? "pinned, sent by its saved address"
                    : "chosen by address"}
                </span>
              </span>
              <button
                type="button"
                className="btn btn-quiet manual-action"
                onClick={onOpenAddress}
              >
                Change
              </button>
              <button
                type="button"
                className="btn btn-quiet manual-action"
                onClick={onClearAddress}
              >
                Remove
              </button>
            </div>
          </>
        ) : null}

        {manual === null || nearbyRows.length > 0 ? (
          <>
            <div className="section-label">
              Nearby
              <span className="count">{nearbyRows.length}</span>
              <span className="right">
                {manual === null && nearbyRows.length > 0 ? (
                  <button
                    type="button"
                    className="link"
                    onClick={onOpenAddress}
                    title="Send to a device whose announcement did not arrive"
                  >
                    Send by address
                  </button>
                ) : (
                  ""
                )}
              </span>
            </div>

            {nearbyRows.length === 0 ? (
              <div className="devices-empty">
                <AlertIcon size={18} />
                <span>
                  <strong>Nothing nearby.</strong> Both devices must be on the
                  same network.{" "}
                  <button type="button" className="link" onClick={onOpenAddress}>
                    Send by address
                  </button>{" "}
                  <span className="dot">·</span>{" "}
                  <button type="button" className="link" onClick={onOpenNetwork}>
                    Check the network
                  </button>
                </span>
              </div>
            ) : (
              <div className="devices">{nearbyRows.map(row)}</div>
            )}
          </>
        ) : null}
      </section>

      <div className="section-gap">
        <Tray
          entries={tray}
          target={target}
          canSend={manual !== null || chosen.length > 0}
          onAdd={onAdd}
          onAddFolder={onAddFolder}
          onAddText={onAddText}
          onRemove={onRemove}
          onClear={onClear}
          onSend={() => onSend()}
        />
      </div>

      {transfers.length > 0 ? (
        <section className="panel section-gap" aria-label="Transfers">
          <div className="panel-head">
            <span className="panel-title">Transfers</span>
            <span className="panel-meta">
              {running.length > 0
                ? `${running.length} running${
                    running.length > 1
                      ? ` · ${rate(running.reduce((sum, item) => sum + item.rate, 0))}`
                      : ""
                  }`
                : `${transfers.length} this session`}
            </span>
          </div>
          <div className="lanes">
            {[...transfers]
              .sort((a, b) => b.startedAt - a.startedAt)
              .map((transfer) => (
                <Lane
                  key={transfer.id}
                  transfer={transfer}
                  onCancel={() => onCancel(transfer.id)}
                />
              ))}
          </div>
        </section>
      ) : null}

      {history.some((entry) => entry.direction === "sent") ? (
        <section className="panel section-gap" aria-label="Recent sends">
          <div className="panel-head">
            <span className="panel-title">Recent</span>
            <button
              type="button"
              className="btn btn-quiet panel-link"
              onClick={onOpenHistory}
            >
              All history
            </button>
          </div>
          <div className="rows">
            <HistoryHead />
            {history
              .filter((entry) => entry.direction === "sent")
              .slice(0, 3)
              .map((entry) => (
                <HistoryRow
                  key={`${entry.at}-${entry.fingerprint}`}
                  entry={entry}
                  now={now}
                  onResend={onResend}
                />
              ))}
          </div>
        </section>
      ) : null}
    </div>
  );
}