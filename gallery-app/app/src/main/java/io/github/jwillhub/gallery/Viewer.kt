@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package io.github.jwillhub.gallery

import android.view.View
import androidx.annotation.OptIn as AxOptIn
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
    var items by remember(r) { mutableStateOf(r.items) }
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { vm.back() }
        Box(Modifier.fillMaxSize().background(Color.Black).blockTouches())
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

    SystemBars(chrome)
    LaunchedEffect(pager.currentPage) { zoomed = false }

    Box(Modifier.fillMaxSize().background(Color.Black).blockTouches()) {
        HorizontalPager(
            state = pager,
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
            key = { items[it].id },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val m = items[page]
            if (m.isVideo && r.mode != ViewerMode.Bin) {
                VideoPage(m, active = page == pager.currentPage, onChrome = { chrome = it })
            } else {
                ZoomImage(m, onTap = { chrome = !chrome }, onZoom = { if (page == pager.currentPage) zoomed = it })
            }
        }

        // top: back, favorite, menu (and for videos the main buttons, since the player owns the bottom)
        AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                    .statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = vm::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Text(
                    "${pager.currentPage + 1} of ${items.size}", color = Mute, fontSize = 13.sp,
                    modifier = Modifier.weight(1f), maxLines = 1,
                )
                if (r.mode != ViewerMode.Bin) {
                    if (cur.isVideo) {
                        IconButton(onClick = { vm.share(ctx, listOf(cur)) }) { Icon(Icons.Filled.Share, "Share") }
                        IconButton(onClick = { vm.trash(listOf(cur)) { removeCur() } }) { Icon(Icons.Filled.Delete, "Delete") }
                    }
                    if (r.mode == ViewerMode.Normal) {
                        val fav = vm.isFavorite(cur)
                        IconButton(onClick = { vm.toggleFavorite(listOf(cur)) }) {
                            Icon(
                                if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                if (fav) "Remove from favorites" else "Add to favorites",
                                tint = if (fav) Coral else Ink,
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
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
            AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
                Column(
                    Modifier.fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                        .navigationBarsPadding().padding(top = 28.dp, bottom = 10.dp),
                ) {
                    Text(
                        whenLong(cur.taken), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    val line = if (r.mode == ViewerMode.Bin) listOf(daysLeft(cur).let { if (it.isEmpty()) "In the Recycle bin" else "$it left" }, fmtSize(cur.size))
                    else listOfNotNull(place, megapixels(cur), fmtSize(cur.size))
                    Text(
                        line.joinToString(" · "), fontSize = 13.sp, color = Mute, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 12.dp, start = 8.dp, end = 8.dp),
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

@Composable
private fun Action(icon: ImageVector, label: String, hot: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.width(64.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(if (hot) Coral else CardC), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (hot) Color.Black else Ink, modifier = Modifier.size(20.dp))
        }
        Text(label, fontSize = 11.sp, color = Mute, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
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
                    setBackgroundColor(android.graphics.Color.BLACK)
                    setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v -> onChrome(v == View.VISIBLE) })
                }
            },
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        )
    }
}

