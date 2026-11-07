use super::*;

pub fn prepare_private_app_directory(directory: &Path, vault: &Path) -> Result<(), CoreError> {
    let vault_root = fs::canonicalize(vault).map_err(|_| CoreError::VaultUnavailable)?;
    let canonical = ensure_private_child_directory(directory, Some(&vault_root))?;
    set_private_directory(&canonical)
}

pub fn prepare_private_app_directory_for_saf(directory: &Path) -> Result<(), CoreError> {
    let canonical = ensure_private_child_directory(directory, None)?;
    set_private_directory(&canonical)
}

pub fn load_selected_vault(directory: &Path) -> Result<Option<String>, CoreError> {
    let path = directory.join("vault-path");
    let metadata = match fs::symlink_metadata(&path) {
        Ok(metadata) => metadata,
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => return Ok(None),
        Err(_) => return Err(CoreError::Io),
    };
    if !metadata.file_type().is_file() || metadata.len() > 4_096 {
        return Err(CoreError::Io);
    }
    let contents = fs::read_to_string(path).map_err(|_| CoreError::Io)?;
    let value = contents.trim_end_matches(['\r', '\n']);
    if value.is_empty() || value.contains('\0') || value.len() > 4_096 {
        return Err(CoreError::Io);
    }
    Ok(Some(value.to_owned()))
}

pub fn save_selected_vault(directory: &Path, vault: &Path) -> Result<String, CoreError> {
    prepare_private_app_directory(directory, vault)?;
    let canonical_vault = fs::canonicalize(vault).map_err(|_| CoreError::VaultUnavailable)?;
    if !canonical_vault.is_dir() {
        return Err(CoreError::InvalidVault);
    }
    let value = canonical_vault.to_str().ok_or(CoreError::Io)?;
    if value.len() > 4_096 || value.contains('\0') {
        return Err(CoreError::Io);
    }
    save_selected_vault_value(directory, value)
}

pub(crate) fn save_selected_vault_value(
    directory: &Path,
    value: &str,
) -> Result<String, CoreError> {
    let path = directory.join("vault-path");
    let temporary = directory.join("vault-path.tmp");
    match fs::symlink_metadata(&temporary) {
        Ok(_) => fs::remove_file(&temporary).map_err(|_| CoreError::Io)?,
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => {}
        Err(_) => return Err(CoreError::Io),
    }
    let mut options = OpenOptions::new();
    options.write(true).create_new(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        options.mode(0o600);
    }
    let mut file = options.open(&temporary).map_err(|_| CoreError::Io)?;
    file.write_all(value.as_bytes())
        .map_err(|_| CoreError::Io)?;
    file.sync_all().map_err(|_| CoreError::Io)?;
    fs::rename(&temporary, path).map_err(|_| CoreError::Io)?;
    Ok(value.to_owned())
}

pub fn save_selected_vault_saf(directory: &Path, vault_uri: &str) -> Result<String, CoreError> {
    if !vault_uri.starts_with("content://") || vault_uri.len() > 4_096 || vault_uri.contains('\0') {
        return Err(CoreError::InvalidVault);
    }
    prepare_private_app_directory_for_saf(directory)?;
    save_selected_vault_value(directory, vault_uri)
}

pub fn forget_selected_vault(directory: &Path, expected_vault: &str) -> Result<(), CoreError> {
    if expected_vault.is_empty() || expected_vault.len() > 4_096 || expected_vault.contains('\0') {
        return Err(CoreError::InvalidVault);
    }
    let saf = expected_vault.starts_with("content://");
    let selected = load_selected_vault(directory)?;
    if selected
        .as_deref()
        .is_some_and(|selected| selected != expected_vault)
    {
        return Err(CoreError::VaultUnavailable);
    }

    let metadata = fs::symlink_metadata(directory).map_err(|_| CoreError::Io)?;
    if !metadata.file_type().is_dir() {
        return Err(CoreError::Io);
    }
    let directory = fs::canonicalize(directory).map_err(|_| CoreError::Io)?;
    if !saf {
        let vault = Path::new(expected_vault);
        if !vault.is_absolute()
            || vault
                .components()
                .any(|component| matches!(component, Component::CurDir | Component::ParentDir))
        {
            return Err(CoreError::InvalidVault);
        }
        if directory.starts_with(vault) {
            return Err(CoreError::Io);
        }
        if let Ok(canonical_vault) = fs::canonicalize(vault)
            && canonical_vault.is_dir()
            && directory.starts_with(canonical_vault)
        {
            return Err(CoreError::Io);
        }
    }
    set_private_directory(&directory)?;

    let _guard = THUMBNAIL_LOCK.write().map_err(|_| CoreError::Worker)?;
    for name in [
        "gallery.sqlite-journal",
        "gallery.sqlite-wal",
        "gallery.sqlite-shm",
        "gallery.sqlite",
        "index.sqlite-journal",
        "index.sqlite-wal",
        "index.sqlite-shm",
        "index.sqlite",
        "saf-scan-cache.json.tmp",
        "saf-scan-cache.json",
        "vault-path.tmp",
    ] {
        remove_private_file(&directory.join(name))?;
    }
    remove_private_directory(&directory.join("thumbnails"), &directory)?;
    forget_prepared_thumbnail_shards();
    remove_private_file(&directory.join("vault-path"))?;
    Ok(())
}

pub(crate) fn remove_private_directory(path: &Path, parent: &Path) -> Result<(), CoreError> {
    let metadata = match fs::symlink_metadata(path) {
        Ok(metadata) => metadata,
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => return Ok(()),
        Err(_) => return Err(CoreError::Io),
    };
    if !metadata.file_type().is_dir() {
        return Err(CoreError::Io);
    }
    let canonical = fs::canonicalize(path).map_err(|_| CoreError::Io)?;
    if canonical.parent() != Some(parent) {
        return Err(CoreError::Io);
    }
    fs::remove_dir_all(canonical).map_err(|_| CoreError::Io)
}

pub(crate) fn remove_private_file(path: &Path) -> Result<(), CoreError> {
    let metadata = match fs::symlink_metadata(path) {
        Ok(metadata) => metadata,
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => return Ok(()),
        Err(_) => return Err(CoreError::Io),
    };
    if !metadata.file_type().is_file() {
        return Err(CoreError::Io);
    }
    #[cfg(unix)]
    {
        use std::os::unix::fs::MetadataExt;
        if metadata.nlink() != 1 {
            return Err(CoreError::Io);
        }
    }
    fs::remove_file(path).map_err(|_| CoreError::Io)
}

pub(crate) fn ensure_private_child_directory(
    directory: &Path,
    vault_root: Option<&Path>,
) -> Result<PathBuf, CoreError> {
    let absolute = if directory.is_absolute() {
        directory.to_path_buf()
    } else {
        std::env::current_dir()
            .map_err(|_| CoreError::Io)?
            .join(directory)
    };
    let components = absolute.components().collect::<Vec<_>>();
    if components
        .iter()
        .any(|component| matches!(component, Component::CurDir | Component::ParentDir))
    {
        return Err(CoreError::Io);
    }
    let name = absolute.file_name().ok_or(CoreError::Io)?.to_os_string();
    let mut ancestor = absolute.parent().ok_or(CoreError::Io)?.to_path_buf();
    let mut missing = Vec::new();
    let mut canonical_ancestor = loop {
        match fs::canonicalize(&ancestor) {
            Ok(canonical) => break canonical,
            Err(error) if error.kind() == std::io::ErrorKind::NotFound => {
                missing.push(ancestor.file_name().ok_or(CoreError::Io)?.to_os_string());
                ancestor = ancestor.parent().ok_or(CoreError::Io)?.to_path_buf();
            }
            Err(_) => return Err(CoreError::Io),
        }
    };
    let mut requested = canonical_ancestor.clone();
    for component in missing.iter().rev().chain(std::iter::once(&name)) {
        requested.push(component);
    }
    if vault_root.is_some_and(|vault_root| requested.starts_with(vault_root)) {
        return Err(CoreError::Io);
    }
    for component in missing.iter().rev().chain(std::iter::once(&name)) {
        canonical_ancestor.push(component);
        match fs::symlink_metadata(&canonical_ancestor) {
            Ok(metadata) if metadata.file_type().is_dir() => {}
            Ok(_) => return Err(CoreError::Io),
            Err(error) if error.kind() == std::io::ErrorKind::NotFound => {
                fs::create_dir(&canonical_ancestor).map_err(|_| CoreError::Io)?;
            }
            Err(_) => return Err(CoreError::Io),
        }
        canonical_ancestor = fs::canonicalize(&canonical_ancestor).map_err(|_| CoreError::Io)?;
        if vault_root.is_some_and(|vault_root| canonical_ancestor.starts_with(vault_root)) {
            return Err(CoreError::Io);
        }
    }
    Ok(canonical_ancestor)
}

pub(crate) fn set_private_directory(path: &Path) -> Result<(), CoreError> {
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        fs::set_permissions(path, fs::Permissions::from_mode(0o700)).map_err(|_| CoreError::Io)?;
    }
    Ok(())
}
