//! Note queries, counts, and the shared filter and sort helpers.

use super::*;

impl Gallery {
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

    pub(crate) fn sorted_note_ids_with_all_fuzzy(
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
    pub(crate) fn sorted_note_ids_with_all_and_sort(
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

    pub(crate) fn expand_fuzzy_tag_queries(
        &self,
        filters: Vec<String>,
    ) -> Result<Vec<String>, CoreError> {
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

    pub(crate) fn matching_note_ids_with_all(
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

    pub(crate) fn intersect_tag_ids(&self, tags: &[String]) -> Result<BTreeSet<i64>, CoreError> {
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
}
