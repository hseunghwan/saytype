//! The windows and the tray icon.
use crate::app::{App, Shared};
use crate::engine::{Action, Msg};
use saytype_core::settings::{Appearance, UiLanguage};
use tauri::menu::{Menu, MenuItem, PredefinedMenuItem};
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{
    AppHandle, Emitter, LogicalSize, Manager, PhysicalPosition, Theme, WebviewUrl, WebviewWindow, WebviewWindowBuilder,
    WindowEvent,
};

const MAIN: &str = "main";
const OVERLAY: &str = "overlay";
const TRAY: &str = "tray";
/// Space between the overlay and the bottom of the work area.
const OVERLAY_MARGIN: f64 = 24.0;
/// Holds the largest bar and its shadow. On Linux a window with a web page in it is never lower than 200.
const OVERLAY_SIZE: (f64, f64) = (520.0, 200.0);

/// For events that arrive on the main thread. Windows can lock up when a window is created inside one of them.
pub fn open_main_later(app: &Shared) {
    let app = app.clone();
    std::thread::spawn(move || open_main(&app, None));
}

pub fn open_main(app: &Shared, page: Option<&str>) {
    let handle = &app.handle;
    if let Some(window) = handle.get_webview_window(MAIN) {
        let _ = window.unminimize();
        let _ = window.show();
        let _ = window.set_focus();
        if let Some(page) = page {
            let _ = window.emit("navigate", page);
        }
        return;
    }
    let url = page.map_or("index.html".into(), |page| format!("index.html?page={page}"));
    let theme = match app.settings().appearance {
        Appearance::System => None,
        Appearance::Light => Some(Theme::Light),
        Appearance::Dark => Some(Theme::Dark),
    };
    let built = WebviewWindowBuilder::new(handle, MAIN, WebviewUrl::App(url.into()))
        .title("SayType")
        .inner_size(980.0, 700.0)
        .min_inner_size(760.0, 560.0)
        .center()
        .theme(theme)
        .build();
    let window = match built {
        Ok(window) => window,
        Err(error) => return log::error!("cannot open the window: {error}"),
    };
    let app = app.clone();
    window.on_window_event(move |event| {
        if matches!(event, WindowEvent::Destroyed) {
            // The page had no chance to end what it started.
            let app = app.clone();
            std::thread::spawn(move || {
                drop(app.mic_test.lock().unwrap().take());
                app.hotkeys.pause(&app, false);
            });
        }
    });
}

pub fn create_overlay(handle: &AppHandle) -> tauri::Result<()> {
    WebviewWindowBuilder::new(handle, OVERLAY, WebviewUrl::App("overlay.html".into()))
        .title("SayType")
        .inner_size(OVERLAY_SIZE.0, OVERLAY_SIZE.1)
        .decorations(false)
        .transparent(true)
        .shadow(false)
        .resizable(false)
        .always_on_top(true)
        .visible_on_all_workspaces(true)
        .skip_taskbar(true)
        .focusable(false)
        .focused(false)
        .visible(false)
        .build()?;
    Ok(())
}

/// Shows the overlay, and lets clicks through everywhere but the middle of its bottom edge, where the bar is.
/// Zero hides it. The window itself keeps its size, because it cannot change at the same moment as the page in it.
/// `place` brings it to the screen the mouse is on, which also happens whenever it was hidden.
pub fn fit_overlay(handle: &AppHandle, width: f64, height: f64, place: bool) -> tauri::Result<()> {
    let Some(window) = handle.get_webview_window(OVERLAY) else { return Ok(()) };
    if width < 1.0 || height < 1.0 {
        return window.hide();
    }
    let hidden = !window.is_visible()?;
    if hidden || place {
        place_overlay(handle, &window)?;
    }
    if hidden {
        window.show()?;
        window.set_always_on_top(true)?;
    }
    let (full_width, full_height) = OVERLAY_SIZE;
    let (width, height) = (width.min(full_width), height.min(full_height));
    take_clicks(&window, (full_width - width) / 2.0, full_height - height, width, height)
}

/// Centred at the bottom of the screen the mouse is on.
fn place_overlay(handle: &AppHandle, window: &WebviewWindow) -> tauri::Result<()> {
    let cursor = handle.cursor_position().unwrap_or_default();
    let Some(monitor) = handle.monitor_from_point(cursor.x, cursor.y)?.or(handle.primary_monitor()?) else { return Ok(()) };
    let (width, height) = OVERLAY_SIZE;
    let scale = monitor.scale_factor();
    let area = monitor.work_area();
    let x = f64::from(area.position.x) + (f64::from(area.size.width) - width * scale) / 2.0;
    let y = f64::from(area.position.y) + f64::from(area.size.height) - (height + OVERLAY_MARGIN) * scale;
    window.set_position(PhysicalPosition::new(x.round(), y.round()))?;
    window.set_size(LogicalSize::new(width, height))
}

#[cfg(windows)]
fn take_clicks(window: &WebviewWindow, x: f64, y: f64, width: f64, height: f64) -> tauri::Result<()> {
    use windows::Win32::Graphics::Gdi::{CreateRectRgn, SetWindowRgn};
    let scale = window.scale_factor()?;
    let px = |value: f64| (value * scale).round() as i32;
    let hwnd = window.hwnd()?;
    // The window owns the region from here on.
    unsafe {
        let region = CreateRectRgn(px(x), px(y), px(x + width), px(y + height));
        SetWindowRgn(hwnd, Some(region), true);
    }
    Ok(())
}

#[cfg(target_os = "linux")]
fn take_clicks(window: &WebviewWindow, x: f64, y: f64, width: f64, height: f64) -> tauri::Result<()> {
    use gtk::cairo::{RectangleInt, Region};
    use gtk::prelude::WidgetExt;
    let area = RectangleInt::new(x.floor() as i32, y.floor() as i32, width.ceil() as i32, height.ceil() as i32);
    window.gtk_window()?.input_shape_combine_region(Some(&Region::create_rectangle(&area)));
    Ok(())
}

pub fn speaks_korean(app: &App) -> bool {
    match app.settings().ui_language {
        Some(language) => language == UiLanguage::Ko,
        None => sys_locale::get_locale().is_some_and(|l| l.starts_with("ko")),
    }
}

fn menu(app: &App) -> tauri::Result<Menu<tauri::Wry>> {
    let (open, dictate, quit) =
        if speaks_korean(app) { ("SayType 열기", "받아쓰기", "종료") } else { ("Open SayType", "Dictate", "Quit") };
    let handle = &app.handle;
    Menu::with_items(
        handle,
        &[
            &MenuItem::with_id(handle, "open", open, true, None::<&str>)?,
            &MenuItem::with_id(handle, "dictate", dictate, true, None::<&str>)?,
            &PredefinedMenuItem::separator(handle)?,
            &MenuItem::with_id(handle, "quit", quit, true, None::<&str>)?,
        ],
    )
}

pub fn create_tray(app: &Shared) -> tauri::Result<()> {
    let (clicks, picks) = (app.clone(), app.clone());
    let mut tray = TrayIconBuilder::with_id(TRAY).tooltip("SayType").menu(&menu(app)?).show_menu_on_left_click(false);
    if let Some(icon) = app.handle.default_window_icon() {
        tray = tray.icon(icon.clone());
    }
    tray.on_tray_icon_event(move |_, event| {
        if let TrayIconEvent::Click { button: MouseButton::Left, button_state: MouseButtonState::Up, .. } = event {
            open_main_later(&clicks);
        }
    })
    .on_menu_event(move |handle, event| match event.id().as_ref() {
        "open" => open_main_later(&picks),
        "dictate" => picks.send(Msg::Start { action: Action::Dictate, target: None }),
        "quit" => handle.exit(0),
        _ => {}
    })
    .build(&app.handle)?;
    Ok(())
}

/// Call after the app language changed.
pub fn refresh_tray(app: &App) {
    if let (Some(tray), Ok(menu)) = (app.handle.tray_by_id(TRAY), menu(app)) {
        let _ = tray.set_menu(Some(menu));
    }
}
