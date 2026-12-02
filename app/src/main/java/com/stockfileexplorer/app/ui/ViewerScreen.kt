package com.stockfileexplorer.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.ViewGroup
import android.view.KeyEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.stockfileexplorer.app.R
import com.stockfileexplorer.app.ViewerActivity
import com.stockfileexplorer.app.data.Archives
import com.stockfileexplorer.app.data.FileLogic
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ViewerScreen(initialFiles: List<File>, startIndex: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val files = remember { mutableStateListOf<File>().apply { addAll(initialFiles) } }
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, (files.size - 1).coerceAtLeast(0))) { files.size }
    var zoomed by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var cropActive by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<File?>(null) }
    val scope = rememberCoroutineScope()
    val current = files.getOrNull(pager.currentPage)
    // A file opened from another app is a temporary copy in our cache: viewing and sharing only, so no
    // action here can look like it changes or deletes the original.
    val incomingDir = remember { File(context.cacheDir, "incoming").absolutePath + "/" }
    val viewOnly = current != null && current.absolutePath.startsWith(incomingDir)
    // Video pages replace the shared chrome with the player's own black full-screen UI.
    val currentIsVideo = current != null && ViewerActivity.kind(current) == "video"
    var videoLocked by remember { mutableStateOf(false) }
    // One tap on a picture hides every bar (app chrome and system bars) so only the
    // picture shows; another tap brings them back.
    var chromeVisible by remember { mutableStateOf(true) }
    val viewerActivity = context as? android.app.Activity
    LaunchedEffect(chromeVisible, currentIsVideo) {
        val window = viewerActivity?.window ?: return@LaunchedEffect
        val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        if (!chromeVisible && !currentIsVideo) {
            controller.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        } else controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(Unit) {
        onDispose {
            viewerActivity?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView).show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
        }
    }
    Scaffold(
        containerColor = if (currentIsVideo) Color.Black else MaterialTheme.colorScheme.background,
        topBar = {
        if (!currentIsVideo && chromeVisible) TopAppBar(
            title = {
                Column {
                    if (files.size > 1) Text(stringResource(R.string.viewer_count, pager.currentPage + 1, files.size), style = MaterialTheme.typography.labelMedium)
                    Text(current?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (viewOnly) Text(stringResource(R.string.incoming_view_only), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            navigationIcon = { TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface), onClick = onBack) { Text(stringResource(R.string.viewer_back)) } })
    }, bottomBar = {
        if (!currentIsVideo && chromeVisible && current != null) Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 4.dp)) {
            ViewerAction(Icons.Filled.Share, stringResource(R.string.share), Modifier.weight(1f)) { shareFiles(context, listOf(current)) }
            if (!viewOnly) ViewerAction(Icons.Filled.Delete, stringResource(R.string.delete), Modifier.weight(1f)) { confirmDelete = true }
            ViewerAction(Icons.Filled.Info, stringResource(R.string.viewer_info), Modifier.weight(1f)) { showInfo = true }
            Box(Modifier.weight(1f)) {
                ViewerAction(Icons.Filled.MoreVert, stringResource(R.string.viewer_more), Modifier.fillMaxWidth()) { moreMenu = true }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                    if (!viewOnly && ViewerActivity.kind(current) == "image") DropdownMenuItem(
                        text = { Text(stringResource(R.string.viewer_crop)) },
                        onClick = { moreMenu = false; cropActive = true })
                    if (!viewOnly) DropdownMenuItem(
                        text = { Text(stringResource(R.string.rename)) },
                        onClick = { moreMenu = false; renameTarget = current })
                    DropdownMenuItem(text = { Text(stringResource(R.string.open_with)) }, onClick = {
                        moreMenu = false
                        openFileWithChooser(context, current, context.getString(R.string.open_with), context.getString(R.string.no_app_to_open))
                    })
                }
            }
        }
    }) { padding ->
        HorizontalPager(pager, Modifier.fillMaxSize().padding(padding), userScrollEnabled = !zoomed && !videoLocked, key = { files.getOrNull(it)?.path ?: it }) { index ->
            val file = files.getOrNull(index)
            if (file != null) Column(Modifier.fillMaxSize()) {
                when (ViewerActivity.kind(file)) {
                    "image" -> PictureViewer(file,
                        cropActive = cropActive && index == pager.currentPage,
                        onCropActiveChange = { cropActive = it },
                        chromeVisible = chromeVisible,
                        onToggleChrome = { chromeVisible = !chromeVisible },
                        onZoomed = { if (index == pager.currentPage) zoomed = it })
                    "pdf" -> PdfViewer(file)
                    // Only the settled page owns a player, so swiping never leaves two videos playing.
                    "video" -> if (index == pager.settledPage) VideoViewer(
                        file,
                        pageIndex = index,
                        pageCount = files.size,
                        onPage = { target -> scope.launch { pager.animateScrollToPage(target) } },
                        viewOnly = viewOnly,
                        locked = videoLocked,
                        onLockedChange = { videoLocked = it },
                        onZoomed = { if (index == pager.settledPage) zoomed = it },
                        onBack = onBack,
                        onShare = { shareFiles(context, listOf(it)) },
                        onDelete = { confirmDelete = true },
                        onInfo = { showInfo = true },
                        onRename = { renameTarget = it },
                        onOpenWith = { openFileWithChooser(context, it, context.getString(R.string.open_with), context.getString(R.string.no_app_to_open)) },
                    )
                    "archive" -> ArchiveViewer(file)
                    "text" -> TextViewer(file)
                }
            }
        }
    }
    LaunchedEffect(pager.currentPage) { zoomed = false; cropActive = false }
    if (showInfo && current != null) PropertiesDialog(
        name = current.name, path = current.absolutePath, isDirectory = false,
        sizeBytes = current.length(), modified = current.lastModified(), favorite = false,
        onDismiss = { showInfo = false })
    if (confirmDelete && current != null) ConfirmDialog(
        title = stringResource(R.string.delete_confirm_title, 1),
        body = stringResource(R.string.delete_confirm_body),
        confirmLabel = stringResource(R.string.delete),
        onConfirm = {
            confirmDelete = false
            val target = current
            scope.launch {
                // A file that already vanished behind the app counts as deleted, so a
                // stale ghost closes out instead of toasting a failure.
                val ok = withContext(Dispatchers.IO) { !target.exists() || com.stockfileexplorer.app.data.Trash.moveToTrash(target) }
                if (ok) {
                    com.stockfileexplorer.app.data.FileIndex.removed(listOf(target))
                    com.stockfileexplorer.app.data.FileIndex.invalidate()
                    files.remove(target)
                    android.widget.Toast.makeText(context, R.string.deleted_ok, android.widget.Toast.LENGTH_SHORT).show()
                    if (files.isEmpty()) onBack()
                } else android.widget.Toast.makeText(context, R.string.delete_failed, android.widget.Toast.LENGTH_SHORT).show()
            }
        },
        onDismiss = { confirmDelete = false })
    renameTarget?.let { target ->
        TextInputDialog(
            title = stringResource(R.string.rename),
            initialValue = target.name,
            validate = { com.stockfileexplorer.app.data.Rename.validName(it) },
            confirmLabel = stringResource(android.R.string.ok),
            copyable = true,
            isFolder = target.isDirectory,
            onConfirm = { newName ->
                renameTarget = null
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { com.stockfileexplorer.app.data.Rename.move(target, newName) }
                    if (ok) {
                        val renamed = File(target.parentFile, newName)
                        com.stockfileexplorer.app.data.FileIndex.renamed(target, renamed)
                        com.stockfileexplorer.app.data.FileIndex.invalidate()
                        val at = files.indexOf(target)
                        if (at >= 0) files[at] = renamed
                    } else {
                        android.widget.Toast.makeText(context, R.string.rename_failed, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { renameTarget = null })
    }
}

@Composable
private fun ViewerAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, modifier = Modifier.size(24.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun ViewerError(detail: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.viewer_cannot_open), style = MaterialTheme.typography.titleMedium)
        Text(detail, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ZoomImage(bitmap: Bitmap, description: String, rotation: Float = 0f, modifier: Modifier, onZoomed: (Boolean) -> Unit = {}, onTap: () -> Unit = {}) {
    var zoom by remember(bitmap) { mutableFloatStateOf(1f) }
    var x by remember(bitmap) { mutableFloatStateOf(0f) }
    var y by remember(bitmap) { mutableFloatStateOf(0f) }
    Box(modifier.clipToBounds().background(Color(0xFFF3F1EA)), contentAlignment = Alignment.Center) {
        Image(bitmap.asImageBitmap(), description, modifier = Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onTap() } }
            .pointerInput(bitmap) {
                // One finger on an unzoomed picture is left alone so the pager can swipe; pinch or a zoomed pan is ours.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2 || zoom > 1f) {
                            val scale = event.calculateZoom()
                            val pan = event.calculatePan()
                            zoom = (zoom * scale).coerceIn(1f, 6f)
                            x = if (zoom == 1f) 0f else (x + pan.x).coerceIn(-size.width * (zoom - 1), size.width * (zoom - 1))
                            y = if (zoom == 1f) 0f else (y + pan.y).coerceIn(-size.height * (zoom - 1), size.height * (zoom - 1))
                            onZoomed(zoom > 1f)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }.graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = x; translationY = y; rotationZ = rotation })
    }
}

@Composable
private fun PictureViewer(file: File, cropActive: Boolean = false, onCropActiveChange: (Boolean) -> Unit = {}, chromeVisible: Boolean = true, onToggleChrome: () -> Unit = {}, onZoomed: (Boolean) -> Unit = {}) {
    var bitmap by remember(file.path) { mutableStateOf<Bitmap?>(null) }
    var error by remember(file.path) { mutableStateOf<String?>(null) }
    var rotation by remember { mutableFloatStateOf(0f) }
    val decodeError = stringResource(R.string.viewer_image_error)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(file.path) {
        try {
            bitmap = withContext(Dispatchers.IO) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val scale = min(1.0, 2048.0 / maxOf(info.size.width, info.size.height))
                    decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                }
            }
        } catch (e: Exception) { error = decodeError }
    }
    if (!cropActive && chromeVisible) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface), onClick = { rotation = (rotation + 90) % 360 }) { Text(stringResource(R.string.viewer_rotate)) }
    }
    if (error != null) ViewerError(error!!) else if (bitmap == null) CircularProgressIndicator(Modifier.padding(24.dp))
    else if (cropActive) CropImage(bitmap!!, rotation, Modifier.fillMaxSize(),
        onCancel = { onCropActiveChange(false) },
        onSave = { fx, fy, fw, fh ->
            scope.launch {
                val saved = withContext(Dispatchers.IO) { saveCrop(file, rotation, fx, fy, fw, fh) }
                onCropActiveChange(false)
                if (saved != null) {
                    com.stockfileexplorer.app.data.FileIndex.invalidate()
                    android.widget.Toast.makeText(context, context.getString(R.string.viewer_crop_saved, saved.name), android.widget.Toast.LENGTH_LONG).show()
                } else {
                    android.widget.Toast.makeText(context, R.string.viewer_crop_failed, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        })
    else ZoomImage(bitmap!!, stringResource(R.string.viewer_picture), rotation, Modifier.fillMaxSize(), onZoomed, onToggleChrome)
}

/** Crops the source picture at full resolution (rotation applied) and writes a NEW file
 *  next to the original; the original is never overwritten. Fractions are of the rotated image. */
private fun saveCrop(file: File, rotation: Float, fx: Float, fy: Float, fw: Float, fh: Float): File? {
    return try {
        val src = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val normalized = ((rotation % 360f) + 360f) % 360f
        val rotated = if (normalized != 0f) {
            val m = android.graphics.Matrix().apply { postRotate(normalized) }
            Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        } else src
        val left = (fx * rotated.width).toInt().coerceIn(0, rotated.width - 2)
        val top = (fy * rotated.height).toInt().coerceIn(0, rotated.height - 2)
        val right = ((fx + fw) * rotated.width).toInt().coerceIn(left + 1, rotated.width)
        val bottom = ((fy + fh) * rotated.height).toInt().coerceIn(top + 1, rotated.height)
        val cropped = Bitmap.createBitmap(rotated, left, top, right - left, bottom - top)
        val jpeg = file.extension.lowercase() == "jpg" || file.extension.lowercase() == "jpeg"
        val ext = if (jpeg) "jpg" else "png"
        val parent = file.parentFile ?: return null
        var out = File(parent, "${file.nameWithoutExtension}-zugeschnitten.$ext")
        var n = 2
        while (out.exists()) { out = File(parent, "${file.nameWithoutExtension}-zugeschnitten-$n.$ext"); n++ }
        java.io.FileOutputStream(out).use {
            cropped.compress(if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 92, it)
        }
        out
    } catch (_: Exception) { null }
}

@Composable
private fun CropImage(bitmap: Bitmap, rotation: Float, modifier: Modifier, onSave: (Float, Float, Float, Float) -> Unit, onCancel: () -> Unit) {
    // Crop the picture exactly as displayed: rotation is baked into a display copy first,
    // so the frame maps one-to-one onto the saved pixels.
    val shown = remember(bitmap, rotation) {
        val normalized = ((rotation % 360f) + 360f) % 360f
        if (normalized == 0f) bitmap else {
            val m = android.graphics.Matrix().apply { postRotate(normalized) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        }
    }
    var left by remember(shown) { mutableFloatStateOf(0.1f) }
    var top by remember(shown) { mutableFloatStateOf(0.1f) }
    var right by remember(shown) { mutableFloatStateOf(0.9f) }
    var bottom by remember(shown) { mutableFloatStateOf(0.9f) }
    Column(modifier) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds().background(Color(0xFFF3F1EA))) {
            val boxW = constraints.maxWidth.toFloat()
            val boxH = constraints.maxHeight.toFloat()
            val scale = min(boxW / shown.width, boxH / shown.height)
            val imgW = shown.width * scale
            val imgH = shown.height * scale
            val offX = (boxW - imgW) / 2f
            val offY = (boxH - imgH) / 2f
            Image(shown.asImageBitmap(), stringResource(R.string.viewer_picture),
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit)
            val density = androidx.compose.ui.platform.LocalDensity.current
            fun toDx(v: Float) = with(density) { v.toDp() }
            val rx = offX + left * imgW
            val ry = offY + top * imgH
            val rw = (right - left) * imgW
            val rh = (bottom - top) * imgH
            // Dimmed border outside the frame.
            Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(0, 0) }.size(toDx(boxW), toDx(ry)).background(Color(0x66000000)))
            Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(0, (ry + rh).toInt()) }.size(toDx(boxW), toDx((boxH - ry - rh).coerceAtLeast(0f))).background(Color(0x66000000)))
            Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(0, ry.toInt()) }.size(toDx(rx), toDx(rh)).background(Color(0x66000000)))
            Box(Modifier.offset { androidx.compose.ui.unit.IntOffset((rx + rw).toInt(), ry.toInt()) }.size(toDx((boxW - rx - rw).coerceAtLeast(0f)), toDx(rh)).background(Color(0x66000000)))
            // The frame: drag inside to move, drag a corner handle to resize.
            Box(Modifier
                .offset { androidx.compose.ui.unit.IntOffset(rx.toInt(), ry.toInt()) }
                .size(toDx(rw), toDx(rh))
                .border(2.dp, Color.White)
                .pointerInput(shown) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val change = awaitPointerEvent().changes.first()
                            val dx = change.positionChange().x / imgW
                            val dy = change.positionChange().y / imgH
                            val w = right - left
                            val h = bottom - top
                            left = (left + dx).coerceIn(0f, 1f - w)
                            top = (top + dy).coerceIn(0f, 1f - h)
                            right = left + w
                            bottom = top + h
                            change.consume()
                        } while (change.pressed)
                    }
                })
            val handles = listOf(
                Triple({ dx: Float, dy: Float -> left = (left + dx).coerceIn(0f, right - 0.05f); top = (top + dy).coerceIn(0f, bottom - 0.05f) }, { rx }, { ry }),
                Triple({ dx: Float, dy: Float -> right = (right + dx).coerceIn(left + 0.05f, 1f); top = (top + dy).coerceIn(0f, bottom - 0.05f) }, { rx + rw }, { ry }),
                Triple({ dx: Float, dy: Float -> left = (left + dx).coerceIn(0f, right - 0.05f); bottom = (bottom + dy).coerceIn(top + 0.05f, 1f) }, { rx }, { ry + rh }),
                Triple({ dx: Float, dy: Float -> right = (right + dx).coerceIn(left + 0.05f, 1f); bottom = (bottom + dy).coerceIn(top + 0.05f, 1f) }, { rx + rw }, { ry + rh })
            )
            handles.forEach { (dragFn, hx, hy) ->
                Box(Modifier
                    .offset { androidx.compose.ui.unit.IntOffset((hx() - 20).toInt(), (hy() - 20).toInt()) }
                    .size(40.dp)
                    .pointerInput(shown) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val change = awaitPointerEvent().changes.first()
                                dragFn(change.positionChange().x / imgW, change.positionChange().y / imgH)
                                change.consume()
                            } while (change.pressed)
                        }
                    }
                    .background(Color.White, RoundedCornerShape(50)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface), onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface), onClick = { onSave(left, top, right - left, bottom - top) }) { Text(stringResource(R.string.viewer_crop_save)) }
        }
    }
}

@Composable
private fun PdfViewer(file: File) {
    var page by remember(file.path) { mutableIntStateOf(0) }
    var pages by remember(file.path) { mutableIntStateOf(0) }
    var bitmap by remember(file.path) { mutableStateOf<Bitmap?>(null) }
    var error by remember(file.path) { mutableStateOf<String?>(null) }
    val pdfError = stringResource(R.string.viewer_pdf_error)
    LaunchedEffect(file.path, page) {
        bitmap = null
        error = null
        try {
            val rendered = withContext(Dispatchers.IO) {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        val total = renderer.pageCount
                        require(total > 0)
                        val bmp = renderer.openPage(page.coerceIn(0, total - 1)).use { p ->
                            val factor = min(2.0, 2048.0 / maxOf(p.width, p.height))
                            Bitmap.createBitmap((p.width * factor).toInt().coerceAtLeast(1), (p.height * factor).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
                                it.eraseColor(android.graphics.Color.WHITE)
                                p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                        total to bmp
                    }
                }
            }
            pages = rendered.first
            bitmap = rendered.second
        } catch (e: Exception) { error = pdfError }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface), onClick = { page-- }, enabled = page > 0 && bitmap != null) { Text(stringResource(R.string.viewer_previous)) }
        Text(if (pages == 0) "…" else "${page + 1} / $pages", style = MaterialTheme.typography.labelLarge)
        TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface), onClick = { page++ }, enabled = page + 1 < pages && bitmap != null) { Text(stringResource(R.string.viewer_next)) }
    }
    if (error != null) ViewerError(error!!) else if (bitmap == null) CircularProgressIndicator(Modifier.padding(24.dp))
    else ZoomImage(bitmap!!, stringResource(R.string.viewer_pdf_page, page + 1), modifier = Modifier.fillMaxSize())
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun videoTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

// Full-screen black player chrome matching the user's reference player: top bar with
// back/title/menu, centered video, lock + zoom on the right, seek bar with times at
// both ends, and a five-button row (PiP, previous, big round play/pause, next, rotate).
@Composable
private fun VideoViewer(
    file: File,
    pageIndex: Int,
    pageCount: Int,
    onPage: (Int) -> Unit,
    viewOnly: Boolean,
    locked: Boolean,
    onLockedChange: (Boolean) -> Unit,
    onZoomed: (Boolean) -> Unit = {},
    onBack: () -> Unit,
    onShare: (File) -> Unit,
    onDelete: () -> Unit,
    onInfo: () -> Unit,
    onRename: (File) -> Unit,
    onOpenWith: (File) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val owner = LocalLifecycleOwner.current
    val playFocus = remember(file.path) { FocusRequester() }
    val videoFocus = remember(file.path) { FocusRequester() }
    var surfaceFocused by remember(file.path) { mutableStateOf(false) }
    var playFocused by remember(file.path) { mutableStateOf(false) }
    var error by remember(file.path) { mutableStateOf(false) }
    var rendered by remember(file.path) { mutableStateOf(false) }
    var playing by remember(file.path) { mutableStateOf(false) }
    var controlsVisible by remember(file.path) { mutableStateOf(true) }
    var zoomFill by remember(file.path) { mutableStateOf(false) }
    var videoZoom by remember(file.path) { mutableFloatStateOf(1f) }
    var videoPanX by remember(file.path) { mutableFloatStateOf(0f) }
    var videoPanY by remember(file.path) { mutableFloatStateOf(0f) }
    var menuOpen by remember(file.path) { mutableStateOf(false) }
    // Focus visuals and the focus-held auto-hide exemption exist for TV remotes; on a
    // phone the surface still takes focus for key handling, but nothing shows it.
    val isTv = remember { (context.getSystemService(Context.UI_MODE_SERVICE) as android.app.UiModeManager).currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION }
    LaunchedEffect(videoZoom) { onZoomed(videoZoom > 1f) }
    val inPip by ViewerActivity.pipMode.collectAsState()
    val player = remember(file.path) {
        ExoPlayer.Builder(context).build().apply {
            // Local URI only. There is no INTERNET permission and no streaming UI.
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player, owner) {
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) { error = true }
            override fun onRenderedFirstFrame() { rendered = true }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player.addListener(listener)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) player.pause()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); player.removeListener(listener); player.release() }
    }
    var position by remember(file.path) { mutableFloatStateOf(0f) }
    var duration by remember(file.path) { mutableFloatStateOf(0f) }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.toFloat()
            duration = player.duration.coerceAtLeast(0).toFloat()
            delay(250)
        }
    }
    LaunchedEffect(file.path, error) { if (!error) videoFocus.requestFocus() }
    // Auto-hide like the reference player - but never while a remote holds focus on the
    // surface or the play button, so DPAD navigation always has a visible target.
    LaunchedEffect(controlsVisible, playing, locked, inPip, surfaceFocused, playFocused) {
        if (controlsVisible && playing && !locked && !inPip && (!isTv || (!surfaceFocused && !playFocused))) {
            delay(4000)
            controlsVisible = false
        }
    }
    if (error) ViewerError(stringResource(R.string.viewer_video_error))
    else {
        val stateLabel = stringResource(if (!rendered) R.string.viewer_video_loading else if (playing) R.string.viewer_video_playing else R.string.viewer_video_paused)
        val focusLabel = stringResource(R.string.viewer_remote_hint)
        Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { event ->
            // Only this video subtree owns shortcuts. Header/actions/dialogs keep their own keys.
            if (locked) return@onPreviewKeyEvent false
            val key = event.nativeKeyEvent
            val seek = when (key.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> -10_000L
                KeyEvent.KEYCODE_DPAD_RIGHT -> 10_000L
                else -> null
            }
            if (surfaceFocused && key.keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) playFocus.requestFocus()
                true
            } else if (playFocused && key.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) videoFocus.requestFocus()
                true
            } else if (seek != null) {
                if (key.action == KeyEvent.ACTION_DOWN && duration > 0) {
                    // Seeking exactly to duration can enter ENDED without rendering a new
                    // paused frame. Stay within the final decodable interval instead.
                    val lastFramePosition = (duration.toLong() - 250L).coerceAtLeast(0L)
                    val target = (player.currentPosition + seek).coerceIn(0L, lastFramePosition)
                    player.seekTo(target)
                }
                true // consume both halves; hold repeats seek but never changes the pager page
            } else if (surfaceFocused && key.keyCode in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) {
                    if (player.playWhenReady) player.pause() else player.play()
                }
                true
            } else false
        }.semantics { contentDescription = stateLabel }) {
            Box(Modifier.fillMaxSize()
                .testTag("video_remote_surface")
                .focusRequester(videoFocus).focusProperties { up = playFocus }.onFocusChanged { surfaceFocused = it.isFocused }
                .border(if (surfaceFocused && isTv) 3.dp else 0.dp, if (surfaceFocused && isTv) Color.White else Color.Transparent)
                .semantics { contentDescription = focusLabel }.focusable()
                .pointerInput(locked) {
                    detectTapGestures {
                        if (!locked) controlsVisible = !controlsVisible
                    }
                }
                .pointerInput(locked) {
                    if (locked) return@pointerInput
                    // Two fingers pinch-zoom the video; one finger stays with the pager
                    // until zoomed, then pans. Same rule as the picture viewer.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val fingers = event.changes.count { it.pressed }
                            if (fingers >= 2 || videoZoom > 1f) {
                                val scale = event.calculateZoom()
                                val pan = event.calculatePan()
                                videoZoom = (videoZoom * scale).coerceIn(1f, 6f)
                                videoPanX = if (videoZoom == 1f) 0f else (videoPanX + pan.x).coerceIn(-size.width * (videoZoom - 1), size.width * (videoZoom - 1))
                                videoPanY = if (videoZoom == 1f) 0f else (videoPanY + pan.y).coerceIn(-size.height * (videoZoom - 1), size.height * (videoZoom - 1))
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            isFocusable = false
                            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                            useController = false
                            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        }
                    },
                    update = {
                        it.resizeMode = if (zoomFill) androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        else androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    },
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = videoZoom; scaleY = videoZoom
                        translationX = videoPanX; translationY = videoPanY
                    })
                if (!rendered) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                // No on-screen remote hint strip: phone users never need it and the
                // user asked for it to be gone everywhere. The label still describes
                // the surface to accessibility services.
            }
            // Position readout for the remote-keys tests; the look carries times on the seek bar.
            Text("${(position / 1000).toInt()} / ${(duration / 1000).toInt()} s",
                Modifier.align(Alignment.TopStart).testTag("video_position").size(1.dp).graphicsLayer { alpha = 0f },
            )
            Text(String.format(java.util.Locale.US, "%.2f", videoZoom),
                Modifier.align(Alignment.TopEnd).testTag("video_scale").size(1.dp).graphicsLayer { alpha = 0f },
                style = MaterialTheme.typography.labelMedium)
            if (inPip) return@Box
            if (locked) {
                IconButton(onClick = { onLockedChange(false) },
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp).testTag("video_lock")) {
                    Icon(Icons.Filled.Lock, contentDescription = stringResource(R.string.viewer_video_unlock), tint = Color.White)
                }
                return@Box
            }
            if (controlsVisible) {
                Row(
                    Modifier.fillMaxWidth().align(Alignment.TopCenter)
                        .background(Color.Black.copy(alpha = 0.5f)).statusBarsPadding(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.viewer_back), tint = Color.White)
                    }
                    Text(file.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f))
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.viewer_more), tint = Color.White)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.share)) }, onClick = { menuOpen = false; onShare(file) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.viewer_info)) }, onClick = { menuOpen = false; onInfo() })
                            if (!viewOnly) DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { menuOpen = false; onRename(file) })
                            if (!viewOnly) DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { menuOpen = false; onDelete() })
                            DropdownMenuItem(text = { Text(stringResource(R.string.open_with)) }, onClick = { menuOpen = false; onOpenWith(file) })
                        }
                    }
                }
                Column(
                    Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                        .background(Color.Black.copy(alpha = 0.5f)).navigationBarsPadding(),
                ) {
                    Row(Modifier.align(Alignment.End).padding(end = 8.dp)) {
                        IconButton(onClick = { onLockedChange(true) }, modifier = Modifier.testTag("video_lock")) {
                            Icon(Icons.Filled.Lock, contentDescription = stringResource(R.string.viewer_video_lock), tint = Color.White)
                        }
                        IconButton(onClick = { zoomFill = !zoomFill }, modifier = Modifier.testTag("video_aspect")) {
                            Icon(SfeIcons.AspectFit, contentDescription = stringResource(R.string.viewer_video_aspect), tint = Color.White)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(videoTime(position.toLong()), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        Slider(value = position.coerceIn(0f, duration.coerceAtLeast(1f)),
                            onValueChange = { player.seekTo(it.toLong()); position = it },
                            valueRange = 0f..duration.coerceAtLeast(1f), enabled = duration > 0,
                            modifier = Modifier.testTag("video_seek").weight(1f).padding(horizontal = 8.dp))
                        Text(videoTime(duration.toLong()), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            runCatching {
                                activity?.enterPictureInPictureMode(
                                    android.app.PictureInPictureParams.Builder()
                                        .setAspectRatio(android.util.Rational(16, 9)).build())
                            }
                        }, modifier = Modifier.testTag("video_pip")) {
                            Icon(SfeIcons.PictureInPicture, contentDescription = stringResource(R.string.viewer_video_pip), tint = Color.White)
                        }
                        IconButton(onClick = { onPage(pageIndex - 1) }, enabled = pageIndex > 0,
                            modifier = Modifier.testTag("video_prev")) {
                            Icon(SfeIcons.SkipPrevious, contentDescription = stringResource(R.string.viewer_video_previous),
                                tint = if (pageIndex > 0) Color.White else Color.Gray)
                        }
                        Box(
                            Modifier.size(64.dp).testTag("video_play_pause")
                                .focusRequester(playFocus).focusProperties { down = videoFocus }
                                .onFocusChanged { playFocused = it.isFocused }
                                .border(if (playFocused) 3.dp else 0.dp, if (playFocused) Color.White else Color.Transparent, androidx.compose.foundation.shape.CircleShape)
                                .background(Color.White, androidx.compose.foundation.shape.CircleShape)
                                .clickable { if (player.playWhenReady) player.pause() else player.play() }
                                .focusable(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(if (playing) SfeIcons.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(if (playing) R.string.viewer_pause else R.string.viewer_play),
                                tint = Color.Black, modifier = Modifier.size(36.dp))
                        }
                        IconButton(onClick = { onPage(pageIndex + 1) }, enabled = pageIndex < pageCount - 1,
                            modifier = Modifier.testTag("video_next")) {
                            Icon(SfeIcons.SkipNext, contentDescription = stringResource(R.string.viewer_video_next),
                                tint = if (pageIndex < pageCount - 1) Color.White else Color.Gray)
                        }
                        IconButton(onClick = {
                            activity ?: return@IconButton
                            activity.requestedOrientation =
                                if (activity.requestedOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
                                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        }, modifier = Modifier.testTag("video_rotate")) {
                            Icon(SfeIcons.ScreenRotation, contentDescription = stringResource(R.string.viewer_video_rotate), tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchiveViewer(file: File) {
    var entries by remember(file.path) { mutableStateOf<List<Archives.Entry>?>(null) }
    var error by remember(file.path) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf("") }
    var extracted by remember { mutableStateOf<File?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val failed = stringResource(R.string.viewer_archive_error)
    LaunchedEffect(file.path) {
        try { entries = withContext(Dispatchers.IO) { Archives.list(file) } }
        catch (e: Exception) { error = failed + "\n" + (e.message ?: "") }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(stringResource(R.string.viewer_extract_policy), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
        var pickFolder by remember { mutableStateOf(false) }
        fun runExtract(destination: File?) {
            busy = true
            error = null
            scope.launch {
                try {
                    val jobContext = coroutineContext
                    extracted = withContext(Dispatchers.IO) {
                        Archives.extract(file, { jobContext.ensureActive() }, { name -> current = name }, destination)
                    }
                    com.stockfileexplorer.app.data.ScanStore.invalidate()
                } catch (e: Exception) { error = failed + "\n" + (e.message ?: "") }
                finally { busy = false }
            }
        }
        val canExtract = entries != null && !busy && extracted == null
        val extractHereOnly = com.stockfileexplorer.app.AppSettings.extractMode(context) == com.stockfileexplorer.app.ExtractMode.HERE
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = canExtract, onClick = { runExtract(null) }) { Text(stringResource(if (busy) R.string.viewer_extracting else R.string.viewer_extract_here)) }
            if (!extractHereOnly) {
                OutlinedButton(enabled = canExtract, onClick = { pickFolder = true }) { Text(stringResource(R.string.viewer_extract_choose)) }
            }
        }
        if (pickFolder) FolderPickerDialog(
            title = stringResource(R.string.viewer_extract_choose),
            confirmLabel = stringResource(R.string.viewer_extract_here_short),
            rootPath = android.os.Environment.getExternalStorageDirectory().absolutePath,
            blockedPaths = emptySet(),
            onConfirm = { pickFolder = false; runExtract(it) },
            onDismiss = { pickFolder = false })
        if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(current, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        extracted?.let { folder ->
            Text(stringResource(R.string.viewer_extracted, folder.absolutePath), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            TextButton(colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface), onClick = {
                context.startActivity(android.content.Intent(context, com.stockfileexplorer.app.MainActivity::class.java)
                    .putExtra("browse_path", folder.absolutePath)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
            }) { Text(stringResource(R.string.viewer_open_folder)) }
        }
        error?.let { ViewerError(it) }
        if (entries == null && error == null) CircularProgressIndicator(Modifier.padding(24.dp))
        entries?.let { list ->
            Text(stringResource(R.string.viewer_entries, list.size), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(vertical = 8.dp))
            LazyColumn(Modifier.weight(1f)) {
                items(list) { e ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(e.name, style = MaterialTheme.typography.bodyMedium)
                        if (!e.directory) Text(FileLogic.formatSize(e.size.coerceAtLeast(0)), style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}


/** Plain-text viewer. Reads at most [TEXT_VIEW_LIMIT_BYTES] and says so when the file is longer. */
private const val TEXT_VIEW_LIMIT_BYTES = 2L * 1024 * 1024

@Composable
private fun TextViewer(file: File) {
    var text by remember(file.path) { mutableStateOf<String?>(null) }
    var truncated by remember(file.path) { mutableStateOf(false) }
    var failed by remember(file.path) { mutableStateOf(false) }
    LaunchedEffect(file.path) {
        withContext(Dispatchers.IO) {
            try {
                val total = file.length()
                val bytes = file.inputStream().use { input ->
                    val buffer = ByteArray(minOf(total, TEXT_VIEW_LIMIT_BYTES).toInt())
                    var read = 0
                    while (read < buffer.size) {
                        val n = input.read(buffer, read, buffer.size - read)
                        if (n < 0) break
                        read += n
                    }
                    buffer.copyOf(read)
                }
                truncated = total > TEXT_VIEW_LIMIT_BYTES
                text = String(bytes, Charsets.UTF_8)
            } catch (e: Exception) {
                failed = true
            }
        }
    }
    when {
        failed -> ViewerError(stringResource(R.string.viewer_text_error))
        text == null -> Text(stringResource(R.string.viewer_video_loading), Modifier.padding(20.dp))
        else -> androidx.compose.foundation.text.selection.SelectionContainer {
            Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(12.dp)) {
                if (truncated) Text(stringResource(R.string.viewer_text_truncated), style = MaterialTheme.typography.labelMedium)
                Text(text.orEmpty(), style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
            }
        }
    }
}
