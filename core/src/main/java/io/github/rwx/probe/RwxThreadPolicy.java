package io.github.rwx.probe;

/**
 * RWX：按 CPU 核心数统一分配「可并行任务」的线程数。
 *
 * <p>逻辑主线程与渲染线程各占一核（桌面/安卓都是双线程模型），剩余核心才是全局预算。
 * 所有工作线程总数不超过 {@code cores - 2}：
 * <ul>
 *   <li>寻路 solver 常驻，占用预算的一半（上限 3）；</li>
 *   <li>碰撞查询与 AI 每队决策共用同一个工作池（不同阶段，不会同时跑），占用剩余预算（上限 4）；</li>
 *   <li>地图层解码只在加载期发生，沿用工作池大小。</li>
 * </ul>
 * 8 核：预算 6 = solver 3 + work 3；4 核：预算 2 = solver 1 + work 1；2 核：solver 1、work 0。
 */
public final class RwxThreadPolicy {

    private static final int CORES = Math.max(1,
            com.corrodinggames.rts.gameFramework.Utility.getCpuCoreCount());
    private static final int BUDGET = Math.max(1, CORES - 2);
    private static final int SOLVERS = Math.max(1, Math.min(3, BUDGET / 2));
    private static final int WORKERS = Math.max(0, Math.min(4, BUDGET - SOLVERS));

    private RwxThreadPolicy() {
    }

    public static int cores() {
        return CORES;
    }

    /** 除逻辑/渲染主线程外可用的核心数（全局工作线程预算）。 */
    public static int spareCores() {
        return BUDGET;
    }

    public static int budget() {
        return BUDGET;
    }

    /** 求解型线程（寻路）：2/4 核→1、6 核→2、8 核→3。 */
    public static int solverThreads() {
        return SOLVERS;
    }

    /** 查询/决策型线程（碰撞查询、AI 每队决策共用）：4 核→1、8 核→3、16 核→4；2 核不开。 */
    public static int queryThreads() {
        return WORKERS;
    }

    /** 地图层解码：只在加载期，沿用工作池大小。 */
    public static int decodeThreads() {
        return WORKERS;
    }

    /** AI 每队决策：与碰撞查询共用工作池，大小相同。 */
    public static int aiThreads() {
        return WORKERS;
    }

    public static int clamp(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }
}
