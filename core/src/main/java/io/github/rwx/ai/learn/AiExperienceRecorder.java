package io.github.rwx.ai.learn;

import com.corrodinggames.rts.game.PlayerTeam;
import com.corrodinggames.rts.game.units.BaseUnit;
import com.corrodinggames.rts.game.units.UnitType;
import com.corrodinggames.rts.gameFramework.GameEngine;
import com.corrodinggames.rts.gameFramework.StatisticsData;

/**
 * 对局内的事件采集器：只记账，不做任何决策，不改变任何游戏状态。
 *
 * <p>采集分两类：
 * <ul>
 *   <li><b>离散事件</b>：开局选了什么阵营、第一次进攻在什么时候 —— 各记一次。</li>
 *   <li><b>周期采样</b>：每 {@link #SAMPLE_INTERVAL_TICKS} tick 采一次本方单位数取峰值。</li>
 * </ul>
 *
 * <p>结束时把账本拼成 {@link AiExperienceRecord} 写库。整个类被 try-catch 包住，
 * 采集失败最多丢一条记录，绝不影响对局本身。
 *
 * <p>注意：本类只读单位列表和统计计数，不写任何字段，因此不改变锁步哈希。
 */
public final class AiExperienceRecorder {

    /** 峰值采样间隔（tick）。60 tick ≈ 1 秒，够抓住兵力峰值，又不至于每帧遍历全表。 */
    private static final int SAMPLE_INTERVAL_TICKS = 60;

    private static boolean recordedThisGame;
    private static long firstAttackTick;
    private static int peakUnits;
    private static long lastSampleTick = -1L;
    private static String faction = "";

    private AiExperienceRecorder() {
    }

    /** 新开一局时清零。由 loadLevel 侧调用。 */
    public static void resetForNewGame() {
        AiExperience.invalidateModKeyCache();
        recordedThisGame = false;
        firstAttackTick = 0L;
        peakUnits = 0;
        lastSampleTick = -1L;
        faction = "";
    }

    /** 开局阵营 / 专精选择成功时调用。 */
    public static void noteFaction(String factionName) {
        if (factionName == null || factionName.isEmpty()) {
            return;
        }
        if (faction.isEmpty()) {
            faction = factionName;
        }
    }

    /** 本方第一次主动进攻时调用（只认第一次）。 */
    public static void noteFirstAttack(long tick) {
        if (firstAttackTick == 0L && tick > 0L) {
            firstAttackTick = tick;
        }
    }

    /** 每 tick 调用一次；内部按间隔节流。 */
    public static void sampleTick(GameEngine engine, long tick) {
        if (engine == null || recordedThisGame) {
            return;
        }
        if (lastSampleTick >= 0L && tick - lastSampleTick < SAMPLE_INTERVAL_TICKS) {
            return;
        }
        lastSampleTick = tick;
        try {
            PlayerTeam team = teamOfInterest(engine);
            if (team == null) {
                return;
            }
            int count = 0;
            for (BaseUnit unit : BaseUnit.getGlobalUnitList()) {
                if (unit != null && !unit.isDead && unit.team == team) {
                    count++;
                }
            }
            if (count > peakUnits) {
                peakUnits = count;
            }
        } catch (Throwable ignored) {
            // 采样失败不影响对局
        }
    }

    /**
     * 对局结束时组装并写入记录。
     *
     * @param outcome "win" / "lose" / "draw"
     */
    public static void onGameEnd(GameEngine engine, String outcome) {
        if (engine == null || recordedThisGame) {
            return;
        }
        recordedThisGame = true;
        if (!AiExperience.enabled()) {
            return;
        }
        try {
            AiExperienceRecord record = new AiExperienceRecord();
            record.mapKey = AiExperience.normalizeMapKey(engine.getCurrentMapPath());
            record.difficulty = difficultyName(engine);
            record.outcome = outcome;
            record.ticks = engine.currentTick;
            record.faction = faction;
            record.firstAttackTick = firstAttackTick;
            record.peakUnits = peakUnits;

            // 经验库记的是"AI 自己打得怎么样"，不是玩家战绩。取第一个 AI 队伍（teamId=1）
            // 作为样本，和 noteFaction/noteFirstAttack 的口径保持一致。
            PlayerTeam team = teamOfInterest(engine);
            int liveUnits = 0;
            if (team != null) {
                for (BaseUnit unit : BaseUnit.getGlobalUnitList()) {
                    if (unit == null || unit.isDead || unit.team != team) {
                        continue;
                    }
                    UnitType type = unit.r();
                    if (type == null || type.isBuildingUnit()) {
                        continue;
                    }
                    liveUnits++;
                    String name = type.getUnitTypeDescriptionShort();
                    record.units.merge(name, 1, Integer::sum);
                }
            }

            int lost = 0;
            if (team != null && engine.gameStatistics != null) {
                StatisticsData data = engine.gameStatistics.a(team);
                if (data != null) {
                    lost = data.lostUnits;
                }
            }
            record.unitsLost = lost;
            // 存活 + 已损失 ≈ 本局造出来的量。建筑不计入 unitsBuilt，和 units 口径保持一致。
            record.unitsBuilt = liveUnits + lost;
            if (record.peakUnits < liveUnits) {
                record.peakUnits = liveUnits;
            }

            AiExperience.recordGameEnd(record);
        } catch (Throwable ignored) {
            // 采集失败只丢一条记录
        }
    }

    /** 采集样本队伍：固定取第一个 AI（teamId=1），避免把玩家战绩混进 AI 经验库。 */
    private static PlayerTeam teamOfInterest(GameEngine engine) {
        try {
            return PlayerTeam.k(1);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 当前对局是否由 1 号 AI 产生（阵营/进攻事件只在它的上下文里记录）。 */
    public static boolean isSampleTeam(int teamId) {
        return teamId == 1;
    }

    /** 难度归一化：写入和检索必须用同一个口径，否则库里明明有记录却查不到。 */
    public static String difficultyName(GameEngine engine) {
        try {
            int difficulty = 1;
            if (engine.networkEngine != null && engine.networkEngine.roomSettings != null) {
                difficulty = engine.networkEngine.roomSettings.aiDifficulty;
            } else if (engine.settingsEngine != null) {
                difficulty = engine.settingsEngine.aiDifficulty;
            }
            switch (difficulty) {
                case 0:
                    return "easy";
                case 1:
                    return "normal";
                case 2:
                    return "hard";
                case 3:
                    return "insane";
                default:
                    return "normal";
            }
        } catch (Throwable ignored) {
            return "normal";
        }
    }
}
