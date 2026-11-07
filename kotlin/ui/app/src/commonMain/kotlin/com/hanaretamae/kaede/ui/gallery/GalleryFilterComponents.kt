@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.hanaretamae.kaede.ui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hanaretamae.kaede.core.model.GalleryCategoryOption

@Composable
internal fun FilterOption(
    option: GalleryCategoryOption,
    label: String,
    selectedMode: String,
    color: Color,
    strings: GalleryStrings,
    onClick: () -> Unit,
) {
    val selected = selectedMode != strings.inactive
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = !option.disabled || selected,
        leadingIcon = {
            if (selected) {
                Icon(
                    imageVector = when (selectedMode) {
                        strings.includeAny -> Icons.Filled.Check
                        strings.includeAll -> Icons.Filled.DoneAll
                        strings.exclude -> Icons.Filled.Close
                        else -> Icons.Filled.Check
                    },
                    contentDescription = selectedMode,
                )
            } else {
                Box(Modifier.size(10.dp).background(color, CircleShape))
            }
        },
        label = { Text(label) },
        trailingIcon = { FilterCountBadge(strings.optionCount(option.count)) },
    )
}

@Composable
internal fun FilterCountBadge(count: String) {
    GalleryNumberBadge { Text(count) }
}

@Composable
internal fun SavedSearchDetailRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
