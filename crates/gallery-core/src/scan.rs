//! Filesystem and SAF scanning.

use super::*;

impl Gallery {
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

    pub(crate) fn reload_tag_settings(&mut self) -> Result<(), CoreError> {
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
}
