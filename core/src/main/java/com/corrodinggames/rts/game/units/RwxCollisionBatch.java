package com.corrodinggames.rts.game.units;

import com.corrodinggames.rts.gameFramework.GameEngine;
import io.github.rwx.probe.RwxFlags;
import io.github.rwx.probe.RwxThreadPolicy;

import io.github.rwx.probe.RwxWorkPool;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/**
 * RWX：碰撞查询批处理。
 *
 * <p>只在 {@code -Drwx.collisionBatch=N}（N>=1）时启用，默认按核心数由
 * {@link RwxThreadPolicy#queryThreads()} 决定（2 核为 0，不开）。
 * 工作线程只做「空间索引查询 + 把候选邻居拷到单位自己的候选数组」，
 * 真正的 {@code resolveSoftCollisionWithUnit} 写回仍在主线程按原顺序串行执行，
 * 因此双向去重与锁步确定性保持不变。行为差异：查询看到的是推挤前的位置。
 *
 * <p>任务按 {@code RWX_COLLISION_CHUNK}（默认 32 个单位）分块提交，避免小核手机上
 * 每单位一个任务造成的调度开销。
 */
public final class RwxCollisionBatch {

    public static final int THREADS = RwxFlags.getInt(
            "RWX_COLLISION_BATCH", "rwx.collisionBatch",
            RwxThreadPolicy.queryThreads(), 0, 8);
    public static final boolean USE = THREADS > 0;
    public static final int CHUNK = RwxFlags.getInt(
            "RWX_COLLISION_CHUNK", "rwx.collisionChunk", 32, 1, 256);

    private static final Object LOCK = new Object();
    private static final List<OrderableUnit> PENDING = new ArrayList<OrderableUnit>();
    private static float pendingDelta;
    private static int pendingNowMillis;
    private static boolean pendingPerf;

    private RwxCollisionBatch() {
    }

    public static void begin(float delta, int nowMillis, boolean perfCollisions) {
        if (!USE) {
            return;
        }
        synchronized (LOCK) {
            PENDING.clear();
            pendingDelta = delta;
            pendingNowMillis = nowMillis;
            pendingPerf = perfCollisions;
        }
    }

    public static void submit(OrderableUnit unit) {
        if (!USE) {
            return;
        }
        synchronized (LOCK) {
            PENDING.add(unit);
        }
    }

    public static void runAndWait(GameEngine engine) {
        if (!USE) {
            return;
        }
        final List<OrderableUnit> snapshot;
        final float delta;
        final int nowMillis;
        final boolean perf;
        synchronized (LOCK) {
            snapshot = new ArrayList<OrderableUnit>(PENDING);
            PENDING.clear();
            delta = pendingDelta;
            nowMillis = pendingNowMillis;
            perf = pendingPerf;
        }
        if (snapshot.isEmpty()) {
            return;
        }
        ExecutorService pool = RwxWorkPool.executor(THREADS);
        int total = snapshot.size();
        int chunkCount = (total + CHUNK - 1) / CHUNK;
        List<Future<?>> futures = new ArrayList<Future<?>>(chunkCount);
        for (int chunk = 0; chunk < chunkCount; chunk++) {
            final int start = chunk * CHUNK;
            final int end = Math.min(total, start + CHUNK);
            futures.add(pool.submit(() -> {
                for (int i = start; i < end; i++) {
                    OrderableUnit unit = snapshot.get(i);
                    try {
                        unit.rwxPreQueryCollision(engine, delta, nowMillis, perf);
                    } catch (Throwable t) {
                        io.github.rwx.probe.RwxPerf.out(
                                "RWX_COLLISION_BATCH worker failed unit=" + unit.objectId + " " + t);
                    }
                }
            }));
        }
        for (Future<?> future : futures) {
            try {
                future.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                io.github.rwx.probe.RwxPerf.out("RWX_COLLISION_BATCH join failed " + e);
            }
        }
    }
}
