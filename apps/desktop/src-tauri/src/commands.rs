//! What the window may ask the shell to do.
//!
//! These are the whole surface. Each one is a verb a person would recognise —
//! "what is my status", "who is nearby", "send these files" — and none of them
//! exposes a socket, a manifest or a session. The engine decides how; this
//! module only translates and records.

use std::{
    net::{IpAddr, SocketAddr},
    path::{Path, PathBuf},
    process::Command,
    time::Duration,
};

use base64::{Engine as _, engine::general_purpose::STANDARD};
use flit_api::MULTICAST_GROUP;
use flit_core::{DiscoveryState, collect_targets};
use if_addrs::IfAddr;
use tauri::{AppHandle, Emitter, State};
use tauri_plugin_dialog::DialogExt;
use tauri_plugin_opener::OpenerExt;
use tauri_plugin_updater::UpdaterExt;
use tokio::{net::TcpStream, time::timeout};

use crate::{
    config::Settings,
    dto::{
        Applied, Check, Device, Discovery, Doctor, HistoryEntry, MediaPayload, NetInterface, Peer,
        SetFolder, ShareInfo, Status, TrayEntry, UpdateInfo, UpdateProgress,
    },
    state::Shell,
};

/// Where a download's progress is reported.
///
/// Separate from the engine channel because it is about this window's update
/// row, not about a transfer.
pub const UPDATE_PROGRESS: &str = "flit://update-progress";

/// This device: the name, the fingerprint, and where it is listening.
#[tauri::command]
pub async fn status(shell: State<'_, Shell>) -> Result<Status, String> {
    let engine = &shell.inner.engine;
    let info = engine.info();
    let fingerprint = info.fingerprint.clone();

    Ok(Status {
        alias: info.alias.clone(),
        fingerprint,
        addr: reachable(engine.addr()),
        root: engine.root().to_string_lossy().into_owned(),
        proto: info.proto,
        version: info.version.clone(),
        discovery: Discovery::from(engine.discovery()),
    })
}

/// Show the receive folder in the system file manager.
///
/// "Where did my file go?" is the first question a received file raises, and
/// answering it by naming a path in a toast only works if the person can get
/// there. The path comes from the engine, never from the window, so this opens
/// one fixed directory rather than an arbitrary one.
#[tauri::command]
pub fn open_receive_folder(shell: State<'_, Shell>) -> Result<(), String> {
    let root = shell.inner.engine.root().to_path_buf();
    // The engine creates the folder when the first file lands. Opening a path
    // that does not exist yet is an error dialog on every platform, so make it.
    std::fs::create_dir_all(&root).map_err(|err| err.to_string())?;
    launch(&root).map_err(|err| format!("could not open {}: {err}", root.display()))
}

/// Hand a directory to the desktop's own file manager.
#[cfg(target_os = "windows")]
fn launch(path: &Path) -> std::io::Result<()> {
    // `explorer` returns a non-zero status even when it succeeds, so the child
    // is left to run on its own and only a failure to start is reported.
    Command::new("explorer").arg(path).spawn().map(|_| ())
}

#[cfg(target_os = "macos")]
fn launch(path: &Path) -> std::io::Result<()> {
    Command::new("open").arg(path).spawn().map(|_| ())
}

#[cfg(all(unix, not(target_os = "macos")))]
fn launch(path: &Path) -> std::io::Result<()> {
    Command::new("xdg-open").arg(path).spawn().map(|_| ())
}

/// Change the name other devices see.
///
/// The announce carries whatever name the receiver had when it started, so the
/// new one is written to disk and the shell restarts: someone who renamed their
/// device expects the other screen to say the new name now, not after the next
/// reboot.
#[tauri::command]
pub async fn rename(app: AppHandle, name: String) -> Result<String, String> {
    let store = flit_crypto::IdentityFile::default_path().map_err(|err| err.to_string())?;
    let saved = flit_crypto::NameFile::beside(&store)
        .save(&name)
        .map_err(|err| err.to_string())?;

    tauri::async_runtime::spawn(async move {
        tokio::time::sleep(Duration::from_millis(600)).await;
        app.restart();
    });

    Ok(saved)
}

/// The settings this computer has stored.
#[tauri::command]
pub fn settings(shell: State<'_, Shell>) -> Settings {
    shell.inner.settings()
}

/// Choose where received files land.
///
/// The engine's root is fixed when the receiver starts, so the folder is saved
/// first and the shell restarts after a beat. Picking the folder already in use
/// is a no-op: a restart that changes nothing is just an interruption.
#[tauri::command]
pub async fn set_receive_folder(
    app: AppHandle,
    shell: State<'_, Shell>,
    path: String,
) -> Result<SetFolder, String> {
    if path.trim().is_empty() {
        return Err("Choose a folder first.".to_string());
    }
    let chosen = shell.inner.save_receive_dir(PathBuf::from(path))?;
    let current = shell.inner.engine.root().to_path_buf();
    let restarting = !same_folder(&chosen, &current);
    if restarting {
        restart_after(app);
    }
    Ok(SetFolder {
        path: chosen.to_string_lossy().into_owned(),
        restarting,
    })
}

/// Restart once the window has had a beat to say so.
///
/// Every setting the engine reads at start is stored first and applied here.
/// There is no half-applied state: the file is the truth on the next start, and
/// this run keeps the old listener until it restarts.
fn restart_after(app: AppHandle) {
    tauri::async_runtime::spawn(async move {
        tokio::time::sleep(Duration::from_millis(900)).await;
        app.restart();
    });
}

/// Change the device class this machine announces.
#[tauri::command]
pub async fn set_device_type(
    app: AppHandle,
    shell: State<'_, Shell>,
    kind: String,
) -> Result<Applied, String> {
    let kind = match kind.as_str() {
        "phone" => flit_api::DeviceType::Phone,
        "tablet" => flit_api::DeviceType::Tablet,
        "laptop" => flit_api::DeviceType::Laptop,
        "desktop" => flit_api::DeviceType::Desktop,
        other => return Err(format!("{other} is not a device type Flit can announce.")),
    };
    shell.inner.set_device_type(kind);
    restart_after(app);
    Ok(Applied { restarting: true })
}

/// Turn discovery on or off.
#[tauri::command]
pub async fn set_discovery(
    app: AppHandle,
    shell: State<'_, Shell>,
    enabled: bool,
) -> Result<Applied, String> {
    shell.inner.set_discovery(enabled);
    restart_after(app);
    Ok(Applied { restarting: true })
}

/// Save both ports.
///
/// They are one form because they are one restart: saving the control port and
/// then the discovery port would restart twice for a single decision.
#[tauri::command]
pub async fn set_ports(
    app: AppHandle,
    shell: State<'_, Shell>,
    control: u16,
    discovery: u16,
) -> Result<Applied, String> {
    if control == 0 || discovery == 0 {
        return Err("A port must be between 1 and 65535.".to_string());
    }
    if control == flit_api::BROWSER_PORT || discovery == flit_api::BROWSER_PORT {
        return Err(format!(
            "{} is kept for browser shares. Choose another port.",
            flit_api::BROWSER_PORT
        ));
    }
    shell.inner.set_ports(control, discovery);
    restart_after(app);
    Ok(Applied { restarting: true })
}

/// Every device worth showing: remembered ones, then live peers.
#[tauri::command]
pub async fn devices(shell: State<'_, Shell>) -> Result<Vec<Device>, String> {
    Ok(shell.inner.devices().await)
}

/// Pin or unpin a device.
#[tauri::command]
pub fn pin_device(
    shell: State<'_, Shell>,
    fingerprint: String,
    alias: String,
    addr: String,
    pinned: bool,
) -> Result<(), String> {
    shell.inner.set_pinned(&fingerprint, &alias, &addr, pinned);
    Ok(())
}

/// Trust or stop trusting a device's key.
#[tauri::command]
pub fn trust_device(
    shell: State<'_, Shell>,
    fingerprint: String,
    alias: String,
    addr: String,
    trusted: bool,
) -> Result<(), String> {
    shell
        .inner
        .set_trusted(&fingerprint, &alias, &addr, trusted);
    Ok(())
}

/// Remove a device this computer no longer remembers.
#[tauri::command]
pub fn forget_device(shell: State<'_, Shell>, fingerprint: String) -> Result<(), String> {
    shell.inner.forget_device(&fingerprint)
}

/// Devices visible right now.
#[tauri::command]
pub async fn peers(shell: State<'_, Shell>) -> Result<Vec<Peer>, String> {
    Ok(shell
        .inner
        .engine
        .peers()
        .await
        .iter()
        .map(Peer::from)
        .collect())
}

/// Scan the local subnets once and return everyone who answered.
///
/// The fallback for a network that filters multicast. It can take as long as
/// the scan budget, so the window calls it on launch with nobody listed and
/// when a person asks to look again, not on a poll.
#[tauri::command]
pub async fn look_around(shell: State<'_, Shell>) -> Result<Vec<Peer>, String> {
    shell.inner.engine.look_around().await;
    Ok(shell
        .inner
        .engine
        .peers()
        .await
        .iter()
        .map(Peer::from)
        .collect())
}

/// Past sends, newest first.
#[tauri::command]
pub async fn history(shell: State<'_, Shell>) -> Result<Vec<HistoryEntry>, String> {
    Ok(shell.inner.data().history())
}

/// Forget every history row. The files themselves are untouched.
///
/// Kept apart from deleting files on purpose: a history is a convenience, and
/// a person clearing it does not mean "delete what I received".
#[tauri::command]
pub fn clear_history(shell: State<'_, Shell>) {
    shell.inner.clear_history();
}

/// Open a received file in whatever the desktop uses for it.
#[tauri::command]
pub fn open_path(app: AppHandle, shell: State<'_, Shell>, path: String) -> Result<(), String> {
    let path = inside_receive_folder(&shell, &path)?;
    app.opener()
        .open_path(path.to_string_lossy(), None::<&str>)
        .map_err(|err| format!("could not open {}: {err}", path.display()))
}

/// Open one of the project's GitHub pages in the default browser.
///
/// Only URLs under the project's GitHub repository are accepted, so the
/// webview cannot turn this into a way to launch arbitrary links. The
/// frontend builds `issues/new?...` links from this prefix.
#[tauri::command]
pub fn open_url(app: AppHandle, url: String) -> Result<(), String> {
    const REPO: &str = "https://github.com/rudra-th/Flit";
    let allowed = url == REPO
        || url
            .strip_prefix(REPO)
            .is_some_and(|rest| rest.starts_with('/') || rest.starts_with('?'));
    if !allowed {
        return Err("refusing to open a link outside the project".to_string());
    }
    app.opener()
        .open_url(url, None::<&str>)
        .map_err(|err| format!("could not open the link: {err}"))
}

/// Show a received file in the system file manager.
#[tauri::command]
pub fn reveal_path(app: AppHandle, shell: State<'_, Shell>, path: String) -> Result<(), String> {
    let path = inside_receive_folder(&shell, &path)?;
    app.opener()
        .reveal_item_in_dir(&path)
        .map_err(|err| format!("could not show {}: {err}", path.display()))
}

/// The largest file the viewer will pull into the webview as a data URL.
///
/// Images are normally a few megabytes and short clips tens; an unbounded read
/// would let one huge video stall the window and exhaust memory. Anything past
/// this is refused with a sentence the viewer can show.
const MAX_MEDIA_BYTES: u64 = 256 * 1024 * 1024;

/// Map a file extension to the MIME type the webview needs to display it.
///
/// Only formats the desktop webview renders natively are listed. Anything else
/// (including `.flit` JSON receipts) is refused by [`read_received_media`].
fn media_mime(path: &Path) -> Option<&'static str> {
    let extension = path.extension()?.to_str()?.to_ascii_lowercase();
    match extension.as_str() {
        "jpg" | "jpeg" | "jfif" => Some("image/jpeg"),
        "png" => Some("image/png"),
        "gif" => Some("image/gif"),
        "webp" => Some("image/webp"),
        "bmp" => Some("image/bmp"),
        "avif" => Some("image/avif"),
        "mp4" | "m4v" => Some("video/mp4"),
        "webm" => Some("video/webm"),
        "mov" => Some("video/quicktime"),
        "ogv" => Some("video/ogg"),
        _ => None,
    }
}

/// Read a received image or video into a data URL for the in-app viewer.
///
/// The path must resolve to a visible file inside the active receive folder;
/// hidden receipts under `.flit` are not media and are refused. The file is
/// only read, never modified, and nothing leaves this machine.
#[tauri::command]
pub async fn read_received_media(
    shell: State<'_, Shell>,
    path: String,
) -> Result<MediaPayload, String> {
    let chosen = inside_visible_file(&shell, &path)?;
    let mime =
        media_mime(&chosen).ok_or_else(|| "This file can't be previewed here.".to_string())?;
    let metadata =
        std::fs::metadata(&chosen).map_err(|_| "That file is no longer there.".to_string())?;
    if metadata.len() > MAX_MEDIA_BYTES {
        return Err("This file is too large to preview here.".to_string());
    }
    let bytes = std::fs::read(&chosen)
        .map_err(|err| format!("could not read {}: {err}", chosen.display()))?;
    let encoded = STANDARD.encode(bytes);
    Ok(MediaPayload {
        mime: mime.to_string(),
        data: format!("data:{mime};base64,{encoded}"),
    })
}

/// Delete one visible received file and drop it from history.
#[tauri::command]
pub fn delete_received_file(shell: State<'_, Shell>, path: String) -> Result<(), String> {
    let canonical = inside_visible_file(&shell, &path)?;
    std::fs::remove_file(&canonical)
        .map_err(|err| format!("could not delete {}: {err}", canonical.display()))?;
    shell
        .inner
        .data()
        .remove_received_file(Path::new(&path), &canonical);
    Ok(())
}

/// Whether a receipt id names one file directly inside the hidden inbox.
fn valid_receipt_id(id: &str) -> bool {
    !id.is_empty()
        && id.len() <= 128
        && id
            .chars()
            .all(|ch| ch.is_ascii_alphanumeric() || ch == '-' || ch == '_')
}

/// Delete one received text receipt and drop it from history.
///
/// Text has no visible file; its only copy is the hidden JSON receipt created
/// by the receiver. The id is checked to be a bare filename stem so it can
/// never walk out of `.flit/inbox`.
#[tauri::command]
pub fn delete_text_receipt(shell: State<'_, Shell>, id: String) -> Result<(), String> {
    if !valid_receipt_id(&id) {
        return Err("That text is no longer there.".to_string());
    }
    let root = canonical_root(&shell)?;
    let inbox = root.join(flit_core::RECEIVE_WORK_DIR).join("inbox");
    let candidate = inbox.join(format!("{id}.json"));
    if candidate.exists() {
        let chosen = candidate
            .canonicalize()
            .map_err(|_| "That text is no longer there.".to_string())?;
        let inbox_canonical = inbox
            .canonicalize()
            .map_err(|_| "That text is no longer there.".to_string())?;
        if !chosen.starts_with(&root) || chosen.parent() != Some(inbox_canonical.as_path()) {
            return Err("That text is outside the receive folder.".to_string());
        }
        let metadata =
            std::fs::metadata(&chosen).map_err(|_| "That text is no longer there.".to_string())?;
        if !metadata.is_file() {
            return Err("That text is no longer there.".to_string());
        }
        std::fs::remove_file(&chosen)
            .map_err(|err| format!("could not delete that text: {err}"))?;
    }
    shell.inner.data().remove_received_text(&id);
    Ok(())
}

/// Save a text item as a `.txt` file only after the person picks a path.
///
/// No file is written by receiving text; this runs only on an explicit
/// **Save as `.txt`** action. Returns the chosen path, or `None` when the save
/// dialog was dismissed.
#[tauri::command]
pub async fn save_text_file(
    app: AppHandle,
    label: String,
    text: String,
) -> Result<Option<String>, String> {
    let default_name = text_file_name(&label);
    let Some(picked) = app
        .dialog()
        .file()
        .set_title("Save text")
        .set_file_name(default_name)
        .add_filter("Text", &["txt"])
        .blocking_save_file()
    else {
        return Ok(None);
    };
    let mut path = picked.into_path().map_err(|err| err.to_string())?;
    if path.extension().is_none() {
        path = path.with_extension("txt");
    }
    std::fs::write(&path, text.as_bytes())
        .map_err(|err| format!("could not save {}: {err}", path.display()))?;
    Ok(Some(path.to_string_lossy().into_owned()))
}

/// A safe default filename for "Save as `.txt`", derived from the offered
/// label without allowing path separators or reserved characters.
fn text_file_name(label: &str) -> String {
    let leaf = label.rsplit(['/', '\\']).next().unwrap_or(label).trim();
    let cleaned: String = leaf
        .chars()
        .map(|ch| {
            if ch.is_control() || matches!(ch, '<' | '>' | ':' | '"' | '|' | '?' | '*') {
                '_'
            } else {
                ch
            }
        })
        .collect();
    let cleaned = cleaned.trim().trim_matches('.').trim();
    if cleaned.is_empty() {
        return "message.txt".to_string();
    }
    if cleaned.to_ascii_lowercase().ends_with(".txt") {
        cleaned.to_string()
    } else {
        format!("{cleaned}.txt")
    }
}

/// Share one received file through the existing read-only browser share.
///
/// Only a visible file inside the receive folder is accepted; hidden text
/// receipts are never exposed this way.
#[tauri::command]
pub async fn share_received_file(
    shell: State<'_, Shell>,
    path: String,
) -> Result<ShareInfo, String> {
    let chosen = inside_visible_file(&shell, &path)?;
    let target = shell
        .inner
        .engine
        .open_share(vec![chosen])
        .await
        .map_err(|err| err.to_string())?;
    Ok(ShareInfo::from(&target))
}

/// Resolve a path the window asked to open, refusing anything outside the
/// receive folder.
///
/// The window only ever names files from history, but a window is not a
/// permission system: a command that opened any path it was handed would be an
/// arbitrary-file-open for anything that could run script in the webview.
fn inside_receive_folder(shell: &Shell, path: &str) -> Result<PathBuf, String> {
    if path.trim().is_empty() {
        return Err("That row has no file to open.".to_string());
    }
    let root = canonical_root(shell)?;
    let chosen = PathBuf::from(path)
        .canonicalize()
        .map_err(|_| "That file is no longer there.".to_string())?;
    if !chosen.starts_with(&root) {
        return Err("That file is outside the receive folder.".to_string());
    }
    Ok(chosen)
}

/// The active receive folder, created if needed and canonicalised.
fn canonical_root(shell: &Shell) -> Result<PathBuf, String> {
    let root = shell.inner.engine.root().to_path_buf();
    // The receiver creates the folder when the first file lands; opening a
    // path that does not exist yet is an error dialog on every platform.
    std::fs::create_dir_all(&root).map_err(|err| err.to_string())?;
    root.canonicalize().map_err(|err| err.to_string())
}

/// Resolve a path that must be a visible received file: inside the receive
/// folder, not inside `.flit`, and a regular file.
fn inside_visible_file(shell: &Shell, path: &str) -> Result<PathBuf, String> {
    let chosen = inside_receive_folder(shell, path)?;
    let root = canonical_root(shell)?;
    let relative = chosen
        .strip_prefix(&root)
        .map_err(|_| "That file is outside the receive folder.".to_string())?;
    if relative.as_os_str().is_empty() {
        return Err("That is the receive folder itself.".to_string());
    }
    if relative
        .components()
        .next()
        .is_some_and(|first| first.as_os_str() == flit_core::RECEIVE_WORK_DIR)
    {
        return Err("That file is not a received file.".to_string());
    }
    let metadata =
        std::fs::metadata(&chosen).map_err(|_| "That file is no longer there.".to_string())?;
    if !metadata.is_file() {
        return Err("Only received files can be opened this way.".to_string());
    }
    Ok(chosen)
}

/// The checks a person can act on, plus the machine's addresses.
#[tauri::command]
pub async fn doctor(shell: State<'_, Shell>) -> Result<Doctor, String> {
    let engine = &shell.inner.engine;
    let addr = reachable(engine.addr());
    let root = engine.root().to_path_buf();
    // The multicast line names the port this machine actually listens on, which
    // is the saved one, not the default the protocol was built with.
    let discovery_port = shell.inner.settings().discovery_port;
    // Asked before the checks are built: a receiver that does not answer on its
    // own address will not answer a phone either, and that is worth saying with
    // evidence rather than a shrug.
    let answers = answers_on(&addr).await;

    let checks = vec![
        Check::new(
            "receive",
            "Receiving",
            "ok",
            format!("Listening on {addr}."),
        )
        .sub("Other devices connect to this address.")
        .value(addr.clone()),
        match engine.discovery() {
            DiscoveryState::Running => Check::new(
                "nearby",
                "Nearby devices",
                "ok",
                "Announcing and listening.",
            )
            .sub("Devices on this network appear on their own.")
            .value(multicast(discovery_port)),
            DiscoveryState::Off => {
                Check::new("nearby", "Nearby devices", "unknown", "Discovery is off.")
                    .sub("Send to a device by its address instead.")
            }
            DiscoveryState::Unavailable(reason) => Check::new(
                "nearby",
                "Nearby devices",
                "bad",
                "Multicast is blocked on this network.",
            )
            .sub(format!("{reason} Send by address; receiving still works."))
            .value(multicast(discovery_port)),
        },
        match probe(&root) {
            Ok(()) => Check::new("folder", "Receive folder", "ok", "Writable.")
                .value(root.display().to_string()),
            Err(err) => Check::new(
                "folder",
                "Receive folder",
                "bad",
                "Files cannot be written here.",
            )
            .sub(err)
            .value(root.display().to_string()),
        },
        Check::new(
            "firewall",
            "Inbound port",
            if answers { "ok" } else { "bad" },
            if answers {
                format!("The receiver answers on {addr}.")
            } else {
                format!("Nothing answered on {addr}.")
            },
        )
        .sub(if answers {
            // Windows asks once, when a program first listens, and a "no" is
            // remembered silently. This is the one sentence a person needs when
            // the PC is found but the transfer never starts.
            if cfg!(windows) {
                "Windows may ask once to allow Flit through the firewall. Allow it on private networks."
            } else {
                "If another device cannot connect, look here before looking there."
            }
        } else {
            "The listener is bound elsewhere, or something on this machine is blocking it."
        })
        .value(addr),
    ];

    Ok(Doctor {
        checks,
        interfaces: interfaces(),
    })
}

/// Expand dropped paths into what the tray shows, one row per path.
///
/// A path that cannot be read is reported only when nothing else worked: one
/// unreadable file in a drag of five should not throw away the other four.
#[tauri::command]
pub async fn inspect_paths(paths: Vec<PathBuf>) -> Result<Vec<TrayEntry>, String> {
    let mut entries = Vec::new();
    let mut first_error: Option<String> = None;

    for path in paths {
        match expand(&path) {
            Ok(entry) => entries.push(entry),
            Err(err) => {
                if first_error.is_none() {
                    first_error = Some(err);
                }
            }
        }
    }

    if entries.is_empty()
        && let Some(err) = first_error
    {
        return Err(err);
    }
    Ok(entries)
}

/// Send files to a device from the peer list.
#[tauri::command]
pub async fn send_to_peer(
    shell: State<'_, Shell>,
    device_id: String,
    paths: Vec<PathBuf>,
) -> Result<u64, String> {
    let collected = collect_targets(&paths, None).map_err(|err| err.to_string())?;
    let id = shell
        .inner
        .engine
        .send_to_peer(&device_id, collected.targets)
        .await
        .map_err(|err| err.to_string())?;

    // The engine emits `TransferStarted` before this returns, so the send is
    // already in the map; recording the paths here is what makes the history
    // row repeatable.
    shell.inner.data().note_paths(id.as_u64(), spell(&paths));
    Ok(id.as_u64())
}

/// Send the clipboard as one text item to a device from the peer list.
///
/// Text has no local path and nothing to stream: the engine hands it over inside
/// the manifest, and a new receiver keeps it as text in its hidden inbox rather
/// than creating a visible file. No paths are recorded, which is what makes
/// "send that again" honestly unavailable for a pasted link instead of silently
/// empty.
#[tauri::command]
pub async fn send_text_to_peer(
    shell: State<'_, Shell>,
    device_id: String,
    text: String,
    name: String,
) -> Result<u64, String> {
    let id = shell
        .inner
        .engine
        .send_text_to_peer(&device_id, text, name)
        .await
        .map_err(|err| err.to_string())?;

    shell.inner.data().note_paths(id.as_u64(), Vec::new());
    Ok(id.as_u64())
}

/// Whatever is on the system clipboard, as text.
///
/// Read here rather than in the webview: the browser clipboard API needs a
/// permission this window never asks for, and a paste that fails silently is
/// worse than one that says why.
#[tauri::command]
pub async fn read_clipboard(app: AppHandle) -> Result<String, String> {
    use tauri_plugin_clipboard_manager::ClipboardExt;

    app.clipboard().read_text().map_err(|_| {
        "Flit could not read the clipboard. Copy the text again, then paste.".to_string()
    })
}

/// Read the address a person typed. The port is part of it: a receiver whose
/// usual port was taken answers on the one it names instead.
fn typed_address(addr: &str) -> Result<SocketAddr, String> {
    addr.trim()
        .parse()
        .map_err(|_| "That address needs a port, like 192.168.1.8:47821.".to_string())
}

/// Send files to an address and a fingerprint, without discovery.
#[tauri::command]
pub async fn send_to_address(
    shell: State<'_, Shell>,
    addr: String,
    fingerprint: String,
    paths: Vec<PathBuf>,
) -> Result<u64, String> {
    let addr = typed_address(&addr)?;
    let collected = collect_targets(&paths, None).map_err(|err| err.to_string())?;
    let id = shell
        .inner
        .engine
        .send_to(addr, fingerprint.trim(), collected.targets)
        .await
        .map_err(|err| err.to_string())?;

    shell.inner.data().note_paths(id.as_u64(), spell(&paths));
    Ok(id.as_u64())
}

/// Send one text item to an address and a fingerprint, without discovery.
///
/// The same manual path as [`send_to_address`], for a pasted link. No paths are
/// recorded, so history offers no "send that again" for something that was
/// never a file.
#[tauri::command]
pub async fn send_text_to_address(
    shell: State<'_, Shell>,
    addr: String,
    fingerprint: String,
    text: String,
    name: String,
) -> Result<u64, String> {
    let addr = typed_address(&addr)?;
    let id = shell
        .inner
        .engine
        .send_text_to(addr, fingerprint.trim(), text, name)
        .await
        .map_err(|err| err.to_string())?;

    shell.inner.data().note_paths(id.as_u64(), Vec::new());
    Ok(id.as_u64())
}

/// Offer files to a browser on this network, and return the address.
///
/// The page is read-only by construction: it lists what was chosen and serves
/// those bytes, and there is nothing to install on the other computer. Files
/// are taken, not folders, because a page of two hundred links is the most one
/// share can explain.
#[tauri::command]
pub async fn open_share(shell: State<'_, Shell>, paths: Vec<PathBuf>) -> Result<ShareInfo, String> {
    let target = shell
        .inner
        .engine
        .open_share(paths)
        .await
        .map_err(|err| err.to_string())?;
    Ok(ShareInfo::from(&target))
}

/// Stop the browser share. The address stops answering at once.
#[tauri::command]
pub async fn close_share(shell: State<'_, Shell>) -> Result<(), String> {
    shell.inner.engine.close_share().await;
    Ok(())
}

/// The browser share that is open, if any. `None` once it expired or ended.
#[tauri::command]
pub async fn share(shell: State<'_, Shell>) -> Result<Option<ShareInfo>, String> {
    Ok(shell
        .inner
        .engine
        .share()
        .await
        .as_ref()
        .map(ShareInfo::from))
}

/// Stop a send. False when it had already ended.
#[tauri::command]
pub async fn cancel_transfer(shell: State<'_, Shell>, id: u64) -> Result<bool, String> {
    let engine = &shell.inner.engine;
    let running = engine
        .running()
        .await
        .into_iter()
        .find(|transfer| transfer.as_u64() == id);

    Ok(match running {
        Some(transfer) => engine.cancel(transfer).await,
        None => false,
    })
}

/// Answer the question a device is asking.
///
/// `accept` takes everything it offered or nothing at all: the desktop question
/// is about the transfer, not a file picker. `remember` is honoured only when
/// the sender proved a key, and only when the answer actually landed, so a tap
/// that arrived too late grants nothing.
#[tauri::command]
pub async fn answer_offer(
    shell: State<'_, Shell>,
    id: u64,
    accept: bool,
    remember: bool,
) -> Result<bool, String> {
    Ok(shell.inner.answer(id, accept, remember).await)
}

/// Whether this computer accepts offers without asking.
#[tauri::command]
pub fn auto_accept(shell: State<'_, Shell>) -> bool {
    shell.inner.policy().0
}

/// Accept every offer without asking, or stop doing that. Persisted.
#[tauri::command]
pub fn set_auto_accept(shell: State<'_, Shell>, enabled: bool) {
    shell.inner.set_auto_accept(enabled);
}

/// Turn operating-system notifications on or off. Persisted, and immediate:
/// the next arrival reads it.
#[tauri::command]
pub fn set_notifications(shell: State<'_, Shell>, enabled: bool) {
    shell.inner.set_notifications(enabled);
}

/// Turn automatic update checks on or off. Persisted.
#[tauri::command]
pub fn set_updates(shell: State<'_, Shell>, enabled: bool) {
    shell.inner.set_updates(enabled);
}

/// Choose whether closing the window hides Flit to the tray or quits it.
/// Persisted, and read on the next close request.
#[tauri::command]
pub fn set_keep_running(shell: State<'_, Shell>, enabled: bool) {
    shell.inner.set_keep_running(enabled);
}

/// Look for a newer version. `None` means this is the newest one.
///
/// The check reads a small JSON file from the release page and compares it to
/// this build; it sends nothing about this machine, which is why it can be a
/// single request rather than a telemetry decision.
#[tauri::command]
pub async fn check_update(app: AppHandle) -> Result<Option<UpdateInfo>, String> {
    let update = updater(&app)?
        .check()
        .await
        .map_err(|err| format!("Could not reach the update server: {err}"))?;
    Ok(update.map(|update| UpdateInfo {
        version: update.version.clone(),
        current: update.current_version.clone(),
    }))
}

/// Download, verify and install the newer version, then reopen.
///
/// The check is repeated rather than reusing the sheet's answer: that answer
/// can be minutes old, and installing a version the server has withdrawn is
/// worse than asking again.
#[tauri::command]
pub async fn install_update(app: AppHandle) -> Result<(), String> {
    let update = updater(&app)?
        .check()
        .await
        .map_err(|err| format!("Could not reach the update server: {err}"))?
        .ok_or_else(|| "Flit is already the newest version.".to_string())?;

    let progress = app.clone();
    update
        .download_and_install(
            move |downloaded, total| {
                let _ = progress.emit(
                    UPDATE_PROGRESS,
                    UpdateProgress {
                        downloaded: downloaded as u64,
                        total,
                    },
                );
            },
            || {},
        )
        .await
        .map_err(|err| format!("The update could not be installed: {err}"))?;

    // The new binary is in place; this one is the old one. Nothing after this
    // point runs, which is why the return type does not need a value.
    app.restart();
}

/// The updater, or the reason this build has none.
///
/// A build without a public key cannot verify anything, and the plugin says so
/// by refusing to be built — which is a startup failure, not something a person
/// can act on from the sheet. This turns the impossible case into a sentence.
fn updater(app: &AppHandle) -> Result<tauri_plugin_updater::Updater, String> {
    app.updater()
        .map_err(|err| format!("This build cannot check for updates: {err}"))
}

/// The fingerprints this computer takes without asking, sorted.
#[tauri::command]
pub fn trusted_devices(shell: State<'_, Shell>) -> Vec<String> {
    shell.inner.policy().1
}

/// Forget a trusted key. Returns whether it was trusted.
#[tauri::command]
pub fn forget_trusted(shell: State<'_, Shell>, fingerprint: String) -> bool {
    shell.inner.forget(&fingerprint)
}

impl Check {
    fn new(
        id: &'static str,
        name: &'static str,
        state: &'static str,
        detail: impl Into<String>,
    ) -> Self {
        Self {
            id,
            name,
            state,
            detail: detail.into(),
            sub: None,
            value: None,
        }
    }

    fn sub(mut self, sub: impl Into<String>) -> Self {
        self.sub = Some(sub.into());
        self
    }

    fn value(mut self, value: impl Into<String>) -> Self {
        self.value = Some(value.into());
        self
    }
}

/// The address another device should use, as `ip:port`.
///
/// The receiver binds `0.0.0.0`, which nothing can connect to. The first
/// private IPv4 address is the one a person would read off the other screen.
fn reachable(bound: SocketAddr) -> String {
    let ip = primary_ipv4().unwrap_or_else(|| bound.ip());
    SocketAddr::new(ip, bound.port()).to_string()
}

/// Ask the receiver to answer on the address another device would dial.
///
/// This is a loopback-shaped probe: it proves the listener is bound to an
/// interface others can reach and is accepting connections. It cannot see past
/// this machine's firewall, so the Doctor reports what was answered and lets
/// the firewall sentence carry the rest.
async fn answers_on(addr: &str) -> bool {
    let Ok(target) = addr.parse::<SocketAddr>() else {
        return false;
    };
    matches!(
        timeout(Duration::from_millis(500), TcpStream::connect(target)).await,
        Ok(Ok(_))
    )
}

/// The machine's routable IPv4 address, if it has one.
/// Whether another device could dial this address at all.
fn is_usable_v4(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => !v4.is_loopback() && !v4.is_unspecified() && !v4.is_link_local(),
        IpAddr::V6(_) => false,
    }
}

/// Adapter names that are host-only, tunnelled, or a container bridge.
///
/// They are often the lexically first address on a machine and are reachable
/// from nowhere else, so they must never win a tie.
fn is_virtual_name(name: &str) -> bool {
    let name = name.to_ascii_lowercase();
    [
        "vethernet",
        "hyper-v",
        "wsl",
        "vmware",
        "virtualbox",
        "vbox",
        "tailscale",
        "zerotier",
        "docker",
        "loopback",
        "tap-",
        "tun",
    ]
    .iter()
    .any(|marker| name.contains(marker))
        || name.starts_with("br-")
}

/// Lower is better: a physical private address, then a physical public one,
/// then link-local, then anything on a virtual adapter.
fn rank_ipv4(name: &str, ip: IpAddr) -> (u8, u32) {
    let IpAddr::V4(v4) = ip else {
        return (u8::MAX, 0);
    };
    let virtual_link = is_virtual_name(name);
    let private = v4.is_private();
    let link_local = v4.is_link_local();
    let tier = match (virtual_link, private, link_local) {
        (false, true, _) => 0,
        (false, false, false) => 1,
        (false, false, true) => 2,
        (true, true, _) => 3,
        (true, false, false) => 4,
        (true, false, true) => 5,
    };
    (tier, u32::from(v4))
}

/// Pick the address to advertise.
///
/// `routed` comes from the kernel and is right by construction. The candidate
/// list is only consulted when there is no default route: a machine on a
/// single LAN still has a correct answer, and it is the one on a physical
/// private adapter.
fn choose_ipv4(routed: Option<IpAddr>, candidates: &[(String, IpAddr)]) -> Option<IpAddr> {
    if let Some(ip) = routed.filter(|ip| is_usable_v4(*ip)) {
        return Some(ip);
    }
    candidates
        .iter()
        .filter(|(_, ip)| is_usable_v4(*ip))
        .min_by_key(|(name, ip)| rank_ipv4(name, *ip))
        .map(|(_, ip)| *ip)
}

/// The local address the OS would source traffic from.
///
/// Connecting a UDP socket sends nothing; it only asks the routing table for
/// the source address of a route. `192.0.2.1` is TEST-NET-1 (RFC 5737), so
/// even a host that answered could not be a real service.
fn routed_ipv4() -> Option<IpAddr> {
    let socket = std::net::UdpSocket::bind("0.0.0.0:0").ok()?;
    socket.connect("192.0.2.1:9").ok()?;
    let ip = socket.local_addr().ok()?.ip();
    is_usable_v4(ip).then_some(ip)
}

fn primary_ipv4() -> Option<IpAddr> {
    let candidates: Vec<(String, IpAddr)> = if_addrs::get_if_addrs()
        .ok()?
        .into_iter()
        .filter(|iface| !iface.is_loopback())
        .map(|iface| {
            let ip = iface.ip();
            (iface.name, ip)
        })
        .collect();
    choose_ipv4(routed_ipv4(), &candidates)
}

/// Every address on this machine, loopback last.
fn interfaces() -> Vec<NetInterface> {
    let mut rows: Vec<NetInterface> = if_addrs::get_if_addrs()
        .unwrap_or_default()
        .into_iter()
        .map(|iface| {
            let prefix = match iface.addr {
                IfAddr::V4(ref v4) => v4.prefixlen,
                IfAddr::V6(ref v6) => v6.prefixlen,
            };
            let ip = iface.ip();
            let loopback = iface.is_loopback();
            NetInterface {
                name: iface.name,
                addr: format!("{ip}/{prefix}"),
                loopback,
                // if-addrs lists addresses, not link state, and the platforms
                // disagree about whether a down interface is listed at all.
                // Saying "up" is the honest default for a diagnostic whose job
                // is naming addresses.
                up: true,
            }
        })
        .collect();

    rows.sort_by(|left, right| {
        left.loopback
            .cmp(&right.loopback)
            .then_with(|| left.name.cmp(&right.name))
    });
    rows
}

/// Whether two folder spellings name the same place.
///
/// The dialog and the engine can disagree about a trailing slash, a drive's
/// letter case or a short name; canonicalising both is what makes "picking the
/// current folder" a no-op instead of a restart.
fn same_folder(left: &Path, right: &Path) -> bool {
    match (left.canonicalize(), right.canonicalize()) {
        (Ok(left), Ok(right)) => left == right,
        _ => left == right,
    }
}

/// Prove the receive folder can be written before promising it can.
fn probe(root: &Path) -> Result<(), String> {
    std::fs::create_dir_all(root).map_err(|err| err.to_string())?;
    let test = root.join(".flit-write-test");
    std::fs::write(&test, b"flit").map_err(|err| err.to_string())?;
    let _ = std::fs::remove_file(&test);
    Ok(())
}

/// The multicast group and port discovery uses.
fn multicast(port: u16) -> String {
    let [a, b, c, d] = MULTICAST_GROUP;
    format!("{a}.{b}.{c}.{d}:{port}")
}

/// One dropped path, as the tray row for it.
fn expand(path: &Path) -> Result<TrayEntry, String> {
    let metadata = std::fs::metadata(path).map_err(|err| format!("{}: {err}", path.display()))?;

    if metadata.is_dir() {
        let owned = path.to_path_buf();
        let collected = collect_targets(std::slice::from_ref(&owned), None)
            .map_err(|err| format!("{}: {err}", path.display()))?;
        let bytes = collected
            .targets
            .iter()
            .filter_map(|target| std::fs::metadata(&target.path).ok())
            .map(|metadata| metadata.len())
            .sum();

        Ok(TrayEntry {
            path: path.display().to_string(),
            name: name_of(path),
            is_dir: true,
            files: collected.targets.len(),
            bytes,
        })
    } else if metadata.is_file() {
        Ok(TrayEntry {
            path: path.display().to_string(),
            name: name_of(path),
            is_dir: false,
            files: 1,
            bytes: metadata.len(),
        })
    } else {
        Err(format!("{} is not a file or a folder.", path.display()))
    }
}

/// The last segment of a path, which is what a row has room for.
fn name_of(path: &Path) -> String {
    path.file_name()
        .map(|name| name.to_string_lossy().into_owned())
        .unwrap_or_else(|| path.to_string_lossy().into_owned())
}

/// Paths as strings, in the order the user chose them.
fn spell(paths: &[PathBuf]) -> Vec<String> {
    paths
        .iter()
        .map(|path| path.to_string_lossy().into_owned())
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn ip(text: &str) -> IpAddr {
        text.parse().unwrap()
    }

    fn iface(name: &str, addr: &str) -> (String, IpAddr) {
        (name.to_string(), ip(addr))
    }

    #[test]
    fn the_routed_address_wins() {
        let candidates = vec![
            iface("vEthernet (WSL)", "172.30.0.1"),
            iface("Wi-Fi", "192.168.1.24"),
        ];
        assert_eq!(
            choose_ipv4(Some(ip("192.168.1.24")), &candidates),
            Some(ip("192.168.1.24"))
        );
    }

    #[test]
    fn a_virtual_adapter_loses_to_a_physical_one() {
        let candidates = vec![
            iface("vEthernet (WSL)", "172.30.0.1"),
            iface("Wi-Fi", "192.168.1.24"),
        ];
        assert_eq!(choose_ipv4(None, &candidates), Some(ip("192.168.1.24")));
    }

    #[test]
    fn a_private_address_wins_when_no_route_exists() {
        let candidates = vec![iface("Ethernet", "8.8.4.4"), iface("Wi-Fi", "10.0.0.4")];
        assert_eq!(choose_ipv4(None, &candidates), Some(ip("10.0.0.4")));
    }

    #[test]
    fn loopback_and_link_local_are_never_chosen() {
        let candidates = vec![
            iface("Ethernet", "169.254.10.2"),
            iface("Wi-Fi", "192.168.0.2"),
        ];
        assert_eq!(
            choose_ipv4(Some(ip("127.0.0.1")), &candidates),
            Some(ip("192.168.0.2"))
        );
        assert_eq!(
            choose_ipv4(Some(ip("169.254.10.2")), &candidates),
            Some(ip("192.168.0.2"))
        );
    }

    #[test]
    fn no_interfaces_means_no_answer() {
        assert_eq!(choose_ipv4(None, &[]), None);
    }

    #[test]
    fn a_text_save_name_is_safe_and_ends_in_txt() {
        assert_eq!(text_file_name("message.txt"), "message.txt");
        assert_eq!(text_file_name("clipboard"), "clipboard.txt");
        assert_eq!(text_file_name("../../evil"), "evil.txt");
        assert_eq!(text_file_name("C:\\Temp\\note.TXT"), "note.TXT");
        assert_eq!(text_file_name("a/b/c"), "c.txt");
        assert_eq!(text_file_name("   "), "message.txt");
        assert_eq!(text_file_name(".."), "message.txt");
        assert_eq!(text_file_name("bad:name?.txt"), "bad_name_.txt");
    }

    #[test]
    fn only_media_extensions_are_previewable() {
        assert_eq!(media_mime(Path::new("photo.JPG")), Some("image/jpeg"));
        assert_eq!(media_mime(Path::new("clip.mp4")), Some("video/mp4"));
        assert_eq!(media_mime(Path::new("secret.json")), None);
        assert_eq!(media_mime(Path::new("notes.txt")), None);
        assert_eq!(media_mime(Path::new("noext")), None);
    }

    #[test]
    fn receipt_ids_cannot_walk_out_of_the_inbox() {
        assert!(valid_receipt_id("deadbeef0123"));
        assert!(valid_receipt_id("a-b_c"));
        assert!(!valid_receipt_id(""));
        assert!(!valid_receipt_id("../history"));
        assert!(!valid_receipt_id("a/b"));
        assert!(!valid_receipt_id("a\\b"));
        assert!(!valid_receipt_id("a.json"));
        assert!(!valid_receipt_id("a b"));
    }
}
