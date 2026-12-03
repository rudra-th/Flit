//! Wire types for the Flit local-network protocol.
//!
//! This crate is deliberately UI- and transport-agnostic: it describes what
//! crosses the wire, not how it gets there. The normative description lives in
//! `docs/protocol.md`; when the two disagree, that document wins and this crate
//! is the bug.
//!
//! Compatibility rules:
//!
//! * `PROTO_VERSION` is the major version. It is carried in `X-Flit-Proto` and
//!   echoed by `/api/v1/info`. A peer that does not understand it must refuse
//!   politely rather than half-work.
//! * Unknown JSON fields are ignored on deserialization, and new fields are
//!   always optional, so a newer minor peer can talk to an older one.
//! * Adding a field is not a version bump. Changing the meaning of an existing
//!   field, or removing one, is.

use serde::{Deserialize, Serialize};
use std::time::Duration;

/// Major protocol version, advertised in `X-Flit-Proto` and `/api/v1/info`.
pub const PROTO_VERSION: u16 = 1;

/// How long a transfer may go without moving a byte before it is called stuck.
///
/// Both ends use this number, and that is the point: a sender that gave up and
/// a receiver that is still waiting must reach the same conclusion at roughly
/// the same moment, or one device says "failed" while the other keeps drawing
/// a bar. It is deliberately longer than any plausible pause a slow disk or a
/// slow link produces, and short enough that a person still remembers starting
/// the transfer when they are told it stopped.
///
/// This is policy, not protocol: it is not negotiated and not on the wire.
pub const STALL_TIMEOUT: Duration = Duration::from_secs(45);

/// [`PROTO_VERSION`] in the form it appears on the wire, for header comparisons.
pub const PROTO_VERSION_STR: &str = "1";

/// Header carrying the sender's major protocol version.
pub const PROTO_HEADER: &str = "x-flit-proto";

/// Header carrying the sender's device id.
pub const DEVICE_HEADER: &str = "x-flit-device";

/// Header carrying the sender's display name.
///
/// A name is a label, not proof: the receiver shows it while the certificate
/// fingerprint, never this header, decides who the device is. The value is
/// percent-encoded UTF-8 (see [`encode_header_text`]) because a header is bytes,
/// and people name devices in every script.
pub const ALIAS_HEADER: &str = "x-flit-alias";

/// Header carrying a first-contact PIN, always inside TLS.
pub const PIN_HEADER: &str = "x-flit-pin";

/// Percent-encode arbitrary text so it can travel in a header value.
///
/// HTTP header values are bytes, but not all bytes: control characters,
/// non-ASCII and the current separator rules make a name like `小明的手机`
/// invalid. Keeping `A-Z a-z 0-9 - . _ ~` and a space literal makes the common
/// case readable in a log, and `%XX` covers everything else. A literal `%` is
/// escaped, so the mapping is reversible.
#[must_use]
pub fn encode_header_text(text: &str) -> String {
    let mut out = String::with_capacity(text.len());
    for byte in text.bytes() {
        match byte {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'.' | b'_' | b'~' | b' ' => {
                out.push(char::from(byte));
            }
            _ => {
                out.push('%');
                out.push(char::from(HEX[(byte >> 4) as usize]));
                out.push(char::from(HEX[(byte & 0x0f) as usize]));
            }
        }
    }
    out
}

/// Read text written by [`encode_header_text`].
///
/// A value that is not valid percent-encoded UTF-8 is returned unchanged rather
/// than dropped: a sender that wrote a plain name still gets its name shown, and
/// nothing here is trusted anyway.
#[must_use]
pub fn decode_header_text(value: &str) -> String {
    let bytes = value.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut index = 0;
    while index < bytes.len() {
        match bytes[index] {
            b'%' if index + 2 < bytes.len() => {
                match (hex_value(bytes[index + 1]), hex_value(bytes[index + 2])) {
                    (Some(high), Some(low)) => {
                        out.push((high << 4) | low);
                        index += 3;
                    }
                    _ => {
                        out.push(bytes[index]);
                        index += 1;
                    }
                }
            }
            byte => {
                out.push(byte);
                index += 1;
            }
        }
    }
    String::from_utf8(out).unwrap_or_else(|_| value.to_string())
}

const HEX: [u8; 16] = *b"0123456789abcdef";

/// Byte value of one hex digit, or `None`.
const fn hex_value(byte: u8) -> Option<u8> {
    match byte {
        b'0'..=b'9' => Some(byte - b'0'),
        b'a'..=b'f' => Some(byte - b'a' + 10),
        b'A'..=b'F' => Some(byte - b'A' + 10),
        _ => None,
    }
}

/// Path prefix for every control endpoint.
pub const API_PREFIX: &str = "/api/v1";

/// UDP port for discovery announcements. See `docs/protocol.md` §2.
pub const DISCOVERY_PORT: u16 = 47_820;

/// TCP port for the TLS control and data plane.
pub const TLS_PORT: u16 = 47_821;

/// TCP port for a browser receive session. Bound only while a session is open.
pub const BROWSER_PORT: u16 = 47_822;

/// IPv4 multicast group used for discovery announcements.
///
/// Inside 224.0.0.0/24, the link-local block: routers never forward it, and
/// Android Wi-Fi drivers accept it more reliably than site-local addresses in
/// 239.0.0.0/8, whose scope handling differs between drivers. Announces are
/// TTL 1, so the group is a label on the local link and nothing more.
pub const MULTICAST_GROUP: [u8; 4] = [224, 0, 0, 167];

/// Default share alias shown to other devices.
pub const DEFAULT_ALIAS: &str = "Flit";

/// Files at or below this size are eligible for the pack endpoint.
pub const PACK_THRESHOLD: u64 = 256 * 1024;

/// Upper bound on items accepted in a single prepare request.
pub const MAX_ITEMS: usize = 100_000;

/// Upper bound on the streamed manifest body, in bytes.
pub const MAX_MANIFEST_BYTES: usize = 64 * 1024 * 1024;

/// Upper bound on a `finish` body, in bytes.
///
/// One body can name every item in a session: 100,000 ids at their longest
/// allowed shape are a few mebibytes of JSON, so the 64 KiB control-plane cap
/// would turn a large batch into a mysterious `413`.
pub const MAX_FINISH_BYTES: usize = 8 * 1024 * 1024;

/// Upper bound on a single declared item size (1 TiB).
pub const MAX_FILE_BYTES: u64 = 1 << 40;

/// Upper bound on the declared total of one session (8 TiB).
pub const MAX_TOTAL_BYTES: u64 = 8 << 40;

/// Capability tokens carried in `caps[]`. Peers must ignore tokens they do not
/// know; the absence of a token is the only signal that matters.
pub mod caps {
    /// Resumable uploads via `Content-Range`.
    pub const RESUME: &str = "resume";
    /// Batched small-file uploads.
    pub const PACK: &str = "pack";
    /// Post-write verification against a declared SHA-256.
    pub const VERIFY: &str = "verify";
    /// Text and clipboard items.
    pub const TEXT: &str = "text";
    /// Live progress over server-sent events.
    pub const PROGRESS_SSE: &str = "progress-sse";
}

/// What kind of device is advertising itself. Purely cosmetic in the UI.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "snake_case")]
pub enum DeviceType {
    /// A desktop machine.
    #[default]
    Desktop,
    /// A portable computer.
    Laptop,
    /// A phone.
    Phone,
    /// A tablet.
    Tablet,
    /// A server or headless box.
    Headless,
}

/// Which way a transfer is moving, from this device's point of view.
///
/// The direction is part of every progress event so one row model can draw both
/// ends of a transfer. It is not carried on the wire: each side knows which end
/// it is.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "snake_case")]
pub enum Direction {
    /// Bytes are leaving this device.
    #[default]
    Send,
    /// Bytes are arriving at this device.
    Receive,
}

/// How far a transfer has actually got.
///
/// A progress bar at zero is a lie while a large file is still being hashed, and
/// a bar that sits at 100% while the receiver verifies is a different lie. The
/// phase is what lets a UI say what is happening instead of guessing from the
/// byte count.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "snake_case")]
pub enum Phase {
    /// Local files are being read and hashed. Nothing is on the wire yet.
    #[default]
    Preparing,
    /// The manifest is with the receiver, waiting for a person or a policy.
    Waiting,
    /// Bytes are moving in either direction.
    Streaming,
    /// Every byte has arrived; the receiver is verifying and installing.
    Finishing,
}

/// What an item in a manifest represents.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "snake_case")]
pub enum ItemKind {
    /// A file whose bytes follow in a `PUT` or a pack body.
    #[default]
    File,
    /// A text or link item carried inline in the manifest.
    Text,
}

/// The response body of `GET /api/v1/info`.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Info {
    /// Major protocol version.
    pub proto: u16,
    /// Human-readable name, chosen by the user. Not unique, not trusted.
    pub alias: String,
    /// Stable device identifier: the first 8 bytes of the public key hash.
    pub device_id: String,
    /// Full SHA-256 of the Ed25519 public key, lowercase hex.
    pub fingerprint: String,
    /// Cosmetic device class.
    #[serde(default)]
    pub device_type: DeviceType,
    /// The port actually bound, which is not always [`TLS_PORT`].
    pub port: u16,
    /// Application version string, e.g. `0.1.0`.
    pub version: String,
    /// Capability tokens.
    #[serde(default)]
    pub caps: Vec<String>,
    /// Whether this device currently demands a PIN for a new peer.
    #[serde(default)]
    pub pin_required: bool,
}

impl Info {
    /// Returns true when this peer can talk to a peer advertising `peer`.
    ///
    /// Major versions must match exactly. Minor drift is carried by
    /// capabilities, never by guessing.
    #[must_use]
    pub fn accepts_peer(&self, peer: u16) -> bool {
        peer == self.proto
    }

    /// True when the peer advertises every capability in `required`.
    #[must_use]
    pub fn has_caps(&self, required: &[&str]) -> bool {
        required.iter().all(|r| self.caps.iter().any(|c| c == r))
    }
}

/// A discovery announcement, sent to the multicast group every two seconds.
///
/// Deliberately a smaller payload than [`Info`]: it carries nothing that a
/// passive listener on the LAN should not learn.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct Announce {
    /// Major protocol version.
    pub proto: u16,
    /// Display name.
    pub alias: String,
    /// Truncated public key hash.
    pub device_id: String,
    /// Full public key fingerprint, used for TLS pinning.
    pub fingerprint: String,
    /// Cosmetic device class.
    #[serde(default)]
    pub device_type: DeviceType,
    /// Port the TLS listener is bound to.
    pub port: u16,
    /// Capability tokens.
    #[serde(default)]
    pub caps: Vec<String>,
    /// Whether a PIN is required for a new peer.
    #[serde(default)]
    pub pin_required: bool,
}

/// Machine-readable error code. UI text is derived from these, never from
/// `message`.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ErrorCode {
    /// The request was malformed or failed validation.
    BadRequest,
    /// The peer is not authenticated for this session.
    Unauthorized,
    /// A PIN is required before the session may continue.
    PinRequired,
    /// The supplied PIN was wrong.
    PinIncorrect,
    /// The session or item does not exist.
    NotFound,
    /// The receiver declined this transfer.
    Declined,
    /// Nobody answered the offer before it expired.
    NoAnswer,
    /// A transfer stopped moving bytes for long enough to be called stuck.
    Timeout,
    /// The receiver is busy with another transfer.
    Busy,
    /// Too many prepare attempts from this address in the window.
    RateLimited,
    /// The item collides with existing state.
    Conflict,
    /// The declared size exceeds a limit.
    TooLarge,
    /// The receiver ran out of space.
    DiskFull,
    /// The transfer was cancelled by one side.
    Cancelled,
    /// A required capability or version is missing.
    Unsupported,
    /// Something failed that the peer cannot act on.
    Internal,
}

impl ErrorCode {
    /// Stable wire string for this code.
    #[must_use]
    pub const fn as_str(self) -> &'static str {
        match self {
            Self::BadRequest => "bad_request",
            Self::Unauthorized => "unauthorized",
            Self::PinRequired => "pin_required",
            Self::PinIncorrect => "pin_incorrect",
            Self::NotFound => "not_found",
            Self::Declined => "declined",
            Self::NoAnswer => "no_answer",
            Self::Timeout => "timeout",
            Self::Busy => "busy",
            Self::RateLimited => "rate_limited",
            Self::Conflict => "conflict",
            Self::TooLarge => "too_large",
            Self::DiskFull => "disk_full",
            Self::Cancelled => "cancelled",
            Self::Unsupported => "unsupported",
            Self::Internal => "internal",
        }
    }
}

impl std::fmt::Display for ErrorCode {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.write_str(self.as_str())
    }
}

/// Uniform error body returned by every endpoint.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ApiErrorBody {
    /// Machine-readable code.
    pub code: ErrorCode,
    /// Developer-facing detail. Never shown to a user verbatim.
    pub message: String,
    /// Whether retrying the same request could succeed.
    #[serde(default)]
    pub retryable: bool,
}

impl ApiErrorBody {
    /// Build an error body.
    #[must_use]
    pub fn new(code: ErrorCode, message: impl Into<String>) -> Self {
        Self {
            code,
            message: message.into(),
            retryable: false,
        }
    }

    /// Mark this error as retryable.
    #[must_use]
    pub fn retryable(mut self) -> Self {
        self.retryable = true;
        self
    }
}

/// One entry in a prepare manifest.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ManifestItem {
    /// Sender-chosen opaque identifier, unique within the session.
    pub id: String,
    /// Relative path as chosen by the sender. Untrusted: sanitize on arrival.
    pub name: String,
    /// Exact byte length for files; zero for text items.
    #[serde(default)]
    pub size: u64,
    /// Lowercase hex SHA-256 of the file, or of the UTF-8 text payload.
    #[serde(default)]
    pub sha256: String,
    /// Modification time, seconds since the Unix epoch.
    #[serde(default)]
    pub mtime: Option<i64>,
    /// File or inline text.
    #[serde(default)]
    pub kind: ItemKind,
    /// Inline payload for text items. Absent for files.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub text: Option<String>,
}

/// Body of `POST /api/v1/upload`.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct PrepareRequest {
    /// Items the sender wants to deliver.
    pub items: Vec<ManifestItem>,
    /// Sender's own sum of item sizes. Advisory, used to fail fast on disk.
    #[serde(default)]
    pub total_bytes: u64,
}

/// Why a single item was rejected.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct RejectedItem {
    /// The `id` from the manifest.
    pub id: String,
    /// Why it was rejected.
    pub reason: ErrorCode,
}

/// Body of a successful `POST /api/v1/upload`.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SessionResponse {
    /// Opaque session identifier, used in every later path segment.
    pub session_id: String,
    /// Items the receiver will accept.
    pub accepted: Vec<String>,
    /// Items the receiver refused, with a reason.
    #[serde(default)]
    pub rejected: Vec<RejectedItem>,
    /// Bytes already committed for a resumed session. Zero for a new one.
    #[serde(default)]
    pub offset: u64,
    /// Bytes the receiver already holds, by item id.
    ///
    /// A sender that is killed mid-batch and re-runs the same command gets the
    /// open session back along with this map, so it can stream each item from
    /// where the receiver stopped instead of sending bytes that would be
    /// discarded. Only items with partial data appear.
    #[serde(default, skip_serializing_if = "std::collections::HashMap::is_empty")]
    pub resume: std::collections::HashMap<String, u64>,
}

/// Body of `POST /api/v1/upload/{sid}/finish`.
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct FinishRequest {
    /// Items the sender believes are fully uploaded.
    #[serde(default)]
    pub item_ids: Vec<String>,
}

/// Result of one item's verification.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ItemResult {
    /// The manifest `id`.
    pub id: String,
    /// True when the receiver's hash matched the manifest.
    pub verified: bool,
    /// Final on-disk name after conflict resolution.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub saved_as: Option<String>,
}

/// Body of a successful `POST /api/v1/upload/{sid}/finish`.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct FinishResponse {
    /// Per-item verification results.
    pub items: Vec<ItemResult>,
}

/// Body of `POST /api/v1/text`.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct TextRequest {
    /// The text or link itself.
    pub text: String,
    /// Optional clipboard annotation.
    #[serde(default)]
    pub label: Option<String>,
}

/// A single progress event on the SSE stream.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct ProgressEvent {
    /// Item identifier, or `None` for a session-level event.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub item: Option<String>,
    /// Bytes committed for that item.
    pub bytes: u64,
    /// Total expected bytes.
    pub total: u64,
    /// True when the session has finished, successfully or not.
    #[serde(default)]
    pub done: bool,
}

/// A validation failure in a manifest, before any I/O happens.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ManifestError {
    /// The manifest declared nothing.
    Empty,
    /// More items than the receiver will accept.
    TooManyItems {
        /// How many were declared.
        count: usize,
        /// The cap.
        max: usize,
    },
    /// Two items shared an identifier, or an identifier was empty.
    BadId(String),
    /// An item name was empty or otherwise unusable.
    BadName(String),
    /// A single item exceeded [`MAX_FILE_BYTES`].
    ItemTooLarge {
        /// Offending item id.
        id: String,
        /// Declared size.
        size: u64,
    },
    /// The declared total exceeded [`MAX_TOTAL_BYTES`].
    TotalTooLarge {
        /// Declared total.
        total: u64,
    },
    /// A text item carried no payload, or a file item carried one.
    BadKind(String),
}

impl std::fmt::Display for ManifestError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            Self::Empty => f.write_str("manifest is empty"),
            Self::TooManyItems { count, max } => {
                write!(f, "manifest declares {count} items, limit is {max}")
            }
            Self::BadId(id) => write!(f, "invalid or duplicate item id: {id:?}"),
            Self::BadName(name) => write!(f, "invalid item name: {name:?}"),
            Self::ItemTooLarge { id, size } => {
                write!(
                    f,
                    "item {id:?} declares {size} bytes, over the per-item limit"
                )
            }
            Self::TotalTooLarge { total } => {
                write!(f, "manifest declares {total} bytes, over the session limit")
            }
            Self::BadKind(id) => {
                write!(f, "item {id:?} has a payload that does not match its kind")
            }
        }
    }
}

impl std::error::Error for ManifestError {}

/// Validate a manifest against the limits in this crate.
///
/// This runs before any I/O: a hostile manifest must be rejected on its
/// declared shape, not discovered while writing files.
pub fn validate_manifest(items: &[ManifestItem]) -> Result<(), ManifestError> {
    if items.is_empty() {
        return Err(ManifestError::Empty);
    }
    if items.len() > MAX_ITEMS {
        return Err(ManifestError::TooManyItems {
            count: items.len(),
            max: MAX_ITEMS,
        });
    }

    let mut seen: Vec<&str> = Vec::with_capacity(items.len());
    let mut total: u64 = 0;
    for item in items {
        if item.id.is_empty() {
            return Err(ManifestError::BadId(String::new()));
        }
        if seen.contains(&item.id.as_str()) {
            return Err(ManifestError::BadId(item.id.clone()));
        }
        seen.push(&item.id);

        if item.name.is_empty() {
            return Err(ManifestError::BadName(item.name.clone()));
        }
        if item.size > MAX_FILE_BYTES {
            return Err(ManifestError::ItemTooLarge {
                id: item.id.clone(),
                size: item.size,
            });
        }
        match item.kind {
            ItemKind::File if item.text.is_some() => {
                return Err(ManifestError::BadKind(item.id.clone()));
            }
            ItemKind::Text if item.text.is_none() => {
                return Err(ManifestError::BadKind(item.id.clone()));
            }
            _ => {}
        }

        total = total.saturating_add(item.size);
        if total > MAX_TOTAL_BYTES {
            return Err(ManifestError::TotalTooLarge { total });
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn file(id: &str, name: &str, size: u64) -> ManifestItem {
        ManifestItem {
            id: id.into(),
            name: name.into(),
            size,
            sha256: "00".repeat(32),
            mtime: Some(1_700_000_000),
            kind: ItemKind::File,
            text: None,
        }
    }

    #[test]
    fn info_round_trips_as_json() {
        let info = Info {
            proto: PROTO_VERSION,
            alias: "Desk".into(),
            device_id: "0123456789abcdef".into(),
            fingerprint: "ab".repeat(32),
            device_type: DeviceType::Laptop,
            port: TLS_PORT,
            version: "0.1.0".into(),
            caps: vec![caps::RESUME.into(), caps::PACK.into()],
            pin_required: false,
        };
        let json = serde_json::to_string(&info).unwrap();
        let back: Info = serde_json::from_str(&json).unwrap();
        assert_eq!(info, back);
    }

    /// Announces are TTL 1 and must never be routed. Staying inside
    /// 224.0.0.0/24 makes that a property of the address, not of every
    /// sender's TTL setting.
    #[test]
    fn the_multicast_group_is_link_local() {
        assert_eq!(MULTICAST_GROUP[0], 224);
        assert_eq!(MULTICAST_GROUP[1], 0);
        assert_eq!(MULTICAST_GROUP[2], 0);
    }

    #[test]
    fn header_text_round_trips_every_script() {
        for name in [
            "Desk",
            "小明的手机",
            "Renée's phone",
            "100% sure",
            "tab\there",
        ] {
            let encoded = encode_header_text(name);
            assert!(
                encoded.bytes().all(|byte| (0x20..0x7f).contains(&byte)),
                "{encoded:?} is not a header value"
            );
            assert_eq!(decode_header_text(&encoded), name);
        }
    }

    #[test]
    fn header_text_leaves_plain_names_readable() {
        assert_eq!(encode_header_text("Desk 2"), "Desk 2");
        assert_eq!(decode_header_text("Desk 2"), "Desk 2");
    }

    #[test]
    fn header_text_keeps_a_value_it_cannot_decode() {
        assert_eq!(decode_header_text("100%"), "100%");
        assert_eq!(decode_header_text("%ff"), "%ff");
    }

    #[test]
    fn unknown_fields_are_ignored_for_forward_compat() {
        let json = r#"{"proto":1,"alias":"Desk","device_id":"d","fingerprint":"f",
            "port":47821,"version":"0.1.0","something_new":{"a":1}}"#;
        let info: Info = serde_json::from_str(json).unwrap();
        assert_eq!(info.alias, "Desk");
        assert_eq!(info.device_type, DeviceType::Desktop);
        assert!(!info.pin_required);
    }

    #[test]
    fn version_string_matches_the_numeric_version() {
        assert_eq!(PROTO_VERSION.to_string(), PROTO_VERSION_STR);
        assert_eq!(PROTO_VERSION_STR, "1");
    }

    #[test]
    fn accepts_only_matching_major_version() {
        let info = Info {
            proto: PROTO_VERSION,
            alias: String::new(),
            device_id: String::new(),
            fingerprint: String::new(),
            device_type: DeviceType::Desktop,
            port: 0,
            version: String::new(),
            caps: vec![caps::RESUME.into()],
            pin_required: false,
        };
        assert!(info.accepts_peer(1));
        assert!(!info.accepts_peer(2));
        assert!(info.has_caps(&[caps::RESUME]));
        assert!(!info.has_caps(&[caps::PACK]));
    }

    #[test]
    fn manifest_rejects_empty() {
        assert_eq!(validate_manifest(&[]), Err(ManifestError::Empty));
    }

    #[test]
    fn manifest_rejects_duplicate_ids() {
        let items = vec![file("a", "a.txt", 1), file("a", "b.txt", 1)];
        assert_eq!(
            validate_manifest(&items),
            Err(ManifestError::BadId("a".into()))
        );
    }

    #[test]
    fn manifest_rejects_oversized_item() {
        let items = vec![file("a", "huge.bin", MAX_FILE_BYTES + 1)];
        assert!(matches!(
            validate_manifest(&items),
            Err(ManifestError::ItemTooLarge { .. })
        ));
    }

    #[test]
    fn manifest_rejects_text_item_without_payload() {
        let mut item = file("a", "note.txt", 0);
        item.kind = ItemKind::Text;
        assert_eq!(
            validate_manifest(&[item]),
            Err(ManifestError::BadKind("a".into()))
        );
    }

    #[test]
    fn manifest_accepts_a_normal_batch() {
        let items = vec![file("a", "a.txt", 10), file("b", "dir/b.bin", 20)];
        assert_eq!(validate_manifest(&items), Ok(()));
    }

    #[test]
    fn error_codes_have_stable_strings() {
        assert_eq!(ErrorCode::PinIncorrect.as_str(), "pin_incorrect");
        assert_eq!(ErrorCode::PinIncorrect.to_string(), "pin_incorrect");
    }
}
