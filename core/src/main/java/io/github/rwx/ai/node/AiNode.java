package io.github.rwx.ai.node;

import io.github.rwx.ai.AiMeasure;

/**
 * AI 决策节点的统一契约。
 *
 * <p>现有 AI 是一个 2600 行的巨型方法，经济/建造/生产/进攻混在一起。节点化把每种决策拆成
 * 独立的、可开关、可单测的单元，节点之间只通过 {@link AiBlackboard} 交换数据，且交换用的
 * 度量单位一律遵循 {@link AiMeasure} 的规范（时间毫秒、距离格、权重 0..1、资源向量）。
 *
 * <p>三类节点：
 * <ul>
 *   <li><b>感知</b>（perception）：只读游戏状态，写入黑板快照，不下命令；</li>
 *   <li><b>决策</b>（decision）：纯计算，从黑板快照算出结论，不下命令；</li>
 *   <li><b>执行</b>（execution）：读结论、下发命令到引擎，是唯一有副作用的一类。</li>
 * </ul>
 *
 * <p>每个节点用 {@code RwxFlags} 独立开关控制，旧路径保留为回退，逐节点替换时不连带影响其它决策。
 */
public interface AiNode {

    /** 节点名，用于日志与开关定位。 */
    String name();

    /** 该节点是否启用。默认关闭，由具体节点读 RwxFlags 决定。 */
    default boolean enabled() {
        return false;
    }

    /**
     * 推进一拍。
     *
     * @param board 唯一的数据交换载体
     * @param nowMs 当前游戏毫秒（{@code GameEngine.gameTimeMillis}），由调度方从统一时钟注入
     */
    void tick(AiBlackboard board, long nowMs);
}
