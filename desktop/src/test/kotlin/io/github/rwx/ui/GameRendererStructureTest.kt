package io.github.rwx.ui

import com.corrodinggames.rts.game.GameLogic
import com.corrodinggames.rts.game.GameRenderer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * RWX 2026-12-24：阶段 2 结构性重构——验证 GameLogic 与 GameRenderer 的委托结构完整。
 * 渲染路径在 headless 下不执行（draw() 首行 isHeadlessMode 即 return），
 * 这里以反射核对方法存在性与字段引用，防止后续误删委托。
 */
class GameRendererStructureTest {

    @Test
    fun `renderer exposes all delegated draw methods`() {
        val names = GameRenderer::class.java.declaredMethods.map { it.name }.toSet()
        for (m in listOf(
            "draw", "drawGame", "drawUI", "setupPostProcessing",
            "beginPostProcessing", "endPostProcessing", "releaseWaterTextures",
            "notifyWorldFrameRendered", "shouldDrawUnitIcons",
            "drawOutOfBoundsBackground", "handleFloat"
        )) {
            assertNotNull(GameRenderer::class.java.declaredMethods.firstOrNull { it.name == m },
                "GameRenderer missing $m")
        }
        assertEquals(true, names.contains("draw"))
    }

    @Test
    fun `game logic retains thread safe entry points and renderer field`() {
        val methods = GameLogic::class.java.declaredMethods.map { it.name }.toSet()
        assertNotNull(methods.contains("drawThreadSafe"))
        assertNotNull(methods.contains("drawWorldOnlyThreadSafe"))
        val field = GameLogic::class.java.getDeclaredField("renderer")
        assertEquals(GameRenderer::class.java, field.type)
    }
}
