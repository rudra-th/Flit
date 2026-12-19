import { useEffect, useRef, useState } from "react";

import { bytes, percent, rate, shortFingerprint } from "../lib/format";
import type { Offer, Transfer } from "../lib/types";

/** How many files the question names before it stops counting them out. */
const LISTED = 4;

/**
 * The question, and the arrival it becomes.
 *
 * Receiving has no other moment of consent: once a file is on this disk there
 * is nothing to take back. So the sheet starts as the one place a person says
 * yes, naming who is asking, what would arrive, and which key proved it.
 *
 * Accepting does not take the sheet away. The same frame turns into the
 * progress of the transfer that was just allowed, so the files do not vanish
 * and reappear somewhere else, and the answer is visibly acted on. It stays
 * until Done, because a finished arrival that closes itself is one a person is
 * never sure they saw.
 */
export function IncomingDialog({
  offer,
  accepted,
  transfer,
  folder,
  onAnswer,
  onClose,
}: {
  offer: Offer;
  /** True once Accept has been pressed; false while it is still a question. */
  accepted: boolean;
  /** The receive lane, once the engine has started reporting it. */
  transfer: Transfer | null;
  /** Where the files will land, so the question names the place as well as
   * the sender. Null while the shell is still reporting its status. */
  folder: string | null;
  onAnswer: (accept: boolean, remember: boolean) => void;
  onClose: () => void;
}) {
  const [remember, setRemember] = useState(false);
  const panel = useRef<HTMLDivElement>(null);
  /** An accepted offer whose sender never started. The engine has no event
   * for "nothing happened", and a sheet waiting forever is worse than one that
   * says the sender may have gone. */
  const [stalled, setStalled] = useState(false);

  // Trust needs a key. A sender that proved nothing can still be accepted, but
  // the checkbox is not offered, because there would be nothing to remember it
  // under that a later device could not also claim.
  const canRemember = offer.fingerprint !== "";
  const listed = offer.items.slice(0, LISTED);
  const extra = offer.items.length - listed.length;
  const fileCount = offer.items.filter((item) => !item.text).length;
  const textCount = offer.items.filter((item) => item.text).length;
  const files =
    fileCount === 0
      ? textCount === 1
        ? "1 text"
        : `${textCount} texts`
      : textCount === 0
        ? fileCount === 1
          ? "1 file"
          : `${fileCount} files`
        : `${fileCount === 1 ? "1 file" : `${fileCount} files`} and ${
            textCount === 1 ? "1 text" : `${textCount} texts`
          }`;
  const itemLabel = (item: Offer["items"][number]) =>
    item.text ? "Text message" : item.name;
  const accepting = () => onAnswer(true, canRemember && remember);

  const state = transfer?.state ?? "running";
  const stalledNow = accepted && transfer === null && stalled;
  const running = accepted && state === "running" && !stalledNow;
  const finished = accepted && !running;
  const done = percent(transfer?.sent ?? 0, transfer?.total ?? 0);

  // A live region that reads every tick is noise. Quarters, the start and the
  // end are the moments a person would say out loud.
  const quarter = Math.floor(done / 25) * 25;
  const said = !running
    ? done >= 100
      ? "Received."
      : "Stopped."
    : transfer === null || transfer.phase === "waiting"
      ? "Waiting for the sender."
      : `Receiving ${quarter} percent.`;

  useEffect(() => {
    if (!accepted || transfer !== null) {
      setStalled(false);
      return;
    }
    const timer = window.setTimeout(() => setStalled(true), 45_000);
    return () => window.clearTimeout(timer);
  }, [accepted, transfer]);

  // The question arrives over the window, so focus moves into it: a screen
  // reader has to hear what is being asked before anything else, and Tab must
  // not wander into the device list behind the veil. Accepting replaces the
  // buttons with progress, which would otherwise drop focus at the document.
  useEffect(() => {
    panel.current?.focus();
  }, [accepted]);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== "Tab" || !panel.current) return;
      const focusable = panel.current.querySelectorAll<HTMLElement>(
        'button:not([disabled]), [href], input, select, textarea, [tabindex]:not([tabindex="-1"])',
      );
      // While the arrival is running, Done is the only control and it is
      // disabled. Keeping focus on the panel is the trap: there is nowhere
      // else in this dialog to go.
      if (focusable.length === 0) {
        event.preventDefault();
        panel.current.focus();
        return;
      }
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      if (
        event.shiftKey &&
        (document.activeElement === first || document.activeElement === panel.current)
      ) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  // Escape is the only keyboard path. Accepting a transfer is a decision about
  // what lands on this disk, so it does not get a key that is easy to hit by
  // accident while typing somewhere else. Once it has become progress, Escape
  // only dismisses a finished arrival.
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      if (!accepted) onAnswer(false, false);
      else if (finished) onClose();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [accepted, finished, onAnswer, onClose]);

  return (
    <div
      className="consent-veil"
      role="presentation"
      onMouseDown={(event) => {
        // A click on the veil is a decline: an offer left unanswered times out,
        // and a question that keeps drawing attention is not a better default.
        // Once accepted, the veil only closes what has already finished.
        if (event.target !== event.currentTarget) return;
        if (!accepted) onAnswer(false, false);
        else if (finished) onClose();
      }}
    >
      <div
        ref={panel}
        className="consent receive"
        data-state={accepted ? state : "asking"}
        role={accepted ? "dialog" : "alertdialog"}
        aria-modal="true"
        aria-labelledby="consent-title"
        aria-describedby="consent-note"
        tabIndex={-1}
      >
        {accepted ? (
          <>
            <p className="consent-kicker">
              {running ? "Receiving" : done >= 100 ? "Received" : "Stopped"}
            </p>
            <h2 id="consent-title">
              {running
                ? `Receiving from ${offer.sender}`
                : done >= 100
                  ? `${files} from ${offer.sender}`
                  : `Receiving from ${offer.sender} stopped`}
            </h2>
            <p className="consent-note" id="consent-note">
              {running ? (
                transfer === null ? (
                  "The sender is starting."
                ) : (
                  <>
                    {offer.items.length === 1
                      ? offer.items[0] && itemLabel(offer.items[0])
                      : `${offer.items[0] ? itemLabel(offer.items[0]) : "Items"} and ${offer.items.length - 1} more`}{" "}
                    · {bytes(transfer.sent)} of {bytes(transfer.total)}
                  </>
                )
              ) : done >= 100 ? (
                fileCount === 0 ? (
                  "Text kept in Flit."
                ) : textCount === 0 ? (
                  <>
                    Saved to{" "}
                    <span className="consent-folder">
                      {folder ?? "your receive folder"}
                    </span>
                    .
                  </>
                ) : (
                  <>
                    Files saved to{" "}
                    <span className="consent-folder">
                      {folder ?? "your receive folder"}
                    </span>
                    ; text kept in Flit.
                  </>
                )
              ) : stalledNow ? (
                "The sender did not start. It may have gone offline."
              ) : (
                (transfer?.reason ??
                  "The sender stopped before everything arrived.")
              )}
            </p>

            <div
              className="receive-track"
              data-indeterminate={transfer === null ? "true" : undefined}
              role="progressbar"
              aria-valuemin={0}
              aria-valuemax={100}
              aria-valuenow={transfer === null ? undefined : done}
              aria-valuetext={
                transfer === null
                  ? "Waiting for the sender"
                  : `${done} percent, ${bytes(transfer.sent)} of ${bytes(
                      transfer.total,
                    )}`
              }
              aria-label={`Receiving from ${offer.sender}`}
            >
              <div className="receive-fill" style={{ width: `${done}%` }} />
            </div>

            <p
              className="sr-only"
              role="status"
              aria-live="polite"
              aria-atomic="true"
            >
              {said}
            </p>

            <div className="receive-line">
              <span>
                {running
                  ? transfer === null || transfer.phase === "waiting"
                    ? "Waiting for the sender"
                    : transfer.phase === "preparing"
                      ? "Preparing"
                      : transfer.phase === "finishing"
                        ? "Finishing"
                        : "Receiving"
                  : done >= 100
                    ? "Complete"
                    : "Stopped"}
              </span>
              <span>
                {running ? `${rate(transfer?.rate ?? 0)} · ${done}%` : `${done}%`}
              </span>
            </div>

            <div className="consent-actions">
              <button
                type="button"
                className="btn btn-accent"
                disabled={running}
                onClick={onClose}
              >
                {running ? "Receiving…" : "Done"}
              </button>
            </div>
          </>
        ) : (
          <>
            <p className="consent-kicker">Incoming</p>
            <h2 id="consent-title">
              {offer.sender} wants to send {files}
            </h2>
            <p className="consent-note" id="consent-note">
              {bytes(offer.bytes)} &middot;{" "}
              {fileCount === 0 ? (
                "Nothing is saved until you accept. Text stays in Flit."
              ) : folder === null ? (
                textCount === 0 ? (
                  "Nothing is saved until you accept."
                ) : (
                  "Nothing is saved until you accept. Text stays in Flit."
                )
              ) : textCount === 0 ? (
                <>
                  Nothing is saved until you accept. These land in{" "}
                  <span className="consent-folder">{folder}</span>.
                </>
              ) : (
                <>
                  Nothing is saved until you accept. Files land in{" "}
                  <span className="consent-folder">{folder}</span>; text stays
                  in Flit.
                </>
              )}
            </p>

            <ul className="consent-files">
              {listed.map((item, index) => (
                <li key={`${item.name}-${index}`}>
                  <span className="consent-name">{itemLabel(item)}</span>
                  <span className="consent-size">
                    {item.text ? "text" : bytes(item.bytes)}
                  </span>
                </li>
              ))}
              {extra > 0 ? (
                <li className="consent-more">and {extra} more</li>
              ) : null}
            </ul>

            {canRemember ? (
              <label className="consent-remember">
                <input
                  type="checkbox"
                  checked={remember}
                  onChange={() => setRemember((value) => !value)}
                />
                <span>
                  <strong>Always accept from this device</strong>
                  <em>from {shortFingerprint(offer.fingerprint)}</em>
                </span>
              </label>
            ) : (
              <p className="consent-anon">
                This sender did not prove an identity, so Flit cannot remember
                it.
              </p>
            )}

            <div className="consent-actions">
              <button
                type="button"
                className="btn btn-quiet"
                onClick={() => onAnswer(false, false)}
              >
                Decline
              </button>
              <button type="button" className="btn btn-accent" onClick={accepting}>
                Accept
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  );
}
