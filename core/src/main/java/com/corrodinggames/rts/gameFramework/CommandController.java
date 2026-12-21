package com.corrodinggames.rts.gameFramework;

import com.corrodinggames.rts.game.PlayerTeam;
import io.github.rwx.mod.CommandQueue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;

/* JADX INFO: renamed from: com.corrodinggames.rts.gameFramework.c */
/* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/gameFramework/c.class */
public class CommandController {
    // RWX：AI 并行决策时，工作线程创建的命令先进各自线程缓冲，主线程按 team 顺序合并进 pendingCommands，
    // 避免并发写 ArrayList 和命令顺序漂移。
    private static final ThreadLocal<ArrayList<Command>> rwxWorkerCommands = new ThreadLocal<ArrayList<Command>>();

    public static void beginWorkerCommands() {
        rwxWorkerCommands.set(new ArrayList<Command>());
    }

    public static ArrayList<Command> endWorkerCommands() {
        ArrayList<Command> list = rwxWorkerCommands.get();
        rwxWorkerCommands.remove();
        return list;
    }

    // RWX：累计被跳过的空 AI 命令数，供诊断读取
    public static long rwxEmptyAiCommands = 0L;
    // RWX：与 Command.java 同语义的拒令开关（RWX_AI_GUARD=0 关）
    private static final boolean RWX_AI_GUARD_OFF = "0".equals(io.github.rwx.probe.RwxFlags.resolve("RWX_AI_GUARD", "RWX_AI_GUARD"));

    /**
     * RWX：撤回一条刚创建、但被落点校验拒发的命令。
     *
     * <p>AI 建造时会先建命令再校验落点；被拒的命令留着只会空转一遍（还要进 replay 序列化）。
     * 这里把它从待执行队列里摘掉，让上层可以放心地「试了不行就换一个落点」。
     */
    public void cancelPendingCommand(Command command) {
        if (command == null) {
            return;
        }
        ArrayList<Command> worker = rwxWorkerCommands.get();
        if (worker != null) {
            worker.remove(command);
        }
        this.pendingCommands.remove(command);
        this.queuedCommands.remove(command);
    }

    /* JADX INFO: renamed from: a */
    static final boolean DEBUG_TRACE_ENABLED = false;

    /* JADX INFO: renamed from: b */
    public ArrayList<Command> pendingCommands = new ArrayList();

    /* JADX INFO: renamed from: c */
    public ArrayList<Command> executedCommands = new ArrayList();

    /* JADX INFO: renamed from: d */
    public ArrayList<Command> queuedCommands = new ArrayList();

    /* JADX INFO: renamed from: e */
    static int logRateLimitCounter;

    /* JADX INFO: renamed from: a */
    public static void logWithRateLimit(String str) {
        logRateLimitCounter++;
        if (logRateLimitCounter == 5) {
            GameEngine.log("(Rate Limiting...)");
        }
        if (logRateLimitCounter >= 5) {
            return;
        }
        GameEngine.log(str);
    }

    /* JADX INFO: renamed from: a */
    public void clearAllCommands() {
        CommandQueue.clear();
        this.pendingCommands.clear();
        this.executedCommands.clear();
        this.queuedCommands.clear();
    }

    /* JADX INFO: renamed from: b */
    public Command createCommand() {
        Command command = new Command(this);
        if (DEBUG_TRACE_ENABLED) {
            GameEngine.log("Tracing source");
            command.debugStackTrace = GameEngine.getStackTrace(new Exception("Test"));
        }
        return command;
    }

    /* JADX INFO: renamed from: a */
    public Command newCommandForTeam(PlayerTeam playerTeam) {
        return createCommandForTeam(playerTeam);
    }

    /* JADX INFO: renamed from: b */
    public Command createCommandForTeam(PlayerTeam playerTeam) {
        if (playerTeam == null) {
            throw new RuntimeException("team==null");
        }
        GameEngine gameEngine = GameEngine.getInstance();
        Command command = new Command(this);
        command.team = playerTeam;
        // RWX：AI 下的命令要带标记，落点先做可通行校正。
        command.rwxFromAi = playerTeam instanceof com.corrodinggames.rts.game.ai.AIController;
        command.createdTick = gameEngine.gameTimeMillis;
        if (DEBUG_TRACE_ENABLED) {
            GameEngine.log("Tracing source");
            command.debugStackTrace = GameEngine.getStackTrace(new Exception("Test"));
        }
        ArrayList<Command> worker = rwxWorkerCommands.get();
        if (worker != null) {
            if (!command.prepareAndValidateCommand()) {
                GameEngine.logColored("Command failed prepareAndCheckOnServer()");
            }
            worker.add(command);
        } else if (!gameEngine.networkEngine.networkGameActive) {
            if (!command.prepareAndValidateCommand()) {
                GameEngine.logColored("Command failed prepareAndCheckOnServer()");
            }
            this.pendingCommands.add(command);
        } else {
            this.queuedCommands.add(command);
        }
        return command;
    }

    /* JADX INFO: renamed from: c */
    // RWX：单条命令慢执行诊断限流。
    private static int rwxCmdSlowLogs = 0;
    private static long rwxCmdSlowBucket = -3000L;

    public void executeAllCommands() throws IOException {
        GameEngine gameEngine = GameEngine.getInstance();
        logRateLimitCounter = 0;
        if (!gameEngine.networkEngine.networkGameActive) {
            executeLocalCommands();
        } else {
            executeNetworkCommands();
        }
    }

    /* JADX INFO: renamed from: d */
    public void executeLocalCommands() throws IOException {
        GameEngine gameEngine = GameEngine.getInstance();
        int i = gameEngine.currentTick;
        int i2 = 0;
        for (Command command : this.pendingCommands) {
            // RWX：老师指正「AI 指挥的算法要优化」——没有选中单位的命令是空转：
            // 它仍然要序列化进 replay、要跑一遍 executeCommand 的全部前置逻辑。
            // AI 每 800ms 无条件建一条，过滤后常常一个单位都没有。这里直接跳过。
            if (!RWX_AI_GUARD_OFF && command.rwxFromAi && (command.selectedUnits == null || command.selectedUnits.isEmpty())) {
                rwxEmptyAiCommands++;
                if (rwxEmptyAiCommands % 20 == 0) {
                    io.github.rwx.probe.RwxPerf.out("RWX_AI_EMPTY_SKIPPED total=" + rwxEmptyAiCommands
                        + " tick=" + i + " pending=" + this.pendingCommands.size());
                }
                continue;
            }
            gameEngine.replayEngine.a(command, i);
            long rwxCmdT = System.nanoTime();
            command.executeCommand();
            long rwxCmdNs = System.nanoTime() - rwxCmdT;
            if (rwxCmdNs > 8000000L) {
                if (i < rwxCmdSlowBucket || i >= rwxCmdSlowBucket + 3000L) {
                    rwxCmdSlowBucket = i;
                    rwxCmdSlowLogs = 0;
                }
                if (rwxCmdSlowLogs++ < 40) {
                    io.github.rwx.probe.RwxPerf.out("RWX_CMD_SLOW tick=" + i
                            + " ms=" + String.format("%.1f", rwxCmdNs / 1e6)
                            + " cmd=" + command.getClass().getSimpleName()
                            + " action=" + (command.actionId == null ? "-" : command.actionId.getId())
                            + " units=" + (command.selectedUnits == null ? 0 : command.selectedUnits.size())
                            + " pending=" + this.pendingCommands.size());
                }
            }
            i2++;
        }
        this.pendingCommands.clear();
        if (i2 > 0) {
            gameEngine.replayEngine.c();
        }
    }

    /* JADX INFO: renamed from: e */
    public void executeNetworkCommands() throws IOException {
        GameEngine gameEngine = GameEngine.getInstance();
        int i = gameEngine.currentTick;
        int i2 = 0;
        Iterator it = this.pendingCommands.iterator();
        while (it.hasNext()) {
            Command command = (Command) it.next();
            if (command.scheduledTick == i) {
                gameEngine.replayEngine.a(command, i);
                command.executeCommand();
                it.remove();
                i2++;
            }
        }
        if (i2 > 0) {
            gameEngine.replayEngine.c();
        }
    }
}
