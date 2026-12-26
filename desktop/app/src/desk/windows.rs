// Almost every line here calls Windows, so a block around each call would only add noise.
#![allow(unsafe_op_in_unsafe_fn)]

use super::{Field, MAX_SIDE, Turn, Window};
use std::ffi::c_void;
use std::path::Path;
use std::sync::Mutex;
use std::sync::mpsc::{Sender, channel};
use std::thread::{sleep, spawn};
use std::time::{Duration, Instant};
use windows::Win32::Foundation::{CloseHandle, GlobalFree, HANDLE, HGLOBAL, HWND, LPARAM, WPARAM};
use windows::Win32::Security::TOKEN_QUERY;
use windows::Win32::Storage::FileSystem::{GetFileVersionInfoSizeW, GetFileVersionInfoW, VerQueryValueW};
use windows::Win32::System::Com::{CLSCTX_INPROC_SERVER, COINIT_MULTITHREADED, CoCreateInstance, CoInitializeEx};
use windows::Win32::System::DataExchange::{
    CloseClipboard, EmptyClipboard, EnumClipboardFormats, GetClipboardData, GetClipboardSequenceNumber, OpenClipboard,
    RegisterClipboardFormatW, SetClipboardData,
};
use windows::Win32::System::Memory::{GMEM_MOVEABLE, GlobalAlloc, GlobalLock, GlobalSize, GlobalUnlock};
use windows::Win32::System::Threading::{
    OpenProcess, OpenProcessToken, PROCESS_NAME_WIN32, PROCESS_QUERY_LIMITED_INFORMATION, QueryFullProcessImageNameW,
};
use windows::Win32::UI::Accessibility::{
    CUIAutomation, IUIAutomation, IUIAutomationElement, IUIAutomationTextPattern, IUIAutomationTextRange,
    IUIAutomationValuePattern, TextPatternRangeEndpoint_End, TextPatternRangeEndpoint_Start, TextUnit_Character,
    UIA_EditControlTypeId, UIA_TextPatternId, UIA_ValuePatternId,
};
use windows::Win32::UI::Controls::{EM_GETSEL, EM_SETSEL};
use windows::Win32::UI::Input::KeyboardAndMouse::{
    GetAsyncKeyState, INPUT, INPUT_0, INPUT_KEYBOARD, KEYBDINPUT, KEYEVENTF_EXTENDEDKEY, KEYEVENTF_KEYUP, SendInput, VIRTUAL_KEY,
    VK_A, VK_CONTROL, VK_INSERT, VK_LCONTROL, VK_LMENU, VK_LSHIFT, VK_LWIN, VK_RCONTROL, VK_RMENU, VK_RSHIFT, VK_RWIN, VK_V,
    VK_Z,
};
use windows::Win32::UI::WindowsAndMessaging::{
    GetClassNameW, GetForegroundWindow, GetWindowThreadProcessId, SMTO_ABORTIFHUNG, SendMessageTimeoutW,
};
use windows::core::{HSTRING, PWSTR, Result};

/// An app that does not answer in this time counts as unreadable.
const READ_TIMEOUT: Duration = Duration::from_millis(400);
const RELEASE_TIMEOUT: Duration = Duration::from_millis(1_500);
/// Apps read the clipboard some time after Ctrl+V arrives. Restoring it earlier would paste the old content.
const RESTORE_DELAY: Duration = Duration::from_millis(700);
const MAX_SAVED_BYTES: usize = 256 << 20;

// ---- Reading -------------------------------------------------------------------------------------------------------

pub fn window() -> Window {
    let hwnd = unsafe { GetForegroundWindow() };
    Window { id: hwnd.0 as u64, app: app_name(hwnd) }
}

type Job = Box<dyn FnOnce(&IUIAutomation) + Send>;

/// UI Automation objects stay on one thread. A stuck app then blocks that thread only, and a new one replaces it.
static WORKER: Mutex<Option<Sender<Job>>> = Mutex::new(None);

fn ask<T: Send + 'static>(work: impl FnOnce(&IUIAutomation) -> Result<T> + Send + 'static) -> Option<T> {
    let mut worker = WORKER.lock().unwrap();
    let sender = worker.get_or_insert_with(start_worker);
    let (reply, answer) = channel();
    let job: Job = Box::new(move |automation| {
        let _ = reply.send(work(automation));
    });
    if sender.send(job).is_ok()
        && let Ok(result) = answer.recv_timeout(READ_TIMEOUT)
    {
        return result.ok();
    }
    *worker = None;
    None
}

fn start_worker() -> Sender<Job> {
    let (sender, jobs) = channel::<Job>();
    spawn(move || {
        let automation: Result<IUIAutomation> = unsafe {
            let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
            CoCreateInstance(&CUIAutomation, None, CLSCTX_INPROC_SERVER)
        };
        match automation {
            Ok(automation) => jobs.into_iter().for_each(|job| job(&automation)),
            Err(error) => log::error!("UI Automation: {error}"),
        }
    });
    sender
}

/// The focused field, or `None` when the app does not describe it.
pub fn field() -> Option<Field> {
    ask(|automation| unsafe { read_focused(automation) }).flatten()
}

unsafe fn read_focused(automation: &IUIAutomation) -> Result<Option<Field>> {
    let element = automation.GetFocusedElement()?;
    let id = element.CurrentNativeWindowHandle().map(|h| h.0 as u64).unwrap_or(0);
    let mut field =
        Field { id: format!("{id}/{}/{:?}", element.CurrentProcessId()?, runtime_id(&element)), ..Default::default() };
    if element.CurrentIsPassword()?.as_bool() {
        return Ok(Some(Field { password: true, ..field }));
    }
    if is_terminal(&element) {
        // The text is the whole screen, which is not what a dictation continues or an edit changes.
        return Ok(Some(field));
    }
    let kind = element.CurrentControlType()?;
    let value: Option<IUIAutomationValuePattern> = element.GetCurrentPatternAs(UIA_ValuePatternId).ok();
    field.read_only = value.as_ref().is_some_and(|v| v.CurrentIsReadOnly().is_ok_and(|r| r.as_bool()));
    if let Ok(pattern) = element.GetCurrentPatternAs::<IUIAutomationTextPattern>(UIA_TextPatternId) {
        let selection = pattern.GetSelection()?;
        if selection.Length()? > 0 {
            read_around(&pattern.DocumentRange()?, &selection.GetElement(0)?, &mut field)?;
            return Ok(Some(field));
        }
    }
    let Some(value) = value.filter(|_| kind == UIA_EditControlTypeId) else { return Ok(None) };
    let text = value.CurrentValue()?.to_string();
    match classic_selection(&element) {
        Some((start, end)) => {
            let units: Vec<u16> = text.encode_utf16().collect();
            let part = |from: usize, to: usize| {
                let to = to.min(units.len());
                clean(String::from_utf16_lossy(&units[from.min(to)..to]))
            };
            let side = |text: String| text.chars().count() <= MAX_SIDE;
            field.before = part(0, start);
            field.selected = part(start, end);
            field.after = part(end, units.len());
            field.complete = side(field.before.clone()) && side(field.after.clone());
        }
        None => {
            field.before = clean(text);
            field.complete = field.before.chars().count() <= MAX_SIDE;
            field.cursor_unknown = true;
        }
    }
    Ok(Some(field))
}

unsafe fn is_terminal(element: &IUIAutomationElement) -> bool {
    let control = element.CurrentClassName().map(|c| c.to_string()).unwrap_or_default();
    control.starts_with("TermControl") || class_name(GetForegroundWindow()) == "ConsoleWindowClass"
}

/// The selection of a plain Windows text box, which reports it by message instead of by UI Automation.
unsafe fn classic_selection(element: &IUIAutomationElement) -> Option<(usize, usize)> {
    let hwnd = element.CurrentNativeWindowHandle().ok()?;
    if !class_name(hwnd).to_lowercase().contains("edit") {
        return None;
    }
    let (mut start, mut end) = (0u32, 0u32);
    let (from, to) = (WPARAM(&raw mut start as usize), LPARAM(&raw mut end as isize));
    let sent = SendMessageTimeoutW(hwnd, EM_GETSEL, from, to, SMTO_ABORTIFHUNG, READ_TIMEOUT.as_millis() as u32 / 2, None);
    (sent.0 != 0 && start <= end).then_some((start as usize, end as usize))
}

unsafe fn read_around(document: &IUIAutomationTextRange, selection: &IUIAutomationTextRange, field: &mut Field) -> Result<()> {
    let limit = MAX_SIDE as i32;
    field.selected = clean(selection.GetText(-1)?.to_string());

    let before = selection.Clone()?;
    before.MoveEndpointByRange(TextPatternRangeEndpoint_End, selection, TextPatternRangeEndpoint_Start)?;
    before.MoveEndpointByUnit(TextPatternRangeEndpoint_Start, TextUnit_Character, -limit)?;
    field.before = clean(before.GetText(-1)?.to_string());

    let after = selection.Clone()?;
    after.MoveEndpointByRange(TextPatternRangeEndpoint_Start, selection, TextPatternRangeEndpoint_End)?;
    after.MoveEndpointByUnit(TextPatternRangeEndpoint_End, TextUnit_Character, limit)?;
    field.after = clean(after.GetText(-1)?.to_string());

    field.complete = before.CompareEndpoints(TextPatternRangeEndpoint_Start, document, TextPatternRangeEndpoint_Start)? <= 0
        && after.CompareEndpoints(TextPatternRangeEndpoint_End, document, TextPatternRangeEndpoint_End)? >= 0;
    Ok(())
}

/// Browsers mark embedded objects and empty paragraphs with characters that are not text.
fn clean(text: String) -> String {
    text.replace("\r\n", "\n").replace('\r', "\n").replace(['\u{FFFC}', '\u{200B}'], "")
}

unsafe fn runtime_id(element: &IUIAutomationElement) -> Vec<i32> {
    use windows::Win32::System::Com::SAFEARRAY;
    use windows::Win32::System::Ole::{SafeArrayDestroy, SafeArrayGetElement, SafeArrayGetLBound, SafeArrayGetUBound};
    let Ok(array) = element.GetRuntimeId() else { return vec![] };
    let array: *const SAFEARRAY = array;
    let mut out = vec![];
    if let (Ok(low), Ok(high)) = (SafeArrayGetLBound(array, 1), SafeArrayGetUBound(array, 1)) {
        for index in low..=high {
            let mut value = 0i32;
            if SafeArrayGetElement(array, &index, (&raw mut value).cast()).is_ok() {
                out.push(value);
            }
        }
    }
    let _ = SafeArrayDestroy(array);
    out
}

/// The name in the program's version information, such as "Notepad", or its file name.
fn app_name(hwnd: HWND) -> Option<String> {
    unsafe {
        let mut process = 0;
        GetWindowThreadProcessId(hwnd, Some(&mut process));
        let handle = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, process).ok()?;
        let mut buffer = [0u16; 1024];
        let mut length = buffer.len() as u32;
        let named = QueryFullProcessImageNameW(handle, PROCESS_NAME_WIN32, PWSTR(buffer.as_mut_ptr()), &mut length);
        let _ = CloseHandle(handle);
        named.ok()?;
        let path = String::from_utf16_lossy(&buffer[..length as usize]);
        file_description(&path).or_else(|| Path::new(&path).file_stem()?.to_str().map(Into::into))
    }
}

unsafe fn file_description(path: &str) -> Option<String> {
    let path = HSTRING::from(path);
    let size = GetFileVersionInfoSizeW(&path, None);
    if size == 0 {
        return None;
    }
    let mut data = vec![0u8; size as usize];
    GetFileVersionInfoW(&path, None, size, data.as_mut_ptr().cast()).ok()?;
    let query = |key: &str| -> Option<(*const u16, usize)> {
        let mut value: *mut c_void = std::ptr::null_mut();
        let mut length = 0;
        let found = VerQueryValueW(data.as_ptr().cast(), &HSTRING::from(key), &mut value, &mut length);
        (found.as_bool() && length > 0).then_some((value as *const u16, length as usize))
    };
    let (translation, _) = query("\\VarFileInfo\\Translation")?;
    let (language, codepage) = (*translation, *translation.add(1));
    let (text, length) = query(&format!("\\StringFileInfo\\{language:04x}{codepage:04x}\\FileDescription"))?;
    let name = String::from_utf16_lossy(std::slice::from_raw_parts(text, length));
    let name = name.trim_end_matches('\0').trim();
    (!name.is_empty()).then(|| name.to_string())
}

// ---- Keys ----------------------------------------------------------------------------------------------------------

/// Presses `key` with Ctrl in the window `home`. The user may still hold the shortcut's own modifiers, so this waits for
/// them first, and checks afterwards that the user has not switched to another window meanwhile.
fn press_ctrl(key: VIRTUAL_KEY, home: u64) -> bool {
    release_modifiers();
    let front = unsafe { GetForegroundWindow() };
    if front.0 as u64 != home || unsafe { runs_as_administrator(front) } {
        return false;
    }
    let events = [event(VK_CONTROL, false), event(key, false), event(key, true), event(VK_CONTROL, true)];
    unsafe { SendInput(&events, size_of::<INPUT>() as i32) == events.len() as u32 }
}

/// Windows drops keys sent to a program with more rights and still reports success. Such a program does not let this one
/// read its token either.
unsafe fn runs_as_administrator(hwnd: HWND) -> bool {
    let mut process = 0;
    GetWindowThreadProcessId(hwnd, Some(&mut process));
    let Ok(handle) = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, process) else { return true };
    let mut token = HANDLE::default();
    let opened = OpenProcessToken(handle, TOKEN_QUERY, &mut token);
    if opened.is_ok() {
        let _ = CloseHandle(token);
    }
    let _ = CloseHandle(handle);
    opened.is_err()
}

fn release_modifiers() {
    const MODIFIERS: [VIRTUAL_KEY; 8] = [VK_LCONTROL, VK_RCONTROL, VK_LMENU, VK_RMENU, VK_LSHIFT, VK_RSHIFT, VK_LWIN, VK_RWIN];
    let held = || MODIFIERS.into_iter().filter(|k| unsafe { GetAsyncKeyState(k.0.into()) } < 0).collect::<Vec<_>>();
    let start = Instant::now();
    while !held().is_empty() && start.elapsed() < RELEASE_TIMEOUT {
        sleep(Duration::from_millis(10));
    }
    let events: Vec<_> = held().into_iter().map(|k| event(k, true)).collect();
    if !events.is_empty() {
        unsafe { SendInput(&events, size_of::<INPUT>() as i32) };
    }
}

fn event(key: VIRTUAL_KEY, up: bool) -> INPUT {
    let mut flags = if up { KEYEVENTF_KEYUP } else { Default::default() };
    if key == VK_INSERT {
        flags |= KEYEVENTF_EXTENDEDKEY; // Without this it is the 0 key of the number pad.
    }
    let ki = KEYBDINPUT { wVk: key, dwFlags: flags, ..Default::default() };
    INPUT { r#type: INPUT_KEYBOARD, Anonymous: INPUT_0 { ki } }
}

pub fn select_all(home: u64) -> bool {
    press_ctrl(VK_A, home)
}

/// Selects everything without the keyboard, for text boxes that ignore Ctrl+A.
pub fn select_all_directly() -> bool {
    let done = ask(|automation| unsafe {
        let element = automation.GetFocusedElement()?;
        if let Ok(pattern) = element.GetCurrentPatternAs::<IUIAutomationTextPattern>(UIA_TextPatternId) {
            return pattern.DocumentRange()?.Select();
        }
        let hwnd = element.CurrentNativeWindowHandle()?;
        SendMessageTimeoutW(hwnd, EM_SETSEL, WPARAM(0), LPARAM(-1), SMTO_ABORTIFHUNG, 200, None);
        Ok(())
    });
    done.is_some()
}

pub fn undo(home: u64) -> bool {
    press_ctrl(VK_Z, home)
}

// ---- Clipboard -----------------------------------------------------------------------------------------------------

/// Pastes `text` in the focused field of the window `home`. The clipboard gets its old content back a moment later.
pub fn paste(text: &str, home: u64, _over_selection: bool) -> bool {
    let turn = Turn::take();
    let Some(saved) = save_clipboard() else { return false };
    if !set_text(text, true) {
        return false;
    }
    let ours = unsafe { GetClipboardSequenceNumber() };
    let sent = press_ctrl(VK_V, home);
    spawn(move || {
        sleep(RESTORE_DELAY);
        if unsafe { GetClipboardSequenceNumber() } == ours {
            restore_clipboard(saved);
        }
        drop(turn);
    });
    sent
}

/// Copies the selection of an app that does not describe its text. `None` when nothing is selected.
/// Uses Ctrl+Insert, because Ctrl+C would stop a program running in a terminal.
pub fn copy_selection(home: u64) -> Option<String> {
    let _turn = Turn::take();
    let saved = save_clipboard()?;
    let before = unsafe { GetClipboardSequenceNumber() };
    if !press_ctrl(VK_INSERT, home) {
        return None;
    }
    let start = Instant::now();
    while unsafe { GetClipboardSequenceNumber() } == before {
        if start.elapsed() > Duration::from_millis(400) {
            return None;
        }
        sleep(Duration::from_millis(10));
    }
    sleep(Duration::from_millis(30));
    let text = with_clipboard(|| read_format(CF_UNICODETEXT)).flatten().map(|bytes| {
        let units: Vec<u16> = bytes.as_chunks().0.iter().map(|b| u16::from_le_bytes(*b)).take_while(|u| *u != 0).collect();
        String::from_utf16_lossy(&units).replace("\r\n", "\n")
    });
    restore_clipboard(saved);
    text.filter(|t| super::is_selection(t))
}

pub fn copy_text(text: &str) -> bool {
    let _turn = Turn::take();
    set_text(text, false)
}

fn class_name(hwnd: HWND) -> String {
    let mut name = [0u16; 128];
    let length = unsafe { GetClassNameW(hwnd, &mut name) }.max(0) as usize;
    String::from_utf16_lossy(&name[..length])
}

const CF_UNICODETEXT: u32 = 13;

type Saved = Vec<(u32, Vec<u8>)>;

fn with_clipboard<T>(work: impl FnOnce() -> T) -> Option<T> {
    for _ in 0..20 {
        if unsafe { OpenClipboard(None) }.is_ok() {
            let result = work();
            let _ = unsafe { CloseClipboard() };
            return Some(result);
        }
        sleep(Duration::from_millis(15));
    }
    None
}

/// Everything on the clipboard, or `None` when another program does not let go of it.
fn save_clipboard() -> Option<Saved> {
    with_clipboard(|| {
        let mut saved: Saved = vec![];
        let mut total = 0;
        let mut format = 0;
        loop {
            format = unsafe { EnumClipboardFormats(format) };
            if format == 0 {
                return saved;
            }
            // These hold drawing handles, not memory. Windows rebuilds the common ones from the formats that are kept.
            let is_handle = matches!(format, 2 | 3 | 9 | 14 | 0x80..=0x8E | 0x300..=0x3FF);
            if let Some(bytes) = (!is_handle).then(|| read_format(format)).flatten()
                && total + bytes.len() <= MAX_SAVED_BYTES
            {
                total += bytes.len();
                saved.push((format, bytes));
            }
        }
    })
}

fn restore_clipboard(saved: Saved) {
    with_clipboard(|| {
        let _ = unsafe { EmptyClipboard() };
        for (format, bytes) in &saved {
            write_format(*format, bytes);
        }
    });
}

/// `private` keeps the text out of clipboard history and cloud sync.
fn set_text(text: &str, private: bool) -> bool {
    let units: Vec<u16> = text.replace("\r\n", "\n").replace('\n', "\r\n").encode_utf16().chain([0]).collect();
    let bytes: Vec<u8> = units.iter().flat_map(|u| u.to_le_bytes()).collect();
    with_clipboard(|| {
        let _ = unsafe { EmptyClipboard() };
        if private {
            for name in
                ["ExcludeClipboardContentFromMonitorProcessing", "CanIncludeInClipboardHistory", "CanUploadToCloudClipboard"]
            {
                write_format(format_id(name), &0u32.to_le_bytes());
            }
        }
        write_format(CF_UNICODETEXT, &bytes)
    })
    .unwrap_or(false)
}

fn format_id(name: &str) -> u32 {
    unsafe { RegisterClipboardFormatW(&HSTRING::from(name)) }
}

fn read_format(format: u32) -> Option<Vec<u8>> {
    unsafe {
        let memory = HGLOBAL(GetClipboardData(format).ok()?.0);
        let size = GlobalSize(memory);
        let data = GlobalLock(memory) as *const u8;
        if data.is_null() {
            return None;
        }
        let bytes = std::slice::from_raw_parts(data, size).to_vec();
        let _ = GlobalUnlock(memory);
        Some(bytes)
    }
}

fn write_format(format: u32, bytes: &[u8]) -> bool {
    unsafe {
        let Ok(memory) = GlobalAlloc(GMEM_MOVEABLE, bytes.len().max(1)) else { return false };
        let data = GlobalLock(memory) as *mut u8;
        if data.is_null() {
            let _ = GlobalFree(Some(memory));
            return false;
        }
        std::ptr::copy_nonoverlapping(bytes.as_ptr(), data, bytes.len());
        let _ = GlobalUnlock(memory);
        // On success the clipboard owns the memory.
        let stored = SetClipboardData(format, Some(HANDLE(memory.0))).is_ok();
        if !stored {
            let _ = GlobalFree(Some(memory));
        }
        stored
    }
}

// ---- Permission ----------------------------------------------------------------------------------------------------

/// Windows lets every app paste, except into programs that run as administrator.
pub fn needs_paste_permission() -> bool {
    false
}

pub async fn paste_permission() -> bool {
    true
}

pub async fn request_paste_permission() -> bool {
    true
}
