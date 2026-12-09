import { useEffect, useMemo, useRef, useState } from "react";

import { HistoryHead, HistoryRow } from "../components/HistoryRow";
import { bytes, when } from "../lib/format";
import type { HistoryEntry } from "../lib/types";

type Filter = "all" | "sent" | "received";

const FILTERS: { id: Filter; label: string }[] = [
  { id: "all", label: "All" },
  { id: "sent", label: "Sent" },
  { id: "received", label: "Received" },
];

/** Everything that moved, newest first, in both directions.
 *
 * One list rather than two tabs because "what did I send Alex" and "what did
 * Alex send me" are the same question asked from opposite ends, and a person
 * looking for a file rarely remembers which way it went. */
export function HistoryView({
  history,
  focus,
  onFocused,
  onResend,
  onOpen,
  onReveal,
  onClear,
}: {
  history: HistoryEntry[];
  /** The `at` of a row a notification pointed at, if one is waiting to be
   * shown. */
  focus?: number | null;
  /** Called once the row has been pointed at, so the same toast can point at it
   * again later. */
  onFocused?: () => void;
  onResend: (entry: HistoryEntry) => void;
  onOpen: (entry: HistoryEntry) => void;
  onReveal: (entry: HistoryEntry) => void;
  onClear: () => void;
}) {
  const [now, setNow] = useState(() => Date.now());
  const [filter, setFilter] = useState<Filter>("all");
  /** The row a notification sent the person to, while it is still worth
   * pointing out. */
  const [lit, setLit] = useState<number | null>(null);
  /** Clearing is a destructive act, so it asks first. The dialog names what
   * will go and leaves the list alone until it is answered. */
  const [clearing, setClearing] = useState(false);
  const rows = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 60_000);
    return () => window.clearInterval(timer);
  }, []);

  /** The callback is read through a ref so the effect below depends on the row
   * it was asked for and nothing else. */
  const pointed = useRef(onFocused);
  pointed.current = onFocused;

  // A click on a notification is a promise that the row is there. If the
  // current filter would hide it, the filter gives way: the person asked for
  // that row, not for the filter they left behind.
  useEffect(() => {
    if (focus === undefined || focus === null) return;
    setFilter((current) => (current === "sent" ? "all" : current));
    setLit(focus);
    pointed.current?.();
  }, [focus]);

  // The highlight owns its own clock. The parent clears `focus` as soon as the
  // row has been pointed at, so a timer that lived in the effect above would be
  // torn down before it ever fired and the row would stay lit all session.
  useEffect(() => {
    if (lit === null) return;
    // One frame later, so a row the filter was hiding exists by the time it is
    // looked for.
    const frame = window.requestAnimationFrame(() => {
      rows.current
        ?.querySelector<HTMLElement>(`[data-at="${lit}"]`)
        ?.scrollIntoView({ block: "center", behavior: "smooth" });
    });
    const timer = window.setTimeout(() => setLit(null), 2600);
    return () => {
      window.cancelAnimationFrame(frame);
      window.clearTimeout(timer);
    };
  }, [lit]);

  const sent = useMemo(
    () => history.filter((entry) => entry.direction === "sent"),
    [history],
  );
  const received = useMemo(
    () => history.filter((entry) => entry.direction === "received"),
    [history],
  );
  const shown = filter === "all" ? history : filter === "sent" ? sent : received;

  const totalBytes = shown.reduce((sum, entry) => sum + entry.bytes, 0);
  const totalFiles = shown.reduce((sum, entry) => sum + entry.files, 0);

  const note =
    history.length === 0
      ? "Nothing has moved yet. Files you send and files you receive both appear here."
      : filter === "sent"
        ? `${sent.length} sent · ${totalFiles} files · ${bytes(totalBytes)}`
        : filter === "received"
          ? `${received.length} received · ${totalFiles} files · ${bytes(totalBytes)}`
          : `${history.length} transfers · ${totalFiles} files · ${bytes(totalBytes)}`;

  return (
    <div className="page">
      <header className="title-row">
        <div>
          <h1>History</h1>
          <p className="title-note">{note}</p>
        </div>
      </header>

      <div className="filter-row">
        <div className="segmented compact" role="group" aria-label="Show transfers">
          {FILTERS.map((option) => (
            <button
              key={option.id}
              type="button"
              className="segment"
              aria-pressed={filter === option.id}
              onClick={() => setFilter(option.id)}
            >
              {option.label}
            </button>
          ))}
        </div>

        {history.length > 0 ? (
          <button
            type="button"
            className="btn btn-quiet"
            onClick={() => setClearing(true)}
          >
            Clear history
          </button>
        ) : null}
      </div>

      <section className="panel" aria-label="Transfers">
        <div className="rows" ref={rows}>
          {shown.length === 0 ? (
            <p className="lines-empty">
              {history.length === 0
                ? "A transfer that finishes, fails or is cancelled is recorded here — with the device, the size and the rate, so a slow evening is explainable."
                : filter === "sent"
                  ? "Nothing has been sent from this device yet."
                  : "Nothing has been received on this device yet."}
            </p>
          ) : (
            <>
              <HistoryHead />
              {shown.map((entry, index) => (
                <HistoryRow
                  key={`${entry.at}-${entry.direction}-${entry.fingerprint}-${index}`}
                  entry={entry}
                  now={now}
                  lit={lit !== null && entry.at === lit}
                  onResend={onResend}
                  onOpen={onOpen}
                  onReveal={onReveal}
                />
              ))}
            </>
          )}
        </div>
      </section>

      <p className="foot-note">
        History is kept on this machine only, and clearing it never deletes a
        file. Re-sending needs the files to still be where they were; a missing
        one is reported per item.
        {history.length > 0 ? ` Last transfer ${when(history[0].at, now)}.` : ""}
      </p>

      {clearing ? (
        <ConfirmClear
          count={history.length}
          onCancel={() => setClearing(false)}
          onConfirm={() => {
            setClearing(false);
            onClear();
          }}
        />
      ) : null}
    </div>
  );
}

/** The one question before a list that cannot be recovered. Cancel takes
 * focus, because Enter on a dialog that opened by accident should not erase
 * anything. */
function ConfirmClear({
  count,
  onCancel,
  onConfirm,
}: {
  count: number;
  onCancel: () => void;
  onConfirm: () => void;
}) {
  const cancel = useRef<HTMLButtonElement>(null);
  const close = useRef(onCancel);
  close.current = onCancel;
  const returnTo = useRef<HTMLElement | null>(null);

  useEffect(() => {
    returnTo.current =
      document.activeElement instanceof HTMLElement
        ? document.activeElement
        : null;
    cancel.current?.focus();
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") close.current();
    };
    window.addEventListener("keydown", onKey);
    return () => {
      window.removeEventListener("keydown", onKey);
      // Cancel puts the keyboard back on the button that asked. A confirmed
      // clear has already removed that button, and focus falls away with it.
      returnTo.current?.focus();
    };
  }, []);

  return (
    <div
      className="consent-veil"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onCancel();
      }}
    >
      <div
        className="consent"
        role="dialog"
        aria-modal="true"
        aria-labelledby="clear-history-title"
        aria-describedby="clear-history-note"
      >
        <p className="consent-kicker">History</p>
        <h2 id="clear-history-title">Clear history?</h2>
        <p className="consent-note" id="clear-history-note">
          {count} {count === 1 ? "row" : "rows"} will be removed from this
          window. Files already received stay where they are.
        </p>
        <div className="consent-actions">
          <button
            ref={cancel}
            type="button"
            className="btn btn-quiet"
            onClick={onCancel}
          >
            Cancel
          </button>
          <button type="button" className="btn btn-danger" onClick={onConfirm}>
            Clear history
          </button>
        </div>
      </div>
    </div>
  );
}
