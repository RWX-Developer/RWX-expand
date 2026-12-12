package io.github.rwx.ui

import io.github.rwx.ai.layout.BaseGridPlanner
import io.github.rwx.ai.layout.BaseLayoutPlan
import io.github.rwx.ai.layout.PlacementSolver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 回归测试：建筑从区块外缘起排、防御落在基地最外围、落点动工前过寻路审计。
 */
class PlacementSolverTest {

    private fun openContext(): BaseLayoutPlan.Context = object : BaseLayoutPlan.Context {
        override fun isBlocked(tileX: Int, tileY: Int) = false
        override fun resourceDistTiles(tileX: Float, tileY: Float) = 10f
        override fun enemyDistTiles(tileX: Float, tileY: Float) = 30f
    }

    @Test
    fun `placement solver self test passes`() {
        assertNull(PlacementSolver.selfTest())
    }

    @Test
    fun `building a wall across a one tile corridor is rejected`() {
        val wall = BooleanArray(32 * 32)
        for (y in 0 until 32) {
            for (x in 8..24) {
                if (x != 16) wall[y * 32 + x] = true
            }
        }
        val grid = PlacementSolver.TileGrid { x, y ->
            x < 0 || y < 0 || x >= 32 || y >= 32 || wall[y * 32 + x]
        }
        val r = PlacementSolver.audit(grid, 0, 0, 32, 32, 15, 8, 2, 2, 16, 16, 2)
        assertFalse(r.ok)
        assertEquals("seals-corridor", r.reason)
    }

    @Test
    fun `open ground with wide exits passes`() {
        val grid = PlacementSolver.TileGrid { x, y -> x < 0 || y < 0 || x >= 32 || y >= 32 }
        val r = PlacementSolver.audit(grid, 0, 0, 32, 32, 10, 10, 3, 3, 16, 16, 2)
        assertTrue(r.ok, r.toString())
        assertTrue(r.widestGap >= 2)
    }

    @Test
    fun `candidate outside the base audit rectangle is audited instead of rejected`() {
        // 旧实现直接 fail outside-area，随机兜底落点因此全部被拒、工厂干脆不建。
        val grid = PlacementSolver.TileGrid { x, y -> x < 0 || y < 0 || x >= 64 || y >= 64 }
        val r = PlacementSolver.audit(grid, 10, 10, 20, 20, 40, 40, 7, 7, 20, 20, 2)
        assertTrue(r.ok, r.toString())
        assertTrue(r.widestGap >= 2)
    }

    @Test
    fun `cells fill from outer edge and line up`() {
        val cell = BaseGridPlanner.partition({ _, _ -> false }, 0, 0, 20, 20, 10)[0] // 左上网格
        val cands = BaseGridPlanner.shelfPositionsFromOuterEdge(cell, 2, 2, 1, 100, 20f, 20f)
        assertTrue(cands.isNotEmpty())
        // 左上网格相对中心 (20,20) 的外缘是左上角 (0,0)，第一个建筑必须贴在那里
        assertEquals(0, cands.first().tileX)
        assertEquals(0, cands.first().tileY)
        // 同一行挨个排列：步长 = fw + spacing = 3
        assertEquals(3, cands[1].tileX)
        assertEquals(0, cands[1].tileY)
        assertEquals(6, cands[2].tileX)
        // 右下网格应从它的右下角起排
        val bottomRight = BaseGridPlanner.partition({ _, _ -> false }, 20, 20, 20, 20, 10)[3]
        val br = BaseGridPlanner.shelfPositionsFromOuterEdge(bottomRight, 2, 2, 1, 100, 20f, 20f)
        assertEquals(38, br.first().tileX)
        assertEquals(38, br.first().tileY)
    }

    @Test
    fun `cell size follows footprint build range base and territory`() {
        // 大建筑 → 更大的区块
        val small = BaseGridPlanner.cellSizeFor(2, 2, 0, 40f, 40f, 6, 24)
        val big = BaseGridPlanner.cellSizeFor(6, 6, 0, 40f, 40f, 6, 24)
        assertTrue(big > small, "small=$small big=$big")
        // 基地/占领区变小 → 区块不能比可用范围还大
        val tight = BaseGridPlanner.cellSizeFor(2, 2, 0, 10f, 10f, 6, 24)
        assertTrue(tight <= 10, "tight=$tight")
        // 建造范围收紧 → 区块跟着收紧
        val shortRange = BaseGridPlanner.cellSizeFor(2, 2, 5, 40f, 40f, 6, 24)
        assertTrue(shortRange <= 7, "shortRange=$shortRange")
        // 再小的基地也必须放得下建筑本体 + 2 格路
        val min = BaseGridPlanner.cellSizeFor(4, 4, 0, 3f, 3f, 6, 24)
        assertTrue(min >= 6, "min=$min")
    }

    @Test
    fun `production output outranks resource pool flag when classifying buildings`() {
        // 图2那座是工厂，但模组给建筑带了 p()（只能建资源池）。
        // 旧判据一上来就 p()→经济，把它丢去贴矿后方；现在产出优先。
        val factoryWithP = com.corrodinggames.rts.game.ai.RwxFactoryKind.roleFromProduced(
            0, 3, 0, false, true, false)
        kotlin.test.assertEquals(BaseGridPlanner.ROLE_PRODUCTION, factoryWithP)

        // 真矿场：识别不出产出 + p() 才判经济
        val realExtractor = com.corrodinggames.rts.game.ai.RwxFactoryKind.roleFromProduced(
            0, 0, 0, true, true, false)
        kotlin.test.assertEquals(BaseGridPlanner.ROLE_ECONOMY, realExtractor)

        // 空军/海军工厂同样不能被 p() 压掉
        val airWithP = com.corrodinggames.rts.game.ai.RwxFactoryKind.roleFromProduced(
            2, 0, 0, false, true, false)
        kotlin.test.assertEquals(BaseGridPlanner.ROLE_AIR_FACTORY, airWithP)
        val navalWithP = com.corrodinggames.rts.game.ai.RwxFactoryKind.roleFromProduced(
            0, 0, 2, false, true, false)
        kotlin.test.assertEquals(BaseGridPlanner.ROLE_NAVAL_FACTORY, navalWithP)

        // 模组海军工厂常同时刷舰载机：海空并列必须判海军，不能被送回后方陆地。
        val carrierHybrid = com.corrodinggames.rts.game.ai.RwxFactoryKind.roleFromProduced(
            3, 0, 3, false, false, true)
        kotlin.test.assertEquals(BaseGridPlanner.ROLE_NAVAL_FACTORY, carrierHybrid)
        // 重工同时有少量空军附属产出时仍必须是陆军工厂。
        val landHeavy = com.corrodinggames.rts.game.ai.RwxFactoryKind.roleFromProduced(
            12, 30, 0, false, false, false)
        kotlin.test.assertEquals(BaseGridPlanner.ROLE_PRODUCTION, landHeavy)

        // 无产出、非资源池、能开火 → 炮塔
        val turret = com.corrodinggames.rts.game.ai.RwxFactoryKind.roleFromProduced(
            0, 0, 0, true, false, true)
        kotlin.test.assertEquals(BaseGridPlanner.ROLE_DEFENSE, turret)
    }

    @Test
    fun `builders and builder factories get their own roles`() {
        // 自身是建造单位 → ROLE_BUILDER，即便它也能刷陆战单位
        val builder = com.corrodinggames.rts.game.ai.RwxFactoryKind.roleFromProduced(
            0, 3, 0, false, false, false,
            true, false, false)
        kotlin.test.assertEquals(BaseGridPlanner.ROLE_BUILDER, builder)

        // 产出建造者 → ROLE_BUILDER_FACTORY（建筑工厂单列）
        val builderFactory = com.corrodinggames.rts.game.ai.RwxFactoryKind.roleFromProduced(
            0, 0, 0, false, false, false,
            false, true, false)
        kotlin.test.assertEquals(BaseGridPlanner.ROLE_BUILDER_FACTORY, builderFactory)

        // convertTo 到工厂 → ROLE_BUILDER_FACTORY，且优先于普通陆/空判定
        val convertFactory = com.corrodinggames.rts.game.ai.RwxFactoryKind.roleFromProduced(
            0, 5, 0, false, false, false,
            false, false, true)
        kotlin.test.assertEquals(BaseGridPlanner.ROLE_BUILDER_FACTORY, convertFactory)

        // 两个新角色必须是独立常量，不与旧角色冲突
        kotlin.test.assertTrue(BaseGridPlanner.ROLE_BUILDER_FACTORY >= 6)
        kotlin.test.assertTrue(BaseGridPlanner.ROLE_BUILDER > BaseGridPlanner.ROLE_BUILDER_FACTORY)
        kotlin.test.assertEquals(8, BaseGridPlanner.ROLE_COUNT)
    }

    @Test
    fun `front bonus puts factories toward the enemy instead of the rear or cliff side`() {
        val r = 20f
        // 朝敌中前带（t≈+0.4）应得最高；正前方最远处（t=+1，炮塔带）和后方（t=-0.6）都更低。
        val midFront = BaseGridPlanner.frontBonus(BaseGridPlanner.ROLE_PRODUCTION, r * 0.4f, r)
        val tip = BaseGridPlanner.frontBonus(BaseGridPlanner.ROLE_PRODUCTION, r * 1.0f, r)
        val rear = BaseGridPlanner.frontBonus(BaseGridPlanner.ROLE_PRODUCTION, -r * 0.6f, r)
        assertTrue(midFront > tip, "factory mid-front=$midFront should beat frontline=$tip")
        assertTrue(midFront > rear, "factory mid-front=$midFront should beat rear=$rear")

        // 炮塔越靠前越好；经济/杂项越靠后越好
        val turretFront = BaseGridPlanner.frontBonus(BaseGridPlanner.ROLE_DEFENSE, r * 0.9f, r)
        val turretRear = BaseGridPlanner.frontBonus(BaseGridPlanner.ROLE_DEFENSE, -r * 0.6f, r)
        assertTrue(turretFront > turretRear)
        val econRear = BaseGridPlanner.frontBonus(BaseGridPlanner.ROLE_ECONOMY, -r * 0.6f, r)
        val econFront = BaseGridPlanner.frontBonus(BaseGridPlanner.ROLE_ECONOMY, r * 0.9f, r)
        assertTrue(econRear > econFront)

        // 方向感知的评分能把工厂从后方拉到中前带
        val center = 20f
        val base = BaseGridPlanner.scoreRoleScaled(
            BaseGridPlanner.ROLE_PRODUCTION, 10f, 40f, 30f, 36, r)
        val withMidFront = base + BaseGridPlanner.frontBonus(
            BaseGridPlanner.ROLE_PRODUCTION, r * 0.4f, r)
        val withRear = base + BaseGridPlanner.frontBonus(
            BaseGridPlanner.ROLE_PRODUCTION, -r * 0.6f, r)
        assertTrue(withMidFront > withRear,
            "mid-front=$withMidFront must outrank rear=$withRear for factories")
    }

    @Test
    fun `scaled scoring keeps factories out of the turret band in a small base`() {
        // 基地半径 12 格：炮塔带在 ~12 格，工厂应在 ~6.6 格的中前带。
        // 旧写死 24 格的评分会让工厂去抢最前线（离敌最近）的格子。
        val radius = 12f
        val front = BaseGridPlanner.scoreRoleScaled(
            BaseGridPlanner.ROLE_PRODUCTION, 6f, 30f, 2f, 36, radius)
        val mid = BaseGridPlanner.scoreRoleScaled(
            BaseGridPlanner.ROLE_PRODUCTION, 6f, 30f, radius * 0.55f, 36, radius)
        assertTrue(mid > front, "factory should prefer mid-front band: mid=$mid front=$front")

        val turretFront = BaseGridPlanner.scoreRoleScaled(
            BaseGridPlanner.ROLE_DEFENSE, 10f, 30f, 2f, 36, radius)
        val turretMid = BaseGridPlanner.scoreRoleScaled(
            BaseGridPlanner.ROLE_DEFENSE, 10f, 30f, radius * 0.55f, 36, radius)
        assertTrue(turretFront > turretMid, "turret should prefer the outermost band")

        // 大基地里同样的分层仍然成立（24 格是中前而不是最前线）
        val big = 40f
        val bigMid = BaseGridPlanner.scoreRoleScaled(
            BaseGridPlanner.ROLE_PRODUCTION, 20f, 30f, big * 0.55f, 36, big)
        val bigFront = BaseGridPlanner.scoreRoleScaled(
            BaseGridPlanner.ROLE_PRODUCTION, 20f, 30f, 2f, 36, big)
        assertTrue(bigMid > bigFront, "large base: mid-front should beat frontline: mid=$bigMid front=$bigFront")
    }

    @Test
    fun `terrain clearance is limited by the grid cell boundary`() {
        val terrain = PlacementSolver.TileGrid { x, y -> x == 20 || y == 20 }
        // 大区域里右/下到硬地形还有 12 格，但左/上先碰到区域边界：取最小值 5
        assertEquals(5, PlacementSolver.terrainClearance(terrain, 0, 0, 40, 40, 5, 5, 3, 3))
        // 同一个落点放进更小的网格后只能向外伸 2 格：严格 10 格应换位置，放宽也只有 2 格
        assertEquals(2, PlacementSolver.terrainClearance(terrain, 10, 10, 20, 20, 12, 12, 3, 3))
        // 硬地形紧贴 footprint 时净距为 0
        val adjacent = PlacementSolver.TileGrid { x, y -> x == 8 }
        assertEquals(0, PlacementSolver.terrainClearance(adjacent, 0, 0, 40, 40, 5, 5, 3, 3))
    }

    @Test
    fun `road width scales with territory but stays between ten and twenty five tiles`() {
        kotlin.test.assertEquals(10, BaseGridPlanner.roadTilesFor(8f, 8f, 10, 25))
        kotlin.test.assertEquals(10, BaseGridPlanner.roadTilesFor(30f, 30f, 10, 25))
        kotlin.test.assertEquals(20, BaseGridPlanner.roadTilesFor(50f, 80f, 10, 25))
        kotlin.test.assertEquals(25, BaseGridPlanner.roadTilesFor(120f, 200f, 10, 25))
    }

    @Test
    fun `naval factory score ignores base front rear distance`() {
        val near = BaseGridPlanner.scoreRole(BaseGridPlanner.ROLE_NAVAL_FACTORY, 5f, 10f, 2f, 36)
        val far = BaseGridPlanner.scoreRole(BaseGridPlanner.ROLE_NAVAL_FACTORY, 40f, 10f, 60f, 36)
        kotlin.test.assertEquals(near, far, 0.0001f)
    }

    @Test
    fun `typed planning keeps a cell for the same building type`() {
        val p = BaseLayoutPlan.build(object : BaseLayoutPlan.Context {
            override fun isBlocked(tileX: Int, tileY: Int) = false
            override fun resourceDistTiles(tileX: Float, tileY: Float) = 10f
            override fun enemyDistTiles(tileX: Float, tileY: Float) = 30f
        }, 0, 0, 40, 40, 10, 20f, 20f)

        val factory = p.planForTyped(BaseGridPlanner.ROLE_PRODUCTION, "factory", 2, 2, 1).first()
        p.commitCellType(factory, "factory")
        val same = p.planForTyped(BaseGridPlanner.ROLE_PRODUCTION, "factory", 2, 2, 1).first()
        val other = p.planForTyped(BaseGridPlanner.ROLE_PRODUCTION, "barracks", 2, 2, 1).first()

        // 同类继续排在被认领的区块；别的类型不能抢第一顺位
        assertTrue(p.ownerOf(same) == "factory")
        assertTrue(p.ownerOf(other) != "factory")
    }

    @Test
    fun `overlapping ally placements create side by side candidates`() {
        val ctx = openContext()
        val ally = BaseLayoutPlan.build(ctx, 0, 0, 40, 40, 10, 20f, 20f)
        val anchor = ally.planForTyped(BaseGridPlanner.ROLE_PRODUCTION, "factory", 2, 2, 1).first()
        ally.commitCellType(anchor, "factory", 2, 2)

        val mine = BaseLayoutPlan.build(ctx, 0, 0, 40, 40, 10, 20f, 20f)
        val aligned = mine.planSideBySideWith(ally.placements(), 2, 2, 1)
        assertTrue(aligned.isNotEmpty())
        val first = aligned.first()
        // 同一行，左右紧挨（间距 1 格）：不能各起一行交错摆放。
        assertEquals(anchor.tileY, first.tileY)
        assertTrue(
            first.tileX == anchor.tileX + 3 || first.tileX == anchor.tileX - 3,
            "expected side-by-side anchor next to ${anchor.tileX}, got ${first.tileX}"
        )
    }

    @Test
    fun `land factory egress needs four clear tiles`() {
        // 局部围墙：3x3 建筑四周都只剩 3 格净空，普通建筑(2)能过，陆军工厂(4)必须被拒。
        val blocked = BooleanArray(32 * 32)
        for (y in 5..25) {
            blocked[y * 32 + 6] = true
            blocked[y * 32 + 16] = true
        }
        for (x in 5..25) {
            blocked[6 * 32 + x] = true
            blocked[16 * 32 + x] = true
        }
        val grid = PlacementSolver.TileGrid { x, y ->
            x < 0 || y < 0 || x >= 32 || y >= 32 || blocked[y * 32 + x]
        }
        val ordinary = PlacementSolver.audit(grid, 0, 0, 32, 32, 10, 10, 3, 3, 20, 20, 2)
        assertTrue(ordinary.ok, ordinary.toString())
        assertTrue(ordinary.widestGap <= 3, "gap=${ordinary.widestGap}")

        val factory = PlacementSolver.audit(grid, 0, 0, 32, 32, 10, 10, 3, 3, 20, 20, 4)
        assertFalse(factory.ok, factory.toString())
        assertEquals("no-egress", factory.reason)
    }

    @Test
    fun `audit gap is unit clearance not main road width`() {
        // 21x21 基地，7x7 工厂居中，四边各 7 格空地。
        // 出口净空只要求能过单位(3)；旧实现误把主路宽度 10 当 minGap，
        // 42x42 基地里没有任何一格能过，表现为「AI 不建造建筑」。
        val grid = PlacementSolver.TileGrid { x, y ->
            x < 0 || y < 0 || x >= 21 || y >= 21
        }
        // 审计中心必须在 footprint 之外，否则连通性起点落在建筑里。
        val unitGap = PlacementSolver.audit(grid, 0, 0, 21, 21, 7, 7, 7, 7, 2, 2, 3)
        assertTrue(unitGap.ok, unitGap.toString())

        val roadGap = PlacementSolver.audit(grid, 0, 0, 21, 21, 7, 7, 7, 7, 2, 2, 10)
        assertFalse(roadGap.ok, roadGap.toString())
        assertEquals("no-egress", roadGap.reason)
    }

    @Test
    fun `defense cells occupy the outermost ring`() {
        val p = BaseLayoutPlan.build(openContext(), 0, 0, 40, 40, 10, 20f, 20f)
        val def = p.planFor(BaseGridPlanner.ROLE_DEFENSE, 2, 2, 1, false, false)
        val prod = p.planFor(BaseGridPlanner.ROLE_PRODUCTION, 2, 2, 1, false, false)
        assertTrue(def.isNotEmpty() && prod.isNotEmpty())
        fun distFromCenter(x: Int, y: Int): Double = Math.hypot(x - 20.0, y - 20.0)
        val avgDef = def.map { distFromCenter(it.tileX, it.tileY) }.average()
        val avgProd = prod.map { distFromCenter(it.tileX, it.tileY) }.average()
        assertTrue(avgDef > avgProd, "defense avg dist=$avgDef production avg dist=$avgProd")
    }
}
