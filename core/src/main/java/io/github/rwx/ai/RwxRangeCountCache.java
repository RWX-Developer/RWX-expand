package io.github.rwx.ai;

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
 * 所以缓存按<em>单位实例</em>分槽，用对象身份做 key。
 *
 * <p>RWX 对象池化：原来每个（条件 × 单位）槽位是 {@code IdentityHashMap<Object, long[]>}
 * 里的一条 Entry + 一个 {@code long[6]}，万单位 × 多条件就是几万个小对象和 2~3 倍的
 * 引用数组，全部落在老年代，GC 时反复扫描。这里改成平坦的开放寻址表：
 * {@code Object[] keys} + 扁平 {@code long[] vals}（每条 6 个槽位），无逐条对象分配。
 */
public final class RwxRangeCountCache {

    /** 静止单位的范围计数最多隔多少 tick 强制刷新一次（兜底，防漏检）。 */
    public static final int TTL_TICKS = rwxTtl();

    private static int rwxTtl() {
        return io.github.rwx.probe.RwxFlags.getInt(
                "RWX_TRIG_COUNT_CACHE_TICKS", "rwx.trigCountCacheTicks", 8, 1, 240);
    }

    /** 缓存条目上限；长局里单位不断增删，超了直接清空，不做 LRU。 */
    private static final int MAX_ENTRIES = 4096;

    /** 每条记录的 long 槽位数：count / worldN / cx / cy / tick / cap。 */
    private static final int STRIDE = 6;

    public static long HITS = 0L;
    public static long MISSES = 0L;

    private Object[] keys;
    private long[] vals;
    private int size;

    /** 指纹里的「自身格坐标」：32 世界单位一格，够窄又不至于每挪一点就失效。 */
    public static int cell(float px) {
        // 用 floor 而不是强转：负坐标强转会向零截断，-0.03 和 +0.03 会落到同一格。
        return (int) Math.floor(px * 0.03125f);
    }

    private static int hash(Object owner) {
        int h = System.identityHashCode(owner);
        h ^= (h >>> 16);
        return h * 0x9E3779B1;
    }

    private void ensureCapacity() {
        if (this.keys == null) {
            this.keys = new Object[64];
            this.vals = new long[64 * STRIDE];
            return;
        }
        if (this.size >= MAX_ENTRIES) {
            // 与旧实现一致：超过上限直接清空，不做 LRU。
            java.util.Arrays.fill(this.keys, null);
            this.size = 0;
            return;
        }
        if (this.size * 2 < this.keys.length || this.keys.length >= MAX_ENTRIES) {
            return;
        }
        Object[] oldKeys = this.keys;
        long[] oldVals = this.vals;
        int newLen = oldKeys.length << 1;
        this.keys = new Object[newLen];
        this.vals = new long[newLen * STRIDE];
        this.size = 0;
        for (int i = 0; i < oldKeys.length; i++) {
            Object k = oldKeys[i];
            if (k == null) {
                continue;
            }
            insertSlot(k, oldVals, i * STRIDE);
        }
    }

    private int insertSlot(Object owner, long[] srcVals, int srcBase) {
        int mask = this.keys.length - 1;
        int i = hash(owner) & mask;
        while (true) {
            Object k = this.keys[i];
            if (k == null) {
                this.keys[i] = owner;
                System.arraycopy(srcVals, srcBase, this.vals, i * STRIDE, STRIDE);
                this.size++;
                return i;
            }
            if (k == owner) {
                System.arraycopy(srcVals, srcBase, this.vals, i * STRIDE, STRIDE);
                return i;
            }
            i = (i + 1) & mask;
        }
    }

    /** 查找槽位下标；不存在返回 -1。 */
    private int find(Object owner) {
        if (this.keys == null) {
            return -1;
        }
        int mask = this.keys.length - 1;
        int i = hash(owner) & mask;
        while (true) {
            Object k = this.keys[i];
            if (k == null) {
                return -1;
            }
            if (k == owner) {
                return i;
            }
            i = (i + 1) & mask;
        }
    }

    /** 指纹一致返回缓存计数；否则返回 -1 表示必须重扫。 */
    public int get(Object owner, int worldN, int cx, int cy, int cap, long tick) {
        int i = find(owner);
        if (i < 0) {
            MISSES++;
            return -1;
        }
        int b = i * STRIDE;
        long[] v = this.vals;
        if (v[b] < 0L) {
            MISSES++;
            return -1;
        }
        if (v[b + 1] != worldN || v[b + 2] != cx || v[b + 3] != cy || v[b + 5] != cap) {
            MISSES++;
            return -1;
        }
        if (tick < v[b + 4] || tick - v[b + 4] >= TTL_TICKS) {
            MISSES++;
            return -1;
        }
        HITS++;
        return (int) v[b];
    }

    public void put(Object owner, int count, int worldN, int cx, int cy, int cap, long tick) {
        ensureCapacity();
        int mask = this.keys.length - 1;
        int i = hash(owner) & mask;
        while (true) {
            Object k = this.keys[i];
            if (k == null) {
                this.keys[i] = owner;
                this.size++;
                break;
            }
            if (k == owner) {
                break;
            }
            i = (i + 1) & mask;
        }
        int b = i * STRIDE;
        long[] v = this.vals;
        v[b] = count;
        v[b + 1] = worldN;
        v[b + 2] = cx;
        v[b + 3] = cy;
        v[b + 4] = tick;
        v[b + 5] = cap;
    }
}
