package io.github.rwx.pathing;

import com.corrodinggames.rts.game.units.UnitMovementType;
import com.corrodinggames.rts.gameFramework.pathfinding.FlowField;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * RWX：跨单位的流场共享池。
 *
 * <p>背景：引擎自带流场（{@code DynamicUnitPath} + {@code FlowField}），但
 * {@code OrderableUnit.L} 默认 false，整套代码闲置。原因不难猜——原版把流场挂在
 * {@code PathEngine.e} 这个 static 字段上，全局只有一个场；一旦开启，
 * <b>每个单位都会自己跑一次全图 Dijkstra</b>（O(地图格数)，约 12 万格），
 * 2000 个单位就是 2000 次全图搜索，比 A* 慢两个数量级，必然把帧拖垮。
 *
 * <p>本池要解决的就是这件事：把「目的地」当作 key 缓存流场，同目标的单位共享同一个场。
 * 一次全图 Dijkstra 的结果，全组复用。
 *
 * <h3>为什么 key 要量化</h3>
 * 框选移动时每个单位的目标格都不同（队形展开），精确 key 命中率为 0。
 * 所以按 {@link #QUANT} 格把目标格量化成「簇」，同簇共享一个场。
 * 场的终点取<b>簇内第一个请求者的真实目标格</b>，后续共享者的方向偏差不超过一个簇。
 * 单位走到终点附近时场方向归零，{@code FlowFieldPathPositionProvider} 返回 null，
 * 上层（{@code OrderableUnit}）本来就把 null 当「本帧没有下一个航点」处理，
 * 会走既有的重算/到达判定，不需要额外改动。
 *
 * <h3>预算</h3>
 * 建场是固定成本（全图 Dijkstra）。{@link #BUILD_BUDGET} 限制单个 tick 最多建几个场，
 * 超预算的请求由 {@code PathSolver} 回退到 A*（短路径反而更便宜），不会阻塞主线程。
 *
 * <p>全部由系统属性控制，默认关闭，行为与改动前完全一致：
 * <table>
 *   <tr><th>系统属性</th><th>缺省</th><th>含义</th></tr>
 *   <tr><td>rwx.flowField</td><td>0</td><td>1 = 启用流场共享池</td></tr>
 *   <tr><td>rwx.flowQuant</td><td>8</td><td>目标格量化粒度（格）</td></tr>
 *   <tr><td>rwx.flowMax</td><td>8</td><td>池内最多保留几个场（LRU 淘汰）</td></tr>
 *   <tr><td>rwx.flowTtl</td><td>240</td><td>多少 tick 未被使用即淘汰</td></tr>
 *   <tr><td>rwx.flowBuilds</td><td>1</td><td>单 tick 最多新建几个场</td></tr>
 *   <tr><td>rwx.flowMinTiles</td><td>20</td><td>短于此距离（格）不走流场，仍用 A*</td></tr>
 * </table>
 */
public final class RwxFlowFieldPool {

    /** 是否启用流场共享。默认关闭，保持与改动前逐 tick 一致。 */
    public static final boolean ENABLED;

    /** 目标格量化粒度（格）。同簇共享一个场。 */
    public static final int QUANT;

    /** 池容量（LRU）。每个场约 2×宽×高 字节，350×350 图约 245 KB。 */
    public static final int MAX_FIELDS;

    /** 未被使用的场保留多少 tick。 */
    public static final int TTL_TICKS;

    /** 单 tick 最多新建几个场。 */
    public static final int BUILD_BUDGET;

    /** 短于此距离（格）的请求不走流场。 */
    public static final int MIN_DIST_TILES;

    private static final Object LOCK = new Object();
    private static final HashMap<Long, Entry> POOL = new HashMap<Long, Entry>();

    private static int buildTick = Integer.MIN_VALUE;
    private static int buildCount = 0;
    private static long hitCount = 0L;
    private static long missCount = 0L;
    private static long builtCount = 0L;
    private static long evictedCount = 0L;

    static {
        ENABLED = intValue("rwx.flowField", "RWX_FLOW_FIELD", 0, 0, 1) != 0;
        QUANT = intValue("rwx.flowQuant", "RWX_FLOW_QUANT", 8, 1, 64);
        MAX_FIELDS = intValue("rwx.flowMax", "RWX_FLOW_MAX", 8, 1, 64);
        TTL_TICKS = intValue("rwx.flowTtl", "RWX_FLOW_TTL", 240, 10, 100000);
        BUILD_BUDGET = intValue("rwx.flowBuilds", "RWX_FLOW_BUILDS", 1, 1, 64);
        MIN_DIST_TILES = intValue("rwx.flowMinTiles", "RWX_FLOW_MIN_TILES", 20, 0, 4096);
    }

    /**
     * 三级取值：系统属性 → 环境变量 → {@code rwx-flags.txt}。
     *
     * <p>桌面端用 {@code -Drwx.flowField=1}；安卓端设不了 JVM 参数，
     * 在游戏数据根目录的 {@code rwx-flags.txt} 里写 {@code RWX_FLOW_FIELD=1} 即可。
     * 这与 {@code RwxRouteTuning} 的口径一致。
     */
    private static int intValue(String property, String env, int fallback, int min, int max) {
        int value = fallback;
        String text = System.getProperty(property);
        if (text == null || text.trim().isEmpty()) {
            text = System.getenv(env);
        }
        if (text == null || text.trim().isEmpty()) {
            // 兜底读取：早期类加载时存储根目录可能还没准备好，RwxFlags 抛异常不能连累本类初始化
            // （本类初始化失败会让 OrderableUnit.L 抛 ExceptionInInitializerError，整个游戏起不来）。
            try {
                text = io.github.rwx.probe.RwxFlags.get(env);
            } catch (Throwable ignored) {
                text = null;
            }
        }
        if (text != null && !text.trim().isEmpty()) {
            try {
                value = Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        if (value < min) {
            value = min;
        }
        if (value > max) {
            value = max;
        }
        return value;
    }

    private static final class Entry {
        final FlowField field;
        int lastUsedTick;

        Entry(FlowField field, int tick) {
            this.field = field;
            this.lastUsedTick = tick;
        }
    }

    /** 目标格 → 量化后的 key（含移动类型，避免陆/水/空互相串场）。 */
    public static long key(UnitMovementType type, int tileX, int tileY) {
        int qx = Math.floorDiv(tileX, QUANT) & 0x1FFFFF;
        int qy = Math.floorDiv(tileY, QUANT) & 0x1FFFFF;
        return ((long) (type == null ? 0 : type.ordinal()) << 42) | ((long) qx << 21) | (long) qy;
    }

    /**
     * 取一个已就绪的场。命中返回共享场（不要修改它），未命中返回 null。
     *
     * <p>调用方是 {@code PathSolver} 的求解线程，必须保持 O(1)，锁内只做一次哈希查找。
     */
    public static FlowField acquire(UnitMovementType type, int tileX, int tileY, int tick) {
        if (!ENABLED) {
            return null;
        }
        long k = key(type, tileX, tileY);
        synchronized (LOCK) {
            Entry entry = POOL.get(k);
            if (entry == null) {
                missCount++;
                return null;
            }
            entry.lastUsedTick = tick;
            hitCount++;
            return entry.field;
        }
    }

    /** 把一个刚建好的场放进池。已有同 key 时丢弃新场（保留先到的）。 */
    public static void publish(UnitMovementType type, int tileX, int tileY, FlowField field, int tick) {
        if (!ENABLED || field == null) {
            return;
        }
        long k = key(type, tileX, tileY);
        synchronized (LOCK) {
            if (POOL.containsKey(k)) {
                return;
            }
            if (POOL.size() >= MAX_FIELDS) {
                evictOldestLocked();
            }
            POOL.put(k, new Entry(field, tick));
            builtCount++;
        }
    }

    /**
     * 申请一次建场额度。返回 true 表示本 tick 还能建场，调用方应当真的去建。
     *
     * <p>额度按 tick 重置；超预算时调用方应回退 A*，不要在这里等待。
     */
    public static boolean tryReserveBuild(int tick) {
        if (!ENABLED) {
            return false;
        }
        synchronized (LOCK) {
            if (buildTick != tick) {
                buildTick = tick;
                buildCount = 0;
            }
            if (buildCount >= BUILD_BUDGET) {
                return false;
            }
            buildCount++;
            return true;
        }
    }

    /** 每 tick 调一次：清理长时间未使用的场。内部按 60 tick 节流，本身很便宜。 */
    public static void tick(int tick) {
        if (!ENABLED) {
            return;
        }
        if (tick % 60 != 0) {
            return;
        }
        synchronized (LOCK) {
            Iterator<Map.Entry<Long, Entry>> it = POOL.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Long, Entry> item = it.next();
                if (tick - item.getValue().lastUsedTick > TTL_TICKS) {
                    it.remove();
                    evictedCount++;
                }
            }
        }
    }

    private static void evictOldestLocked() {
        Long oldestKey = null;
        int oldestTick = Integer.MAX_VALUE;
        for (Map.Entry<Long, Entry> item : POOL.entrySet()) {
            if (item.getValue().lastUsedTick < oldestTick) {
                oldestTick = item.getValue().lastUsedTick;
                oldestKey = item.getKey();
            }
        }
        if (oldestKey != null) {
            POOL.remove(oldestKey);
            evictedCount++;
        }
    }

    /** 诊断行：命中率能直接说明量化粒度选得对不对。 */
    public static String stats() {
        long total;
        long hit;
        long miss;
        long built;
        long evicted;
        int size;
        synchronized (LOCK) {
            total = hitCount + missCount;
            hit = hitCount;
            miss = missCount;
            built = builtCount;
            evicted = evictedCount;
            size = POOL.size();
        }
        int pct = total == 0 ? 0 : (int) (hit * 100 / total);
        return "flow hit=" + hit + " miss=" + miss + " rate=" + pct + "% built=" + built
                + " evicted=" + evicted + " size=" + size + " q=" + QUANT;
    }

    public static void resetStats() {
        synchronized (LOCK) {
            hitCount = 0L;
            missCount = 0L;
            builtCount = 0L;
            evictedCount = 0L;
        }
    }

    private RwxFlowFieldPool() {
    }
}
