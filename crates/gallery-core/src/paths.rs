use super::*;

pub(crate) fn resolve_relative_path(source_note_path: &str, target: &str) -> Option<String> {
    let parent = Path::new(source_note_path)
        .parent()
        .unwrap_or_else(|| Path::new(""));
    normalize_note_path(&parent.join(target).to_string_lossy())
}

pub(crate) fn tag_matches_prefix(tag: &str, prefix: &str) -> bool {
    let prefix = prefix.trim_end_matches('/');
    tag == prefix
        || tag
            .strip_prefix(prefix)
            .is_some_and(|suffix| suffix.starts_with('/'))
}

pub(crate) fn normalize_note_path(value: &str) -> Option<String> {
    let mut parts = Vec::new();
    for component in Path::new(value).components() {
        match component {
            Component::Normal(value) => parts.push(value.to_str()?.to_owned()),
            Component::CurDir => {}
            Component::ParentDir if !parts.is_empty() => {
                parts.pop();
            }
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => return None,
        }
    }
    (!parts.is_empty()).then(|| parts.join("/"))
}

pub(crate) fn saf_path_within_limits(value: &str) -> bool {
    !value.is_empty()
        && value.len() <= MAX_SAF_RELATIVE_PATH_BYTES
        && !value.starts_with('/')
        && !value.contains('\\')
        && !value.contains('\0')
        && value.bytes().filter(|byte| *byte == b'/').count() <= MAX_SAF_DEPTH
        && !value
            .split('/')
            .any(|component| component.is_empty() || component == "." || component == "..")
}

pub(crate) fn note_path_variants(path: String) -> Vec<String> {
    let mut variants = vec![path.clone()];
    if Path::new(&path).extension().is_none() {
        variants.push(format!("{path}.md"));
    }
    variants
}

pub(crate) fn resolve_database_path(database: &Path, root: &Path) -> Result<PathBuf, CoreError> {
    let resolved = if fs::symlink_metadata(database).is_ok() {
        fs::canonicalize(database).map_err(|_| CoreError::Database)?
    } else {
        let parent = database
            .parent()
            .filter(|parent| !parent.as_os_str().is_empty())
            .unwrap_or_else(|| Path::new("."));
        let canonical_parent = fs::canonicalize(parent).map_err(|_| CoreError::Database)?;
        let name = database.file_name().ok_or(CoreError::Database)?;
        canonical_parent.join(name)
    };
    if resolved.starts_with(root) {
        return Err(CoreError::Database);
    }
    if let Ok(metadata) = fs::metadata(&resolved) {
        #[cfg(unix)]
        {
            use std::os::unix::fs::MetadataExt;
            if metadata.nlink() > 1 {
                return Err(CoreError::Database);
            }
        }
        if !metadata.is_file() {
            return Err(CoreError::Database);
        }
    }
    Ok(resolved)
}

pub(crate) fn resolve_saf_database_path(database: &Path) -> Result<PathBuf, CoreError> {
    let resolved = if fs::symlink_metadata(database).is_ok() {
        fs::canonicalize(database).map_err(|_| CoreError::Database)?
    } else {
        let parent = database
            .parent()
            .filter(|parent| !parent.as_os_str().is_empty())
            .unwrap_or_else(|| Path::new("."));
        let canonical_parent = fs::canonicalize(parent).map_err(|_| CoreError::Database)?;
        let name = database.file_name().ok_or(CoreError::Database)?;
        canonical_parent.join(name)
    };
    if let Ok(metadata) = fs::metadata(&resolved) {
        #[cfg(unix)]
        {
            use std::os::unix::fs::MetadataExt;
            if metadata.nlink() > 1 {
                return Err(CoreError::Database);
            }
        }
        if !metadata.is_file() {
            return Err(CoreError::Database);
        }
    }
    Ok(resolved)
}
