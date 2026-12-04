import { useEffect, useRef, useState } from "react";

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
  const panel = useRef<HTMLElement>(null);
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

  // The stage replaces the tray in the same slot. If the button that was
  // focused belonged to the tray it is gone by the time this mounts, and focus
  // would otherwise fall back to the document. Taking it here is not a jump:
  // it is where the person already was. Nothing else steals focus, so a
  // keyboard user reading the device list keeps their place.
  useEffect(() => {
    if (document.activeElement === document.body) panel.current?.focus();
  }, []);

  // Progress is spoken at the points a person would say out loud — a phase
  // change, each quarter, the end — rather than on every 200 ms tick. A live
  // region that reads a changing number is noise, not information.
  const said = announce(transfers);
  const [spoken, setSpoken] = useState("");
  useEffect(() => {
    if (said !== spoken) setSpoken(said);
  }, [said, spoken]);

  return (
    <section
      ref={panel}
      className="panel stage"
      aria-label="Transfer"
      tabIndex={-1}
    >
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
        <div className="stage-foot">
          <span className="stage-sum">{outcomeLine(transfers, moved)}</span>
          <button type="button" className="btn btn-accent" onClick={onDone}>
            Done
          </button>
        </div>
      ) : null}

      <p className="sr-only" role="status" aria-live="polite" aria-atomic="true">
        {spoken}
      </p>
    </section>
  );
}

/** What a screen reader hears, in the words the header uses.
 *
 * Quarters and phase changes are the only moments worth interrupting for. A
 * percentage that changes ten times a second is unreadable out loud, and a
 * status region that keeps talking is worse than one that says nothing. */
function announce(transfers: Transfer[]): string {
  const running = transfers.filter((transfer) => transfer.state === "running");
  if (running.length === 0) {
    const moved = transfers.reduce((sum, transfer) => sum + transfer.sent, 0);
    const failed = transfers.filter(
      (transfer) => transfer.state !== "done" && transfer.state !== "partial",
    );
    if (transfers.length === 0) return "";
    if (failed.length === 0) {
      const partial = transfers.filter(
        (transfer) => transfer.state === "partial",
      ).length;
      const lead = partial > 0 ? "Partly finished." : "Finished.";
      return `${lead} ${bytes(moved)} across ${transfers.length} ${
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

  const streaming = running.some((transfer) => transfer.phase === "streaming");
  const waiting = running.filter((transfer) => transfer.phase === "waiting");
  const allSend = running.every((transfer) => transfer.direction === "send");

  if (!streaming && waiting.length > 0) {
    const peer = waiting[0]?.peerAlias;
    return allSend
      ? `Waiting for ${waiting.length === 1 && peer ? peer : "the other devices"} to accept.`
      : "Waiting for the sender to start.";
  }
  if (!streaming) {
    return `Preparing ${running.length === 1 ? "the transfer" : `${running.length} transfers`}.`;
  }

  const overall = percent(
    running.reduce((sum, transfer) => sum + transfer.sent, 0),
    running.reduce((sum, transfer) => sum + transfer.total, 0),
  );
  const quarter = Math.floor(overall / 25) * 25;
  return `${allSend ? "Sending" : "Receiving"} ${quarter} percent.`;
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
