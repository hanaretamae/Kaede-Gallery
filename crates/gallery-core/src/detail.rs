use super::*;

impl Gallery {
    pub fn video_source_path(&self, media_id: i64) -> Result<Option<PathBuf>, CoreError> {
        let Some((source, _, is_video)) = self.media_path(media_id)? else {
            return Ok(None);
        };
        if !is_video {
            return Ok(None);
        }
        let metadata = fs::metadata(&source).map_err(|_| CoreError::Io)?;
        if !metadata.is_file() || metadata.len() > MAX_THUMBNAIL_SOURCE_BYTES {
            return Ok(None);
        }
        Ok(Some(source))
    }

    pub fn media_source_path(&self, media_id: i64) -> Result<Option<PathBuf>, CoreError> {
        let Some((source, _, _)) = self.media_path(media_id)? else {
            return Ok(None);
        };
        let metadata = fs::metadata(&source).map_err(|_| CoreError::Io)?;
        if !metadata.is_file() {
            return Ok(None);
        }
        Ok(Some(source))
    }

    pub fn media_relative_path(&self, media_id: i64) -> Result<Option<String>, CoreError> {
        self.media_relative_path_for_kind(media_id, None)
    }

    pub fn video_media_relative_path(&self, media_id: i64) -> Result<Option<String>, CoreError> {
        self.media_relative_path_for_kind(media_id, Some("video"))
    }

    pub(crate) fn media_relative_path_for_kind(
        &self,
        media_id: i64,
        kind: Option<&str>,
    ) -> Result<Option<String>, CoreError> {
        if !self.saf {
            return Err(CoreError::InvalidVault);
        }
        let media = self
            .connection
            .query_row(
                "SELECT notes.path, media.rel_path, media.exists_flag, media.kind
                 FROM media JOIN notes ON notes.id=media.note_id WHERE media.id=?1",
                [media_id],
                |row| {
                    Ok((
                        row.get::<_, String>(0)?,
                        row.get::<_, String>(1)?,
                        row.get::<_, bool>(2)?,
                        row.get::<_, String>(3)?,
                    ))
                },
            )
            .optional()
            .map_err(|_| CoreError::Database)?;
        let Some((note_path, media_path, exists, actual_kind)) = media else {
            return Ok(None);
        };
        if !exists || kind.is_some_and(|kind| kind != actual_kind) {
            return Ok(None);
        }
        Ok(resolve_media_relative_path(&note_path, &media_path))
    }

    pub fn note_detail(&self, note_id: i64) -> Result<Option<NoteDetail>, CoreError> {
        self.note_detail_with_content(note_id, None)
    }

    pub fn note_detail_saf(
        &self,
        note_id: i64,
        content: &[u8],
    ) -> Result<Option<NoteDetail>, CoreError> {
        if !self.saf {
            return Err(CoreError::InvalidVault);
        }
        self.note_detail_with_content(note_id, Some(content))
    }

    pub(crate) fn note_detail_with_content(
        &self,
        note_id: i64,
        content: Option<&[u8]>,
    ) -> Result<Option<NoteDetail>, CoreError> {
        let indexed_note = self
            .connection
            .query_row(
                "SELECT path, eligible FROM notes WHERE id=?1",
                [note_id],
                |row| Ok((row.get::<_, String>(0)?, row.get::<_, bool>(1)?)),
            )
            .optional()
            .map_err(|_| CoreError::Database)?;
        let Some((indexed_path, eligible)) = indexed_note else {
            return Ok(None);
        };
        let parsed = if self.saf {
            parse_note_bytes(content.ok_or(CoreError::Io)?, &self.note_structure)
                .map_err(|_| CoreError::Io)?
        } else {
            let path =
                fs::canonicalize(self.root.join(&indexed_path)).map_err(|_| CoreError::Io)?;
            if !path.starts_with(&self.root) || !path.is_file() {
                return Err(CoreError::Io);
            }
            read_parse_note(&path, &self.note_structure).map_err(|_| CoreError::Io)?
        };
        if !eligible {
            let has_media: bool = self
                .connection
                .query_row(
                    "SELECT EXISTS(SELECT 1 FROM media WHERE note_id=?1)",
                    [note_id],
                    |row| row.get(0),
                )
                .map_err(|_| CoreError::Database)?;
            if !has_media {
                for (ordinal, media) in parsed.media.iter().enumerate() {
                    let exists =
                        !self.saf && safe_media_exists(&self.root, &indexed_path, &media.path);
                    self.connection
                        .execute(
                            "INSERT INTO media(note_id,ord,rel_path,kind,exists_flag)
                             VALUES (?1,?2,?3,?4,?5)",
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
                        )
                        .map_err(|_| CoreError::Database)?;
                }
            }
        }
        let media = {
            let mut statement = self
                .connection
                .prepare(
                    "SELECT media.id, media.note_id, notes.path, media.kind,
                            media.exists_flag, notes.media_count, notes.memo_count,
                            notes.related_count
                     FROM media JOIN notes ON notes.id=media.note_id
                     WHERE media.note_id=?1 ORDER BY media.ord",
                )
                .map_err(|_| CoreError::Database)?;
            let rows = statement
                .query_map([note_id], |row| {
                    Ok(MediaSummary {
                        id: row.get(0)?,
                        note_id: row.get(1)?,
                        note_path: row.get(2)?,
                        is_video: row.get::<_, String>(3)? == "video",
                        exists: row.get(4)?,
                        media_count: row.get::<_, i64>(5)? as usize,
                        memo_count: row.get::<_, i64>(6)? as usize,
                        related_count: row.get::<_, i64>(7)? as usize,
                    })
                })
                .map_err(|_| CoreError::Database)?;
            rows.collect::<Result<Vec<_>, _>>()
                .map_err(|_| CoreError::Database)?
        };
        Ok(Some(NoteDetail {
            id: note_id,
            path: indexed_path.clone(),
            title: parsed.title,
            author: parsed.author,
            author_url: parsed.author_url,
            url: parsed.url,
            published: parsed.published,
            created: parsed.created,
            updated: parsed.updated,
            tags: parsed.tags,
            body_text: parsed.body_text,
            memo_lines: parsed
                .memo_lines
                .iter()
                .zip(parsed.memo_bullets.iter())
                .zip(parsed.memo_indent_levels.iter())
                .map(|((line, is_bullet), indent_level)| {
                    detail_line(
                        &self.connection,
                        &indexed_path,
                        line,
                        *is_bullet,
                        *indent_level,
                        self.note_structure.link_resolution,
                    )
                })
                .collect::<Result<Vec<_>, _>>()?,
            related_lines: parsed
                .related_lines
                .iter()
                .zip(parsed.related_bullets.iter())
                .zip(parsed.related_indent_levels.iter())
                .map(|((line, is_bullet), indent_level)| {
                    detail_line(
                        &self.connection,
                        &indexed_path,
                        line,
                        *is_bullet,
                        *indent_level,
                        self.note_structure.link_resolution,
                    )
                })
                .collect::<Result<Vec<_>, _>>()?,
            post_text_end_lines: parsed
                .post_text_end_lines
                .iter()
                .zip(parsed.post_text_end_bullets.iter())
                .zip(parsed.post_text_end_indent_levels.iter())
                .map(|((line, is_bullet), indent_level)| {
                    detail_line(
                        &self.connection,
                        &indexed_path,
                        line,
                        *is_bullet,
                        *indent_level,
                        self.note_structure.link_resolution,
                    )
                })
                .collect::<Result<Vec<_>, _>>()?,
            media,
        }))
    }

    pub(crate) fn media_path(
        &self,
        media_id: i64,
    ) -> Result<Option<(PathBuf, String, bool)>, CoreError> {
        let media = self
            .connection
            .query_row(
                "SELECT notes.path, media.rel_path, media.exists_flag, media.kind
                 FROM media JOIN notes ON notes.id=media.note_id WHERE media.id=?1",
                [media_id],
                |row| {
                    Ok((
                        row.get::<_, String>(0)?,
                        row.get::<_, String>(1)?,
                        row.get::<_, bool>(2)?,
                        row.get::<_, String>(3)?,
                    ))
                },
            )
            .optional()
            .map_err(|_| CoreError::Database)?;
        let Some((note_path, media_path, exists, kind)) = media else {
            return Ok(None);
        };
        if !exists {
            return Ok(None);
        }

        Ok(
            resolve_media(&self.root, &note_path, &media_path).map(|path| {
                (
                    path,
                    format!("{}\0{note_path}\0{media_path}", self.root.display()),
                    kind == "video",
                )
            }),
        )
    }
}

pub(crate) fn detail_line(
    connection: &Connection,
    source_note_path: &str,
    tokens: &[InlineToken],
    is_bullet: bool,
    indent_level: u8,
    link_resolution: LinkResolutionMode,
) -> Result<DetailLine, CoreError> {
    let mut text = String::new();
    let mut urls = Vec::new();
    let mut linked_note_id = None;
    for token in tokens {
        match token {
            InlineToken::Text(value) => text.push_str(value),
            InlineToken::ExternalLink { label, url } => {
                text.push_str(label);
                urls.push(url.clone());
                if linked_note_id.is_none() {
                    linked_note_id =
                        resolve_linked_note_id(connection, source_note_path, url, link_resolution)?;
                }
            }
        }
    }
    Ok(DetailLine {
        text,
        urls,
        is_bullet,
        indent_level,
        linked_note_id,
    })
}

pub(crate) fn resolve_linked_note_id(
    connection: &Connection,
    source_note_path: &str,
    url: &str,
    mode: LinkResolutionMode,
) -> Result<Option<i64>, CoreError> {
    if url.is_empty() || url.starts_with('\\') || url.contains("://") || url.starts_with('#') {
        return Ok(None);
    }
    let target = url.split(['#', '?']).next().unwrap_or_default();
    if target.is_empty() || target.contains('\\') || target.contains('\0') {
        return Ok(None);
    }
    let Ok(decoded_target) = urlencoding::decode(target) else {
        return Ok(None);
    };
    let target = decoded_target.as_ref();
    let root_relative = target.trim_start_matches('/');
    if root_relative.is_empty() {
        return Ok(None);
    }
    let mut candidates = Vec::new();
    if mode != LinkResolutionMode::AbsolutePath && !target.starts_with('/') {
        if let Some(candidate) = resolve_relative_path(source_note_path, target) {
            candidates.push(candidate);
        }
    }
    if mode == LinkResolutionMode::AbsolutePath
        || target.starts_with('/')
        || mode == LinkResolutionMode::ShortestPath
    {
        if let Some(candidate) = normalize_note_path(root_relative) {
            candidates.push(candidate);
        }
    }
    for candidate in candidates.into_iter().flat_map(note_path_variants) {
        let note_id = connection
            .query_row("SELECT id FROM notes WHERE path=?1", [&candidate], |row| {
                row.get::<_, i64>(0)
            })
            .optional()
            .map_err(|_| CoreError::Database)?;
        if note_id.is_some() {
            return Ok(note_id);
        }
    }
    let basename = Path::new(root_relative)
        .file_name()
        .and_then(|name| name.to_str())
        .ok_or(CoreError::Database)?;
    let stem = Path::new(basename)
        .file_stem()
        .and_then(|name| name.to_str())
        .unwrap_or(basename);
    let filename = format!("{stem}.md");
    let source_parts = Path::new(source_note_path)
        .parent()
        .unwrap_or_else(|| Path::new(""))
        .components()
        .filter_map(|component| component.as_os_str().to_str())
        .collect::<Vec<_>>();
    let mut statement = connection
        .prepare(
            "SELECT id, path FROM notes
             WHERE filename=?1",
        )
        .map_err(|_| CoreError::Database)?;
    let rows = statement
        .query_map([&filename], |row| {
            Ok((row.get::<_, i64>(0)?, row.get::<_, String>(1)?))
        })
        .map_err(|_| CoreError::Database)?;
    let mut matches = rows
        .collect::<Result<Vec<_>, _>>()
        .map_err(|_| CoreError::Database)?;
    matches.sort_by_key(|(_, path)| {
        let parts = Path::new(path)
            .parent()
            .unwrap_or_else(|| Path::new(""))
            .components()
            .filter_map(|component| component.as_os_str().to_str())
            .collect::<Vec<_>>();
        let common = source_parts
            .iter()
            .zip(&parts)
            .take_while(|(left, right)| left == right)
            .count();
        (
            source_parts.len() + parts.len() - common * 2,
            path.to_lowercase(),
        )
    });
    if let Some((id, _)) = matches.first() {
        return Ok(Some(*id));
    }

    connection
        .query_row(
            "SELECT id FROM notes WHERE lower(title)=lower(?1) ORDER BY path LIMIT 1",
            [stem],
            |row| row.get(0),
        )
        .optional()
        .map_err(|_| CoreError::Database)
}
