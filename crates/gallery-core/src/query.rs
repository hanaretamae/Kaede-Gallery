use super::*;

pub(crate) fn all_note_ids(connection: &Connection) -> Result<BTreeSet<i64>, CoreError> {
    let mut statement = connection
        .prepare("SELECT id FROM notes WHERE eligible=1")
        .map_err(|_| CoreError::Database)?;
    statement
        .query_map([], |row| row.get::<_, i64>(0))
        .map_err(|_| CoreError::Database)?
        .collect::<Result<BTreeSet<_>, _>>()
        .map_err(|_| CoreError::Database)
}

pub(crate) fn statement_has_descendant(
    connection: &Connection,
    tag: &str,
) -> Result<bool, CoreError> {
    connection
        .query_row(
            "SELECT EXISTS(SELECT 1 FROM tags WHERE substr(name, 1, length(?1) + 1) = ?1 || '/')",
            [tag],
            |row| row.get(0),
        )
        .map_err(|_| CoreError::Database)
}

pub(crate) fn note_ids_for_tag(
    connection: &Connection,
    tag: &str,
) -> Result<BTreeSet<i64>, CoreError> {
    let mut statement = connection
        .prepare(
            "SELECT nt.note_id FROM note_tags nt JOIN tags t ON nt.tag_id=t.id WHERE t.name=?1",
        )
        .map_err(|_| CoreError::Database)?;
    statement
        .query_map([tag], |row| row.get::<_, i64>(0))
        .map_err(|_| CoreError::Database)?
        .collect::<Result<BTreeSet<_>, _>>()
        .map_err(|_| CoreError::Database)
}

pub(crate) fn note_ids_for_virtual_filter(
    connection: &Connection,
    filter: VirtualFilter,
) -> Result<BTreeSet<i64>, CoreError> {
    let condition = match filter {
        VirtualFilter::MultipleMedia => "media_count >= 2",
        VirtualFilter::HasMemo => "has_memo != 0",
        VirtualFilter::HasVideo => "video_count >= 1",
        VirtualFilter::HasRelated => "has_related != 0",
    };
    let query = format!("SELECT id FROM notes WHERE eligible=1 AND {condition}");
    let mut statement = connection
        .prepare(&query)
        .map_err(|_| CoreError::Database)?;
    statement
        .query_map([], |row| row.get::<_, i64>(0))
        .map_err(|_| CoreError::Database)?
        .collect::<Result<BTreeSet<_>, _>>()
        .map_err(|_| CoreError::Database)
}
