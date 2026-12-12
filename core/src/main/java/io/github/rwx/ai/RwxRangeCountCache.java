package io.github.rwx.ai;

import java.util.IdentityHashMap;

/**
 * 自动触发「范围计数」的结果缓存。
 *
 * <p>自动触发条件每 2/4/8 tick 求值一次，{@code numberOfUnitsInTeam(withinRange=400) > 0}
 * 这类条件每次都要走一遍空间索引。一座静止的炮塔，周围什么都没变，却每轮都重扫。
 *
 * <p>指纹取三样全免费的量：
 * <ul>
 *   <li>全局对象数（{@code GameObject.dK().size()}，O(1)）—— 有单位生成/销毁就变</li>
 *   <li>自身格坐标（32 世界单位一格）—— 自己挪窝了就变</li>
 *   <li>计数上限 cap —— 阈值不同，饱和值不可复用</li>
 * </ul>
 * 三者都不变且未超过 {@link #TTL_TICKS}，范围内计数不可能变，直接复用；
 * 变了才重扫。{@code TTL_TICKS} 是兜底：敌人走进走出不会改变对象总数，
 * 所以静止单位也要周期性真扫一次，避免永久漏检。
 *
 * <p>条件节点是配置级共享的（同型单位共用同一批 {@code CustomUnitCondition}），
 * 所以缓存按<em>单位实例</em>分槽，必须用 {@link IdentityHashMap}。
 */
public final class RwxRangeCountCache {

    /** 静止单位的范围计数最多隔多少 tick 强制刷新一次（兜底，防漏检）。 */
    public static final int TTL_TICKS = rwxTtl();

    private static int rwxTtl() {
        String s = System.getProperty("rwx.trigCountCacheTicks", "8");
        int v;
        try {
            v = Integer.parseInt(s == null ? "8" : s.trim());
        } catch (NumberFormatException e) {
            v = 8;
        }
        if (v < 1) {
            v = 1;
        }
        if (v > 240) {
            v = 240;
        }
        return v;
    }

    /** 缓存条目上限；长局里单位不断增删，超了直接清空，不做 LRU。 */
    private static final int MAX_ENTRIES = 4096;

    public static long HITS = 0L;
    public static long MISSES = 0L;

    private IdentityHashMap<Object, long[]> map;

    /** 指纹里的「自身格坐标」：32 世界单位一格，够窄又不至于每挪一点就失效。 */
    public static int cell(float px) {
        // 用 floor 而不是强转：负坐标强转会向零截断，-0.03 和 +0.03 会落到同一格。
        return (int) Math.floor(px * 0.03125f);
    }

    private long[] slot(Object owner) {
        if (this.map == null) {
            this.map = new IdentityHashMap<Object, long[]>();
        }
        long[] s = this.map.get(owner);
        if (s == null) {
            if (this.map.size() >= MAX_ENTRIES) {
                this.map.clear();
            }
            s = new long[6];
            s[0] = -1L;
            this.map.put(owner, s);
        }
        return s;
    }

    /** 指纹一致返回缓存计数；否则返回 -1 表示必须重扫。 */
    public int get(Object owner, int worldN, int cx, int cy, int cap, long tick) {
        long[] s = slot(owner);
        if (s[0] < 0L) {
            MISSES++;
            return -1;
        }
        if (s[1] != worldN || s[2] != cx || s[3] != cy || s[5] != cap) {
            MISSES++;
            return -1;
        }
        if (tick < s[4] || tick - s[4] >= TTL_TICKS) {
            MISSES++;
            return -1;
        }
        HITS++;
        return (int) s[0];
    }

    public void put(Object owner, int count, int worldN, int cx, int cy, int cap, long tick) {
        long[] s = slot(owner);
        s[0] = count;
        s[1] = worldN;
        s[2] = cx;
        s[3] = cy;
        s[4] = tick;
        s[5] = cap;
    }
}
