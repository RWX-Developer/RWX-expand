package io.github.rwx.ui

import io.github.rwx.ai.layout.BaseGridPlanner
import io.github.rwx.ai.layout.BaseLayoutPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 回归测试：AI 基地「先分区、后建造」。
 *
 * 背景：原来每建一座建筑都会重新分区、重新打分，而且打分用的「资源距离/敌人距离」
 * 是写死的占位值，等于四种用途（经济/生产/防御/科技）根本没分开——先建的抢位置，
 * 后建的往外挤。改成按基地缓存一份分区方案，用途钉死在网格上，建筑只在自己区里放。
 *
 * 这里验证的是纯逻辑层（不依赖引擎）：分区配额、经济区贴资源、防御区贴敌人、
 * 三档降级顺序、全阻挡地形不炸。
 */
class BaseLayoutPlanTest {

    private fun context(
        allyPenalty: (Float, Float) -> Float = { _, _ -> 0f },
        allyRole: (Float, Float) -> Int = { _, _ -> -2 },
        subtypeArea: (Int) -> Int = { 0 },
    ): BaseLayoutPlan.Context =
        object : BaseLayoutPlan.Context {
            override fun isBlocked(tileX: Int, tileY: Int): Boolean =
                tileX == 40 && tileY > 8 && tileY < 56

            override fun resourceDistTiles(tileX: Float, tileY: Float): Float =
                Math.hypot((tileX - 4f).toDouble(), (tileY - 4f).toDouble()).toFloat()

            override fun enemyDistTiles(tileX: Float, tileY: Float): Float =
                Math.hypot((tileX - 60f).toDouble(), (tileY - 32f).toDouble()).toFloat()

            override fun allyGridPenaltyTiles(tileX: Float, tileY: Float): Float =
                allyPenalty(tileX, tileY)

            override fun allyRoleAt(tileX: Float, tileY: Float): Int =
                allyRole(tileX, tileY)

            override fun subtypeAreaTiles(role: Int): Int =
                subtypeArea(role)
        }

    private fun plan(): BaseLayoutPlan =
        BaseLayoutPlan.build(context(), 0, 0, 64, 64, 10, 32f, 32f)

    @Test
    fun `layout self test passes`() {
        assertNull(BaseLayoutPlan.selfTest())
    }

    @Test
    fun `every role gets at least one cell`() {
        val p = plan()
        assertEquals(49, p.cellCount())
        assertTrue(p.roleCellCount(BaseGridPlanner.ROLE_ECONOMY) > 0)
        assertTrue(p.roleCellCount(BaseGridPlanner.ROLE_PRODUCTION) > 0)
        assertTrue(p.roleCellCount(BaseGridPlanner.ROLE_DEFENSE) > 0)
        assertTrue(p.roleCellCount(BaseGridPlanner.ROLE_TECH) > 0)
    }

    @Test
    fun `economy cells sit closer to resource than tech cells`() {
        val p = plan()
        val econ = p.planFor(BaseGridPlanner.ROLE_ECONOMY, 2, 2, 1, false, false)
        val tech = p.planFor(BaseGridPlanner.ROLE_TECH, 2, 2, 1, false, false)
        assertTrue(econ.isNotEmpty() && tech.isNotEmpty())
        // 经济区第一个候选（离资源最近的那块）必须落在基地左半侧
        assertTrue(econ.first().tileX < 32, "economy first candidate at ${econ.first().tileX}")
        // 科技区拿到的是剩下的格子，平均位置应当比经济区更远离资源点
        val econAvgX = econ.map { it.tileX }.average()
        val techAvgX = tech.map { it.tileX }.average()
        assertTrue(econAvgX < techAvgX, "econ x=$econAvgX tech x=$techAvgX")
    }

    @Test
    fun `defense cells sit closer to enemy than production cells`() {
        val p = plan()
        val def = p.planFor(BaseGridPlanner.ROLE_DEFENSE, 2, 2, 1, false, false)
        val prod = p.planFor(BaseGridPlanner.ROLE_PRODUCTION, 2, 2, 1, false, false)
        assertTrue(def.isNotEmpty() && prod.isNotEmpty())
        // 敌人从右侧来，防御区应当比生产区更靠右
        assertTrue(def.first().tileX > prod.first().tileX,
            "defense first x=${def.first().tileX} production first x=${prod.first().tileX}")
    }

    @Test
    fun `turrets front land factories middle economy and air factories rear`() {
        val p = plan()
        fun avgEnemyDistance(role: Int): Double {
            val c = p.planFor(role, 2, 2, 1, false, false)
            assertTrue(c.isNotEmpty(), "role $role has no candidate")
            return c.map { Math.hypot(it.tileX - 60.0, it.tileY - 32.0) }.average()
        }
        val def = avgEnemyDistance(BaseGridPlanner.ROLE_DEFENSE)
        val prod = avgEnemyDistance(BaseGridPlanner.ROLE_PRODUCTION)
        val air = avgEnemyDistance(BaseGridPlanner.ROLE_AIR_FACTORY)
        val econ = avgEnemyDistance(BaseGridPlanner.ROLE_ECONOMY)
        assertTrue(def < prod, "turrets should be closer to enemy than land factories: $def vs $prod")
        assertTrue(air > prod, "air factories should be behind land factories: $air vs $prod")
        assertTrue(econ > prod, "economy should be behind land factories: $econ vs $prod")
    }

    @Test
    fun `fallback tiers are monotonic`() {
        val p = plan()
        val onlyRole = p.planFor(BaseGridPlanner.ROLE_PRODUCTION, 2, 2, 1, false, false).size
        val withAny = p.planFor(BaseGridPlanner.ROLE_PRODUCTION, 2, 2, 1, true, false).size
        val withAll = p.planFor(BaseGridPlanner.ROLE_PRODUCTION, 2, 2, 1, true, true).size
        assertTrue(onlyRole <= withAny, "$onlyRole > $withAny")
        assertTrue(withAny <= withAll, "$withAny > $withAll")
        // 最后一档必须覆盖全基地（生产区自己 + ANY + 其他三区）
        assertTrue(withAll > onlyRole)
    }

    @Test
    fun `ally claimed grid cells are ranked behind free cells`() {
        // 右侧中前带是盟友已认领的网格：工厂仍可去，但第一个候选必须让开。
        val allyCtx = context(allyPenalty = { x, y ->
            if (x >= 40f && x < 60f && y >= 24f && y < 40f) 2f else 0f
        })
        val p = BaseLayoutPlan.build(allyCtx, 0, 0, 64, 64, 10, 32f, 32f)
        val prod = p.planFor(BaseGridPlanner.ROLE_PRODUCTION, 2, 2, 1, false, false)
        assertTrue(prod.isNotEmpty())
        val first = prod.first()
        assertTrue(
            p.allyPenaltyAt(first.tileX, first.tileY) < 2f,
            "first production candidate should avoid ally-owned cell, got ${first.tileX},${first.tileY}"
        )
        assertTrue(p.describeSlots().contains("ally="))
    }

    @Test
    fun `ally factories in the same band are not pushed to the rear`() {
        // 盟友也是陆军工厂区：这不算抢地，我们的工厂应留在同一带并排，而不是被软占用挤走。
        val allyCtx = context(
            allyPenalty = { x, y ->
                if (x >= 40f && x < 60f && y >= 24f && y < 40f) 2f else 0f
            },
            allyRole = { x, y ->
                if (x >= 40f && x < 60f && y >= 24f && y < 40f)
                    BaseGridPlanner.ROLE_PRODUCTION else -2
            },
        )
        val p = BaseLayoutPlan.build(allyCtx, 0, 0, 64, 64, 10, 32f, 32f)

        val otherRoleCtx = context(
            allyPenalty = { x, y ->
                if (x >= 40f && x < 60f && y >= 24f && y < 40f) 2f else 0f
            },
            allyRole = { x, y ->
                if (x >= 40f && x < 60f && y >= 24f && y < 40f)
                    BaseGridPlanner.ROLE_TECH else -2
            },
        )
        val other = BaseLayoutPlan.build(otherRoleCtx, 0, 0, 64, 64, 10, 32f, 32f)
        // 同样是盟友占地，同用途时的工厂得分应明显高于异用途（不再被软占用挤去后方）。
        val sharedScore = p.roleScoreFor(BaseGridPlanner.ROLE_PRODUCTION, 45, 25)
        val otherScore = other.roleScoreFor(BaseGridPlanner.ROLE_PRODUCTION, 45, 25)
        assertTrue(
            sharedScore > otherScore,
            "same-role ally should keep front band: shared=$sharedScore other=$otherScore"
        )
    }

    @Test
    fun `blocked terrain produces no candidate and does not crash`() {
        val blocked = object : BaseLayoutPlan.Context {
            override fun isBlocked(tileX: Int, tileY: Int) = true
            override fun resourceDistTiles(tileX: Float, tileY: Float) = Float.MAX_VALUE
            override fun enemyDistTiles(tileX: Float, tileY: Float) = Float.MAX_VALUE
        }
        val p = BaseLayoutPlan.build(blocked, 0, 0, 32, 32, 10, 16f, 16f)
        assertNotNull(p.describe())
        assertTrue(p.planFor(BaseGridPlanner.ROLE_ECONOMY, 2, 2, 1, true, true).isEmpty())
    }

    @Test
    fun `no resource nearby means no economy quota`() {
        val noRes = object : BaseLayoutPlan.Context {
            override fun isBlocked(tileX: Int, tileY: Int) = false
            override fun resourceDistTiles(tileX: Float, tileY: Float) = Float.MAX_VALUE
            override fun enemyDistTiles(tileX: Float, tileY: Float) = 64f
        }
        val p = BaseLayoutPlan.build(noRes, 0, 0, 40, 40, 10, 20f, 20f)
        assertEquals(0, p.roleCellCount(BaseGridPlanner.ROLE_ECONOMY))
        assertTrue(p.roleCellCount(BaseGridPlanner.ROLE_PRODUCTION) > 0)
    }

    @Test
    fun `factory grid quota scales with subtype footprint area`() {
        fun planForProductionArea(area: Int): BaseLayoutPlan {
            val ctx = context(subtypeArea = { role ->
                if (role == BaseGridPlanner.ROLE_PRODUCTION) area else 0
            })
            return BaseLayoutPlan.build(ctx, 0, 0, 64, 64, 10, 32f, 32f)
        }

        val small = planForProductionArea(100)
        val large = planForProductionArea(400)
        val smallCells = small.roleCellCount(BaseGridPlanner.ROLE_PRODUCTION)
        val largeCells = large.roleCellCount(BaseGridPlanner.ROLE_PRODUCTION)
        assertTrue(
            largeCells > smallCells,
            "larger subtype footprint should get more grid cells: small=$smallCells large=$largeCells"
        )
        assertEquals(small.cellCount(), large.cellCount())
    }
}
