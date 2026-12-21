package io.github.rwx.util;

import java.util.ArrayDeque;

/**
 * RWX：轻量对象池（单线程复用，游戏逻辑线程使用）。
 *
 * <p>用途：把对局中高频创建/丢弃的临时对象（如 AI 的临时 {@code ArrayList}）复用起来，
 * 减少 GC 压力。{@link #borrow()} 取一个对象（池空时由工厂新建），{@link #release(Object)}
 * 归还；归还时先调用可选的 reset 回调清理状态。
 *
 * <p>非线程安全：调用方必须保证同一实例只在单线程内使用（当前用于游戏逻辑主线程）。
 * 若跨线程使用请用 {@code synchronized} 包住，或改用 {@link RwxByteArrayPool}。
 */
public final class RwxObjectPool<T> {

    public interface Factory<T> {
        T create();
    }

    public interface Reset<T> {
        void reset(T value);
    }

    private final ArrayDeque<T> free = new ArrayDeque<T>();
    private final Factory<T> factory;
    private final Reset<T> reset;
    private final int maxIdle;

    public RwxObjectPool(Factory<T> factory, Reset<T> reset, int maxIdle) {
        this.factory = factory;
        this.reset = reset;
        this.maxIdle = maxIdle < 0 ? 0 : maxIdle;
    }

    public synchronized T borrow() {
        T value = this.free.pollFirst();
        return value != null ? value : this.factory.create();
    }

    public synchronized void release(T value) {
        if (value == null) {
            return;
        }
        if (this.reset != null) {
            this.reset.reset(value);
        }
        if (this.free.size() < this.maxIdle) {
            this.free.addLast(value);
        }
    }

    /** 当前池内空闲对象数（诊断用）。 */
    public int idle() {
        return this.free.size();
    }
}
