package dev.flit.android.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.text.format.Formatter
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.flit.android.ReceivedThumbnails
import dev.flit.android.decodeSampledBitmap
import dev.flit.android.formatDuration
import dev.flit.android.isImage
import dev.flit.android.isVideo
import dev.flit.android.mimeFor
import dev.flit.android.resolveReceived
import dev.flit.android.ffi.ReceivedFile
import dev.flit.android.ui.CloseGlyph
import dev.flit.android.ui.FlitPalette
import dev.flit.android.ui.InfoGlyph
import dev.flit.android.ui.OpenGlyph
import dev.flit.android.ui.PauseGlyph
import dev.flit.android.ui.PlayGlyph
import dev.flit.android.ui.SaveGlyph
import dev.flit.android.ui.ShareGlyph
import dev.flit.android.ui.SoundOffGlyph
import dev.flit.android.ui.SoundOnGlyph
import dev.flit.android.ui.TrashGlyph
import dev.flit.android.ui.pressClick
import dev.flit.android.ui.whenChanged
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val ViewerBar = Color(0xFF070A0C)
private val ViewerDanger = Color(0xFFFF8A80)
private val ViewerInk3 = Color(0xFFB3BCC3)

/**
 * The in-app viewer for received photos and videos.
 *
 * One dark surface, edge to edge, with the file's name and place in the set
 * above and its actions below. Images can be pinched and double-tapped;
 * videos are driven by the phone's own player, never autoplaying, pausing
 * when the app leaves, and releasing the player when the page goes away.
 */
@Composable
internal fun MediaViewer(
    files: List<ReceivedFile>,
    startStoredAs: String,
    onClose: () -> Unit,
    onShare: (ReceivedFile) -> Unit,
    onOpenWith: (ReceivedFile) -> Unit,
    onSave: (ReceivedFile) -> Unit,
    onDelete: (ReceivedFile) -> Unit,
) {
    val view = LocalView.current
    val startIndex = remember {
        files.indexOfFirst { it.storedAs == startStoredAs }
            .coerceAtLeast(0)
            .coerceAtMost((files.size - 1).coerceAtLeast(0))
    }
    val pagerState = rememberPagerState(initialPage = startIndex) { files.size }
    var zoomed by remember { mutableStateOf(false) }
    var detailsOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    BackHandler(onBack = onClose)

    // The viewer is always dark, whatever the app's theme, so the system bar
    // icons flip to light while it is open and back when it closes.
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val lightStatus = controller?.isAppearanceLightStatusBars ?: false
        val lightNav = controller?.isAppearanceLightNavigationBars ?: false
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            controller?.isAppearanceLightStatusBars = lightStatus
            controller?.isAppearanceLightNavigationBars = lightNav
        }
    }

    LaunchedEffect(files.size) {
        if (files.isNotEmpty() && pagerState.currentPage > files.lastIndex) {
            pagerState.scrollToPage(files.lastIndex)
        }
    }
    LaunchedEffect(pagerState.currentPage) { zoomed = false }

    if (files.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        return
    }

    val current = files.getOrNull(pagerState.currentPage) ?: files.first()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            // Empty areas of a photo must not hand a tap to the screen below.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ViewerTopBar(
                name = current.name,
                position = pagerState.currentPage + 1,
                count = files.size,
                onClose = onClose,
                onDetails = { detailsOpen = true },
            )
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !zoomed,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { page ->
                files.getOrNull(page)?.let { file ->
                    key(file.storedAs) {
                        if (file.isVideo) {
                            VideoViewerPage(
                                file = file,
                                active = page == pagerState.currentPage,
                            )
                        } else {
                            ImageViewerPage(
                                file = file,
                                index = page,
                                count = files.size,
                                onZoomed = { zoomed = it },
                            )
                        }
                    }
                }
            }
            ViewerActionBar(
                onShare = { onShare(current) },
                onOpenWith = { onOpenWith(current) },
                onSave = { onSave(current) },
                onDelete = { confirmDelete = true },
            )
        }
    }

    if (detailsOpen) {
        MediaDetailsDialog(file = current, onDismiss = { detailsOpen = false })
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = if (current.isVideo) "Delete this video?" else "Delete this image?",
            body = "${current.name} will be removed from Flit. " +
                "You can undo this for five seconds after it is deleted.",
            confirmLabel = "Delete",
            onConfirm = {
                confirmDelete = false
                onDelete(current)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun ViewerTopBar(
    name: String,
    position: Int,
    count: Int,
    onClose: () -> Unit,
    onDetails: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ViewerBar)
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ViewerIconButton(label = "Close viewer", onClick = onClose) {
            CloseGlyph(tint = Color.White)
        }
        Spacer(Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$position of $count",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = ViewerInk3,
                maxLines = 1,
            )
        }
        ViewerIconButton(label = "Details", onClick = onDetails) {
            InfoGlyph(tint = Color.White)
        }
    }
}

@Composable
private fun ViewerIconButton(
    label: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .semantics { contentDescription = label }
            .pressClick(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun ViewerActionBar(
    onShare: () -> Unit,
    onOpenWith: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ViewerBar)
            .navigationBarsPadding()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ViewerAction(label = "Share", onClick = onShare) {
            ShareGlyph(tint = Color.White)
        }
        ViewerAction(label = "Open with", onClick = onOpenWith) {
            OpenGlyph(tint = Color.White)
        }
        ViewerAction(label = "Save", onClick = onSave) {
            SaveGlyph(tint = Color.White)
        }
        ViewerAction(label = "Delete", danger = true, onClick = onDelete) {
            TrashGlyph(tint = ViewerDanger)
        }
    }
}

@Composable
private fun RowScope.ViewerAction(
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .pressClick(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        content()
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (danger) ViewerDanger else Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ------------------------------------------------------------------ images --

private sealed interface ImageLoad {
    data object Loading : ImageLoad
    data object Failed : ImageLoad
    data class Ready(val bitmap: Bitmap) : ImageLoad
}

@Composable
private fun ImageViewerPage(
    file: ReceivedFile,
    index: Int,
    count: Int,
    onZoomed: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val targetWidth = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
        val targetHeight = with(density) { maxHeight.roundToPx() }.coerceAtLeast(1)
        var load by remember(file.storedAs, file.modified) {
            mutableStateOf<ImageLoad>(ImageLoad.Loading)
        }
        LaunchedEffect(file.storedAs, file.modified, targetWidth, targetHeight) {
            load = ImageLoad.Loading
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val path = resolveReceived(context.applicationContext, file.storedAs).path
                    decodeSampledBitmap(path, targetWidth, targetHeight)
                }.getOrNull()
            }
            load = if (bitmap != null) ImageLoad.Ready(bitmap) else ImageLoad.Failed
        }
        when (val state = load) {
            ImageLoad.Loading -> ViewerNotice("Loading image\u2026")
            ImageLoad.Failed -> ViewerNotice(
                "This image cannot be shown on this phone.",
                file.name,
            )
            is ImageLoad.Ready -> {
                DisposableEffect(state.bitmap) {
                    onDispose {
                        if (!state.bitmap.isRecycled) state.bitmap.recycle()
                    }
                }
                ZoomableImage(
                    bitmap = state.bitmap,
                    description = "Image ${index + 1} of $count: ${file.name}",
                    onZoomed = onZoomed,
                )
            }
        }
    }
}

@Composable
private fun ZoomableImage(
    bitmap: Bitmap,
    description: String,
    onZoomed: (Boolean) -> Unit,
) {
    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val zoomedCallback by rememberUpdatedState(onZoomed)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { box = it }
            .pointerInput(bitmap) {
                var lastTapUp = 0L
                var lastTapAt = Offset(Float.NaN, Float.NaN)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downTime = down.uptimeMillis
                    var pointers = 1
                    var transformed = false
                    var canceled = false
                    var event: PointerEvent
                    do {
                        event = awaitPointerEvent()
                        if (event.changes.any { it.isConsumed }) {
                            canceled = true
                            break
                        }
                        pointers = maxOf(pointers, event.changes.count { it.pressed })
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        if (zoomChange != 1f || panChange != Offset.Zero) {
                            val canPan = scale > 1.01f
                            val singleFingerPan = pointers == 1 && abs(zoomChange - 1f) < 0.001f
                            if (!(singleFingerPan && !canPan)) {
                                transformed = true
                                val oldScale = scale
                                val newScale = (oldScale * zoomChange).coerceIn(1f, 5f)
                                if (newScale <= 1.001f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    val hasCentroid = !centroid.x.isNaN() && !centroid.y.isNaN()
                                    val cx = box.width / 2f
                                    val cy = box.height / 2f
                                    val px = if (hasCentroid) centroid.x else cx
                                    val py = if (hasCentroid) centroid.y else cy
                                    val ratio = newScale / oldScale
                                    val pivotX = px - cx - offset.x
                                    val pivotY = py - cy - offset.y
                                    var nextX = px - cx - pivotX * ratio + panChange.x
                                    var nextY = py - cy - pivotY * ratio + panChange.y
                                    if (box.width > 0 && box.height > 0 &&
                                        bitmap.width > 0 && bitmap.height > 0
                                    ) {
                                        val fit = minOf(
                                            box.width.toFloat() / bitmap.width,
                                            box.height.toFloat() / bitmap.height,
                                        )
                                        val maxX = ((bitmap.width * fit * newScale - box.width) / 2f)
                                            .coerceAtLeast(0f)
                                        val maxY = ((bitmap.height * fit * newScale - box.height) / 2f)
                                            .coerceAtLeast(0f)
                                        nextX = nextX.coerceIn(-maxX, maxX)
                                        nextY = nextY.coerceIn(-maxY, maxY)
                                    }
                                    scale = newScale
                                    offset = Offset(nextX, nextY)
                                }
                                zoomedCallback(scale > 1.01f)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (!canceled && !transformed && pointers == 1) {
                        val upTime = event.changes.firstOrNull()?.uptimeMillis ?: downTime
                        val upPos = event.changes.firstOrNull()?.position ?: down.position
                        val quick = upTime - downTime <= viewConfiguration.longPressTimeoutMillis
                        val still = (upPos - down.position).getDistance() <= viewConfiguration.touchSlop
                        if (quick && still) {
                            val lastKnown = !lastTapAt.x.isNaN() && !lastTapAt.y.isNaN()
                            val near = !lastKnown ||
                                (down.position - lastTapAt).getDistance() <=
                                viewConfiguration.touchSlop * 16f
                            val double = lastTapUp > 0L &&
                                downTime - lastTapUp <= viewConfiguration.doubleTapTimeoutMillis &&
                                near
                            if (double) {
                                lastTapUp = 0L
                                lastTapAt = Offset(Float.NaN, Float.NaN)
                                val nextScale = if (scale > 1.01f) 1f else 2.5f
                                scale = nextScale
                                offset = Offset.Zero
                                zoomedCallback(nextScale > 1.01f)
                            } else {
                                lastTapUp = upTime
                                lastTapAt = down.position
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = description,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}

// ------------------------------------------------------------------- video --

@Composable
private fun VideoViewerPage(
    file: ReceivedFile,
    active: Boolean,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var videoView by remember { mutableStateOf<VideoView?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var prepared by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var duration by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(0L) }
    var muted by remember { mutableStateOf(false) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    var poster by remember(file.storedAs) { mutableStateOf<Bitmap?>(null) }

    val path = remember(file.storedAs) {
        runCatching { resolveReceived(context.applicationContext, file.storedAs).path }
            .getOrNull()
    }

    // Leaving the page releases the player; the next visit starts from the
    // top with a fresh poster and paused controls, never inheriting the old
    // page's "prepared" or "playing" flags.
    LaunchedEffect(active) {
        if (!active) {
            playing = false
            prepared = false
            started = false
            buffering = false
            failed = false
            position = 0L
            scrub = null
            player = null
            videoView = null
        }
    }

    LaunchedEffect(file.storedAs, active) {
        if (!active || poster != null || path == null) return@LaunchedEffect
        poster = withContext(Dispatchers.IO) {
            runCatching {
                ReceivedThumbnails.poster(context.applicationContext, file)
            }.getOrNull()
        }
    }
    DisposableEffect(poster) {
        val held = poster
        onDispose {
            if (held != null && !held.isRecycled) held.recycle()
        }
    }

    if (!active || path == null) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val held = poster
            if (held != null && !held.isRecycled) {
                Image(
                    bitmap = held.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (path == null) {
                ViewerNotice("This video cannot be found.")
            }
        }
        return
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                if (playing) {
                    runCatching { videoView?.pause() }
                    playing = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(playing) {
        while (playing) {
            position = runCatching {
                videoView?.currentPosition?.toLong() ?: 0L
            }.getOrDefault(0L)
            delay(200)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setOnPreparedListener { mp ->
                        player = mp
                        prepared = true
                        val length = runCatching { mp.duration }.getOrDefault(0)
                        duration = if (length > 0) length.toLong() else 0L
                        val volume = if (muted) 0f else 1f
                        runCatching { mp.setVolume(volume, volume) }
                    }
                    setOnCompletionListener {
                        playing = false
                        buffering = false
                        position = duration
                    }
                    setOnErrorListener { _, _, _ ->
                        failed = true
                        playing = false
                        buffering = false
                        true
                    }
                    setOnInfoListener { _, what, _ ->
                        when (what) {
                            MediaPlayer.MEDIA_INFO_BUFFERING_START -> buffering = true
                            MediaPlayer.MEDIA_INFO_BUFFERING_END -> buffering = false
                        }
                        false
                    }
                    setVideoPath(path)
                    videoView = this
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { view -> runCatching { view.stopPlayback() } },
        )

        val posterBits = poster
        if (!started && posterBits != null && !posterBits.isRecycled) {
            Image(
                bitmap = posterBits.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().background(Color.Black),
            )
        }

        if (failed) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.78f)),
                contentAlignment = Alignment.Center,
            ) {
                ViewerNotice(
                    "This video cannot be played on this phone.",
                    "Try Open with for another app, or Save to keep the file.",
                )
            }
        } else if (!prepared) {
            ViewerNotice("Loading video\u2026")
        } else if (buffering && playing) {
            ViewerNotice("Loading video\u2026")
        }

        if (!failed && prepared) {
            VideoControls(
                modifier = Modifier.align(Alignment.BottomCenter),
                playing = playing,
                muted = muted,
                duration = duration,
                position = position,
                scrub = scrub,
                onScrub = { scrub = it },
                onScrubFinished = {
                    scrub?.let { fraction ->
                        val target = (fraction * duration).toLong().coerceAtLeast(0L)
                        runCatching { videoView?.seekTo(target.toInt()) }
                        position = target
                    }
                    scrub = null
                },
                onTogglePlay = {
                    val view = videoView
                    if (view != null) {
                        if (playing) {
                            runCatching { view.pause() }
                            playing = false
                            position = runCatching { view.currentPosition.toLong() }
                                .getOrDefault(position)
                        } else {
                            if (duration > 0L && view.currentPosition.toLong() >= duration) {
                                runCatching { view.seekTo(0) }
                                position = 0L
                            }
                            started = true
                            runCatching { view.start() }
                            playing = true
                        }
                    }
                },
                onToggleMute = {
                    muted = !muted
                    val volume = if (muted) 0f else 1f
                    runCatching { player?.setVolume(volume, volume) }
                },
            )
        }
    }
}

@Composable
private fun VideoControls(
    modifier: Modifier = Modifier,
    playing: Boolean,
    muted: Boolean,
    duration: Long,
    position: Long,
    scrub: Float?,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    onTogglePlay: () -> Unit,
    onToggleMute: () -> Unit,
) {
    val fraction = if (duration > 0L) {
        (scrub ?: (position.toFloat() / duration)).coerceIn(0f, 1f)
    } else {
        0f
    }
    val shownPosition = if (duration > 0L) {
        ((if (scrub != null) scrub else fraction) * duration).toLong()
    } else {
        position
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black.copy(alpha = 0.66f))
            .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ViewerIconButton(
                label = if (playing) "Pause video" else "Play video",
                onClick = onTogglePlay,
            ) {
                if (playing) PauseGlyph(tint = Color.White) else PlayGlyph(tint = Color.White)
            }
            Text(
                text = "${formatDuration(shownPosition)} / ${formatDuration(duration)}",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.padding(start = 4.dp),
            )
            Spacer(Modifier.weight(1f))
            ViewerIconButton(
                label = if (muted) "Unmute video" else "Mute video",
                onClick = onToggleMute,
            ) {
                if (muted) SoundOffGlyph(tint = Color.White) else SoundOnGlyph(tint = Color.White)
            }
        }
        Slider(
            value = fraction,
            onValueChange = onScrub,
            onValueChangeFinished = onScrubFinished,
            enabled = duration > 0L,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Video position" },
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                disabledThumbColor = Color.White.copy(alpha = 0.4f),
                disabledActiveTrackColor = Color.White.copy(alpha = 0.3f),
                disabledInactiveTrackColor = Color.White.copy(alpha = 0.18f),
            ),
        )
    }
}

@Composable
private fun ViewerNotice(title: String, detail: String? = null) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        if (detail != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = ViewerInk3,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------------------------------------------------------------- details --

@Composable
private fun MediaDetailsDialog(file: ReceivedFile, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val type = when {
        file.isImage -> "Image"
        file.isVideo -> "Video"
        else -> "File"
    }
    val mime = mimeFor(file.name)
    FlitDialog(onDismiss = onDismiss) {
        DialogTitle("Details")
        Spacer(Modifier.height(12.dp))
        DetailRow("Name", file.name)
        DetailRow(
            "Type",
            if (mime == "application/octet-stream") type else "$type \u00b7 $mime",
        )
        DetailRow("Size", Formatter.formatShortFileSize(context, file.bytes.toLong()))
        DetailRow("Received", whenChanged(file.modified.toLong()))
        if (file.sender.isNotBlank()) DetailRow("Sender", file.sender)
        Spacer(Modifier.height(18.dp))
        Row {
            DialogButton(label = "Close", filled = true, onClick = onDismiss)
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    val colors = FlitPalette.colors
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink3,
            modifier = Modifier.weight(0.36f).padding(end = 8.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.64f),
        )
    }
}
