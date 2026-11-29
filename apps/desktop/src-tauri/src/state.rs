//! The shell's own state: the engine, the sends in flight, and the history.
//!
//! The engine already owns the network. What it does not own is the *story*: a
//! send row needs the name of the device it went to, and a history row needs
//! the paths the user actually chose (a folder, not its 400 files) so it can
//! be sent again. That context lives here, in one map keyed by transfer id, and
//! is written to disk the moment a send ends.

use std::{
    collections::HashMap,
    net::SocketAddr,
    path::PathBuf,
    sync::{Arc, Mutex, MutexGuard},
};

use flit_api::{DeviceType, ItemKind};
use flit_core::{Engine, EngineConfig, Event, OfferId, OfferOutcome, PeerView};
use tauri::{AppHandle, Emitter};
use tokio::sync::broadcast::error::RecvError;

use crate::{
    config::{Policy, Settings, save_policy, save_settings},
    dto::{Device, HistoryEntry, Item, Offered},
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
            offers: Mutex::new(HashMap::new()),
        });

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
        if answered {
            if let Some(fingerprint) = pending.fingerprint.filter(|_| trusting) {
                self.trust(&fingerprint, &pending.alias);
            }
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
                self.data().begin(id, files, peer, known.as_ref());
                if let Some(view) = known.as_ref() {
                    self.note_peer(view);
                }
                Some(EngineEvent::TransferStarted {
                    id,
                    label,
                    files,
                    bytes,
                    peer: peer.to_string(),
                })
            }
            Event::TransferProgress {
                id,
                sent,
                total,
                files_done,
                files_total,
            } => Some(EngineEvent::TransferProgress {
                id: id.as_u64(),
                sent,
                total,
                files_done,
                files_total,
            }),
            Event::TransferFinished { id, items } => {
                let id = id.as_u64();
                let items: Vec<Item> = items.iter().map(Item::from).collect();
                self.data().close(
                    id,
                    Ending::Finished {
                        items: items.clone(),
                    },
                );
                Some(EngineEvent::TransferFinished { id, items })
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
        }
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

        let (files, bytes, ok, error) = match ending {
            Ending::Finished { items } => (
                items.len(),
                items.iter().map(|item| item.bytes).sum(),
                items.iter().all(|item| item.error.is_none()),
                items.iter().find_map(|item| item.error.clone()),
            ),
            Ending::Failed(reason) => (send.files, 0, false, Some(reason)),
            Ending::Cancelled => (
                send.files,
                0,
                false,
                Some("Cancelled before it finished.".to_string()),
            ),
        };

        self.history.insert(
            0,
            HistoryEntry {
                at: send.at,
                peer: send.alias,
                fingerprint: send.fingerprint,
                addr: send.addr.to_string(),
                files,
                bytes,
                ms: now_ms().saturating_sub(send.at),
                ok,
                error,
                paths: send.paths,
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
        if let Some(parent) = self.history_path.parent() {
            if let Err(err) = std::fs::create_dir_all(parent) {
                log::warn!(
                    "history folder {} could not be created: {err}",
                    parent.display()
                );
                return;
            }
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

/// Forward engine events to the window until the engine is dropped.
fn pump(inner: Arc<Inner>, app: AppHandle) {
    tauri::async_runtime::spawn(async move {
        let mut events = inner.engine.subscribe();
        loop {
            match events.recv().await {
                Ok(event) => {
                    if let Some(ready) = inner.observe(event).await {
                        // A question with no window in front is a question
                        // nobody answers, and an unanswered offer becomes a
                        // decline when it times out. Bring the window back for
                        // the one event that is waiting on a person; an offer
                        // the policy settled on its own never asks, so this
                        // does not interrupt anything.
                        if matches!(&ready, EngineEvent::IncomingOffer { .. }) {
                            crate::tray::reveal(&app);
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
}
