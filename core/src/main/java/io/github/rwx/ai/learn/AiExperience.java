package io.github.rwx.ai.learn;

import com.corrodinggames.rts.gameFramework.GameEngine;
import com.corrodinggames.rts.gameFramework.mod.ModInfo;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 对局经验库的门面。对局外只做两件事：开局读建议、结束写记录。
 *
 * <p><b>为什么是"离线累积"而不是在线学习</b>
 * <ul>
 *   <li>锁步确定性：所有客户端必须在同一 tick 得到同一决策。在线学习会让
 *       AI 行为依赖"本局已经发生过什么"，掉帧、重连、观战接入都会导致哈希分叉。</li>
 *   <li>可回滚：经验库是磁盘上的一个文本文件，删掉就回到原始 AI，不存在
 *       "训练崩了模型就废了"的问题。</li>
 *   <li>可解释：每条建议都能追到具体几局，出问题能复现，不像权重黑箱。</li>
 * </ul>
 *
 * <p>开关：{@code -Drwx.aiLearn=0} 关闭（读取与写入都停）。
 */
public final class AiExperience {

    /** 建议需要的最少样本数。低于这个数不做任何加权，避免一局定终身。 */
    public static final int MIN_SAMPLE = 4;

    private static final boolean ENABLED = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_LEARN", "rwx.aiLearn", true);

    private static final Object LOCK = new Object();
    /** 每个模组组合一个库文件；键是 {@link #currentModKey()}。 */
    private static final Map<String, AiExperienceStore> STORES = new HashMap<>();
    /** 同一次启动内，同一 (模组, 地图, 难度) 的建议只算一次。 */
    private static final Map<String, AiExperienceAdvice> ADVICE_CACHE = new HashMap<>();

    private AiExperience() {
    }

    public static boolean enabled() {
        return ENABLED;
    }

    /* ---------------- 开局：读建议 ---------------- */

    /**
     * 取某张图某个难度的历史建议。同一次启动内结果缓存，重复调用无 IO。
     * 永远不会返回 null，无数据时返回 {@link AiExperienceAdvice#EMPTY}。
     */
    /**
     * 上一次 adviceFor 调用的结果，供高频热路径（单位权重打分）直通命中：
     * mapKey 是引擎当前地图路径（同局内同一 String 实例），difficulty 是 difficultyName()
     * 返回的字面量常量。命中时跳过 normalizeMapKey/currentModKey/拼 key/加锁。
     */
    private static volatile String rwxLastMapRaw;
    private static volatile String rwxLastDiff;
    private static volatile AiExperienceAdvice rwxLastAdvice;

    public static AiExperienceAdvice adviceFor(String mapKey, String difficulty) {
        if (!ENABLED) {
            return AiExperienceAdvice.EMPTY;
        }
        AiExperienceAdvice fast = rwxLastAdvice;
        if (fast != null && mapKey == rwxLastMapRaw && difficulty == rwxLastDiff) {
            return fast;
        }
        String map = normalizeMapKey(mapKey);
        if (map.isEmpty()) {
            return AiExperienceAdvice.EMPTY;
        }
        String diff = difficulty == null || difficulty.isEmpty() ? "normal" : difficulty;
        String mod = currentModKey();
        String cacheKey = mod + '\u0001' + map + '\u0001' + diff;
        AiExperienceAdvice advice;
        synchronized (LOCK) {
            AiExperienceAdvice cached = ADVICE_CACHE.get(cacheKey);
            if (cached != null) {
                rwxLastMapRaw = mapKey;
                rwxLastDiff = difficulty;
                rwxLastAdvice = cached;
                return cached;
            }
            advice = AiExperienceAdvice.EMPTY;
            AiExperienceStore s = store(mod);
            if (s != null) {
                List<AiExperienceRecord> all = s.loadAll();
                List<AiExperienceRecord> filtered = new ArrayList<>();
                for (AiExperienceRecord record : all) {
                    if (diff.equals(record.difficulty) && map.equals(record.mapKey)) {
                        filtered.add(record);
                    }
                }
                advice = AiExperienceAdvice.from(filtered, MIN_SAMPLE);
            }
            ADVICE_CACHE.put(cacheKey, advice);
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_LEARN_ADVICE mod=" + mod
                    + " map=" + map + " diff=" + diff + " " + advice);
        }
        rwxLastMapRaw = mapKey;
        rwxLastDiff = difficulty;
        rwxLastAdvice = advice;
        return advice;
    }

    /* ---------------- 结束：写记录 ---------------- */

    /** 写入一局结果。返回是否落盘。 */
    public static boolean recordGameEnd(AiExperienceRecord record) {
        if (!ENABLED || record == null) {
            return false;
        }
        record.mapKey = normalizeMapKey(record.mapKey);
        if (!record.isUsable()) {
            return false;
        }
        String mod = currentModKey();
        synchronized (LOCK) {
            AiExperienceStore s = store(mod);
            if (s == null) {
                return false;
            }
            boolean ok = s.append(record);
            // 新记录会改变建议，清掉缓存，下一局重新算
            ADVICE_CACHE.clear();
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_LEARN_RECORD ok=" + ok
                    + " mod=" + mod
                    + " map=" + record.mapKey + " diff=" + record.difficulty
                    + " outcome=" + record.outcome + " ticks=" + record.ticks
                    + " faction=" + record.faction + " built=" + record.unitsBuilt
                    + " lost=" + record.unitsLost + " peak=" + record.peakUnits
                    + " atk=" + record.firstAttackTick
                    + " total=" + s.size());
            return ok;
        }
    }

    /** 当前模组库文件路径（诊断用）。 */
    public static File file() {
        AiExperienceStore s = store(currentModKey());
        return s == null ? null : s.file();
    }

    /** 当前生效的模组组合键；无模组时为 {@code vanilla}。 */
    public static String modKey() {
        return currentModKey();
    }

    public static void resetCache() {
        synchronized (LOCK) {
            ADVICE_CACHE.clear();
            STORES.clear();
        }
    }

    /* ---------------- 内部 ---------------- */

    private static AiExperienceStore store(String modKey) {
        synchronized (LOCK) {
            AiExperienceStore cached = STORES.get(modKey);
            if (cached != null) {
                return cached;
            }
            try {
                File root = io.github.rwx.LegacyAssetBridge.storageRootDir();
                if (root == null) {
                    return null;
                }
                File file;
                if ("vanilla".equals(modKey)) {
                    // 兼容旧版本：无模组时继续使用原来的根目录文件。
                    file = new File(root, "ai-experience.log");
                } else {
                    file = new File(new File(root, "ai-experience"), modKey + ".log");
                }
                AiExperienceStore created = new AiExperienceStore(file);
                STORES.put(modKey, created);
                return created;
            } catch (Throwable ignored) {
                // 容器还没起来时 storageRootDir 会抛，退化成"本次不学习"
                return null;
            }
        }
    }

    /**
     * 当前启用模组组合的稳定键。
     *
     * <p>用 shortName/dirName 而不是 uuid：uuid 会随模组内容变化，
     * 更新一次模组就换一个库，等于把之前的学习成果全部丢掉。
     * 多个模组同时启用时按名字排序拼接，保证同一组合永远落到同一个文件。
     */
    /** 模组清单在一次启动/一局内不变：缓存 currentModKey() 结果（原实现每次都 new 列表+正则 replaceAll）。 */
    private static volatile String rwxModKeyCache;
    private static volatile boolean rwxModKeyCached;

    /** 新一局（模组加载可能变化）时清掉模组键缓存。 */
    public static void invalidateModKeyCache() {
        rwxModKeyCache = null;
        rwxModKeyCached = false;
    }

    private static String currentModKey() {
        if (rwxModKeyCached) {
            return rwxModKeyCache;
        }
        String computed = computeModKey();
        rwxModKeyCache = computed;
        rwxModKeyCached = true;
        return computed;
    }

    private static String computeModKey() {
        try {
            GameEngine engine = GameEngine.getInstance();
            if (engine == null || engine.modManager == null) {
                return "vanilla";
            }
            ArrayList<String> names = new ArrayList<>();
            for (ModInfo mod : engine.modManager.getMods()) {
                if (mod == null || mod.disabled || mod.isBuiltIn || mod.isCoreMod) {
                    continue;
                }
                String name = mod.shortName;
                if (name == null || name.trim().isEmpty()) {
                    name = mod.dirName;
                }
                if (name != null && !name.trim().isEmpty()) {
                    names.add(name.trim());
                }
            }
            if (names.isEmpty()) {
                return "vanilla";
            }
            Collections.sort(names);
            StringBuilder raw = new StringBuilder();
            for (String name : names) {
                if (raw.length() > 0) {
                    raw.append('+');
                }
                raw.append(name);
            }
            String text = raw.toString();
            String safe = text.replaceAll("[^A-Za-z0-9._-]", "_");
            if (safe.length() > 80) {
                safe = safe.substring(0, 80);
            }
            // 中文/符号会被替换成下划线，追加原始串哈希避免不同模组撞名。
            return safe + "-" + Integer.toHexString(text.hashCode());
        } catch (Throwable ignored) {
            return "vanilla";
        }
    }

    /** 只保留文件名：同一张图在不同机器上的绝对路径不同，不能拿来当 key。 */
    public static String normalizeMapKey(String mapPath) {
        if (mapPath == null) {
            return "";
        }
        String text = mapPath.replace('\\', '/');
        int slash = text.lastIndexOf('/');
        if (slash >= 0) {
            text = text.substring(slash + 1);
        }
        return text.trim();
    }
}
