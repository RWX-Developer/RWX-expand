package io.github.rwx.ai.learn;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 从经验库里检索出来的"建议"。
 *
 * <p>不是神经网络，是一张可解释的统计表：在同一张图、同一难度下，
 * 哪些开局赢得多、赢的那几局爱用什么兵、什么时候开始进攻。
 * AI 拿到它只做一件事 —— 给对应选项加权，最终决策仍然走原有打分逻辑，
 * 所以任何一条建议都"可以不用"，不会让 AI 行为失控。
 *
 * <p><b>为什么不用在线学习</b>：锁步联机要求所有客户端逐帧哈希一致。
 * 在线调参会让 AI 的决策依赖"本局已发生的事"，一旦某个客户端掉帧或
 * 重连，哈希就对不上。经验库在开局前一次性读入、对局中只读，天然安全。
 */
public final class AiExperienceAdvice {

    /** 无建议时的空对象，调用方不用判空。 */
    public static final AiExperienceAdvice EMPTY = new AiExperienceAdvice();

    /** 参与统计的样本数。 */
    public int sampleSize;
    /** 历史胜率（0..1）。 */
    public double winRate;
    /** 建议的阵营 / 专精；空串表示没有明确倾向。 */
    public String recommendedFaction = "";
    /** 建议优先生产的兵种，按证据强度降序。 */
    public final List<String> preferredUnits = new ArrayList<>();
    /** 建议的首次进攻时机（tick）；0 表示没有足够样本。 */
    public long suggestedFirstAttackTick;
    /** 置信度（0..1）：样本越少越接近 0，调用方据此决定要不要听。 */
    public double confidence;

    public boolean isEmpty() {
        return this.sampleSize <= 0;
    }

    /** 给某个兵种的建议权重倍数（1.0 = 不动）。只有列进 preferredUnits 的才大于 1。 */
    public double unitWeight(String unitName) {
        if (unitName == null || this.preferredUnits.isEmpty()) {
            return 1.0d;
        }
        int index = this.preferredUnits.indexOf(unitName);
        if (index < 0) {
            return 1.0d;
        }
        // 排第一的 +30%，往后递减，最低 +6%；再按置信度缩放。
        double bonus = 0.30d - index * 0.04d;
        if (bonus < 0.06d) {
            bonus = 0.06d;
        }
        return 1.0d + bonus * this.confidence;
    }

    /** 阵营是否被推荐。 */
    public boolean prefersFaction(String factionName) {
        return factionName != null && !this.recommendedFaction.isEmpty()
                && this.recommendedFaction.equals(factionName);
    }

    /**
     * 从记录集合里算出建议。
     *
     * @param records   已经按地图/难度过滤过的记录
     * @param minSample 少于此样本数直接返回 EMPTY，避免"一局定终身"
     */
    public static AiExperienceAdvice from(List<AiExperienceRecord> records, int minSample) {
        if (records == null || records.size() < minSample || records.isEmpty()) {
            return EMPTY;
        }
        AiExperienceAdvice advice = new AiExperienceAdvice();
        advice.sampleSize = records.size();

        int wins = 0;
        int losses = 0;
        double scoreSum = 0.0d;
        long attackSum = 0L;
        int attackSamples = 0;

        Map<String, int[]> factionStats = new HashMap<>();   // name -> {games, wins}
        Map<String, Integer> winUnitGames = new HashMap<>();  // 兵种在胜局里出现过的局数
        Map<String, Integer> loseUnitGames = new HashMap<>(); // 兵种在败局里出现过的局数

        for (AiExperienceRecord record : records) {
            double score = record.score();
            scoreSum += score;
            boolean win = record.isWin();
            boolean lose = "lose".equals(record.outcome);
            if (win) {
                wins++;
            } else if (lose) {
                losses++;
            }
            // 只统计"明确赢了"的进攻时机，平局和败局不提供正面样本
            if (win && record.firstAttackTick > 0L) {
                attackSum += record.firstAttackTick;
                attackSamples++;
            }
            if (record.faction != null && !record.faction.isEmpty()) {
                int[] stats = factionStats.computeIfAbsent(record.faction, k -> new int[2]);
                stats[0]++;
                if (win) {
                    stats[1]++;
                }
            }
            Map<String, Integer> bucket = win ? winUnitGames : (lose ? loseUnitGames : null);
            if (bucket != null) {
                for (String unit : record.units.keySet()) {
                    bucket.merge(unit, 1, Integer::sum);
                }
            }
        }

        advice.winRate = scoreSum / records.size();
        advice.confidence = Math.min(1.0d, records.size() / 12.0d);

        // 阵营：胜率优先，样本数做次级排序（2 胜 0 负 不该压过 10 胜 3 负）
        String bestFaction = "";
        double bestScore = -1.0d;
        int bestGames = 0;
        for (Map.Entry<String, int[]> entry : factionStats.entrySet()) {
            int games = entry.getValue()[0];
            int won = entry.getValue()[1];
            if (games < 2) {
                continue;
            }
            double rate = (double) won / games;
            if (rate > bestScore || (rate == bestScore && games > bestGames)) {
                bestScore = rate;
                bestGames = games;
                bestFaction = entry.getKey();
            }
        }
        if (bestScore > advice.winRate + 0.05d) {
            advice.recommendedFaction = bestFaction;
        }

        // 兵种：胜局出现率 - 败局出现率 = 证据强度
        if (wins > 0 && losses > 0) {
            List<Map.Entry<String, Double>> lifts = new ArrayList<>();
            for (String unit : winUnitGames.keySet()) {
                double winShare = winUnitGames.get(unit) / (double) wins;
                double loseShare = loseUnitGames.getOrDefault(unit, 0) / (double) losses;
                double lift = winShare - loseShare;
                if (lift >= 0.10d) {
                    lifts.add(new java.util.AbstractMap.SimpleEntry<>(unit, lift));
                }
            }
            lifts.sort(Comparator.<Map.Entry<String, Double>>comparingDouble(Map.Entry::getValue).reversed());
            int limit = Math.min(8, lifts.size());
            for (int i = 0; i < limit; i++) {
                advice.preferredUnits.add(lifts.get(i).getKey());
            }
        }

        if (attackSamples > 0) {
            advice.suggestedFirstAttackTick = attackSum / attackSamples;
        }
        return advice;
    }

    public static List<AiExperienceAdvice> emptyList() {
        return Collections.emptyList();
    }

    @Override
    public String toString() {
        return "AiExperienceAdvice{sample=" + this.sampleSize
                + " winRate=" + Math.round(this.winRate * 100) + "%"
                + " conf=" + Math.round(this.confidence * 100) + "%"
                + " faction=" + this.recommendedFaction
                + " units=" + this.preferredUnits
                + " atk=" + this.suggestedFirstAttackTick + "}";
    }
}
