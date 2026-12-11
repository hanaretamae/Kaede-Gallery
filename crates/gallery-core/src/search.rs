#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(crate) enum SearchTextMode {
    Default,
    Fuzzy,
    ExactWord,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub(crate) struct SearchTextTerm {
    pub(crate) text: String,
    pub(crate) mode: SearchTextMode,
}

/// Folds full-width ASCII forms (as typed by a Japanese input method) to ASCII and the
/// ideographic space to a space, so that `ｍｋｖ` finds `mkv` and `＃タグ` is a tag term.
pub(crate) fn fold_width(text: &str) -> String {
    text.chars()
        .map(|character| match character {
            '\u{FF01}'..='\u{FF5E}' => {
                char::from_u32(character as u32 - 0xFEE0).unwrap_or(character)
            }
            '\u{3000}' => ' ',
            character => character,
        })
        .collect()
}

pub(crate) fn parse_note_search_query(
    query: &str,
) -> (Vec<SearchTextTerm>, Vec<String>, Vec<String>, Vec<String>) {
    let bounded_query = fold_width(&query.chars().take(128).collect::<String>());
    let mut text = Vec::new();
    let mut any_tags = Vec::new();
    let mut all_tags = Vec::new();
    let mut excluded_tags = Vec::new();
    for term in bounded_query.split_whitespace() {
        if let Some(tag) = term
            .strip_prefix("+#")
            .or_else(|| term.strip_prefix("&#"))
            .filter(|tag| !tag.is_empty())
        {
            all_tags.push(tag.to_owned());
        } else if let Some(tag) = term.strip_prefix("-#").filter(|tag| !tag.is_empty()) {
            excluded_tags.push(tag.to_owned());
        } else if let Some(tag) = term.strip_prefix('#').filter(|tag| !tag.is_empty()) {
            any_tags.push(tag.to_owned());
        } else {
            let (mode, term_text) =
                if let Some(text) = term.strip_prefix('~').filter(|text| !text.is_empty()) {
                    (SearchTextMode::Fuzzy, text)
                } else if let Some(text) = term.strip_prefix('=').filter(|text| !text.is_empty()) {
                    (SearchTextMode::ExactWord, text)
                } else {
                    (SearchTextMode::Default, term)
                };
            text.push(SearchTextTerm {
                text: term_text.chars().take(128).collect(),
                mode,
            });
        }
    }
    (text, any_tags, all_tags, excluded_tags)
}

pub(crate) fn exact_word_match(value: &str, query: &str) -> bool {
    let query = query.to_lowercase();
    value
        .chars()
        .take(512)
        .collect::<String>()
        .to_lowercase()
        .split(|character: char| !character.is_alphanumeric())
        .any(|word| word == query)
}

pub(crate) fn fuzzy_note_match(title: &str, path: &str, query: &str) -> bool {
    let title = title.chars().take(512).collect::<String>().to_lowercase();
    let path = path.chars().take(512).collect::<String>().to_lowercase();
    query.split_whitespace().all(|term| {
        let term = term.to_lowercase();
        if title.contains(&term) || path.contains(&term) {
            return true;
        }
        let tolerance = match term.chars().count() {
            0..=2 => 0,
            3..=5 => 1,
            _ => 2,
        };
        title
            .split(|character: char| !character.is_alphanumeric())
            .chain(path.split(|character: char| !character.is_alphanumeric()))
            .any(|word| fuzzy_word_match(word, &term, tolerance))
    })
}

pub(crate) fn fuzzy_word_match(word: &str, term: &str, tolerance: usize) -> bool {
    if levenshtein_within(word, term, tolerance) {
        return true;
    }
    let word = word.chars().take(512).collect::<Vec<_>>();
    let term = term.chars().take(128).collect::<Vec<_>>();
    let min_length = term.len().saturating_sub(tolerance).max(1);
    let max_length = term.len().saturating_add(tolerance).min(word.len());
    let term = term.iter().collect::<String>();
    (min_length..=max_length).any(|length| {
        word.windows(length).any(|window| {
            let candidate = window.iter().collect::<String>();
            levenshtein_within(&candidate, &term, tolerance)
        })
    })
}

pub(crate) fn levenshtein_within(left: &str, right: &str, tolerance: usize) -> bool {
    if left
        .chars()
        .take(
            right
                .chars()
                .count()
                .saturating_add(tolerance)
                .saturating_add(1),
        )
        .count()
        > right.chars().count().saturating_add(tolerance)
    {
        return false;
    }
    let left = left.chars().collect::<Vec<_>>();
    let right = right.chars().collect::<Vec<_>>();
    if left.len().abs_diff(right.len()) > tolerance {
        return false;
    }
    let mut previous = (0..=right.len()).collect::<Vec<_>>();
    let mut current = vec![0; right.len() + 1];
    for (left_index, left_char) in left.iter().enumerate() {
        current[0] = left_index + 1;
        let mut row_min = current[0];
        for (right_index, right_char) in right.iter().enumerate() {
            current[right_index + 1] = (previous[right_index + 1] + 1)
                .min(current[right_index] + 1)
                .min(previous[right_index] + usize::from(left_char != right_char));
            row_min = row_min.min(current[right_index + 1]);
        }
        if row_min > tolerance {
            return false;
        }
        std::mem::swap(&mut previous, &mut current);
    }
    previous[right.len()] <= tolerance
}

pub(crate) fn fuzzy_tag_match_score(tag: &str, query: &str) -> Option<usize> {
    let tag_parts = tag
        .to_lowercase()
        .split('/')
        .map(str::to_owned)
        .collect::<Vec<_>>();
    let query_parts = query
        .chars()
        .take(128)
        .collect::<String>()
        .to_lowercase()
        .split('/')
        .filter(|part| !part.is_empty())
        .map(str::to_owned)
        .collect::<Vec<_>>();
    if query_parts.is_empty() {
        return None;
    }
    query_parts.iter().try_fold(0usize, |score, query_part| {
        let best_score = tag_parts
            .iter()
            .filter_map(|tag_part| {
                if tag_part == query_part {
                    return Some(0);
                }
                if tag_part.starts_with(query_part) {
                    return Some(1);
                }
                let tolerance = match query_part.chars().count() {
                    0..=2 => 0,
                    3..=5 => 1,
                    _ => 2,
                };
                let distance = levenshtein_distance(tag_part, query_part);
                (distance <= tolerance).then_some(distance + 1)
            })
            .min()?;
        Some(score.saturating_add(best_score))
    })
}

pub(crate) fn levenshtein_distance(left: &str, right: &str) -> usize {
    let left = left.chars().take(128).collect::<Vec<_>>();
    let right = right.chars().take(128).collect::<Vec<_>>();
    let mut previous = (0..=right.len()).collect::<Vec<_>>();
    let mut current = vec![0; right.len() + 1];
    for (left_index, left_char) in left.iter().enumerate() {
        current[0] = left_index + 1;
        for (right_index, right_char) in right.iter().enumerate() {
            current[right_index + 1] = (previous[right_index + 1] + 1)
                .min(current[right_index] + 1)
                .min(previous[right_index] + usize::from(left_char != right_char));
        }
        std::mem::swap(&mut previous, &mut current);
    }
    previous[right.len()]
}
