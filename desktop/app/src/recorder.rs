//! The microphone. Each recording owns a thread, because audio streams cannot move between threads on every system.
use cpal::traits::{DeviceTrait, HostTrait, StreamTrait};
use cpal::{Device, FromSample, Sample, SampleFormat, SizedSample, Stream, StreamConfig};
use saytype_core::audio::{BAR_COUNT, LevelMeter, Resampler, SAMPLE_RATE};
use saytype_core::session::ErrorKind;
use std::sync::mpsc::{Receiver, Sender, channel};
use std::sync::{Arc, Mutex};
use std::thread::{JoinHandle, spawn};
use std::time::Duration;

const OPEN_TIMEOUT: Duration = Duration::from_secs(5);
/// Samples between two level updates: 50 ms.
const LEVEL_STEP: usize = SAMPLE_RATE as usize / 20;

pub type OnLevels = Box<dyn Fn([f32; BAR_COUNT]) + Send>;
pub type OnLost = Box<dyn Fn() + Send>;

/// A running recording. Dropping it closes the microphone and throws the samples away.
pub struct Recording {
    samples: Arc<Mutex<Vec<i16>>>,
    // Dropping the sender ends the thread.
    alive: Option<Sender<()>>,
    thread: Option<JoinHandle<()>>,
}

impl Recording {
    /// Opens the microphone called `name`, or the default one. Blocks until it is open.
    pub fn start(name: Option<String>, on_levels: OnLevels, on_lost: OnLost) -> Result<Self, ErrorKind> {
        #[cfg(debug_assertions)]
        if let Some(path) = std::env::var_os("SAYTYPE_TEST_WAV") {
            return Self::from_file(path.as_ref());
        }
        let samples = Arc::new(Mutex::new(Vec::new()));
        let (alive, closed) = channel();
        let (ready, opened) = channel();
        let sink = Sink { samples: samples.clone(), meter: LevelMeter::default(), measured: 0, on_levels };
        let thread = spawn(move || run(name.as_deref(), sink, on_lost, &ready, &closed));
        match opened.recv_timeout(OPEN_TIMEOUT) {
            Ok(Ok(())) => Ok(Self { samples, alive: Some(alive), thread: Some(thread) }),
            Ok(Err(kind)) => Err(kind),
            Err(_) => Err(ErrorKind::AudioFailed),
        }
    }

    /// Stands in for the microphone in tests. The file is 16 kHz mono with a plain 44-byte header.
    #[cfg(debug_assertions)]
    fn from_file(path: &std::path::Path) -> Result<Self, ErrorKind> {
        let bytes = std::fs::read(path).map_err(|_| ErrorKind::AudioFailed)?;
        let samples = bytes[44.min(bytes.len())..].as_chunks().0.iter().map(|b| i16::from_le_bytes(*b)).collect();
        Ok(Self { samples: Arc::new(Mutex::new(samples)), alive: None, thread: None })
    }

    pub fn stop(mut self) -> Vec<i16> {
        self.close();
        std::mem::take(&mut self.samples.lock().unwrap())
    }

    fn close(&mut self) {
        drop(self.alive.take());
        if let Some(thread) = self.thread.take() {
            let _ = thread.join();
        }
    }
}

impl Drop for Recording {
    fn drop(&mut self) {
        self.close();
    }
}

pub fn microphones() -> Vec<String> {
    let Ok(devices) = cpal::default_host().input_devices() else { return vec![] };
    let mut names: Vec<String> = vec![];
    for name in devices.filter_map(|d| device_name(&d)) {
        if !names.contains(&name) {
            names.push(name);
        }
    }
    names
}

fn device_name(device: &Device) -> Option<String> {
    device.description().ok().map(|d| d.name().to_string())
}

struct Sink {
    samples: Arc<Mutex<Vec<i16>>>,
    meter: LevelMeter,
    measured: usize,
    on_levels: OnLevels,
}

impl Sink {
    fn take(&mut self, resampler: &mut Resampler, input: &[f32]) {
        let mut samples = self.samples.lock().unwrap();
        resampler.push(input, &mut samples);
        if samples.len() - self.measured >= LEVEL_STEP {
            let bars = self.meter.update(&samples[self.measured..]);
            self.measured = samples.len();
            drop(samples);
            (self.on_levels)(bars);
        }
    }
}

fn run(name: Option<&str>, sink: Sink, on_lost: OnLost, ready: &Sender<Result<(), ErrorKind>>, closed: &Receiver<()>) {
    // A failed stream also reports here, so waiting for the end notices an unplugged microphone.
    let (failed, failure) = channel();
    let stream = match open(name, sink, failed) {
        Ok(stream) => stream,
        Err(error) => {
            log::warn!("microphone: {error}");
            let _ = ready.send(Err(kind_of(&error)));
            return;
        }
    };
    let _ = ready.send(Ok(()));
    while let Err(std::sync::mpsc::RecvTimeoutError::Timeout) = closed.recv_timeout(Duration::from_millis(20)) {
        if failure.try_recv().is_ok() {
            on_lost();
            break;
        }
    }
    drop(stream);
}

fn kind_of(error: &cpal::Error) -> ErrorKind {
    match error.kind() {
        cpal::ErrorKind::PermissionDenied => ErrorKind::Permission,
        _ => ErrorKind::AudioFailed,
    }
}

fn open(name: Option<&str>, sink: Sink, failed: Sender<()>) -> Result<Stream, cpal::Error> {
    let host = cpal::default_host();
    // A chosen microphone that is unplugged falls back to the default one.
    let chosen = name.and_then(|name| host.input_devices().ok()?.find(|d| device_name(d).as_deref() == Some(name)));
    let device = chosen.or_else(|| host.default_input_device()).ok_or(cpal::ErrorKind::DeviceNotAvailable)?;
    let supported = device.default_input_config()?;
    let config: StreamConfig = supported.config();
    let stream = match supported.sample_format() {
        SampleFormat::I16 => build::<i16>(&device, config, sink, failed),
        SampleFormat::I32 => build::<i32>(&device, config, sink, failed),
        SampleFormat::U8 => build::<u8>(&device, config, sink, failed),
        _ => build::<f32>(&device, config, sink, failed),
    }?;
    stream.play()?;
    Ok(stream)
}

fn build<T>(device: &Device, config: StreamConfig, mut sink: Sink, failed: Sender<()>) -> Result<Stream, cpal::Error>
where
    T: SizedSample,
    f32: FromSample<T>,
{
    let mut resampler = Resampler::new(config.sample_rate, config.channels);
    let mut frames = Vec::new();
    device.build_input_stream(
        config,
        move |data: &[T], _| {
            frames.clear();
            frames.extend(data.iter().map(|s| f32::from_sample(*s)));
            sink.take(&mut resampler, &frames);
        },
        move |error| {
            log::warn!("microphone: {error}");
            if matches!(error.kind(), cpal::ErrorKind::DeviceNotAvailable | cpal::ErrorKind::StreamInvalidated) {
                let _ = failed.send(());
            }
        },
        Some(OPEN_TIMEOUT),
    )
}
