package com.corrodinggames.rts.game.ai;

import com.corrodinggames.rts.game.units.UnitMovementType;
import com.corrodinggames.rts.game.units.UnitType;
import com.corrodinggames.rts.game.units.UnitTypeEnum;
import com.corrodinggames.rts.gameFramework.GameEngine;
import com.corrodinggames.rts.gameFramework.Utility;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;

/* JADX INFO: renamed from: com.corrodinggames.rts.game.a.d */
/* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/game/a/d.class */
public abstract class UnitBuildStrategy {

    /* JADX INFO: renamed from: b */
    String strategyName;

    /* JADX INFO: renamed from: c */
    public ArrayList<UnitBuildPriority> unitPriorities = new ArrayList();

    /* JADX INFO: renamed from: a */
    private ArrayList shuffledUnits = new ArrayList();

    /* JADX INFO: renamed from: d */
    final /* synthetic */ AIController aiController;

    // RWX：造价/权重现在永远生效。旧版默认关闭的 RWX_AI_ECONOMY 开关是"AI 不看自定义资源"
    // 的直接来源；保留成 RwxFlags 已无意义，需要回退时请用 RWX_AI_LEGACY 整体回退旧打分。
    /** 单个候选单位的实际抽取权重：基础优先级 × 全资源造价系数。 */
    private float rwxWeight(UnitBuildPriority unitBuildPriority) {
        GameEngine ge = GameEngine.getInstance();
        if (ge == null) {
            return unitBuildPriority.priority;
        }
        return unitBuildPriority.priority
            * AiEconomy.rwxPriorityMultiplier(this.aiController, unitBuildPriority.unitType, 1, null, ge.currentTick);
    }

    // RWX：同 tick 内重复调用 getRandomUnitTypeWithPrice 时复用上一轮算好的权重数组。
    // 原来每次调用要遍历两遍 unitPriorities、每项调一次 rwxPriorityMultiplier
    // （内部 evaluate + snapshot 加锁 + 经验库查询），12 连发 tryBuildCombatUnits 会重复几十倍。
    // 权重只取决于 (队伍, 兵种, tick) —— 同 tick 结果一致，跨 tick 自动重算。
    private float[] rwxWeightCache = new float[0];
    private long rwxWeightTick = -1L;
    private int rwxWeightSize = -1;
    // RWX：价格等价也按 tick 缓存。getRandomUnitTypeWithPrice 两遍循环各调一次
    // rwxCreditEquivalent（内部 type.d(1) + 遍历全部自定义资源），而 12 连发 +
    // 每次 addRandomUnitTypesForBuild 抽 2~4 个兵种会重复几十上百次。
    // 价格只取决于 (兵种, queue=1)，同 tick 结果一致，缓存不改变任何抽取结果。
    private int[] rwxCreditCache = new int[0];

    // RWX 2026-12-22 抽单位加速：getRandomUnitTypeWithPrice 原本把同一套「过滤+权重」算两遍
    // （第一遍求权重和、第二遍随机落点）。这里把第一遍的有效候选索引+权重存进复用数组，
    // 第二遍只遍历数组累加，不再重复调用 matchesMovementType/rwxOwnFactoryAvailableNow/
    // rwxFactoryQueuedUnitCount/rwxCooldownDiv。同一函数同 tick 内这些值不变 ⇒ 结果逐位一致。
    private int[] rwxCandIdx = new int[0];
    private float[] rwxCandWeight = new float[0];
    /** RWX：抽签等价自检（-Draw.aiDrawVerify=1），默认关；0 mismatch 证明两遍合一结果一致。 */
    private static final boolean RWX_AI_DRAW_VERIFY = io.github.rwx.probe.RwxFlags.isOn(
            "RWX_AI_DRAW_VERIFY", "rwx.aiDrawVerify");
    private static int rwxDrawMismatch = 0;

    /* JADX INFO: renamed from: a */
    /** RWX：海军池候选必须「本队某工厂能产」（-Drwx.navalProducible=false 关）。 */
    private static final boolean RWX_NAVAL_PRODUCIBLE = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_NAVAL_PRODUCIBLE", "rwx.navalProducible", true);

    /** RWX：同一单位在工厂队列里最多排几个（防低价值单位堵死产能；0 = 不限制）。 */
    private static final int RWX_MAX_QUEUED_UNIT = io.github.rwx.probe.RwxFlags.getInt(
            "RWX_AI_MAX_QUEUED_UNIT", "rwx.maxQueuedUnit", 0, 0, 50);
    /** RWX：队列衰减强度——权重 × 1/(1 + q * decoy)。0 = 不衰减。 */
    private static final float RWX_QUEUE_DECAY = (float) io.github.rwx.probe.RwxFlags.getInt(
            "RWX_AI_QUEUE_DECAY_PCT", "rwx.queueDecayPct", 25, 0, 300) / 100.0f;

    /** RWX：建造冷却——某单位刚被成功建造过（< 该 tick 数）时，抽取权重 ÷ RWX_BUILD_COOLDOWN_DIV。 */
    private static final int RWX_BUILD_COOLDOWN_TICKS = io.github.rwx.probe.RwxFlags.getInt(
            "RWX_AI_BUILD_COOLDOWN_TICKS", "rwx.buildCooldownTicks", 300, 0, 5000);
    private static final float RWX_BUILD_COOLDOWN_DIV = (float) io.github.rwx.probe.RwxFlags.getInt(
            "RWX_AI_BUILD_COOLDOWN_DIV", "rwx.buildCooldownDiv", 4, 1, 50);

    /** RWX：冷却衰减系数（1 = 无冷却；>1 = 该单位刚造过，权重被除）。 */
    private float rwxCooldownDiv(boolean rwxPool, UnitType type) {
        if (!rwxPool || RWX_BUILD_COOLDOWN_TICKS <= 0 || RWX_BUILD_COOLDOWN_DIV <= 1.0f) {
            return 1.0f;
        }
        try {
            if (this.aiController.rwxTicksSinceBuilt(type) < RWX_BUILD_COOLDOWN_TICKS) {
                return RWX_BUILD_COOLDOWN_DIV;
            }
        } catch (Throwable ignored) {
        }
        return 1.0f;
    }

    public abstract boolean canBuildUnit(UnitType unitType);

    public UnitBuildStrategy(AIController aIController, String str) {
        this.aiController = aIController;
        this.strategyName = str;
        aIController.debugMessages.add(this);
    }

    /* JADX INFO: renamed from: b */
    public boolean hasUnitPriority(UnitType unitType) {
        Iterator it = this.unitPriorities.iterator();
        while (it.hasNext()) {
            if (((UnitBuildPriority) it.next()).unitType == unitType) {
                return true;
            }
        }
        return false;
    }

    /* JADX INFO: renamed from: c */
    public float getUnitPriority(UnitType unitType) {
        return 10.0f;
    }

    /* JADX INFO: renamed from: a */
    public ArrayList getShuffledUnits() {
        Collections.shuffle(this.shuffledUnits);
        return this.shuffledUnits;
    }

    /* JADX INFO: renamed from: b */
    public void rebuildUnitMix() {
        this.unitPriorities = new ArrayList();
        float f = 0.0f;
        // RWX 2026-12-20：**单位池不再遍历注册表（UnitTypeEnum.ae）**，直接遍历「本队工厂可产」
        // （AIController.rwxFactoryBuildableUnits —— 工厂 getAvailableActions() 的产出单位）。
        // 原版工厂产原版单位、模组工厂产模组单位，由工厂自身 action 表决定；有相应工厂才进池。
        // canBuildUnit 仍用于「策略池分类」（land/hover/air/water/builder/extractor…）。
        // RWX 2026-12-20 追加：**建筑类策略池（buildingUnits/buildingFactories/extractorUnits…）**
        // 候选来自「本队建造者能造的建筑」（rwxBuilderBuildableUnits），与工厂池（单位）并列，
        // 由各 strategy 的 canBuildUnit 自己筛（建筑类 canBuildUnit 检查 isBuildingUnit()）。
        java.util.ArrayList<UnitType> rwxPool = new java.util.ArrayList<UnitType>();
        try {
            rwxPool.addAll(this.aiController.rwxFactoryBuildableUnits());
        } catch (Throwable ignored) {
        }
        try {
            java.util.ArrayList<UnitType> rwxBld = this.aiController.rwxBuilderBuildableUnits();
            if (rwxBld != null) {
                for (int bi = 0; bi < rwxBld.size(); bi++) {
                    UnitType bt = rwxBld.get(bi);
                    if (bt != null && !rwxPool.contains(bt)) {
                        rwxPool.add(bt);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        for (int ri = 0; ri < rwxPool.size(); ri++) {
            UnitType unitType = rwxPool.get(ri);
            if (unitType != null && canBuildUnit(unitType)) {
                float unitPriority = getUnitPriority(unitType);
                f += unitPriority;
                this.unitPriorities.add(new UnitBuildPriority(this, unitType, unitPriority));
            }
        }
        this.shuffledUnits = new ArrayList(this.unitPriorities);
        this.rwxWeightTick = -1L;
    }

    /* JADX INFO: renamed from: c */
    public UnitType getRandomUnitType() {
        return getRandomUnitTypeWithPrice((UnitMovementType) null, -1);
    }

    /* JADX INFO: renamed from: a */
    public UnitType getRandomUnitTypeByMovement(UnitMovementType unitMovementType) {
        return getRandomUnitTypeWithPrice(unitMovementType, -1);
    }

    /* JADX INFO: renamed from: a */
    public boolean matchesMovementType(UnitType unitType, UnitMovementType unitMovementType) {
        if (unitMovementType == null) {
            return true;
        }
        UnitMovementType unitMovementTypeO = unitType.o();
        if (unitMovementTypeO == UnitMovementType.OVER_CLIFF) {
            unitMovementTypeO = UnitMovementType.LAND;
        }
        if (unitMovementTypeO == UnitMovementType.OVER_CLIFF_WATER) {
            unitMovementTypeO = UnitMovementType.HOVER;
        }
        if (unitMovementTypeO == unitMovementType) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: a */
    public UnitType getRandomUnitTypeWithPrice(UnitMovementType unitMovementType, int i) {
        if (this.unitPriorities.size() == 0) {
            // RWX 2026-12-20：池空是**正常**的——单位池来自工厂可产（有对应工厂才有该池的单位）；
            // 没有空军工厂 → attackingUnitsAir 池空。不再打 log 刷屏。
            return null;
        }
        int rwxN = this.unitPriorities.size();
        GameEngine rwxGe = GameEngine.getInstance();
        long rwxTick = rwxGe == null ? -1L : rwxGe.currentTick;
        float[] rwxWeights = this.rwxWeightCache;
        if (rwxWeights.length < rwxN) {
            rwxWeights = new float[rwxN + 4];
            this.rwxWeightCache = rwxWeights;
            this.rwxWeightTick = -1L;
        }
        int[] rwxCredits = this.rwxCreditCache;
        if (rwxCredits.length < rwxN) {
            rwxCredits = new int[rwxN + 4];
            this.rwxCreditCache = rwxCredits;
        }
        if (this.rwxWeightTick != rwxTick || this.rwxWeightSize != rwxN) {
            for (int k = 0; k < rwxN; k++) {
                UnitBuildPriority rwxP = (UnitBuildPriority) this.unitPriorities.get(k);
                // unitPriorities 本身已只含「本队工厂可产」（rebuildUnitMix 遍历工厂池），
                // 这里不再需要「非工厂可产 → 权重 0」的二次过滤。
                rwxWeights[k] = rwxWeight(rwxP);
                rwxCredits[k] = AiEconomy.rwxCreditEquivalent(rwxP.unitType, 1);
            }
            this.rwxWeightTick = rwxTick;
            this.rwxWeightSize = rwxN;
        }
        // RWX 2026-12-19：**单位池只由自己已有的工厂提供**（RwxFactoryBuildableUnits，
        // 严格 u.team == this：**友军不算**）。候选 = unitPriorities ∩ 本队工厂可产。
        // 参考 unit-counter-mod：可生产单位来自工厂 getAvailableActions() 的
        // CustomAction → SpawnUnitAction.spawnQueue。
        // 采集者池（extractorUnitBuildStrategy）保持原行为（它另有 hasBuilderFor 校验）。
        // 过滤后 0 候选 → 返回 null（没有工厂能造就不抽，不再回退到全表）。
        boolean rwxPool = RWX_NAVAL_PRODUCIBLE
                && this != this.aiController.extractorUnitBuildStrategy;
        // RWX 2026-12-23：建造者锁——锁定时建造者类型权重为 0，抽签直接跳过。
        boolean rwxBuilderLocked = this.aiController.rwxIsBuilderLocked(rwxTick);
        // RWX 2026-12-19：防低价值单位堵死产能——同一单位在工厂队列里已有 q 个时：
        //   权重 × 1/(1+q)；q >= RWX_MAX_QUEUED_UNIT 直接跳过（不再抽它）。
        // 实测：长枪级/出发级 权重 2.5 被抽 900+ 次，把 船坞 队列塞满，高价值单位挤不进。
        // RWX 2026-12-20：取消「给忙工厂排队」后，空闲工厂时隙更宝贵 → 加**冷却衰减**：
        // 某单位刚被成功建造过（< RWX_BUILD_COOLDOWN_TICKS），抽取权重 ÷ RWX_BUILD_COOLDOWN_DIV，
        // 让出时隙给别的单位（尤其高价值）。
        // RWX 2026-12-20：**排除 isBuilder（useAsBuilder=true，unitType.m()）**——建造者不计入战斗/单位决策池
        // （它们是「建造工具」，不是被造的单位；由 buildBuilding 的 builder 逻辑使用）。
        // 实测：建造者曾被时间加权推高到 3.525 → 后期抽签疯狂抽到建造者「只出建造者」。
        float f = 0.0f;
        int i2 = 0;
        // RWX 2026-12-22：第一遍收集有效候选与权重（原逻辑逐字保留），第二遍只遍历该数组。
        if (this.rwxCandIdx.length < rwxN) {
            this.rwxCandIdx = new int[rwxN + 4];
            this.rwxCandWeight = new float[rwxN + 4];
        }
        for (int k = 0; k < rwxN; k++) {
            UnitBuildPriority unitBuildPriority = (UnitBuildPriority) this.unitPriorities.get(k);
            if (rwxPool && AIController.isBuilderType(unitBuildPriority.unitType)) {
                continue;
            }
            if (rwxBuilderLocked && AIController.isBuilderType(unitBuildPriority.unitType)) {
                continue;
            }
            if (matchesMovementType(unitBuildPriority.unitType, unitMovementType)
                    && (i == -1 || rwxCredits[k] <= i)
                    && (!rwxPool || this.aiController.rwxOwnFactoryAvailableNow(unitBuildPriority.unitType))) {
                int q = rwxPool ? this.aiController.rwxFactoryQueuedUnitCount(unitBuildPriority.unitType) : 0;
                if (rwxPool && RWX_MAX_QUEUED_UNIT > 0 && q >= RWX_MAX_QUEUED_UNIT) {
                    continue;
                }
                float rwxW = rwxWeights[k] / ((1.0f + q * RWX_QUEUE_DECAY) * rwxCooldownDiv(rwxPool, unitBuildPriority.unitType));
                this.rwxCandIdx[i2] = k;
                this.rwxCandWeight[i2] = rwxW;
                f += rwxW;
                i2++;
            }
        }
        if (i2 == 0) {
            return null;
        }
        float fRandomFloatInRange = Utility.randomFloatInRange(0.0f, f);
        float f2 = 0.0f;
        UnitType rwxNewPick = null;
        for (int c = 0; c < i2; c++) {
            f2 += this.rwxCandWeight[c];
            if (f2 > fRandomFloatInRange) {
                rwxNewPick = ((UnitBuildPriority) this.unitPriorities.get(this.rwxCandIdx[c])).unitType;
                break;
            }
        }
        if (RWX_AI_DRAW_VERIFY) {
            // RWX：用旧的两遍逻辑重算（复用同一个随机数，不额外消耗 RNG），对比新结果。
            float rwxOldSum = 0.0f;
            UnitType rwxOldPick = null;
            for (int k = 0; k < rwxN && rwxOldPick == null; k++) {
                UnitBuildPriority p = (UnitBuildPriority) this.unitPriorities.get(k);
                if (rwxPool && AIController.isBuilderType(p.unitType)) continue;
                if (rwxBuilderLocked && AIController.isBuilderType(p.unitType)) continue;
                if (matchesMovementType(p.unitType, unitMovementType)
                        && (i == -1 || rwxCredits[k] <= i)
                        && (!rwxPool || this.aiController.rwxOwnFactoryAvailableNow(p.unitType))) {
                    int q = rwxPool ? this.aiController.rwxFactoryQueuedUnitCount(p.unitType) : 0;
                    if (rwxPool && RWX_MAX_QUEUED_UNIT > 0 && q >= RWX_MAX_QUEUED_UNIT) continue;
                    rwxOldSum += rwxWeights[k] / ((1.0f + q * RWX_QUEUE_DECAY) * rwxCooldownDiv(rwxPool, p.unitType));
                    if (rwxOldSum > fRandomFloatInRange) {
                        rwxOldPick = p.unitType;
                    }
                }
            }
            if (rwxOldPick != rwxNewPick && rwxDrawMismatch < 20) {
                rwxDrawMismatch++;
                GameEngine.log("RWX_DRAW_MISMATCH strat=" + strategyName + " new=" + rwxNewPick + " old=" + rwxOldPick);
            }
        }
        if (rwxNewPick != null) {
            return rwxNewPick;
        }
        // 走到这里说明浮点误差/边界——返回 null（不能随便返回 get(size-1)，那可能不是空闲工厂能产的）
        if (rwxPool) {
            return null;
        }
        GameEngine.log("Did not find getRandomUnit, this should only happen very rarely, name:" + this.strategyName + " unitMix.size:" + this.unitPriorities.size() + " minPrice:" + i + " movementType:" + unitMovementType + " totalUnits:" + i2);
        return ((UnitBuildPriority) this.unitPriorities.get(this.unitPriorities.size() - 1)).unitType;
    }
}
