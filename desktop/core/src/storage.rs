//! History and dictionary in one SQLite file. The tables match the Android app's.
use crate::session::VoiceMode;
use crate::settings::Retention;
use rusqlite::{Connection, OptionalExtension, Row, params};
use serde::Serialize;
use std::path::Path;

pub use rusqlite::Result;

macro_rules! stored_enum {
    ($name:ident { $($variant:ident),* } $default:ident) => {
        #[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
        #[serde(rename_all = "camelCase")]
        pub enum $name { $($variant),* }
        impl $name {
            fn encode(self) -> &'static str { match self { $(Self::$variant => stringify!($variant)),* } }
            fn decode(raw: &str) -> Self { match raw { $(stringify!($variant) => Self::$variant,)* _ => Self::$default } }
        }
    };
}

stored_enum!(HistoryStatus { Ok, Silent, Cancelled, Failed } Failed);
stored_enum!(TermSource { Manual, Auto } Manual);

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct HistoryEntry {
    pub id: i64,
    pub created_at: i64,
    pub mode: VoiceMode,
    pub raw_text: String,
    pub refined_text: String,
    pub audio_path: Option<String>,
    pub status: HistoryStatus,
    pub duration_ms: u64,
    pub word_count: u64,
    pub app: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DictionaryTerm {
    pub id: i64,
    pub term: String,
    pub source: TermSource,
    pub created_at: i64,
}

pub struct Database {
    connection: Connection,
}

const COLUMNS: &str = "id, createdAt, mode, rawText, refinedText, audioPath, status, durationMs, wordCount, app";

impl Database {
    pub fn open(path: &Path) -> Result<Self> {
        Self::prepare(Connection::open(path)?)
    }

    pub fn in_memory() -> Result<Self> {
        Self::prepare(Connection::open_in_memory()?)
    }

    fn prepare(connection: Connection) -> Result<Self> {
        connection.execute_batch(
            "PRAGMA journal_mode = WAL;
             CREATE TABLE IF NOT EXISTS history (
                 id INTEGER PRIMARY KEY AUTOINCREMENT, createdAt INTEGER NOT NULL, mode TEXT NOT NULL,
                 rawText TEXT NOT NULL, refinedText TEXT NOT NULL, audioPath TEXT, status TEXT NOT NULL,
                 durationMs INTEGER NOT NULL, wordCount INTEGER NOT NULL, app TEXT);
             CREATE INDEX IF NOT EXISTS index_history_createdAt ON history (createdAt);
             CREATE TABLE IF NOT EXISTS dictionary (
                 id INTEGER PRIMARY KEY AUTOINCREMENT, term TEXT NOT NULL UNIQUE, source TEXT NOT NULL, createdAt INTEGER NOT NULL);",
        )?;
        Ok(Self { connection })
    }

    pub fn history(&self) -> Result<Vec<HistoryEntry>> {
        self.query("ORDER BY createdAt DESC, id DESC", [])
    }

    pub fn entry(&self, id: i64) -> Result<Option<HistoryEntry>> {
        self.connection.query_row(&format!("SELECT {COLUMNS} FROM history WHERE id = ?1"), [id], read_entry).optional()
    }

    pub fn add_entry(&self, entry: &HistoryEntry) -> Result<i64> {
        self.connection.execute(
            "INSERT INTO history (createdAt, mode, rawText, refinedText, audioPath, status, durationMs, wordCount, app)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)",
            params![
                entry.created_at,
                entry.mode.encode(),
                entry.raw_text,
                entry.refined_text,
                entry.audio_path,
                entry.status.encode(),
                entry.duration_ms as i64,
                entry.word_count as i64,
                entry.app
            ],
        )?;
        Ok(self.connection.last_insert_rowid())
    }

    /// Replaces the result of an entry that was transcribed again.
    pub fn update_result(&self, id: i64, raw: &str, refined: &str, status: HistoryStatus, words: u64) -> Result<()> {
        self.connection.execute(
            "UPDATE history SET rawText = ?2, refinedText = ?3, status = ?4, wordCount = ?5 WHERE id = ?1",
            params![id, raw, refined, status.encode(), words as i64],
        )?;
        Ok(())
    }

    /// Deletes one entry and returns it, so the caller can delete its recording.
    pub fn delete_entry(&self, id: i64) -> Result<Option<HistoryEntry>> {
        let entry = self.entry(id)?;
        self.connection.execute("DELETE FROM history WHERE id = ?1", [id])?;
        Ok(entry)
    }

    pub fn expired(&self, retention: Retention, now_ms: i64) -> Result<Vec<HistoryEntry>> {
        match retention.cutoff(now_ms) {
            Some(cutoff) => self.query("WHERE createdAt < ?1 ORDER BY createdAt", [cutoff]),
            None => Ok(vec![]),
        }
    }

    pub fn terms(&self) -> Result<Vec<DictionaryTerm>> {
        let mut statement =
            self.connection.prepare("SELECT id, term, source, createdAt FROM dictionary ORDER BY createdAt DESC, id DESC")?;
        let rows = statement.query_map([], |row| {
            Ok(DictionaryTerm {
                id: row.get(0)?,
                term: row.get(1)?,
                source: TermSource::decode(&row.get::<_, String>(2)?),
                created_at: row.get(3)?,
            })
        })?;
        rows.collect()
    }

    /// The terms, oldest first, as prompts use them.
    pub fn term_list(&self) -> Result<Vec<String>> {
        Ok(self.terms()?.into_iter().rev().map(|t| t.term).collect())
    }

    /// Returns false when the term is blank or already there.
    pub fn add_term(&self, term: &str, source: TermSource, now_ms: i64) -> Result<bool> {
        let term = term.trim();
        if term.is_empty() {
            return Ok(false);
        }
        let added = self.connection.execute(
            "INSERT OR IGNORE INTO dictionary (term, source, createdAt) VALUES (?1, ?2, ?3)",
            params![term, source.encode(), now_ms],
        )?;
        Ok(added == 1)
    }

    pub fn rename_term(&self, id: i64, term: &str) -> Result<bool> {
        let changed =
            self.connection.execute("UPDATE OR IGNORE dictionary SET term = ?2 WHERE id = ?1", params![id, term.trim()])?;
        Ok(changed == 1)
    }

    pub fn delete_terms(&self, ids: &[i64]) -> Result<()> {
        for id in ids {
            self.connection.execute("DELETE FROM dictionary WHERE id = ?1", [id])?;
        }
        Ok(())
    }

    fn query<P: rusqlite::Params>(&self, rest: &str, params: P) -> Result<Vec<HistoryEntry>> {
        let mut statement = self.connection.prepare(&format!("SELECT {COLUMNS} FROM history {rest}"))?;
        let rows = statement.query_map(params, read_entry)?;
        rows.collect()
    }
}

fn read_entry(row: &Row) -> Result<HistoryEntry> {
    Ok(HistoryEntry {
        id: row.get(0)?,
        created_at: row.get(1)?,
        mode: VoiceMode::decode(&row.get::<_, String>(2)?),
        raw_text: row.get(3)?,
        refined_text: row.get(4)?,
        audio_path: row.get(5)?,
        status: HistoryStatus::decode(&row.get::<_, String>(6)?),
        duration_ms: row.get::<_, i64>(7)?.max(0) as u64,
        word_count: row.get::<_, i64>(8)?.max(0) as u64,
        app: row.get(9)?,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn entry(created_at: i64) -> HistoryEntry {
        HistoryEntry {
            id: 0,
            created_at,
            mode: VoiceMode::HelpMeWrite,
            raw_text: "raw".into(),
            refined_text: "refined".into(),
            audio_path: Some("a.wav".into()),
            status: HistoryStatus::Failed,
            duration_ms: 1_200,
            word_count: 1,
            app: Some("Notepad".into()),
        }
    }

    #[test]
    fn history_is_newest_first_and_keeps_every_field() {
        let db = Database::in_memory().unwrap();
        let old = db.add_entry(&entry(1)).unwrap();
        let new = db.add_entry(&entry(2)).unwrap();
        let saved = db.history().unwrap();
        assert_eq!(saved, [HistoryEntry { id: new, ..entry(2) }, HistoryEntry { id: old, ..entry(1) }]);
        db.update_result(old, "r", "f", HistoryStatus::Ok, 3).unwrap();
        let updated = db.delete_entry(old).unwrap().unwrap();
        assert_eq!((updated.raw_text.as_str(), updated.status, updated.word_count), ("r", HistoryStatus::Ok, 3));
        assert_eq!(db.history().unwrap().len(), 1);
    }

    #[test]
    fn retention_picks_the_expired_entries() {
        const DAY: i64 = 86_400_000;
        let db = Database::in_memory().unwrap();
        for age in [0, 2, 40] {
            db.add_entry(&entry(100 * DAY - age * DAY)).unwrap();
        }
        let expired = |r| db.expired(r, 100 * DAY).unwrap().len();
        assert_eq!([Retention::Never, Retention::Day, Retention::Month, Retention::Forever].map(expired), [3, 2, 1, 0]);
    }

    #[test]
    fn a_term_is_stored_once() {
        let db = Database::in_memory().unwrap();
        assert!(db.add_term(" Kynapse ", TermSource::Auto, 1).unwrap());
        assert!(!db.add_term("Kynapse", TermSource::Manual, 2).unwrap());
        assert!(!db.add_term("  ", TermSource::Manual, 2).unwrap());
        assert!(db.add_term("Mina", TermSource::Manual, 3).unwrap());
        assert_eq!(db.term_list().unwrap(), ["Kynapse", "Mina"]);
        let mina = db.terms().unwrap()[0].id;
        assert!(!db.rename_term(mina, "Kynapse").unwrap());
        assert!(db.rename_term(mina, "Minah").unwrap());
        db.delete_terms(&[mina]).unwrap();
        assert_eq!(db.term_list().unwrap(), ["Kynapse"]);
    }
}
