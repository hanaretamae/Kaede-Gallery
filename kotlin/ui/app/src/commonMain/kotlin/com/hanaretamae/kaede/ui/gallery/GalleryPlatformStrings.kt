package com.hanaretamae.kaede.ui.gallery

import androidx.compose.runtime.staticCompositionLocalOf
import com.hanaretamae.kaede.core.repository.RepositoryError
import com.hanaretamae.kaede.core.settings.LanguagePreference
import com.hanaretamae.kaede.core.settings.platformSystemLanguagePreference
import com.hanaretamae.kaede.core.settings.resolve

/** User-visible messages shown by the Android and desktop platform integrations. */
data class GalleryPlatformStrings(
    val vaultUnavailable: String,
    val invalidVault: String,
    val storageUnavailable: String,
    val indexUnavailable: String,
    val invalidRequest: String,
    val operationFailed: String,
    val settingsFileUnreadable: String,
    val settingsFileUnwritable: String,
    val settingsFileTransferFailed: String,
    val settingsExportInsideVault: String,
    val folderUnreadable: String,
    val folderUnreadableAndGrantKept: String,
    val folderPermissionUnavailable: String,
    val folderPermissionUnavailableAndGrantKept: String,
    val folderAccessNotRetained: String,
    val previousMediaIndexNotCleared: String,
    val previousFolderAccessNotReleased: String,
    val temporaryFolderAccessNotReleased: String,
    val localMediaIndexNotCleared: String,
    val folderAccessNotReleased: String,
    val replaceVaultTitle: String,
    val replaceVaultMessage: String,
    val replace: String,
    val cancel: String,
    val selectVault: String,
    val noFolderSelected: String,
    val folderNotOpened: String,
    val folderPickerNotOpened: String,
    val folderPickerFailed: String,
    val folderPickerIncomplete: String,
    val folderPickerNoResponse: String,
    val folderPickerInterrupted: String,
    val pickedItemUnavailable: String,
    val showSelectedMedia: String,
    val openSelectedMedia: String,
    val noAppForMediaAction: String,
    val mediaActionUnsupported: String,
    val mediaNotOpened: String,
    val mediaNotShownInFileManager: String,
    val wallpaperNotSet: String,
    val noteNotOpened: String,
    val noteNotOpenedInObsidian: String,
    val noAppForNote: String,
    val linkNotOpened: String,
    val noAppForLink: String,
    val imageUnavailable: String,
    val videoThumbnailUnavailable: String,
    val videoLocationUnavailable: String,
    val videoUnavailable: String,
    val embeddedVideoUnsupportedPlatform: String,
    val embeddedVideoUnsupportedWindowSystem: String,
    val videoControlsNotInitialized: String,
    val videoControlsUnsupportedFilesystem: String,
    val videoControlsNotConnected: String,
    val videoControlsDisconnected: String,
    val videoPlayerNotStarted: String,
    val videoPlaybackNotStarted: String,
    val videoPlaybackFailed: String,
) {
    fun repositoryError(error: RepositoryError): String = when (error) {
        RepositoryError.VAULT_UNAVAILABLE -> vaultUnavailable
        RepositoryError.INVALID_VAULT -> invalidVault
        RepositoryError.STORAGE_UNAVAILABLE -> storageUnavailable
        RepositoryError.INDEX_UNAVAILABLE -> indexUnavailable
        RepositoryError.INVALID_REQUEST -> invalidRequest
        RepositoryError.OPERATION_FAILED -> operationFailed
    }
}

val EnglishGalleryPlatformStrings = GalleryPlatformStrings(
    vaultUnavailable = "The selected Vault is unavailable.",
    invalidVault = "The selected folder is not a valid Vault.",
    storageUnavailable = "Private application storage is unavailable.",
    indexUnavailable = "The local gallery index is unavailable.",
    invalidRequest = "The Vault request was invalid.",
    operationFailed = "The gallery operation failed.",
    settingsFileUnreadable = "The settings file could not be read.",
    settingsFileUnwritable = "The settings file could not be written.",
    settingsFileTransferFailed =
        "The settings file could not be read or written. Vault files are never changed.",
    settingsExportInsideVault = "Settings cannot be exported inside the selected Vault.",
    folderUnreadable = "The selected folder could not be read. Select it again.",
    folderUnreadableAndGrantKept =
        "The selected folder could not be read, and its access grant could not be released.",
    folderPermissionUnavailable = "The selected folder permission is unavailable. Select it again.",
    folderPermissionUnavailableAndGrantKept =
        "The selected folder permission is unavailable, and its access grant could not be released.",
    folderAccessNotRetained = "Read access to the selected folder could not be retained.",
    previousMediaIndexNotCleared = "The previous Vault's media index could not be cleared.",
    previousFolderAccessNotReleased = "The previous folder access could not be released.",
    temporaryFolderAccessNotReleased = "The temporary folder access could not be released.",
    localMediaIndexNotCleared = "The local media index could not be cleared.",
    folderAccessNotReleased = "The folder access grant could not be released.",
    replaceVaultTitle = "Replace selected Vault?",
    replaceVaultMessage =
        "This removes the previous Vault's local index and thumbnails. " +
            "Files in either Vault are never changed.",
    replace = "Replace",
    cancel = "Cancel",
    selectVault = "Select an existing Vault",
    noFolderSelected = "No folder was selected. Use Open or Select to confirm the folder.",
    folderNotOpened = "The selected folder could not be opened.",
    folderPickerNotOpened = "The folder picker could not be opened.",
    folderPickerFailed = "The system folder picker failed.",
    folderPickerIncomplete = "The system folder picker did not complete.",
    folderPickerNoResponse = "The system folder picker did not respond.",
    folderPickerInterrupted = "The system folder picker was interrupted.",
    pickedItemUnavailable = "The selected file or folder is unavailable.",
    showSelectedMedia = "Show selected media",
    openSelectedMedia = "Open selected media",
    noAppForMediaAction = "No application can handle this media action.",
    mediaActionUnsupported = "The selected media cannot be used for this action.",
    mediaNotOpened = "The selected media could not be opened.",
    mediaNotShownInFileManager = "Unable to show the selected media in the file manager.",
    wallpaperNotSet = "Unable to set the selected image as wallpaper.",
    noteNotOpened = "The selected note could not be opened.",
    noteNotOpenedInObsidian = "Unable to open the selected note in Obsidian.",
    noAppForNote = "No application can open this note.",
    linkNotOpened = "The selected link could not be opened.",
    noAppForLink = "No application can open the selected link.",
    imageUnavailable = "Image unavailable.",
    videoThumbnailUnavailable = "Video thumbnail unavailable.",
    videoLocationUnavailable = "Video location is unavailable.",
    videoUnavailable = "The selected video is unavailable.",
    embeddedVideoUnsupportedPlatform = "Embedded video playback is unavailable on this platform.",
    embeddedVideoUnsupportedWindowSystem =
        "Embedded video playback is unavailable in this window system.",
    videoControlsNotInitialized = "In-app video controls could not be initialized.",
    videoControlsUnsupportedFilesystem =
        "In-app video controls are unavailable on this filesystem.",
    videoControlsNotConnected = "In-app video controls could not connect to the player.",
    videoControlsDisconnected = "In-app video controls lost their player connection.",
    videoPlayerNotStarted = "The in-app video player could not be started.",
    videoPlaybackNotStarted = "Video playback could not be started.",
    videoPlaybackFailed = "Video playback failed.",
)

val JapaneseGalleryPlatformStrings = GalleryPlatformStrings(
    vaultUnavailable = "選択中のVaultを利用できません。",
    invalidVault = "選択したフォルダーは有効なVaultではありません。",
    storageUnavailable = "アプリの保存領域を利用できません。",
    indexUnavailable = "ローカルのギャラリー索引を利用できません。",
    invalidRequest = "Vaultへの要求が無効です。",
    operationFailed = "ギャラリーの操作に失敗しました。",
    settingsFileUnreadable = "設定ファイルを読み込めませんでした。",
    settingsFileUnwritable = "設定ファイルを書き込めませんでした。",
    settingsFileTransferFailed =
        "設定ファイルを読み込めないか、書き込めませんでした。Vault内のファイルは変更しません。",
    settingsExportInsideVault = "選択中のVault内には設定を書き出せません。",
    folderUnreadable = "選択したフォルダーを読み取れませんでした。もう一度選択してください。",
    folderUnreadableAndGrantKept =
        "選択したフォルダーを読み取れず、そのアクセス権限も解放できませんでした。",
    folderPermissionUnavailable = "選択したフォルダーの権限を利用できません。もう一度選択してください。",
    folderPermissionUnavailableAndGrantKept =
        "選択したフォルダーの権限を利用できず、そのアクセス権限も解放できませんでした。",
    folderAccessNotRetained = "選択したフォルダーの読み取り権限を保持できませんでした。",
    previousMediaIndexNotCleared = "以前のVaultのメディア索引を削除できませんでした。",
    previousFolderAccessNotReleased = "以前のフォルダーのアクセス権限を解放できませんでした。",
    temporaryFolderAccessNotReleased = "一時的なフォルダーのアクセス権限を解放できませんでした。",
    localMediaIndexNotCleared = "ローカルのメディア索引を削除できませんでした。",
    folderAccessNotReleased = "フォルダーのアクセス権限を解放できませんでした。",
    replaceVaultTitle = "選択中のVaultを置き換えますか？",
    replaceVaultMessage =
        "以前のVaultのローカル索引とサムネイルを削除します。" +
            "どちらのVault内のファイルも変更しません。",
    replace = "置き換える",
    cancel = "キャンセル",
    selectVault = "既存のVaultを選択",
    noFolderSelected = "フォルダーが選択されませんでした。「開く」または「選択」でフォルダーを確定してください。",
    folderNotOpened = "選択したフォルダーを開けませんでした。",
    folderPickerNotOpened = "フォルダー選択画面を開けませんでした。",
    folderPickerFailed = "システムのフォルダー選択画面でエラーが発生しました。",
    folderPickerIncomplete = "システムのフォルダー選択画面が完了しませんでした。",
    folderPickerNoResponse = "システムのフォルダー選択画面が応答しませんでした。",
    folderPickerInterrupted = "システムのフォルダー選択画面が中断されました。",
    pickedItemUnavailable = "選択したファイルまたはフォルダーを利用できません。",
    showSelectedMedia = "選択したメディアを表示",
    openSelectedMedia = "選択したメディアを開く",
    noAppForMediaAction = "このメディア操作に対応するアプリがありません。",
    mediaActionUnsupported = "選択したメディアはこの操作に使用できません。",
    mediaNotOpened = "選択したメディアを開けませんでした。",
    mediaNotShownInFileManager = "選択したメディアをファイルマネージャーで表示できませんでした。",
    wallpaperNotSet = "選択した画像を壁紙に設定できませんでした。",
    noteNotOpened = "選択したノートを開けませんでした。",
    noteNotOpenedInObsidian = "選択したノートをObsidianで開けませんでした。",
    noAppForNote = "このノートを開けるアプリがありません。",
    linkNotOpened = "選択したリンクを開けませんでした。",
    noAppForLink = "選択したリンクを開けるアプリがありません。",
    imageUnavailable = "画像を利用できません。",
    videoThumbnailUnavailable = "動画のサムネイルを利用できません。",
    videoLocationUnavailable = "動画の場所を利用できません。",
    videoUnavailable = "選択した動画を利用できません。",
    embeddedVideoUnsupportedPlatform = "このプラットフォームではアプリ内の動画再生を利用できません。",
    embeddedVideoUnsupportedWindowSystem = "このウィンドウシステムではアプリ内の動画再生を利用できません。",
    videoControlsNotInitialized = "アプリ内の動画操作を初期化できませんでした。",
    videoControlsUnsupportedFilesystem = "このファイルシステムではアプリ内の動画操作を利用できません。",
    videoControlsNotConnected = "アプリ内の動画操作をプレイヤーに接続できませんでした。",
    videoControlsDisconnected = "アプリ内の動画操作とプレイヤーの接続が切れました。",
    videoPlayerNotStarted = "アプリ内の動画プレイヤーを起動できませんでした。",
    videoPlaybackNotStarted = "動画の再生を開始できませんでした。",
    videoPlaybackFailed = "動画の再生に失敗しました。",
)

/** Returns the platform messages for [language], resolving [LanguagePreference.SYSTEM]. */
fun galleryPlatformStrings(
    language: LanguagePreference,
    systemLanguage: LanguagePreference = platformSystemLanguagePreference(),
): GalleryPlatformStrings =
    if (language.resolve(systemLanguage) == LanguagePreference.JAPANESE) {
        JapaneseGalleryPlatformStrings
    } else {
        EnglishGalleryPlatformStrings
    }

/** Platform messages for the current app language; provided by [KaedeGalleryApp]. */
val LocalGalleryPlatformStrings = staticCompositionLocalOf { EnglishGalleryPlatformStrings }
