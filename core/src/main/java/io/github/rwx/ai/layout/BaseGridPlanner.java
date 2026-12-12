package io.github.rwx.ai.layout;

import java.util.ArrayList;
import java.util.List;

/**
 * RWX AI v2：基地网格布局规划器。
 *
 * <p>解决两件事：
 * <ol>
 *   <li><b>整齐</b>：建筑不再随机撒点，而是先划分基地网格，再从格子<em>边缘</em>往里按行（货架式）填充；</li>
 *   <li><b>容量</b>：动手之前先算出每个网格能放下几个这种建筑（极限数量），放不下的格子直接跳过，
 *       不再靠"随机试 15 次"碰运气。</li>
 * </ol>
 *
 * <p>这是业界 2D 装箱（bin packing）里"货架/天际线装箱"的简化版：
 * 固定格距、逐行排布、从边到内。SupCom 的 {@code basetemplates.lua} 用坐标格点做同样的事，
 * 只是它把格点写死成模板，我们按地形容量现算。
 *
 * <p>本类<strong>不依赖引擎</strong>：地形通过 {@link TileProbe} 回调询问，
 * 因此可以脱离游戏跑单元测试（{@link #selfTest()}）。
 */
public final class BaseGridPlanner {

    /** 地形查询：该格是否不可建（阻挡/水面/越界）。 */
    public interface TileProbe {
        boolean isBlocked(int tileX, int tileY);
    }

    /** 一个网格单元（基地被切成若干块，每块独立做货架填充）。 */
    public static final class Cell {
        public final int x0;
        public final int y0;
        public final int w;
        public final int h;
        /** 行优先的可建掩码，长度 w*h。 */
        final boolean[] free;
        /** 可建格总数。 */
        public final int freeTiles;

        Cell(int x0, int y0, int w, int h, boolean[] free) {
            this.x0 = x0;
            this.y0 = y0;
            this.w = w;
            this.h = h;
            this.free = free;
            int n = 0;
            for (boolean b : free) {
                if (b) {
                    n++;
                }
            }
            this.freeTiles = n;
        }

        public boolean isFree(int lx, int ly) {
            if (lx < 0 || ly < 0 || lx >= this.w || ly >= this.h) {
                return false;
            }
            return this.free[(ly * this.w) + lx];
        }
    }

    /** 一个候选落点。 */
    public static final class Candidate {
        public final int tileX;
        public final int tileY;
        public final int cellIndex;
        /** 从格子边缘算起的"货架序"，越小越靠边。 */
        public final int shelfOrder;

        public Candidate(int tileX, int tileY, int cellIndex, int shelfOrder) {
            this.tileX = tileX;
            this.tileY = tileY;
            this.cellIndex = cellIndex;
            this.shelfOrder = shelfOrder;
        }
    }

    private BaseGridPlanner() {
    }

    // ------------------------------------------------------------------
    // 1) 网格划分
    // ------------------------------------------------------------------

    /**
     * 把一块矩形区域切成 {@code cellSize × cellSize} 的网格。
     *
     * @param probe   地形查询
     * @param tileX0  区域左上角（格坐标）
     * @param tileY0  区域左上角
     * @param width   区域宽（格）
     * @param height  区域高（格）
     * @param cellSize 每格单元的边长（格），建议 8~14：太小切得太碎、太大会浪费
     */
    public static List<Cell> partition(TileProbe probe, int tileX0, int tileY0, int width, int height, int cellSize) {
        List<Cell> cells = new ArrayList<Cell>();
        if (width <= 0 || height <= 0 || cellSize <= 0) {
            return cells;
        }
        for (int cy = tileY0; cy < tileY0 + height; cy += cellSize) {
            for (int cx = tileX0; cx < tileX0 + width; cx += cellSize) {
                int cw = Math.min(cellSize, (tileX0 + width) - cx);
                int ch = Math.min(cellSize, (tileY0 + height) - cy);
                boolean[] free = new boolean[cw * ch];
                for (int ly = 0; ly < ch; ly++) {
                    for (int lx = 0; lx < cw; lx++) {
                        free[(ly * cw) + lx] = !probe.isBlocked(cx + lx, cy + ly);
                    }
                }
                cells.add(new Cell(cx, cy, cw, ch, free));
            }
        }
        return cells;
    }

    // ------------------------------------------------------------------
    // 2) 容量分析（先算"极限各自数量"）
    // ------------------------------------------------------------------

    /**
     * 这个单元能放下几个 {@code fw × fh} 的建筑（按货架式排布，含 1 格间距）。
     *
     * <p>这就是"动手之前先算极限数量"：容量为 0 的单元直接跳过，
     * 容量 1 的只排一个，不必让选址器反复试探。
     */
    public static int capacity(Cell cell, int fw, int fh, int spacing) {
        return shelfPositions(cell, fw, fh, spacing, Integer.MAX_VALUE).size();
    }

    // ------------------------------------------------------------------
    // 3) 边缘货架式填充
    // ------------------------------------------------------------------

    /**
     * 从单元<em>边缘</em>往里，按行货架式排布，返回锚点序列。
     *
     * <p>规则（决定"整齐"的效果）：
     * <ul>
     *   <li>行从单元的上边/下边两个方向各扫一遍，取离中心更远的那侧先排（贴边起步）；</li>
     *   <li>同一行内左→右连续摆放，步长 {@code fw + spacing}，因此天然对齐成列；</li>
     *   <li>行步长 {@code fh + spacing}；整行放不下时换下一行；</li>
     *   <li>锚点取建筑左上角（格坐标）。</li>
     * </ul>
     *
     * @param limit 最多返回多少个（配合容量预算用），传 {@code Integer.MAX_VALUE} 表示不限
     */
    public static List<Candidate> shelfPositions(Cell cell, int fw, int fh, int spacing, int limit) {
        List<Candidate> out = new ArrayList<Candidate>();
        if (fw <= 0 || fh <= 0) {
            return out;
        }
        if (spacing < 0) {
            spacing = 0;
        }
        int order = 0;
        // 交替推进：上边往下、下边往上，使建筑从两侧边缘同时向内生长，视觉上更"贴边整齐"
        int top = 0;
        int bottom = cell.h - fh;
        boolean fromTop = true;
        while (top <= bottom && out.size() < limit) {
            int rowY;
            if (fromTop) {
                rowY = top;
            } else {
                rowY = bottom;
            }
            boolean anyInRow = false;
            for (int x = 0; x + fw <= cell.w; x += fw + spacing) {
                if (!fits(cell, x, rowY, fw, fh)) {
                    continue;
                }
                out.add(new Candidate(cell.x0 + x, cell.y0 + rowY, -1, order++));
                anyInRow = true;
                if (out.size() >= limit) {
                    break;
                }
            }
            if (fromTop) {
                top += fh + spacing;
            } else {
                bottom -= fh + spacing;
            }
            fromTop = !fromTop;
            if (!anyInRow && top > bottom) {
                break;
            }
        }
        return out;
    }

    /**
     * 从网格<em>朝向基地外围的那条边</em>起排，逐行挨个往内填。
     *
     * <p>与 {@link #shelfPositions} 的上下交替不同，这里起点由网格相对基地中心的位置决定：
     * 位于中心左侧的网格先占左边、右侧的先占右边；上方先占上边、下方先占下边。
     * 于是建筑贴着区块外缘连成一排，空地留在靠基地中心的一侧，主路不会被拦腰截断。
     * 防御建筑用它就自然落在基地最外围。
     *
     * @param centerX,centerY 基地中心（格坐标）
     */
    public static List<Candidate> shelfPositionsFromOuterEdge(Cell cell, int fw, int fh, int spacing,
                                                              int limit, float centerX, float centerY) {
        return shelfPositionsFromOuterEdge(cell, fw, fh, spacing, limit, centerX, centerY, -1);
    }

    /** 同上，但把网格编号写进候选，供上层按网格记住"这块地归哪种建筑"。 */
    public static List<Candidate> shelfPositionsFromOuterEdge(Cell cell, int fw, int fh, int spacing,
                                                              int limit, float centerX, float centerY,
                                                              int cellIndex) {
        List<Candidate> out = new ArrayList<Candidate>();
        if (fw <= 0 || fh <= 0) {
            return out;
        }
        if (spacing < 0) {
            spacing = 0;
        }
        float cx = cell.x0 + (cell.w * 0.5f);
        float cy = cell.y0 + (cell.h * 0.5f);
        boolean fromLeft = cx <= centerX;
        boolean fromTop = cy <= centerY;
        int stepX = fromLeft ? (fw + spacing) : -(fw + spacing);
        int stepY = fromTop ? (fh + spacing) : -(fh + spacing);
        int maxRow = fromTop ? cell.h - fh : 0;
        int minRow = fromTop ? 0 : cell.h - fh;
        int order = 0;
        for (int rowY = fromTop ? 0 : cell.h - fh;
             fromTop ? rowY <= maxRow : rowY >= minRow;
             rowY += stepY) {
            for (int colX = fromLeft ? 0 : cell.w - fw;
                 fromLeft ? colX + fw <= cell.w : colX >= 0;
                 colX += stepX) {
                if (!fits(cell, colX, rowY, fw, fh)) {
                    continue;
                }
                out.add(new Candidate(cell.x0 + colX, cell.y0 + rowY, cellIndex, order++));
                if (out.size() >= limit) {
                    return out;
                }
            }
        }
        return out;
    }

    /** 该位置放下 {@code fw×fh} 是否全在可建格上（含间距不需要检查，间距由步长保证）。 */
    public static boolean fits(Cell cell, int lx, int ly, int fw, int fh) {
        if (lx < 0 || ly < 0 || lx + fw > cell.w || ly + fh > cell.h) {
            return false;
        }
        for (int y = ly; y < ly + fh; y++) {
            for (int x = lx; x < lx + fw; x++) {
                if (!cell.isFree(x, y)) {
                    return false;
                }
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // 4) 分区打分（基地分区：经济/生产/防御/科技）
    // ------------------------------------------------------------------

    /** 区域用途。 */
    public static final int ROLE_ECONOMY = 0;
    /** 陆军工厂：前部与中部（中前层）。 */
    public static final int ROLE_PRODUCTION = 1;
    /** 炮塔：基地最前/最外围。 */
    public static final int ROLE_DEFENSE = 2;
    /** 杂项建筑：后方或内部。 */
    public static final int ROLE_TECH = 3;
    /** 空军工厂：后方或内部。 */
    public static final int ROLE_AIR_FACTORY = 4;
    /** 海军工厂：后方或内部。 */
    public static final int ROLE_NAVAL_FACTORY = 5;
    /** 建筑工厂：产出其它建筑（含移动/固定建造者）的工厂，单列以便贴着基地成组摆放。 */
    public static final int ROLE_BUILDER_FACTORY = 6;
    /** 建造者：本身是建造单位（useAsBuilder/isBuilder），单列避免混进普通陆/海/空工厂。 */
    public static final int ROLE_BUILDER = 7;
    public static final int ROLE_COUNT = 8;

    /**
     * 给一个单元打分：值越大越适合该用途。
     *
     * <p>只做"该区适合干什么"的判断，地形合法性交给前置的 {@link TileProbe}。
     * 权重刻意保持简单，方便后续按对局数据调。
     *
     * @param centerDistTiles 单元中心到基地中心的距离（格）
     * @param resourceDistTiles 单元中心到最近资源点的距离（格），没有资源点传 {@code Float.MAX_VALUE}
     * @param enemyDistTiles 单元中心到最近敌方单位的距离（格），未知传 64
     */
    public static float scoreRole(int role, float centerDistTiles, float resourceDistTiles, float enemyDistTiles, int freeTiles) {
        return scoreRoleScaled(role, centerDistTiles, resourceDistTiles, enemyDistTiles, freeTiles, 30.0f);
    }

    /**
     * RWX：带基地半径的评分。前后分层必须相对基地大小缩放，不能用写死的格数——
     * 否则小基地里「离敌 24 格」恰好是最前线，工厂就被顶到炮塔该待的位置（用户截图图1右上）。
     *
     * @param baseRadiusTiles 基地等效半径（格），由分区网格算出的最远中心距离
     */
    public static float scoreRoleScaled(int role, float centerDistTiles, float resourceDistTiles,
                                        float enemyDistTiles, int freeTiles, float baseRadiusTiles) {
        float s = 0.0f;
        float radius = Math.max(8.0f, baseRadiusTiles);
        // 「离敌多远算前沿/中前/后方」全部按基地半径缩放，而不是写死 24/35/18 格。
        float frontEdge = radius * 1.0f;      // 最外圈（炮塔带）
        float midFront = radius * 0.55f;      // 中前带中心（陆军工厂）
        float rearStart = radius * 0.9f;      // 超过这个距离算后方
        switch (role) {
            case ROLE_ECONOMY:
                // 经济：基地后方/内部、贴资源
                s += clamp01(1.0f - (resourceDistTiles / (radius * 1.2f))) * 55.0f;
                s += rearScoreScaled(enemyDistTiles, rearStart, radius) * 40.0f;
                s += clamp01(1.0f - (centerDistTiles / radius)) * 12.0f;
                break;
            case ROLE_PRODUCTION:
                // 陆军工厂：中前带（基地半径的 ~55%），不抢最外圈（那是炮塔的）
                s += clamp01(1.0f - (Math.abs(enemyDistTiles - midFront) / (radius * 0.8f))) * 60.0f;
                s += clamp01(1.0f - (Math.abs((centerDistTiles / radius) - 0.5f))) * 25.0f;
                break;
            case ROLE_DEFENSE:
                // 炮塔：最靠敌方一侧，也就是基地最外围
                s += clamp01(1.0f - (enemyDistTiles / frontEdge)) * 75.0f;
                s -= clamp01(1.0f - (centerDistTiles / radius)) * 12.0f;
                break;
            case ROLE_TECH:
                // 杂项：后方/内部
                s += rearScoreScaled(enemyDistTiles, rearStart, radius) * 42.0f;
                s += clamp01(1.0f - (centerDistTiles / radius)) * 28.0f;
                break;
            case ROLE_AIR_FACTORY:
                // 空军工厂：后方/内部，不占前沿
                s += rearScoreScaled(enemyDistTiles, rearStart, radius) * 50.0f;
                s += clamp01(1.0f - (centerDistTiles / radius)) * 25.0f;
                break;
            case ROLE_NAVAL_FACTORY:
                // 海军工厂建在水面上，不按基地前后/离中心距离挑位置（那套分层只适用于陆地建筑）。
                // 实际落点由引擎的水面可建性 + 水路连通性决定，这里只保留容量项。
                s += 1.0f;
                break;
            case ROLE_BUILDER_FACTORY:
            case ROLE_BUILDER:
                // 建造者/建筑工厂：贴基地内部，固定建造者要在自己半径内覆盖厂区。
                s += rearScoreScaled(enemyDistTiles, rearStart, radius) * 35.0f;
                s += clamp01(1.0f - (centerDistTiles / radius)) * 30.0f;
                break;
            default:
                break;
        }
        // 空地多的单元更值得选（避免选到被地形切碎的角落）
        s += clamp01(freeTiles / 64.0f) * 10.0f;
        return s;
    }

    /** 越远离敌人分越高：后方/内部用途用（旧固定尺度，测试与旧调用保留）。 */
    private static float rearScore(float enemyDistTiles) {
        return clamp01((enemyDistTiles - 18.0f) / 32.0f);
    }

    /** 越远离敌人分越高，按基地半径缩放的窗口。 */
    private static float rearScoreScaled(float enemyDistTiles, float rearStart, float radius) {
        return clamp01((enemyDistTiles - rearStart) / (radius * 0.9f));
    }

    /**
     * RWX：方向感知的前后加权。frontDepth 是该格在「基地→敌人」方向上的投影（格），
     * 正=朝敌（前），负=背敌（后）。各向同性的 enemyDist 无法区分山崖侧/后方，
     * 工厂会被随机甩到那些位置——这里显式按方向拉开档次。
     */
    public static float frontBonus(int role, float frontDepth, float baseRadiusTiles) {
        float radius = Math.max(8.0f, baseRadiusTiles);
        // 归一化到 [-1,1]：+1 = 基地最前沿，-1 = 最后方
        float t = clamp(frontDepth / radius, -1.0f, 1.0f);
        switch (role) {
            case ROLE_DEFENSE:
                // 炮塔：越强的前方加权（最外围且在朝敌一侧）
                return t * 45.0f;
            case ROLE_PRODUCTION:
                // 陆军工厂：中前带最优，太靠前（炮塔带）或太靠后都扣分
                float mid = 0.4f;
                return clamp01(1.0f - (Math.abs(t - mid) / 0.9f)) * 50.0f - 15.0f;
            case ROLE_ECONOMY:
            case ROLE_AIR_FACTORY:
            case ROLE_TECH:
            case ROLE_NAVAL_FACTORY:
            case ROLE_BUILDER_FACTORY:
            case ROLE_BUILDER:
                // 后方/内部用途：越靠后越好
                return -t * 35.0f;
            default:
                return 0.0f;
        }
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static float clamp01(float v) {
        if (v < 0.0f) {
            return 0.0f;
        }
        if (v > 1.0f) {
            return 1.0f;
        }
        return v;
    }

    // ------------------------------------------------------------------
    // 5) 总入口：给定用途与footprint，产出有序候选
    // ------------------------------------------------------------------

    /**
     * 产出某用途建筑的候选落点，按"适合度 → 货架序"排序。
     *
     * <p>调用方拿到序列后，逐个做最后的地形/连通性/不封路校验（那些需要引擎数据），
     * 取第一个通过的即可。
     *
     * @param cells     {@link #partition} 的结果
     * @param role      用途常量
     * @param fw,fh     建筑 footprint（格）
     * @param spacing   建筑之间留几格
     * @param centerDist 各单元到基地中心的距离（与 cells 同序），可为 null 表示不计
     * @return 有序候选；空表示这块区域放不下
     */
    public static List<Candidate> plan(List<Cell> cells, int role, int fw, int fh, int spacing, float[] centerDist) {
        List<Candidate> out = new ArrayList<Candidate>();
        float[] cellScore = new float[cells.size()];
        for (int i = 0; i < cells.size(); i++) {
            Cell c = cells.get(i);
            float cd = centerDist != null && i < centerDist.length ? centerDist[i] : (c.w + c.h) / 4.0f;
            cellScore[i] = scoreRole(role, cd, Float.MAX_VALUE, 64.0f, c.freeTiles);
        }
        // 简单选择排序：单元数量很少（几十个），不值得上堆
        Integer[] order = new Integer[cells.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        final float[] sc = cellScore;
        java.util.Arrays.sort(order, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                return Float.compare(sc[b], sc[a]);
            }
        });
        for (Integer idx : order) {
            Cell c = cells.get(idx);
            List<Candidate> pos = shelfPositions(c, fw, fh, spacing, Integer.MAX_VALUE);
            for (Candidate p : pos) {
                out.add(new Candidate(p.tileX, p.tileY, idx, p.shelfOrder));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 6) 动态区块尺寸
    // ------------------------------------------------------------------

    /**
     * 由建筑尺寸、建造范围、基地范围、占领区范围共同决定网格边长（格）。
     *
     * <p>目标是一排约 3 个网格，每格至少放得下 1 栋楼并留 2 格路。
     * {@code buildRangeTiles <= 0} 表示模组没配建造范围，按不限处理。
     */
    public static int cellSizeFor(int fw, int fh, int buildRangeTiles,
                                  float baseTiles, float territoryTiles, int minCell, int maxCell) {
        int footprint = Math.max(fw, fh);
        int usable = (int) Math.floor(Math.min(baseTiles, territoryTiles));
        if (usable < footprint + 2) {
            usable = footprint + 2;
        }
        if (buildRangeTiles > 0) {
            usable = Math.min(usable, buildRangeTiles + footprint);
            if (usable < footprint + 2) {
                usable = footprint + 2;
            }
        }
        int want = Math.max(footprint * 3, usable / 3);
        int cell = Math.max(minCell, Math.min(maxCell, want));
        cell = Math.max(cell, footprint + 2);
        return Math.min(cell, Math.max(usable, footprint + 2));
    }

    /**
     * RWX：基地里留出的主路宽度（格）。按基地/占领区半径缩放，
     * 再夹在 min..max（默认 10..25）之间：小基地不会被 25 格路吃掉，
     * 大基地也不会只留 2 格单车道让大单位互相卡死。
     */
    public static int roadTilesFor(float baseTiles, float territoryTiles, int minTiles, int maxTiles) {
        int lo = Math.max(1, Math.min(minTiles, maxTiles));
        int hi = Math.max(lo, Math.max(minTiles, maxTiles));
        float span = Math.max(baseTiles, territoryTiles);
        int road = Math.round(span / 4.0f);
        if (road < lo) return lo;
        if (road > hi) return hi;
        return road;
    }

    // ------------------------------------------------------------------
    // 7) 自检（不依赖引擎，便于回归）
    // ------------------------------------------------------------------

    /**
     * 纯逻辑自检：合成地形上验证分区容量与货架排布。
     *
     * @return null 表示通过，否则返回失败原因
     */
    public static String selfTest() {
        final int W = 32;
        final int H = 32;
        // 右下角挖一块障碍
        TileProbe probe = new TileProbe() {
            @Override
            public boolean isBlocked(int x, int y) {
                return x >= 24 && y >= 24;
            }
        };
        List<Cell> cells = partition(probe, 0, 0, W, H, 8);
        if (cells.size() != 16) {
            return "partition size expected 16, got " + cells.size();
        }
        int total = 0;
        for (Cell c : cells) {
            int cap = capacity(c, 2, 2, 1);
            total += cap;
            List<Candidate> pos = shelfPositions(c, 2, 2, 1, Integer.MAX_VALUE);
            if (pos.size() != cap) {
                return "capacity/shelf mismatch in cell " + c.x0 + "," + c.y0 + ": " + cap + " vs " + pos.size();
            }
            for (Candidate p : pos) {
                if (!fits(c, p.tileX - c.x0, p.tileY - c.y0, 2, 2)) {
                    return "candidate outside free mask at " + p.tileX + "," + p.tileY;
                }
            }
            // 两两不重叠（至少隔 1 格）
            for (int i = 0; i < pos.size(); i++) {
                for (int j = i + 1; j < pos.size(); j++) {
                    Candidate a = pos.get(i);
                    Candidate b = pos.get(j);
                    boolean overlap = Math.abs(a.tileX - b.tileX) < 3 && Math.abs(a.tileY - b.tileY) < 3;
                    if (overlap) {
                        return "overlapping candidates at " + a.tileX + "," + a.tileY + " and " + b.tileX + "," + b.tileY;
                    }
                }
            }
        }
        if (total <= 0) {
            return "no capacity at all";
        }
        // 完全阻挡 → 容量 0
        TileProbe allBlocked = new TileProbe() {
            @Override
            public boolean isBlocked(int x, int y) {
                return true;
            }
        };
        List<Cell> blocked = partition(allBlocked, 0, 0, 8, 8, 8);
        if (!blocked.isEmpty() && capacity(blocked.get(0), 2, 2, 1) != 0) {
            return "blocked cell should have zero capacity";
        }
        return null;
    }
}
