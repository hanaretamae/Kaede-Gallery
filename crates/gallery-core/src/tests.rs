use super::*;
use std::time::{SystemTime, UNIX_EPOCH};

fn temp_dir() -> PathBuf {
    let id = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .expect("clock")
        .as_nanos();
    std::env::temp_dir().join(format!("gallery-core-{id}"))
}

/// Opens a gallery that treats every `source/` note as eligible unless the
/// test wrote its own settings file.
fn open_gallery(root: &Path, database: &Path) -> Result<Gallery, CoreError> {
    let settings = database
        .parent()
        .expect("database parent")
        .join("tag-settings.json");
    if !settings.exists() {
        fs::create_dir_all(settings.parent().expect("parent")).expect("create settings dir");
        fs::write(
            &settings,
            r#"{"noteStructure":{"galleryTagPrefixes":["source/"]}}"#,
        )
        .expect("write test settings");
    }
    Gallery::open(root, database)
}

#[test]
fn fuzzy_note_search_handles_cjk_titles() {
    assert!(fuzzy_note_match(
        "雨上がりの観測",
        "雨上がりの観測.md",
        "雨上がりの観測"
    ));
    assert!(fuzzy_note_match(
        "雨上がりの観測",
        "雨上がりの観測.md",
        "雨上か"
    ));
    assert!(!fuzzy_note_match(
        "雨上がりの観測",
        "雨上がりの観測.md",
        "夕暮れ"
    ));
}

#[test]
fn note_search_syntax_overrides_default_matching_per_term() {
    let (terms, any_tags, all_tags, excluded_tags) =
        parse_note_search_query("~fictinal =Portrait #source/art +#blue -#draft");

    assert_eq!(
        terms,
        [
            SearchTextTerm {
                text: "fictinal".to_owned(),
                mode: SearchTextMode::Fuzzy,
            },
            SearchTextTerm {
                text: "Portrait".to_owned(),
                mode: SearchTextMode::ExactWord,
            },
        ],
    );
    assert_eq!(any_tags, ["source/art"]);
    assert_eq!(all_tags, ["blue"]);
    assert_eq!(excluded_tags, ["draft"]);
    assert!(exact_word_match("Fictional Portrait", "portrait"));
    assert!(!exact_word_match("Fictional Portraits", "portrait"));
}

#[test]
fn note_search_folds_full_width_characters() {
    let (terms, any_tags, all_tags, _) = parse_note_search_query("ｍｋｖ　＋＃ｂｌｕｅ　＃タグ");
    assert_eq!(
        terms,
        [SearchTextTerm {
            text: "mkv".to_owned(),
            mode: SearchTextMode::Default,
        }],
    );
    assert_eq!(any_tags, ["タグ"]);
    assert_eq!(all_tags, ["blue"]);
    assert_eq!(fold_width("ＡＢＣ　１２３"), "ABC 123");
    assert_eq!(fold_width("全角カナはそのまま"), "全角カナはそのまま");
}

#[test]
fn categories_return_tags_for_user_configurable_visibility() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::write(
        root.join("one.md"),
        "---\ntags: [source/art, copyright/pretty-series]\n---\n# One\n",
    )
    .expect("write note");
    fs::write(
        root.join("two.md"),
        "---\ntags: [source/type/animal, copyright/onepeace]\n---\n# Two\n",
    )
    .expect("write second note");
    fs::write(
        root.join("three.md"),
        "---\ntags: [source/type/animal, copyright/pretty-series, copyright/onepeace]\n---\n# Three\n",
    )
    .expect("write note with both copyright tags");
    fs::write(
        root.join("four.md"),
        "---\ntags: [source/type/other, copyright/unrelated]\n---\n# Four\n",
    )
    .expect("write note with unrelated copyright tag");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    let report = gallery.scan().expect("scan");
    assert_eq!(report.notes_indexed, 4);
    let categories = gallery.categories().expect("categories");
    assert!(
        categories
            .iter()
            .find(|category| category.display_name == "ソース")
            .is_some_and(|category| category.options.iter().any(|o| o.name == "art"))
    );
    assert!(
        categories
            .iter()
            .any(|category| category.path == "copyright"
                && category.options.iter().any(|o| o.name == "pretty-series"))
    );
    assert_eq!(
        gallery
            .query(&["source/art".into()], 10)
            .expect("query")
            .len(),
        1
    );
    let filtered_categories = gallery
        .categories_with_filters(&["source/art".into()], &[], &[])
        .expect("filtered categories");
    let copyright = filtered_categories
        .iter()
        .find(|category| category.path == "copyright")
        .expect("copyright category");
    let unmatched_copyright = copyright
        .options
        .iter()
        .find(|option| option.full_tag == "copyright/onepeace")
        .expect("unmatched copyright");
    assert_eq!(unmatched_copyright.count, 0);
    assert!(unmatched_copyright.disabled);
    let both_copyrights = gallery
        .query_notes(
            &NoteQuery {
                and_tags: &[
                    "copyright/pretty-series".into(),
                    "copyright/onepeace".into(),
                ],
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("AND tags")
        .into_iter()
        .map(|note| note.path)
        .collect::<Vec<_>>();
    assert_eq!(both_copyrights, ["three.md"]);
    let and_categories = gallery
        .categories_with_filter_modes(
            &[],
            &[
                "copyright/pretty-series".into(),
                "copyright/onepeace".into(),
            ],
            &[],
            &[],
        )
        .expect("categories for required copyright tags");
    let unrelated = and_categories
        .iter()
        .find(|category| category.path == "copyright")
        .expect("copyright category")
        .options
        .iter()
        .find(|option| option.full_tag == "copyright/unrelated")
        .expect("unrelated copyright tag");
    assert_eq!(unrelated.count, 0);
    assert!(unrelated.disabled);
    fs::remove_file(database).expect("remove db");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn note_structure_settings_reparse_custom_headings_and_virtual_filters() {
    let root = temp_dir();
    let app_data = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::create_dir_all(&app_data).expect("create app data");
    fs::write(
        root.join("custom.md"),
        "---\ntags: [collection/example]\n---\n# Custom note\nA fictional post.\n## Later\n- keep the blue subtle\n## Sources\n- [study](https://example.invalid/study)\n## End of post\n- This is not post text. [source](https://example.invalid/end-source)\n",
    )
    .expect("write fictional note");
    fs::write(
        app_data.join("tag-settings.json"),
        r#"{"noteStructure":{"galleryTagPrefixes":["collection/"],"memoHeadings":["Later"],"relatedHeadings":["Sources"],"postTextEndHeadings":["End of post"]}}"#,
    )
    .expect("write custom note structure settings");
    let database = app_data.join("index.sqlite");
    let mut gallery = open_gallery(&root, &database).expect("open with settings");
    gallery.scan().expect("scan with custom structure");
    let note = gallery.query(&[], 10).expect("query").remove(0);
    let detail = gallery
        .note_detail(note.id)
        .expect("read detail")
        .expect("note exists");
    assert_eq!(detail.body_text, "A fictional post.");
    assert_eq!(detail.memo_lines[0].text, "keep the blue subtle");
    assert_eq!(detail.related_lines[0].text, "study");
    assert_eq!(
        detail.post_text_end_lines[0].text,
        "This is not post text. source"
    );
    assert_eq!(
        detail.post_text_end_lines[0].urls,
        ["https://example.invalid/end-source"]
    );
    assert!(detail.post_text_end_lines[0].is_bullet);

    let memo_notes = gallery
        .query_notes(
            &NoteQuery {
                virtual_filters: &[VirtualFilter::HasMemo],
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("memo filter");
    assert_eq!(memo_notes.len(), 1);

    fs::write(
        app_data.join("tag-settings.json"),
        r#"{"noteStructure":{"galleryTagPrefixes":["collection/"],"memoHeadings":["Task list"],"relatedHeadings":["Sources"],"postTextEndHeadings":["End of post"]}}"#,
    )
    .expect("change note headings");
    drop(gallery);
    let mut gallery = open_gallery(&root, &database).expect("reopen with settings");
    gallery.scan().expect("rescan after config change");
    let note = gallery.query(&[], 10).expect("query").remove(0);
    let detail = gallery
        .note_detail(note.id)
        .expect("read refreshed detail")
        .expect("note exists");
    assert!(detail.memo_lines.is_empty());
    assert_eq!(
        gallery
            .query_notes(
                &NoteQuery {
                    virtual_filters: &[VirtualFilter::HasMemo],
                    ..NoteQuery::default()
                },
                0,
                10
            )
            .map(|page| page.items)
            .expect("updated memo filter")
            .len(),
        0
    );
    fs::remove_dir_all(root).expect("remove vault");
    fs::remove_dir_all(app_data).expect("remove app data");
}

#[test]
fn rescanning_reloads_gallery_tag_prefixes() {
    let root = temp_dir();
    let app_data = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::create_dir_all(&app_data).expect("create app data");
    fs::write(
        root.join("fictional.md"),
        "---\ntags: [source/art]\n---\n# Fictional\n",
    )
    .expect("write fictional note");
    let base_settings_path = app_data.join("tag-settings.json");
    let base_settings =
        r#"{"noteStructure":{"galleryTagPrefixes":["source/"],"memoHeadings":["Keep"]}}"#;
    fs::write(&base_settings_path, base_settings).expect("write base settings");
    let settings_path = app_data.join("gallery-tag-settings.json");
    fs::write(
        &settings_path,
        r#"{"noteStructure":{"galleryTagPrefixes":["source/"]}}"#,
    )
    .expect("write initial settings");
    let database = app_data.join("index.sqlite");
    let mut gallery = Gallery::open(&root, &database).expect("open");
    gallery.scan().expect("initial scan");
    assert_eq!(gallery.query(&[], 10).expect("initial query").len(), 1);
    assert_eq!(gallery.note_structure.memo_headings, ["Keep"]);

    fs::write(
        &settings_path,
        r#"{"noteStructure":{"galleryTagPrefixes":["collection/"]}}"#,
    )
    .expect("change settings");
    gallery.scan().expect("rescan with changed settings");
    assert!(gallery.query(&[], 10).expect("changed query").is_empty());
    assert_eq!(gallery.note_structure.memo_headings, ["Keep"]);

    fs::write(
        &settings_path,
        r#"{"noteStructure":{"galleryTagPrefixes":["source/"]}}"#,
    )
    .expect("restore settings");
    gallery.scan().expect("rescan with restored settings");
    assert_eq!(gallery.query(&[], 10).expect("restored query").len(), 1);
    assert_eq!(
        fs::read_to_string(base_settings_path).expect("read base settings"),
        base_settings,
    );

    drop(gallery);
    fs::remove_dir_all(root).expect("remove vault");
    fs::remove_dir_all(app_data).expect("remove app data");
}

#[test]
fn gallery_tag_settings_override_categories_without_replacing_base_note_structure() {
    let root = temp_dir();
    let app_data = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::create_dir_all(&app_data).expect("create app data");
    fs::write(
        root.join("fictional.md"),
        "---\ntags: [source/art]\n---\n# Fictional\n",
    )
    .expect("write fictional note");
    let base_settings = r#"{"noteStructure":{"memoHeadings":["Keep"]},"tagCategories":{"categories":[{"name":"Base","path":"source/*"}]}}"#;
    fs::write(app_data.join("tag-settings.json"), base_settings).expect("write base settings");
    let gallery_settings_path = app_data.join("gallery-tag-settings.json");
    fs::write(
        &gallery_settings_path,
        r#"{"noteStructure":{"galleryTagPrefixes":["source/art"]},"tagCategories":{"categories":[{"name":"Edited","path":"source/*","splitDeep":true}],"other":{"enabled":false,"name":"Other","splitDeep":false}}}"#,
    )
    .expect("write gallery settings");
    let database = app_data.join("index.sqlite");
    let mut gallery = Gallery::open(&root, &database).expect("open");
    gallery.scan().expect("scan");

    assert_eq!(gallery.note_structure.memo_headings, ["Keep"]);
    let categories = gallery.categories().expect("categories");
    assert!(
        categories
            .iter()
            .any(|category| category.display_name == "Edited")
    );
    assert!(
        !categories
            .iter()
            .any(|category| category.display_name == "Base")
    );

    drop(gallery);
    fs::remove_dir_all(root).expect("remove vault");
    fs::remove_dir_all(app_data).expect("remove app data");
}

#[test]
fn link_resolution_modes_use_vault_bounded_shortest_relative_and_absolute_paths() {
    let root = temp_dir();
    let app_data = temp_dir();
    fs::create_dir_all(root.join("folder/nested")).expect("create nested notes");
    fs::create_dir_all(root.join("archive")).expect("create archive notes");
    fs::create_dir_all(&app_data).expect("create app data");
    fs::write(
        root.join("folder/nested/source.md"),
        "---\ntags: [source/example]\n---\n# Source\n## Related\n- [[target]]\n- [[Nearby target]]\n",
    )
    .expect("write source");
    fs::write(
        root.join("folder/target.md"),
        "---\ntags: [source/example]\n---\n# Nearby target\n",
    )
    .expect("write nearby target");
    fs::write(
        root.join("archive/target.md"),
        "---\ntags: [source/example]\n---\n# Distant target\n",
    )
    .expect("write distant target");
    let database = app_data.join("index.sqlite");
    fs::write(
        app_data.join("tag-settings.json"),
        r#"{"noteStructure":{"memoHeadings":["Memo"],"relatedHeadings":["Related"],"postTextEndHeadings":["Details"],"linkResolution":"shortestPath","galleryTagPrefixes":["source/"]}}"#,
    )
    .expect("write shortest path setting");
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("scan");
    let source = gallery
        .query(&[], 10)
        .expect("query")
        .into_iter()
        .find(|note| note.path.ends_with("source.md"))
        .expect("source note");
    let detail = gallery
        .note_detail(source.id)
        .expect("detail")
        .expect("source detail");
    let nearest = gallery
        .query(&[], 10)
        .expect("query nearest")
        .into_iter()
        .find(|note| note.path == "folder/target.md")
        .expect("nearest note");
    assert_eq!(detail.related_lines[0].linked_note_id, Some(nearest.id));
    assert_eq!(detail.related_lines[1].linked_note_id, Some(nearest.id));
    drop(gallery);

    fs::write(
        app_data.join("tag-settings.json"),
        r#"{"noteStructure":{"memoHeadings":["Memo"],"relatedHeadings":["Related"],"postTextEndHeadings":["Details"],"linkResolution":"relativePath","galleryTagPrefixes":["source/"]}}"#,
    )
    .expect("write relative setting");
    let gallery = open_gallery(&root, &database).expect("reopen relative");
    let detail = gallery
        .note_detail(source.id)
        .expect("relative detail")
        .expect("source detail");
    assert_eq!(detail.related_lines[0].linked_note_id, Some(nearest.id));
    assert_eq!(detail.related_lines[1].linked_note_id, Some(nearest.id));
    drop(gallery);

    fs::write(
        root.join("folder/nested/source.md"),
        "---\ntags: [source/example]\n---\n# Source\n## Related\n- [[/target]]\n",
    )
    .expect("replace source with vault-absolute link");
    fs::write(
        root.join("target.md"),
        "---\ntags: [source/example]\n---\n# Root target\n",
    )
    .expect("write root target");
    fs::write(
        app_data.join("tag-settings.json"),
        r#"{"noteStructure":{"memoHeadings":["Memo"],"relatedHeadings":["Related"],"postTextEndHeadings":["Details"],"linkResolution":"absolutePath","galleryTagPrefixes":["source/"]}}"#,
    )
    .expect("write absolute setting");
    let mut gallery = open_gallery(&root, &database).expect("reopen absolute");
    gallery.scan().expect("rescan absolute");
    let source = gallery
        .query(&[], 10)
        .expect("query source")
        .into_iter()
        .find(|note| note.path.ends_with("source.md"))
        .expect("source note");
    let root_target = gallery
        .query(&[], 10)
        .expect("query root")
        .into_iter()
        .find(|note| note.path == "target.md")
        .expect("root target");
    let detail = gallery
        .note_detail(source.id)
        .expect("absolute detail")
        .expect("source detail");
    assert_eq!(detail.related_lines[0].linked_note_id, Some(root_target.id));
    fs::remove_dir_all(root).expect("remove vault");
    fs::remove_dir_all(app_data).expect("remove app data");
}

#[test]
fn indexes_only_notes_with_source_tags() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::write(
        root.join("gallery-note.md"),
        "---\ntags: [source/rating/safe]\n---\n# Gallery note\n",
    )
    .expect("write gallery note");
    fs::write(
        root.join("unrelated-note.md"),
        "---\ntags: [moc]\n---\n# Unrelated note\n",
    )
    .expect("write unrelated note");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");

    let report = gallery.scan().expect("scan");
    let notes = gallery.query(&[], 10).expect("query");

    assert_eq!(report.notes_indexed, 1);
    assert_eq!(report.warnings, 0);
    assert_eq!(notes.len(), 1);
    assert_eq!(notes[0].path, "gallery-note.md");

    drop(gallery);
    fs::remove_file(database).expect("remove db");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn ignores_symlinked_directories_and_hidden_files() {
    let root = temp_dir();
    let outside = temp_dir().with_extension("outside");
    fs::create_dir_all(&root).expect("create root");
    fs::create_dir_all(&outside).expect("create outside");
    fs::write(outside.join("secret.md"), "---\ntags: [source/a]\n---\n").expect("write outside");
    #[cfg(unix)]
    std::os::unix::fs::symlink(&outside, root.join("linked")).expect("symlink");
    fs::write(root.join(".hidden.md"), "---\ntags: [source/a]\n---\n").expect("hidden");
    let (files, warnings) = collect_notes(&root).expect("scan paths");
    assert!(files.is_empty());
    assert_eq!(warnings, 0);
    fs::remove_dir_all(root).expect("remove root");
    fs::remove_dir_all(outside).expect("remove outside");
}

#[test]
fn refuses_to_store_the_index_inside_the_vault() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    let result = open_gallery(&root, &root.join("index.sqlite"));
    assert!(matches!(result, Err(CoreError::Database)));
    assert!(!root.join("index.sqlite").exists());
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn malformed_note_is_warned_without_stopping_the_scan() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::write(root.join("broken.md"), "---\ntags: [broken\n---\n").expect("write malformed note");
    fs::write(
        root.join("valid.md"),
        "---\ntags: [source/rating/safe]\n---\n# Valid\n",
    )
    .expect("write valid note");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    let report = gallery.scan().expect("scan");
    assert_eq!(report.notes_indexed, 1);
    assert_eq!(report.warnings, 1);
    assert_eq!(gallery.warning_count().expect("warnings"), 1);
    drop(gallery);
    fs::remove_file(database).expect("remove db");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn unchanged_scan_refreshes_missing_media() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::write(
        root.join("one.md"),
        "---\ntags: [source/service/example]\ncover: media/image.webp\n---\n# One\n",
    )
    .expect("write note");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("first scan");
    let missing = gallery
        .connection
        .query_row("SELECT exists_flag FROM media", [], |row| {
            row.get::<_, bool>(0)
        })
        .expect("media existence");
    assert!(!missing);
    fs::create_dir_all(root.join("media")).expect("create media");
    fs::write(root.join("media/image.webp"), b"fictional").expect("write media");
    gallery.scan().expect("unchanged scan");
    let exists = gallery
        .connection
        .query_row("SELECT exists_flag FROM media", [], |row| {
            row.get::<_, bool>(0)
        })
        .expect("media existence");
    assert!(exists);
    drop(gallery);
    fs::remove_file(database).expect("remove db");
    fs::remove_dir_all(root).expect("remove vault");
}

#[cfg(unix)]
#[test]
fn media_symlinks_cannot_escape_the_vault() {
    let root = temp_dir();
    let outside = temp_dir().with_extension("media");
    fs::create_dir_all(&root).expect("create vault");
    fs::create_dir_all(&outside).expect("create outside");
    fs::write(outside.join("secret.webp"), b"fictional").expect("write outside media");
    fs::create_dir_all(root.join("media")).expect("create media directory");
    std::os::unix::fs::symlink(outside.join("secret.webp"), root.join("media/linked.webp"))
        .expect("create media symlink");
    assert!(!safe_media_exists(&root, "note.md", "media/linked.webp"));
    fs::remove_dir_all(root).expect("remove vault");
    fs::remove_dir_all(outside).expect("remove outside");
}

#[test]
fn filters_or_within_categories_and_and_between_categories() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::write(
        root.join("one.md"),
        "---\ntags: [source/rating/safe, source/gender/female]\n---\n# One\n",
    )
    .expect("write note one");
    fs::write(
        root.join("two.md"),
        "---\ntags: [source/rating/adult, source/gender/female]\n---\n# Two\n",
    )
    .expect("write note two");
    fs::write(
        root.join("three.md"),
        "---\ntags: [source/rating/adult, source/gender/male]\n---\n# Three\n",
    )
    .expect("write note three");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("scan");
    assert_eq!(
        gallery
            .query(
                &[
                    "source/rating/safe".into(),
                    "source/rating/adult".into(),
                    "source/gender/female".into()
                ],
                10
            )
            .expect("query")
            .len(),
        2
    );
    fs::remove_file(database).expect("remove db");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn configured_categories_split_deep_tags_and_show_other_only_when_present() {
    let base = temp_dir();
    let root = base.join("vault");
    fs::create_dir_all(&root).expect("create vault");
    fs::write(
        root.join("one.md"),
        "---\ntags: [source/art, source/service/pixiv/one, source/pixiv, source/count/pair, loose/topic/deep]\n---\n# Fictional\n",
    )
    .expect("write note");
    let database = base.join("index.sqlite");
    fs::write(
        base.join("tag-settings.json"),
        r#"{"noteStructure":{"galleryTagPrefixes":["source/"]},"tagCategories":{"categories":[{"name":"ソース","path":"source/art"},{"name":"ソース","path":"source/*","splitDeep":true},{"name":"人数","path":"source/count/*"}],"other":{"enabled":true,"name":"雑多","splitDeep":false}}}"#,
    )
    .expect("write settings");
    let mut gallery = Gallery::open(&root, &database).expect("open");
    gallery.scan().expect("scan");
    let categories = gallery.categories().expect("categories");
    let titles = categories
        .iter()
        .map(|category| category.display_name.as_str())
        .collect::<Vec<_>>();
    assert_eq!(
        titles,
        [
            "コンテンツ",
            "ソース",
            "ソース / service/pixiv",
            "人数",
            "雑多"
        ]
    );
    let other = categories.last().expect("other category");
    assert_eq!(other.options[0].full_tag, "loose/topic/deep");
    drop(gallery);

    fs::write(
        base.join("tag-settings.json"),
        r#"{"noteStructure":{"galleryTagPrefixes":["source/"]},"tagCategories":{"categories":[{"name":"ソース","path":"source/*"}],"other":{"enabled":false,"name":"その他"}}}"#,
    )
    .expect("write settings");
    let gallery = Gallery::open(&root, &database).expect("reopen");
    let categories = gallery.categories().expect("categories");
    assert_eq!(categories.len(), 2);
    assert_eq!(categories[1].display_name, "ソース");
    assert!(
        categories[1]
            .options
            .iter()
            .all(|option| option.full_tag.starts_with("source"))
    );
    drop(gallery);
    fs::remove_dir_all(base).expect("remove fixtures");
}

#[test]
fn source_categories_share_one_display_root_without_changing_filter_groups() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    for (name, tags) in [
        ("one.md", "source/service/pixiv, source/type/animal"),
        ("two.md", "source/service/mastodon, source/type/human"),
    ] {
        fs::write(
            root.join(name),
            format!("---\ntags: [{tags}]\n---\n# Fictional\n"),
        )
        .expect("write note");
    }
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("scan");
    let categories = gallery.categories().expect("categories");
    let source = categories
        .iter()
        .find(|category| category.display_name == "ソース")
        .expect("source grouping");
    assert_eq!(
        categories
            .iter()
            .filter(|category| category.display_name == "ソース")
            .count(),
        1
    );
    let names = source
        .options
        .iter()
        .map(|option| option.name.as_str())
        .collect::<Vec<_>>();
    assert_eq!(names, ["service/mastodon", "service/pixiv"]);
    assert!(
        categories
            .iter()
            .any(|category| category.path == "source/type" && category.display_name == "タイプ")
    );
    assert_eq!(
        gallery
            .query(
                &[
                    "source/service/pixiv".to_owned(),
                    "source/type/animal".to_owned(),
                ],
                10,
            )
            .expect("filter across source subcategories")
            .len(),
        1
    );
    drop(gallery);
    fs::remove_file(database).expect("remove index");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn supports_excluded_tags_fuzzy_note_names_and_note_badges() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::write(
        root.join("portrait.md"),
        "---\nurl: https://example.invalid/post\ntags: [source/service/pixiv, source/type/animal, source/art/hidamari]\npublished: 2026-09-01\n---\n# Fictional Portrait\n[@fictional_author](https://example.invalid/author)\n> fictional post text\n![](portrait.webp)\n## 覚書\n- first\n  - second\n## 関連\n- [related note](https://example.invalid/note)\n- [other note](other.md)\n- [[other.md|wiki other note]]\n- [private note](private%20note.md)\n- ![[private note]]\n- ![](private%20note.md)\n",
    )
    .expect("write portrait");
    fs::write(
        root.join("other.md"),
        "---\ntags: [source/service/mastodon, source/type/human]\n---\n# Other Artwork\n",
    )
    .expect("write other");
    fs::write(
        root.join("private note.md"),
        "# Private Note\nThis note has no frontmatter or tags and is only a link target.\n\n![](linked.webp)\n",
    )
    .expect("write non-gallery link target");
    fs::write(root.join("linked.webp"), b"fictional image fixture")
        .expect("write linked note media fixture");
    fs::write(
        root.join("portrait.webp"),
        b"fictional portrait media fixture",
    )
    .expect("write portrait media fixture");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    let report = gallery.scan().expect("scan");
    assert_eq!(report.notes_indexed, 2);

    let fuzzy = gallery
        .query_notes(
            &NoteQuery {
                search_text: "fictinal",
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("fuzzy name search");
    assert_eq!(fuzzy.len(), 1);
    assert_eq!(fuzzy[0].title, "Fictional Portrait");
    assert_eq!(
        gallery
            .query_notes(
                &NoteQuery {
                    search_text: "~fictinal",
                    fuzzy_search: false,
                    ..NoteQuery::default()
                },
                0,
                0
            )
            .map(|page| page.total)
            .expect("explicit fuzzy search while disabled"),
        1
    );
    assert_eq!(
        gallery
            .query_notes(
                &NoteQuery {
                    search_text: "=Portrait",
                    fuzzy_search: false,
                    ..NoteQuery::default()
                },
                0,
                0
            )
            .map(|page| page.total)
            .expect("exact whole-word search"),
        1
    );
    assert_eq!(
        gallery
            .query_notes(
                &NoteQuery {
                    search_text: "=trait",
                    fuzzy_search: false,
                    ..NoteQuery::default()
                },
                0,
                0
            )
            .map(|page| page.total)
            .expect("partial words do not match exact-word syntax"),
        0
    );
    let tag_name_search = gallery
        .query_notes(
            &NoteQuery {
                search_text: "hidamari",
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("plain-text tag-name search");
    assert_eq!(tag_name_search.len(), 1);
    assert_eq!(tag_name_search[0].title, "Fictional Portrait");
    let fuzzy_tag_name_search = gallery
        .query_notes(
            &NoteQuery {
                search_text: "hidamri",
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("fuzzy plain-text tag-name search");
    assert_eq!(fuzzy_tag_name_search.len(), 1);
    assert_eq!(fuzzy_tag_name_search[0].title, "Fictional Portrait");
    let tag_search = gallery
        .query_notes(
            &NoteQuery {
                search_text: "#source/type/animal",
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("tag search");
    assert_eq!(tag_search.len(), 1);
    assert_eq!(tag_search[0].title, "Fictional Portrait");
    let fuzzy_tag_search = gallery
        .query_notes(
            &NoteQuery {
                search_text: "#source/type/animl",
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("fuzzy tag search");
    assert_eq!(fuzzy_tag_search.len(), 1);
    assert_eq!(fuzzy_tag_search[0].title, "Fictional Portrait");
    let fuzzy_excluded_tag_search = gallery
        .query_notes(
            &NoteQuery {
                search_text: "-#source/type/animl",
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("fuzzy excluded tag search");
    assert_eq!(fuzzy_excluded_tag_search.len(), 1);
    assert_eq!(fuzzy_excluded_tag_search[0].title, "Other Artwork");
    let fuzzy_all_tag_search = gallery
        .query_notes(
            &NoteQuery {
                search_text: "&#source/type/animl",
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("fuzzy all-tags search");
    assert_eq!(fuzzy_all_tag_search.len(), 1);
    assert_eq!(fuzzy_all_tag_search[0].title, "Fictional Portrait");
    let media_search = gallery
        .query_media(
            &NoteQuery {
                search_text: "#source/type/animl",
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("fuzzy tag media search");
    assert_eq!(media_search.len(), 1);
    assert_eq!(media_search[0].media_count, 1);
    assert_eq!(media_search[0].memo_count, 2);
    assert_eq!(media_search[0].related_count, 6);
    let excluded_tag_search = gallery
        .query_notes(
            &NoteQuery {
                search_text: "-#source/type/animal",
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("excluded tag search");
    assert_eq!(excluded_tag_search.len(), 1);
    assert_eq!(excluded_tag_search[0].title, "Other Artwork");
    let all_tag_search = gallery
        .query_notes(
            &NoteQuery {
                search_text: "&#source/type/animal &#source/service/pixiv",
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("AND tag search");
    assert_eq!(all_tag_search.len(), 1);
    assert_eq!(all_tag_search[0].title, "Fictional Portrait");
    let plus_all_tag_search = gallery
        .query_notes(
            &NoteQuery {
                search_text: "+#source/type/animal +#source/service/pixiv",
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("plus-prefixed AND tag search");
    assert_eq!(plus_all_tag_search.len(), 1);
    assert_eq!(plus_all_tag_search[0].title, "Fictional Portrait");
    let combined_search = gallery
        .query_notes(
            &NoteQuery {
                search_text: "Fictional #source/type/animal",
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("combined title and tag search");
    assert_eq!(combined_search.len(), 1);
    assert_eq!(combined_search[0].title, "Fictional Portrait");
    assert_eq!(fuzzy[0].memo_count, 2);
    assert_eq!(fuzzy[0].related_count, 6);
    let detail = gallery
        .note_detail(fuzzy[0].id)
        .expect("read note details")
        .expect("indexed note details");
    assert_eq!(detail.url.as_deref(), Some("https://example.invalid/post"));
    assert_eq!(detail.published.as_deref(), Some("2026-09-01"));
    assert_eq!(detail.body_text, "fictional post text");
    assert_eq!(detail.author.as_deref(), Some("@fictional_author"));
    assert_eq!(
        detail.author_url.as_deref(),
        Some("https://example.invalid/author")
    );
    assert_eq!(detail.memo_lines[0].text, "first");
    assert!(detail.memo_lines[0].is_bullet);
    assert_eq!(detail.memo_lines[0].indent_level, 0);
    assert_eq!(detail.memo_lines[1].indent_level, 1);
    assert_eq!(detail.related_lines[0].text, "related note");
    assert_eq!(
        detail.related_lines[0].urls,
        ["https://example.invalid/note"]
    );
    assert_eq!(detail.related_lines[0].linked_note_id, None);
    assert_eq!(
        detail.related_lines[1].linked_note_id,
        Some(
            gallery
                .query_notes(
                    &NoteQuery {
                        search_text: "Other Artwork",
                        ..NoteQuery::default()
                    },
                    0,
                    10
                )
                .map(|page| page.items)
                .expect("query linked note")[0]
                .id
        )
    );
    assert_eq!(
        detail.related_lines[2].linked_note_id,
        detail.related_lines[1].linked_note_id
    );
    assert_eq!(detail.related_lines[2].text, "wiki other note");
    let private_note_id = detail.related_lines[3]
        .linked_note_id
        .expect("non-gallery note link resolves");
    assert_eq!(detail.related_lines[4].text, "private note");
    assert_eq!(
        detail.related_lines[4].linked_note_id,
        Some(private_note_id)
    );
    assert_eq!(detail.related_lines[5].text, "private note");
    assert_eq!(
        detail.related_lines[5].linked_note_id,
        Some(private_note_id)
    );
    let private_note = gallery
        .note_detail(private_note_id)
        .expect("load linked non-gallery note")
        .expect("private note detail");
    assert_eq!(private_note.title, "Private Note");
    assert_eq!(private_note.path, "private note.md");
    assert_eq!(private_note.media.len(), 1);
    assert!(private_note.media[0].exists);
    assert_eq!(detail.related_lines[3].urls, ["private%20note.md"]);
    assert!(
        gallery
            .query_notes(&NoteQuery::default(), 0, 10)
            .map(|page| page.items)
            .expect("gallery excludes link-only note")
            .iter()
            .all(|note| note.path != "private note.md")
    );

    let excluded = gallery
        .query_notes(
            &NoteQuery {
                excluded_tags: &["source/type/animal".to_owned()],
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("negative tag search");
    assert_eq!(excluded.len(), 1);
    assert_eq!(excluded[0].path, "other.md");
    let categories = gallery
        .categories_with_filters(&[], &["source/type/animal".to_owned()], &[])
        .expect("categories after exclusion");
    let animal = categories
        .iter()
        .flat_map(|category| &category.options)
        .find(|option| option.full_tag == "source/type/animal")
        .expect("excluded tag remains available");
    assert!(!animal.disabled);

    drop(gallery);
    fs::remove_file(database).expect("remove index");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn incremental_scan_updates_changed_notes_and_removes_deleted_notes() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    let note_path = root.join("one.md");
    fs::write(&note_path, "---\ntags: [source/rating/safe]\n---\n# One\n").expect("write note");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    assert_eq!(gallery.scan().expect("initial scan").notes_indexed, 1);
    assert_eq!(gallery.scan().expect("unchanged scan").notes_indexed, 1);
    std::thread::sleep(std::time::Duration::from_millis(5));
    fs::write(
        &note_path,
        "---\ntags: [source/rating/adult]\n---\n# Changed\n",
    )
    .expect("change note");
    gallery.scan().expect("changed scan");
    assert_eq!(
        gallery
            .query(&["source/rating/safe".into()], 10)
            .expect("old tag")
            .len(),
        0
    );
    assert_eq!(
        gallery
            .query(&["source/rating/adult".into()], 10)
            .expect("new tag")
            .len(),
        1
    );
    fs::remove_file(note_path).expect("delete note");
    gallery.scan().expect("deleted scan");
    assert!(gallery.query(&[], 10).expect("all notes").is_empty());
    drop(gallery);
    fs::remove_file(database).expect("remove db");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn switching_vaults_clears_stale_index_entries() {
    let first_vault = temp_dir();
    let second_vault = temp_dir().with_extension("second");
    fs::create_dir_all(&first_vault).expect("create first vault");
    fs::create_dir_all(&second_vault).expect("create second vault");
    let first_note = first_vault.join("same.md");
    let second_note = second_vault.join("same.md");
    fs::write(&first_note, "---\ntags: [source/example]\n---\n# First\n")
        .expect("write first note");
    fs::write(&second_note, "---\ntags: [source/example]\n---\n# Other\n")
        .expect("write second note");
    let modified = UNIX_EPOCH + std::time::Duration::from_secs(1_700_000_000);
    for path in [&first_note, &second_note] {
        fs::File::options()
            .write(true)
            .open(path)
            .expect("open note")
            .set_times(fs::FileTimes::new().set_modified(modified))
            .expect("set note timestamp");
    }
    let database = first_vault.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        first_vault.file_name().expect("name").to_string_lossy()
    ));

    let mut first = open_gallery(&first_vault, &database).expect("open first vault");
    first.scan().expect("scan first vault");
    drop(first);

    let mut second = open_gallery(&second_vault, &database).expect("open second vault");
    assert!(
        second
            .query(&[], 10)
            .expect("empty switched index")
            .is_empty()
    );
    assert_eq!(second.scan().expect("scan second vault").notes_indexed, 1);
    assert_eq!(
        second.query(&[], 10).expect("second vault notes")[0].title,
        "Other"
    );

    drop(second);
    fs::remove_file(database).expect("remove index");
    fs::remove_dir_all(first_vault).expect("remove first vault");
    fs::remove_dir_all(second_vault).expect("remove second vault");
}

#[test]
fn parse_failures_are_retried_on_later_scans() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    let path = root.join("retry.md");
    fs::write(&path, "---\ntags: [invalid\n---\n").expect("write invalid note");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    assert_eq!(gallery.scan().expect("bad scan").warnings, 1);
    fs::write(&path, "---\ntags: [source/rating/safe]\n---\n# Valid\n").expect("repair note");
    assert_eq!(gallery.scan().expect("retry scan").notes_indexed, 1);
    assert_eq!(gallery.warning_count().expect("warnings"), 0);
    drop(gallery);
    fs::remove_file(database).expect("remove db");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn note_summary_identifies_video_representative_media() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::write(
        root.join("video.md"),
        "---\ntags: [source/test]\ncover: clip.mp4\n---\n# Video\n",
    )
    .expect("write note");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("scan");

    let note = gallery.query(&[], 1).expect("query").remove(0);

    assert!(note.representative_media_is_video);
    assert!(note.representative_media_id.is_some());
    assert!(!note.representative_media_exists);
    drop(gallery);
    fs::remove_file(database).expect("remove db");
    fs::remove_dir_all(root).expect("remove vault");
}

#[cfg(unix)]
#[test]
fn rejects_hard_linked_index_files() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    let vault_file = root.join("note.md");
    fs::write(&vault_file, "not an index").expect("write note");
    let external_index = root.parent().expect("parent").join(format!(
        "gallery-link-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    fs::hard_link(&vault_file, &external_index).expect("make hard link");
    let result = open_gallery(&root, &external_index);
    assert!(matches!(result, Err(CoreError::Database)));
    fs::remove_file(external_index).expect("remove external link");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn thumbnail_cache_rebuilds_incomplete_files_and_removed_directories() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    let mut encoded = Cursor::new(Vec::new());
    image::DynamicImage::new_rgb8(24, 16)
        .write_to(&mut encoded, ImageFormat::Png)
        .expect("encode fixture");
    fs::write(root.join("tiny.png"), encoded.into_inner()).expect("write media");
    fs::write(
        root.join("one.md"),
        "---\ntags: [source/test]\ncover: tiny.png\n---\n# One\n",
    )
    .expect("write note");
    let name = root
        .file_name()
        .expect("name")
        .to_string_lossy()
        .to_string();
    let parent = root.parent().expect("parent");
    let database = parent.join(format!("gallery-{name}.sqlite"));
    let cache = parent.join(format!("gallery-cache-rebuild-{name}"));
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("scan");
    let media_id = gallery.query(&[], 1).expect("query")[0]
        .representative_media_id
        .expect("media id");
    let thumbnail = gallery
        .get_thumbnail(media_id, 320, &cache)
        .expect("thumbnail")
        .expect("decoded image");
    let cached_files = || {
        fs::read_dir(&cache)
            .expect("cache")
            .flat_map(|shard| fs::read_dir(shard.expect("shard").path()).expect("files"))
            .map(|file| file.expect("file").path())
            .collect::<Vec<_>>()
    };
    let cached = cached_files();
    assert_eq!(cached.len(), 1, "only the published file remains");
    assert_eq!(
        cached[0].extension().and_then(|it| it.to_str()),
        Some("png")
    );

    // A file emptied by an interrupted write is treated as missing and rebuilt.
    fs::write(&cached[0], b"").expect("truncate cached thumbnail");
    assert_eq!(
        gallery
            .get_thumbnail(media_id, 320, &cache)
            .expect("rebuilt"),
        Some(thumbnail.clone())
    );
    assert_eq!(fs::read(&cached[0]).expect("cached"), thumbnail);

    // A removed cache directory is prepared again instead of failing the request.
    fs::remove_dir_all(&cache).expect("remove cache");
    assert_eq!(
        gallery
            .get_thumbnail(media_id, 320, &cache)
            .expect("recreated"),
        Some(thumbnail.clone())
    );
    assert_eq!(fs::read(&cached_files()[0]).expect("recached"), thumbnail);

    fs::remove_dir_all(&cache).expect("remove thumbnail cache");
    fs::remove_file(&database).expect("remove index");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn generates_bounded_private_thumbnail_cache_outside_the_vault() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    let mut encoded = Cursor::new(Vec::new());
    image::DynamicImage::new_rgb8(24, 16)
        .write_to(&mut encoded, ImageFormat::Png)
        .expect("encode fixture");
    fs::write(root.join("tiny.png"), encoded.into_inner()).expect("write media");
    fs::write(
        root.join("one.md"),
        "---\ntags: [source/test]\ncover: tiny.png\n---\n# One\n",
    )
    .expect("write note");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let cache = root.parent().expect("parent").join(format!(
        "gallery-cache-{}",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("scan");
    let note = gallery.query(&[], 1).expect("query").remove(0);
    let media_id = note.representative_media_id.expect("media id");
    let (request, duplicate_request) = {
        let _lifecycle_guard = super::THUMBNAIL_LOCK
            .write()
            .expect("hold thumbnail lifecycle lock");
        let request = gallery
            .prepare_thumbnail(media_id, 320, &cache)
            .expect("prepare without waiting for a decoder")
            .expect("image request");
        let duplicate_request = gallery
            .prepare_thumbnail(media_id, 320, &cache)
            .expect("prepare duplicate image request")
            .expect("duplicate image request");
        assert!(
            gallery
                .note_detail(note.id)
                .expect("detail while thumbnail lifecycle is locked")
                .is_some()
        );
        (request, duplicate_request)
    };
    let (thumbnail_result, duplicate_thumbnail_result) = std::thread::scope(|scope| {
        let first = scope.spawn(move || request.load());
        let duplicate = scope.spawn(move || duplicate_request.load());
        (
            first.join().expect("thumbnail worker"),
            duplicate.join().expect("duplicate thumbnail worker"),
        )
    });
    let thumbnail = thumbnail_result.expect("thumbnail").expect("decoded image");
    assert_eq!(
        thumbnail,
        duplicate_thumbnail_result
            .expect("duplicate thumbnail")
            .expect("duplicate decoded image"),
    );
    assert_eq!(&thumbnail[..8], b"\x89PNG\r\n\x1a\n");
    assert_eq!(
        gallery
            .get_thumbnail(media_id, 320, &cache)
            .expect("cached thumbnail"),
        Some(thumbnail)
    );
    assert!(matches!(
        gallery.get_thumbnail(media_id, 0, &cache),
        Err(CoreError::Io)
    ));
    assert!(matches!(
        gallery.get_thumbnail(media_id, 320, &root.join("cache")),
        Err(CoreError::Io)
    ));
    assert!(!root.join("cache").exists());
    #[cfg(unix)]
    {
        use std::os::unix::fs::MetadataExt;
        assert_eq!(
            fs::metadata(&cache).expect("cache directory").mode() & 0o777,
            0o700
        );
        let shard = fs::read_dir(&cache)
            .expect("cache shard")
            .next()
            .expect("shard")
            .expect("entry")
            .path();
        assert_eq!(
            fs::metadata(shard).expect("shard metadata").mode() & 0o777,
            0o700
        );
        let request = gallery
            .prepare_thumbnail(media_id, 640, &cache)
            .expect("prepare image")
            .expect("request");
        let outside = cache.join("fictional-outside.png");
        fs::write(&outside, b"fictional").expect("write outside fixture");
        fs::remove_file(root.join("tiny.png")).expect("replace fictional source");
        std::os::unix::fs::symlink(&outside, root.join("tiny.png")).expect("symlink fixture");
        assert!(matches!(request.load(), Err(CoreError::Io)));
    }
    fs::remove_dir_all(&cache).expect("remove thumbnail cache");
    fs::remove_file(&database).expect("remove index");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn vault_selection_storage_is_private_and_never_created_in_the_vault() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    let state = root.parent().expect("parent").join(format!(
        "gallery-state-{}",
        root.file_name().expect("name").to_string_lossy()
    ));
    let selected = save_selected_vault(&state, &root).expect("save selection");
    assert_eq!(
        load_selected_vault(&state).expect("load selection"),
        Some(selected)
    );
    let inside_vault = root.join("vault-gallery");
    assert!(matches!(
        prepare_private_app_directory(&inside_vault, &root),
        Err(CoreError::Io)
    ));
    assert!(!inside_vault.exists());
    #[cfg(unix)]
    {
        use std::os::unix::fs::MetadataExt;
        assert_eq!(
            fs::metadata(&state).expect("state metadata").mode() & 0o777,
            0o700
        );
        assert_eq!(
            fs::metadata(state.join("vault-path"))
                .expect("vault path metadata")
                .mode()
                & 0o777,
            0o600
        );
    }
    fs::remove_dir_all(&state).expect("remove state");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn category_counts_respect_active_or_and_filters() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    for (name, gender, rating) in [
        ("one.md", "female", "safe"),
        ("two.md", "male", "safe"),
        ("three.md", "female", "adult"),
    ] {
        fs::write(
            root.join(name),
            format!(
                "---\ntags: [source/gender/{gender}, source/rating/{rating}, standalone]\n---\n# One\n"
            ),
        )
        .expect("write note");
    }
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("scan");
    let categories = gallery
        .categories_for(&["source/gender/female".to_owned()])
        .expect("filtered categories");
    let gender = categories
        .iter()
        .find(|category| category.path == "source/gender")
        .expect("gender category");
    assert_eq!(gender.count, 3);
    assert_eq!(gender.options[0].name, "すべて");
    assert_eq!(gender.options[0].full_tag, "source/gender");
    assert_eq!(gender.options[0].count, 3);
    assert_eq!(
        gender
            .options
            .iter()
            .find(|option| option.name == "male")
            .expect("male option")
            .count,
        3
    );
    assert_eq!(
        gallery
            .query(&["source/gender".into()], 10)
            .expect("category-wide filter")
            .len(),
        3
    );
    assert_eq!(
        gallery
            .query(&["source/gender".into(), "source/gender/female".into()], 10,)
            .expect("category-wide OR specific filter")
            .len(),
        3
    );
    let rating = categories
        .iter()
        .find(|category| category.path == "source/rating")
        .expect("rating category");
    assert_eq!(rating.count, 2);
    let single_level = gallery
        .categories_for(&["standalone".to_owned()])
        .expect("single-level tag categories");
    assert_eq!(
        single_level
            .iter()
            .find(|category| category.path == "@other")
            .expect("other category")
            .count,
        3
    );
    fs::remove_file(&database).expect("remove index");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn virtual_content_filters_are_first_class_options() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::write(
        root.join("many.md"),
        "---\ntags: [source/rating/safe]\ncover: first.png\n---\n# Many\n![](second.png)\n# 文書\n## 覚書\n- keep this\n",
    )
    .expect("write multi-media note");
    let parsed =
        parse_note(&fs::read_to_string(root.join("many.md")).expect("read multi-media note"))
            .expect("parse multi-media note");
    assert_eq!(parsed.memo_lines.len(), 1);
    fs::write(
        root.join("single.md"),
        "---\ntags: [source/rating/safe]\ncover: first.png\n---\n# Single\n",
    )
    .expect("write single-media note");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("scan");
    let categories = gallery.categories().expect("categories");
    assert_eq!(categories[0].path, "@content");
    assert_eq!(categories[0].display_name, "コンテンツ");
    let multiple = categories[0]
        .options
        .iter()
        .find(|option| option.virtual_filter == Some(VirtualFilter::MultipleMedia))
        .expect("multiple-media filter");
    assert_eq!(multiple.count, 1);
    let memo = categories[0]
        .options
        .iter()
        .find(|option| option.virtual_filter == Some(VirtualFilter::HasMemo))
        .expect("memo filter");
    assert_eq!(memo.count, 1);
    assert_eq!(
        gallery
            .query_notes(
                &NoteQuery {
                    virtual_filters: &[VirtualFilter::MultipleMedia],
                    ..NoteQuery::default()
                },
                0,
                10
            )
            .map(|page| page.items)
            .expect("filtered query")
            .len(),
        1
    );
    fs::remove_file(&database).expect("remove index");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn query_media_flattens_every_media_item_across_notes() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::write(
        root.join("many.md"),
        "---\ntags: [source/rating/safe]\npublished: 2026-01-02T00:00:00\ncreated: 2026-01-01T00:00:00\ncover: first.png\n---\n# Many\n![](second.mp4)\n",
    )
    .expect("write multi-media note");
    fs::write(
        root.join("single.md"),
        "---\ntags: [source/rating/safe]\npublished: 2026-01-01T00:00:00\ncreated: 2026-01-02T00:00:00\ncover: only.png\n---\n# Single\n",
    )
    .expect("write single-media note");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("scan");

    // Grouped by note: two notes, one each.
    assert_eq!(gallery.query(&[], 10).expect("notes").len(), 2);
    let default_order = gallery
        .query(&[], 10)
        .expect("default note order")
        .into_iter()
        .map(|note| note.path)
        .collect::<Vec<_>>();
    assert_eq!(default_order, ["single.md", "many.md"]);
    let created_ascending = gallery
        .query_notes(
            &NoteQuery {
                sort: NoteSort {
                    field: NoteSortField::Created,
                    direction: SortDirection::Ascending,
                },
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("created date ascending")
        .into_iter()
        .map(|note| note.path)
        .collect::<Vec<_>>();
    assert_eq!(created_ascending, ["many.md", "single.md"]);
    let created_descending = gallery
        .query_notes(
            &NoteQuery {
                sort: NoteSort {
                    field: NoteSortField::Created,
                    direction: SortDirection::Descending,
                },
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("created date descending")
        .into_iter()
        .map(|note| note.path)
        .collect::<Vec<_>>();
    assert_eq!(created_descending, ["single.md", "many.md"]);
    let published_ascending_first_page = gallery
        .query_notes(
            &NoteQuery {
                sort: NoteSort {
                    field: NoteSortField::Published,
                    direction: SortDirection::Ascending,
                },
                ..NoteQuery::default()
            },
            0,
            1,
        )
        .map(|page| page.items)
        .expect("published date ascending first page");
    assert_eq!(published_ascending_first_page[0].path, "single.md");
    let published_ascending_second_page = gallery
        .query_notes(
            &NoteQuery {
                sort: NoteSort {
                    field: NoteSortField::Published,
                    direction: SortDirection::Ascending,
                },
                ..NoteQuery::default()
            },
            1,
            1,
        )
        .map(|page| page.items)
        .expect("published date ascending second page");
    assert_eq!(published_ascending_second_page[0].path, "many.md");
    assert_eq!(
        gallery
            .query_notes(&NoteQuery::default(), 0, 0)
            .map(|page| page.total)
            .expect("count all notes"),
        2
    );
    assert_eq!(
        gallery
            .query_notes(
                &NoteQuery {
                    include_tags: &["source/rating/safe".into()],
                    search_text: "Many",
                    ..NoteQuery::default()
                },
                0,
                0
            )
            .map(|page| page.total)
            .expect("count filtered notes"),
        1
    );
    assert_eq!(
        gallery
            .query_notes(
                &NoteQuery {
                    search_text: "Mny",
                    ..NoteQuery::default()
                },
                0,
                0
            )
            .map(|page| page.total)
            .expect("fuzzy title search"),
        1
    );
    assert_eq!(
        gallery
            .query_notes(
                &NoteQuery {
                    search_text: "Mny",
                    fuzzy_search: false,
                    ..NoteQuery::default()
                },
                0,
                0
            )
            .map(|page| page.total)
            .expect("exact title search"),
        0
    );
    assert_eq!(
        gallery
            .query_notes(
                &NoteQuery {
                    search_text: "+#source/rating/saf",
                    fuzzy_search: false,
                    ..NoteQuery::default()
                },
                0,
                0
            )
            .map(|page| page.total)
            .expect("exact tag search"),
        0
    );

    // Flattened: three media items total (two from "many", one from "single"),
    // newest-created note first, in appearance order within a note.
    let media = gallery
        .query_media(&NoteQuery::default(), 0, 10)
        .map(|page| page.items)
        .expect("media");
    assert_eq!(media.len(), 3);
    assert_eq!(
        gallery
            .query_media(&NoteQuery::default(), 0, 0)
            .map(|page| page.total)
            .expect("count all media"),
        3
    );
    assert_eq!(
        gallery
            .query_media(
                &NoteQuery {
                    include_tags: &["source/rating/safe".into()],
                    search_text: "Many",
                    ..NoteQuery::default()
                },
                0,
                0
            )
            .map(|page| page.total)
            .expect("count filtered media"),
        2
    );
    assert!(!media[0].is_video);
    assert!(!media[1].is_video);
    assert!(media[2].is_video);
    let mut note_paths = media
        .iter()
        .map(|item| item.note_path.as_str())
        .collect::<Vec<_>>();
    note_paths.sort_unstable();
    assert_eq!(note_paths, ["many.md", "many.md", "single.md"]);
    assert_ne!(media[0].note_id, media[1].note_id);
    assert_eq!(media[1].note_id, media[2].note_id);
    let created_media = gallery
        .query_media(
            &NoteQuery {
                sort: NoteSort {
                    field: NoteSortField::Created,
                    direction: SortDirection::Ascending,
                },
                ..NoteQuery::default()
            },
            0,
            10,
        )
        .map(|page| page.items)
        .expect("created date media order");
    assert_eq!(created_media.len(), 3);
    assert_eq!(created_media[0].note_id, created_media[1].note_id);
    assert_ne!(created_media[1].note_id, created_media[2].note_id);

    // Pagination across the flattened list works like the note-level one.
    let first_page = gallery
        .query_media(&NoteQuery::default(), 0, 2)
        .map(|page| page.items)
        .expect("first page");
    let second_page = gallery
        .query_media(&NoteQuery::default(), 2, 2)
        .map(|page| page.items)
        .expect("second page");
    assert_eq!(first_page.len(), 2);
    assert_eq!(second_page.len(), 1);
    assert_eq!(second_page[0].id, media[2].id);
    // A page that starts inside a note skips that note's earlier media and reports the total.
    let middle_page = gallery
        .query_media(&NoteQuery::default(), 1, 1)
        .expect("page starting inside a note");
    assert_eq!(middle_page.total, 3);
    assert_eq!(middle_page.items.len(), 1);
    assert_eq!(middle_page.items[0].id, media[1].id);

    fs::remove_file(&database).expect("remove index");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn date_sort_keeps_missing_values_last_and_breaks_ties_by_path() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    for (path, date) in [
        ("b.md", Some("2026-01-01")),
        ("a.md", Some("2026-01-01")),
        ("missing.md", None),
    ] {
        let frontmatter = date.map_or_else(String::new, |date| format!("created: {date}\n"));
        fs::write(
            root.join(path),
            format!("---\ntags: [source/rating/safe]\n{frontmatter}---\n# Note\n"),
        )
        .expect("write note");
    }
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("scan");
    for direction in [SortDirection::Ascending, SortDirection::Descending] {
        let paths = gallery
            .query_notes(
                &NoteQuery {
                    sort: NoteSort {
                        field: NoteSortField::Created,
                        direction,
                    },
                    ..NoteQuery::default()
                },
                0,
                10,
            )
            .map(|page| page.items)
            .expect("sort notes")
            .into_iter()
            .map(|note| note.path)
            .collect::<Vec<_>>();
        assert_eq!(paths, ["a.md", "b.md", "missing.md"]);
    }
    fs::remove_file(&database).expect("remove index");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn video_source_path_is_only_returned_for_existing_vault_video_media() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::write(root.join("clip.mp4"), b"fictional video bytes").expect("write video");
    fs::write(root.join("still.png"), b"fictional image bytes").expect("write image");
    fs::write(
        root.join("note.md"),
        "---\ntags: [source/type/video]\ncover: clip.mp4\n---\n# Fictional video\n![](still.png)\n",
    )
    .expect("write note");
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("scan");
    let media = gallery
        .query_media(&NoteQuery::default(), 0, 10)
        .map(|page| page.items)
        .expect("query media");
    assert_eq!(media.len(), 2);
    assert!(media[0].is_video);
    assert!(!media[1].is_video);

    assert_eq!(
        gallery
            .video_source_path(media[0].id)
            .expect("video path")
            .as_deref(),
        Some(
            fs::canonicalize(root.join("clip.mp4"))
                .expect("canonical")
                .as_path()
        )
    );
    assert_eq!(
        gallery
            .media_source_path(media[0].id)
            .expect("media path")
            .as_deref(),
        Some(
            fs::canonicalize(root.join("clip.mp4"))
                .expect("canonical media")
                .as_path()
        )
    );
    assert_eq!(
        gallery
            .media_source_path(media[1].id)
            .expect("image source path")
            .as_deref(),
        Some(
            fs::canonicalize(root.join("still.png"))
                .expect("canonical image")
                .as_path()
        )
    );
    assert!(
        gallery
            .video_source_path(media[1].id)
            .expect("image is not a video")
            .is_none()
    );
    assert!(
        gallery
            .media_source_path(-1)
            .expect("unknown media path")
            .is_none()
    );
    assert!(
        gallery
            .video_source_path(-1)
            .expect("unknown media path")
            .is_none()
    );
    assert!(
        gallery
            .get_thumbnail(media[0].id, 320, &root.parent().unwrap().join("cache"))
            .expect("video has no image thumbnail")
            .is_none()
    );

    drop(gallery);
    fs::remove_file(database).expect("remove index");
    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn diagnose_notes_explains_why_each_note_is_excluded() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    fs::write(
        root.join("ok.md"),
        "---\ntags: [source/rating/safe]\n---\n# Ok\n",
    )
    .expect("write kept note");
    fs::write(
        root.join("no-source-tag.md"),
        "---\ntags: [moc]\n---\n# No source tag\n",
    )
    .expect("write note without a source tag");
    fs::write(
        root.join("broken.md"),
        "---\ntags: [broken\n---\n# Broken\n",
    )
    .expect("write note with broken frontmatter");
    fs::write(root.join("no-tags.md"), "---\nurl: x\n---\n# No tags\n")
        .expect("write note without tags");

    let diagnostics = diagnose_notes(&root).expect("diagnose");
    assert_eq!(diagnostics.len(), 3);
    let by_path: BTreeMap<_, _> = diagnostics
        .iter()
        .map(|diagnostic| (diagnostic.path.as_str(), diagnostic.reason.as_str()))
        .collect();
    assert!(by_path.contains_key("no-source-tag.md"));
    assert!(by_path.contains_key("broken.md"));
    assert!(by_path.contains_key("no-tags.md"));
    assert!(!by_path.contains_key("ok.md"));

    fs::remove_dir_all(root).expect("remove vault");
}

#[test]
fn saf_limits_match_note_parser_and_accept_only_bounded_paths() {
    assert_eq!(MAX_SAF_NOTE_BYTES, gallery_parse::MAX_NOTE_BYTES);
    assert!(saf_path_within_limits(
        &"a".repeat(MAX_SAF_RELATIVE_PATH_BYTES)
    ));
    assert!(!saf_path_within_limits(
        &"a".repeat(MAX_SAF_RELATIVE_PATH_BYTES + 1)
    ));
    let max_depth_path = format!(
        "{}/note.md",
        (0..MAX_SAF_DEPTH)
            .map(|_| "folder")
            .collect::<Vec<_>>()
            .join("/")
    );
    let over_depth_path = format!("folder/{max_depth_path}");
    assert!(saf_path_within_limits(&max_depth_path));
    assert!(!saf_path_within_limits(&over_depth_path));
    assert!(!saf_path_within_limits("folder/../note.md"));
}

#[test]
fn forgetting_a_vault_removes_only_private_selection_and_index_data() {
    let vault = temp_dir();
    fs::create_dir_all(&vault).expect("create vault");
    let note = vault.join("note.md");
    fs::write(&note, "fictional note").expect("write fictional note");
    let app_data = temp_dir();
    fs::create_dir_all(&app_data).expect("create app data");
    let selected = save_selected_vault(&app_data, &vault).expect("save selection");

    for name in [
        "gallery.sqlite",
        "gallery.sqlite-journal",
        "gallery.sqlite-wal",
        "gallery.sqlite-shm",
        "index.sqlite",
        "index.sqlite-journal",
        "index.sqlite-wal",
        "index.sqlite-shm",
    ] {
        fs::write(app_data.join(name), "private index data").expect("create index file");
    }
    fs::create_dir_all(app_data.join("thumbnails/00")).expect("create thumbnail cache");
    fs::write(
        app_data.join("thumbnails/00/fictional-thumbnail.png"),
        "fictional thumbnail",
    )
    .expect("write thumbnail cache");
    fs::write(app_data.join("saf-scan-cache.json"), "{}").expect("write scan summary");
    fs::write(app_data.join("global-settings.json"), "{}").expect("write global settings");

    assert!(forget_selected_vault(&app_data, "/tmp/another-vault").is_err());
    assert_eq!(
        load_selected_vault(&app_data).expect("selection remains"),
        Some(selected.clone())
    );
    assert!(app_data.join("index.sqlite").exists());
    assert!(app_data.join("gallery.sqlite").exists());

    forget_selected_vault(&app_data, &selected).expect("forget selected vault");
    assert_eq!(
        load_selected_vault(&app_data).expect("selection cleared"),
        None
    );
    for name in [
        "gallery.sqlite",
        "gallery.sqlite-journal",
        "gallery.sqlite-wal",
        "gallery.sqlite-shm",
        "index.sqlite",
        "index.sqlite-journal",
        "index.sqlite-wal",
        "index.sqlite-shm",
        "vault-path",
        "saf-scan-cache.json",
    ] {
        assert!(!app_data.join(name).exists(), "{name} should be removed");
    }
    assert!(!app_data.join("thumbnails").exists());
    assert!(app_data.join("global-settings.json").exists());
    assert_eq!(
        fs::read_to_string(note).expect("vault note remains"),
        "fictional note"
    );
    forget_selected_vault(&app_data, &selected).expect("forget is retryable");

    fs::remove_dir_all(app_data).expect("remove app data");
    fs::remove_dir_all(vault).expect("remove fictional vault");
}

#[test]
fn saf_scans_in_memory_documents_without_copying_vault_data() {
    let app_data = temp_dir();
    fs::create_dir_all(&app_data).expect("create private data directory");
    let database = app_data.join("index.sqlite");
    let vault_uri =
        "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FNotes";
    assert_eq!(
        save_selected_vault_saf(&app_data, vault_uri).expect("save selected folder"),
        vault_uri
    );
    assert_eq!(
        load_selected_vault(&app_data).expect("load selected folder"),
        Some(vault_uri.to_owned())
    );
    let note = b"---\ntags: [source/rating/safe]\ncover: media/cover.png\n---\n# Sample\n![](media/cover.png)\n![](../../outside.png)\n## \xe9\x96\xa2\xe9\x80\xa3\n- [[Other]]\n";
    fs::write(
        app_data.join("tag-settings.json"),
        r#"{"noteStructure":{"galleryTagPrefixes":["source/"]}}"#,
    )
    .expect("write test settings");
    let mut gallery = Gallery::open_saf(vault_uri, &database).expect("open SAF index");
    let report = gallery
        .scan_saf(
            vec![SafNoteDocument {
                path: "sample.md".to_owned(),
                modified_nanos: 1_000,
                size: note.len() as i64,
                content: Some(note.to_vec()),
            }],
            vec![
                "sample.md".to_owned(),
                "media/cover.png".to_owned(),
                ".obsidian/config".to_owned(),
            ],
        )
        .expect("scan SAF documents");

    assert_eq!(report.notes_indexed, 1);
    assert_eq!(report.warnings, 0);
    let notes = gallery.query(&[], 10).expect("query SAF notes");
    assert_eq!(notes.len(), 1);
    assert_eq!(notes[0].path, "sample.md");
    let media = gallery
        .query_media(&NoteQuery::default(), 0, 10)
        .map(|page| page.items)
        .expect("query SAF media");
    assert_eq!(media.len(), 2);
    assert!(media[0].exists);
    assert!(!media[1].exists);
    assert_eq!(
        gallery
            .media_relative_path(media[0].id)
            .expect("resolve SAF media")
            .as_deref(),
        Some("media/cover.png")
    );
    let details = gallery
        .note_detail_saf(notes[0].id, note)
        .expect("parse SAF note details")
        .expect("SAF note exists");
    assert_eq!(details.title, "Sample");
    assert_eq!(details.media.len(), 2);
    assert!(!app_data.join("sample.md").exists());

    drop(gallery);
    fs::remove_dir_all(app_data).expect("remove private data directory");
}

#[test]
fn saf_rejects_invalid_tree_uris_and_unbounded_scans() {
    let app_data = temp_dir();
    fs::create_dir_all(&app_data).expect("create private data directory");
    let database = app_data.join("index.sqlite");
    assert!(Gallery::open_saf("/storage/emulated/0/Documents", &database).is_err());

    let mut gallery = Gallery::open_saf(
        "content://com.android.externalstorage.documents/tree/primary%3ADocuments",
        &database,
    )
    .expect("open SAF index");
    assert!(
        gallery
            .scan_saf(Vec::new(), vec!["x".to_owned(); MAX_SAF_DOCUMENTS + 1],)
            .is_err()
    );
    drop(gallery);
    fs::remove_dir_all(app_data).expect("remove private data directory");
}

#[test]
fn broad_and_narrow_matches_sort_the_same_way() {
    let root = temp_dir();
    fs::create_dir_all(&root).expect("create vault");
    // More notes than the direct sort-key lookups cover, so the broad pass is used.
    let notes = 300;
    for index in 0..notes {
        let created = if index % 7 == 0 {
            String::new()
        } else {
            format!(
                "created: 2026-01-01T{:02}:{:02}:00\n",
                index / 60,
                index % 60
            )
        };
        fs::write(
            root.join(format!("note-{index:03}.md")),
            format!(
                "---\ntags: [source/rating/safe{}]\n{created}cover: pixel.png\n---\n# Fictional {index}\n",
                if index % 2 == 0 { ", source/type/even" } else { "" }
            ),
        )
        .expect("write fictional note");
    }
    let database = root.parent().expect("parent").join(format!(
        "gallery-{}.sqlite",
        root.file_name().expect("name").to_string_lossy()
    ));
    let mut gallery = open_gallery(&root, &database).expect("open");
    gallery.scan().expect("scan");

    let all = gallery
        .query_notes(&NoteQuery::default(), 0, notes)
        .expect("broad query");
    assert_eq!(all.total, notes);
    let even_tag = ["source/type/even".to_owned()];
    let even = gallery
        .query_notes(
            &NoteQuery {
                include_tags: &even_tag,
                ..NoteQuery::default()
            },
            0,
            notes,
        )
        .expect("narrow query");
    assert_eq!(even.total, notes / 2);
    assert!(even.total <= 256, "narrow query should use direct lookups");
    // The narrow result keeps the broad order: newest first, undated notes last by path.
    let expected = all
        .items
        .iter()
        .filter(|note| {
            note.path
                .trim_start_matches("note-")
                .trim_end_matches(".md")
                .parse::<usize>()
                .expect("fixture index")
                % 2
                == 0
        })
        .map(|note| note.path.clone())
        .collect::<Vec<_>>();
    assert_eq!(
        even.items
            .iter()
            .map(|note| note.path.clone())
            .collect::<Vec<_>>(),
        expected
    );
    assert_eq!(all.items[0].path, "note-299.md");
    assert_eq!(all.items.last().expect("last note").path, "note-294.md");

    fs::remove_file(&database).expect("remove index");
    fs::remove_dir_all(root).expect("remove vault");
}
