package io.github.rwx.ai;

import com.corrodinggames.rts.game.PlayerTeam;
import com.corrodinggames.rts.gameFramework.Command;
import com.corrodinggames.rts.gameFramework.CommandController;
import com.corrodinggames.rts.gameFramework.GameEngine;
import io.github.rwx.probe.RwxFlags;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/**
 * RWX：AI 每队决策并行 + 命令缓冲。
 *
 * <p>只在 {@code -Drwx.aiParallel=N}（N>=1）时启用，默认关闭。每个 AI 队伍在工作线程里跑
 * {@code updateTeam(f)}，期间通过 {@link CommandController#beginWorkerCommands()} 创建的命令
 * 进入线程本地缓冲；主线程按队伍顺序合并进 {@code pendingCommands}，保证下一 tick 的命令
 * 执行顺序与串行时一致。
 *
 * <p>前置条件（由调用方保证）：{@code PlayerTeam.rwxEnsureSnapshots()} 已在主线程完成；
 * 非网络对局（网络局走原串行路径）。
 */
public final class RwxAiParallel {

    // 静态 scratch 已 ThreadLocal 化/同步化后，默认按核心数分配（8 核=4，4 核=2）。
    public static final int THREADS = RwxFlags.getInt(
            "RWX_AI_PARALLEL", "rwx.aiParallel",
            io.github.rwx.probe.RwxThreadPolicy.aiThreads(), 0, 8);
    public static final boolean USE = THREADS > 0;

    private RwxAiParallel() {
    }

    /** 并行跑所有 AI 队伍，并按 teams 顺序把各自缓冲的命令合并进主线程 pendingCommands。 */
    public static void runAndMerge(List<PlayerTeam> teams, float f) {
        if (!USE || teams.isEmpty()) {
            return;
        }
        ExecutorService pool = io.github.rwx.probe.RwxWorkPool.executor(THREADS);
        List<Future<WorkerResult>> results = new ArrayList<Future<WorkerResult>>(teams.size());
        for (final PlayerTeam team : teams) {
            results.add(pool.submit(() -> {
                CommandController.beginWorkerCommands();
                io.github.rwx.probe.RwxPerf.beginWorker();
                ArrayList<Command> cmds;
                io.github.rwx.probe.RwxPerf.WorkerProf prof;
                long rwxTeamT = io.github.rwx.probe.RwxPerf.now();
                try {
                    team.updateTeam(f);
                    io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.TEAM_AI, rwxTeamT);
                } finally {
                    prof = io.github.rwx.probe.RwxPerf.endWorker();
                    cmds = CommandController.endWorkerCommands();
                }
                return new WorkerResult(cmds, prof);
            }));
        }
        GameEngine engine = GameEngine.getInstance();
        for (int i = 0; i < results.size(); i++) {
            try {
                WorkerResult result = results.get(i).get();
                if (result != null) {
                    // 剖析数据由主线程统一汇总（worker 不直接写主线程数组）
                    io.github.rwx.probe.RwxPerf.mergeWorker(result.prof);
                    if (result.commands != null && !result.commands.isEmpty()) {
                        engine.commandController.pendingCommands.addAll(result.commands);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                io.github.rwx.probe.RwxPerf.out("RWX_AI_PARALLEL join failed " + e);
            }
        }
    }

    private static final class WorkerResult {
        final ArrayList<Command> commands;
        final io.github.rwx.probe.RwxPerf.WorkerProf prof;

        WorkerResult(ArrayList<Command> commands, io.github.rwx.probe.RwxPerf.WorkerProf prof) {
            this.commands = commands;
            this.prof = prof;
        }
    }
}
