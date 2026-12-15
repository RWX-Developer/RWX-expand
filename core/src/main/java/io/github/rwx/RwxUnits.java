package io.github.rwx;

/**
 * RWX 全仓统一度量衡（"语言上的度量衡"）。
 *
 * <p>反编译引擎与新增代码历史上同一类量用了多套口径：
 * <ul>
 *   <li><b>时间</b>：有自增分/帧、tick、毫秒、秒、纳秒（性能计数）；</li>
 *   <li><b>距离</b>：有像素、格、地图比例；</li>
 *   <li><b>权重 / 概率</b>：有倍数、整数百分比、罚分、{@code nextInt(100)}；</li>
 *   <li><b>资源</b>：已统一走 {@code com.corrodinggames.rts.game.ai.AiEconomy} 的加权预算与
 *       {@code Resource}，本类不重复实现。</li>
 * </ul>
 *
 * <p>这里把这些口径收口成唯一的规范单位，所有新增代码与反编译文件内的 {@code rwx*} 增量都只用它换算：
 * <ul>
 *   <li><b>时间</b>：规范单位 = <b>毫秒</b>（游戏时钟 {@code GameEngine.gameTimeMillis}，每 tick +16.67ms）。
 *       调度/超时/冷却一律用毫秒；纯模拟步进用 tick（1 tick = {@link #MS_PER_TICK} ms，1 秒 = 60 tick）；
 *       纳秒只允许出现在性能剖析内部（字段名必须带 {@code *Ns} 后缀），展示时经
 *       {@link #nsToMs(long)} / {@link #formatMs(long)} 转毫秒。</li>
 *   <li><b>距离</b>：AI/决策层规范单位 = <b>格</b>（tile）。像素只在调用引擎 API 的边界换算，
 *       格边长取自 {@code TileMap.tileWorldSizeX/Y}（默认 20，可被地图覆盖到 60）。</li>
 *   <li><b>权重 / 概率</b>：规范单位 = <b>0..1 的 double 系数</b>。配置与日志仍用整数百分比（0..100），
 *       进入计算前一律经 {@link #pct(double)} 转换，出口用 {@link #toPct(double)} 转回。</li>
 * </ul>
 *
 * <p>命名约定见 {@code docs/RWX-度量衡与代码形式规范.md}：字段/常量名强制带单位后缀
 * （{@code *Ms} / {@code *Ticks} / {@code *Ns} / {@code *Tiles} / {@code *Px} / {@code *Pct} / {@code *Factor}）。
 *
 * <p>所有换算都是纯函数，不读游戏上下文，便于单元测试。
 */
public final class RwxUnits {

    /** 1 秒对应的毫秒数。 */
    public static final int MS_PER_SECOND = 1000;

    /** 1 秒对应的 tick 数（引擎固定 60fps 逻辑步长）。 */
    public static final int TICKS_PER_SECOND = 60;

    /** 每 tick 的毫秒数（1000/60 ≈ 16.67ms）。 */
    public static final double MS_PER_TICK = (double) MS_PER_SECOND / (double) TICKS_PER_SECOND;

    /** 1 毫秒对应的纳秒数。 */
    public static final long NS_PER_MS = 1_000_000L;

    /** 1 秒对应的纳秒数。 */
    public static final long NS_PER_SECOND = 1_000_000_000L;

    /** 默认格边长（像素）。仅在没有 TileMap 时兜底，真值取 TileMap.tileWorldSizeX/Y。 */
    public static final float DEFAULT_TILE_PX = 20.0f;

    private RwxUnits() {
    }

    /* ---------------- 时间：规范单位 = 毫秒 ---------------- */

    /** 时钟抽象，便于测试注入。 */
    public interface GameClock {
        long nowMs();
    }

    /** 从时钟取当前毫秒。 */
    public static long nowMs(GameClock clock) {
        return clock == null ? 0L : clock.nowMs();
    }

    /** 自 {@code sinceMs} 起是否已经过了 {@code intervalMs}。游戏时间单调递增，故直接相减。 */
    public static boolean elapsed(long nowMs, long sinceMs, long intervalMs) {
        if (intervalMs <= 0L) {
            return true;
        }
        return nowMs - sinceMs >= intervalMs;
    }

    /** tick 数换算成毫秒（用于把旧代码的帧阈值迁到毫秒口径）。 */
    public static long ticksToMs(long ticks) {
        if (ticks <= 0L) {
            return 0L;
        }
        return Math.round(ticks * MS_PER_TICK);
    }

    /** 毫秒换算成 tick 数，只用于日志对照，不作为调度依据。 */
    public static long msToTicks(long ms) {
        if (ms <= 0L) {
            return 0L;
        }
        return Math.round(ms / MS_PER_TICK);
    }

    /** 秒换算成毫秒（配置/日志边界用）。 */
    public static long secondsToMs(long seconds) {
        return seconds * MS_PER_SECOND;
    }

    /** 秒换算成毫秒（保留小数，用于公式）。 */
    public static double secondsToMs(double seconds) {
        return seconds * MS_PER_SECOND;
    }

    /** 纳秒换算成毫秒（展示/统计用，保留小数）。 */
    public static double nsToMs(long ns) {
        return (double) ns / (double) NS_PER_MS;
    }

    /** 纳秒换算成毫秒（整数截断，用于日志耗时字段）。 */
    public static long nsToMsLong(long ns) {
        return ns / NS_PER_MS;
    }

    /** 毫秒换算成纳秒（性能计数/预算字段用）。 */
    public static long msToNs(long ms) {
        return ms * NS_PER_MS;
    }

    /** 把纳秒耗时格式化为两位小数的毫秒文本（不带单位后缀，调用方自行拼 "ms"）。 */
    public static String formatMs(long ns) {
        return String.format(java.util.Locale.US, "%.2f", nsToMs(ns));
    }

    /* ---------------- 距离：规范单位 = 格 ---------------- */

    /** 像素 → 格。 */
    public static float pxToTiles(float px, float tilePx) {
        float t = tilePx > 0.0f ? tilePx : DEFAULT_TILE_PX;
        return px / t;
    }

    /** 格 → 像素。 */
    public static float tilesToPx(float tiles, float tilePx) {
        float t = tilePx > 0.0f ? tilePx : DEFAULT_TILE_PX;
        return tiles * t;
    }

    /** 两点距离（格），tilePx 取 X/Y 的均值以兼容非正方格地图的粗略判据。 */
    public static float distanceTiles(float x1, float y1, float x2, float y2,
                                      float tilePxX, float tilePxY) {
        float tx = tilePxX > 0.0f ? tilePxX : DEFAULT_TILE_PX;
        float ty = tilePxY > 0.0f ? tilePxY : DEFAULT_TILE_PX;
        float dxTiles = (x2 - x1) / tx;
        float dyTiles = (y2 - y1) / ty;
        return (float) Math.sqrt(dxTiles * dxTiles + dyTiles * dyTiles);
    }

    /** 目标是否在指定格数内（像素坐标输入）。 */
    public static boolean withinTiles(float x1, float y1, float x2, float y2,
                                      float radiusTiles, float tilePxX, float tilePxY) {
        if (radiusTiles < 0.0f) {
            return false;
        }
        return distanceTiles(x1, y1, x2, y2, tilePxX, tilePxY) <= radiusTiles;
    }

    /* ---------------- 权重 / 概率：规范单位 = 0..1 ---------------- */

    /** 百分比整数 → 0..1 系数。配置用 0..100，进入计算前统一过这一道。 */
    public static double pct(double percent) {
        return clamp01(percent / 100.0);
    }

    /** 0..1 系数 → 百分比，仅用于日志展示。 */
    public static double toPct(double factor) {
        return clamp01(factor) * 100.0;
    }

    /** 夹紧到 [0,1]。所有权重出口都过这里，避免负数或大于 1 的系数流进概率判断。 */
    public static double clamp01(double v) {
        if (v < 0.0) {
            return 0.0;
        }
        if (v > 1.0) {
            return 1.0;
        }
        return v;
    }

    /** 按系数降权：{@code value * factor}，factor 已按 0..1 收口。 */
    public static float scale(float value, double factor) {
        return (float) (value * clamp01(factor));
    }

    /** 百分比降权：等价于 {@code value * pct(percentPct)}。替换散落的 1-pct/100 写法。 */
    public static float scaleByPct(float value, double percentPct) {
        return scale(value, pct(percentPct));
    }

    /** 线性插值，t 夹紧到 0..1。 */
    public static double lerp(double a, double b, double t) {
        double u = clamp01(t);
        return a + (b - a) * u;
    }
}
