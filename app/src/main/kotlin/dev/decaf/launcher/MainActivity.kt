package dev.decaf.launcher

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.decaf.launcher.core.data.db.FeedCardType
import dev.decaf.launcher.core.data.db.HomeWidgetEntity
import dev.decaf.launcher.core.data.workspace.WidgetBounds
import dev.decaf.launcher.core.data.workspace.WorkspaceReconciler
import dev.decaf.launcher.core.feed.ContactsHelper
import dev.decaf.launcher.core.feed.FeedCardRules
import dev.decaf.launcher.core.theme.DecafLauncherTheme
import dev.decaf.launcher.core.theme.HctColorEngine
import dev.decaf.launcher.core.widgets.widgetPxToDp
import dev.decaf.launcher.ui.feed.WidgetChoiceUi
import dev.decaf.launcher.ui.workspace.LauncherScreen
import dev.decaf.launcher.ui.workspace.WidgetAddTarget
import dev.decaf.launcher.ui.workspace.WidgetPlacedEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private data class PendingWidgetAdd(
        val appWidgetId: Int,
        val choice: WidgetChoiceUi,
        val target: WidgetAddTarget,
    )

    private val app: DecafLauncherApp
        get() = application as DecafLauncherApp

    private var pendingWidgetAdd: PendingWidgetAdd? = null
    private var hasContactsPermissionState by mutableStateOf(false)
    private var homeResetSignal by mutableLongStateOf(0L)
    private var nextWidgetPlacedEventId = 0L
    private var widgetPlacedEvent by mutableStateOf<WidgetPlacedEvent?>(null)

    private lateinit var bindWidgetLauncher: ActivityResultLauncher<Intent>
    private lateinit var configureWidgetLauncher: ActivityResultLauncher<Intent>
    private lateinit var contactsPermissionLauncher: ActivityResultLauncher<String>
    private lateinit var notificationsPermissionLauncher: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        hasContactsPermissionState = ContactsHelper.hasContactsPermission(this)
        registerActivityResultLaunchers()

        setContent {
            val bundle by app.wallpaperRepository.renderBundle.collectAsStateWithLifecycle()
            val prefs by app.workspaceRepository.launcherPreferences.collectAsStateWithLifecycle()
            val settings by app.settingsStore.settings.collectAsStateWithLifecycle()
            val isSystemDark = isSystemInDarkTheme()

            LaunchedEffect(isSystemDark) {
                app.wallpaperRepository.updateSystemDarkMode(isSystemDark)
            }

            LaunchedEffect(settings.allowRotation) {
                requestedOrientation = if (settings.allowRotation) {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
            }

            val dynamicColorScheme = remember(
                bundle.config.selectedSeedArgb,
                bundle.config.mood,
                bundle.config.schemeStyle,
                isSystemDark,
            ) {
                HctColorEngine.buildExpressiveColorScheme(
                    seedArgb = bundle.config.selectedSeedArgb,
                    mood = bundle.config.mood,
                    style = bundle.config.schemeStyle,
                    isSystemDark = isSystemDark,
                )
            }

            DecafLauncherTheme(
                colorScheme = dynamicColorScheme,
                preferStandardMotion = prefs.preferStandardMotion,
            ) {
                LauncherScreen(
                    wallpaperRepository = app.wallpaperRepository,
                    appsRepository = app.appsRepository,
                    workspaceRepository = app.workspaceRepository,
                    iconPackManager = app.iconPackManager,
                    searchIndexEngine = app.searchIndexEngine,
                    feedRepository = app.feedRepository,
                    widgetHost = app.widgetHost,
                    settingsStore = app.settingsStore,
                    layoutBackupManager = app.layoutBackupManager,
                    hasContactsPermission = hasContactsPermissionState,
                    onRequestContactsPermission = {
                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    },
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onRequestAddWidget = ::startAddWidgetFlow,
                    onRequestReconfigureWidget = ::startReconfigureWidgetFlow,
                    widgetPlacedEvent = widgetPlacedEvent,
                    homeResetSignal = homeResetSignal,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isHomeIntent(intent)) {
            homeResetSignal += 1L
        }
    }

    override fun onStart() {
        super.onStart()
        app.widgetHost.startListeningSafe()
    }

    override fun onResume() {
        super.onResume()
        val granted = ContactsHelper.hasContactsPermission(this)
        hasContactsPermissionState = granted
        app.feedRepository.refreshContacts()
        app.appScope.launch(Dispatchers.IO) {
            app.feedRepository.pruneDeadWidgets()
        }
    }

    override fun onStop() {
        app.widgetHost.stopListeningSafe()
        super.onStop()
    }

    private fun registerActivityResultLaunchers() {
        bindWidgetLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            val pending = pendingWidgetAdd ?: return@registerForActivityResult
            if (result.resultCode == Activity.RESULT_OK ||
                app.widgetHost.getProviderInfo(pending.appWidgetId) != null
            ) {
                proceedAfterWidgetBound(pending)
            } else {
                app.widgetHost.deleteWidgetSafe(pending.appWidgetId)
                pendingWidgetAdd = null
            }
        }

        configureWidgetLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            handleConfigureResult(result.resultCode)
        }

        contactsPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted ->
            hasContactsPermissionState = granted || ContactsHelper.hasContactsPermission(this)
            if (hasContactsPermissionState) {
                app.feedRepository.refreshContacts()
            } else {
                Toast.makeText(this, "未授予联系人权限，可在系统设置中随时开启", Toast.LENGTH_SHORT).show()
            }
        }

        notificationsPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted ->
            if (!granted) {
                Toast.makeText(this, "未开启通知权限，便签提醒将无法弹出通知", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startAddWidgetFlow(choice: WidgetChoiceUi, target: WidgetAddTarget) {
        pendingWidgetAdd?.let { stale ->
            app.widgetHost.deleteWidgetSafe(stale.appWidgetId)
            pendingWidgetAdd = null
        }

        val appWidgetId = app.widgetHost.allocateAppWidgetId()
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            Toast.makeText(this, "无法分配系统小组件", Toast.LENGTH_SHORT).show()
            return
        }

        val provider = ComponentName(choice.providerPackage, choice.providerClass)
        val pending = PendingWidgetAdd(
            appWidgetId = appWidgetId,
            choice = choice,
            target = target,
        )
        pendingWidgetAdd = pending

        if (app.widgetHost.bindAppWidgetIdIfAllowed(appWidgetId, provider)) {
            proceedAfterWidgetBound(pending)
        } else {
            val launched = runCatching {
                bindWidgetLauncher.launch(app.widgetHost.createBindIntent(appWidgetId, provider))
                true
            }.getOrDefault(false)
            if (!launched) {
                app.widgetHost.deleteWidgetSafe(appWidgetId)
                pendingWidgetAdd = null
                Toast.makeText(this, "无法请求绑定该小组件", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun proceedAfterWidgetBound(pending: PendingWidgetAdd) {
        val info = app.widgetHost.getProviderInfo(pending.appWidgetId)
        val configureComponent = info?.configure
        if (configureComponent == null) {
            commitAddedWidget(pending)
            pendingWidgetAdd = null
            return
        }

        val configureIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
            component = configureComponent
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending.appWidgetId)
        }
        val launchedDirect = runCatching {
            configureWidgetLauncher.launch(configureIntent)
            true
        }.getOrDefault(false)

        if (!launchedDirect) {
            val launchedHost = app.widgetHost.startConfigureForResult(
                activity = this,
                appWidgetId = pending.appWidgetId,
                requestCode = REQUEST_CONFIGURE_WIDGET,
            )
            if (!launchedHost) {
                app.widgetHost.deleteWidgetSafe(pending.appWidgetId)
                pendingWidgetAdd = null
                Toast.makeText(this, "无法打开小组件配置页面", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startReconfigureWidgetFlow(appWidgetId: Int) {
        val info = app.widgetHost.getProviderInfo(appWidgetId)
        if (info?.configure == null) {
            Toast.makeText(this, "该小组件不支持重新配置", Toast.LENGTH_SHORT).show()
            return
        }
        val launched = app.widgetHost.startConfigureForResult(
            activity = this,
            appWidgetId = appWidgetId,
            requestCode = REQUEST_RECONFIGURE_WIDGET,
        )
        if (!launched) {
            Toast.makeText(this, "无法打开小组件配置页面", Toast.LENGTH_SHORT).show()
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CONFIGURE_WIDGET) {
            handleConfigureResult(resultCode)
        }
    }

    private fun handleConfigureResult(resultCode: Int) {
        val pending = pendingWidgetAdd ?: return
        pendingWidgetAdd = null
        if (resultCode == Activity.RESULT_OK) {
            commitAddedWidget(pending)
        } else {
            app.widgetHost.deleteWidgetSafe(pending.appWidgetId)
        }
    }

    private fun commitAddedWidget(pending: PendingWidgetAdd) {
        when (val target = pending.target) {
            WidgetAddTarget.MinusOneFeed -> {
                val info = app.widgetHost.getProviderInfo(pending.appWidgetId)
                val density = resources.displayMetrics.density.coerceAtLeast(0.5f)
                val initialHeightDp = FeedCardRules.widgetInitialHeightDp(
                    providerMinHeightDp = info?.let { widgetPxToDp(it.minHeight, density) } ?: pending.choice.minHeightDp,
                    providerMinResizeHeightDp = info?.let { widgetPxToDp(it.minResizeHeight, density) } ?: pending.choice.minResizeHeightDp,
                    targetSpanY = pending.choice.minSpanY,
                )
                app.appScope.launch {
                    app.feedRepository.addNonNoteCard(
                        type = FeedCardType.APP_WIDGET,
                        appWidgetId = pending.appWidgetId,
                        initialHeightDp = initialHeightDp,
                    )
                }
            }
            is WidgetAddTarget.HomeGrid -> {
                val spanX = pending.choice.minSpanX.coerceIn(1, target.columns)
                val spanY = pending.choice.minSpanY.coerceIn(1, target.rows)
                val existingWidgets = app.feedRepository.homeWidgets.value.map { hw ->
                    WidgetBounds(
                        appWidgetId = hw.appWidgetId,
                        page = hw.page,
                        row = hw.row,
                        col = hw.col,
                        spanX = hw.spanX,
                        spanY = hw.spanY,
                    )
                }
                val occupiedByApps = app.workspaceRepository.workspaceState.value.pages
                    .flatten()
                    .map { Triple(it.page, it.row, it.col) }
                    .toSet()
                val (placedPage, row, col) = WorkspaceReconciler.findBestWidgetPlacement(
                    preferredPage = target.page,
                    rows = target.rows,
                    columns = target.columns,
                    spanX = spanX,
                    spanY = spanY,
                    existingWidgets = existingWidgets,
                    occupiedByApps = occupiedByApps,
                )
                app.appScope.launch {
                    app.feedRepository.upsertHomeWidget(
                        HomeWidgetEntity(
                            appWidgetId = pending.appWidgetId,
                            page = placedPage,
                            row = row,
                            col = col,
                            spanX = spanX,
                            spanY = spanY,
                            providerPackage = pending.choice.providerPackage,
                            providerClass = pending.choice.providerClass,
                        ),
                    )
                    app.workspaceRepository.reconcileNow()
                    withContext(Dispatchers.Main.immediate) {
                        nextWidgetPlacedEventId += 1L
                        widgetPlacedEvent = WidgetPlacedEvent(
                            id = nextWidgetPlacedEventId,
                            placedPage = placedPage,
                            requestedPage = target.page,
                        )
                    }
                }
            }
        }
    }

    companion object {
        private const val REQUEST_CONFIGURE_WIDGET = 4012
        private const val REQUEST_RECONFIGURE_WIDGET = 4013
    }
}

internal fun isHomeIntent(intent: Intent?): Boolean =
    isHomeIntent(
        action = intent?.action,
        hasHomeCategory = intent?.hasCategory(Intent.CATEGORY_HOME) == true,
    )

internal fun isHomeIntent(action: String?, hasHomeCategory: Boolean): Boolean =
    action == Intent.ACTION_MAIN && hasHomeCategory
