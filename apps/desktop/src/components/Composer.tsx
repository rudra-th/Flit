import { useState } from "react";

/** A message is one item with a name, like any other payload, except that it is
 * typed instead of picked. Enter adds it and Shift+Enter starts a new line, so
 * a link can be pasted and a note can have two lines without a second row. */
export function Composer({
  initial,
  onAdd,
  onCancel,
}: {
  /** The message already staged, when this is an edit rather than a first one. */
  initial?: string;
  onAdd: (text: string) => void;
  onCancel: () => void;
}) {
  const [text, setText] = useState(initial ?? "");
  const ready = text.trim() !== "";

  const add = () => {
    if (ready) onAdd(text);
  };

  return (
    <div className="composer">
      <label className="sr-only" htmlFor="composer-text">
        Message
      </label>
      <textarea
        id="composer-text"
        className="composer-text"
        autoFocus
        rows={3}
        maxLength={4000}
        value={text}
        placeholder="A note or a link"
        onChange={(event) => setText(event.target.value)}
        onKeyDown={(event) => {
          if (event.key === "Escape") {
            event.preventDefault();
            onCancel();
            return;
          }
          // Enter while an input method is composing belongs to the method.
          if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) {
            event.preventDefault();
            add();
          }
        }}
      />
      <div className="composer-foot">
        <span className="composer-note">Arrives as message.txt</span>
        <button type="button" className="btn btn-quiet" onClick={onCancel}>
          Cancel
        </button>
        <button type="button" className="btn" disabled={!ready} onClick={add}>
          Add
        </button>
      </div>
    </div>
  );
}
