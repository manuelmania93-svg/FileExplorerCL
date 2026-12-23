package com.stockfileexplorer.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stockfileexplorer.app.R

/**
 * CX-style action bar shown at the bottom while files are selected: Copy, Move and Delete
 * directly. With the default floating style, Rename and Share sit on the right edge via
 * [SelectionQuickActionsPopup]; with the classic style the bar grows a More step
 * ([onMore]) that opens them in a picker dialog. Batch rename is intentionally absent.
 *
 * Each action is an icon above its label (like the reference explorers), in an equal-width
 * slot, so even the longest German label ("Verschieben") cannot squeeze "Mehr" into a wrap.
 */
@Composable
fun SelectionActionBar(
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onMore: (() -> Unit)? = null,
) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth().testTag("selection_bar")) {
        Row(Modifier.fillMaxWidth()) {
            SelectionBarAction(
                icon = SfeIcons.ContentCopy,
                label = stringResource(R.string.copy),
                onClick = onCopy,
                modifier = Modifier.weight(1f).testTag("selection_copy"),
            )
            SelectionBarAction(
                icon = SfeIcons.DriveFileMove,
                label = stringResource(R.string.move),
                onClick = onMove,
                modifier = Modifier.weight(1f).testTag("selection_move"),
            )
            SelectionBarAction(
                icon = SfeIcons.Delete,
                label = stringResource(R.string.delete),
                onClick = onDelete,
                modifier = Modifier.weight(1f).testTag("selection_delete"),
            )
            if (onMore != null) {
                SelectionBarAction(
                    icon = SfeIcons.MoreHoriz,
                    label = stringResource(R.string.more),
                    onClick = onMore,
                    modifier = Modifier.weight(1f).testTag("selection_more"),
                )
            }
        }
    }
}

@Composable
private fun SelectionBarAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(onClick = onClick, modifier = modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Text(
                label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
