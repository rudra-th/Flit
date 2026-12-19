//! The Android surface of the engine.
//!
//! Everything below is deliberately small: start, who am I, who is nearby,
//! rename, stop. The protocol, the identity and the listener stay in
//! `flit-core` and `flit-crypto`; this crate only moves plain values across the
//! JNI boundary. A UI that has to know about manifests is a UI that will
//! disagree with the desktop one.

use std::{
    net::{IpAddr, SocketAddr},
    path::{Path, PathBuf},
    sync::Arc,
};

use flit_api::{DeviceType, Direction, ItemKind, Phase};
use flit_core::{
    DiscoveryState, Engine, EngineConfig, Event, OfferId, OfferOutcome, PeerView, ShareTarget,
    TransferId, collect_targets,
};
use flit_crypto::{IdentityFile, NameFile};
use tokio::sync::broadcast::error::RecvError;

uniffi::setup_scaffolding!();

/// What stopped a start, a rename or a send.
///
/// One variant, one sentence: the UI's job is to show it, not to branch on it.
/// `flat_error` keeps the Kotlin side a plain exception whose message is the
/// sentence — the alternative, a field-carrying variant, generates
/// `"message=…"` debug text and a property that collides with `Throwable`.
#[derive(Debug, thiserror::Error, uniffi::Error)]
#[uniffi(flat_error)]
pub enum MobileError {
    #[error("{reason}")]
    Start { reason: String },
}

impl MobileError {
    fn start(err: impl std::fmt::Display) -> Self {
        Self::Start {
            reason: err.to_string(),
        }
    }
}

/// A fresh two-word name for the first-run screen's shuffle button.
///
/// The same generator the core uses on first launch, so a shuffled name and a
/// generated one are the same kind of name. It writes nothing.
#[uniffi::export]
pub fn random_name() -> Result<String, MobileError> {
    flit_crypto::random_name().map_err(MobileError::start)
}

/// One step of a send, flattened for Kotlin.
///
/// A record instead of a variant per event: the UI draws one row with a label,
/// a bar and a button, and a flat shape keeps that row from branching on six
/// generated classes.
#[derive(Debug, Clone, uniffi::Record)]
pub struct TransferEvent {
    /// `started`, `progress`, `finished`, `failed` or `cancelled`.
    pub kind: String,
    /// Which send, as returned by [`MobileEngine::send_files`].
    pub id: u64,
    /// A short name for the whole send.
    pub label: String,
    /// Why the send failed, or the first file the receiver refused, when
    /// `kind` is `failed` or `finished`. Empty otherwise.
    pub detail: String,
    pub bytes: u64,
    pub sent: u64,
    pub files: u32,
    pub files_done: u32,
    /// `send` or `receive`.
    pub direction: String,
    /// `preparing`, `waiting`, `streaming` or `finishing`.
    pub phase: String,
    /// Smoothed bytes per second, zero until two samples exist.
    pub rate_bps: u64,
}

/// A file, folder or text that landed in the receive folder.
#[derive(Debug, Clone, uniffi::Record)]
pub struct ReceivedFile {
    /// Display name: the relative path for a file or folder, or the label the
    /// sender offered for a text item.
    pub name: String,
    /// Bytes on disk; for a folder, the sum of its files; for text, UTF-8 bytes.
    pub bytes: u64,
    /// Seconds since the Unix epoch, for sorting.
    pub modified: u64,
    pub folder: bool,
    /// `file` or `text`.
    pub kind: String,
    /// Verified inline payload for text items; empty for files.
    pub text: String,
    /// Announced sender for a text receipt; empty when unknown or for files.
    pub sender: String,
    /// Path relative to the receive root: `name` for files, or the hidden
    /// `.flit/inbox/<id>.json` receipt for text.
    pub stored_as: String,
}

/// What the app is told about a send while it happens.
///
/// Called on a background thread, never on the main one: a UI must post to its
/// own loop before touching state.
#[uniffi::export(callback_interface)]
pub trait TransferListener: Send + Sync {
    fn on_event(&self, event: TransferEvent);
}

/// One item inside an incoming offer.
#[derive(Debug, Clone, uniffi::Record)]
pub struct OfferItem {
    /// Sender's opaque id; pass it back to accept this item alone.
    pub id: String,
    /// Name it would be saved under, relative to the receive folder.
    pub name: String,
    /// Payload bytes, counting inline text.
    pub size: u64,
    /// `file` or `text`.
    pub kind: String,
}

/// A device asking to send something and waiting for an answer.
#[derive(Debug, Clone, uniffi::Record)]
pub struct OfferEvent {
    /// Which offer, for [`MobileEngine::answer_offer`].
    pub id: u64,
    /// Key proven by the sender's certificate. Empty when it presented none,
    /// in which case `remember` cannot work: there is nothing to remember.
    pub fingerprint: String,
    /// Claimed device id, empty when none was announced.
    pub device_id: String,
    /// Claimed name, or a neutral sentence when the sender did not give one.
    pub alias: String,
    /// Bytes the whole offer covers.
    pub bytes: u64,
    /// Everything the sender wants to send.
    pub items: Vec<OfferItem>,
}

/// What the app is told when an offer closes without an answer.
///
/// Called on a background thread, like [`TransferListener`].
#[uniffi::export(callback_interface)]
pub trait OfferListener: Send + Sync {
    /// Someone is waiting: show the sheet and answer it, or it times out.
    fn on_offer(&self, offer: OfferEvent);
    /// The offer is settled: `accepted`, `declined` or `timed_out`.
    ///
    /// A sheet still on screen must close. An answer sent after this returns
    /// false and changes nothing.
    fn on_offer_closed(&self, id: u64, outcome: String);
}

/// This phone, as another device sees it.
#[derive(Debug, Clone, uniffi::Record)]
pub struct DeviceInfo {
    /// The label other devices show. Not proof of anything: the fingerprint is.
    pub alias: String,
    pub device_id: String,
    pub fingerprint: String,
    /// The address another device should dial, `ip:port`.
    pub addr: String,
    /// `running`, `off`, or `unavailable`.
    pub discovery: String,
}

/// A device that has announced itself lately.
#[derive(Debug, Clone, uniffi::Record)]
pub struct PeerInfo {
    pub device_id: String,
    /// The label it chose. Two devices may pick the same one.
    pub alias: String,
    /// The key it must prove it holds before anything is sent.
    pub fingerprint: String,
    pub addr: String,
    pub device_type: String,
    /// `multicast`, `scan` or `manual`.
    pub source: String,
}

/// A browser share a person can read out to another device.
///
/// No token field: the address carries it, and splitting the two in the UI only
/// invites showing a URL that is missing half of what makes it work.
#[derive(Debug, Clone, uniffi::Record)]
pub struct ShareInfo {
    /// The address to type into a browser.
    pub url: String,
    /// How many files the page lists.
    pub files: u32,
    /// Whole minutes left before the address stops working, rounded up.
    pub minutes: u32,
}

/// The engine, held open by the app for as long as the screen lives.
#[derive(uniffi::Object)]
pub struct MobileEngine {
    /// Kept for the engine's lifetime: dropping it would abort every task the
    /// receiver and discovery spawned.
    runtime: tokio::runtime::Runtime,
    engine: Engine,
    /// Where the identity and the name live, so a rename outlives a restart.
    store: IdentityFile,
    device: DeviceInfo,
}

#[uniffi::export]
impl MobileEngine {
    /// Start receiving and announcing.
    ///
    /// `data_dir` is the app's private files directory. The identity, the
    /// display name and the received folder live under it, so the phone needs
    /// no storage permission to receive. On first run the name is two random
    /// words; after that it is whatever the person chose.
    ///
    /// `auto_accept` and `trusted` are the consent policy the shell persisted.
    /// They are installed before the receiver binds, so a device that sends the
    /// moment this phone appears is answered instead of waiting for a sheet
    /// that has not been drawn yet.
    #[uniffi::constructor]
    pub fn start(
        data_dir: String,
        auto_accept: bool,
        trusted: Vec<String>,
        first_name: Option<String>,
    ) -> Result<Arc<Self>, MobileError> {
        let runtime = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .build()
            .map_err(|err| MobileError::start(format!("no network runtime: {err}")))?;

        let dir = PathBuf::from(data_dir);
        std::fs::create_dir_all(&dir)
            .map_err(|err| MobileError::start(format!("cannot use the app folder: {err}")))?;
        install_logger(&dir);

        let store = IdentityFile::new(dir.join("identity.key"));
        let identity = store
            .load_or_create()
            .map_err(|err| MobileError::start(format!("cannot keep an identity: {err}")))?;
        let fingerprint = identity.fingerprint();
        let name_file = NameFile::beside(&store);
        let name = match first_name {
            // The first-run screen has already asked; save before the receiver
            // binds so the one announce already carries the chosen name.
            Some(chosen) => name_file
                .save(&chosen)
                .map_err(|err| MobileError::start(format!("cannot keep a name: {err}")))?,
            None => name_file
                .load_or_create()
                .map_err(|err| MobileError::start(format!("cannot keep a name: {err}")))?,
        };

        let config = EngineConfig {
            alias: name,
            device_type: DeviceType::Phone,
            root: dir.join("received"),
            auto_accept,
            trusted,
            ..EngineConfig::default()
        };
        let engine = runtime
            .block_on(Engine::start(Arc::new(identity), config))
            .map_err(|err| MobileError::start(format!("cannot start the receiver: {err}")))?;

        let info = engine.info();
        let device = DeviceInfo {
            alias: info.alias.clone(),
            device_id: info.device_id.clone(),
            fingerprint,
            addr: reachable(engine.addr()),
            discovery: discovery_name(engine.discovery()).to_string(),
        };

        Ok(Arc::new(Self {
            runtime,
            engine,
            store,
            device,
        }))
    }

    /// This phone: the name is a label, the fingerprint is the identity.
    pub fn device(&self) -> DeviceInfo {
        let mut device = self.device.clone();
        // Discovery can change under a running engine; the screen should show
        // the state now, not the state at launch.
        device.discovery = discovery_name(self.engine.discovery()).to_string();
        device
    }

    /// Everyone who has announced themselves lately.
    ///
    /// Sync so the UI can call it from a coroutine on any dispatcher. A scan
    /// result and a multicast result are the same row; `source` says which.
    pub fn peers(&self) -> Vec<PeerInfo> {
        self.runtime
            .block_on(self.engine.peers())
            .into_iter()
            .map(peer_info)
            .collect()
    }

    /// Scan the local subnets once and return what is listed afterwards.
    ///
    /// The fallback for a Wi-Fi network that filters multicast. It blocks for
    /// as long as the scan budget can take, so the screen calls it when a
    /// person asks to look again or opens Send with nobody listed. The shell
    /// decides whether the phone is on a network worth scanning; this method
    /// does exactly what it says.
    pub fn look_around(&self) -> Vec<PeerInfo> {
        self.runtime
            .block_on(async {
                self.engine.look_around().await;
                self.engine.peers().await
            })
            .into_iter()
            .map(peer_info)
            .collect()
    }

    /// Listen for send progress until the engine stops.
    ///
    /// One listener per engine: the app attaches its callback once and keeps
    /// the object alive for as long as it wants events.
    pub fn watch(&self, listener: Box<dyn TransferListener>) {
        let mut events = self.engine.subscribe();
        self.runtime.spawn(async move {
            loop {
                let event = match events.recv().await {
                    Ok(event) => event,
                    // A slow listener skipped some ticks; the next one carries
                    // absolute numbers, so nothing is lost that a bar needs.
                    Err(RecvError::Lagged(_)) => continue,
                    Err(RecvError::Closed) => return,
                };
                if let Some(event) = transfer_event(event) {
                    listener.on_event(event);
                }
            }
        });
    }

    /// Listen for incoming offers until the engine stops.
    ///
    /// Separate from [`MobileEngine::watch`] because an offer is a question the
    /// person must answer, not a progress tick: the app shows a sheet and calls
    /// [`MobileEngine::answer_offer`]. Leaving it unanswered for a minute
    /// declines the transfer and tells the sender.
    pub fn watch_offers(&self, listener: Box<dyn OfferListener>) {
        let mut events = self.engine.subscribe();
        self.runtime.spawn(async move {
            loop {
                let event = match events.recv().await {
                    Ok(event) => event,
                    Err(RecvError::Lagged(_)) => continue,
                    Err(RecvError::Closed) => return,
                };
                match event {
                    Event::IncomingOffer {
                        id,
                        sender,
                        items,
                        bytes,
                    } => listener.on_offer(OfferEvent {
                        id: id.as_u64(),
                        fingerprint: sender.fingerprint.unwrap_or_default(),
                        device_id: sender.device_id.unwrap_or_default(),
                        alias: sender.alias,
                        bytes,
                        items: items
                            .into_iter()
                            .map(|item| OfferItem {
                                id: item.id,
                                name: item.name,
                                size: item.size,
                                kind: item_kind_name(item.kind).to_string(),
                            })
                            .collect(),
                    }),
                    Event::OfferClosed { id, outcome } => {
                        listener.on_offer_closed(id.as_u64(), outcome_name(outcome).to_string());
                    }
                    _ => {}
                }
            }
        });
    }

    /// Answer an offer announced by [`OfferListener::on_offer`].
    ///
    /// `accepted` carries the item ids that may be saved; pass every id for the
    /// whole transfer, or nothing to decline. `remember` adds the sender's
    /// fingerprint to the trusted list, which the app must persist; a sender
    /// that presented no certificate cannot be remembered. Returns false when
    /// the offer already closed, which the UI can ignore.
    pub fn answer_offer(&self, id: u64, accepted: Vec<String>, remember: bool) -> bool {
        self.runtime.block_on(
            self.engine
                .answer_offer(OfferId::from_raw(id), accepted, remember),
        )
    }

    /// Replace the consent policy. The app persists both halves.
    ///
    /// `enabled` accepts every offer without asking; `trusted` lists the
    /// fingerprints accepted on their own even when it is off. Called once at
    /// startup with what was saved, and again whenever the person changes it.
    pub fn set_auto_accept(&self, enabled: bool, trusted: Vec<String>) {
        self.engine.set_auto_accept(enabled, trusted);
    }

    /// Whether every offer is accepted without asking.
    pub fn auto_accept(&self) -> bool {
        self.engine.auto_accept()
    }

    /// The fingerprints remembered as trusted senders, sorted.
    pub fn trusted_devices(&self) -> Vec<String> {
        self.engine.trusted_devices()
    }

    /// Send files to a device from the peer list, and return the send's id.
    ///
    /// `paths` are real filesystem paths. The app copies picked `content://`
    /// URIs into its cache first, because the engine streams from files and has
    /// no business holding a content resolver.
    pub fn send_files(&self, device_id: String, paths: Vec<String>) -> Result<u64, MobileError> {
        let peer = self.peer(device_id)?;
        self.start_send(peer.0, &peer.1, paths)
    }

    /// Send one text item — a link, a note — to a device from the peer list.
    ///
    /// A new receiver keeps it as text in its hidden local inbox; older ones
    /// may save a visible file named `name`. Text has no bytes to stream, so
    /// the counter settles as soon as it lands.
    pub fn send_text(
        &self,
        device_id: String,
        text: String,
        name: String,
    ) -> Result<u64, MobileError> {
        let peer = self.peer(device_id)?;
        self.start_text(peer.0, &peer.1, text, name)
    }

    /// Send files to an address typed by the person, not a discovered peer.
    ///
    /// The fingerprint is still required: an address is a location, never an
    /// identity. This is the phone's version of the CLI's `--to`, and the only
    /// way to reach a device whose announcement never arrived.
    pub fn send_files_to(
        &self,
        addr: String,
        fingerprint: String,
        paths: Vec<String>,
    ) -> Result<u64, MobileError> {
        let addr = parse_addr(&addr)?;
        self.start_send(addr, &fingerprint, paths)
    }

    /// Send one text item to a typed address. The key still has to match.
    pub fn send_text_to(
        &self,
        addr: String,
        fingerprint: String,
        text: String,
        name: String,
    ) -> Result<u64, MobileError> {
        let addr = parse_addr(&addr)?;
        self.start_text(addr, &fingerprint, text, name)
    }

    /// Stop a send. False when it had already ended.
    pub fn cancel(&self, id: u64) -> bool {
        let transfer = self
            .runtime
            .block_on(self.engine.running())
            .into_iter()
            .find(|transfer| transfer.as_u64() == id);

        match transfer {
            Some(transfer) => self.runtime.block_on(self.engine.cancel(transfer)),
            None => false,
        }
    }

    /// What has landed in the receive folder, newest first.
    pub fn received(&self) -> Vec<ReceivedFile> {
        list_received(self.engine.root())
    }

    /// Offer these files to a browser on the same network.
    ///
    /// The phone serves; the other computer only reads. Nothing is uploaded to
    /// this phone, and nothing is installed on the computer. The share ends on
    /// its own, on [`MobileEngine::close_share`], or when the browser says it
    /// is done.
    pub fn open_share(&self, paths: Vec<String>) -> Result<ShareInfo, MobileError> {
        let paths: Vec<PathBuf> = paths.into_iter().map(PathBuf::from).collect();
        self.runtime
            .block_on(self.engine.open_share(paths))
            .map(share_info)
            .map_err(MobileError::start)
    }

    /// Stop the browser share, if one is open.
    pub fn close_share(&self) {
        self.runtime.block_on(self.engine.close_share());
    }

    /// The share a browser could open right now, if any.
    ///
    /// Call this when the screen comes back: a share that timed out while the
    /// app was in the background must not still be shown with an address.
    pub fn share(&self) -> Option<ShareInfo> {
        self.runtime.block_on(self.engine.share()).map(share_info)
    }

    /// Change the name other devices see, and return the cleaned form kept.
    ///
    /// The announce carries the name the receiver was started with, so the app
    /// has to call [`MobileEngine::stop`] and start a new engine for the other
    /// screen to see it. Same rule as the desktop shell, which restarts.
    pub fn rename(&self, name: String) -> Result<String, MobileError> {
        NameFile::beside(&self.store)
            .save(&name)
            .map_err(|err| MobileError::start(err.to_string()))
    }

    /// Stop listening. The object stays readable; it cannot start again.
    pub fn stop(&self) {
        self.runtime.block_on(self.engine.stop());
    }
}

/// Small helpers the exported impl shares. Not part of the FFI surface: a
/// `SocketAddr` is not one of the types UniFFI can carry.
impl MobileEngine {
    /// Resolve a peer id to the address and key a send needs.
    fn peer(&self, device_id: String) -> Result<(SocketAddr, String), MobileError> {
        let peer = self
            .runtime
            .block_on(self.engine.peers())
            .into_iter()
            .find(|peer| peer.device_id == device_id)
            .ok_or_else(|| MobileError::start("that device is no longer on this network"))?;
        Ok((peer.addr, peer.fingerprint))
    }

    /// Turn paths into targets and start a send to `addr`.
    fn start_send(
        &self,
        addr: SocketAddr,
        fingerprint: &str,
        paths: Vec<String>,
    ) -> Result<u64, MobileError> {
        let paths: Vec<PathBuf> = paths.into_iter().map(PathBuf::from).collect();
        let collected = collect_targets(&paths, None).map_err(MobileError::start)?;
        if collected.targets.is_empty() {
            return Err(MobileError::start("there is nothing to send"));
        }

        let id = self
            .runtime
            .block_on(self.engine.send_to(addr, fingerprint, collected.targets))
            .map_err(MobileError::start)?;
        Ok(id.as_u64())
    }

    /// Hand one text item to the engine, which carries it in the manifest.
    fn start_text(
        &self,
        addr: SocketAddr,
        fingerprint: &str,
        text: String,
        name: String,
    ) -> Result<u64, MobileError> {
        if text.trim().is_empty() {
            return Err(MobileError::start("there is nothing to send"));
        }
        let id = self
            .runtime
            .block_on(self.engine.send_text_to(addr, fingerprint, text, name))
            .map_err(MobileError::start)?;
        Ok(id.as_u64())
    }
}

/// Where the engine's own log lines go, set once per process.
static LOG_PATH: std::sync::OnceLock<PathBuf> = std::sync::OnceLock::new();

/// The app's log file, appended to by the `log` crate.
///
/// Android sends a process's stdout nowhere, so the only way to see why a
/// receive was refused on a phone is to write the lines down in a file the
/// shell can read with `run-as`. The engine is already full of useful
/// `warn!`/`debug!` calls; this gives them somewhere to land.
struct FileLogger;

impl log::Log for FileLogger {
    fn enabled(&self, metadata: &log::Metadata) -> bool {
        metadata.level() <= log::Level::Debug
    }

    fn log(&self, record: &log::Record) {
        if !self.enabled(record.metadata()) {
            return;
        }
        let Some(path) = LOG_PATH.get() else {
            return;
        };
        let seconds = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map_or(0, |elapsed| elapsed.as_secs());
        let line = format!("{seconds} {:<5} {}\n", record.level(), record.args());
        let _ = std::fs::OpenOptions::new()
            .create(true)
            .append(true)
            .open(path)
            .and_then(|mut file| std::io::Write::write_all(&mut file, line.as_bytes()));
    }

    fn flush(&self) {}
}

static LOGGER: FileLogger = FileLogger;

/// Cap the log so a long-lived app cannot fill the data directory.
const MAX_LOG_BYTES: u64 = 512 * 1024;

/// Point the `log` crate at `dir/flit.log`. Safe to call more than once.
fn install_logger(dir: &Path) {
    let path = dir.join("flit.log");
    if std::fs::metadata(&path).is_ok_and(|meta| meta.len() > MAX_LOG_BYTES) {
        let _ = std::fs::remove_file(&path);
    }
    if LOG_PATH.set(path).is_ok() {
        let _ = log::set_logger(&LOGGER);
        log::set_max_level(log::LevelFilter::Debug);
    }
}

/// The spelling Kotlin switches on for a direction.
fn direction_name(direction: Direction) -> &'static str {
    match direction {
        Direction::Send => "send",
        Direction::Receive => "receive",
    }
}

/// The spelling Kotlin switches on for a phase.
fn phase_name(phase: Phase) -> &'static str {
    match phase {
        Phase::Preparing => "preparing",
        Phase::Waiting => "waiting",
        Phase::Streaming => "streaming",
        Phase::Finishing => "finishing",
    }
}

/// Turn an engine event into the flat record Kotlin draws, or `None` for
/// events the transfer row has no use for.
fn transfer_event(event: Event) -> Option<TransferEvent> {
    let blank = |kind: &str, id: TransferId| TransferEvent {
        kind: kind.to_string(),
        id: id.as_u64(),
        label: String::new(),
        detail: String::new(),
        bytes: 0,
        sent: 0,
        files: 0,
        files_done: 0,
        direction: "send".to_string(),
        phase: "preparing".to_string(),
        rate_bps: 0,
    };

    match event {
        Event::TransferStarted {
            id,
            direction,
            phase,
            label,
            files,
            bytes,
            ..
        } => Some(TransferEvent {
            label,
            files: files as u32,
            bytes,
            direction: direction_name(direction).to_string(),
            phase: phase_name(phase).to_string(),
            ..blank("started", id)
        }),
        Event::TransferProgress {
            id,
            direction,
            phase,
            sent,
            total,
            files_done,
            files_total,
            rate_bps,
        } => Some(TransferEvent {
            bytes: total,
            sent,
            files: files_total as u32,
            files_done: files_done as u32,
            direction: direction_name(direction).to_string(),
            phase: phase_name(phase).to_string(),
            rate_bps,
            ..blank("progress", id)
        }),
        Event::TransferFinished { id, items, .. } => {
            let failed = items.iter().find(|item| item.error.is_some());
            Some(TransferEvent {
                detail: failed
                    .and_then(|item| item.error.clone())
                    .unwrap_or_default(),
                sent: items.iter().map(|item| item.bytes).sum(),
                files: items.len() as u32,
                files_done: items.iter().filter(|item| item.error.is_none()).count() as u32,
                ..blank("finished", id)
            })
        }
        Event::TransferFailed { id, reason } => Some(TransferEvent {
            detail: reason,
            ..blank("failed", id)
        }),
        Event::TransferCancelled { id } => Some(blank("cancelled", id)),
        Event::Received(received) => {
            let id = TransferId::from_raw(received.offer_id);
            let files = received.items.len() as u32;
            let bytes = received.bytes();
            Some(TransferEvent {
                kind: "finished".to_string(),
                label: received.alias.unwrap_or_default(),
                bytes,
                sent: bytes,
                files,
                files_done: files,
                direction: "receive".to_string(),
                phase: "finishing".to_string(),
                ..blank("finished", id)
            })
        }
        Event::PeerSeen(_)
        | Event::PeerLost { .. }
        | Event::DiscoveryUnavailable { .. }
        | Event::IncomingOffer { .. }
        | Event::OfferClosed { .. } => None,
    }
}

/// The receive folder, newest first. Partial files are not shown: a `.part`
/// with no name beside it is work in progress, not a file that arrived.
///
/// Verified text items live as hidden JSON receipts under `.flit/inbox/` and
/// are merged into the same list as first-class text rows. They never appear
/// as files in the receive root.
fn list_received(root: &Path) -> Vec<ReceivedFile> {
    let mut files = list_visible(root);
    files.extend(list_text_receipts(root));
    files.sort_by(|a, b| {
        b.modified
            .cmp(&a.modified)
            .then_with(|| a.name.cmp(&b.name))
            .then_with(|| a.stored_as.cmp(&b.stored_as))
    });
    files
}

/// Visible files and folders in the receive root.
fn list_visible(root: &Path) -> Vec<ReceivedFile> {
    let Ok(entries) = std::fs::read_dir(root) else {
        return Vec::new();
    };

    entries
        .filter_map(|entry| entry.ok())
        .filter_map(|entry| {
            let name = entry.file_name().to_string_lossy().into_owned();
            // `.flit` is the engine's own staging area and `.part` files are
            // work in progress; neither is something that arrived.
            if name.starts_with('.') || name.ends_with(".part") {
                return None;
            }
            let metadata = entry.metadata().ok()?;
            let folder = metadata.is_dir();
            Some(ReceivedFile {
                bytes: if folder {
                    folder_size(&entry.path())
                } else {
                    metadata.len()
                },
                modified: modified_secs(&metadata),
                kind: "file".to_string(),
                text: String::new(),
                sender: String::new(),
                stored_as: name.clone(),
                name,
                folder,
            })
        })
        .collect()
}

/// Verified text receipts kept under `<root>/.flit/inbox/`.
fn list_text_receipts(root: &Path) -> Vec<ReceivedFile> {
    let inbox = root.join(flit_core::RECEIVE_WORK_DIR).join("inbox");
    let Ok(entries) = std::fs::read_dir(&inbox) else {
        return Vec::new();
    };

    entries
        .filter_map(|entry| entry.ok())
        .filter_map(|entry| {
            let stored_name = entry.file_name().to_string_lossy().into_owned();
            if !stored_name.ends_with(".json") {
                return None;
            }
            let metadata = entry.metadata().ok()?;
            if !metadata.is_file() {
                return None;
            }
            let bytes = std::fs::read(entry.path()).ok()?;
            let receipt: flit_core::TextReceipt = serde_json::from_slice(&bytes).ok()?;
            if receipt.version != 1 {
                return None;
            }
            let modified = if receipt.at > 0 {
                receipt.at
            } else {
                modified_secs(&metadata)
            };
            Some(ReceivedFile {
                bytes: receipt.text.len() as u64,
                modified,
                folder: false,
                kind: "text".to_string(),
                name: if receipt.name.trim().is_empty() {
                    "Text".to_string()
                } else {
                    receipt.name
                },
                text: receipt.text,
                sender: receipt.sender.unwrap_or_default(),
                stored_as: format!("{}/inbox/{stored_name}", flit_core::RECEIVE_WORK_DIR),
            })
        })
        .collect()
}

/// Bytes under `path`, summed. A folder the app cannot read counts as zero
/// rather than failing the whole list.
fn folder_size(path: &Path) -> u64 {
    let Ok(entries) = std::fs::read_dir(path) else {
        return 0;
    };
    entries
        .filter_map(|entry| entry.ok())
        .map(|entry| {
            entry.metadata().map_or(0, |metadata| {
                if metadata.is_dir() {
                    folder_size(&entry.path())
                } else {
                    metadata.len()
                }
            })
        })
        .sum()
}

fn modified_secs(metadata: &std::fs::Metadata) -> u64 {
    metadata
        .modified()
        .ok()
        .and_then(|time| time.duration_since(std::time::UNIX_EPOCH).ok())
        .map_or(0, |elapsed| elapsed.as_secs())
}

/// A browser share, flattened for Kotlin.
///
/// Minutes, not a deadline: the shell draws "about 8 minutes left", and a
/// countdown that ticks once a second would need the engine to be polled for a
/// number it cannot know exactly anyway.
fn share_info(target: ShareTarget) -> ShareInfo {
    let seconds = target.expires_in.as_secs();
    ShareInfo {
        url: target.url,
        files: u32::try_from(target.files).unwrap_or(u32::MAX),
        minutes: u32::try_from(seconds.div_ceil(60)).unwrap_or(u32::MAX),
    }
}

/// The address another device should dial, not the `0.0.0.0` the listener binds.
fn reachable(bound: SocketAddr) -> String {
    let ip = primary_ipv4().unwrap_or_else(|| bound.ip());
    SocketAddr::new(ip, bound.port()).to_string()
}

/// Read a typed address, filling in the control port when it was left out.
///
/// People copy an address off the other screen, where it is written with a
/// port; people also type just the IP. Both should work, and a typo should say
/// what an address looks like instead of "invalid socket address".
fn parse_addr(raw: &str) -> Result<SocketAddr, MobileError> {
    let text = raw.trim();
    if let Ok(addr) = text.parse::<SocketAddr>() {
        return Ok(addr);
    }
    if let Ok(ip) = text.parse::<IpAddr>() {
        return Ok(SocketAddr::new(ip, flit_api::TLS_PORT));
    }
    Err(MobileError::start(format!(
        "{text} is not an address like 192.168.1.20:47821"
    )))
}

/// The machine's routable IPv4 address, if it has one.
fn primary_ipv4() -> Option<IpAddr> {
    let mut candidates: Vec<IpAddr> = if_addrs::get_if_addrs()
        .ok()?
        .into_iter()
        .map(|iface| iface.ip())
        .filter(|ip| ip.is_ipv4() && !ip.is_loopback())
        .collect();
    candidates.sort();
    candidates.first().copied()
}

fn discovery_name(state: &DiscoveryState) -> &'static str {
    match state {
        DiscoveryState::Running => "running",
        DiscoveryState::Off => "off",
        DiscoveryState::Unavailable(_) => "unavailable",
    }
}

fn device_type_name(kind: DeviceType) -> &'static str {
    match kind {
        DeviceType::Desktop => "desktop",
        DeviceType::Laptop => "laptop",
        DeviceType::Phone => "phone",
        DeviceType::Tablet => "tablet",
        DeviceType::Headless => "headless",
    }
}

fn item_kind_name(kind: ItemKind) -> &'static str {
    match kind {
        ItemKind::File => "file",
        ItemKind::Text => "text",
    }
}

fn outcome_name(outcome: OfferOutcome) -> &'static str {
    match outcome {
        OfferOutcome::Accepted => "accepted",
        OfferOutcome::Declined => "declined",
        OfferOutcome::TimedOut => "timed_out",
    }
}

fn source_name(source: flit_discovery::PeerSource) -> &'static str {
    match source {
        flit_discovery::PeerSource::Multicast => "multicast",
        flit_discovery::PeerSource::Scan => "scan",
        flit_discovery::PeerSource::Manual => "manual",
    }
}

fn peer_info(peer: PeerView) -> PeerInfo {
    PeerInfo {
        device_id: peer.device_id,
        alias: peer.alias,
        fingerprint: peer.fingerprint,
        addr: peer.addr.to_string(),
        device_type: device_type_name(peer.device_type).to_string(),
        source: source_name(peer.source).to_string(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_random_name_is_announceable() {
        let name = random_name().unwrap();
        assert!(!name.trim().is_empty());
        assert!(name.chars().count() <= flit_crypto::MAX_NAME_CHARS);
    }

    #[test]
    fn list_received_merges_files_and_hidden_text_receipts() {
        let root = std::env::temp_dir().join(format!(
            "flit-received-list-{}-{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
        let inbox = root.join(flit_core::RECEIVE_WORK_DIR).join("inbox");
        std::fs::create_dir_all(&inbox).unwrap();
        std::fs::write(root.join("photo.jpg"), b"jpeg").unwrap();
        std::fs::write(root.join("clipboard.txt"), b"old visible file").unwrap();
        std::fs::write(root.join(".hidden"), b"skip").unwrap();
        std::fs::write(root.join("half.part"), b"skip").unwrap();

        let receipt = flit_core::TextReceipt {
            version: 1,
            name: "message.txt".to_string(),
            text: "hello from the inbox".to_string(),
            sender: Some("copper fox".to_string()),
            fingerprint: None,
            at: 1_700_000_000,
        };
        std::fs::write(
            inbox.join("abc123.json"),
            serde_json::to_vec(&receipt).unwrap(),
        )
        .unwrap();
        std::fs::write(inbox.join("half.tmp"), b"skip").unwrap();
        std::fs::write(inbox.join("broken.json"), b"not json").unwrap();

        let listed = list_received(&root);
        assert_eq!(listed.len(), 3);
        let text = listed
            .iter()
            .find(|file| file.kind == "text")
            .expect("text receipt is listed");
        assert_eq!(text.name, "message.txt");
        assert_eq!(text.text, "hello from the inbox");
        assert_eq!(text.sender, "copper fox");
        assert_eq!(text.bytes, 20);
        assert_eq!(text.modified, 1_700_000_000);
        assert!(!text.folder);
        assert_eq!(text.stored_as, ".flit/inbox/abc123.json");

        for name in ["photo.jpg", "clipboard.txt"] {
            let file = listed.iter().find(|file| file.name == name).unwrap();
            assert_eq!(file.kind, "file");
            assert_eq!(file.text, "");
            assert_eq!(file.sender, "");
            assert_eq!(file.stored_as, name);
        }
        assert!(listed.iter().all(|file| file.name != ".hidden"));
        assert!(listed.iter().all(|file| file.name != "half.part"));
        assert!(listed.iter().all(|file| !file.stored_as.ends_with(".tmp")));

        std::fs::remove_dir_all(&root).ok();
    }

    /// Binds a real receiver, so it is ignored by default: the unit suite must
    /// not depend on a free port or on multicast being available.
    #[test]
    #[ignore = "binds a socket"]
    fn start_keeps_the_name_it_was_given() {
        let dir = std::env::temp_dir().join(format!("flit-first-name-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let engine = MobileEngine::start(
            dir.to_string_lossy().into_owned(),
            false,
            Vec::new(),
            Some("  Blue  Lantern ".to_string()),
        )
        .unwrap();
        assert_eq!(engine.device().alias, "Blue Lantern");
        let saved = std::fs::read_to_string(dir.join("name")).unwrap();
        assert_eq!(saved.trim(), "Blue Lantern");
        engine.stop();
        drop(engine);
        let _ = std::fs::remove_dir_all(&dir);
    }
}
