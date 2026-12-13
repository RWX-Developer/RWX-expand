package io.github.rwx.ai.node;

import io.github.rwx.ai.AiMeasure;
import io.github.rwx.probe.RwxFlags;

/**
 * 升级决策节点（第一个示范节点）。
 *
 * <p>把原先埋在 {@code AIController.updateTeam()} 里的升级概率公式抽成纯函数：
 * 给定"可升级建筑数"和"选项加权造价总和"，算出升级概率。抽取前后数值行为完全一致，
 * 由 {@code RWX_AI_NODE_UPGRADE} 开关控制是否走节点路径，默认关闭即走旧路径，可随时回退。
 *
 * <p>这里同时演示了度量衡统一的落地方式：所有配置百分比（0..100）先经 {@link AiMeasure#pct(double)}
 * 转成 0..1 系数参与计算，最后用 {@link AiMeasure#toPct(double)} 转回整数百分比输出，
 * 不再出现"倍数和百分比直接相加"的混用。
 */
public final class UpgradeDecisionNode implements AiNode {

    private static final String FLAG = "RWX_AI_NODE_UPGRADE";

    private static final int BASE_PCT =
            RwxFlags.getInt("RWX_AI_UPGRADE_BASE_PCT", 12, 0, 100);
    private static final int PER_BUILDING_PCT =
            RwxFlags.getInt("RWX_AI_UPGRADE_PER_BUILDING_PCT", 12, 0, 50);
    private static final int PRICE_SCALE =
            RwxFlags.getInt("RWX_AI_UPGRADE_PRICE_SCALE", 4000, 1, 1000000);
    private static final int MAX_PRICE_PCT =
            RwxFlags.getInt("RWX_AI_UPGRADE_MAX_PRICE_PCT", 70, 0, 100);
    private static final int MAX_PCT =
            RwxFlags.getInt("RWX_AI_UPGRADE_MAX_PCT", 90, 1, 100);
    private static final int MIN_PCT = 3;
    private static final float COUNT_CAP = 12.0f;

    @Override
    public String name() {
        return "upgrade";
    }

    @Override
    public boolean enabled() {
        return RwxFlags.isOnDefault(FLAG, false);
    }

    @Override
    public void tick(AiBlackboard board, long nowMs) {
        if (board == null) {
            return;
        }
        board.nowMs = nowMs;
        board.upgradeChancePct = chancePct(board.upgradeCount, board.upgradePriceSum);
    }

    /**
     * 升级概率的纯函数。等价于旧代码：
     * {@code base + min(12,count)*perBuilding - min(70, price/4000*10)}，% 再 clamp 到 [3, max]。
     *
     * <p>纯静态、不读游戏上下文，可独立单测。
     */
    public static int chancePct(float upgradeCount, float priceSum) {
        // 全程用百分比口径计算（与旧公式逐字等价），出口再经 AiMeasure 统一收口到 0..100。
        // 注意：不要把这里的百分比项误用 pct() 提前转成 0..1 系数再相加——那会把
        // maxPrice(0.7 系数) 和 priceSum/4000*10(5.0 百分比) 混在一起，这正是度量衡不统一的典型坑。
        double countTerm = Math.min(COUNT_CAP, Math.max(0.0f, upgradeCount)) * PER_BUILDING_PCT;
        double priceTerm = Math.min(MAX_PRICE_PCT,
                (Math.max(0.0f, priceSum) / PRICE_SCALE) * 10.0);
        double chance = BASE_PCT + countTerm - priceTerm;

        chance = AiMeasure.toPct(AiMeasure.clamp01(chance / 100.0));
        if (chance < MIN_PCT) {
            chance = MIN_PCT;
        }
        if (chance > MAX_PCT) {
            chance = MAX_PCT;
        }
        return (int) Math.round(chance);
    }

    /** 是否走节点路径的全局开关，供 AIController 判断。 */
    public static boolean isNodePathOn() {
        return RwxFlags.isOnDefault(FLAG, false);
    }
}
