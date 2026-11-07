package com.hanaretamae.kaede.ui.gallery

import androidx.compose.ui.platform.ClipEntry

/** Builds a plain-text clipboard entry; each platform wraps its native clip type. */
internal expect fun plainTextClipEntry(text: String): ClipEntry
