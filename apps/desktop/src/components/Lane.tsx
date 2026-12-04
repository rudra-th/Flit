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
  // A send's own clock starts when the receiver answers, not when it was
  // queued: the time a person spends deciding whether to accept is not part of
  // how long the transfer took. A receive has no such clock, so it keeps the
  // span from the first byte it saw.
  const took =
    transfer.tookMs ?? (transfer.endedAt ?? Date.now()) - transfer.startedAt;
  const live = running
    ? transfer.rate
    : transfer.endedAt
      ? // A finished lane reports what actually crossed the wire, not the size
        // of the batch: a send that stopped early did not move the rest. The
        // guard is one millisecond, not one second: a fast transfer that took
        // 525 ms is not slower than one that took a whole second.
        (transfer.sent /
          Math.max(
            1,
            transfer.tookMs ?? transfer.endedAt - transfer.startedAt,
          )) *
        1000
      : 0;

  const summary = running
    ? phaseLine(transfer.phase, transfer)
    : transfer.state === "done"
      ? `${sending ? "Sent" : "Saved"} · ${duration(took)}`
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
        aria-valuetext={spokenValue(transfer, done, live)}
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

/** The track read as a sentence rather than a bare number.
 *
 * `aria-valuenow` gives assistive tech a percentage; the useful part is the
 * bytes and what happened at the end, which a percentage alone cannot say. */
function spokenValue(transfer: Transfer, done: number, live: number): string {
  const sending = transfer.direction === "send";
  if (transfer.state === "running") {
    const speed = live > 0 ? `, ${rate(live)}` : "";
    return `${done} percent, ${bytes(transfer.sent)} of ${bytes(
      transfer.total,
    )}${speed}`;
  }
  switch (transfer.state) {
    case "done":
      return `${sending ? "Sent" : "Saved"}, ${bytes(
        transfer.sent,
      )} of ${bytes(transfer.total)}`;
    case "partial":
      return `${sending ? "Sent" : "Saved"} ${transfer.filesDone} of ${
        transfer.files
      }, ${transfer.files - transfer.filesDone} refused`;
    case "refused":
      return `Nothing ${sending ? "sent" : "saved"}`;
    case "cancelled":
      return `Cancelled at ${done} percent, ${bytes(transfer.sent)} moved`;
    default:
      return `Failed at ${done} percent`;
  }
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
