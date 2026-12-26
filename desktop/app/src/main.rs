#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod api;
mod app;
mod desk;
mod engine;
#[cfg_attr(windows, path = "hotkeys_windows.rs")]
#[cfg_attr(target_os = "linux", path = "hotkeys_linux.rs")]
mod hotkeys;
mod learn;
mod local_server;
mod recorder;
mod shell;

use app::{App, Shared};
use engine::{Action, Engine, Msg};
use tauri::{Manager, RunEvent};
use tauri_plugin_autostart::MacosLauncher;

/// Starts without a window, as it does at login.
const HIDDEN: &str = "--hidden";
/// `saytype --press dictate` acts like the shortcut. Desktops without global shortcuts bind their own key to it.
const PRESS: &str = "--press";

fn pressed(arguments: &[String]) -> Option<Action> {
    let at = arguments.iter().position(|a| a == PRESS)?;
    Action::parse(arguments.get(at + 1)?)
}

fn main() {
    #[cfg(target_os = "linux")]
    {
        let arguments: Vec<String> = std::env::args().collect();
        if arguments.get(1).is_some_and(|a| a == PRESS) && arguments.get(2).is_some_and(|a| hotkeys::hand_over(a)) {
            return;
        }
        // GNOME lets only X11 windows float above others and share the clipboard from the background.
        // Nothing else runs yet, so changing the environment is safe.
        unsafe { std::env::set_var("GDK_BACKEND", "x11") };
    }
    let builder = tauri::Builder::default()
        // First, so a second start ends before it touches anything.
        .plugin(tauri_plugin_single_instance::init(|handle, arguments, _| {
            let Some(app) = handle.try_state::<Shared>() else { return };
            match pressed(&arguments) {
                Some(action) => app.send(Msg::Press(action, std::time::Instant::now())),
                None => shell::open_main_later(&app),
            }
        }))
        .plugin(tauri_plugin_autostart::init(MacosLauncher::LaunchAgent, Some(vec![HIDDEN])))
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_opener::init());
    #[cfg(windows)]
    let builder = builder.plugin(tauri_plugin_global_shortcut::Builder::new().build());

    let program = builder
        .setup(|tauri_app| {
            let handle = tauri_app.handle().clone();
            // A second copy for testing keeps its own data.
            let dir = match std::env::var_os("SAYTYPE_DATA_DIR") {
                Some(dir) => dir.into(),
                None => handle.path().app_data_dir()?,
            };
            std::fs::create_dir_all(&dir)?;
            start_log(&dir);
            let (queue, messages) = tokio::sync::mpsc::unbounded_channel();
            let app = App::open(handle.clone(), dir, queue.clone())?;
            tauri_app.manage(app.clone());
            #[cfg(target_os = "linux")]
            {
                desk::set_data_dir(&app.dir);
                tauri::async_runtime::spawn(desk::watch_focus());
                hotkeys::listen(&app)?;
            }
            let records = app.clone();
            tauri::async_runtime::spawn(async move {
                // SayType can run for weeks, so the retention setting needs a regular look.
                loop {
                    tokio::time::sleep(std::time::Duration::from_secs(60 * 60)).await;
                    let records = records.clone();
                    engine::blocking(move || records.sweep()).await;
                }
            });
            Engine::spawn(app.clone(), queue, messages);
            shell::create_tray(&app)?;
            shell::create_overlay(&handle)?;
            let settings = app.settings();
            app.hotkeys.apply(&app, &settings.shortcuts);
            if settings.server.local_folder.is_some() {
                local_server::start(&app);
            }
            if settings.onboarding.finished {
                api::apply_autostart(&app);
            }
            if !settings.onboarding.finished || !std::env::args().any(|a| a == HIDDEN) {
                shell::open_main(&app, None);
            }
            Ok(())
        })
        .invoke_handler(api::commands())
        .build(tauri::generate_context!());

    match program {
        Ok(program) => program.run(|handle, event| match event {
            // Closing the last window leaves SayType in the tray. Only an exit code means the user chose Quit.
            RunEvent::ExitRequested { code: None, api, .. } => api.prevent_exit(),
            RunEvent::Exit => {
                if let Some(app) = handle.try_state::<Shared>() {
                    app.server.kill();
                }
            }
            _ => {}
        }),
        Err(error) => {
            eprintln!("SayType cannot start: {error}");
            std::process::exit(1);
        }
    }
}

fn start_log(dir: &std::path::Path) {
    use simplelog::{ConfigBuilder, LevelFilter, WriteLogger};
    if let Ok(file) = std::fs::File::create(dir.join("saytype.log")) {
        let config = ConfigBuilder::new().set_time_format_rfc3339().add_filter_allow_str("saytype").build();
        let _ = WriteLogger::init(if cfg!(debug_assertions) { LevelFilter::Debug } else { LevelFilter::Info }, config, file);
    }
}
