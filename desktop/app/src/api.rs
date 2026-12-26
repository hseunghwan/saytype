//! The commands the windows call. `ui/src/api.ts` describes each one.
use crate::app::{App, Shared};
use crate::engine::{Action, Msg, View, blocking};
use crate::hotkeys::{CAN_HOLD, Problem};
use crate::local_server::{self, Status};
use crate::recorder::{self, Recording};
use crate::{desk, shell};
use chrono::Local;
use saytype_core::gateway::{AddressProblem, Gateway, ServerCheck, parse_address};
use saytype_core::language::LanguageCode;
use saytype_core::session::ErrorKind;
use saytype_core::settings::{Retention, ServerSettings, Settings, Shortcuts};
use saytype_core::stats::{self, HeatCell, UsageStats};
use saytype_core::storage::{Database, DictionaryTerm, HistoryEntry, TermSource};
use serde::{Deserialize, Serialize};
use std::fmt::Display;
use std::path::PathBuf;
use tauri::ipc::Response;
use tauri::{AppHandle, State};
use tauri_plugin_autostart::ManagerExt;
use tauri_plugin_dialog::DialogExt;
use tauri_plugin_opener::OpenerExt;

type Core<'a> = State<'a, Shared>;
type Reply<T> = Result<T, String>;

fn text(error: impl Display) -> String {
    error.to_string()
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Platform {
    os: &'static str,
    version: String,
    can_hold: bool,
    esc_cancels: bool,
    needs_paste_permission: bool,
    can_run_server: bool,
}

#[tauri::command]
pub fn platform(app: Core) -> Platform {
    Platform {
        os: if cfg!(windows) { "windows" } else { "linux" },
        version: app.handle.package_info().version.to_string(),
        can_hold: CAN_HOLD,
        esc_cancels: cfg!(windows),
        needs_paste_permission: desk::needs_paste_permission(),
        can_run_server: cfg!(windows),
    }
}

// ---- Settings ------------------------------------------------------------------------------------------------------

#[tauri::command]
pub fn get_settings(app: Core) -> Settings {
    app.settings()
}

#[tauri::command]
pub fn save_settings(app: Core, settings: Settings) -> Reply<Settings> {
    let before = app.settings();
    let saved = app.save_settings(settings).map_err(text)?;
    if saved.shortcuts != before.shortcuts {
        app.hotkeys.apply(&app, &saved.shortcuts);
    }
    if saved.retention != before.retention {
        app.sweep();
    }
    if saved.ui_language != before.ui_language {
        shell::refresh_tray(&app);
    }
    if saved.onboarding.finished && (!before.onboarding.finished || saved.launch_at_login != before.launch_at_login) {
        apply_autostart(&app);
    }
    Ok(saved)
}

pub fn apply_autostart(app: &App) {
    let autostart = app.handle.autolaunch();
    let wanted = app.settings().launch_at_login;
    if autostart.is_enabled().is_ok_and(|on| on == wanted) {
        return;
    }
    if let Err(error) = if wanted { autostart.enable() } else { autostart.disable() } {
        log::warn!("launch at login: {error}");
    }
}

// ---- Records -------------------------------------------------------------------------------------------------------

#[tauri::command]
pub fn history(app: Core) -> Reply<Vec<HistoryEntry>> {
    app.with_db(Database::history).map_err(text)
}

#[tauri::command]
pub fn delete_entry(app: Core, id: i64) -> Reply<()> {
    app.delete_entries([id]).map_err(text)
}

#[tauri::command]
pub fn clear_history(app: Core) -> Reply<()> {
    let all = app.with_db(Database::history).map_err(text)?;
    app.delete_entries(all.into_iter().map(|e| e.id)).map_err(text)
}

#[tauri::command]
pub fn expired_count(app: Core, retention: Retention) -> Reply<usize> {
    app.with_db(|db| db.expired(retention, crate::app::now_ms())).map(|e| e.len()).map_err(text)
}

#[tauri::command]
pub async fn retry_entry(app: Core<'_>, id: i64) -> Result<HistoryEntry, ErrorKind> {
    app.redo(id).await
}

#[tauri::command]
pub fn entry_audio(app: Core, id: i64) -> Reply<Response> {
    let entry = app.with_db(|db| db.entry(id)).map_err(text)?;
    let path = entry.and_then(|e| e.audio_path).ok_or("no recording")?;
    std::fs::read(path).map(Response::new).map_err(text)
}

#[derive(Serialize)]
pub struct Summary {
    stats: UsageStats,
    heat: Vec<HeatCell>,
}

#[tauri::command]
pub fn stats(app: Core, weeks: u32) -> Reply<Summary> {
    let entries = app.with_db(Database::history).map_err(text)?;
    let today = Local::now().date_naive();
    Ok(Summary {
        stats: stats::summarize(&entries, today, &Local),
        heat: stats::heatmap(&entries, today, &Local, weeks.min(104)),
    })
}

#[tauri::command]
pub fn terms(app: Core) -> Reply<Vec<DictionaryTerm>> {
    app.with_db(Database::terms).map_err(text)
}

#[tauri::command]
pub fn add_term(app: Core, term: String) -> Reply<bool> {
    let added = app.with_db(|db| db.add_term(&term, TermSource::Manual, crate::app::now_ms())).map_err(text)?;
    app.records_changed();
    Ok(added)
}

#[tauri::command]
pub fn rename_term(app: Core, id: i64, term: String) -> Reply<bool> {
    let renamed = app.with_db(|db| db.rename_term(id, &term)).map_err(text)?;
    app.records_changed();
    Ok(renamed)
}

#[tauri::command]
pub fn delete_terms(app: Core, ids: Vec<i64>) -> Reply<()> {
    app.with_db(|db| db.delete_terms(&ids)).map_err(text)?;
    app.records_changed();
    Ok(())
}

// ---- Server --------------------------------------------------------------------------------------------------------

#[tauri::command]
pub fn address_problem(address: &str) -> Option<AddressProblem> {
    parse_address(address).err()
}

#[tauri::command]
pub async fn check_server(app: Core<'_>, server: ServerSettings) -> Result<ServerCheck, ()> {
    Ok(match Gateway::new(app.http.clone(), &server) {
        Ok(gateway) => gateway.check().await,
        Err(_) => ServerCheck::BadAddress,
    })
}

#[tauri::command]
pub fn local_server(app: Core) -> Status {
    app.server.status()
}

#[tauri::command]
pub fn use_local_server(app: Core, folder: Option<PathBuf>) -> Reply<Settings> {
    let folder = match folder {
        Some(folder) if local_server::is_gateway(&folder) => folder,
        Some(_) => return Err("not a gateway folder".into()),
        None => local_server::install_sources(&app).map_err(text)?,
    };
    let mut settings = app.settings();
    settings.server = local_server::connection(&folder, &settings.server).map_err(text)?;
    let saved = app.save_settings(settings).map_err(text)?;
    local_server::start(&app);
    Ok(saved)
}

#[tauri::command]
pub fn start_local_server(app: Core) {
    local_server::start(&app);
}

#[tauri::command]
pub fn stop_local_server(app: Core) -> Reply<()> {
    app.server.stop(&app)
}

#[tauri::command]
pub fn open_server_log(app: Core) -> Reply<()> {
    let path = local_server::log_path(&app);
    app.handle.opener().open_path(path.to_string_lossy(), None::<&str>).map_err(text)
}

#[tauri::command]
pub async fn pick_server_folder(handle: AppHandle) -> Option<PathBuf> {
    let picked = blocking(move || handle.dialog().file().blocking_pick_folder()).await??.into_path().ok()?;
    // Picking the repository instead of its `server` folder is an easy mistake.
    let inner = picked.join("server");
    Some(if !local_server::is_gateway(&picked) && local_server::is_gateway(&inner) { inner } else { picked })
}

#[tauri::command]
pub fn found_server_folders(app: Core) -> Vec<PathBuf> {
    local_server::found_folders(&app)
}

// ---- Microphone ----------------------------------------------------------------------------------------------------

#[tauri::command]
pub async fn microphones() -> Vec<String> {
    blocking(recorder::microphones).await.unwrap_or_default()
}

#[tauri::command]
pub async fn start_mic_test(app: Core<'_>) -> Result<(), ErrorKind> {
    let app = app.inner().clone();
    blocking(move || {
        let mut test = app.mic_test.lock().unwrap();
        *test = None;
        let levels = app.clone();
        let name = app.settings().microphone;
        *test = Some(Recording::start(name, Box::new(move |bars| levels.publish_levels(bars)), Box::new(|| ()))?);
        Ok(())
    })
    .await
    .unwrap_or(Err(ErrorKind::AudioFailed))
}

#[tauri::command]
pub async fn stop_mic_test(app: Core<'_>) -> Result<(), ()> {
    let app = app.inner().clone();
    blocking(move || drop(app.mic_test.lock().unwrap().take())).await;
    Ok(())
}

#[tauri::command]
pub fn open_mic_settings(app: Core) -> Reply<()> {
    #[cfg(windows)]
    return app.handle.opener().open_url("ms-settings:privacy-microphone", None::<&str>).map_err(text);
    #[cfg(not(windows))]
    return std::process::Command::new("gnome-control-center").arg("sound").spawn().map(drop).map_err(|e| {
        log::warn!("{}: {e}", app.handle.package_info().name);
        text(e)
    });
}

// ---- Shortcuts and permission --------------------------------------------------------------------------------------

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum ShortcutField {
    Dictate,
    Edit,
    Translate,
}

#[tauri::command]
pub fn shortcut_problem(app: Core, shortcuts: Shortcuts, field: ShortcutField) -> Option<Problem> {
    let Shortcuts { dictate, edit, translate } = &shortcuts;
    let (wanted, others) = match field {
        ShortcutField::Dictate => (dictate, [edit.as_str(), translate.as_str()]),
        ShortcutField::Edit => (edit, [dictate.as_str(), translate.as_str()]),
        ShortcutField::Translate => (translate, [dictate.as_str(), edit.as_str()]),
    };
    app.hotkeys.problem(&app, wanted, others)
}

#[tauri::command]
pub fn pause_shortcuts(app: Core, paused: bool) {
    app.hotkeys.pause(&app, paused);
}

#[tauri::command]
pub async fn paste_permission() -> bool {
    desk::paste_permission().await
}

#[tauri::command]
pub async fn request_paste_permission() -> bool {
    desk::request_paste_permission().await
}

// ---- Session -------------------------------------------------------------------------------------------------------

#[tauri::command]
pub fn start_session(app: Core, action: Action, target: Option<LanguageCode>) {
    app.send(Msg::Start { action, target });
}

#[tauri::command]
pub fn set_target(app: Core, target: LanguageCode) {
    app.send(Msg::SetTarget(target));
}

#[tauri::command]
pub fn stop_session(app: Core) {
    app.send(Msg::Stop);
}

#[tauri::command]
pub fn cancel_session(app: Core) {
    app.send(Msg::Cancel);
}

#[tauri::command]
pub fn retry_session(app: Core) {
    app.send(Msg::Retry);
}

#[tauri::command]
pub fn undo_insert(app: Core) {
    app.send(Msg::Undo);
}

#[tauri::command]
pub fn session(app: Core) -> View {
    app.session()
}

#[tauri::command]
pub async fn copy_text(text: String) -> Result<(), String> {
    match blocking(move || desk::copy_text(&text)).await {
        Some(true) => Ok(()),
        _ => Err("cannot use the clipboard".into()),
    }
}

// ---- Windows -------------------------------------------------------------------------------------------------------

#[tauri::command]
pub fn fit_overlay(handle: AppHandle, width: f64, height: f64, place: bool) -> Reply<()> {
    shell::fit_overlay(&handle, width, height, place).map_err(text)
}

/// Async, because creating a window inside a synchronous command deadlocks on Windows.
#[tauri::command]
pub async fn open_main(app: Core<'_>, page: Option<String>) -> Result<(), ()> {
    shell::open_main(&app, page.as_deref());
    Ok(())
}

pub fn commands() -> impl Fn(tauri::ipc::Invoke) -> bool + Send + Sync + 'static {
    tauri::generate_handler![
        platform,
        get_settings,
        save_settings,
        history,
        delete_entry,
        clear_history,
        expired_count,
        retry_entry,
        entry_audio,
        stats,
        terms,
        add_term,
        rename_term,
        delete_terms,
        address_problem,
        check_server,
        local_server,
        use_local_server,
        start_local_server,
        stop_local_server,
        open_server_log,
        pick_server_folder,
        found_server_folders,
        microphones,
        start_mic_test,
        stop_mic_test,
        open_mic_settings,
        shortcut_problem,
        pause_shortcuts,
        paste_permission,
        request_paste_permission,
        start_session,
        set_target,
        stop_session,
        cancel_session,
        retry_session,
        undo_insert,
        session,
        copy_text,
        fit_overlay,
        open_main
    ]
}
