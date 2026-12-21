package com.corrodinggames.rts.gameFramework.pathfinding

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 校验简化后的 RwxAStar 规则：起点不可走、目标半径吸附、目标方框全堵、地形组隔离。
 * PathSolver 的代价图布局是 [x * height + y]，solver.a(x,y) = b+c+d*10，任一为 -1 不可走。
 */
class RwxAStarTest {

    private fun newSolver(w: Int, h: Int): PathSolver {
        val s = PathSolver(null)
        s.g = w
        s.h = h
        s.b = ByteArray(w * h)
        s.c = ByteArray(w * h)
        s.d = ByteArray(w * h)
        s.e = null
        s.f = null
        return s
    }

    private fun block(s: PathSolver, x: Int, y: Int) {
        s.b[x * s.h + y] = -1
    }

    @Test
    fun goalRadiusAcceptsWalkableTileNearBlockedGoal() {
        val s = newSolver(12, 12)
        block(s, 8, 8)
        val path = RwxAStar.find(s, 1, 1, 8, 8, 2, null)
        assertNotNull(path, "目标格被占时应吸附到半径内的可走格，而不是失败")
        assertTrue(path.size >= 1)
        val end = path.last
        assertTrue(Math.abs(end.tileX - 8) <= 2 && Math.abs(end.tileY - 8) <= 2,
                "终点应落在目标半径内: ${end.tileX},${end.tileY}")
        assertTrue(s.a(end.tileX.toInt(), end.tileY.toInt()) != -1, "终点必须是可走格")
    }

    @Test
    fun blockedStartStillRoutes() {
        val s = newSolver(12, 12)
        block(s, 1, 1)
        val path = RwxAStar.find(s, 1, 1, 9, 9, 0, null)
        assertNotNull(path, "起点格不可走（单位站在建筑上）时应照常出发")
        assertTrue(path.size >= 2)
        assertEquals(9, path.last.tileX.toInt())
        assertEquals(9, path.last.tileY.toInt())
    }

    @Test
    fun fullyBlockedGoalBoxFailsFast() {
        val s = newSolver(12, 12)
        for (x in 6..10) for (y in 6..10) block(s, x, y)
        assertNull(RwxAStar.find(s, 1, 1, 8, 8, 2, null), "目标半径内没有可走格应直接失败")
    }

    @Test
    fun terrainGroupMismatchFailsFast() {
        val s = newSolver(12, 12)
        s.e = ShortArray(12 * 12) { 1 }
        // 目标周围改成另一个孤立地形组
        for (x in 7..9) for (y in 7..9) s.e[x * s.h + y] = 2
        assertNull(RwxAStar.find(s, 1, 1, 8, 8, 1, null), "起点与目标不在同一地形组应直接失败")
    }
}
