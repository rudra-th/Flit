import { bytes, duration, rate, when } from "../lib/format";
import type { HistoryEntry } from "../lib/types";
import { AlertIcon, CheckIcon } from "./Icons";

/** The folder a received file landed in.
 *
 * Both separators are accepted because the shell writes native paths, and the
 * window is also opened against the demo's forward-slash ones. An empty answer
 * means "say nothing", which is better than naming a folder that is not the
 * one the person will find. */
function landingFolder(path: string | undefined): string {
  if (!path) return "";
  const trimmed = path.replace(/[\\/]+$/, "");
  const parent = trimmed.slice(0, Math.max(trimmed.lastIndexOf("/"), trimmed.lastIndexOf("\\")));
  if (!parent) return "";
  return parent.slice(Math.max(parent.lastIndexOf("/"), parent.lastIndexOf("\\")) + 1);
}

/** One past transfer. Numbers are right-aligned in mono, the outcome is a word
 * and a state colour, and the reason (when there is one) sits under the device
 * name rather than in a tooltip nobody opens.
 *
 * A sent row and a received row share the columns, because they are the same
 * event seen from opposite ends: what moved, how much, and how it ended. Only
 * the action differs — one can be repeated, the other can be opened. */
export function HistoryRow({
  entry,
  now,
  lit,
  onResend,
  onOpen,
  onReveal,
}: {
  entry: HistoryEntry;
  /** Shared clock, so every row agrees on what "Today" means. */
  now?: number;
  /** Pointed at by a notification, for the moment after it was clicked. */
  lit?: boolean;
  /** Absent where the row is shown without actions, such as Recent. */
  onResend?: (entry: HistoryEntry) => void;
  onOpen?: (entry: HistoryEntry) => void;
  onReveal?: (entry: HistoryEntry) => void;
}) {
  const speed = entry.ms > 0 ? entry.bytes / (entry.ms / 1000) : 0;
  const received = entry.direction === "received";
  const who = entry.peer || "A device";
  // A receive has no error to explain, so the second line answers the other
  // question the row raises: where the file went.
  const folder = received ? landingFolder(entry.paths[0]) : "";

  return (
    <div className={lit ? "row row-lit" : "row"} data-at={entry.at}>
      <span className="when">{when(entry.at, now)}</span>

      <span className="who">
        <span className="who-text">
          <span className="name">{who}</span>
          {received ? (
            folder ? (
              <span className="sub">Saved in {folder}</span>
            ) : null
          ) : entry.ok ? null : (
            <span className="row-error">{entry.error}</span>
          )}
        </span>
      </span>

      <span className="num">{entry.files}</span>

      <span className="cell-stack">
        <span className="num">{bytes(entry.bytes)}</span>
        {/* There is no send clock on the receiving side, and inventing one
            would make a receive look measured when it was not. */}
        <span className="sub">{received ? "—" : duration(entry.ms)}</span>
      </span>

      <span className="num">{received ? "—" : rate(speed)}</span>

      <span className="outcome" data-ok={entry.ok}>
        {entry.ok ? <CheckIcon size={12} /> : <AlertIcon size={12} />}
        {received ? "Received" : entry.ok ? "Saved" : "Not sent"}
      </span>

      <span className={received ? "row-actions always" : "row-actions"}>
        {received ? (
          onOpen && onReveal ? (
            <>
              <button
                type="button"
                className="btn btn-quiet"
                onClick={() => onOpen(entry)}
                title="Open the first file that arrived"
              >
                Open
              </button>
              <button
                type="button"
                className="btn btn-quiet"
                onClick={() => onReveal(entry)}
                title="Show it in the file manager"
              >
                Show in folder
              </button>
            </>
          ) : null
        ) : entry.paths.length > 0 && onResend ? (
          <button
            type="button"
            className="btn btn-quiet"
            onClick={() => onResend(entry)}
            title={`Send the same items to ${who} again`}
          >
            Send again
          </button>
        ) : null}
      </span>
    </div>
  );
}

export function HistoryHead() {
  return (
    <div className="row row-head">
      <span>When</span>
      <span>Device</span>
      <span className="num">Files</span>
      <span className="num">Size</span>
      <span className="num">Rate</span>
      <span>Result</span>
      <span />
    </div>
  );
}
