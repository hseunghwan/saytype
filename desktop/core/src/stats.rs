use crate::storage::{HistoryEntry, HistoryStatus};
use chrono::{DateTime, Datelike, Duration, NaiveDate, TimeZone};
use serde::Serialize;
use std::collections::{BTreeMap, BTreeSet};
use unicode_script::{Script, UnicodeScript};

const TYPING_WPM: u64 = 40;
const HEAT_LEVELS: u32 = 4;

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct UsageStats {
    pub words: u64,
    pub dictation_ms: u64,
    pub time_saved_ms: u64,
    pub words_per_minute: u64,
    pub active_days: usize,
    pub current_streak: usize,
    pub longest_streak: usize,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct HeatCell {
    pub date: NaiveDate,
    pub count: u32,
    pub level: u32,
}

/// Words split by spaces. Each Chinese or Japanese character counts as one word.
pub fn count_words(text: &str) -> u64 {
    text.split_whitespace()
        .map(|token| {
            let cjk = token.chars().filter(|c| is_cjk(*c)).count() as u64;
            cjk + u64::from(token.chars().any(|c| !is_cjk(c) && c.is_alphanumeric()))
        })
        .sum()
}

fn is_cjk(c: char) -> bool {
    matches!(c.script(), Script::Han | Script::Hiragana | Script::Katakana)
}

fn day<Z: TimeZone>(entry: &HistoryEntry, zone: &Z) -> NaiveDate {
    DateTime::from_timestamp_millis(entry.created_at).unwrap_or_default().with_timezone(zone).date_naive()
}

pub fn summarize<Z: TimeZone>(entries: &[HistoryEntry], today: NaiveDate, zone: &Z) -> UsageStats {
    let done: Vec<_> = entries.iter().filter(|e| e.status == HistoryStatus::Ok).collect();
    let words: u64 = done.iter().map(|e| e.word_count).sum();
    let ms: u64 = done.iter().map(|e| e.duration_ms).sum();
    let days: BTreeSet<NaiveDate> = done.iter().map(|e| day(e, zone)).collect();
    UsageStats {
        words,
        dictation_ms: ms,
        time_saved_ms: (words * 60_000 / TYPING_WPM).saturating_sub(ms),
        words_per_minute: if ms == 0 { 0 } else { (words as f64 * 60_000.0 / ms as f64).round() as u64 },
        active_days: days.len(),
        current_streak: current_streak(&days, today),
        longest_streak: longest_streak(&days),
    }
}

/// One cell per day for the last `weeks` weeks. Weeks start on Sunday.
pub fn heatmap<Z: TimeZone>(entries: &[HistoryEntry], today: NaiveDate, zone: &Z, weeks: u32) -> Vec<HeatCell> {
    let mut counts: BTreeMap<NaiveDate, u32> = BTreeMap::new();
    for entry in entries.iter().filter(|e| e.status == HistoryStatus::Ok) {
        *counts.entry(day(entry, zone)).or_default() += 1;
    }
    let days = i64::from(today.weekday().num_days_from_sunday()) + 7 * i64::from(weeks.max(1) - 1);
    let start = today - Duration::days(days);
    let max = counts.range(start..=today).map(|(_, count)| *count).max().unwrap_or(0);
    start
        .iter_days()
        .take(days as usize + 1)
        .map(|date| {
            let count = counts.get(&date).copied().unwrap_or(0);
            HeatCell { date, count, level: if count == 0 { 0 } else { (HEAT_LEVELS * count).div_ceil(max) } }
        })
        .collect()
}

fn current_streak(days: &BTreeSet<NaiveDate>, today: NaiveDate) -> usize {
    let start = if days.contains(&today) { today } else { today - Duration::days(1) };
    std::iter::successors(Some(start), NaiveDate::pred_opt).take_while(|d| days.contains(d)).count()
}

fn longest_streak(days: &BTreeSet<NaiveDate>) -> usize {
    let (mut longest, mut run, mut previous) = (0, 0, None);
    for day in days {
        run = if previous.is_some_and(|p: NaiveDate| p.succ_opt() == Some(*day)) { run + 1 } else { 1 };
        longest = longest.max(run);
        previous = Some(*day);
    }
    longest
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::session::VoiceMode;
    use chrono::FixedOffset;

    fn date(text: &str) -> NaiveDate {
        text.parse().unwrap()
    }

    fn entry(at: &str, words: u64, status: HistoryStatus) -> HistoryEntry {
        HistoryEntry {
            id: 0,
            created_at: DateTime::parse_from_rfc3339(at).unwrap().timestamp_millis(),
            mode: VoiceMode::Dictation,
            raw_text: String::new(),
            refined_text: String::new(),
            audio_path: None,
            status,
            duration_ms: 6_000,
            word_count: words,
            app: None,
        }
    }

    #[test]
    fn words_count_by_script() {
        assert_eq!(count_words("오늘 저녁 7시에 만나요."), 4);
        assert_eq!(count_words("今日は3時 - ok"), 6);
        assert_eq!(count_words(" ... "), 0);
    }

    #[test]
    fn sums_successes_in_the_local_day() {
        let zone = FixedOffset::east_opt(9 * 3600).unwrap();
        let entries = [
            entry("2026-12-24T01:00:00+09:00", 20, HistoryStatus::Ok),
            entry("2026-12-25T00:30:00+09:00", 20, HistoryStatus::Ok),
            entry("2026-12-25T09:00:00+09:00", 20, HistoryStatus::Ok),
            entry("2026-12-20T09:00:00+09:00", 40, HistoryStatus::Ok),
            entry("2026-12-26T09:00:00+09:00", 99, HistoryStatus::Failed),
        ];
        let stats = summarize(&entries, date("2026-12-26"), &zone);
        assert_eq!((stats.words, stats.dictation_ms, stats.words_per_minute), (100, 24_000, 250));
        assert_eq!(stats.time_saved_ms, 150_000 - 24_000);
        assert_eq!((stats.active_days, stats.current_streak, stats.longest_streak), (3, 2, 2));

        let map = heatmap(&entries, date("2026-12-26"), &zone, 2);
        assert_eq!((map.len(), map[0].date), (14, date("2026-12-13")));
        let level = |d: &str| map.iter().find(|c| c.date == date(d)).unwrap().level;
        assert_eq!((level("2026-12-25"), level("2026-12-24"), level("2026-12-26")), (4, 2, 0));
    }

    #[test]
    fn nothing_yet_is_all_zero() {
        let zone = FixedOffset::east_opt(0).unwrap();
        assert_eq!(summarize(&[], date("2026-12-26"), &zone).longest_streak, 0);
        assert!(heatmap(&[], date("2026-12-26"), &zone, 26).iter().all(|c| c.level == 0));
    }
}
