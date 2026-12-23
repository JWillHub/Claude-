@file:OptIn(ExperimentalFoundationApi::class)

package io.github.jwillhub.gallery

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** A full screen laid over another: it takes every touch so nothing underneath reacts. */
fun Modifier.blockTouches(): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent() }
}

@Composable
fun navBottom(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

@Composable
fun TitleBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding()
            .padding(start = if (onBack != null) 4.dp else 16.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text(
            title, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        actions()
    }
}

@Composable
fun RoundIcon(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.padding(start = 8.dp).size(38.dp).clip(CircleShape).background(CardC).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = Mute, modifier = Modifier.size(19.dp)) }
}

@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text,
        Modifier.clip(RoundedCornerShape(15.dp)).background(if (on) Ink else CardC).clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        color = if (on) Color.Black else Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
    )
}

@Composable
fun BottomPill(tab: Tab, onTab: (Tab) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 12.dp).fillMaxWidth().height(56.dp)
            .clip(RoundedCornerShape(28.dp)).background(CardC.copy(alpha = 0.95f)),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab.entries.forEach { t ->
            val on = t == tab
            Text(
                t.name,
                Modifier.clip(RoundedCornerShape(18.dp)).background(if (on) Coral else Color.Transparent)
                    .clickable { onTab(t) }.padding(horizontal = 16.dp, vertical = 8.dp),
                color = if (on) Color.Black else Mute,
                fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                fontSize = 14.sp,
            )
        }
    }
}

@Composable
fun Loading(text: String? = null) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = Coral)
        if (text != null) Text(text, color = Mute, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
    }
}

@Composable
fun Empty(title: String, body: String? = null) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (body != null) Text(body, color = Mute, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
    }
}

/** A run of the grid under one heading (a day, or a group like "You shared"). */
data class GridSection(val key: String, val label: String, val sub: String, val items: List<Media>, val big: Boolean = false)

fun daySections(items: List<Media>, prefix: String = "d"): List<GridSection> {
    val out = ArrayList<GridSection>()
    var day: java.time.LocalDate? = null
    var cur = ArrayList<Media>()
    val today = java.time.LocalDate.now()
    fun flush() {
        val d = day ?: return
        out += GridSection("$prefix${out.size}_$d", dayLabel(d, today), if (cur.size == 1) "1 item" else "${cur.size} items", cur)
    }
    for (m in items) {
        val d = localDate(m.taken)
        if (d != day) { flush(); day = d; cur = ArrayList() }
        cur += m
    }
    flush()
    return out
}

@Composable
fun MediaGrid(
    sections: List<GridSection>,
    vm: GalleryViewModel,
    onOpen: (Media) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    selectable: Boolean = true,
    badge: ((Media) -> String?)? = null,
    bottomPad: Dp = 100.dp,
    top: (LazyGridScope.() -> Unit)? = null,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        state = state,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = bottomPad + navBottom()),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        top?.invoke(this)
        sections.forEach { s ->
            item(key = "h:" + s.key, span = { GridItemSpan(maxLineSpan) }, contentType = "head") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = if (s.big) 18.dp else 12.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        s.label, fontSize = if (s.big) 17.sp else 13.sp,
                        fontWeight = if (s.big) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f),
                    )
                    Text(s.sub, color = Mute, fontSize = 13.sp)
                }
            }
            items(s.items, key = { s.key + ":" + it.id }, contentType = { "tile" }) { m ->
                Tile(m, vm, selectable, badge?.invoke(m)) { onOpen(m) }
            }
        }
    }
}

@Composable
fun Tile(m: Media, vm: GalleryViewModel, selectable: Boolean, badge: String?, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val selecting = selectable && vm.selection.isNotEmpty()
    val sel = selecting && m.id in vm.selection
    val model = remember(m.uri) { Thumb(m.uri) }
    Box(
        Modifier.aspectRatio(1f).clip(RoundedCornerShape(4.dp)).background(CardC)
            .combinedClickable(
                onClick = { if (selecting) vm.toggleSelect(m.id) else onOpen() },
                onLongClick = { if (selectable) vm.toggleSelect(m.id) },
            ),
    ) {
        AsyncImage(
            model = model, contentDescription = m.name, imageLoader = Thumbs.get(ctx),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().then(if (sel) Modifier.padding(9.dp).clip(RoundedCornerShape(6.dp)) else Modifier),
        )
        val label = badge ?: if (m.isVideo) fmtDuration(m.duration) else null
        if (label != null) {
            Text(
                label,
                Modifier.align(Alignment.BottomEnd).padding(horizontal = 5.dp, vertical = 3.dp),
                style = TextStyle(
                    fontFamily = Schibsted, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    shadow = Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 5f),
                ),
            )
        }
        if (!selecting && vm.isFavorite(m)) {
            Icon(
                Icons.Filled.Favorite, null, tint = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(12.dp),
            )
        }
        if (selecting) {
            Box(
                Modifier.align(Alignment.TopStart).padding(5.dp).size(21.dp).clip(CircleShape)
                    .background(if (sel) Coral else Color.Black.copy(alpha = 0.35f))
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (sel) Icon(Icons.Filled.Check, null, tint = Color.Black, modifier = Modifier.size(14.dp)) }
        }
    }
}

@Composable
fun SelectionBar(vm: GalleryViewModel, inHidden: Boolean, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    Row(
        modifier.fillMaxWidth().background(Bg).blockTouches().statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { vm.selection = emptySet() }) { Icon(Icons.Filled.Close, "Stop selecting") }
        Text("${vm.selection.size} selected", fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        IconButton(onClick = { vm.share(ctx, vm.selected()) }) { Icon(Icons.Filled.Share, "Share") }
        if (!inHidden) {
            val allFav = vm.selected().let { l -> l.isNotEmpty() && l.all { vm.isFavorite(it) } }
            IconButton(onClick = { vm.toggleFavorite(vm.selected()) }) {
                Icon(if (allFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorite")
            }
        }
        IconButton(onClick = { if (inHidden) vm.unhide(vm.selected()) else vm.hide(vm.selected()) }) {
            Icon(if (inHidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, if (inHidden) "Unhide" else "Hide")
        }
        IconButton(onClick = { vm.trash(vm.selected()) }) { Icon(Icons.Filled.Delete, "Delete") }
    }
}

@Composable
fun SubScreen(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Bg).blockTouches()) {
        Column(Modifier.fillMaxSize()) { content() }
    }
}

@Suppress("unused")
@Composable
fun SpacerH(h: Dp) = Spacer(Modifier.height(h))
