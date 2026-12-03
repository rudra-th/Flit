import { bytes, percent, rate } from "../lib/format";
import type { Transfer } from "../lib/types";
import { Lane } from "./Lane";

/** The send bar, once there is something to send.
 *
 * The tray and the stage are the same slot: choosing files is one moment and
 * watching them move is the next, so the panel does not jump down the page or
 * leave the chosen thing where the happening thing should be. A finished
 * stage stays until Done, because a transfer that vanishes on its own is one
 * a person is never sure they saw. */
export function TransferStage({
  transfers,
  onCancel,
  onRetry,
  onDone,
}: {
  transfers: Transfer[];
  onCancel: (id: number) => void;
  onRetry: (id: number) => void;
  onDone: () => void;
}) {
  const running = transfers.filter((transfer) => transfer.state === "running");
  const receiving = transfers.some((transfer) => transfer.direction === "receive");
  const sending = transfers.some((transfer) => transfer.direction === "send");
  const title =
    running.length === 0
      ? "Done"
      : receiving && !sending
        ? "Receiving"
        : sending && !receiving
          ? "Sending"
          : "Transferring";

  const moved = transfers.reduce((sum, transfer) => sum + transfer.sent, 0);
  // While anything is running, the header is about what is still moving. A
  // failed lane's bytes can never be added to, so counting its total would
  // leave the batch permanently short of 100%.
  const overall = percent(
    running.reduce((sum, transfer) => sum + transfer.sent, 0),
    running.reduce((sum, transfer) => sum + transfer.total, 0),
  );
  const speed = running.reduce((sum, transfer) => sum + transfer.rate, 0);

  return (
    <section className="panel stage" aria-label="Transfer">
      <div className="panel-head">
        <span className="panel-title">{title}</span>
        <span className="panel-meta">
          {running.length > 0
            ? `${overall}% · ${rate(speed)}`
            : `${transfers.length} ${
                transfers.length === 1 ? "transfer" : "transfers"
              } · ${bytes(moved)}`}
        </span>
      </div>

      <div className="lanes">
        {transfers.map((transfer) => (
          <Lane
            key={transfer.id}
            transfer={transfer}
            onCancel={() => onCancel(transfer.id)}
            // Only a send can be tried again: the receiver's copy of a failed
            // arrival is the sender's to resume, and this window has no plan
            // for it.
            onRetry={
              transfer.direction === "send"
                ? () => onRetry(transfer.id)
                : undefined
            }
          />
        ))}
      </div>

      {running.length === 0 ? (
        <div className="stage-foot" role="status">
          <span className="stage-sum">{outcomeLine(transfers, moved)}</span>
          <button type="button" className="btn btn-accent" onClick={onDone}>
            Done
          </button>
        </div>
      ) : null}
    </section>
  );
}

/** The one line a finished stage adds to the lanes: what crossed the wire,
 * or what did not, in words that do not overclaim a partial batch. */
function outcomeLine(transfers: Transfer[], moved: number): string {
  const failed = transfers.filter(
    (transfer) => transfer.state !== "done" && transfer.state !== "partial",
  );
  if (failed.length === 0) {
    return `${bytes(moved)} across ${transfers.length} ${
      transfers.length === 1 ? "transfer" : "transfers"
    }.`;
  }
  if (failed.length === transfers.length) {
    return transfers.length === 1
      ? "Nothing moved."
      : "Nothing moved on any of them.";
  }
  return `${failed.length} of ${transfers.length} did not finish.`;
}
