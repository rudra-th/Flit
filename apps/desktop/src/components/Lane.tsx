import { bytes, duration, percent, rate } from "../lib/format";
import type { Phase, Transfer } from "../lib/types";
import { CloseIcon } from "./Icons";

/** One transfer, drawn as a lane: a track from here to there with a head that
 * moves along it. The bar is the truth about bytes; the head is only where
 * they have reached.
 *
 * The same lane draws both directions. A send and a receive are the same
 * shape from opposite ends, so a person watching two devices sees one idea
 * rather than two designs. */
export function Lane({
  transfer,
  onCancel,
  onRetry,
}: {
  transfer: Transfer;
  onCancel: () => void;
  /** Present only where trying again is possible: a failed send. */
  onRetry?: () => void;
}) {
  const running = transfer.state === "running";
  const sending = transfer.direction === "send";
  const done = percent(transfer.sent, transfer.total);
  const live = running
    ? transfer.rate
    : transfer.endedAt
      ? // A finished lane reports what actually crossed the wire, not the size
        // of the batch: a send that stopped early did not move the rest.
        transfer.sent /
        Math.max(1, (transfer.endedAt - transfer.startedAt) / 1000)
      : 0;

  const summary = running
    ? phaseLine(transfer.phase, transfer)
    : transfer.state === "done"
      ? `${sending ? "Sent" : "Saved"} · ${duration(
          (transfer.endedAt ?? Date.now()) - transfer.startedAt,
        )}`
      : transfer.state === "partial"
        ? `${sending ? "Sent" : "Saved"} ${transfer.filesDone} of ${transfer.files} · ${
            transfer.files - transfer.filesDone
          } refused`
        : transfer.state === "refused"
          ? `Nothing ${sending ? "sent" : "saved"} · every item refused`
          : transfer.state === "cancelled"
            ? `Cancelled after ${bytes(transfer.sent)}`
            : `Failed · ${transfer.reason ?? "the peer stopped answering"}`;

  return (
    <div
      className="lane"
      data-state={transfer.state}
      data-direction={transfer.direction}
    >
      <div className="lane-name">
        <span className="file">{transfer.label}</span>
        {transfer.extra > 0 ? (
          <span className="rest">+{transfer.extra} more</span>
        ) : null}
      </div>

      <div className="lane-rate">{rate(live)}</div>
      <div className="lane-pct">{done}%</div>

      {running && sending ? (
        <button
          type="button"
          className="btn btn-icon lane-cancel"
          onClick={onCancel}
          aria-label={`Cancel sending ${transfer.label}`}
          title="Cancel"
        >
          <CloseIcon size={13} />
        </button>
      ) : (
        <span className="lane-cancel" aria-hidden />
      )}

      <div
        className="lane-track"
        role="progressbar"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={done}
        aria-label={`${sending ? "Sending" : "Receiving"} ${transfer.label}`}
      >
        <div className="lane-fill" style={{ width: `${done}%` }} />
        {running ? (
          <div className="lane-head" style={{ left: `${done}%` }} />
        ) : null}
      </div>

      <div className="lane-sub">
        <span className="peer">{transfer.peerAlias}</span>
        <span className="sep">·</span>
        <span>{summary}</span>
        {!running && sending && transfer.state === "failed" && onRetry ? (
          <button
            type="button"
            className="btn btn-quiet lane-retry"
            onClick={onRetry}
          >
            Retry
          </button>
        ) : null}
      </div>
    </div>
  );
}

/** What the transfer is doing, in the words the person would use.
 *
 * A byte count cannot say "hashing a 2 GB file" or "the other end is
 * deciding", and those are exactly the stretches where a progress bar looks
 * stuck. Naming the phase is the difference between waiting and wondering. */
function phaseLine(phase: Phase, transfer: Transfer): string {
  switch (phase) {
    case "preparing":
      return `Preparing ${count(transfer.files, "file")} · ${bytes(
        transfer.total,
      )}`;
    case "waiting":
      return transfer.direction === "send"
        ? `Waiting for ${transfer.peerAlias} to accept`
        : "Waiting for the sender to start";
    case "finishing":
      return `Finishing · ${bytes(transfer.sent)} of ${bytes(transfer.total)}`;
    case "streaming":
      return `${transfer.filesDone} of ${count(
        transfer.files,
        "file",
      )} · ${bytes(transfer.sent)} of ${bytes(transfer.total)}`;
  }
}

function count(files: number, noun: string): string {
  return `${files} ${files === 1 ? noun : `${noun}s`}`;
}
