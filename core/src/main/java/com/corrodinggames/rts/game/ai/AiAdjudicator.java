package com.corrodinggames.rts.game.ai;

import com.corrodinggames.rts.game.units.BaseUnit;
import com.corrodinggames.rts.game.units.UnitType;
import com.corrodinggames.rts.game.units.custom.CustomUnitConfig;
import com.corrodinggames.rts.gameFramework.GameEngine;

/**
 * RWX：游戏内 AI 决策校对器（Adjudicator）。
 *
 * <p>AI 的「该不该造 / 选谁造」由上游决策链（{@link BaseZone#getBestBuildingToBuild}、
 * {@code tryBuildCombatUnits} 等）给出；这里在<b>真正下发命令之前</b>做最后一层独立复核，
 * 只看「当前对局世界的硬状态」，不信上游的中间结论。拦下的决策记录理由与计数，不改上游权重。
 *
 * <p>校对项（任一不通过即拦截，返回 {@code false}）：
 * <ol>
 *   <li><b>类型有效性</b>：{@code null} / 被模组禁用（{@code CustomUnitConfig.disableUse}）；</li>
 *   <li><b>重复冷却</b>：同一类型刚在极短窗口内被本 AI 拦截过，避免同一帧/相邻帧内重复下发；</li>
 *   <li><b>经济合法性</b>：{@link AiEconomy#rwxCanStart} 独立再判一次（上游可能用过期缓存）。</li>
 * </ol>
 *
 * <p>开关：{@code RWX_AI_ADJUDICATE}（默认开）。诊断计数按 {@link #stats()} 输出。
 */
public final class AiAdjudicator {

    private AiAdjudicator() {
    }

    /** 同一类型两次拦截的最小间隔（tick）。避免上游短时间反复尝试时重复记日志。 */
    private static final long DEDUP_TICKS = 8L;

    private static final boolean ENABLED = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_ADJUDICATE", "rwx.aiAdjudicate", true);

    private static final int MAX_LOGS = 60;
    private static int logCount = 0;

    // 统计（诊断用，单调递增）
    private static long blockedNull = 0L;
    private static long blockedDisabled = 0L;
    private static long blockedDup = 0L;
    private static long blockedRuntime = 0L;
    private static long allowed = 0L;

    /** 每个 AI 最近一次被拦截的 (类型, tick)：只用于避免同一队短时间重复记日志。 */
    private static final java.util.Map<Integer, long[]> lastBlock = java.util.Collections.synchronizedMap(new java.util.HashMap<Integer, long[]>());

    private static boolean isDup(int teamId, UnitType type, long tick) {
        long[] v = lastBlock.get(teamId);
        return v != null && v[0] == type.hashCode() && tick >= v[1] && tick - v[1] < DEDUP_TICKS;
    }

    private static void noteBlock(int teamId, UnitType type, long tick) {
        lastBlock.put(teamId, new long[]{type == null ? 0 : type.hashCode(), tick});
    }

    public static boolean enabled() {
        return ENABLED;
    }

    /**
     * 建造/生产前校对。
     *
     * <p>经济门槛（{@link AiEconomy#rwxCanStart}）属上游决策链职责、且开销不小（要读队伍库存），
     * 不在校对器里重复调用；这里只做「硬状态」独立复核：类型不合法 / 被模组禁用 / 短时间重复拦截。
     *
     * @param checkAfford 为 true 时额外复核经济门槛（仅供调用方未做过经济判断的路径使用）。
     * @return true = 放行；false = 拦截（调用方应视为「本次决策无效」）。
     */
    public static boolean review(AIController ai, UnitType type, long tick, boolean checkAfford) {
        if (!ENABLED) {
            return true;
        }
        int teamId = ai == null ? -1 : ai.teamId;
        if (type == null) {
            blockedNull++;
            log("null-type", ai, type, tick);
            return false;
        }
        if (type instanceof CustomUnitConfig && ((CustomUnitConfig) type).disableUse) {
            blockedDisabled++;
            log("disabled-type", ai, type, tick);
            return false;
        }
        if (isDup(teamId, type, tick)) {
            // 同一队同一类型在极短窗口内又被拦：多半是上游短时间反复尝试同一决策，压掉重复噪声。
            blockedDup++;
            return false;
        }
        if (checkAfford) {
            if (!AiEconomy.rwxCanStart(ai, type, 1, null, tick, 0.1f)) {
                blockedRuntime++;
                log("cannot-start", ai, type, tick);
                noteBlock(teamId, type, tick);
                return false;
            }
        }
        allowed++;
        return true;
    }

    private static void log(String reason, AIController ai, UnitType type, long tick) {
        if (logCount >= MAX_LOGS) {
            return;
        }
        logCount++;
        String name = type == null ? "null" : type.getUnitTypeDescriptionShort();
        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_ADJUDICATE reason=" + reason
                + " type=" + name
                + " team=" + (ai == null ? -1 : ai.teamId)
                + " tick=" + tick);
    }

    /** 诊断汇总：拦截计数（null/disabled/dup/runtime）与放行数。 */
    public static String stats() {
        return "adjudicate allowed=" + allowed
                + " blocked=" + (blockedNull + blockedDisabled + blockedDup + blockedRuntime)
                + " (null=" + blockedNull
                + " disabled=" + blockedDisabled
                + " dup=" + blockedDup
                + " runtime=" + blockedRuntime + ")";
    }

    /** 结算时清空（新一局）。 */
    public static void reset() {
        blockedNull = 0L;
        blockedDisabled = 0L;
        blockedDup = 0L;
        blockedRuntime = 0L;
        allowed = 0L;
        lastBlock.clear();
    }
}
