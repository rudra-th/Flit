import { useEffect, useState } from "react";
import QRCode from "qrcode";
import type { Share } from "../lib/types";
import { CopyButton } from "./CopyButton";

/** Turn the share address into a QR code an image can draw.
 *
 * The code is always dark-on-white with a quiet zone, even in the dark theme:
 * a camera needs the contrast more than the panel needs to match. A failed
 * render simply leaves the address and Copy button, which still work. */
function useShareQr(url: string): string | null {
  const [qr, setQr] = useState<string | null>(null);

  useEffect(() => {
    let live = true;
    setQr(null);
    void QRCode.toDataURL(url, {
      width: 320,
      margin: 2,
      errorCorrectionLevel: "M",
      color: { dark: "#0b1210", light: "#ffffff" },
    }).then(
      (data) => {
        if (live) setQr(data);
      },
      () => {
        if (live) setQr(null);
      },
    );
    return () => {
      live = false;
    };
  }, [url]);

  return qr;
}

/** A browser share, and the only thing it needs: an address to read.
 *
 * The address is the capability, so it is set in mono and is never truncated:
 * half a URL read across a room is a support call. The QR code lets a phone
 * scan it instead of typing it, and the line underneath says what the other
 * computer has to do, which is nothing but open a browser. */
export function SharePanel({
  share,
  onStop,
}: {
  share: Share;
  onStop: () => void;
}) {
  const files = share.files === 1 ? "1 file" : `${share.files} files`;
  const minutes = Math.ceil(share.expiresIn / 60);
  const left =
    minutes <= 1 ? "about a minute left" : `about ${minutes} minutes left`;
  const qr = useShareQr(share.url);

  return (
    <section className="panel share-panel" aria-label="Browser share">
      <div className="share-head">
        <div>
          <p className="share-kicker">Browser share</p>
          <h2>Read this on the other computer</h2>
        </div>
        <span className="share-meta">
          {files} &middot; {left}
        </span>
      </div>

      <div className="share-body">
        <figure className="share-qr">
          <div className="share-qr-plate">
            {qr ? (
              <img
                src={qr}
                alt="QR code for this share address"
                width={152}
                height={152}
                decoding="async"
              />
            ) : (
              <span className="share-qr-loading" aria-hidden="true" />
            )}
          </div>
          <figcaption>Scan with the other device&rsquo;s camera</figcaption>
        </figure>

        <div className="share-copy">
          <p className="share-url">{share.url}</p>

          <p className="share-note">
            Any browser on this Wi-Fi. Nothing to install. This computer serves
            the files itself, and the address stops answering when the time runs
            out.
          </p>
        </div>
      </div>

      <div className="share-actions">
        <CopyButton text={share.url} label="Copy address" />
        <button type="button" className="btn btn-quiet" onClick={onStop}>
          Stop sharing
        </button>
      </div>
    </section>
  );
}
