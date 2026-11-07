#![forbid(unsafe_code)]

use gallery_parse::{
    InlineToken, LinkResolutionMode, MediaKind, NoteStructureSettings, ParsedNote,
    TagCategorySettings, expanded_tags, parse_note, parse_note_for_link_target,
    parse_note_structure_settings, parse_optional_tag_category_settings,
    parse_tag_category_settings,
};
use image::{ImageDecoder, ImageFormat, ImageReader, Limits};
use rusqlite::{Connection, OptionalExtension, Transaction, params};
use sha2::{Digest, Sha256};
use std::collections::{BTreeMap, BTreeSet};
use std::fs::{self, File, OpenOptions};
use std::io::{Cursor, Read, Write};
use std::path::{Component, Path, PathBuf};
use std::sync::atomic::{AtomicU64, AtomicUsize, Ordering};
use std::sync::{Arc, Mutex, RwLock, mpsc};
use std::thread;
use std::time::UNIX_EPOCH;
use thiserror::Error;

#[allow(dead_code)]
mod saf_limits;

pub use saf_limits::MAX_SAF_SCAN_NOTE_BYTES;

use saf_limits::*;

mod categories;
mod detail;
mod notes;
mod paths;
mod private_data;
mod query;
mod search;
#[cfg(test)]
mod tests;
mod thumbnail;

use categories::*;
pub use notes::*;
use paths::*;
pub use private_data::*;
use query::*;
use search::*;
use thumbnail::*;

const INDEX_SCHEMA_VERSION: &str = "5";
const MAX_THUMBNAIL_SOURCE_BYTES: u64 = 64 * 1024 * 1024;
const MAX_THUMBNAIL_PIXELS: u64 = 32 * 1024 * 1024;
const MAX_THUMBNAIL_DIMENSION: u32 = 16_384;
const MAX_THUMBNAIL_ALLOCATION: u64 = 192 * 1024 * 1024;
const MAX_THUMBNAIL_SIZE: u32 = 1_024;
static THUMBNAIL_LOCK: RwLock<()> = RwLock::new(());
static THUMBNAIL_CACHE_LOCK: Mutex<()> = Mutex::new(());
const VIRTUAL_FILTERS: [(VirtualFilter, &str); 4] = [
    (VirtualFilter::MultipleMedia, "複数画像"),
    (VirtualFilter::HasMemo, "覚書あり"),
    (VirtualFilter::HasVideo, "動画あり"),
    (VirtualFilter::HasRelated, "関連あり"),
];

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum VirtualFilter {
    MultipleMedia,
    HasMemo,
    HasVideo,
    HasRelated,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum NoteSortField {
    Published,
    Created,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SortDirection {
    Ascending,
    Descending,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct NoteSort {
    pub field: NoteSortField,
    pub direction: SortDirection,
}

impl Default for NoteSort {
    fn default() -> Self {
        Self {
            field: NoteSortField::Created,
            direction: SortDirection::Descending,
        }
    }
}

#[derive(Debug, Error)]
pub enum CoreError {
    #[error("the vault path is unavailable")]
    VaultUnavailable,
    #[error("the vault path is not a directory")]
    InvalidVault,
    #[error("the vault path could not be accessed")]
    Io,
    #[error("the index could not be read or updated")]
    Database,
    #[error("a bounded scan worker could not be started or completed")]
    Worker,
}

#[derive(Debug, Clone)]
pub struct ScanReport {
    pub notes_indexed: usize,
    pub warnings: usize,
}

#[derive(Debug, Clone)]
pub struct SafNoteDocument {
    pub path: String,
    pub modified_nanos: i64,
    pub size: i64,
    pub content: Option<Vec<u8>>,
}

#[derive(Debug, Clone)]
pub struct CategoryOption {
    pub name: String,
    pub full_tag: String,
    pub count: usize,
    pub disabled: bool,
    pub virtual_filter: Option<VirtualFilter>,
}

#[derive(Debug, Clone)]
pub struct Category {
    pub path: String,
    pub display_name: String,
    pub options: Vec<CategoryOption>,
    pub count: usize,
}

#[derive(Debug, Clone)]
pub struct NoteSummary {
    pub id: i64,
    pub path: String,
    pub title: String,
    pub media_count: usize,
    pub video_count: usize,
    pub memo_count: usize,
    pub related_count: usize,
    pub representative_media_id: Option<i64>,
    pub representative_media_is_video: bool,
    pub representative_media_exists: bool,
}

#[derive(Debug, Clone)]
pub struct MediaSummary {
    pub id: i64,
    pub note_id: i64,
    pub note_path: String,
    pub is_video: bool,
    pub exists: bool,
    pub media_count: usize,
    pub memo_count: usize,
    pub related_count: usize,
}

#[derive(Debug, Clone)]
pub struct DetailLine {
    pub text: String,
    pub urls: Vec<String>,
    pub is_bullet: bool,
    pub indent_level: u8,
    pub linked_note_id: Option<i64>,
}

#[derive(Debug, Clone)]
pub struct NoteDetail {
    pub id: i64,
    pub path: String,
    pub title: String,
    pub author: Option<String>,
    pub author_url: Option<String>,
    pub url: Option<String>,
    pub published: Option<String>,
    pub created: Option<String>,
    pub updated: Option<String>,
    pub tags: Vec<String>,
    pub body_text: String,
    pub memo_lines: Vec<DetailLine>,
    pub related_lines: Vec<DetailLine>,
    pub post_text_end_lines: Vec<DetailLine>,
    pub media: Vec<MediaSummary>,
}

struct ScanItem {
    path: PathBuf,
    relative: String,
    mtime: i64,
    size: i64,
}

struct NoteInsertContext<'a> {
    relative: &'a str,
    root: &'a Path,
    mtime: i64,
    size: i64,
    eligible: bool,
    available_files: Option<&'a BTreeSet<String>>,
}

pub struct Gallery {
    root: PathBuf,
    database_path: PathBuf,
    saf: bool,
    connection: Connection,
    tag_categories: TagCategorySettings,
    note_structure: NoteStructureSettings,
}

pub struct ThumbnailRequest {
    root: PathBuf,
    source: PathBuf,
    media_identity: String,
    media_id: i64,
    size: u32,
    cache_root: PathBuf,
}

impl Gallery {
    pub fn open(vault: &Path, database: &Path) -> Result<Self, CoreError> {
        let root = fs::canonicalize(vault).map_err(|_| CoreError::VaultUnavailable)?;
        if !root.is_dir() {
            return Err(CoreError::InvalidVault);
        }
        let database_path = resolve_database_path(database, &root)?;
        Self::open_at(
            root.clone(),
            root.to_string_lossy().into_owned(),
            false,
            database_path,
        )
    }

    pub fn open_saf(vault_uri: &str, database: &Path) -> Result<Self, CoreError> {
        if !vault_uri.starts_with("content://") || vault_uri.len() > 4_096 {
            return Err(CoreError::InvalidVault);
        }
        let identity = format!("saf:{vault_uri}");
        let database_path = resolve_saf_database_path(database)?;
        Self::open_at(PathBuf::new(), identity, true, database_path)
    }

    fn open_at(
        root: PathBuf,
        vault_identity: String,
        saf: bool,
        database_path: PathBuf,
    ) -> Result<Self, CoreError> {
        let mut connection = Connection::open(&database_path).map_err(|_| CoreError::Database)?;
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            fs::set_permissions(&database_path, fs::Permissions::from_mode(0o600))
                .map_err(|_| CoreError::Database)?;
        }
        connection
            .execute_batch(
                "CREATE TABLE IF NOT EXISTS meta (
                   key TEXT PRIMARY KEY,
                   value TEXT NOT NULL
                 );",
            )
            .map_err(|_| CoreError::Database)?;
        let schema_version = connection
            .query_row(
                "SELECT value FROM meta WHERE key='schema_version'",
                [],
                |row| row.get::<_, String>(0),
            )
            .optional()
            .map_err(|_| CoreError::Database)?;
        if schema_version.as_deref() != Some(INDEX_SCHEMA_VERSION) {
            connection
                .execute_batch(
                    "DROP TABLE IF EXISTS note_tags;
                     DROP TABLE IF EXISTS media;
                     DROP TABLE IF EXISTS scan_state;
                     DROP TABLE IF EXISTS notes;
                     DROP TABLE IF EXISTS tags;
                     DROP TABLE IF EXISTS warnings;",
                )
                .map_err(|_| CoreError::Database)?;
        }
        connection
            .execute_batch(
                "PRAGMA foreign_keys = ON;
                 CREATE TABLE IF NOT EXISTS notes (
                   id INTEGER PRIMARY KEY,
                   path TEXT NOT NULL UNIQUE,
                   title TEXT NOT NULL,
                   url TEXT,
                   published TEXT,
                   created TEXT,
                   updated TEXT,
                   media_count INTEGER NOT NULL,
                   video_count INTEGER NOT NULL,
                   has_memo INTEGER NOT NULL,
                   has_related INTEGER NOT NULL,
                   memo_count INTEGER NOT NULL,
                   related_count INTEGER NOT NULL,
                   mtime INTEGER NOT NULL,
                   size INTEGER NOT NULL,
                   eligible INTEGER NOT NULL DEFAULT 1,
                   filename TEXT NOT NULL
                 );
                 CREATE TABLE IF NOT EXISTS scan_state (
                   path TEXT PRIMARY KEY,
                   mtime INTEGER NOT NULL,
                   size INTEGER NOT NULL
                 );
                 CREATE TABLE IF NOT EXISTS tags (
                   id INTEGER PRIMARY KEY,
                   name TEXT NOT NULL UNIQUE
                 );
                 CREATE TABLE IF NOT EXISTS note_tags (
                   note_id INTEGER NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
                   tag_id INTEGER NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
                   PRIMARY KEY(note_id, tag_id)
                 );
                 CREATE TABLE IF NOT EXISTS media (
                   id INTEGER PRIMARY KEY,
                   note_id INTEGER NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
                   ord INTEGER NOT NULL,
                   rel_path TEXT NOT NULL,
                   kind TEXT NOT NULL,
                   exists_flag INTEGER NOT NULL
                 );
                 CREATE TABLE IF NOT EXISTS warnings (
                   id INTEGER PRIMARY KEY,
                   category TEXT NOT NULL
                 );
                 CREATE INDEX IF NOT EXISTS idx_note_tags_tag ON note_tags(tag_id);
                 CREATE INDEX IF NOT EXISTS idx_notes_eligible_id ON notes(id) WHERE eligible=1;
                 CREATE INDEX IF NOT EXISTS idx_notes_filename ON notes(filename);
                 CREATE INDEX IF NOT EXISTS idx_notes_title_lower ON notes(lower(title));
                 CREATE INDEX IF NOT EXISTS idx_notes_related ON notes(id) WHERE eligible=1 AND has_related != 0;
                 CREATE INDEX IF NOT EXISTS idx_notes_memo ON notes(id) WHERE eligible=1 AND has_memo != 0;
                 CREATE INDEX IF NOT EXISTS idx_notes_multiple_media ON notes(id) WHERE eligible=1 AND media_count >= 2;
                 CREATE INDEX IF NOT EXISTS idx_notes_video ON notes(id) WHERE eligible=1 AND video_count >= 1;",
            )
            .map_err(|_| CoreError::Database)?;
        connection
            .execute(
                "INSERT OR REPLACE INTO meta(key,value) VALUES ('schema_version',?1)",
                [INDEX_SCHEMA_VERSION],
            )
            .map_err(|_| CoreError::Database)?;
        let transaction = connection.transaction().map_err(|_| CoreError::Database)?;
        let indexed_vault = transaction
            .query_row("SELECT value FROM meta WHERE key='vault_root'", [], |row| {
                row.get::<_, String>(0)
            })
            .optional()
            .map_err(|_| CoreError::Database)?;
        if indexed_vault.as_deref() != Some(vault_identity.as_str()) {
            transaction
                .execute_batch(
                    "DELETE FROM note_tags;
                     DELETE FROM media;
                     DELETE FROM notes;
                     DELETE FROM tags;
                     DELETE FROM scan_state;
                     DELETE FROM warnings;",
                )
                .map_err(|_| CoreError::Database)?;
        }
        transaction
            .execute(
                "INSERT OR REPLACE INTO meta(key,value) VALUES ('vault_root',?1)",
                [vault_identity.as_str()],
            )
            .map_err(|_| CoreError::Database)?;
        transaction.commit().map_err(|_| CoreError::Database)?;
        let (note_structure, tag_categories) = load_tag_settings(&database_path)?;
        let structure_fingerprint = format!("{note_structure:?}");
        let previous_structure = connection
            .query_row(
                "SELECT value FROM meta WHERE key='note_structure'",
                [],
                |row| row.get::<_, String>(0),
            )
            .optional()
            .map_err(|_| CoreError::Database)?;
        if previous_structure.as_deref() != Some(&structure_fingerprint) {
            connection
                .execute("DELETE FROM scan_state", [])
                .map_err(|_| CoreError::Database)?;
            connection
                .execute(
                    "INSERT OR REPLACE INTO meta(key,value) VALUES ('note_structure',?1)",
                    [&structure_fingerprint],
                )
                .map_err(|_| CoreError::Database)?;
        }

        Ok(Self {
            root,
            database_path: database_path.to_path_buf(),
            saf,
            connection,
            tag_categories,
            note_structure,
        })
    }

    pub fn scan(&mut self) -> Result<ScanReport, CoreError> {
        if self.saf {
            return Err(CoreError::InvalidVault);
        }
        self.reload_tag_settings()?;
        let (files, traversal_warnings) = collect_notes(&self.root)?;
        let mut traversal_complete = traversal_warnings == 0;
        let mut warnings = traversal_warnings;
        let transaction = self
            .connection
            .transaction()
            .map_err(|_| CoreError::Database)?;
        transaction
            .execute("DELETE FROM warnings", [])
            .map_err(|_| CoreError::Database)?;

        let mut existing = BTreeMap::new();
        {
            let mut statement = transaction
                .prepare(
                    "SELECT s.path, s.mtime, s.size, COALESCE(n.eligible, 0)
                     FROM scan_state s LEFT JOIN notes n ON n.path=s.path",
                )
                .map_err(|_| CoreError::Database)?;
            let rows = statement
                .query_map([], |row| {
                    Ok((
                        row.get::<_, String>(0)?,
                        row.get::<_, i64>(1)?,
                        row.get::<_, i64>(2)?,
                        row.get::<_, bool>(3)?,
                    ))
                })
                .map_err(|_| CoreError::Database)?;
            for row in rows {
                let (path, mtime, size, indexed) = row.map_err(|_| CoreError::Database)?;
                existing.insert(path, (mtime, size, indexed));
            }
        }
        let mut seen = BTreeSet::new();
        let mut pending = Vec::new();
        let mut unchanged = 0;
        let mut unchanged_indexed = 0;
        for path in files {
            let relative = path.strip_prefix(&self.root).map_err(|_| CoreError::Io)?;
            let Some(relative_string) = relative.to_str().map(|path| path.replace('\\', "/"))
            else {
                warnings += 1;
                traversal_complete = false;
                continue;
            };
            seen.insert(relative_string.clone());
            let metadata = match fs::metadata(&path) {
                Ok(metadata) => metadata,
                Err(_) => {
                    transaction
                        .execute("INSERT INTO warnings(category) VALUES ('read')", [])
                        .map_err(|_| CoreError::Database)?;
                    warnings += 1;
                    continue;
                }
            };
            let size = i64::try_from(metadata.len()).unwrap_or(i64::MAX);
            let mtime = metadata
                .modified()
                .ok()
                .and_then(|time| time.duration_since(std::time::UNIX_EPOCH).ok())
                .map(|duration| {
                    duration
                        .as_secs()
                        .saturating_mul(1_000_000_000)
                        .saturating_add(u64::from(duration.subsec_nanos()))
                })
                .and_then(|time| i64::try_from(time).ok())
                .unwrap_or(0);
            if existing
                .get(&relative_string)
                .is_some_and(|(old_mtime, old_size, indexed)| {
                    if (*old_mtime, *old_size) == (mtime, size) {
                        unchanged += 1;
                        unchanged_indexed += usize::from(*indexed);
                        true
                    } else {
                        false
                    }
                })
            {
                continue;
            }
            transaction
                .execute("DELETE FROM notes WHERE path=?1", [&relative_string])
                .map_err(|_| CoreError::Database)?;
            transaction
                .execute("DELETE FROM scan_state WHERE path=?1", [&relative_string])
                .map_err(|_| CoreError::Database)?;
            pending.push(ScanItem {
                path,
                relative: relative_string,
                mtime,
                size,
            });
        }
        if unchanged != 0 {
            refresh_media_existence(&transaction, &self.root)?;
        }

        let mut notes_indexed = unchanged_indexed;
        let worker_count = thread::available_parallelism()
            .map(|count| count.get())
            .unwrap_or(2)
            .saturating_sub(1)
            .clamp(1, 4)
            .min(pending.len().max(1));
        let pending = Arc::new(pending);
        let next = Arc::new(AtomicUsize::new(0));
        let (sender, receiver) = mpsc::sync_channel(worker_count * 2);
        thread::scope(|scope| -> Result<(), CoreError> {
            let mut workers = Vec::new();
            for worker in 0..worker_count {
                let pending = Arc::clone(&pending);
                let next = Arc::clone(&next);
                let sender = sender.clone();
                let note_structure = self.note_structure.clone();
                let handle = thread::Builder::new()
                    .name(format!("gallery-scan-{worker}"))
                    .spawn_scoped(scope, move || {
                        loop {
                            let index = next.fetch_add(1, Ordering::Relaxed);
                            let Some(item) = pending.get(index) else {
                                break;
                            };
                            if sender
                                .send((index, read_parse_note(&item.path, &note_structure)))
                                .is_err()
                            {
                                break;
                            }
                        }
                    })
                    .map_err(|_| CoreError::Worker)?;
                workers.push(handle);
            }
            drop(sender);
            for _ in 0..pending.len() {
                let (index, result) = receiver.recv().map_err(|_| CoreError::Worker)?;
                let item = pending.get(index).ok_or(CoreError::Worker)?;
                match result {
                    Ok(parsed) => {
                        transaction
                            .execute(
                                "INSERT INTO scan_state(path,mtime,size) VALUES (?1,?2,?3)",
                                params![item.relative, item.mtime, item.size],
                            )
                            .map_err(|_| CoreError::Database)?;
                        let eligible = parsed.tags.iter().any(|tag| {
                            self.note_structure
                                .gallery_tag_prefixes
                                .iter()
                                .any(|prefix| tag_matches_prefix(tag, prefix))
                        });
                        insert_note(
                            &transaction,
                            &parsed,
                            NoteInsertContext {
                                relative: &item.relative,
                                root: &self.root,
                                mtime: item.mtime,
                                size: item.size,
                                eligible,
                                available_files: None,
                            },
                        )?;
                        if eligible {
                            notes_indexed += 1;
                        }
                    }
                    Err(category) => {
                        transaction
                            .execute("INSERT INTO warnings(category) VALUES (?1)", [category])
                            .map_err(|_| CoreError::Database)?;
                        warnings += 1;
                    }
                }
            }
            for worker in workers {
                worker.join().map_err(|_| CoreError::Worker)?;
            }
            Ok(())
        })?;
        if traversal_complete {
            for old_path in existing.keys().filter(|path| !seen.contains(*path)) {
                transaction
                    .execute("DELETE FROM notes WHERE path=?1", [old_path])
                    .map_err(|_| CoreError::Database)?;
                transaction
                    .execute("DELETE FROM scan_state WHERE path=?1", [old_path])
                    .map_err(|_| CoreError::Database)?;
            }
        }
        transaction
            .execute("DELETE FROM tags WHERE NOT EXISTS (SELECT 1 FROM note_tags WHERE note_tags.tag_id=tags.id)", [])
            .map_err(|_| CoreError::Database)?;
        transaction.commit().map_err(|_| CoreError::Database)?;
        Ok(ScanReport {
            notes_indexed,
            warnings,
        })
    }

    fn reload_tag_settings(&mut self) -> Result<(), CoreError> {
        let (note_structure, tag_categories) = load_tag_settings(&self.database_path)?;
        let fingerprint = format!("{note_structure:?}");
        let previous = self
            .connection
            .query_row(
                "SELECT value FROM meta WHERE key='note_structure'",
                [],
                |row| row.get::<_, String>(0),
            )
            .optional()
            .map_err(|_| CoreError::Database)?;
        if previous.as_deref() != Some(&fingerprint) {
            self.connection
                .execute("DELETE FROM scan_state", [])
                .map_err(|_| CoreError::Database)?;
            self.connection
                .execute(
                    "INSERT OR REPLACE INTO meta(key,value) VALUES ('note_structure',?1)",
                    [&fingerprint],
                )
                .map_err(|_| CoreError::Database)?;
        }
        self.note_structure = note_structure;
        self.tag_categories = tag_categories;
        Ok(())
    }

    pub fn scan_saf(
        &mut self,
        documents: Vec<SafNoteDocument>,
        file_paths: Vec<String>,
    ) -> Result<ScanReport, CoreError> {
        self.scan_saf_iter(file_paths, documents.into_iter().map(Ok))
    }

    pub fn scan_saf_iter<I>(
        &mut self,
        file_paths: Vec<String>,
        documents: I,
    ) -> Result<ScanReport, CoreError>
    where
        I: IntoIterator<Item = Result<SafNoteDocument, CoreError>>,
    {
        if !self.saf || file_paths.len() > MAX_SAF_DOCUMENTS {
            return Err(CoreError::InvalidVault);
        }
        self.reload_tag_settings()?;

        let mut available_files = BTreeSet::new();
        let mut path_bytes = 0_usize;
        for path in file_paths {
            if !saf_path_within_limits(&path) {
                return Err(CoreError::InvalidVault);
            }
            path_bytes = path_bytes
                .checked_add(path.len())
                .ok_or(CoreError::InvalidVault)?;
            if path_bytes > MAX_SAF_AGGREGATE_PATH_BYTES {
                return Err(CoreError::InvalidVault);
            }
            if let Some(path) = normalize_note_path(&path)
                && !relative_path_is_ignored(&path)
            {
                available_files.insert(path);
            }
        }

        let mut note_bytes = 0_usize;
        let mut warnings = 0;
        let mut notes_indexed = 0;
        let transaction = self
            .connection
            .transaction()
            .map_err(|_| CoreError::Database)?;
        transaction
            .execute_batch(
                "DELETE FROM note_tags;
                 DELETE FROM media;
                 DELETE FROM notes;
                 DELETE FROM tags;
                 DELETE FROM scan_state;
                 DELETE FROM warnings;",
            )
            .map_err(|_| CoreError::Database)?;

        let mut document_count = 0;
        for document in documents {
            let document = document?;
            document_count += 1;
            if document_count > MAX_SAF_DOCUMENTS {
                return Err(CoreError::InvalidVault);
            }
            if !saf_path_within_limits(&document.path) {
                return Err(CoreError::InvalidVault);
            }
            path_bytes = path_bytes
                .checked_add(document.path.len())
                .ok_or(CoreError::InvalidVault)?;
            if path_bytes > MAX_SAF_AGGREGATE_PATH_BYTES {
                return Err(CoreError::InvalidVault);
            }
            let Some(relative) = normalize_note_path(&document.path) else {
                warnings += 1;
                transaction
                    .execute("INSERT INTO warnings(category) VALUES ('read')", [])
                    .map_err(|_| CoreError::Database)?;
                continue;
            };
            if relative_path_is_ignored(&relative) {
                continue;
            }
            if !relative.to_ascii_lowercase().ends_with(".md") {
                continue;
            }
            let Some(content) = document.content else {
                warnings += 1;
                transaction
                    .execute("INSERT INTO warnings(category) VALUES ('read')", [])
                    .map_err(|_| CoreError::Database)?;
                continue;
            };
            if document.size > 0 && usize::try_from(document.size).ok() != Some(content.len()) {
                warnings += 1;
                transaction
                    .execute("INSERT INTO warnings(category) VALUES ('read')", [])
                    .map_err(|_| CoreError::Database)?;
                continue;
            }
            if content.len() > MAX_SAF_NOTE_BYTES {
                return Err(CoreError::InvalidVault);
            }
            note_bytes = note_bytes
                .checked_add(content.len())
                .ok_or(CoreError::InvalidVault)?;
            if note_bytes > MAX_SAF_SCAN_NOTE_BYTES {
                return Err(CoreError::InvalidVault);
            }
            let size = i64::try_from(content.len()).map_err(|_| CoreError::InvalidVault)?;
            let parsed = parse_note_bytes(&content, &self.note_structure);
            match parsed {
                Ok(parsed) => {
                    transaction
                        .execute(
                            "INSERT INTO scan_state(path,mtime,size) VALUES (?1,?2,?3)",
                            params![relative, document.modified_nanos, size],
                        )
                        .map_err(|_| CoreError::Database)?;
                    let eligible = parsed.tags.iter().any(|tag| {
                        self.note_structure
                            .gallery_tag_prefixes
                            .iter()
                            .any(|prefix| tag_matches_prefix(tag, prefix))
                    });
                    insert_note(
                        &transaction,
                        &parsed,
                        NoteInsertContext {
                            relative: &relative,
                            root: &self.root,
                            mtime: document.modified_nanos,
                            size,
                            eligible,
                            available_files: Some(&available_files),
                        },
                    )?;
                    notes_indexed += usize::from(eligible);
                }
                Err(category) => {
                    transaction
                        .execute("INSERT INTO warnings(category) VALUES (?1)", [category])
                        .map_err(|_| CoreError::Database)?;
                    warnings += 1;
                }
            }
        }

        transaction.commit().map_err(|_| CoreError::Database)?;
        Ok(ScanReport {
            notes_indexed,
            warnings,
        })
    }

    pub fn categories(&self) -> Result<Vec<Category>, CoreError> {
        self.categories_for(&[])
    }

    pub fn categories_for(&self, filters: &[String]) -> Result<Vec<Category>, CoreError> {
        self.categories_with_filters(filters, &[], &[])
    }

    pub fn categories_with_filters(
        &self,
        filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
    ) -> Result<Vec<Category>, CoreError> {
        self.categories_with_filter_modes(filters, &[], excluded_filters, virtual_filters)
    }

    pub fn categories_with_filter_modes(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
    ) -> Result<Vec<Category>, CoreError> {
        let plan = CategoryPlan::new(&self.tag_categories);
        let mut buckets: BTreeMap<(usize, String), CategoryBucket> = BTreeMap::new();
        let mut statement = self
            .connection
            .prepare("SELECT name FROM tags ORDER BY name")
            .map_err(|_| CoreError::Database)?;
        let tags = statement
            .query_map([], |row| row.get::<_, String>(0))
            .map_err(|_| CoreError::Database)?;
        for tag in tags {
            let tag = tag.map_err(|_| CoreError::Database)?;
            let has_descendant = statement_has_descendant(&self.connection, &tag)?;
            if has_descendant {
                continue;
            }
            if let Some((order, bucket)) = plan.bucket_for(&tag) {
                let sort_key = (order, bucket.path.clone());
                let name = bucket.option_name(&tag);
                buckets
                    .entry(sort_key)
                    .or_insert(bucket)
                    .options
                    .insert(tag, name);
            }
        }
        let mut filter_buckets: BTreeMap<&str, String> = BTreeMap::new();
        for filter in filters.iter().chain(all_filters).chain(excluded_filters) {
            if let Some(path) = plan.path_for_filter(&self.connection, filter)? {
                filter_buckets.insert(filter.as_str(), path);
            }
        }
        let mut categories = Vec::new();
        for bucket in buckets.into_values() {
            let CategoryBucket {
                path,
                display_name,
                whole_tag,
                options,
                ..
            } = bucket;
            let mut category_filters = Vec::new();
            let mut base_filters = Vec::new();
            for filter in filters {
                if filter_buckets
                    .get(filter.as_str())
                    .is_some_and(|bucket| *bucket == path)
                {
                    category_filters.push(filter.clone());
                } else {
                    base_filters.push(filter.clone());
                }
            }
            let mut category_excluded = Vec::new();
            let mut base_excluded = Vec::new();
            for filter in excluded_filters {
                if filter_buckets
                    .get(filter.as_str())
                    .is_some_and(|bucket| *bucket == path)
                {
                    category_excluded.push(filter.clone());
                } else {
                    base_excluded.push(filter.clone());
                }
            }
            let mut category_all_filters = Vec::new();
            let mut base_all_filters = Vec::new();
            for filter in all_filters {
                if filter_buckets
                    .get(filter.as_str())
                    .is_some_and(|bucket| *bucket == path)
                {
                    category_all_filters.push(filter.clone());
                } else {
                    base_all_filters.push(filter.clone());
                }
            }
            let base_matches = self.matching_note_ids_with_all(
                &base_filters,
                &base_all_filters,
                &base_excluded,
                virtual_filters,
            )?;
            let mut selected_ids = BTreeSet::new();
            for filter in &category_filters {
                selected_ids.extend(note_ids_for_tag(&self.connection, filter)?);
            }
            let selected_all_ids = self.intersect_tag_ids(&category_all_filters)?;
            let mut excluded_ids = BTreeSet::new();
            for filter in &category_excluded {
                excluded_ids.extend(note_ids_for_tag(&self.connection, filter)?);
            }
            let mut category_ids = BTreeSet::new();
            let mut category_options = Vec::new();
            for (full_tag, name) in &options {
                let name = name.clone();
                let option_ids = note_ids_for_tag(&self.connection, full_tag)?;
                category_ids.extend(option_ids.iter().copied());
                let mut matching_option_ids = selected_ids
                    .union(&option_ids)
                    .copied()
                    .collect::<BTreeSet<_>>();
                if !category_all_filters.is_empty() {
                    matching_option_ids = matching_option_ids
                        .intersection(&selected_all_ids)
                        .copied()
                        .collect();
                }
                let count = matching_option_ids
                    .intersection(&base_matches)
                    .filter(|id| !excluded_ids.contains(id))
                    .count();
                let active = !selected_ids.is_disjoint(&option_ids)
                    || !excluded_ids.is_disjoint(&option_ids)
                    || category_all_filters.contains(full_tag);
                category_options.push(CategoryOption {
                    count,
                    disabled: count == 0 && !active,
                    name,
                    full_tag: full_tag.clone(),
                    virtual_filter: None,
                });
            }
            let current_category_ids = if category_all_filters.is_empty() {
                category_ids.clone()
            } else {
                category_ids
                    .intersection(&selected_all_ids)
                    .copied()
                    .collect()
            };
            let count = base_matches.intersection(&current_category_ids).count();
            if let Some(whole_tag) = whole_tag {
                category_options.insert(
                    0,
                    CategoryOption {
                        name: "すべて".to_owned(),
                        full_tag: whole_tag,
                        count,
                        disabled: count == 0
                            && selected_ids.is_empty()
                            && category_all_filters.is_empty()
                            && excluded_ids.is_empty(),
                        virtual_filter: None,
                    },
                );
            }
            categories.push(Category {
                path,
                display_name,
                options: category_options,
                count,
            });
        }
        let matched_count = self
            .matching_note_ids_with_all(filters, all_filters, excluded_filters, virtual_filters)?
            .len();
        let mut content_options = Vec::with_capacity(VIRTUAL_FILTERS.len());
        for (filter, name) in VIRTUAL_FILTERS {
            let mut option_filters = virtual_filters.to_vec();
            option_filters.push(filter);
            let count = self
                .matching_note_ids_with_all(
                    filters,
                    all_filters,
                    excluded_filters,
                    &option_filters,
                )?
                .len();
            content_options.push(CategoryOption {
                name: name.to_owned(),
                full_tag: String::new(),
                count,
                disabled: count == 0 && !virtual_filters.contains(&filter),
                virtual_filter: Some(filter),
            });
        }
        categories.insert(
            0,
            Category {
                path: "@content".to_owned(),
                display_name: "コンテンツ".to_owned(),
                options: content_options,
                count: matched_count,
            },
        );
        Ok(categories)
    }

    pub fn query(&self, filters: &[String], limit: usize) -> Result<Vec<NoteSummary>, CoreError> {
        self.query_page(filters, 0, limit)
    }

    pub fn query_page(
        &self,
        filters: &[String],
        offset: usize,
        limit: usize,
    ) -> Result<Vec<NoteSummary>, CoreError> {
        self.query_filtered_page(filters, &[], offset, limit)
    }

    pub fn query_filtered_page(
        &self,
        filters: &[String],
        virtual_filters: &[VirtualFilter],
        offset: usize,
        limit: usize,
    ) -> Result<Vec<NoteSummary>, CoreError> {
        self.query_filtered_page_search(filters, &[], virtual_filters, "", offset, limit)
    }

    pub fn query_filtered_page_search(
        &self,
        filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
        offset: usize,
        limit: usize,
    ) -> Result<Vec<NoteSummary>, CoreError> {
        self.query_filtered_page_search_with_all(
            filters,
            &[],
            excluded_filters,
            virtual_filters,
            search_query,
            offset,
            limit,
        )
    }

    #[allow(clippy::too_many_arguments)]
    pub fn query_filtered_page_search_with_all(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
        offset: usize,
        limit: usize,
    ) -> Result<Vec<NoteSummary>, CoreError> {
        self.query_filtered_page_search_with_all_and_sort(
            filters,
            all_filters,
            excluded_filters,
            virtual_filters,
            search_query,
            NoteSort::default(),
            offset,
            limit,
        )
    }

    #[allow(clippy::too_many_arguments)]
    pub fn query_filtered_page_search_with_all_and_sort(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
        sort: NoteSort,
        offset: usize,
        limit: usize,
    ) -> Result<Vec<NoteSummary>, CoreError> {
        self.query_filtered_page_search_with_all_and_sort_fuzzy(
            filters,
            all_filters,
            excluded_filters,
            virtual_filters,
            search_query,
            sort,
            true,
            offset,
            limit,
        )
    }

    #[allow(clippy::too_many_arguments)]
    pub fn query_filtered_page_search_with_all_and_sort_fuzzy(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
        sort: NoteSort,
        fuzzy_search: bool,
        offset: usize,
        limit: usize,
    ) -> Result<Vec<NoteSummary>, CoreError> {
        let ordered = self.sorted_note_ids_with_all_and_sort(
            filters,
            all_filters,
            excluded_filters,
            virtual_filters,
            search_query,
            sort,
            fuzzy_search,
        )?;
        let mut result = Vec::new();
        for id in ordered.into_iter().skip(offset).take(limit) {
            let summary = self
                .connection
                .query_row(
                    "SELECT path, title, media_count, video_count, memo_count, related_count
                     FROM notes WHERE id=?1",
                    [id],
                    |row| {
                        let representative_media = self
                            .connection
                            .query_row(
                                "SELECT id, kind, exists_flag FROM media
                                 WHERE note_id=?1 ORDER BY ord LIMIT 1",
                                [id],
                                |media_row| {
                                    Ok((
                                        media_row.get::<_, i64>(0)?,
                                        media_row.get::<_, String>(1)? == "video",
                                        media_row.get::<_, bool>(2)?,
                                    ))
                                },
                            )
                            .optional()?;
                        Ok(NoteSummary {
                            id,
                            path: row.get(0)?,
                            title: row.get(1)?,
                            media_count: row.get::<_, i64>(2)? as usize,
                            video_count: row.get::<_, i64>(3)? as usize,
                            memo_count: row.get::<_, i64>(4)? as usize,
                            related_count: row.get::<_, i64>(5)? as usize,
                            representative_media_id: representative_media.map(|(id, _, _)| id),
                            representative_media_is_video: representative_media
                                .map(|(_, is_video, _)| is_video)
                                .unwrap_or(false),
                            representative_media_exists: representative_media
                                .map(|(_, _, exists)| exists)
                                .unwrap_or(false),
                        })
                    },
                )
                .map_err(|_| CoreError::Database)?;
            result.push(summary);
        }
        Ok(result)
    }

    pub fn count_filtered_notes_with_all(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
    ) -> Result<usize, CoreError> {
        self.count_filtered_notes_with_all_fuzzy(
            filters,
            all_filters,
            excluded_filters,
            virtual_filters,
            search_query,
            true,
        )
    }

    pub fn count_filtered_notes_with_all_fuzzy(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
        fuzzy_search: bool,
    ) -> Result<usize, CoreError> {
        Ok(self
            .sorted_note_ids_with_all_fuzzy(
                filters,
                all_filters,
                excluded_filters,
                virtual_filters,
                search_query,
                fuzzy_search,
            )?
            .len())
    }

    /// Flattens every (not just representative) media item belonging to the
    /// notes matching `filters`/`virtual_filters`, ordered the same way as
    /// `query_filtered_page` (newest `published` first, then media
    /// appearance order within a note), then paginates across that flat list.
    pub fn query_media_filtered_page(
        &self,
        filters: &[String],
        virtual_filters: &[VirtualFilter],
        offset: usize,
        limit: usize,
    ) -> Result<Vec<MediaSummary>, CoreError> {
        self.query_media_filtered_page_search(filters, &[], virtual_filters, "", offset, limit)
    }

    pub fn query_media_filtered_page_search(
        &self,
        filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
        offset: usize,
        limit: usize,
    ) -> Result<Vec<MediaSummary>, CoreError> {
        self.query_media_filtered_page_search_with_all(
            filters,
            &[],
            excluded_filters,
            virtual_filters,
            search_query,
            offset,
            limit,
        )
    }

    #[allow(clippy::too_many_arguments)]
    pub fn query_media_filtered_page_search_with_all(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
        offset: usize,
        limit: usize,
    ) -> Result<Vec<MediaSummary>, CoreError> {
        self.query_media_filtered_page_search_with_all_and_sort(
            filters,
            all_filters,
            excluded_filters,
            virtual_filters,
            search_query,
            NoteSort::default(),
            offset,
            limit,
        )
    }

    #[allow(clippy::too_many_arguments)]
    pub fn query_media_filtered_page_search_with_all_and_sort(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
        sort: NoteSort,
        offset: usize,
        limit: usize,
    ) -> Result<Vec<MediaSummary>, CoreError> {
        self.query_media_filtered_page_search_with_all_and_sort_fuzzy(
            filters,
            all_filters,
            excluded_filters,
            virtual_filters,
            search_query,
            sort,
            true,
            offset,
            limit,
        )
    }

    #[allow(clippy::too_many_arguments)]
    pub fn query_media_filtered_page_search_with_all_and_sort_fuzzy(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
        sort: NoteSort,
        fuzzy_search: bool,
        offset: usize,
        limit: usize,
    ) -> Result<Vec<MediaSummary>, CoreError> {
        let ordered = self.sorted_note_ids_with_all_and_sort(
            filters,
            all_filters,
            excluded_filters,
            virtual_filters,
            search_query,
            sort,
            fuzzy_search,
        )?;
        let mut result = Vec::new();
        let mut skipped = 0usize;
        for note_id in ordered {
            if result.len() >= limit {
                break;
            }
            let (note_path, media_count, memo_count, related_count) = self
                .connection
                .query_row(
                    "SELECT path, media_count, memo_count, related_count
                     FROM notes WHERE id=?1",
                    [note_id],
                    |row| {
                        Ok((
                            row.get::<_, String>(0)?,
                            row.get::<_, i64>(1)? as usize,
                            row.get::<_, i64>(2)? as usize,
                            row.get::<_, i64>(3)? as usize,
                        ))
                    },
                )
                .map_err(|_| CoreError::Database)?;
            let mut statement = self
                .connection
                .prepare("SELECT id, kind, exists_flag FROM media WHERE note_id=?1 ORDER BY ord")
                .map_err(|_| CoreError::Database)?;
            let rows = statement
                .query_map([note_id], |row| {
                    Ok((
                        row.get::<_, i64>(0)?,
                        row.get::<_, String>(1)?,
                        row.get::<_, i64>(2)?,
                    ))
                })
                .map_err(|_| CoreError::Database)?;
            for row in rows {
                let (media_id, kind, exists_flag) = row.map_err(|_| CoreError::Database)?;
                if skipped < offset {
                    skipped += 1;
                    continue;
                }
                if result.len() >= limit {
                    break;
                }
                result.push(MediaSummary {
                    id: media_id,
                    note_id,
                    note_path: note_path.clone(),
                    is_video: kind == "video",
                    exists: exists_flag != 0,
                    media_count,
                    memo_count,
                    related_count,
                });
            }
        }
        Ok(result)
    }

    pub fn count_filtered_media_with_all(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
    ) -> Result<usize, CoreError> {
        self.count_filtered_media_with_all_fuzzy(
            filters,
            all_filters,
            excluded_filters,
            virtual_filters,
            search_query,
            true,
        )
    }

    pub fn count_filtered_media_with_all_fuzzy(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
        fuzzy_search: bool,
    ) -> Result<usize, CoreError> {
        let note_ids = self.sorted_note_ids_with_all_fuzzy(
            filters,
            all_filters,
            excluded_filters,
            virtual_filters,
            search_query,
            fuzzy_search,
        )?;
        let mut statement = self
            .connection
            .prepare("SELECT COUNT(*) FROM media WHERE note_id=?1")
            .map_err(|_| CoreError::Database)?;
        note_ids.into_iter().try_fold(0usize, |count, note_id| {
            let note_media_count = statement
                .query_row([note_id], |row| row.get::<_, i64>(0))
                .map_err(|_| CoreError::Database)?;
            Ok(count.saturating_add(note_media_count as usize))
        })
    }

    fn sorted_note_ids_with_all_fuzzy(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
        fuzzy_search: bool,
    ) -> Result<Vec<i64>, CoreError> {
        self.sorted_note_ids_with_all_and_sort(
            filters,
            all_filters,
            excluded_filters,
            virtual_filters,
            search_query,
            NoteSort::default(),
            fuzzy_search,
        )
    }

    #[allow(clippy::too_many_arguments)]
    fn sorted_note_ids_with_all_and_sort(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
        search_query: &str,
        sort: NoteSort,
        fuzzy_search: bool,
    ) -> Result<Vec<i64>, CoreError> {
        let (search_terms, query_filters, query_all_filters, query_excluded_filters) =
            parse_note_search_query(search_query);
        let mut filters = filters.to_vec();
        filters.extend(if fuzzy_search {
            self.expand_fuzzy_tag_queries(query_filters)?
        } else {
            query_filters
        });
        let mut all_filters = all_filters.to_vec();
        all_filters.extend(if fuzzy_search {
            self.expand_fuzzy_tag_queries(query_all_filters)?
        } else {
            query_all_filters
        });
        let mut excluded_filters = excluded_filters.to_vec();
        excluded_filters.extend(if fuzzy_search {
            self.expand_fuzzy_tag_queries(query_excluded_filters)?
        } else {
            query_excluded_filters
        });
        let mut ids = self
            .matching_note_ids_with_all(&filters, &all_filters, &excluded_filters, virtual_filters)?
            .into_iter()
            .collect::<Vec<_>>();
        if !search_terms.is_empty() {
            let mut searched_ids = Vec::with_capacity(ids.len());
            let mut tag_statement = self
                .connection
                .prepare(
                    "SELECT tags.name FROM note_tags
                     JOIN tags ON tags.id=note_tags.tag_id
                     WHERE note_tags.note_id=?1",
                )
                .map_err(|_| CoreError::Database)?;
            for id in ids {
                let (title, path) = self
                    .connection
                    .query_row("SELECT title, path FROM notes WHERE id=?1", [id], |row| {
                        Ok((row.get::<_, String>(0)?, row.get::<_, String>(1)?))
                    })
                    .map_err(|_| CoreError::Database)?;
                let tags = tag_statement
                    .query_map([id], |row| row.get::<_, String>(0))
                    .map_err(|_| CoreError::Database)?
                    .collect::<Result<Vec<_>, _>>()
                    .map_err(|_| CoreError::Database)?;
                let matches = search_terms.iter().all(|term| {
                    let fuzzy = match term.mode {
                        SearchTextMode::Default => fuzzy_search,
                        SearchTextMode::Fuzzy => true,
                        SearchTextMode::ExactWord => false,
                    };
                    if term.mode == SearchTextMode::ExactWord {
                        exact_word_match(&title, &term.text)
                            || exact_word_match(&path, &term.text)
                            || tags.iter().any(|tag| exact_word_match(tag, &term.text))
                    } else if fuzzy {
                        fuzzy_note_match(&title, &path, &term.text)
                            || tags
                                .iter()
                                .any(|tag| fuzzy_tag_match_score(tag, &term.text).is_some())
                    } else {
                        let term = term.text.to_lowercase();
                        title.to_lowercase().contains(&term)
                            || path.to_lowercase().contains(&term)
                            || tags.iter().any(|tag| tag.to_lowercase().contains(&term))
                    }
                });
                if matches {
                    searched_ids.push(id);
                }
            }
            ids = searched_ids;
        }
        let mut with_date = Vec::with_capacity(ids.len());
        for id in ids {
            let (published, created, path): (Option<String>, Option<String>, String) = self
                .connection
                .query_row(
                    "SELECT published, created, path FROM notes WHERE id=?1",
                    [id],
                    |row| Ok((row.get(0)?, row.get(1)?, row.get(2)?)),
                )
                .map_err(|_| CoreError::Database)?;
            let date = match sort.field {
                NoteSortField::Published => published,
                NoteSortField::Created => created,
            };
            with_date.push((date, path, id));
        }
        with_date.sort_by(|(left_date, left_path, _), (right_date, right_path, _)| {
            let date_order = match (left_date, right_date) {
                (Some(left), Some(right)) => match sort.direction {
                    SortDirection::Ascending => left.cmp(right),
                    SortDirection::Descending => right.cmp(left),
                },
                (Some(_), None) => std::cmp::Ordering::Less,
                (None, Some(_)) => std::cmp::Ordering::Greater,
                (None, None) => std::cmp::Ordering::Equal,
            };
            date_order.then_with(|| left_path.cmp(right_path))
        });
        Ok(with_date.into_iter().map(|(_, _, id)| id).collect())
    }

    fn expand_fuzzy_tag_queries(&self, filters: Vec<String>) -> Result<Vec<String>, CoreError> {
        let mut statement = self
            .connection
            .prepare("SELECT name FROM tags ORDER BY name")
            .map_err(|_| CoreError::Database)?;
        let tags = statement
            .query_map([], |row| row.get::<_, String>(0))
            .map_err(|_| CoreError::Database)?
            .collect::<Result<Vec<_>, _>>()
            .map_err(|_| CoreError::Database)?;
        Ok(filters
            .into_iter()
            .map(|filter| {
                tags.iter()
                    .filter_map(|tag| fuzzy_tag_match_score(tag, &filter).map(|score| (score, tag)))
                    .min_by(|(left_score, left_tag), (right_score, right_tag)| {
                        left_score
                            .cmp(right_score)
                            .then_with(|| left_tag.cmp(right_tag))
                    })
                    .map(|(_, tag)| tag.clone())
                    .unwrap_or(filter)
            })
            .collect())
    }

    fn matching_note_ids_with_all(
        &self,
        filters: &[String],
        all_filters: &[String],
        excluded_filters: &[String],
        virtual_filters: &[VirtualFilter],
    ) -> Result<BTreeSet<i64>, CoreError> {
        let plan = CategoryPlan::new(&self.tag_categories);
        let mut grouped_filters: BTreeMap<String, BTreeSet<String>> = BTreeMap::new();
        for filter in filters {
            let category = plan
                .path_for_filter(&self.connection, filter)?
                .unwrap_or_else(|| filter.clone());
            grouped_filters
                .entry(category)
                .or_default()
                .insert(filter.clone());
        }
        let mut candidates: Option<BTreeSet<i64>> = None;
        for alternatives in grouped_filters.values() {
            let mut category_ids = BTreeSet::new();
            for tag in alternatives {
                category_ids.extend(note_ids_for_tag(&self.connection, tag)?);
            }
            candidates = Some(match candidates {
                None => category_ids,
                Some(current) => current.intersection(&category_ids).copied().collect(),
            });
        }
        if !all_filters.is_empty() {
            let required_ids = self.intersect_tag_ids(all_filters)?;
            candidates = Some(match candidates {
                None => required_ids,
                Some(current) => current.intersection(&required_ids).copied().collect(),
            });
        }
        for virtual_filter in virtual_filters {
            let virtual_ids = note_ids_for_virtual_filter(&self.connection, *virtual_filter)?;
            candidates = Some(match candidates {
                None => virtual_ids,
                Some(current) => current.intersection(&virtual_ids).copied().collect(),
            });
        }
        let mut candidates = match candidates {
            Some(ids) => ids,
            None => all_note_ids(&self.connection)?,
        };
        for tag in excluded_filters {
            for note_id in note_ids_for_tag(&self.connection, tag)? {
                candidates.remove(&note_id);
            }
        }
        Ok(candidates)
    }

    fn intersect_tag_ids(&self, tags: &[String]) -> Result<BTreeSet<i64>, CoreError> {
        let mut matching: Option<BTreeSet<i64>> = None;
        for tag in tags {
            let ids = note_ids_for_tag(&self.connection, tag)?;
            matching = Some(match matching {
                None => ids,
                Some(current) => current.intersection(&ids).copied().collect(),
            });
        }
        Ok(matching.unwrap_or_default())
    }

    pub fn warning_count(&self) -> Result<usize, CoreError> {
        self.connection
            .query_row("SELECT COUNT(*) FROM warnings", [], |row| {
                row.get::<_, i64>(0).map(|n| n as usize)
            })
            .map_err(|_| CoreError::Database)
    }

    pub fn note_path(&self, note_id: i64) -> Result<Option<String>, CoreError> {
        self.connection
            .query_row("SELECT path FROM notes WHERE id=?1", [note_id], |row| {
                row.get::<_, String>(0)
            })
            .optional()
            .map_err(|_| CoreError::Database)
    }

    pub fn get_thumbnail(
        &self,
        media_id: i64,
        size: u32,
        cache_root: &Path,
    ) -> Result<Option<Vec<u8>>, CoreError> {
        self.prepare_thumbnail(media_id, size, cache_root)?
            .map(ThumbnailRequest::load)
            .transpose()
            .map(Option::flatten)
    }

    pub fn prepare_thumbnail(
        &self,
        media_id: i64,
        size: u32,
        cache_root: &Path,
    ) -> Result<Option<ThumbnailRequest>, CoreError> {
        if size == 0 || size > MAX_THUMBNAIL_SIZE {
            return Err(CoreError::Io);
        }
        let Some((source, media_identity, is_video)) = self.media_path(media_id)? else {
            return Ok(None);
        };
        if is_video {
            return Ok(None);
        }
        Ok(Some(ThumbnailRequest {
            root: self.root.clone(),
            source,
            media_identity,
            media_id,
            size,
            cache_root: cache_root.to_path_buf(),
        }))
    }
}
