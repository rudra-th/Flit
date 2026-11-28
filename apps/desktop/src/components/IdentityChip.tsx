import { forwardRef } from "react";

import type { Status } from "../lib/types";
import { Monogram } from "./Monogram";

/** The way into identity, receiving and the network. One chip, because the
 * window has one subject: what is going where. */
export const IdentityChip = forwardRef<
  HTMLButtonElement,
  {
    status: Status | null;
    open: boolean;
    onClick: () => void;
  }
>(function IdentityChip({ status, open, onClick }, ref) {
  const name = status?.alias ?? "This device";
  return (
    <button
      ref={ref}
      type="button"
      className="identity-chip"
      aria-haspopup="dialog"
      aria-expanded={open}
      onClick={onClick}
      title={`This device · ${name}`}
    >
      <Monogram name={name} size={28} />
      <span className="identity-name">{name}</span>
    </button>
  );
});
