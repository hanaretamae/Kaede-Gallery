//! Opening a Vault index.

use super::*;

impl Gallery {
    pub fn open(vault: &Path, database: &Path) -> Result<Self, CoreError> {
        let root = fs::canonicalize(vault).map_err(|_| CoreError::VaultUnavailable)?;
        if !root.is_dir() {
            return Err(CoreError::InvalidVault);
        }
        let database_path = resolve_database_path(database, &root)?;
        Self::open_at(
            root.clone(),
            root.to_string_lossy().into_owned(),
            false,
            database_path,
        )
    }

    pub fn open_saf(vault_uri: &str, database: &Path) -> Result<Self, CoreError> {
        if !vault_uri.starts_with("content://") || vault_uri.len() > 4_096 {
            return Err(CoreError::InvalidVault);
        }
        let identity = format!("saf:{vault_uri}");
        let database_path = resolve_saf_database_path(database)?;
        Self::open_at(PathBuf::new(), identity, true, database_path)
    }

    pub(crate) fn open_at(
        root: PathBuf,
        vault_identity: String,
        saf: bool,
        database_path: PathBuf,
    ) -> Result<Self, CoreError> {
        let mut connection = Connection::open(&database_path).map_err(|_| CoreError::Database)?;
        // A scan reuses about a dozen statements per note; keep them all cached.
        connection.set_prepared_statement_cache_capacity(32);
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            fs::set_permissions(&database_path, fs::Permissions::from_mode(0o600))
                .map_err(|_| CoreError::Database)?;
        }
        connection
            .execute_batch(
                "CREATE TABLE IF NOT EXISTS meta (
                   key TEXT PRIMARY KEY,
                   value TEXT NOT NULL
                 );",
            )
            .map_err(|_| CoreError::Database)?;
        let schema_version = connection
            .query_row(
                "SELECT value FROM meta WHERE key='schema_version'",
                [],
                |row| row.get::<_, String>(0),
            )
            .optional()
            .map_err(|_| CoreError::Database)?;
        if schema_version.as_deref() != Some(INDEX_SCHEMA_VERSION) {
            connection
                .execute_batch(
                    "DROP TABLE IF EXISTS note_tags;
                     DROP TABLE IF EXISTS media;
                     DROP TABLE IF EXISTS scan_state;
                     DROP TABLE IF EXISTS notes;
                     DROP TABLE IF EXISTS tags;
                     DROP TABLE IF EXISTS warnings;",
                )
                .map_err(|_| CoreError::Database)?;
        }
        connection
            .execute_batch(
                "PRAGMA foreign_keys = ON;
                 CREATE TABLE IF NOT EXISTS notes (
                   id INTEGER PRIMARY KEY,
                   path TEXT NOT NULL UNIQUE,
                   title TEXT NOT NULL,
                   url TEXT,
                   published TEXT,
                   created TEXT,
                   updated TEXT,
                   media_count INTEGER NOT NULL,
                   video_count INTEGER NOT NULL,
                   has_memo INTEGER NOT NULL,
                   has_related INTEGER NOT NULL,
                   memo_count INTEGER NOT NULL,
                   related_count INTEGER NOT NULL,
                   mtime INTEGER NOT NULL,
                   size INTEGER NOT NULL,
                   eligible INTEGER NOT NULL DEFAULT 1,
                   filename TEXT NOT NULL
                 );
                 CREATE TABLE IF NOT EXISTS scan_state (
                   path TEXT PRIMARY KEY,
                   mtime INTEGER NOT NULL,
                   size INTEGER NOT NULL
                 );
                 CREATE TABLE IF NOT EXISTS tags (
                   id INTEGER PRIMARY KEY,
                   name TEXT NOT NULL UNIQUE
                 );
                 CREATE TABLE IF NOT EXISTS note_tags (
                   note_id INTEGER NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
                   tag_id INTEGER NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
                   PRIMARY KEY(note_id, tag_id)
                 );
                 CREATE TABLE IF NOT EXISTS media (
                   id INTEGER PRIMARY KEY,
                   note_id INTEGER NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
                   ord INTEGER NOT NULL,
                   rel_path TEXT NOT NULL,
                   kind TEXT NOT NULL,
                   exists_flag INTEGER NOT NULL
                 );
                 CREATE TABLE IF NOT EXISTS warnings (
                   id INTEGER PRIMARY KEY,
                   category TEXT NOT NULL
                 );
                 CREATE INDEX IF NOT EXISTS idx_note_tags_tag ON note_tags(tag_id);
                 CREATE INDEX IF NOT EXISTS idx_media_note ON media(note_id, ord);
                 CREATE INDEX IF NOT EXISTS idx_notes_eligible_id ON notes(id) WHERE eligible=1;
                 CREATE INDEX IF NOT EXISTS idx_notes_filename ON notes(filename);
                 CREATE INDEX IF NOT EXISTS idx_notes_title_lower ON notes(lower(title));
                 CREATE INDEX IF NOT EXISTS idx_notes_related ON notes(id) WHERE eligible=1 AND has_related != 0;
                 CREATE INDEX IF NOT EXISTS idx_notes_memo ON notes(id) WHERE eligible=1 AND has_memo != 0;
                 CREATE INDEX IF NOT EXISTS idx_notes_multiple_media ON notes(id) WHERE eligible=1 AND media_count >= 2;
                 CREATE INDEX IF NOT EXISTS idx_notes_video ON notes(id) WHERE eligible=1 AND video_count >= 1;",
            )
            .map_err(|_| CoreError::Database)?;
        connection
            .execute(
                "INSERT OR REPLACE INTO meta(key,value) VALUES ('schema_version',?1)",
                [INDEX_SCHEMA_VERSION],
            )
            .map_err(|_| CoreError::Database)?;
        let transaction = connection.transaction().map_err(|_| CoreError::Database)?;
        let indexed_vault = transaction
            .query_row("SELECT value FROM meta WHERE key='vault_root'", [], |row| {
                row.get::<_, String>(0)
            })
            .optional()
            .map_err(|_| CoreError::Database)?;
        if indexed_vault.as_deref() != Some(vault_identity.as_str()) {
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
        }
        transaction
            .execute(
                "INSERT OR REPLACE INTO meta(key,value) VALUES ('vault_root',?1)",
                [vault_identity.as_str()],
            )
            .map_err(|_| CoreError::Database)?;
        transaction.commit().map_err(|_| CoreError::Database)?;
        let (note_structure, tag_categories) = load_tag_settings(&database_path)?;
        let structure_fingerprint = format!("{note_structure:?}");
        let previous_structure = connection
            .query_row(
                "SELECT value FROM meta WHERE key='note_structure'",
                [],
                |row| row.get::<_, String>(0),
            )
            .optional()
            .map_err(|_| CoreError::Database)?;
        if previous_structure.as_deref() != Some(&structure_fingerprint) {
            connection
                .execute("DELETE FROM scan_state", [])
                .map_err(|_| CoreError::Database)?;
            connection
                .execute(
                    "INSERT OR REPLACE INTO meta(key,value) VALUES ('note_structure',?1)",
                    [&structure_fingerprint],
                )
                .map_err(|_| CoreError::Database)?;
        }

        Ok(Self {
            root,
            database_path: database_path.to_path_buf(),
            saf,
            connection,
            tag_categories,
            note_structure,
        })
    }
}
