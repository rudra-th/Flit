import { useEffect, useState } from "react";

import { DeviceRow } from "../components/DeviceRow";
import { HistoryHead, HistoryRow } from "../components/HistoryRow";
import {
  AddressIcon,
  AlertIcon,
  BrowserIcon,
  ClipboardIcon,
  FileIcon,
  FolderIcon,
  MessageIcon,
} from "../components/Icons";
import { MessageDialog } from "../components/MessageDialog";
import { SharePanel } from "../components/SharePanel";
import { TransferStage } from "../components/TransferStage";
import { Tray } from "../components/Tray";
import { shortFingerprint } from "../lib/format";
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
  stage,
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
  onRetry,
  onDoneStage,
  onResend,
  onOpenHistory,
  onOpenNetwork,
}: {
  status: Status | null;
  devices: Device[];
  selected: string[];
  tray: TrayEntry[];
  /** The batch the stage is showing, oldest first. Empty when the tray has the
   * slot back. */
  stage: Transfer[];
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
  onRetry: (id: number) => void;
  onDoneStage: () => void;
  onResend: (entry: HistoryEntry) => void;
  onOpenHistory: () => void;
  onOpenNetwork: () => void;
}) {
  const [now, setNow] = useState(() => Date.now());
  const [messaging, setMessaging] = useState(false);

  // "Today 14:02" goes stale if the window is left open. One minute is enough
  // for a recency label and costs nothing.
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 60_000);
    return () => window.clearInterval(timer);
  }, []);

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

  // A staged message is the one payload that can be edited rather than only
  // removed, so the dialog opens on what is already there.
  const stagedText = tray.find((entry) => entry.text !== undefined)?.text;

  return (
    <div className="page">
      <header className="title-row">
        <div>
          <h1>Send</h1>
          <p className="title-note">{finding}</p>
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

      {stage.length === 0 ? (
        <div className="intents" role="group" aria-label="What to send">
          <button
            type="button"
            className="intent"
            onClick={onAdd}
            title="Choose files to add to the tray"
          >
            <FileIcon size={14} />
            Files
          </button>
          <button
            type="button"
            className="intent"
            onClick={onAddFolder}
            title="Choose a folder to send as a folder"
          >
            <FolderIcon size={14} />
            Folder
          </button>
          <button
            type="button"
            className="intent"
            onClick={() => setMessaging(true)}
            title="Write or paste a note that travels as a text file"
          >
            <MessageIcon size={14} />
            Message
          </button>
          <button
            type="button"
            className="intent"
            onClick={onPaste}
            title="Send whatever is on your clipboard as text"
          >
            <ClipboardIcon size={14} />
            Paste
          </button>
          {share === null ? (
            <button
              type="button"
              className="intent intent-quiet"
              onClick={onShare}
              disabled={sharing}
              title="Show files at an address any browser on this network can open"
            >
              <BrowserIcon size={14} />
              {sharing ? "Opening…" : "Share in a browser"}
            </button>
          ) : null}
        </div>
      ) : null}

      <div className={stage.length === 0 ? "send-payload" : "section-gap"}>
        {stage.length > 0 ? (
          <TransferStage
            transfers={stage}
            onCancel={onCancel}
            onRetry={onRetry}
            onDone={onDoneStage}
          />
        ) : (
          <Tray
            entries={tray}
            target={target}
            canSend={manual !== null || chosen.length > 0}
            onRemove={onRemove}
            onClear={onClear}
            onSend={() => onSend()}
          />
        )}
      </div>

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

      {messaging ? (
        <MessageDialog
          initial={stagedText}
          onAdd={onAddText}
          onClose={() => setMessaging(false)}
        />
      ) : null}
    </div>
  );
}