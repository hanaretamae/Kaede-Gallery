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
mod category_query;
mod detail;
mod media_query;
mod note_query;
mod notes;
mod open;
mod paths;
mod private_data;
mod query;
mod scan;
mod search;
#[cfg(test)]
mod tests;
mod thumbnail;
mod types;

use categories::*;
pub use notes::*;
use paths::*;
pub use private_data::*;
use query::*;
use search::*;
use thumbnail::*;
pub use types::*;

const INDEX_SCHEMA_VERSION: &str = "5";
const MAX_THUMBNAIL_SOURCE_BYTES: u64 = 64 * 1024 * 1024;
const MAX_THUMBNAIL_PIXELS: u64 = 32 * 1024 * 1024;
const MAX_THUMBNAIL_DIMENSION: u32 = 16_384;
const MAX_THUMBNAIL_ALLOCATION: u64 = 192 * 1024 * 1024;
const MAX_THUMBNAIL_SIZE: u32 = 1_024;
static THUMBNAIL_LOCK: RwLock<()> = RwLock::new(());
static THUMBNAIL_CACHE_LOCK: Mutex<()> = Mutex::new(());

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
