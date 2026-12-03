//! HTTP routing and the upload endpoints.
//!
//! Kept separate from `lib.rs` so the transport setup and the protocol logic can
//! be read independently.

use std::{
    collections::HashMap,
    convert::Infallible,
    net::IpAddr,
    sync::{Arc, Mutex},
    time::{Duration, Instant},
};

use flit_api::{
    ALIAS_HEADER, API_PREFIX, ApiErrorBody, DEVICE_HEADER, ErrorCode, FinishRequest, Info,
    MAX_FINISH_BYTES, MAX_ITEMS, MAX_MANIFEST_BYTES, ManifestItem, PIN_HEADER, PROTO_HEADER,
    PROTO_VERSION, PROTO_VERSION_STR, Phase, decode_header_text,
};
use http_body_util::{BodyExt, Full, combinators::BoxBody};
use hyper::{
    Method, Request, Response, StatusCode,
    body::{Bytes, Incoming},
    header::{self, HeaderValue},
};
use sha2::Digest;
use tokio::io::{AsyncWriteExt, BufWriter};

use crate::{
    ReceiveFailureSink, ReceiveProgressSink, ReceiveSink, ReceiveSnapshot,
    consent::{OfferContext, OfferGate},
    pin::PinGuard,
    session::{Session, Sessions},
};

/// Every response body, boxed so handlers can differ in shape.
pub type ResponseBody = BoxBody<Bytes, Infallible>;

/// How many received bytes are buffered before a part-file write.
///
/// Frames arrive at TLS-record size; a megabyte of coalescing turns four
/// thousand small writes into a few hundred large ones without holding more
/// than a rounding error of a transfer in memory.
const WRITE_BUFFER: usize = 1024 * 1024;

/// What a handler needs that is not the request.
pub struct State {
    /// Advertised identity and capabilities.
    pub info: Info,
    /// Live sessions and the destination root.
    pub sessions: Sessions,
    /// PIN policy and recent failures.
    pub pins: PinGuard,
    /// The shell's consent policy, when one is installed.
    pub offer_gate: Option<OfferGate>,
    /// Where a fully verified transfer is reported, when a shell wants to know.
    pub receive_sink: Option<ReceiveSink>,
    /// Where a receive in progress is reported, when a shell wants to draw it.
    pub receive_progress: Option<ReceiveProgressSink>,
    /// Where a receive that stopped early is reported, when a shell listens.
    pub receive_failure: Option<ReceiveFailureSink>,
    /// How long a silent receive waits before it is reported as stopped.
    pub receive_stall: Duration,
    /// When each offer was last reported. Upload frames arrive far faster than
    /// a screen can draw, so the sink is throttled by offer rather than per
    /// frame. Kept outside the session lock so the hot upload loop can read it.
    pub last_receive_report: Mutex<HashMap<u64, Instant>>,
}

impl State {
    /// Tell the shell what the receiver is doing, if anyone is listening.
    ///
    /// The counters come from the same `Item`s the hash is built from, so a
    /// progress event can never claim bytes that were not written.
    fn report_receive(&self, session: &Session, phase: Phase) {
        let (sent, total, files_done, files_total) = session.progress();
        self.emit_receive(ReceiveSnapshot {
            offer_id: session.offer_id,
            alias: session.alias.clone(),
            peer: session.peer,
            phase,
            sent,
            total,
            files_done,
            files_total,
        });
    }

    /// Publish one snapshot. Cheap enough to call from the upload loop: the
    /// sink only forwards to a channel.
    fn emit_receive(&self, snapshot: ReceiveSnapshot) {
        if let Some(sink) = &self.receive_progress {
            self.last_receive_report
                .lock()
                .unwrap_or_else(|err| err.into_inner())
                .insert(snapshot.offer_id, Instant::now());
            sink(snapshot);
        }
    }

    /// Whether this offer is allowed to report again.
    ///
    /// The first report for an offer is always due, so a tiny transfer still
    /// produces one progress event before it finishes.
    fn receive_due(&self, offer_id: u64) -> bool {
        if self.receive_progress.is_none() {
            return false;
        }
        let now = Instant::now();
        let mut last = self
            .last_receive_report
            .lock()
            .unwrap_or_else(|err| err.into_inner());
        match last.get(&offer_id) {
            Some(at) if now.duration_since(*at) < Duration::from_millis(200) => false,
            _ => {
                last.insert(offer_id, now);
                true
            }
        }
    }

    /// Watch a session that has gone quiet.
    ///
    /// An upload that stops is two different things wearing one shape: a sender
    /// that will reconnect and resume, and a sender that is gone. The receiver
    /// cannot tell them apart at the moment the body ends, so it waits one stall
    /// window and looks again. If the byte count moved, the sender came back and
    /// this says nothing; if it did not, the shell is told, so the bar it has
    /// been drawing can stop pretending.
    ///
    /// `wait` is how long to watch before looking. An early-ended body gets a
    /// full window to allow a reconnect; a body that has already been silent for
    /// a whole window gets none, so both ends reach the same verdict at the same
    /// moment instead of the receiver trailing the sender by another window.
    fn arm_receive_stall(
        self: &Arc<Self>,
        session_id: String,
        offer_id: u64,
        seen: u64,
        wait: Duration,
    ) {
        let Some(sink) = self.receive_failure.clone() else {
            return;
        };
        let stall = self.receive_stall;
        let state = Arc::clone(self);
        tokio::spawn(async move {
            tokio::time::sleep(wait).await;
            let Some(session) = state.sessions.get(&session_id).await else {
                return;
            };
            let mut guard = session.lock().await;
            if guard.cancelled || guard.stall_reported {
                return;
            }
            let (now_sent, ..) = guard.progress();
            if now_sent > seen || guard.items.values().all(|item| item.done) {
                return;
            }
            guard.stall_reported = true;
            drop(guard);
            sink(
                offer_id,
                format!(
                    "The sender stopped sending. Nothing arrived for {} seconds.",
                    stall.as_secs().max(1)
                ),
            );
        });
    }
}

/// Route one request. Unknown shapes never reach the filesystem.
///
/// The peer address is used for PIN throttling and rate limiting; it never
/// grants access to anything. `fingerprint` is the key the client proved it
/// holds during the handshake, so it is the only identity a session binds to.
pub async fn route(
    request: Request<Incoming>,
    state: Arc<State>,
    peer: IpAddr,
    fingerprint: Option<String>,
) -> Response<ResponseBody> {
    if let Some(version) = request.headers().get(PROTO_HEADER) {
        let version = version.to_str().unwrap_or("<invalid>");
        if version != PROTO_VERSION_STR {
            return error(
                ErrorCode::Unsupported,
                format!("this device speaks protocol {PROTO_VERSION}, not {version}"),
            );
        }
    }

    let method = request.method().clone();
    let path = request.uri().path().to_string();
    let segments: Vec<&str> = path.trim_start_matches('/').split('/').collect();

    // `/info` is deliberately open: it is what discovery and pinning are built
    // on, and a peer cannot send a PIN it has not been told about yet. Every
    // other endpoint, including `DELETE`, needs the PIN when one is configured.
    let open = method == Method::GET && path == format!("{API_PREFIX}/info");
    if !open {
        let presented = request
            .headers()
            .get(PIN_HEADER)
            .and_then(|value| value.to_str().ok());
        if let Err(code) = state.pins.check(peer, presented) {
            return error(code, pin_message(code));
        }
    }

    match (method, segments.as_slice()) {
        (Method::GET, ["api", "v1", "info"]) => json(&state.info),
        (Method::POST, ["api", "v1", "upload"]) => {
            prepare(request, &state, peer, fingerprint).await
        }
        (Method::PUT, ["api", "v1", "upload", session, item]) => {
            upload(request, &state, session, item, fingerprint.as_deref()).await
        }
        (Method::POST, ["api", "v1", "upload", session, "pack"]) => {
            pack(request, &state, session, fingerprint.as_deref()).await
        }
        (Method::POST, ["api", "v1", "upload", session, "finish"]) => {
            finish(request, &state, session, fingerprint.as_deref()).await
        }
        (Method::DELETE, ["api", "v1", "upload", session]) => {
            cancel(&state, session, fingerprint.as_deref()).await
        }
        _ => error(
            ErrorCode::NotFound,
            format!("no such endpoint: {} {path}", request.method()),
        ),
    }
}

/// `POST /api/v1/upload`: streamed NDJSON manifest, one item per line.
async fn prepare(
    request: Request<Incoming>,
    state: &Arc<State>,
    peer: IpAddr,
    fingerprint: Option<String>,
) -> Response<ResponseBody> {
    // Headers are read before the body is consumed. Both values are claims the
    // person sees, never identity: `fingerprint` comes from the certificate.
    let context = OfferContext {
        peer,
        fingerprint,
        device_id: header_text(request.headers(), DEVICE_HEADER),
        alias: header_text(request.headers(), ALIAS_HEADER),
    };

    let items = match read_manifest(request.into_body()).await {
        Ok(items) => items,
        Err(code) => return error(code, "manifest could not be read"),
    };

    match state
        .sessions
        .begin(items, context, state.offer_gate.as_ref())
        .await
    {
        Ok((session, response)) => {
            // The offer is answered and the session exists: from here the
            // receiver is taking bytes, even before the first one arrives.
            let (session_id, offer_id, seen) = {
                let guard = session.lock().await;
                state.report_receive(&guard, Phase::Streaming);
                (guard.id.clone(), guard.offer_id, guard.progress().0)
            };
            // The sender may vanish between accepting and its first byte. One
            // window later, a session with nothing new in it is reported the
            // same way a stalled stream is, instead of leaving the bar on
            // "Waiting for the sender to start" forever.
            state.arm_receive_stall(session_id, offer_id, seen, state.receive_stall);
            json_with_status(StatusCode::CREATED, &response)
        }
        Err(code) => error(code, message_for(code)),
    }
}

/// One sentence behind a whole-request refusal.
fn message_for(code: ErrorCode) -> &'static str {
    match code {
        ErrorCode::Declined => "this transfer was declined",
        ErrorCode::NoAnswer => "nobody answered the transfer offer in time",
        ErrorCode::Busy => "this device is already receiving another transfer",
        ErrorCode::RateLimited => "too many transfer attempts; try again in a minute",
        _ => "manifest was refused",
    }
}

/// A header as text, when it is present and valid UTF-8.
///
/// Display names are percent-encoded on the way in so they can hold any script;
/// decoding an ASCII value leaves it unchanged, so this is safe for every header.
fn header_text(headers: &hyper::HeaderMap, name: &str) -> Option<String> {
    headers
        .get(name)
        .and_then(|value| value.to_str().ok())
        .map(decode_header_text)
}

/// `PUT /api/v1/upload/{session}/{item}`: raw bytes, optional resume.
async fn upload(
    request: Request<Incoming>,
    state: &Arc<State>,
    session_id: &str,
    item_id: &str,
    fingerprint: Option<&str>,
) -> Response<ResponseBody> {
    let Some(session) = state.sessions.get(session_id).await else {
        return error(ErrorCode::NotFound, "no such session");
    };
    let mut session = session.lock().await;
    if session.cancelled {
        return error(ErrorCode::NotFound, "session was cancelled");
    }
    if !session.owned_by(fingerprint) {
        return error(
            ErrorCode::Unauthorized,
            "this session belongs to another device",
        );
    }

    let (parts, body) = request.into_parts();
    let start = match content_range_start(parts.headers.get(header::CONTENT_RANGE)) {
        Ok(start) => start,
        Err(code) => return error(code, "Content-Range must look like `bytes 1048576-`"),
    };

    // Read everything a progress snapshot needs before borrowing the item: the
    // upload loop holds that borrow for its whole life, and the sink must not
    // need the session lock to report.
    let (mut sent_total, total, files_done, files_total) = session.progress();
    let offer_id = session.offer_id;
    let alias = session.alias.clone();
    let peer = session.peer;

    let Some(item) = session.items.get_mut(item_id) else {
        return error(ErrorCode::NotFound, format!("no such item: {item_id}"));
    };
    if item.done {
        return error(ErrorCode::Conflict, "item is already committed");
    }
    if start > item.received {
        return error(
            ErrorCode::Conflict,
            format!(
                "asked to resume at {start}, but only {} bytes are committed",
                item.received
            ),
        );
    }
    if start < item.received {
        return offset_response(item.received);
    }

    let remaining = item.size - item.received;
    let file = match open_part(item, remaining).await {
        Ok(file) => file,
        Err(err) => return io_error("could not open the part file", err),
    };
    // Coalesce the small frames TLS hands us into disk-sized writes. The
    // blocking write itself runs on Tokio's blocking pool, so the reactor keeps
    // reading the next frame while this one drains.
    let mut file = BufWriter::with_capacity(WRITE_BUFFER, file);

    // The body may be longer than the declared size. Anything past the declared
    // length is refused rather than written, so a lying manifest cannot fill the
    // disk.
    let mut written = 0u64;
    let mut too_much = false;
    let mut stalled = false;
    let mut body = body;
    let window = state.receive_stall;

    loop {
        // A body that stops moving without closing is a network that has gone
        // away, not a sender that is thinking. Waiting one window per frame is
        // the same test the sender's watchdog runs, so both ends call it at the
        // same moment.
        let next = match tokio::time::timeout(window, body.frame()).await {
            Ok(next) => next,
            Err(_) => {
                stalled = true;
                break;
            }
        };
        let Some(frame) = next else {
            break;
        };
        let frame = match frame {
            Ok(frame) => frame,
            Err(err) => {
                log::debug!("upload body ended early: {err}");
                break;
            }
        };
        let Ok(data) = frame.into_data() else {
            continue;
        };
        if data.is_empty() {
            continue;
        }
        let room = remaining - written;
        let take = usize::try_from(room.min(data.len() as u64)).unwrap_or(data.len());
        if take > 0 {
            if let Err(err) = file.write_all(&data[..take]).await {
                // Best-effort flush so the part length matches `received`; if
                // this fails, the finish-time hash refuses the item anyway.
                let _ = file.flush().await;
                return io_error("could not write to disk", err);
            }
            item.hasher.update(&data[..take]);
            item.received += take as u64;
            written += take as u64;
            sent_total += take as u64;
            if state.receive_due(offer_id) {
                state.emit_receive(ReceiveSnapshot {
                    offer_id,
                    alias: alias.clone(),
                    peer,
                    phase: Phase::Streaming,
                    sent: sent_total,
                    total,
                    files_done,
                    files_total,
                });
            }
        }
        if take < data.len() {
            too_much = true;
            break;
        }
    }

    if written > 0 {
        // Bytes arrived, so whatever silence came before this request is over.
        session.stall_reported = false;
    }
    if let Err(err) = file.flush().await {
        return io_error("could not flush to disk", err);
    }
    if too_much {
        return error(
            ErrorCode::TooLarge,
            "body was longer than the size declared in the manifest",
        );
    }
    if stalled {
        // The body is still open but has been silent for a whole window. That
        // is already the verdict the sender's watchdog reaches, so the receiver
        // reports now instead of waiting out another window and trailing it.
        state.arm_receive_stall(session_id.to_string(), offer_id, sent_total, Duration::ZERO);
        return error(
            ErrorCode::Timeout,
            format!("nothing arrived after {written} of {remaining} bytes"),
        );
    }
    if written < remaining {
        // The sender's body ended before the item did. That is either a
        // reconnect-and-resume or a device that is gone; the window decides.
        state.arm_receive_stall(
            session_id.to_string(),
            offer_id,
            sent_total,
            state.receive_stall,
        );
        return error(
            ErrorCode::BadRequest,
            format!("body ended after {written} of {remaining} bytes; resume with Content-Range"),
        );
    }

    empty(StatusCode::NO_CONTENT)
}

/// Largest pack header accepted, in bytes. A header is a small JSON object;
/// the cap keeps a corrupt length from turning into a huge allocation.
const MAX_PACK_HEADER: usize = 16 * 1024;

/// One pack entry header, as defined in `docs/protocol.md` §6.5.
#[derive(serde::Deserialize)]
struct PackHeader {
    id: String,
    name: String,
    size: u64,
    sha256: String,
}

/// `POST /api/v1/upload/{session}/pack`: many small files in one body.
///
/// Each entry is `u32 length | JSON header | payload`. The header must agree
/// with the manifest; the payload is written and hashed exactly like a `PUT`,
/// but without a request per file. A pack that fails part-way leaves finished
/// items complete; the sender can retry them with `PUT` or another pack.
async fn pack(
    request: Request<Incoming>,
    state: &Arc<State>,
    session_id: &str,
    fingerprint: Option<&str>,
) -> Response<ResponseBody> {
    let Some(session) = state.sessions.get(session_id).await else {
        return error(ErrorCode::NotFound, "no such session");
    };
    let mut session = session.lock().await;
    if session.cancelled {
        return error(ErrorCode::NotFound, "session was cancelled");
    }
    if !session.owned_by(fingerprint) {
        return error(
            ErrorCode::Unauthorized,
            "this session belongs to another device",
        );
    }

    let (mut sent_total, total, files_done, files_total) = session.progress();
    let offer_id = session.offer_id;
    let alias = session.alias.clone();
    let peer = session.peer;

    let mut reader = PackReader::new(request.into_body(), state.receive_stall);
    let mut entries = 0usize;

    loop {
        if reader.available() == 0 && !reader.more().await {
            if reader.stalled {
                state.arm_receive_stall(
                    session_id.to_string(),
                    offer_id,
                    sent_total,
                    Duration::ZERO,
                );
                return error(
                    ErrorCode::Timeout,
                    "nothing arrived before the stall window closed",
                );
            }
            if reader.failed {
                state.arm_receive_stall(
                    session_id.to_string(),
                    offer_id,
                    sent_total,
                    state.receive_stall,
                );
                return error(ErrorCode::BadRequest, "pack body ended unexpectedly");
            }
            break;
        }
        let Some(raw) = reader.read_exact(4).await else {
            if reader.stalled {
                state.arm_receive_stall(
                    session_id.to_string(),
                    offer_id,
                    sent_total,
                    Duration::ZERO,
                );
                return error(
                    ErrorCode::Timeout,
                    "nothing arrived before the stall window closed",
                );
            }
            state.arm_receive_stall(
                session_id.to_string(),
                offer_id,
                sent_total,
                state.receive_stall,
            );
            return error(ErrorCode::BadRequest, "pack body ended inside a length");
        };
        let length = u32::from_le_bytes([raw[0], raw[1], raw[2], raw[3]]) as usize;
        if length == 0 {
            return error(ErrorCode::BadRequest, "pack header length must not be zero");
        }
        if length > MAX_PACK_HEADER {
            return error(ErrorCode::BadRequest, "pack header is too large");
        }
        let Some(raw) = reader.read_exact(length).await else {
            if reader.stalled {
                state.arm_receive_stall(
                    session_id.to_string(),
                    offer_id,
                    sent_total,
                    Duration::ZERO,
                );
                return error(
                    ErrorCode::Timeout,
                    "nothing arrived before the stall window closed",
                );
            }
            state.arm_receive_stall(
                session_id.to_string(),
                offer_id,
                sent_total,
                state.receive_stall,
            );
            return error(ErrorCode::BadRequest, "pack body ended inside a header");
        };
        let header: PackHeader = match serde_json::from_slice(&raw) {
            Ok(header) => header,
            Err(_) => return error(ErrorCode::BadRequest, "pack header must be JSON"),
        };

        let Some(item) = session.items.get_mut(&header.id) else {
            return error(ErrorCode::NotFound, format!("no such item: {}", header.id));
        };
        if item.done {
            return error(
                ErrorCode::Conflict,
                format!("item {} is already committed", header.id),
            );
        }
        if header.size != item.size
            || header.name != item.name
            || header.sha256.to_ascii_lowercase() != item.sha256
        {
            return error(
                ErrorCode::Conflict,
                format!("pack header for {} does not match the manifest", header.id),
            );
        }
        if item.size > flit_api::PACK_THRESHOLD {
            return error(
                ErrorCode::BadRequest,
                format!(
                    "item {} is larger than the {} byte pack limit",
                    header.id,
                    flit_api::PACK_THRESHOLD
                ),
            );
        }
        // A previous attempt may have left a partial part file. Pack entries
        // always carry the whole item, so starting over is safe and keeps a
        // retry from being refused for a half-written predecessor.
        if item.received > 0 {
            if let Err(err) = item.reset() {
                return io_error("could not reset the part file", err);
            }
        }

        let Some(payload) = reader.read_exact(item.size as usize).await else {
            if reader.stalled {
                state.arm_receive_stall(
                    session_id.to_string(),
                    offer_id,
                    sent_total,
                    Duration::ZERO,
                );
                return error(
                    ErrorCode::Timeout,
                    "nothing arrived before the stall window closed",
                );
            }
            state.arm_receive_stall(
                session_id.to_string(),
                offer_id,
                sent_total,
                state.receive_stall,
            );
            return error(
                ErrorCode::BadRequest,
                format!("pack body ended inside item {}", header.id),
            );
        };
        let mut file = match tokio::fs::File::create(&item.part).await {
            Ok(file) => file,
            Err(err) => return io_error("could not create the part file", err),
        };
        if let Err(err) = file.write_all(&payload).await {
            return io_error("could not write to disk", err);
        }
        if let Err(err) = file.flush().await {
            return io_error("could not flush to disk", err);
        }
        item.hasher.update(&payload);
        item.received = item.size;
        entries += 1;
        sent_total += item.size;
        session.stall_reported = false;
        if state.receive_due(offer_id) {
            state.emit_receive(ReceiveSnapshot {
                offer_id,
                alias: alias.clone(),
                peer,
                phase: Phase::Streaming,
                sent: sent_total,
                total,
                files_done,
                files_total,
            });
        }
    }

    if entries == 0 {
        return error(ErrorCode::BadRequest, "pack contained no items");
    }
    empty(StatusCode::NO_CONTENT)
}

/// Reads exact byte runs out of a request body without buffering the whole
/// pack: frames are appended to a small buffer and consumed from its front.
struct PackReader {
    body: Incoming,
    buffer: Vec<u8>,
    start: usize,
    failed: bool,
    /// True when a frame did not arrive inside the stall window.
    stalled: bool,
    /// How long to wait for a frame before calling the body silent.
    window: Duration,
}

impl PackReader {
    fn new(body: Incoming, window: Duration) -> Self {
        Self {
            body,
            buffer: Vec::new(),
            start: 0,
            failed: false,
            stalled: false,
            window,
        }
    }

    fn available(&self) -> usize {
        self.buffer.len() - self.start
    }

    /// Pull one more frame into the buffer. `false` means the body is done.
    async fn more(&mut self) -> bool {
        loop {
            // Same rule as a plain upload: a frame that never comes is a
            // network that has gone away. `stalled` keeps that verdict apart
            // from a body that ended.
            let next = match tokio::time::timeout(self.window, self.body.frame()).await {
                Ok(next) => next,
                Err(_) => {
                    self.stalled = true;
                    return false;
                }
            };
            let Some(frame) = next else {
                return false;
            };
            match frame {
                Ok(frame) => {
                    let Ok(data) = frame.into_data() else {
                        continue;
                    };
                    if data.is_empty() {
                        continue;
                    }
                    self.buffer.extend_from_slice(&data);
                    return true;
                }
                Err(err) => {
                    log::debug!("pack body ended early: {err}");
                    self.failed = true;
                    return false;
                }
            }
        }
    }

    async fn read_exact(&mut self, count: usize) -> Option<Bytes> {
        while self.available() < count {
            if !self.more().await {
                return None;
            }
        }
        let end = self.start + count;
        let out = Bytes::copy_from_slice(&self.buffer[self.start..end]);
        self.start = end;
        if self.start >= 256 * 1024 {
            self.buffer.drain(..self.start);
            self.start = 0;
        }
        Some(out)
    }
}

/// `POST /api/v1/upload/{session}/finish`: verify, resolve collisions, commit.
async fn finish(
    request: Request<Incoming>,
    state: &Arc<State>,
    session_id: &str,
    fingerprint: Option<&str>,
) -> Response<ResponseBody> {
    let request: FinishRequest = match read_json(request.into_body(), MAX_FINISH_BYTES).await {
        Ok(body) => body,
        Err(code) => return error(code, "finish body must be JSON"),
    };

    let Some(session) = state.sessions.get(session_id).await else {
        return error(ErrorCode::NotFound, "no such session");
    };

    let (response, received) = {
        let mut guard = session.lock().await;
        if guard.cancelled {
            return error(ErrorCode::NotFound, "session was cancelled");
        }
        if !guard.owned_by(fingerprint) {
            return error(
                ErrorCode::Unauthorized,
                "this session belongs to another device",
            );
        }
        let response = state.sessions.finish(&mut guard, &request.item_ids);
        // Every byte is in; what is left is verification and installation.
        // Saying so keeps a full bar from reading as "still sending".
        state.report_receive(&guard, Phase::Finishing);
        // `finish` only reports the ids it was asked about. The session is done
        // when *every* item it holds is committed, which matters for a
        // multi-file send finishing items one at a time. `received` is `Some`
        // only in exactly that case.
        (response, guard.received())
    };

    // A session with anything unverified stays open: the sender may re-send the
    // bytes and finish again. A fully verified session is done, and the shell
    // hears about it once — before the session is taken, because taking it
    // cleans up the working directory.
    if let Some(received) = received {
        if let Some(sink) = &state.receive_sink {
            sink(received);
        }
        state.sessions.take(session_id).await;
    }

    json(&response)
}

/// `DELETE /api/v1/upload/{session}`: stop and remove `.part` files.
async fn cancel(
    state: &Arc<State>,
    session_id: &str,
    fingerprint: Option<&str>,
) -> Response<ResponseBody> {
    let Some(session) = state.sessions.get(session_id).await else {
        return error(ErrorCode::NotFound, "no such session");
    };
    // Check before taking: a device that did not open the session must not be
    // able to cancel someone else's transfer by guessing the id.
    if !session.lock().await.owned_by(fingerprint) {
        return error(
            ErrorCode::Unauthorized,
            "this session belongs to another device",
        );
    }
    match state.sessions.take(session_id).await {
        Some(_) => empty(StatusCode::NO_CONTENT),
        None => error(ErrorCode::NotFound, "no such session"),
    }
}

/// The words behind a PIN failure.
///
/// "Wrong" and "locked out" share one message on purpose: a distinct message
/// would tell an attacker how many guesses are left in the window.
fn pin_message(code: ErrorCode) -> &'static str {
    match code {
        ErrorCode::PinRequired => "this device needs a PIN for first contact",
        _ => "the PIN did not match, or too many attempts were made",
    }
}

/// Read a streamed NDJSON manifest without ever holding it twice.
async fn read_manifest(mut body: Incoming) -> Result<Vec<ManifestItem>, ErrorCode> {
    let mut pending: Vec<u8> = Vec::new();
    let mut items = Vec::new();
    let mut total = 0usize;

    while let Some(frame) = body.frame().await {
        let frame = frame.map_err(|_| ErrorCode::BadRequest)?;
        let Ok(data) = frame.into_data() else {
            continue;
        };
        total += data.len();
        if total > MAX_MANIFEST_BYTES {
            return Err(ErrorCode::TooLarge);
        }
        pending.extend_from_slice(&data);

        while let Some(index) = pending.iter().position(|byte| *byte == b'\n') {
            let line: Vec<u8> = pending.drain(..=index).collect();
            push_line(&line[..line.len() - 1], &mut items)?;
            if items.len() > MAX_ITEMS {
                return Err(ErrorCode::TooLarge);
            }
        }
    }

    if !pending.is_empty() {
        push_line(&pending, &mut items)?;
    }
    if items.len() > MAX_ITEMS {
        return Err(ErrorCode::TooLarge);
    }
    Ok(items)
}

/// Parse one manifest line.
fn push_line(line: &[u8], items: &mut Vec<ManifestItem>) -> Result<(), ErrorCode> {
    let text = std::str::from_utf8(line).map_err(|_| ErrorCode::BadRequest)?;
    if text.trim().is_empty() {
        return Ok(());
    }
    let item: ManifestItem = serde_json::from_str(text).map_err(|_| ErrorCode::BadRequest)?;
    items.push(item);
    Ok(())
}

/// Read a small JSON body. Finish requests are tiny, so the cap is generous but
/// not unbounded.
/// Read and decode a JSON body, refusing anything longer than `limit` bytes.
async fn read_json<T: serde::de::DeserializeOwned>(
    body: Incoming,
    limit: usize,
) -> Result<T, ErrorCode> {
    let bytes = body
        .collect()
        .await
        .map_err(|_| ErrorCode::BadRequest)?
        .to_bytes();
    if bytes.len() > limit {
        return Err(ErrorCode::TooLarge);
    }
    serde_json::from_slice(&bytes).map_err(|_| ErrorCode::BadRequest)
}

/// Open the part file for appending, creating it when this is a fresh item.
async fn open_part(
    item: &crate::session::Item,
    remaining: u64,
) -> std::io::Result<tokio::fs::File> {
    if item.received == 0 {
        tokio::fs::File::create(&item.part).await
    } else {
        debug_assert!(remaining > 0 || item.size == item.received);
        tokio::fs::OpenOptions::new()
            .append(true)
            .open(&item.part)
            .await
    }
}

/// Start offset from a `Content-Range` header, defaulting to zero.
fn content_range_start(value: Option<&HeaderValue>) -> Result<u64, ErrorCode> {
    let Some(value) = value else {
        return Ok(0);
    };
    let text = value.to_str().map_err(|_| ErrorCode::BadRequest)?;
    let rest = text.strip_prefix("bytes ").ok_or(ErrorCode::BadRequest)?;
    let start = rest.split('-').next().ok_or(ErrorCode::BadRequest)?;
    start
        .trim()
        .parse::<u64>()
        .map_err(|_| ErrorCode::BadRequest)
}

/// 308 with `X-Flit-Offset`, telling the sender where to resume.
fn offset_response(committed: u64) -> Response<ResponseBody> {
    let mut response = empty(StatusCode::PERMANENT_REDIRECT);
    if let Ok(value) = HeaderValue::from_str(&committed.to_string()) {
        response.headers_mut().insert("x-flit-offset", value);
    }
    response
}

/// JSON response with 200.
fn json<T: serde::Serialize>(value: &T) -> Response<ResponseBody> {
    json_with_status(StatusCode::OK, value)
}

/// JSON response with an explicit status.
fn json_with_status<T: serde::Serialize>(status: StatusCode, value: &T) -> Response<ResponseBody> {
    match serde_json::to_vec(value) {
        Ok(body) => {
            let mut response = Response::new(full(Bytes::from(body)));
            *response.status_mut() = status;
            response.headers_mut().insert(
                header::CONTENT_TYPE,
                HeaderValue::from_static("application/json"),
            );
            add_proto_header(&mut response);
            response
        }
        Err(err) => error(
            ErrorCode::Internal,
            format!("could not serialize response: {err}"),
        ),
    }
}

/// The uniform error body from `docs/protocol.md` §5.1.
pub fn error(code: ErrorCode, message: impl Into<String>) -> Response<ResponseBody> {
    let body = ApiErrorBody::new(code, message);
    let bytes = serde_json::to_vec(&body).unwrap_or_else(|_| b"{}".to_vec());
    let mut response = Response::new(full(Bytes::from(bytes)));
    *response.status_mut() = status_for(code);
    response.headers_mut().insert(
        header::CONTENT_TYPE,
        HeaderValue::from_static("application/json"),
    );
    add_proto_header(&mut response);
    response
}

/// Map an I/O failure to the closest protocol error.
fn io_error(context: &str, err: std::io::Error) -> Response<ResponseBody> {
    let code = match err.raw_os_error() {
        // ENOSPC on Unix, ERROR_DISK_FULL / ERROR_HANDLE_DISK_FULL on Windows.
        Some(28) | Some(112) | Some(39) => ErrorCode::DiskFull,
        _ => ErrorCode::Internal,
    };
    log::warn!("{context}: {err}");
    error(code, format!("{context}: {err}"))
}

/// Status code for a protocol error, per §5.1.
fn status_for(code: ErrorCode) -> StatusCode {
    match code {
        ErrorCode::BadRequest => StatusCode::BAD_REQUEST,
        ErrorCode::Unauthorized => StatusCode::UNAUTHORIZED,
        ErrorCode::PinRequired | ErrorCode::PinIncorrect | ErrorCode::Declined => {
            StatusCode::FORBIDDEN
        }
        ErrorCode::NotFound => StatusCode::NOT_FOUND,
        ErrorCode::NoAnswer => StatusCode::REQUEST_TIMEOUT,
        // The receiver never declares this about itself: it is what a sender
        // reports when the other end stopped moving bytes. 504 is the status
        // that says "the far side of this failed", which is the truth.
        ErrorCode::Timeout => StatusCode::GATEWAY_TIMEOUT,
        ErrorCode::Busy | ErrorCode::Conflict | ErrorCode::Cancelled => StatusCode::CONFLICT,
        ErrorCode::RateLimited => StatusCode::TOO_MANY_REQUESTS,
        ErrorCode::TooLarge => StatusCode::PAYLOAD_TOO_LARGE,
        ErrorCode::Unsupported => StatusCode::UNSUPPORTED_MEDIA_TYPE,
        ErrorCode::DiskFull => StatusCode::INSUFFICIENT_STORAGE,
        ErrorCode::Internal => StatusCode::INTERNAL_SERVER_ERROR,
    }
}

/// Empty-body response with an explicit status.
fn empty(status: StatusCode) -> Response<ResponseBody> {
    let mut response = Response::new(empty_body());
    *response.status_mut() = status;
    add_proto_header(&mut response);
    response
}

/// Wrap bytes in the boxed body type.
fn full(bytes: Bytes) -> ResponseBody {
    Full::new(bytes).map_err(|never| match never {}).boxed()
}

/// An empty boxed body.
fn empty_body() -> ResponseBody {
    full(Bytes::new())
}

/// Echo the protocol version on every response.
fn add_proto_header(response: &mut Response<ResponseBody>) {
    response
        .headers_mut()
        .insert(PROTO_HEADER, HeaderValue::from_static(PROTO_VERSION_STR));
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn content_range_is_parsed_or_refused() {
        assert_eq!(content_range_start(None), Ok(0));
        let open = HeaderValue::from_static("bytes 1048576-");
        assert_eq!(content_range_start(Some(&open)), Ok(1_048_576));
        let closed = HeaderValue::from_static("bytes 1048576-5242879/5242880");
        assert_eq!(content_range_start(Some(&closed)), Ok(1_048_576));
        for bad in ["1048576-", "bytes -", "bytes abc-", "items 1-"] {
            let value = HeaderValue::from_str(bad).unwrap();
            assert_eq!(
                content_range_start(Some(&value)),
                Err(ErrorCode::BadRequest),
                "{bad}"
            );
        }
    }

    #[test]
    fn status_codes_follow_the_specification() {
        assert_eq!(status_for(ErrorCode::PinIncorrect), StatusCode::FORBIDDEN);
        assert_eq!(status_for(ErrorCode::Declined), StatusCode::FORBIDDEN);
        assert_eq!(status_for(ErrorCode::NoAnswer), StatusCode::REQUEST_TIMEOUT);
        assert_eq!(status_for(ErrorCode::Busy), StatusCode::CONFLICT);
        assert_eq!(
            status_for(ErrorCode::RateLimited),
            StatusCode::TOO_MANY_REQUESTS
        );
        assert_eq!(
            status_for(ErrorCode::TooLarge),
            StatusCode::PAYLOAD_TOO_LARGE
        );
        assert_eq!(
            status_for(ErrorCode::DiskFull),
            StatusCode::INSUFFICIENT_STORAGE
        );
        assert_eq!(status_for(ErrorCode::NotFound), StatusCode::NOT_FOUND);
    }
}
