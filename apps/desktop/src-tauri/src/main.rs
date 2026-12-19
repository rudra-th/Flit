//! The Flit desktop shell.
//!
//! Three things live here, and nothing else:
//!
//! * one engine, started in `setup` and shared by every command;
//! * a tray icon that keeps the receiver alive when the window is closed;
//! * the commands in [`commands`], which are the only door the UI has.
//!
//! Protocol logic stays in `flit-core`. A shell that starts making protocol
//! decisions is a shell that will disagree with the other ones.

#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod commands;
mod config;
mod dto;
mod events;
mod notify;
mod state;
mod tray;

use tauri::{AppHandle, Manager, WindowEvent};
use tauri_plugin_dialog::DialogExt;

use crate::state::Shell;

fn main() {
    tauri::Builder::default()
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_clipboard_manager::init())
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_notification::init())
        .plugin(tauri_plugin_updater::Builder::new().build())
        .invoke_handler(tauri::generate_handler![
            commands::status,
            commands::open_receive_folder,
            commands::settings,
            commands::set_receive_folder,
            commands::set_device_type,
            commands::set_discovery,
            commands::set_ports,
            commands::rename,
            commands::peers,
            commands::look_around,
            commands::devices,
            commands::pin_device,
            commands::trust_device,
            commands::forget_device,
            commands::history,
            commands::clear_history,
            commands::open_path,
            commands::open_url,
            commands::reveal_path,
            commands::read_received_media,
            commands::delete_received_file,
            commands::delete_text_receipt,
            commands::save_text_file,
            commands::share_received_file,
            commands::doctor,
            commands::inspect_paths,
            commands::send_to_peer,
            commands::send_text_to_peer,
            commands::send_to_address,
            commands::send_text_to_address,
            commands::cancel_transfer,
            commands::read_clipboard,
            commands::open_share,
            commands::close_share,
            commands::share,
            commands::answer_offer,
            commands::auto_accept,
            commands::set_auto_accept,
            commands::set_notifications,
            commands::set_keep_running,
            commands::set_updates,
            commands::check_update,
            commands::install_update,
            commands::trusted_devices,
            commands::forget_trusted,
        ])
        .setup(|app| {
            // Before the engine starts, because the first offer can arrive
            // while this function is still running.
            notify::listen(app.handle());
            match Shell::start(app.handle()) {
                Ok(shell) => {
                    app.manage(shell);
                }
                Err(err) => {
                    // Starting without an engine would leave a window whose
                    // every button fails, so say what happened and leave.
                    if let Some(window) = app.get_webview_window("main") {
                        let _ = window.hide();
                    }
                    fail(app.handle(), &err);
                }
            }
            tray::install(app)?;
            Ok(())
        })
        // The window has no frame, so its close button is ours: it hides the
        // window and leaves the receiver listening unless the person turned
        // "Keep running in the tray" off, in which case closing quits.
        .on_window_event(|window, event| {
            if let WindowEvent::CloseRequested { api, .. } = event {
                let keep_running = window
                    .app_handle()
                    .try_state::<Shell>()
                    .map(|shell| shell.inner.settings().keep_running)
                    .unwrap_or(true);
                if keep_running {
                    api.prevent_close();
                    let _ = window.hide();
                } else {
                    window.app_handle().exit(0);
                }
            }
        })
        .build(tauri::generate_context!())
        .expect("Flit: the window could not be built")
        // No shutdown hook: ending the process closes the sockets and the
        // receiver sweeps a session it hears nothing more about. Stopping the
        // engine first would keep the tray icon on screen while it waits.
        .run(|_app, _event| {});
}

/// Report a startup failure where a person will see it.
///
/// The dialog is built on its own thread because a blocking dialog on the main
/// thread would stop the event loop it is waiting on.
fn fail(app: &AppHandle, message: &str) {
    let app = app.clone();
    let text = format!("Flit could not start.\n\n{message}");
    log::error!("{text}");
    std::thread::spawn(move || {
        app.dialog()
            .message(text)
            .title("Flit could not start")
            .blocking_show();
        std::process::exit(1);
    });
}
