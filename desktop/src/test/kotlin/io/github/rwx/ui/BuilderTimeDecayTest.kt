package io.github.rwx.ui

import io.github.rwx.ai.BuilderTimeDecay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * RWX 2026-12-23：建造者时间降权曲线。
 * 用户口径：工厂平时就给建造者百分比降权，tick 越高降越狠，最高 75% 于 15000 tick（×0.25）；
 * 除非本队建造者数量 < 10 才反向提权（×1.5）。
 */
class BuilderTimeDecayTest {

    @Test
    fun `boost when builders below ten`() {
        for (b in 0..9) {
            for (tick in longArrayOf(0L, 3000L, 7500L, 15000L, 30000L)) {
                assertEquals(
                    BuilderTimeDecay.BOOST_MULT,
                    BuilderTimeDecay.factor(tick, b),
                    "builders=$b tick=$tick should boost"
                )
            }
        }
    }

    @Test
    fun `linear decay from full weight down to 25 percent at 15000 ticks`() {
        val full = BuilderTimeDecay.FULL_TICK
        val max = BuilderTimeDecay.DECAY_MAX
        assertEquals(15_000L, full)
        assertEquals(0.75f, max)
        assertEquals(1.0f, BuilderTimeDecay.factor(0L, 10), 1e-6f)
        assertEquals(0.625f, BuilderTimeDecay.factor(full / 2, 10), 1e-6f)
        assertEquals(0.25f, BuilderTimeDecay.factor(full, 10), 1e-6f)
        // 超过 15000 tick 维持 0.25，不再继续降
        assertEquals(0.25f, BuilderTimeDecay.factor(full * 2, 10), 1e-6f)
    }

    @Test
    fun `monotonic decreasing with tick and independent of builder count above threshold`() {
        var prev = Float.MAX_VALUE
        for (tick in 0L..15000L step 1000L) {
            val w = BuilderTimeDecay.factor(tick, 12)
            assertTrue(w <= prev + 1e-6f, "not monotonic at tick=$tick: $w > $prev")
            assertEquals(w, BuilderTimeDecay.factor(tick, 500), 1e-6f)
            prev = w
        }
    }

    @Test
    fun `boost jumps down to decay curve at threshold`() {
        val boost = BuilderTimeDecay.factor(15000L, 9)
        val decay = BuilderTimeDecay.factor(15000L, 10)
        assertTrue(boost > decay, "builders<10 提权应高于 1/4 锁时间降权")
    }
}
