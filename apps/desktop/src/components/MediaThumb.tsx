import { useEffect, useRef, useState } from "react";

import {
  cacheVideoFrame,
  cachedVideoFrame,
  clockTime,
  extractVideoFrame,
  loadMediaCached,
  mediaKindFor,
  thumbnailCap,
  withThumbSlot,
  type MediaLoader,
} from "../lib/media";
import { PhotoIcon, VideoIcon } from "./Icons";

/** A small poster for one received photo or video in the history list.
 *
 * The file is read only after the card comes near the viewport, one or two at a
 * time, and only under the size cap; larger files keep the glyph fallback and
 * open normally in the viewer. Failures fall back quietly to the glyph. */
export function MediaThumb({
  path,
  bytes,
  loadMedia,
}: {
  path: string;
  /** Known size, used to skip files too large for a list thumbnail. Zero when
   * an old row did not record it, in which case the shell's preview cap still
   * guards the read. */
  bytes: number;
  loadMedia?: MediaLoader;
}) {
  const kind = mediaKindFor(path);
  const cached = kind === "video" ? cachedVideoFrame(path) : undefined;
  const [src, setSrc] = useState<string | null>(cached?.frame ?? null);
  const [duration, setDuration] = useState(cached?.duration ?? 0);
  const [failed, setFailed] = useState(false);
  const [visible, setVisible] = useState(false);
  const holder = useRef<HTMLSpanElement>(null);

  // A reused component for a different path starts from that path's cache,
  // not the previous file's poster.
  useEffect(() => {
    const known = kind === "video" ? cachedVideoFrame(path) : undefined;
    setSrc(known?.frame ?? null);
    setDuration(known?.duration ?? 0);
    setFailed(false);
    setVisible(false);
  }, [path, kind]);

  useEffect(() => {
    const node = holder.current;
    if (!node || src || failed) return;
    if (typeof IntersectionObserver === "undefined") {
      setVisible(true);
      return;
    }
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) {
          setVisible(true);
          observer.disconnect();
        }
      },
      { rootMargin: "200px" },
    );
    observer.observe(node);
    return () => observer.disconnect();
  }, [src, failed, path]);

  useEffect(() => {
    if (!visible || src || failed || !kind || !loadMedia) return;
    if (bytes > thumbnailCap(kind)) return;
    let cancelled = false;
    const abort = new AbortController();
    void withThumbSlot(async () => {
      if (cancelled) return undefined;
      const payload = await loadMediaCached(path, loadMedia);
      if (cancelled) return undefined;
      if (kind === "image") return { image: payload.data, duration: 0 };
      const known = cachedVideoFrame(path);
      const info = known ?? (await extractVideoFrame(payload.data, abort.signal));
      cacheVideoFrame(path, info);
      return { image: info.frame, duration: info.duration };
    })
      .then((result) => {
        if (cancelled || !result) return;
        if (result.image) setSrc(result.image);
        if (result.duration > 0) setDuration(result.duration);
      })
      .catch(() => {
        if (!cancelled) setFailed(true);
      });
    return () => {
      cancelled = true;
      abort.abort();
    };
  }, [visible, src, failed, kind, path, bytes, loadMedia]);

  return (
    <span className="item-thumb" ref={holder} aria-hidden>
      {src ? (
        <img
          src={src}
          alt=""
          loading="lazy"
          decoding="async"
          onError={() => {
            setSrc(null);
            setFailed(true);
          }}
        />
      ) : (
        <span className="item-thumb-fallback">
          {kind === "image" ? <PhotoIcon size={16} /> : <VideoIcon size={16} />}
        </span>
      )}
      {kind === "video" && duration > 0 ? (
        <span className="item-thumb-badge">{clockTime(duration)}</span>
      ) : null}
    </span>
  );
}
