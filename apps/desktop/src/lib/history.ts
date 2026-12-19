/** Counts and previews shared by the history list, its rows and the viewers.
 *
 * A row written before 1.0 has no `items`, so every helper falls back to the
 * old `files`/`paths` shape instead of assuming the new metadata is there. */

import type { HistoryEntry, HistoryItem } from "./types";

export function historyItems(entry: HistoryEntry): HistoryItem[] {
  return entry.items ?? [];
}

/** What the row's item column counts: per-item metadata when present, the old
 * file count otherwise. */
export function historyItemCount(entry: HistoryEntry): number {
  return entry.items !== undefined && entry.items.length > 0
    ? entry.items.length
    : entry.files;
}

/** Files and text across a set of rows, for the title note. */
export function historyKinds(entries: HistoryEntry[]): {
  files: number;
  texts: number;
} {
  let files = 0;
  let texts = 0;
  for (const entry of entries) {
    const items = entry.items ?? [];
    if (items.length === 0) {
      files += entry.files;
      continue;
    }
    for (const item of items) {
      if (item.kind === "text") texts += 1;
      else files += 1;
    }
  }
  return { files, texts };
}

/** `2 files · 1 text`, without saying "0 files" when there are none. */
export function itemsPhrase(files: number, texts: number): string {
  const filePart = `${files} ${files === 1 ? "file" : "files"}`;
  const textPart = `${texts} ${texts === 1 ? "text" : "texts"}`;
  if (texts === 0) return filePart;
  if (files === 0) return textPart;
  return `${filePart} · ${textPart}`;
}

/** The first line of a note, flattened and shortened for a card. */
export function textPreview(
  text: string | null | undefined,
  limit = 140,
): string {
  const flat = (text ?? "").replace(/\s+/g, " ").trim();
  if (flat.length === 0) return "Empty text";
  return flat.length > limit ? `${flat.slice(0, limit)}…` : flat;
}

export function firstText(items: HistoryItem[]): HistoryItem | null {
  return items.find((item) => item.kind === "text") ?? null;
}
