@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package io.github.jwillhub.gallery

import android.view.View
import androidx.annotation.OptIn as AxOptIn
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ViewerScreen(r: Route.Viewer, vm: GalleryViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var items by remember(r) { mutableStateOf(r.items) }
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { vm.back() }
        Box(Modifier.fillMaxSize().background(Bg).blockTouches())
        return
    }
    val pager = rememberPagerState(initialPage = r.start.coerceIn(0, items.lastIndex)) { items.size }
    var chrome by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val cur = items[pager.currentPage.coerceIn(0, items.lastIndex)]
    val removeCur: () -> Unit = { val id = cur.id; items = items.filter { it.id != id } }
    val place by produceState<String?>(null, cur.id) { value = withContext(Dispatchers.IO) { Places.lookup(ctx, cur) } }

    // The photo grows out of the spot you tapped, and shrinks back into it when you leave
    val startMedia = remember(r) { items[r.start.coerceIn(0, items.lastIndex)] }
    var flyMedia by remember(r) { mutableStateOf(startMedia) }
    var flyFrom by remember(r) { mutableStateOf(vm.tileBounds[startMedia.id]) }
    val prog = remember(r) { Animatable(0f) }
    var closing by remember(r) { mutableStateOf(false) }
    LaunchedEffect(r) { prog.animateTo(1f, tween(if (flyFrom != null) 480 else 380, easing = Glide)) }

    SystemBars(chrome || closing)
    LaunchedEffect(pager.currentPage) { zoomed = false }

    BoxWithConstraints(Modifier.fillMaxSize().blockTouches()) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val screenW = maxWidth
        fun onScreen(b: Rect?) = b != null && b.width > 0f && b.top >= 0f && b.bottom <= hPx && b.left >= -1f && b.right <= wPx + 1f
        if (!onScreen(flyFrom) && !closing && prog.value == 0f) flyFrom = null
        val close: () -> Unit = {
            if (!closing) {
                closing = true
                flyMedia = cur
                flyFrom = vm.tileBounds[cur.id]?.takeIf { onScreen(it) && !zoomed }
                scope.launch {
                    prog.animateTo(0f, tween(if (flyFrom != null) 420 else 300, easing = Glide))
                    vm.back()
                }
            }
        }
        BackHandler(enabled = !closing) { close() }

        val t = prog.value
        val flying = flyFrom != null && (closing || t < 1f)

        // blurred copy of the photo behind, fading in as the photo opens
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = t }) {
            GlassBackdrop(cur.uri)
            Box(Modifier.fillMaxSize().background(Bg.copy(alpha = 0.25f)))
        }

        HorizontalPager(
            state = pager,
            userScrollEnabled = !zoomed && !closing,
            beyondViewportPageCount = 1,
            key = { items[it].id },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                if (flyFrom != null) alpha = if (flying) 0f else 1f
                else { alpha = t; val s = 0.94f + 0.06f * t; scaleX = s; scaleY = s }
            },
        ) { page ->
            val m = items[page]
            if (m.isVideo && r.mode != ViewerMode.Bin) {
                VideoPage(m, active = page == pager.currentPage, onChrome = { chrome = it })
            } else {
                ZoomImage(m, onTap = { chrome = !chrome }, onZoom = { if (page == pager.currentPage) zoomed = it })
            }
        }

        if (flying) {
            val f = flyFrom!!
            val to = fitRect(flyMedia, wPx, hPx)
            val l = f.left + (to.left - f.left) * t
            val tp = f.top + (to.top - f.top) * t
            val w = f.width + (to.width - f.width) * t
            val h = f.height + (to.height - f.height) * t
            Box(
                Modifier.offset { IntOffset(l.roundToInt(), tp.roundToInt()) }
                    .size(with(density) { w.toDp() }, with(density) { h.toDp() }),
            ) {
                AsyncImage(
                    model = remember(flyMedia.uri) { Thumb(flyMedia.uri) }, contentDescription = null, imageLoader = Thumbs.get(ctx),
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
                AsyncImage(
                    model = remember(flyMedia.uri) { Thumb(flyMedia.uri, 1080) }, contentDescription = null, imageLoader = Thumbs.get(ctx),
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // top: back, when and where, favorite, menu (and for videos the main buttons, since the player owns the bottom)
        AnimatedVisibility(
            chrome, enter = fadeIn(tween(260, easing = Glide)), exit = fadeOut(tween(220, easing = Glide)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                Modifier.fillMaxWidth().graphicsLayer { alpha = t; translationY = -(1f - t) * 36f }
                    .statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = close)
                Column(
                    Modifier.weight(1f).padding(horizontal = 8.dp).glass(RoundedCornerShape(21.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(whenLong(cur.taken), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val line = if (r.mode == ViewerMode.Bin) listOf(daysLeft(cur).let { if (it.isEmpty()) "In the Recycle bin" else "$it left" }, fmtSize(cur.size))
                    else listOfNotNull(place, megapixels(cur), fmtSize(cur.size))
                    Text(line.joinToString(" · "), fontSize = 12.sp, color = Mute, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (r.mode != ViewerMode.Bin) {
                    if (cur.isVideo) {
                        GlassButton(Icons.Filled.Share, "Share") { vm.share(ctx, listOf(cur)) }
                        Spacer(Modifier.width(6.dp))
                        GlassButton(Icons.Filled.Delete, "Delete") { vm.trash(listOf(cur)) { removeCur() } }
                        Spacer(Modifier.width(6.dp))
                    }
                    if (r.mode == ViewerMode.Normal) {
                        val fav = vm.isFavorite(cur)
                        GlassButton(
                            if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            if (fav) "Remove from favorites" else "Add to favorites",
                            tint = if (fav) Accent else Ink,
                        ) { vm.toggleFavorite(listOf(cur)) }
                        Spacer(Modifier.width(6.dp))
                    }
                }
                Box {
                    GlassButton(Icons.Filled.MoreVert, "More") { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Details") }, onClick = { menu = false; info = true })
                        if (r.mode == ViewerMode.Normal) {
                            DropdownMenuItem(text = { Text("Hide") }, onClick = { menu = false; vm.hide(listOf(cur)); removeCur() })
                        }
                        if (r.mode == ViewerMode.Hidden) {
                            DropdownMenuItem(text = { Text("Unhide") }, onClick = { menu = false; vm.unhide(listOf(cur)); removeCur() })
                        }
                        if (r.mode != ViewerMode.Bin) {
                            if (!cur.isVideo) DropdownMenuItem(text = { Text("Use as (wallpaper, contact)") }, onClick = { menu = false; vm.useAs(ctx, cur) })
                            DropdownMenuItem(text = { Text("Open in another app") }, onClick = { menu = false; vm.openWith(ctx, cur) })
                        }
                    }
                }
            }
        }

        val showBottom = r.mode == ViewerMode.Bin || !cur.isVideo
        if (showBottom) {
            AnimatedVisibility(
                chrome, enter = fadeIn(tween(260, easing = Glide)), exit = fadeOut(tween(220, easing = Glide)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Column(
                    Modifier.fillMaxWidth().graphicsLayer { alpha = t; translationY = (1f - t) * 60f }
                        .navigationBarsPadding().padding(bottom = 14.dp),
                ) {
                    if (items.size > 1) FilmStrip(items, pager.currentPage, screenW) { i -> scope.launch { pager.animateScrollToPage(i) } }
                    Row(
                        Modifier.padding(horizontal = 14.dp).fillMaxWidth().glass(RoundedCornerShape(30.dp)).padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                    ) {
                        if (r.mode == ViewerMode.Bin) {
                            Action(Icons.Filled.Restore, "Restore", hot = true) { vm.restore(listOf(cur)) { removeCur() } }
                            Action(Icons.Filled.DeleteForever, "Delete for good") { vm.deleteForever(listOf(cur)) { removeCur() } }
                        } else {
                            Action(Icons.Filled.Edit, "Edit", hot = true) { vm.open(Route.Editor(cur, Tool.Adjust)) }
                            Action(Icons.Filled.AutoAwesome, "Filters") { vm.open(Route.Editor(cur, Tool.Filters)) }
                            Action(Icons.Filled.Crop, "Crop") { vm.open(Route.Editor(cur, Tool.Crop)) }
                            Action(Icons.Filled.Share, "Share") { vm.share(ctx, listOf(cur)) }
                            Action(Icons.Filled.Delete, "Delete") { vm.trash(listOf(cur)) { removeCur() } }
                        }
                    }
                }
            }
        }
    }

    if (info) DetailsSheet(cur, place) { info = false }
}

/** Where a photo sits when it fits the whole screen, so the growing photo lands exactly on it. */
private fun fitRect(m: Media, w: Float, h: Float): Rect {
    val ar = if (m.width > 0 && m.height > 0) m.width.toFloat() / m.height else 0.75f
    val (fw, fh) = if (w / h > ar) Pair(h * ar, h) else Pair(w, w / ar)
    return Rect((w - fw) / 2f, (h - fh) / 2f, (w + fw) / 2f, (h + fh) / 2f)
}

/** A row of small photos under the viewer; the one you're on is wider and outlined. Tap one to glide to it. */
@Composable
private fun FilmStrip(items: List<Media>, current: Int, screenW: Dp, onPick: (Int) -> Unit) {
    val ctx = LocalContext.current
    val state = rememberLazyListState(initialFirstVisibleItemIndex = current)
    LaunchedEffect(current) { state.animateScrollToItem(current) }
    LazyRow(
        state = state,
        contentPadding = PaddingValues(start = (screenW / 2 - 26.dp).coerceAtLeast(0.dp), end = screenW / 2),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(58.dp).padding(bottom = 10.dp),
    ) {
        itemsIndexed(items, key = { _, m -> m.id }) { i, m ->
            val on = i == current
            val w by animateDpAsState(if (on) 52.dp else 34.dp, tween(380, easing = Glide), label = "filmW")
            val a by animateFloatAsState(if (on) 1f else 0.55f, tween(380, easing = Glide), label = "filmA")
            Box(
                Modifier.width(w).height(46.dp).graphicsLayer { alpha = a }.clip(RoundedCornerShape(8.dp))
                    .then(if (on) Modifier.border(2.dp, Ink, RoundedCornerShape(8.dp)) else Modifier)
                    .press(scaleTo = 0.9f) { onPick(i) },
            ) {
                AsyncImage(
                    model = remember(m.uri) { Thumb(m.uri, 160) }, contentDescription = null, imageLoader = Thumbs.get(ctx),
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun GlassButton(icon: ImageVector, desc: String, tint: Color = Ink, onClick: () -> Unit) {
    Box(Modifier.size(42.dp).press(scaleTo = 0.9f, onClick = onClick).glass(CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, hot: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.press(scaleTo = 0.92f, onClick = onClick).clip(RoundedCornerShape(20.dp))
            .background(if (hot) Accent else Color.Transparent).padding(horizontal = if (hot) 14.dp else 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = if (hot) OnAccent else Ink, modifier = Modifier.size(21.dp))
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (hot) OnAccent else Ink, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
private fun DetailsSheet(m: Media, place: String?, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = CardC) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
            Text("Details", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(bottom = 8.dp))
            InfoRow("Name", m.name)
            InfoRow("Taken", whenLong(m.taken))
            if (place != null) InfoRow("Place", place)
            InfoRow("Size", fmtSize(m.size))
            if (m.width > 0 && m.height > 0) InfoRow("Resolution", "${m.width} × ${m.height}" + (megapixels(m)?.takeIf { !m.isVideo }?.let { " · $it" } ?: ""))
            if (m.isVideo) InfoRow("Length", fmtDuration(m.duration))
            InfoRow("Album", m.bucket.ifBlank { "Other" })
            if (m.path.isNotBlank()) InfoRow("Folder", m.path.trimEnd('/'))
        }
    }
}

@Composable
private fun InfoRow(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Text(k, color = Mute, fontSize = 14.sp, modifier = Modifier.width(96.dp))
        Text(v, fontSize = 14.sp, modifier = Modifier.weight(1f))
    }
}

/** Hide the phone's status and navigation bars while the viewer's own buttons are hidden. */
@Composable
private fun SystemBars(visible: Boolean) {
    val view = LocalView.current
    val window = view.context.findActivity()?.window
    DisposableEffect(visible, window) {
        if (window != null) {
            val c = WindowCompat.getInsetsController(window, view)
            if (visible) c.show(WindowInsetsCompat.Type.systemBars())
            else {
                c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                c.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { if (window != null) WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars()) }
    }
}

/** A photo you can pinch to zoom, drag around when zoomed, and double-tap to zoom in or out. */
@Composable
private fun ZoomImage(m: Media, onTap: () -> Unit, onZoom: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val full = remember(m.id) { ImageRequest.Builder(ctx).data(m.uri).size(4096).build() }
    val thumb = remember(m.uri) { Thumb(m.uri) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        fun clamp(o: Offset, s: Float): Offset {
            val mx = w * (s - 1) / 2
            val my = h * (s - 1) / 2
            return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
        }
        val layer = Modifier.fillMaxSize().graphicsLayer {
            scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
        }
        Box(
            Modifier.fillMaxSize()
                .pointerInput(m.id, w, h) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onDoubleTap = { p ->
                            if (scale > 1.05f) { scale = 1f; offset = Offset.Zero; onZoom(false) }
                            else {
                                scale = 2.5f
                                offset = clamp(Offset((w / 2 - p.x) * 1.5f, (h / 2 - p.y) * 1.5f), 2.5f)
                                onZoom(true)
                            }
                        },
                    )
                }
                .pointerInput(m.id, w, h) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val ev = awaitPointerEvent()
                            val fingers = ev.changes.count { it.pressed }
                            if (fingers >= 2 || scale > 1.01f) {
                                val z = ev.calculateZoom()
                                val pan = ev.calculatePan()
                                val c = ev.calculateCentroid(useCurrent = true)
                                val ns = (scale * z).coerceIn(1f, 6f)
                                val center = Offset(w / 2, h / 2)
                                val focus = if (c == Offset.Unspecified) center else c
                                // keep the spot under your fingers in place while zooming
                                val no = (focus - center) - (focus - center - offset) * (ns / scale) + pan
                                scale = ns
                                offset = clamp(no, ns)
                                ev.changes.forEach { if (it.positionChanged()) it.consume() }
                                onZoom(scale > 1.01f)
                            }
                        } while (ev.changes.any { it.pressed })
                        if (scale < 1.01f) { scale = 1f; offset = Offset.Zero; onZoom(false) }
                    }
                },
        ) {
            AsyncImage(model = thumb, contentDescription = null, imageLoader = Thumbs.get(ctx), contentScale = ContentScale.Fit, modifier = layer)
            AsyncImage(model = full, contentDescription = m.name, imageLoader = Thumbs.get(ctx), contentScale = ContentScale.Fit, modifier = layer)
        }
    }
}

@AxOptIn(UnstableApi::class)
@Composable
private fun VideoPage(m: Media, active: Boolean, onChrome: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    if (!active) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = remember(m.uri) { Thumb(m.uri, 720) }, contentDescription = m.name, imageLoader = Thumbs.get(ctx),
                contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
            )
            Icon(Icons.Filled.PlayCircle, null, tint = Color.White, modifier = Modifier.size(64.dp))
        }
    } else {
        val player = remember(m.id) {
            ExoPlayer.Builder(ctx).build().apply {
                setMediaItem(MediaItem.fromUri(m.uri))
                prepare()
                playWhenReady = true
            }
        }
        val owner = LocalLifecycleOwner.current
        DisposableEffect(player, owner) {
            val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) player.pause() }
            owner.lifecycle.addObserver(obs)
            onDispose {
                owner.lifecycle.removeObserver(obs)
                player.release()
            }
        }
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    this.player = player
                    setShowNextButton(false)
                    setShowPreviousButton(false)
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v -> onChrome(v == View.VISIBLE) })
                }
            },
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        )
    }
}

