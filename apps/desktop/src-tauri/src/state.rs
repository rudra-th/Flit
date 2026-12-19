//! The shell's own state: the engine, the sends in flight, and the history.
//!
//! The engine already owns the network. What it does not own is the *story*: a
//! send row needs the name of the device it went to, and a history row needs
//! the paths the user actually chose (a folder, not its 400 files) so it can
//! be sent again. That context lives here, in one map keyed by transfer id, and
//! is written to disk the moment a send ends.

use std::{
    collections::{HashMap, HashSet},
    net::SocketAddr,
    path::{Path, PathBuf},
    sync::{Arc, Mutex, MutexGuard},
};

use flit_api::{DeviceType, Direction as TransferDirection, ItemKind, Phase as TransferPhase};
use flit_core::{
    Engine, EngineConfig, Event, OfferId, OfferOutcome, PeerView, Received, TextReceipt,
};
use tauri::{AppHandle, Emitter, Manager};
use tokio::sync::broadcast::error::RecvError;

use crate::{
    config::{Policy, Settings, save_policy, save_settings},
    dto::{Device, Direction, HistoryEntry, HistoryItem, HistoryKind, Item, Offered},
    events::{CHANNEL, EngineEvent},
};

/// How many past sends are kept.
///
/// A year of heavy use is a few hundred; past that the file is a log, not a
/// history, and a list nobody scrolls is not worth a megabyte.
const MAX_HISTORY: usize = 200;

/// The id used for entries loaded from disk, which no live transfer can have.
const NO_ID: u64 = 0;

/// The engine and everything the window needs beside it.
pub struct Shell {
    /// Shared with the event pump, which outlives the setup closure.
    pub inner: Arc<Inner>,
}

impl Shell {
    /// Load the identity, start the receiver, and start listening for events.
    pub fn start(app: &AppHandle) -> Result<Self, String> {
        let store = flit_crypto::IdentityFile::default_path().map_err(|err| err.to_string())?;
        let identity = store.load_or_create().map_err(|err| err.to_string())?;
        let history_path = store.path().with_file_name("history.json");
        let settings_path = store.path().with_file_name("settings.json");
        let policy_path = store.path().with_file_name("policy.json");
        let old_policy_path = store.path().with_file_name("consent.json");
        // One-time migration marker, so clearing history stays cleared instead
        // of being refilled from the receive folder on the next start.
        let backfilled_path = store.path().with_file_name("history.backfilled");
        let name = flit_crypto::NameFile::beside(&store)
            .load_or_create()
            .map_err(|err| err.to_string())?;

        let settings = Settings::load(&settings_path);
        let policy = Policy::load(&policy_path, &old_policy_path);

        // Everything the listener needs is read here, once. A change that
        // needs a new listener saves first and restarts after a beat; there is
        // no half-applied state where the window says one port and the engine
        // answers on another.
        let defaults = EngineConfig::default();
        let mut bind = defaults.bind;
        bind.set_port(settings.control_port);
        let root = settings.receive_dir.clone().unwrap_or(defaults.root);
        let mut multicast = defaults.discovery;
        if let Some(discovery) = multicast.as_mut() {
            discovery.port = settings.discovery_port;
        }
        let discovery = if settings.discovery { multicast } else { None };

        // The same two rules the phone follows: nothing is accepted without an
        // answer unless the person turned that on, and "remember this device"
        // is the only other way past the question. Installed in the config so
        // it is in force before the receiver binds and can be asked.
        let config = EngineConfig {
            alias: name,
            device_type: settings.device_type,
            bind,
            root,
            pin: None,
            auto_accept: policy.auto_accept,
            trusted: policy.trusted(),
            discovery,
        };
        let engine = tauri::async_runtime::block_on(Engine::start(Arc::new(identity), config))
            .map_err(|err| err.to_string())?;

        let inner = Arc::new(Inner {
            engine,
            data: Mutex::new(Data::load(history_path)),
            policy: Mutex::new(policy),
            policy_path,
            settings: Mutex::new(settings),
            settings_path,
            backfilled_path,
            offers: Mutex::new(HashMap::new()),
        });

        // Files that arrived before this build could record them are still in
        // the receive folder, which is the only evidence the shell has of a
        // transfer it never saw. Read once, before any send can add rows of its
        // own, and never again: after this, every receive is recorded as it
        // happens, and a folder scan on every start would undo "Clear history".
        inner.backfill_received();

        pump(Arc::clone(&inner), app.clone());
        Ok(Self { inner })
    }
}

/// A handle on the engine and the send bookkeeping.
pub struct Inner {
    /// The engine every command goes through.
    pub engine: Engine,
    /// Sends in flight and past sends.
    pub data: Mutex<Data>,
    /// What this computer does when nothing answers an offer.
    policy: Mutex<Policy>,
    /// Where the policy is written, beside the identity.
    policy_path: PathBuf,
    /// What this computer prefers: listener, folder, type, switches.
    settings: Mutex<Settings>,
    /// Where the settings are written, beside the identity.
    settings_path: PathBuf,
    /// Marker for the one-time receive-folder scan.
    backfilled_path: PathBuf,
    /// Offers waiting for this window, by id.
    ///
    /// The engine owns the waiting; this is only what an answer needs once the
    /// person gives one: which items, and which key may be remembered.
    offers: Mutex<HashMap<u64, Pending>>,
}

/// One question on screen, from the shell's side.
struct Pending {
    /// Proven key, when the sender presented one. Trust is remembered under it
    /// and never under a name.
    fingerprint: Option<String>,
    /// The name the sender claimed, kept so a trusted row is recognisable
    /// before the device announces again.
    alias: String,
    /// The sender's ids for everything it offered.
    ids: Vec<String>,
}

impl Inner {
    /// The data lock, which survives a poisoned mutex.
    ///
    /// A panic while holding this lock means a bug, not corrupt state: the maps
    /// and the history vector are only ever replaced, never half-mutated.
    pub fn data(&self) -> MutexGuard<'_, Data> {
        self.data.lock().unwrap_or_else(|err| err.into_inner())
    }

    /// Whether offers are accepted without asking, and which keys are trusted.
    pub fn policy(&self) -> (bool, Vec<String>) {
        let policy = self.lock_policy();
        (policy.auto_accept, policy.trusted())
    }

    /// What this computer prefers, as the sheet reads it.
    pub fn settings(&self) -> Settings {
        self.lock_settings().clone()
    }

    /// Turn "accept without asking" on or off, and write it down.
    ///
    /// The engine is told after the file is written, so a crash in between
    /// leaves a policy on disk that the next start honours, not one the running
    /// receiver has already forgotten.
    pub fn set_auto_accept(&self, enabled: bool) {
        let (auto, trusted) = {
            let mut policy = self.lock_policy();
            policy.auto_accept = enabled;
            save_policy(&self.policy_path, &policy);
            (policy.auto_accept, policy.trusted())
        };
        self.engine.set_auto_accept(auto, trusted);
    }

    /// Remember a key the person chose to trust, and write it down.
    pub fn trust(&self, fingerprint: &str, alias: &str) {
        if fingerprint.trim().is_empty() {
            return;
        }
        let (auto, trusted) = {
            let mut policy = self.lock_policy();
            policy.trust(fingerprint, alias, "");
            save_policy(&self.policy_path, &policy);
            (policy.auto_accept, policy.trusted())
        };
        self.engine.set_auto_accept(auto, trusted);
    }

    /// Forget a key. Returns whether it was trusted to begin with.
    ///
    /// The record stays: a pin or a last address may still be worth keeping,
    /// and forgetting trust is not the same as forgetting the device.
    pub fn forget(&self, fingerprint: &str) -> bool {
        let mut policy = self.lock_policy();
        if !policy.forget(fingerprint) {
            return false;
        }
        let auto = policy.auto_accept;
        let trusted = policy.trusted();
        save_policy(&self.policy_path, &policy);
        drop(policy);
        self.engine.set_auto_accept(auto, trusted);
        true
    }

    /// Choose where received files land.
    ///
    /// Saved before the caller restarts, and only then: a folder that cannot be
    /// written to is refused here, while the person is still looking at the
    /// picker, rather than on the next receive.
    pub fn save_receive_dir(&self, path: PathBuf) -> Result<PathBuf, String> {
        let mut settings = self.lock_settings();
        let chosen = settings.set_receive_dir(&path)?;
        save_settings(&self.settings_path, &settings);
        Ok(chosen)
    }

    /// Add rows for files that landed before this build could record them.
    ///
    /// Grouped by the top-level name they arrived under, so a folder send is
    /// one row rather than four hundred. Anything a history row already names
    /// is skipped, so this never duplicates a receive the shell saw itself.
    /// Runs once: the marker is written even when the folder was empty, because
    /// the point of it is to keep "Clear history" cleared.
    fn backfill_received(&self) {
        if self.backfilled_path.exists() {
            return;
        }
        let root = self.engine.root().to_path_buf();
        {
            let mut data = self.data();
            if data.backfill_received(&root) {
                data.save();
            }
        }
        if let Some(parent) = self.backfilled_path.parent()
            && let Err(err) = std::fs::create_dir_all(parent)
        {
            log::warn!("could not create {}: {err}", parent.display());
        }
        if let Err(err) = std::fs::write(&self.backfilled_path, b"1\n") {
            log::warn!("could not mark history as backfilled: {err}");
        }
    }

    /// Forget every history row. Files on disk are untouched.
    pub fn clear_history(&self) {
        self.data().clear();
    }

    /// Learn a known device's current name and address from an announce.
    fn note_peer(&self, view: &PeerView) {
        let mut policy = self.lock_policy();
        let addr = view.addr.to_string();
        if policy.note(&view.fingerprint, &view.alias, &addr) {
            save_policy(&self.policy_path, &policy);
        }
    }

    /// Every device worth showing: remembered ones, online or not, then any
    /// live peer this computer has not been asked to remember.
    ///
    /// Pinned devices come first so the rows a person uses most are the rows
    /// nearest their hand, and an offline pin still has a name and an address.
    pub async fn devices(&self) -> Vec<Device> {
        let live = self.engine.peers().await;
        let policy = self.lock_policy();
        let mut out: Vec<Device> = Vec::with_capacity(policy.devices.len() + live.len());
        for record in &policy.devices {
            let peer = live
                .iter()
                .find(|peer| peer.fingerprint.eq_ignore_ascii_case(&record.fingerprint));
            out.push(Device::new(
                &record.fingerprint,
                &record.alias,
                &record.last_addr,
                record.pinned,
                record.trusted,
                peer,
            ));
        }
        for peer in &live {
            if out
                .iter()
                .any(|device| device.fingerprint.eq_ignore_ascii_case(&peer.fingerprint))
            {
                continue;
            }
            out.push(Device::new(
                &peer.fingerprint,
                &peer.alias,
                &peer.addr.to_string(),
                false,
                false,
                Some(peer),
            ));
        }
        out.sort_by(|left, right| {
            right
                .pinned
                .cmp(&left.pinned)
                .then_with(|| left.alias.to_lowercase().cmp(&right.alias.to_lowercase()))
        });
        out
    }

    /// Pin or unpin a device, learning its name and address on the way.
    pub fn set_pinned(&self, fingerprint: &str, alias: &str, addr: &str, pinned: bool) {
        let mut policy = self.lock_policy();
        if policy.set_pinned(fingerprint, pinned, alias, addr) {
            save_policy(&self.policy_path, &policy);
        }
    }

    /// Trust or stop trusting a device, and tell the running receiver.
    pub fn set_trusted(&self, fingerprint: &str, alias: &str, addr: &str, trusted: bool) {
        let mut policy = self.lock_policy();
        if !policy.set_trusted(fingerprint, trusted, alias, addr) {
            return;
        }
        let auto = policy.auto_accept;
        let keys = policy.trusted();
        save_policy(&self.policy_path, &policy);
        drop(policy);
        self.engine.set_auto_accept(auto, keys);
    }

    /// Remove a record that is neither pinned nor trusted.
    pub fn forget_device(&self, fingerprint: &str) -> Result<(), String> {
        let mut policy = self.lock_policy();
        if policy.forget_device(fingerprint) {
            save_policy(&self.policy_path, &policy);
            return Ok(());
        }
        if policy.record(fingerprint).is_some() {
            return Err("Unpin and stop trusting this device before forgetting it.".to_string());
        }
        Ok(())
    }

    /// Change the device class this machine announces. Takes effect on restart.
    pub fn set_device_type(&self, kind: DeviceType) {
        let mut settings = self.lock_settings();
        if settings.device_type == kind {
            return;
        }
        settings.device_type = kind;
        save_settings(&self.settings_path, &settings);
    }

    /// Turn discovery on or off. Takes effect on restart: the listener's
    /// announce is fixed when it starts.
    pub fn set_discovery(&self, enabled: bool) {
        let mut settings = self.lock_settings();
        if settings.discovery == enabled {
            return;
        }
        settings.discovery = enabled;
        save_settings(&self.settings_path, &settings);
    }

    /// Save both ports. Takes effect on restart.
    pub fn set_ports(&self, control_port: u16, discovery_port: u16) {
        let mut settings = self.lock_settings();
        if settings.control_port == control_port && settings.discovery_port == discovery_port {
            return;
        }
        settings.control_port = control_port;
        settings.discovery_port = discovery_port;
        save_settings(&self.settings_path, &settings);
    }

    /// Whether an arrival may raise an operating-system notification.
    pub fn notifications(&self) -> bool {
        self.lock_settings().notifications
    }

    /// Turn toasts on or off. Immediate: the next arrival reads this.
    pub fn set_notifications(&self, enabled: bool) {
        let mut settings = self.lock_settings();
        if settings.notifications == enabled {
            return;
        }
        settings.notifications = enabled;
        save_settings(&self.settings_path, &settings);
    }

    /// Turn automatic update checks on or off, and write it down.
    pub fn set_updates(&self, enabled: bool) {
        let mut settings = self.lock_settings();
        if settings.updates == enabled {
            return;
        }
        settings.updates = enabled;
        save_settings(&self.settings_path, &settings);
    }

    /// Answer the question on screen. False when it had already closed.
    pub async fn answer(&self, id: u64, accept: bool, remember: bool) -> bool {
        let Some(pending) = self.take_offer(id) else {
            // A tap that lands after the sender gave up is not an answer, and
            // must not leave a device trusted behind it.
            return false;
        };
        let ids = if accept { pending.ids } else { Vec::new() };
        let trusting = accept && remember && pending.fingerprint.is_some();
        let answered = self
            .engine
            .answer_offer(OfferId::from_raw(id), ids, trusting)
            .await;
        if answered && let Some(fingerprint) = pending.fingerprint.filter(|_| trusting) {
            self.trust(&fingerprint, &pending.alias);
        }
        answered
    }

    fn take_offer(&self, id: u64) -> Option<Pending> {
        self.offers
            .lock()
            .unwrap_or_else(|err| err.into_inner())
            .remove(&id)
    }

    fn lock_policy(&self) -> MutexGuard<'_, Policy> {
        self.policy.lock().unwrap_or_else(|err| err.into_inner())
    }

    fn lock_settings(&self) -> MutexGuard<'_, Settings> {
        self.settings.lock().unwrap_or_else(|err| err.into_inner())
    }

    /// Turn one engine event into a window event, recording history on the way.
    async fn observe(&self, event: Event) -> Option<EngineEvent> {
        match event {
            Event::PeerSeen(view) => {
                self.note_peer(&view);
                Some(EngineEvent::PeerSeen {
                    peer: crate::dto::Peer::from(&view),
                })
            }
            Event::PeerLost { device_id } => Some(EngineEvent::PeerLost { device_id }),
            Event::DiscoveryUnavailable { reason } => {
                Some(EngineEvent::DiscoveryUnavailable { reason })
            }
            Event::TransferStarted {
                id,
                direction,
                phase,
                label,
                files,
                bytes,
                peer,
            } => {
                // The event carries the address but not the name, and the name
                // is what a row shows. The peer table still has it.
                let known = self
                    .engine
                    .peers()
                    .await
                    .into_iter()
                    .find(|view| view.addr == peer);
                let id = id.as_u64();
                // A receive writes its history when it lands, not when it
                // starts: an arrival that fails verification is not a row.
                if direction == TransferDirection::Send {
                    self.data().begin(id, files, peer, known.as_ref());
                }
                if let Some(view) = known.as_ref() {
                    self.note_peer(view);
                }
                Some(EngineEvent::TransferStarted {
                    id,
                    direction: transfer_direction_name(direction).to_string(),
                    phase: transfer_phase_name(phase).to_string(),
                    label,
                    files,
                    bytes,
                    peer: peer.to_string(),
                })
            }
            Event::TransferProgress {
                id,
                direction,
                phase,
                sent,
                total,
                files_done,
                files_total,
                rate_bps,
            } => Some(EngineEvent::TransferProgress {
                id: id.as_u64(),
                direction: transfer_direction_name(direction).to_string(),
                phase: transfer_phase_name(phase).to_string(),
                sent,
                total,
                files_done,
                files_total,
                rate_bps,
            }),
            Event::TransferFinished { id, items, ms } => {
                let id = id.as_u64();
                let items: Vec<Item> = items.iter().map(Item::from).collect();
                self.data().close(
                    id,
                    Ending::Finished {
                        items: items.clone(),
                        ms,
                    },
                );
                Some(EngineEvent::TransferFinished { id, items, ms })
            }
            Event::TransferFailed { id, reason } => {
                let id = id.as_u64();
                self.data().close(id, Ending::Failed(reason.clone()));
                Some(EngineEvent::TransferFailed { id, reason })
            }
            Event::TransferCancelled { id } => {
                let id = id.as_u64();
                self.data().close(id, Ending::Cancelled);
                Some(EngineEvent::TransferCancelled { id })
            }
            Event::IncomingOffer {
                id,
                sender,
                items,
                bytes,
            } => {
                let id = id.as_u64();
                // Registered before the window hears about it: a fast tap must
                // find what it is answering.
                self.offers
                    .lock()
                    .unwrap_or_else(|err| err.into_inner())
                    .insert(
                        id,
                        Pending {
                            fingerprint: sender.fingerprint.clone(),
                            alias: sender.alias.clone(),
                            ids: items.iter().map(|item| item.id.clone()).collect(),
                        },
                    );
                Some(EngineEvent::IncomingOffer {
                    id,
                    sender: sender.alias.clone(),
                    fingerprint: sender.fingerprint.clone().unwrap_or_default(),
                    items: items
                        .iter()
                        .map(|item| Offered {
                            name: item.name.clone(),
                            bytes: item.size,
                            text: item.kind == ItemKind::Text,
                        })
                        .collect(),
                    bytes,
                })
            }
            Event::OfferClosed { id, outcome } => {
                // Dropped here too: an offer the policy answered never reached
                // this window, and one that timed out under a finger must not
                // leave a question that can still be answered.
                self.take_offer(id.as_u64());
                Some(EngineEvent::OfferClosed {
                    id: id.as_u64(),
                    outcome: outcome_name(outcome).to_string(),
                })
            }
            Event::Received(received) => {
                let id = received.offer_id;
                let root = self.engine.root().to_path_buf();
                let entry = self.data().record_received(&root, received);
                Some(EngineEvent::Received { id, entry })
            }
        }
    }
}

/// How a direction reads in the window, in the spelling TypeScript switches on.
fn transfer_direction_name(direction: TransferDirection) -> &'static str {
    match direction {
        TransferDirection::Send => "send",
        TransferDirection::Receive => "receive",
    }
}

/// How a phase reads in the window, in the spelling TypeScript switches on.
fn transfer_phase_name(phase: TransferPhase) -> &'static str {
    match phase {
        TransferPhase::Preparing => "preparing",
        TransferPhase::Waiting => "waiting",
        TransferPhase::Streaming => "streaming",
        TransferPhase::Finishing => "finishing",
    }
}

/// How an outcome reads in the window, in the spelling TypeScript switches on.
fn outcome_name(outcome: OfferOutcome) -> &'static str {
    match outcome {
        OfferOutcome::Accepted => "accepted",
        OfferOutcome::Declined => "declined",
        OfferOutcome::TimedOut => "timedOut",
    }
}

/// How a send ended, for the history row it produces.
pub enum Ending {
    /// Every item has a result.
    Finished {
        /// One entry per file.
        items: Vec<Item>,
        /// How long the transfer itself took, in milliseconds, from the moment
        /// the receiver answered.
        ms: u64,
    },
    /// The session failed before any per-item result existed.
    Failed(String),
    /// The user stopped it.
    Cancelled,
}

/// One send, from the moment it starts until the history row is written.
struct Sending {
    /// When the send started, in milliseconds since the Unix epoch.
    at: u64,
    /// Alias of the device it went to.
    alias: String,
    /// The key that was pinned.
    fingerprint: String,
    /// Where it went.
    addr: SocketAddr,
    /// Files the send declared.
    files: usize,
    /// Paths the user chose, for "send that again".
    paths: Vec<String>,
}

/// The bookkeeping the engine does not do for us.
pub struct Data {
    /// Past sends, newest first.
    history: Vec<HistoryEntry>,
    /// Transfer id per history row, so a late registration can still find its
    /// row. [`NO_ID`] for rows loaded from disk.
    history_ids: Vec<u64>,
    /// Where the history file lives.
    history_path: PathBuf,
    /// Sends that have started and not yet ended.
    sends: HashMap<u64, Sending>,
}

impl Data {
    /// Read the history file, or start empty when there is none.
    pub fn load(path: PathBuf) -> Self {
        let mut history = match std::fs::read(&path) {
            Ok(bytes) => {
                serde_json::from_slice::<Vec<HistoryEntry>>(&bytes).unwrap_or_else(|err| {
                    // A history file is convenience data. Refusing to start the
                    // app over it would be worse than losing it; silently
                    // replacing it on the next send would lose the evidence.
                    log::warn!("history at {} could not be read: {err}", path.display());
                    let backup = path.with_extension(format!("json.bak.{}", now_ms()));
                    if let Err(move_err) = std::fs::rename(&path, &backup) {
                        log::warn!(
                            "history at {} could not be moved aside: {move_err}",
                            path.display()
                        );
                    }
                    Vec::new()
                })
            }
            Err(err) if err.kind() == std::io::ErrorKind::NotFound => Vec::new(),
            Err(err) => {
                log::warn!("history at {} could not be read: {err}", path.display());
                Vec::new()
            }
        };
        history.truncate(MAX_HISTORY);
        for entry in &mut history {
            entry.normalize();
        }
        Self {
            history_ids: vec![NO_ID; history.len()],
            history,
            history_path: path,
            sends: HashMap::new(),
        }
    }

    /// Past sends, newest first.
    pub fn history(&self) -> Vec<HistoryEntry> {
        self.history.clone()
    }

    /// Remember the paths a send was built from.
    ///
    /// The command that starts a send learns its id after the engine has
    /// already emitted `TransferStarted`, and in rare cases after the send has
    /// finished. Writing this twice, once into the live send and once into the
    /// history row, keeps "send that again" working either way.
    pub fn note_paths(&mut self, id: u64, paths: Vec<String>) {
        if let Some(send) = self.sends.get_mut(&id) {
            send.paths = paths;
            return;
        }
        if let Some(index) = self.history_ids.iter().position(|known| *known == id) {
            let written = self
                .history
                .get_mut(index)
                .map(|entry| entry.paths = paths)
                .is_some();
            if written {
                self.save();
            }
        }
    }

    /// Turn a finished receive into a history row and write the file.
    fn record_received(&mut self, root: &Path, received: Received) -> HistoryEntry {
        let fingerprint = received.fingerprint.clone().unwrap_or_default();
        let peer = received
            .alias
            .clone()
            .filter(|name| !name.trim().is_empty())
            .unwrap_or_else(|| short_fingerprint(&fingerprint));
        let at = now_ms();
        let items: Vec<HistoryItem> = received
            .items
            .iter()
            .map(|item| {
                let kind = match item.kind {
                    ItemKind::Text => HistoryKind::Text,
                    ItemKind::File => HistoryKind::File,
                };
                let path = match kind {
                    HistoryKind::File => Some(
                        root.join(&item.saved_as)
                            .to_string_lossy()
                            .into_owned(),
                    ),
                    HistoryKind::Text => None,
                };
                let text = match kind {
                    HistoryKind::Text => item.text.clone(),
                    HistoryKind::File => None,
                };
                HistoryItem {
                    kind,
                    name: item.name.clone(),
                    text,
                    sender: item.sender.clone(),
                    at: if item.at > 0 {
                        item.at.saturating_mul(1000)
                    } else {
                        at
                    },
                    bytes: item.bytes,
                    path,
                    id: item.id.clone(),
                }
            })
            .collect();
        let paths: Vec<String> = items.iter().filter_map(|item| item.path.clone()).collect();
        let files = items
            .iter()
            .filter(|item| item.kind == HistoryKind::File)
            .count();
        let entry = HistoryEntry {
            at,
            direction: Direction::Received,
            peer,
            fingerprint,
            // A receive has no address worth keeping: the sender is the one
            // that dialled, and the row is not something that can be repeated.
            addr: String::new(),
            files,
            bytes: received.bytes(),
            // There is no send clock on this side. A zero reads as a dash in
            // the row, which is honest: the time is unknown, not instant.
            ms: 0,
            ok: true,
            error: None,
            paths,
            items,
        };
        self.history.insert(0, entry.clone());
        self.history_ids.insert(0, NO_ID);
        self.history.truncate(MAX_HISTORY);
        self.history_ids.truncate(MAX_HISTORY);
        self.save();
        entry
    }

    /// Add rows for files and hidden text receipts in `root` that no history
    /// row names.
    ///
    /// Startup only: it re-sorts the whole list by time and rebuilds the id
    /// map, which is only safe before a send has started.
    fn backfill_received(&mut self, root: &Path) -> bool {
        let known: HashSet<PathBuf> = self
            .history
            .iter()
            .flat_map(|entry| entry.paths.iter().map(PathBuf::from))
            .collect();
        let known_receipts: HashSet<String> = self
            .history
            .iter()
            .flat_map(|entry| {
                entry
                    .items
                    .iter()
                    .filter(|item| item.kind == HistoryKind::Text)
                    .map(|item| item.id.clone())
            })
            .filter(|id| !id.is_empty())
            .collect();

        let mut groups: HashMap<String, Vec<Landed>> = HashMap::new();
        for file in walk_files(root) {
            if known.contains(&file.path) {
                continue;
            }
            // The first name under the root is the thing that was sent: a
            // folder send arrives as `Q3 handover/...`, a single file as
            // `note.txt`.
            let top = file
                .path
                .strip_prefix(root)
                .ok()
                .and_then(|rest| rest.components().next())
                .map(|first| first.as_os_str().to_string_lossy().into_owned())
                .unwrap_or_default();
            groups.entry(top).or_default().push(file);
        }

        let mut rows: Vec<HistoryEntry> = Vec::new();
        for files in groups.into_values() {
            let at = files
                .iter()
                .map(|file| file.at)
                .max()
                .unwrap_or_else(now_ms);
            let items: Vec<HistoryItem> = files
                .iter()
                .map(|file| HistoryItem {
                    kind: HistoryKind::File,
                    name: file
                        .path
                        .file_name()
                        .map(|name| name.to_string_lossy().into_owned())
                        .unwrap_or_else(|| file.path.to_string_lossy().into_owned()),
                    text: None,
                    sender: None,
                    at: file.at,
                    bytes: file.bytes,
                    path: Some(file.path.to_string_lossy().into_owned()),
                    id: String::new(),
                })
                .collect();
            let paths: Vec<String> = items.iter().filter_map(|item| item.path.clone()).collect();
            rows.push(HistoryEntry {
                at,
                direction: Direction::Received,
                // The sender of a file that landed before history existed is
                // not knowable from the folder; the row says so rather than
                // guessing a name.
                peer: String::new(),
                fingerprint: String::new(),
                addr: String::new(),
                files: files.len(),
                bytes: files.iter().map(|file| file.bytes).sum(),
                ms: 0,
                ok: true,
                error: None,
                paths,
                items,
            });
        }

        // Hidden text receipts are first-class items too, even when the visible
        // folder is empty. Malformed or unknown receipts are skipped; a broken
        // file must never stop history from loading.
        let inbox = root.join(flit_core::RECEIVE_WORK_DIR).join("inbox");
        if let Ok(entries) = std::fs::read_dir(&inbox) {
            for entry in entries.flatten() {
                let path = entry.path();
                if path.extension().and_then(|ext| ext.to_str()) != Some("json") {
                    continue;
                }
                let Ok(metadata) = entry.metadata() else {
                    continue;
                };
                if !metadata.is_file() {
                    continue;
                }
                let Some(id) = path
                    .file_stem()
                    .map(|stem| stem.to_string_lossy().into_owned())
                else {
                    continue;
                };
                if id.is_empty() || known_receipts.contains(&id) {
                    continue;
                }
                let Ok(bytes) = std::fs::read(&path) else {
                    continue;
                };
                let Ok(receipt) = serde_json::from_slice::<TextReceipt>(&bytes) else {
                    continue;
                };
                if receipt.version != 1 {
                    continue;
                }
                let sender = receipt.sender.filter(|name| !name.trim().is_empty());
                let fingerprint = receipt
                    .fingerprint
                    .filter(|fp| !fp.trim().is_empty())
                    .unwrap_or_default();
                let peer = sender
                    .clone()
                    .unwrap_or_else(|| short_fingerprint(&fingerprint));
                let at = receipt.at.saturating_mul(1000);
                let text_bytes = receipt.text.len() as u64;
                let item = HistoryItem {
                    kind: HistoryKind::Text,
                    name: receipt.name,
                    text: Some(receipt.text),
                    sender,
                    at,
                    bytes: text_bytes,
                    path: None,
                    id: id.clone(),
                };
                rows.push(HistoryEntry {
                    at,
                    direction: Direction::Received,
                    peer,
                    fingerprint,
                    addr: String::new(),
                    files: 0,
                    bytes: text_bytes,
                    ms: 0,
                    ok: true,
                    error: None,
                    paths: Vec::new(),
                    items: vec![item],
                });
            }
        }

        if rows.is_empty() {
            return false;
        }
        self.history.extend(rows);
        self.history
            .sort_by_key(|entry| std::cmp::Reverse(entry.at));
        self.history.truncate(MAX_HISTORY);
        // Every row is from disk now, and the indices moved.
        self.history_ids = vec![NO_ID; self.history.len()];
        true
    }

    /// Remove one received visible file from history after it was deleted.
    ///
    /// Matches by the path the window passed (the exact string stored in
    /// history) or by the canonical path captured before deletion. A mixed row
    /// keeps its remaining text items; a row with nothing left disappears.
    pub fn remove_received_file(&mut self, original: &Path, canonical: &Path) -> bool {
        let history = std::mem::take(&mut self.history);
        let ids = std::mem::take(&mut self.history_ids);
        let mut kept_history = Vec::with_capacity(history.len());
        let mut kept_ids = Vec::with_capacity(ids.len());
        let mut changed = false;

        for (mut entry, id) in history.into_iter().zip(ids) {
            if entry.direction != Direction::Received
                || (entry.paths.is_empty() && entry.items.is_empty())
            {
                kept_history.push(entry);
                kept_ids.push(id);
                continue;
            }
            let mut removed_bytes = 0u64;
            let before_items = entry.items.len();
            let before_paths = entry.paths.len();
            entry.items.retain(|item| {
                let matches = item.kind == HistoryKind::File
                    && item
                        .path
                        .as_deref()
                        .is_some_and(|path| received_path_matches(Path::new(path), original, canonical));
                if matches {
                    removed_bytes = removed_bytes.saturating_add(item.bytes);
                }
                !matches
            });
            entry
                .paths
                .retain(|path| !received_path_matches(Path::new(path), original, canonical));
            if entry.items.len() != before_items || entry.paths.len() != before_paths {
                changed = true;
                entry.bytes = entry.bytes.saturating_sub(removed_bytes);
                entry.files = entry
                    .items
                    .iter()
                    .filter(|item| item.kind == HistoryKind::File)
                    .count();
                if entry.paths.is_empty() && entry.items.is_empty() {
                    continue;
                }
            }
            kept_history.push(entry);
            kept_ids.push(id);
        }

        self.history = kept_history;
        self.history_ids = kept_ids;
        if changed {
            self.save();
        }
        changed
    }

    /// Remove a text item from history after its hidden receipt was deleted.
    pub fn remove_received_text(&mut self, receipt_id: &str) -> bool {
        if receipt_id.is_empty() {
            return false;
        }
        let history = std::mem::take(&mut self.history);
        let ids = std::mem::take(&mut self.history_ids);
        let mut kept_history = Vec::with_capacity(history.len());
        let mut kept_ids = Vec::with_capacity(ids.len());
        let mut changed = false;

        for (mut entry, id) in history.into_iter().zip(ids) {
            if entry.direction != Direction::Received {
                kept_history.push(entry);
                kept_ids.push(id);
                continue;
            }
            let mut removed_bytes = 0u64;
            let before_items = entry.items.len();
            entry.items.retain(|item| {
                let matches = item.kind == HistoryKind::Text && item.id == receipt_id;
                if matches {
                    removed_bytes = removed_bytes.saturating_add(item.bytes);
                }
                !matches
            });
            if entry.items.len() != before_items {
                changed = true;
                entry.bytes = entry.bytes.saturating_sub(removed_bytes);
                entry.files = entry
                    .items
                    .iter()
                    .filter(|item| item.kind == HistoryKind::File)
                    .count();
                if entry.items.is_empty() && entry.paths.is_empty() {
                    continue;
                }
            }
            kept_history.push(entry);
            kept_ids.push(id);
        }

        self.history = kept_history;
        self.history_ids = kept_ids;
        if changed {
            self.save();
        }
        changed
    }

    /// Forget every row, and write the empty list.
    fn clear(&mut self) {
        self.history.clear();
        self.history_ids.clear();
        self.save();
    }

    /// Record that a send started.
    fn begin(&mut self, id: u64, files: usize, addr: SocketAddr, peer: Option<&PeerView>) {
        self.sends.insert(
            id,
            Sending {
                at: now_ms(),
                alias: peer
                    .map(|view| view.alias.clone())
                    .unwrap_or_else(|| addr.ip().to_string()),
                fingerprint: peer
                    .map(|view| view.fingerprint.clone())
                    .unwrap_or_default(),
                addr,
                files,
                paths: Vec::new(),
            },
        );
    }

    /// Turn a finished send into a history row and write the file.
    fn close(&mut self, id: u64, ending: Ending) {
        let Some(send) = self.sends.remove(&id) else {
            // A send the shell never saw start: nothing to write.
            return;
        };

        let (files, bytes, ok, error, ms, items) = match ending {
            Ending::Finished {
                items: outcomes,
                ms,
            } => {
                let items: Vec<HistoryItem> = outcomes
                    .iter()
                    .map(|item| {
                        // Inline text offers carry no local path.
                        let is_text = item.path.is_empty();
                        HistoryItem {
                            kind: if is_text {
                                HistoryKind::Text
                            } else {
                                HistoryKind::File
                            },
                            name: item.name.clone(),
                            text: None,
                            sender: None,
                            at: send.at,
                            bytes: item.bytes,
                            path: if is_text {
                                None
                            } else {
                                Some(item.path.clone())
                            },
                            id: String::new(),
                        }
                    })
                    .collect();
                let files = items
                    .iter()
                    .filter(|item| item.kind == HistoryKind::File)
                    .count();
                let bytes = outcomes.iter().map(|item| item.bytes).sum();
                let ok = outcomes.iter().all(|item| item.error.is_none());
                let error = outcomes.iter().find_map(|item| item.error.clone());
                // The transfer's own clock, not the queue's: a person deciding
                // whether to accept is not part of how long it took.
                (files, bytes, ok, error, ms, items)
            }
            // Nothing streamed, so the wall clock is the only honest span.
            Ending::Failed(reason) => (
                send.files,
                0,
                false,
                Some(reason),
                now_ms().saturating_sub(send.at),
                Vec::new(),
            ),
            Ending::Cancelled => (
                send.files,
                0,
                false,
                Some("Cancelled before it finished.".to_string()),
                now_ms().saturating_sub(send.at),
                Vec::new(),
            ),
        };

        self.history.insert(
            0,
            HistoryEntry {
                at: send.at,
                direction: Direction::Sent,
                peer: send.alias,
                fingerprint: send.fingerprint,
                addr: send.addr.to_string(),
                files,
                bytes,
                ms,
                ok,
                error,
                paths: send.paths,
                items,
            },
        );
        self.history_ids.insert(0, id);
        self.history.truncate(MAX_HISTORY);
        self.history_ids.truncate(MAX_HISTORY);
        self.save();
    }

    /// Write the history beside the identity, atomically.
    ///
    /// A crash mid-write leaves the previous file rather than half a JSON
    /// array: the temporary is renamed into place only once it is complete.
    fn save(&self) {
        let body = match serde_json::to_vec_pretty(&self.history) {
            Ok(body) => body,
            Err(err) => {
                log::warn!("history could not be serialised: {err}");
                return;
            }
        };
        if let Some(parent) = self.history_path.parent()
            && let Err(err) = std::fs::create_dir_all(parent)
        {
            log::warn!(
                "history folder {} could not be created: {err}",
                parent.display()
            );
            return;
        }
        let temporary = self.history_path.with_extension("json.tmp");
        if let Err(err) = std::fs::write(&temporary, &body) {
            log::warn!("history could not be written: {err}");
            return;
        }
        if let Err(err) = std::fs::rename(&temporary, &self.history_path) {
            log::warn!("history could not be replaced: {err}");
        }
    }
}

/// Whether the window is on screen and in front.
///
/// A hidden window reports unfocused on every platform, which is the answer
/// wanted here: the person is not looking at Flit.
fn in_front(app: &AppHandle) -> bool {
    app.get_webview_window("main")
        .and_then(|window| window.is_focused().ok())
        .unwrap_or(false)
}

/// Forward engine events to the window until the engine is dropped.
fn pump(inner: Arc<Inner>, app: AppHandle) {
    tauri::async_runtime::spawn(async move {
        let mut events = inner.engine.subscribe();
        loop {
            match events.recv().await {
                Ok(event) => {
                    if let Some(ready) = inner.observe(event).await {
                        // One interruption, not two. An offer with a window in
                        // front is already a question on screen, so nothing is
                        // raised; with the window in the tray the toast is what
                        // asks, and the window stays where it is. Notifications
                        // that are switched off fall back to bringing the
                        // window forward, because a question nobody sees is a
                        // decline, and a decline the person never saw is the
                        // one outcome this app must not produce.
                        let quiet = !inner.notifications() || in_front(&app);
                        match &ready {
                            EngineEvent::IncomingOffer { sender, items, .. } => {
                                if quiet {
                                    crate::tray::reveal(&app);
                                } else {
                                    let texts =
                                        items.iter().filter(|item| item.text).count();
                                    crate::notify::offer(
                                        &app,
                                        sender,
                                        items.len() - texts,
                                        texts,
                                    );
                                }
                            }
                            EngineEvent::Received { entry, .. } if !quiet => {
                                let texts = entry
                                    .items
                                    .iter()
                                    .filter(|item| item.kind == HistoryKind::Text)
                                    .count();
                                crate::notify::received(
                                    &app,
                                    inner.engine.root(),
                                    entry.files,
                                    texts,
                                    &entry.paths,
                                    entry.at,
                                );
                            }
                            // `TransferFinished` is a send: a receive ends as
                            // `Received`. A send that finished out of sight is
                            // worth the same one line a receive gets.
                            EngineEvent::TransferFinished { items, .. } if !quiet => {
                                let is_text = |item: &Item| item.path.trim().is_empty();
                                let files = items.iter().filter(|item| !is_text(item)).count();
                                let texts = items.iter().filter(|item| is_text(item)).count();
                                let failed_files = items
                                    .iter()
                                    .filter(|item| !is_text(item) && item.error.is_some())
                                    .count();
                                let failed_texts = items
                                    .iter()
                                    .filter(|item| is_text(item) && item.error.is_some())
                                    .count();
                                crate::notify::sent(
                                    &app,
                                    files,
                                    texts,
                                    failed_files,
                                    failed_texts,
                                );
                            }
                            _ => {}
                        }
                        // A closed window is not an error: the engine keeps
                        // running in the tray until the user quits.
                        let _ = app.emit(CHANNEL, ready);
                    }
                }
                Err(RecvError::Lagged(missed)) => {
                    // Progress is the only thing that can pile up, and a
                    // window that fell behind wants the newest numbers, not
                    // every one it missed.
                    log::warn!("the window missed {missed} engine events");
                }
                Err(RecvError::Closed) => return,
            }
        }
    });
}

/// Milliseconds since the Unix epoch, which is what the window's clock expects.
pub fn now_ms() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|elapsed| elapsed.as_millis() as u64)
        .unwrap_or(0)
}

/// Whether a stored history path names the received file being deleted.
///
/// The window passes the exact stored path, while the filesystem hands back a
/// canonical one; either match is the same file. The file may already be gone
/// when this runs, so canonicalisation is only a fallback.
fn received_path_matches(stored: &Path, original: &Path, canonical: &Path) -> bool {
    stored == original
        || stored == canonical
        || stored.canonicalize().is_ok_and(|path| path == canonical)
}

/// One file found in the receive folder, with the facts a row needs.
struct Landed {
    path: PathBuf,
    bytes: u64,
    at: u64,
}

/// Every regular file under `root`, skipping the receiver's work directory.
///
/// A `.part` file is work in progress, not something that arrived, and the
/// `.flit` folder holds nothing a person should see in history.
fn walk_files(root: &Path) -> Vec<Landed> {
    let mut out = Vec::new();
    let mut stack = vec![root.to_path_buf()];
    while let Some(dir) = stack.pop() {
        let Ok(entries) = std::fs::read_dir(&dir) else {
            continue;
        };
        for entry in entries.flatten() {
            let path = entry.path();
            let Ok(metadata) = entry.metadata() else {
                continue;
            };
            if metadata.is_dir() {
                if path
                    .file_name()
                    .is_some_and(|name| name == flit_core::RECEIVE_WORK_DIR)
                {
                    continue;
                }
                stack.push(path);
            } else if metadata.is_file() {
                let at = metadata
                    .modified()
                    .ok()
                    .and_then(|time| time.duration_since(std::time::UNIX_EPOCH).ok())
                    .map(|elapsed| elapsed.as_millis() as u64)
                    .unwrap_or_else(now_ms);
                out.push(Landed {
                    path,
                    bytes: metadata.len(),
                    at,
                });
            }
        }
    }
    out
}

/// The name a received row uses when the sender announced none.
fn short_fingerprint(fingerprint: &str) -> String {
    let short: String = fingerprint.chars().take(8).collect();
    if short.is_empty() {
        "A device".to_string()
    } else {
        short
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_missing_field_gets_its_default() {
        let entries: Vec<HistoryEntry> = serde_json::from_str(r#"[{"at":7}]"#).unwrap();
        assert_eq!(entries[0].at, 7);
        assert_eq!(entries[0].peer, "");
        assert!(entries[0].paths.is_empty());
    }

    #[test]
    fn a_bad_history_file_is_moved_aside() {
        let dir = std::env::temp_dir().join(format!("flit-history-{}", now_ms()));
        std::fs::create_dir_all(&dir).unwrap();
        let path = dir.join("history.json");
        std::fs::write(&path, b"{ not json").unwrap();

        let data = Data::load(path.clone());

        assert!(data.history().is_empty());
        assert!(!path.exists());
        let files = std::fs::read_dir(&dir).unwrap().count();
        assert_eq!(files, 1);
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn a_receive_folder_is_backfilled_once_by_what_was_sent() {
        let dir = std::env::temp_dir().join(format!("flit-backfill-{}", now_ms()));
        let root = dir.join("Flit");
        std::fs::create_dir_all(root.join("studio shoot")).unwrap();
        std::fs::create_dir_all(root.join(".flit").join("parts")).unwrap();
        std::fs::write(root.join("studio shoot").join("one.jpg"), b"one").unwrap();
        std::fs::write(root.join("studio shoot").join("two.jpg"), b"two!").unwrap();
        std::fs::write(root.join("note.txt"), b"hello").unwrap();
        // Work in progress is not something that arrived.
        std::fs::write(root.join(".flit").join("parts").join("x.part"), b"zz").unwrap();

        let mut data = Data::load(dir.join("history.json"));
        assert!(data.backfill_received(&root));

        let rows = data.history();
        assert_eq!(rows.len(), 2, "one row per top-level thing that arrived");
        let folder = rows
            .iter()
            .find(|row| row.files == 2)
            .expect("the folder send");
        assert_eq!(folder.direction, Direction::Received);
        assert_eq!(folder.bytes, 7);
        assert_eq!(folder.files, 2);
        // The sender is not knowable from a folder, and guessing one would put
        // a name next to a file it may never have sent.
        assert_eq!(folder.peer, "");
        assert!(rows.iter().all(|row| row.direction == Direction::Received));

        // Nothing is added a second time, which is what makes "Clear history"
        // survive a restart.
        assert!(!data.backfill_received(&root));
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn old_received_rows_derive_file_items_on_load() {
        let dir = std::env::temp_dir().join(format!("flit-old-history-{}", now_ms()));
        std::fs::create_dir_all(&dir).unwrap();
        let path = dir.join("history.json");
        let old = r#"[{
            "at": 1700000000000,
            "direction": "received",
            "peer": "copper fox",
            "fingerprint": "abc",
            "addr": "",
            "files": 1,
            "bytes": 5,
            "ms": 0,
            "ok": true,
            "error": null,
            "paths": ["C:\\Flit\\note.txt"]
        }]"#;
        std::fs::write(&path, old).unwrap();

        let data = Data::load(path);
        let rows = data.history();
        assert_eq!(rows.len(), 1);
        assert_eq!(rows[0].items.len(), 1);
        assert_eq!(rows[0].items[0].kind, HistoryKind::File);
        assert_eq!(rows[0].items[0].name, "note.txt");
        assert_eq!(
            rows[0].items[0].path.as_deref(),
            Some("C:\\Flit\\note.txt")
        );
        assert!(rows[0].items[0].text.is_none());
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn hidden_text_receipts_are_backfilled_and_deleted() {
        let dir = std::env::temp_dir().join(format!("flit-text-backfill-{}", now_ms()));
        let root = dir.join("Flit");
        let inbox = root.join(".flit").join("inbox");
        std::fs::create_dir_all(&inbox).unwrap();
        let receipt = TextReceipt {
            version: 1,
            name: "clipboard.txt".to_string(),
            text: "hello from the inbox".to_string(),
            sender: Some("copper fox".to_string()),
            fingerprint: Some("abc123".to_string()),
            at: 1_700_000_000,
        };
        std::fs::write(
            inbox.join("deadbeef.json"),
            serde_json::to_vec(&receipt).unwrap(),
        )
        .unwrap();
        std::fs::write(inbox.join("broken.json"), b"{ not json").unwrap();
        std::fs::write(inbox.join("working.tmp"), b"{}").unwrap();

        let mut data = Data::load(dir.join("history.json"));
        assert!(data.backfill_received(&root));
        let rows = data.history();
        assert_eq!(rows.len(), 1, "only the valid receipt becomes a row");
        let row = &rows[0];
        assert_eq!(row.direction, Direction::Received);
        assert_eq!(row.peer, "copper fox");
        assert_eq!(row.files, 0);
        assert_eq!(row.bytes, receipt.text.len() as u64);
        assert_eq!(row.paths.len(), 0, "text is never a visible file path");
        assert_eq!(row.at, 1_700_000_000_000);
        assert_eq!(row.items.len(), 1);
        let item = &row.items[0];
        assert_eq!(item.kind, HistoryKind::Text);
        assert_eq!(item.name, "clipboard.txt");
        assert_eq!(item.text.as_deref(), Some(receipt.text.as_str()));
        assert_eq!(item.id, "deadbeef");
        assert!(item.path.is_none());
        assert!(!data.backfill_received(&root), "already in history");

        assert!(data.remove_received_text("deadbeef"));
        assert!(data.history().is_empty());
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn a_mixed_receive_records_text_without_a_visible_path() {
        let dir = std::env::temp_dir().join(format!("flit-mixed-receive-{}", now_ms()));
        let root = dir.join("Flit");
        std::fs::create_dir_all(&root).unwrap();
        let received = Received {
            offer_id: 7,
            alias: Some("copper fox".to_string()),
            fingerprint: Some("abc".to_string()),
            items: vec![
                flit_core::ReceivedItem {
                    id: "photo.jpg".to_string(),
                    name: "photo.jpg".to_string(),
                    saved_as: "photo.jpg".to_string(),
                    bytes: 3,
                    kind: ItemKind::File,
                    text: None,
                    sender: Some("copper fox".to_string()),
                    at: 1_700_000_000,
                },
                flit_core::ReceivedItem {
                    id: "deadbeef".to_string(),
                    name: "message.txt".to_string(),
                    saved_as: "message.txt".to_string(),
                    bytes: 5,
                    kind: ItemKind::Text,
                    text: Some("hello".to_string()),
                    sender: Some("copper fox".to_string()),
                    at: 1_700_000_001,
                },
            ],
        };
        let mut data = Data::load(dir.join("history.json"));
        let entry = data.record_received(&root, received);
        assert_eq!(entry.files, 1, "only the file counts as a visible file");
        assert_eq!(entry.bytes, 8);
        assert_eq!(entry.paths, vec![root.join("photo.jpg").to_string_lossy().into_owned()]);
        assert_eq!(entry.items.len(), 2);
        let text = entry
            .items
            .iter()
            .find(|item| item.kind == HistoryKind::Text)
            .unwrap();
        assert_eq!(text.path, None);
        assert_eq!(text.id, "deadbeef");
        assert_eq!(text.at, 1_700_000_001_000);

        // Deleting the received file leaves the text item in the mixed row.
        let original = root.join("photo.jpg");
        let canonical = original.clone();
        assert!(data.remove_received_file(&original, &canonical));
        let rows = data.history();
        assert_eq!(rows.len(), 1);
        assert_eq!(rows[0].files, 0);
        assert_eq!(rows[0].paths.len(), 0);
        assert_eq!(rows[0].items.len(), 1);
        assert_eq!(rows[0].items[0].kind, HistoryKind::Text);
        assert!(data.remove_received_text("deadbeef"));
        assert!(data.history().is_empty());
        std::fs::remove_dir_all(&dir).ok();
    }
}
