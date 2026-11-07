use super::*;

impl ThumbnailRequest {
    pub fn load(self) -> Result<Option<Vec<u8>>, CoreError> {
        let _load_guard = THUMBNAIL_LOCK.read().map_err(|_| CoreError::Worker)?;
        let Self {
            root,
            source,
            media_identity,
            media_id,
            size,
            cache_root,
        } = self;
        let source = fs::canonicalize(source).map_err(|_| CoreError::Io)?;
        if !source.starts_with(&root) {
            return Err(CoreError::Io);
        }
        let metadata = fs::metadata(&source).map_err(|_| CoreError::Io)?;
        if !metadata.is_file() || metadata.len() > MAX_THUMBNAIL_SOURCE_BYTES {
            return Ok(None);
        }
        let modified = metadata
            .modified()
            .ok()
            .and_then(|time| time.duration_since(UNIX_EPOCH).ok())
            .map_or(0, |duration| duration.as_nanos());
        let shard = u8::try_from(media_id.rem_euclid(256)).map_err(|_| CoreError::Io)?;
        let media_shard = prepared_thumbnail_shard(&cache_root, &root, shard)?;
        let cache_key = Sha256::digest(media_identity.as_bytes());
        let cache_key = cache_key[..16]
            .iter()
            .map(|byte| format!("{byte:02x}"))
            .collect::<String>();
        let cache_file = media_shard.join(format!(
            "{cache_key}-{modified}-{}-{size}.png",
            metadata.len()
        ));
        // Cache files are published by an atomic rename, so hits need no process-wide lock.
        if let Some(cached) = read_cached_thumbnail(&cache_file)? {
            return Ok(Some(cached));
        }

        let mut input = Vec::with_capacity(metadata.len() as usize);
        File::open(source)
            .map_err(|_| CoreError::Io)?
            .take(MAX_THUMBNAIL_SOURCE_BYTES + 1)
            .read_to_end(&mut input)
            .map_err(|_| CoreError::Io)?;
        if input.len() as u64 > MAX_THUMBNAIL_SOURCE_BYTES {
            return Ok(None);
        }
        let reader = match ImageReader::new(Cursor::new(&input)).with_guessed_format() {
            Ok(reader) => reader,
            Err(_) => return Ok(None),
        };
        let mut decoder = match reader.into_decoder() {
            Ok(decoder) => decoder,
            Err(_) => return Ok(None),
        };
        let (width, height) = decoder.dimensions();
        if width == 0
            || height == 0
            || width > MAX_THUMBNAIL_DIMENSION
            || height > MAX_THUMBNAIL_DIMENSION
            || u64::from(width) * u64::from(height) > MAX_THUMBNAIL_PIXELS
        {
            return Ok(None);
        }
        let mut limits = Limits::default();
        limits.max_image_width = Some(MAX_THUMBNAIL_DIMENSION);
        limits.max_image_height = Some(MAX_THUMBNAIL_DIMENSION);
        limits.max_alloc = Some(MAX_THUMBNAIL_ALLOCATION);
        if decoder.set_limits(limits).is_err() {
            return Ok(None);
        }
        let image = match image::DynamicImage::from_decoder(decoder) {
            Ok(image) => image,
            Err(_) => return Ok(None),
        };
        let thumbnail = image.thumbnail(size, size);
        let mut encoded = Cursor::new(Vec::new());
        if thumbnail.write_to(&mut encoded, ImageFormat::Png).is_err() {
            return Ok(None);
        }
        if encoded.get_ref().len() > 4 * 1024 * 1024 {
            return Ok(None);
        }
        if let Some(cached) = read_cached_thumbnail(&cache_file)? {
            return Ok(Some(cached));
        }
        let file_name = cache_file.file_name().ok_or(CoreError::Io)?.to_os_string();
        if write_cached_thumbnail(&media_shard, &file_name, encoded.get_ref()).is_err() {
            // The shard may have been removed since it was prepared: validate and create it
            // again, then retry once. Caching is best effort; the decoded thumbnail is still
            // returned if it cannot be stored.
            forget_prepared_thumbnail_shards();
            let media_shard = prepared_thumbnail_shard(&cache_root, &root, shard)?;
            let _ = write_cached_thumbnail(&media_shard, &file_name, encoded.get_ref());
        }
        Ok(Some(encoded.into_inner()))
    }
}

/// Publishes a thumbnail with an atomic rename from a uniquely named temporary file, so
/// concurrent loads need no process-wide lock; every writer produces the same bytes. The cache
/// can be regenerated, so it is not synced: a file emptied or truncated by a crash fails the
/// signature check in [`read_cached_thumbnail`] and is rebuilt.
pub(crate) fn write_cached_thumbnail(
    media_shard: &Path,
    file_name: &std::ffi::OsStr,
    bytes: &[u8],
) -> Result<(), CoreError> {
    let mut temporary_name = file_name.to_os_string();
    temporary_name.push(format!(
        "-{}-{}.tmp",
        std::process::id(),
        THUMBNAIL_TEMPORARY_COUNTER.fetch_add(1, Ordering::Relaxed),
    ));
    let temporary_file = media_shard.join(temporary_name);
    let mut options = OpenOptions::new();
    options.write(true).create_new(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        options.mode(0o600);
    }
    let mut output = options.open(&temporary_file).map_err(|_| CoreError::Io)?;
    let written = output.write_all(bytes);
    drop(output);
    if written.is_err() || fs::rename(&temporary_file, media_shard.join(file_name)).is_err() {
        let _ = fs::remove_file(&temporary_file);
        return Err(CoreError::Io);
    }
    Ok(())
}

/// Reads a published thumbnail, or returns `None` when it is missing or incomplete.
pub(crate) fn read_cached_thumbnail(cache_file: &Path) -> Result<Option<Vec<u8>>, CoreError> {
    let cache_metadata = match fs::symlink_metadata(cache_file) {
        Ok(metadata) => metadata,
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => return Ok(None),
        Err(_) => return Err(CoreError::Io),
    };
    if !cache_metadata.file_type().is_file() || cache_metadata.len() > MAX_THUMBNAIL_CACHE_BYTES {
        return Err(CoreError::Io);
    }
    let bytes = match fs::read(cache_file) {
        Ok(bytes) => bytes,
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => return Ok(None),
        Err(_) => return Err(CoreError::Io),
    };
    Ok(bytes.starts_with(PNG_SIGNATURE).then_some(bytes))
}

/// Canonical thumbnail shard directories already created and validated by this process,
/// keyed by the requested cache root, Vault root, and shard. Validation (canonicalization,
/// the outside-the-Vault check, and private permissions) runs once per shard instead of on
/// every thumbnail request.
pub(crate) static PREPARED_THUMBNAIL_SHARDS: Mutex<BTreeMap<(PathBuf, PathBuf, u8), PathBuf>> =
    Mutex::new(BTreeMap::new());
pub(crate) static THUMBNAIL_TEMPORARY_COUNTER: AtomicU64 = AtomicU64::new(0);
pub(crate) const MAX_THUMBNAIL_CACHE_BYTES: u64 = 4 * 1024 * 1024;
pub(crate) const PNG_SIGNATURE: &[u8] = b"\x89PNG\r\n\x1a\n";

pub(crate) fn prepared_thumbnail_shard(
    cache_root: &Path,
    vault_root: &Path,
    shard: u8,
) -> Result<PathBuf, CoreError> {
    let key = (cache_root.to_path_buf(), vault_root.to_path_buf(), shard);
    if let Some(prepared) = PREPARED_THUMBNAIL_SHARDS
        .lock()
        .map_err(|_| CoreError::Worker)?
        .get(&key)
    {
        return Ok(prepared.clone());
    }
    // Serializes directory creation so concurrent first requests do not race.
    let _cache_guard = THUMBNAIL_CACHE_LOCK.lock().map_err(|_| CoreError::Worker)?;
    let canonical_root = prepare_thumbnail_cache(cache_root, vault_root)?;
    let media_shard = canonical_root.join(format!("{shard:02x}"));
    match fs::symlink_metadata(&media_shard) {
        Ok(metadata) if metadata.file_type().is_dir() => {}
        Ok(_) => return Err(CoreError::Io),
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => {
            fs::create_dir(&media_shard).map_err(|_| CoreError::Io)?;
        }
        Err(_) => return Err(CoreError::Io),
    }
    let media_shard = fs::canonicalize(&media_shard).map_err(|_| CoreError::Io)?;
    if !media_shard.starts_with(&canonical_root) {
        return Err(CoreError::Io);
    }
    set_private_directory(&media_shard)?;
    PREPARED_THUMBNAIL_SHARDS
        .lock()
        .map_err(|_| CoreError::Worker)?
        .insert(key, media_shard.clone());
    Ok(media_shard)
}

pub(crate) fn forget_prepared_thumbnail_shards() {
    if let Ok(mut prepared) = PREPARED_THUMBNAIL_SHARDS.lock() {
        prepared.clear();
    }
}

pub(crate) fn prepare_thumbnail_cache(
    cache_root: &Path,
    vault_root: &Path,
) -> Result<PathBuf, CoreError> {
    let canonical = ensure_private_child_directory(cache_root, Some(vault_root))?;
    set_private_directory(&canonical)?;
    Ok(canonical)
}
