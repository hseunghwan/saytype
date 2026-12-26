//! Runs the gateway on this PC: sets it up, starts it, and starts it again when it stops by itself.
use crate::app::{App, Shared};
use saytype_core::gateway::{Gateway, ServerCheck};
use saytype_core::settings::ServerSettings;
use serde::Serialize;
use std::fs;
use std::io;
use std::path::{Path, PathBuf};
use std::process::{Child, Command, Stdio};
use std::sync::Mutex;
use std::time::{Duration, Instant};
use tauri::Manager;
use tauri::async_runtime::spawn;

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub enum Reason {
    NoPython,
    NoFolder,
    Crashed,
}

#[derive(Debug, Clone, PartialEq, Eq, Default, Serialize)]
#[serde(tag = "state", rename_all = "camelCase", rename_all_fields = "camelCase")]
pub enum Status {
    #[default]
    Off,
    Installing,
    Starting,
    Running {
        adopted: bool,
        phone_url: Option<String>,
    },
    Failed {
        reason: Reason,
        detail: String,
    },
}

#[derive(Default)]
pub struct LocalServer {
    status: Mutex<Status>,
    /// Goes up with every start and stop, so an older run notices that it is over.
    run: Mutex<u64>,
    /// The gateway, or a step of its setup. Closing this stops it and everything it started.
    process: Mutex<Option<Process>>,
}

struct Process {
    child: Child,
    _group: group::Group,
}

const POLL: Duration = Duration::from_millis(500);
/// Give up restarting a gateway that dies sooner than this.
const HEALTHY_AFTER: Duration = Duration::from_secs(60);

impl LocalServer {
    pub fn status(&self) -> Status {
        self.status.lock().unwrap().clone()
    }

    pub fn stop(&self, app: &App) -> Result<(), String> {
        if matches!(self.status(), Status::Running { adopted: true, .. }) {
            return Err("SayType did not start this gateway".into());
        }
        *self.run.lock().unwrap() += 1;
        self.kill();
        self.set(app, Status::Off);
        Ok(())
    }

    pub fn kill(&self) {
        if let Some(mut process) = self.process.lock().unwrap().take() {
            let _ = process.child.kill();
            let _ = process.child.wait();
        }
    }

    fn set(&self, app: &App, status: Status) {
        let mut current = self.status.lock().unwrap();
        if *current != status {
            log::info!("local gateway: {}", serde_json::to_value(&status).unwrap_or_default()["state"]);
            *current = status.clone();
            app.emit("local-server", status);
        }
    }

    fn is_current(&self, run: u64) -> bool {
        *self.run.lock().unwrap() == run
    }
}

/// Where SayType sets up a gateway of its own.
pub fn own_folder(app: &App) -> PathBuf {
    app.dir.join("server")
}

pub fn is_gateway(folder: &Path) -> bool {
    folder.join("gateway").join("app.py").is_file() && folder.join("requirements.txt").is_file()
}

/// Folders on this PC that already hold a gateway: SayType's own, and the repository this program was built in.
pub fn found_folders(app: &App) -> Vec<PathBuf> {
    let beside =
        std::env::current_exe().ok().into_iter().flat_map(|exe| exe.ancestors().map(|a| a.join("server")).collect::<Vec<_>>());
    std::iter::once(own_folder(app)).chain(beside).filter(|f| is_gateway(f) && f.join(".venv").is_dir()).collect()
}

/// Copies the gateway that ships with the app. Keeps `config.toml` and `.venv`.
pub fn install_sources(app: &App) -> io::Result<PathBuf> {
    let source = app.handle.path().resource_dir().map_err(io::Error::other)?.join("server");
    let target = own_folder(app);
    fs::create_dir_all(target.join("gateway"))?;
    fs::copy(source.join("requirements.txt"), target.join("requirements.txt"))?;
    for file in fs::read_dir(source.join("gateway"))? {
        let file = file?;
        if file.path().extension().is_some_and(|e| e == "py") {
            fs::copy(file.path(), target.join("gateway").join(file.file_name()))?;
        }
    }
    Ok(target)
}

/// The address and token of the gateway in `folder`. Creates the token when there is none yet.
pub fn connection(folder: &Path, current: &ServerSettings) -> io::Result<ServerSettings> {
    let path = folder.join("config.toml");
    if !path.exists() {
        // The gateway makes its own token on its first run, but the app needs to know it before that.
        fs::write(&path, format!("token = \"{}\"\n", new_token()?))?;
    }
    let config: toml::Table = fs::read_to_string(&path)?.parse().map_err(io::Error::other)?;
    let token = config.get("token").and_then(|t| t.as_str()).ok_or_else(|| io::Error::other("config.toml has no token"))?;
    let port = config.get("server").and_then(|s| s.get("port")).and_then(|p| p.as_integer()).unwrap_or(8787);
    Ok(ServerSettings {
        base_url: format!("http://127.0.0.1:{port}/v1"),
        token: token.into(),
        local_folder: Some(folder.to_string_lossy().into()),
        ..current.clone()
    })
}

fn new_token() -> io::Result<String> {
    let mut bytes = [0u8; 32];
    getrandom::fill(&mut bytes).map_err(io::Error::other)?;
    Ok(bytes.iter().map(|b| format!("{b:02x}")).collect())
}

pub fn log_path(app: &App) -> PathBuf {
    app.dir.join("server.log")
}

/// Starts the gateway in the background, or adopts one that is already running with the same token.
pub fn start(app: &Shared) {
    let run = {
        let mut run = app.server.run.lock().unwrap();
        *run += 1;
        *run
    };
    app.server.kill();
    let app = app.clone();
    spawn(async move {
        while app.server.is_current(run) {
            let began = Instant::now();
            let ended = serve(&app, run).await;
            if !app.server.is_current(run) {
                return;
            }
            let give_up = ended.reason != Reason::Crashed || began.elapsed() < HEALTHY_AFTER;
            log::warn!("local gateway ended: {}", ended.detail);
            if give_up {
                return app.server.set(&app, Status::Failed { reason: ended.reason, detail: ended.detail });
            }
        }
    });
}

struct Ended {
    reason: Reason,
    detail: String,
}

impl Ended {
    fn crashed(detail: impl ToString) -> Self {
        Self { reason: Reason::Crashed, detail: detail.to_string() }
    }
}

/// Returns when the gateway has ended.
async fn serve(app: &Shared, run: u64) -> Ended {
    let settings = app.settings().server;
    let folder = settings.local_folder.clone().map(PathBuf::from).unwrap_or_default();
    if !is_gateway(&folder) {
        return Ended { reason: Reason::NoFolder, detail: folder.to_string_lossy().into() };
    }
    let gateway = match Gateway::new(app.http.clone(), &settings) {
        Ok(gateway) => gateway,
        Err(error) => return Ended::crashed(error),
    };
    app.server.set(app, Status::Starting);
    if folder == own_folder(app)
        && let Err(error) = install_sources(app)
    {
        log::warn!("cannot update the gateway: {error}"); // The one that is there still works.
    }
    match gateway.check().await {
        ServerCheck::Unreachable => {}
        ServerCheck::Ready { .. } | ServerCheck::ModelNotReady => return follow(app, run, &gateway, true).await,
        _ => return Ended::crashed(format!("Another program answers at {}", settings.base_url)),
    }
    let python = match prepare_python(app, run, &folder).await {
        Ok(python) => python,
        Err(ended) => return ended,
    };
    if !app.server.is_current(run) {
        return Ended::crashed("stopped");
    }
    app.server.set(app, Status::Starting);
    {
        let mut process = app.server.process.lock().unwrap();
        if !app.server.is_current(run) {
            return Ended::crashed("stopped");
        }
        match launch(app, &python, &folder) {
            Ok(launched) => *process = Some(launched),
            Err(error) => return Ended::crashed(error),
        }
    }
    follow(app, run, &gateway, false).await
}

/// Reports the state until the gateway stops answering or its process ends.
async fn follow(app: &Shared, run: u64, gateway: &Gateway, adopted: bool) -> Ended {
    let mut misses = 0;
    let mut ready = false;
    while app.server.is_current(run) {
        if let Some(process) = app.server.process.lock().unwrap().as_mut()
            && let Ok(Some(status)) = process.child.try_wait()
        {
            return Ended::crashed(last_lines(&log_path(app)).unwrap_or_else(|| status.to_string()));
        }
        match gateway.health().await {
            Ok(health) => {
                misses = 0;
                if health.stt_loaded != Some(false) && !ready {
                    ready = true;
                    let phone_url = phone_url(&app.settings().server).await;
                    app.server.set(app, Status::Running { adopted, phone_url });
                }
            }
            Err(_) if ready || adopted => misses += 1,
            Err(_) => {}
        }
        // A busy gateway can miss a poll. One that SayType started is watched through its process instead.
        if adopted && misses >= 3 {
            return Ended::crashed("The gateway stopped answering");
        }
        tokio::time::sleep(if ready { Duration::from_secs(5) } else { POLL }).await;
    }
    Ended::crashed("stopped")
}

async fn phone_url(settings: &ServerSettings) -> Option<String> {
    let port = settings.base_url.rsplit(':').next()?.to_string();
    let output = crate::engine::blocking(|| hidden("tailscale").args(["ip", "-4"]).output().ok()).await??;
    let text = String::from_utf8(output.stdout).ok()?;
    let address = text.split_whitespace().next()?;
    Some(format!("http://{address}:{port}"))
}

async fn prepare_python(app: &Shared, run: u64, folder: &Path) -> Result<PathBuf, Ended> {
    let python = venv_python(folder);
    // A folder that was set up by hand with run.ps1 has no marker, but its packages are there.
    if python.is_file() && (folder != own_folder(app) || is_prepared(folder)) {
        return Ok(python);
    }
    app.server.set(app, Status::Installing);
    let (app, folder) = (app.clone(), folder.to_path_buf());
    crate::engine::blocking(move || install_packages(&app, run, &folder))
        .await
        .unwrap_or_else(|| Err(Ended::crashed("setup stopped")))
}

/// Holds the requirements that are installed, so an update that changes them installs again.
fn marker(folder: &Path) -> PathBuf {
    folder.join(".venv").join(".saytype-ready")
}

fn is_prepared(folder: &Path) -> bool {
    let wanted = fs::read(folder.join("requirements.txt"));
    wanted.is_ok_and(|wanted| fs::read(marker(folder)).is_ok_and(|installed| installed == wanted))
}

fn install_packages(app: &App, run: u64, folder: &Path) -> Result<PathBuf, Ended> {
    let _ = fs::remove_file(log_path(app));
    let python = venv_python(folder);
    // A setup that was cut off can leave a Python without pip.
    let has_pip = python.is_file() && hidden(&python).args(["-m", "pip", "--version"]).output().is_ok_and(|o| o.status.success());
    if !has_pip {
        let Some(mut base) = find_python() else {
            return Err(Ended { reason: Reason::NoPython, detail: "Python 3.11".into() });
        };
        setup_step(app, run, base.args(["-m", "venv", "--clear", ".venv"]).current_dir(folder))?;
    }
    let requirements = ["-m", "pip", "install", "--disable-pip-version-check", "-r", "requirements.txt"];
    setup_step(app, run, hidden(&python).args(requirements).current_dir(folder))?;
    fs::copy(folder.join("requirements.txt"), marker(folder)).map_err(Ended::crashed)?;
    Ok(python)
}

/// Runs one command of the setup. `LocalServer::kill` can end it, like the gateway itself.
fn setup_step(app: &App, run: u64, command: &mut Command) -> Result<(), Ended> {
    let log = log_path(app);
    let out = fs::OpenOptions::new().create(true).append(true).open(&log).map_err(Ended::crashed)?;
    command.stdin(Stdio::null()).stderr(out.try_clone().map_err(Ended::crashed)?).stdout(out);
    {
        // Under the lock, so a stop cannot slip in between the check and the start.
        let mut process = app.server.process.lock().unwrap();
        if !app.server.is_current(run) {
            return Err(Ended::crashed("stopped"));
        }
        let child = command.spawn().map_err(Ended::crashed)?;
        let group = group::Group::around(&child).map_err(Ended::crashed)?;
        *process = Some(Process { child, _group: group });
    }
    loop {
        std::thread::sleep(Duration::from_millis(100));
        let mut process = app.server.process.lock().unwrap();
        if !app.server.is_current(run) {
            return Err(Ended::crashed("stopped"));
        }
        let Some(running) = process.as_mut() else { return Err(Ended::crashed("stopped")) };
        if let Some(status) = running.child.try_wait().map_err(Ended::crashed)? {
            *process = None;
            let failed = || Ended::crashed(last_lines(&log).unwrap_or_else(|| status.to_string()));
            return if status.success() { Ok(()) } else { Err(failed()) };
        }
    }
}

/// The packages are pinned for Python 3.11.
fn find_python() -> Option<Command> {
    let candidates: [(&str, &[&str]); 3] = [("py", &["-3.11"]), ("python", &[]), ("python3.11", &[])];
    for (program, arguments) in candidates {
        let version = hidden(program).args(arguments).args(["-c", "import sys; print(sys.version_info[:2] == (3, 11))"]).output();
        if version.is_ok_and(|o| String::from_utf8_lossy(&o.stdout).trim() == "True") {
            let mut command = hidden(program);
            command.args(arguments);
            return Some(command);
        }
    }
    None
}

fn venv_python(folder: &Path) -> PathBuf {
    folder.join(".venv").join(if cfg!(windows) { "Scripts/python.exe" } else { "bin/python" })
}

fn launch(app: &App, python: &Path, folder: &Path) -> io::Result<Process> {
    let log = fs::File::create(log_path(app))?;
    let child = hidden(python)
        .args(["-m", "gateway"])
        .current_dir(folder)
        .env("HF_HUB_DISABLE_SYMLINKS_WARNING", "1")
        .env("PYTHONUNBUFFERED", "1")
        .env("PYTHONUTF8", "1")
        .stdin(Stdio::null())
        .stderr(log.try_clone()?)
        .stdout(log)
        .spawn()?;
    let group = group::Group::around(&child)?;
    Ok(Process { child, _group: group })
}

/// A command that opens no console window.
fn hidden(program: impl AsRef<std::ffi::OsStr>) -> Command {
    #[allow(unused_mut)]
    let mut command = Command::new(program);
    #[cfg(windows)]
    std::os::windows::process::CommandExt::creation_flags(&mut command, 0x0800_0000);
    command
}

fn last_lines(path: &Path) -> Option<String> {
    let text = String::from_utf8_lossy(&fs::read(path).ok()?).into_owned();
    let lines: Vec<&str> = text.lines().filter(|l| !l.trim().is_empty()).collect();
    (!lines.is_empty()).then(|| lines[lines.len().saturating_sub(6)..].join("\n"))
}

/// Ties the gateway to this app. Python on Windows starts a second process, and the gateway starts `claude`,
/// so killing the child alone would leave the rest behind.
#[cfg(windows)]
mod group {
    use std::io;
    use std::os::windows::io::AsRawHandle;
    use std::process::Child;
    use windows::Win32::Foundation::{CloseHandle, HANDLE};
    use windows::Win32::System::JobObjects::{
        AssignProcessToJobObject, CreateJobObjectW, JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE, JOBOBJECT_EXTENDED_LIMIT_INFORMATION,
        JobObjectExtendedLimitInformation, SetInformationJobObject,
    };

    pub struct Group(HANDLE);

    // A job handle can be used from any thread.
    unsafe impl Send for Group {}

    impl Group {
        pub fn around(child: &Child) -> io::Result<Self> {
            unsafe {
                let group = Self(CreateJobObjectW(None, None)?);
                let mut limits = JOBOBJECT_EXTENDED_LIMIT_INFORMATION::default();
                limits.BasicLimitInformation.LimitFlags = JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE;
                let size = size_of_val(&limits) as u32;
                SetInformationJobObject(group.0, JobObjectExtendedLimitInformation, (&raw const limits).cast(), size)?;
                AssignProcessToJobObject(group.0, HANDLE(child.as_raw_handle()))?;
                Ok(group)
            }
        }
    }

    impl Drop for Group {
        fn drop(&mut self) {
            let _ = unsafe { CloseHandle(self.0) };
        }
    }
}

#[cfg(not(windows))]
mod group {
    pub struct Group;

    impl Group {
        pub fn around(_: &std::process::Child) -> std::io::Result<Self> {
            Ok(Self)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_connection_comes_from_the_gateway_folder() {
        let dir = std::env::temp_dir().join(format!("saytype-test-{}", std::process::id()));
        fs::create_dir_all(&dir).unwrap();
        fs::write(dir.join("config.toml"), "token = \"abc\"\n[server]\nport = 9000\n").unwrap();
        let settings = connection(&dir, &ServerSettings::default()).unwrap();
        assert_eq!((settings.base_url.as_str(), settings.token.as_str()), ("http://127.0.0.1:9000/v1", "abc"));

        fs::remove_file(dir.join("config.toml")).unwrap();
        let first = connection(&dir, &ServerSettings::default()).unwrap();
        assert_eq!(first.token.len(), 64);
        assert_eq!(connection(&dir, &ServerSettings::default()).unwrap(), first);
        fs::remove_dir_all(&dir).unwrap();
    }
}
