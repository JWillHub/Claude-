package io.github.jwillhub.gallery

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
                // Each opened screen sits on top of the one before, so going back keeps your place
                vm.stack.forEachIndexed { i, r ->
                    key(i, r) {
                        when (r) {
                            is Route.Album -> AlbumScreen(r, vm)
                            Route.Hidden -> HiddenScreen(vm)
                            Route.Bin -> BinScreen(vm)
                            Route.Duplicates -> DuplicatesScreen(vm)
                            Route.LargeVideos -> LargeVideosScreen(vm)
                            is Route.Viewer -> ViewerScreen(r, vm)
                            is Route.Editor -> EditorScreen(r, vm)
                        }
                    }
                }
                val top = vm.stack.lastOrNull()
                if (vm.selection.isNotEmpty() && top !is Route.Viewer && top !is Route.Editor) {
                    SelectionBar(vm, inHidden = top is Route.Hidden, modifier = Modifier.align(Alignment.TopCenter))
                }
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
