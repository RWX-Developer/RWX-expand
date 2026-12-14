package io.github.rwx.ai.learn;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 一局对局的经验记录。
 *
 * <p>这是"对局经验库"的最小单位：一局结束写一行，下一局开局读回来做检索。
 * 刻意不用 JSON —— AI 生产代码是 Java，core 模块没有 org.json 依赖，
 * 引入一个序列化库只为存十几行字段不划算。这里用扁平的单行 key=value，
 * 解析容错（未知 key 直接忽略），坏行跳过，不会因为一条记录毁掉整库。
 *
 * <p>行格式：
 * <pre>
 * v=1|map=[p2]Beach landing (2p) [by hxyy].tmx|diff=normal|outcome=win|ticks=24000
 *   |faction=选择专精迷你|atk=3200|peak=320|built=280|lost=180|spent=45000
 *   |units=lightGunship:120,helicopter:40
 * </pre>
 *
 * <p><b>确定性约束</b>：本类只在"开局之前"和"对局结束之后"被读写，
 * 对局进行中不触碰任何可变状态，因此不会影响锁步回放的哈希。
 */
public final class AiExperienceRecord {

    /** 行格式版本。字段语义变更时递增，读库时版本不符直接丢弃。 */
    public static final int FORMAT_VERSION = 1;

    /** 地图标识（只取文件名，避免不同机器的绝对路径把同一张图拆成两个 key）。 */
    public String mapKey = "";
    /** 难度标识：easy / normal / hard / insane。 */
    public String difficulty = "normal";
    /** 结果：win / lose / draw。 */
    public String outcome = "draw";
    /** 对局长度（tick）。 */
    public long ticks;
    /** 开局选择的阵营 / 专精显示名。 */
    public String faction = "";
    /** 本方首次主动进攻的 tick；0 表示整局没进攻。 */
    public long firstAttackTick;
    /** 峰值单位数。 */
    public int peakUnits;
    /** 累计建造数。 */
    public int unitsBuilt;
    /** 累计损失数。 */
    public int unitsLost;
    /** 累计花费（credits）。 */
    public long creditsSpent;
    /** 各兵种建造数量。用 LinkedHashMap 保证输出稳定，便于人读与 diff。 */
    public final Map<String, Integer> units = new LinkedHashMap<>();

    public AiExperienceRecord() {
    }

    public boolean isWin() {
        return "win".equals(outcome);
    }

    /** 胜率口径：只有 win 计 1，lose 计 0，draw 计 0.5。 */
    public double score() {
        if ("win".equals(outcome)) {
            return 1.0d;
        }
        if ("lose".equals(outcome)) {
            return 0.0d;
        }
        return 0.5d;
    }

    /* ---------------- 序列化 ---------------- */

    public String toLine() {
        StringBuilder sb = new StringBuilder(256);
        sb.append("v=").append(FORMAT_VERSION);
        append(sb, "map", mapKey);
        append(sb, "diff", difficulty);
        append(sb, "outcome", outcome);
        append(sb, "ticks", ticks);
        append(sb, "faction", faction);
        append(sb, "atk", firstAttackTick);
        append(sb, "peak", peakUnits);
        append(sb, "built", unitsBuilt);
        append(sb, "lost", unitsLost);
        append(sb, "spent", creditsSpent);
        if (!units.isEmpty()) {
            StringBuilder unitPart = new StringBuilder();
            for (Map.Entry<String, Integer> entry : units.entrySet()) {
                if (unitPart.length() > 0) {
                    unitPart.append(',');
                }
                unitPart.append(entry.getKey()).append(':').append(entry.getValue());
            }
            append(sb, "units", unitPart.toString());
        }
        return sb.toString();
    }

    /**
     * 解析一行。任何字段缺失都退化成默认值，只有版本不符才返回 null。
     * 这样以后加字段不会让旧库整库失效。
     */
    public static AiExperienceRecord fromLine(String line) {
        if (line == null || line.isEmpty()) {
            return null;
        }
        AiExperienceRecord record = new AiExperienceRecord();
        boolean versionSeen = false;
        for (String part : line.split("\\|")) {
            int eq = part.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = part.substring(0, eq);
            String value = part.substring(eq + 1);
            switch (key) {
                case "v":
                    if (!String.valueOf(FORMAT_VERSION).equals(value)) {
                        return null;
                    }
                    versionSeen = true;
                    break;
                case "map":
                    record.mapKey = value;
                    break;
                case "diff":
                    record.difficulty = value;
                    break;
                case "outcome":
                    record.outcome = value;
                    break;
                case "ticks":
                    record.ticks = parseLong(value);
                    break;
                case "faction":
                    record.faction = value;
                    break;
                case "atk":
                    record.firstAttackTick = parseLong(value);
                    break;
                case "peak":
                    record.peakUnits = (int) parseLong(value);
                    break;
                case "built":
                    record.unitsBuilt = (int) parseLong(value);
                    break;
                case "lost":
                    record.unitsLost = (int) parseLong(value);
                    break;
                case "spent":
                    record.creditsSpent = parseLong(value);
                    break;
                case "units":
                    parseUnits(record.units, value);
                    break;
                default:
                    // 未知字段：向后兼容，忽略
                    break;
            }
        }
        return versionSeen ? record : null;
    }

    private static void append(StringBuilder sb, String key, Object value) {
        if (value == null) {
            return;
        }
        sb.append('|').append(key).append('=').append(value);
    }

    private static long parseLong(String text) {
        try {
            return Long.parseLong(text.trim());
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private static void parseUnits(Map<String, Integer> target, String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        for (String item : text.split(",")) {
            int colon = item.lastIndexOf(':');
            if (colon <= 0) {
                continue;
            }
            String name = item.substring(0, colon);
            long count = parseLong(item.substring(colon + 1));
            if (count > 0L) {
                target.put(name, (int) count);
            }
        }
    }

    /* ---------------- 校验 ---------------- */

    /** 只有「有地图、有结果、有长度」的记录才值得入库。 */
    public boolean isUsable() {
        return mapKey != null && !mapKey.isEmpty()
                && outcome != null && !outcome.isEmpty()
                && ticks > 0L;
    }

    public List<String> unitNames() {
        return new ArrayList<>(units.keySet());
    }

    @Override
    public String toString() {
        return "AiExperienceRecord{" + mapKey + "/" + difficulty + "/" + outcome
                + " ticks=" + ticks + " faction=" + faction + " units=" + units.size() + "}";
    }
}
