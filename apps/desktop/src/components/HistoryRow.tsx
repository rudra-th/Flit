import { baseName, bytes, duration, rate, when } from "../lib/format";
import {
  historyItemCount,
  historyItems,
  textPreview,
} from "../lib/history";
import type { MediaLoader } from "../lib/media";
import { mediaKindFor } from "../lib/media";
import type { HistoryEntry, HistoryItem } from "../lib/types";
import { CopyButton } from "./CopyButton";
import {
  AlertIcon,
  CheckIcon,
  FileIcon,
  MessageIcon,
  PhotoIcon,
  VideoIcon,
} from "./Icons";
import { MediaThumb } from "./MediaThumb";

/** The folder a received file landed in.
 *
 * Both separators are accepted because the shell writes native paths, and the
 * window is also opened against the demo's forward-slash ones. An empty answer
 * means "say nothing", which is better than naming a folder that is not the
 * one the person will find. */
function landingFolder(path: string | undefined): string {
  if (!path) return "";
  const trimmed = path.replace(/[\\/]+$/, "");
  const parent = trimmed.slice(
    0,
    Math.max(trimmed.lastIndexOf("/"), trimmed.lastIndexOf("\\")),
  );
  if (!parent) return "";
  return parent.slice(
    Math.max(parent.lastIndexOf("/"), parent.lastIndexOf("\\")) + 1,
  );
}

/** How many item cards a row draws before counting the rest. A folder send can
 * hold hundreds of files; the row names the first few and the count column
 * still carries the whole number. */
const STRIP_LIMIT = 4;

/** Older history rows have no `items`; the visible paths they did record stand
 * in as file cards so the row still names and opens what arrived. */
function displayItems(entry: HistoryEntry, received: boolean): HistoryItem[] {
  const stored = historyItems(entry);
  if (stored.length > 0) return stored;
  if (!received || entry.paths.length === 0) return [];
  return entry.paths.map((path) => ({
    kind: "file" as const,
    name: baseName(path),
    text: null,
    sender: entry.peer || null,
    at: entry.at,
    bytes: 0,
    path,
    id: "",
  }));
}

function itemKey(item: HistoryItem, index: number): string {
  return `${item.kind}-${item.id || item.path || index}-${index}`;
}

/** Whether a file item can be previewed in the in-app media viewer. */
function fileGlyph(path: string) {
  const kind = mediaKindFor(path);
  if (kind === "image") return <PhotoIcon size={16} />;
  if (kind === "video") return <VideoIcon size={16} />;
  return <FileIcon size={16} />;
}

/** One past transfer. Numbers are right-aligned in mono, the outcome is a word
 * and a state colour, and the reason (when there is one) sits under the device
 * name rather than in a tooltip nobody opens.
 *
 * A sent row and a received row share the columns, because they are the same
 * event seen from opposite ends: what moved, how much, and how it ended. Only
 * the action differs — one can be repeated, the other can be opened. Received
 * text and files also appear as cards under the row, so a mixed arrival reads
 * as the several things it was rather than one opaque count. */
export function HistoryRow({
  entry,
  now,
  lit,
  loadMedia,
  onResend,
  onOpen,
  onReveal,
}: {
  entry: HistoryEntry;
  /** Shared clock, so every row agrees on what "Today" means. */
  now?: number;
  /** Pointed at by a notification, for the moment after it was clicked. */
  lit?: boolean;
  /** Reads received photo/video previews for the cards. Absent where cards
   * are not shown, such as recent sends. */
  loadMedia?: MediaLoader;
  /** Absent where the row is shown without actions, such as Recent. */
  onResend?: (entry: HistoryEntry) => void;
  onOpen?: (entry: HistoryEntry, item: HistoryItem | null) => void;
  onReveal?: (entry: HistoryEntry, item: HistoryItem | null) => void;
}) {
  const speed = entry.ms > 0 ? entry.bytes / (entry.ms / 1000) : 0;
  const received = entry.direction === "received";
  const who = entry.peer || "A device";
  const items = displayItems(entry, received);
  const files = items.filter((item) => item.kind === "file" && item.path);
  const texts = items.filter((item) => item.kind === "text");
  const firstItem = items[0] ?? null;
  const shown = items.slice(0, STRIP_LIMIT);
  const extra = items.length - shown.length;

  // A receive has no error to explain, so the second line answers the other
  // question the row raises: where the file went, or that text stays in Flit.
  const folder = received
    ? landingFolder(files[0]?.path ?? entry.paths[0])
    : "";
  const sub = !received
    ? ""
    : files.length > 0 && texts.length > 0
      ? folder
        ? `Files in ${folder} · text in Flit`
        : "Files and text"
      : files.length > 0
        ? folder
          ? `Saved in ${folder}`
          : ""
        : texts.length > 0
          ? "Text kept in Flit"
          : "";

  const firstFile = files[0] ?? null;
  const canReveal =
    received &&
    onReveal !== undefined &&
    (firstFile !== null || entry.paths.length > 0);
  const copyItem = received && files.length === 0 && texts.length === 1 ? texts[0] : null;
  const sentHasText = items.some((item) => item.kind === "text");

  return (
    <div
      className={`row${lit ? " row-lit" : ""}${shown.length > 0 ? " row-has-items" : ""}`}
      data-at={entry.at}
    >
      <span className="when">{when(entry.at, now)}</span>

      <span className="who">
        <span className="who-text">
          <span className="name">{who}</span>
          {received ? (
            sub ? (
              <span className="sub">{sub}</span>
            ) : null
          ) : entry.ok ? null : (
            <span className="row-error">{entry.error}</span>
          )}
        </span>
      </span>

      <span className="num">{historyItemCount(entry)}</span>

      <span className="cell-stack">
        <span className="num">{bytes(entry.bytes)}</span>
        {/* There is no send clock on the receiving side, and inventing one
            would make a receive look measured when it was not. */}
        <span className="sub">{received ? "—" : duration(entry.ms)}</span>
      </span>

      <span className="num">{received ? "—" : rate(speed)}</span>

      <span className="outcome" data-ok={entry.ok}>
        {entry.ok ? <CheckIcon size={12} /> : <AlertIcon size={12} />}
        {received ? "Received" : entry.ok ? "Saved" : "Not sent"}
      </span>

      <span className={received ? "row-actions always" : "row-actions"}>
        {received ? (
          <>
            {onOpen ? (
              <button
                type="button"
                className="btn btn-quiet"
                onClick={() => onOpen(entry, firstItem)}
                title={
                  firstItem?.kind === "text"
                    ? "Read the text that arrived"
                    : firstItem
                      ? "Open the first item that arrived"
                      : "Open the first file that arrived"
                }
              >
                Open
              </button>
            ) : null}
            {canReveal && onReveal ? (
              <button
                type="button"
                className="btn btn-quiet"
                onClick={() => onReveal(entry, firstFile)}
                title="Show the file in the file manager"
              >
                Show in folder
              </button>
            ) : null}
            {copyItem ? (
              <CopyButton
                text={copyItem.text ?? ""}
                label="Copy"
                accessibleLabel="Copy received text"
              />
            ) : null}
          </>
        ) : entry.paths.length > 0 && onResend ? (
          <button
            type="button"
            className="btn btn-quiet"
            onClick={() => onResend(entry)}
            title={
              sentHasText
                ? `Send the same items to ${who} again`
                : `Send the files to ${who} again`
            }
          >
            Send again
          </button>
        ) : null}
      </span>

      {shown.length > 0 ? (
        <ul className="row-items" aria-label={received ? "What arrived" : "What was sent"}>
          {shown.map((item, index) => {
            const at = item.at > 0 ? item.at : entry.at;
            const itemSender =
              item.sender?.trim() || entry.peer?.trim() || null;
            if (item.kind === "text") {
              const body = (
                <>
                  <span className="item-glyph" aria-hidden>
                    <MessageIcon size={14} />
                  </span>
                  <span className="item-body">
                    <span className="item-preview">
                      {received ? textPreview(item.text, 120) : "Message"}
                    </span>
                    <span className="item-meta">
                      {received
                        ? `Text${itemSender ? ` from ${itemSender}` : ""} · received ${when(at, now)}`
                        : "Sent as text"}
                    </span>
                  </span>
                </>
              );
              const key = itemKey(item, index);
              return (
                <li key={key} className="item-cell">
                  {received && onOpen ? (
                    <button
                      type="button"
                      className="item-card item-text item-hit"
                      onClick={() => onOpen(entry, item)}
                      title={
                        itemSender
                          ? `Read the text from ${itemSender}`
                          : "Read the text"
                      }
                    >
                      {body}
                    </button>
                  ) : (
                    <div className="item-card item-text">{body}</div>
                  )}
                </li>
              );
            }

            const path = item.path ?? "";
            const kind = mediaKindFor(path);
            const fileInner = (
              <>
                {received && path && kind ? (
                  <MediaThumb
                    path={path}
                    bytes={item.bytes}
                    loadMedia={loadMedia}
                  />
                ) : (
                  <span className="item-glyph" aria-hidden>
                    {path ? fileGlyph(path) : <FileIcon size={16} />}
                  </span>
                )}
                <span className="item-body">
                  <span className="item-name" title={item.name || path}>
                    {item.name || baseName(path) || "File"}
                  </span>
                  <span className="item-meta">
                    {[
                      kind === "image"
                        ? "Photo"
                        : kind === "video"
                          ? "Video"
                          : "File",
                      item.bytes > 0 ? bytes(item.bytes) : null,
                      received ? `received ${when(at, now)}` : null,
                    ]
                      .filter(Boolean)
                      .join(" · ")}
                  </span>
                </span>
              </>
            );
            const key = itemKey(item, index);
            const openable = received && onOpen && path.length > 0;
            return (
              <li key={key} className="item-cell">
                {openable ? (
                  <button
                    type="button"
                    className="item-card item-file item-hit"
                    onClick={() => onOpen(entry, item)}
                    title={
                      kind === "image"
                        ? `View ${item.name}`
                        : kind === "video"
                          ? `Play ${item.name}`
                          : `Open ${item.name}`
                    }
                  >
                    {fileInner}
                  </button>
                ) : (
                  <div className="item-card item-file">{fileInner}</div>
                )}
              </li>
            );
          })}
          {extra > 0 ? (
            <li className="item-cell item-more" aria-hidden>
              +{extra} more
            </li>
          ) : null}
        </ul>
      ) : null}
    </div>
  );
}

export function HistoryHead() {
  return (
    <div className="row row-head">
      <span>When</span>
      <span>Device</span>
      <span className="num">Items</span>
      <span className="num">Size</span>
      <span className="num">Rate</span>
      <span>Result</span>
      <span />
    </div>
  );
}
