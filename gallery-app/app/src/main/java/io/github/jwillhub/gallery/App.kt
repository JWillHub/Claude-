package io.github.jwillhub.gallery

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun GalleryApp(vm: GalleryViewModel, access: Access, asked: Boolean, onRequest: () -> Unit, onSettings: () -> Unit) {
    GalleryTheme {
        // Android's own yes/no boxes (move to trash, restore, delete for good)
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
            val p = vm.pending
            vm.pending = null
            if (res.resultCode == Activity.RESULT_OK) p?.onDone?.invoke()
        }
        LaunchedEffect(vm.pending) {
            vm.pending?.let {
                try { launcher.launch(IntentSenderRequest.Builder(it.sender).build()) } catch (e: Exception) { vm.pending = null }
            }
        }

        val snack = remember { SnackbarHostState() }
        LaunchedEffect(vm.message) {
            val m = vm.message ?: return@LaunchedEffect
            vm.message = null
            snack.showSnackbar(m)
        }

        Box(Modifier.fillMaxSize().background(Bg)) {
            if (access == Access.None) {
                PermissionScreen(asked, onRequest, onSettings)
            } else {
                BackHandler(enabled = vm.canGoBack()) { vm.back() }
                MainTabs(vm, access, onRequest)
                // Each opened screen sits on top of the one before, so going back keeps your place.
                // Screens fade and settle in when opened, and fade away when closed, instead of cutting.
                StackHost(vm)
                val top = vm.stack.lastOrNull()
                AnimatedVisibility(
                    vm.selection.isNotEmpty() && top !is Route.Viewer && top !is Route.Editor,
                    enter = fadeIn(tween(260, easing = Glide)), exit = fadeOut(tween(220, easing = Glide)),
                    modifier = Modifier.align(Alignment.TopCenter),
                ) { SelectionBar(vm, inHidden = top is Route.Hidden) }
            }
            SnackbarHost(
                snack,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp),
            ) { d -> Snackbar(containerColor = Card2, contentColor = Ink) { Text(d.visuals.message) } }
        }
    }
}

@Suppress("unused")
private val clear = Color.Transparent

private class StackEntry(val index: Int, val route: Route) {
    val state = MutableTransitionState(false).apply { targetState = true }
}

@Composable
private fun StackHost(vm: GalleryViewModel) {
    val entries = remember { mutableStateListOf<StackEntry>() }
    val now = vm.stack.toList()
    LaunchedEffect(now) {
        // Closing screens play their fade-out, new ones start their fade-in
        entries.forEach { e -> if (now.getOrNull(e.index) != e.route) e.state.targetState = false }
        now.forEachIndexed { i, r -> if (entries.none { it.index == i && it.route == r && it.state.targetState }) entries += StackEntry(i, r) }
    }
    entries.toList().forEach { e ->
        key(e) {
            // The viewer does its own move (the photo grows out of the grid), so it skips the shared fade
            val viewer = e.route is Route.Viewer
            AnimatedVisibility(
                visibleState = e.state,
                enter = if (viewer) EnterTransition.None else
                    fadeIn(tween(360, easing = Glide)) + scaleIn(tween(420, easing = Glide), initialScale = 0.97f),
                exit = if (viewer) fadeOut(tween(1)) else
                    fadeOut(tween(260, easing = Glide)) + scaleOut(tween(300, easing = Glide), targetScale = 0.98f),
            ) {
                when (val r = e.route) {
                    is Route.Album -> AlbumScreen(r, vm)
                    Route.Hidden -> HiddenScreen(vm)
                    Route.Bin -> BinScreen(vm)
                    Route.Duplicates -> DuplicatesScreen(vm)
                    Route.LargeVideos -> LargeVideosScreen(vm)
                    is Route.Viewer -> ViewerScreen(r, vm)
                    is Route.Editor -> EditorScreen(r, vm)
                }
            }
            if (!e.state.targetState && e.state.isIdle && !e.state.currentState) {
                LaunchedEffect(Unit) { entries.remove(e) }
            }
        }
    }
}
