use super::*;

pub(crate) struct CompiledRule {
    pub(crate) group: usize,
    pub(crate) prefix: String,
    pub(crate) wildcard: bool,
    pub(crate) split_deep: bool,
}

pub(crate) struct CategoryGroup {
    pub(crate) name: String,
    pub(crate) path: String,
    pub(crate) whole_tag: Option<String>,
}

pub(crate) struct CategoryBucket {
    pub(crate) path: String,
    pub(crate) display_name: String,
    pub(crate) whole_tag: Option<String>,
    pub(crate) options: BTreeMap<String, String>,
    pub(crate) strip_prefix: String,
}

impl CategoryBucket {
    pub(crate) fn option_name(&self, tag: &str) -> String {
        tag.strip_prefix(self.strip_prefix.as_str())
            .unwrap_or(tag)
            .to_owned()
    }
}

pub(crate) struct CategoryPlan {
    pub(crate) rules: Vec<CompiledRule>,
    pub(crate) groups: Vec<CategoryGroup>,
    pub(crate) other: Option<(String, bool)>,
}

impl CategoryPlan {
    pub(crate) fn new(settings: &TagCategorySettings) -> Self {
        let mut groups: Vec<CategoryGroup> = Vec::new();
        let mut rule_counts: Vec<usize> = Vec::new();
        let mut rules = Vec::with_capacity(settings.categories.len());
        for rule in &settings.categories {
            let wildcard = rule.path.ends_with("/*") || rule.path == "*";
            let prefix = rule
                .path
                .strip_suffix("/*")
                .or_else(|| rule.path.strip_suffix('*'))
                .unwrap_or(&rule.path)
                .to_owned();
            let group = match groups.iter().position(|group| group.name == rule.name) {
                Some(index) => index,
                None => {
                    groups.push(CategoryGroup {
                        name: rule.name.clone(),
                        path: if prefix.is_empty() {
                            "*".to_owned()
                        } else {
                            prefix.clone()
                        },
                        whole_tag: None,
                    });
                    rule_counts.push(0);
                    groups.len() - 1
                }
            };
            rule_counts[group] += 1;
            if wildcard && !prefix.is_empty() && !rule.split_deep {
                groups[group].whole_tag = Some(prefix.clone());
            }
            rules.push(CompiledRule {
                group,
                prefix,
                wildcard,
                split_deep: rule.split_deep,
            });
        }
        for (group, count) in groups.iter_mut().zip(rule_counts) {
            if count != 1 {
                group.whole_tag = None;
            }
        }
        Self {
            rules,
            groups,
            other: settings
                .other
                .enabled
                .then(|| (settings.other.name.clone(), settings.other.split_deep)),
        }
    }

    pub(crate) fn best_rule(&self, tag: &str, filter_mode: bool) -> Option<usize> {
        self.rules
            .iter()
            .enumerate()
            .filter_map(|(index, rule)| {
                let matches = if rule.wildcard {
                    rule.prefix.is_empty()
                        || (filter_mode && tag == rule.prefix)
                        || tag
                            .strip_prefix(rule.prefix.as_str())
                            .is_some_and(|rest| rest.starts_with('/'))
                } else {
                    tag == rule.prefix
                };
                let specificity = rule
                    .prefix
                    .split('/')
                    .filter(|part| !part.is_empty())
                    .count()
                    * 2
                    + usize::from(!rule.wildcard);
                matches.then_some((specificity, usize::MAX - index, index))
            })
            .max()
            .map(|(_, _, index)| index)
    }

    /// The category path a filter belongs to. A filter is either a leaf tag or
    /// a tag prefix selecting a whole subtree.
    pub(crate) fn path_for_filter(
        &self,
        connection: &Connection,
        filter: &str,
    ) -> Result<Option<String>, CoreError> {
        // A split group holds tags nested at least SPLIT_DEPTH levels below the
        // category root, so a prefix filter counts one level deeper than itself.
        let split_parent =
            |connection: &Connection, root: &str| -> Result<Option<String>, CoreError> {
                let relative = filter
                    .strip_prefix(root)
                    .map_or(filter, |rest| rest.trim_start_matches('/'));
                let depth = relative.split('/').count();
                if statement_has_descendant(connection, filter)? {
                    Ok((depth + 1 >= SPLIT_DEPTH).then(|| filter.to_owned()))
                } else if depth >= SPLIT_DEPTH {
                    Ok(filter.rsplit_once('/').map(|(parent, _)| parent.to_owned()))
                } else {
                    Ok(None)
                }
            };
        let Some(index) = self.best_rule(filter, true) else {
            let Some((_, split_deep)) = &self.other else {
                return Ok(None);
            };
            if *split_deep && let Some(parent) = split_parent(connection, "")? {
                return Ok(Some(parent));
            }
            return Ok(Some("@other".to_owned()));
        };
        let rule = &self.rules[index];
        if rule.wildcard
            && rule.split_deep
            && let Some(parent) = split_parent(connection, &rule.prefix)?
            && parent != rule.prefix
            && parent.starts_with(&format!("{}/", rule.prefix))
        {
            return Ok(Some(parent));
        }
        Ok(Some(self.groups[rule.group].path.clone()))
    }

    pub(crate) fn bucket_for(&self, tag: &str) -> Option<(usize, CategoryBucket)> {
        let Some(index) = self.best_rule(tag, false) else {
            let (name, split_deep) = self.other.as_ref()?;
            return Some((usize::MAX, other_bucket(name, *split_deep, tag)));
        };
        let rule = &self.rules[index];
        let group = &self.groups[rule.group];
        let relative = if rule.wildcard && !rule.prefix.is_empty() {
            tag.strip_prefix(rule.prefix.as_str())
                .and_then(|rest| rest.strip_prefix('/'))
                .unwrap_or(tag)
        } else {
            tag
        };
        if rule.wildcard && rule.split_deep && relative.split('/').count() >= SPLIT_DEPTH {
            let (parent, _) = tag.rsplit_once('/')?;
            let shown = parent
                .strip_prefix(rule.prefix.as_str())
                .and_then(|rest| rest.strip_prefix('/'))
                .unwrap_or(parent);
            return Some((
                rule.group,
                CategoryBucket {
                    path: parent.to_owned(),
                    display_name: format!("{} / {shown}", group.name),
                    whole_tag: Some(parent.to_owned()),
                    options: BTreeMap::new(),
                    strip_prefix: format!("{parent}/"),
                },
            ));
        }
        Some((
            rule.group,
            CategoryBucket {
                path: group.path.clone(),
                display_name: group.name.clone(),
                whole_tag: group.whole_tag.clone(),
                options: BTreeMap::new(),
                strip_prefix: if rule.wildcard && !rule.prefix.is_empty() {
                    format!("{}/", rule.prefix)
                } else {
                    tag.rsplit_once('/')
                        .map(|(parent, _)| format!("{parent}/"))
                        .unwrap_or_default()
                },
            },
        ))
    }
}

/// Tags nested this many levels below a category root move into split groups.
pub(crate) const SPLIT_DEPTH: usize = 3;

pub(crate) fn other_bucket(name: &str, split_deep: bool, tag: &str) -> CategoryBucket {
    if split_deep
        && tag.split('/').count() >= SPLIT_DEPTH
        && let Some((parent, _)) = tag.rsplit_once('/')
    {
        return CategoryBucket {
            path: parent.to_owned(),
            display_name: parent.to_owned(),
            whole_tag: Some(parent.to_owned()),
            options: BTreeMap::new(),
            strip_prefix: format!("{parent}/"),
        };
    }
    CategoryBucket {
        path: "@other".to_owned(),
        display_name: name.to_owned(),
        whole_tag: None,
        options: BTreeMap::new(),
        strip_prefix: String::new(),
    }
}
