package dev.huecoder.md3agent.system.server

import org.junit.Assert.assertEquals
import org.junit.Test

class TouchRouteTest {
    @Test
    fun `a single point stays in place`() {
        val route = TouchRoute(intArrayOf(5, 7))
        assertEquals(5f to 7f, route.at(0f))
        assertEquals(5f to 7f, route.at(1f))
    }

    @Test
    fun `the finger moves evenly along the whole path`() {
        val route = TouchRoute(intArrayOf(0, 0, 100, 0, 100, 300))
        assertEquals(0f to 0f, route.at(0f))
        assertEquals(100f to 0f, route.at(0.25f))
        assertEquals(100f to 150f, route.at(0.625f))
        assertEquals(100f to 300f, route.at(1f))
    }
}
