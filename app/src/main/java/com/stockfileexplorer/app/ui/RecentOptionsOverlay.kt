package com.stockfileexplorer.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.stockfileexplorer.app.R
import com.stockfileexplorer.app.data.FileCategory
import com.stockfileexplorer.app.data.FileIndex

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun RecentOptionsOverlay(
    activeType: FileCategory?,
    sort: FileIndex.Sort,
    ascending: Boolean,
    rangeAvailable: Boolean,
    onFilter: (FileCategory?) -> Unit,
    onStartRange: () -> Unit,
    onSort: (FileIndex.Sort) -> Unit,
    onDismiss: () -> Unit,
) {
    var showSort by remember { mutableStateOf(false) }
    val maxHeight = (LocalConfiguration.current.screenHeightDp - 88).coerceAtLeast(160).dp
    val inset = with(LocalDensity.current) { 4.dp.roundToPx() }
    Popup(
        alignment = Alignment.TopCenter,
        offset = IntOffset(0, inset),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true, dismissOnBackPress = true, dismissOnClickOutside = true),
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 12.dp).widthIn(max = 460.dp).fillMaxWidth()
                .heightIn(max = maxHeight).semantics { testTagsAsResourceId = true }.testTag("recent_overlay"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            shadowElevation = 9.dp,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.recent_file_types), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("recent_overlay_close")) {
                        Icon(Icons.Filled.Close, stringResource(R.string.recent_close_options))
                    }
                }
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    (listOf(null) + FileCategory.entries).chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEach { type ->
                                val active = type == activeType
                                val tileShape = RoundedCornerShape(12.dp)
                                val label = if (type == null) stringResource(R.string.recent_all_types) else categoryLabel(type)
                                Surface(
                                    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    shape = tileShape,
                                    modifier = Modifier.weight(1f).heightIn(min = 70.dp).clip(tileShape)
                                        .selectable(selected = active, role = Role.RadioButton, onClick = { onFilter(type) })
                                        .testTag("recent_filter_${type?.name ?: "ALL"}"),
                                ) {
                                    Column(Modifier.padding(horizontal = 3.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center) {
                                        Icon(when (type) {
                                            null -> SfeIcons.InsertDriveFile
                                            FileCategory.OTHER -> SfeIcons.GridView
                                            else -> categoryIcon(type)
                                        }, null, modifier = Modifier.size(26.dp))
                                        Spacer(Modifier.height(5.dp))
                                        Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                TextButton(onClick = onStartRange, enabled = rangeAvailable, modifier = Modifier.testTag("recent_range_menu")) {
                    Text(stringResource(R.string.recent_range_select), fontWeight = FontWeight.SemiBold, color = if (rangeAvailable) MaterialTheme.colorScheme.onSurface else LocalContentColor.current)
                }
                TextButton(onClick = { showSort = !showSort }, modifier = Modifier.testTag("recent_sort_expand")) {
                    Icon(SfeIcons.Sort, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.sort_by) + ": " + recentSortLabel(sort, sort, ascending),
                        color = MaterialTheme.colorScheme.onSurface)
                }
                if (showSort) {
                    Row(Modifier.fillMaxWidth()) {
                        FileIndex.Sort.entries.forEach { mode ->
                            TextButton(onClick = { onSort(mode) }, modifier = Modifier.weight(1f).testTag("recent_sort_${mode.name}")) {
                                Text(recentSortLabel(mode, sort, ascending), color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun recentSortLabel(mode: FileIndex.Sort, active: FileIndex.Sort, ascending: Boolean): String {
    val name = stringResource(when (mode) {
        FileIndex.Sort.DATE -> R.string.sort_date
        FileIndex.Sort.NAME -> R.string.sort_name
        FileIndex.Sort.SIZE -> R.string.sort_size
    })
    return if (mode == active) name + (if (ascending) "  ↑" else "  ↓") else name
}
