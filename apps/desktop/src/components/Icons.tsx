/** Line icons at 1.5px stroke, 16px by default.
 *
 * They are drawn here instead of pulled from an icon package so the set has
 * one weight and one corner treatment, and so nothing in the UI is a stock
 * glyph from a kit. */

import type { SVGProps } from "react";

type IconProps = SVGProps<SVGSVGElement> & { size?: number };

function base({ size = 16, ...rest }: IconProps) {
  return {
    width: size,
    height: size,
    viewBox: "0 0 24 24",
    fill: "none",
    stroke: "currentColor",
    strokeWidth: 1.5,
    strokeLinecap: "round" as const,
    strokeLinejoin: "round" as const,
    "aria-hidden": true,
    ...rest,
  };
}

/** The product mark: two chevrons, the whole idea in 16px. */
export function Mark({ size = 20, ...rest }: IconProps) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={2}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden
      {...rest}
    >
      <path d="M4 6.5 10 12l-6 5.5" />
      <path d="M12.5 6.5 18.5 12l-6 5.5" opacity={0.55} />
    </svg>
  );
}

export function SendIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M4 12h11" />
      <path d="M10.5 7 15.5 12l-5 5" />
      <path d="M20 5v14" opacity={0.5} />
    </svg>
  );
}

export function HistoryIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <circle cx="12" cy="12" r="7.75" />
      <path d="M12 8.25V12l2.75 1.75" />
    </svg>
  );
}

export function PulseIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M3 12h3.5l2.25-5.5 3.5 11 2.5-5.5H21" />
    </svg>
  );
}

/** A destination typed in rather than discovered: a pin, not a place. */
export function AddressIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M12 21s6-5.25 6-10a6 6 0 1 0-12 0c0 4.75 6 10 6 10z" />
      <circle cx="12" cy="11" r="2.25" />
    </svg>
  );
}

export function DeviceIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <rect x="3.25" y="4.25" width="17.5" height="11.5" rx="1.75" />
      <path d="M9 20h6M12 15.75V20" />
    </svg>
  );
}

export function LaptopIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <rect x="4.5" y="5" width="15" height="10" rx="1.5" />
      <path d="M2.75 18.5h18.5" />
    </svg>
  );
}

export function PhoneIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <rect x="7.25" y="2.75" width="9.5" height="18.5" rx="2.25" />
      <path d="M10.5 18.5h3" />
    </svg>
  );
}

export function TabletIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <rect x="5.25" y="3" width="13.5" height="18" rx="2" />
      <path d="M10.5 18.25h3" />
    </svg>
  );
}

export function ServerIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <rect x="3.75" y="4.25" width="16.5" height="6" rx="1.5" />
      <rect x="3.75" y="13.75" width="16.5" height="6" rx="1.5" />
      <path d="M7.25 7.25h.01M7.25 16.75h.01" />
    </svg>
  );
}

export function PlusIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M12 5.5v13M5.5 12h13" />
    </svg>
  );
}

export function CloseIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M6.5 6.5l11 11M17.5 6.5l-11 11" />
    </svg>
  );
}

export function MinusIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M5.5 12h13" />
    </svg>
  );
}

export function WindowIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <rect x="5.5" y="5.5" width="13" height="13" rx="1.5" />
    </svg>
  );
}

/** A browser window: the destination that needs nothing installed. */
export function BrowserIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <rect x="3.5" y="4.5" width="17" height="15" rx="2.5" />
      <path d="M3.5 9h17" />
      <path d="M6.5 6.75h.01M9 6.75h.01" />
    </svg>
  );
}

export function DropIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M12 4v8.5M8.75 9.5 12 12.75l3.25-3.25" />
      <path d="M4.75 17v1.25a1.5 1.5 0 0 0 1.5 1.5h11.5a1.5 1.5 0 0 0 1.5-1.5V17" />
    </svg>
  );
}

export function FolderIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M3.75 6.75A1.75 1.75 0 0 1 5.5 5h3.1a1.5 1.5 0 0 1 1.1.46l1.2 1.24H18.5a1.75 1.75 0 0 1 1.75 1.75v7.3a1.75 1.75 0 0 1-1.75 1.75h-13a1.75 1.75 0 0 1-1.75-1.75Z" />
    </svg>
  );
}

export function FileIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M13.5 4H7.25A1.75 1.75 0 0 0 5.5 5.75v12.5A1.75 1.75 0 0 0 7.25 20h9.5a1.75 1.75 0 0 0 1.75-1.75V8.5Z" />
      <path d="M13.5 4v4.5h5" />
    </svg>
  );
}

export function CopyIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <rect x="9" y="9" width="10.5" height="10.5" rx="1.5" />
      <path d="M6.5 15H5a1.5 1.5 0 0 1-1.5-1.5V5A1.5 1.5 0 0 1 5 3.5h8.5A1.5 1.5 0 0 1 15 5v1.5" />
    </svg>
  );
}

/** The clipboard itself, rather than two sheets of paper: Paste is about what
 * is already copied, not about copying again. */
export function ClipboardIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M9 5.5H7.25A1.75 1.75 0 0 0 5.5 7.25v11A1.75 1.75 0 0 0 7.25 20h9.5a1.75 1.75 0 0 0 1.75-1.75v-11a1.75 1.75 0 0 0-1.75-1.75H15" />
      <rect x="9" y="3.5" width="6" height="4" rx="1.25" />
    </svg>
  );
}

/** A note that travels as text: the Message intent, not a chat. */
export function MessageIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M4.5 6.75A2.25 2.25 0 0 1 6.75 4.5h10.5a2.25 2.25 0 0 1 2.25 2.25v6a2.25 2.25 0 0 1-2.25 2.25H12l-4.25 3v-3H6.75A2.25 2.25 0 0 1 4.5 12.75Z" />
      <path d="M8.5 8.25h7M8.5 11h4.5" />
    </svg>
  );
}

export function CheckIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M5 12.5 9.5 17 19 7" />
    </svg>
  );
}

export function AlertIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <circle cx="12" cy="12" r="8" />
      <path d="M12 8v4.75M12 15.75v.25" />
    </svg>
  );
}

/** Pinned: a star that fills when the pin is on. */
export function StarIcon({ filled = false, ...rest }: IconProps & { filled?: boolean }) {
  return (
    <svg {...base(rest)} fill={filled ? "currentColor" : "none"}>
      <path d="M12 4.4l2.42 4.9 5.41.79-3.92 3.82.93 5.39L12 16.76l-4.84 2.54.93-5.39-3.92-3.82 5.41-.79Z" />
    </svg>
  );
}

/** The row menu: one control that holds the switches that do not fit. */
export function MoreIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <circle cx="5.5" cy="12" r="1.1" fill="currentColor" stroke="none" />
      <circle cx="12" cy="12" r="1.1" fill="currentColor" stroke="none" />
      <circle cx="18.5" cy="12" r="1.1" fill="currentColor" stroke="none" />
    </svg>
  );
}

export function ShareIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M12 15V4" />
      <path d="m8.25 7.75 3.75-3.75 3.75 3.75" />
      <path d="M5 13.5v4.25a1.75 1.75 0 0 0 1.75 1.75h10.5A1.75 1.75 0 0 0 19 17.75V13.5" />
    </svg>
  );
}

export function DownloadIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M12 4.5v9.75" />
      <path d="m8.25 10.75 3.75 3.75 3.75-3.75" />
      <path d="M5 19.5h14" />
    </svg>
  );
}

export function TrashIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M4.75 7h14.5" />
      <path d="M9.5 7V5.25A1.25 1.25 0 0 1 10.75 4h2.5a1.25 1.25 0 0 1 1.25 1.25V7" />
      <path d="m6.75 7 .72 11.25A1.75 1.75 0 0 0 9.22 20h5.56a1.75 1.75 0 0 0 1.75-1.75L17.25 7" />
      <path d="M10.25 10.75v5.25M13.75 10.75v5.25" />
    </svg>
  );
}

export function ZoomInIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <circle cx="10.75" cy="10.75" r="6" />
      <path d="m15.25 15.25 4.5 4.5" />
      <path d="M8 10.75h5.5M10.75 8v5.5" />
    </svg>
  );
}

export function ZoomOutIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <circle cx="10.75" cy="10.75" r="6" />
      <path d="m15.25 15.25 4.5 4.5" />
      <path d="M8 10.75h5.5" />
    </svg>
  );
}

export function ChevronLeftIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="m14.5 6-6 6 6 6" />
    </svg>
  );
}

export function ChevronRightIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="m9.5 6 6 6-6 6" />
    </svg>
  );
}

export function PlayIcon(props: IconProps) {
  return (
    <svg {...base({ ...props, fill: "currentColor", stroke: "none" })}>
      <path d="M8 5.5v13l10.5-6.5Z" />
    </svg>
  );
}

export function PauseIcon(props: IconProps) {
  return (
    <svg {...base({ ...props, fill: "currentColor", stroke: "none" })}>
      <rect x="7" y="5.5" width="3.5" height="13" rx="1" />
      <rect x="13.5" y="5.5" width="3.5" height="13" rx="1" />
    </svg>
  );
}

export function VolumeOnIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M4.75 9.75h3L12 6.25v11.5l-4.25-3.5h-3Z" />
      <path d="M15 9.25a4 4 0 0 1 0 5.5M17.5 6.75a7.5 7.5 0 0 1 0 10.5" />
    </svg>
  );
}

export function VolumeOffIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <path d="M4.75 9.75h3L12 6.25v11.5l-4.25-3.5h-3Z" />
      <path d="m15.5 9.5 4.5 5M20 9.5l-4.5 5" />
    </svg>
  );
}

export function PhotoIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <rect x="3.75" y="5" width="16.5" height="14" rx="2" />
      <circle cx="8.5" cy="9.5" r="1.4" />
      <path d="m4.75 17 4.5-4.5 3 3 2.25-2.25 4.75 4.75" />
    </svg>
  );
}

export function VideoIcon(props: IconProps) {
  return (
    <svg {...base(props)}>
      <rect x="3.75" y="6" width="11.5" height="12" rx="2" />
      <path d="m15.25 10.25 5-2.75v9l-5-2.75" />
    </svg>
  );
}
