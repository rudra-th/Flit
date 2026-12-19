# Flit protocol, version 1

**Status:** draft, normative for M1 and M2
**Wire version:** `1`
**Last updated:** 2026-11-08

This document describes what crosses the wire between two Flit devices. When it
disagrees with the code in `crates/flit-api`, this document is right and the code
is a bug.

Flit is LAN-only in v1. There is no server in the middle: a transfer is two
devices talking directly to each other.

---

## 1. Versioning

Flit versions its protocol by **major version only**.

| Where | Field | Example |
|---|---|---|
| Path prefix | `/api/v1` | major version 1 |
| Request header | `X-Flit-Proto: 1` | echoed on every request |
| `/api/v1/info` body | `"proto": 1` | authoritative |
| Discovery announce | `"proto": 1` | lets a peer filter before dialling |

Rules:

1. A peer whose `proto` differs from ours is refused with `415 unsupported`. It
   is never partially served.
2. New optional fields may be added at any time. Receivers ignore unknown JSON
   fields, and unknown capability tokens are ignored. Neither is a version bump.
3. Removing a field, or changing what an existing field means, is a major
   version bump and gets an entry in the compatibility table (§10).
4. Capabilities are additive hints, never requirements. A peer that omits a
   capability simply does not get that feature.

---

## 2. Ports

| Purpose | Transport | Port |
|---|---|---|
| Discovery announce | UDP multicast to `224.0.0.167` | 47820 |
| Control and data | HTTPS (TLS 1.3) | 47821 |
| Browser share | HTTP (no TLS) | 47822 |

The TLS listener may fail to bind 47821 and fall back to an ephemeral port. In
that case the **announce carries the real port** and peers must use it. Clients
never assume 47821; they use the advertised value.

Port 47822 is bound only while a browser share is open and never accepts
uploads. See §8. Like the TLS listener, it falls back to an ephemeral port when
47822 is taken, and the address shown to the person carries the real port.

---

## 3. Discovery

### 3.1 Multicast announce

Every two seconds, and immediately on start, a node sends a JSON object to
`224.0.0.167:47820`, TTL 1:

```json
{
  "proto": 1,
  "alias": "Rudra's laptop",
  "device_id": "0123456789abcdef",
  "fingerprint": "9f2c…64 hex characters…",
  "device_type": "laptop",
  "port": 47821,
  "caps": ["resume", "pack", "verify", "text", "progress-sse"],
  "pin_required": false
}
```

A peer that receives an announce replies **unicast** to the source address with
its own announce. There is no distinguishing field: both sides merge by
`device_id`, and duplicates are expected and harmless.

Replies are therefore indistinguishable from announces, which creates a loop if
both sides answer every datagram. The rule that stops it:

> An announce is answered only when the sender has **not** been seen within the
> last 10 seconds (`REPLY_INTERVAL`). A fresh neighbour is never answered.

Two devices that start together still converge in one round: A announces, B does
not know A and replies, A does not know B and replies, and now both are fresh and
stop. A device that later expires is answered again on its next announce, so the
rule delays rediscovery by at most one announce interval and never suppresses it
permanently.

A receiver that is in silent mode (it has no control port bound, as with
`flit discover`) does not announce and does not send replies. It still listens.

The payload is deliberately small. It carries a display name, a device class and
a public fingerprint — nothing about files, sizes, or history. Everything
received on this port is hostile input, so the receive side applies exactly the
same validation as the send side:

| Field | Rule |
|---|---|
| datagram | at most 1024 bytes, rejected before parsing |
| `proto` | must equal `1`; a different major version is refused, not half-understood |
| `fingerprint` | exactly 64 hex characters, normalized to lowercase |
| `device_id` | must equal `fingerprint[0..16]`; an empty value is filled in, a different one is refused |
| `port` | non-zero |
| `alias` | trimmed, 1–64 characters, no control characters |
| `caps` | at most 16 tokens, each 1–24 characters of `[A-Za-z0-9_-]`, duplicates removed |

A malformed datagram is dropped and logged at debug level. It does not stop the
listener, and it never reaches the peer table. An announce whose `device_id`
matches the receiving device is ignored: that is our own datagram looped back.

### 3.2 Subnet scan

When multicast is blocked — common on guest and corporate networks — a client
scans for `GET /api/v1/info` over TLS. This is the *primary* fallback precisely
because it does not rely on multicast working at all.

Targets are chosen conservatively:

- only interfaces with a private address (`10/8`, `172.16/12`, `192.168/16`,
  `100.64/10`) are used; a public subnet is **never** scanned;
- each interface contributes the /24 it actually sits in, even if the OS reports
  a shorter prefix, because 65,534 handshakes is a port scan, not discovery;
- addresses owned by this machine are skipped, and duplicate subnets are counted
  once;
- one scan tries at most 1024 addresses, with 32 dials in flight, 300 ms per
  host, and a 10 s overall budget. A scan that runs out of budget reports itself
  as incomplete rather than pretending the network is empty.

Trust on this path is first-use, and it is still not a "continue anyway" button:

1. The TLS certificate must parse as an Ed25519 identity. Nothing else is
   accepted.
2. The inspecting build records the key the certificate actually presented.
3. `/api/v1/info` must report `fingerprint` equal to that key. A peer that
   claims a different fingerprint is discarded as `identity_mismatch`.

A peer can therefore introduce itself during a scan, but it cannot introduce
itself *as another device*. The key recorded in step 2 is the value pinned for
every later send to that device; the scan learns the pin, it never bypasses it.

### 3.3 Peer table

The three discovery sources write into one table keyed by `device_id`:

| Source | Lifetime | Notes |
|---|---|---|
| multicast | 6 s after the last announce | three missed announces |
| scan | 5 min after the response | evidence, not a heartbeat |
| manual (QR or typed address) | never expires | never moved by an announce, never evicted |

Refreshing a known device keeps its position stable in the UI. The table holds at
most 256 devices; when it is full, the oldest non-manual entry is evicted, and a
table full of manual entries rejects newcomers rather than discarding something
the user confirmed. A second key that claims a known `device_id` is rejected as a
conflict — the id is derived from the fingerprint, so this is either a collision
or an attempt to shadow an existing device, and the existing entry wins.

### 3.4 QR and manual entry

For cross-subnet and AP-isolated cases, the receiving device can display a QR
containing `flit://<ip>:<port>?fp=<fingerprint>&t=<one-time-token>`. The
fingerprint in the QR is authoritative for that session.

---

## 4. Identity and TLS

- Each device generates an Ed25519 keypair on first run.
- `fingerprint = SHA-256(public key)`, lowercase hex, 64 characters.
- `device_id = fingerprint[0..16]`, for logs and UI.
- The TLS certificate is self-signed and derived from the identity key, so the
  certificate changes only when the identity changes.
- The **receiver** pins the fingerprint advertised in the announce or the QR.
  A certificate that does not match is a hard failure. There is no
  "continue anyway" path, and no API to request one.

### 4.1 Client certificates

The sender also has an identity, and it presents it as a **client certificate**
on the same TLS connection: same Ed25519 key, same self-signed shape.

- The receiver offers client authentication but does not require it. `GET
  /api/v1/info`, a browser and a subnet probe can still reach the port without a
  certificate.
- The receiver accepts **any** client certificate, because there is no CA to
  chain to. What it verifies is the handshake signature: a client cannot
  present someone else's certificate without holding the matching key.
- The device fingerprint is read back out of the certificate's public key, never
  out of a header or a JSON field. That fingerprint is what a session binds to,
  and what "always accept from this device" remembers. A name is never used.
- A client without a certificate is allowed but anonymous: its session has no
  owner, and no receiver can remember it, because there is nothing to remember.

### 4.2 PIN

`pin_required` in the announce and in `/info` tells a peer that a PIN is needed
for first contact. A PIN is 4 to 12 ASCII digits. It is sent as a header on every
request that is not `GET /api/v1/info`:

```
X-Flit-Pin: 482913
```

Rules:

- The PIN is only ever sent inside TLS. It is never hashed on the wire and never
  stored by the sender.
- `/info` is exempt. Discovery and pinning happen before a peer can know that a
  PIN exists, and `pin_required` in that response is how it finds out. Every
  other endpoint needs the PIN, including `DELETE`.
- Three failed attempts per source address per 60 seconds, then `403
  pin_incorrect` for the rest of that window — **including with the correct
  PIN**, so the limit cannot be guessed through. A missing PIN is not an attempt:
  nothing was guessed. The guard counts per address, so it also covers a client
  that presents no certificate; per-device counting is possible now that senders
  prove an identity (§4.1), but the address remains the honest scope for a
  first-contact secret.
- A wrong PIN and a missing PIN are distinct errors (`pin_incorrect` versus
  `pin_required`) so the UI can say something true. "Wrong" and "locked out"
  deliberately share one message, so the error cannot be used to count attempts.
- A receiver with no PIN configured ignores the header entirely.

---

## 5. HTTP conventions

Every request carries:

```
X-Flit-Proto: 1
```

A sender that has an identity of its own also sends `X-Flit-Device: <device_id>`
and `X-Flit-Alias: <display name>` as display and logging hints. The alias is
percent-encoded UTF-8 (`%XX` for anything outside `A-Z a-z 0-9 - . _ ~` and
space), so a name in any script survives a header. Receivers never require
either header and never authorize on them: identity is the client certificate
from §4.1. Both values are shown on the consent sheet as claims, next to the
fingerprint that was actually proven.

Bodies are UTF-8 JSON unless stated otherwise. Responses are UTF-8 JSON.

### 5.1 Errors

Every non-2xx response has this body:

```json
{
  "code": "pin_incorrect",
  "message": "three attempts per minute",
  "retryable": false
}
```

`code` is the machine-readable field. `message` is for developers and logs. UI
text is derived from `code`, never from `message`.

| HTTP | `code` | Meaning |
|---|---|---|
| 400 | `bad_request` | Malformed body or failed validation |
| 401 | `unauthorized` | No session, or session not owned by this device |
| 403 | `pin_required` | A PIN is needed to continue |
| 403 | `pin_incorrect` | Wrong PIN |
| 403 | `declined` | The person on the receiver declined the transfer |
| 404 | `not_found` | Unknown session or item |
| 408 | `no_answer` | Nobody answered the offer within 60 seconds |
| 409 | `conflict` | Item collides with existing state |
| 409 | `busy` | The receiver is already receiving another transfer |
| 413 | `too_large` | Declared size or manifest exceeds a limit |
| 415 | `unsupported` | Protocol version or capability mismatch |
| 429 | `rate_limited` | Too many prepare attempts from one address |
| 500 | `internal` | The receiver cannot act on this |
| 507 | `disk_full` | The receiver ran out of space |

---

## 6. Endpoints

Endpoints described here but not yet served by a build answer
`404 not_found` and are absent from that build's `caps`. A peer must treat a
missing capability as "this feature is unavailable", never as an error. At the
time of writing, §6.2, §6.5, §6.7 and §6.9 are specified but not implemented.

### 6.1 `GET /api/v1/info`

Unauthenticated by design: it is what discovery and pinning are built on.

`caps` lists only what the answering build can actually serve. The list below is
the full v1 vocabulary; a build that has not implemented a feature omits its
token, and its peers must not attempt that feature.

```json
{
  "proto": 1,
  "alias": "Rudra's laptop",
  "device_id": "0123456789abcdef",
  "fingerprint": "9f2c…",
  "device_type": "laptop",
  "port": 47821,
  "version": "0.1.0",
  "caps": ["resume", "pack", "verify", "text", "progress-sse"],
  "pin_required": false
}
```

### 6.2 `POST /api/v1/register`

First request of a session. Exchanges device identity and proves key ownership
with a detached signature over a server-issued nonce.

Not implemented, and no longer on the path to consent: a sender proves its
identity with a client certificate on every connection (§4.1), so there is no
nonce exchange to design. The endpoint stays in the vocabulary so a future
build can use it without a protocol bump.

Request:

```json
{ "device_id": "0123456789abcdef", "alias": "Phone", "nonce": "…", "signature": "…" }
```

Response: `{ "session": "s-…", "server_nonce": "…" }`

### 6.3 `POST /api/v1/upload`

Prepare a session. The body is a **streamed NDJSON manifest**: one
`ManifestItem` per line, so 50,000 files never becomes one in-memory blob.

```json
{"id":"a1","name":"photo.jpg","size":4829134,"sha256":"…","mtime":1731000000,"kind":"file"}
{"id":"a2","name":"notes/readme.txt","size":812,"sha256":"…","kind":"file"}
{"id":"a3","name":"clipboard.txt","kind":"text","text":"https://example.com"}
```

A `text` item carries its payload in the manifest itself: `size` is zero and
`sha256` is taken over the UTF-8 bytes. It is validated with the rest of the
manifest at prepare and needs no `PUT`.

At `finish` the receiver verifies the UTF-8 bytes against that hash. A receiver
with first-class text keeps verified text in hidden local inbox storage
(`.flit/inbox/`, one JSON receipt per item) instead of creating a visible file.
The wire response does not change: the item is reported with `verified: true`
and `saved_as` equal to the offered `name` (for example `clipboard.txt`), so
existing senders keep working. Older receivers may still materialize text as an
ordinary `.txt` file; senders must not depend on either receiver behavior.

Response `201`:

```json
{
  "session_id": "s-7f3a",
  "accepted": ["a1", "a2", "a3"],
  "rejected": [{ "id": "a4", "reason": "too_large" }],
  "offset": 0,
  "resume": { "a1": 1048576 }
}
```

Items are validated on declared shape before any file is opened. Limits are in
§7. A rejection is per item: one bad item does not fail the session.

If **every** item is rejected there is nothing to do, so the receiver answers
`400 bad_request` and creates no session. A sender that gets this must fix its
manifest rather than retry the same request.

#### Consent

Prepare is also the consent point: no bytes move until the sender has been
answered. A receiver with a person in front of it holds the request open while
the offer is shown, then answers one of:

- `201` — accepted, possibly a subset. The person may save some items and refuse
  the rest, so `accepted` and `rejected` in the response are the authority, not
  the manifest the sender sent.
- `403 declined` — the person said no. The sender must not retry automatically.
- `408 no_answer` — nobody answered within 60 seconds. Treated like a decline;
  the sender may offer again later, deliberately.
- `409 busy` — a session was opened within the last 60 seconds and is still
  the receiver's active transfer. One at a time keeps the question answerable;
  a resume of the **same** manifest from the **same** sender is not a second
  transfer and is admitted.
- `429 rate_limited` — more than 12 prepare attempts from one source address in
  60 seconds. Counted before the sheet is shown, so a spammer cannot turn consent
  into a denial of service against the person.

A receiver with no shell answering (the CLI, tests, a headless box) accepts the
whole manifest. Auto-accept has two forms, both opt-in and both keyed only by the
fingerprint from §4.1:

- a global switch that accepts every offer without asking;
- a trusted-device list, consulted when the switch is off, so a device the person
  chose before skips the sheet while everyone else still asks.

"Always accept from this device" adds that fingerprint to the list only when the
accept actually reached the offer. An answer that arrives after the 60 seconds
are up changes nothing: the sheet says the question closed, the sender was told
`408`, and no transfer the person saw begin would justify remembering anybody.

The PIN, when configured, is checked before the offer exists: a wrong or missing
PIN never reaches the consent sheet.

#### Session ownership

The session is owned by the fingerprint that opened it. Every `PUT`, `pack`,
`finish` and `DELETE` must present the same client certificate; anything else is
`401 unauthorized`. A session id is a name, not a capability another device can
borrow. A sender with no certificate owns a session with no fingerprint, so only
another certificate-less client can continue it — which is exactly the
unauthenticated case, and it is allowed because nothing was ever proven.

**Prepare is idempotent for an identical manifest.** A sender that is killed and
re-runs the same command presents the same items in the same order, so the
receiver answers with the session it already has instead of opening a new one:

- The session must still be open (not swept, not cancelled) and must have no
  committed item. A session with anything installed is finished or finishing, so
  it is not eligible.
- The sender must be the one that opened it, and that is decided by the form of
  identity it has. Two fingerprints must match. Two anonymous senders are
  otherwise identical, so they must come from the same address: a name, size and
  hash are guessable for anything public, and matching "no owner" to "no
  certificate" would let a stranger on the same Wi-Fi take over the transfer the
  person just approved. The forms never mix, so a consent given to a proof of
  identity is not inherited without one.
- `session_id` is the existing one and `accepted`/`rejected` are recomputed from
  the items it holds, so the sender sees the same plan it saw before.
- Partial `.part` bytes are kept, and **`resume` says how many**: an item id maps
  to the number of bytes the receiver already has. The sender streams from that
  offset (6.4), so a sender killed at 99% of a large file sends 1%, not 100%.
  This is why resume works across a process restart without a local journal.
  Items the receiver holds whole are listed at their full size, and the sender
  skips them entirely; `finish` still verifies and installs them.
- The match is a digest over ids, names, sizes, hashes, kinds and inline text,
  not just a count, so a different transfer on the same root always gets a new
  session.

This is a receiver-side optimization. A sender is free to abandon the returned
session and send under a new manifest; the old one is swept after an hour.

### 6.4 `PUT /api/v1/upload/{session}/{item}`

Send one file's bytes. Body is the raw file.

- First attempt: no `Content-Range`, body starts at byte 0. This is correct for a
  fresh item and for a sender that ignores `resume`.
- Resume: the sender starts at the offset the prepare response gave in `resume`
  for that id, and sends `Content-Range: bytes 1048576-` (or
  `bytes 1048576-5242879/5242880`).
- If the receiver already has **more** bytes than the range start, it returns
  `308` with `X-Flit-Offset: <committed>` and an empty body. The client resumes
  from that offset. The receiver answers before reading the body it was sent, so
  a `308` may be followed by the connection closing; a sender that sees one
  should reconnect and continue from `X-Flit-Offset`. Senders that follow the
  `resume` map never need this path.
- If the range start is **beyond** what the receiver has, that is a request to
  skip bytes that were never sent: `409 conflict`, and the sender restarts the
  item from the receiver's offset.
- Otherwise the receiver appends, computes SHA-256 on the same pass that writes,
  and returns `204` when the item is fully received.

Bytes are written to a `.part` file. Nothing is renamed into place until §6.6.

### 6.5 `POST /api/v1/upload/{session}/pack`

Batched upload for many small files. The body is a sequence of entries until the
body ends:

```
u32 little-endian header length
header bytes (UTF-8 JSON: { "id", "name", "size", "sha256" })
size bytes of payload
repeat
```

Every item in a pack must be at most 256 KiB as declared in the manifest. A
4-byte header length of `0` is invalid and ends the pack with `bad_request`.

Each header is checked against the manifest: `id`, `name`, `size` and `sha256`
must match, the item must still be open, and the declared size must be at or
below `PACK_THRESHOLD`. A mismatch or an already-committed item is
`409 conflict`, an unknown id is `404 not_found`, and an oversized item is
`400 bad_request`. A successful pack answers `204` with no body.

A pack commits nothing; the sender still calls `finish` (§6.6). One session may
use several pack requests, and a pack may be retried after a failure: an entry
replaces any partial bytes for that item, because it always carries the whole
payload. Items fully written by a request that ended early stay complete.

### 6.6 `POST /api/v1/upload/{session}/finish`

Verification and commit.

Request: `{ "item_ids": ["a1", "a2"] }`

For each item the receiver compares the running SHA-256 to the manifest value,
resolves conflicts (`report (2).pdf`), and installs `.part` under its real name.
Installation must be atomic and must never overwrite: a receiver that cannot
link or rename a finished item into place reports `verified: false` rather than
falling back to a destructive copy.

Response:

```json
{
  "items": [
    { "id": "a1", "verified": true, "saved_as": "photo.jpg" },
    { "id": "a2", "verified": false }
  ]
}
```

For a `text` item (§6.3) the receiver verifies the inline UTF-8 bytes against
the manifest `sha256` the same way, but a receiver with first-class text commits
them to hidden local inbox storage (`.flit/inbox/`) as text rather than
installing a visible file. The response still reports `verified: true` and
`saved_as` set to the offered `name`, for sender compatibility. Receivers that
predate this behavior may instead install a visible `.txt` file.

A `verified: false` item is not renamed and is reported to the sender. The
sender may re-send that item's byte range and finish again.

`finish` is idempotent per item: an item that already verified is not installed
twice. A session in which some items verified and others did not **stays open**,
so the sender can repair the rest and call `finish` again; only a session in
which every item it holds has been committed is closed. A sender that gives up
should `DELETE` the session (§6.8) instead of leaving it for the receiver's sweep.

A batch normally uploads every item and then calls `finish` once with all ids.
Nested names (`photos/day1/a.jpg`) are allowed: the receiver creates the missing
directories under its root at commit time, after the hash matched.

### 6.7 `GET /api/v1/upload/{session}/events`

Server-sent events, `text/event-stream`, one JSON object per `data:` line:

```json
{ "item": "a1", "bytes": 1048576, "total": 4829134, "done": false }
```

Requires the `progress-sse` capability. A peer without it polls nothing; the
sender's own byte counters are enough for its UI.

### 6.8 `DELETE /api/v1/upload/{session}`

Cancel. The receiver stops accepting bytes, deletes `.part` files for the
session, and returns `204`. Either side may cancel; both sides converge on the
same state.

### 6.9 `POST /api/v1/text`

Reserved for a future protocol revision and **not implemented** by this
version's receiver. Text is carried today as a `kind: "text"` manifest item in
§6.3; senders must not call this endpoint.

```json
{ "text": "https://example.com", "label": "from clipboard" }
```

---

## 7. Limits

Enforced before any I/O:

| Limit | Value | Constant |
|---|---|---|
| Items per session | 100,000 | `MAX_ITEMS` |
| Manifest body | 64 MiB | `MAX_MANIFEST_BYTES` |
| Finish body | 8 MiB | `MAX_FINISH_BYTES` |
| Single item | 1 TiB | `MAX_FILE_BYTES` |
| Session total | 8 TiB | `MAX_TOTAL_BYTES` |
| Pack item | 256 KiB | `PACK_THRESHOLD` |

A manifest that exceeds any of these is rejected whole, with `413`. It is never
partially applied.

---

## 8. Browser receive

A borrowed computer cannot install anything, and a browser cannot trust a
self-signed certificate without a warning. So the **sending** device serves the
share over plain HTTP, on port 47822 when it is free and on an ephemeral port
otherwise, and the bytes flow one way: the browser downloads files the person
chose to give it. The address shown always names the port that answered.

- The listener is bound only while a share is open, on the device that has the
  files. It is never bound at rest.
- `GET /r/{token}` serves a static page listing the shared files. The page loads
  no script and makes no third-party request, so it works on a network with no
  internet. It carries `Cache-Control: no-store`.
- The token is 128 random bits in hex. It expires 10 minutes after the share
  opens, and the first address that opens the page claims it: from then on only
  that address may use it. Any other address, and any unknown or expired token,
  gets `404` with no explanation.
- `GET /r/{token}/{n}` serves one shared file by position, never by path.
  `Accept-Ranges: bytes` and a single `Range` are supported, so a download that
  drops resumes instead of starting over.
- `POST /r/{token}/finish` records that the browser says it saved everything and
  ends the share early. It is a receipt, not a guarantee: nothing on the sender
  is decided by it.
- The listener never accepts uploads. `PUT`, `POST` to any other path, and
  request bodies on the file routes are all refused.
- Plain HTTP is deliberate: a self-signed certificate would show a browser
  warning, and a warning trains people to click through warnings. The token, its
  short lifetime and the address binding are the trade instead.

---

## 9. Security notes

- Discovery leaks: alias, device class, public fingerprint. Nothing else.
- The fingerprint protects against a passive listener and against a peer
  impersonating a device you already paired with. It does **not** protect a
  first contact against an active man-in-the-middle. The PIN and the
  fingerprint are the visible mitigations, and both are shown before the first
  byte moves. An announced `alias` is a local label: its owner can change it at
  will, so it is never evidence of identity.
- Consent binds to the fingerprint proven by the sender's client certificate,
  never to the announced name. "Always accept from this device" therefore
  survives a rename and cannot be inherited by another machine on the network.
- A receiver is busy with one transfer at a time, and a prepare counts against a
  per-address limit, so an offer cannot be used to flood the person with sheets.
- Every incoming name is hostile: paths are sanitized segment by segment, and
  traversal, absolute paths, reserved device names and control characters are
  rejected rather than rewritten.
- The receiver never trusts a declared size. Disk space is checked before
  accepting, and writes stop at the declared length.
- Telemetry: none.

---

## 10. Compatibility

| Protocol | App versions | Notes |
|---|---|---|
| 1 | 0.1.x | Initial version. |

There is no protocol 0. Any future version bumps the path prefix and the
`X-Flit-Proto` header together, and the table above gains a row.
