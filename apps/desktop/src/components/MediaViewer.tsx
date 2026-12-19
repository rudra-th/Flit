import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type PointerEvent as ReactPointerEvent,
} from "react";

import { useDialogFocus } from "../lib/dialog";
import {
  clockTime,
  loadMediaCached,
  mediaKindFor,
  mediaPosition,
  mediaWhen,
  type MediaLoader,
  type ReceivedMediaItem,
} from "../lib/media";
import type { MediaPayload } from "../lib/types";
import {
  AlertIcon,
  ChevronLeftIcon,
  ChevronRightIcon,
  CloseIcon,
  FileIcon,
  FolderIcon,
  PauseIcon,
  PhotoIcon,
  PlayIcon,
  ShareIcon,
  TrashIcon,
  VideoIcon,
  VolumeOffIcon,
  VolumeOnIcon,
  ZoomInIcon,
  ZoomOutIcon,
} from "./Icons";

const MAX_ZOOM = 4;
const MIN_ZOOM = 1;

function clampPan(
  x: number,
  y: number,
  zoom: number,
  stage: HTMLElement | null,
): { x: number; y: number } {
  if (zoom <= MIN_ZOOM) return { x: 0, y: 0 };
  if (!stage) return { x, y };
  const maxX = (stage.clientWidth * (zoom - 1)) / 2;
  const maxY = (stage.clientHeight * (zoom - 1)) / 2;
  return {
    x: Math.max(-maxX, Math.min(maxX, x)),
    y: Math.max(-maxY, Math.min(maxY, y)),
  };
}

function describeError(error: unknown): string {
  if (typeof error === "string" && error.trim().length > 0) return error;
  if (error instanceof Error && error.message.trim().length > 0) {
    return error.message;
  }
  return "This file can't be previewed here.";
}

/** A received photo or video, opened in place.
 *
 * The viewer reads only the current file through the shell, keeps one small
 * cache between navigation and the list, and pauses and releases the video
 * whenever its item changes or the sheet closes. All actions on the file live
 * at the bottom; the file's own actions (delete) ask once before doing
 * anything. */
export function MediaViewer({
  items,
  index,
  onIndexChange,
  onClose,
  onDelete,
  onOpen,
  onReveal,
  onShare,
  onToast,
  loadMedia,
}: {
  items: ReceivedMediaItem[];
  index: number;
  onIndexChange: (index: number) => void;
  onClose: () => void;
  /** Delete the current file. True when it is gone and the viewer may move
   * on or close. */
  onDelete: (item: ReceivedMediaItem) => Promise<boolean>;
  onOpen: (item: ReceivedMediaItem) => void | Promise<void>;
  onReveal: (item: ReceivedMediaItem) => void | Promise<void>;
  /** Open the shell's browser share for this file. */
  onShare: (item: ReceivedMediaItem) => void | Promise<void>;
  onToast: (message: string, tone?: "ok" | "bad") => void;
  loadMedia: MediaLoader;
}) {
  const item = items[index];
  const path = item?.path ?? "";
  const kind = mediaKindFor(path);
  const isImage = kind === "image";
  const isVideo = kind === "video";

  const panel = useRef<HTMLDivElement>(null);
  const stageRef = useRef<HTMLDivElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const drag = useRef<{
    pointerId: number;
    x: number;
    y: number;
    ox: number;
    oy: number;
  } | null>(null);

  const [payload, setPayload] = useState<MediaPayload | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [imageFailed, setImageFailed] = useState(false);
  const [videoError, setVideoError] = useState<string | null>(null);
  const [videoReady, setVideoReady] = useState(false);
  const [playing, setPlaying] = useState(false);
  const [muted, setMuted] = useState(false);
  const [current, setCurrent] = useState(0);
  const [duration, setDuration] = useState(0);
  const [zoom, setZoom] = useState(MIN_ZOOM);
  const [offset, setOffset] = useState({ x: 0, y: 0 });
  const [confirming, setConfirming] = useState(false);
  const [busy, setBusy] = useState<"delete" | "share" | null>(null);

  // A new item is a new document: drop every piece of state that belonged to
  // the previous photo or clip, and put focus back inside the sheet after a
  // delete moved the viewer to its neighbor.
  useEffect(() => {
    setPayload(null);
    setLoading(true);
    setError(null);
    setImageFailed(false);
    setVideoError(null);
    setVideoReady(false);
    setPlaying(false);
    setMuted(false);
    setCurrent(0);
    setDuration(0);
    setZoom(MIN_ZOOM);
    setOffset({ x: 0, y: 0 });
    setConfirming(false);
    setBusy(null);
    drag.current = null;
    if (path) panel.current?.focus();
  }, [path]);

  // Read the preview through the shell, with the shared cache in front of it.
  useEffect(() => {
    if (!path) return;
    let cancelled = false;
    loadMediaCached(path, loadMedia)
      .then((result) => {
        if (cancelled) return;
        setPayload(result);
        setLoading(false);
      })
      .catch((reason: unknown) => {
        if (cancelled) return;
        setError(describeError(reason));
        setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [path, loadMedia]);

  // Pause and release the <video> element when the item changes or the sheet
  // unmounts, so a clip never keeps decoding in the background.
  useEffect(() => {
    const video = videoRef.current;
    if (!video) return;
    return () => {
      video.pause();
      video.removeAttribute("src");
      try {
        video.load();
      } catch {
        // A detached media element can already be torn down by the webview.
      }
    };
  }, [path, payload?.data]);

  const goRelative = useCallback(
    (delta: number) => {
      const next = index + delta;
      if (next >= 0 && next < items.length) onIndexChange(next);
    },
    [index, items.length, onIndexChange],
  );

  useDialogFocus(panel, () => {
    if (confirming) {
      if (busy !== "delete") setConfirming(false);
      return;
    }
    onClose();
  });

  // Arrow keys move between items, except while a form control (the seek
  // slider) is focused — there the arrows belong to that control.
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (confirming) return;
      const target = event.target as HTMLElement | null;
      const editing =
        target !== null &&
        (target.tagName === "INPUT" ||
          target.tagName === "TEXTAREA" ||
          target.tagName === "SELECT" ||
          target.isContentEditable);
      if (editing) return;
      if (event.key === "ArrowLeft") {
        event.preventDefault();
        goRelative(-1);
      } else if (event.key === "ArrowRight") {
        event.preventDefault();
        goRelative(1);
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [confirming, goRelative]);

  const applyZoom = useCallback((next: number) => {
    const clamped = Math.max(
      MIN_ZOOM,
      Math.min(MAX_ZOOM, Math.round(next * 100) / 100),
    );
    setZoom(clamped);
    setOffset((currentOffset) =>
      clampPan(currentOffset.x, currentOffset.y, clamped, stageRef.current),
    );
  }, []);

  // Wheel zoom on the image. The listener has to be non-passive so the page
  // behind the sheet does not scroll while the wheel changes the zoom.
  const showImage = isImage && payload !== null && !loading && !error && !imageFailed;
  const skipWheel = !showImage;
  useEffect(() => {
    const stage = stageRef.current;
    if (skipWheel || !stage) return;
    const onWheel = (event: WheelEvent) => {
      event.preventDefault();
      const factor = Math.exp(-event.deltaY * 0.0015);
      applyZoom(zoom * factor);
    };
    stage.addEventListener("wheel", onWheel, { passive: false });
    return () => stage.removeEventListener("wheel", onWheel);
  }, [skipWheel, zoom, applyZoom]);

  const onDoubleClick = () => {
    if (!showImage) return;
    applyZoom(zoom > 1 ? 1 : 2);
  };

  const onPointerDown = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (!showImage || zoom <= 1) return;
    if (event.pointerType === "mouse" && event.button !== 0) return;
    event.currentTarget.setPointerCapture?.(event.pointerId);
    drag.current = {
      pointerId: event.pointerId,
      x: event.clientX,
      y: event.clientY,
      ox: offset.x,
      oy: offset.y,
    };
  };

  const onPointerMove = (event: ReactPointerEvent<HTMLDivElement>) => {
    const active = drag.current;
    if (!active || active.pointerId !== event.pointerId) return;
    setOffset(
      clampPan(
        active.ox + (event.clientX - active.x),
        active.oy + (event.clientY - active.y),
        zoom,
        stageRef.current,
      ),
    );
  };

  const endDrag = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (drag.current?.pointerId !== event.pointerId) return;
    drag.current = null;
    event.currentTarget.releasePointerCapture?.(event.pointerId);
  };

  const togglePlay = () => {
    const video = videoRef.current;
    if (!video || videoError) return;
    if (video.paused) {
      void video
        .play()
        .catch(() => setVideoError("This video couldn't be played here."));
    } else {
      video.pause();
    }
  };

  const toggleMute = () => {
    const video = videoRef.current;
    if (!video) return;
    const next = !video.muted;
    video.muted = next;
    setMuted(next);
  };

  const seek = (value: number) => {
    if (!Number.isFinite(value)) return;
    const video = videoRef.current;
    setCurrent(value);
    if (video) video.currentTime = value;
  };

  const share = async () => {
    if (busy !== null || !item) return;
    setBusy("share");
    try {
      await onShare(item);
    } catch (reason: unknown) {
      onToast(describeError(reason), "bad");
    } finally {
      setBusy(null);
    }
  };

  const remove = async () => {
    if (busy !== null || !item) return;
    setBusy("delete");
    try {
      const removed = await onDelete(item);
      if (!removed) {
        setBusy(null);
        setConfirming(false);
      }
    } catch (reason: unknown) {
      onToast(describeError(reason), "bad");
      setBusy(null);
      setConfirming(false);
    }
  };

  if (!item || !path) return null;

  const failed = error
    ? error
    : imageFailed
      ? "This image couldn't be shown here."
      : videoError;
  const cleanSender = item.sender?.trim() ?? "";
  const title = item.name || "Received file";
  const meta = [
    cleanSender ? `From ${cleanSender}` : null,
    mediaWhen(item),
    mediaPosition(index, items.length),
  ]
    .filter(Boolean)
    .join(" · ");
  const seekable = Number.isFinite(duration) && duration > 0;
  const shownTime = seekable ? Math.min(current, duration) : 0;

  return (
    <div
      className="consent-veil viewer-veil media-veil"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget && busy !== "delete") {
          onClose();
        }
      }}
    >
      <div
        ref={panel}
        className="consent media-viewer"
        role="dialog"
        aria-modal="true"
        aria-labelledby="media-viewer-title"
        aria-describedby="media-viewer-meta"
        tabIndex={-1}
      >
        <header className="viewer-head">
          <span className="viewer-glyph" aria-hidden>
            {isVideo ? <VideoIcon size={18} /> : <PhotoIcon size={18} />}
          </span>
          <div className="viewer-title">
            <p className="consent-kicker">{isVideo ? "Video" : "Photo"}</p>
            <h2 id="media-viewer-title">{title}</h2>
            <p className="viewer-meta" id="media-viewer-meta">
              {meta}
            </p>
          </div>
        </header>

        <div className="media-stage-wrap">
          {items.length > 1 ? (
            <button
              type="button"
              className="media-nav media-nav-prev"
              aria-label="Previous item"
              title="Previous item"
              disabled={index <= 0 || busy === "delete"}
              onClick={() => goRelative(-1)}
            >
              <ChevronLeftIcon size={20} />
            </button>
          ) : null}

          <div
            ref={stageRef}
            className="media-stage"
            data-zoomable={showImage && zoom > 1 ? "true" : undefined}
            onDoubleClick={onDoubleClick}
            onPointerDown={onPointerDown}
            onPointerMove={onPointerMove}
            onPointerUp={endDrag}
            onPointerCancel={endDrag}
          >
            {loading ? (
              <div className="media-loading" role="status">
                <span className="media-spinner" aria-hidden />
                Loading preview…
              </div>
            ) : failed ? (
              <div className="media-error" role="alert">
                <AlertIcon size={22} />
                <span>{failed}</span>
                <span className="media-error-hint">
                  Open it in another app, or show it in its folder.
                </span>
              </div>
            ) : showImage && payload ? (
              <img
                className="media-image"
                src={payload.data}
                alt={title}
                draggable={false}
                style={{
                  transform: `translate(${offset.x}px, ${offset.y}px) scale(${zoom})`,
                }}
                onError={() => setImageFailed(true)}
              />
            ) : isVideo && payload ? (
              <>
                <video
                  key={path}
                  ref={videoRef}
                  className="media-video"
                  src={payload.data}
                  playsInline
                  preload="metadata"
                  onClick={togglePlay}
                  onLoadedMetadata={(event) => {
                    const node = event.currentTarget;
                    setDuration(
                      Number.isFinite(node.duration) && node.duration > 0
                        ? node.duration
                        : 0,
                    );
                    setCurrent(node.currentTime || 0);
                  }}
                  onDurationChange={(event) => {
                    const node = event.currentTarget;
                    setDuration(
                      Number.isFinite(node.duration) && node.duration > 0
                        ? node.duration
                        : 0,
                    );
                  }}
                  onLoadedData={() => setVideoReady(true)}
                  onCanPlay={() => setVideoReady(true)}
                  onTimeUpdate={(event) =>
                    setCurrent(event.currentTarget.currentTime || 0)
                  }
                  onPlay={() => setPlaying(true)}
                  onPause={() => setPlaying(false)}
                  onEnded={() => setPlaying(false)}
                  onVolumeChange={(event) =>
                    setMuted(event.currentTarget.muted)
                  }
                  onError={() => {
                    setVideoReady(false);
                    setVideoError("This video couldn't be played here.");
                  }}
                />
                {!videoReady ? (
                  <div
                    className="media-loading media-loading-overlay"
                    role="status"
                  >
                    <span className="media-spinner" aria-hidden />
                    Loading video…
                  </div>
                ) : null}
              </>
            ) : (
              <div className="media-error" role="alert">
                <AlertIcon size={22} />
                <span>This file can't be previewed here.</span>
                <span className="media-error-hint">
                  Open it in another app, or show it in its folder.
                </span>
              </div>
            )}
          </div>

          {showImage ? (
            <div className="media-zoom" role="group" aria-label="Image zoom">
              <button
                type="button"
                className="btn btn-icon"
                aria-label="Zoom out"
                title="Zoom out"
                disabled={zoom <= MIN_ZOOM}
                onClick={() => applyZoom(zoom - 0.5)}
              >
                <ZoomOutIcon size={16} />
              </button>
              <span className="media-zoom-value" aria-live="polite">
                {Math.round(zoom * 100)}%
              </span>
              <button
                type="button"
                className="btn btn-icon"
                aria-label="Zoom in"
                title="Zoom in"
                disabled={zoom >= MAX_ZOOM}
                onClick={() => applyZoom(zoom + 0.5)}
              >
                <ZoomInIcon size={16} />
              </button>
            </div>
          ) : null}

          {items.length > 1 ? (
            <button
              type="button"
              className="media-nav media-nav-next"
              aria-label="Next item"
              title="Next item"
              disabled={index >= items.length - 1 || busy === "delete"}
              onClick={() => goRelative(1)}
            >
              <ChevronRightIcon size={20} />
            </button>
          ) : null}
        </div>

        {isVideo && payload && !error && !videoError ? (
          <div className="video-controls" role="group" aria-label="Video controls">
            <button
              type="button"
              className="btn btn-icon"
              aria-label={playing ? "Pause" : "Play"}
              title={playing ? "Pause" : "Play"}
              disabled={!videoReady || busy === "delete"}
              onClick={togglePlay}
            >
              {playing ? <PauseIcon size={16} /> : <PlayIcon size={16} />}
            </button>
            <input
              className="video-seek"
              type="range"
              min={0}
              max={seekable ? duration : 0}
              step={0.05}
              value={shownTime}
              disabled={!seekable || busy === "delete"}
              aria-label="Seek video"
              aria-valuetext={`${clockTime(shownTime)} of ${clockTime(duration)}`}
              onChange={(event) => seek(Number(event.target.value))}
            />
            <span className="video-time">
              {clockTime(shownTime)} / {clockTime(duration)}
            </span>
            <button
              type="button"
              className="btn btn-icon"
              aria-label={muted ? "Unmute" : "Mute"}
              title={muted ? "Unmute" : "Mute"}
              aria-pressed={muted}
              disabled={!videoReady || busy === "delete"}
              onClick={toggleMute}
            >
              {muted ? <VolumeOffIcon size={16} /> : <VolumeOnIcon size={16} />}
            </button>
          </div>
        ) : null}

        {confirming ? (
          <div className="viewer-confirm" role="group" aria-label="Confirm delete">
            <span>
              Delete {title}? It will be removed from this computer.
            </span>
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
            <button
              type="button"
              className="btn btn-quiet"
              disabled={busy !== null}
              onClick={() => {
                void share();
              }}
            >
              <ShareIcon size={12} />
              {busy === "share" ? "Opening…" : "Share in browser"}
            </button>
            <button
              type="button"
              className="btn btn-quiet"
              disabled={busy !== null}
              onClick={() => {
                void onReveal(item);
              }}
            >
              <FolderIcon size={12} />
              Show in folder
            </button>
            <button
              type="button"
              className="btn btn-quiet"
              disabled={busy !== null}
              onClick={() => {
                void onOpen(item);
              }}
            >
              <FileIcon size={12} />
              Open in default app
            </button>
            <span className="viewer-spacer" />
            <button
              type="button"
              className="btn btn-quiet viewer-delete"
              disabled={busy !== null}
              onClick={() => setConfirming(true)}
            >
              <TrashIcon size={12} />
              Delete
            </button>
            <button type="button" className="btn btn-quiet" onClick={onClose}>
              <CloseIcon size={12} />
              Close
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
