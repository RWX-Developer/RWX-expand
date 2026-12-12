package io.github.rwx.ui

import io.github.rwx.ai.layout.BaseGridPlanner
import io.github.rwx.ai.layout.FixedBuilderPlanner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 回归测试：建筑型（固定）建造者的专用网格。
 *
 * 固定建造者不能移动，落点必须落在它自己的建造半径内；
 * 基地级网格（BaseGridPlanner）不管这个半径，所以这里单独一套。
 */
class FixedBuilderPlannerTest {

    @Test
    fun `self test passes`() {
        assertNull(FixedBuilderPlanner.selfTest())
    }

    @Test
    fun `every spot is within the builder build range`() {
        val spots = FixedBuilderPlanner.plan(
            20, 20, 4f, 2, 2, 1,
            BaseGridPlanner.ROLE_PRODUCTION, 0f, 0f, null, 4096
        )
        assertTrue(spots.isNotEmpty())
        spots.forEach { s ->
            assertTrue(s.rectDist <= 4.001f, "spot $s outside range")
        }
    }

    @Test
    fun `tight range yields fewer spots than wide range`() {
        val tight = FixedBuilderPlanner.plan(
            20, 20, 2f, 2, 2, 1,
            BaseGridPlanner.ROLE_PRODUCTION, 0f, 0f, null, 4096
        )
        val wide = FixedBuilderPlanner.plan(
            20, 20, 8f, 2, 2, 1,
            BaseGridPlanner.ROLE_PRODUCTION, 0f, 0f, null, 4096
        )
        assertTrue(tight.size < wide.size, "tight=${tight.size} wide=${wide.size}")
    }

    @Test
    fun `production prefers near spots while defense prefers the outer ring`() {
        val prod = FixedBuilderPlanner.plan(
            20, 20, 6f, 2, 2, 1,
            BaseGridPlanner.ROLE_PRODUCTION, 0f, 0f, null, 4096
        )
        val def = FixedBuilderPlanner.plan(
            20, 20, 6f, 2, 2, 1,
            BaseGridPlanner.ROLE_DEFENSE, 0f, 0f, null, 4096
        )
        assertTrue(prod.isNotEmpty() && def.isNotEmpty())
        assertTrue(
            prod.first().rectDist <= prod.last().rectDist,
            "production should start close: ${prod.first()} vs ${prod.last()}"
        )
        assertTrue(
            def.first().rectDist >= def.last().rectDist,
            "defense should start far: ${def.first()} vs ${def.last()}"
        )
    }

    @Test
    fun `spots line up on a lattice instead of piling up`() {
        val spots = FixedBuilderPlanner.plan(
            20, 20, 8f, 3, 3, 1,
            BaseGridPlanner.ROLE_PRODUCTION, 0f, 0f, null, 4096
        )
        // 步长 = footprint + spacing = 4：所有锚点必须落在同一张 4 格点阵上
        spots.forEach { s ->
            assertEquals(0, Math.floorMod(s.tileX - (20 - 3 / 2), 4), "x off lattice: $s")
            assertEquals(0, Math.floorMod(s.tileY - (20 - 3 / 2), 4), "y off lattice: $s")
        }
    }

    @Test
    fun `blocked terrain removes the spot`() {
        val blocked = FixedBuilderPlanner.TileProbe { x, _ -> x < 20 }
        val spots = FixedBuilderPlanner.plan(
            20, 20, 6f, 2, 2, 1,
            BaseGridPlanner.ROLE_PRODUCTION, 0f, 0f, blocked, 4096
        )
        assertTrue(spots.isNotEmpty())
        spots.forEach { s ->
            assertTrue(s.tileX >= 20, "blocked tile leaked into spots: $s")
        }
    }

    @Test
    fun `zero range keeps only overlapping tiles`() {
        val spots = FixedBuilderPlanner.plan(
            20, 20, 0f, 2, 2, 1,
            BaseGridPlanner.ROLE_PRODUCTION, 0f, 0f, null, 64
        )
        spots.forEach { s ->
            assertTrue(s.rectDist <= 0.001f, "unexpected distant spot $s")
        }
    }

    @Test
    fun `front projection is relative to each builder not world origin`() {
        // 同一个朝敌向量 (+x)，两座相距很远的固定建造者应得到同构的局部排序：
        // 各自最靠前的候选都应在自己东侧、最靠后的都在西侧。
        // 若用绝对坐标做投影，远处建造者的 proj 会被 tileX 常量项整体抬高，
        // 排序退化为「格坐标大者优先」，两侧方向就会颠倒。
        fun firstAndLast(bx: Int, by: Int): Pair<Int, Int> {
            val spots = FixedBuilderPlanner.plan(
                bx, by, 6f, 2, 2, 1,
                BaseGridPlanner.ROLE_PRODUCTION, 1f, 0f, null, 4096
            )
            assertTrue(spots.isNotEmpty())
            return Pair(spots.first().tileX - bx, spots.last().tileX - bx)
        }
        val near = firstAndLast(20, 20)
        val far = firstAndLast(200, 200)
        assertEquals(near.first, far.first, "front-most offset must not depend on world position")
        assertEquals(near.second, far.second, "rear-most offset must not depend on world position")
        assertTrue(near.first > near.second, "front (+x) candidate should outrank rear one")
    }

    @Test
    fun `rect distance measures from the builder to the building edge`() {
        // 建筑 20..21 与建造者同格 → 0；建造者在建筑左邻一格 → 1
        assertEquals(0f, FixedBuilderPlanner.rectDistance(20, 20, 20, 20, 2, 2))
        assertEquals(1f, FixedBuilderPlanner.rectDistance(19, 20, 20, 20, 2, 2))
        assertEquals(2f, FixedBuilderPlanner.rectDistance(18, 20, 20, 20, 2, 2))
        // 斜对角：建筑左上角 (20,20)，建造者 (18,18) → 距离 sqrt(8)
        val d = FixedBuilderPlanner.rectDistance(18, 18, 20, 20, 2, 2)
        assertEquals(Math.sqrt(8.0).toFloat(), d, 0.001f)
    }
}
