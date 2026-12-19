import { bytes } from "../lib/format";
import type { TrayEntry } from "../lib/types";
import {
  CloseIcon,
  DropIcon,
  FileIcon,
  FolderIcon,
  MessageIcon,
} from "./Icons";

/** What is about to go. A full-width panel under the devices, because the two
 * halves of the decision — where and what — belong in one column and one size.
 *
 * The ways in live in the intent row above, so this panel is only two things:
 * a drop target before anything is staged, and the staged list after. Either
 * half of a send may be chosen first, so this panel is always drawn. */
export function Tray({
  entries,
  target,
  canSend,
  onRemove,
  onClear,
  onSend,
}: {
  entries: TrayEntry[];
  target: string | null;
  canSend: boolean;
  onRemove: (entry: TrayEntry) => void;
  onClear: () => void;
  onSend: () => void;
}) {
  const total = entries.reduce((sum, entry) => sum + entry.bytes, 0);
  const files = entries.reduce((sum, entry) => sum + entry.files, 0);
  const label =
    entries.length === 0
      ? "nothing yet"
      : entries.length === 1
        ? "1 item"
        : `${entries.length} items`;
  // Pasted text is one item with a name, not a file with a tree; the footer
  // counts it honestly rather than calling a link "1 file".
  const hasText = entries.some((entry) => entry.text !== undefined);

  return (
    <section className="panel tray" aria-label="Files to send">
      <div className="panel-head">
        <span className="panel-title">To send</span>
        <span className="panel-meta">{label}</span>
        {entries.length > 0 ? (
          <button
            type="button"
            className="btn btn-quiet tray-clear"
            onClick={onClear}
          >
            Clear
          </button>
        ) : null}
      </div>

      <div className="tray-body">
        {entries.length > 0 ? (
          <div className="tray-list">
            {entries.map((entry) => (
              <div className="tray-item" key={keyOf(entry)}>
                <span className="tray-icon" aria-hidden>
                  {entry.text !== undefined ? (
                    <MessageIcon size={13} />
                  ) : entry.isDir ? (
                    <FolderIcon size={13} />
                  ) : (
                    <FileIcon size={13} />
                  )}
                </span>
                <span className="name" title={entry.text ?? entry.path}>
                  {entry.text !== undefined ? "Message" : entry.name}
                  {entry.text !== undefined ? (
                    <span className="peek"> · {peek(entry.text)}</span>
                  ) : null}
                </span>
                <span className="size">
                  {entry.isDir ? `${entry.files} files · ` : ""}
                  {bytes(entry.bytes)}
                </span>
                <button
                  type="button"
                  className="remove"
                  aria-label={
                    entry.text === undefined
                      ? `Remove ${entry.name}`
                      : "Remove the message"
                  }
                  onClick={() => onRemove(entry)}
                >
                  <CloseIcon size={12} />
                </button>
              </div>
            ))}
          </div>
        ) : (
          <div className="tray-empty">
            <div className="tray-empty-lead">
              <span className="drop-mark" aria-hidden>
                <DropIcon size={18} />
              </span>
              <span>
                <strong>Drop files or folders anywhere in this window.</strong>
                <br />
                Or choose one of the ways in above.
              </span>
            </div>
          </div>
        )}
      </div>

      {entries.length > 0 ? (
        <div className="tray-foot">
          <div className="tray-total">
            <span>
              {files}{" "}
              {hasText
                ? files === 1
                  ? "item"
                  : "items"
                : files === 1
                  ? "file"
                  : "files"}
            </span>
            <span className="sum">{bytes(total)}</span>
          </div>
          <button
            type="button"
            className="btn btn-accent"
            disabled={!canSend}
            onClick={onSend}
            title={canSend ? undefined : "Choose a device first"}
          >
            <span className="label">
              {target === null ? "Choose a device" : `Send to ${target}`}
            </span>
          </button>
        </div>
      ) : null}
    </section>
  );
}

/** A row's identity: a path, or the text itself (already deduplicated, so two
 * messages can never share it). */
function keyOf(entry: TrayEntry): string {
  return entry.text ?? entry.path;
}

/** The first line of a message, short enough to sit beside a file name. */
function peek(text: string): string {
  const flat = text.replace(/\s+/g, " ").trim();
  return flat.length > 52 ? `${flat.slice(0, 52)}…` : flat;
}
