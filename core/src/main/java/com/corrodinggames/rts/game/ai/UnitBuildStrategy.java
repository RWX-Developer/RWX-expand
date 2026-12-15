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

    /* JADX INFO: renamed from: a */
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
        for (UnitType unitType : UnitTypeEnum.ae) {
            if (canBuildUnit(unitType)) {
                float unitPriority = getUnitPriority(unitType);
                f += unitPriority;
                this.unitPriorities.add(new UnitBuildPriority(this, unitType, unitPriority));
            }
        }
        this.shuffledUnits = new ArrayList(this.unitPriorities);
        this.rwxWeightTick = -1L;
        if (this.unitPriorities.size() == 0) {
            GameEngine.log("AI: rebuildUnitMix: no units in unitMix:" + this.strategyName);
        }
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
            GameEngine.log("AI: getRandomUnitType: no units in unitMix:" + this.strategyName);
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
        if (this.rwxWeightTick != rwxTick || this.rwxWeightSize != rwxN) {
            for (int k = 0; k < rwxN; k++) {
                rwxWeights[k] = rwxWeight((UnitBuildPriority) this.unitPriorities.get(k));
            }
            this.rwxWeightTick = rwxTick;
            this.rwxWeightSize = rwxN;
        }
        float f = 0.0f;
        int i2 = 0;
        for (int k = 0; k < rwxN; k++) {
            UnitBuildPriority unitBuildPriority = (UnitBuildPriority) this.unitPriorities.get(k);
            if (matchesMovementType(unitBuildPriority.unitType, unitMovementType)
                    && (i == -1 || AiEconomy.rwxCreditEquivalent(unitBuildPriority.unitType, 1) <= i)) {
                f += rwxWeights[k];
                i2++;
            }
        }
        if (i2 == 0) {
            return null;
        }
        float fRandomFloatInRange = Utility.randomFloatInRange(0.0f, f);
        float f2 = 0.0f;
        for (int k = 0; k < rwxN; k++) {
            UnitBuildPriority unitBuildPriority2 = (UnitBuildPriority) this.unitPriorities.get(k);
            if (matchesMovementType(unitBuildPriority2.unitType, unitMovementType)
                    && (i == -1 || AiEconomy.rwxCreditEquivalent(unitBuildPriority2.unitType, 1) <= i)) {
                f2 += rwxWeights[k];
                if (f2 > fRandomFloatInRange) {
                    return unitBuildPriority2.unitType;
                }
            }
        }
        GameEngine.log("Did not find getRandomUnit, this should only happen very rarely, name:" + this.strategyName + " unitMix.size:" + this.unitPriorities.size() + " minPrice:" + i + " movementType:" + unitMovementType + " totalUnits:" + i2);
        return ((UnitBuildPriority) this.unitPriorities.get(this.unitPriorities.size() - 1)).unitType;
    }
}
