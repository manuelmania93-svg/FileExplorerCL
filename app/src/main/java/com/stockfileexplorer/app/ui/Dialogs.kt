package com.stockfileexplorer.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.stockfileexplorer.app.R

/** The "C" button copies the name without its last extension. Folders and names without a real extension stay whole. */
internal fun nameForCopy(name: String, isFolder: Boolean): String {
    if (isFolder) return name
    val dot = name.lastIndexOf('.')
    return if (dot > 0) name.substring(0, dot) else name
}

@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun TextInputDialog(
    title: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    helperText: String? = null,
    copyable: Boolean = false,
    isFolder: Boolean = false,
    validate: (String) -> Boolean = { it.isNotBlank() }
) {
    // Cursor starts at the end of the current name, like the reference player:
    // long names show their tail (extension) instead of their head.
    var value by remember { mutableStateOf(TextFieldValue(initialValue, TextRange(initialValue.length))) }
    val focusRequester = remember { FocusRequester() }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    // Focus the field so the keyboard opens with the dialog.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(150)
        runCatching { focusRequester.requestFocus() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        // Dialogs render in their own window, outside the app root's testTagsAsResourceId
        // scope - re-enable it here so dialog tags reach UI Automator too.
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    supportingText = helperText?.let { hint -> { Text(hint) } },
                    isError = !validate(value.text),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
                if (copyable) {
                    val copyDesc = stringResource(R.string.copy_filename)
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(nameForCopy(value.text, isFolder)))
                            Toast.makeText(context, R.string.filename_copied, Toast.LENGTH_SHORT).show()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                        modifier = Modifier
                            .testTag("dialog_copy_name")
                            .defaultMinSize(minWidth = 36.dp, minHeight = 32.dp)
                            .semantics { contentDescription = copyDesc }
                    ) { Text("C") }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (validate(value.text)) onConfirm(value.text) },
                enabled = validate(value.text),
                modifier = Modifier.testTag("dialog_confirm")
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        // Dialogs render in their own window, outside the app root's testTagsAsResourceId
        // scope - re-enable it here so dialog tags reach UI Automator too.
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = androidx.compose.ui.Modifier.testTag("dialog_confirm")) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
