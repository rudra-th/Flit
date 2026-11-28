import { useCallback, useEffect, useRef, type ReactNode } from "react";

import { CloseIcon } from "./Icons";

/** One raised surface at a time. Desktop draws it from the end edge; the
 * phone uses a bottom sheet with the same contents and the same rules. */
export function Sheet({
  title,
  onClose,
  children,
}: {
  title: string;
  onClose: () => void;
  children: ReactNode;
}) {
  const panel = useRef<HTMLDivElement>(null);
  const closing = useRef(false);

  const requestClose = useCallback(() => {
    if (closing.current) return;
    closing.current = true;
    const wait = window.matchMedia("(prefers-reduced-motion: reduce)").matches
      ? 0
      : 180;
    panel.current?.setAttribute("data-closing", "true");
    window.setTimeout(onClose, wait);
  }, [onClose]);

  useEffect(() => {
    const node = panel.current;
    if (!node) return;
    const focusable = node.querySelectorAll<HTMLElement>(
      'button, [href], input, select, textarea, [tabindex]:not([tabindex="-1"])',
    );
    // Focus the panel itself rather than its first control: opening the sheet
    // should not put a ring on Close, which reads as an armed button.
    node.focus();

    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        requestClose();
        return;
      }
      if (event.key !== "Tab" || focusable.length === 0) return;
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (event.shiftKey && document.activeElement === node) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [requestClose]);

  return (
    <div
      className="sheet-scrim"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) requestClose();
      }}
    >
      <div
        ref={panel}
        className="sheet"
        role="dialog"
        aria-modal="true"
        aria-label={title}
        tabIndex={-1}
      >
        <header className="sheet-head">
          <h2>{title}</h2>
          <button
            type="button"
            className="btn btn-icon"
            onClick={requestClose}
            aria-label="Close"
          >
            <CloseIcon size={15} />
          </button>
        </header>
        <div className="sheet-body">{children}</div>
      </div>
    </div>
  );
}
