package com.stockfileexplorer.app.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stockfileexplorer.app.FileActionCallbacks
import com.stockfileexplorer.app.FileActionMenu
import com.stockfileexplorer.app.FileActionPreferences
import com.stockfileexplorer.app.FileOperations
import com.stockfileexplorer.app.MenuCustomizationDialog
import com.stockfileexplorer.app.PasteBoard
import com.stockfileexplorer.app.R
import com.stockfileexplorer.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun IndexedFilesScreen(category: FileCategory?, title: String, onBack: () -> Unit, searchMode: Boolean = false, selectionMode: Boolean = false, largestFirst: Boolean = false, recentMode: Boolean = false) {
    var containingFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val thumbnailSizeSetting = rememberThumbnailSize()
    // Keep the compact Neue Dateien rows from the existing test layout.
    val thumbnailSize = if (recentMode) com.stockfileexplorer.app.ThumbnailSize.SMALL else thumbnailSizeSetting
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by FileIndex.state.collectAsState()
    var limit by remember(category) { mutableIntStateOf(200) }
    val savedSort = remember(category) { FileActionPreferences.categorySort(context, if (largestFirst) "library-large" else if (selectionMode) "library-select" else category?.name ?: "search")?.split(":") }
    var sort by rememberSaveable(category) { mutableStateOf(if (largestFirst) FileIndex.Sort.SIZE else FileIndex.Sort.entries.firstOrNull { it.name == savedSort?.getOrNull(0) } ?: FileIndex.Sort.DATE) }
    var ascending by rememberSaveable(category) { mutableStateOf(if (largestFirst) false else savedSort?.getOrNull(1)?.toBooleanStrictOrNull() ?: false) }
    var sortMenu by remember { mutableStateOf(false) }
    var recentPanelOpen by remember { mutableStateOf(false) }
    var recentFilter by rememberSaveable { mutableStateOf<FileCategory?>(null) }
    val visibleCategory = if (recentMode) recentFilter else category
    // On a filter change, discard the old scroll anchor before the new results arrive.
    // Scrolling the previous LazyColumn can retain a filtered row that occurs much
    // later in the new list, hiding its newest entries above the viewport.
    val listState = key(visibleCategory) { androidx.compose.foundation.lazy.rememberLazyListState() }
    var totalBytes by remember(visibleCategory) { mutableStateOf<Long?>(null) }
    var page by remember(visibleCategory) { mutableStateOf(FileIndex.Page(emptyList(), false)) }
    var selection by remember(category) { mutableStateOf(setOf<String>()) }
    var pickingRange by remember { mutableStateOf(false) }
    var rangeStart by remember { mutableStateOf<String?>(null) }
    // Row order captured when A was picked: a live index refresh must never move the anchor
    // under the user's finger or make the second tap resolve against a different order.
    var rangeOrder by remember { mutableStateOf<List<String>>(emptyList()) }
    var anchorAdded by remember { mutableStateOf(false) }
    // Floating Rename/Share quick actions card (replaces the bar's old "More" menu):
    // opened by long-press, Select-all or the file menu's Select; leaves with the selection.
    var quickActionsOpen by remember(category) { mutableStateOf(false) }
    var menu by remember { mutableStateOf<FileItem?>(null) }
    var rename by remember { mutableStateOf<FileItem?>(null) }
    var hideTarget by remember { mutableStateOf<FileItem?>(null) }
    var deletes by remember { mutableStateOf<List<java.io.File>>(emptyList()) }
    var properties by remember { mutableStateOf<FileItem?>(null) }
    val menuStyle = com.stockfileexplorer.app.AppSettings.selectionMenuStyle(context)
    var showMenuCustomization by remember { mutableStateOf(false) }
    var favoritePaths by remember { mutableStateOf(FileActionPreferences.favoritePaths(context)) }
    val noApp = stringResource(R.string.no_app_to_open)
    val openWithTitle = stringResource(R.string.open_with)
    fun toggle(path: String) { selection = if (path in selection) selection - path else selection + path }
    fun openQuickActions() { quickActionsOpen = true }
    fun closeQuickActions() { quickActionsOpen = false }
    fun cancelRange() {
        pickingRange = false
        rangeStart = null
        rangeOrder = emptyList()
        anchorAdded = false
    }
    // Leaving A–B before B drops the anchor again, so Cancel never leaves a stray pick behind.
    fun abortRange() {
        val anchor = rangeStart
        if (anchor != null && anchorAdded) selection = selection - anchor
        cancelRange()
    }
    fun startRange() {
        closeQuickActions()
        rangeStart = selection.singleOrNull()?.takeIf { path -> page.items.any { it.file.absolutePath == path } }
        rangeOrder = page.items.map { it.file.absolutePath }
        anchorAdded = false
        pickingRange = true
    }
    fun pickEndpoint(path: String) {
        val first = rangeStart
        if (first == null) {
            // Select A right away: the first tap has to confirm itself on the row.
            anchorAdded = path !in selection
            selection = selection + path
            rangeStart = path
            rangeOrder = page.items.map { it.file.absolutePath }
            return
        }
        val shown = page.items.map { it.file.absolutePath }
        val order = when {
            first in shown && path in shown -> shown
            first in rangeOrder && path in rangeOrder -> rangeOrder
            else -> shown
        }
        val range = pathsInInclusiveRange(order, first, path)
        if (range.isEmpty()) {
            // Both endpoints left the list: restart from this row instead of widening the selection.
            anchorAdded = path !in selection
            selection = selection + path
            rangeStart = path
            rangeOrder = shown
            return
        }
        selection = selection + range
        cancelRange()
    }
    fun filterRecents(filter: FileCategory?) {
        if (recentFilter == filter) return
        selection = emptySet()
        abortRange()
        recentFilter = filter
        limit = 200
    }
    fun selectSort(mode: FileIndex.Sort) {
        if (mode == sort) ascending = !ascending
        else { sort = mode; ascending = mode == FileIndex.Sort.NAME }
        FileActionPreferences.saveCategorySort(context, if (largestFirst) "library-large" else if (selectionMode) "library-select" else category?.name ?: "search", sort.name, ascending)
        limit = 200
    }
    // The floating card is a selection companion: it leaves when the selection clears.
    LaunchedEffect(selection.isEmpty()) { if (selection.isEmpty()) closeQuickActions() }
    val quickActionsShare: () -> Unit = {
        closeQuickActions()
        shareFiles(context, selection.map { java.io.File(it) })
    }
    val quickActionsRename: () -> Unit = {
        closeQuickActions()
        page.items.firstOrNull { it.file.absolutePath == selection.first() }?.let { rename = it }
    }
    // Query immediately when the user changes category, sort or page size. While the index is
    // still refreshing, reload at most once a second instead of on every 250 ms scan batch.
    LaunchedEffect(visibleCategory, sort, ascending, limit, query) {
        if (searchMode) {
            selection = emptySet()
            page = FileIndex.Page(emptyList(), false)
            if (query.isBlank()) return@LaunchedEffect
            kotlinx.coroutines.delay(200)
        }
        var seen = FileIndex.state.value.revision
        page = FileIndex.page(visibleCategory, limit, sort, ascending, query)
        totalBytes = FileIndex.totalSize(visibleCategory, query)
        var last = android.os.SystemClock.elapsedRealtime()
        FileIndex.state.collect { st ->
            if (st.revision == seen) return@collect
            seen = st.revision
            // Freeze the shown order while A–B is picking: a refresh would shift rows under
            // the user's finger and could resolve B against a different list than A was in.
            if (pickingRange) return@collect
            val now = android.os.SystemClock.elapsedRealtime()
            if (!st.refreshing || now - last >= 1000) {
                last = now
                page = FileIndex.page(visibleCategory, limit, sort, ascending, query)
                totalBytes = FileIndex.totalSize(visibleCategory, query)
            }
        }
    }
    BackHandler(containingFolder == null && selection.isNotEmpty()) { selection = emptySet() }
    // With nothing selected, Back leaves the screen (category list, Recents caller or the
    // analysis) instead of falling through to the system and closing the whole app.
    BackHandler(enabled = containingFolder == null && selection.isEmpty()) { onBack() }
    BackHandler(enabled = containingFolder == null && pickingRange) { abortRange() }
    val folder = containingFolder
    if (folder != null) {
        BrowserScreen(startPath = folder, onNavigateUp = { containingFolder = null })
        return
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = {
            Column {
                Text(if (selection.isEmpty() || pickingRange) title else stringResource(R.string.selected_count, selection.size),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (recentMode && selection.isEmpty()) recentFilter?.let {
                    Text(categoryLabel(it), style = MaterialTheme.typography.labelMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("recent_active_filter"))
                }
            }
        }, navigationIcon = { IconButton(onClick = {
            if (pickingRange) abortRange() else if (selection.isEmpty()) onBack() else selection = emptySet()
        }) { Icon(Icons.Filled.ArrowBack, null) } },
            actions = {
                if (!pickingRange && selection.isEmpty()) {
                    if (totalBytes != null && (!searchMode || query.isNotBlank())) Text(
                        (if (status.refreshing || status.incomplete) "≈ " else "") + FileLogic.formatSize(totalBytes!!),
                        Modifier.testTag("category_total"), style = MaterialTheme.typography.labelMedium)
                    if (recentMode) {
                        IconButton(onClick = { recentPanelOpen = true }, modifier = Modifier.testTag("recent_menu")) {
                            Icon(SfeIcons.Sort, stringResource(R.string.recent_options))
                        }
                    } else {
                        Box {
                            IconButton(onClick = { sortMenu = true }, modifier = Modifier.testTag("sort_button")) {
                                Icon(SfeIcons.Sort, stringResource(R.string.sort_by))
                            }
                            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                                Text(stringResource(R.string.sort_by), style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                                FileIndex.Sort.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(recentSortLabel(mode, sort, ascending)) },
                                        onClick = { selectSort(mode); sortMenu = false },
                                    )
                                }
                            }
                        }
                    }
                }
                if (!pickingRange && selection.isNotEmpty()) {
                    if (recentMode) {
                        val rangeLabel = stringResource(R.string.recent_range_select)
                        IconButton(onClick = { startRange() }, modifier = Modifier.testTag("recent_range_selection")
                            .semantics { contentDescription = rangeLabel }) {
                            Text("A–B", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    IconButton(onClick = { com.stockfileexplorer.app.copyPaths(context, selection.sorted()) }, modifier = Modifier.testTag("selection_copy_path")) {
                        Icon(SfeIcons.Link, stringResource(R.string.copy_path))
                    }
                    IconButton(onClick = { scope.launch {
                        val all = FileIndex.page(visibleCategory, Int.MAX_VALUE, sort, ascending, query).items.map { it.file.absolutePath }
                        selection = all.filterNot { it in selection }.toSet()
                        openQuickActions()
                    } }, modifier = Modifier.testTag("selection_invert")) {
                        val invertLabel = stringResource(R.string.invert_selection)
                        Text("↕", modifier = Modifier.semantics { contentDescription = invertLabel })
                    }
                    IconButton(onClick = {
                        scope.launch {
                            selection = FileIndex.page(visibleCategory, Int.MAX_VALUE, sort, ascending, query).items
                                .map { it.file.absolutePath }.toSet()
                            openQuickActions()
                        }
                    }, modifier = Modifier.testTag("selection_all")) { Icon(SfeIcons.CheckBox, stringResource(R.string.select_all)) }
                }
            })
        if (recentMode && recentPanelOpen) {
            // Anchor to the full width directly below the toolbar, not to the tiny icon.
            Box(Modifier.fillMaxWidth().height(0.dp)) {
                RecentOptionsOverlay(
                    activeType = recentFilter,
                    sort = sort,
                    ascending = ascending,
                    rangeAvailable = page.items.isNotEmpty(),
                    onFilter = { recentPanelOpen = false; filterRecents(it) },
                    onStartRange = { recentPanelOpen = false; startRange() },
                    onSort = { recentPanelOpen = false; selectSort(it) },
                    onDismiss = { recentPanelOpen = false },
                )
            }
        }
        if (pickingRange) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (rangeStart == null) R.string.recent_pick_first else R.string.recent_pick_last),
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).testTag("recent_range_hint"))
                TextButton(onClick = { abortRange() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
        if (searchMode) {
            OutlinedTextField(value = query, onValueChange = { query = it; limit = 200 }, singleLine = true,
                label = { Text(stringResource(R.string.search_filename)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("search_query").focusRequester(searchFocus))
            LaunchedEffect(Unit) { searchFocus.requestFocus() }
        }
        if (status.refreshing || status.incomplete) {
            Text(stringResource(if (status.refreshing) R.string.index_updating else R.string.index_incomplete),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            if (status.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (page.items.isEmpty()) {
            Text(stringResource(if (searchMode && query.isBlank()) R.string.search_prompt else if (status.refreshing || status.incomplete) R.string.index_no_results_yet else if (searchMode) R.string.search_no_results else R.string.empty_folder), Modifier.padding(16.dp))
        } else LazyColumn(Modifier.weight(1f), state = listState) {
            items(page.items.size, key = { page.items[it].file.absolutePath }) { n ->
                val item = page.items[n]
                val path = item.file.absolutePath
                val selectOrOpen: () -> Unit = {
                    when {
                        pickingRange -> pickEndpoint(path)
                        selectionMode || selection.isNotEmpty() -> toggle(path)
                        else -> openFile(context, item.file, noApp, page.items.map { it.file })
                    }
                }
                val longSelect: () -> Unit = {
                    toggle(path)
                    quickActionsOpen = selection.isNotEmpty()
                }
                Row(Modifier.fillMaxWidth().testTag("file_row_${item.name}").combinedClickable(
                    onClick = selectOrOpen,
                    onLongClick = if (pickingRange) null else longSelect,
                ).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (pickingRange || selectionMode || selection.isNotEmpty())
                        Checkbox(path in selection || (pickingRange && path == rangeStart), { selectOrOpen() },
                            modifier = Modifier.testTag("row_check_${item.name}"))
                    Box {
                        FileIcon(item, thumbnailSize.listDp)
                        if (item.file.absolutePath in favoritePaths) {
                            Icon(
                                SfeIcons.Star,
                                contentDescription = stringResource(R.string.favorite),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.TopStart).size(16.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(FileLogic.formatSize(item.size) + " • " + FileLogic.formatDate(item.lastModified), style = MaterialTheme.typography.bodySmall)
                        Text(item.file.parent ?: "", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!pickingRange) IconButton(onClick = { menu = item }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.file_actions_for, item.name)) }
                }
                HorizontalDivider()
            }
            if (page.hasMore) item {
                TextButton(onClick = { limit += 200 }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.load_more)) }
            }
        }
        if (selection.isNotEmpty() && !pickingRange) {
            // Copy/Move need the FileItems; a select-all can cover files beyond the loaded page,
            // so fall back to one full index query in that case.
            fun collectSelected(onReady: (List<FileItem>) -> Unit) {
                val loaded = page.items.filter { it.file.absolutePath in selection }
                if (loaded.size == selection.size) { onReady(loaded); return }
                scope.launch {
                    val all = FileIndex.page(visibleCategory, Int.MAX_VALUE, sort, ascending, query).items
                    onReady(all.filter { it.file.absolutePath in selection })
                }
            }
            SelectionActionBar(
                onCopy = {
                    collectSelected { chosen ->
                        PasteBoard.begin(chosen, move = false, navigateToPath = chosen.firstOrNull()?.file?.parent)
                        Toast.makeText(context, R.string.paste_hint, Toast.LENGTH_LONG).show()
                        selection = emptySet()
                    }
                },
                onMove = {
                    collectSelected { chosen ->
                        PasteBoard.begin(chosen, move = true, navigateToPath = chosen.firstOrNull()?.file?.parent)
                        Toast.makeText(context, R.string.paste_hint, Toast.LENGTH_LONG).show()
                        selection = emptySet()
                    }
                },
                onDelete = { deletes = selection.map { java.io.File(it) } },
                onMore = if (menuStyle == com.stockfileexplorer.app.SelectionMenuStyle.CLASSIC) {
                    { quickActionsOpen = true }
                } else null,
            )
        }
    }

    // The floating Rename/Share card sits on the right edge while the selection is active.
    if (selection.isNotEmpty() && quickActionsOpen && menuStyle == com.stockfileexplorer.app.SelectionMenuStyle.FLOATING) {
        SelectionQuickActionsPopup(
            renameEnabled = selection.size == 1,
            onShare = quickActionsShare,
            onRename = quickActionsRename,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
    if (selection.isNotEmpty() && quickActionsOpen && menuStyle == com.stockfileexplorer.app.SelectionMenuStyle.CLASSIC) {
        SelectionActionsDialog(
            renameEnabled = selection.size == 1,
            onShare = quickActionsShare,
            onRename = quickActionsRename,
            onDismiss = { quickActionsOpen = false },
        )
    }
    }
    menu?.let { item ->
        FileActionMenu(
            name = item.name,
            isDirectory = false,
            isFavorite = item.file.absolutePath in favoritePaths,
            isHidden = item.name.startsWith("."),
            onDismiss = { menu = null },
            callbacks = FileActionCallbacks(
                onCopyPath = { com.stockfileexplorer.app.copyPaths(context, listOf(item.file.absolutePath)) },
                onOpen = { openFile(context, item.file, noApp, page.items.map { it.file }) },
                onSaveLocation = { item.file.parent?.let { FileActionPreferences.saveShortcut(context, it) }; Toast.makeText(context, R.string.location_saved, Toast.LENGTH_SHORT).show() },
                onContainingFolder = { item.file.parent?.let { containingFolder = it } },
                onCopy = {
                    PasteBoard.begin(listOf(item), move = false, navigateToPath = item.file.parent)
                    Toast.makeText(context, R.string.paste_hint, Toast.LENGTH_LONG).show()
                },
                onMove = {
                    PasteBoard.begin(listOf(item), move = true, navigateToPath = item.file.parent)
                    Toast.makeText(context, R.string.paste_hint, Toast.LENGTH_LONG).show()
                },
                onRename = { rename = item },
                onHide = { hideTarget = item },
                onProperties = { properties = item },
                onFavorite = {
                    val nowFavorite = FileActionPreferences.toggleFavorite(context, item.file.absolutePath)
                    favoritePaths = FileActionPreferences.favoritePaths(context)
                    Toast.makeText(
                        context,
                        if (nowFavorite) R.string.favorite_added else R.string.favorite_removed,
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                onShare = { shareFiles(context, listOf(item.file)) },
                onOpenWith = { openFileWithChooser(context, item.file, openWithTitle, noApp) },
                onDelete = { deletes = listOf(item.file) },
                onSelect = {
                    selection = setOf(item.file.absolutePath)
                    openQuickActions()
                },
                onCustomize = { showMenuCustomization = true },
            ),
        )
    }
    properties?.let { item ->
        PropertiesDialog(
            name = item.name,
            path = item.file.absolutePath,
            isDirectory = false,
            sizeBytes = item.size,
            modified = item.lastModified,
            favorite = item.file.absolutePath in favoritePaths,
            onDismiss = { properties = null },
        )
    }
    if (showMenuCustomization) {
        MenuCustomizationDialog(onDismiss = { showMenuCustomization = false })
    }
    hideTarget?.let { target ->
        val hiding = !target.name.startsWith(".")
        ConfirmDialog(title = stringResource(if (hiding) R.string.hide_confirm_title else R.string.unhide_confirm_title, target.name),
            body = stringResource(if (hiding) R.string.hide_confirm_body else R.string.unhide_confirm_body, target.name),
            confirmLabel = stringResource(if (hiding) R.string.menu_hide else R.string.menu_unhide),
            onConfirm = {
                val item = target
                hideTarget = null
                scope.launch {
                    val newName = if (hiding) ".${item.name}" else item.name.removePrefix(".")
                    val ok = withContext(Dispatchers.IO) { Rename.move(item.file, newName) }
                    if (!ok) Toast.makeText(context, context.getString(if (hiding) R.string.hide_failed else R.string.unhide_failed, item.name), Toast.LENGTH_SHORT).show()
                    if (ok && hiding) FileIndex.removed(listOf(item.file))
                    FileIndex.invalidate()
                }
            }, onDismiss = { hideTarget = null })
    }
    rename?.let { item ->
        TextInputDialog(title = stringResource(R.string.rename), initialValue = item.name,
            validate = { Rename.validName(it) },
            confirmLabel = stringResource(android.R.string.ok), copyable = true, onConfirm = { name ->
                rename = null
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { Rename.move(item.file, name) }
                    if (!ok) Toast.makeText(context, R.string.rename_failed, Toast.LENGTH_SHORT).show()
                    if (ok) FileIndex.renamed(item.file, java.io.File(item.file.parentFile, name))
                    FileIndex.invalidate()
                }
            }, onDismiss = { rename = null })
    }
    if (deletes.isNotEmpty()) ConfirmDialog(title = stringResource(R.string.delete_confirm_title, deletes.size),
        body = stringResource(R.string.delete_confirm_body), confirmLabel = stringResource(R.string.delete),
        onConfirm = {
            val targets = deletes; deletes = emptyList(); selection = emptySet()
            scope.launch {
                // A row whose file already vanished is a stale index ghost: deleting it
                // succeeds by definition and drops the row, instead of failing the batch.
                val results = withContext(Dispatchers.IO) { targets.map { it to (if (it.exists()) com.stockfileexplorer.app.data.Trash.moveToTrash(it) else true) } }
                FileIndex.removed(results.filter { it.second }.map { it.first })
                val ok = results.all { it.second }
                Toast.makeText(context, if (ok) R.string.deleted_ok else R.string.delete_failed, Toast.LENGTH_SHORT).show()
                FileIndex.invalidate()
            }
        }, onDismiss = { deletes = emptyList() })
}
