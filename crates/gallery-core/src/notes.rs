use super::*;

/// A single note that did not become a gallery item, with the reason (no
/// paths/tags/titles are logged elsewhere; this is an explicit, opt-in,
/// local-only diagnostic for the person running the CLI against their own
/// Vault, per docs/design.md §15.4).
#[derive(Debug, Clone)]
pub struct NoteDiagnostic {
    pub path: String,
    pub reason: String,
}

/// Walks the Vault like `scan` does, but reports every `.md` file that would
/// not end up in the gallery (read failures, size/parse errors, or a parsed
/// note without a `source/` tag) together with the reason. Does not touch the
/// index; intended for `gallery-cli diagnose` to let a person find out why
/// their note count differs from what they expect.
pub fn diagnose_notes(vault: &Path) -> Result<Vec<NoteDiagnostic>, CoreError> {
    let root = fs::canonicalize(vault).map_err(|_| CoreError::VaultUnavailable)?;
    if !root.is_dir() {
        return Err(CoreError::InvalidVault);
    }
    let (files, _traversal_warnings) = collect_notes(&root)?;
    let mut diagnostics = Vec::new();
    for path in files {
        let Some(relative) = path
            .strip_prefix(&root)
            .ok()
            .and_then(|path| path.to_str())
            .map(|path| path.replace('\\', "/"))
        else {
            continue;
        };
        let metadata = match fs::metadata(&path) {
            Ok(metadata) => metadata,
            Err(_) => {
                diagnostics.push(NoteDiagnostic {
                    path: relative,
                    reason: "ファイルを読み込めません".to_owned(),
                });
                continue;
            }
        };
        if metadata.len() > gallery_parse::MAX_NOTE_BYTES as u64 {
            diagnostics.push(NoteDiagnostic {
                path: relative,
                reason: "ファイルサイズの上限を超えています".to_owned(),
            });
            continue;
        }
        let content = match fs::read_to_string(&path) {
            Ok(content) => content,
            Err(_) => {
                diagnostics.push(NoteDiagnostic {
                    path: relative,
                    reason: "文字コードが UTF-8 ではないか、読み込めません".to_owned(),
                });
                continue;
            }
        };
        match parse_note(&content) {
            Ok(parsed) => {
                if !parsed.tags.iter().any(|tag| tag.starts_with("source/")) {
                    diagnostics.push(NoteDiagnostic {
                        path: relative,
                        reason: "source/ から始まるタグがありません".to_owned(),
                    });
                }
            }
            Err(error) => diagnostics.push(NoteDiagnostic {
                path: relative,
                reason: error.to_string(),
            }),
        }
    }
    Ok(diagnostics)
}

pub(crate) fn collect_notes(root: &Path) -> Result<(Vec<PathBuf>, usize), CoreError> {
    let mut pending = vec![root.to_path_buf()];
    let mut notes = Vec::new();
    let mut warnings = 0;
    while let Some(directory) = pending.pop() {
        let entries = match fs::read_dir(&directory) {
            Ok(entries) => entries,
            Err(_) if directory == root => return Err(CoreError::Io),
            Err(_) => {
                warnings += 1;
                continue;
            }
        };
        for entry in entries {
            let entry = match entry {
                Ok(entry) => entry,
                Err(_) => {
                    warnings += 1;
                    continue;
                }
            };
            let file_type = match entry.file_type() {
                Ok(file_type) => file_type,
                Err(_) => {
                    warnings += 1;
                    continue;
                }
            };
            let name = entry.file_name().to_string_lossy().to_string();
            if ignored_name(&name) {
                continue;
            }
            if file_type.is_symlink() {
                continue;
            }
            if file_type.is_dir() {
                pending.push(entry.path());
            } else if file_type.is_file()
                && entry
                    .path()
                    .extension()
                    .is_some_and(|ext| ext.eq_ignore_ascii_case("md"))
            {
                notes.push(entry.path());
            }
        }
    }
    notes.sort();
    Ok((notes, warnings))
}

pub(crate) fn ignored_name(name: &str) -> bool {
    name.starts_with('.')
        || matches!(
            name,
            ".obsidian" | ".trash" | ".stfolder" | ".stversions" | ".stignore"
        )
        || name.contains(".sync-conflict-")
        || (name.starts_with(".syncthing.") && name.ends_with(".tmp"))
        || name.starts_with("~syncthing~")
}

pub(crate) fn load_tag_settings(
    database_path: &Path,
) -> Result<(NoteStructureSettings, TagCategorySettings), CoreError> {
    let (mut note_structure, mut tag_categories) =
        if let Some(contents) = read_tag_settings_file(database_path)? {
            (
                parse_note_structure_settings(&contents).map_err(|_| CoreError::Database)?,
                parse_tag_category_settings(&contents).map_err(|_| CoreError::Database)?,
            )
        } else {
            (
                NoteStructureSettings::default(),
                TagCategorySettings::default(),
            )
        };
    if let Some(contents) = read_gallery_tag_settings_file(database_path)? {
        let gallery_settings =
            parse_note_structure_settings(&contents).map_err(|_| CoreError::Database)?;
        note_structure.gallery_tag_prefixes = gallery_settings.gallery_tag_prefixes;
        if let Some(categories) =
            parse_optional_tag_category_settings(&contents).map_err(|_| CoreError::Database)?
        {
            tag_categories = categories;
        }
    }
    Ok((note_structure, tag_categories))
}

pub(crate) fn read_tag_settings_file(database_path: &Path) -> Result<Option<String>, CoreError> {
    read_private_settings_file(database_path, "tag-settings.json")
}

pub(crate) fn read_gallery_tag_settings_file(
    database_path: &Path,
) -> Result<Option<String>, CoreError> {
    read_private_settings_file(database_path, "gallery-tag-settings.json")
}

pub(crate) fn read_private_settings_file(
    database_path: &Path,
    file_name: &str,
) -> Result<Option<String>, CoreError> {
    let settings_path = database_path
        .parent()
        .ok_or(CoreError::Database)?
        .join(file_name);
    let metadata = match fs::symlink_metadata(&settings_path) {
        Ok(metadata) => metadata,
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => {
            return Ok(None);
        }
        Err(_) => return Err(CoreError::Database),
    };
    if !metadata.file_type().is_file() || metadata.len() > gallery_parse::MAX_SETTINGS_BYTES as u64
    {
        return Err(CoreError::Database);
    }
    #[cfg(unix)]
    {
        use std::os::unix::fs::MetadataExt;
        if metadata.nlink() > 1 {
            return Err(CoreError::Database);
        }
    }
    let canonical_settings = fs::canonicalize(&settings_path).map_err(|_| CoreError::Database)?;
    let canonical_parent = fs::canonicalize(settings_path.parent().ok_or(CoreError::Database)?)
        .map_err(|_| CoreError::Database)?;
    if canonical_settings.parent() != Some(canonical_parent.as_path()) {
        return Err(CoreError::Database);
    }
    fs::read_to_string(canonical_settings)
        .map(Some)
        .map_err(|_| CoreError::Database)
}

pub(crate) fn read_parse_note(
    path: &Path,
    settings: &NoteStructureSettings,
) -> Result<ParsedNote, &'static str> {
    let metadata = fs::metadata(path).map_err(|_| "read")?;
    if metadata.len() > gallery_parse::MAX_NOTE_BYTES as u64 {
        return Err("oversized");
    }
    let file = File::open(path).map_err(|_| "read")?;
    let mut content = String::with_capacity(metadata.len() as usize);
    file.take((gallery_parse::MAX_NOTE_BYTES + 1) as u64)
        .read_to_string(&mut content)
        .map_err(|_| "read")?;
    parse_note_content(&content, settings)
}

pub(crate) fn parse_note_bytes(
    content: &[u8],
    settings: &NoteStructureSettings,
) -> Result<ParsedNote, &'static str> {
    if content.len() > gallery_parse::MAX_NOTE_BYTES {
        return Err("oversized");
    }
    let content = std::str::from_utf8(content).map_err(|_| "read")?;
    parse_note_content(content, settings)
}

pub(crate) fn parse_note_content(
    content: &str,
    settings: &NoteStructureSettings,
) -> Result<ParsedNote, &'static str> {
    parse_note_for_link_target(content, settings).map_err(|error| match error {
        gallery_parse::ParseError::NoteTooLarge
        | gallery_parse::ParseError::FrontmatterTooLarge
        | gallery_parse::ParseError::TooManyTags => "limit",
        _ => "parse",
    })
}

/// Runs a statement from the connection's statement cache. A scan runs the same few statements
/// for every note, and compiling them each time took most of the indexing thread's time.
pub(crate) fn execute_cached<P: rusqlite::Params>(
    transaction: &Transaction<'_>,
    sql: &str,
    params: P,
) -> Result<usize, CoreError> {
    transaction
        .prepare_cached(sql)
        .and_then(|mut statement| statement.execute(params))
        .map_err(|_| CoreError::Database)
}

pub(crate) fn insert_note(
    transaction: &Transaction<'_>,
    note: &ParsedNote,
    context: NoteInsertContext<'_>,
) -> Result<(), CoreError> {
    let NoteInsertContext {
        relative,
        root,
        mtime,
        size,
        eligible,
        available_files,
    } = context;
    let filename = Path::new(relative)
        .file_name()
        .and_then(|name| name.to_str())
        .ok_or(CoreError::Database)?;
    let videos = note
        .media
        .iter()
        .filter(|media| media.kind == MediaKind::Video)
        .count();
    execute_cached(transaction, "INSERT INTO notes(path,title,url,published,created,updated,media_count,video_count,has_memo,has_related,memo_count,related_count,mtime,size,eligible,filename)
             VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,?11,?12,?13,?14,?15,?16)",
            params![relative, note.title, note.url, note.published, note.created, note.updated, note.media.len() as i64, videos as i64, !note.memo_lines.is_empty(), !note.related_lines.is_empty(), note.memo_lines.len() as i64, note.related_lines.len() as i64, mtime, size, eligible, filename])?;
    let note_id = transaction.last_insert_rowid();
    if eligible {
        for tag in expanded_tags(&note.tags) {
            execute_cached(
                transaction,
                "INSERT OR IGNORE INTO tags(name) VALUES (?1)",
                [&tag],
            )?;
            let tag_id: i64 = transaction
                .prepare_cached("SELECT id FROM tags WHERE name=?1")
                .and_then(|mut statement| statement.query_row([&tag], |row| row.get(0)))
                .map_err(|_| CoreError::Database)?;
            execute_cached(
                transaction,
                "INSERT INTO note_tags(note_id,tag_id) VALUES (?1,?2)",
                params![note_id, tag_id],
            )?;
        }
    }
    if eligible {
        for (ordinal, media) in note.media.iter().enumerate() {
            let exists = if let Some(available_files) = available_files {
                resolve_media_relative_path(relative, &media.path)
                    .is_some_and(|path| available_files.contains(&path))
            } else {
                safe_media_exists(root, relative, &media.path)
            };
            execute_cached(
                transaction,
                "INSERT INTO media(note_id,ord,rel_path,kind,exists_flag) VALUES (?1,?2,?3,?4,?5)",
                params![
                    note_id,
                    ordinal as i64,
                    media.path,
                    if media.kind == MediaKind::Video {
                        "video"
                    } else {
                        "image"
                    },
                    exists
                ],
            )?;
        }
    }
    Ok(())
}

pub(crate) fn resolve_media_relative_path(note_path: &str, media_path: &str) -> Option<String> {
    let parent = Path::new(note_path)
        .parent()
        .unwrap_or_else(|| Path::new(""));
    normalize_note_path(&parent.join(media_path).to_string_lossy())
}

pub(crate) fn relative_path_is_ignored(path: &str) -> bool {
    Path::new(path)
        .components()
        .filter_map(|component| match component {
            Component::Normal(name) => name.to_str(),
            _ => None,
        })
        .any(ignored_name)
}

pub(crate) fn refresh_media_existence(
    transaction: &Transaction<'_>,
    root: &Path,
) -> Result<(), CoreError> {
    let media_paths = {
        let mut statement = transaction
            .prepare(
                "SELECT media.id, notes.path, media.rel_path, media.exists_flag
                 FROM media JOIN notes ON media.note_id=notes.id",
            )
            .map_err(|_| CoreError::Database)?;
        let rows = statement
            .query_map([], |row| {
                Ok((
                    row.get::<_, i64>(0)?,
                    row.get::<_, String>(1)?,
                    row.get::<_, String>(2)?,
                    row.get::<_, bool>(3)?,
                ))
            })
            .map_err(|_| CoreError::Database)?;
        rows.collect::<Result<Vec<_>, _>>()
            .map_err(|_| CoreError::Database)?
    };
    let mut update = transaction
        .prepare("UPDATE media SET exists_flag=?1 WHERE id=?2 AND exists_flag != ?1")
        .map_err(|_| CoreError::Database)?;
    for (media_id, note_path, media_path, was_present) in media_paths {
        let exists = safe_media_exists(root, &note_path, &media_path);
        if exists != was_present {
            update
                .execute(params![exists, media_id])
                .map_err(|_| CoreError::Database)?;
        }
    }
    Ok(())
}

pub(crate) fn safe_media_exists(root: &Path, note_path: &str, media_path: &str) -> bool {
    resolve_media(root, note_path, media_path).is_some()
}

pub(crate) fn resolve_media(root: &Path, note_path: &str, media_path: &str) -> Option<PathBuf> {
    let relative_note = Path::new(note_path);
    let parent = relative_note.parent()?;
    let requested = Path::new(media_path);
    if requested.is_absolute()
        || requested
            .components()
            .any(|component| matches!(component, Component::Prefix(_) | Component::RootDir))
    {
        return None;
    }
    let joined = root.join(parent).join(requested);
    let canonical = fs::canonicalize(joined).ok()?;
    (canonical.starts_with(root) && canonical.is_file()).then_some(canonical)
}
