package io.github.rwx.ai;

import io.github.rwx.RwxUnits;

/**
 * RWX AI 的统一度量衡（兼容门面）。
 *
 * <p>规范实现已上移到全仓公共层 {@link RwxUnits}：时间规范单位 = 毫秒（游戏时钟
 * {@code GameEngine.gameTimeMillis}，每 tick +16.67ms）、距离规范单位 = 格（默认 20px，可被地图覆盖到 60）、
 * 权重/概率规范单位 = 0..1 系数、资源复用 {@code AiEconomy} 加权向量。
 *
 * <p>本类只保留原有方法签名并全部委托给 {@link RwxUnits}，避免已有调用方与单测失效；
 * <b>新代码请直接使用 {@link RwxUnits}</b>。所有换算仍是纯函数，不读游戏上下文。
 */
public final class AiMeasure {

    /** 每 tick 的毫秒数（引擎固定 60fps 逻辑步长）。 */
    public static final float MS_PER_TICK = (float) RwxUnits.MS_PER_TICK;

    /** 默认格边长（像素）。仅在没有 TileMap 时兜底，真值取 TileMap.tileWorldSizeX/Y。 */
    public static final float DEFAULT_TILE_PX = RwxUnits.DEFAULT_TILE_PX;

    private AiMeasure() {
    }

    /* ---------------- 时间：规范单位 = 毫秒 ---------------- */

    /** 时钟抽象，便于测试注入。 */
    public interface GameClock extends RwxUnits.GameClock {
    }

    /** 从时钟取当前毫秒。 */
    public static long nowMs(GameClock clock) {
        return RwxUnits.nowMs(clock);
    }

    /** 自 {@code sinceMs} 起是否已经过了 {@code intervalMs}。 */
    public static boolean elapsed(long nowMs, long sinceMs, long intervalMs) {
        return RwxUnits.elapsed(nowMs, sinceMs, intervalMs);
    }

    /** tick 数换算成毫秒（用于把旧代码的帧阈值迁到毫秒口径）。 */
    public static long ticksToMs(long ticks) {
        return RwxUnits.ticksToMs(ticks);
    }

    /** 毫秒换算成 tick 数，只用于日志对照，不作为调度依据。 */
    public static long msToTicks(long ms) {
        return RwxUnits.msToTicks(ms);
    }

    /* ---------------- 距离：规范单位 = 格 ---------------- */

    /** 像素 → 格。 */
    public static float pxToTiles(float px, float tilePx) {
        return RwxUnits.pxToTiles(px, tilePx);
    }

    /** 格 → 像素。 */
    public static float tilesToPx(float tiles, float tilePx) {
        return RwxUnits.tilesToPx(tiles, tilePx);
    }

    /** 两点距离（格）。 */
    public static float distanceTiles(float x1, float y1, float x2, float y2,
                                      float tilePxX, float tilePxY) {
        return RwxUnits.distanceTiles(x1, y1, x2, y2, tilePxX, tilePxY);
    }

    /** 目标是否在指定格数内（像素坐标输入）。 */
    public static boolean withinTiles(float x1, float y1, float x2, float y2,
                                      float radiusTiles, float tilePxX, float tilePxY) {
        return RwxUnits.withinTiles(x1, y1, x2, y2, radiusTiles, tilePxX, tilePxY);
    }

    /* ---------------- 权重 / 概率：规范单位 = 0..1 ---------------- */

    /** 百分比整数 → 0..1 系数。 */
    public static double pct(double percent) {
        return RwxUnits.pct(percent);
    }

    /** 0..1 系数 → 百分比，仅用于日志展示。 */
    public static double toPct(double factor) {
        return RwxUnits.toPct(factor);
    }

    /** 夹紧到 [0,1]。 */
    public static double clamp01(double v) {
        return RwxUnits.clamp01(v);
    }

    /** 按系数降权：{@code value * factor}。 */
    public static float scale(float value, double factor) {
        return RwxUnits.scale(value, factor);
    }

    /** 百分比降权：等价于 {@code value * pct(percentPct)}。 */
    public static float scaleByPct(float value, double percentPct) {
        return RwxUnits.scaleByPct(value, percentPct);
    }

    /** 线性插值，t 夹紧到 0..1。 */
    public static double lerp(double a, double b, double t) {
        return RwxUnits.lerp(a, b, t);
    }
}
