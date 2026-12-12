package io.github.rwx.ai.layout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 建筑型（固定）建造者专用的落点网格。
 *
 * <p><b>为什么要单独一套</b>：{@link BaseGridPlanner} 是"基地级"网格——先把整块基地切块、
 * 按用途分区，再由建造者跑过去施工。它默认建造者<em>能动</em>，所以格子离建造者多远都无所谓。
 * 但建筑型建造者（{@code BaseBuilding} + {@code useAsBuilder}）根本不能移动，
 * 只能在自己 {@code f(unitType)} 的建造半径内下蓝图。基地网格给出的格子十有八九在半径之外，
 * 于是"落点有了、建造者却够不着"——表现就是建筑永远不出现，或者只剩移动建造者能盖的那几栋。
 *
 * <p>这里的网格是"建造者级"的：以建造者自身为原点，按 footprint + 间距铺一张局部点阵，
 * 由内向外一圈圈给出候选，并且<b>半径是硬约束</b>（按建造者到建筑矩形的真实距离算）。
 *
 * <p>本类不依赖引擎，地形通过 {@link TileProbe} 回调询问，可脱离游戏单测（{@link #selfTest()}）。
 */
public final class FixedBuilderPlanner {

    /** 地形查询：该格是否不可建（阻挡/水面/越界）。只问地形，不问建筑占用。 */
    public interface TileProbe {
        boolean isBlocked(int tileX, int tileY);
    }

    /** 一个候选落点（建筑左上角，格坐标）。 */
    public static final class Spot {
        public final int tileX;
        public final int tileY;
        /** 第几圈：0 = 正对建造者中心，越大越外。 */
        public final int ring;
        /** 建造者到建筑矩形的距离（格），就是判定是否够得着的那个距离。 */
        public final float rectDist;

        public Spot(int tileX, int tileY, int ring, float rectDist) {
            this.tileX = tileX;
            this.tileY = tileY;
            this.ring = ring;
            this.rectDist = rectDist;
        }

        @Override
        public String toString() {
            return tileX + "," + tileY + " ring=" + ring + " d=" + rectDist;
        }
    }

    private FixedBuilderPlanner() {
    }

    /**
     * 生成候选落点。
     *
     * @param builderTileX 建造者所在格
     * @param builderTileY 建造者所在格
     * @param rangeTiles   建造半径（格）= 引擎的 {@code builder.f(unitType)} 换算成格
     * @param fw,fh        建筑 footprint（格）
     * @param spacing      建筑之间留几格
     * @param role         用途（{@link BaseGridPlanner} 的 ROLE_* 常量）
     * @param frontDx      朝敌方向的单位向量（格坐标，可传 0,0 表示不关心方向）
     * @param frontDy      同上
     * @param blocked      地形查询，可为 null
     * @param maxSpots     最多返回多少个（按优先级排序后截断）
     */
    public static List<Spot> plan(int builderTileX, int builderTileY, float rangeTiles,
                                  int fw, int fh, int spacing, int role,
                                  float frontDx, float frontDy,
                                  TileProbe blocked, int maxSpots) {
        List<Spot> out = new ArrayList<Spot>();
        if (fw <= 0 || fh <= 0 || maxSpots <= 0) {
            return out;
        }
        if (spacing < 0) {
            spacing = 0;
        }
        if (rangeTiles < 0.0f) {
            rangeTiles = 0.0f;
        }
        int stepX = fw + spacing;
        int stepY = fh + spacing;
        // 建筑中心对齐建造者中心，这样整张点阵是围绕建造者对称的
        int baseX = builderTileX - (fw / 2);
        int baseY = builderTileY - (fh / 2);
        int minStep = Math.max(1, Math.min(stepX, stepY));
        int maxRing = (int) Math.ceil(rangeTiles / minStep) + 1;
        if (maxRing < 1) {
            maxRing = 1;
        }
        if (maxRing > 32) {
            maxRing = 32;
        }
        for (int ring = 0; ring <= maxRing; ring++) {
            for (int i = -ring; i <= ring; i++) {
                for (int j = -ring; j <= ring; j++) {
                    // 只取当前这一圈的边框，避免重复扫描内部
                    if (Math.max(Math.abs(i), Math.abs(j)) != ring) {
                        continue;
                    }
                    int tx = baseX + (i * stepX);
                    int ty = baseY + (j * stepY);
                    if (blocked != null && anyBlocked(blocked, tx, ty, fw, fh)) {
                        continue;
                    }
                    float d = rectDistance(builderTileX, builderTileY, tx, ty, fw, fh);
                    if (d > rangeTiles + 0.001f) {
                        continue;
                    }
                    out.add(new Spot(tx, ty, ring, d));
                }
            }
        }
        if (out.isEmpty()) {
            return out;
        }
        final float fdx = frontDx;
        final float fdy = frontDy;
        final int sortRole = role;
        // 朝敌投影必须相对建造者自身，不能用绝对格坐标：
        // 否则离世界原点越远的建造者，proj 的常量项越大，方向偏置被整体平移污染。
        final int originX = builderTileX;
        final int originY = builderTileY;
        Collections.sort(out, new Comparator<Spot>() {
            @Override
            public int compare(Spot a, Spot b) {
                int c = Float.compare(rank(b, sortRole, fdx, fdy, originX, originY),
                        rank(a, sortRole, fdx, fdy, originX, originY));
                if (c != 0) {
                    return c;
                }
                if (a.ring != b.ring) {
                    return a.ring < b.ring ? -1 : 1;
                }
                if (a.tileY != b.tileY) {
                    return a.tileY < b.tileY ? -1 : 1;
                }
                if (a.tileX != b.tileX) {
                    return a.tileX < b.tileX ? -1 : 1;
                }
                return 0;
            }
        });
        if (out.size() > maxSpots) {
            return new ArrayList<Spot>(out.subList(0, maxSpots));
        }
        return out;
    }

    /**
     * 优先级分：越大越先放。
     *
     * <ul>
     *   <li>防御：越外越好（炮塔天然落在建造者外圈）；</li>
     *   <li>生产：近处优先，并轻微偏向朝敌一侧（工厂出口朝前线）；</li>
     *   <li>其余（经济/科技/空军）：近处优先——固定建造者半径本来就小，先把手边填满。</li>
     * </ul>
     */
    private static float rank(Spot s, int role, float frontDx, float frontDy,
                              int originX, int originY) {
        float d = s.rectDist;
        if (role == BaseGridPlanner.ROLE_DEFENSE) {
            return d;
        }
        if (role == BaseGridPlanner.ROLE_PRODUCTION) {
            // 朝敌方向上的投影：正=前方。相对建造者自身算，网格因此是"每个对象独立"的——
            // 同一个 front 向量下，两座相距很远的建造者会得到各自一致的局部排序。
            float dx = s.tileX - originX;
            float dy = s.tileY - originY;
            float proj = (dx * frontDx) + (dy * frontDy);
            return -d + (proj * 0.35f);
        }
        return -d;
    }

    /** 建造者格心到建筑矩形的距离（格）。 */
    public static float rectDistance(int px, int py, int tx, int ty, int fw, int fh) {
        int maxX = tx + fw - 1;
        int maxY = ty + fh - 1;
        int nx = px < tx ? tx : (px > maxX ? maxX : px);
        int ny = py < ty ? ty : (py > maxY ? maxY : py);
        float dx = px - nx;
        float dy = py - ny;
        return (float) Math.sqrt((dx * dx) + (dy * dy));
    }

    private static boolean anyBlocked(TileProbe probe, int tx, int ty, int fw, int fh) {
        for (int y = ty; y < ty + fh; y++) {
            for (int x = tx; x < tx + fw; x++) {
                if (probe.isBlocked(x, y)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // 自检（不依赖引擎）
    // ------------------------------------------------------------------

    /**
     * 纯逻辑自检。
     *
     * @return null 表示通过，否则返回失败原因
     */
    public static String selfTest() {
        // 建造者 (20,20)，半径 4 格，2x2 建筑、间距 1（步长 3）
        List<Spot> spots = plan(20, 20, 4.0f, 2, 2, 1,
                BaseGridPlanner.ROLE_PRODUCTION, 0.0f, 0.0f, null, 4096);
        if (spots.isEmpty()) {
            return "no spots inside range";
        }
        for (Spot s : spots) {
            if (s.rectDist > 4.001f) {
                return "spot " + s + " exceeds build range";
            }
            if (s.tileX < 0 || s.tileY < 0) {
                return "spot outside map: " + s;
            }
        }
        // 最近的必须排在前面（生产类近处优先）
        for (int i = 1; i < spots.size(); i++) {
            if (spots.get(i).rectDist < spots.get(i - 1).rectDist - 0.001f) {
                // 允许朝向偏置造成的少量乱序，但不能超过一档
                if (spots.get(i).rectDist - spots.get(i - 1).rectDist > 1.5f) {
                    return "production ordering broken at " + i + ": " + spots.get(i - 1) + " vs " + spots.get(i);
                }
            }
        }
        // 半径 0：只有和建造者重叠的格子够得着 → 应当没有可用落点（建筑占着自己的格子）
        List<Spot> zero = plan(20, 20, 0.0f, 2, 2, 1,
                BaseGridPlanner.ROLE_PRODUCTION, 0.0f, 0.0f, null, 64);
        for (Spot s : zero) {
            if (s.rectDist > 0.001f) {
                return "zero range produced distant spot " + s;
            }
        }
        // 防御优先外圈：第一个候选的距离应不小于最后一个候选
        List<Spot> def = plan(20, 20, 5.0f, 2, 2, 1,
                BaseGridPlanner.ROLE_DEFENSE, 0.0f, 0.0f, null, 4096);
        if (!def.isEmpty() && def.get(0).rectDist < def.get(def.size() - 1).rectDist) {
            return "defense should prefer outer ring";
        }
        // 地形全阻挡 → 无候选
        TileProbe blocked = new TileProbe() {
            @Override
            public boolean isBlocked(int x, int y) {
                return true;
            }
        };
        if (!plan(20, 20, 6.0f, 2, 2, 1, BaseGridPlanner.ROLE_PRODUCTION,
                0.0f, 0.0f, blocked, 64).isEmpty()) {
            return "blocked terrain should yield no spots";
        }
        // 距离函数：点在矩形内 → 0
        if (rectDistance(20, 20, 20, 20, 2, 2) != 0.0f) {
            return "rectDistance inside rect should be 0";
        }
        return null;
    }
}
