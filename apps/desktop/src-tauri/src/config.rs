//! What this computer prefers, and what it consents to.
//!
//! Two files, because security and preference do not belong in one parse:
//! `settings.json` holds the choices a person can change back, and `policy.json`
//! holds who may send without asking. A file that cannot be read never grants
//! trust: settings fall back to today's defaults, and a broken policy is moved
//! aside and starts ask-first.
//!
//! Device records are keyed by fingerprint and nothing else. A name is a claim
//! and an address is a location; neither survives a changed key as the same
//! device.

use std::{
    io::ErrorKind,
    path::{Path, PathBuf},
};

use flit_api::{DISCOVERY_PORT, DeviceType};
use serde::{Deserialize, Serialize};

/// The shape `settings.json` is written in.
pub const SETTINGS_VERSION: u32 = 1;

/// The shape `policy.json` is written in. Version 1 was `consent.json`.
pub const POLICY_VERSION: u32 = 2;

/// What this computer prefers.
///
/// Missing fields take today's defaults, so an upgrade changes nothing. The
/// version is written for the next migration, not read as a gate: an older file
/// with fewer fields is simply a file with defaults.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Settings {
    pub version: u32,
    /// Device class this machine announces.
    pub device_type: DeviceType,
    /// Where received files land. `None` means the engine's own default.
    pub receive_dir: Option<PathBuf>,
    /// TCP port the receiver binds.
    pub control_port: u16,
    /// UDP port discovery binds.
    pub discovery_port: u16,
    /// Whether to announce and listen for announces.
    pub discovery: bool,
    /// Whether an arrival may raise an operating-system notification.
    pub notifications: bool,
    /// Whether Flit starts with the desktop.
    pub autostart: bool,
    /// Whether closing the window hides it to the tray instead of quitting.
    /// On by default: a receive app that stops listening when its window is
    /// dismissed would miss transfers. Turning it off makes the close button
    /// quit.
    pub keep_running: bool,
    /// Whether to check for updates. On by default, and the one preference
    /// here that reaches the network; Preferences can turn it off.
    pub updates: bool,
}

impl Default for Settings {
    fn default() -> Self {
        let engine = flit_core::EngineConfig::default();
        Self {
            version: SETTINGS_VERSION,
            device_type: engine.device_type,
            receive_dir: None,
            control_port: engine.bind.port(),
            discovery_port: DISCOVERY_PORT,
            discovery: true,
            notifications: true,
            autostart: false,
            keep_running: true,
            updates: true,
        }
    }
}

impl Settings {
    /// Read the settings, or start with today's defaults.
    ///
    /// A file that cannot be read is moved aside rather than overwritten: the
    /// next save should not destroy the evidence of what went wrong.
    pub fn load(path: &Path) -> Self {
        match std::fs::read(path) {
            Ok(bytes) => serde_json::from_slice(&bytes).unwrap_or_else(|err| {
                log::warn!("settings at {} could not be read: {err}", path.display());
                move_aside(path, "json.bad");
                Self::default()
            }),
            Err(err) if err.kind() == ErrorKind::NotFound => Self::default(),
            Err(err) => {
                log::warn!("settings at {} could not be read: {err}", path.display());
                Self::default()
            }
        }
    }

    /// Choose where received files land.
    ///
    /// Proved writable before it is stored. A folder that cannot be written to
    /// would fail on the next receive, after the sender was already told yes;
    /// refusing here keeps that sentence out of a transfer.
    pub fn set_receive_dir(&mut self, path: &Path) -> Result<PathBuf, String> {
        if !path.is_absolute() {
            return Err("Choose a folder with its full path.".to_string());
        }
        writable_dir(path)?;
        self.receive_dir = Some(path.to_path_buf());
        Ok(path.to_path_buf())
    }
}

/// Write the settings beside the identity, atomically.
pub fn save_settings(path: &Path, settings: &Settings) {
    if let Err(err) = write_json(path, settings) {
        log::warn!("settings at {} could not be written: {err}", path.display());
    }
}

/// Who may send without asking, and which devices this computer remembers.
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Policy {
    pub version: u32,
    /// Accept every offer without asking.
    pub auto_accept: bool,
    /// One record per key, sorted by fingerprint.
    pub devices: Vec<DeviceRecord>,
}

/// One device this computer has met, keyed by the key it proved.
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct DeviceRecord {
    /// The key. This is the identity; nothing else in the record grants access.
    pub fingerprint: String,
    /// The last name the device claimed, kept so an offline pin is recognisable.
    pub alias: String,
    /// The last address it answered on, for sending without discovery.
    pub last_addr: String,
    /// Show it first and keep it when it is not on the network.
    pub pinned: bool,
    /// Accept its offers without asking.
    pub trusted: bool,
}

impl Policy {
    /// Read `policy.json`, upgrading `consent.json` the first time.
    ///
    /// A bad file is moved to `policy.json.bad` and the policy starts
    /// ask-first. Trust is never inferred from a file that would not parse.
    pub fn load(policy_path: &Path, legacy_path: &Path) -> Self {
        match std::fs::read(policy_path) {
            Ok(bytes) => match parse(&bytes) {
                Ok((policy, upgraded)) => {
                    if upgraded {
                        save_policy(policy_path, &policy);
                    }
                    policy
                }
                Err(err) => {
                    log::warn!(
                        "policy at {} could not be read: {err}",
                        policy_path.display()
                    );
                    move_aside(policy_path, "json.bad");
                    Self::default()
                }
            },
            Err(err) if err.kind() == ErrorKind::NotFound => {
                Self::migrate_legacy(legacy_path, policy_path)
            }
            Err(err) => {
                log::warn!(
                    "policy at {} could not be read: {err}",
                    policy_path.display()
                );
                Self::default()
            }
        }
    }

    /// The old `consent.json`, moved into the new file once.
    fn migrate_legacy(legacy_path: &Path, policy_path: &Path) -> Self {
        let Ok(bytes) = std::fs::read(legacy_path) else {
            return Self::default();
        };
        let policy = match parse(&bytes) {
            Ok((policy, _)) => policy,
            Err(err) => {
                log::warn!(
                    "consent policy at {} could not be read: {err}",
                    legacy_path.display()
                );
                move_aside(legacy_path, "json.bad");
                return Self::default();
            }
        };
        save_policy(policy_path, &policy);
        // The new file is the one that matters from here. The old one is kept
        // as evidence under a name nothing reads.
        let done = legacy_path.with_extension("json.migrated");
        let _ = std::fs::remove_file(&done);
        if let Err(err) = std::fs::rename(legacy_path, &done) {
            log::warn!(
                "the old policy at {} could not be moved aside: {err}",
                legacy_path.display()
            );
        }
        policy
    }

    /// Fingerprints accepted on their own, sorted.
    pub fn trusted(&self) -> Vec<String> {
        self.devices
            .iter()
            .filter(|record| record.trusted)
            .map(|record| record.fingerprint.clone())
            .collect()
    }

    /// The record for a key, if this computer has met it.
    pub fn record(&self, fingerprint: &str) -> Option<&DeviceRecord> {
        let fingerprint = clean(fingerprint);
        self.devices
            .iter()
            .find(|record| record.fingerprint == fingerprint)
    }

    /// Add or update a record, returning it for the caller to change.
    pub fn record_mut(&mut self, fingerprint: &str) -> Option<&mut DeviceRecord> {
        let fingerprint = clean(fingerprint);
        self.devices
            .iter_mut()
            .find(|record| record.fingerprint == fingerprint)
    }

    /// Mark a key trusted, learning everything the caller knows about it.
    pub fn trust(&mut self, fingerprint: &str, alias: &str, addr: &str) {
        self.set_trusted(fingerprint, true, alias, addr);
    }

    /// Trust or stop trusting a key. Returns whether anything changed.
    ///
    /// Trust is created here and nowhere else, always against a fingerprint. A
    /// record with a different key is a different device, so a pin never
    /// follows a key that changed.
    pub fn set_trusted(
        &mut self,
        fingerprint: &str,
        trusted: bool,
        alias: &str,
        addr: &str,
    ) -> bool {
        let fingerprint = clean(fingerprint);
        if fingerprint.is_empty() {
            return false;
        }
        if let Some(record) = self.record_mut(&fingerprint) {
            remember(record, alias, addr);
            if record.trusted == trusted {
                return false;
            }
            record.trusted = trusted;
            return true;
        }
        if !trusted {
            return false;
        }
        let mut record = DeviceRecord {
            fingerprint,
            trusted: true,
            ..DeviceRecord::default()
        };
        remember(&mut record, alias, addr);
        self.devices.push(record);
        self.sort();
        true
    }

    /// Stop trusting a key. Returns whether it was trusted.
    ///
    /// The record stays, because a pin or the last address may still be worth
    /// keeping. Forgetting a device outright is a different act.
    pub fn forget(&mut self, fingerprint: &str) -> bool {
        self.set_trusted(fingerprint, false, "", "")
    }

    /// Pin or unpin a key. Returns whether anything changed.
    pub fn set_pinned(&mut self, fingerprint: &str, pinned: bool, alias: &str, addr: &str) -> bool {
        let fingerprint = clean(fingerprint);
        if fingerprint.is_empty() {
            return false;
        }
        if let Some(record) = self.record_mut(&fingerprint) {
            remember(record, alias, addr);
            if record.pinned == pinned {
                return false;
            }
            record.pinned = pinned;
            return true;
        }
        if !pinned {
            return false;
        }
        let mut record = DeviceRecord {
            fingerprint,
            pinned: true,
            ..DeviceRecord::default()
        };
        remember(&mut record, alias, addr);
        self.devices.push(record);
        self.sort();
        true
    }

    /// Remove a record that neither pins nor trusts the device.
    ///
    /// A pinned or trusted device is not forgettable in one click: the person
    /// has to unpin and untrust first. That keeps "forget" from quietly undoing
    /// a decision that still has a switch on screen.
    pub fn forget_device(&mut self, fingerprint: &str) -> bool {
        let fingerprint = clean(fingerprint);
        let Some(index) = self.devices.iter().position(|record| {
            record.fingerprint == fingerprint && !record.pinned && !record.trusted
        }) else {
            return false;
        };
        self.devices.remove(index);
        true
    }

    /// Learn the current name and address of a known device.
    ///
    /// Returns whether anything changed, so an announce that repeats itself
    /// every couple of seconds does not write the file every time.
    pub fn note(&mut self, fingerprint: &str, alias: &str, addr: &str) -> bool {
        let Some(record) = self.record_mut(fingerprint) else {
            return false;
        };
        let alias = alias.trim();
        let addr = addr.trim();
        let mut changed = false;
        if !alias.is_empty() && record.alias != alias {
            record.alias = alias.to_string();
            changed = true;
        }
        if !addr.is_empty() && record.last_addr != addr {
            record.last_addr = addr.to_string();
            changed = true;
        }
        changed
    }

    fn sort(&mut self) {
        self.devices
            .sort_by(|left, right| left.fingerprint.cmp(&right.fingerprint));
    }

    /// Lowercase keys, drop empties, merge duplicates, stamp the version.
    fn normalise(mut self) -> Self {
        let mut out: Vec<DeviceRecord> = Vec::with_capacity(self.devices.len());
        for mut record in self.devices.drain(..) {
            record.fingerprint = clean(&record.fingerprint);
            if record.fingerprint.is_empty() {
                continue;
            }
            record.alias = record.alias.trim().to_string();
            record.last_addr = record.last_addr.trim().to_string();
            match out
                .iter_mut()
                .find(|known| known.fingerprint == record.fingerprint)
            {
                Some(known) => {
                    known.pinned |= record.pinned;
                    known.trusted |= record.trusted;
                    if known.alias.is_empty() {
                        known.alias = record.alias;
                    }
                    if known.last_addr.is_empty() {
                        known.last_addr = record.last_addr;
                    }
                }
                None => out.push(record),
            }
        }
        out.sort_by(|left, right| left.fingerprint.cmp(&right.fingerprint));
        self.devices = out;
        self.version = POLICY_VERSION;
        self
    }
}

/// Read either shape. The bool says whether the file should be written back.
fn parse(bytes: &[u8]) -> Result<(Policy, bool), serde_json::Error> {
    let value: serde_json::Value = serde_json::from_slice(bytes)?;
    let legacy = value.get("trusted").is_some() && value.get("devices").is_none();
    if legacy {
        #[derive(Deserialize, Default)]
        #[serde(rename_all = "camelCase", default)]
        struct V1 {
            auto_accept: bool,
            trusted: Vec<String>,
        }
        let old: V1 = serde_json::from_value(value)?;
        let mut policy = Policy {
            auto_accept: old.auto_accept,
            ..Policy::default()
        };
        for fingerprint in old.trusted {
            let fingerprint = clean(&fingerprint);
            if fingerprint.is_empty() {
                continue;
            }
            if policy.record(&fingerprint).is_some() {
                continue;
            }
            policy.devices.push(DeviceRecord {
                fingerprint,
                trusted: true,
                ..DeviceRecord::default()
            });
        }
        return Ok((policy.normalise(), true));
    }

    let policy: Policy = serde_json::from_value(value)?;
    let upgraded = policy.version < POLICY_VERSION;
    Ok((policy.normalise(), upgraded))
}

/// Write the policy beside the identity, atomically.
pub fn save_policy(path: &Path, policy: &Policy) {
    if let Err(err) = write_json(path, policy) {
        log::warn!("policy at {} could not be written: {err}", path.display());
    }
}

/// Write JSON through a temporary, so a crash cannot leave half a file.
fn write_json<T: Serialize>(path: &Path, value: &T) -> std::io::Result<()> {
    let body = serde_json::to_vec_pretty(value)
        .map_err(|err| std::io::Error::new(std::io::ErrorKind::InvalidData, err))?;
    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)?;
    }
    let temporary = path.with_extension("json.tmp");
    std::fs::write(&temporary, body)?;
    std::fs::rename(&temporary, path)
}

/// Move a file that would not parse out of the way.
///
/// The name is fixed rather than timestamped: the first broken file is the one
/// worth reading, and a directory full of them is not.
fn move_aside(path: &Path, extension: &str) {
    let bad = path.with_extension(extension);
    let _ = std::fs::remove_file(&bad);
    if let Err(err) = std::fs::rename(path, &bad) {
        log::warn!(
            "the file at {} could not be moved aside: {err}",
            path.display()
        );
    }
}

/// Make and prove a directory can be written to.
fn writable_dir(path: &Path) -> Result<(), String> {
    std::fs::create_dir_all(path)
        .map_err(|err| format!("{} could not be created: {err}", path.display()))?;
    if !path.is_dir() {
        return Err(format!("{} is not a folder.", path.display()));
    }
    let probe = path.join(".flit-write-test");
    std::fs::write(&probe, b"flit")
        .map_err(|err| format!("{} cannot be written to: {err}", path.display()))?;
    let _ = std::fs::remove_file(&probe);
    Ok(())
}

/// Trim and lowercase a fingerprint, the one spelling trust is stored under.
fn clean(fingerprint: &str) -> String {
    fingerprint.trim().to_ascii_lowercase()
}

/// Take the name and address a record does not have yet.
fn remember(record: &mut DeviceRecord, alias: &str, addr: &str) {
    let alias = alias.trim();
    let addr = addr.trim();
    if !alias.is_empty() {
        record.alias = alias.to_string();
    }
    if !addr.is_empty() {
        record.last_addr = addr.to_string();
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn temp_dir(label: &str) -> PathBuf {
        let stamp = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|elapsed| elapsed.as_nanos())
            .unwrap_or(0);
        let dir = std::env::temp_dir().join(format!("flit-config-{label}-{stamp}"));
        std::fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn a_v1_policy_keeps_its_trust() {
        let dir = temp_dir("v1");
        let policy_path = dir.join("policy.json");
        let legacy_path = dir.join("consent.json");
        std::fs::write(
            &policy_path,
            br#"{"autoAccept":true,"trusted":["AA","bb","aa",""]}"#,
        )
        .unwrap();

        let policy = Policy::load(&policy_path, &legacy_path);

        assert!(policy.auto_accept);
        assert_eq!(policy.version, POLICY_VERSION);
        assert_eq!(policy.trusted(), vec!["aa".to_string(), "bb".to_string()]);

        // The upgraded file is what the next start reads, and it still trusts.
        let reread = Policy::load(&policy_path, &legacy_path);
        assert_eq!(reread.trusted(), policy.trusted());
        let written: serde_json::Value =
            serde_json::from_slice(&std::fs::read(&policy_path).unwrap()).unwrap();
        assert_eq!(written["version"], POLICY_VERSION);
        assert!(written["devices"].is_array());
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn consent_json_migrates_once() {
        let dir = temp_dir("consent");
        let policy_path = dir.join("policy.json");
        let legacy_path = dir.join("consent.json");
        std::fs::write(&legacy_path, br#"{"autoAccept":false,"trusted":["3f9a"]}"#).unwrap();

        let policy = Policy::load(&policy_path, &legacy_path);

        assert_eq!(policy.trusted(), vec!["3f9a".to_string()]);
        assert!(policy_path.exists());
        assert!(!legacy_path.exists());
        assert!(dir.join("consent.json.migrated").exists());

        // A second start reads the new file and does not migrate again.
        let reread = Policy::load(&policy_path, &legacy_path);
        assert_eq!(reread.trusted(), vec!["3f9a".to_string()]);
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn a_broken_policy_is_moved_aside_and_asks_first() {
        let dir = temp_dir("bad-policy");
        let policy_path = dir.join("policy.json");
        let legacy_path = dir.join("consent.json");
        std::fs::write(&policy_path, b"{ not json").unwrap();

        let policy = Policy::load(&policy_path, &legacy_path);

        assert!(policy.trusted().is_empty());
        assert!(!policy.auto_accept);
        assert!(!policy_path.exists());
        assert!(dir.join("policy.json.bad").exists());
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn a_broken_settings_file_takes_defaults() {
        let dir = temp_dir("bad-settings");
        let path = dir.join("settings.json");
        std::fs::write(&path, b"nonsense").unwrap();

        let settings = Settings::load(&path);

        assert_eq!(settings, Settings::default());
        assert!(!path.exists());
        assert!(dir.join("settings.json.bad").exists());
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn missing_settings_fields_keep_today_defaults() {
        let dir = temp_dir("partial-settings");
        let path = dir.join("settings.json");
        std::fs::write(&path, br#"{"deviceType":"laptop"}"#).unwrap();

        let settings = Settings::load(&path);

        assert_eq!(settings.device_type, DeviceType::Laptop);
        assert_eq!(settings.control_port, Settings::default().control_port);
        assert_eq!(settings.discovery_port, DISCOVERY_PORT);
        assert!(settings.discovery);
        // A file written before the check was on gains the new default rather
        // than inheriting an off switch nobody set.
        assert!(settings.updates);
        assert_eq!(settings.receive_dir, None);
        assert_eq!(settings.version, SETTINGS_VERSION);
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn settings_round_trip_without_loss() {
        let dir = temp_dir("round-trip");
        let path = dir.join("settings.json");
        let folder = dir.join("Received");
        let mut settings = Settings {
            device_type: DeviceType::Tablet,
            control_port: 49_999,
            discovery_port: 49_998,
            discovery: false,
            ..Settings::default()
        };
        settings.set_receive_dir(&folder).unwrap();

        save_settings(&path, &settings);
        let reread = Settings::load(&path);

        assert_eq!(reread, settings);
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn a_receive_folder_is_proved_writable() {
        let dir = temp_dir("receive");
        let folder = dir.join("Incoming");
        let mut settings = Settings::default();

        let chosen = settings.set_receive_dir(&folder).unwrap();

        assert_eq!(chosen, folder);
        assert!(folder.is_dir());
        assert!(!folder.join(".flit-write-test").exists());
        assert_eq!(settings.receive_dir.as_deref(), Some(folder.as_path()));
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn a_file_is_not_a_receive_folder() {
        let dir = temp_dir("not-folder");
        let file = dir.join("notes.txt");
        std::fs::write(&file, b"not a folder").unwrap();
        let mut settings = Settings::default();

        assert!(settings.set_receive_dir(&file).is_err());
        assert_eq!(settings.receive_dir, None);
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn a_v2_policy_round_trips_every_field() {
        let dir = temp_dir("v2");
        let path = dir.join("policy.json");
        let mut policy = Policy {
            version: POLICY_VERSION,
            auto_accept: false,
            ..Policy::default()
        };
        policy.trust("AA", "  copper fox ", "192.168.1.24:47821");
        if let Some(record) = policy.record_mut("aa") {
            record.pinned = true;
        }
        save_policy(&path, &policy);

        let reread = Policy::load(&path, &dir.join("consent.json"));

        let record = reread.record("aa").unwrap();
        assert_eq!(record.alias, "copper fox");
        assert_eq!(record.last_addr, "192.168.1.24:47821");
        assert!(record.pinned);
        assert!(record.trusted);
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn forgetting_a_key_keeps_its_pin() {
        let mut policy = Policy::default();
        policy.trust("aa", "copper fox", "192.168.1.24:47821");
        if let Some(record) = policy.record_mut("aa") {
            record.pinned = true;
        }

        assert!(policy.forget("AA"));
        assert!(!policy.forget("aa"));

        let record = policy.record("aa").unwrap();
        assert!(!record.trusted);
        assert!(record.pinned);
        assert_eq!(record.alias, "copper fox");
    }

    #[test]
    fn a_repeated_announce_writes_nothing() {
        let mut policy = Policy::default();
        policy.trust("aa", "copper fox", "192.168.1.24:47821");

        assert!(!policy.note("aa", "copper fox", "192.168.1.24:47821"));
        assert!(policy.note("aa", "silk otter", "192.168.1.31:47821"));
        assert_eq!(policy.record("aa").unwrap().alias, "silk otter");
        assert!(!policy.note("bb", "unknown", "192.168.1.40:47821"));
    }

    #[test]
    fn a_pin_survives_a_reload_and_keeps_its_key() {
        let dir = temp_dir("pin");
        let path = dir.join("policy.json");
        let mut policy = Policy::default();

        assert!(policy.set_pinned("AA", true, "copper fox", "192.168.1.24:47821"));
        // Repeating the same pin changes nothing, so no write is needed.
        assert!(!policy.set_pinned("aa", true, "copper fox", "192.168.1.24:47821"));
        save_policy(&path, &policy);

        let reread = Policy::load(&path, &dir.join("consent.json"));
        let record = reread.record("aa").unwrap();
        assert!(record.pinned);
        assert!(!record.trusted);
        assert_eq!(record.alias, "copper fox");
        assert_eq!(record.last_addr, "192.168.1.24:47821");
        std::fs::remove_dir_all(&dir).ok();
    }

    #[test]
    fn a_changed_key_is_a_different_device() {
        let mut policy = Policy::default();
        policy.trust("aa", "copper fox", "192.168.1.24:47821");

        // The same name and address arriving under a new key is a new record,
        // not an update of the trusted one.
        policy.set_pinned("bb", true, "copper fox", "192.168.1.24:47821");

        assert_eq!(policy.devices.len(), 2);
        assert_eq!(policy.trusted(), vec!["aa".to_string()]);
        let fresh = policy.record("bb").unwrap();
        assert!(fresh.pinned);
        assert!(!fresh.trusted);
    }

    #[test]
    fn a_pinned_device_is_not_forgotten_in_one_click() {
        let mut policy = Policy::default();
        policy.set_pinned("aa", true, "copper fox", "192.168.1.24:47821");

        assert!(!policy.forget_device("aa"));
        assert!(policy.record("aa").is_some());

        policy.set_pinned("aa", false, "", "");
        // The record still remembers the name and address after unpinning.
        assert_eq!(policy.record("aa").unwrap().alias, "copper fox");
        assert!(policy.forget_device("aa"));
        assert!(policy.record("aa").is_none());
    }
}
