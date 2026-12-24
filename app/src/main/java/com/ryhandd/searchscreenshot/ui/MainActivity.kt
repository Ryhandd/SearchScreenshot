package com.ryhandd.searchscreenshot.ui

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_IMAGES
import android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.core.view.WindowCompat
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

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    /** Library texts, such as the calendar, follow the language of the app instead of the phone. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        applyOverrideConfiguration(Configuration().apply { setLocale(Indonesian) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { vm.lock.enabled.collect { hideFromRecents(it) } }
        lifecycleScope.launch {
            // Android only lets it start while the app is visible.
            repeatOnLifecycle(Lifecycle.State.STARTED) { vm.longScan.collect { if (it) ScanService.start(this@MainActivity) } }
        }
        setContent {
            val theme by vm.looks.theme.collectAsStateWithLifecycle()
            val dark = theme.isDark()
            SideEffect { matchBars(dark) }
            AppTheme(dark) { Root(this, vm) }
        }
    }

    /** The clock and the buttons of Android lie on top of the app, so they have to stand out from it. */
    private fun matchBars(dark: Boolean) = WindowCompat.getInsetsController(window, window.decorView).run {
        isAppearanceLightStatusBars = !dark
        isAppearanceLightNavigationBars = !dark
    }

    override fun onStart() {
        super.onStart()
        vm.refreshAccess()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.lock.lockNow()
    }

    /** A locked app must not show its content in the list of recent apps either. */
    private fun hideFromRecents(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!hide)
        else window.setFlags(if (hide) FLAG_SECURE else 0, FLAG_SECURE)
    }

    val canAskForPhotos: Boolean
        get() = shouldShowRequestPermissionRationale(if (Build.VERSION.SDK_INT >= 33) READ_MEDIA_IMAGES else READ_EXTERNAL_STORAGE)

    /** Returns false when no app can handle it. */
    fun start(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

/** [depth] tells which way a screen slides in. */
private sealed class Screen(val depth: Int) {
    data object Welcome : Screen(0)
    data object Search : Screen(1)
    data object Settings : Screen(2)
    data class Detail(val id: Long) : Screen(2)
}

private val PhotoPermissions = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(READ_MEDIA_IMAGES)
    else -> arrayOf(READ_EXTERNAL_STORAGE)
}

private const val SOURCE = "https://github.com/Ryhandd/SearchScreenshot"

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Root(activity: MainActivity, vm: MainViewModel) {
    // Not tied to the lifecycle: the lock has to be in place before the first frame after coming back.
    val locked by vm.lock.locked.collectAsState()
    val access by vm.access.collectAsStateWithLifecycle()
    val opened by vm.opened.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()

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

    // ---- photo access ----

    val permission = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        vm.refreshAccess()
        denied = vm.access.value == Access.NONE
        canAsk = activity.canAskForPhotos
    }
    fun openPhoneSettings() {
        activity.start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
    }

    val longScan by vm.longScan.collectAsStateWithLifecycle(false)
    val notifications = rememberLauncherForActivityResult(RequestPermission()) { }
    LaunchedEffect(longScan, locked) {
        if (Build.VERSION.SDK_INT >= 33 && longScan && !locked && vm.mayAskForNotifications()) notifications.launch(POST_NOTIFICATIONS)
    }

    // ---- trash ----

    /** The screenshot in the system's dialog: positive on its way to the trash, negative on its way back. */
    var moving by rememberSaveable { mutableLongStateOf(0L) }
    /** The one that can still be brought back with a tap. */
    var trashed by rememberSaveable { mutableStateOf<Long?>(null) }
    val trash = rememberLauncherForActivityResult(StartIntentSenderForResult()) { result ->
        val id = moving
        moving = 0L
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        if (id > 0) {
            vm.trashed(id)
            trashed = id
        } else if (id < 0) {
            vm.restored()
        }
    }
    fun move(id: Long, toTrash: Boolean) {
        if (moving != 0L) return
        moving = if (toTrash) id else -id
        val request = MediaStore.createTrashRequest(activity.contentResolver, listOf(Shot.uriOf(id)), toTrash)
        trash.launch(IntentSenderRequest.Builder(request.intentSender).build())
    }
    LaunchedEffect(trashed) {
        val id = trashed ?: return@LaunchedEffect
        val answer = snackbar.showSnackbar(
            activity.getString(R.string.trashed), activity.getString(R.string.undo), duration = SnackbarDuration.Long,
        )
        if (answer == SnackbarResult.ActionPerformed) move(id, toTrash = false)
        trashed = null
    }

    // ---- what a screenshot is good for ----

    fun copy(text: String) {
        activity.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(activity.getString(R.string.app_name), text))
        // Since Android 13 the system shows its own confirmation.
        if (Build.VERSION.SDK_INT < 33) say(R.string.copied)
    }

    fun openLink(link: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE)
        if (!activity.start(intent)) say(R.string.no_app_for_link)
    }

    fun share(shot: Shot) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, shot.uri)
            clipData = ClipData.newUri(activity.contentResolver, shot.name, shot.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activity.start(Intent.createChooser(send, null))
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
                            vm = vm,
                            onOpen = { vm.open(it) },
                            onSettings = { settings = true },
                            onPeriod = { choosingPeriod = true },
                            onMoreAccess = { permission.launch(PhotoPermissions) },
                        )
                    }
                    Screen.Settings -> {
                        BackHandler { settings = false }
                        SettingsScreen(
                            vm,
                            SettingsActions(
                                back = { settings = false },
                                lock = { on -> vm.lock.setEnabled(activity, on) },
                                phoneSecurity = { activity.start(Intent(Settings.ACTION_SECURITY_SETTINGS)) },
                                access = { if (access == Access.PARTIAL) permission.launch(PhotoPermissions) else openPhoneSettings() },
                                source = { openLink(SOURCE) },
                            ),
                        )
                    }
                    is Screen.Detail -> {
                        BackHandler { vm.open(null) }
                        DetailScreen(
                            vm,
                            shown.id,
                            DetailActions(
                                back = { vm.open(null) },
                                copy = ::copy,
                                links = { found -> if (found.size == 1) openLink(found.first()) else links = found },
                                share = ::share,
                                delete = { move(it.id, toTrash = true) },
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
                LinksSheet(links, onOpen = { openLink(it); links = emptyList() }, onDismiss = { links = emptyList() })
            }
            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .testTag("message"),
            )
        }
    }
}
