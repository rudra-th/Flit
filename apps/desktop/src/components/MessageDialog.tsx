import { useEffect, useRef, useState } from "react";

/** A message is a payload like any other: it is staged in the same tray, sent
 * to the same device and confirmed by the same question. The dialog is one
 * field and two buttons; an empty message is not an error, it is simply not
 * added. */
export function MessageDialog({
  initial,
  onAdd,
  onClose,
}: {
  /** The message already in the tray, when this dialog is opened to change
   * it. Adding replaces it, because two messages would arrive under the same
   * name. */
  initial?: string;
  onAdd: (text: string) => void;
  onClose: () => void;
}) {
  const [text, setText] = useState(initial ?? "");
  const area = useRef<HTMLTextAreaElement>(null);
  const close = useRef(onClose);
  close.current = onClose;
  const returnTo = useRef<HTMLElement | null>(null);

  useEffect(() => {
    returnTo.current =
      document.activeElement instanceof HTMLElement
        ? document.activeElement
        : null;
    const node = area.current;
    if (!node) return;
    node.focus();
    // Editing continues where the message stopped, not at its first letter.
    node.setSelectionRange(node.value.length, node.value.length);
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") close.current();
    };
    window.addEventListener("keydown", onKey);
    return () => {
      window.removeEventListener("keydown", onKey);
      // The chip that opened this is still on the page, so the keyboard goes
      // back to where it was rather than to the top of the document.
      returnTo.current?.focus();
    };
  }, []);

  const add = () => {
    if (text.trim().length === 0) return;
    onAdd(text);
    onClose();
  };

  return (
    <div
      className="consent-veil"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <form
        className="consent message-dialog"
        role="dialog"
        aria-modal="true"
        aria-labelledby="message-title"
        aria-describedby="message-note"
        onSubmit={(event) => {
          event.preventDefault();
          add();
        }}
      >
        <p className="consent-kicker">Message</p>
        <h2 id="message-title">Send a message</h2>
        <p className="consent-note" id="message-note">
          It arrives as text on the other device, kept inside Flit rather than
          saved as a file. Nothing is sent until the tray is sent.
        </p>

        <label className="address-field" htmlFor="message-text">
          <span>Message</span>
          <textarea
            id="message-text"
            ref={area}
            value={text}
            rows={5}
            placeholder="Paste a link or write a note"
            onChange={(event) => setText(event.target.value)}
          />
        </label>

        <div className="consent-actions">
          <button type="button" className="btn btn-quiet" onClick={onClose}>
            Cancel
          </button>
          <button
            type="submit"
            className="btn btn-accent"
            disabled={text.trim().length === 0}
          >
            Add to send
          </button>
        </div>
      </form>
    </div>
  );
}
