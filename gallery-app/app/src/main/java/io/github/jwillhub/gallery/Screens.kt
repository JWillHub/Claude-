@file:OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package io.github.jwillhub.gallery

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage

@Composable
fun PermissionScreen(asked: Boolean, onRequest: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Bg).padding(32.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Gallery", fontSize = 44.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "To show your photos and videos, Gallery needs to see them. Nothing leaves your phone.",
            color = Mute, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        Button(onClick = onRequest, colors = ButtonDefaults.buttonColors(containerColor = Coral, contentColor = Color.Black)) {
            Text("Allow access", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        if (asked) {
            TextButton(onClick = onSettings, modifier = Modifier.padding(top = 8.dp)) {
                Text("Open app settings", color = Coral, fontSize = 15.sp)
            }
        }
    }
}

@Composable
fun MainTabs(vm: GalleryViewModel, access: Access, onRequest: () -> Unit) {
    val holder = rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize().background(Bg)) {
        holder.SaveableStateProvider(vm.tab.name) {
            when (vm.tab) {
                Tab.Photos -> PhotosTab(vm, access, onRequest)
                Tab.Albums -> AlbumsTab(vm)
                Tab.Search -> SearchTab(vm)
                Tab.Shared -> SharedTab(vm)
            }
        }
        BottomPill(vm.tab, { vm.selection = emptySet(); vm.tab = it }, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
fun PhotosTab(vm: GalleryViewModel, access: Access, onRequest: () -> Unit) {
    val list = vm.photos
    val sections = remember(list) { daySections(list) }
    Column(Modifier.fillMaxSize()) {
        TitleBar("Photos") { RoundIcon(Icons.Filled.Search, "Search") { vm.tab = Tab.Search } }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) { Filter.entries.forEach { f -> Chip(f.name, vm.filter == f) { vm.filter = f } } }
        if (access == Access.Partial) {
            Row(
                Modifier.padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(CardC).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("You let Gallery see only some photos.", fontSize = 14.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onRequest) { Text("Allow all", color = Coral, fontWeight = FontWeight.Bold) }
            }
        }
        when {
            !vm.loaded -> Loading()
            list.isEmpty() -> Empty(
                when (vm.filter) {
                    Filter.All -> "No photos yet"
                    Filter.Videos -> "No videos"
                    Filter.Favorites -> "No favorites yet"
                    Filter.Screenshots -> "No screenshots"
                },
                if (vm.filter == Filter.Favorites) "Tap the heart on a photo to add it here." else null,
            )
            else -> MediaGrid(sections, vm, onOpen = { vm.openViewer(list, it) })
        }
    }
}

@Composable
fun AlbumsTab(vm: GalleryViewModel) {
    val ctx = LocalContext.current
    val albums = vm.albums
    Column(Modifier.fillMaxSize()) {
        TitleBar("Albums")
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 100.dp + navBottom()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(albums, key = { "a" + it.id }) { a ->
                Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { vm.open(Route.Album(a.id, a.name)) }) {
                    AsyncImage(
                        model = remember(a.cover.uri) { Thumb(a.cover.uri, 512) }, contentDescription = a.name,
                        imageLoader = Thumbs.get(ctx), contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(CardC),
                    )
                    Text(a.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                    Text(if (a.count == 1) "1 item" else "${a.count} items", fontSize = 12.sp, color = Mute)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("More", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.clip(RoundedCornerShape(14.dp)).background(CardC)) {
                    MoreRow(Icons.Filled.Lock, "Hidden", "Fingerprint") { vm.open(Route.Hidden) }
                    MoreRow(
                        Icons.Filled.Delete, "Recycle bin",
                        if (vm.trashed.isEmpty()) "Empty" else "${vm.trashed.size} · 30 days",
                    ) { vm.open(Route.Bin) }
                    MoreRow(
                        Icons.Filled.ContentCopy, "Duplicates",
                        vm.duplicates?.let { d -> d.sumOf { it.size - 1 }.let { n -> if (n == 0) "None" else "$n found" } } ?: "Check",
                    ) { vm.open(Route.Duplicates) }
                    MoreRow(
                        Icons.Filled.Movie, "Large videos",
                        vm.largeVideos.let { l -> if (l.isEmpty()) "None" else fmtSize(l.sumOf { it.size }) },
                        last = true,
                    ) { vm.open(Route.LargeVideos) }
                }
            }
        }
    }
}

@Composable
private fun MoreRow(icon: ImageVector, title: String, sub: String, last: Boolean = false, onClick: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = Mute, modifier = Modifier.size(20.dp))
            Text(title, fontSize = 15.sp, modifier = Modifier.padding(start = 12.dp).weight(1f))
            Text(sub, fontSize = 13.sp, color = Mute)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Mute, modifier = Modifier.padding(start = 4.dp).size(18.dp))
        }
        if (!last) Box(Modifier.fillMaxWidth().padding(start = 46.dp).height(1.dp).background(Line))
    }
}

@Composable
fun AlbumScreen(r: Route.Album, vm: GalleryViewModel) {
    val list = remember(vm.visible, r.bucketId) { vm.visible.filter { it.bucketId == r.bucketId } }
    val sections = remember(list) { daySections(list) }
    SubScreen {
        TitleBar(r.name, onBack = vm::back) { Text("${list.size}", color = Mute, fontSize = 14.sp) }
        if (list.isEmpty()) Empty("This album is empty") else MediaGrid(sections, vm, onOpen = { vm.openViewer(list, it) }, bottomPad = 24.dp)
    }
}

@Composable
fun SearchTab(vm: GalleryViewModel) {
    val results = vm.searchResults
    Column(Modifier.fillMaxSize()) {
        TitleBar("Search")
        TextField(
            value = vm.query,
            onValueChange = { vm.query = it },
            placeholder = { Text("Months, years, albums, file names", color = Mute) },
            leadingIcon = { Icon(Icons.Filled.Search, null, tint = Mute) },
            trailingIcon = {
                if (vm.query.isNotEmpty()) androidx.compose.material3.IconButton(onClick = { vm.query = "" }) { Icon(Icons.Filled.Close, "Clear") }
            },
            singleLine = true,
            shape = RoundedCornerShape(26.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = CardC, unfocusedContainerColor = CardC,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                cursorColor = Coral, focusedTextColor = Ink, unfocusedTextColor = Ink,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )
        when {
            vm.query.isBlank() -> SearchIdeas(vm)
            results.isEmpty() -> Empty("Nothing matches \"${vm.query.trim()}\"", "Try a month like \"dec 2025\", an album name, or part of a file name.")
            else -> {
                val sections = remember(results) { daySections(results) }
                MediaGrid(sections, vm, onOpen = { vm.openViewer(results, it) }, top = {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            if (results.size == 1) "1 result" else "${results.size} results",
                            color = Mute, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp, top = 10.dp),
                        )
                    }
                })
            }
        }
    }
}

@Composable
private fun SearchIdeas(vm: GalleryViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 110.dp + navBottom())) {
        IdeaGroup("Kinds", listOf("Videos" to "videos", "Screenshots" to "screenshot", "Photos" to "photos"), vm)
        IdeaGroup("Months", vm.months.take(24).map { (m, n) -> "$m · $n" to m }, vm)
        IdeaGroup("Albums", vm.albums.take(30).map { it.name to it.name }, vm)
    }
}

@Composable
private fun IdeaGroup(title: String, chips: List<Pair<String, String>>, vm: GalleryViewModel) {
    if (chips.isEmpty()) return
    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        chips.forEach { (label, q) -> Chip(label, false) { vm.query = q } }
    }
}

@Composable
fun SharedTab(vm: GalleryViewModel) {
    val mine = vm.sharedByMe
    val others = vm.received
    val sections = remember(mine, others) {
        buildList {
            if (mine.isNotEmpty()) add(GridSection("mine", "You shared", "${mine.size}", mine, big = true))
            if (others.isNotEmpty()) {
                add(GridSection("othersTitle", "From messages, downloads and other apps", "${others.size}", emptyList(), big = true))
                addAll(daySections(others, "o"))
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        TitleBar("Shared")
        if (!vm.loaded) Loading()
        else if (sections.isEmpty()) Empty(
            "Nothing shared yet",
            "Photos you share from Gallery, and ones you get in messages or downloads, show up here.",
        )
        else MediaGrid(sections, vm, onOpen = { m -> vm.openViewer(if (mine.any { it.id == m.id }) mine else others, m) })
    }
}

@Composable
fun BinScreen(vm: GalleryViewModel) {
    val list = vm.trashed
    SubScreen {
        TitleBar("Recycle bin", onBack = vm::back) {
            if (list.isNotEmpty()) TextButton(onClick = { vm.deleteForever(list) }) { Text("Empty", color = Coral, fontWeight = FontWeight.Bold) }
        }
        Text(
            "Things you delete wait here for 30 days, then Android removes them for good. Tap one to restore it.",
            color = Mute, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (list.isEmpty()) Empty("The Recycle bin is empty")
        else MediaGrid(
            listOf(GridSection("bin", if (list.size == 1) "1 item" else "${list.size} items", fmtSize(list.sumOf { it.size }), list)),
            vm, selectable = false, badge = { daysLeft(it) }, bottomPad = 24.dp,
            onOpen = { vm.openViewer(list, it, ViewerMode.Bin) },
        )
    }
}

@Composable
fun LargeVideosScreen(vm: GalleryViewModel) {
    val list = vm.largeVideos
    SubScreen {
        TitleBar("Large videos", onBack = vm::back)
        if (list.isEmpty()) Empty("No large videos", "Videos over 50 MB show up here.")
        else MediaGrid(
            listOf(GridSection("big", "${list.size} videos over 50 MB", fmtSize(list.sumOf { it.size }), list)),
            vm, badge = { fmtSize(it.size) }, bottomPad = 24.dp,
            onOpen = { vm.openViewer(list, it) },
        )
    }
}

@Composable
fun DuplicatesScreen(vm: GalleryViewModel) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { if (vm.duplicates == null) vm.findDuplicates() }
    val groups = vm.duplicates
    SubScreen {
        TitleBar("Duplicates", onBack = vm::back)
        when {
            groups == null -> Loading("Looking for exact copies")
            groups.isEmpty() -> Empty("No duplicates", "No exact copies of the same photo or video.")
            else -> LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp + navBottom()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    val extra = groups.sumOf { it.size - 1 }
                    val free = groups.sumOf { (it.size - 1) * it.first().size }
                    Text(
                        "$extra extra copies. Deleting them frees about ${fmtSize(free)}.",
                        color = Mute, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
                items(groups, key = { "g" + it.first().id }) { g ->
                    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(CardC).padding(12.dp)) {
                        Text("${g.size} copies · ${fmtSize(g.first().size)} each", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(g.map { it.bucket.ifBlank { "Other" } }.distinct().joinToString(", "), color = Mute, fontSize = 12.sp)
                        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            g.take(4).forEachIndexed { i, m ->
                                Box(Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)).background(Card2).clickable { vm.openViewer(g, m) }) {
                                    AsyncImage(
                                        model = remember(m.uri) { Thumb(m.uri) }, contentDescription = m.name,
                                        imageLoader = Thumbs.get(ctx), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                                    )
                                    if (i == 0) Text(
                                        "Keep", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.Black,
                                        modifier = Modifier.align(Alignment.TopStart).padding(4.dp).clip(RoundedCornerShape(6.dp))
                                            .background(Coral).padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = { vm.trash(g.drop(1)) },
                            colors = ButtonDefaults.buttonColors(containerColor = Card2, contentColor = Ink),
                        ) { Text(if (g.size == 2) "Delete the copy" else "Delete ${g.size - 1} copies", fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

@Composable
fun HiddenScreen(vm: GalleryViewModel) {
    val ctx = LocalContext.current
    val unlock = { (ctx.findActivity() as? FragmentActivity)?.let { a -> Lock.ask(a, "Open Hidden") { vm.hiddenUnlocked = true } } }
    LaunchedEffect(Unit) { if (!vm.hiddenUnlocked) unlock() }
    val list = vm.hiddenItems
    SubScreen {
        TitleBar("Hidden", onBack = vm::back)
        if (!vm.hiddenUnlocked) {
            Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(CardC), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Fingerprint, null, tint = Coral, modifier = Modifier.size(38.dp))
                }
                Text("Hidden is locked", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
                Spacer(Modifier.height(16.dp))
                Button(onClick = { unlock() }, colors = ButtonDefaults.buttonColors(containerColor = Coral, contentColor = Color.Black)) {
                    Text("Unlock", fontWeight = FontWeight.Bold)
                }
            }
        } else {
            Text(
                "Hidden from Gallery only. Samsung's Gallery and other apps can still show these. Hold one to unhide it.",
                color = Mute, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            if (list.isEmpty()) Empty("Nothing hidden", "Hold a photo, or open it and use the menu, to hide it.")
            else MediaGrid(daySections(list, "x"), vm, bottomPad = 24.dp, onOpen = { vm.openViewer(list, it, ViewerMode.Hidden) })
        }
    }
}

@Suppress("unused")
private val spacer = Modifier.width(0.dp)
