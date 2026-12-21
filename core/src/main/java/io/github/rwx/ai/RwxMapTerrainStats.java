package io.github.rwx.ai;

import com.corrodinggames.rts.game.map.MapLayer;
import com.corrodinggames.rts.game.map.MapTile;
import com.corrodinggames.rts.game.map.TileMap;
import com.corrodinggames.rts.gameFramework.GameEngine;

/**
 * RWX：地图地形占比统计（按地图缓存一次）。
 *
 * <p>用于 AI 偏好：地图水面占比大 → 更愿意造海军/海军工厂；陆地占比大 → 更愿意造陆军。
 * 遍历 {@code TileMap.groundLayer} 一次（几百万格在开局可接受），结果按地图路径 + 尺寸缓存，
 * 换地图 / 重载后自动重算。纯只读，不改变锁步确定性。
 *
 * <p>口径：
 * <ul>
 *   <li>waterPct：{@code MapTile.isWater} 的格子占比（不含浅水 {@code isShallowWater}，浅水陆军能踩）；</li>
 *   <li>shallowPct：{@code isShallowWater} 占比；</li>
 *   <li>landPct：其余格子占比。</li>
 * </ul>
 */
public final class RwxMapTerrainStats {

    private RwxMapTerrainStats() {
    }

    private static String cachedKey = null;
    private static int cachedW = -1;
    private static int cachedH = -1;
    private static float waterPct = 0f;
    private static float shallowPct = 0f;
    private static float landPct = 1f;
    private static boolean computed = false;

    private static void ensure() {
        GameEngine ge = GameEngine.getInstance();
        if (ge == null || ge.tileMap == null || ge.tileMap.groundLayer == null) {
            computed = false;
            return;
        }
        TileMap tm = ge.tileMap;
        MapLayer gl = tm.groundLayer;
        String key;
        try {
            key = ge.getCurrentMapPath();
        } catch (Throwable ignored) {
            key = null;
        }
        int w = gl.widthTiles;
        int h = gl.heightTiles;
        if (computed && w == cachedW && h == cachedH
                && ((key == null && cachedKey == null) || (key != null && key.equals(cachedKey)))) {
            return;
        }
        int total = 0;
        int water = 0;
        int shallow = 0;
        long n = (long) w * h;
        // 上限保护：超大图按抽样步长统计（每 2 格），避免开局长时间卡顿
        int step = n > 4_000_000L ? 2 : 1;
        for (int x = 0; x < w; x += step) {
            for (int y = 0; y < h; y += step) {
                MapTile t = gl.getTileAt(x, y);
                total++;
                if (t == null) {
                    continue;
                }
                if (t.isWater) {
                    water++;
                } else if (t.isShallowWater) {
                    shallow++;
                }
            }
        }
        if (total <= 0) {
            computed = false;
            return;
        }
        waterPct = (float) water / (float) total;
        shallowPct = (float) shallow / (float) total;
        landPct = Math.max(0f, 1f - waterPct);
        cachedKey = key;
        cachedW = w;
        cachedH = h;
        computed = true;
    }

    /** 水面（真水，含深水，不含浅水）占比 0..1。 */
    public static float waterFraction() {
        ensure();
        return computed ? waterPct : 0f;
    }

    /** 浅水占比 0..1。 */
    public static float shallowFraction() {
        ensure();
        return computed ? shallowPct : 0f;
    }

    /** 陆地（非水）占比 0..1。 */
    public static float landFraction() {
        ensure();
        return computed ? landPct : 1f;
    }

    /** 诊断用一行文本。 */
    public static String describe() {
        ensure();
        if (!computed) {
            return "terrain=n/a";
        }
        return "terrain water=" + Math.round(waterPct * 100f) + "% shallow=" + Math.round(shallowPct * 100f)
                + "% land=" + Math.round(landPct * 100f) + "%";
    }

    /**
     * 按地图水面占比给建筑角色乘一个权重（0.7 ~ 1.5）。
     *
     * <p>水面占比 w（0..1）：
     * <ul>
     *   <li>ROLE_NAVAL_FACTORY：w 越大越愿意造，w=0.1 → 约 1.15，w=0.5 → 约 1.5（封顶）；</li>
     *   <li>ROLE_PRODUCTION（陆军工厂/重工）：w 越大略降，w=0.5 → 约 0.85；</li>
     *   <li>其它角色 1.0（不调）。</li>
     * </ul>
     */
    public static float roleWeight(int role) {
        ensure();
        float w = computed ? waterPct : 0f;
        if (role == io.github.rwx.ai.layout.BaseGridPlanner.ROLE_NAVAL_FACTORY) {
            // 0.1 起加分：w=0.15 -> 1.06，w=0.3 -> 1.25，w=0.5 -> 1.5
            float v = 1.0f + (w - 0.15f) * 1.43f;
            return Math.max(1.0f, Math.min(1.5f, v));
        }
        if (role == io.github.rwx.ai.layout.BaseGridPlanner.ROLE_PRODUCTION) {
            // 水多则陆军工厂略降：w=0.3 -> 0.92，w=0.5 -> 0.84（下限 0.75）
            float v = 1.0f - Math.max(0f, w - 0.1f) * 0.4f;
            return Math.max(0.75f, Math.min(1.0f, v));
        }
        return 1.0f;
    }

    /**
     * 地图水面占比给「海军单位」的出兵权重（0.8 ~ 1.5）。w=0.1 -> 0.9，w=0.3 -> 1.2，w=0.5 -> 1.5。
     * 海军单位本身已有 1.3 倍基础加权（AiEconomy），这里再按地图水多水少调整。
     */
    public static float navalUnitWeight() {
        ensure();
        float w = computed ? waterPct : 0f;
        if (w <= 0.05f) {
            return 0.8f;
        }
        float v = 0.8f + (w - 0.05f) * 1.4f;
        return Math.max(0.8f, Math.min(1.5f, v));
    }
}
