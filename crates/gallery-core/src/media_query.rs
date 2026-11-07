//! Media queries across matching notes.

use super::*;

impl Gallery {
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
}
