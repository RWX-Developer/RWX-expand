package com.corrodinggames.rts.gameFramework.pathfinding;

/**
 * RWX：新旧求解器共用的寻路规则。
 *
 * <p>目标接受半径（Chebyshev，来自 Path.n）、目标方框可走性、连通地形组判定、不可达标记
 * 都收口在这里，保证 RwxAStar 与原版 PathSolver.e() 在同样的输入下得出同样的可达性结论，
 * 不会出现「新 A* 说能到、旧求解器说不能到」的分叉。
 */
public final class RwxPathRules {

    private RwxPathRules() {
    }

    /** 目标方框（以 ex,ey 为中心、半径 r 的 Chebyshev 方框，钳在地图内）内是否有可走格。 */
    public static boolean goalBoxHasWalkable(PathSolver s, int ex, int ey, int r) {
        int w = s.g;
        int h = s.h;
        int gx0 = Math.max(0, ex - r);
        int gx1 = Math.min(w - 1, ex + r);
        int gy0 = Math.max(0, ey - r);
        int gy1 = Math.min(h - 1, ey + r);
        for (int x = gx0; x <= gx1; x++) {
            for (int y = gy0; y <= gy1; y++) {
                if (s.a(x, y) != -1) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 起点与目标方框是否处于同一连通地形组（s.e == null 或起点组为 -1 时视为不限制）。
     * 不一致说明该 movementType 根本到不了目的地，可直接判不可达，不必空跑整张图。
     */
    public static boolean sameTerrainGroup(PathSolver s, int sx, int sy, int ex, int ey, int r) {
        if (s.e == null) {
            return true;
        }
        int h = s.h;
        short startGroup = s.e[sx * h + sy];
        if (startGroup == -1) {
            return true;
        }
        int w = s.g;
        int gx0 = Math.max(0, ex - r);
        int gx1 = Math.min(w - 1, ex + r);
        int gy0 = Math.max(0, ey - r);
        int gy1 = Math.min(h - 1, ey + r);
        for (int x = gx0; x <= gx1; x++) {
            for (int y = gy0; y <= gy1; y++) {
                if (s.e[x * h + y] == startGroup) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 目标方框是否在可接受范围内（Chebyshev 距离）。 */
    public static boolean withinGoalRadius(int x, int y, int ex, int ey, int r) {
        return Math.abs(x - ex) <= r && Math.abs(y - ey) <= r;
    }
}
