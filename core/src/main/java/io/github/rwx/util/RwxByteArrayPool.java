package io.github.rwx.util;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.WeakHashMap;

/**
 * RWX：带引用计数的 {@code byte[]} 对象池。
 *
 * <p>背景：{@code PathCostMap.c()/e()} 每次重建障碍/单位代价表都会 {@code new byte[width*height]}
 * （350×350 地图一张 ≈ 122 KB，一次建筑落成要重建 7 张移动类型表）。这些数组会被在途的
 * {@code Path} 快照引用（{@code Path.z/A}），所以不能像普通临时数组那样原地复用，
 * 必须等所有引用它的路径都结束（{@code Path.f()}）后才能回收。
 *
 * <p>做法：
 * <ul>
 *   <li>池按数组长度分桶，{@link #acquire(int)} 取一块（池空则新建），此时引用计数 = 1
 *       （归 {@code PathCostMap} 持有）；</li>
 *   <li>{@code Path.e()} 取快照时 {@link #retain(byte[])}，{@code Path.f()} 释放引用时
 *       {@link #release(byte[])}；</li>
 *   <li>{@code PathCostMap} 换下旧数组时 {@link #release(byte[])} 自己的那一份；</li>
 *   <li>引用计数归零才回到空闲列表，下次 {@link #acquire(int)} 直接复用。</li>
 * </ul>
 *
 * <p>引用计数用 {@link WeakHashMap} 按数组身份记录：若某条路径被直接丢弃而没有走到
 * {@code Path.f()}，数组随路径一起被 GC，弱引用条目自动清理，不会把池撑爆。
 *
 * <p>线程安全：{@code acquire/release/retain} 会加锁——{@code Path.f()} 在寻路线程调用，
 * {@code PathCostMap} 与 {@code Path.e()} 在逻辑线程调用。
 */
public final class RwxByteArrayPool {

    /** 每种长度最多缓存几块（350×350 时约 122 KB/块，8 块 ≈ 1 MB）。 */
    private static final int MAX_IDLE_PER_SIZE = 8;

    private static final Object LOCK = new Object();
    private static final HashMap<Integer, ArrayDeque<byte[]>> FREE = new HashMap<Integer, ArrayDeque<byte[]>>();
    private static final WeakHashMap<byte[], int[]> REFS = new WeakHashMap<byte[], int[]>();

    private static long hits = 0L;
    private static long misses = 0L;

    private RwxByteArrayPool() {
    }

    /** 取一块指定长度的数组（内容未清零，调用方负责填充）。初始引用计数为 1。 */
    public static byte[] acquire(int length) {
        if (length <= 0) {
            return new byte[0];
        }
        synchronized (LOCK) {
            ArrayDeque<byte[]> queue = FREE.get(Integer.valueOf(length));
            byte[] value = queue != null ? queue.pollFirst() : null;
            if (value == null) {
                value = new byte[length];
                misses++;
            } else {
                hits++;
            }
            REFS.put(value, new int[]{1});
            return value;
        }
    }

    /** 增加一个引用（路径快照持有）。 */
    public static void retain(byte[] value) {
        if (value == null || value.length == 0) {
            return;
        }
        synchronized (LOCK) {
            int[] count = REFS.get(value);
            if (count == null) {
                // 理论上不会发生（acquire 时已登记）；防御性补登记。
                REFS.put(value, new int[]{1});
            } else {
                count[0]++;
            }
        }
    }

    /** 释放一个引用；归零后放回池中（超过上限则直接丢弃交给 GC）。 */
    public static void release(byte[] value) {
        if (value == null || value.length == 0) {
            return;
        }
        synchronized (LOCK) {
            int[] count = REFS.get(value);
            if (count == null) {
                return;
            }
            count[0]--;
            if (count[0] > 0) {
                return;
            }
            REFS.remove(value);
            ArrayDeque<byte[]> queue = FREE.get(Integer.valueOf(value.length));
            if (queue == null) {
                queue = new ArrayDeque<byte[]>();
                FREE.put(Integer.valueOf(value.length), queue);
            }
            if (queue.size() < MAX_IDLE_PER_SIZE) {
                queue.addLast(value);
            }
        }
    }

    /** 诊断：命中/未命中次数。 */
    public static String stats() {
        synchronized (LOCK) {
            return "arrPool hit=" + hits + " miss=" + misses;
        }
    }
}
