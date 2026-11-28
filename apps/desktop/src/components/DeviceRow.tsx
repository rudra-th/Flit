import { deviceKind, hostPart } from "../lib/format";
import type { Peer } from "../lib/types";
import { CheckIcon } from "./Icons";
import { Monogram } from "./Monogram";

const SOURCE: Record<Peer["source"], string> = {
  multicast: "nearby",
  scan: "found by scan",
  manual: "by address",
};

/** One reachable device as a row in a list rather than a card: the whole row
 * is the target, and a double-click still sends straight to it.
 *
 * The name is the device's own label, so it is recognition, not proof; the
 * fingerprint behind it is what the shell pins on the first send. */
export function DeviceRow({
  peer,
  selected,
  onSelect,
  onSend,
}: {
  peer: Peer;
  selected: boolean;
  onSelect: () => void;
  onSend: () => void;
}) {
  return (
    <button
      type="button"
      className="device-row"
      aria-pressed={selected}
      aria-label={`${peer.alias}, ${deviceKind(peer.deviceType)} at ${peer.addr}. ${
        selected ? "Chosen." : "Choose as a destination."
      }`}
      title={
        selected
          ? "Chosen. Double-click sends to this device alone."
          : "Choose as a destination. Double-click sends now."
      }
      onClick={onSelect}
      onDoubleClick={onSend}
    >
      <Monogram name={peer.alias} />
      <span className="device-body">
        <span className="device-name">{peer.alias}</span>
        <span className="device-meta">
          <span>{deviceKind(peer.deviceType)}</span>
          <span className="dot" aria-hidden>
            &middot;
          </span>
          <span className="mono">{hostPart(peer.addr)}</span>
          <span className="dot" aria-hidden>
            &middot;
          </span>
          <span>{SOURCE[peer.source]}</span>
        </span>
      </span>
      <span className="device-check" data-on={selected} aria-hidden>
        {selected ? <CheckIcon size={13} /> : null}
      </span>
    </button>
  );
}
