package com.ryhandd.searchscreenshot.ui

import android.app.Application
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.content.IntentCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ryhandd.searchscreenshot.App
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.core.Box as Area
import com.ryhandd.searchscreenshot.core.Page
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shows what is written on a picture that another app shares. Nothing of it is kept. It needs neither the photo permission
 * nor the lock, because nothing else of the app can be seen from here.
 */
class ReceiveActivity : AppActivity() {

    private val vm: ReceiveViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val picture = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            // Any other address would be opened with the rights of this app instead of those of the sender.
            ?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
        vm.read(picture)
        show { Received(this, picture, vm) }
    }
}

class ReceiveViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as App
    val opened = Opened()
    private var started = false

    fun read(picture: Uri?) {
        if (started) return
        started = true
        viewModelScope.launch {
            opened.picture = picture?.let { Images(app, app.db).open(it) }
            opened.gone = opened.picture == null
            if (picture == null || opened.gone) return@launch
            val page = pageOf(picture)
            if (page != null) opened.contents = withContext(Dispatchers.Default) { Contents(page) } else opened.failed = true
        }
    }

    private suspend fun pageOf(picture: Uri): Page? = try {
        app.ocr.read(picture).page
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("Receive", "The picture could not be read", e)
        null
    } catch (e: OutOfMemoryError) {
        Log.w("Receive", "The picture is too large", e)
        null
    }

    suspend fun covered(picture: Uri, parts: List<Area>): Uri? = app.copies.covered(picture, parts)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Received(activity: ReceiveActivity, picture: Uri?, vm: ReceiveViewModel) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val apps = remember { OtherApps(activity) { text -> scope.launch { snackbar.showSnackbar(activity.getString(text)) } } }
    var links by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val one = vm.opened
    BackHandler(one.covered != null) { one.covered = null }

    Box(Modifier.fillMaxSize().background(palette.paper).semantics { testTagsAsResourceId = true }) {
        PictureLayout(
            top = { TopBar(stringResource(R.string.receive_title), activity::finish) },
            picture = { PictureArea(one, emptyList(), "picture", R.string.receive_failed, it) },
            panel = { modifier, perRow ->
                Panel(
                    one, "", 0, if (one.gone) R.string.receive_again else R.string.receive_reading, perRow,
                    PictureActions(
                        copy = apps::copy,
                        links = { found -> if (found.size == 1) apps.openLink(found.first()) else links = found },
                        share = { picture?.let { apps.share(listOf(it)) } },
                        shareCovered = { parts ->
                            val copy = picture?.let { vm.covered(it, parts) }
                            if (copy != null) apps.share(listOf(copy)) else snackbar.showSnackbar(activity.getString(R.string.cover_failed))
                        },
                    ),
                    modifier,
                )
            },
        )
        if (links.isNotEmpty()) {
            LinksSheet(links, onOpen = { apps.openLink(it); links = emptyList() }, onDismiss = { links = emptyList() })
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().testTag("message"))
    }
}
