package bench.mod

import io.github.rwx.mod.JvmMod
import io.github.rwx.mod.api.*
import io.github.rwx.mod.api.specs.MovementType

/**
 * 性能台架 mod：可控刷兵 + 循环内逐 tick 真实耗时 + 归因旋钮。
 * bench.target 目标数(默认3000,0=禁) bench.batch 每轮数 bench.interval 间隔tick
 * bench.spread 螺旋间距系数(默认8, 越大越稀疏 -> 碰撞越便宜)
 * 稳态期不调 UnitQuery（那是 mod 自身开销，会污染测量）。
 */
class BenchRampMod : JvmMod() {
    private var center: Pair<Float, Float>? = null
    private var loggedAt = -1L
    private var teamId = 0
    private var tried = 0
    private var ok = 0
    private var live = 0

    private var lastMark = 0L
    private var n = 0
    private var sumMs = 0.0
    private var maxMs = 0.0
    private var over17 = 0

    override fun init() {
        val api = this.api
        val fodder = UnitId("bench:fodder")
        // bench.move 开启时把移速调到正常步兵水平；否则保持 0.05 的「几乎不动」靶子口径，
        // 以免影响既有的纯刷兵基线（那套数据是静止场景量的）。
        val benchMoveEvery = System.getProperty("bench.move", "0").toLong()
        val benchMoveSpeed = if (benchMoveEvery > 0) 3.0f else 0.05f
        // bench.trig=N：给 fodder 挂上 N 组 autoTrigger:true + requireConditional 触发器（每组 2 条，另加 1 条封顶），
        // 复刻模组里「APS 打空/补满/封顶」的稳态全 false 模式，用来压测同类单位触发器合并。
        // 0 = 关闭（保持原有纯刷兵基线）。
        val benchTrig = System.getProperty("bench.trig", "0").toInt()
        val benchTrigCooldown = System.getProperty("bench.trigCooldown", "0.1s")
        api.units.unit(fodder) {
            core {
                name = "bench_fodder"
                displayText = "Bench Fodder"
                maxHp = 20000000
                mass = 1500
                radius = 8
                price = 1
                buildSpeed = "1s"
                if (benchTrig > 0) {
                    defineUnitMemory = "float reload"
                    autoTriggerCooldownTime = benchTrigCooldown
                }
            }
            graphics { image = "ROOT:assets/units/missing_unit/missing.png" }
            movement {
                movementType = MovementType.LAND
                moveSpeed = benchMoveSpeed
            }
            if (benchTrig > 0) {
                resource("APS") {
                    displayName = "APS"
                    displayNameShort = "APS"
                    hidden = true
                }
                hiddenAction("APS_load") {
                    autoTriggerOnEvent = "created"
                    addResources = "APS=6"
                }
                hiddenAction("APS_cap") {
                    autoTrigger = "true"
                    requireConditional = "if self.resource.APS > 6"
                    resourceAmount = "APS"
                    resourceAmountSetValue = 6f
                }
                for (k in 0 until benchTrig) {
                    hiddenAction("APS_empty$k") {
                        autoTrigger = "true"
                        requireConditional = "if self.resource.APS < 1 and memory.reload<=0"
                        setUnitMemory = "reload=1"
                    }
                    hiddenAction("APS_full$k") {
                        autoTrigger = "true"
                        requireConditional = "if self.resource.APS >= 6 and memory.reload>0"
                        setUnitMemory = "reload=0"
                    }
                }
            }
        }
        val target = System.getProperty("bench.target", "0").toLong()
        if (target <= 0) return
        val batch = System.getProperty("bench.batch", "40").toInt()
        val interval = System.getProperty("bench.interval", "4").toLong()
        val spread = System.getProperty("bench.spread", "8").toFloat()
        val rnd = java.util.Random(20261115L)

        api.game.repeat(1, ModTask {
            val t = System.nanoTime()
            if (lastMark != 0L) {
                val ms = (t - lastMark) / 1_000_000.0
                if (ms < 500.0) {
                    n++; sumMs += ms; if (ms > maxMs) maxMs = ms
                    if (ms > 17.0) over17++
                }
            }
            lastMark = t
        })

        api.game.repeat(interval, ModTask { a ->
            if (a.game.tick - loggedAt >= 300) {
                loggedAt = a.game.tick
                val mean = if (n > 0) sumMs / n else 0.0
                a.game.log(LogLevel.INFO, "BENCH tick=" + a.game.tick + " units=" + live + " meanMs=" + String.format("%.2f", mean) + " maxMs=" + String.format("%.1f", maxMs) + " over17=" + over17 + "/" + n + " tried=" + tried + " ok=" + ok + " spread=" + spread)
                n = 0; sumMs = 0.0; maxMs = 0.0; over17 = 0
            }
            if (live >= target) return@ModTask
            if (center == null) {
                val states = a.unitWorld.query(UnitQuery())
                center = if (states.isNotEmpty()) {
                    val sx = states.sumOf { it.position.x.toDouble() }.toFloat() / states.size
                    val sy = states.sumOf { it.position.y.toDouble() }.toFloat() / states.size
                    Pair(sx, sy)
                } else Pair(1200f, 1200f)
                if (states.isNotEmpty()) live = states.size
            }
            val team = a.game.localTeam() ?: a.game.team(teamId) ?: a.game.team(0)
            teamId = team?.teamId ?: 0
            val (cx, cy) = center ?: return@ModTask
            val cnt = minOf(batch, (target - live).toInt())
            for (i in 0 until cnt) {
                val r = spread * kotlin.math.sqrt((live + i).toFloat()) + spread
                val th = rnd.nextFloat() * 2f * kotlin.math.PI.toFloat()
                val pos = WorldPosition(cx + r * kotlin.math.cos(th), cy + r * kotlin.math.sin(th))
                tried++
                if (a.unitWorld.spawn(UnitSpawnRequest(fodder, teamId, pos)) != null) { ok++; live++ }
            }
        })
        // bench.move：每 N tick 给全体单位下一次「移动到同一个随机点」的命令。
        // 这是流场共享最典型的场景（框选一整队右键一个点），用来给寻路做 A/B 压测。
        // 0 = 不动（默认，保持原有纯刷兵行为）。
        val moveEvery = benchMoveEvery
        if (moveEvery > 0) {
            api.game.repeat(moveEvery, ModTask { a ->
                val states = a.unitWorld.query(UnitQuery())
                val movable = states.filter { it.orderable && !it.destroyed }
                // 一条命令只能针对同一队伍，否则引擎会整条拒绝（"Unit N is not on team M"）。
                // 取人数最多的那一队来压测。
                val biggest = movable.groupBy { it.ref.teamId }.maxByOrNull { it.value.size }
                if (biggest != null && biggest.value.size >= 2) {
                    val group = biggest.value
                    val r = java.util.Random((a.game.tick * 7919L) + 17L)
                    val from = group[0].position
                    val ang = r.nextDouble() * Math.PI * 2.0
                    val dist = 400.0 + (r.nextDouble() * 600.0)
                    val targetPos = WorldPosition(
                        (from.x + dist * Math.cos(ang)).toFloat().coerceIn(300f, 3500f),
                        (from.y + dist * Math.sin(ang)).toFloat().coerceIn(300f, 3500f),
                    )
                    val result = a.commands.submit(
                        UnitCommandRequest(
                            teamId = biggest.key,
                            unitIds = group.map { it.ref.instanceId },
                            type = UnitCommandType.MOVE,
                            target = UnitCommandTarget.Point(targetPos),
                            stopCurrentAction = true,
                        ),
                    )
                    if (a.game.tick % (moveEvery * 3) == 0L) {
                        a.game.log(
                            LogLevel.INFO,
                            "BENCH move tick=" + a.game.tick + " states=" + states.size +
                                " movable=" + movable.size + " team=" + biggest.key + " n=" + group.size +
                                " accepted=" + result.accepted + " msg=" + (result.message ?: "-") +
                                " from=" + from.x.toInt() + "," + from.y.toInt() +
                                " to=" + targetPos.x.toInt() + "," + targetPos.y.toInt(),
                        )
                    }
                }
            })
        }
        api.game.log(LogLevel.INFO, "BENCH ramp armed target=" + target + " batch=" + batch + " interval=" + interval + " spread=" + spread + " move=" + moveEvery + " trig=" + benchTrig + " trigCooldown=" + benchTrigCooldown)
    }

    override fun dispose() {}
}
