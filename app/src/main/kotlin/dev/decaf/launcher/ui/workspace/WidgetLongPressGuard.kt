package dev.decaf.launcher.ui.workspace

import kotlin.math.hypot

internal const val MIN_WIDGET_LONG_PRESS_TIMEOUT_MS = 500L

internal fun resolveWidgetLongPressTimeoutMs(systemTimeoutMs: Long): Long =
    maxOf(systemTimeoutMs, MIN_WIDGET_LONG_PRESS_TIMEOUT_MS)

internal enum class WidgetLongPressMoveOutcome {
    PASS_THROUGH,
    CANCEL_TIMER,
    CONSUME_TRIGGERED,
}

internal class WidgetLongPressStateMachine(
    private val touchSlopPx: Float,
) {
    private var armed = false
    private var triggered = false
    private var downX = 0f
    private var downY = 0f

    fun onDown(x: Float, y: Float, enabled: Boolean): Boolean {
        reset()
        if (!enabled) return false
        downX = x
        downY = y
        armed = true
        return true
    }

    fun onDownDispatchResult(consumedByHierarchy: Boolean): Boolean {
        if (!consumedByHierarchy) {
            val hadState = armed || triggered
            reset()
            return hadState
        }
        return false
    }

    fun onMove(x: Float, y: Float): WidgetLongPressMoveOutcome {
        if (triggered) return WidgetLongPressMoveOutcome.CONSUME_TRIGGERED
        if (armed && hypot(x - downX, y - downY) > touchSlopPx) {
            armed = false
            return WidgetLongPressMoveOutcome.CANCEL_TIMER
        }
        return WidgetLongPressMoveOutcome.PASS_THROUGH
    }

    fun onMultiTouchOrDisallow(): Boolean {
        if (armed) {
            armed = false
            return true
        }
        return false
    }

    fun onTimeout(isAttached: Boolean, enabled: Boolean): Boolean {
        if (armed && isAttached && enabled) {
            armed = false
            triggered = true
            return true
        }
        armed = false
        return false
    }

    fun onUpOrCancel(): Boolean {
        armed = false
        val wasTriggered = triggered
        triggered = false
        return wasTriggered
    }

    fun reset() {
        armed = false
        triggered = false
    }
}
