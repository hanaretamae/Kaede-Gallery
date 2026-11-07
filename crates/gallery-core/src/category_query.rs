//! Filter categories and their counts.

use super::*;

impl Gallery {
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
}
