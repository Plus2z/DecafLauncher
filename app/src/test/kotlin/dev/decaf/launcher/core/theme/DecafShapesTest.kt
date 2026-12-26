package dev.decaf.launcher.core.theme

import androidx.compose.ui.graphics.RectangleShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DecafShapesTest {

    @Test
    fun `SYSTEM_DEFAULT icon shape has no mask and maps to RectangleShape`() {
        assertEquals("默认", ExpressiveIconShape.SYSTEM_DEFAULT.label)
        assertFalse(ExpressiveIconShape.SYSTEM_DEFAULT.hasMask)
        assertEquals(RectangleShape, ExpressiveIconShape.SYSTEM_DEFAULT.toComposeShape())
    }

    @Test
    fun `all non-default icon shapes apply a mask`() {
        for (shape in ExpressiveIconShape.entries) {
            if (shape == ExpressiveIconShape.SYSTEM_DEFAULT) continue
            assertTrue("Expected mask for $shape", shape.hasMask)
            assertNotEquals(
                "Expected non-RectangleShape for $shape",
                RectangleShape,
                shape.toComposeShape(),
            )
        }
    }
}
