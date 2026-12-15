package io.github.rwx.ui

import io.github.rwx.RwxUnits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RwxUnitsTest {

    @Test
    fun `time conversions follow the canonical millisecond unit`() {
        assertEquals(1000L, RwxUnits.ticksToMs(60L))
        assertEquals(60L, RwxUnits.msToTicks(1000L))
        assertEquals(0L, RwxUnits.ticksToMs(0L))
        assertEquals(0L, RwxUnits.msToTicks(-5L))
        assertEquals(1000L, RwxUnits.secondsToMs(1L))
        assertEquals(1500.0, RwxUnits.secondsToMs(1.5), 1e-9)
        assertEquals(5.0, RwxUnits.nsToMs(5_000_000L), 1e-9)
        assertEquals(7L, RwxUnits.nsToMsLong(7_999_999L))
        assertEquals(12_000_000L, RwxUnits.msToNs(12L))
        assertEquals("5.00", RwxUnits.formatMs(5_000_000L))
        assertTrue(RwxUnits.elapsed(1000L, 900L, 100L))
        assertFalse(RwxUnits.elapsed(999L, 900L, 100L))
    }

    @Test
    fun `pixel and tile conversions use tile size with default fallback`() {
        assertEquals(3.0f, RwxUnits.pxToTiles(60.0f, 20.0f))
        assertEquals(60.0f, RwxUnits.tilesToPx(3.0f, 20.0f))
        assertEquals(2.0f, RwxUnits.pxToTiles(40.0f, 0.0f))
        assertEquals(RwxUnits.DEFAULT_TILE_PX, RwxUnits.tilesToPx(1.0f, -1.0f))
        assertEquals(5.0f, RwxUnits.distanceTiles(0f, 0f, 100f, 0f, 20f, 20f))
        assertTrue(RwxUnits.withinTiles(0f, 0f, 100f, 100f, 8.0f, 20f, 20f))
        assertFalse(RwxUnits.withinTiles(0f, 0f, 100f, 100f, 7.0f, 20f, 20f))
        assertFalse(RwxUnits.withinTiles(0f, 0f, 0f, 0f, -1.0f, 20f, 20f))
    }

    @Test
    fun `percent and factor conversions stay clamped`() {
        assertEquals(0.5, RwxUnits.pct(50.0), 1e-9)
        assertEquals(1.0, RwxUnits.pct(150.0), 1e-9)
        assertEquals(0.0, RwxUnits.pct(-20.0), 1e-9)
        assertEquals(100.0, RwxUnits.toPct(1.0), 1e-9)
        assertEquals(50.0f, RwxUnits.scaleByPct(100.0f, 50.0))
        assertEquals(0.25, RwxUnits.lerp(0.0, 1.0, 0.25), 1e-9)
        assertEquals(0.0, RwxUnits.lerp(0.0, 1.0, -1.0), 1e-9)
    }
}
