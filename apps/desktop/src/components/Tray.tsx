import { useState } from "react";

import { bytes } from "../lib/format";
import type { TrayEntry } from "../lib/types";
import { Composer } from "./Composer";
import {
  CloseIcon,
  CopyIcon,
  DropIcon,
  FileIcon,
  FolderIcon,
  PlusIcon,
} from "./Icons";

/** What is about to go. A full-width panel under the devices, because the two
 * halves of the decision — where and what — belong in one column and one size.
 *
 * Empty, it is a drop target with the three ways in; full, it is a list, a
 * total and the one accent button on the screen. Either half of a send may be
 * chosen first, so this panel is always drawn. */
export function Tray({
  entries,
  target,
  canSend,
  onAdd,
  onAddFolder,
  onAddText,
  onRemove,
  onClear,
  onSend,
}: {
  entries: TrayEntry[];
  target: string | null;
  canSend: boolean;
  onAdd: () => void;
  onAddFolder: () => void;
  onAddText: (text: string) => void;
  onRemove: (entry: TrayEntry) => void;
  onClear: () => void;
  onSend: () => void;
}) {
  const [composing, setComposing] = useState(false);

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
  // Opening the composer on a staged message edits it: the tray holds at most
  // one, because two would both arrive as message.txt.
  const stagedText = entries.find((entry) => entry.text !== undefined)?.text;

  const composer = composing ? (
    <Composer
      initial={stagedText}
      onAdd={(text) => {
        onAddText(text);
        setComposing(false);
      }}
      onCancel={() => setComposing(false)}
    />
  ) : null;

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
        {composer}
        {entries.length > 0 ? (
          <div className="tray-list">
            {entries.map((entry) => (
              <div className="tray-item" key={keyOf(entry)}>
                <span className="tray-icon" aria-hidden>
                  {entry.isDir ? <FolderIcon size={13} /> : <FileIcon size={13} />}
                </span>
                <span className="name" title={entry.text ?? entry.path}>
                  {entry.name}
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
        ) : composer === null ? (
          <div className="tray-empty">
            <div className="tray-empty-lead">
              <span className="drop-mark" aria-hidden>
                <DropIcon size={18} />
              </span>
              <span>Drop files or folders anywhere in this window.</span>
            </div>
            <div className="tray-actions">
              <button type="button" className="btn btn-quiet" onClick={onAdd}>
                <PlusIcon size={13} />
                Choose files
              </button>
              <button
                type="button"
                className="btn btn-quiet"
                onClick={onAddFolder}
              >
                <FolderIcon size={13} />
                Choose folder
              </button>
              <button
                type="button"
                className="btn btn-quiet"
                onClick={() => setComposing(true)}
              >
                <CopyIcon size={13} />
                Write a message
              </button>
            </div>
          </div>
        ) : null}
      </div>

      {entries.length > 0 ? (
        <div className="tray-foot">
          <div className="tray-total">
            <span>
              {files} {hasText ? (files === 1 ? "item" : "items") : files === 1 ? "file" : "files"}
            </span>
            <span className="sum">{bytes(total)}</span>
          </div>
          <div className="tray-foot-actions">
            <button type="button" className="btn btn-quiet" onClick={onAdd}>
              <PlusIcon size={13} />
              Add files
            </button>
            <button type="button" className="btn btn-quiet" onClick={onAddFolder}>
              <FolderIcon size={13} />
              Add folder
            </button>
            <button
              type="button"
              className="btn btn-quiet"
              onClick={() => setComposing(true)}
            >
              <CopyIcon size={13} />
              Message
            </button>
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
