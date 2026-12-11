//! Media queries across matching notes.

use super::*;

impl Gallery {
    /// Flattens every (not just representative) media item belonging to the notes matching
    /// `query`, in the notes' order and then their appearance order within a note, and returns
    /// the items from `offset` to `offset + limit` with the number of items across all pages.
    pub fn query_media(
        &self,
        query: &NoteQuery<'_>,
        offset: usize,
        limit: usize,
    ) -> Result<QueryPage<MediaSummary>, CoreError> {
        let ordered = self.sorted_note_ids(query)?;
        let mut items = Vec::new();
        let mut total = 0usize;
        for note_id in ordered {
            let note_media = self
                .connection
                .prepare_cached("SELECT COUNT(*) FROM media WHERE note_id=?1")
                .and_then(|mut statement| {
                    statement.query_row([note_id], |row| row.get::<_, i64>(0))
                })
                .map_err(|_| CoreError::Database)? as usize;
            let first = total;
            total = total.saturating_add(note_media);
            // Read the media rows only for notes that overlap the requested page.
            if items.len() >= limit || total <= offset {
                continue;
            }
            let (note_path, media_count, memo_count, related_count) = self
                .connection
                .prepare_cached(
                    "SELECT path, media_count, memo_count, related_count
                     FROM notes WHERE id=?1",
                )
                .and_then(|mut statement| {
                    statement.query_row([note_id], |row| {
                        Ok((
                            row.get::<_, String>(0)?,
                            row.get::<_, i64>(1)? as usize,
                            row.get::<_, i64>(2)? as usize,
                            row.get::<_, i64>(3)? as usize,
                        ))
                    })
                })
                .map_err(|_| CoreError::Database)?;
            let mut statement = self
                .connection
                .prepare_cached(
                    "SELECT id, kind, exists_flag FROM media WHERE note_id=?1 ORDER BY ord",
                )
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
            for (position, row) in (first..).zip(rows) {
                let (media_id, kind, exists_flag) = row.map_err(|_| CoreError::Database)?;
                if position < offset {
                    continue;
                }
                if items.len() >= limit {
                    break;
                }
                items.push(MediaSummary {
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
        Ok(QueryPage { items, total })
    }
}
