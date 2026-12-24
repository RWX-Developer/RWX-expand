package io.github.rwx.ui

import io.github.rwx.engine.EngineTextTools
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * RWX 2026-12-24：阶段 1 结构性重构——验证从 GameEngine 抽离的纯静态文本/异常/时间工具
 * 与原实现逐位等价。
 */
class EngineTextToolsTest {

    @Test
    fun `getModifierString matches original flag order`() {
        assertEquals("", EngineTextTools.getModifierString(0))
        assertEquals("shift+", EngineTextTools.getModifierString(2))
        assertEquals("ctrl+", EngineTextTools.getModifierString(1))
        assertEquals("alt+", EngineTextTools.getModifierString(4))
        assertEquals("shift+ctrl+alt+", EngineTextTools.getModifierString(7))
    }

    @Test
    fun `getParentDirectory and getFilename split on slash`() {
        assertEquals("a/b", EngineTextTools.getParentDirectory("a/b/c"))
        assertEquals("c", EngineTextTools.getFilename("a/b/c"))
        assertEquals("c", EngineTextTools.getParentDirectory("c"))
        assertEquals("c", EngineTextTools.getFilename("c"))
        assertEquals("a/b", EngineTextTools.getParentDirectory("a/b/"))
        assertEquals("", EngineTextTools.getFilename("a/b/"))
    }

    @Test
    fun `getStackTrace of throwable contains message and frame`() {
        val text = EngineTextTools.getStackTrace(RuntimeException("boom"))
        assertTrue(text.contains("boom"), text)
        assertTrue(text.contains("java.lang.RuntimeException"), text)
        assertTrue(EngineTextTools.getStackTrace().contains("EngineTextToolsTest"))
    }

    @Test
    fun `getSimpleExceptionMessage unwraps cause`() {
        val root = IllegalStateException("root cause")
        val outer = RuntimeException("java.lang.RuntimeException: outer", root)
        val msg = EngineTextTools.getSimpleExceptionMessage(outer)
        assertEquals("outer caused by (root cause)", msg)
        // 无 message 时用类名
        assertEquals(
            IllegalArgumentException::class.java.name,
            EngineTextTools.getSimpleExceptionMessage(IllegalArgumentException())
        )
    }

    @Test
    fun `hasTimeElapsed respects window and clock skew`() {
        val now = System.currentTimeMillis()
        assertTrue(!EngineTextTools.hasTimeElapsed(now, 1000L))
        assertTrue(EngineTextTools.hasTimeElapsed(now - 5000L, 1000L))
        assertTrue(EngineTextTools.hasTimeElapsed(now + 5000L, 1000L))
    }

    @Test
    fun `getCurrentTimeMillis returns sane epoch`() {
        val t = EngineTextTools.getCurrentTimeMillis()
        assertTrue(t > 1_000_000_000_000L)
    }
}
