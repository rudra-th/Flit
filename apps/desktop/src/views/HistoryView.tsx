import { useEffect, useMemo, useState } from "react";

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
  onResend,
  onOpen,
  onReveal,
  onClear,
}: {
  history: HistoryEntry[];
  onResend: (entry: HistoryEntry) => void;
  onOpen: (entry: HistoryEntry) => void;
  onReveal: (entry: HistoryEntry) => void;
  onClear: () => void;
}) {
  const [now, setNow] = useState(() => Date.now());
  const [filter, setFilter] = useState<Filter>("all");

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 60_000);
    return () => window.clearInterval(timer);
  }, []);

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
          <button type="button" className="btn btn-quiet" onClick={onClear}>
            Clear history
          </button>
        ) : null}
      </div>

      <section className="panel" aria-label="Transfers">
        <div className="rows">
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
    </div>
  );
}
