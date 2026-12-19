import { useRef, useState } from "react";

import { copyText } from "../lib/clipboard";
import { useDialogFocus } from "../lib/dialog";
import { when } from "../lib/format";
import { CopyButton } from "./CopyButton";
import {
  CheckIcon,
  DownloadIcon,
  MessageIcon,
  ShareIcon,
  TrashIcon,
} from "./Icons";

/** Largest slice of a note laid out at once. The wire caps a manifest at
 * 64 MiB, so a receipt can hold millions of characters; Copy, Share and Save
 * always use the full text. */
const DISPLAY_CHARS = 100_000;

/** A received text, read where it arrived.
 *
 * Receiving text never creates a visible file, so this sheet is the whole
 * document. The full text is selectable and scrolls in its own pane, keeping
 * the actions reachable on a long note. Copy, Share, Save as `.txt` and Delete
 * are the four things a person might want; Save is the only one that writes a
 * file, and only when asked. */
export function TextViewer({
  text,
  sender,
  at,
  defaultName,
  onSave,
  onDelete,
  onClose,
  onToast,
}: {
  text: string;
  /** Name proved by the sender when one was recorded. */
  sender: string | null;
  /** When the text landed, in milliseconds since the Unix epoch. */
  at: number;
  /** Offered label, used only as the default name in the save dialog. */
  defaultName: string;
  /** Opens the save dialog and writes the chosen `.txt`; resolves when done. */
  onSave: (label: string, text: string) => Promise<void>;
  /** Deletes the hidden receipt. True when it is gone and the sheet may
   * close. */
  onDelete: () => Promise<boolean>;
  onClose: () => void;
  onToast: (message: string, tone?: "ok" | "bad") => void;
}) {
  const panel = useRef<HTMLDivElement>(null);
  const [confirming, setConfirming] = useState(false);
  const [busy, setBusy] = useState<"save" | "delete" | null>(null);
  const shown = text.length <= DISPLAY_CHARS ? text : text.slice(0, DISPLAY_CHARS);
  const clipped = text.length > shown.length;
  const cleanSender = sender?.trim() ?? "";
  const title = cleanSender ? `Text from ${cleanSender}` : "Text";
  const meta = [
    cleanSender ? `From ${cleanSender}` : null,
    `received ${when(at)}`,
  ]
    .filter(Boolean)
    .join(" · ");

  useDialogFocus(panel, () => {
    if (confirming) {
      if (busy !== "delete") setConfirming(false);
      return;
    }
    onClose();
  });

  const save = async () => {
    if (busy !== null) return;
    setBusy("save");
    try {
      await onSave(defaultName, text);
    } finally {
      setBusy(null);
    }
  };

  const remove = async () => {
    if (busy !== null) return;
    setBusy("delete");
    try {
      const removed = await onDelete();
      if (!removed) setBusy(null);
    } catch {
      setBusy(null);
    }
  };

  const share = async () => {
    const payload: ShareData = { title, text };
    if (
      typeof navigator.share === "function" &&
      (typeof navigator.canShare !== "function" || navigator.canShare(payload))
    ) {
      try {
        await navigator.share(payload);
        return;
      } catch (error) {
        if (error instanceof DOMException && error.name === "AbortError") {
          return;
        }
      }
    }
    if (await copyText(text)) {
      onToast("No share sheet here, so the text was copied instead.");
    } else {
      onToast("This text could not be shared here.", "bad");
    }
  };

  return (
    <div
      className="consent-veil viewer-veil"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget && busy !== "delete") {
          onClose();
        }
      }}
    >
      <div
        ref={panel}
        className="consent text-viewer"
        role="dialog"
        aria-modal="true"
        aria-labelledby="text-viewer-title"
        aria-describedby="text-viewer-meta"
        tabIndex={-1}
      >
        <header className="viewer-head">
          <span className="viewer-glyph" aria-hidden>
            <MessageIcon size={18} />
          </span>
          <div className="viewer-title">
            <p className="consent-kicker">Text</p>
            <h2 id="text-viewer-title">{title}</h2>
            <p className="viewer-meta" id="text-viewer-meta">
              {meta}
            </p>
          </div>
        </header>

        <div
          className="text-viewer-body"
          tabIndex={0}
          aria-label="Received text"
        >
          {shown.length > 0 ? shown : <span className="text-empty">(empty)</span>}
        </div>
        {clipped ? (
          <p className="viewer-note">
            Showing the first {DISPLAY_CHARS.toLocaleString("en-US")}{" "}
            characters. Copy, Share and Save use the full text.
          </p>
        ) : null}

        {confirming ? (
          <div className="viewer-confirm" role="group" aria-label="Confirm delete">
            <span>Delete this text? It isn&rsquo;t saved anywhere else.</span>
            <div className="viewer-actions">
              <button
                type="button"
                className="btn btn-quiet"
                disabled={busy === "delete"}
                onClick={() => setConfirming(false)}
              >
                Cancel
              </button>
              <button
                type="button"
                className="btn btn-danger"
                disabled={busy === "delete"}
                onClick={() => {
                  void remove();
                }}
              >
                {busy === "delete" ? "Deleting…" : "Delete"}
              </button>
            </div>
          </div>
        ) : (
          <div className="viewer-actions">
            <CopyButton
              text={text}
              accessibleLabel="Copy text"
              label="Copy"
            />
            <button
              type="button"
              className="btn btn-quiet"
              onClick={() => {
                void share();
              }}
            >
              <ShareIcon size={12} />
              Share
            </button>
            <button
              type="button"
              className="btn btn-quiet"
              disabled={busy === "save"}
              onClick={() => {
                void save();
              }}
            >
              {busy === "save" ? <CheckIcon size={12} /> : <DownloadIcon size={12} />}
              {busy === "save" ? "Saving…" : "Save as .txt"}
            </button>
            <span className="viewer-spacer" />
            <button
              type="button"
              className="btn btn-quiet viewer-delete"
              onClick={() => setConfirming(true)}
            >
              <TrashIcon size={12} />
              Delete
            </button>
            <button type="button" className="btn btn-quiet" onClick={onClose}>
              Close
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
