package io.github.rwx.ai;

import com.corrodinggames.rts.game.PlayerTeam;
import com.corrodinggames.rts.game.ai.AIController;
import com.corrodinggames.rts.game.units.BaseUnit;
import com.corrodinggames.rts.game.units.OrderableUnit;
import com.corrodinggames.rts.game.units.UnitType;
import com.corrodinggames.rts.game.units.actions.AbstractUnitAction;
import com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface;
import com.corrodinggames.rts.game.units.buildings.Projectile;
import com.corrodinggames.rts.game.units.custom.CustomUnitConfig;
import com.corrodinggames.rts.game.units.custom.UnitSpawner;
import com.corrodinggames.rts.game.units.custom.logic.CustomAction;
import com.corrodinggames.rts.game.units.custom.logic.CustomActionDef;
import com.corrodinggames.rts.game.units.custom.logic.actions.SpawnUnitAction;
import com.corrodinggames.rts.gameFramework.GameEngine;
import com.corrodinggames.rts.gameFramework.utility.FastArrayList;
import io.github.rwx.probe.RwxFullProbe;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * RWX 2026-12-20：**每玩家队列完整计入**（AI 专属日志 rwx-ai.log）。
 *
 * <p>之前的问题：
 * <ul>
 *   <li>只在 {@code AIController.updateCoreLogic} 里打，AI 没跑 updateCoreLogic 的玩家（早亡/未激活）整局没有记录；</li>
 *   <li>工厂判定依赖「当前可用产兵动作」，隐藏/条件未满足/队列为空的工厂会漏；</li>
 *   <li>只记了 {@code projectile.unitType}，MCvsMN 自定义单位该字段为 null，全变成 {@code ?}；</li>
 *   <li>一个队列项可能是 {@code produceUnits:独眼巨人*10,反坦独眼巨人*5}（一次刷 15 个）或 {@code spawnUnits}，
 *       之前只取第一个 unitType、按 1 个计数，数量与来源都不对；</li>
 *   <li>只记队列，不记玩家实际持有的单位（含触发器刷出来的），容易把队列当成全部来源。</li>
 * </ul>
 *
 * <p>现在的口径：
 * <ul>
 *   <li>由 GameLogic 每 600 tick 遍历**所有存在的玩家**（AI / 非 AI / 已灭亡都记），输出：
 *       {@code RWX_AI_ROSTER}（该玩家全部存活单位，含刷出来的）、{@code RWX_AI_QUEUE}（汇总）、
 *       {@code RWX_AI_QUEUE_FACTORY} / {@code RWX_AI_QUEUE_BUILDER} / {@code RWX_AI_QUEUE_OTHER}（逐单位明细）；</li>
 *   <li>队列项按「动作名 + 实际产出单位×数量」记录，产出数量按 spawnCount 累加；
 *       不产单位的动作（转换资源/升级等）也按动作名记录，不再出现 {@code ?}；</li>
 *   <li>工厂按**静态动作定义**判定（CustomUnitConfig.rwxActionDefs 里存在产兵 SpawnUnitAction 就算），
 *       不受当前动作可见性/资源影响；建造者按 useAsBuilder 判定；其余带队列的单位单独计入 OTHER，保证不漏。</li>
 * </ul>
 *
 * <p>RWX 2026-12-21 性能修复（实机后期每 600 tick 一次 1~2 秒卡顿的根因）：
 * <ul>
 *   <li>旧实现每个单位/队列项都单独调 {@code RwxFullProbe.out} → {@code GameEngine.log} +
 *       {@code RwxLog.writeToFile}，每行一次 flush + logback 落盘；后期一次 dump 2000~3000 行，
 *       单次耗时 1.3s(tick 2400) → 7.0s(tick 4800) 并随单位数增长。现在整次 dump 先拼进一个
 *       StringBuilder，最后只调一次 {@code RwxFullProbe.out}（单次写盘/单次 flush），日志内容不变；</li>
 *   <li>{@code staticProducedTypes(u)} 旧实现每个单位每次 dump 都重新遍历 CustomUnitConfig.rwxActionDefs
 *       或调 {@code getAvailableActions()}；静态动作定义与单位状态无关，按 UnitType 缓存布尔结果；</li>
 *   <li>队列项原先 describeProjectile + spawnCounts 各解析一次动作，现在一次解析同时拿到描述与产出数量。</li>
 * </ul>
 */
public final class AiQueueAccounting {

    /** 每 600 tick 打一次（与下单校对汇总同频；30000 tick 共 50 次采样，早期灭亡的玩家也能记到）。 */
    private static final long INTERVAL_TICKS = 600L;

    /** UnitType -> 是否静态产兵工厂（动作定义整局不变，按类型缓存）。 */
    private static final IdentityHashMap<UnitType, Boolean> FACTORY_TYPE_CACHE = new IdentityHashMap<UnitType, Boolean>();

    private AiQueueAccounting() {
    }

    public static void dumpIfNeeded(GameEngine ge) {
        if (ge == null) {
            return;
        }
        long now = ge.currentTick;
        if (now <= 0L || now % INTERVAL_TICKS != 0L) {
            return;
        }
        StringBuilder batch = new StringBuilder(32 * 1024);
        try {
            for (int i = 0; i < PlayerTeam.TEAM_NEUTRAL; i++) {
                PlayerTeam team;
                try {
                    team = PlayerTeam.k(i);
                } catch (Throwable ignored) {
                    continue;
                }
                if (team == null) {
                    continue;
                }
                try {
                    dumpTeam(team, now, batch);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        if (batch.length() > 0) {
            // 整次 dump 一次写出：RwxLog 只 flush 一次，logback 只落一次盘。
            RwxFullProbe.out(batch.toString());
        }
    }

    private static void out(StringBuilder batch, String line) {
        batch.append(line).append('\n');
    }

    private static void dumpTeam(PlayerTeam team, long now, StringBuilder batch) {
        String kind = team instanceof AIController ? "AI" : team.getClass().getSimpleName();
        boolean alive = !team.isTeamWipedOut && !team.isTeamDefeated;
        BaseUnit[] all = team.rwxTeamUnits();
        int size = Math.min(team.rwxSnapSize, all == null ? 0 : all.length);

        LinkedHashMap<String, Integer> roster = new LinkedHashMap<String, Integer>();
        int unitCount = 0;
        int queueCapable = 0, factoryCount = 0, builderCount = 0, otherCount = 0;
        int producingEntries = 0, queuedEntries = 0;
        int producingUnits = 0, queuedUnits = 0;
        LinkedHashMap<String, Integer> producingActionCounts = new LinkedHashMap<String, Integer>();
        LinkedHashMap<String, Integer> queuedActionCounts = new LinkedHashMap<String, Integer>();
        LinkedHashMap<String, Integer> producingUnitCounts = new LinkedHashMap<String, Integer>();
        LinkedHashMap<String, Integer> queuedUnitCounts = new LinkedHashMap<String, Integer>();
        ArrayList<String> details = new ArrayList<String>();

        for (int i = 0; i < size; i++) {
            BaseUnit u = all[i];
            if (u == null || u.isDead || !u.isAlive() || u.team != team) {
                continue;
            }
            unitCount++;
            addOne(roster, unitName(u));
            if (!(u instanceof FactoryQueueInterface)) {
                continue;
            }
            queueCapable++;
            FactoryQueueInterface f = (FactoryQueueInterface) u;
            Projectile cur = null;
            try {
                cur = f.dw();
            } catch (Throwable ignored) {
            }
            FastArrayList q = null;
            try {
                q = f.dx();
            } catch (Throwable ignored) {
            }

            ProjInfo curInfo = describeProjectile(u, cur);
            String curDesc = curInfo == null ? null : curInfo.desc;
            LinkedHashMap<String, Integer> curSpawn = curInfo == null ? null : curInfo.spawn;
            LinkedHashMap<String, Integer> queueDescs = new LinkedHashMap<String, Integer>();
            ArrayList<ProjInfo> queueInfos = new ArrayList<ProjInfo>();
            if (q != null && q.size > 0) {
                Object[] arr = q.a();
                for (int qi = 0; qi < q.size && arr != null && qi < arr.length; qi++) {
                    Object o = arr[qi];
                    if (!(o instanceof Projectile)) {
                        continue;
                    }
                    ProjInfo info = describeProjectile(u, (Projectile) o);
                    if (info == null) {
                        continue;
                    }
                    queueInfos.add(info);
                    addOne(queueDescs, info.desc);
                }
            }
            boolean hasQueue = curDesc != null || !queueDescs.isEmpty();

            boolean isBuilder = isBuilderUnit(u);
            boolean isFactory = !isBuilder && isFactoryUnit(u);
            if (!isBuilder && !isFactory && !hasQueue) {
                continue; // CustomUnit 全部实现 FactoryQueueInterface，无产兵/无队列的普通战斗单位不算
            }

            String selfName = unitName(u);
            // 本单位的队列项展开成产出单位数量（按 spawnCount）
            int myQueuedEntries = 0;
            int myQueuedUnits = 0;
            LinkedHashMap<String, Integer> myQueuedUnitCounts = new LinkedHashMap<String, Integer>();
            for (Map.Entry<String, Integer> e : queueDescs.entrySet()) {
                myQueuedEntries += e.getValue() == null ? 0 : e.getValue().intValue();
            }
            // 精确累计每个队列项实际会产出的单位数量（按 spawnCount；一次 produceUnits 可能刷多个）
            for (int qi = 0; qi < queueInfos.size(); qi++) {
                LinkedHashMap<String, Integer> sc = queueInfos.get(qi).spawn;
                if (sc == null || sc.isEmpty()) {
                    continue;
                }
                for (Map.Entry<String, Integer> se : sc.entrySet()) {
                    int c = se.getValue() == null ? 0 : se.getValue().intValue();
                    myQueuedUnits += c;
                    addCount(myQueuedUnitCounts, se.getKey(), c);
                }
            }
            int myProducingUnits = 0;
            if (curSpawn != null) {
                for (Map.Entry<String, Integer> se : curSpawn.entrySet()) {
                    myProducingUnits += se.getValue() == null ? 0 : se.getValue().intValue();
                }
            }

            String bucket;
            if (isBuilder) {
                bucket = "BUILDER";
                builderCount++;
            } else if (isFactory) {
                bucket = "FACTORY";
                factoryCount++;
            } else {
                bucket = "OTHER";
                otherCount++;
            }

            if (curDesc != null) {
                producingEntries++;
                producingUnits += myProducingUnits;
                addOne(producingActionCounts, curDesc);
                if (curSpawn != null) {
                    for (Map.Entry<String, Integer> se : curSpawn.entrySet()) {
                        addCount(producingUnitCounts, se.getKey(), se.getValue() == null ? 0 : se.getValue().intValue());
                    }
                }
            }
            if (!queueDescs.isEmpty()) {
                queuedEntries += myQueuedEntries;
                queuedUnits += myQueuedUnits;
                for (Map.Entry<String, Integer> e : queueDescs.entrySet()) {
                    addCount(queuedActionCounts, e.getKey(), e.getValue() == null ? 0 : e.getValue().intValue());
                }
                for (Map.Entry<String, Integer> se : myQueuedUnitCounts.entrySet()) {
                    addCount(queuedUnitCounts, se.getKey(), se.getValue() == null ? 0 : se.getValue().intValue());
                }
            }

            details.add("RWX_AI_QUEUE_" + bucket + " team=" + team.teamId + " tick=" + now
                    + (isBuilder ? " builder=" : " factory=") + selfName
                    + " producing=[" + (curDesc == null ? "-" : curDesc) + "]"
                    + " queuedEntries=" + myQueuedEntries
                    + " queuedUnits=" + myQueuedUnits
                    + " queued=[" + joinCounts(queueDescs) + "]"
                    + " queuedUnitMix=[" + joinCounts(myQueuedUnitCounts) + "]");
        }

        out(batch, "RWX_AI_ROSTER team=" + team.teamId + " tick=" + now + " kind=" + kind
                + " alive=" + alive + " units=" + unitCount
                + " [" + joinCounts(roster) + "]");
        out(batch, "RWX_AI_QUEUE team=" + team.teamId + " tick=" + now + " kind=" + kind
                + " alive=" + alive
                + " units=" + unitCount + " queueCapable=" + queueCapable
                + " factories=" + factoryCount + " builders=" + builderCount + " other=" + otherCount
                + " producingEntries=" + producingEntries + " producingUnits=" + producingUnits
                + " queuedEntries=" + queuedEntries + " queuedUnits=" + queuedUnits
                + " producingActions=[" + joinCounts(producingActionCounts) + "]"
                + " queuedActions=[" + joinCounts(queuedActionCounts) + "]"
                + " producingUnitMix=[" + joinCounts(producingUnitCounts) + "]"
                + " queuedUnitMix=[" + joinCounts(queuedUnitCounts) + "]");
        for (int di = 0; di < details.size(); di++) {
            out(batch, details.get(di));
        }
    }

    /** 一个队列项的描述与产出数量（一次解析动作同时拿到两者，避免重复 validateActionId / 遍历逻辑动作）。 */
    private static final class ProjInfo {
        final String desc;
        final LinkedHashMap<String, Integer> spawn;

        ProjInfo(String desc, LinkedHashMap<String, Integer> spawn) {
            this.desc = desc;
            this.spawn = spawn;
        }
    }

    /** 队列项描述：@动作名[actionId]=>产出单位x数量；不产单位的动作只写动作名；动作查不到才写 ?actionId。 */
    private static ProjInfo describeProjectile(BaseUnit owner, Projectile p) {
        if (p == null) {
            return null;
        }
        AbstractUnitAction a = resolveAction(owner, p);
        if (a != null) {
            String name = actionName(owner, a);
            LinkedHashMap<String, Integer> spawn = actionSpawnCounts(a);
            return new ProjInfo("@" + name + (spawn.isEmpty() ? "" : "=>{" + joinCounts(spawn) + "}"), spawn);
        }
        if (p.unitType != null) {
            LinkedHashMap<String, Integer> out = new LinkedHashMap<String, Integer>();
            out.put(p.unitType.getUnitTypeDescriptionShort(), Integer.valueOf(1));
            return new ProjInfo(p.unitType.getUnitTypeDescriptionShort() + "x1", out);
        }
        String id = "null";
        try {
            if (p.j != null) {
                id = p.j.getId();
            }
        } catch (Throwable ignored) {
        }
        return new ProjInfo("?" + id, new LinkedHashMap<String, Integer>());
    }

    private static AbstractUnitAction resolveAction(BaseUnit owner, Projectile p) {
        if (owner == null || p == null || p.j == null) {
            return null;
        }
        try {
            return owner.validateActionId(p.j);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String actionName(BaseUnit owner, AbstractUnitAction a) {
        String name = null;
        String id = null;
        try {
            name = a.getDisplayName(owner);
        } catch (Throwable ignored) {
        }
        try {
            id = a.getActionIdString();
        } catch (Throwable ignored) {
        }
        if (name == null || name.length() == 0) {
            name = id;
        }
        if (name == null || name.length() == 0) {
            return "?";
        }
        if (id != null && id.length() > 0 && !name.equals(id)) {
            return name + "[" + id + "]";
        }
        return name;
    }

    /** 一个动作实际产出的单位与数量：CustomAction 读 produceUnits + spawnUnits；其它动作读 unitType/attached。 */
    private static LinkedHashMap<String, Integer> actionSpawnCounts(AbstractUnitAction a) {
        LinkedHashMap<String, Integer> out = new LinkedHashMap<String, Integer>();
        if (a == null) {
            return out;
        }
        if (a instanceof CustomAction) {
            try {
                CustomActionDef def = ((CustomAction) a).actionDef;
                if (def != null && def.logicActions != null) {
                    Object[] la = def.logicActions.a();
                    int ln = def.logicActions.size();
                    for (int li = 0; li < ln && la != null && li < la.length; li++) {
                        Object lo = la[li];
                        if (!(lo instanceof SpawnUnitAction)) {
                            continue;
                        }
                        SpawnUnitAction sua = (SpawnUnitAction) lo;
                        addSpawner(out, sua.produceUnits);
                        addSpawner(out, sua.spawnUnits);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (out.isEmpty()) {
            UnitType t = null;
            try {
                t = a.getUnitType();
                if (t == null) {
                    t = a.getAttachedUnitType();
                }
            } catch (Throwable ignored) {
            }
            if (t != null) {
                out.put(t.getUnitTypeDescriptionShort(), Integer.valueOf(1));
            }
        }
        return out;
    }

    private static void addSpawner(LinkedHashMap<String, Integer> out, UnitSpawner sp) {
        if (sp == null) {
            return;
        }
        try {
            LinkedHashMap<String, Integer> c = sp.rwxSpawnedUnitCounts();
            for (Map.Entry<String, Integer> e : c.entrySet()) {
                addCount(out, e.getKey(), e.getValue() == null ? 0 : e.getValue().intValue());
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * 工厂静态判定：不看当前是否可用/可见，只看定义里有没有产兵动作（CustomAction 的 produceUnits/spawnUnits）。
     * 按 UnitType 缓存：动作定义整局不变，旧实现每单位每次 dump 都重算，后期（上千单位 × 每 600 tick）很贵。
     */
    private static boolean isFactoryUnit(BaseUnit u) {
        if (u == null) {
            return false;
        }
        UnitType ut = null;
        try {
            ut = u.r();
        } catch (Throwable ignored) {
        }
        if (ut == null) {
            return false;
        }
        Boolean cached;
        synchronized (FACTORY_TYPE_CACHE) {
            cached = FACTORY_TYPE_CACHE.get(ut);
        }
        if (cached != null) {
            return cached.booleanValue();
        }
        boolean result = computeIsFactory(u, ut);
        synchronized (FACTORY_TYPE_CACHE) {
            FACTORY_TYPE_CACHE.put(ut, Boolean.valueOf(result));
        }
        return result;
    }

    private static boolean computeIsFactory(BaseUnit u, UnitType ut) {
        if (ut instanceof CustomUnitConfig) {
            try {
                for (CustomActionDef def : ((CustomUnitConfig) ut).rwxActionDefs()) {
                    if (def == null || def.logicActions == null) {
                        continue;
                    }
                    Object[] la = def.logicActions.a();
                    int ln = def.logicActions.size();
                    for (int li = 0; li < ln && la != null && li < la.length; li++) {
                        Object lo = la[li];
                        if (!(lo instanceof SpawnUnitAction)) {
                            continue;
                        }
                        SpawnUnitAction sua = (SpawnUnitAction) lo;
                        if (spawnerHasTypes(sua.produceUnits) || spawnerHasTypes(sua.spawnUnits)) {
                            return true;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            return false;
        }
        // 内置单位：读可用动作里的产兵动作（内置单位没有自定义隐藏动作）
        try {
            ArrayList<AbstractUnitAction> actions = u.getAvailableActions();
            if (actions != null) {
                for (int i = 0; i < actions.size(); i++) {
                    AbstractUnitAction a = actions.get(i);
                    if (a == null) {
                        continue;
                    }
                    UnitType t = a.getUnitType();
                    if (t == null) {
                        t = a.getAttachedUnitType();
                    }
                    if (t != null && !t.isBuildingUnit()) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean spawnerHasTypes(UnitSpawner sp) {
        if (sp == null) {
            return false;
        }
        try {
            ArrayList<UnitType> ts = sp.rwxSpawnedUnitTypes();
            if (ts != null) {
                for (int i = 0; i < ts.size(); i++) {
                    if (ts.get(i) != null) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean isBuilderUnit(BaseUnit u) {
        if (!(u instanceof OrderableUnit)) {
            return false;
        }
        try {
            UnitType t = u.r();
            if (t == null || !t.m()) {
                return false;
            }
            if (t instanceof CustomUnitConfig && ((CustomUnitConfig) t).disableUse) {
                return false;
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String unitName(BaseUnit u) {
        try {
            UnitType t = u.r();
            if (t != null) {
                return t.getUnitTypeDescriptionShort();
            }
        } catch (Throwable ignored) {
        }
        return "?unit";
    }

    private static void addOne(LinkedHashMap<String, Integer> map, String key) {
        if (key == null) {
            key = "?";
        }
        Integer old = map.get(key);
        map.put(key, Integer.valueOf(old == null ? 1 : old.intValue() + 1));
    }

    private static void addCount(LinkedHashMap<String, Integer> map, String key, int delta) {
        if (delta <= 0) {
            return;
        }
        if (key == null) {
            key = "?";
        }
        Integer old = map.get(key);
        map.put(key, Integer.valueOf(old == null ? delta : old.intValue() + delta));
    }

    private static String joinCounts(LinkedHashMap<String, Integer> counts) {
        if (counts == null || counts.isEmpty()) {
            return "";
        }
        int total = 0;
        for (Integer v : counts.values()) {
            total += v == null ? 0 : v.intValue();
        }
        StringBuilder sb = new StringBuilder();
        int n = 0, shown = 0;
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (n > 0) {
                sb.append(',');
            }
            sb.append(e.getKey()).append('x').append(e.getValue());
            shown += e.getValue() == null ? 0 : e.getValue().intValue();
            if (++n >= 20) {
                if (total > shown) {
                    sb.append(",...(+").append(total - shown).append(")");
                }
                break;
            }
        }
        return sb.toString();
    }
}
