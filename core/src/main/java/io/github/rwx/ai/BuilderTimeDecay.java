package io.github.rwx.ai;

/**
 * RWX 2026-12-23：建造者**时间降权**纯数值曲线（无游戏引擎依赖，便于单元测试）。
 * <p>用户口径：工厂平时就给建造者百分比降权，tick 越高降得越狠，最高降 75% 于 15000 tick
 * （权重 ×0.25）；除非本队建造者数量 &lt; 10 才反向提权（×1.5），保证建造者不足时能补上。
 * <p>与「建造者超过 1/4 占比锁」叠加：锁命中时权重先被置 0，不会再乘到这里（避免
 * builders&lt;10 的提权把锁顶开）。
 */
public final class BuilderTimeDecay {
    private BuilderTimeDecay() {
    }

    /** 开关 -Drwx.builderTimeDecay=false 可整体关闭时间降权。 */
    public static final boolean ENABLED = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_BUILDER_TIME_DECAY", "rwx.builderTimeDecay", true);
    /** 达到最大降权所需的 tick（默认 15000）。 */
    public static final long FULL_TICK = io.github.rwx.probe.RwxFlags.getLong(
            "RWX_BUILDER_DECAY_FULL_TICK", "rwx.builderDecayFullTick", 15000L, 1L, 1000000L);
    /** 最大降权比例（默认 0.75 → 权重 ×0.25）。 */
    public static final float DECAY_MAX = io.github.rwx.probe.RwxFlags.getFloat(
            "RWX_BUILDER_DECAY_MAX", "rwx.builderDecayMax", 0.75f, 0.0f, 1.0f);
    /** 建造者数量低于此值时反向提权（默认 10）。 */
    public static final int BOOST_MIN = io.github.rwx.probe.RwxFlags.getInt(
            "RWX_BUILDER_BOOST_MIN", "rwx.builderBoostMin", 10, 0, 10000);
    /** 提权系数（默认 ×1.5）。 */
    public static final float BOOST_MULT = io.github.rwx.probe.RwxFlags.getFloat(
            "RWX_BUILDER_BOOST_MULT", "rwx.builderBoostMult", 1.5f, 1.0f, 10.0f);

    /** 建造者数量 &lt; BOOST_MIN 提权；否则随 tick 线性降权到 1-DECAY_MAX。 */
    public static float factor(long tick, int builders) {
        if (builders < BOOST_MIN) {
            return BOOST_MULT;
        }
        double ratio = Math.min(1.0d, Math.max(0.0d, (double) tick / (double) FULL_TICK));
        return (float) (1.0d - DECAY_MAX * ratio);
    }
}
