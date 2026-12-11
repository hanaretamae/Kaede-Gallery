@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ListItemColors
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hanaretamae.kaede.core.settings.GallerySettings
import com.hanaretamae.kaede.core.settings.FontPreference
import com.hanaretamae.kaede.core.settings.LanguagePreference
import com.hanaretamae.kaede.core.settings.SettingsStateHolder
import com.hanaretamae.kaede.core.settings.ThemePreference
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import androidx.compose.foundation.background

internal fun String.toSettingsLines(): List<String> =
    lineSequence().filter(String::isNotEmpty).toList()

@Composable
internal fun SettingsEditableList(
    title: String,
    values: List<String>,
    onChange: (List<String>) -> Unit,
    strings: GallerySettingsStrings,
    isValid: (List<String>) -> Boolean,
    maxItems: Int,
) {
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var draft by remember { mutableStateOf("") }
    SettingsGroup {
        values.forEachIndexed { index, value ->
            SegmentedListItem(
                onClick = {
                    draft = value
                    editingIndex = index
                },
                shapes = ListItemDefaults.segmentedShapes(index, values.size + 1),
                colors = settingsItemColors(),
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KaedeIconButton(
                            label = "${strings.removeItem}: $value",
                            onClick = { onChange(values.filterIndexed { i, _ -> i != index }) },
                        ) {
                            Icon(Icons.Filled.Delete, "${strings.removeItem}: $value")
                        }
                        KaedeIconButton(
                            label = "${strings.editItem}: $value",
                            onClick = {
                                draft = value
                                editingIndex = index
                            },
                        ) { Icon(Icons.Filled.Edit, "${strings.editItem}: $value") }
                    }
                },
            ) { Text(value) }
        }
        SettingsActionItem(
            label = strings.addItem,
            icon = Icons.Filled.Add,
            index = values.size,
            count = values.size + 1,
            enabled = values.size < maxItems,
        ) {
            draft = ""
            editingIndex = -1
        }
    }
    editingIndex?.let { index ->
        val candidate = if (index == -1) values + draft.trim() else {
            values.mapIndexed { i, value -> if (i == index) draft.trim() else value }
        }
        val valid = draft.isNotBlank() && isValid(candidate)
        AlertDialog(
            onDismissRequest = { editingIndex = null },
            title = { Text(title) },
            text = {
                TextField(
                    value = draft,
                    onValueChange = { value ->
                        draft = value
                        val updatedCandidate = if (index == -1) values + value.trim() else {
                            values.mapIndexed { i, old -> if (i == index) value.trim() else old }
                        }
                        if (value.isNotBlank() && isValid(updatedCandidate)) {
                            onChange(updatedCandidate)
                            if (index == -1) editingIndex = values.size
                        }
                    },
                    label = { Text(title) },
                    singleLine = true,
                    isError = !valid && draft.isNotEmpty(),
                    shape = MaterialTheme.shapes.large,
                    supportingText = { if (!valid) Text(strings.invalidItem) },
                )
            },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { editingIndex = null }) { Text(strings.close) }
            },
        )
    }
}
@Composable
internal fun SettingsHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.semantics { heading() }
            .padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 8.dp),
    )
}
@Composable
internal fun SwitchCheckThumb(checked: Boolean): (@Composable () -> Unit)? =
    if (checked) {
        { Icon(Icons.Filled.Check, null, Modifier.size(SwitchDefaults.IconSize)) }
    } else {
        null
    }

@Composable
internal fun SegmentedSettingsSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    index: Int,
    count: Int,
) {
    val colors = settingsItemColors()
    SegmentedListItem(
        onClick = { onCheckedChange(!checked) },
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = colors,
        modifier = Modifier.fillMaxWidth(),
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                thumbContent = SwitchCheckThumb(checked),
            )
        },
    ) { Text(label) }
}

@Composable
internal fun SettingsSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    index: Int = 0,
    count: Int = 1,
) {
    val colors = ListItemDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceBright,
    )
    SegmentedListItem(
        onClick = { onCheckedChange(!checked) },
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = Modifier.fillMaxWidth(),
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                thumbContent = SwitchCheckThumb(checked),
            )
        },
        colors = colors,
    ) { Text(label) }
}

/** Space between independent settings groups; segmented rows inside a group use [ListItemDefaults.SegmentedGap]. */
internal val SettingsGroupSpacing = 16.dp

@Composable
internal fun AppearanceSettingsList(
    settings: GallerySettings,
    stateHolder: SettingsStateHolder,
    strings: GallerySettingsStrings,
) {
    SettingsGroup {
        val themeRows = if (settings.appearance.theme == ThemePreference.LIGHT) 2 else 3
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(0, themeRows),
            colors = settingsItemColors(),
            supportingContent = {
                ConnectedChoiceGroup(
                    options = ThemePreference.entries,
                    selected = settings.appearance.theme,
                    label = {
                        when (it) {
                            ThemePreference.SYSTEM -> strings.system
                            ThemePreference.LIGHT -> strings.light
                            ThemePreference.DARK -> strings.dark
                        }
                    },
                    onSelect = stateHolder::setTheme,
                )
            },
        ) { Text(strings.theme) }
        SegmentedSettingsSwitch(
            strings.systemColor, settings.appearance.useSystemColor,
            stateHolder::setUseSystemColor, 1, themeRows,
        )
        if (themeRows == 3) {
            SegmentedSettingsSwitch(
                strings.pureBlack, settings.appearance.pureBlack,
                stateHolder::setPureBlack, 2, themeRows,
            )
        }
    }
    Spacer(Modifier.height(SettingsGroupSpacing))
    SettingsGroup {
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(0, 1),
            colors = settingsItemColors(),
            supportingContent = {
                ConnectedChoiceGroup(
                    options = FontPreference.entries,
                    selected = settings.appearance.font,
                    label = {
                        if (it == FontPreference.SYSTEM) strings.systemFont else strings.expressiveFont
                    },
                    onSelect = stateHolder::setFont,
                )
            },
        ) { Text(strings.font) }
    }
    Spacer(Modifier.height(SettingsGroupSpacing))
    SettingsGroup {
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(0, 1),
            colors = settingsItemColors(),
            supportingContent = {
                ConnectedChoiceGroup(
                    options = LanguagePreference.entries,
                    selected = settings.appearance.language,
                    label = {
                        when (it) {
                            LanguagePreference.SYSTEM -> strings.system
                            LanguagePreference.JAPANESE -> strings.japanese
                            LanguagePreference.ENGLISH -> strings.english
                        }
                    },
                    onSelect = stateHolder::setLanguage,
                )
            },
        ) { Text(strings.language) }
    }
    Spacer(Modifier.height(SettingsGroupSpacing))
}
/** Settings rows use a container surface over the shared page background. */
@Composable
internal fun settingsItemColors(): ListItemColors =
    ListItemDefaults.segmentedColors(
        containerColor = settingsListItemColor(MaterialTheme.colorScheme),
    )

@Composable
internal fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        content = content,
    )
}

@Composable
internal fun SettingsPanel(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            content()
    }
}

@Composable
internal fun SettingsIconContainer(
    icon: ImageVector,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
        }
    }
}

internal class SettingsNavigationEntry(
    val label: String,
    val icon: ImageVector,
    val page: GallerySettingsPage,
)

/**
 * Rows that open another settings page. [selectedPage] marks the page shown in the detail pane
 * of the two-pane layout; it is null in the single-pane layout, where rows are not selectable.
 */
@Composable
internal fun SettingsNavigationGroup(
    entries: List<SettingsNavigationEntry>,
    selectedPage: GallerySettingsPage?,
    onNavigate: (GallerySettingsPage) -> Unit,
    containerColor: Color,
    contentColor: Color,
) {
    SettingsGroup {
        entries.forEachIndexed { index, entry ->
            val leading: @Composable () -> Unit = {
                SettingsIconContainer(entry.icon, containerColor, contentColor)
            }
            if (selectedPage == null) {
                SegmentedListItem(
                    onClick = { onNavigate(entry.page) },
                    shapes = ListItemDefaults.segmentedShapes(index, entries.size),
                    colors = settingsItemColors(),
                    modifier = Modifier.fillMaxWidth(),
                    leadingContent = leading,
                    trailingContent = { Icon(Icons.Filled.ChevronRight, contentDescription = null) },
                ) { Text(entry.label) }
            } else {
                SegmentedListItem(
                    selected = entry.page == selectedPage,
                    onClick = { onNavigate(entry.page) },
                    shapes = ListItemDefaults.segmentedShapes(index, entries.size),
                    colors = settingsItemColors(),
                    modifier = Modifier.fillMaxWidth(),
                    leadingContent = leading,
                ) { Text(entry.label) }
            }
        }
    }
}

/** A scrollable settings page or pane over the shared settings backdrop. */
@Composable
internal fun SettingsPageColumn(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .background(settingsListBackdropColor(MaterialTheme.colorScheme))
            .verticalScroll(scrollState).padding(16.dp),
        content = content,
    )
}

@Composable
internal fun SettingsActionItem(
    label: String,
    icon: ImageVector,
    index: Int,
    count: Int,
    enabled: Boolean = true,
    destructive: Boolean = false,
    trailingIcon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = onClick,
        enabled = enabled,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = settingsItemColors(),
        modifier = Modifier.fillMaxWidth(),
        leadingContent = {
            if (trailingIcon == Icons.Filled.ChevronRight) {
                SettingsIconContainer(icon)
            } else {
                Icon(icon, null, tint = if (destructive) colorScheme.error else colorScheme.onSurfaceVariant)
            }
        },
        trailingContent = trailingIcon?.let { { Icon(it, contentDescription = null) } },
    ) {
        Text(label, color = if (destructive) colorScheme.error else Color.Unspecified)
    }
}

@Composable
internal fun SettingsNumberItem(
    label: String,
    value: Int,
    isValid: (Int) -> Boolean,
    onSave: (Int) -> Unit,
    saveScope: CoroutineScope,
    enabled: Boolean,
    index: Int,
    count: Int,
) {
    var draft by remember(value) { mutableStateOf(value.toString()) }
    var saveJob by remember { mutableStateOf<Job?>(null) }
    val parsed = draft.toIntOrNull()
    val valid = parsed != null && isValid(parsed)
    LaunchedEffect(draft, value, enabled) {
        saveJob?.cancel()
        if (enabled && valid && parsed != value) {
            saveJob = saveScope.launch {
                delay(400)
                onSave(parsed)
            }
        }
    }
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = settingsItemColors(),
        modifier = Modifier.fillMaxWidth(),
        trailingContent = {
            TextField(
                value = draft,
                onValueChange = { text ->
                    if (text.length <= 3 && text.all { it in '0'..'9' }) draft = text
                },
                singleLine = true,
                isError = draft.isNotEmpty() && !valid,
                shape = MaterialTheme.shapes.large,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { if (enabled && valid) onSave(parsed) },
                ),
                modifier = Modifier.width(88.dp),
            )
        },
    ) { Text(label) }
}
