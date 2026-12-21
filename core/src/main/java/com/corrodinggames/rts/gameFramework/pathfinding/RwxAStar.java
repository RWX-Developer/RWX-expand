package com.corrodinggames.rts.gameFramework.pathfinding;

import java.util.LinkedList;

/**
 * RWX：唯一的寻路 A* 实现（默认启用；-Drwx.astar=0 才回退原版双侧 A*）。
 *
 * 设计尽量简单，只保留规则必需的部分：
 *  - 8 方向移动，禁止贴角斜穿（对角要求两侧正交格都可走）；
 *  - 二叉堆维护 open 表，同 f 时用更小的 h 优先（更愿意朝目标直走，避免贴边走）；
 *  - 步进代价 = 1 + 格子代价×COST_SCALE（直走），斜走再乘 1.414；
 *  - 目标接受半径（Chebyshev）：终点可落在以目标格为中心、边长 2r+1 的方框内任意可走格，
 *    与原版 PathSolver.e() 的“目标半径 s5”一致——右键点在被建筑/单位占住的格子上时，
 *    不再因为目标格不可走而回退到旧求解器；
 *  - 起点格允许不可走（单位站在建筑/特殊地形上时照常出发）；
 *  - 目标方框内没有可走格、或起点与目标方框不在同一连通地形组 → 直接判不可达；
 *  - 展开节点超过 MAX_EXPAND 才返回 null，交回旧求解器（保底，正常几乎不触发）。
 *
 * 地形与移动类型：
 *  - PathSolver.a(x,y) 返回「地形代价 + 建筑代价 + 物件代价×10」，任一层为 -1 即不可走；
 *  - 三张代价图按移动类型分别维护（PathCostMap 通过 C.a(UnitMovementType) 取图）。
 *
 * 复用缓冲：每线程一份 scratch（gScore/cameFrom/closed/hScore/heap/touched），
 * 用 dirty 列表只重置本次写过的格子，不清整张表（与每次新建零值数组逐字节等价）。
 */
public final class RwxAStar {

    // 扩展上限：实验台实测 6000 在合成复杂图上会“明明可达却放弃”，放宽到 60000 仍超限才交回旧求解器。
    private static final int MAX_EXPAND = io.github.rwx.probe.RwxFlags.getInt(
            "RWX_ASTAR_MAX_EXPAND", "rwx.astar.maxExpand", 60000, 1000, 2000000);
    // 地形代价换算系数：代价 10 的格子相当于多花 1 步。可用 -Drwx.astar.costScale 调整。
    private static final float COST_SCALE = io.github.rwx.probe.RwxFlags.getFloat(
            "RWX_ASTAR_COST_SCALE", "rwx.astar.costScale", 0.1f, 0.0f, 10.0f);

    // RWX：首次调用/首次失败/首次回退各打一行，方便确认 A* 真的在跑（各只打一次，不刷屏）。
    private static boolean rwxLoggedOk = false;
    private static boolean rwxLoggedFail = false;
    private static boolean rwxLoggedFallback = false;
    private static boolean rwxLoggedSnap = false;

    private RwxAStar() {
    }

    /** 到目标方框（中心 ex,ey，半径 r）的 octile 启发式，对方框可采纳。 */
    private static float heuristic(int x, int y, int ex, int ey, int r) {
        int dx = Math.abs(x - ex) - r;
        int dy = Math.abs(y - ey) - r;
        if (dx < 0) { dx = 0; }
        if (dy < 0) { dy = 0; }
        int min = Math.min(dx, dy);
        int max = Math.max(dx, dy);
        return (float) (max + (Math.sqrt(2.0) - 1.0) * min);
    }

    /** 兼容旧调用（tools/pathlab）：精确目标格、失败返回 null。 */
    public static LinkedList<PathPoint> find(PathSolver solver, int sx, int sy, int ex, int ey) {
        return find(solver, sx, sy, ex, ey, 0, null);
    }

    /**
     * @param goalRadius 目标接受半径（Chebyshev，格），来自 Path.n
     * @param path       非 null 时：不可达置 endUnreachable 并返回空表；为 null（工具台）时失败返回 null
     * @return 航点表（起点优先，不含重复起点）；返回 null 表示扩展超限，调用方应回退旧求解器
     */
    public static LinkedList<PathPoint> find(PathSolver solver, int sx, int sy, int ex, int ey,
                                             int goalRadius, Path path) {
        int w = solver.g;
        int h = solver.h;
        if (w <= 0 || h <= 0) { return null; }
        if (sx < 0 || sy < 0 || sx >= w || sy >= h) { return null; }
        if (goalRadius < 0) { goalRadius = 0; }
        boolean toolMode = path == null;
        if (ex < 0 || ey < 0 || ex >= w || ey >= h) {
            return fail(toolMode, path);
        }

        // 目标方框内至少有一格可走，否则直接判不可达（避免空跑整张图）；规则与旧求解器共用。
        if (!RwxPathRules.goalBoxHasWalkable(solver, ex, ey, goalRadius)) {
            return fail(toolMode, path);
        }
        // 地形组快速失败：起点与目标方框不在同一连通地形组时，A* 会白扫整个连通区
        if (!RwxPathRules.sameTerrainGroup(solver, sx, sy, ex, ey, goalRadius)) {
            return fail(toolMode, path);
        }

        int total = w * h;
        RwxScratch sc = SCRATCH.get();
        if (sc == null) {
            sc = new RwxScratch();
            SCRATCH.set(sc);
        }
        if (sc.gScore == null || sc.gScore.length < total) {
            sc.gScore = new float[total];
            sc.cameFrom = new int[total];
            sc.closed = new boolean[total];
            sc.hScore = new float[total];
            sc.heap = new int[total];
            sc.touched = new int[total];
            java.util.Arrays.fill(sc.gScore, Float.MAX_VALUE);
            java.util.Arrays.fill(sc.cameFrom, -1);
            sc.touchedN = 0;
        } else {
            int[] rwxTouched = sc.touched;
            float[] rwxG = sc.gScore;
            int[] rwxC = sc.cameFrom;
            boolean[] rwxCl = sc.closed;
            float[] rwxH = sc.hScore;
            for (int ti = 0; ti < sc.touchedN; ti++) {
                int idx = rwxTouched[ti];
                if (idx < total) {
                    rwxG[idx] = Float.MAX_VALUE;
                    rwxC[idx] = -1;
                    rwxCl[idx] = false;
                    rwxH[idx] = 0.0f;
                }
            }
            sc.touchedN = 0;
        }
        float[] gScore = sc.gScore;
        int[] cameFrom = sc.cameFrom;
        boolean[] closed = sc.closed;
        float[] hScore = sc.hScore;
        int[] heap = sc.heap;
        int[] touched = sc.touched;
        int touchedN = 0;

        int heapSize = 0;
        int start = sy * w + sx;
        gScore[start] = 0.0f;
        hScore[start] = heuristic(sx, sy, ex, ey, goalRadius);
        touched[touchedN++] = start;
        heap[heapSize++] = start;

        int expanded = 0;
        final int[] dxs = {1, -1, 0, 0, 1, 1, -1, -1};
        final int[] dys = {0, 0, 1, -1, 1, -1, 1, -1};

        while (heapSize > 0) {
            int cur = heapPop(heap, heapSize, gScore, hScore);
            heapSize--;
            if (closed[cur]) { continue; }
            closed[cur] = true;
            int cx = cur % w;
            int cy = cur / w;
            if (RwxPathRules.withinGoalRadius(cx, cy, ex, ey, goalRadius) && solver.a(cx, cy) != -1) {
                LinkedList rwxPath = buildPath(cameFrom, cur, w);
                sc.touchedN = touchedN;
                if (goalRadius > 0 && !rwxLoggedSnap) {
                    rwxLoggedSnap = true;
                    io.github.rwx.probe.RwxPerf.out("RWX_ASTAR goal-radius r=" + goalRadius
                            + " end=" + ex + "," + ey + " landed=" + cx + "," + cy);
                }
                if (!rwxLoggedOk) {
                    rwxLoggedOk = true;
                    io.github.rwx.probe.RwxPerf.out("RWX_ASTAR ok map=" + w + "x" + h + " nodes=" + rwxPath.size()
                            + " expand=" + expanded + " costScale=" + COST_SCALE + " radius=" + goalRadius);
                }
                return rwxPath;
            }
            if (++expanded > MAX_EXPAND) {
                sc.touchedN = touchedN;
                if (!rwxLoggedFallback) {
                    rwxLoggedFallback = true;
                    io.github.rwx.probe.RwxPerf.out("RWX_ASTAR fallback-to-legacy map=" + w + "x" + h
                            + " expand=" + expanded + " start=" + sx + "," + sy + " end=" + ex + "," + ey);
                }
                return null;
            }

            for (int d = 0; d < 8; d++) {
                int nx = cx + dxs[d];
                int ny = cy + dys[d];
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) { continue; }
                int tileCost = solver.a(nx, ny);
                if (tileCost == -1) { continue; }
                boolean diagonal = d >= 4;
                if (diagonal) {
                    // 禁止贴角斜穿：两侧任一格不可走就不许斜走
                    if (solver.a(cx + dxs[d], cy) == -1 || solver.a(cx, cy + dys[d]) == -1) { continue; }
                }
                int ni = ny * w + nx;
                if (closed[ni]) { continue; }
                float step = (1.0f + tileCost * COST_SCALE) * (diagonal ? 1.4142135f : 1.0f);
                float tentative = gScore[cur] + step;
                float rwxOld = gScore[ni];
                if (tentative >= rwxOld) { continue; }
                if (rwxOld == Float.MAX_VALUE && touchedN < touched.length) {
                    // 第一次发现该格：记进 dirty 列表，供下次调用前重置
                    touched[touchedN++] = ni;
                }
                gScore[ni] = tentative;
                cameFrom[ni] = cur;
                hScore[ni] = heuristic(nx, ny, ex, ey, goalRadius);
                if (heapSize < heap.length) {
                    heap[heapSize] = ni;
                    siftUp(heap, heapSize, gScore, hScore);
                    heapSize++;
                }
            }
        }
        if (!rwxLoggedFail) {
            rwxLoggedFail = true;
            io.github.rwx.probe.RwxPerf.out("RWX_ASTAR fail-to-find map=" + w + "x" + h + " expand=" + expanded
                    + " start=" + sx + "," + sy + " end=" + ex + "," + ey + " radius=" + goalRadius);
        }
        sc.touchedN = touchedN;
        return fail(toolMode, path);
    }

    private static LinkedList<PathPoint> fail(boolean toolMode, Path path) {
        if (!toolMode && path != null) {
            path.endUnreachable = true;
        }
        return toolMode ? null : new LinkedList<PathPoint>();
    }

    /** RWX：A* 复用缓冲（见类注释）。每个线程一份。 */
    private static final class RwxScratch {
        float[] gScore;
        int[] cameFrom;
        boolean[] closed;
        float[] hScore;
        int[] heap;
        int[] touched;
        int touchedN;
    }

    private static final ThreadLocal<RwxScratch> SCRATCH = new ThreadLocal<RwxScratch>();

    private static boolean less(int a, int b, float[] g, float[] h) {
        float fa = g[a] + h[a], fb = g[b] + h[b];
        if (fa != fb) { return fa < fb; }
        return h[a] < h[b];
    }

    private static void siftUp(int[] heap, int i, float[] g, float[] h) {
        while (i > 0) {
            int parent = (i - 1) >> 1;
            if (!less(heap[i], heap[parent], g, h)) { break; }
            int t = heap[i]; heap[i] = heap[parent]; heap[parent] = t;
            i = parent;
        }
    }

    private static void siftDown(int[] heap, int size, int i, float[] g, float[] h) {
        while (true) {
            int l = i * 2 + 1, r = l + 1, m = i;
            if (l < size && less(heap[l], heap[m], g, h)) { m = l; }
            if (r < size && less(heap[r], heap[m], g, h)) { m = r; }
            if (m == i) { return; }
            int t = heap[i]; heap[i] = heap[m]; heap[m] = t;
            i = m;
        }
    }

    private static int heapPop(int[] heap, int size, float[] gScore, float[] hScore) {
        int out = heap[0];
        heap[0] = heap[size - 1];
        siftDown(heap, size - 1, 0, gScore, hScore);
        return out;
    }

    private static LinkedList<PathPoint> buildPath(int[] cameFrom, int goal, int w) {
        LinkedList<PathPoint> rev = new LinkedList<PathPoint>();
        int cur = goal;
        while (cur != -1) {
            rev.addFirst(new PathPoint((short) (cur % w), (short) (cur / w)));
            cur = cameFrom[cur];
        }
        return rev;
    }
}
