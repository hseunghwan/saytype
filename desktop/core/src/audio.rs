//! WAV files, resampling and the level bars.
pub const SAMPLE_RATE: u32 = 16_000;

pub fn wav(samples: &[i16]) -> Vec<u8> {
    let length = (samples.len() * 2) as u32;
    let mut out = Vec::with_capacity(44 + samples.len() * 2);
    out.extend_from_slice(b"RIFF");
    out.extend_from_slice(&(36 + length).to_le_bytes());
    out.extend_from_slice(b"WAVEfmt ");
    out.extend_from_slice(&16u32.to_le_bytes());
    out.extend_from_slice(&1u16.to_le_bytes());
    out.extend_from_slice(&1u16.to_le_bytes());
    out.extend_from_slice(&SAMPLE_RATE.to_le_bytes());
    out.extend_from_slice(&(SAMPLE_RATE * 2).to_le_bytes());
    out.extend_from_slice(&2u16.to_le_bytes());
    out.extend_from_slice(&16u16.to_le_bytes());
    out.extend_from_slice(b"data");
    out.extend_from_slice(&length.to_le_bytes());
    out.extend(samples.iter().flat_map(|s| s.to_le_bytes()));
    out
}

pub fn duration_ms(samples: usize) -> u64 {
    samples as u64 * 1000 / u64::from(SAMPLE_RATE)
}

/// Turns microphone frames of any rate and channel count into 16 kHz mono.
/// Averaging the frames that fall in one output sample keeps high tones from folding into the voice.
pub struct Resampler {
    channels: usize,
    step: f64,
    position: f64,
    sum: f64,
    count: u32,
    last: f32,
}

impl Resampler {
    pub fn new(rate: u32, channels: u16) -> Self {
        Self {
            channels: channels.max(1).into(),
            step: f64::from(SAMPLE_RATE) / f64::from(rate),
            position: 0.0,
            sum: 0.0,
            count: 0,
            last: 0.0,
        }
    }

    pub fn push(&mut self, input: &[f32], out: &mut Vec<i16>) {
        for frame in input.chunks_exact(self.channels) {
            let sample = frame.iter().sum::<f32>() / self.channels as f32;
            self.sum += f64::from(sample);
            self.count += 1;
            self.position += self.step;
            while self.position >= 1.0 {
                self.position -= 1.0;
                if self.count > 0 {
                    self.last = (self.sum / f64::from(self.count)) as f32;
                    self.sum = 0.0;
                    self.count = 0;
                }
                out.push((self.last.clamp(-1.0, 1.0) * f32::from(i16::MAX)) as i16);
            }
        }
    }
}

pub const BAR_COUNT: usize = 5;
const WEIGHTS: [f32; BAR_COUNT] = [0.4, 0.7, 1.0, 0.7, 0.4];
const GATE: f32 = 0.03;
const DECAY: f32 = 0.1;

#[derive(Default)]
pub struct LevelMeter {
    bars: [f32; BAR_COUNT],
}

impl LevelMeter {
    pub fn update(&mut self, samples: &[i16]) -> [f32; BAR_COUNT] {
        let level = level(samples);
        for (bar, weight) in self.bars.iter_mut().zip(WEIGHTS) {
            *bar = if level < GATE {
                *bar * DECAY
            } else {
                (weight * level * 1.2 + rand::random::<f32>() * 0.4 - 0.1).clamp(0.0, 1.0)
            };
        }
        self.bars
    }
}

/// Loudness from 0 (−40 dB or quieter) to 1 (full scale).
pub fn level(samples: &[i16]) -> f32 {
    if samples.is_empty() {
        return 0.0;
    }
    let mean = samples.iter().map(|s| f64::from(*s).powi(2)).sum::<f64>() / samples.len() as f64;
    if mean <= 0.0 {
        return 0.0;
    }
    (((20.0 * (mean.sqrt() / 32_767.0).log10() + 40.0) / 40.0) as f32).clamp(0.0, 1.0)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_wav_header_describes_its_samples() {
        let file = wav(&[0, 1, -1]);
        assert_eq!(file.len(), 50);
        assert_eq!(&file[..4], b"RIFF");
        assert_eq!(u32::from_le_bytes(file[4..8].try_into().unwrap()), 42);
        assert_eq!(u32::from_le_bytes(file[24..28].try_into().unwrap()), 16_000);
        assert_eq!(u32::from_le_bytes(file[40..44].try_into().unwrap()), 6);
        assert_eq!(duration_ms(24_000), 1_500);
    }

    #[test]
    fn resampling_keeps_the_length_and_the_tone() {
        for rate in [8_000u32, 16_000, 44_100, 48_000] {
            let tone: Vec<f32> = (0..rate)
                .flat_map(|i| {
                    let v = (i as f32 * 440.0 * std::f32::consts::TAU / rate as f32).sin() * 0.5;
                    [v, v]
                })
                .collect();
            let mut out = vec![];
            let mut resampler = Resampler::new(rate, 2);
            for chunk in tone.chunks(962) {
                resampler.push(chunk, &mut out);
            }
            assert!((out.len() as i64 - 16_000).abs() <= 1, "{rate}: {}", out.len());
            let crossings = out.windows(2).filter(|w| w[0] < 0 && w[1] >= 0).count();
            assert!((438..=441).contains(&crossings), "{rate}: {crossings}");
            assert!(level(&out) > 0.7);
        }
    }

    #[test]
    fn silence_has_no_level_and_bars_fall() {
        assert_eq!(level(&[0; 100]), 0.0);
        let mut meter = LevelMeter::default();
        let loud = meter.update(&[20_000; 100]);
        let quiet = meter.update(&[0; 100]);
        assert!(loud[2] > 0.5 && quiet[2] < 0.2);
    }
}
