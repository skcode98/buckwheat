package com.danilkinkin.buckwheat

import com.danilkinkin.buckwheat.ui.PrimaryAction
import OverrideLocalize
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.danilkinkin.buckwheat.base.balloon.BalloonProvider
import com.danilkinkin.buckwheat.analytics.ANALYTICS_SHEET
import com.danilkinkin.buckwheat.data.AppLockViewModel
import com.danilkinkin.buckwheat.data.AppViewModel
import com.danilkinkin.buckwheat.data.PathState
import com.danilkinkin.buckwheat.data.db.DatabaseOpenFailure
import com.danilkinkin.buckwheat.data.db.DatabaseRecoveryInfo
import com.danilkinkin.buckwheat.data.db.DatabaseRecoveryState
import com.danilkinkin.buckwheat.di.landingScreenStoreKey
import com.danilkinkin.buckwheat.home.MainScreen
import com.danilkinkin.buckwheat.notifications.NOTIFICATION_DETAIL_SHEET
import com.danilkinkin.buckwheat.notifications.NotificationRoute
import com.danilkinkin.buckwheat.settings.LandingScreen
import com.danilkinkin.buckwheat.settings.restoreBackupFlow
import com.danilkinkin.buckwheat.ui.AppLockScreen
import com.danilkinkin.buckwheat.ui.Appearance
import com.danilkinkin.buckwheat.ui.BuckwheatTheme
import com.danilkinkin.buckwheat.ui.CategoryOverrides
import com.danilkinkin.buckwheat.ui.ProvideFeedbackPreferences
import com.danilkinkin.buckwheat.ui.syncTheme
import com.danilkinkin.buckwheat.util.locScreenOrientation
import com.danilkinkin.buckwheat.widget.WidgetIntents
import com.danilkinkin.buckwheat.accounts.methodChoices
import com.danilkinkin.buckwheat.settings.GOALS_SHEET
import com.danilkinkin.buckwheat.settings.LEFTOVER_LOG_SHEET
import com.danilkinkin.buckwheat.settings.RECURRING_PAYMENTS_SHEET
import com.danilkinkin.buckwheat.widget.voice.VoiceWidgetNotifications
import dagger.hilt.android.AndroidEntryPoint
import java.util.*
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import syncOverrideLocale

// preferencesDataStore() delegates cache one DataStore per delegate instance, so a plain
// top-level `by` would bind a single DataStore to whichever Context first touched it.
// Robolectric gives every test method a fresh Application with a fresh data dir, which
// would leave that cached instance writing into a directory the test framework already
// deleted (rename failures) and leaking values between tests. Keying the cache by
// applicationContext keeps production's one-instance-per-file behaviour while giving
// every test its own instance.
// WeakHashMap: entry (and its DataStore) becomes GC-eligible once the owning
// applicationContext is discarded — Robolectric creates a fresh Application per
// test, so a strong map would retain every test's Context/DataStore for the
// life of a shared test JVM. Production has one long-lived applicationContext,
// so behaviour there is unchanged.
private val dataStoreCache =
    Collections.synchronizedMap(WeakHashMap<Context, MutableMap<String, DataStore<Preferences>>>())
private val dataStoreCacheLock = Any()

private object DataStoreKeyRef {
    val key: Unit get() = Unit
}

private fun Context.dataStore(name: String): DataStore<Preferences> =
    synchronized(dataStoreCacheLock) {
        dataStoreCache
            .getOrPut(applicationContext) { mutableMapOf() }
            .getOrPut(name) {
                preferencesDataStore(name)
                    .getValue(applicationContext, DataStoreKeyRef::key)
            }
    }

val Context.budgetDataStore: DataStore<Preferences>
    get() = dataStore("budget")

val Context.settingsDataStore: DataStore<Preferences>
    get() = dataStore("settings")
internal var Context.appAppearance by mutableStateOf(Appearance())
internal var Context.appCategoryOverrides by mutableStateOf(CategoryOverrides.EMPTY)
val Context.appTheme get() = appAppearance.mode
var Context.appLocale: Locale? by mutableStateOf(null)
var Context.systemLocale: Locale? by mutableStateOf(null)
var Context.errorForReport: String? by mutableStateOf(null)

val LocalWindowSize = compositionLocalOf { WindowWidthSizeClass.Compact }
val LocalWindowInsets = compositionLocalOf { PaddingValues(0.dp) }

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    // Broke tests. Set to true for tests
    private val isDone: MutableState<Boolean> = mutableStateOf(false)
    private val isReady: MutableState<Boolean> = mutableStateOf(false)

    private val appLockViewModel: AppLockViewModel by viewModels()

    private val appViewModel: AppViewModel by viewModels()

    private val widgetEditor: com.danilkinkin.buckwheat.editor.EditorViewModel by viewModels()
    private val widgetSpends: com.danilkinkin.buckwheat.data.SpendsViewModel by viewModels()

    // Widget deep link: tapping a widget's data area starts MainActivity with an "open"
    // extra instead of a generic launch. Routes to the matching sheet, cold start and
    // already-running alike.
    private fun handleWidgetIntent(source: Intent?): Boolean {
        val open = source?.getStringExtra(WidgetIntents.EXTRA_OPEN) ?: return false
        source.removeExtra(WidgetIntents.EXTRA_OPEN)
        when (open) {
            WidgetIntents.OPEN_ANALYTICS -> appViewModel.openSheet(PathState(ANALYTICS_SHEET))
            GOALS_SHEET, LEFTOVER_LOG_SHEET, RECURRING_PAYMENTS_SHEET -> appViewModel.openSheet(PathState(open))
            "entry" -> {
                val route = source.getStringExtra(WidgetIntents.EXTRA_ROUTE) ?: return true
                source.removeExtra(WidgetIntents.EXTRA_ROUTE)
                val id = route.substringBefore(':').toLongOrNull() ?: return true
                val key = route.substringAfter(':', "")
                lifecycleScope.launch {
                    // Wait for the same persisted account state used by the editor on cold launch.
                    kotlinx.coroutines.withTimeoutOrNull(3000L) {
                        val accounts = kotlinx.coroutines.flow.combine(
                            widgetSpends.multiAccountEnabled, widgetSpends.accounts,
                        ) { enabled, list -> if (enabled) list else emptyList() }.first { it.isNotEmpty() }
                        val account = accounts.find { it.id == id && !it.archived } ?: return@withTimeoutOrNull
                        if (key in account.methodChoices() && appViewModel.sheetStates.value.isEmpty()) {
                            widgetEditor.selectWidgetPayment(id, key)
                        }
                    }
                }
            }
            else -> return false
        }
        return true
    }

    // Notification deep link: every notification carries a NotificationRoute payload,
    // so a tap opens its detail page with the full message instead of the bare home
    // screen. Cold start and already-running are handled alike (same pattern as above).
    private fun handleNotificationIntent(source: Intent?): Boolean {
        val intent = source ?: return false
        val payload = NotificationRoute.fromIntent(intent) ?: return false
        NotificationRoute.clear(intent)
        appViewModel.openSheet(
            PathState(
                name = NOTIFICATION_DETAIL_SHEET,
                args = mapOf("payload" to payload),
            )
        )
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetIntent(intent)
        handleNotificationIntent(intent)
    }

    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onStart() {
        super.onStart()
        appLockViewModel.checkSmartTimeout()
    }

    override fun onStop() {
        super.onStop()
        // Re-arm the app lock whenever the activity actually leaves the foreground. Skipped on
        // configuration changes (rotation), which also go through onStop without a real exit.
        if (!isChangingConfigurations) {
            appLockViewModel.armLock()
        }
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        val context = this.applicationContext
        WindowCompat.setDecorFitsSystemWindows(window, false)
        installSplashScreen().setKeepOnScreenCondition { !isDone.value }
        lifecycleScope.launch {
            context.settingsDataStore.data.first()
        }

        super.onCreate(savedInstanceState)
        // Optional Local AI mood refinement catches up when the app opens, if due and a
        // model is already installed; lightweight rules still run immediately on save.
        com.danilkinkin.buckwheat.mood.MoodAiScheduler.onAppOpened(context)

        // Opened from the voice widget's mic button (or its "permission needed" notification):
        // prompt for the microphone so the widget can work without ever opening the app again.
        // On API 33+, POST_NOTIFICATIONS is requested alongside it, otherwise the widget's
        // result and "permission needed" notifications are silently dropped.
        if (intent?.getBooleanExtra(VoiceWidgetNotifications.EXTRA_REQUEST_MIC_PERMISSION, false) == true) {
            intent.removeExtra(VoiceWidgetNotifications.EXTRA_REQUEST_MIC_PERMISSION)
            val permissions = buildList {
                add(Manifest.permission.RECORD_AUDIO)
                if (
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            micPermissionLauncher.launch(permissions.toTypedArray())
        }

        val widgetOpened = handleWidgetIntent(intent)
        val notificationOpened = handleNotificationIntent(intent)
        val openedFromIntent = widgetOpened || notificationOpened

        // Cold start only: a rotation, process restore or resume has a saved state and
        // must leave the user where they were. Deep links from the intent above already
        // opened their sheet, so the configured landing screen yields to them.
        if (savedInstanceState == null && !openedFromIntent) {
            val settingsDataStore = context.settingsDataStore
            lifecycleScope.launch {
                val landingScreen = LandingScreen.parse(
                    settingsDataStore.data.first()[landingScreenStoreKey],
                )
                landingScreen.sheet?.let { sheet ->
                    appViewModel.openSheet(PathState(sheet))
                }
            }
        }

        setContent {
            val localContext = LocalContext.current
            val activityResultRegistryOwner = LocalActivityResultRegistryOwner.current

            // Recents/overview snapshots must never show balances. While an app lock is
            // configured the whole activity is secure, not only the lock screen; the flag is
            // dropped again when the lock is removed.
            val appLockConfigured = appLockViewModel.hasPin && appLockViewModel.appLockEnabled
            DisposableEffect(appLockConfigured) {
                if (appLockConfigured) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                onDispose { }
            }

            LaunchedEffect(Unit) {
                syncTheme(localContext)
                syncOverrideLocale(localContext)
                // Hold the splash until the persisted lock state is loaded, otherwise
                // MainScreen renders (isLocked defaults false) before the lock applies.
                appLockViewModel.awaitInitialized()

                // App ready for work
                isReady.value = true
            }

            val widthSizeClass = calculateWindowSizeClass(this).widthSizeClass

            if (widthSizeClass == WindowWidthSizeClass.Compact) {
                locScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
            }

            val windowInsets = WindowInsets
                .systemBars
                .asPaddingValues()

            if (isReady.value && appLockViewModel.isInitialized) {
                BuckwheatTheme(dynamicColor = true) {
                    ProvideFeedbackPreferences {
                        OverrideLocalize {
                            BalloonProvider {
                                CompositionLocalProvider(
                                    LocalWindowSize provides widthSizeClass,
                                    LocalWindowInsets provides windowInsets,
                                ) {
                                    if (appLockViewModel.isLocked) {
                                        AppLockScreen(appLockViewModel)
                                    } else {
                                        MainScreen(activityResultRegistryOwner)
                                    }

                                    if (!appLockViewModel.isLocked) {
                                        val recoveryInfo by DatabaseRecoveryState.info.collectAsState()
                                        recoveryInfo?.let { info ->
                                            DatabaseRecoveryDialog(
                                                info = info,
                                                appViewModel = appViewModel,
                                                activityResultRegistryOwner = activityResultRegistryOwner,
                                                onDismiss = { DatabaseRecoveryState.dismiss() },
                                            )
                                        }
                                    }

                                    LaunchedEffect(Unit) {
                                        // App rendered and splash screen can be hidden
                                        isDone.value = true
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Explains a database open failure and points at the JSON backup restore. The unreadable
// file is already preserved on disk by the time this shows, so "start fresh" is safe and
// "restore backup" is the intended way back to the old data.
@Composable
private fun DatabaseRecoveryDialog(
    info: DatabaseRecoveryInfo,
    appViewModel: AppViewModel,
    activityResultRegistryOwner: ActivityResultRegistryOwner?,
    onDismiss: () -> Unit,
) {
    val launchRestore = restoreBackupFlow(
        onRestoreSuccess = onDismiss,
        appViewModel = appViewModel,
        activityResultRegistryOwner = activityResultRegistryOwner,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.database_recovery_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(
                    stringResource(
                        if (info.failure == DatabaseOpenFailure.KEY_UNAVAILABLE) {
                            R.string.database_recovery_key_unavailable
                        } else {
                            R.string.database_recovery_message
                        }
                    )
                )
                info.unreadableFile?.let { path ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.database_recovery_kept, path),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            PrimaryAction(onClick = launchRestore) {
                Text(stringResource(R.string.database_recovery_restore))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.database_recovery_start_fresh))
            }
        },
    )
}
