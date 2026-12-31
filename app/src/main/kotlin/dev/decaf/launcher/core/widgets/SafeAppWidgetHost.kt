package dev.decaf.launcher.core.widgets

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.ViewGroup
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

class SafeAppWidgetHost(
    context: Context,
    hostId: Int = DEFAULT_HOST_ID,
    private val resizeThrottleMs: Long = DEFAULT_RESIZE_THROTTLE_MS,
) {
    private val appContext: Context = context.applicationContext
    private val appWidgetManager: AppWidgetManager? = runCatching {
        AppWidgetManager.getInstance(appContext)
    }.getOrNull()
    private val host: AppWidgetHost = AppWidgetHost(appContext, hostId)

    private val listening = AtomicBoolean(false)
    private val viewPool = ConcurrentHashMap<Int, AppWidgetHostView>()
    private val lastResizeTimeMs = ConcurrentHashMap<Int, Long>()
    private val lastResizeDimensions = ConcurrentHashMap<Int, Pair<Int, Int>>()

    val isCurrentlyListening: Boolean
        get() = listening.get()

    fun startListeningSafe() {
        if (!listening.compareAndSet(false, true)) return
        val started = runCatching {
            host.startListening()
            true
        }.getOrDefault(false)
        if (!started) {
            listening.set(false)
        }
    }

    fun stopListeningSafe() {
        if (!listening.compareAndSet(true, false)) return
        runCatching {
            host.stopListening()
        }
    }

    fun allocateAppWidgetId(): Int = runCatching {
        host.allocateAppWidgetId()
    }.getOrDefault(AppWidgetManager.INVALID_APPWIDGET_ID)

    fun bindAppWidgetIdIfAllowed(appWidgetId: Int, provider: ComponentName): Boolean {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return false
        return runCatching {
            appWidgetManager?.bindAppWidgetIdIfAllowed(appWidgetId, provider) ?: false
        }.getOrDefault(false)
    }

    fun createBindIntent(appWidgetId: Int, provider: ComponentName): Intent =
        Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
        }

    fun getProviderInfo(appWidgetId: Int): AppWidgetProviderInfo? {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return null
        return runCatching {
            appWidgetManager?.getAppWidgetInfo(appWidgetId)
        }.getOrNull()
    }

    fun needsConfiguration(appWidgetId: Int): Boolean =
        getProviderInfo(appWidgetId)?.configure != null

    @Suppress("DEPRECATION")
    fun createConfigureOptions(): Bundle {
        val options = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                options.setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
            }
        }
        return options.toBundle()
    }

    fun startConfigureForResult(
        activity: Activity,
        appWidgetId: Int,
        requestCode: Int,
    ): Boolean {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return false
        return runCatching {
            host.startAppWidgetConfigureActivityForResult(
                activity,
                appWidgetId,
                0,
                requestCode,
                createConfigureOptions(),
            )
            true
        }.getOrDefault(false)
    }

    fun getOrCreateView(widgetId: Int): AppWidgetHostView? {
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return null
        val info = getProviderInfo(widgetId)
        if (info == null) {
            viewPool.remove(widgetId)
            return null
        }

        val existing = viewPool[widgetId]
        if (existing != null && existing.appWidgetInfo?.provider == info.provider) {
            existing.setPadding(0, 0, 0, 0)
            detachFromParent(existing)
            return existing
        }

        val created = runCatching {
            host.createView(appContext, widgetId, info)
        }.getOrNull() ?: return null
        created.setPadding(0, 0, 0, 0)

        viewPool[widgetId] = created
        return created
    }

    fun updateWidgetSizeSafe(
        widgetId: Int,
        widthDp: Float,
        heightDp: Float,
        force: Boolean = false,
    ) {
        updateWidgetSizeSafe(
            widgetId = widgetId,
            widthDp = widthDp.roundToInt(),
            heightDp = heightDp.roundToInt(),
            force = force,
        )
    }

    @Suppress("DEPRECATION")
    fun updateWidgetSizeSafe(
        widgetId: Int,
        widthDp: Int,
        heightDp: Int,
        force: Boolean = false,
    ) {
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val safeW = widthDp.coerceAtLeast(1)
        val safeH = heightDp.coerceAtLeast(1)
        val targetDims = safeW to safeH

        if (!force && lastResizeDimensions[widgetId] == targetDims) {
            return
        }

        val nowMs = System.nanoTime() / 1_000_000L
        val lastMs = lastResizeTimeMs[widgetId] ?: 0L
        if (!force && nowMs - lastMs < resizeThrottleMs) {
            return
        }

        val view = viewPool[widgetId] ?: return
        lastResizeTimeMs[widgetId] = nowMs
        lastResizeDimensions[widgetId] = targetDims

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                view.updateAppWidgetSize(
                    Bundle(),
                    listOf(SizeF(safeW.toFloat(), safeH.toFloat())),
                )
            } else {
                view.updateAppWidgetSize(null, safeW, safeH, safeW, safeH)
            }
        }
    }

    fun isWidgetAlive(widgetId: Int): Boolean =
        getProviderInfo(widgetId) != null

    fun deleteWidgetSafe(widgetId: Int) {
        viewPool.remove(widgetId)?.let { detachFromParent(it) }
        lastResizeTimeMs.remove(widgetId)
        lastResizeDimensions.remove(widgetId)
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            runCatching {
                host.deleteAppWidgetId(widgetId)
            }
        }
    }

    fun clearViewPool() {
        viewPool.values.forEach { detachFromParent(it) }
        viewPool.clear()
    }

    private fun detachFromParent(view: AppWidgetHostView) {
        runCatching {
            (view.parent as? ViewGroup)?.removeView(view)
        }
    }

    companion object {
        const val DEFAULT_HOST_ID = 1024
        const val DEFAULT_RESIZE_THROTTLE_MS = 160L
    }
}
