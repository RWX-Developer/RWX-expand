package com.corrodinggames.rts.game.ai;

import com.corrodinggames.rts.game.units.BaseUnit;
import com.corrodinggames.rts.game.units.OrderableUnit;
import com.corrodinggames.rts.game.units.UnitType;
import com.corrodinggames.rts.game.units.actions.AbstractUnitAction;
import com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface;
import com.corrodinggames.rts.game.units.custom.CustomUnitConfig;
import com.corrodinggames.rts.gameFramework.GameEngine;

/**
 * RWX：AI <b>下单校对器</b>（Order Adjudicator）——在真正 {@code new Command} 之前，
 * 按「当前对局世界的硬状态」独立复核这一笔订单能不能下，不信上游（抽取/打分/找工厂）的中间结论。
 *
 * <p>与 {@link AiAdjudicator}（决策校对：类型有效性/禁用/短时去重）分工不同：
 * 这里校对的是<b>订单本身</b>——选中要下单的那个工厂/建造者、那个动作、那一刻的队列与资源，
 * 并且维护「本 tick 已经下过单」的台账。
 *
 * <p><b>范围限定在本玩家</b>：台账与统计都挂在 {@link AIController#rwxOrderState} 上（每个玩家自己一份），
 * 不跨玩家共享；只校对 {@code factory.team == ai} / {@code builder.team == ai} 的订单，
 * 诊断行也按玩家分别输出（{@code RWX_AI_ORDER_ADJUDICATE team=..}）。
 *
 * <p>为什么需要台账：{@code CommandController} 的命令是进 {@code pendingCommands}、稍后才
 * {@code executeCommand} 的，同一 tick 内连发（{@code tryBuildCombatUnits} 12 连发、
 * 多个 zone 同 tick 更新）时 {@code FactoryQueueInterface.dx()} 还没反映刚下的单，
 * 只看队列长度会「同 tick 重复下单」→ 队列被塞爆（超过「在产 1 个 + 最多排 1 个」的上限），
 * 或者同一个建造者同 tick 被派两笔建造。
 *
 * <p>校验项（任一不通过即拒绝，返回原因字符串；通过返回 {@code null} 并记入本玩家本 tick 台账）：
 * <ol>
 *   <li>工厂/建造者：存活、本玩家、类型合法（工厂须 {@code FactoryQueueInterface} 且
 *       {@code isEligibleUnitForRandomSelection}；建造者须 {@code isBuilderUnit} 或可被选中）；</li>
 *   <li>队列：{@code dx().size + 本 tick 已下订单数 <= 1}（单位订单）；建造者本 tick 最多 1 单；</li>
 *   <li>动作：{@code getUnitAction(unitType)} 可解析（单位订单）、{@code !isNotAvailable}、
 *       {@code b(factory)}（模组 {@code isVisible}/{@code isActive} 条件门）、{@code !isAiDisabled}、
 *       {@code canAfford(factory, false)}（资源/自定义资源/单动作限制）、非 demo 队列项。</li>
 * </ol>
 *
 * <p>开关：{@code RWX_AI_ORDER_ADJUDICATE}（默认开，{@code -Drwx.orderAdjudicate=false} 关）。
 * 诊断：{@code RWX_AI_ORDER_REJECT reason=...}（每玩家限 60 条）与周期汇总 {@link #stats(AIController)}。
 */
public final class AiOrderAdjudicator {

    private AiOrderAdjudicator() {
    }

    private static final boolean ENABLED = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_ORDER_ADJUDICATE", "rwx.orderAdjudicate", true);

    private static final int MAX_LOGS = 60;

    /**
     * 本玩家的下单校对状态（挂在 {@link AIController#rwxOrderState} 上）。
     * 台账按 tick 清空（复用 map，不每 tick 分配）；统计只统计本玩家的订单。
     */
    public static final class State {
        long tick = Long.MIN_VALUE;
        final java.util.IdentityHashMap<BaseUnit, Integer> factoryOrders =
                new java.util.IdentityHashMap<BaseUnit, Integer>();
        final java.util.IdentityHashMap<BaseUnit, Integer> builderOrders =
                new java.util.IdentityHashMap<BaseUnit, Integer>();
        long allowedUnit = 0L;
        long allowedBuilding = 0L;
        final java.util.HashMap<String, Long> rejects = new java.util.HashMap<String, Long>();
        int logs = 0;
    }

    private static State state(AIController ai, long tick) {
        State st = ai.rwxOrderState;
        if (st.tick != tick) {
            st.tick = tick;
            st.factoryOrders.clear();
            st.builderOrders.clear();
        }
        return st;
    }

    private static int pending(java.util.IdentityHashMap<BaseUnit, Integer> map, BaseUnit u) {
        Integer c = map.get(u);
        return c == null ? 0 : c.intValue();
    }

    private static String reject(AIController ai, State st, String reason, String kind, String name, long tick) {
        if (st != null) {
            Long c = st.rejects.get(reason);
            st.rejects.put(reason, Long.valueOf(c == null ? 1L : c.longValue() + 1L));
            if (st.logs < MAX_LOGS) {
                st.logs++;
                io.github.rwx.probe.RwxFullProbe.out("RWX_AI_ORDER_REJECT reason=" + reason
                        + " kind=" + kind
                        + " team=" + (ai == null ? -1 : ai.teamId)
                        + " tick=" + tick
                        + " target=" + name);
            }
        }
        return reason;
    }

    private static String nameOf(UnitType t) {
        try {
            return t == null ? "null" : t.getUnitTypeDescriptionShort();
        } catch (Throwable ignored) {
            return "?";
        }
    }

    /**
     * 校对一笔「工厂生产单位」订单（范围：本玩家）。
     *
     * @return {@code null} = 通过（已记入本玩家本 tick 台账）；否则为拒绝原因。
     */
    public static String reviewUnitOrder(AIController ai, OrderableUnit factory, UnitType unitType, long tick) {
        if (!ENABLED) {
            return null;
        }
        if (ai == null) {
            return "null";
        }
        State st = state(ai, tick);
        if (unitType == null) {
            return reject(ai, st, "null", "unit", nameOf(unitType), tick);
        }
        if (factory == null) {
            return reject(ai, st, "no-factory", "unit", nameOf(unitType), tick);
        }
        if (factory.isDead || !factory.isAlive()) {
            return reject(ai, st, "factory-dead", "unit", nameOf(unitType), tick);
        }
        if (factory.team != ai) {
            return reject(ai, st, "not-own", "unit", nameOf(unitType), tick);
        }
        if (!(factory instanceof FactoryQueueInterface)) {
            return reject(ai, st, "not-factory", "unit", nameOf(unitType), tick);
        }
        if (!ai.isEligibleUnitForRandomSelection(factory)) {
            return reject(ai, st, "ineligible-factory", "unit", nameOf(unitType), tick);
        }
        if (unitType instanceof CustomUnitConfig && ((CustomUnitConfig) unitType).disableUse) {
            return reject(ai, st, "disabled-type", "unit", nameOf(unitType), tick);
        }
        AbstractUnitAction action;
        try {
            action = factory.getUnitAction(unitType);
        } catch (Throwable ignored) {
            action = null;
        }
        if (action == null) {
            return reject(ai, st, "no-action", "unit", nameOf(unitType), tick);
        }
        // 队列：dx() 已含在产的那条；本玩家本 tick 还没执行完的待执行订单也要算进去
        int pendingOrders = pending(st.factoryOrders, factory);
        int queue = 0;
        try {
            com.corrodinggames.rts.gameFramework.utility.FastArrayList q =
                    ((FactoryQueueInterface) factory).dx();
            queue = q == null ? 0 : q.size;
        } catch (Throwable ignored) {
            queue = 0;
        }
        if (queue + pendingOrders > 1) {
            return reject(ai, st, pendingOrders > 0 ? "already-ordered-this-tick" : "queue-full",
                    "unit", nameOf(unitType), tick);
        }
        try {
            if (action.isNotAvailable(factory)) {
                return reject(ai, st, "not-available", "unit", nameOf(unitType), tick);
            }
            if (!action.b(factory)) {
                return reject(ai, st, "not-visible", "unit", nameOf(unitType), tick);
            }
            if (action.isAiDisabled(factory)) {
                return reject(ai, st, "ai-disabled", "unit", nameOf(unitType), tick);
            }
            if (!action.canAfford(factory, false)) {
                return reject(ai, st, "no-afford", "unit", nameOf(unitType), tick);
            }
            GameEngine ge = GameEngine.getInstance();
            if (action.isQueuable() && ge != null && ge.isDemo) {
                return reject(ai, st, "demo", "unit", nameOf(unitType), tick);
            }
        } catch (Throwable ignored) {
            return reject(ai, st, "check-error", "unit", nameOf(unitType), tick);
        }
        st.factoryOrders.put(factory, Integer.valueOf(pendingOrders + 1));
        st.allowedUnit++;
        return null;
    }

    /**
     * 校对一笔「建造者盖建筑」订单（范围：本玩家）。
     *
     * @return {@code null} = 通过（已记入本玩家本 tick 台账）；否则为拒绝原因。
     */
    public static String reviewBuildingOrder(AIController ai, OrderableUnit builder, UnitType unitType,
                                             AbstractUnitAction action, long tick) {
        if (!ENABLED) {
            return null;
        }
        if (ai == null) {
            return "null";
        }
        State st = state(ai, tick);
        if (unitType == null) {
            return reject(ai, st, "null", "building", nameOf(unitType), tick);
        }
        if (builder == null) {
            return reject(ai, st, "no-builder", "building", nameOf(unitType), tick);
        }
        if (builder.isDead || !builder.isAlive()) {
            return reject(ai, st, "builder-dead", "building", nameOf(unitType), tick);
        }
        if (builder.team != ai) {
            return reject(ai, st, "not-own", "building", nameOf(unitType), tick);
        }
        if (action == null) {
            return reject(ai, st, "no-action", "building", nameOf(unitType), tick);
        }
        // 建造者不参与随机选兵（isEligibleUnitForRandomSelection 对它返回 false），所以单独判定义
        if (!ai.isBuilderUnit(builder) && !ai.isEligibleUnitForRandomSelection(builder)) {
            return reject(ai, st, "ineligible-builder", "building", nameOf(unitType), tick);
        }
        int pendingOrders = pending(st.builderOrders, builder);
        if (pendingOrders > 0) {
            return reject(ai, st, "builder-busy-this-tick", "building", nameOf(unitType), tick);
        }
        try {
            if (action.isNotAvailable(builder)) {
                return reject(ai, st, "not-available", "building", nameOf(unitType), tick);
            }
            if (!action.b(builder)) {
                return reject(ai, st, "not-visible", "building", nameOf(unitType), tick);
            }
            if (action.isAiDisabled(builder)) {
                return reject(ai, st, "ai-disabled", "building", nameOf(unitType), tick);
            }
            if (!action.canAfford(builder, false)) {
                return reject(ai, st, "no-afford", "building", nameOf(unitType), tick);
            }
        } catch (Throwable ignored) {
            return reject(ai, st, "check-error", "building", nameOf(unitType), tick);
        }
        st.builderOrders.put(builder, Integer.valueOf(pendingOrders + 1));
        st.allowedBuilding++;
        return null;
    }

    /**
     * 释放一笔已通过校对但最终没下发的建造订单（例如落点被拒发后 {@code cancelPendingCommand}）。
     * 不释放的话，同 tick 换落点重试时会被「builder-busy-this-tick」挡住。
     */
    public static void releaseBuildingOrder(AIController ai, BaseUnit builder, long tick) {
        if (!ENABLED || ai == null || builder == null) {
            return;
        }
        try {
            State st = ai.rwxOrderState;
            if (st.tick != tick) {
                return;
            }
            Integer c = st.builderOrders.get(builder);
            if (c == null) {
                return;
            }
            if (c.intValue() <= 1) {
                st.builderOrders.remove(builder);
            } else {
                st.builderOrders.put(builder, Integer.valueOf(c.intValue() - 1));
            }
        } catch (Throwable ignored) {
        }
    }

    /** 本玩家的诊断汇总：放行/拒绝计数（按原因）。 */
    public static String stats(AIController ai) {
        if (ai == null) {
            return "order allowed=0 (unit=0 building=0) rejected=0 []";
        }
        State st = ai.rwxOrderState;
        long rejected = 0L;
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, Long> e : st.rejects.entrySet()) {
            long v = e.getValue().longValue();
            rejected += v;
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(e.getKey()).append('=').append(v);
        }
        return "order allowed=" + (st.allowedUnit + st.allowedBuilding)
                + " (unit=" + st.allowedUnit + " building=" + st.allowedBuilding + ")"
                + " rejected=" + rejected + " [" + sb + "]";
    }

    /** 新一局清空本玩家的台账与计数。 */
    public static void reset(AIController ai) {
        if (ai == null) {
            return;
        }
        State st = ai.rwxOrderState;
        st.tick = Long.MIN_VALUE;
        st.factoryOrders.clear();
        st.builderOrders.clear();
        st.rejects.clear();
        st.allowedUnit = 0L;
        st.allowedBuilding = 0L;
        st.logs = 0;
    }
}
