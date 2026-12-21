package io.github.rwx.log;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * RWX：日志分流落盘层（安卓 / 桌面共用）。
 *
 * <p>按行前缀把日志分到独立文件，避免战斗日志、性能日志混在一个文件里：
 * <ul>
 *   <li>main   → logs/rwx.log（应用/引擎通用日志，走平台自己的 logger）</li>
 *   <li>ai     → logs/rwx-ai.log（AI 决策/单位池/订单校对/队列统计：RWX_AI_* / RWX_AISTATS / RWX_QUEUE_COMP / RWX_FACTORY_POOL / RWX_BUILDER）</li>
 *   <li>battle → logs/rwx-battle.log（对局/队伍/触发器/指示器）</li>
 *   <li>perf   → logs/rwx-prof.log（RWX_PROF / RWX_PROF_RENDER / RWX_SPIKE / RWX_LOD / RWX_LOAD_* 等）</li>
 *   <li>full   → logs/rwx-full.log（全量探针汇总/尖峰/生命周期）</li>
 *   <li>launch → logs/rwx-launch.log（每次启动的启动次数与设备信息）</li>
 * </ul>
 * 文件输出按行缓冲（默认攒够 32KB 或间隔 200ms 才 flush，避免每行一次系统调用 +
 * 全局锁串行化拖慢并行 AI / 主线程），单个文件超过 20MB 轮转为 *.1。
 */
public final class RwxLog {

    public static final String MAIN = "main";
    public static final String AI = "ai";
    public static final String BATTLE = "battle";
    public static final String PERF = "perf";
    public static final String FULL = "full";
    public static final String LAUNCH = "launch";

    private static final String LAUNCH_PREFIX = "RWX_LAUNCH";
    private static final String FULL_PREFIX = "RWX_FULL_";
    private static final String[] PERF_PREFIXES = {
            "RWX_PROF", "RWX_SPIKE", "RWX_LOD", "RWX_FLOW", "RWX_LOAD_",
            "RWX_PERF", "RWX_RENDER", "RWX_STATE_SUM", "RWX_BATCH", "RWX_PHASE",
            "RWX_OBJECT_NULL", "RWX_ZB", "RWX_PATH", "RWX_ASTAR", "RWX_BOUNDS",
            "RWX_CLAMP", "RWX_CMD_CLAMP", "RWX_COUNT_ABORT", "RWX_FAKEEND",
            "RWX_LOCK_MISMATCH", "RWX_ORDER", "RWX_PRUNE", "RWX_RP_STATS",
            "RWX_SOLVER", "RWX_UNREACHABLE", "RWX_TRIGGERSTATS"
    };
    /** AI 专属日志前缀：单独落 logs/rwx-ai.log，便于按 AI 玩家查看决策/队列/订单。 */
    private static final String[] AI_PREFIXES = {
            "RWX_AI_", "RWX_AISTATS", "RWX_QUEUE_COMP", "RWX_FACTORY_POOL", "RWX_BUILDER"
    };
    private static final String[] BATTLE_PREFIXES = {
            "RWX_TEAM", "RWX_INDICATOR", "RWX_BATTLE",
            "RWX_TRIG", "RWX_UNIT", "RWX_PROBE", "RWX_HARVESTER",
            "RWX_RECLAIM", "RWX_SNAP_CLAMP", "RWX_OOB_UNIT"
    };

    private static final long MAX_FILE_BYTES = 20L * 1024L * 1024L;
    private static final Object LOCK = new Object();
    private static final Map<String, Sink> WRITERS = new HashMap<String, Sink>();
    private static volatile File logDirOverride;
    /** RWX：缓冲落盘参数。每行一次 flush 在并行 AI 场景下是全局锁 + 系统调用热点。 */
    private static final int FLUSH_PENDING_CHARS = 32 * 1024;
    private static final long FLUSH_INTERVAL_NS = 200L * 1000000L;

    private static final class Sink {
        final Writer writer;
        long lastFlushNs;
        int pendingChars;
        Sink(Writer writer, long nowNs) {
            this.writer = writer;
            this.lastFlushNs = nowNs;
        }
    }

    private RwxLog() {
    }

    /** 安卓在 Koin 就绪前就能确定日志目录（externalFilesDir/logs），先注入。 */
    public static void setLogDir(File dir) {
        if (dir == null) {
            return;
        }
        if (!dir.isDirectory()) {
            dir.mkdirs();
        }
        logDirOverride = dir;
    }

    public static File logDir() {
        File dir = logDirOverride;
        if (dir != null) {
            if (!dir.isDirectory()) {
                dir.mkdirs();
            }
            return dir;
        }
        try {
            File root = io.github.rwx.LegacyAssetBridge.storageRootDir();
            if (root != null && root.isDirectory()) {
                dir = new File(root, "logs");
            }
        } catch (Throwable ignored) {
            dir = null;
        }
        if (dir == null) {
            dir = new File("logs");
        }
        if (!dir.isDirectory()) {
            dir.mkdirs();
        }
        return dir;
    }

    public static String fileName(String category) {
        if (AI.equals(category)) {
            return "rwx-ai.log";
        }
        if (BATTLE.equals(category)) {
            return "rwx-battle.log";
        }
        if (PERF.equals(category)) {
            return "rwx-prof.log";
        }
        if (FULL.equals(category)) {
            return "rwx-full.log";
        }
        if (LAUNCH.equals(category)) {
            return "rwx-launch.log";
        }
        return "rwx.log";
    }

    /** 按行前缀判断日志类别；不认识的归 main。 */
    public static String classify(String line) {
        if (line == null) {
            return MAIN;
        }
        int i = 0;
        int n = line.length();
        while (i < n && (line.charAt(i) == ' ' || line.charAt(i) == '\t' || line.charAt(i) == '\u001b')) {
            i++;
        }
        if (line.startsWith(LAUNCH_PREFIX, i)) {
            return LAUNCH;
        }
        if (line.startsWith(FULL_PREFIX, i)) {
            return FULL;
        }
        for (String prefix : PERF_PREFIXES) {
            if (line.startsWith(prefix, i)) {
                return PERF;
            }
        }
        for (String prefix : AI_PREFIXES) {
            if (line.startsWith(prefix, i)) {
                return AI;
            }
        }
        for (String prefix : BATTLE_PREFIXES) {
            if (line.startsWith(prefix, i)) {
                return BATTLE;
            }
        }
        return MAIN;
    }

    /** 分类行写进对应文件并返回 true；main 行返回 false（由各平台主日志处理）。 */
    public static boolean route(String line) {
        String category = classify(line);
        if (MAIN.equals(category)) {
            return false;
        }
        write(category, line);
        return true;
    }

    public static void write(String category, String line) {
        if (line == null) {
            return;
        }
        writeToFile(new File(logDir(), fileName(category)), line);
    }

    /** 行级追加写文件（带 20MB 轮转），线程安全；写失败静默忽略。 */
    public static void writeToFile(File file, String line) {
        if (file == null || line == null) {
            return;
        }
        synchronized (LOCK) {
            String key = file.getAbsolutePath();
            try {
                File parent = file.getParentFile();
                if (parent != null && !parent.isDirectory()) {
                    parent.mkdirs();
                }
                if (file.isFile() && file.length() > MAX_FILE_BYTES) {
                    closeWriter(key);
                    File backup = new File(parent, file.getName() + ".1");
                    if (backup.exists()) {
                        backup.delete();
                    }
                    file.renameTo(backup);
                }
                Sink sink = WRITERS.get(key);
                if (sink == null) {
                    Writer w = new BufferedWriter(
                            new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8),
                            64 * 1024);
                    sink = new Sink(w, System.nanoTime());
                    WRITERS.put(key, sink);
                }
                sink.writer.write(line);
                if (!line.endsWith("\n")) {
                    sink.writer.write('\n');
                }
                sink.pendingChars += line.length() + 1;
                long now = System.nanoTime();
                if (sink.pendingChars >= FLUSH_PENDING_CHARS || now - sink.lastFlushNs >= FLUSH_INTERVAL_NS) {
                    sink.writer.flush();
                    sink.pendingChars = 0;
                    sink.lastFlushNs = now;
                }
            } catch (Throwable ignored) {
                closeWriter(key);
            }
        }
    }

    /** 立即把所有已缓冲的日志落盘（暂停/切后台/退出前调用，避免丢日志）。 */
    public static void flushAll() {
        synchronized (LOCK) {
            long now = System.nanoTime();
            for (Sink sink : WRITERS.values()) {
                if (sink == null || sink.pendingChars == 0) {
                    continue;
                }
                try {
                    sink.writer.flush();
                } catch (Throwable ignored) {
                    sink.pendingChars = 0;
                    continue;
                }
                sink.pendingChars = 0;
                sink.lastFlushNs = now;
            }
        }
    }

    private static void closeWriter(String key) {
        Sink sink = WRITERS.remove(key);
        if (sink != null) {
            try {
                sink.writer.close();
            } catch (IOException ignored) {
            }
        }
    }
}
