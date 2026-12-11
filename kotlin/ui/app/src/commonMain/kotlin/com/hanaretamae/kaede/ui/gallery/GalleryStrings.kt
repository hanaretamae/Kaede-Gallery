@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Settings
import com.hanaretamae.kaede.core.model.VirtualFilter
import com.hanaretamae.kaede.core.repository.RepositoryError

data class GalleryStrings(
    val title: String,
    val search: String,
    val notes: String,
    val media: String,
    val loading: String,
    val noItems: String,
    val retry: String,
    val reload: String,
    val reloading: String,
    val filters: String,
    val settings: String,
    val moreActions: String,
    val grid: String,
    val list: String,
    val changeVault: String,
    val forgetVault: String,
    val forgetVaultTitle: String,
    val forgetVaultMessage: String,
    val forgetVaultConfirm: String,
    val cancel: String,
    val jump: String,
    val jumpTitle: String,
    val positionInput: String,
    val invalidPosition: String,
    val jumpLoading: (Long) -> String,
    val jumpFailed: String,
    val close: String,
    val clearFilters: String,
    val searchNotes: String,
    val clearSearchText: String,
    val applySearch: String,
    val clearAllSearchAndFilters: String,
    val savedSearches: String,
    val saveSearch: String,
    val saveSearchTitle: String,
    val searchName: String,
    val noSavedSearches: String,
    val deleteSavedSearch: String,
    val viewSavedSearch: String,
    val savedSearchDetails: String,
    val editSavedSearch: String,
    val editingSavedSearch: String,
    val updateSavedSearch: String,
    val savedSearchContentMode: String,
    val savedSearchVirtualFilters: String,
    val savedSearchSort: String,
    val enabled: String,
    val disabled: String,
    val filterSearch: String,
    val fuzzySearch: String,
    val fuzzySearchTerm: String,
    val exactWordTerm: String,
    val loadingTags: String,
    val noTags: String,
    val includeAny: String,
    val includeAll: String,
    val exclude: String,
    val inactive: String,
    val created: String,
    val published: String,
    val ascending: String,
    val descending: String,
    val image: String,
    val video: String,
    val missingMedia: String,
    val counts: (Long, Long, Long) -> String,
    val error: (RepositoryError) -> String,
    val count: (Long, Long, Long) -> String,
    val totalCount: (Long) -> String,
    val optionCount: (Long) -> String,
    val scrollbarPosition: (Long, Long) -> String,
    val virtualLabel: (VirtualFilter) -> String,
)

val EnglishGalleryStrings = GalleryStrings(
    title = "Kaede Gallery",
    search = "Search notes and tags",
    notes = "Notes",
    media = "Media",
    loading = "Loading…",
    noItems = "No items found",
    retry = "Retry",
    reload = "Reload",
    reloading = "Reloading",
    filters = "Filters",
    settings = "Settings",
    moreActions = "More actions",
    grid = "Grid",
    list = "List",
    changeVault = "Change Vault",
    forgetVault = "Forget Vault",
    forgetVaultTitle = "Forget selected Vault?",
    forgetVaultMessage = "This removes its local index and thumbnails. Vault files are not changed.",
    forgetVaultConfirm = "Forget",
    cancel = "Cancel",
    jump = "Jump",
    jumpTitle = "Jump to position",
    positionInput = "Item position",
    invalidPosition = "Enter a valid item position.",
    jumpLoading = { "Loading items around position $it…" },
    jumpFailed = "The requested position could not be loaded.",
    close = "Close",
    clearFilters = "Clear filters",
    searchNotes = "Search notes",
    clearSearchText = "Clear search text",
    applySearch = "Search",
    clearAllSearchAndFilters = "Clear all",
    savedSearches = "Saved searches",
    saveSearch = "Save current search",
    saveSearchTitle = "Save search",
    searchName = "Search name",
    noSavedSearches = "No saved searches",
    deleteSavedSearch = "Delete saved search",
    viewSavedSearch = "View saved search details",
    savedSearchDetails = "Saved search details",
    editSavedSearch = "Edit saved search",
    editingSavedSearch = "Editing saved search",
    updateSavedSearch = "Update saved search",
    savedSearchContentMode = "Content mode",
    savedSearchVirtualFilters = "Content filters",
    savedSearchSort = "Sort order",
    enabled = "On",
    disabled = "Off",
    filterSearch = "Filter tags",
    fuzzySearch = "Fuzzy search",
    fuzzySearchTerm = "Fuzzy (~word)",
    exactWordTerm = "Exact word (=word)",
    loadingTags = "Loading tags…",
    noTags = "No matching tags",
    includeAny = "Include (OR)",
    includeAll = "Include (AND)",
    exclude = "Exclude",
    inactive = "Inactive",
    created = "Created",
    published = "Published",
    ascending = "Ascending",
    descending = "Descending",
    image = "Image",
    video = "Video",
    missingMedia = "Media file unavailable",
    counts = { media, memo, related -> "$media media · $memo memos · $related related" },
    error = ::englishError,
    count = { first, last, total ->
        if (last == 0L) "0 of $total items" else "$first–$last of $total items"
    },
    totalCount = { "$it items" },
    optionCount = { "$it" },
    scrollbarPosition = { position, total -> "$position / $total" },
    virtualLabel = ::englishVirtualLabel,
)

val JapaneseGalleryStrings = GalleryStrings(
    title = "Kaede Gallery",
    search = "ノート・タグを検索",
    notes = "ノート",
    media = "メディア",
    loading = "読み込み中…",
    noItems = "項目がありません",
    retry = "再試行",
    reload = "再読み込み",
    reloading = "再読み込み中",
    filters = "フィルター",
    settings = "設定",
    moreActions = "その他の操作",
    grid = "グリッド",
    list = "リスト",
    changeVault = "Vaultを変更",
    forgetVault = "Vaultの登録を解除",
    forgetVaultTitle = "選択中のVaultを登録解除しますか？",
    forgetVaultMessage = "ローカルの索引とサムネイルを削除します。Vault内のファイルは変更しません。",
    forgetVaultConfirm = "登録解除",
    cancel = "キャンセル",
    jump = "移動",
    jumpTitle = "位置を指定して移動",
    positionInput = "項目の位置",
    invalidPosition = "有効な位置を入力してください。",
    jumpLoading = { "$it 件目の周辺を読み込み中…" },
    jumpFailed = "指定位置を読み込めませんでした。",
    close = "閉じる",
    clearFilters = "フィルターを解除",
    searchNotes = "ノートを検索",
    clearSearchText = "検索文字列を消去",
    applySearch = "検索",
    clearAllSearchAndFilters = "検索とフィルターを解除",
    savedSearches = "保存した検索",
    saveSearch = "現在の検索を保存",
    saveSearchTitle = "検索を保存",
    searchName = "検索名",
    noSavedSearches = "保存した検索はありません",
    deleteSavedSearch = "保存した検索を削除",
    viewSavedSearch = "保存した検索の詳細を表示",
    savedSearchDetails = "保存した検索の詳細",
    editSavedSearch = "検索条件を編集",
    editingSavedSearch = "編集中",
    updateSavedSearch = "保存した検索を更新",
    savedSearchContentMode = "表示対象",
    savedSearchVirtualFilters = "コンテンツフィルター",
    savedSearchSort = "並び順",
    enabled = "オン",
    disabled = "オフ",
    filterSearch = "タグを検索",
    fuzzySearch = "あいまい検索",
    fuzzySearchTerm = "あいまい (~word)",
    exactWordTerm = "単語一致 (=word)",
    loadingTags = "タグを読み込み中…",
    noTags = "一致するタグがありません",
    includeAny = "いずれかを含む",
    includeAll = "すべてを含む",
    exclude = "除外",
    inactive = "未選択",
    created = "作成日",
    published = "公開日",
    ascending = "昇順",
    descending = "降順",
    image = "画像",
    video = "動画",
    missingMedia = "メディアファイルを利用できません",
    counts = { media, memo, related -> "画像 $media · メモ $memo · 関連 $related" },
    error = ::japaneseError,
    count = { first, last, total ->
        if (last == 0L) "0 / $total 件" else "$first〜$last / $total 件"
    },
    totalCount = { "$it 件" },
    optionCount = { "$it" },
    scrollbarPosition = { position, total -> "$position / $total" },
    virtualLabel = ::japaneseVirtualLabel,
)
internal fun englishError(error: RepositoryError): String = when (error) {
    RepositoryError.VAULT_UNAVAILABLE -> "Vault unavailable"
    RepositoryError.INVALID_VAULT -> "Invalid Vault"
    RepositoryError.STORAGE_UNAVAILABLE -> "Private storage unavailable"
    RepositoryError.INDEX_UNAVAILABLE -> "Index unavailable"
    RepositoryError.INVALID_REQUEST -> "Invalid request"
    RepositoryError.OPERATION_FAILED -> "Operation failed"
}

internal fun japaneseError(error: RepositoryError): String = when (error) {
    RepositoryError.VAULT_UNAVAILABLE -> "保管庫を利用できません"
    RepositoryError.INVALID_VAULT -> "保管庫が無効です"
    RepositoryError.STORAGE_UNAVAILABLE -> "アプリの保存領域を利用できません"
    RepositoryError.INDEX_UNAVAILABLE -> "索引を利用できません"
    RepositoryError.INVALID_REQUEST -> "無効なリクエストです"
    RepositoryError.OPERATION_FAILED -> "操作に失敗しました"
}

internal fun englishVirtualLabel(filter: VirtualFilter): String = when (filter) {
    VirtualFilter.MULTIPLE_MEDIA -> "Multiple media"
    VirtualFilter.HAS_MEMO -> "Has memo"
    VirtualFilter.HAS_VIDEO -> "Has video"
    VirtualFilter.HAS_RELATED -> "Has related"
}

internal fun japaneseVirtualLabel(filter: VirtualFilter): String = when (filter) {
    VirtualFilter.MULTIPLE_MEDIA -> "複数メディア"
    VirtualFilter.HAS_MEMO -> "メモあり"
    VirtualFilter.HAS_VIDEO -> "動画あり"
    VirtualFilter.HAS_RELATED -> "関連あり"
}
