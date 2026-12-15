package io.github.rwx.scenario

import com.corrodinggames.rts.game.PlayerTeam
import com.corrodinggames.rts.game.units.BaseUnit
import com.corrodinggames.rts.game.units.custom.CustomUnitConfig
import com.corrodinggames.rts.gameFramework.GameEngine
import com.corrodinggames.rts.gameFramework.GameObject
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
import kotlin.test.assertFalse

/**
 * 回归：开局「选择阵营战略决战」这类起始单位。
 *
 * 它带 `canNotBeDirectlyAttacked`（不参与败北判定）+ autoTrigger 转换（convertTo 选择阵营）。
 * 引擎的败北判定 `PlayerTeam.e()` 在 tick 1 就会跑：如果此时单位还没完成首次 update，
 * autoTrigger 没求值，整队就被判「全灭」→ 所有单位 markForDeath（进局即自爆）→ 判负。
 *
 * 真实复现记录（修复前，JDK25 / MCvsMN / Many Islands Large / 8 队）：
 * tick1 有 6/8 队被判全灭，p0Wiped=true、hasLostGame=true；修复后 8/8 队在 tick1 完成
 * convertTo 选择阵营，零全灭、零判负。
 */
class StartingUnitDefeatHeadlessTest {

    @Test
    fun `strategic opening starting units survive first tick`() {
        val root = File("D:/Game/_rwx-src/scenario-root")
        if (!root.isDirectory) {
            println("[strategic-start] skip: $root not found")
            return
        }
        System.setProperty("launch.dir", root.absolutePath)
        System.setProperty("rwx.assetsDir", File(root, "assets").absolutePath)
        System.setProperty("java.awt.headless", "true")
        System.setProperty("rwx.forceMods", "MCvsMN")
        val map = "maps\\skirmish\\[z;p10]Many Islands Large (10p).tmx"
        val options = AppOptions(backendId = "headless", headlessMapPath = map)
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
                session.prepareMapAsync(map, viewport)
                val deadline = System.nanoTime() + 240_000_000_000L
                while (session.isPreparingMap(map) && System.nanoTime() < deadline) {
                    Thread.sleep(20)
                }
                check(session.isEngineGameLoaded()) { "地图加载失败" }

                // 模组配置在地图加载阶段才就绪。按 id 找「选择阵营战略决战」。
                var startId = -1
                for (id in 100 until (100 + CustomUnitConfig.configsById.size)) {
                    val cfg = CustomUnitConfig.c(id) ?: continue
                    if (cfg.name != null && cfg.name.contains("选择阵营") && cfg.name.contains("战略决战")) {
                        startId = id
                        break
                    }
                }
                if (startId < 0) {
                    println("[strategic-start] skip: 未找到「选择阵营战略决战」配置（测试 JVM 未加载模组）")
                    return
                }
                val cfg = CustomUnitConfig.c(startId)!!

                // 复刻开局：每队只留一个「不参与败北判定」的开局选择单位；
                // 强制提交对象事务队列，让它与地图载入的单位一样进入 tick1 的主循环。
                val delayField = PlayerTeam::class.java.getDeclaredField("defeatCheckDelayTicks")
                delayField.isAccessible = true
                for (rawTeam in PlayerTeam.getTeams()) {
                    val team = rawTeam as? PlayerTeam ?: continue
                    if (team.teamId < 0 || team.teamId > 10) continue
                    val oldUnits = ArrayList<BaseUnit>()
                    for (rawUnit in BaseUnit.getGlobalUnitList()) {
                        val unit = rawUnit as? BaseUnit ?: continue
                        if (unit.team == team) oldUnits.add(unit)
                    }
                    if (oldUnits.isEmpty()) continue
                    val px = oldUnits[0].posX
                    val py = oldUnits[0].posY
                    oldUnits.forEach { it.removeFromGame() }
                    val unit = cfg.a()
                    unit.setUnitTeam(team)
                    unit.posX = px
                    unit.posY = py
                    PlayerTeam.c(unit)
                    team.isTeamWipedOut = false
                    delayField.setInt(team, -2)
                }
                GameObject.dK().a()

                session.step(1f / 60f)
                val e = GameEngine.getInstance()
                val wiped = PlayerTeam.getTeams().mapNotNull { it as? PlayerTeam }.filter { it.isTeamWipedOut }
                val player = PlayerTeam.k(0)
                println("[strategic-start] tick=${e.currentTick} wipedTeams=${wiped.map { it.teamId }} " +
                        "playerWiped=${player?.isTeamWipedOut} lost=${e.hasLostGame}")
                assertFalse(player?.isTeamWipedOut == true, "玩家队伍在开局被判全灭（起始单位被败北判定误杀）")
                assertFalse(e.hasLostGame, "开局即判负")
                assertFalse(wiped.isNotEmpty(), "有队伍在开局被判全灭: ${wiped.map { it.teamId }}")
            }
        } finally {
            GlobalContext.stopKoin()
        }
    }
}
