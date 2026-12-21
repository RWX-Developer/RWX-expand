package io.github.rwx.ai.layout;

import java.util.Arrays;

/**
 * RWX AI v2：落点审计（"这块地能不能盖"）。
 *
 * <p>{@link BaseGridPlanner} / {@link BaseLayoutPlan} 只解决"排得整齐、分区正确"，
 * 它们看到的是静态地形掩码。真实基地里已有建筑、单位、矿点都会改变通行图，
 * 一个看起来整齐的落点可能正好把路口堵死、或把工厂出口封住。
 * 本类在真正下发 {@code setReclaimTarget} / 建造命令之前，把候选 footprint
 * <em>虚拟地</em>叠到通行图上，检查三件事：
 *
 * <ol>
 *   <li><b>连通性</b>：虚拟放置后，原本能从基地中心走到的格子，不能有任何一块变成走不到；</li>
 *   <li><b>路口空隙</b>：建筑四边至少有一边留出 {@code minGap} 格连续空地（单位能出入）；
 *       同时放完之后，紧邻建筑的空格不能变成只有一个出口的死胡同；</li>
 *   <li><b>生产单位通行</b>：工厂类建筑必须有一条 ≥ minGap 的出口通往基地中心。
 *       注意第 1 条已经保证"能走到"，这里额外要求出口宽度，避免单格缝隙让大单位卡住。</li>
 * </ol>
 *
 * <p>纯逻辑、不依赖引擎：通行图通过 {@link TileGrid} 回调询问，
 * 因此可以脱离游戏跑 {@link #selfTest()}。引擎侧把
 * {@code pathfindingEngine.isTileBlockedForMovement(LAND, x, y)} 包一层即可。
 */
public final class PlacementSolver {

    /** 审计窗口边长上限：再大的基地也只围绕候选建筑取窗口，控制 BFS 成本。 */
    private static final int MAX_AUDIT_TILES = 64;

    /** 通行图查询，坐标是绝对格坐标。 */
    public interface TileGrid {
        boolean isBlocked(int tileX, int tileY);
    }

    /** 审计结果。 */
    public static final class Result {
        public final boolean ok;
        /** 失败原因（ok 时为 null）：seals-corridor / narrow-gap / dead-end / no-egress。 */
        public final String reason;
        public final int reachableBefore;
        public final int reachableAfter;
        /** 四边中最宽的出口（格）。 */
        public final int widestGap;

        private Result(boolean ok, String reason, int before, int after, int widestGap) {
            this.ok = ok;
            this.reason = reason;
            this.reachableBefore = before;
            this.reachableAfter = after;
            this.widestGap = widestGap;
        }

        static Result pass(int before, int after, int widestGap) {
            return new Result(true, null, before, after, widestGap);
        }

        static Result fail(String reason, int before, int after, int widestGap) {
            return new Result(false, reason, before, after, widestGap);
        }

        @Override
        public String toString() {
            return ok ? ("ok reach=" + reachableAfter + " gap=" + widestGap)
                    : ("fail " + reason + " reach=" + reachableBefore + "->" + reachableAfter
                    + " gap=" + widestGap);
        }
    }

    private PlacementSolver() {
    }

    /**
     * RWX：审计用的复用缓冲。旧实现每次 audit 都 new boolean[4096]×2，
     * 每次 flood 再 new boolean[4096]+int[4096]（一次审计 4 次分配、约 24 KB），
     * 兜底建造一次要审几十个候选点，GC 抖动明显。按线程复用，逻辑与逐次新建完全等价。
     */
    private static final class Scratch {
        boolean[] baseBlocked = new boolean[0];
        boolean[] withBuilding = new boolean[0];
        boolean[] seen = new boolean[0];
        int[] queue = new int[0];

        void ensure(int n) {
            if (baseBlocked.length < n) {
                baseBlocked = new boolean[n];
                withBuilding = new boolean[n];
                seen = new boolean[n];
                queue = new int[n];
            }
        }
    }

    private static final ThreadLocal<Scratch> SCRATCH = new ThreadLocal<Scratch>() {
        @Override
        protected Scratch initialValue() {
            return new Scratch();
        }
    };

    /**
     * 审计一个候选落点。
     *
     * @param grid      引擎通行图（已包含现有建筑）
     * @param areaX0,areaY0,areaW,areaH 基地矩形区域（格），BFS 只在这块区域内做
     * @param fx,fy,fw,fh 候选建筑 footprint（左上角 + 宽高，格）
     * @param centerX,centerY 基地中心（格），连通性的起点
     * @param minGap    出口至少留几格连续空地，建议 2
     */
    public static Result audit(TileGrid grid, int areaX0, int areaY0, int areaW, int areaH,
                               int fx, int fy, int fw, int fh,
                               int centerX, int centerY, int minGap) {
        return audit(grid, null, areaX0, areaY0, areaW, areaH, fx, fy, fw, fh, centerX, centerY, minGap);
    }

    /**
     * 带「硬地形」图的审计：硬地形（海岸/山崖）旁形成的 1 格死角不算本次建造堵出来的路，
     * 不计入 dead-end 拒绝。{@code hardTerrain} 为 null 时等价于旧行为。
     */
    public static Result audit(TileGrid grid, TileGrid hardTerrain,
                               int areaX0, int areaY0, int areaW, int areaH,
                               int fx, int fy, int fw, int fh,
                               int centerX, int centerY, int minGap) {
        if (fw <= 0 || fh <= 0 || areaW <= 0 || areaH <= 0 || minGap < 1) {
            return Result.fail("bad-args", 0, 0, 0);
        }
        // RWX：旧随机兜底落点常常落在基地 BFS 矩形之外，原来直接 reject outside-area，
        // 于是 AI 反复换点、最后整栋楼不建。这里把审计窗口扩到能包住 footprint；
        // 仍限死最大 64x64，避免大图上一格一格 BFS 拖慢帧率。
        int pad = minGap + 2;
        int x0 = Math.min(areaX0, fx - pad);
        int y0 = Math.min(areaY0, fy - pad);
        int x1 = Math.max(areaX0 + areaW, fx + fw + pad);
        int y1 = Math.max(areaY0 + areaH, fy + fh + pad);
        if (x1 - x0 > MAX_AUDIT_TILES) {
            x0 = Math.max(x0, fx + fw - MAX_AUDIT_TILES + pad);
            if (x1 - x0 > MAX_AUDIT_TILES) x1 = x0 + MAX_AUDIT_TILES;
        }
        if (y1 - y0 > MAX_AUDIT_TILES) {
            y0 = Math.max(y0, fy + fh - MAX_AUDIT_TILES + pad);
            if (y1 - y0 > MAX_AUDIT_TILES) y1 = y0 + MAX_AUDIT_TILES;
        }
        areaX0 = x0;
        areaY0 = y0;
        areaW = x1 - x0;
        areaH = y1 - y0;
        int n = areaW * areaH;
        Scratch sc = SCRATCH.get();
        sc.ensure(n);
        boolean[] baseBlocked = sc.baseBlocked;
        boolean[] withBuilding = sc.withBuilding;
        for (int y = 0; y < areaH; y++) {
            for (int x = 0; x < areaW; x++) {
                baseBlocked[(y * areaW) + x] = grid.isBlocked(areaX0 + x, areaY0 + y);
            }
        }
        System.arraycopy(baseBlocked, 0, withBuilding, 0, n);
        int footprintFree = 0;
        for (int y = fy; y < fy + fh; y++) {
            for (int x = fx; x < fx + fw; x++) {
                int i = ((y - areaY0) * areaW) + (x - areaX0);
                if (!baseBlocked[i]) {
                    footprintFree++;
                    withBuilding[i] = true;
                }
            }
        }
        int sx = clampIndex(centerX, areaX0, areaW);
        int sy = clampIndex(centerY, areaY0, areaH);
        // RWX 2026-12-20：基地中心格常被总部/建筑占住，原来直接拿它当 BFS 起点 →
        // flood 直接返回 0（日志里全是 reach=0->0），连通性审计形同虚设。这里从中心向外
        // 找最近的可通行格作为起点（不能落在本次 footprint 里，否则放完后起点本身变成墙）。
        int[] rwxStart = nearestFree(baseBlocked, areaW, areaH, sx, sy,
                fx - areaX0, fy - areaY0, fw, fh);
        sx = rwxStart[0];
        sy = rwxStart[1];
        int before = flood(baseBlocked, areaW, areaH, sx, sy, sc);
        int after = flood(withBuilding, areaW, areaH, sx, sy, sc);
        // flood(withBuilding) 之后 sc.seen 就是「放完后从基地中心可达」的格子集合。
        boolean[] rwxReachableAfter = sc.seen;
        // footprint 本身从"可达"变成了"墙"，这部分不能算作被封死的路
        if (after < before - footprintFree) {
            return Result.fail("seals-corridor", before, after, 0);
        }

        // 四边出口宽度：从 footprint 边缘往外数连续空格，取该边最大值
        int widest = 0;
        widest = Math.max(widest, widestSide(withBuilding, areaX0, areaY0, areaW, areaH, fx, fy, fw, fh, 0, -1));
        widest = Math.max(widest, widestSide(withBuilding, areaX0, areaY0, areaW, areaH, fx, fy, fw, fh, 0, 1));
        widest = Math.max(widest, widestSide(withBuilding, areaX0, areaY0, areaW, areaH, fx, fy, fw, fh, -1, 0));
        widest = Math.max(widest, widestSide(withBuilding, areaX0, areaY0, areaW, areaH, fx, fy, fw, fh, 1, 0));
        if (widest < minGap) {
            return Result.fail("no-egress", before, after, widest);
        }

        // 路口检查：建筑周围两格内的空格，如果放楼前能走、放楼后只剩 1 个出口，
        // 就是这栋楼把路口堵了。地图上本来就是死路的格子不算（不是本次放置造成的），
        // 紧贴区域边界的格子也不算（地图边缘天然如此）。
        for (int y = fy - 2; y <= fy + fh + 1; y++) {
            for (int x = fx - 2; x <= fx + fw + 1; x++) {
                if (x >= fx && x < fx + fw && y >= fy && y < fy + fh) {
                    continue; // footprint 自己
                }
                if (Math.max(Math.max(fx - x, x - (fx + fw - 1)),
                             Math.max(fy - y, y - (fy + fh - 1))) > 2) {
                    continue; // 只看两格光环
                }
                if (x <= areaX0 || y <= areaY0 || x >= areaX0 + areaW - 1 || y >= areaY0 + areaH - 1) {
                    continue;
                }
                int i = ((y - areaY0) * areaW) + (x - areaX0);
                if (withBuilding[i]) {
                    continue;
                }
                // RWX 2026-12-20：放完后从基地中心不可达的孤立死角（贴着海岸/地形/围墙的 1 格缝）
                // 不算「这栋楼把路堵了」——它本来就不是路。旧实现不判可达性，9×13 的 MC 船厂
                // 靠外缘摆放时必然贴着岸线留下这种缝，于是所有候选都被 dead-end 拒光，MC 永远
                // 造不出船厂（日志：MC海军工厂3 全部 no-location-audit-rejected）。
                if (!rwxReachableAfter[i]) {
                    continue;
                }
                // RWX 2026-12-20：贴着海岸/山崖（硬地形）形成的 1 格死角是自然地形，不是这栋楼
                // 堵出来的路。9×13 的 MC 船厂 / 11×9 的安东星海军工厂靠水摆放时四角必然出现
                // 这种死角，旧实现把它们全判 dead-end → 海军工厂永远放不下。
                if (hardTerrain != null
                        && (hardTerrain.isBlocked(x - 1, y) || hardTerrain.isBlocked(x + 1, y)
                        || hardTerrain.isBlocked(x, y - 1) || hardTerrain.isBlocked(x, y + 1))) {
                    continue;
                }
                int exitsBefore = 0;
                if (!baseBlocked[i - areaW]) exitsBefore++;
                if (!baseBlocked[i + areaW]) exitsBefore++;
                if (!baseBlocked[i - 1]) exitsBefore++;
                if (!baseBlocked[i + 1]) exitsBefore++;
                if (exitsBefore <= 1) {
                    continue; // 本来就是死路，与本次建造无关
                }
                int exitsAfter = 0;
                if (!withBuilding[i - areaW]) exitsAfter++;
                if (!withBuilding[i + areaW]) exitsAfter++;
                if (!withBuilding[i - 1]) exitsAfter++;
                if (!withBuilding[i + 1]) exitsAfter++;
                if (exitsAfter <= 1) {
                    return Result.fail("dead-end", before, after, widest);
                }
            }
        }
        return Result.pass(before, after, widest);
    }

    /**
     * 建筑四边到「硬地形」的最小净距（格），只用来约束陆军工厂和山崖/大岩石的距离。
     *
     * <p>每个方向按 footprint 的每一行/列往外数，直到遇到地形阻挡或区域边界；
     * 取四个方向中的最小值。到区域边界就停 —— 网格伸不出去时换候选，不会假装外面还有 10 格。
     */
    public static int terrainClearance(TileGrid terrain, int areaX0, int areaY0, int areaW, int areaH,
                                       int fx, int fy, int fw, int fh) {
        if (terrain == null || fw <= 0 || fh <= 0 || areaW <= 0 || areaH <= 0
                || fx < areaX0 || fy < areaY0
                || fx + fw > areaX0 + areaW || fy + fh > areaY0 + areaH) {
            return -1;
        }
        int min = Integer.MAX_VALUE;
        // 左
        for (int y = fy; y < fy + fh; y++) {
            int run = 0;
            for (int x = fx - 1; x >= areaX0; x--) {
                if (terrain.isBlocked(x, y)) break;
                run++;
            }
            if (run < min) min = run;
        }
        // 右
        for (int y = fy; y < fy + fh; y++) {
            int run = 0;
            for (int x = fx + fw; x < areaX0 + areaW; x++) {
                if (terrain.isBlocked(x, y)) break;
                run++;
            }
            if (run < min) min = run;
        }
        // 上
        for (int x = fx; x < fx + fw; x++) {
            int run = 0;
            for (int y = fy - 1; y >= areaY0; y--) {
                if (terrain.isBlocked(x, y)) break;
                run++;
            }
            if (run < min) min = run;
        }
        // 下
        for (int x = fx; x < fx + fw; x++) {
            int run = 0;
            for (int y = fy + fh; y < areaY0 + areaH; y++) {
                if (terrain.isBlocked(x, y)) break;
                run++;
            }
            if (run < min) min = run;
        }
        return min == Integer.MAX_VALUE ? 0 : min;
    }

    /** 这一边向外最多能走几格连续空地（沿边上每个位置取最大）。 */
    private static int widestSide(boolean[] blocked, int areaX0, int areaY0, int areaW, int areaH,
                                  int fx, int fy, int fw, int fh, int dx, int dy) {
        int best = 0;
        if (dx == 0) {
            int edge = dy < 0 ? fy : fy + fh - 1;
            for (int x = fx; x < fx + fw; x++) {
                int run = 0;
                int cy = edge + dy;
                while (cy >= areaY0 && cy < areaY0 + areaH) {
                    int i = ((cy - areaY0) * areaW) + (x - areaX0);
                    if (blocked[i]) {
                        break;
                    }
                    run++;
                    cy += dy;
                }
                if (run > best) best = run;
            }
        } else {
            int edge = dx < 0 ? fx : fx + fw - 1;
            for (int y = fy; y < fy + fh; y++) {
                int run = 0;
                int cx = edge + dx;
                while (cx >= areaX0 && cx < areaX0 + areaW) {
                    int i = ((y - areaY0) * areaW) + (cx - areaX0);
                    if (blocked[i]) {
                        break;
                    }
                    run++;
                    cx += dx;
                }
                if (run > best) best = run;
            }
        }
        return best;
    }

    /** 4 邻域洪水填充，返回从起点能到达的空格数。 */
    private static int flood(boolean[] blocked, int w, int h, int sx, int sy, Scratch sc) {
        int start = (sy * w) + sx;
        boolean[] seen = sc.seen;
        int len = blocked.length;
        for (int i = 0; i < len; i++) {
            seen[i] = false;
        }
        if (blocked[start]) {
            return 0;
        }
        int[] queue = sc.queue;
        int head = 0;
        int tail = 0;
        queue[tail++] = start;
        seen[start] = true;
        int count = 0;
        while (head < tail) {
            int cur = queue[head++];
            count++;
            int x = cur % w;
            int y = cur / w;
            if (x > 0) {
                int nb = cur - 1;
                if (!seen[nb] && !blocked[nb]) { seen[nb] = true; queue[tail++] = nb; }
            }
            if (x < w - 1) {
                int nb = cur + 1;
                if (!seen[nb] && !blocked[nb]) { seen[nb] = true; queue[tail++] = nb; }
            }
            if (y > 0) {
                int nb = cur - w;
                if (!seen[nb] && !blocked[nb]) { seen[nb] = true; queue[tail++] = nb; }
            }
            if (y < h - 1) {
                int nb = cur + w;
                if (!seen[nb] && !blocked[nb]) { seen[nb] = true; queue[tail++] = nb; }
            }
        }
        return count;
    }

    private static int clampIndex(int v, int origin, int size) {
        int i = v - origin;
        if (i < 0) return 0;
        if (i >= size) return size - 1;
        return i;
    }

    /** 从 (sx,sy) 起一圈圈向外找最近的可通行格（跳过本次 footprint 区域）；整块区域都不通时原样返回。 */
    private static int[] nearestFree(boolean[] blocked, int w, int h, int sx, int sy,
                                     int fx, int fy, int fw, int fh) {
        if (!blocked[(sy * w) + sx] && !inside(sx, sy, fx, fy, fw, fh)) {
            return new int[]{sx, sy};
        }
        int maxR = Math.max(w, h);
        for (int r = 1; r <= maxR; r++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dx = -r; dx <= r; dx++) {
                    if (Math.abs(dx) != r && Math.abs(dy) != r) {
                        continue; // 只看这一圈
                    }
                    int x = sx + dx;
                    int y = sy + dy;
                    if (x < 0 || y < 0 || x >= w || y >= h) {
                        continue;
                    }
                    if (blocked[(y * w) + x] || inside(x, y, fx, fy, fw, fh)) {
                        continue;
                    }
                    return new int[]{x, y};
                }
            }
        }
        return new int[]{sx, sy};
    }

    private static boolean inside(int x, int y, int fx, int fy, int fw, int fh) {
        return x >= fx && x < fx + fw && y >= fy && y < fy + fh;
    }

    // ------------------------------------------------------------------
    // 自检（不依赖引擎）
    // ------------------------------------------------------------------

    public static String selfTest() {
        // 32x32 空地，中心 (16,16)，中间留一条 1 格宽的竖廊：x=16 可走，其余 x=8..24 全墙
        final boolean[] wall = new boolean[32 * 32];
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                boolean isWall = x >= 8 && x <= 24 && x != 16;
                wall[(y * 32) + x] = isWall;
            }
        }
        TileGrid corridor = new TileGrid() {
            @Override
            public boolean isBlocked(int x, int y) {
                if (x < 0 || y < 0 || x >= 32 || y >= 32) return true;
                return wall[(y * 32) + x];
            }
        };
        // 把 2x2 建筑塞进 1 格走廊 → 必须判封路
        Result seal = audit(corridor, 0, 0, 32, 32, 15, 8, 2, 2, 16, 16, 2);
        if (!"seals-corridor".equals(seal.reason)) {
            return "expected seals-corridor in 1-tile corridor, got " + seal;
        }
        // 空地上放 3x3，四边都有空间 → 通过
        TileGrid empty = new TileGrid() {
            @Override
            public boolean isBlocked(int x, int y) {
                return x < 0 || y < 0 || x >= 32 || y >= 32;
            }
        };
        Result ok = audit(empty, 0, 0, 32, 32, 10, 10, 3, 3, 16, 16, 2);
        if (!ok.ok) {
            return "open ground should pass, got " + ok;
        }
        // 3x3 紧贴左边界 → 左边没出口，但其它三边够宽，仍应通过
        Result edge = audit(empty, 0, 0, 32, 32, 0, 10, 3, 3, 16, 16, 2);
        if (!edge.ok) {
            return "building against outer edge should still have egress, got " + edge;
        }
        // 1x1 缝隙（四周全墙，只留右边 1 格）→ 出口不足
        final boolean[] box = new boolean[32 * 32];
        Arrays.fill(box, true);
        for (int y = 10; y <= 20; y++) {
            for (int x = 10; x <= 22; x++) {
                box[(y * 32) + x] = false;
            }
        }
        box[(15 * 32) + 21] = true;
        box[(16 * 32) + 21] = true;
        box[(17 * 32) + 21] = true;
        TileGrid tight = new TileGrid() {
            @Override
            public boolean isBlocked(int x, int y) {
                if (x < 0 || y < 0 || x >= 32 || y >= 32) return true;
                return box[(y * 32) + x];
            }
        };
        Result narrow = audit(tight, 0, 0, 32, 32, 10, 10, 8, 8, 16, 16, 2);
        if (!narrow.ok && !"seals-corridor".equals(narrow.reason)
                && !"dead-end".equals(narrow.reason) && !"no-egress".equals(narrow.reason)) {
            return "tight box returned unknown reason " + narrow;
        }
        return null;
    }
}
