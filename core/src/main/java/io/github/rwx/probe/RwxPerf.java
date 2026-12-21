package io.github.rwx.probe;

import com.corrodinggames.rts.gameFramework.GameEngine;
import io.github.rwx.RwxUnits;

/**
 * RWX 帧剖析器。默认开启；要关用 RWX_PROF=0（环境变量或 rwx-flags.txt）。
 * 逻辑线程每 600 tick、渲染线程每 600 帧各写一行 avg/max 毫秒到 logs/rwx-prof.log。
 * 两条线程分开计数，互不干扰。开销：每段两次 nanoTime，可忽略。
 */
public final class RwxPerf {

    // RWX：剖析行落盘已统一到 io.github.rwx.log.RwxLog（按前缀分流到 logs/rwx-prof.log）。

    /**
     * 逐事件调试行（寻路 RWX_PRUNE_SAFE / RWX_UNREACHABLE、每单位事件等）的开关。
     *
     * <p>剖析窗口行（RWX_PROF / RWX_PROF_RENDER / RWX_SPIKE）现在默认开启，但那些
     * 「每寻路一次、每死一个单位一次」的调试行如果也默认输出，12 分钟对局会写十几 MB、
     * 十几万行，而且每行 synchronized + flush 都落在逻辑线程上（实测 106k 条
     * RWX_PRUNE_SAFE + 52k 条 RWX_UNREACHABLE），本身就会导致掉帧。
     * 所以调试行单独收口：显式 RWX_PROF=1 / RWX_PROF_VERBOSE=1 才输出。
     */
    private static volatile int rwxVerboseState = 0; // 0=未判定 1=开 2=关

    private static boolean rwxVerboseOn() {
        int st = rwxVerboseState;
        if (st != 0) {
            return st == 1;
        }
        boolean on = RwxFlags.isOn("RWX_PROF", "rwx.prof")
                || RwxFlags.isOn("RWX_PROF_VERBOSE", "rwx.profVerbose");
        rwxVerboseState = on ? 1 : 2;
        return on;
    }

    /** 调试行出口：默认不输出，需显式开 verbose（RWX_PROF_VERBOSE / RWX_PROF=1）。 */
    public static void out(String line) {
        if (!rwxVerboseOn()) {
            return;
        }
        outInternal(line);
    }

    /** 剖析窗口行出口（RWX_PROF / RWX_PROF_RENDER / RWX_SPIKE）：跟随 ON，不受 verbose 限制。 */
    private static void perfOut(String line) {
        if (!ON) {
            return;
        }
        outInternal(line);
    }

    private static synchronized void outInternal(String line) {
        // RWX：文件落盘统一交给 RwxLog 按前缀分流（性能行 -> logs/rwx-prof.log），这里只走引擎日志出口
        GameEngine.log(line);
    }

    public static final int COMMANDS = 0;
    public static final int OBJECTS = 1;
    public static final int SPATIAL = 2;
    public static final int COLLISION = 3;
    public static final int CUSTOM = 4;
    public static final int TEAMS = 5;
    public static final int EFFECTS = 6;
    public static final int MINIMAP = 7;
    public static final int PATHING = 8;
    public static final int TEAM_AI = 9;
    public static final int TEAM_DEFECT = 10;
    public static final int TRIGGERS = 11;
    public static final int AI_LOGIC = 12;
    public static final int AI_CORE = 13;
    public static final int AI_ZONES = 14;
    public static final int AI_SPECIAL = 15;
    public static final int AI_MODE = 16;
    public static final int TOTAL = 17;
    public static final int FX_MGR = 18;
    public static final int FX_CLOUD = 19;
    public static final int AI_SCAN = 20;
    public static final int AI_STRAT = 21;
    public static final int AI_ATK = 22;
    public static final int AI_TRYB = 23;
    public static final int AI_BLD = 24;
    public static final int C_DRAIN = 25;
    public static final int C_EXEC = 26;
    public static final int C_REPLAY = 27;
    public static final int C_MODS = 28;
    public static final int C_TEAMSG = 29;
    public static final int C_FOG = 30;
    public static final int AI_FAB = 31;
    public static final int AI_GBB = 32;
    public static final int AI_TBU = 33;
    public static final int C_NET = 34;
    public static final int AI_CANB = 35;
    public static final int AI_CNT = 36;
    public static final int AI_FCR = 37;
    // RWX：objects 段（单位 update 总时长）内部细分。objects 占了近一半帧时，
    // 但"慢在移动积分、目标搜索还是瓦片碰撞"必须分开记，否则优化只能靠猜。
    // 注意：uTarget / uCollQ / uPath 都在 uMove 之内，是重叠计数，不是并列项。
    public static final int U_BASE = 38;    // BaseUnit.update（血量/护甲/特效计时）
    public static final int U_MOVE = 39;    // updateMovementLogic 总计
    public static final int U_TARGET = 40;  // updateAttackTargeting
    public static final int U_COLLQ = 41;   // queryNearbyCollisionUnits（空间索引目标搜索）
    public static final int U_APPLY = 42;   // applyPositionChange（瓦片阻塞判定）
    public static final int U_PATH = 43;    // updateMoveAttackMovePatrolCommand（路径跟随）
    public static final int U_STATE = 44;   // updateMovementStateFromCommand（巡检/重寻路/状态）
    public static final int U_TOWARD = 45;  // applyMovementToward（朝目标转向与加速）
    public static final int U_MIGRATE = 46; // rwxMigrateBlockedEndpoint（终点迁移，RWX 自加）
    public static final int U_WATCH = 47;   // rwxRouteWatch（路线巡检，RWX 自加）
    // RWX：aiStrat / aiTryB / aiTBU 尖峰细分（实机实测单次 80~180ms，需定位到具体函数）
    public static final int AI_IDLE = 48;   // tryBuildCombatUnits: countIdleCombatUnits
    public static final int AI_MIX = 49;    // addRandomUnitTypesForBuild（getRandomUnitTypeByMovement/权重）
    public static final int AI_CNT2 = 50;   // countUnitsForBuildStrategyWithFilter
    public static final int AI_LOC = 51;    // tryBuildUnit: findBuildLocation / findClosestResource
    public static final int AI_BUILDER = 52; // tryBuildUnit: findBuilderForUnitType
    // RWX：tryBuildUnit 兜底（tryBuildUnitNextToBuilder）细分，定位 aiTBU 长卡顿
    public static final int AI_FALLBACK = 53;    // tryBuildUnitNextToBuilder 总计
    public static final int AI_FB_CANPLACE = 54; // 兜底：canBuildingBePlacedAt
    public static final int AI_FB_AUDIT = 55;    // 兜底：rwxAuditPlacementAt（PlacementSolver.audit + terrainClearance）
    public static final int AI_FB_CMD = 56;      // 兜底：newCommandForTeam + setBuildTarget
    public static final int AI_FB_BUILDER = 57;  // 兜底：findBuilderForUnitType
    // RWX：pathing 真实分段（此前 pathing 槽位记的是 MINIMAP 之后的整段尾耗时）
    public static final int PATH_SOLVE = 58;     // PathEngine.i() 派发队列
    public static final int PATH_WAIT = 59;      // PathEngine.d() 超时后阻塞等求解 a(path)
    public static final int PATH_COST = 60;      // PathEngine.b() 里 PathCostMap 重建
    // RWX：triggers 分段（求值 vs 动作执行）
    public static final int TRIG_EVAL = 61;      // 触发器条件求值（rwxTrigBucket 循环总耗时，含动作）
    public static final int TRIG_ACT = 62;       // 触发器动作执行 a(cond.action, ...)
    private static final int SECTIONS = 63;
    private static final String[] NAMES = {
            "commands", "objects", "spatial", "collision", "custom",
            "teams", "effects", "minimap", "pathing", "teamAI", "defeat",
            "triggers", "aiLogic", "aiCore", "aiZones", "aiSpecial", "aiMode", "TOTAL", "fxMgr", "fxCloud",
            "aiScan", "aiStrat", "aiAtk", "aiTryB", "aiBld",
            "cDrain", "cExec", "cReplay", "cMods", "cTeamSG", "cFog",
            "aiFAB", "aiGBB", "aiTBU", "cNet",
            "aiCanB", "aiCnt", "aiFCR",
            "uBase", "uMove", "uTarget", "uCollQ", "uApply", "uPath", "uState", "uToward",
            "uMigrate", "uWatch", "aiIdle", "aiMix", "aiCnt2", "aiLoc", "aiBuilder",
            "aiFb", "aiFbCanP", "aiFbAudit", "aiFbCmd", "aiFbBld",
            "pathSolve", "pathWait", "pathCost", "trigEval", "trigAct"};

    // RWX：剖析默认开启（用户双击启动时没有环境变量，之前必须手动设 RWX_PROF=1 才有数据）；
    // 关掉用 RWX_PROF=0（环境变量或 rwx-flags.txt）。每 600 tick/帧各写一行到 logs\rwx-prof.log，
    // 尖峰帧多一行，量很小；逐事件调试行平时都有条数上限/限流，不会刷屏。
    private static boolean rwxProfDisabledByFlag() {
        String v = RwxFlags.resolve("RWX_PROF", "RWX_PROF", "rwx.prof", null);
        if (v == null) {
            return false;
        }
        v = v.trim();
        return "0".equals(v) || "false".equalsIgnoreCase(v);
    }

    private static boolean ON = !rwxProfDisabledByFlag();
// 安卓：环境变量设不了，只能靠 rwx-flags.txt。而本类可能在容器（Koin）就绪前就被加载，
// 那时读不到存储根 → ON 被定死为 false。所以允许在头几帧重新判定一次，并打一行自证日志。
private static boolean onResolved;

    /**
     * 单位内部细分开关。必须声明在 ON 之后：Java 静态字段按声明顺序初始化，
     * 若写在 NAMES 附近（ON 之前），这里读到的 ON 恒为 false，埋点永远不生效。
     * 关掉用 -Drwx.profUnit=0：2000 单位时每帧多出约 2.4 万次 nanoTime（≈0.6ms），
     * 会明显污染 objects 段本身的读数，所以做 A/B 时关掉它更准。
     */
    public static boolean profUnit() {
        int c = profUnitCache;
        if (c < 0) {
            c = RwxFlags.isOnDefault("RWX_PROF_UNIT", "rwx.profUnit", true) ? 1 : 0;
            profUnitCache = c;
        }
        return ON && c == 1;
    }

    private static int profUnitCache = -1;

    /** 全量探针可以把本剖析器一起点亮；仍保持默认关，且只打一次自证日志。 */
    public static synchronized void enableFromFullProbe(String reason) {
        if (onResolved) {
            return;
        }
        if (!ON) {
            ON = true;
            GameEngine.log("RWX_FULL: RwxPerf enabled by " + reason);
        }
        onResolved = true;
    }

    // 逻辑线程
    private static final long[] accNs = new long[SECTIONS];
    private static final long[] maxNs = new long[SECTIONS];
    // RWX：本帧各段耗时（beginFrame 清零），尖峰帧当场写日志用
    private static final long[] frameAccNs = new long[SECTIONS];
    private static final long SPIKE_NS = 50_000_000L; // 50ms

    // RWX：尖峰归因 —— 本 tick 内触发求值帧数 / 回调访问数（beginFrame 清零）
    public static long trigFramesTick;
    public static long trigEvalTick;
    public static long cbVisitsTick;
    // RWX：寻路队列观测（PathEngine.b(f) 每 tick 更新）：排队等待求解器数 / 未完成路径总数
    public static int pathQueueLen;
    public static int pathInFlightLen;
    // RWX：触发求值原因计数（每 tick 清零）：z 冷却刚结束但仍被缓存跳过 / HP 变化 / 上次 true / 未分类不可缓存 / 依赖版本变化 / 动作执行次数
    public static long trigZTick;
    public static long trigHpTick;
    public static long trigTrueTick;
    public static long trigUnkTick;
    public static long trigDepTick;
    public static long trigActTick;
    // RWX 同类合并：requireConditional 负结果缓存命中跳过 / 实际求值 / 同类错峰延后（每 tick 清零）
    public static long trigReqSkipTick;
    public static long trigReqEvalTick;
    public static long trigBatchDeferTick;
    // RWX 第十二轮：同一批计数在 600-tick 窗口内的累计，用来给出「稳态窗口」的 cb / lock 数字
    private static long trigWin;
    private static long evalWin;
    private static long cbWin;
    private static long zWin;
    private static long hpWin;
    private static long trueWin;
    private static long unkWin;
    private static long depWin;
    private static long actWin;
    private static long reqSkipWin;
    private static long reqEvalWin;
    private static long batchDeferWin;
    private static long lockBase;
    private static long frameStartNs;
    private static int frames;

    // 渲染线程
    private static long renderAccNs;
    private static long renderMaxNs;
    private static int renderFrames;
    private static long renderGapAccNs;
    private static long renderGapMaxNs;

    private static long gcCountLast = -1;
    private static long gcTimeLast = -1;

    /** GC 与堆占用（仅 ON 时取，一次 MXBeans 遍历，每窗口一次） */
    private static String gcInfo() {
        try {
            long c = 0;
            long t = 0;
            for (java.lang.management.GarbageCollectorMXBean b : java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) {
                if (b.getCollectionCount() >= 0) { c += b.getCollectionCount(); }
                if (b.getCollectionTime() >= 0) { t += b.getCollectionTime(); }
            }
            Runtime rt = Runtime.getRuntime();
            long usedMb = (rt.totalMemory() - rt.freeMemory()) >> 20;
            if (gcCountLast < 0) {
                gcCountLast = c;
                gcTimeLast = t;
                return " gc=-/-ms heap=" + usedMb + "MB";
            }
            String r = " gc=" + (c - gcCountLast) + "/" + (t - gcTimeLast) + "ms heap=" + usedMb + "MB";
            gcCountLast = c;
            gcTimeLast = t;
            return r;
        } catch (Throwable th) {
            return "";
        }
    }

    private static boolean rwxAnnounced;

    /** 开始一帧计时，返回本帧起点（纳秒）。 */
    public static long beginFrame() {
        if (!ON) {
            return 0L;
        }
        if (!rwxAnnounced) {
            rwxAnnounced = true;
            perfOut("RWX_PERF_RECORD enabled=1 verbose=" + (rwxVerboseOn() ? 1 : 0)
                    + " unit=" + (profUnit() ? 1 : 0));
        }
        java.util.Arrays.fill(frameAccNs, 0L);
        trigFramesTick = 0; trigEvalTick = 0; cbVisitsTick = 0;
        trigZTick = 0; trigHpTick = 0; trigTrueTick = 0; trigUnkTick = 0; trigDepTick = 0; trigActTick = 0;
        trigReqSkipTick = 0; trigReqEvalTick = 0; trigBatchDeferTick = 0;
        frameStartNs = System.nanoTime();
        return frameStartNs;
    }

    // RWX：访问次数计数器（RWX_PROF=1 时才自增，关闭时一次布尔判断）。
    // 计时只说「哪一段慢」，没说「慢在循环次数还是单次成本」；AI 那几段要改成
    // 「每 tick 扫多少个单位」的账，得先有次数。索引见 AI_HIT_NAMES。
    public static final int HIT_SNAP = 0;      // 走本队快照的循环：每访问 1 个单位 +1
    public static final int HIT_LIST = 1;      // 走 unitsInZone 名单的循环
    public static final int HIT_DIST = 2;      // isUnitInside 判定次数
    public static final int HIT_NZ = 3;        // findNearestZone 调用次数
    public static final int HIT_NZI = 4;       // findNearestZone 内层迭代次数
    public static final int HIT_SCAN = 5;      // rwxZoneScan（整队重建名单）次数
    public static final int HIT_SPATIAL = 6;
    // RWX：list 每 tick 上万次访问，得知道是谁在读：
    public static final int HIT_IDLE = 7;     // countIdleCombatUnits（12 连发第一动作）
    public static final int HIT_TYPE = 8;     // countUnitsOfType（getBestBuildingToBuild 里每型一次）
    public static final int HIT_FACT = 9;     // findFactoryForUnitType（buildUnit 找工厂）
    public static final int HIT_BLD = 10;     // 其它名单读者（harvester/reclaim）   // 空间索引取 zone 内单位：每个命中 +1
    public static final String[] AI_HIT_NAMES = {"snap", "list", "dist", "nz", "nzi", "scan", "spatial", "idle", "type", "fact", "bld"};
    public static final long[] aiHits = new long[AI_HIT_NAMES.length];
    private static final long[] aiHitsBase = new long[AI_HIT_NAMES.length];

    // RWX：AI 并行工作线程不写主线程的剖析数组，避免并发累加破坏数据。
    // 每个 worker 任务在线程本地收集器里累加，主线程在 join 后 mergeWorker() 汇总，
    // 这样 teamAI/aiZones/aiLogic/aiCore 等段在并行模式下仍然有数（口径与串行一致：各队之和）。
    private static final ThreadLocal<Boolean> rwxWorkerThread = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final ThreadLocal<WorkerProf> rwxWorkerProf = new ThreadLocal<WorkerProf>();
    private static final java.util.concurrent.ConcurrentLinkedQueue<WorkerProf> rwxWorkerProfPool
            = new java.util.concurrent.ConcurrentLinkedQueue<WorkerProf>();

    /** worker 线程的段计时/计数收集器（主线程 mergeWorker 后归还池）。 */
    public static final class WorkerProf {
        final long[] accNs = new long[SECTIONS];
        final long[] maxNs = new long[SECTIONS];
        final long[] aiHits = new long[AI_HIT_NAMES.length];

        void reset() {
            java.util.Arrays.fill(accNs, 0L);
            java.util.Arrays.fill(maxNs, 0L);
            java.util.Arrays.fill(aiHits, 0L);
        }
    }

    public static void beginWorker() {
        rwxWorkerThread.set(Boolean.TRUE);
        WorkerProf p = rwxWorkerProfPool.poll();
        if (p == null) {
            p = new WorkerProf();
        } else {
            p.reset();
        }
        rwxWorkerProf.set(p);
    }

    /** 结束 worker：取出收集器交给主线程 mergeWorker()，并清除线程标记。 */
    public static WorkerProf endWorker() {
        WorkerProf p = rwxWorkerProf.get();
        rwxWorkerProf.remove();
        rwxWorkerThread.remove();
        return p;
    }

    /** 主线程合并一个 worker 的剖析数据：段耗时累加（max 取各 worker 最大），AI 计数累加。 */
    public static void mergeWorker(WorkerProf p) {
        if (p == null) {
            return;
        }
        if (ON) {
            for (int i = 0; i < SECTIONS; i++) {
                long d = p.accNs[i];
                if (d != 0L) {
                    accNs[i] += d;
                    frameAccNs[i] += d;
                    if (p.maxNs[i] > maxNs[i]) {
                        maxNs[i] = p.maxNs[i];
                    }
                }
            }
            for (int i = 0; i < aiHits.length; i++) {
                long h = p.aiHits[i];
                if (h != 0L) {
                    aiHits[i] += h;
                }
            }
        }
        p.reset();
        rwxWorkerProfPool.offer(p);
    }

    private static boolean isWorkerThread() {
        return Boolean.TRUE.equals(rwxWorkerThread.get());
    }

    public static void aiHit(int id) {
        if (!ON || id < 0 || id >= aiHits.length) {
            return;
        }
        if (isWorkerThread()) {
            WorkerProf p = rwxWorkerProf.get();
            if (p != null) {
                p.aiHits[id]++;
            }
            return;
        }
        aiHits[id]++;
    }

    public static void aiHitAdd(int id, long n) {
        // RWX：越界只丢这一条计数，绝不把逻辑线程带崩（踩过一次：数组短一项，
        // 整局在 tick=2 挂掉，Slick 容器起不来）
        if (!ON || id < 0 || id >= aiHits.length) {
            return;
        }
        if (isWorkerThread()) {
            WorkerProf p = rwxWorkerProf.get();
            if (p != null) {
                p.aiHits[id] += n;
            }
            return;
        }
        aiHits[id] += n;
    }

    // RWX：状态摘要对照（-Drwx.stateSum=1）。引擎自带的联机校验和
    // （GameStateChecksum.computeChecksums）累计了每个可命令单位的坐标、血量、
    // objectId、路径与航点，加上各队资金——正是「两次运行行为是否逐位一致」的判据。
    // 用它做等价性对照，比肉眼看 AI 有没有变笨可靠得多。默认关；开着时每 60 tick
    // 多一次 O(单位数) 遍历，只用于台架。
    public static final boolean STATE_SUM = RwxFlags.isOn("RWX_STATE_SUM", "rwx.stateSum");
    private static long sumBase;

    public static void stateSum(int tick, com.corrodinggames.rts.gameFramework.network.GameStateChecksum sc) {
        if (!STATE_SUM || tick % 60 != 0) {
            return;
        }
        sc.computeChecksums();
        perfOut("RWX_STATE_SUM tick=" + tick
                + " total=" + sc.totalChecksum
                + " pos=" + sc.unitPositionChecksum.value
                + " hp=" + sc.unitHealthChecksum.value
                + " id=" + sc.unitIdChecksum.value
                + " wp=" + sc.waypointChecksum.value
                + " wpp=" + sc.waypointPositionChecksum.value
                + " paths=" + sc.unitPathsChecksum.value
                + " credits=" + sc.teamCreditsChecksum.value);
    }

    /** 纯取时：不动 frameStartNs，供帧内子段计时用；返回纳秒。 */
    public static long now() {
        return ON ? System.nanoTime() : 0L;
    }

    /** 段结束：累计 now-last（纳秒）到 id，返回 now 作为下一段起点 */
    public static long mark(int id, long last) {
        if (!ON || last == 0L) {
            return last;
        }
        if (isWorkerThread()) {
            long nowNs = System.nanoTime();
            WorkerProf p = rwxWorkerProf.get();
            if (p != null && id >= 0 && id < SECTIONS) {
                long deltaNs = nowNs - last;
                p.accNs[id] += deltaNs;
                if (deltaNs > p.maxNs[id]) {
                    p.maxNs[id] = deltaNs;
                }
            }
            return nowNs;
        }
        long nowNs = System.nanoTime();
        long deltaNs = nowNs - last;
        accNs[id] += deltaNs;
        frameAccNs[id] += deltaNs;
        if (deltaNs > maxNs[id]) {
            maxNs[id] = deltaNs;
        }
        return nowNs;
    }

    /** 帧末调用：TOTAL 从帧起点算（last 为纳秒时间戳），够一个窗口写一行 */
    public static void endFrame(long last, int tick, int objectCount, int gid) {
        if (!ON) {
            return;
        }
        long nowNs = System.nanoTime();
        long deltaNs = nowNs - last;
        accNs[PATHING] += deltaNs;
        if (deltaNs > maxNs[PATHING]) {
            maxNs[PATHING] = deltaNs;
        }
        long totalNs = nowNs - frameStartNs;
        accNs[TOTAL] += totalNs;
        if (totalNs > maxNs[TOTAL]) {
            maxNs[TOTAL] = totalNs;
        }
        // RWX：单帧超 50ms 当场把本帧各段写出来——窗口 max 只说「有尖峰」，这里给「尖峰长什么样」
        // RWX 第十二轮：窗口累计（尖峰行只有尖峰帧才有，稳态窗口也要能看到 cb / lock）
        trigWin += trigFramesTick;
        evalWin += trigEvalTick;
        cbWin += cbVisitsTick;
        zWin += trigZTick;
        hpWin += trigHpTick;
        trueWin += trigTrueTick;
        unkWin += trigUnkTick;
        depWin += trigDepTick;
        actWin += trigActTick;
        reqSkipWin += trigReqSkipTick;
        reqEvalWin += trigReqEvalTick;
        batchDeferWin += trigBatchDeferTick;
        if (totalNs > SPIKE_NS) {
            int worst = -1;
            long prevMax = 0;
            StringBuilder ss = new StringBuilder("RWX_SPIKE tick=").append(tick)
                    .append(" trigN=").append(trigFramesTick).append('/').append(trigEvalTick).append("/cb").append(cbVisitsTick)
                    .append("/lock").append(com.corrodinggames.rts.game.units.custom.logicBooleans.LogicBoolean.AbstractNumberBoolean.RWX_LOCK_N)
                    .append(" trigR=").append(trigZTick).append('/').append(trigHpTick).append('/').append(trigTrueTick)
                    .append('/').append(trigUnkTick).append('/').append(trigDepTick).append('/').append(trigActTick)
                    .append(" trigC=").append(trigReqSkipTick).append('/').append(trigReqEvalTick).append('/').append(trigBatchDeferTick)
                    .append(" objects=").append(objectCount)
                    .append(" gid=").append(gid)
                    .append(" total=").append(String.format("%.1f", RwxUnits.nsToMs(totalNs))).append("ms");
            for (int i = 0; i < SECTIONS; i++) {
                if (i == TOTAL) {
                    continue;
                }
                if (frameAccNs[i] >= 500_000L) { // 只写 ≥0.5ms 的段
                    ss.append(' ').append(NAMES[i]).append('=').append(String.format("%.1f", RwxUnits.nsToMs(frameAccNs[i])));
                }
                if (frameAccNs[i] > prevMax) {
                    prevMax = frameAccNs[i];
                    worst = i;
                }
            }
            ss.append(" worst=").append(worst >= 0 ? NAMES[worst] : "?");
            ss.append(gcInfo());
            perfOut(ss.toString());
        }
        frames++;
        if (tick % 600 != 0 || frames == 0) {
            return;
        }
        StringBuilder sb = new StringBuilder("RWX_PROF tick=").append(tick)
                .append(" objects=").append(objectCount)
                .append(" frames=").append(frames)
                .append(" gid=").append(gid)
                .append(" trigWin=").append(trigWin).append('/').append(evalWin).append("/cb").append(cbWin)
                .append("/lockWin=").append((com.corrodinggames.rts.game.units.custom.logicBooleans.LogicBoolean.AbstractNumberBoolean.RWX_LOCK_N - lockBase) / 600L)
                .append(" trigRWin=").append(zWin).append('/').append(hpWin).append('/').append(trueWin)
                .append('/').append(unkWin).append('/').append(depWin).append('/').append(actWin)
                .append(" trigCWin=").append(reqSkipWin).append('/').append(reqEvalWin).append('/').append(batchDeferWin)
                .append(" pathQ=").append(pathQueueLen).append('/').append(pathInFlightLen);
        // RWX：600 tick 窗口内每 tick 平均访问次数
        sb.append(" aiWin=");
        for (int i = 0; i < AI_HIT_NAMES.length; i++) {
            long curHit = aiHits[i];
            sb.append(AI_HIT_NAMES[i]).append((curHit - aiHitsBase[i]) / 600L).append('/');
            aiHitsBase[i] = curHit;
        }
        sb.setLength(sb.length() - 1);
        for (int i = 0; i < SECTIONS; i++) {
            double avg = RwxUnits.nsToMs(accNs[i]) / frames;
            double mx = RwxUnits.nsToMs(maxNs[i]);
            sb.append(' ').append(NAMES[i]).append('=')
                    .append(String.format("%.2f/%.1f", avg, mx)).append("ms");
        }
        sb.append(gcInfo());
        perfOut(sb.toString());
        java.util.Arrays.fill(accNs, 0L);
        java.util.Arrays.fill(maxNs, 0L);
        trigWin = 0L;
        evalWin = 0L;
        cbWin = 0L;
        zWin = 0L; hpWin = 0L; trueWin = 0L; unkWin = 0L; depWin = 0L; actWin = 0L;
        reqSkipWin = 0L; reqEvalWin = 0L; batchDeferWin = 0L;
        lockBase = com.corrodinggames.rts.game.units.custom.logicBooleans.LogicBoolean.AbstractNumberBoolean.RWX_LOCK_N;
        frames = 0;
    }

    // ===== 渲染线程细分（draw() 在渲染线程里跑，不能碰逻辑侧数组）=====
    public static final int RD_LOCK = 0;     // 等 drawLock + 进入
    public static final int RD_COLLECT = 1;  // shouldDraw 收集与列表交换
    public static final int RD_SORT = 2;     // Collections.sort 渲染表
    public static final int RD_MAP = 3;      // 裁剪/水/地图瓦片
    public static final int RD_UNITS = 4;    // 单位绘制主循环（含阴影腿脚）
    public static final int RD_FX = 5;       // effectManager 各层
    public static final int RD_UI = 6;       // drawUI
    public static final int RD_TAIL = 7;     // 收尾/其余
    public static final int RD_SDRAW = 8;    // var26.d 需要重绘的单位
    public static final int RD_EDRAW = 9;    // var27.e 主绘制
    public static final int RD_LAYER = 10;   // var28.c 分层
    public static final int RD_ADRAW = 11;   // var29.a 附加层
    private static final String[] RD_NAMES = {
            "lock", "collect", "sort", "map", "units", "fx", "ui", "tail",
            "u_sdraw", "u_edraw", "u_layer", "u_adraw"};
    private static final long[] raccNs = new long[RD_NAMES.length];
    private static final long[] rmaxNs = new long[RD_NAMES.length];
    // RWX_FULL：单帧渲染段耗时（raccNs/rmaxNs 是 600 帧窗口，尖峰行需要本帧值）
    private static final long[] renderFrameAccNs = new long[RD_NAMES.length];
    private static long rLastNs;
    private static long rPrevBeginNs;
    private static boolean rActive = false;

    public static String uMode = "A_base";
    public static int renderObjects;

    /** 迟到的开关判定：容器起来后再读一次 flags 文件。默认开，只有明确写 0/false 才关。 */
    private static void refreshOn() {
        if (onResolved) {
            return;
        }
        String flagPath = RwxFlags.loadedFrom();
        if (flagPath != null) {
            boolean wantOn = !rwxProfDisabledByFlag();
            if (wantOn != ON) {
                ON = wantOn;
                GameEngine.log("RWX_FLAGS: profiling " + (ON ? "ON" : "OFF") + " from " + flagPath
                        + " (RWX_PROF=" + RwxFlags.resolve("RWX_PROF", "RWX_PROF", "rwx.prof", null) + ")");
            }
            onResolved = true;
        }
    }

    /** 开始渲染帧计时，返回起点（纳秒）。 */
    public static long beginRender() {
        refreshOn();
        if (!ON) {
            return 0L;
        }
        long nowNs = System.nanoTime();
        if (rPrevBeginNs != 0L) {
            long gapNs = nowNs - rPrevBeginNs;
            renderGapAccNs += gapNs;
            if (gapNs > renderGapMaxNs) {
                renderGapMaxNs = gapNs;
            }
        }
        rPrevBeginNs = nowNs;
        rLastNs = nowNs;
        rActive = true;
        java.util.Arrays.fill(renderFrameAccNs, 0L);
        return nowNs;
    }

    /** 渲染段结束：now-rLastNs（纳秒）记到 id，rLastNs 推到 now */
    public static void rendSection(int id) {
        if (!ON || !rActive) {
            return;
        }
        long nowNs = System.nanoTime();
        long deltaNs = nowNs - rLastNs;
        raccNs[id] += deltaNs;
        renderFrameAccNs[id] += deltaNs;
        if (deltaNs > rmaxNs[id]) {
            rmaxNs[id] = deltaNs;
        }
        rLastNs = nowNs;
    }

    public static void endRender(long last, int tick, int gid) {
        if (!ON || last == 0L) {
            return;
        }
        rendSection(RD_TAIL); // 帧尾段：先结算，再关开关
        rActive = false;
        long deltaNs = System.nanoTime() - last;
        renderAccNs += deltaNs;
        if (deltaNs > renderMaxNs) {
            renderMaxNs = deltaNs;
        }
        renderFrames++;
        if (tick % 600 != 0 || renderFrames == 0) {
            return;
        }
        StringBuilder sb = new StringBuilder("RWX_PROF_RENDER tick=" + tick
                + " frames=" + renderFrames
                + " gid=" + gid
                + " draw=" + String.format("%.2f/%.1f", RwxUnits.nsToMs(renderAccNs) / renderFrames, RwxUnits.nsToMs(renderMaxNs)) + "ms"
                + " gap=" + String.format("%.2f/%.1f", RwxUnits.nsToMs(renderGapAccNs) / renderFrames, RwxUnits.nsToMs(renderGapMaxNs)) + "ms"
                // RWX：实测主指标统一用帧率（平均 FPS / 最差帧 FPS）。帧间隔 gap 与 FPS 互为倒数：
                // fps 用窗口平均 gap 换算，fpsMin 用窗口内最大 gap（最慢一帧）换算。
                + " fps=" + String.format("%.1f/%.1f",
                        renderGapAccNs > 0L ? (renderFrames * 1.0e9d / renderGapAccNs) : 0.0d,
                        renderGapMaxNs > 0L ? (1.0e9d / renderGapMaxNs) : 0.0d));
        for (int i = 0; i < RD_NAMES.length; i++) {
            sb.append(' ').append(RD_NAMES[i]).append('=')
                    .append(String.format("%.2f/%.1f", RwxUnits.nsToMs(raccNs[i]) / renderFrames, RwxUnits.nsToMs(rmaxNs[i]))).append("ms");
            raccNs[i] = 0L;
            rmaxNs[i] = 0L;
        }
        Runtime rt = Runtime.getRuntime();
        sb.append(" objs=").append(renderObjects).append(" umode=").append(uMode).append(" heap=").append((rt.totalMemory() - rt.freeMemory()) >> 20).append("MB");
        perfOut(sb.toString());
        renderAccNs = 0L;
        renderMaxNs = 0L;
        renderFrames = 0;
        renderGapAccNs = 0L;
        renderGapMaxNs = 0L;
    }

    // ===== 给 RWX_FULL 探针读取的只读出口（不改任何计数） =====
    public static boolean isOn() {
        return ON;
    }

    public static long frameSectionNs(int id) {
        return ON && id >= 0 && id < SECTIONS ? frameAccNs[id] : 0L;
    }

    public static String sectionName(int id) {
        return id >= 0 && id < SECTIONS ? NAMES[id] : "unknown";
    }

    public static long renderFrameSectionNs(int id) {
        return ON && id >= 0 && id < RD_NAMES.length ? renderFrameAccNs[id] : 0L;
    }

    public static String renderSectionName(int id) {
        return id >= 0 && id < RD_NAMES.length ? RD_NAMES[id] : "unknown";
    }
}
