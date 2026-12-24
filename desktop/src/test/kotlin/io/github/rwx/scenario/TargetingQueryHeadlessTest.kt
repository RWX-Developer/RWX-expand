package io.github.rwx.scenario

import com.corrodinggames.rts.game.PlayerTeam
import com.corrodinggames.rts.game.units.AttackMode
import com.corrodinggames.rts.game.units.BaseUnit
import com.corrodinggames.rts.game.units.OrderableUnit
import com.corrodinggames.rts.game.units.SingleTargetPassiveCallback
import com.corrodinggames.rts.game.units.custom.CustomUnit
import com.corrodinggames.rts.game.units.custom.CustomUnitConfig
import com.corrodinggames.rts.game.units.spatial.FilteredUnitCallback
import com.corrodinggames.rts.gameFramework.GameEngine
import com.corrodinggames.rts.gameFramework.Utility
import io.github.rwx.CrashReporter
import io.github.rwx.DesktopFontMetrics
import io.github.rwx.FileCrashReporter
import io.github.rwx.PlatformStorage
import io.github.rwx.app.AppOptions
import io.github.rwx.di.coreModule
import io.github.rwx.di.desktopModule
import io.github.rwx.geometry.Viewport
import io.github.rwx.headless.HeadlessGameSession
import io.github.rwx.i18n.LocaleSettings
import io.github.rwx.render.canvas.GameFontMetrics
import org.koin.core.context.GlobalContext
import org.koin.dsl.module
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 索敌查询等价性与开销对照（无头、确定性）：
 * 同一批真实模组单位/同一空间索引状态下，比较
 *  - 新版单遍回调 SingleTargetPassiveCallback（nearestThreat ?: nearestAny）
 *  - 原版两遍回调（aQ 找威胁 + 必要时 aR 找最近任意目标）
 * 选出的目标必须逐个相同；同时统计平均单次查询耗时。
 *
 * 跑法：./gradlew :desktop:test --tests "io.github.rwx.scenario.TargetingQueryHeadlessTest" --offline --no-daemon
 */
class TargetingQueryHeadlessTest {

    /** 原版 SingleTargetPassiveCallback 的等价实现（用于对照）。 */
    private class LegacyPassiveCallback(private val checkThreat: Boolean) : FilteredUnitCallback() {
        var callbackCount = 0
        var closestDistanceSq = 0f
        var isReady = false

        override fun excludeTeam(orderableUnit: OrderableUnit): Int = -2

        override fun onlyEnemiesOfTeam(orderableUnit: OrderableUnit): PlayerTeam = orderableUnit.team

        fun a(range: Float) {
            closestDistanceSq = range * range + 1.0f
            isReady = true
        }

        override fun setup(orderableUnit: OrderableUnit, f: Float) {
            callbackCount = 0
            check(isReady) { "PassiveTargetCallback not ready" }
            isReady = false
        }

        override fun callback(orderableUnit: OrderableUnit, f: Float, baseUnit: BaseUnit) {
            if (orderableUnit.b(baseUnit, true)) {
                callbackCount++
                if (checkThreat) {
                    if (baseUnit !is OrderableUnit) return
                    if (!baseUnit.canAttack() || !baseUnit.canAttackUnitType(orderableUnit)) return
                }
                val d = Utility.distanceSq(orderableUnit.posX, orderableUnit.posY, baseUnit.posX, baseUnit.posY)
                if (d < closestDistanceSq) {
                    closestDistanceSq = d
                    orderableUnit.attackTarget = baseUnit
                }
            }
        }
    }

    @Test
    fun `single pass targeting is equivalent and cheaper`() {
        val root = File("D:/Game/_rwx-src/scenario-root")
        if (!root.isDirectory) {
            println("[targeting] skip: $root not found")
            return
        }
        System.setProperty("launch.dir", root.absolutePath)
        System.setProperty("rwx.assetsDir", File(root, "assets").absolutePath)
        System.setProperty("java.awt.headless", "true")
        System.setProperty("rwx.forceMods", "MCvsMN")

        val options = AppOptions(backendId = "headless", headlessMapPath = MAP)
        val app = GlobalContext.startKoin {
            modules(coreModule, desktopModule, module { single { options } })
        }
        try {
            val storage = app.koin.get<PlatformStorage>()
            storage.createDirectories()
            com.corrodinggames.rts.gameFramework.file.FileHelper.activeFileLoader =
                com.corrodinggames.rts.gameFramework.file.CustomPathFileLoader(root.absolutePath, "scenario")
            (app.koin.get<CrashReporter>() as? FileCrashReporter)?.installAsDefaultUncaughtExceptionHandler()
            GameFontMetrics.install(DesktopFontMetrics(storage))
            LocaleSettings.initialize()

            HeadlessGameSession(storage, registerShutdownHook = false).use { session ->
                val viewport = Viewport(640, 480)
                session.preload(viewport)
                session.prepareMapAsync(MAP, viewport)
                val deadline = System.nanoTime() + 240_000_000_000L
                while (session.isPreparingMap() && System.nanoTime() < deadline) {
                    Thread.sleep(20)
                }
                repeat(5) { session.step() }

                val engine = checkNotNull(GameEngine.getInstance()) { "engine not created" }
                val cfg = CustomUnitConfig.findConfigByName("MC轻步兵M2")
                if (cfg == null) {
                    println("[targeting] skip: 模组单位 MC轻步兵M2 没加载")
                    return
                }

                // 找两队互为敌对的队伍
                var teamA: PlayerTeam? = null
                var teamB: PlayerTeam? = null
                for (i in 0 until 10) {
                    val t = PlayerTeam.k(i) ?: continue
                    if (teamA == null) {
                        teamA = t
                    } else if (teamA.c(t)) {
                        teamB = t
                        break
                    }
                }
                val ta = checkNotNull(teamA) { "no team" }
                val tb = checkNotNull(teamB) { "no hostile team" }
                println("[targeting] teams ${ta.teamId}(color=${ta.teamColorId}) vs ${tb.teamId}(color=${tb.teamColorId})")

                val half = Integer.getInteger("rwx.benchUnits", 600)
                val cx = engine.tileMap.worldWidth / 2f
                val cy = engine.tileMap.worldHeight / 2f
                val units = ArrayList<OrderableUnit>()
                for (side in 0..1) {
                    val team = if (side == 0) ta else tb
                    val ox = cx + (if (side == 0) -90f else 90f)
                    for (i in 0 until half) {
                        val r = 180f * kotlin.math.sqrt((i + 0.5f) / half)
                        val th = i * 2.399963f // 黄金角，均匀铺开
                        val u = cfg.a() as CustomUnit
                        u.posX = ox + r * kotlin.math.cos(th)
                        u.posY = cy + r * kotlin.math.sin(th)
                        u.setTeam(team.teamId)
                        u.currentHealth = u.maxHealth
                        u.attackMode = AttackMode.aggressive
                        engine.unitSpatialIndex.a(u as BaseUnit)
                        units.add(u)
                    }
                }
                // 再步进 1 tick 让索引与单位状态稳定
                session.step()
                val alive = units.count { !it.isDead }
                println("[targeting] spawned=${units.size} alive=$alive")

                val ctor = SingleTargetPassiveCallback::class.java.getDeclaredConstructor()
                ctor.isAccessible = true
                val single = ctor.newInstance()
                val threatPass = LegacyPassiveCallback(true)
                val anyPass = LegacyPassiveCallback(false)

                fun querySingle(u: OrderableUnit, range: Float) {
                    single.setSearchRange(range)
                    engine.unitSpatialIndex.a(u.posX, u.posY, range, u, 1.0f / 60.0f, single)
                }

                fun queryLegacy(u: OrderableUnit, range: Float) {
                    threatPass.a(range)
                    engine.unitSpatialIndex.a(u.posX, u.posY, range, u, 1.0f / 60.0f, threatPass)
                    if (threatPass.callbackCount != 0) {
                        if (u.attackTarget == null || !u.isWithinEngagementRange(u.attackTarget)) {
                            anyPass.a(range)
                            engine.unitSpatialIndex.a(u.posX, u.posY, range, u, 1.0f / 60.0f, anyPass)
                        }
                    }
                }

                // 等价性检查
                var mismatches = 0
                var nonNull = 0
                var scanned = 0
                for (u in units) {
                    if (u.isDead) continue
                    val range = u.getTargetSearchRange(false)
                    val saved = u.attackTarget
                    u.attackTarget = null
                    querySingle(u, range)
                    val picked = single.nearestThreat ?: single.nearestAny
                    u.attackTarget = null
                    queryLegacy(u, range)
                    val legacyPicked = u.attackTarget
                    u.attackTarget = saved
                    scanned++
                    if (picked != null) nonNull++
                    if (picked !== legacyPicked) {
                        mismatches++
                        if (mismatches <= 5) {
                            println("[targeting] MISMATCH unit=${u.objectId} single=${picked?.objectId} legacy=${legacyPicked?.objectId}")
                        }
                    }
                }
                println("[targeting] scanned=$scanned nonNull=$nonNull mismatches=$mismatches")

                // 计时：预热后交替测量
                val sample = units.filter { !it.isDead }.take(Integer.getInteger("rwx.benchSample", 300))
                val rangeOf = sample.map { it.getTargetSearchRange(false) }
                fun runNew(): Long {
                    val t0 = System.nanoTime()
                    for (i in sample.indices) querySingle(sample[i], rangeOf[i])
                    return System.nanoTime() - t0
                }
                fun runOld(): Long {
                    val t0 = System.nanoTime()
                    for (i in sample.indices) {
                        val u = sample[i]
                        val saved = u.attackTarget
                        u.attackTarget = null
                        queryLegacy(u, rangeOf[i])
                        u.attackTarget = saved
                    }
                    return System.nanoTime() - t0
                }
                repeat(2) { runNew(); runOld() }
                val rounds = Integer.getInteger("rwx.benchRounds", 8)
                var newNs = 0L
                var oldNs = 0L
                for (r in 0 until rounds) {
                    if (r % 2 == 0) {
                        newNs += runNew()
                        oldNs += runOld()
                    } else {
                        oldNs += runOld()
                        newNs += runNew()
                    }
                }
                val q = sample.size * rounds
                val newUs = newNs / 1000.0 / q
                val oldUs = oldNs / 1000.0 / q
                println(String.format(
                    "[targeting] queries=%d range=%.0f new=%.2fus/query old=%.2fus/query speedup=%.2fx",
                    q, rangeOf.first(), newUs, oldUs, oldUs / newUs))

                assertEquals(0, mismatches, "单遍索敌选出的目标必须与原版两遍完全一致")
                assertTrue(newUs < oldUs, "单遍索敌应比原版两遍更快：new=$newUs old=$oldUs")
            }
        } finally {
            GlobalContext.stopKoin()
        }
    }

    private companion object {
        const val MAP = "maps/skirmish/[z;p10]Crossing Large (10p).tmx"
    }
}
