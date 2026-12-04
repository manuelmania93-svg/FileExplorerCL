package com.stockfileexplorer.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.stockfileexplorer.app.R

/**
 * Floating Rename/Share card shown on the right edge while a selection is active,
 * opened by long-press, Select-all or the file menu's Select. It replaces the
 * selection bar's old "More" step, so both actions stay one tap away.
 *
 * Deliberately an in-hierarchy overlay, not a modal Popup window: taps keep passing
 * through to the list, so adding more rows to the selection by tapping works exactly
 * as before while the card floats, Back still clears the whole selection in one step,
 * and the card leaves when the selection clears or an action is chosen. (A real
 * non-focusable Popup window is also invisible to UiAutomator, which would make the
 * behavior untestable.) Callers place it with Modifier.align inside their root Box.
 */
@Composable
fun SelectionQuickActionsPopup(
    renameEnabled: Boolean,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        modifier = modifier.padding(4.dp).testTag("selection_quick_popup"),
    ) {
        Column {
            // Same readable label color as the selection bar buttons, not the yellow
            // primary: yellow-on-cream was too low contrast here.
            val actionColors = ButtonDefaults.textButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            )
            TextButton(
                onClick = onRename,
                enabled = renameEnabled,
                colors = actionColors,
                modifier = Modifier.testTag("quick_rename"),
            ) {
                Row {
                    Icon(SfeIcons.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.rename))
                }
            }
            TextButton(
                onClick = onShare,
                colors = actionColors,
                modifier = Modifier.testTag("quick_share"),
            ) {
                Row {
                    Icon(SfeIcons.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.share))
                }
            }
            TextButton(
                onClick = onDelete,
                colors = actionColors,
                modifier = Modifier.testTag("quick_delete"),
            ) {
                Row {
                    Icon(SfeIcons.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.delete))
                }
            }
        }
    }
}

/**
 * Classic-style counterpart to [SelectionQuickActionsPopup]: the same Rename/Share
 * actions behind the selection bar's More step, as a modal picker. Shown when the user
 * picks the classic bottom-bar menu style in Settings.
 */
@Composable
fun SelectionActionsDialog(
    renameEnabled: Boolean,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            ) { Text(stringResource(R.string.cancel)) }
        },
        title = { Text(stringResource(R.string.more)) },
        text = {
            Column {
                TextButton(
                    onClick = { onDismiss(); onRename() },
                    enabled = renameEnabled,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.testTag("classic_rename"),
                ) {
                    Row {
                        Icon(SfeIcons.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.rename))
                    }
                }
                TextButton(
                    onClick = { onDismiss(); onShare() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.testTag("classic_share"),
                ) {
                    Row {
                        Icon(SfeIcons.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.share))
                    }
                }
                TextButton(
                    onClick = { onDismiss(); onDelete() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.testTag("classic_delete"),
                ) {
                    Row {
                        Icon(SfeIcons.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.delete))
                    }
                }
            }
        },
    )
}
