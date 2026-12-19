/** Media helpers shared by the history list, its thumbnails and the viewer.
 *
 * The shell only previews photos and videos, so the same extension allowlist
 * decides whether a file card opens in the in-app viewer or in the desktop's
 * default app. Everything here is bounded: list thumbnails skip files over a
 * modest size, only decode while near the viewport, and share one small cache
 * with the viewer. */

import { baseName, when } from "./format";
import type {
  HistoryEntry,
  HistoryItem,
  MediaPayload,
} from "./types";

export type MediaKind = "image" | "video";
export type MediaLoader = (path: string) => Promise<MediaPayload>;

const IMAGE_EXTENSIONS = new Set([
  "jpg",
  "jpeg",
  "jfif",
  "png",
  "gif",
  "webp",
  "bmp",
  "avif",
]);
const VIDEO_EXTENSIONS = new Set(["mp4", "m4v", "webm", "mov", "ogv"]);

/** Which preview a file name asks for, matching the shell's command allowlist. */
export function mediaKindFor(nameOrPath: string): MediaKind | null {
  const leaf = baseName(nameOrPath);
  const dot = leaf.lastIndexOf(".");
  if (dot < 0) return null;
  const ext = leaf.slice(dot + 1).toLowerCase();
  if (IMAGE_EXTENSIONS.has(ext)) return "image";
  if (VIDEO_EXTENSIONS.has(ext)) return "video";
  return null;
}

/** Clock digits for a video badge and timeline: `0:07`, `1:02:03`. */
export function clockTime(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds < 0) return "0:00";
  const total = Math.floor(seconds);
  const secs = total % 60;
  const minutes = Math.floor(total / 60) % 60;
  const hours = Math.floor(total / 3600);
  if (hours > 0) {
    return `${hours}:${minutes.toString().padStart(2, "0")}:${secs
      .toString()
      .padStart(2, "0")}`;
  }
  return `${minutes}:${secs.toString().padStart(2, "0")}`;
}

/** One photo or video in the viewer's navigation list. */
export interface ReceivedMediaItem {
  path: string;
  name: string;
  bytes: number;
  sender: string | null;
  at: number;
}

/** Every received photo/video, newest row first, in the same order the list
 * shows. Old rows without per-item metadata still contribute their visible
 * paths so their media is reachable without a migration. */
export function collectReceivedMedia(
  history: HistoryEntry[],
): ReceivedMediaItem[] {
  const found: ReceivedMediaItem[] = [];
  const seen = new Set<string>();
  for (const entry of history) {
    if (entry.direction !== "received") continue;
    let items: HistoryItem[] = entry.items ?? [];
    if (items.length === 0 && entry.paths.length > 0) {
      items = entry.paths.map((path) => ({
        kind: "file",
        name: baseName(path),
        text: null,
        sender: entry.peer || null,
        at: entry.at,
        bytes: 0,
        path,
        id: "",
      }));
    }
    for (const item of items) {
      if (item.kind !== "file" || !item.path) continue;
      if (mediaKindFor(item.path) === null) continue;
      if (seen.has(item.path)) continue;
      seen.add(item.path);
      found.push({
        path: item.path,
        name: baseName(item.name || item.path),
        bytes: item.bytes,
        sender: item.sender?.trim() || entry.peer?.trim() || null,
        at: item.at > 0 ? item.at : entry.at,
      });
    }
  }
  return found;
}

/** One sentence describing a media item's position for the viewer header. */
export function mediaPosition(index: number, count: number): string {
  return `${index + 1} of ${count}`;
}

/** When a media item landed, as the rest of the UI prints it. */
export function mediaWhen(item: ReceivedMediaItem, now = Date.now()): string {
  return `received ${when(item.at, now)}`;
}

/* ------------------------------------------------------------ media cache -- */

// A data URL costs roughly 1.33x the file's bytes in UTF-16 memory, so this
// caps the shared cache near a few tens of megabytes while keeping recent
// thumbnails and the currently open item instant.
const CACHE_MAX_CHARS = 40_000_000;
const cache = new Map<string, MediaPayload>();
const inflight = new Map<string, Promise<MediaPayload>>();
let cacheChars = 0;

function cacheSize(payload: MediaPayload): number {
  return payload.data.length;
}

function remember(path: string, payload: MediaPayload) {
  const previous = cache.get(path);
  if (previous) {
    cacheChars -= cacheSize(previous);
    cache.delete(path);
  }
  if (cacheSize(payload) > CACHE_MAX_CHARS) return;
  cache.set(path, payload);
  cacheChars += cacheSize(payload);
  while (cacheChars > CACHE_MAX_CHARS && cache.size > 1) {
    const oldest = cache.keys().next().value;
    if (oldest === undefined) break;
    const dropped = cache.get(oldest);
    cache.delete(oldest);
    if (dropped) cacheChars -= cacheSize(dropped);
  }
}

/** Read preview bytes through the shell, sharing in-flight work and a bounded
 * LRU between the list and the viewer. */
export function loadMediaCached(
  path: string,
  loader: MediaLoader,
): Promise<MediaPayload> {
  const hit = cache.get(path);
  if (hit) {
    // Refresh recency on a hit.
    cache.delete(path);
    cache.set(path, hit);
    return Promise.resolve(hit);
  }
  const pending = inflight.get(path);
  if (pending) return pending;
  const request = loader(path)
    .then((payload) => {
      remember(path, payload);
      return payload;
    })
    .finally(() => {
      inflight.delete(path);
    });
  inflight.set(path, request);
  return request;
}

/** Drop one path's cached bytes (after deletion) and its video frame. */
export function forgetMedia(path: string) {
  const cached = cache.get(path);
  if (cached) {
    cacheChars -= cacheSize(cached);
    cache.delete(path);
  }
  videoFrames.delete(path);
}

/* --------------------------------------------------------------- thumbnails -- */

/** List thumbnails read the whole file through the shell, so only modest files
 * are decoded automatically. Larger ones keep their monogram/icon fallback and
 * open normally in the viewer. */
export const THUMB_IMAGE_MAX_BYTES = 8 * 1024 * 1024;
export const THUMB_VIDEO_MAX_BYTES = 16 * 1024 * 1024;

export function thumbnailCap(kind: MediaKind): number {
  return kind === "image" ? THUMB_IMAGE_MAX_BYTES : THUMB_VIDEO_MAX_BYTES;
}

const THUMB_CONCURRENCY = 2;
let activeThumbs = 0;
const thumbWaiters: Array<() => void> = [];

/** Limit how many thumbnail loads/decodes run at once so scrolling a long
 * history list cannot ask the shell for many large files in parallel. */
export async function withThumbSlot<T>(
  task: () => Promise<T>,
): Promise<T | undefined> {
  if (activeThumbs >= THUMB_CONCURRENCY) {
    await new Promise<void>((resolve) => thumbWaiters.push(resolve));
  }
  activeThumbs += 1;
  try {
    return await task();
  } finally {
    activeThumbs -= 1;
    const next = thumbWaiters.shift();
    if (next) next();
  }
}

export interface VideoFrameInfo {
  /** A small JPEG first frame, when the webview could decode one. */
  frame: string | null;
  /** Duration in seconds, or zero when metadata did not load. */
  duration: number;
}

const videoFrames = new Map<string, VideoFrameInfo>();
const VIDEO_FRAME_LIMIT = 32;

export function cachedVideoFrame(path: string): VideoFrameInfo | undefined {
  return videoFrames.get(path);
}

export function cacheVideoFrame(path: string, info: VideoFrameInfo) {
  videoFrames.delete(path);
  videoFrames.set(path, info);
  while (videoFrames.size > VIDEO_FRAME_LIMIT) {
    const oldest = videoFrames.keys().next().value;
    if (oldest === undefined) break;
    videoFrames.delete(oldest);
  }
}

/** Pull one square frame and duration out of a small video data URL. Resolves
 * with whatever metadata arrived before the timeout/abort; never rejects. */
export function extractVideoFrame(
  src: string,
  signal?: AbortSignal,
): Promise<VideoFrameInfo> {
  if (typeof document === "undefined") {
    return Promise.resolve({ frame: null, duration: 0 });
  }
  return new Promise((resolve) => {
    const video = document.createElement("video");
    const canvas = document.createElement("canvas");
    let settled = false;
    let duration = 0;
    let frame: string | null = null;
    let timer = 0;

    const cleanup = () => {
      if (settled) return;
      settled = true;
      window.clearTimeout(timer);
      signal?.removeEventListener("abort", finish);
      video.onloadedmetadata = null;
      video.onseeked = null;
      video.onerror = null;
      video.pause();
      video.removeAttribute("src");
      try {
        video.load();
      } catch {
        // A detached media element can already be torn down by the webview.
      }
    };

    const finish = () => {
      cleanup();
      resolve({ frame, duration });
    };

    const draw = () => {
      const width = video.videoWidth;
      const height = video.videoHeight;
      if (!width || !height) return false;
      const side = Math.min(width, height);
      const sx = (width - side) / 2;
      const sy = (height - side) / 2;
      canvas.width = 160;
      canvas.height = 160;
      const context = canvas.getContext("2d");
      if (!context) return false;
      try {
        context.drawImage(video, sx, sy, side, side, 0, 0, 160, 160);
        frame = canvas.toDataURL("image/jpeg", 0.72);
        return true;
      } catch {
        return false;
      }
    };

    if (signal?.aborted) {
      finish();
      return;
    }

    timer = window.setTimeout(() => {
      // If a frame is already decodable, keep it even if seeked never fired.
      if (!frame) draw();
      finish();
    }, 8000);

    signal?.addEventListener("abort", finish, { once: true });

    video.muted = true;
    video.playsInline = true;
    video.preload = "auto";
    video.onloadedmetadata = () => {
      duration =
        Number.isFinite(video.duration) && video.duration > 0 ? video.duration : 0;
      const target =
        duration > 0 ? Math.min(0.25, Math.max(0.01, duration * 0.1)) : 0.01;
      try {
        video.currentTime = target;
      } catch {
        draw();
        finish();
      }
    };
    video.onseeked = () => {
      draw();
      finish();
    };
    video.onerror = () => finish();
    video.src = src;
    try {
      video.load();
    } catch {
      finish();
    }
  });
}
