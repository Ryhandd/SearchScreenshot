package com.ryhandd.searchscreenshot.ui

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ryhandd.searchscreenshot.R
import com.ryhandd.searchscreenshot.core.Period
import com.ryhandd.searchscreenshot.data.MediaScreens.Access
import com.ryhandd.searchscreenshot.data.Shot
import com.ryhandd.searchscreenshot.scan.ScanService
import kotlinx.coroutines.launch

class MainActivity : AppActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { vm.lock.enabled.collect { hideFromRecents(it) } }
        lifecycleScope.launch {
            // Android only lets it start while the app is visible.
            repeatOnLifecycle(Lifecycle.State.STARTED) { vm.longScan.collect { if (it) ScanService.start(this@MainActivity) } }
        }
        show { Root(this, vm) }
    }

    override fun onStart() {
        // The lock has to be in place before anything is drawn.
        vm.lock.returned()
        super.onStart()
        vm.refreshAccess()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.lock.left()
    }

    /** A locked app must not show its content in the list of recent apps either. */
    private fun hideFromRecents(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!hide)
        else window.setFlags(if (hide) FLAG_SECURE else 0, FLAG_SECURE)
    }

    val canAskForPhotos: Boolean
        get() = shouldShowRequestPermissionRationale(if (Build.VERSION.SDK_INT >= 33) READ_MEDIA_IMAGES else READ_EXTERNAL_STORAGE)
}

/** [depth] tells which way a screen slides in. */
private sealed class Screen(val depth: Int) {
    data object Welcome : Screen(0)
    data object Search : Screen(1)
    data object Settings : Screen(2)
    data class Clean(val cleanup: Cleanup) : Screen(3)
    data class Detail(val id: Long) : Screen(4)
}

private val PhotoPermissions = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(READ_MEDIA_IMAGES)
    else -> arrayOf(READ_EXTERNAL_STORAGE)
}

private const val SOURCE = "https://github.com/Ryhandd/SearchScreenshot"

/** Android passes the whole list around in one message, which has to stay small. Whoever has more to delete does it in turns. */
private const val MOST_AT_ONCE = 1000

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Root(activity: MainActivity, vm: MainViewModel) {
    // Not tied to the lifecycle: the lock has to be in place before the first frame after coming back.
    val locked by vm.lock.locked.collectAsState()
    val access by vm.access.collectAsStateWithLifecycle()
    val opened by vm.opened.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val screens = rememberSaveableStateHolder()
    var settings by rememberSaveable { mutableStateOf(false) }
    var choosingPeriod by rememberSaveable { mutableStateOf(false) }
    var choosingRange by rememberSaveable { mutableStateOf(false) }
    var links by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var canAsk by rememberSaveable { mutableStateOf(true) }

    fun say(text: Int) {
        scope.launch { snackbar.showSnackbar(activity.getString(text)) }
    }
    val apps = remember { OtherApps(activity, ::say) }

    // ---- photo access ----

    val permission = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        vm.refreshAccess()
        denied = vm.access.value == Access.NONE
        canAsk = activity.canAskForPhotos
    }
    fun openPhoneSettings() {
        apps.start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
    }

    val longScan by vm.longScan.collectAsStateWithLifecycle(false)
    val notifications = rememberLauncherForActivityResult(RequestPermission()) { }
    LaunchedEffect(longScan, locked) {
        if (Build.VERSION.SDK_INT >= 33 && longScan && !locked && vm.mayAskForNotifications()) notifications.launch(POST_NOTIFICATIONS)
    }

    // ---- trash ----

    /** The screenshots in the system's dialog, on their way to the trash or [back] from it. */
    var moving by rememberSaveable { mutableStateOf(LongArray(0)) }
    var back by rememberSaveable { mutableStateOf(false) }
    /** Those that can still be brought back with a tap. */
    var trashed by rememberSaveable { mutableStateOf(LongArray(0)) }
    val trash = rememberLauncherForActivityResult(StartIntentSenderForResult()) { result ->
        val ids = moving
        moving = LongArray(0)
        if (result.resultCode != Activity.RESULT_OK || ids.isEmpty()) return@rememberLauncherForActivityResult
        if (back) {
            vm.restored()
        } else {
            vm.trashed(ids.toList())
            trashed = ids
        }
    }
    fun move(ids: List<Long>, toTrash: Boolean) {
        if (moving.isNotEmpty() || ids.isEmpty()) return
        val some = ids.take(MOST_AT_ONCE)
        moving = some.toLongArray()
        back = !toTrash
        val request = MediaStore.createTrashRequest(activity.contentResolver, some.map(Shot::uriOf), toTrash)
        trash.launch(IntentSenderRequest.Builder(request.intentSender).build())
    }
    LaunchedEffect(trashed) {
        val ids = trashed
        if (ids.isEmpty()) return@LaunchedEffect
        val text = if (ids.size == 1) activity.getString(R.string.trashed) else activity.getString(R.string.trashed_many, number(ids.size))
        val answer = snackbar.showSnackbar(text, activity.getString(R.string.undo), duration = SnackbarDuration.Long)
        if (answer == SnackbarResult.ActionPerformed) move(ids.toList(), toTrash = false)
        trashed = LongArray(0)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(palette.paper)
            .semantics { testTagsAsResourceId = true },
    ) {
        // While locked there is nothing else on the screen, not even underneath.
        if (locked) {
            LockScreen { vm.lock.unlock(activity) }
        } else {
            val screen: Screen = when {
                access == Access.NONE -> Screen.Welcome
                opened != null -> Screen.Detail(opened!!)
                vm.cleanup != null -> Screen.Clean(vm.cleanup!!)
                settings -> Screen.Settings
                else -> Screen.Search
            }
            AnimatedContent(
                targetState = screen,
                transitionSpec = {
                    val side = if (targetState.depth >= initialState.depth) 1 else -1
                    val enter = fadeIn(tween(200)) + slideInHorizontally(tween(240)) { side * it / 10 }
                    val exit = fadeOut(tween(120)) + slideOutHorizontally(tween(240)) { -side * it / 10 }
                    enter togetherWith exit
                },
                label = "screen",
            ) { shown ->
                when (shown) {
                    Screen.Welcome -> WelcomeScreen(denied, canAsk, { permission.launch(PhotoPermissions) }, ::openPhoneSettings)
                    Screen.Search -> screens.SaveableStateProvider("search") {
                        SearchScreen(
                            vm,
                            SearchActions(
                                open = { id, list -> vm.open(id, list.map { it.id }) },
                                settings = { settings = true },
                                period = { choosingPeriod = true },
                                moreAccess = { permission.launch(PhotoPermissions) },
                                share = { shots -> apps.share(shots.map { it.uri }) },
                                delete = { shots -> move(shots.map { it.id }, toTrash = true) },
                            ),
                        )
                    }
                    Screen.Settings -> {
                        BackHandler { settings = false }
                        SettingsScreen(
                            vm,
                            SettingsActions(
                                back = { settings = false },
                                lock = { on -> vm.lock.setEnabled(activity, on) },
                                phoneSecurity = { apps.start(Intent(Settings.ACTION_SECURITY_SETTINGS)) },
                                access = { if (access == Access.PARTIAL) permission.launch(PhotoPermissions) else openPhoneSettings() },
                                cleanup = vm::cleanUp,
                                source = { apps.openLink(SOURCE) },
                            ),
                        )
                    }
                    is Screen.Clean -> {
                        BackHandler { vm.cleanedUp() }
                        CleanupScreen(
                            vm,
                            shown.cleanup,
                            CleanupActions(
                                back = vm::cleanedUp,
                                open = { id, list -> vm.open(id, list.map { it.id }) },
                                delete = { shots -> move(shots.map { it.id }, toTrash = true) },
                            ),
                        )
                    }
                    is Screen.Detail -> {
                        BackHandler { vm.close() }
                        DetailScreen(
                            vm,
                            shown.id,
                            DetailActions(
                                back = vm::close,
                                copy = apps::copy,
                                links = { found -> if (found.size == 1) apps.openLink(found.first()) else links = found },
                                share = { apps.share(listOf(it)) },
                                delete = { move(listOf(it), toTrash = true) },
                                coverFailed = { say(R.string.cover_failed) },
                            ),
                        )
                    }
                }
            }

            if (choosingPeriod) {
                PeriodSheet(
                    selected = period,
                    onSelect = { vm.show(it); choosingPeriod = false },
                    onCustom = { choosingPeriod = false; choosingRange = true },
                    onDismiss = { choosingPeriod = false },
                )
            }
            if (choosingRange) {
                RangeDialog(
                    initial = (period as? Period.Custom)?.range,
                    onSelect = { vm.show(Period.Custom(it)); choosingRange = false },
                    onDismiss = { choosingRange = false },
                )
            }
            if (links.isNotEmpty()) {
                LinksSheet(links, onOpen = { apps.openLink(it); links = emptyList() }, onDismiss = { links = emptyList() })
            }
            // Some screens have buttons down there, which must stay within reach.
            val buttons = screen is Screen.Clean || screen == Screen.Search && selected.isNotEmpty()
            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .padding(bottom = if (buttons) 80.dp else 0.dp)
                    .testTag("message"),
            )
        }
    }
}
