import { useEffect, useRef } from "react";
import { getCurrentWindow } from "@tauri-apps/api/window";

import { runningInShell } from "../lib/bridge";
import type { Status, UpdateState } from "../lib/types";
import { CloseIcon, Mark, MinusIcon, WindowIcon } from "./Icons";
import { IdentityChip } from "./IdentityChip";

export type View = "send" | "history";

const NAV = [
  { id: "send" as const, label: "Send" },
  { id: "history" as const, label: "History" },
];

/** The window's one piece of chrome: the wordmark, the two places you can be,
 * and the chip that opens this device.
 *
 * It is a header, not a sidebar, because the devices are the picture and a
 * rail would crop it. The bar is also the window's drag handle, and in the
 * shell it carries the three window buttons, because the window has no frame
 * of its own. */
export function TopBar({
  view,
  title,
  collapsed,
  status,
  sheetOpen,
  update,
  onChange,
  onOpenUpdate,
  onOpenIdentity,
}: {
  view: View;
  /** The page's own title, drawn small here only once the large one has
   * scrolled under the bar. */
  title: string;
  collapsed: boolean;
  status: Status | null;
  sheetOpen: boolean;
  update: UpdateState;
  onChange: (view: View) => void;
  onOpenUpdate: () => void;
  onOpenIdentity: () => void;
}) {
  const shell = runningInShell();
  const chip = useRef<HTMLButtonElement>(null);
  const wasOpen = useRef(sheetOpen);

  // Closing the sheet puts focus back where it came from, so a keyboard user
  // does not land at the top of the page again.
  useEffect(() => {
    if (wasOpen.current && !sheetOpen) chip.current?.focus();
    wasOpen.current = sheetOpen;
  }, [sheetOpen]);

  return (
    <header className="topbar" data-tauri-drag-region>
      <div className="brand" title="Flit">
        <Mark size={20} />
        <span>Flit</span>
      </div>

      <nav className="tabs" aria-label="Flit">
        {NAV.map((item) => (
          <button
            key={item.id}
            type="button"
            className="tab"
            aria-current={view === item.id ? "page" : undefined}
            onClick={() => onChange(item.id)}
          >
            {item.label}
          </button>
        ))}
      </nav>

      {collapsed ? (
        <span className="bar-title" aria-hidden="true">
          {title}
        </span>
      ) : null}

      <div className="bar-end">
        {update.state === "found" ? (
          <button
            type="button"
            className="update-chip"
            aria-label={`Open Preferences to update to ${update.info.version}`}
            onClick={onOpenUpdate}
          >
            {update.info.version} is available
          </button>
        ) : null}

        <IdentityChip
          ref={chip}
          status={status}
          open={sheetOpen}
          onClick={onOpenIdentity}
        />

        {shell ? <WindowControls /> : null}
      </div>
    </header>
  );
}

/** Minimise, maximise and close for a window without a frame.
 *
 * Close hides to the tray instead of quitting: the receiver has to keep
 * listening, or the device stops being reachable the moment the window is
 * dismissed. Quitting is an explicit choice in the tray menu. */
function WindowControls() {
  const win = getCurrentWindow();

  return (
    <div className="win-controls">
      <button
        type="button"
        className="win"
        aria-label="Minimise"
        title="Minimise"
        onClick={() => {
          void win.minimize();
        }}
      >
        <MinusIcon size={14} />
      </button>
      <button
        type="button"
        className="win"
        aria-label="Maximise"
        title="Maximise"
        onClick={() => {
          void win.toggleMaximize();
        }}
      >
        <WindowIcon size={12} />
      </button>
      <button
        type="button"
        className="win win-close"
        aria-label="Close to the tray"
        title="Close to the tray"
        onClick={() => {
          void win.close();
        }}
      >
        <CloseIcon size={14} />
      </button>
    </div>
  );
}
