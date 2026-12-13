package io.github.rwx.ui

import io.github.rwx.ai.AiMeasure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AiMeasureTest {

    @Test
    fun `elapsed uses milliseconds and handles zero interval`() {
        assertTrue(AiMeasure.elapsed(1000L, 900L, 100L))
        assertFalse(AiMeasure.elapsed(999L, 900L, 100L))
        assertTrue(AiMeasure.elapsed(0L, 0L, 0L))
    }

    @Test
    fun `tick to ms roundtrip is consistent at 60fps`() {
        assertEquals(1000L, AiMeasure.ticksToMs(60L))
        assertEquals(60L, AiMeasure.msToTicks(1000L))
        assertEquals(0L, AiMeasure.ticksToMs(0L))
        assertEquals(0L, AiMeasure.msToTicks(-5L))
    }

    @Test
    fun `pixel and tile conversions are inverse`() {
        val tilePx = 20.0f
        assertEquals(3.0f, AiMeasure.pxToTiles(60.0f, tilePx))
        assertEquals(60.0f, AiMeasure.tilesToPx(3.0f, tilePx))
        assertEquals(2.0f, AiMeasure.pxToTiles(40.0f, 0.0f))
    }

    @Test
    fun `distance in tiles uses per-axis tile size`() {
        assertEquals(5.0f, AiMeasure.distanceTiles(0f, 0f, 100f, 0f, 20f, 20f))
        assertEquals(7.071068f, AiMeasure.distanceTiles(0f, 0f, 100f, 100f, 20f, 20f), 1e-5f)
        assertTrue(
            AiMeasure.withinTiles(0f, 0f, 100f, 100f, 8.0f, 20f, 20f)
        )
        assertFalse(
            AiMeasure.withinTiles(0f, 0f, 100f, 100f, 7.0f, 20f, 20f)
        )
        assertFalse(AiMeasure.withinTiles(0f, 0f, 0f, 0f, -1.0f, 20f, 20f))
    }

    @Test
    fun `percent to factor is clamped`() {
        assertEquals(0.5, AiMeasure.pct(50.0), 1e-9)
        assertEquals(1.0, AiMeasure.pct(150.0), 1e-9)
        assertEquals(0.0, AiMeasure.pct(-20.0), 1e-9)
        assertEquals(100.0, AiMeasure.toPct(1.0), 1e-9)
    }

    @Test
    fun `scale by pct collapses the old 1 minus pct over 100 idiom`() {
        assertEquals(50.0f, AiMeasure.scaleByPct(100.0f, 50.0))
        assertEquals(10.0f, AiMeasure.scaleByPct(100.0f, 10.0))
        assertEquals(100.0f, AiMeasure.scaleByPct(100.0f, 150.0))
        assertEquals(0.0f, AiMeasure.scaleByPct(100.0f, -1.0))
    }

    @Test
    fun `clamp01 and lerp bound their input`() {
        assertEquals(0.0, AiMeasure.clamp01(-3.0), 1e-9)
        assertEquals(1.0, AiMeasure.clamp01(3.0), 1e-9)
        assertEquals(0.25, AiMeasure.lerp(0.0, 1.0, 0.25), 1e-9)
        assertEquals(0.0, AiMeasure.lerp(0.0, 1.0, -1.0), 1e-9)
    }
}
