package io.github.rwx.ai.node;

import io.github.rwx.ai.AiMeasure;

/**
 * AI 节点之间唯一的数据交换载体（黑板）。
 *
 * <p>字段命名强制带单位后缀，这是"统一度量衡"在代码层面的落地约定：
 * <ul>
 *   <li>{@code *Ms} —— 毫秒（时间规范单位）；</li>
 *   <li>{@code *Tiles} —— 格（距离规范单位）；</li>
 *   <li>{@code *Pct} —— 整数百分比，配置/日志口径；</li>
 *   <li>{@code *Factor} / {@code *01} —— 0..1 系数，计算口径；</li>
 *   <li>{@code *Credits} / 资源 —— 走 AiEconomy 加权预算，不在本类重复实现。</li>
 * </ul>
 *
 * <p>这样任何节点读黑板时，光看字段名就知道单位，杜绝"把格当像素、把百分比当系数"的错位。
 * 本类不依赖游戏上下文，纯数据，便于单测。
 */
public final class AiBlackboard {

    /** 当前游戏毫秒。 */
    public long nowMs;

    /** 本队 id。 */
    public int teamId;

    /** 升级决策：可升级建筑数（来自机会评估）。 */
    public float upgradeCount;

    /** 升级决策：选项加权资源造价总和。 */
    public float upgradePriceSum;

    /** 升级决策：算出的升级概率，整数百分比（0..100）。 */
    public int upgradeChancePct;

    /** 升级决策：本拍实际下发的升级令数量。 */
    public int upgradeIssued;

    public AiBlackboard() {
    }

    public AiBlackboard(int teamId, long nowMs) {
        this.teamId = teamId;
        this.nowMs = nowMs;
    }

    /** 把升级决策结果收口到合法区间，避免脏值流进概率判断。 */
    public void clampUpgrade() {
        if (upgradeCount < 0.0f) {
            upgradeCount = 0.0f;
        }
        if (upgradePriceSum < 0.0f) {
            upgradePriceSum = 0.0f;
        }
        upgradeChancePct = (int) Math.round(AiMeasure.toPct(
                AiMeasure.clamp01(upgradeChancePct / 100.0)));
    }
}
