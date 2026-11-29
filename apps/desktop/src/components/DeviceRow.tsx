import { useEffect, useRef, useState } from "react";

import { deviceKind, hostPart } from "../lib/format";
import type { Device } from "../lib/types";
import { CheckIcon, MoreIcon, StarIcon } from "./Icons";
import { Monogram } from "./Monogram";

const SOURCE: Record<string, string> = {
  multicast: "nearby",
  scan: "found by scan",
  manual: "by address",
};

/** One device as a row in a list rather than a card: the whole row is the
 * checkbox, the star pins, and nothing about it starts a transfer.
 *
 * The name is the device's own label, so it is recognition, not proof; the
 * fingerprint behind it is what the shell pins. A pinned device that is not
 * announcing keeps its row and its saved address, because a favourite that
 * vanishes from the list is not a favourite. */
export function DeviceRow({
  device,
  selected,
  onSelect,
  onPin,
  onTrust,
}: {
  device: Device;
  selected: boolean;
  onSelect: () => void;
  onPin: (pinned: boolean) => void;
  onTrust: (trusted: boolean) => void;
}) {
  const where = device.online
    ? hostPart(device.addr)
    : hostPart(device.lastAddr || device.addr);

  return (
    <div className="device-row" data-selected={selected}>
      <button
        type="button"
        className="device-hit"
        aria-pressed={selected}
        aria-label={`${device.alias}, ${
          device.deviceType === null ? "device" : deviceKind(device.deviceType)
        } at ${where}. ${selected ? "Chosen." : "Choose as a destination."}`}
        title={selected ? "Chosen. Click to remove." : "Choose as a destination."}
        onClick={onSelect}
      >
        <Monogram name={device.alias} />
        <span className="device-body">
          <span className="device-name">{device.alias}</span>
          <span className="device-meta">
            {device.deviceType !== null ? (
              <span>{deviceKind(device.deviceType)}</span>
            ) : null}
            <span className="dot" aria-hidden>
              &middot;
            </span>
            <span className="mono">{where}</span>
            <span className="dot" aria-hidden>
              &middot;
            </span>
            <span>
              {device.online
                ? SOURCE[device.source ?? "multicast"] ?? "nearby"
                : "not on this Wi-Fi"}
            </span>
          </span>
        </span>
        <span className="device-check" data-on={selected} aria-hidden>
          {selected ? <CheckIcon size={13} /> : null}
        </span>
      </button>

      <button
        type="button"
        className="device-star"
        aria-pressed={device.pinned}
        aria-label={device.pinned ? `Unpin ${device.alias}` : `Pin ${device.alias}`}
        title={
          device.pinned
            ? "Pinned. Kept at the top, reachable by its saved address."
            : "Pin this device. It stays at the top and can be reached offline."
        }
        onClick={() => onPin(!device.pinned)}
      >
        <StarIcon size={15} filled={device.pinned} />
      </button>

      {device.pinned ? (
        <DeviceMenu device={device} onTrust={onTrust} />
      ) : null}
    </div>
  );
}

/** The switches a pinned row carries that do not fit on the row itself.
 *
 * It is the trusted list surfaced where the person already is: turning it on
 * here is the same decision the identity sheet shows, and it is always about
 * this key. */
function DeviceMenu({
  device,
  onTrust,
}: {
  device: Device;
  onTrust: (trusted: boolean) => void;
}) {
  const [open, setOpen] = useState(false);
  const box = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const onDown = (event: MouseEvent) => {
      if (box.current !== null && !box.current.contains(event.target as Node)) {
        setOpen(false);
      }
    };
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") setOpen(false);
    };
    window.addEventListener("mousedown", onDown);
    window.addEventListener("keydown", onKey);
    return () => {
      window.removeEventListener("mousedown", onDown);
      window.removeEventListener("keydown", onKey);
    };
  }, [open]);

  return (
    <div className="device-menu-wrap" ref={box}>
      <button
        type="button"
        className="device-star device-more"
        aria-haspopup="menu"
        aria-expanded={open}
        aria-label={`Options for ${device.alias}`}
        title="More about this device"
        onClick={() => setOpen((current) => !current)}
      >
        <MoreIcon size={16} />
      </button>
      {open ? (
        <div className="device-menu" role="menu">
          <button
            type="button"
            role="menuitemcheckbox"
            aria-checked={device.trusted}
            onClick={() => {
              onTrust(!device.trusted);
              setOpen(false);
            }}
          >
            <span className="device-menu-check" data-on={device.trusted} aria-hidden>
              {device.trusted ? <CheckIcon size={11} /> : null}
            </span>
            Accept automatically
          </button>
          <p className="device-menu-note">
            Only this key. A changed key is a different device.
          </p>
        </div>
      ) : null}
    </div>
  );
}
