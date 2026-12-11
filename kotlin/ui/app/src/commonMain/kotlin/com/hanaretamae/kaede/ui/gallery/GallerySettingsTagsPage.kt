@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package com.hanaretamae.kaede.ui.gallery
import androidx.compose.material3.ButtonDefaults
import kotlinx.coroutines.CoroutineScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.SegmentedListItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.hanaretamae.kaede.core.settings.GallerySettings
import com.hanaretamae.kaede.core.settings.GalleryTagColorCodec
import com.hanaretamae.kaede.core.settings.GalleryTagDisplayPrefixesCodec
import com.hanaretamae.kaede.core.settings.GalleryTagPrefixesCodec
import com.hanaretamae.kaede.core.settings.GalleryTagColorRule
import com.hanaretamae.kaede.core.settings.GalleryTagCategoryCodec
import com.hanaretamae.kaede.core.settings.GalleryTagCategoryRule
import com.hanaretamae.kaede.core.settings.LanguagePreference
import com.hanaretamae.kaede.core.settings.SettingsStateHolder
import com.hanaretamae.kaede.core.settings.platformSystemLanguagePreference
import com.hanaretamae.kaede.core.settings.resolve
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job

/** Pending saves and validation errors shared with the page-reset confirmation. */
internal class TagSettingsEdits {
    var galleryTagPrefixesSaveJob: Job? = null
    var tagDisplayPrefixesSaveJob: Job? = null
    var tagColorRulesSaveJob: Job? = null
    var tagCategorySettingsSaveJob: Job? = null
    var galleryTagPrefixesError by mutableStateOf(false)
    var tagDisplayPrefixesError by mutableStateOf(false)
    var tagCategoriesError by mutableStateOf(false)

    /** Cancels debounced saves and clears errors before the page settings are reset. */
    fun discard() {
        galleryTagPrefixesSaveJob?.cancel()
        tagDisplayPrefixesSaveJob?.cancel()
        tagColorRulesSaveJob?.cancel()
        tagCategorySettingsSaveJob?.cancel()
        galleryTagPrefixesError = false
        tagDisplayPrefixesError = false
        tagCategoriesError = false
    }
}

/** Gallery eligibility, tag display, tag color, and tag category settings. */
@Composable
internal fun ColumnScope.TagSettingsPage(
    settings: GallerySettings,
    saving: Boolean,
    stateHolder: SettingsStateHolder,
    strings: GallerySettingsStrings,
    scope: CoroutineScope,
    edits: TagSettingsEdits,
    onReset: () -> Unit,
) {
    var galleryTagPrefixesDraft by remember(settings.galleryTagPrefixes) {
        mutableStateOf(settings.galleryTagPrefixes.joinToString("\n"))
    }
    var includedTagPrefixesDraft by remember(settings.includedTagPrefixes) {
        mutableStateOf(settings.includedTagPrefixes.joinToString("\n"))
    }
    var hiddenTagPrefixesDraft by remember(settings.hiddenTagPrefixes) {
        mutableStateOf(settings.hiddenTagPrefixes.joinToString("\n"))
    }
    val galleryTagPrefixes = galleryTagPrefixesDraft
        .lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
    LaunchedEffect(galleryTagPrefixes, settings.galleryTagPrefixes) {
        edits.galleryTagPrefixesSaveJob?.cancel()
        if (GalleryTagPrefixesCodec.isValid(galleryTagPrefixes) &&
            galleryTagPrefixes != settings.galleryTagPrefixes
        ) {
            edits.galleryTagPrefixesSaveJob = scope.launch {
                delay(450)
                stateHolder.saveGalleryTagPrefixes(galleryTagPrefixes)
            }
        }
    }
    SettingsPanel(strings.galleryEligibility) {
    SettingsEditableList(
        title = strings.galleryTagPrefixes,
        values = galleryTagPrefixesDraft.toSettingsLines(),
        onChange = {
            galleryTagPrefixesDraft = it.joinToString("\n")
            edits.galleryTagPrefixesError = false
        },
        strings = strings,
        isValid = { GalleryTagPrefixesCodec.isValid(it) },
        maxItems = GalleryTagPrefixesCodec.MAX_PREFIXES,
    )
    if (edits.galleryTagPrefixesError) {
        Text(
            strings.invalidGalleryTagPrefixes,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    }
    SettingsPanel(strings.tagDisplayRules) {
    SettingsEditableList(
        title = strings.includedTagPrefixes,
        values = includedTagPrefixesDraft.toSettingsLines(),
        onChange = {
            includedTagPrefixesDraft = it.joinToString("\n")
            edits.tagDisplayPrefixesError = false
        },
        strings = strings,
        isValid = GalleryTagDisplayPrefixesCodec::isValid,
        maxItems = GalleryTagPrefixesCodec.MAX_PREFIXES,
    )
    }
    SettingsPanel(strings.hiddenTagPrefixes) {
    SettingsEditableList(
        title = strings.hiddenTagPrefixes,
        values = hiddenTagPrefixesDraft.toSettingsLines(),
        onChange = {
            hiddenTagPrefixesDraft = it.joinToString("\n")
            edits.tagDisplayPrefixesError = false
        },
        strings = strings,
        isValid = GalleryTagDisplayPrefixesCodec::isValid,
        maxItems = GalleryTagPrefixesCodec.MAX_PREFIXES,
    )
    }
    if (edits.tagDisplayPrefixesError) {
        Text(
            strings.invalidTagDisplayPrefixes,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    val includedTagPrefixes = includedTagPrefixesDraft
        .lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
    val hiddenTagPrefixes = hiddenTagPrefixesDraft
        .lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
    val tagDisplayPrefixesValid =
        GalleryTagDisplayPrefixesCodec.isValid(includedTagPrefixes) &&
            GalleryTagDisplayPrefixesCodec.isValid(hiddenTagPrefixes)
    LaunchedEffect(
        includedTagPrefixes,
        hiddenTagPrefixes,
        settings.includedTagPrefixes,
        settings.hiddenTagPrefixes,
    ) {
        edits.tagDisplayPrefixesSaveJob?.cancel()
        if (tagDisplayPrefixesValid &&
            (includedTagPrefixes != settings.includedTagPrefixes ||
                hiddenTagPrefixes != settings.hiddenTagPrefixes)
        ) {
            edits.tagDisplayPrefixesSaveJob = scope.launch {
                delay(450)
                stateHolder.saveTagDisplayPrefixes(includedTagPrefixes, hiddenTagPrefixes)
            }
        }
    }
    SettingsPanel(strings.tagColors) {
    val (currentTagColorRules, storedTagColorRulesValid) =
        remember(settings.tagSettingsJson) {
            try {
                GalleryTagColorCodec.decodeRules(settings.tagSettingsJson)
                    .let { it to true }
            } catch (_: IllegalArgumentException) {
                emptyList<GalleryTagColorRule>() to false
            }
        }
    var tagColorRulesDraft by remember(settings.tagSettingsJson) {
        mutableStateOf(currentTagColorRules)
    }
    var editingTagColor by remember { mutableStateOf<Int?>(null) }
    var tagColorName by remember { mutableStateOf("") }
    var tagColorValue by remember { mutableStateOf("#5D5BEC") }
    LaunchedEffect(tagColorRulesDraft, currentTagColorRules) {
        edits.tagColorRulesSaveJob?.cancel()
        if (storedTagColorRulesValid &&
            GalleryTagColorCodec.isValid(tagColorRulesDraft) &&
            tagColorRulesDraft != currentTagColorRules
        ) {
            edits.tagColorRulesSaveJob = scope.launch {
                delay(450)
                stateHolder.saveTagColorRules(tagColorRulesDraft)
            }
        }
    }
    SettingsGroup {
        tagColorRulesDraft.forEachIndexed { index, rule ->
            val editRule = {
                tagColorName = rule.prefix
                tagColorValue =
                    "#${rule.color.toUInt().toString(16).takeLast(6).uppercase()}"
                editingTagColor = index
            }
            SegmentedListItem(
                onClick = editRule,
                shapes = ListItemDefaults.segmentedShapes(
                    index,
                    tagColorRulesDraft.size + 1,
                ),
                colors = settingsItemColors(),
                modifier = Modifier.testTag("TagColorRule_$index"),
                leadingContent = {
                    Surface(
                        modifier = Modifier.size(32.dp),
                        shape = CircleShape,
                        color = Color(rule.color),
                    ) {}
                },
                supportingContent = {
                    Text("#${rule.color.toUInt().toString(16).takeLast(6).uppercase()}")
                },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KaedeIconButton(
                            label = "${strings.removeItem}: ${rule.prefix}",
                            onClick = {
                                tagColorRulesDraft = tagColorRulesDraft.filterIndexed { i, _ ->
                                    i != index
                                }
                            },
                        ) { Icon(Icons.Filled.Delete, "${strings.removeItem}: ${rule.prefix}")                                     }
                        KaedeIconButton(
                            label = "${strings.editItem}: ${rule.prefix}",
                            onClick = editRule,
                        ) { Icon(Icons.Filled.Edit, "${strings.editItem}: ${rule.prefix}") }
                    }
                },
            ) { Text(rule.prefix) }
        }
        SettingsActionItem(
            label = strings.addItem,
            icon = Icons.Filled.Add,
            index = tagColorRulesDraft.size,
            count = tagColorRulesDraft.size + 1,
            enabled = tagColorRulesDraft.size < GalleryTagColorCodec.MAX_RULES,
        ) {
            tagColorName = ""
            tagColorValue = "#5D5BEC"
            editingTagColor = -1
        }
    }
    if (!storedTagColorRulesValid || !GalleryTagColorCodec.isValid(tagColorRulesDraft)) {
        Text(
            strings.invalidTagColors,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    editingTagColor?.let { index ->
        fun updateRules(name: String, colorValue: String) {
            if (!Regex("#[0-9a-fA-F]{6}").matches(colorValue)) return
            val color = colorValue.removePrefix("#").toIntOrNull(16) ?: return
            val rule = GalleryTagColorRule(name.trim(), color or 0xff000000.toInt())
            val updated = if (index == -1) tagColorRulesDraft + rule else {
                tagColorRulesDraft.mapIndexed { i, old -> if (i == index) rule else old }
            }
            if (GalleryTagColorCodec.isValid(updated)) tagColorRulesDraft = updated
        }
        val parsedColor = tagColorValue.takeIf {
            Regex("#[0-9a-fA-F]{6}").matches(it)
        }?.removePrefix("#")?.toIntOrNull(16)
        val candidateRule = parsedColor?.let {
            GalleryTagColorRule(tagColorName.trim(), it or 0xff000000.toInt())
        }
        val candidate = candidateRule?.let { rule ->
            if (index == -1) tagColorRulesDraft + rule else {
                tagColorRulesDraft.mapIndexed { i, old -> if (i == index) rule else old }
            }
        }
        val valid = candidate != null && GalleryTagColorCodec.isValid(candidate)
        AlertDialog(
            onDismissRequest = { editingTagColor = null },
            title = { Text(strings.tagColors) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextField(
                        value = tagColorName,
                        onValueChange = {
                            tagColorName = it
                            updateRules(it, tagColorValue)
                        },
                        label = { Text(strings.tagName) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                    )
                    TextField(
                        value = tagColorValue,
                        onValueChange = {
                            tagColorValue = it
                            updateRules(tagColorName, it)
                        },
                        label = { Text(strings.tagColor) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                        leadingIcon = {
                            candidateRule?.let {
                                Surface(
                                    modifier = Modifier.size(24.dp),
                                    shape = CircleShape,
                                    color = Color(it.color),
                                ) {}
                            }
                        },
                    )
                    Text(strings.chooseTagColor, style = MaterialTheme.typography.labelMedium)
                    ExpressiveColorPicker(
                        color = candidateRule?.let { Color(it.color) } ?: Color(0xff5d5bec),
                        label = strings.chooseTagColor,
                        onColorChanged = { color ->
                            val hex = "#${color.toArgb().toUInt().toString(16).takeLast(6).uppercase()}"
                            tagColorValue = hex
                            updateRules(tagColorName, hex)
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    if (!valid) Text(strings.invalidTagColors, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        if (candidate != null) tagColorRulesDraft = candidate
                        editingTagColor = null
                    },
                ) { Text(strings.close) }
            },
        )
    }
    }

    SettingsPanel(strings.tagCategories) {
    val japaneseDefaults =
        settings.appearance.language.resolve(platformSystemLanguagePreference()) ==
            LanguagePreference.JAPANESE
    val (storedCategorySettings, storedCategorySettingsValid) =
        remember(settings.tagSettingsJson, japaneseDefaults) {
            try {
                GalleryTagCategoryCodec.decodeSettings(
                    settings.tagSettingsJson,
                    japaneseDefaults,
                ).let { it to true }
            } catch (_: IllegalArgumentException) {
                GalleryTagCategoryCodec.decodeSettings(null, japaneseDefaults) to false
            }
        }
    var categoryDraft by remember(
        settings.tagSettingsJson,
        japaneseDefaults,
    ) {
        mutableStateOf(storedCategorySettings)
    }
    var editingCategory by remember { mutableStateOf<Int?>(null) }
    var categoryRule by remember { mutableStateOf(GalleryTagCategoryRule("", "")) }
    LaunchedEffect(categoryDraft, storedCategorySettings) {
        edits.tagCategorySettingsSaveJob?.cancel()
        if (storedCategorySettingsValid &&
            GalleryTagCategoryCodec.isValid(categoryDraft) &&
            categoryDraft != storedCategorySettings
        ) {
            edits.tagCategorySettingsSaveJob = scope.launch {
                delay(450)
                stateHolder.saveTagCategorySettings(categoryDraft)
            }
        }
    }
    SettingsGroup {
    categoryDraft.categories.forEachIndexed { index, rule ->
        SegmentedListItem(
            onClick = {
                categoryRule = rule
                editingCategory = index
            },
            shapes = ListItemDefaults.segmentedShapes(index, categoryDraft.categories.size + 1),
            colors = settingsItemColors(),
            supportingContent = { Text(rule.path) },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KaedeIconButton(
                        label = "${strings.removeItem}: ${rule.name}",
                        onClick = {
                            categoryDraft = categoryDraft.copy(
                                categories = categoryDraft.categories.filterIndexed { i, _ ->
                                    i != index
                                },
                            )
                            edits.tagCategoriesError = false
                        },
                    ) { Icon(Icons.Filled.Delete, "${strings.removeItem}: ${rule.name}") }
                    KaedeIconButton(
                        label = "${strings.editItem}: ${rule.name}",
                        onClick = {
                            categoryRule = rule
                            editingCategory = index
                        },
                    ) { Icon(Icons.Filled.Edit, "${strings.editItem}: ${rule.name}") }
                }
            },
        ) { Text(rule.name) }
    }
    SettingsActionItem(
        label = strings.addItem,
        icon = Icons.Filled.Add,
        index = categoryDraft.categories.size,
        count = categoryDraft.categories.size + 1,
        onClick = {
            categoryRule = GalleryTagCategoryRule(
                name = "${strings.categoryName} ${categoryDraft.categories.size + 1}",
                path = "",
            )
            editingCategory = -1
        },
        enabled = categoryDraft.categories.size < GalleryTagCategoryCodec.MAX_CATEGORIES,
    )
    }
    editingCategory?.let { index ->
        fun updateCategoryRule(updatedRule: GalleryTagCategoryRule) {
            categoryRule = updatedRule
            val updated = categoryDraft.copy(
                categories = if (index == -1) {
                    categoryDraft.categories + updatedRule
                } else {
                    categoryDraft.categories.mapIndexed { i, rule ->
                        if (i == index) updatedRule else rule
                    }
                },
            )
            if (GalleryTagCategoryCodec.isValid(updated)) categoryDraft = updated
        }
        val candidate = categoryDraft.copy(
            categories = if (index == -1) categoryDraft.categories + categoryRule else {
                categoryDraft.categories.mapIndexed { i, rule -> if (i == index) categoryRule else rule }
            },
        )
        val valid = GalleryTagCategoryCodec.isValid(candidate)
        AlertDialog(
            onDismissRequest = { editingCategory = null },
            title = { Text(strings.tagCategories) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(
                        value = categoryRule.name,
                        onValueChange = {
                            updateCategoryRule(categoryRule.copy(name = it))
                        },
                        label = { Text(strings.categoryName) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                    )
                    TextField(
                        value = categoryRule.path,
                        onValueChange = {
                            updateCategoryRule(categoryRule.copy(path = it))
                        },
                        label = { Text(strings.categoryPath) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                    )
                    SettingsSwitch(
                        strings.splitDeep, categoryRule.splitDeep,
                        { updateCategoryRule(categoryRule.copy(splitDeep = it)) },
                    )
                    if (!valid) Text(strings.invalidTagCategories, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    enabled = valid,
                    onClick = {
                        categoryDraft = candidate
                        editingCategory = null
                        edits.tagCategoriesError = false
                    },
                ) { Text(strings.close) }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { editingCategory = null }) { Text(strings.close) }
            },
        )
    }
    SettingsPanel(strings.otherCategory) {
    SettingsGroup {
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(0, 3),
        colors = settingsItemColors(),
    ) {
    TextField(
        value = categoryDraft.other.name,
        onValueChange = { value ->
            categoryDraft = categoryDraft.copy(
                other = categoryDraft.other.copy(name = value),
            )
            edits.tagCategoriesError = false
        },
        label = { Text(strings.otherCategoryName) },
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    )
    }
    SettingsSwitch(
        label = strings.otherCategoryEnabled,
        index = 1,
        count = 3,
        checked = categoryDraft.other.enabled,
        onCheckedChange = { enabled ->
            categoryDraft = categoryDraft.copy(
                other = categoryDraft.other.copy(enabled = enabled),
            )
        },
    )
    SettingsSwitch(
        label = strings.splitDeep,
        index = 2,
        count = 3,
        checked = categoryDraft.other.splitDeep,
        onCheckedChange = { enabled ->
            categoryDraft = categoryDraft.copy(
                other = categoryDraft.other.copy(splitDeep = enabled),
            )
        },
    )
    }
    }
    val categorySettingsValid = GalleryTagCategoryCodec.isValid(categoryDraft)
    if (!storedCategorySettingsValid || edits.tagCategoriesError || !categorySettingsValid) {
        Text(
            strings.invalidTagCategories,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    }
    SettingsGroup {
        SettingsActionItem(
            label = strings.reset,
            icon = Icons.Filled.RestartAlt,
            index = 0,
            count = 1,
            enabled = !saving,
            destructive = true,
        ) { onReset() }
    }
}
