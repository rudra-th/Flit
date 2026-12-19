//! What the shell says to the operating system, and what a click on it does.
//!
//! A toast is the only thing this app can say while its window is in the tray,
//! which is where it spends most of its life. Two things are worth one: a device
//! asking to send something, and a receive that has finished. Nothing else —
//! progress is already on screen, and a notification that repeats the screen is
//! a notification people learn to ignore.
//!
//! Clicking one is the whole reason for showing it, so where it points travels
//! with the toast in its extra payload and comes back on the click. The window
//! then opens at that place: the question, or the row that arrived.

use std::path::Path;

use serde_json::Value;
use tauri::{AppHandle, Emitter};
use tauri_plugin_notification::NotificationExt;

/// The channel a click is reported on.
///
/// Separate from the engine channel because it is about the window, not about a
/// transfer, and the window switches on it alone.
pub const OPEN: &str = "flit://open";

/// Route clicks to the window.
///
/// Registered once, before any toast is shown: a toast raised while nothing is
/// listening carries no click handler at all, and clicking it would do nothing.
pub fn listen(app: &AppHandle) {
    let handle = app.clone();
    if let Err(err) = app.notification().on_action(move |performed| {
        // `tap` is the body of the notification. Actions are the buttons, and
        // there are none here.
        if performed.action_id() != "tap" {
            return;
        }
        // Whatever the toast declared as its destination, forwarded as it was
        // written. A toast that declared nothing opens nothing.
        let target = performed
            .notification()
            .map(|shown| {
                Value::Object(
                    shown
                        .extra()
                        .iter()
                        .map(|(key, value)| (key.clone(), value.clone()))
                        .collect(),
                )
            })
            .unwrap_or(Value::Null);
        // It was clicked, so the window is what the person wants.
        crate::tray::reveal(&handle);
        let _ = handle.emit(OPEN, target);
    }) {
        log::warn!("a clicked notification will not open anything: {err}");
    }
}

/// A device is asking to send something.
pub fn offer(app: &AppHandle, from: &str, files: usize, texts: usize) {
    show(
        app,
        offer_line(from, files, texts),
        &[("target", Value::from("offer"))],
    );
}

/// What an offer asks for, naming text honestly rather than as a file.
fn offer_line(from: &str, files: usize, texts: usize) -> String {
    let who = if from.trim().is_empty() {
        "A device"
    } else {
        from
    };
    format!("{who} wants to send {}", items_phrase(files, texts))
}

/// Files and/or text landed.
///
/// Only visible files are said to be saved to a folder. Text lives in Flit's
/// own inbox and a toast claiming it was "saved to Downloads\Flit" would send
/// someone looking for a file that was never written.
pub fn received(
    app: &AppHandle,
    root: &Path,
    files: usize,
    texts: usize,
    saved: &[String],
    at: u64,
) {
    let folder = if files > 0 {
        saved
            .first()
            .map(|path| landing(root, Path::new(path)))
            .unwrap_or_else(|| "your receive folder".to_string())
    } else {
        String::new()
    };
    show(
        app,
        received_line(files, texts, &folder),
        &[("target", Value::from("received")), ("at", Value::from(at))],
    );
}

/// What a receive says, covering files only, text only and mixed offers.
fn received_line(files: usize, texts: usize, folder: &str) -> String {
    let where_ = if folder.is_empty() {
        "your receive folder"
    } else {
        folder
    };
    match (files, texts) {
        (0, 0) => "Received".to_string(),
        (f, 0) => format!("{} saved to {where_}", count(f)),
        (0, t) => format!("{} received", count_texts(t)),
        (f, t) => format!(
            "{} saved to {where_} · {} received",
            count(f),
            count_texts(t)
        ),
    }
}

/// Files and/or text left this computer.
///
/// Only raised while the window is out of sight: the stage already says this
/// when it is in front, and a toast that repeats the screen is a toast people
/// learn to ignore.
pub fn sent(
    app: &AppHandle,
    files: usize,
    texts: usize,
    failed_files: usize,
    failed_texts: usize,
) {
    show(
        app,
        sent_line(files, texts, failed_files, failed_texts),
        &[],
    );
}

/// What a finished send says, without claiming a partial batch was a success.
fn sent_line(
    files: usize,
    texts: usize,
    failed_files: usize,
    failed_texts: usize,
) -> String {
    let failed = failed_files + failed_texts;
    let total = files + texts;
    if failed == 0 {
        format!("{} sent", items_phrase(files, texts))
    } else if failed >= total {
        format!(
            "Nothing sent · {} failed",
            items_phrase(failed_files, failed_texts)
        )
    } else {
        format!(
            "{} sent · {} failed",
            items_phrase(
                files - failed_files.min(files),
                texts - failed_texts.min(texts)
            ),
            items_phrase(failed_files, failed_texts)
        )
    }
}

/// Raise one toast, or say in the log why it could not be raised.
///
/// A machine that refuses toasts is not a machine where the transfer failed, so
/// this returns nothing to a caller that has nothing better to do with an error.
fn show(app: &AppHandle, line: String, target: &[(&str, Value)]) {
    let mut toast = app.notification().builder().title(line);
    for (key, value) in target {
        toast = toast.extra(*key, value);
    }
    if let Err(err) = toast.show() {
        log::warn!("a notification could not be shown: {err}");
    }
}

/// `1 file`, `3 files`. A count of one with an `s` on it is the kind of detail
/// that makes an app feel machine-written.
fn count(files: usize) -> String {
    plural(files, "file", "files")
}

/// `1 text`, `3 texts`.
fn count_texts(texts: usize) -> String {
    plural(texts, "text", "texts")
}

fn plural(n: usize, one: &str, many: &str) -> String {
    if n == 1 {
        format!("1 {one}")
    } else {
        format!("{n} {many}")
    }
}

/// `1 file`, `2 texts`, `1 file and 2 texts`.
fn items_phrase(files: usize, texts: usize) -> String {
    match (files, texts) {
        (0, 0) => "nothing".to_string(),
        (f, 0) => count(f),
        (0, t) => count_texts(t),
        (f, t) => format!("{} and {}", count(f), count_texts(t)),
    }
}

/// Where a received file went, short enough to read in a toast.
///
/// The folder a person recognises is the last one in the path — `studio shoot`
/// for a folder send. A file that landed in the receive folder itself is named
/// with its parent instead (`Downloads\Flit`), because "Flit" alone is a folder
/// they never chose.
fn landing(root: &Path, saved: &Path) -> String {
    fn leaf(path: &Path) -> Option<String> {
        path.file_name()
            .map(|name| name.to_string_lossy().into_owned())
    }

    let parent = saved.parent().unwrap_or(root);
    if parent != root {
        return leaf(parent).unwrap_or_else(|| "your receive folder".to_string());
    }
    let name = leaf(root).unwrap_or_else(|| "Flit".to_string());
    match root.parent().and_then(leaf) {
        Some(above) => format!("{above}{}{name}", std::path::MAIN_SEPARATOR),
        None => name,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_count_of_one_is_not_a_plural() {
        assert_eq!(count(1), "1 file");
        assert_eq!(count(0), "0 files");
        assert_eq!(count(4), "4 files");
        assert_eq!(count_texts(1), "1 text");
        assert_eq!(count_texts(0), "0 texts");
    }

    #[test]
    fn a_finished_send_says_what_left_and_what_did_not() {
        assert_eq!(sent_line(3, 0, 0, 0), "3 files sent");
        assert_eq!(sent_line(1, 0, 0, 0), "1 file sent");
        assert_eq!(sent_line(0, 1, 0, 0), "1 text sent");
        assert_eq!(sent_line(1, 1, 0, 0), "1 file and 1 text sent");
        assert_eq!(sent_line(3, 0, 1, 0), "2 files sent · 1 file failed");
        assert_eq!(sent_line(2, 0, 2, 0), "Nothing sent · 2 files failed");
        assert_eq!(
            sent_line(1, 1, 0, 1),
            "1 file sent · 1 text failed"
        );
    }

    #[test]
    fn a_receive_never_claims_text_was_saved_to_a_folder() {
        assert_eq!(
            received_line(2, 0, "Downloads\\Flit"),
            "2 files saved to Downloads\\Flit"
        );
        assert_eq!(received_line(0, 1, ""), "1 text received");
        assert_eq!(received_line(0, 3, ""), "3 texts received");
        assert_eq!(
            received_line(1, 1, "Downloads\\Flit"),
            "1 file saved to Downloads\\Flit · 1 text received"
        );
    }

    #[test]
    fn an_offer_names_text_and_files_separately() {
        assert_eq!(offer_line("copper fox", 1, 0), "copper fox wants to send 1 file");
        assert_eq!(offer_line("copper fox", 0, 1), "copper fox wants to send 1 text");
        assert_eq!(
            offer_line("", 2, 3),
            "A device wants to send 2 files and 3 texts"
        );
    }

    #[test]
    fn a_folder_send_is_named_by_its_folder() {
        let root = Path::new("/home/rhea/Downloads/Flit");
        let saved = Path::new("/home/rhea/Downloads/Flit/studio shoot/one.jpg");
        assert_eq!(landing(root, saved), "studio shoot");
    }

    #[test]
    fn a_file_in_the_receive_folder_names_the_folder_and_where_it_sits() {
        let root = Path::new("/home/rhea/Downloads/Flit");
        let saved = Path::new("/home/rhea/Downloads/Flit/note.txt");
        let expected = format!("Downloads{}Flit", std::path::MAIN_SEPARATOR);
        assert_eq!(landing(root, saved), expected);
    }
}
