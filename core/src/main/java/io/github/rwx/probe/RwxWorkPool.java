package io.github.rwx.probe;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * RWX：碰撞查询与 AI 每队决策共用的固定工作池。
 *
 * <p>两者在 tick 内是不同阶段，不会同时提交任务；共用一个池可以避免
 * 「查询池 + AI 池」各开一份线程导致总线程数超过核心数预算。
 */
public final class RwxWorkPool {

    private static ExecutorService pool;
    private static int poolSize;

    private RwxWorkPool() {
    }

    public static synchronized ExecutorService executor(int requested) {
        int want = Math.max(1, requested);
        if (pool == null) {
            poolSize = want;
            final AtomicInteger seq = new AtomicInteger();
            ThreadFactory factory = runnable -> {
                Thread t = new Thread(runnable, "rwx-work-" + seq.incrementAndGet());
                t.setDaemon(true);
                return t;
            };
            pool = Executors.newFixedThreadPool(want, factory);
        }
        return pool;
    }

    public static synchronized int size() {
        return poolSize;
    }
}
