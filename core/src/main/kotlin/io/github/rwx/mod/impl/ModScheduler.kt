package io.github.rwx.mod.impl

import com.corrodinggames.rts.gameFramework.GameEngine
import io.github.rwx.logger
import io.github.rwx.mod.api.Api
import io.github.rwx.mod.api.ModTask
import io.github.rwx.mod.isJvmModSimulationAllowed

object ModScheduler {
    private val lock = Any()
    private val tasks = mutableListOf<ScheduledTask>()
    private var generation = 0L
    // RWX：慢模组任务诊断开关（rwx-flags.txt 写 RWX_MOD_TASK_PROBE=1 开启）。
    private val RWX_MOD_TASK_PROBE = io.github.rwx.probe.RwxFlags.isOn("RWX_MOD_TASK_PROBE")
    private val RWX_MOD_TASK_SLOW_MS = io.github.rwx.probe.RwxFlags.getInt(
        "RWX_MOD_TASK_SLOW_MS", 2, 0, 1000).toDouble()
    private var rwxSlowLogs = 0

    fun schedule(api: Api, delayTicks: Long, intervalTicks: Long?, task: ModTask): ScheduledTask {
        val engine = GameEngine.getInstance()
        val now = engine?.currentTick?.toLong() ?: 0L
        if (!isJvmModSimulationAllowed(engine)) {
            return ScheduledTask(api, task, now, intervalTicks, generation).also(ScheduledTask::cancel)
        }
        return synchronized(lock) {
            ScheduledTask(api, task, now + delayTicks.coerceAtLeast(0), intervalTicks, generation)
                .also(tasks::add)
        }
    }

    @JvmStatic
    fun cancelFor(api: Api) {
        synchronized(lock) {
            val iterator = tasks.iterator()
            while (iterator.hasNext()) {
                val task = iterator.next()
                if (task.api === api) {
                    task.cancel()
                    iterator.remove()
                }
            }
        }
    }

    @JvmStatic
    fun clear() {
        synchronized(lock) {
            generation++
            tasks.forEach(ScheduledTask::cancel)
            tasks.clear()
        }
    }

    @JvmStatic
    fun tick() {
        val engine = GameEngine.getInstance()
        if (!isJvmModSimulationAllowed(engine)) return
        if (synchronized(lock) { tasks.isEmpty() }) return
        val now = engine?.currentTick?.toLong() ?: return
        val dueTasks = synchronized(lock) {
            if (tasks.isEmpty()) return
            val due = mutableListOf<ScheduledTask>()
            val iterator = tasks.iterator()
            while (iterator.hasNext()) {
                val task = iterator.next()
                if (task.cancelled || task.generation != generation) {
                    iterator.remove()
                } else if (task.nextTick <= now) {
                    iterator.remove()
                    due += task
                }
            }
            due
        }
        dueTasks.forEach { task ->
            val active = synchronized(lock) { !task.cancelled && task.generation == generation }
            if (!active) return@forEach
            // RWX：慢模组任务埋点。cMods 在真机 SPIKE 里曾到 75ms，但调度本身很轻，
            // 耗时在具体 ModTask.run()。这里记录超过阈值的 task 身份与耗时，便于定位；
            // 只在 RwxFlags 打开 RWX_MOD_TASK_PROBE 时启用，默认零开销（不调 nanoTime）。
            if (RWX_MOD_TASK_PROBE) {
                val t0 = System.nanoTime()
                runCatching { task.task.run(task.api) }
                    .onFailure { logger.error(it) { "Scheduled JVM mod task failed" } }
                val ms = (System.nanoTime() - t0) / 1_000_000.0
                if (ms >= RWX_MOD_TASK_SLOW_MS && rwxSlowLogs < 40) {
                    rwxSlowLogs++
                    com.corrodinggames.rts.gameFramework.GameEngine.log(
                        "RWX_MOD_TASK_SLOW task=${task.task.javaClass.simpleName} ms=${String.format("%.1f", ms)} tick=$now")
                }
            } else {
                runCatching { task.task.run(task.api) }
                    .onFailure { logger.error(it) { "Scheduled JVM mod task failed" } }
            }
            val interval = task.intervalTicks
            if (interval != null && !task.cancelled) {
                synchronized(lock) {
                    if (!task.cancelled && task.generation == generation) {
                        task.nextTick = now + interval.coerceAtLeast(1)
                        tasks += task
                    }
                }
            }
        }
    }

    class ScheduledTask(
        val api: Api,
        val task: ModTask,
        var nextTick: Long,
        val intervalTicks: Long?,
        val generation: Long,
    ) : io.github.rwx.mod.api.ScheduledTask {
        @Volatile
        override var cancelled: Boolean = false
            private set

        override fun cancel() {
            cancelled = true
        }
    }
}
