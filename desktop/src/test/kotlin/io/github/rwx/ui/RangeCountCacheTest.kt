package io.github.rwx.ui

import io.github.rwx.ai.RwxRangeCountCache
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 自动触发「范围计数缓存」的指纹语义。
 *
 * 缓存键必须是「全局对象数 + 自身格坐标 + cap」，任一变化都要重扫；
 * 三者都不变且未超时，才允许复用上次计数。
 */
class RangeCountCacheTest {

    private fun cache() = RwxRangeCountCache()

    @Test
    fun `empty slot always misses`() {
        val c = cache()
        assertEquals(-1, c.get("u1", 100, 3, 4, 5, 1000L))
    }

    @Test
    fun `same fingerprint reuses cached count`() {
        val c = cache()
        c.put("u1", 7, 100, 3, 4, 5, 1000L)
        assertEquals(7, c.get("u1", 100, 3, 4, 5, 1000L))
        assertEquals(7, c.get("u1", 100, 3, 4, 5, 1001L))
    }

    @Test
    fun `different owners have separate slots`() {
        val c = cache()
        c.put("u1", 7, 100, 3, 4, 5, 1000L)
        assertEquals(-1, c.get("u2", 100, 3, 4, 5, 1000L))
        c.put("u2", 2, 100, 3, 4, 5, 1000L)
        assertEquals(7, c.get("u1", 100, 3, 4, 5, 1000L))
        assertEquals(2, c.get("u2", 100, 3, 4, 5, 1000L))
    }

    @Test
    fun `world object count change forces rescan`() {
        val c = cache()
        c.put("u1", 7, 100, 3, 4, 5, 1000L)
        assertEquals(-1, c.get("u1", 101, 3, 4, 5, 1000L))
    }

    @Test
    fun `self cell change forces rescan`() {
        val c = cache()
        c.put("u1", 7, 100, 3, 4, 5, 1000L)
        assertEquals(-1, c.get("u1", 100, 4, 4, 5, 1000L))
        assertEquals(-1, c.get("u1", 100, 3, 5, 5, 1000L))
    }

    @Test
    fun `cap change forces rescan`() {
        val c = cache()
        c.put("u1", 7, 100, 3, 4, 5, 1000L)
        assertEquals(-1, c.get("u1", 100, 3, 4, 6, 1000L))
    }

    @Test
    fun `stale entry expires at ttl`() {
        val c = cache()
        c.put("u1", 7, 100, 3, 4, 5, 1000L)
        val ttl = RwxRangeCountCache.TTL_TICKS
        assertEquals(7, c.get("u1", 100, 3, 4, 5, 1000L + ttl - 1))
        assertEquals(-1, c.get("u1", 100, 3, 4, 5, 1000L + ttl))
    }

    @Test
    fun `clock going backwards forces rescan`() {
        val c = cache()
        c.put("u1", 7, 100, 3, 4, 5, 1000L)
        assertEquals(-1, c.get("u1", 100, 3, 4, 5, 999L))
    }

    @Test
    fun `cell quantization is 32 world units`() {
        assertEquals(0, RwxRangeCountCache.cell(0.0f))
        assertEquals(0, RwxRangeCountCache.cell(31.9f))
        assertEquals(1, RwxRangeCountCache.cell(32.0f))
        assertEquals(-1, RwxRangeCountCache.cell(-1.0f))
    }
}
