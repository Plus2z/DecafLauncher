package dev.decaf.launcher.ui.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLongPressGuardTest {

    @Test
    fun `resolveWidgetLongPressTimeoutMs enforces minimum 500ms while preserving longer accessibility timeouts`() {
        assertEquals(500L, resolveWidgetLongPressTimeoutMs(400L))
        assertEquals(500L, resolveWidgetLongPressTimeoutMs(500L))
        assertEquals(1000L, resolveWidgetLongPressTimeoutMs(1000L))
    }

    @Test
    fun `quick tap on non-clickable area cancels before timeout and never triggers`() {
        val sm = WidgetLongPressStateMachine(touchSlopPx = 16f)
        assertTrue(sm.onDown(x = 100f, y = 100f, enabled = true))
        assertFalse(sm.onDownDispatchResult(consumedByHierarchy = true))
        assertFalse(sm.onUpOrCancel())
        assertFalse(sm.onTimeout(isAttached = true, enabled = true))
    }

    @Test
    fun `unconsumed ACTION_DOWN immediately disarms timer as safety fallback`() {
        val sm = WidgetLongPressStateMachine(touchSlopPx = 16f)
        assertTrue(sm.onDown(x = 50f, y = 50f, enabled = true))
        assertTrue(sm.onDownDispatchResult(consumedByHierarchy = false))
        assertFalse(sm.onTimeout(isAttached = true, enabled = true))
    }

    @Test
    fun `movement beyond touchSlop cancels pending long press`() {
        val sm = WidgetLongPressStateMachine(touchSlopPx = 16f)
        assertTrue(sm.onDown(x = 10f, y = 10f, enabled = true))
        assertEquals(WidgetLongPressMoveOutcome.CANCEL_TIMER, sm.onMove(x = 30f, y = 10f))
        assertFalse(sm.onTimeout(isAttached = true, enabled = true))
    }

    @Test
    fun `small jitter within touchSlop fires after timeout and consumes subsequent move and up`() {
        val sm = WidgetLongPressStateMachine(touchSlopPx = 16f)
        assertTrue(sm.onDown(x = 10f, y = 10f, enabled = true))
        assertEquals(WidgetLongPressMoveOutcome.PASS_THROUGH, sm.onMove(x = 18f, y = 16f))
        assertTrue(sm.onTimeout(isAttached = true, enabled = true))
        assertEquals(WidgetLongPressMoveOutcome.CONSUME_TRIGGERED, sm.onMove(x = 40f, y = 40f))
        assertTrue(sm.onUpOrCancel())
        assertFalse(sm.onUpOrCancel())
    }

    @Test
    fun `multi-touch or disallowIntercept cancels armed timer`() {
        val sm = WidgetLongPressStateMachine(touchSlopPx = 16f)
        assertTrue(sm.onDown(x = 10f, y = 10f, enabled = true))
        assertTrue(sm.onMultiTouchOrDisallow())
        assertFalse(sm.onMultiTouchOrDisallow())
        assertFalse(sm.onTimeout(isAttached = true, enabled = true))
    }

    @Test
    fun `disabled or detached state never arms or triggers`() {
        val sm = WidgetLongPressStateMachine(touchSlopPx = 16f)
        assertFalse(sm.onDown(x = 10f, y = 10f, enabled = false))
        assertFalse(sm.onTimeout(isAttached = true, enabled = true))

        assertTrue(sm.onDown(x = 10f, y = 10f, enabled = true))
        assertFalse(sm.onTimeout(isAttached = false, enabled = true))

        assertTrue(sm.onDown(x = 10f, y = 10f, enabled = true))
        assertFalse(sm.onTimeout(isAttached = true, enabled = false))
    }
}
