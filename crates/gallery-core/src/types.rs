//! Public data types returned by the gallery core.

use super::*;

pub(crate) const VIRTUAL_FILTERS: [(VirtualFilter, &str); 4] = [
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

/// What a gallery request matches and how its notes are ordered. The default matches every
/// eligible note, newest first, with fuzzy tag matching in the search text.
#[derive(Debug, Clone, Copy)]
pub struct NoteQuery<'a> {
    /// A note must carry at least one of these tags (ignored when empty).
    pub include_tags: &'a [String],
    /// A note must carry every one of these tags.
    pub and_tags: &'a [String],
    /// A note must carry none of these tags.
    pub excluded_tags: &'a [String],
    pub virtual_filters: &'a [VirtualFilter],
    /// Search text, which may also contain tag terms.
    pub search_text: &'a str,
    pub sort: NoteSort,
    pub fuzzy_search: bool,
}

impl Default for NoteQuery<'_> {
    fn default() -> Self {
        Self {
            include_tags: &[],
            and_tags: &[],
            excluded_tags: &[],
            virtual_filters: &[],
            search_text: "",
            sort: NoteSort::default(),
            fuzzy_search: true,
        }
    }
}

/// One page of query results and the number of results across all pages.
#[derive(Debug, Clone)]
pub struct QueryPage<T> {
    pub items: Vec<T>,
    pub total: usize,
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
