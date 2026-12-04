//! The JSON shape between this shell and the window.
//!
//! Every field here is mirrored in `apps/desktop/src/lib/types.ts`. The two
//! files are a contract: a rename on one side is a compile error (or a silent
//! `undefined`) on the other, so they change together.
//!
//! Nothing in this module decides anything. It translates engine types into
//! the strings and numbers a webview can hold, and the only judgement it makes
//! is how to spell an enum.

use flit_api::DeviceType;
use flit_core::{DiscoveryState, ItemOutcome, PeerSource, PeerView};
use serde::Serialize;

/// One folder chosen for received files, and whether the shell has to restart
/// to use it. The engine's root is fixed when it starts, so a changed folder is
/// only in effect after the restart it schedules.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SetFolder {
    /// The folder that was stored.
    pub path: String,
    /// False when the chosen folder was already in use.
    pub restarting: bool,
}

/// A saved setting was written, and a restart will apply it.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Applied {
    /// Always true today: every setting here is fixed when the engine starts.
    pub restarting: bool,
}

/// One device: what this computer remembers about it, and whether it is here.
///
/// A row for a device that is online is a peer; a row for a pinned device that
/// is not is still a destination, reached by the address it last answered on.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Device {
    /// The key. Never the name, which is a claim.
    pub fingerprint: String,
    /// The name to show: live when the device is announcing, remembered when not.
    pub alias: String,
    /// The address it last answered on, for sending without discovery.
    pub last_addr: String,
    /// Address to dial right now: live when online, remembered when not.
    pub addr: String,
    /// Engine id when the device is announcing, so a send can address it.
    pub device_id: Option<String>,
    /// Cosmetic device class, when a live announce says.
    pub device_type: Option<&'static str>,
    /// How the live device was found, when it is live.
    pub source: Option<&'static str>,
    /// Whether it is announcing on this network right now.
    pub online: bool,
    /// Show it first and keep it when it is not on the network.
    pub pinned: bool,
    /// Accept its offers without asking.
    pub trusted: bool,
}

impl Device {
    /// One device from what is remembered and what the engine can see.
    pub fn new(
        fingerprint: &str,
        alias: &str,
        last_addr: &str,
        pinned: bool,
        trusted: bool,
        peer: Option<&PeerView>,
    ) -> Self {
        let remembered = if alias.trim().is_empty() {
            "Unknown device"
        } else {
            alias.trim()
        };
        let addr = peer
            .map(|seen| seen.addr.to_string())
            .unwrap_or_else(|| last_addr.to_string());
        Self {
            fingerprint: fingerprint.to_string(),
            alias: peer
                .map(|seen| seen.alias.clone())
                .unwrap_or_else(|| remembered.to_string()),
            last_addr: last_addr.to_string(),
            addr,
            device_id: peer.map(|seen| seen.device_id.clone()),
            device_type: peer.map(|seen| device_type(seen.device_type)),
            source: peer.map(|seen| source(seen.source)),
            online: peer.is_some(),
            pinned,
            trusted,
        }
    }
}

/// One device the engine can see.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Peer {
    /// Stable identifier from the announce.
    pub device_id: String,
    /// Display name. Cosmetic and never trusted.
    pub alias: String,
    /// Key fingerprint to pin.
    pub fingerprint: String,
    /// Cosmetic device class.
    pub device_type: &'static str,
    /// Where the control plane answers, as `ip:port`.
    pub addr: String,
    /// How this device was learned about.
    pub source: &'static str,
}

impl From<&PeerView> for Peer {
    fn from(view: &PeerView) -> Self {
        Self {
            device_id: view.device_id.clone(),
            alias: view.alias.clone(),
            fingerprint: view.fingerprint.clone(),
            device_type: device_type(view.device_type),
            addr: view.addr.to_string(),
            source: source(view.source),
        }
    }
}

/// The wire spelling of [`DeviceType`], matching the TypeScript union.
fn device_type(kind: DeviceType) -> &'static str {
    match kind {
        DeviceType::Desktop => "desktop",
        DeviceType::Laptop => "laptop",
        DeviceType::Phone => "phone",
        DeviceType::Tablet => "tablet",
        DeviceType::Headless => "headless",
    }
}

/// The wire spelling of [`PeerSource`], matching the TypeScript union.
fn source(source: PeerSource) -> &'static str {
    match source {
        PeerSource::Multicast => "multicast",
        PeerSource::Scan => "scan",
        PeerSource::Manual => "manual",
    }
}

/// What multicast discovery is doing.
///
/// Tagged on `state`, because the TypeScript side is a union of three literal
/// objects rather than a string with an optional reason.
#[derive(Debug, Clone, Serialize)]
#[serde(tag = "state", rename_all = "camelCase")]
pub enum Discovery {
    /// Announcing and listening.
    Running,
    /// Started without discovery.
    Off,
    /// Could not start. Sending and receiving still work.
    Unavailable {
        /// Why, in words a support issue can quote.
        reason: String,
    },
}

impl From<&DiscoveryState> for Discovery {
    fn from(state: &DiscoveryState) -> Self {
        match state {
            DiscoveryState::Running => Self::Running,
            DiscoveryState::Off => Self::Off,
            DiscoveryState::Unavailable(reason) => Self::Unavailable {
                reason: reason.clone(),
            },
        }
    }
}

/// This device, as the window says it.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Status {
    /// Name other devices see.
    pub alias: String,
    /// Fingerprint they pin.
    pub fingerprint: String,
    /// Address a peer can reach, as `ip:port`.
    pub addr: String,
    /// Folder received files land in.
    pub root: String,
    /// Wire protocol version.
    pub proto: u16,
    /// Application version.
    pub version: String,
    /// What discovery is doing right now.
    pub discovery: Discovery,
}

/// One file's result inside a finished transfer.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Item {
    /// Local file that was offered.
    pub path: String,
    /// Name the receiver was asked to save it as.
    pub name: String,
    /// Where it landed, after conflict resolution.
    pub saved_as: Option<String>,
    /// Bytes the receiver verified.
    pub bytes: u64,
    /// Why it failed, in the receiver's words.
    pub error: Option<String>,
}

impl From<&ItemOutcome> for Item {
    fn from(outcome: &ItemOutcome) -> Self {
        Self {
            path: outcome.path.to_string_lossy().into_owned(),
            name: outcome.name.clone(),
            saved_as: outcome.saved_as.clone(),
            bytes: outcome.bytes,
            error: outcome.error.clone(),
        }
    }
}

/// A browser share that is open, as the window draws it.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ShareInfo {
    /// The address to read out; it names the port that answered.
    pub url: String,
    /// How many files the page lists.
    pub files: usize,
    /// Seconds left before the share closes on its own.
    pub expires_in: u64,
}

impl From<&flit_core::ShareTarget> for ShareInfo {
    fn from(target: &flit_core::ShareTarget) -> Self {
        Self {
            url: target.url.clone(),
            files: target.files,
            expires_in: target.expires_in.as_secs(),
        }
    }
}

/// One thing inside an offer, as the question about it shows it.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Offered {
    /// Name it would be saved under.
    pub name: String,
    /// Payload bytes, counting inline text.
    pub bytes: u64,
    /// True when it is text handed over in the manifest, not a streamed file.
    pub text: bool,
}

/// Which way a history row went.
///
/// Sent rows can be repeated; received rows can be opened. One list, two
/// actions, because "where did that file come from" and "where did it go" are
/// the same question asked in opposite directions.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, serde::Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum Direction {
    /// Sent from this computer.
    #[default]
    Sent,
    /// Received on this computer.
    Received,
}

/// One past send, as the history file stores it.
#[derive(Debug, Clone, Default, Serialize, serde::Deserialize)]
#[serde(default)]
pub struct HistoryEntry {
    /// When the transfer started, in milliseconds since the Unix epoch.
    pub at: u64,
    /// Which way it went. Absent in a file written before 0.2, which can only
    /// mean a send.
    pub direction: Direction,
    /// Alias of the device on the other end.
    pub peer: String,
    /// Fingerprint that was pinned.
    pub fingerprint: String,
    /// Address it went to, as `ip:port`.
    pub addr: String,
    /// Files the send covered.
    pub files: usize,
    /// Bytes the receiver verified.
    pub bytes: u64,
    /// How long the transfer itself took, in milliseconds.
    ///
    /// A send is measured from the receiver's answer, so the time a person
    /// spent deciding whether to accept is not in it. Zero for a receive,
    /// which has no clock on this side.
    pub ms: u64,
    /// True when every item was accepted.
    pub ok: bool,
    /// Why it failed, or the first item the receiver refused.
    pub error: Option<String>,
    /// What the user chose, kept so a past send can be repeated.
    pub paths: Vec<String>,
}

/// One row of the network doctor.
#[derive(Debug, Clone, Serialize)]
pub struct Check {
    /// Stable identifier, so the window can order or hide rows.
    pub id: &'static str,
    /// What is being checked, in a person's words.
    pub name: &'static str,
    /// `ok`, `bad`, `wait` or `unknown`.
    pub state: &'static str,
    /// The result in one line.
    pub detail: String,
    /// A second line, when the result needs one.
    pub sub: Option<String>,
    /// A copyable value, when there is one.
    pub value: Option<String>,
}

/// One network interface, as the doctor lists it.
#[derive(Debug, Clone, Serialize)]
pub struct NetInterface {
    /// Operating-system name.
    pub name: String,
    /// Address in CIDR form, e.g. `192.168.1.18/24`.
    pub addr: String,
    /// True for the loopback address.
    pub loopback: bool,
    /// True when this build believes the interface can carry traffic.
    pub up: bool,
}

/// Everything the network screen shows.
#[derive(Debug, Clone, Serialize)]
pub struct Doctor {
    /// The checks, in the order a person should read them.
    pub checks: Vec<Check>,
    /// The machine's addresses.
    pub interfaces: Vec<NetInterface>,
}

/// One thing in the tray: what a dropped path expands to.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TrayEntry {
    /// Path the user dropped or picked.
    pub path: String,
    /// The name the row shows.
    pub name: String,
    /// True when the path is a folder.
    pub is_dir: bool,
    /// How many files it covers.
    pub files: usize,
    /// How many bytes those files hold.
    pub bytes: u64,
}

/// A newer version the update server is offering.
///
/// `None` from the check is "nothing newer", which is an answer rather than an
/// error, so it is not modelled here.
#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateInfo {
    /// Version the server has.
    pub version: String,
    /// Version running now.
    pub current: String,
}

/// How far a download has got.
///
/// `total` is `None` when the server did not say how large the file is; a
/// percentage invented from nothing would be a lie the sheet repeats.
#[derive(Debug, Clone, Copy, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateProgress {
    pub downloaded: u64,
    pub total: Option<u64>,
}
