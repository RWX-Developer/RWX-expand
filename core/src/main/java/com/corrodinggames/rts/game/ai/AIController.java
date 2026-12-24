package com.corrodinggames.rts.game.ai;

import com.corrodinggames.rts.game.PlayerTeam;
import com.corrodinggames.rts.game.ai.behaviors.AIBehavior;
import com.corrodinggames.rts.game.ai.behaviors.AIBehaviorType;
import com.corrodinggames.rts.game.units.*;
import com.corrodinggames.rts.game.units.actions.AbstractUnitAction;
import com.corrodinggames.rts.game.units.actions.ActionId;
import com.corrodinggames.rts.game.units.actions.ActionType;
import com.corrodinggames.rts.game.units.actions.PopupQueueAction;
import com.corrodinggames.rts.game.units.air.AmphibiousJet;
import com.corrodinggames.rts.game.units.buildings.*;
import com.corrodinggames.rts.game.units.custom.CustomUnitConfig;
import com.corrodinggames.rts.game.units.custom.logic.BuildType;
import com.corrodinggames.rts.game.units.custom.logic.CustomAction;
import com.corrodinggames.rts.game.units.custom.logic.CustomActionDef;
import com.corrodinggames.rts.game.units.custom.logicBooleans.VariableScope;
import com.corrodinggames.rts.game.units.custom.price.UnitPrice;
import com.corrodinggames.rts.game.units.sea.AttackSubmarine;
import com.corrodinggames.rts.gameFramework.Command;
import com.corrodinggames.rts.gameFramework.GameEngine;
import com.corrodinggames.rts.gameFramework.Utility;
import com.corrodinggames.rts.gameFramework.network.GameInputStream;
import com.corrodinggames.rts.gameFramework.network.GameOutputStream;
import com.corrodinggames.rts.gameFramework.utility.FastArrayList;
import com.corrodinggames.rts.gameFramework.utility.GameViewUtils;
import com.corrodinggames.rts.gameFramework.utility.SlickToAndroidKeycodes;
import com.corrodinggames.rts.gameFramework.utility.UnitList;
import io.github.rwx.geometry.Point;
import io.github.rwx.geometry.PointF;
import io.github.rwx.render.canvas.ArgbColor;
import io.github.rwx.render.canvas.Paint;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;

/* JADX INFO: renamed from: com.corrodinggames.rts.game.a.a */
/* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/game/a/a.class */
public final class AIController extends PlayerTeam {

    /* JADX INFO: renamed from: as */
    public static boolean unitCountsUpdated;

    /* JADX INFO: renamed from: at */
    int PATHFINDING_OVERLOAD_THRESHOLD = 3000;

    /* JADX INFO: renamed from: au */
    int mapWidth;

    /* JADX INFO: renamed from: av */
    int mapHeight;

    /* JADX INFO: renamed from: aw */
    int mapSeed;

    /* JADX INFO: renamed from: ax */
    int baseCount;

    /* JADX INFO: renamed from: ay */
    int advancedBaseCount;

    /* JADX INFO: renamed from: az */
    int attackGroupCount;

    /* JADX INFO: renamed from: aA */
    int landAttackGroupCount;

    /* JADX INFO: renamed from: aB */
    int airAttackGroupCount;

    /* JADX INFO: renamed from: aC */
    int builderGroupCount;

    /* JADX INFO: renamed from: aD */
    int waterBuilderGroupCount;

    /* JADX INFO: renamed from: aE */
    int totalBuilderUnits;

    /* JADX INFO: renamed from: aF */
    int transporterGroupCount;

    /* JADX INFO: renamed from: aG */
    int activeTransporterGroupCount;

    /* JADX INFO: renamed from: aH */
    int constructingBaseCount;

    /* JADX INFO: renamed from: aI */
    public int nextStrategyId;

    /* JADX INFO: renamed from: aJ */
    int aiFlags;

    /* JADX INFO: renamed from: aK */
    boolean aiEnabled;

    /* JADX INFO: renamed from: aL */
    float attackTimerEasy;

    /* JADX INFO: renamed from: aM */
    float attackTimerNormal;

    /* JADX INFO: renamed from: aN */
    float attackTimerHard;

    /* JADX INFO: renamed from: aO */
    float attackTimerInsane;

    /* JADX INFO: renamed from: aP */
    float resourceMultiplierEasy;

    /* JADX INFO: renamed from: aQ */
    float resourceMultiplierNormal;

    /* JADX INFO: renamed from: aR */
    float resourceMultiplierHard;

    /* JADX INFO: renamed from: aS */
    float resourceMultiplierInsane;

    /* JADX INFO: renamed from: aT */
    float globalTimer;

    /* JADX INFO: renamed from: aU */
    float attackTimersUpdateCounter;

    /* JADX INFO: renamed from: aV */
    int pathfindingUpdateTimer;

    /* JADX INFO: renamed from: aW */
    float attackRangeMultiplier;

    /* JADX INFO: renamed from: aX */
    public boolean canBuild;

    /* JADX INFO: renamed from: aY */
    public boolean isAggressive;

    /* JADX INFO: renamed from: aZ */
    public boolean enableScouting;

    /* JADX INFO: renamed from: ba */
    int unitProductionTimer;

    /* JADX INFO: renamed from: bb */
    int unitCount;

    /* JADX INFO: renamed from: bc */
    int buildingCount;

    /* JADX INFO: renamed from: bd */
    boolean enableNaval;

    // RWX 2026-12-23：建造者锁——本方建造者数超过本方全部存活单位数的 1/4（默认）时，
    // 建造者类型的建造/出兵权重降为 0。开关 -Drwx.builderLock=false，分母 -Drwx.builderLockDen=N。
    public static final boolean RWX_AI_BUILDER_LOCK = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_BUILDER_LOCK", "rwx.builderLock", true);
    public static final int RWX_AI_BUILDER_LOCK_DEN = io.github.rwx.probe.RwxFlags.getInt(
            "RWX_AI_BUILDER_LOCK_DEN", "rwx.builderLockDen", 4, 1, 100);
    // RWX 2026-12-23：建造者时间降权常量与纯曲线见 io.github.rwx.ai.BuilderTimeDecay。
    private long rwxBuilderLockTick = -1L;
    private boolean rwxBuilderLocked = false;
    private int rwxBuilderLockBuilders = 0;
    private int rwxBuilderLockTotal = 0;
    private long rwxBuilderLockLogTick = -1L;
    private long rwxBuilderLockLogBucket = -1L;
    private boolean rwxBuilderLockLoggedState = false;

    /* JADX INFO: renamed from: be */
    boolean enableAirForce;

    /* JADX INFO: renamed from: bf */
    boolean enableExperimentalUnits;

    /* JADX INFO: renamed from: bg */
    DamageZone avoidDamageZone;

    /* JADX INFO: renamed from: bh */
    boolean isReadyForAttack;

    /* JADX INFO: renamed from: bi */
    boolean hasSufficientUnitsForAttack;

    /* JADX INFO: renamed from: bj */
    boolean isWaitingForBetterAttackTiming;

    /* JADX INFO: renamed from: bk */
    boolean isAttackAllowed;

    /* JADX INFO: renamed from: bl */
    int attackCooldownTimer;

    /* JADX INFO: renamed from: bm */
    ConcurrentLinkedQueue<AIStrategyNode> strategyNodes;

    /* JADX INFO: renamed from: bn */
    ArrayList<AIStrategyNode> activeStrategies;

    /* JADX INFO: renamed from: bo */
    PointF debugPoint;

    /* JADX INFO: renamed from: bp */
    Paint debugPaint;

    /* JADX INFO: renamed from: bq */
    ArrayList debugMessages;

    /* JADX INFO: renamed from: br */
    UnitBuildStrategy builderUnitBuildStrategy;

    /* JADX INFO: renamed from: bs */
    UnitBuildStrategy landUnitBuildStrategy;

    /* JADX INFO: renamed from: bt */
    UnitBuildStrategy airUnitBuildStrategy;

    /* JADX INFO: renamed from: bu */
    UnitBuildStrategy seaUnitBuildStrategy;

    /* JADX INFO: renamed from: bv */
    UnitBuildStrategy experimentalUnitBuildStrategy;

    /* JADX INFO: renamed from: bw */
    UnitBuildStrategy antiNukeUnitBuildStrategy;

    /* JADX INFO: renamed from: bx */
    UnitBuildStrategy baseDefenseUnitBuildStrategy;

    /* JADX INFO: renamed from: by */
    UnitBuildStrategy scoutUnitBuildStrategy;

    /* JADX INFO: renamed from: bz */
    UnitBuildStrategy fabricatorUnitBuildStrategy;

    /* JADX INFO: renamed from: bA */
    UnitBuildStrategy extractorUnitBuildStrategy;

    /* JADX INFO: renamed from: bB */
    UnitBuildStrategy landFactoryUnitBuildStrategy;

    /* JADX INFO: renamed from: bC */
    UnitBuildStrategy airFactoryUnitBuildStrategy;

    /* JADX INFO: renamed from: bD */
    UnitBuildStrategy seaFactoryUnitBuildStrategy;

    /* JADX INFO: renamed from: bE */
    public BuildPreferenceCache buildPreferenceCache;

    /* JADX INFO: renamed from: bF */
    int difficultyLevel;

    /* JADX INFO: renamed from: bG */
    public float aiUnitManagementTimer;

    /**
     * RWX：AI 周期相位是否已按队伍错开（只做一次）。
     *
     * <p>原来每个 AI 的 {@code attackTimerEasy}/{@code resourceMultiplierEasy} 都从 0 起算、
     * 同一帧跨过阈值，于是 8 个 AI 的 40ms 级重算（updateAILogic / zone 全扫）撞在同一帧，
     * 台架实测 teamAI 峰值 45ms 而均值只有 0.19ms —— 典型的多路同时爆发。
     * 按 teamColorId 给初值加偏移后，单个周期内各 AI 落在不同帧，均值不变、峰值摊平。
     */
    private boolean rwxAiPhaseShifted;

    /** RWX：AI 周期相位错开开关，-Drwx.aiPhase=0（或 RWX_AI_PHASE=0）关闭（回到所有 AI 同帧爆发）。 */
    static final boolean RWX_AI_PHASE = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_PHASE", "rwx.aiPhase", true);

    /* JADX INFO: renamed from: bH */
    ArrayList unitsToProcess;

    /* JADX INFO: renamed from: bK */
    // RWX：AI 并行后工作线程各自持有临时列表，避免共享 ArrayList 被并发清空/追加。
    private static final ThreadLocal<ArrayList> tempUnitList = ThreadLocal.withInitial(ArrayList::new);
    // RWX：对象池（JFR 采样显示对局运行期开局选阵营的临时 ArrayList 是分配热点之一）
    private static final io.github.rwx.util.RwxObjectPool<ArrayList> RWX_LIST_POOL =
            new io.github.rwx.util.RwxObjectPool<ArrayList>(
                    new io.github.rwx.util.RwxObjectPool.Factory<ArrayList>() {
                        @Override
                        public ArrayList create() {
                            return new ArrayList();
                        }
                    },
                    new io.github.rwx.util.RwxObjectPool.Reset<ArrayList>() {
                        @Override
                        public void reset(ArrayList value) {
                            value.clear();
                        }
                    }, 8);
    /** 复用的随机目标点（只读坐标、不长期保留）。 */
    private final PointF rwxScratchPoint = new PointF();
    public static final UnitList bI = new UnitList();

    /* JADX INFO: renamed from: bJ */
    public final FastArrayList aiBehaviors;

    /* JADX INFO: renamed from: ac */
    public boolean isInsaneDifficulty() {
        return getAIDifficulty() == 3 || getAIDifficulty() > 300;
    }

    /* JADX INFO: renamed from: ad */
    public boolean isHardOrAboveDifficulty() {
        return getAIDifficulty() >= 2;
    }

    /* JADX INFO: renamed from: ae */
    public boolean isAggressiveFlagEnabled() {
        return (1 & this.aiFlags) == 1;
    }

    /* JADX INFO: renamed from: af */
    public boolean isAggressiveMode() {
        return isAggressiveFlagEnabled();
    }

    /* JADX INFO: renamed from: ag */
    public int getAIDifficulty() {
        return this.difficultyLevel;
    }

    /* JADX INFO: renamed from: ah */
    public boolean isPathfindingOverloaded() {
        if (GameEngine.getInstance().pathfindingEngine.airCostMap.i > 3000) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: ai */
    public boolean isAttackBlockedByConditions() {
        if (isPathfindingOverloaded() || !this.isReadyForAttack || !this.hasSufficientUnitsForAttack || !this.isWaitingForBetterAttackTiming || !this.isAttackAllowed) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: aj */
    public boolean shouldLaunchAttack() {
        if (this.isAttackAllowed && isAttackBlockedByConditions() && this.hasSufficientUnitsForAttack) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: a */
    public boolean canUnitReachNode(float f, float f2, AIStrategyNode aIStrategyNode, UnitMovementType unitMovementType) {
        if (isPathPossibleBetweenPoints(f, f2, aIStrategyNode.posX, aIStrategyNode.posY, unitMovementType)) {
            return true;
        }
        float f3 = -180.0f;
        while (true) {
            float f4 = f3;
            if (f4 < 180.0f) {
                if (!isPathPossibleBetweenPoints(f, f2, aIStrategyNode.posX + (Utility.fastCos(f4) * aIStrategyNode.radius * 0.4f), aIStrategyNode.posY + (Utility.fastSin(f4) * aIStrategyNode.radius * 0.4f), unitMovementType)) {
                    f3 = f4 + 90.0f;
                } else {
                    return true;
                }
            } else {
                return false;
            }
        }
    }

    /* JADX INFO: renamed from: a */
    public boolean isPathPossibleBetweenPoints(float f, float f2, float f3, float f4, UnitMovementType unitMovementType) {
        if (unitMovementType == UnitMovementType.AIR || unitMovementType == UnitMovementType.NONE) {
            return true;
        }
        short sB = GameViewUtils.b(f, f2, unitMovementType);
        short sB2 = GameViewUtils.b(f3, f4, unitMovementType);
        if (sB == -3 || sB2 == -3) {
            String strName = "null";
            if (unitMovementType != null) {
                strName = unitMovementType.name();
            }
            setDebugKeyState("pathPossible: no isolatedGroups found! (" + strName + ")");
            GameEngine.printStackTrace();
        }
        if (sB != -1 && sB2 != -1 && sB != -2 && sB2 != -2 && sB == sB2) {
            return true;
        }
        return false;
    }

    public AIController(int i, boolean z) {
        super(i, z);
        this.PATHFINDING_OVERLOAD_THRESHOLD = 3000;
        this.aiFlags = 0;
        this.resourceMultiplierHard = 0.0f;
        this.resourceMultiplierInsane = 0.0f;
        this.enableNaval = true;
        this.enableAirForce = true;
        this.enableExperimentalUnits = false;
        this.strategyNodes = new ConcurrentLinkedQueue();
        this.activeStrategies = new ArrayList();
        this.debugPoint = new PointF();
        this.debugMessages = new ArrayList();
        this.builderUnitBuildStrategy = new UnitBuildStrategy(this, "attackingUnitsLand") { // from class: com.corrodinggames.rts.game.a.a.1
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                return AIController.this.shouldIssueActionForUnitType(unitType) && matchesMovementType(unitType, UnitMovementType.LAND);
            }
        };
        this.landUnitBuildStrategy = new UnitBuildStrategy(this, "attackingUnitsHover") { // from class: com.corrodinggames.rts.game.a.a.6
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                return AIController.this.shouldIssueActionForUnitType(unitType) && matchesMovementType(unitType, UnitMovementType.HOVER);
            }
        };
        this.airUnitBuildStrategy = new UnitBuildStrategy(this, "attackingUnitsAir") { // from class: com.corrodinggames.rts.game.a.a.7
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                return AIController.this.shouldIssueActionForUnitType(unitType) && matchesMovementType(unitType, UnitMovementType.AIR);
            }
        };
        this.seaUnitBuildStrategy = new UnitBuildStrategy(this, "attackingUnitsWater") { // from class: com.corrodinggames.rts.game.a.a.8
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                return AIController.this.shouldIssueActionForUnitType(unitType) && matchesMovementType(unitType, UnitMovementType.WATER);
            }
        };
        this.experimentalUnitBuildStrategy = new UnitBuildStrategy(this, "buildingUnits") { // from class: com.corrodinggames.rts.game.a.a.9
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                if (BaseUnit.findAttackDamageSource(unitType).bI()) {
                    if ((unitType instanceof CustomUnitConfig customUnitConfig) && (customUnitConfig).disableUse) {
                        return false;
                    }
                    return true;
                }
                return false;
            }
        };
        this.antiNukeUnitBuildStrategy = new UnitBuildStrategy(this, "transportUnits") { // from class: com.corrodinggames.rts.game.a.a.10
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                if (AIController.this.isNonCombatCustomUnit(BaseUnit.findAttackDamageSource(unitType))) {
                    if ((unitType instanceof CustomUnitConfig customUnitConfig) && (customUnitConfig).disableUse) {
                        return false;
                    }
                    if (unitType.o() == UnitMovementType.AIR || unitType.o() == UnitMovementType.HOVER || unitType.o() == UnitMovementType.OVER_CLIFF_WATER) {
                        return true;
                    }
                    return false;
                }
                return false;
            }
        };
        this.baseDefenseUnitBuildStrategy = new UnitBuildStrategy(this, "transportUnitsFlying") { // from class: com.corrodinggames.rts.game.a.a.11
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                if (AIController.this.antiNukeUnitBuildStrategy.canBuildUnit(unitType) && unitType.o() == UnitMovementType.AIR) {
                    return true;
                }
                return false;
            }
        };
        this.scoutUnitBuildStrategy = new UnitBuildStrategy(this, "transportUnitsNonFlying") { // from class: com.corrodinggames.rts.game.a.a.12
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                if (AIController.this.antiNukeUnitBuildStrategy.canBuildUnit(unitType) && unitType.o() != UnitMovementType.AIR) {
                    return true;
                }
                return false;
            }
        };
        this.fabricatorUnitBuildStrategy = new UnitBuildStrategy(this, "builderUnits") { // from class: com.corrodinggames.rts.game.a.a.13
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                if (unitType.m()) {
                    if ((!(unitType instanceof CustomUnitConfig customUnitConfig) || !(customUnitConfig).disableUse) && unitType.o() != UnitMovementType.WATER) {
                        return true;
                    }
                    return false;
                }
                return false;
            }
        };
        this.extractorUnitBuildStrategy = new UnitBuildStrategy(this, "harvesterUnits") { // from class: com.corrodinggames.rts.game.a.a.2
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                BaseUnit.findAttackDamageSource(unitType);
                // RWX：资源建筑不只有 useAsHarvester 一个标记。全自定义资源的模组常常不标它，
                // 而是用 resourceRate > 0 表示「这建筑产资源」。两者任一成立就纳入采集者候选池，
                // 否则这类模组的资源建筑永远进不了 AI 的采集者策略。
                boolean rwxProducesResource = unitType.n()
                    || (unitType instanceof CustomUnitConfig && ((CustomUnitConfig) unitType).resourceRate > 0.0f);
                if (rwxProducesResource) {
                    if ((!(unitType instanceof CustomUnitConfig customUnitConfig) || !(customUnitConfig).disableUse) && unitType.o() != UnitMovementType.WATER) {
                        return true;
                    }
                    return false;
                }
                return false;
            }
        };
        this.landFactoryUnitBuildStrategy = new UnitBuildStrategy(this, "extractorUnits") { // from class: com.corrodinggames.rts.game.a.a.3
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                if (BaseUnit.findAttackDamageSource(unitType).bI() && unitType.p()) {
                    if ((unitType instanceof CustomUnitConfig customUnitConfig) && (customUnitConfig).disableUse) {
                        return false;
                    }
                    return true;
                }
                return false;
            }
        };
        this.airFactoryUnitBuildStrategy = new UnitBuildStrategy(this, "buildingFactories") { // from class: com.corrodinggames.rts.game.a.a.4
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                UnitType unitTypeI;
                BaseUnit baseUnitFindAttackDamageSource = BaseUnit.findAttackDamageSource(unitType);
                if (baseUnitFindAttackDamageSource.bI()) {
                    if ((unitType instanceof CustomUnitConfig customUnitConfig) && (customUnitConfig).disableUse) {
                        return false;
                    }
                    boolean z2 = false;
                    for (AbstractUnitAction abstractUnitAction : baseUnitFindAttackDamageSource.getAvailableActions()) {
                        if (abstractUnitAction != null && (abstractUnitAction instanceof PopupQueueAction)) {
                            PopupQueueAction popupQueueAction = (PopupQueueAction) abstractUnitAction;
                            if (!popupQueueAction.isDisplayOnly() && (unitTypeI = popupQueueAction.getUnitType()) != null && !unitTypeI.isBuildingUnit()) {
                                z2 = true;
                            }
                        }
                    }
                    if (z2) {
                        return true;
                    }
                    return false;
                }
                return false;
            }
        };
        this.seaFactoryUnitBuildStrategy = new UnitBuildStrategy(this, "buildingFactoriesForBuilders") { // from class: com.corrodinggames.rts.game.a.a.5
            @Override // com.corrodinggames.rts.game.ai.UnitBuildStrategy
            /* JADX INFO: renamed from: a */
            public boolean canBuildUnit(UnitType unitType) {
                UnitType unitTypeI;
                BaseUnit baseUnitFindAttackDamageSource = BaseUnit.findAttackDamageSource(unitType);
                if (baseUnitFindAttackDamageSource.bI()) {
                    if ((unitType instanceof CustomUnitConfig customUnitConfig) && (customUnitConfig).disableUse) {
                        return false;
                    }
                    boolean z2 = false;
                    for (AbstractUnitAction abstractUnitAction : baseUnitFindAttackDamageSource.getAvailableActions()) {
                        if (abstractUnitAction != null && (abstractUnitAction instanceof PopupQueueAction)) {
                            PopupQueueAction popupQueueAction = (PopupQueueAction) abstractUnitAction;
                            if (!popupQueueAction.isDisplayOnly() && (unitTypeI = popupQueueAction.getUnitType()) != null && !unitTypeI.isBuildingUnit() && unitTypeI.m()) {
                                z2 = true;
                            }
                        }
                    }
                    if (z2) {
                        return true;
                    }
                    return false;
                }
                return false;
            }
        };
        this.buildPreferenceCache = new BuildPreferenceCache();
        this.aiUnitManagementTimer = 0.0f;
        this.unitsToProcess = new ArrayList();
        this.aiBehaviors = new FastArrayList();
        initializeController();
    }

    /* JADX INFO: renamed from: a */
    public boolean isPathPossibleForUnit(BaseUnit baseUnit, float f, float f2) {
        return isPathPossibleBetweenPoints(baseUnit.posX, baseUnit.posY, f, f2, baseUnit.getMovementType());
    }

    /* JADX INFO: renamed from: a */
    public boolean canUnitReachUnit(BaseUnit baseUnit, BaseUnit baseUnit2) {
        return canUnitReachPointWithOffsets(baseUnit, baseUnit2.posX, baseUnit2.posY);
    }

    @Override // com.corrodinggames.rts.game.PlayerTeam, com.corrodinggames.rts.gameFramework.Serializable
    public void a(GameOutputStream gameOutputStream) throws IOException {
        int i;
        gameOutputStream.writeBoolean(this.aiEnabled);
        gameOutputStream.writeFloat(this.attackTimerEasy);
        gameOutputStream.writeFloat(this.attackTimerNormal);
        gameOutputStream.writeFloat(this.attackTimerHard);
        gameOutputStream.writeFloat(this.attackTimerInsane);
        gameOutputStream.writeFloat(this.globalTimer);
        gameOutputStream.writeInt(this.pathfindingUpdateTimer);
        gameOutputStream.writeFloat(this.attackRangeMultiplier);
        gameOutputStream.writeBoolean(this.canBuild);
        gameOutputStream.writeInt(this.unitProductionTimer);
        gameOutputStream.writeInt(this.strategyNodes.size());
        for (AIStrategyNode aIStrategyNode : this.strategyNodes) {
            if (aIStrategyNode instanceof BaseZone) {
                i = 1;
            } else if (aIStrategyNode instanceof UnitGroup) {
                i = 2;
            } else if (aIStrategyNode instanceof TransporterGroup) {
                i = 3;
            } else if (aIStrategyNode instanceof PlainZone) {
                i = 4;
            } else if (aIStrategyNode instanceof RallyGroup) {
                i = 5;
            } else {
                throw new RuntimeException("zone not instance not supported:" + aIStrategyNode.getClass().getName());
            }
            gameOutputStream.writeByte(i);
            gameOutputStream.writeInt(aIStrategyNode.strategyId);
        }
        for (AIStrategyNode aIStrategyNode2 : this.strategyNodes) {
            gameOutputStream.writeInt(aIStrategyNode2.strategyId);
            aIStrategyNode2.a(gameOutputStream);
        }
        gameOutputStream.writeByte(9);
        gameOutputStream.writeInt(this.nextStrategyId);
        gameOutputStream.writeBoolean(this.enableNaval);
        gameOutputStream.writeBoolean(this.isReadyForAttack);
        gameOutputStream.writeBoolean(this.hasSufficientUnitsForAttack);
        gameOutputStream.writeBoolean(this.isWaitingForBetterAttackTiming);
        gameOutputStream.writeBoolean(this.isAttackAllowed);
        gameOutputStream.writeFloat(this.attackTimersUpdateCounter);
        gameOutputStream.writeInt(this.attackCooldownTimer);
        gameOutputStream.writeInt(this.mapWidth);
        gameOutputStream.writeInt(this.mapHeight);
        gameOutputStream.writeInt(this.mapSeed);
        gameOutputStream.writeBoolean(this.isAggressive);
        gameOutputStream.writeInt(this.aiFlags);
        gameOutputStream.writeMagicShort();
        gameOutputStream.writeInt(this.aiBehaviors.size);
        for (int i2 = 0; i2 < this.aiBehaviors.size; i2++) {
            AIBehavior aIBehavior = (AIBehavior) this.aiBehaviors.get(i2);
            gameOutputStream.writeEnumOrdinal(aIBehavior.getBehaviorType());
            aIBehavior.a(gameOutputStream);
        }
        gameOutputStream.writeMagicShort();
        super.a(gameOutputStream);
    }

    /* JADX INFO: renamed from: l */
    public AIStrategyNode createZoneByTypeId(int i) {
        if (i == 1) {
            return new BaseZone(this, -1.0f, -1.0f);
        }
        if (i == 2) {
            return new UnitGroup(this);
        }
        if (i == 3) {
            return new TransporterGroup(this);
        }
        if (i == 4) {
            return new PlainZone(this);
        }
        if (i == 5) {
            return new RallyGroup(this);
        }
        if (i == 0) {
            GameEngine.logColored("Found zone type 0, loading PlainZone instead");
            return new PlainZone(this);
        }
        throw new RuntimeException("Unknown zone type:" + i);
    }

    @Override // com.corrodinggames.rts.game.PlayerTeam
    /* JADX INFO: renamed from: c */
    public void readExtendedTeamState(GameInputStream gameInputStream) throws IOException {
        AIStrategyNode aIStrategyNodeFindNodeById;
        this.aiEnabled = gameInputStream.readBoolean();
        this.attackTimerEasy = gameInputStream.readFloat();
        this.attackTimerNormal = gameInputStream.readFloat();
        this.attackTimerHard = gameInputStream.readFloat();
        this.attackTimerInsane = gameInputStream.readFloat();
        this.globalTimer = gameInputStream.readFloat();
        this.pathfindingUpdateTimer = gameInputStream.readInt();
        this.attackRangeMultiplier = gameInputStream.readFloat();
        this.canBuild = gameInputStream.readBoolean();
        this.unitProductionTimer = gameInputStream.readInt();
        int i = gameInputStream.readInt();
        this.strategyNodes.clear();
        boolean z = false;
        if (gameInputStream.getProtocolVersion() >= 20) {
            z = true;
            for (int i2 = 0; i2 < i; i2++) {
                createZoneByTypeId((int) gameInputStream.readByte()).strategyId = gameInputStream.readInt();
            }
        }
        for (int i3 = 0; i3 < i; i3++) {
            if (!z) {
                aIStrategyNodeFindNodeById = createZoneByTypeId((int) gameInputStream.readByte());
            } else {
                aIStrategyNodeFindNodeById = findNodeById(gameInputStream.readInt());
            }
            aIStrategyNodeFindNodeById.readFromInputStream(gameInputStream);
        }
        byte b = gameInputStream.readByte();
        if (b >= 1) {
            this.nextStrategyId = gameInputStream.readInt();
        }
        this.activeStrategies.clear();
        this.activeStrategies.addAll(this.strategyNodes);
        if (b >= 2) {
            this.enableNaval = gameInputStream.readBoolean();
            this.isReadyForAttack = gameInputStream.readBoolean();
            this.hasSufficientUnitsForAttack = gameInputStream.readBoolean();
        }
        if (b >= 3) {
            this.isWaitingForBetterAttackTiming = gameInputStream.readBoolean();
            this.isAttackAllowed = gameInputStream.readBoolean();
        }
        if (b >= 4) {
            this.attackTimersUpdateCounter = gameInputStream.readFloat();
        }
        if (b >= 5) {
            this.attackCooldownTimer = gameInputStream.readInt();
        }
        if (b >= 6) {
            this.mapWidth = gameInputStream.readInt();
            this.mapHeight = gameInputStream.readInt();
            this.mapSeed = gameInputStream.readInt();
        }
        if (b >= 7) {
            this.isAggressive = gameInputStream.readBoolean();
        }
        if (b >= 8) {
            this.aiFlags = gameInputStream.readInt();
        }
        if (b >= 9) {
            gameInputStream.a("ai-c s");
            this.aiBehaviors.clear();
            int i4 = gameInputStream.readInt();
            for (int i5 = 0; i5 < i4; i5++) {
                AIBehavior a = ((AIBehaviorType) gameInputStream.readEnumOrdinalOrNull(AIBehaviorType.class)).createBehavior();
                a.readFromInputStream(gameInputStream);
                addAIBehavior(a);
            }
            gameInputStream.a("ai-c e");
        }
        super.readExtendedTeamState(gameInputStream);
        updateUnitCounts();
    }

    /* JADX INFO: renamed from: m */
    public AIStrategyNode findNodeById(int i) {
        for (AIStrategyNode aIStrategyNode : this.strategyNodes) {
            if (aIStrategyNode.strategyId == i) {
                return aIStrategyNode;
            }
        }
        return null;
    }

    /* JADX INFO: renamed from: a */
    public int filterUnitAndCommand(AIStrategyNode aIStrategyNode) {
        if (aIStrategyNode == null) {
            return -1;
        }
        return aIStrategyNode.strategyId;
    }

    /* JADX INFO: renamed from: ak */
    void updateUnitCounts() {
        this.attackGroupCount = 0;
        this.builderGroupCount = 0;
        this.waterBuilderGroupCount = 0;
        this.totalBuilderUnits = 0;
        this.landAttackGroupCount = 0;
        this.airAttackGroupCount = 0;
        this.transporterGroupCount = 0;
        this.activeTransporterGroupCount = 0;
        this.baseCount = 0;
        this.advancedBaseCount = 0;
        this.constructingBaseCount = 0;
        for (AIStrategyNode aIStrategyNode : this.activeStrategies) {
            if (aIStrategyNode instanceof BaseZone baseZone) {
                this.baseCount++;
                if (baseZone.getNumberOfExtractors() >= 2) {
                    this.advancedBaseCount++;
                }
                if (baseZone.hasResources) {
                    this.constructingBaseCount++;
                }
            }
            if (aIStrategyNode instanceof UnitGroup unitGroup) {
                if (!unitGroup.isActive) {
                    if (unitGroup.isReadyToAct) {
                        this.attackGroupCount++;
                        if (!unitGroup.isEngaging && !unitGroup.isFull()) {
                            if (unitGroup.isSeaGroup) {
                                this.airAttackGroupCount++;
                            } else {
                                this.landAttackGroupCount++;
                            }
                        }
                    } else {
                        this.builderGroupCount++;
                        if (unitGroup.isFull()) {
                            this.waterBuilderGroupCount++;
                        }
                        this.totalBuilderUnits += unitGroup.getUnitCount();
                    }
                }
            }
            if (aIStrategyNode instanceof TransporterGroup) {
                this.transporterGroupCount++;
                if (((AIUnitGroupBase) aIStrategyNode).getUnitCount() > 0) {
                    this.activeTransporterGroupCount++;
                }
            }
        }
    }

    /* JADX INFO: renamed from: b */
    public boolean canUnitReachPointWithOffsets(BaseUnit baseUnit, float f, float f2) {
        UnitMovementType unitMovementTypeH = baseUnit.getMovementType();
        return isPathPossibleBetweenPoints(baseUnit.posX, baseUnit.posY, f, f2, unitMovementTypeH) || isPathPossibleBetweenPoints(baseUnit.posX, baseUnit.posY, f + 60.0f, f2, unitMovementTypeH) || isPathPossibleBetweenPoints(baseUnit.posX, baseUnit.posY, f - 60.0f, f2, unitMovementTypeH) || isPathPossibleBetweenPoints(baseUnit.posX, baseUnit.posY, f, f2 + 60.0f, unitMovementTypeH) || isPathPossibleBetweenPoints(baseUnit.posX, baseUnit.posY, f, f2 - 60.0f, unitMovementTypeH);
    }

    public AIController(int i) {
        this(i, true);
    }

    /* JADX INFO: Access modifiers changed from: private */
    /* JADX INFO: renamed from: a */
    public boolean shouldIssueActionForUnitType(UnitType unitType) {
        BaseUnit baseUnitFindAttackDamageSource = BaseUnit.findAttackDamageSource(unitType);
        if (!baseUnitFindAttackDamageSource.bI() && (baseUnitFindAttackDamageSource instanceof OrderableUnit orderableUnit) && !isNonCombatCustomUnit(baseUnitFindAttackDamageSource) && !baseUnitFindAttackDamageSource.canUnitAttack() && (orderableUnit).canAttack()) {
            if (unitType instanceof CustomUnitConfig customUnitConfig) {
                if (customUnitConfig.disableUse || !customUnitConfig.useAsAttacker) {
                    return false;
                }
                return true;
            }
            return true;
        }
        return false;
    }

    /**
     * RWX 2026-12-19：**本队工厂（全部）的可产单位名单**——直接读工厂的 action 表，
     * 按 unit-counter-mod 的 {@code FactoryBridge.scanMyFactories/producedUnitTypes} 做法：
     *
     * <ol>
     *   <li>遍历 {@code BaseUnit.bE} 中 teamId 相同、{@code instanceof OrderableUnit} 的工厂；</li>
     *   <li>{@code getAvailableActions()} 里过滤 {@code !isNotAvailable(u)} && {@code b(u)}，
     *       跳过 {@code placeBuilding} 与建筑类；</li>
     *   <li>对 {@code CustomAction}：{@code actionDef.logicActions} → {@code SpawnUnitAction.produceUnits}
     *       → {@code UnitSpawner.spawnQueue} 的 {@code unitType.c()} —— 才是「这个动作产出的单位」；</li>
     *   <li>非 CustomAction 的：用 {@code getUnitType()}；</li>
     *   <li>汇总去重 → 本队工厂可产出的全部 UnitType（20 tick 缓存）。</li>
     * </ol>
     *
     * <p>取代原先「按移动类型从全表筛」的抽取池：那个池子里很多单位本队工厂根本造不了
     * （实测 `RWX_AI_NAVAL_FAIL_WHY navals=[...:no-action]`），抽中也是白抽。
     */
    private long rwxFactoryListTick = -1L;
    private java.util.ArrayList<UnitType> rwxFactoryList = new java.util.ArrayList<UnitType>();

    /**
     * 单位池（{@code UnitBuildStrategy.unitPriorities}）的来源——本队工厂可产的单位。
     * 工厂 action 表的产出（原版工厂产原版单位、模组工厂产模组单位，有对应工厂才进池）；
     * 建筑类策略池则走 {@link #rwxBuilderBuildableUnits()}。都不再遍历注册表。
     */
    public java.util.ArrayList<UnitType> rwxFactoryBuildableUnits() {
        GameEngine rwxGe = GameEngine.getInstance();
        long rwxNow = rwxGe == null ? 0L : rwxGe.currentTick;
        if (this.rwxFactoryListTick < 0L || rwxNow - this.rwxFactoryListTick >= 20L || rwxNow < this.rwxFactoryListTick) {
            this.rwxFactoryListTick = rwxNow;
            java.util.ArrayList<UnitType> list = new java.util.ArrayList<UnitType>();
            // 按工厂来源分池：原版工厂（非 CustomUnitConfig）→ vanilla；模组工厂（CustomUnitConfig）→ mod
            java.util.HashSet<UnitType> rwxVanillaSet = new java.util.HashSet<UnitType>();
            java.util.HashSet<UnitType> rwxModSet = new java.util.HashSet<UnitType>();
            this.rwxScanFactoryUnits(list, rwxVanillaSet, rwxModSet);
            this.rwxFactoryList = list;
            // RWX 临时诊断：工厂池内容（限流每 3000 tick 打一次）
            try {
                if (rwxNow - rwxPoolDumpTick >= 3000L && list.size() > 0) {
                    rwxPoolDumpTick = rwxNow;
                    StringBuilder d = new StringBuilder("RWX_FACTORY_POOL team=" + this.teamId + " tick=" + rwxNow
                            + " size=" + list.size() + " vanilla=" + rwxVanillaSet.size() + " mod=" + rwxModSet.size() + " [");
                    for (int di = 0; di < list.size() && di < 24; di++) {
                        UnitType t = list.get(di);
                        if (di > 0) d.append(',');
                        String src = rwxVanillaSet.contains(t) ? "vanilla" : (rwxModSet.contains(t) ? "mod" : "?");
                        d.append(t.getUnitTypeDescriptionShort()).append('/').append(src);
                    }
                    d.append("]");
                    io.github.rwx.probe.RwxFullProbe.out(d.toString());
                }
            } catch (Throwable ignored) {
            }
        }
        return this.rwxFactoryList;
    }

    /**
     * 扫描本队工厂（FactoryQueueInterface）的 action 表，收集它们「此刻能造」的单位。
     *
     * <p>RWX 2026-12-20：判据收紧为「AI 真能下建造令」：
     * <ul>
     *   <li>工厂本身必须是 {@code isEligibleUnitForRandomSelection}（排除建造者本体、不可指挥/不可选单位）——
     *       与 {@code BaseZone.findFactoryForUnitType} 同口径，否则池里有、下单时被跳过；</li>
     *   <li>action 必须 {@code !isNotAvailable && b(factory) && !isAiDisabled}：
     *       {@code b()} 对模组动作就是 {@code isVisible}/{@code isActive} 条件门。隐藏动作
     *       （{@code hiddenAction_*}，{@code isVisible=false}）的 {@code spawnUnits} 不是可造单位，不进池；
     *       条件未满足的高价值单位（如 {@code withTag="战略决战"}）也不进池，条件满足后池 hash 变化会重建。</li>
     * </ul>
     * 资源/队列/单动作可用性（{@code canAfford}、队列长度）是逐 tick 波动的，不在这里判——
     * 由 {@link #rwxFactoryCanBuildNow} 在抽取阶段判。
     */
    private void rwxScanFactoryUnits(java.util.ArrayList<UnitType> list,
                                     java.util.HashSet<UnitType> vanillaSet, java.util.HashSet<UnitType> modSet) {
        try {
            // RWX 2026-12-20：范围限定在本玩家——只扫本玩家自己的单位快照（rwxTeamUnits），
            // 不再遍历全局单位注册表 BaseUnit.bE 再按 team 过滤。
            BaseUnit[] all = this.rwxTeamUnits();
            int size = Math.min(this.rwxSnapSize, all == null ? 0 : all.length);
            for (int i = 0; i < size; i++) {
                BaseUnit u = all[i];
                if (u == null || u.isDead || !u.isAlive() || !(u instanceof OrderableUnit)) {
                    continue;
                }
                if (u.team != this) {
                    continue; // 只认本队：严格对象相等，友军（d()）不算
                }
                if (!(u instanceof com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface)) {
                    continue;
                }
                if (!this.isEligibleUnitForRandomSelection(u)) {
                    continue; // 建造者本体 / 不可指挥单位不是工厂（findFactoryForUnitType 同样跳过）
                }
                final boolean rwxFactoryIsVanilla = !(u.r() instanceof com.corrodinggames.rts.game.units.custom.CustomUnitConfig);
                final java.util.ArrayList<UnitType> rwxThisFactoryOutputs = new java.util.ArrayList<UnitType>();
                java.util.ArrayList<AbstractUnitAction> actions = null;
                try {
                    actions = u.getAvailableActions();
                } catch (Throwable ignored) {
                }
                if (actions == null) {
                    continue;
                }
                for (int ai = 0; ai < actions.size(); ai++) {
                    AbstractUnitAction a = actions.get(ai);
                    if (a == null) {
                        continue;
                    }
                    try {
                        // 硬不可用 / 条件未满足（isVisible/isActive）/ AI 禁用 → 此刻不能造，不进池
                        if (a.isNotAvailable(u)) {
                            continue;
                        }
                        if (!a.b((OrderableUnit) u)) {
                            continue;
                        }
                        if (a.isAiDisabled(u)) {
                            continue;
                        }
                    } catch (Throwable ignored) {
                        continue;
                    }
                    try {
                        if (a.getActionType() == com.corrodinggames.rts.game.units.actions.ActionType.placeBuilding) {
                            continue; // 放建筑，不是产单位
                        }
                    } catch (Throwable ignored) {
                    }
                    UnitType attached = null;
                    try {
                        attached = a.getAttachedUnitType();
                        if (attached == null) {
                            attached = a.getUnitType();
                        }
                    } catch (Throwable ignored) {
                    }
                    if (attached != null && attached.isBuildingUnit()) {
                        continue;
                    }
                    // mod 的 producedUnitTypes：CustomAction → logicActions → SpawnUnitAction → spawnQueue
                    boolean handledAsCustom = false;
                    boolean rwxAddedAny = false;
                    if (a instanceof com.corrodinggames.rts.game.units.custom.logic.CustomAction customAction2) {
                        handledAsCustom = true;
                        try {
                            com.corrodinggames.rts.game.units.custom.logic.CustomActionDef def =
                                    (customAction2).actionDef;
                            if (def != null && def.logicActions != null) {
                                Object[] la = def.logicActions.a();
                                int ln = def.logicActions.size();
                                for (int li = 0; li < ln && la != null && li < la.length; li++) {
                                    Object lo = la[li];
                                    if (!(lo instanceof com.corrodinggames.rts.game.units.custom.logic.actions.SpawnUnitAction)) {
                                        continue;
                                    }
                                    com.corrodinggames.rts.game.units.custom.UnitSpawner sp =
                                            ((com.corrodinggames.rts.game.units.custom.logic.actions.SpawnUnitAction) lo).produceUnits;
                                    if (sp == null) {
                                        continue;
                                    }
                                    for (UnitType pt : sp.rwxSpawnedUnitTypes()) {
                                        if (pt != null && !list.contains(pt)) {
                                            list.add(pt);
                                            rwxAddedAny = true;
                                            rwxThisFactoryOutputs.add(pt);
                                        }
                                    }
                                }
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                    // CustomAction 里没解析出 spawnQueue 时，用 attached(getUnitType) 兜底
                    if ((!handledAsCustom || !rwxAddedAny) && attached != null && !attached.isBuildingUnit()) {
                        if (!list.contains(attached)) {
                            list.add(attached);
                            rwxThisFactoryOutputs.add(attached);
                        }
                    }
                }
                for (int oi = 0; oi < rwxThisFactoryOutputs.size(); oi++) {
                    UnitType ot = rwxThisFactoryOutputs.get(oi);
                    if (rwxFactoryIsVanilla) {
                        if (vanillaSet != null) vanillaSet.add(ot);
                    } else {
                        if (modSet != null) modSet.add(ot);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }
    private long rwxPoolDumpTick = -1L;

    /**
     * RWX 2026-12-20：**建筑池（建造池）**——本队建造者（useAsBuilder，isBuilderUnit）的动作表里
     * 能造的建筑（isBuildingUnit）。与 {@link #rwxFactoryBuildableUnits()}（工厂可产的单位）并列，
     * 供各 UnitBuildStrategy 的 unitPriorities 构建用（不再遍历注册表 UnitTypeEnum.ae）。
     * 20 tick 缓存。来源：builder.getAvailableActions() → getAttachedUnitType / getAiConsiderSameAsBuildingUnitType。
     */
    private long rwxBuilderListTick = -1L;
    private java.util.ArrayList<UnitType> rwxBuilderList = new java.util.ArrayList<UnitType>();

    public java.util.ArrayList<UnitType> rwxBuilderBuildableUnits() {
        GameEngine ge = GameEngine.getInstance();
        long now = ge == null ? 0L : ge.currentTick;
        if (this.rwxBuilderListTick < 0L || now - this.rwxBuilderListTick >= 20L || now < this.rwxBuilderListTick) {
            this.rwxBuilderListTick = now;
            java.util.ArrayList<UnitType> list = new java.util.ArrayList<UnitType>();
            try {
                // RWX 2026-12-20：范围限定在本玩家——只扫本玩家自己的单位快照（rwxTeamUnits）。
                BaseUnit[] all = this.rwxTeamUnits();
                int size = Math.min(this.rwxSnapSize, all == null ? 0 : all.length);
                for (int i = 0; i < size; i++) {
                    BaseUnit u = all[i];
                    if (u == null || u.isDead || !u.isAlive() || u.team != this) {
                        continue;
                    }
                    if (!(u instanceof OrderableUnit)) {
                        continue;
                    }
                    if (!this.isBuilderUnit(u)) {
                        continue;
                    }
                    java.util.ArrayList<AbstractUnitAction> actions = null;
                    try {
                        actions = u.getAvailableActions();
                    } catch (Throwable ignored) {
                    }
                    if (actions == null) {
                        continue;
                    }
                    for (int ai = 0; ai < actions.size(); ai++) {
                        AbstractUnitAction a = actions.get(ai);
                        if (a == null) {
                            continue;
                        }
                        UnitType t = null;
                        try {
                            t = a.getAttachedUnitType();
                            UnitType consider = a.getAiConsiderSameAsBuildingUnitType();
                            if (consider != null) {
                                t = consider;
                            }
                        } catch (Throwable ignored) {
                        }
                        if (t == null || !t.isBuildingUnit()) {
                            continue;
                        }
                        try {
                            if (a.isNotAvailable(u) || !a.b((OrderableUnit) u)) {
                                continue;
                            }
                        } catch (Throwable ignored) {
                            continue;
                        }
                        if (!list.contains(t)) {
                            list.add(t);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            this.rwxBuilderList = list;
        }
        return this.rwxBuilderList;
    }

    /**
     * RWX 2026-12-20：**本队工厂此刻能否对这个单位下建造令**——与
     * {@code BaseZone.findFactoryForUnitType(unitType, true, false)} 完全同口径：
     * <ol>
     *   <li>本队、存活、{@code isEligibleUnitForRandomSelection}（建造者本体/不可指挥单位不算工厂）；</li>
     *   <li>{@code FactoryQueueInterface} 且 {@code OrderableUnit}，队列长度 {@code dx().size <= 1}；</li>
     *   <li>{@code getUnitAction(unitType) != null}（buildUnit 就是用它取动作：FactoryQueueManager.b
     *       → PopupQueueAction.getUnitType() == unitType）；</li>
     *   <li>{@code !isNotAvailable && b(factory) && !isAiDisabled && canAfford(factory, false)}。</li>
     * </ol>
     * 抽取阶段和下单阶段必须用同一个判据——否则抽到的单位 buildUnit 会失败（no-action / not-avail /
     * no-afford / 队列满），抽签就是「乱抽」。
     */
    public boolean rwxFactoryCanBuildNow(BaseUnit f, UnitType unitType) {
        if (f == null || unitType == null) {
            return false;
        }
        if (f.isDead || !f.isAlive() || f.team != this) {
            return false;
        }
        if (!(f instanceof com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface)
                || !(f instanceof OrderableUnit)) {
            return false;
        }
        if (!this.isEligibleUnitForRandomSelection(f)) {
            return false;
        }
        try {
            com.corrodinggames.rts.gameFramework.utility.FastArrayList q =
                    ((com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface) f).dx();
            if (q != null && q.size > 1) {
                return false; // 队列上限 1（在产 1 个 + 最多再排 1 个），与 BaseZone.rwxFactoryCanAccept 同口径
            }
        } catch (Throwable ignored) {
            return false;
        }
        AbstractUnitAction act;
        try {
            act = f.getUnitAction(unitType);
        } catch (Throwable ignored) {
            return false;
        }
        if (act == null) {
            return false;
        }
        try {
            if (act.isNotAvailable(f)) {
                return false;
            }
            if (!act.b(f)) {
                return false; // 模组 isVisible / isActive 条件门
            }
            if (act.isAiDisabled(f)) {
                return false;
            }
            if (!act.canAfford(f, false)) {
                return false; // 资源 / 自定义资源 / 单动作限制
            }
        } catch (Throwable ignored) {
            return false;
        }
        return true;
    }

    /**
     * RWX 2026-12-20：**此刻是否真有一个本队工厂能造这个单位**（抽取阶段的过滤判据）。
     *
     * <p>判据 = {@link #rwxFactoryCanBuildNow}（与 buildUnit 同口径），不再是「队列 <= 1 的工厂
     * 的 action 表里出现过这个单位」的近似判据。按 tick 缓存：每 tick 缓存一次本队合格工厂列表，
     * 每个 unitType 的判定结果（能/不能）也按 tick 记忆，避免抽取两遍循环重复扫描。
     */
    private long rwxAvailTick = -1L;
    private java.util.ArrayList<BaseUnit> rwxAvailFactories = new java.util.ArrayList<BaseUnit>();
    private java.util.HashSet<UnitType> rwxAvailCache = new java.util.HashSet<UnitType>();
    private java.util.HashSet<UnitType> rwxUnavailCache = new java.util.HashSet<UnitType>();

    /**
     * RWX 2026-12-20：**本玩家的下单校对状态**（{@link AiOrderAdjudicator} 的台账与统计）——
     * 挂在玩家自己身上，范围限定在本玩家：只记本玩家本 tick 下过的订单，不跨玩家共享。
     */
    public final AiOrderAdjudicator.State rwxOrderState = new AiOrderAdjudicator.State();

    // RWX 2026-12-20：队列计入已统一移到 io.github.rwx.ai.AiQueueAccounting（GameLogic 每 600 tick 遍历所有玩家）。

    public boolean rwxOwnFactoryAvailableNow(UnitType unitType) {
        if (unitType == null) {
            return false;
        }
        GameEngine ge = GameEngine.getInstance();
        long now = ge == null ? 0L : ge.currentTick;
        if (this.rwxAvailTick != now) {
            this.rwxAvailTick = now;
            this.rwxAvailCache.clear();
            this.rwxUnavailCache.clear();
            this.rwxAvailFactories.clear();
            try {
                BaseUnit[] arr = this.rwxTeamUnits();
                int n = Math.min(this.rwxSnapSize, arr == null ? 0 : arr.length);
                for (int i = 0; i < n; i++) {
                    BaseUnit u = arr[i];
                    if (u == null || u.isDead || !u.isAlive()) {
                        continue;
                    }
                    if (!(u instanceof com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface)
                            || !(u instanceof OrderableUnit)) {
                        continue;
                    }
                    if (!this.isEligibleUnitForRandomSelection(u)) {
                        continue;
                    }
                    this.rwxAvailFactories.add(u);
                }
            } catch (Throwable ignored) {
            }
        }
        if (this.rwxAvailCache.contains(unitType)) {
            return true;
        }
        if (this.rwxUnavailCache.contains(unitType)) {
            return false;
        }
        boolean ok = false;
        try {
            for (int i = 0; i < this.rwxAvailFactories.size(); i++) {
                if (this.rwxFactoryCanBuildNow(this.rwxAvailFactories.get(i), unitType)) {
                    ok = true;
                    break;
                }
            }
        } catch (Throwable ignored) {
        }
        if (ok) {
            this.rwxAvailCache.add(unitType);
        } else {
            this.rwxUnavailCache.add(unitType);
        }
        return ok;
    }

    /**
     * RWX 2026-12-20：某单位「最近一次被成功下达建造令」的 tick（用于冷却衰减）。
     * 不允许给忙工厂排队后（只有空闲工厂接令），便宜单位会反复占用空闲时隙；
     * 这里记下上次建造 tick，让 {@code UnitBuildStrategy} 在冷却窗口内降低它的抽取权重，
     * 把产能让给其它单位（尤其是高价值单位）。
     */
    private final java.util.HashMap<UnitType, Long> rwxLastBuiltTick = new java.util.HashMap<UnitType, Long>();

    public void rwxNoteUnitBuilt(UnitType unitType, long tick) {
        if (unitType == null) {
            return;
        }
        try {
            this.rwxLastBuiltTick.put(unitType, Long.valueOf(tick));
            // 队列刚变了（某工厂多排了 1 个）→ 让「此刻能造」缓存失效，同 tick 下一轮抽签按新队列重算
            this.rwxAvailTick = -1L;
        } catch (Throwable ignored) {
        }
    }

    /** 距上次建造该单位过了多少 tick；从未建造返回 Long.MAX_VALUE。 */
    public long rwxTicksSinceBuilt(UnitType unitType) {
        if (unitType == null) {
            return Long.MAX_VALUE;
        }
        Long last = this.rwxLastBuiltTick.get(unitType);
        if (last == null) {
            return Long.MAX_VALUE;
        }
        GameEngine ge = GameEngine.getInstance();
        long now = ge == null ? 0L : ge.currentTick;
        return Math.max(0L, now - last.longValue());
    }

    /**
     * RWX 2026-12-19：本队工厂队列里「已经在产/排队」的某个单位数量。
     * 队列来自 {@code FactoryQueueInterface.dx()}（FactoryQueueManager.c），
     * 每个 Projectile.unitType 是它产出的单位。
     * 用途：给 {@code UnitBuildStrategy} 做反堵——队列里同一个单位堆得越多，抽取权重越低。
     * 20 tick 缓存（一次扫描统计所有单位）。
     */
    private long rwxQueuedCountTick = -1L;
    private java.util.HashMap<UnitType, Integer> rwxQueuedCounts = new java.util.HashMap<UnitType, Integer>();

    public int rwxFactoryQueuedUnitCount(UnitType unitType) {
        if (unitType == null) {
            return 0;
        }
        GameEngine rwxGe = GameEngine.getInstance();
        long rwxNow = rwxGe == null ? 0L : rwxGe.currentTick;
        if (this.rwxQueuedCountTick < 0L || rwxNow - this.rwxQueuedCountTick >= 20L || rwxNow < this.rwxQueuedCountTick) {
            this.rwxQueuedCountTick = rwxNow;
            java.util.HashMap<UnitType, Integer> counts = new java.util.HashMap<UnitType, Integer>();
            try {
                // RWX 2026-12-20：范围限定在本玩家——只扫本玩家自己的单位快照（rwxTeamUnits）。
                BaseUnit[] all = this.rwxTeamUnits();
                int size = Math.min(this.rwxSnapSize, all == null ? 0 : all.length);
                for (int i = 0; i < size; i++) {
                    BaseUnit u = all[i];
                    if (u == null || u.isDead || !u.isAlive() || u.team != this) {
                        continue;
                    }
                    if (!(u instanceof com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface)) {
                        continue;
                    }
                    com.corrodinggames.rts.gameFramework.utility.FastArrayList q =
                            ((com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface) u).dx();
                    if (q == null || q.size <= 0) {
                        continue;
                    }
                    Object[] arr = q.a();
                    if (arr == null) {
                        continue;
                    }
                    for (int qi = 0; qi < q.size && qi < arr.length; qi++) {
                        Object o = arr[qi];
                        if (!(o instanceof com.corrodinggames.rts.game.units.buildings.Projectile)) {
                            continue;
                        }
                        UnitType pt = ((com.corrodinggames.rts.game.units.buildings.Projectile) o).unitType;
                        if (pt != null) {
                            Integer c = counts.get(pt);
                            counts.put(pt, Integer.valueOf(c == null ? 1 : c.intValue() + 1));
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            this.rwxQueuedCounts = counts;
        }
        Integer c = this.rwxQueuedCounts.get(unitType);
        return c == null ? 0 : c.intValue();
    }

    /* JADX INFO: renamed from: av */
    private void initializeController() {
        GameEngine gameEngine = GameEngine.getInstance();
        this.attackTimerEasy = 100 + (this.teamId * 9);
        this.attackTimerHard = SlickToAndroidKeycodes.AndroidCodes.KEYCODE_BUTTON_15 + (this.teamId * 19);
        this.resourceMultiplierEasy = 50 + (this.teamId * 2);
        this.attackRangeMultiplier = 4200 + (this.teamId * 5);
        this.globalTimer = 3500 + (this.teamId * 5);
        this.attackTimersUpdateCounter = 7500 + (this.teamId * 5);
        this.debugPaint = new Paint();
        this.debugPaint.b(ArgbColor.a(0, 255, 0));
        this.debugPaint.a(Paint.Style.STROKE);
        this.debugPaint.a(true);
        gameEngine.setScaledTextSize(this.debugPaint, 14.0f);
        initializeBuildStrategies();
    }

    /* JADX INFO: renamed from: al */
    public void initializeBuildStrategies() {
        Iterator it = this.debugMessages.iterator();
        while (it.hasNext()) {
            ((UnitBuildStrategy) it.next()).rebuildUnitMix();
        }
    }

    /**
     * RWX 2026-12-20：**周期性重建单位池**——单位池现在来自「本队工厂可产」（rebuildUnitMix 遍历工厂池），
     * 而工厂是逐步建/升级的（rebuildUnitMix 原来只在开局跑一次）。每 60 tick 检查一次工厂池 hash，
     * 变化才重建各 UnitBuildStrategy 的 unitPriorities。
     */
    private long rwxPoolRebuildTick = -1L;
    private int rwxPoolRebuildHash = 0;

    public void rwxRebuildUnitPoolsIfNeeded() {
        GameEngine ge = GameEngine.getInstance();
        long now = ge == null ? 0L : ge.currentTick;
        if (this.rwxPoolRebuildTick >= 0L && now - this.rwxPoolRebuildTick < 60L && now >= this.rwxPoolRebuildTick) {
            return;
        }
        this.rwxPoolRebuildTick = now;
        java.util.ArrayList<UnitType> pool;
        int hash = 0;
        try {
            pool = this.rwxFactoryBuildableUnits();
            hash = pool.size();
            for (int i = 0; i < pool.size(); i++) {
                UnitType t = pool.get(i);
                hash = 31 * hash + (t == null ? 0 : t.hashCode());
            }
            // 建筑池也要纳入 hash——建造者能造的建筑变化时同样要重建各策略池
            java.util.ArrayList<UnitType> bldPool = this.rwxBuilderBuildableUnits();
            if (bldPool != null) {
                hash = 31 * hash + bldPool.size();
                for (int i = 0; i < bldPool.size(); i++) {
                    UnitType t = bldPool.get(i);
                    hash = 31 * hash + (t == null ? 0 : t.hashCode());
                }
            }
        } catch (Throwable ignored) {
            return;
        }
        if (hash == this.rwxPoolRebuildHash) {
            return;
        }
        this.rwxPoolRebuildHash = hash;
        try {
            Iterator it = this.debugMessages.iterator();
            while (it.hasNext()) {
                ((UnitBuildStrategy) it.next()).rebuildUnitMix();
            }
        } catch (Throwable ignored) {
        }
    }

    /* JADX INFO: renamed from: d */
    public void setDebugKeyState(String str) {
        GameEngine.log("ai_debug(" + this.teamId + ")", str);
    }

    /* JADX INFO: renamed from: am */
    public PointF getRandomTilePosition() {
        GameEngine gameEngine = GameEngine.getInstance();
        gameEngine.tileMap.setCursorTileIndexFromTileIndex(Utility.getRandomIntInRange(0, gameEngine.tileMap.tileCountX), Utility.getRandomIntInRange(0, gameEngine.tileMap.tileCountY));
        this.debugPoint.a(gameEngine.tileMap.cursorTileX, gameEngine.tileMap.cursorTileY);
        return this.debugPoint;
    }

    /* JADX INFO: renamed from: an */
    public PointF getRandomUnitTilePosition() {
        GameEngine gameEngine = GameEngine.getInstance();
        if (gameEngine.tileMap.unitObjects.size() == 0) {
            return null;
        }
        Point point = (Point) gameEngine.tileMap.unitObjects.get(Utility.getRandomInt(gameEngine.tileMap.unitObjects.size()));
        gameEngine.tileMap.setCursorTileIndexFromTileIndex(point.worldX, point.worldY);
        this.debugPoint.a(gameEngine.tileMap.cursorTileX, gameEngine.tileMap.cursorTileY);
        return this.debugPoint;
    }

    /* JADX INFO: renamed from: a */
    public PointF getNearestTileToPosition(float f, float f2) {
        GameEngine gameEngine = GameEngine.getInstance();
        float f3 = -1.0f;
        PointF pointF = new PointF();
        for (int i = 0; i < gameEngine.tileMap.unitObjects.size(); i++) {
            Point point = (Point) gameEngine.tileMap.unitObjects.get(i);
            gameEngine.tileMap.setCursorTileIndexFromTileIndex(point.worldX, point.worldY);
            this.debugPoint.a(gameEngine.tileMap.cursorTileX, gameEngine.tileMap.cursorTileY);
            PointF pointF2 = this.debugPoint;
            float fDistanceSq = Utility.distanceSq(pointF2.x, pointF2.y, f, f2);
            if (fDistanceSq < f3 || f3 == -1.0f) {
                f3 = fDistanceSq;
                pointF.a(pointF2);
            }
        }
        if (f3 == -1.0f) {
            return null;
        }
        return pointF;
    }

    /* JADX INFO: renamed from: e */
    BaseZone findZoneForUnit(BaseUnit baseUnit) {
        for (AIStrategyNode aIStrategyNode : this.activeStrategies) {
            if (aIStrategyNode instanceof BaseZone baseZone) {
                if (baseZone.isUnitInside(baseUnit)) {
                    return baseZone;
                }
            }
        }
        return null;
    }

    /* JADX INFO: renamed from: b */
    BaseZone findZoneContainingPoint(float f, float f2) {
        for (AIStrategyNode aIStrategyNode : this.activeStrategies) {
            if (aIStrategyNode instanceof BaseZone baseZone) {
                if (baseZone.isPointInside(f, f2)) {
                    return baseZone;
                }
            }
        }
        return null;
    }

    /* JADX INFO: renamed from: f */
    BaseZone findNearestZoneForUnit(BaseUnit baseUnit) {
        return findNearestZone(baseUnit.posX, baseUnit.posY);
    }

    /* JADX INFO: renamed from: c */
    BaseZone findNearestZone(float f, float f2) {
        float f3 = -1.0f;
        BaseZone baseZone = null;
        io.github.rwx.probe.RwxPerf.aiHit(io.github.rwx.probe.RwxPerf.HIT_NZ);
        for (AIStrategyNode aIStrategyNode : this.activeStrategies) {
            io.github.rwx.probe.RwxPerf.aiHit(io.github.rwx.probe.RwxPerf.HIT_NZI);
            if (aIStrategyNode instanceof BaseZone baseZone2) {
                float fD = baseZone2.getDistanceSqToPoint(f, f2);
                if (baseZone == null || fD < f3) {
                    f3 = fD;
                    baseZone = baseZone2;
                }
            }
        }
        return baseZone;
    }

    /**
     * RWX 2026-12-22：把本队单位立刻挂到最近的主 zone 上（等价 {@code updateCoreLogic} 开头那段
     * {@code aC = findNearestZoneForUnit / aD = 路径可达}）。主 zone 一建好就调用，不必等第一次
     * updateCoreLogic（attackTimerHard > 250，约 tick 200~500）。
     *
     * <p>为什么关键：{@code findFactoryForUnitType(..., z=true)} 要求 {@code orderableUnit.aD} 为真；
     * 新基地的 aD 默认 false，ACGN 系「工厂产建造者」的基地在第一次出兵时会被自己拒掉，
     * 白失败一轮（landUnitsScore 被罚 300 → 再等 ~600 tick）。
     */
    private void rwxAssignUnitsToZones() {
        BaseUnit[] baseUnitArrA = rwxTeamUnits();
        int size = Math.min(this.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        for (int i2 = 0; i2 < size; i2++) {
            BaseUnit baseUnit = baseUnitArrA[i2];
            if (baseUnit.team != this || baseUnit.u()) {
                continue;
            }
            if (!(baseUnit instanceof OrderableUnit)) {
                continue;
            }
            OrderableUnit orderableUnit = (OrderableUnit) baseUnit;
            if (!orderableUnit.isVisible) {
                orderableUnit.isVisible = true;
                onUnitPreUpdate(orderableUnit);
            }
            if (baseUnit.transportContainer != null) {
                continue;
            }
            BaseZone baseZone = orderableUnit.aC;
            orderableUnit.aC = findNearestZoneForUnit(orderableUnit);
            if (orderableUnit.aC != null && baseZone != orderableUnit.aC) {
                if (orderableUnit.bI()) {
                    orderableUnit.aD = isPathPossibleBetweenPoints(baseUnit.posX, baseUnit.posY, orderableUnit.aC.posX, orderableUnit.aC.posY, UnitMovementType.LAND);
                    if (!orderableUnit.aD && orderableUnit.r().p()) {
                        orderableUnit.aD = isPathPossibleBetweenPoints(baseUnit.posX, baseUnit.posY + 15.0f, orderableUnit.aC.posX, orderableUnit.aC.posY, UnitMovementType.LAND);
                    }
                } else {
                    orderableUnit.aD = isPathPossibleBetweenPoints(baseUnit.posX, baseUnit.posY, orderableUnit.aC.posX, orderableUnit.aC.posY, UnitMovementType.LAND);
                }
            }
        }
    }

    /* JADX INFO: renamed from: a */
    BaseZone checkUnitVariableCondition(UnitMovementType unitMovementType, float f, float f2, boolean z) {
        float f3 = -1.0f;
        BaseZone baseZone = null;
        for (AIStrategyNode aIStrategyNode : this.activeStrategies) {
            if (aIStrategyNode instanceof BaseZone baseZone2) {
                float fD = baseZone2.getDistanceSqToPoint(f, f2);
                if (canUnitReachNode(f, f2, baseZone2, unitMovementType) && (!z || !baseZone2.isContested)) {
                    if (baseZone == null || fD < f3) {
                        f3 = fD;
                        baseZone = baseZone2;
                    }
                }
            }
        }
        return baseZone;
    }

    /* JADX INFO: renamed from: a */
    public static boolean isPathPossibleForUnit(BaseUnit baseUnit, float f, float f2, float f3) {
        if (Utility.distanceSq(baseUnit.posX, baseUnit.posY, f, f2) < f3 * f3) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: a */
    private boolean assignTaskToUnitType(PointF pointF) {
        if (findEnemyUnitInRange(this, pointF.x, pointF.y, 290.0f) != null) {
            return false;
        }
        BaseZone baseZoneFindNearestZone = findNearestZone(pointF.x, pointF.y);
        if (baseZoneFindNearestZone != null && baseZoneFindNearestZone.getDistanceSqToPoint(pointF.x, pointF.y) < 490000.0f) {
            return false;
        }
        PointF nearestTileToPosition = getNearestTileToPosition(pointF.x, pointF.y);
        if ((nearestTileToPosition != null && Utility.distanceSq(pointF.x, pointF.y, nearestTileToPosition.x, nearestTileToPosition.y) < 160000.0f) || GameViewUtils.d(pointF.x, pointF.y) || GameViewUtils.d(pointF.x + 60.0f, pointF.y) || GameViewUtils.d(pointF.x, pointF.y + 60.0f) || GameViewUtils.d(pointF.x - 60.0f, pointF.y) || GameViewUtils.d(pointF.x, pointF.y + 60.0f)) {
            return false;
        }
        return true;
    }

    /* JADX INFO: renamed from: b */
    private boolean isSafePointForOutpost(PointF pointF) {
        for (BaseUnit baseUnit : BaseUnit.bE) {
            if (baseUnit.team != this && (baseUnit instanceof CommandCenter)) {
                if (baseUnit.team.c(this) && isPathPossibleForUnit(baseUnit, pointF.x, pointF.y, 300.0f)) {
                    return false;
                }
                if (baseUnit.team.d(this) && isPathPossibleForUnit(baseUnit, pointF.x, pointF.y, 320.0f)) {
                    return false;
                }
            }
        }
        if (countEnemyUnitsInRange(this, pointF.x, pointF.y, 360.0f) >= 4 || countEnemyUnitsInRangeWithFilter((PlayerTeam) this, pointF.x, pointF.y, 360.0f, true) >= 2) {
            return false;
        }
        return true;
    }

    /* JADX INFO: renamed from: a */
    public int countUnitsForBuildStrategyWithFilter(UnitBuildStrategy unitBuildStrategy, UnitFilterMode unitFilterMode) {
        int iAssignTaskToUnitTypeOnCommand = 0;
        Iterator it = unitBuildStrategy.unitPriorities.iterator();
        while (it.hasNext()) {
            iAssignTaskToUnitTypeOnCommand += assignTaskToUnitTypeOnCommand(((UnitBuildPriority) it.next()).unitType, unitFilterMode);
        }
        return iAssignTaskToUnitTypeOnCommand;
    }

    /* JADX INFO: renamed from: a */
    public int assignTaskToUnitTypeOnCommand(UnitType unitType, UnitFilterMode unitFilterMode) {
        return applyAIBuilder(unitType, true, unitFilterMode);
    }

    /* JADX WARN: Multi-variable type inference failed */
    /* JADX INFO: renamed from: a */
    public int applyAIBuilder(UnitType unitType, boolean z, UnitFilterMode unitFilterMode) {
        boolean zJ = unitType.isBuildingUnit();
        Integer numA = this.buildPreferenceCache.getCachedCount(zJ, unitType, z);
        if (numA != null) {
            return numA.intValue();
        }
        int iH = 0;
        if (zJ) {
            z = false;
        }
        // RWX 2026-12-22：建筑类型 + include 模式下，原循环只统计「本队 unitType==目标 的存活数」
        // （z 已被强制 false，不会走工厂队列分支）。计数表与快照同批构建，结果严格等价，但 O(1)，
        // 免去 getBestBuildingToBuild 对 120 种建筑各扫一遍整份本队快照（500+ 单位）。
        // exclude 模式要过滤 !isActive，计数表不区分存活态，回退原扫描路径。
        if (zJ && unitFilterMode == UnitFilterMode.include) {
            int rwxC = rwxTypeCountOf(unitType);
            if (rwxC >= 0) {
                io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_TYPE, 1);
                this.buildPreferenceCache.putCachedCount(zJ, unitType, z, Integer.valueOf(rwxC));
                return rwxC;
            }
        }
        // RWX 2026-12-22：非建筑类型 + include + z（查工厂队列）时，原循环扫整份本队快照
        // 只为两件事：数本队该类型单位（→ 计数表 O(1)）+ 累加各工厂 h(unitType)（→ 工厂桶 O(工厂数)）。
        // 工厂桶里的单位同时也在快照里，其 unitType 计数已被计数表覆盖，这里只补 h(unitType)，
        // 与原循环逐元素结果一致。exclude 模式要过滤 !isActive，回退原扫描路径。
        if (!zJ && z && unitFilterMode == UnitFilterMode.include) {
            int rwxC = rwxTypeCountOf(unitType);
            if (rwxC >= 0) {
                java.util.ArrayList rwxF = rwxFactoryBucket();
                int rwxN = rwxF.size();
                io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_FACT, rwxN);
                for (int rwxI = 0; rwxI < rwxN; rwxI++) {
                    BaseUnit rwxU = (BaseUnit) rwxF.get(rwxI);
                    rwxC += ((FactoryQueueInterface) rwxU).h(unitType);
                }
                this.buildPreferenceCache.putCachedCount(zJ, unitType, z, Integer.valueOf(rwxC));
                return rwxC;
            }
        }
        BaseUnit[] baseUnitArrA = rwxTeamUnits(); // RWX：本队快照
        int size = Math.min(this.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        for (int i = 0; i < size; i++) {
            BaseUnit baseUnit = baseUnitArrA[i];
            if (baseUnit.team == this && (unitFilterMode == UnitFilterMode.include || !baseUnit.isActive)) {
                if (baseUnit.unitType == unitType) {
                    iH++;
                }
                if (z && (baseUnit instanceof FactoryQueueInterface)) {
                    iH += ((FactoryQueueInterface) baseUnit).h(unitType);
                }
            }
        }
        this.buildPreferenceCache.putCachedCount(zJ, unitType, z, Integer.valueOf(iH));
        return iH;
    }

    /* JADX INFO: renamed from: ao */
    public int countUnitsInGroups() {
        int size = 0;
        for (AIStrategyNode aIStrategyNode : this.activeStrategies) {
            if (aIStrategyNode instanceof UnitGroup unitGroup) {
                size += (unitGroup).unitsNeedingTransport.size();
            }
        }
        return size;
    }

    /* JADX INFO: renamed from: g */
    public boolean isNonCombatCustomUnit(BaseUnit baseUnit) {
        if (baseUnit instanceof OrderableUnit orderableUnit) {
            if (orderableUnit.canTransportUnits()) {
                UnitType unitTypeR = orderableUnit.r();
                if ((unitTypeR instanceof CustomUnitConfig customUnitConfig) && !(customUnitConfig).useAsTransport) {
                    return false;
                }
                return true;
            }
            return false;
        }
        return false;
    }

    /**
     * RWX：这个单位是不是建造者。建造者永不参战——即使它本身也能攻击，
     * 也不编进战斗组、不接攻击/攻击移动命令。含海军建造者（不能像
     * {@code rwxIsBuilderCapable} 那样排除 WATER，否则海军工程船会被当成战斗单位）。
     */
    /**
     * 是不是建造者类型——判定标准是模组 {@code [core]isBuilder:true}（{@code UnitType.l()}），
     * 与引擎 BuilderUnit 口径一致；{@code [ai]useAsBuilder}（{@code m()}）只是 AI 使用提示，
     * 解析器在缺省时会把两者互相回退，但真正决定“是不是建造者”的是 {@code isBuilder}。
     */
    public static boolean isBuilderType(UnitType type) {
        try {
            return type != null && (type.l() || type.m());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** RWX 2026-12-23：建造者数是否严格超过本队全部存活单位数的 1/den。 */
    public static boolean rwxBuilderLockExceeded(int builders, int total, int den) {
        return total > 0 && builders > 0 && (long) builders * (long) den > (long) total;
    }

    /** RWX 2026-12-23：spawner 的生成列表里是否含建造者类型（含建筑型建造者）。 */
    public static boolean rwxSpawnerHasBuilder(com.corrodinggames.rts.game.units.custom.UnitSpawner spawner) {
        if (spawner == null) {
            return false;
        }
        try {
            java.util.ArrayList<UnitType> types = spawner.rwxSpawnedUnitTypes();
            for (int i = 0; i < types.size(); i++) {
                if (isBuilderType(types.get(i))) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** RWX 2026-12-23：spawner 的生成列表是否非空且全部是建造者类型。 */
    public static boolean rwxSpawnerOnlyBuilders(com.corrodinggames.rts.game.units.custom.UnitSpawner spawner) {
        if (spawner == null) {
            return false;
        }
        try {
            java.util.ArrayList<UnitType> types = spawner.rwxSpawnedUnitTypes();
            if (types == null || types.isEmpty()) {
                return false;
            }
            for (int i = 0; i < types.size(); i++) {
                if (!isBuilderType(types.get(i))) {
                    return false;
                }
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * RWX 2026-12-23：这个动作会不会“新增”建造者——建造/生产/刷出建造者类型（含建筑型建造者）。
     * 只看目标类型与刷兵列表；不看 convertTo（转换 1→1，不改变建造者数量）。
     */
    public static boolean rwxActionBuildsOrSpawnsBuilder(
            com.corrodinggames.rts.game.units.actions.AbstractUnitAction action) {
        if (action == null) {
            return false;
        }
        try {
            if (isBuilderType(action.getUnitType())) return true;
            if (isBuilderType(action.getAttachedUnitType())) return true;
            if (isBuilderType(action.getAiConsiderSameAsBuildingUnitType())) return true;
        } catch (Throwable ignored) {
        }
        try {
            if (action instanceof com.corrodinggames.rts.game.units.custom.logic.CustomAction customAction) {
                com.corrodinggames.rts.game.units.custom.logic.CustomActionDef def =
                        (customAction).actionDef;
                if (def != null && def.logicActions != null) {
                    Object[] la = def.logicActions.a();
                    int ln = def.logicActions.size();
                    for (int i = 0; i < ln && la != null && i < la.length; i++) {
                        Object o = la[i];
                        if (!(o instanceof com.corrodinggames.rts.game.units.custom.logic.actions.SpawnUnitAction)) {
                            continue;
                        }
                        com.corrodinggames.rts.game.units.custom.logic.actions.SpawnUnitAction sa =
                                (com.corrodinggames.rts.game.units.custom.logic.actions.SpawnUnitAction) o;
                        if (rwxSpawnerHasBuilder(sa.produceUnits) || rwxSpawnerHasBuilder(sa.spawnUnits)) {
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** RWX 2026-12-23：动作的刷兵列表非空且全是建造者（纯产建造者的建筑自动动作）。 */
    public static boolean rwxActionSpawnsOnlyBuilders(
            com.corrodinggames.rts.game.units.custom.logic.CustomActionDef def) {
        if (def == null || def.logicActions == null) {
            return false;
        }
        try {
            boolean any = false;
            Object[] la = def.logicActions.a();
            int ln = def.logicActions.size();
            for (int i = 0; i < ln && la != null && i < la.length; i++) {
                Object o = la[i];
                if (!(o instanceof com.corrodinggames.rts.game.units.custom.logic.actions.SpawnUnitAction)) {
                    continue;
                }
                com.corrodinggames.rts.game.units.custom.logic.actions.SpawnUnitAction sa =
                        (com.corrodinggames.rts.game.units.custom.logic.actions.SpawnUnitAction) o;
                com.corrodinggames.rts.game.units.custom.UnitSpawner sp1 = sa.produceUnits;
                com.corrodinggames.rts.game.units.custom.UnitSpawner sp2 = sa.spawnUnits;
                if (sp1 != null && !sp1.b()) {
                    any = true;
                    if (!rwxSpawnerOnlyBuilders(sp1)) {
                        return false;
                    }
                }
                if (sp2 != null && !sp2.b()) {
                    any = true;
                    if (!rwxSpawnerOnlyBuilders(sp2)) {
                        return false;
                    }
                }
            }
            return any;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * RWX 2026-12-23：建造者锁——本方建造者数超过本方单位数的 1/4（默认）时返回 true。
     *
     * <p>锁定时建造者类型的权重为 0：{@link AiEconomy#rwxPriorityMultiplier} 返回 0，
     * BaseZone 建筑评分跳过建造者类型（含建筑型建造者、产出建造者的建筑），
     * UnitBuildStrategy 抽取跳过，BaseZone.buildUnit / tryBuildUnit / 兜底落点建造也拒绝下单；
     * AIController 高优先级/升级动作循环跳过“会新增建造者”的动作（如 安东星基地 [action_星港]），
     * UnitSpawner 与纯刷建造者的建筑自动动作（hiddenAction_AI生产 等）也不再刷出建造者。
     * 建造者判定统一走 {@link #isBuilderType(UnitType)}：{@code [core]isBuilder:true}（{@code l()}）。
     *
     * <p>口径（2026-12-23 修正）：
     * <ul>
     *   <li><b>分母</b>：本队存活单位中<b>排除普通建筑</b>（非建造者建筑）——AI 持续盖楼会把
     *       总数撑大，导致建造者占比永远低于 1/4、锁形同虚设，或者刚锁上就被一栋新楼解锁；
     *       现在只统计「非建筑单位 + 建筑型建造者」。</li>
     *   <li><b>分子</b>：{@link #isBuilderUnit(BaseUnit)} 为真的存活单位 + <b>在建</b>的建造者
     *       （{@code isAlive()} 要求 {@code buildProgress >= 1}，未完工的建筑型建造者之前被漏掉）
     *       + 本队工厂队列里<b>已下单未出厂</b>的建造者单位（防止一次解锁窗口连下多单、
     *       出厂后直接冲破 1/4）。</li>
     * </ul>
     * 结果按 tick 缓存，同 tick 内重复调用只扫一次本队快照。
     */
    public boolean rwxIsBuilderLocked(long tick) {
        if (!RWX_AI_BUILDER_LOCK) {
            return false;
        }
        long t = tick;
        if (t <= 0L) {
            GameEngine ge = GameEngine.getInstance();
            t = ge == null ? 0L : ge.currentTick;
        }
        rwxRefreshBuilderSnapshot(t);
        // 快照瞬时为空且从未判定过则按锁定处理（0 单位时本无建造者可出，无副作用）。
        return this.rwxBuilderLockTick >= 0L ? this.rwxBuilderLocked : true;
    }

    /**
     * RWX 2026-12-23：按 tick 刷新本队建造者/总数快照（1/4 占比锁与时间降权共用同一份快照，
     * 同 tick 内只扫一次）。快照瞬时为空时沿用上次判定，不更新缓存。
     */
    private void rwxRefreshBuilderSnapshot(long t) {
        if (this.rwxBuilderLockTick == t) {
            return;
        }
        int total = 0;
        int builders = 0;
        int pending = 0;
        try {
            BaseUnit[] arr = this.rwxTeamUnits();
            int n = Math.min(this.rwxSnapSize, arr == null ? 0 : arr.length);
            if (n <= 0) {
                // RWX：快照瞬时为空（如开局选择器 convertTo 的过渡帧）时不能据此解锁——
                // 沿用上次判定结果；从未判定过则保持锁定默认。
                return;
            }
            for (int i = 0; i < n; i++) {
                BaseUnit u = arr[i];
                if (u == null || u.isDead || u.team != this) {
                    continue;
                }
                boolean builder = this.isBuilderUnit(u);
                boolean building = false;
                try {
                    UnitType ut = u.r();
                    building = ut != null && ut.isBuildingUnit();
                } catch (Throwable ignored) {
                }
                if (u.isAlive()) {
                    if (builder) {
                        builders++;
                    }
                    // 普通建筑不计入分母；建筑型建造者既算分子也计入分母，避免「只有基地时总数=0」。
                    if (!building || builder) {
                        total++;
                    }
                } else if (builder && u.buildProgress > 0.0f) {
                    // 在建的建筑型建造者：isAlive() 要 buildProgress>=1，未完工前单独计入分子（分母也计，保持一致）。
                    builders++;
                    total++;
                }
            }
            // 工厂队列里已下单未出厂的建造者单位。
            for (int i = 0; i < n; i++) {
                BaseUnit u = arr[i];
                if (u == null || u.isDead || u.team != this) {
                    continue;
                }
                if (!(u instanceof com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface)) {
                    continue;
                }
                com.corrodinggames.rts.gameFramework.utility.FastArrayList q =
                        ((com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface) u).dx();
                if (q == null || q.size <= 0) {
                    continue;
                }
                Object[] qa = q.a();
                if (qa == null) {
                    continue;
                }
                for (int qi = 0; qi < q.size && qi < qa.length; qi++) {
                    Object o = qa[qi];
                    if (!(o instanceof com.corrodinggames.rts.game.units.buildings.Projectile)) {
                        continue;
                    }
                    UnitType pt = ((com.corrodinggames.rts.game.units.buildings.Projectile) o).unitType;
                    if (pt != null && isBuilderType(pt)) {
                        pending++;
                    }
                }
            }
            builders += pending;
            total += pending;
        } catch (Throwable ignored) {
        }
        boolean locked = rwxBuilderLockExceeded(builders, total, RWX_AI_BUILDER_LOCK_DEN);
        this.rwxBuilderLockBuilders = builders;
        this.rwxBuilderLockTotal = total;
        this.rwxBuilderLocked = locked;
        this.rwxBuilderLockTick = t;
        long bucket = t / 3000L;
        boolean stateChanged = locked != this.rwxBuilderLockLoggedState;
        if ((stateChanged && (this.rwxBuilderLockLogTick < 0L || t - this.rwxBuilderLockLogTick >= 60L))
                || (locked && bucket != this.rwxBuilderLockLogBucket)) {
            this.rwxBuilderLockLoggedState = locked;
            this.rwxBuilderLockLogTick = t;
            this.rwxBuilderLockLogBucket = bucket;
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_BUILDER_LOCK team=" + this.teamId
                    + " tick=" + t
                    + " locked=" + locked
                    + " builders=" + builders
                    + " pending=" + pending
                    + " total=" + total
                    + " den=" + RWX_AI_BUILDER_LOCK_DEN);
        }
    }

    /** RWX 2026-12-23：本队建造者数量（含在建与工厂队列 pending），供时间降权判定用。 */
    public int rwxBuilderCount(long tick) {
        long t = tick;
        if (t <= 0L) {
            GameEngine ge = GameEngine.getInstance();
            t = ge == null ? 0L : ge.currentTick;
        }
        rwxRefreshBuilderSnapshot(t);
        return this.rwxBuilderLockBuilders;
    }

    /**
     * RWX 2026-12-23：建造者**时间降权系数**（独立于 1/4 占比锁，平时即生效）。
     * <ul>
     *   <li>本队建造者数 &lt; {@link io.github.rwx.ai.BuilderTimeDecay#BOOST_MIN}（默认 10）：
     *       提权 ×{@link io.github.rwx.ai.BuilderTimeDecay#BOOST_MULT}，确保开局/建造者被打掉后能补上。</li>
     *   <li>否则随 tick 线性降权：{@code 1 - DECAY_MAX * min(1, tick/FULL_TICK)}，
     *       默认到 15000 tick 降到 ×0.25（降 75%），之后维持 0.25。</li>
     * </ul>
     * 与 1/4 占比锁叠加：锁命中时权重已被置 0，不会走到这里再提权。
     */
    public float rwxBuilderTimeWeight(long tick) {
        if (!io.github.rwx.ai.BuilderTimeDecay.ENABLED) {
            return 1.0f;
        }
        long t = tick;
        if (t <= 0L) {
            GameEngine ge = GameEngine.getInstance();
            t = ge == null ? 0L : ge.currentTick;
        }
        return io.github.rwx.ai.BuilderTimeDecay.factor(t, rwxBuilderCount(t));
    }

    public boolean isBuilderUnit(BaseUnit baseUnit) {
        if (!(baseUnit instanceof OrderableUnit)) {
            return false;
        }
        UnitType t = baseUnit.r();
        if (!isBuilderType(t)) {
            return false;
        }
        if (t instanceof CustomUnitConfig && ((CustomUnitConfig) t).disableUse) {
            return false;
        }
        return true;
    }

    /* JADX INFO: renamed from: h */
    public boolean isCombatCustomUnit(BaseUnit baseUnit) {
        if (isBuilderUnit(baseUnit)) {
            // 建造者不是战斗单位，哪怕它挂了武器。
            return false;
        }
        if (baseUnit instanceof OrderableUnit orderableUnit) {
            if (!orderableUnit.bI() && orderableUnit.canAttack() && !isNonCombatCustomUnit(orderableUnit) && !orderableUnit.canUnitAttack()) {
                UnitType unitTypeR = orderableUnit.r();
                if ((unitTypeR instanceof CustomUnitConfig customUnitConfig) && !(customUnitConfig).useAsAttacker) {
                    return false;
                }
                return true;
            }
            return false;
        }
        return false;
    }

    /* JADX INFO: renamed from: b */
    public boolean canUnitEngageTarget(BaseUnit baseUnit, BaseUnit baseUnit2) {
        if (this.isTeamObserver) {
            if (baseUnit instanceof OrderableUnit orderableUnit) {
                if (orderableUnit.hasNoCurrentWaypoint() && PathfindingUtils.a(orderableUnit, baseUnit2)) {
                    return true;
                }
                return false;
            }
            return false;
        }
        if (isCombatCustomUnit(baseUnit) && (baseUnit instanceof OrderableUnit orderableUnit1) && PathfindingUtils.a(orderableUnit1, baseUnit2)) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: i */
    public void renderDebugOverlay(float f) {
        if (!unitCountsUpdated || !GameEngine.getInstance().isDebugTempMode || this.enableScouting || this.canBuild) {
            return;
        }
        GameEngine gameEngine = GameEngine.getInstance();
        BaseUnit[] baseUnitArrA = rwxTeamUnits(); // RWX：本队快照
        int size = Math.min(this.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        for (int i = 0; i < size; i++) {
            BaseUnit baseUnit = baseUnitArrA[i];
            if (baseUnit.team == this && gameEngine.bufferedVisibleWorldRect.b((int) (baseUnit.posX - 200.0f), (int) (baseUnit.posY - 200.0f), (int) (baseUnit.posX + 200.0f), (int) (baseUnit.posY + 200.0f))) {
                if (baseUnit instanceof OrderableUnit) {
                }
                String str = VariableScope.nullOrMissingString;
                float f2 = (baseUnit.posY - gameEngine.viewpointYSnapped) - 60.0f;
                this.debugPaint.b(ArgbColor.a(0, 255, 0));
                if (baseUnit instanceof CommandCenter) {
                    f2 -= 80.0f;
                    str = ((((((str + "Base ( Team:" + this.teamId + " )") + "\nuseTransportsOnThisMap: " + isAttackBlockedByConditions()) + "\nuseHoverTransportsOnThisMap: " + shouldLaunchAttack()) + "\nattackingCount: " + this.unitProductionTimer) + "\ndefendingCount: " + this.unitCount) + "\nnumOfUnitsNeedingTransport: " + countUnitsInGroups()) + "\ntransport: " + this.activeTransporterGroupCount;
                    if (isAggressiveFlagEnabled()) {
                        str = str + "\nTurtling: true";
                    }
                    this.debugPaint.b(ArgbColor.a(255, 255, 255));
                }
                if (str.length() != 0) {
                    for (String str2 : str.split("\n")) {
                        float f3 = baseUnit.posX - gameEngine.viewpointXSnapped;
                        float f4 = f2;
                        float fM = (-this.debugPaint.l()) + this.debugPaint.m();
                        gameEngine.renderGraphicsEngine.k();
                        if (gameEngine.zoom > 1.0f) {
                            gameEngine.restoreZoomTransform();
                            f3 *= gameEngine.zoom;
                            f4 *= gameEngine.zoom;
                            fM /= gameEngine.zoom;
                        }
                        gameEngine.renderGraphicsEngine.a(str2, f3, f4, this.debugPaint);
                        gameEngine.renderGraphicsEngine.l();
                        f2 += fM;
                    }
                }
            }
        }
        for (AIStrategyNode aIStrategyNode : this.strategyNodes) {
            if (gameEngine.bufferedVisibleWorldRect.b((int) (aIStrategyNode.posX - aIStrategyNode.radius), (int) (aIStrategyNode.posY - aIStrategyNode.radius), (int) (aIStrategyNode.posX + aIStrategyNode.radius), (int) (aIStrategyNode.posY + aIStrategyNode.radius))) {
                this.debugPaint.b(getTeamColorArgb());
                gameEngine.renderGraphicsEngine.a(aIStrategyNode.posX - gameEngine.viewpointXSnapped, aIStrategyNode.posY - gameEngine.viewpointYSnapped, aIStrategyNode.radius + 2.0f, this.debugPaint);
                int iA = ArgbColor.a(0, 255, 0);
                String str3 = VariableScope.nullOrMissingString + "\n" + aIStrategyNode.getClass().getSimpleName() + " ( Team:" + this.teamId + " )";
                float f5 = aIStrategyNode.posY - gameEngine.viewpointYSnapped;
                if (aIStrategyNode instanceof BaseZone baseZone) {
                    f5 -= 50.0f;
                    String str4 = (((str3 + "\nState: " + baseZone.stage.name() + "(id:" + baseZone.strategyId + ")") + "\nunsafe: " + baseZone.hasEnemyUnits() + " (" + baseZone.isUnderAttack + ")") + "\nunsafeBaseTimer: " + baseZone.lastTimeReclaimed) + "\nallowedUnits: " + baseZone.reclaimScore;
                    if (baseZone.lastBuiltUnitType != null) {
                        str4 = str4 + "\nlastAttemptedBuilding: " + baseZone.lastBuiltUnitType.getUnitTypeDescriptionShort();
                    }
                    if (baseZone.lastBuiltCustomUnit != null) {
                        str4 = str4 + "\nlastAttemptedBuilding-cannotAffordPrice: " + baseZone.lastBuiltCustomUnit.a(false, true, 4, true);
                    }
                    if (baseZone.lastBuiltCustomUnit2 != null) {
                        str4 = str4 + "\nlastAttemptedBuilding-cannotAffordBy: " + baseZone.lastBuiltCustomUnit2.a(false, true, 4, true);
                    }
                    String str5 = ((((str4 + "\nlastAttemptedBuildingCount: " + baseZone.numberOfLandUnits) + "\nlastAttemptedBuildingFailed: " + baseZone.numberOfAirUnits) + "\nlastUnitAttempt: " + baseZone.debugText + " (" + baseZone.numberOfWaterUnits + " - " + baseZone.numberOfBuildings + ")") + "\nbuildBuildingDelay: " + baseZone.defensiveScore) + "\ncredits: " + Utility.formatNumberWithTwoDecimals(this.credits) + " (x" + Utility.padString(getSpectatorEnergyFactor()) + ")";
                    if (baseZone.stage == BaseZoneStage.Pre) {
                        str5 = str5 + "\nclaimedBaseTimer: " + baseZone.extractorScore;
                    }
                    if (baseZone.waterUnitsScore > 100.0f) {
                        str5 = str5 + "\nabandonedTimer: " + baseZone.waterUnitsScore;
                    }
                    if (baseZone.updateTimer > 0.0f) {
                        str5 = str5 + "\nrequestedBuildersDelay: " + baseZone.updateTimer + " (" + baseZone.lastAttackedTimer + ")";
                    }
                    str3 = (str5 + "\nBuilders: " + baseZone.numberOfFactories) + "\nIdle Builders: " + baseZone.numberOfCombatUnits;
                }
                if (aIStrategyNode instanceof UnitGroup unitGroup) {
                    if (unitGroup.requiresTarget) {
                        str3 = str3 + "\nVIP Mode";
                    }
                    String str6 = (((str3 + "\n" + (unitGroup.isDefensive() ? "Defensive Type" : "Attack Type")) + "\nUnits: " + unitGroup.units.size() + " / " + unitGroup.maxUnits) + "\nStagingForAttack: " + unitGroup.isDefending) + "\nAttackDelay: " + unitGroup.attackDelay;
                    if (unitGroup.defendDuration != 0.0f) {
                        str6 = str6 + "\nStagingTimer: " + unitGroup.defendDuration;
                    }
                    String str7 = str6 + "\nStagingTargetFound: " + unitGroup.isInCombat;
                    if (unitGroup.attackingDuration != 0.0f) {
                        str7 = str7 + "\nattackingFor: " + unitGroup.attackingDuration;
                    }
                    str3 = str7 + "\ncommonMovement: " + unitGroup.getCommonMovementType().name();
                    if (unitGroup.isSeaGroup) {
                        str3 = str3 + " (seaGroup)";
                    }
                    if (unitGroup.unitsNeedingTransport.size() > 0) {
                        str3 = str3 + "\nunitsNeedingTransport:" + unitGroup.unitsNeedingTransport.size();
                    }
                    if (unitGroup.groupName != null) {
                        str3 = str3 + "\nlast action:" + unitGroup.groupName;
                    }
                    if (!unitGroup.isEngaging && !unitGroup.isDefending) {
                        str3 = str3 + "\nnext move:" + ((int) secondsToMinutes(unitGroup.nextMoveTimer)) + "s";
                    }
                }
                if (aIStrategyNode instanceof TransporterGroup transporterGroup) {
                    str3 = ((str3 + "\nUnitsWanted: " + transporterGroup.capacity) + "\nunits: " + transporterGroup.units.size()) + "\nreadyToMoveOut: " + transporterGroup.isWaitingForUnits;
                    if (transporterGroup.unitGroup != null) {
                        str3 = str3 + "\nCurrentlyHelping: " + transporterGroup.unitGroup.strategyId;
                    }
                }
                if (aIStrategyNode instanceof RallyGroup rallyGroup) {
                    str3 = str3 + "\nneedsTransportGroup: " + (rallyGroup).lifetime;
                }
                this.debugPaint.b(getTeamColorArgb());
                for (String str8 : str3.split("\n")) {
                    if (!str8.trim().equals(VariableScope.nullOrMissingString)) {
                        float f6 = aIStrategyNode.posX - gameEngine.viewpointXSnapped;
                        float f7 = f5;
                        float fM2 = (-this.debugPaint.l()) + this.debugPaint.m();
                        gameEngine.renderGraphicsEngine.k();
                        if (gameEngine.zoom > 1.0f) {
                            gameEngine.restoreZoomTransform();
                            f6 *= gameEngine.zoom;
                            f7 *= gameEngine.zoom;
                            fM2 /= gameEngine.zoom;
                        }
                        gameEngine.renderGraphicsEngine.a(str8, f6, f7, this.debugPaint);
                        gameEngine.renderGraphicsEngine.l();
                        f5 += fM2;
                        this.debugPaint.b(iA);
                    }
                }
            }
        }
    }

    /* JADX INFO: renamed from: e */
    public BaseUnit getAnySelectableUnitForTeam(PlayerTeam playerTeam) {
        // RWX：按参数队过滤，走该队快照（rwxTeamUnits 在 PlayerTeam 基类上）
        BaseUnit[] rwxArG = playerTeam.rwxTeamUnits();
        int rwxSzG = Math.min(playerTeam.rwxSnapSize, rwxArG.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, rwxSzG);
        for (int rwxIxG = 0; rwxIxG < rwxSzG; rwxIxG++) {
            BaseUnit baseUnit = rwxArG[rwxIxG];
            if (baseUnit == null) {
                // RWX：快照不变式是 [0,size) 非空；这里再兜一层，
                // 万一重建中途被读到也不会把整局崩掉（曾因此 NPE 崩在换图重进）。
                continue;
            }
            if (baseUnit.team == playerTeam && ((baseUnit instanceof CommandCenter) || baseUnit.isTargetable)) {
                return baseUnit;
            }
        }
        // RWX：按参数队过滤，走该队快照（rwxTeamUnits 在 PlayerTeam 基类上）
        BaseUnit[] rwxArG2 = playerTeam.rwxTeamUnits();
        int rwxSzG2 = Math.min(playerTeam.rwxSnapSize, rwxArG2.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, rwxSzG2);
        for (int rwxIxG2 = 0; rwxIxG2 < rwxSzG2; rwxIxG2++) {
            BaseUnit baseUnit2 = rwxArG2[rwxIxG2];
            if (baseUnit2 == null) {
                continue;
            }
            if (baseUnit2.team == playerTeam && baseUnit2.isBuilder) {
                return baseUnit2;
            }
        }
        return null;
    }

    /** AI 管理链路诊断：每队最多 4 次，进图后每 600 tick 一次。 */
    private int rwxTeamDiagCount = 0;
    /**
     * RWX：自上次诊断以来 zone 资源分的峰值。
     *
     * <p>为什么需要它：{@code resourceScore} 是个锯齿波——每 25 秒（=600 tick）才被累加一次，
     * 累加到 50 就消费掉并清零。而诊断也正好每 600 tick 采一次，两个周期完全重合，
     * 于是每次采样都落在锯齿波的同一个相位上（实测同一个队伍的 {@code resEasy}
     * 四次采样数值一模一样）。只看瞬时值会得出「某队分数恒为 0，卡在门槛」的错误结论，
     * 而那只是混叠。记峰值才反映「这 600 tick 里它到底有没有推进」。
     */
    private float rwxZoneScorePeak = -1.0f;

    /** 每 tick 更新 zone 分数峰值。纯诊断，不参与任何决策，不影响锁步结果。 */
    private void rwxTrackZoneScore() {
        for (AIStrategyNode node : this.strategyNodes) {
            if (node instanceof BaseZone baseZone1) {
                float s = (baseZone1).resourceScore;
                if (s > this.rwxZoneScorePeak) {
                    this.rwxZoneScorePeak = s;
                }
            }
        }
    }

    private void rwxDiagTeam() {
        if (rwxTeamDiagCount >= 4) {
            return;
        }
        GameEngine ge = GameEngine.getInstance();
        // RWX：采样点按队伍错开 97 tick，避免和 600 tick 的 zone 周期共振（见 rwxZoneScorePeak 注释）。
        if (ge == null || ge.isMenuBackgroundMap || (ge.currentTick + this.teamId * 97) % 600 != 0) {
            return;
        }
        rwxTeamDiagCount++;
        int zones = 0;
        float bestScore = -1.0f;
        String builderScan = "";
        for (AIStrategyNode node : this.strategyNodes) {
            if (node instanceof BaseZone baseZone2) {
                zones++;
                if ((baseZone2).resourceScore > bestScore) {
                    bestScore = (baseZone2).resourceScore;
                }
                if (builderScan.isEmpty()) {
                    builderScan = (baseZone2).rwxBuilderScanSummary();
                }
            }
        }
        int buildings = 0;
        StringBuilder unitNames = new StringBuilder();
        BaseUnit[] rwxSnap = rwxTeamUnits();
        int rwxSnapN = Math.min(this.rwxSnapSize, rwxSnap.length);
        for (int i = 0; i < rwxSnapN; i++) {
            BaseUnit u = rwxSnap[i];
            if (u == null || u.isDead || !u.isAlive()) {
                continue;
            }
            UnitType t = u.r();
            if (t == null) {
                continue;
            }
            if (t.isBuildingUnit()) {
                buildings++;
            }
            if (unitNames.length() < 180) {
                if (unitNames.length() > 0) {
                    unitNames.append(',');
                }
                unitNames.append(t.getUnitTypeDescriptionShort());
            }
        }
        io.github.rwx.probe.RwxFullProbe.out("RWX_TEAM_DIAG team=" + this.teamId
                + " tick=" + ge.currentTick + " canBuild=" + this.canBuild
                + " scouting=" + this.enableScouting + " mgrTimer=" + (int) this.aiUnitManagementTimer
                + " choiceDone=" + this.rwxStartingChoiceDone
                + " zones=" + zones + " bestScore=" + (int) bestScore
                + " peakScore=" + (int) this.rwxZoneScorePeak
                + " unitCount=" + this.unitCount
                + " buildings=" + buildings
                + " snapSize=" + this.rwxSnapSize
                + " units=[" + unitNames + "]"
                + " resEasy=" + (int) this.resourceMultiplierEasy
                + " atkEasy=" + (int) this.attackTimerEasy
                + " openFast=" + BaseZone.rwxOpeningFastNow(this)
                + " res={" + rwxTeamCustomResources() + "}"
                + " builderScan{" + builderScan + "}");
        this.rwxZoneScorePeak = -1.0f;
    }

    /**
     * 本队自定义资源库存摘要，形如 {@code EGJ=0,银狮=0}。
     *
     * <p>用于定位「安东星 AI 一栋楼都盖不出来」：安东星全部建筑要 EGJ，
     * 若这里显示 EGJ=0，就证明是资源起点为零导致的死锁，而不是选楼逻辑问题。
     */
    private String rwxTeamCustomResources() {
        StringBuilder sb = new StringBuilder();
        try {
            com.corrodinggames.rts.game.units.custom.condition.StoredResources sr = this.getCustomResources();
            if (sr == null) {
                return "-";
            }
            Object[] arr = sr.b.a();
            for (int i = 0; i < sr.b.size; i++) {
                com.corrodinggames.rts.game.units.custom.condition.StoredResourceEntry e =
                        (com.corrodinggames.rts.game.units.custom.condition.StoredResourceEntry) arr[i];
                if (e == null || e.a == null) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append(',');
                }
                sb.append(e.a.b).append('=').append((int) e.b);
            }
        } catch (Throwable ignored) {
            return "?";
        }
        return sb.length() == 0 ? "-" : sb.toString();
    }

    @Override // com.corrodinggames.rts.game.PlayerTeam
    /* JADX INFO: renamed from: a */
    public void updateTeam(float f) {
        BaseUnit anySelectableUnitForTeam;
        super.updateTeam(f);
        GameEngine gameEngine = GameEngine.getInstance();
        // RWX：AI 周期相位错开。必须放在本方法**所有 return 之前**：
        // 早期 AI 会因 canBuild/enableScouting 直接 return，等真正开始管理时
        // attackTimerEasy 已经累积了几十帧的随机时长，偏移就失效了（实测 7 个 AI
        // 全部撞回同一帧）。放在最前面才能保证初值真的是 0 + shift。
        if (RWX_AI_PHASE && !this.rwxAiPhaseShifted) {
            this.rwxAiPhaseShifted = true;
            // 用 teamId 而不是 getTeamColorId()：后者是「颜色编号」，多个 AI 队伍可以共用
            // 同一个颜色（实测 7 个 AI 全部返回 3），拿它当相位会退化成「还是同帧爆发」。
            int rwxShift = (this.teamId & 15) * 9;
            if (BaseZone.rwxOpeningFastNow(this)) {
                // RWX 2026-12-23：开局加速模式下首轮决策必须在 30 tick 内落地。
                // 原来的相位偏移 attackTimerEasy=(teamId&15)*9 最晚到 135 tick，zone 窗口
                // 25+(teamId&7)*3 也把首轮拖到 20+ tick——首建造令因此落在 64~173 tick。
                // 这里把 9 支队伍铺进 0~24 tick（步长 3）：updateAILogic 在 slot+1 触发、
                // 建出主 zone；zone 窗口在 slot+3 触发（恰好晚 2 tick），首轮建造决策 ≤27 tick。
                // 之后两个计时器各自按 RWX_OPENING_DECISION_TICKS(30) 稳定触发。
                int rwxOpenSlot = (this.teamId % 9) * 3;
                this.attackTimerEasy = BaseZone.RWX_OPENING_DECISION_TICKS - rwxOpenSlot;
                this.attackTimerNormal = 0.0f;
                this.attackTimerHard = (this.teamId & 15) * 12;
                this.attackTimerInsane = (this.teamId & 15) * 12;
                this.resourceMultiplierEasy = BaseZone.RWX_OPENING_DECISION_TICKS - (rwxOpenSlot + 2);
                this.resourceMultiplierNormal = 0.0f;
                rwxShift = rwxOpenSlot;
            } else {
            // 直接赋值而不是累加：AI 真正进入管理阶段时这些计时器往往已经累积了几十帧
            // （canBuild 阶段先 return），累加会让初值跨过阈值 → 全部立刻触发，相位失效。
            this.attackTimerEasy = rwxShift;
            this.attackTimerNormal = 0.0f;
            this.attackTimerHard = (this.teamId & 15) * 12;
            this.attackTimerInsane = (this.teamId & 15) * 12;
            // RWX：zone 计时器必须保持在 25 以上。原版 initializeController() 给的是
            // 50 + teamId*2，就是为了让第一个 tick 立刻跑一次 zone 扫描（否则 AI 开局干等）。
            // 之前这里写成 (teamId&15)*1.5（0～22.5），全部落到阈值以下，
            // 开局要空转最多 25 秒才做第一次建造决策——这就是「开局变慢」的真正原因。
            // 现在写成 25 + shift：既保留「第一个 tick 立即开工」，又保留队伍间的相位错开
            // （超出部分会被下一次触发减掉 25，等价于把相位设成 shift）。
            // RWX：步长 3（最多 7*3=21 < 25，不会连触发两次）。原步长 1.5 在掉帧时
            // f 被夹到 3（一帧顶 3 个单位），相邻队伍的相位差不足一帧，9 队会挤在同一帧
            // 一起跑 zone 扫描/建造决策（GBB 单次 5~24ms，并行 worker 也顶不住帧尖峰）。
            this.resourceMultiplierEasy = 25.0f + ((this.teamId & 7) * 3.0f);
            this.resourceMultiplierNormal = 0.0f;
            }
            io.github.rwx.probe.RwxPerf.out("RWX_AI_PHASE team=" + this.teamId
                    + " shift=" + rwxShift
                    + " easy=" + this.attackTimerEasy
                    + " zone=" + this.resourceMultiplierEasy);
        }
        // RWX：AI 管理链路诊断。进图后每 600 tick 每个 AI 打一次，最多 4 次。
        rwxTrackZoneScore();
        rwxDiagTeam();
        // RWX：开局选择器的 convertTo 在模组里可能写了 10s buildSpeed，
        // 第二个选择器要等 600 tick 才变基地，玩家感知就是「选阵营很慢」。
        // 只对 AI 自己刚下发的开局选择动作临时提高队列建造速率，不改模组配置、
        // 不影响玩家手动选择；命令仍是正常 convertTo，锁步结果一致。
        if (!this.rwxStartingChoiceBoostUntil.isEmpty()) {
            rwxBoostStartingChoiceQueues(gameEngine.currentTick);
        }
        if (!this.rwxOpeningBuilderBoostUntil.isEmpty()) {
            rwxBoostOpeningBuilderQueues(gameEngine.currentTick);
        }
        if (this.canBuild || this.enableScouting) {
            return;
        }
        // RWX 2026-12-22：**单位/建筑池开局就绪**。rebuildUnitMix 原来只在 initializeController()
        // 跑一次（那时队伍单位往往还没生成，池是空的），之后只在 updateCoreLogic（attackTimerHard>250，
        // 即每 250 tick 一次、首次约 tick 200~500）里重建——开局前几百 tick 里 fabricator/building
        // 策略池一直是空的：ACGN 系队伍第一次出兵被拖到 tick 786，非工厂基地队伍则连主 zone 的
        // 「fabricator 优先级」判据都命不中。这里在每 tick 的 AI 入口按 60 tick 节流重建
        // （池 hash 未变直接返回，开销可忽略）。
        this.rwxRebuildUnitPoolsIfNeeded();
        // RWX：开局定阵营/专精。必须放在经济门槛和管理节流之前——
        // 「选择阵营 / 选择专精」是唯一能变成基地的单位，不执行它就没有基地、没有收入，
        // 于是 hasCredits(4100) 永远不成立、整局都不动（用户报的「AI 不选阵营不进行行动」）。
        rwxIssueStartingChoice();
        if (!gameEngine.networkEngine.networkGameActive || (gameEngine.networkEngine.isServer && !gameEngine.replayEngine.j())) {
            if (this.aiUnitManagementTimer > 0.0f) {
                this.aiUnitManagementTimer -= f;
                return;
            }
            this.difficultyLevel = getTeamColorId();
            if (this.enableAirForce && gameEngine.gameTimeMillis > 3000) {
                this.enableAirForce = false;
                BaseUnit[] baseUnitArrA = BaseUnit.bE.a();
                int i = 0;
                int size = BaseUnit.bE.size();
                while (true) {
                    if (i >= size) {
                        break;
                    }
                    BaseUnit baseUnit = baseUnitArrA[i];
                    if (!(baseUnit instanceof DamageZone)) {
                        i++;
                    } else {
                        setDebugKeyState("firstRunDelayed: Found damagingBorder");
                        this.avoidDamageZone = (DamageZone) baseUnit;
                        break;
                    }
                }
            }
            if (this.enableNaval) {
                this.enableNaval = false;
                this.isReadyForAttack = true;
                this.hasSufficientUnitsForAttack = true;
                this.isWaitingForBetterAttackTiming = true;
                this.isAttackAllowed = true;
                BaseUnit anySelectableUnitForTeam2 = getAnySelectableUnitForTeam(this);
                if (anySelectableUnitForTeam2 == null) {
                    setDebugKeyState("firstRun: no command center found");
                }
                if (anySelectableUnitForTeam2 != null) {
                    for (int i2 = 0; i2 < PlayerTeam.TEAM_NEUTRAL; i2++) {
                        PlayerTeam playerTeamK = PlayerTeam.k(i2);
                        if (playerTeamK != null && playerTeamK != this && (anySelectableUnitForTeam = getAnySelectableUnitForTeam(playerTeamK)) != null) {
                            if (!isPathPossibleBetweenPoints(anySelectableUnitForTeam2.posX, anySelectableUnitForTeam2.posY, anySelectableUnitForTeam.posX, anySelectableUnitForTeam.posY, UnitMovementType.LAND)) {
                                this.isReadyForAttack = false;
                            }
                            if (!isPathPossibleBetweenPoints(anySelectableUnitForTeam2.posX, anySelectableUnitForTeam2.posY, anySelectableUnitForTeam.posX, anySelectableUnitForTeam.posY, UnitMovementType.HOVER)) {
                                this.hasSufficientUnitsForAttack = false;
                            }
                        }
                    }
                    Iterator it = gameEngine.tileMap.unitObjects.iterator();
                    while (it.hasNext()) {
                        PointF worldPoint = gameEngine.tileMap.tileToWorldPoint((Point) it.next());
                        if (!isPathPossibleBetweenPoints(anySelectableUnitForTeam2.posX, anySelectableUnitForTeam2.posY, worldPoint.x, worldPoint.y + gameEngine.tileMap.tileWorldSizeY, UnitMovementType.LAND)) {
                            this.isWaitingForBetterAttackTiming = false;
                        }
                        if (!isPathPossibleBetweenPoints(anySelectableUnitForTeam2.posX, anySelectableUnitForTeam2.posY, worldPoint.x, worldPoint.y + gameEngine.tileMap.tileWorldSizeY, UnitMovementType.HOVER)) {
                            this.isAttackAllowed = false;
                        }
                    }
                }
            }
            // RWX 2026-12-23：开局加速期 zone 窗口 = 30 tick，原节奏保持 25 tick。
            float rwxZoneEvery = BaseZone.rwxOpeningFastNow(this) ? BaseZone.RWX_OPENING_DECISION_TICKS : 25.0f;
            this.resourceMultiplierEasy += f;
            this.resourceMultiplierNormal += f;
            if (this.resourceMultiplierEasy > rwxZoneEvery) {
                this.resourceMultiplierEasy -= rwxZoneEvery;
                if (this.resourceMultiplierEasy > rwxZoneEvery) {
                    this.resourceMultiplierEasy = rwxZoneEvery;
                }
                if (this.resourceMultiplierEasy < -1.0f) {
                    this.resourceMultiplierEasy = -1.0f;
                }
                for (AIStrategyNode aIStrategyNode : this.strategyNodes) {
                    if (aIStrategyNode instanceof BaseZone rwxZone) {
                        // RWX：zone 数量多于「每窗口最多处理 2 个」时，没被选中的 zone 分数会无限累加；
                        // 原版把 resourceScore 当时间步长传给 updateZone/updateZoneStrategy（计时器、
                        // 阶段推进都按 ~25/窗口 设计），分数涨到几百上千后 defensiveScore 一次归零、
                        // 建造决策 GBB 每个窗口都重跑（实测 9 队 × 2 zone 每 tick 都在跑 GBB，
                        // 单次 10~24ms + 13 条候选日志 → 帧间隔 40~50ms）。这里封顶并把步长夹回 25。
                        rwxZone.resourceScore = Math.min(100.0f, rwxZone.resourceScore + this.resourceMultiplierNormal);
                    }
                }
                long rwxZoneT = io.github.rwx.probe.RwxPerf.now();
        long rwxZT2 = io.github.rwx.probe.RwxPerf.now(); // RWX：aiZones 内部细分链（aiScan=updateZone, aiStrat=updateZoneStrategy）
                // RWX 2026-12-23：开局加速期 zone 门槛 25（窗口 30 tick，分数累积约 30 ≥25 →
                // 每个窗口都处理一次）；原节奏门槛 50（25/50 交替 → 每 50 tick 处理一次）。
                boolean rwxOpenFast = BaseZone.rwxOpeningFastNow(this);
                float rwxZoneMinScore = rwxOpenFast ? 25.0f : 50.0f;
                for (int i3 = 0; i3 < 2; i3++) {
                    BaseZone baseZone = null;
                    for (AIStrategyNode aIStrategyNode2 : this.strategyNodes) {
                        if (aIStrategyNode2 instanceof BaseZone baseZone2) {
                            if (baseZone == null || baseZone.resourceScore < baseZone2.resourceScore) {
                                baseZone = baseZone2;
                            }
                        }
                    }
                    if (baseZone == null || baseZone.resourceScore < rwxZoneMinScore) {
                        break;
                    }
                    BaseZone baseZone3 = baseZone;
                    // RWX：步长夹到窗口值（一个窗口的累计值），避免积压分数把计时器一步清零。
                    float rwxStep = Math.min(baseZone3.resourceScore, rwxZoneEvery);
                    baseZone3.updateZone(rwxStep);
                    rwxZT2 = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_SCAN, rwxZT2);
                    baseZone3.updateZoneStrategy(rwxStep);
                    rwxZT2 = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_STRAT, rwxZT2);
                    // RWX：诊断开关原来只看环境变量，安卓端 System.getenv 恒为 null，
                    // 于是真机上这条诊断永远不跑——安卓出问题时我们拿不到任何 zone 数据。
                    // 现在环境变量 → rwx-flags.txt 两级都认，安卓写一行 rwx-flags.txt 就能开。
                    if (io.github.rwx.probe.RwxFlags.resolve("RWX_AI_DIAG", "RWX_AI_DIAG") != null) {
                        OrderableUnit rwxDiagBuilder = baseZone3.findAvailableBuilderForDiag();
                        UnitType rwxDiagWant = baseZone3.getBestBuildingToBuild();
                        String rwxDiagLine = "RWX_ZONE primary=" + baseZone3.isPrimary + " combat=" + baseZone3.numberOfCombatUnits + " inZone=" + baseZone3.unitsInZoneSize() + " who=[" + baseZone3.zoneUnitNames() + "] builder=" + (rwxDiagBuilder == null ? "null" : rwxDiagBuilder.r().getUnitTypeDescriptionShort()) + " want=" + (rwxDiagWant == null ? "null" : rwxDiagWant.getUnitTypeDescriptionShort()) + " prio=" + baseZone3.lastFoundBuildingPriority + " refused=" + baseZone3.rwxBuildRefusedTotal();
                        // RWX：原来写 logs/rwx-ai-diag.log 用的是 java.nio.file（Files.writeString/Path.of），
                        // 安卓上这套 API 未必存在（要靠 desugaring），一跑就抛。
                        // 改走引擎日志：安卓写 rwx.log、PC 写 rwx-prof.log，两端都能看。
                        GameEngine.log(rwxDiagLine);
                    }
                    baseZone3.resourceScore = 0.0f;
                }
                io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_ZONES, rwxZoneT);
                this.resourceMultiplierNormal = 0.0f;
            }
            this.attackTimerEasy += f;
            this.attackTimerNormal += f;
            // RWX 2026-12-23：开局加速期 updateAILogic 周期 = 30 tick（与 zone 窗口对齐），
            // 原节奏保持 80 tick。开局队伍只有 2~3 个单位，updateAILogic 很便宜。
            float rwxLogicEvery = BaseZone.rwxOpeningFastNow(this) ? BaseZone.RWX_OPENING_DECISION_TICKS : 80.0f;
            if (this.attackTimerEasy > rwxLogicEvery) {
                long rwxLogicT = io.github.rwx.probe.RwxPerf.now();
                updateAILogic(this.attackTimerNormal);
                io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_LOGIC, rwxLogicT);
                this.attackTimerEasy -= rwxLogicEvery;
                if (this.attackTimerEasy > rwxLogicEvery) {
                    this.attackTimerEasy = rwxLogicEvery;
                }
                if (this.attackTimerEasy < -1.0f) {
                    this.attackTimerEasy = -1.0f;
                }
                this.attackTimerNormal = 0.0f;
            }
            this.attackTimerHard += f;
            this.attackTimerInsane += f;
            if (this.attackTimerHard > 250.0f) {
                long rwxCoreT = io.github.rwx.probe.RwxPerf.now();
                updateCoreLogic(this.attackTimerInsane);
                io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_CORE, rwxCoreT);
                this.attackTimerHard -= 250.0f;
                if (this.attackTimerHard > 250.0f) {
                    this.attackTimerHard = 250.0f;
                }
                if (this.attackTimerHard < -1.0f) {
                    this.attackTimerHard = -1.0f;
                }
                this.attackTimerInsane = 0.0f;
            }
        }
    }

    /* JADX INFO: renamed from: j */
    public float secondsToMilliseconds(float f) {
        return (f / 60.0f) * 1000.0f;
    }

    /* JADX INFO: renamed from: k */
    public float secondsToMinutes(float f) {
        return f / 60.0f;
    }

    /* JADX INFO: renamed from: a */
    public void issueCommand(OrderableUnit orderableUnit, ActionId actionId) {
        Command commandNewCommandForTeam = GameEngine.getInstance().commandController.newCommandForTeam(this);
        commandNewCommandForTeam.addUnitToCommand(orderableUnit);
        commandNewCommandForTeam.setActionId(actionId);
    }

    /* ---------------- 开局定阵营 / 定专精 ---------------- */

    /** 上次扫描开局选择器的 tick。 */
    private long rwxStartingChoiceTick = -1L;
    /**
     * 已经完成整条开局选择链：队伍里不再存在任何「开局选择器」。
     *
     * <p>RWX：这里不能在下发第一条 convertTo 后就永久置 true。这个模组是两段式选择：
     * 「选择阵营」→「选择专精迷你 / MC / 安东星」→ 真正的基地。
     * 旧实现第一条令一发出就锁死，AI 永远停在第二个选择器上，
     * 队伍快照只有选择器、zone 里没有 builder，于是整局不建造也不升级。
     */
    private boolean rwxStartingChoiceDone = false;
    /** 每个选择器实例已经下发过的选择动作，防止同一单位被重复入队。 */
    private final java.util.IdentityHashMap<BaseUnit, String> rwxStartingChoiceIssued =
            new java.util.IdentityHashMap<BaseUnit, String>();
    /** 对应下发 tick；超过重试间隔后允许对同一个选择器再试一次，防止动作静默吞掉。 */
    private final java.util.IdentityHashMap<BaseUnit, Long> rwxStartingChoiceIssuedTick =
            new java.util.IdentityHashMap<BaseUnit, Long>();
    /**
     * 下发时该单位的类型。convertTo 可能复用同一个 BaseUnit 对象、只改类型，
     * 这时旧实例去重会把“已经变成下一段选择器”的对象继续挡 900 tick。
     * 类型变化即视为新选择器，立即允许下一段。
     */
    private final java.util.IdentityHashMap<BaseUnit, UnitType> rwxStartingChoiceIssuedType =
            new java.util.IdentityHashMap<BaseUnit, UnitType>();
    /** 同一个选择器同一动作的重试间隔：10 秒级 convertTo 没走完前不重复入队。 */
    private static final long RWX_STARTING_CHOICE_RETRY_TICKS = 900L;
    /**
     * 开局选择动作的最低建造速率（每 tick 的进度增量）。
     * 0.02 ≈ 50 tick / 0.8 秒完成一次 convertTo；只覆盖模组里 10s 的慢速选择器，
     * 已经瞬发（b >= 1）的动作保持原样。
     */
    private static final float RWX_STARTING_CHOICE_MIN_BUILD_RATE = 0.02f;
    /** 下发开局选择后，持续检查队列并加速的时间窗口。 */
    private static final long RWX_STARTING_CHOICE_BOOST_TICKS = 120L;
    /** 已下发、等待 convertTo 队列出现的单位 -> 加速截止 tick。 */
    private final java.util.IdentityHashMap<BaseUnit, Long> rwxStartingChoiceBoostUntil =
            new java.util.IdentityHashMap<BaseUnit, Long>();
    /** 选择日志条数（限流）。 */
    private int rwxStartingChoiceLogs = 0;

    /**
     * 等待模组 autoTrigger 专用转换的窗口（tick）。
     *
     * <p>有些开局选择器自带 {@code autoTrigger: if self.isControlledByAI() convertTo:...}
     * 的隐藏动作（模组「选择专精安东星」→「人机安东星基地」，AI 版基地带启动资源）。
     * AI 不能抢在它前面用可见选项把这个选择器转换掉，否则会落到玩家版基地——
     * 实测落地后缺 银狮，盖不出重工/轻工 ATS，一兵不出。
     * 等不到（条件不满足等）就按原逻辑照常选，避免永久卡住。
     */
    private static final long RWX_STARTING_AUTOTRIGGER_WAIT_TICKS = 240L;
    private int rwxAutoTriggerWaitLogs = 0;
    /** 未满足可用条件的诊断日志条数（限流）。 */
    private int rwxStartingChoiceBlockLogs = 0;

    /**
     * 开局定阵营 / 定专精。
     *
     * <p>模组的「选择阵营 / 选择专精」是建筑型单位，它的 convertTo 动作会把自己换成
     * 下一级选择器或真正的基地并顺带刷出开局建筑。它是整局唯一的产能来源。
     * 这个整合包里实际是两段链：选择阵营 → 选择专精 → 真正的基地。
     *
     * <p>问题不是动作看不见或不可用 —— 动作就在 AI 的可选列表里。问题是没有任何一条
     * <em>自动选择</em>路径会挑中它：
     * <ul>
     *   <li>{@code ai_isHighPriority} 那条只在部分选择器上标了；</li>
     *   <li>{@code cm()/aiUpgradePriority} 那条整块都在
     *       {@code hasCredits(4100)} 门槛里，而开局只有 4000 且没有收入，
     *       于是永远进不去 —— 这就是「AI 不选阵营、不进行任何行动」的死锁。</li>
     * </ul>
     *
     * <p>这里单独走一条路：只要本队还有「开局选择器」，就从它自己的可选动作里
     * 挑 convertTo 建筑的那个并下发，不看经济门槛、不看管理节流。
     * 同一选择器同一动作由 RWX_STARTING_CHOICE_RETRY_TICKS 限频；整条链只有在
     * 队伍里再也找不到任何选择器时才算完成，确保两段式选阵营能走到真正的基地。
     */
    private void rwxIssueStartingChoice() {
        if (this.rwxStartingChoiceDone) {
            return;
        }
        GameEngine gameEngine = GameEngine.getInstance();
        if (gameEngine == null || gameEngine.currentTick < 2) {
            return;
        }
        long tick = gameEngine.currentTick;
        if (this.rwxStartingChoiceTick >= 0L && tick - this.rwxStartingChoiceTick < 8L) {
            return;
        }
        this.rwxStartingChoiceTick = tick;
        rwxCleanupStartingChoiceIssued();
        boolean anyChooser = false;
        BaseUnit[] rwxAr = rwxTeamUnits();
        int rwxSz = Math.min(this.rwxSnapSize, rwxAr.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, rwxSz);
        // 两趟：先找模组明确标了 isPickableStartingUnit 的「选择阵营」，
        // 找不到再看其它免费 convertTo 建筑的选择器（例如「选择专精MC」）。
        // 这样即使队里同时有普通基地，也不会误把它的升级动作当成选阵营。
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < rwxSz; i++) {
                BaseUnit baseUnit = rwxAr[i];
                if (baseUnit == null || baseUnit.team != this || baseUnit.isDead || !baseUnit.isAlive()) {
                    continue;
                }
                if (!(baseUnit instanceof OrderableUnit)) {
                    continue;
                }
                UnitType unitType = baseUnit.r();
                if (unitType == null || !RwxFactoryKind.isStartingChooser(unitType)) {
                    continue;
                }
                anyChooser = true;
                // RWX：模组给 AI 留了 autoTrigger 的专用 convertTo（如「选择专精安东星」→
                // 「人机安东星基地」），先让引擎自己跑完，别用可见的专精选项抢掉它。
                // 抢掉会让 AI 落到玩家版基地，没有 AI 版自带的启动资源，导致盖不出工厂、不出兵。
                if (unitType instanceof com.corrodinggames.rts.game.units.custom.CustomUnitConfig
                        && ((com.corrodinggames.rts.game.units.custom.CustomUnitConfig) unitType)
                                .rwxHasAutoTriggerConversion()
                        && tick < RWX_STARTING_AUTOTRIGGER_WAIT_TICKS) {
                    if (this.rwxAutoTriggerWaitLogs < 8) {
                        this.rwxAutoTriggerWaitLogs++;
                        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_FACTION_WAIT team=" + this.teamId
                                + " tick=" + tick
                                + " unit=" + unitType.getUnitTypeDescriptionShort()
                                + " reason=has-autoTrigger-convert");
                    }
                    continue;
                }
                // pass 0 只认模组显式标了「开局可选」的单位；pass 1 收其余选择器
                if ((RwxFactoryKind.isPickableStartingChooser(unitType) ? 0 : 1) != pass) {
                    continue;
                }
                OrderableUnit orderable = (OrderableUnit) baseUnit;
                // RWX：convertTo 完成后可能复用同一个 BaseUnit 对象、只把类型换成下一段
                // 选择器。旧逻辑按实例去重，会把新选择器继续挡在 900 tick 重试窗口里，
                // 实测第二段固定在 tick=906。类型变了就清掉旧记录，立即允许下一段。
                UnitType rwxIssuedType = this.rwxStartingChoiceIssuedType.get(orderable);
                if (rwxIssuedType != null && rwxIssuedType != unitType) {
                    this.rwxStartingChoiceIssued.remove(orderable);
                    this.rwxStartingChoiceIssuedTick.remove(orderable);
                    this.rwxStartingChoiceIssuedType.remove(orderable);
                }
                // RWX：同一个选择器实例只要已经下过任意一条选择令，就在重试窗口内整体跳过。
                // 否则「选择专精迷你」会在 A 已入队、B/C 仍可见时继续把 B、C 也入队，
                // 造成一段式单位收到多条互斥 convertTo，表现为部分 AI 卡在 2 个单位。
                Long rwxChooserIssuedTick = this.rwxStartingChoiceIssuedTick.get(orderable);
                if (rwxChooserIssuedTick != null
                        && tick - rwxChooserIssuedTick.longValue() < RWX_STARTING_CHOICE_RETRY_TICKS) {
                    continue;
                }
                ArrayList<AbstractUnitAction> actions;
                try {
                    actions = orderable.getAvailableActions();
                } catch (RuntimeException ignored) {
                    continue;
                }
                if (actions == null) {
                    continue;
                }
                // RWX：先把这一层所有可选阵营/专精收集齐，再按队伍确定性地挑一个。
                // 旧实现直接取动作表第一项，于是 7 个 AI 全选「选择专精迷你 → 迷你基地A」，
                // 用户看到的就是「AI 只会选一个阵营」。这里用 teamId + mapSeed 做确定性散列：
                // 同一张图、同一队伍永远同一选择，联机不会分叉，但不同 AI 会分散到各阵营。
                ArrayList<AbstractUnitAction> rwxFactionActions = RWX_LIST_POOL.borrow();
                ArrayList<UnitType> rwxFactionTargets = RWX_LIST_POOL.borrow();
                try {
                boolean rwxAnyBlocked = false;
                for (AbstractUnitAction action : actions) {
                    if (!(action instanceof CustomAction)) {
                        continue;
                    }
                    CustomActionDef def = ((CustomAction) action).actionDef;
                    if (def == null || def.actionType != BuildType.convert || def.convertTo == null) {
                        continue;
                    }
                    UnitType target;
                    try {
                        target = def.convertTo.c();
                    } catch (RuntimeException ignored) {
                        continue;
                    }
                    if (target == null || !target.isBuildingUnit()) {
                        continue;
                    }
                    boolean rwxVisible;
                    boolean rwxAfford;
                    try {
                        rwxVisible = action.b(baseUnit);
                        rwxAfford = action.canAfford(baseUnit, false);
                    } catch (RuntimeException ignored) {
                        continue;
                    }
                    if (!rwxVisible || !rwxAfford || action.isNotAvailable(baseUnit)) {
                        rwxAnyBlocked = true;
                        continue;
                    }
                    rwxFactionActions.add(action);
                    rwxFactionTargets.add(target);
                }
                if (rwxFactionActions.isEmpty()) {
                    if (rwxAnyBlocked && this.rwxStartingChoiceBlockLogs < 12) {
                        this.rwxStartingChoiceBlockLogs++;
                        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_FACTION_BLOCK unit="
                                + unitType.getUnitTypeDescriptionShort()
                                + " pool=0/visibleOrAfford=false");
                    }
                    continue;
                }
                int rwxPick = ((this.teamId * 31 + this.mapSeed) & 0x7fffffff)
                        % rwxFactionActions.size();
                AbstractUnitAction action = rwxFactionActions.get(rwxPick);
                UnitType target = rwxFactionTargets.get(rwxPick);
                String rwxChoiceKey = String.valueOf(action.getActionIdString())
                        + "->" + String.valueOf(target.getUnitTypeDescriptionShort());
                if (issueUnitAction(orderable, action)) {
                    this.rwxStartingChoiceIssued.put(orderable, rwxChoiceKey);
                    this.rwxStartingChoiceIssuedTick.put(orderable, Long.valueOf(tick));
                    this.rwxStartingChoiceIssuedType.put(orderable, unitType);
                    this.rwxStartingChoiceBoostUntil.put(
                            orderable, Long.valueOf(tick + RWX_STARTING_CHOICE_BOOST_TICKS));
                    // RWX：不能在这里结束整条链。两段式模组发完第一段后，
                    // 新生成的「选择专精XXX」仍然是 starting chooser，必须继续往下选。
                    // 只有扫描到全队没有任何 chooser 时才算完成。
                    // RWX：经验库只采样 1 号 AI 的战绩，口径与结束时的单位统计一致
                    if (io.github.rwx.ai.learn.AiExperienceRecorder.isSampleTeam(this.teamId)) {
                        io.github.rwx.ai.learn.AiExperienceRecorder.noteFaction(
                                target.getUnitTypeDescriptionShort());
                    }
                    if (this.rwxStartingChoiceLogs < 12) {
                        this.rwxStartingChoiceLogs++;
                        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_FACTION team=" + this.teamId
                                + " tick=" + tick
                                + " unit=" + unitType.getUnitTypeDescriptionShort()
                                + " action=" + action.getActionIdString()
                                + " -> " + target.getUnitTypeDescriptionShort()
                                + " pool=" + rwxFactionActions.size() + " pick=" + rwxPick);
                    }
                    return;
                }
                } finally {
                    RWX_LIST_POOL.release(rwxFactionActions);
                    RWX_LIST_POOL.release(rwxFactionTargets);
                }
            }
        }
        // RWX：整条选择链完成的唯一判据是「当前队伍里没有任何开局选择器」。
        // 注意 anyChooser 是在本轮扫描里设置的；如果某个 chooser 的动作暂时不可见 / 买不起，
        // 这里仍是 true，下一轮会继续重试，不会把 AI 永久卡在半路。
        if (!anyChooser) {
            this.rwxStartingChoiceDone = true;
        }
    }

    /**
     * 把 AI 刚下发的开局选择 convertTo 队列临时加速。
     *
     * <p>只改 {@code Projectile.b}（每 tick 建造进度增量），不改动作、不改造价、
     * 不改选择结果。模组里 {@code 选择专精} 常写 {@code buildSpeed:10s}，
     * 这里把它压到约 50 tick 完成，让 AI 更快进入正常建造阶段。
     */
    private void rwxBoostStartingChoiceQueues(long tick) {
        java.util.Iterator<BaseUnit> it = this.rwxStartingChoiceBoostUntil.keySet().iterator();
        while (it.hasNext()) {
            BaseUnit unit = it.next();
            Long until = this.rwxStartingChoiceBoostUntil.get(unit);
            if (unit == null || unit.isDead || !unit.isAlive()
                    || until == null || tick > until.longValue()) {
                it.remove();
                continue;
            }
            if (!(unit instanceof FactoryQueueInterface)) {
                continue;
            }
            FastArrayList<Projectile> queue = ((FactoryQueueInterface) unit).dx();
            if (queue == null || queue.size <= 0) {
                continue;
            }
            for (int i = 0; i < queue.size; i++) {
                Projectile projectile = queue.get(i);
                if (projectile != null && projectile.b > 0.0f
                        && projectile.b < RWX_STARTING_CHOICE_MIN_BUILD_RATE) {
                    projectile.b = RWX_STARTING_CHOICE_MIN_BUILD_RATE;
                }
            }
        }
    }

    /**
     * RWX 2026-12-23：开局期「第一个建造者」队列加速。
     *
     * <p>只对 AI 自己在开局窗口内下的<b>第一条建造者令</b>生效，只把该工厂队列<b>队首</b>
     * 那一条的进度下限抬到 {@link #RWX_STARTING_CHOICE_MIN_BUILD_RATE}（与开局选择器加速同一口径），
     * 不改模组 buildSpeed、不改造价、不影响玩家，也不触碰后续队列项。
     * 目的：ACGN 这类「工厂产建造者」的阵营，第一栋楼之前还要干等建造者造完（实测 ~200 tick）。
     */
    private static final boolean RWX_AI_OPENING_BOOST_BUILDER = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_OPENING_BOOST_BUILDER", "rwx.openingBoostBuilder", true);
    private final java.util.IdentityHashMap<BaseUnit, Long> rwxOpeningBuilderBoostUntil =
            new java.util.IdentityHashMap<BaseUnit, Long>();
    private boolean rwxOpeningBuilderBoosted = false;

    /** 建造者令成功进队后调用；每队整局最多登记一次，且只在开局窗口内。 */
    public void rwxNoteOpeningBuilderQueued(BaseUnit factory, long tick) {
        if (factory == null || this.rwxOpeningBuilderBoosted || !RWX_AI_OPENING_BOOST_BUILDER) {
            return;
        }
        if (!BaseZone.rwxOpeningFastNow(this)) {
            return;
        }
        this.rwxOpeningBuilderBoosted = true;
        this.rwxOpeningBuilderBoostUntil.put(factory, Long.valueOf(tick + RWX_STARTING_CHOICE_BOOST_TICKS));
    }

    private void rwxBoostOpeningBuilderQueues(long tick) {
        java.util.Iterator<BaseUnit> it = this.rwxOpeningBuilderBoostUntil.keySet().iterator();
        while (it.hasNext()) {
            BaseUnit unit = it.next();
            Long until = this.rwxOpeningBuilderBoostUntil.get(unit);
            if (unit == null || unit.isDead || !unit.isAlive()
                    || until == null || tick > until.longValue()) {
                it.remove();
                continue;
            }
            if (!(unit instanceof FactoryQueueInterface)) {
                continue;
            }
            FastArrayList<Projectile> queue = ((FactoryQueueInterface) unit).dx();
            if (queue == null || queue.size <= 0) {
                continue;
            }
            Projectile projectile = queue.get(0);
            if (projectile != null && projectile.b > 0.0f
                    && projectile.b < RWX_STARTING_CHOICE_MIN_BUILD_RATE) {
                projectile.b = RWX_STARTING_CHOICE_MIN_BUILD_RATE;
            }
        }
    }

    /** 清理已经死亡或不再属于开局选择器的实例，避免 IdentityHashMap 长局累积。 */
    private void rwxCleanupStartingChoiceIssued() {
        if (this.rwxStartingChoiceIssued.isEmpty()) {
            return;
        }
        java.util.Iterator<BaseUnit> it = this.rwxStartingChoiceIssued.keySet().iterator();
        while (it.hasNext()) {
            BaseUnit u = it.next();
            if (u == null || u.isDead || !RwxFactoryKind.isStartingChooser(u.r())) {
                it.remove();
                this.rwxStartingChoiceIssuedTick.remove(u);
                this.rwxStartingChoiceIssuedType.remove(u);
            }
        }
    }

    /* ---------------- 升级机会：按可升级建筑数与选项造价，不看收入 ---------------- */

    private static final int RWX_UPGRADE_BASE_PCT =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_UPGRADE_BASE_PCT", 12, 0, 100);
    private static final int RWX_UPGRADE_PER_BUILDING_PCT =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_UPGRADE_PER_BUILDING_PCT", 12, 0, 50);
    private static final int RWX_UPGRADE_PRICE_SCALE =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_UPGRADE_PRICE_SCALE", 4000, 1, 1000000);
    private static final int RWX_UPGRADE_MAX_PRICE_PCT =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_UPGRADE_MAX_PRICE_PCT", 70, 0, 100);
    private static final int RWX_UPGRADE_MAX_PCT =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_UPGRADE_MAX_PCT", 90, 1, 100);
    /** 每次评估最多下发几个升级令，避免一帧把全队资源吃光。 */
    private static final int RWX_UPGRADE_MAX_PER_TICK = 4;
    private static int rwxUpgradeLogCount = 0;

    /**
     * 统计本队当前可用的升级选项。
     *
     * <p>判据只有两个：能升级的建筑有几个、这些选项加起来多贵。
     * <b>不看存款 / 收入</b>——原来整段挂在 hasCredits(4100) 上，
     * 开局 4000 且没收入时永远进不去，AI 因此不升级也不选阵营。
     *
     * @return {@code [可升级建筑数, 选项加权资源造价总和]}
     */
    private float[] rwxUpgradeOpportunity() {
        float[] out = new float[]{0.0f, 0.0f};
        BaseUnit[] arr = rwxTeamUnits();
        int n = Math.min(this.rwxSnapSize, arr.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, n);
        for (int i = 0; i < n; i++) {
            BaseUnit u = arr[i];
            if (u == null || u.team != this || u.isDead || !u.isAlive()
                    || !(u instanceof OrderableUnit)) {
                continue;
            }
            OrderableUnit ou = (OrderableUnit) u;
            ActionId id = ou.cm();
            if (!AbstractUnitAction.isActionIdSpecified(id)) {
                continue;
            }
            AbstractUnitAction action;
            try {
                action = ou.validateActionId(id);
            } catch (RuntimeException ignored) {
                continue;
            }
            if (action == null || action.isAiDisabled(ou)
                    || action.getActionType() == ActionType.targetGround
                    || action.isNotAvailable(ou)
                    || !action.b(ou) || !action.canAfford(u, false)) {
                continue;
            }
            out[0] += 1.0f;
            out[1] += rwxActionPriceScore(action);
        }
        return out;
    }

    /** 动作的加权资源造价：credits + 自定义资源 × 稀缺权重，只做数值折算，不读收入。 */
    private static float rwxActionPriceScore(AbstractUnitAction action) {
        if (action == null) {
            return 0.0f;
        }
        // RWX：不再为两项造价 new UnitPrice[2]（JFR 采样热点之一），直接分别累加。
        double cost = rwxPriceScore(action.getPrice()) + rwxPriceScore(action.getAdditionalCost());
        if (cost > 1000000.0d) {
            cost = 1000000.0d;
        }
        return (float) cost;
    }

    /** 单项造价的加权折算（credits + 自定义资源 × 稀缺权重）。 */
    private static double rwxPriceScore(UnitPrice price) {
        if (price == null) {
            return 0.0d;
        }
        double cost = Math.max(0.0d, price.b);
        if (price.k != null && price.k.b != null) {
            Object[] entries = price.k.b.a();
            int size = Math.min(price.k.b.size, entries == null ? 0 : entries.length);
            for (int i = 0; i < size; i++) {
                Object entry = entries[i];
                if (entry instanceof com.corrodinggames.rts.game.units.custom.condition.StoredResourceEntry storedResourceEntry) {
                    com.corrodinggames.rts.game.units.custom.condition.StoredResourceEntry res =
                            storedResourceEntry;
                    // 与 AiEconomy 用同一套权重：模组标了 valueInStats 的稀缺资源更贵
                    cost += Math.max(0.0d, res.b) * AiEconomy.resourceWeight(res.a);
                }
            }
        }
        return cost;
    }

    /* JADX INFO: renamed from: l */
    public void updateSpecialUnits(float f) {
        // RWX：1411：本队快照替代全场遍历（谓词保留作保险）
        BaseUnit[] rwxAr1411 = rwxTeamUnits();
        int rwxSz1411 = Math.min(this.rwxSnapSize, rwxAr1411.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, rwxSz1411);
        for (int rwxIx1411 = 0; rwxIx1411 < rwxSz1411; rwxIx1411++) {
            BaseUnit baseUnit = rwxAr1411[rwxIx1411];
            if (baseUnit.team == this && (baseUnit instanceof OrderableUnit) && isEligibleUnitForRandomSelection(baseUnit)) {
                OrderableUnit orderableUnit = (OrderableUnit) baseUnit;
                if (orderableUnit instanceof AttackSubmarine) {
                    boolean z = false;
                    BaseUnit commandOrAttackTarget = orderableUnit.getCommandOrAttackTarget();
                    if (commandOrAttackTarget != null && orderableUnit.isWithinEngagementRange(commandOrAttackTarget)) {
                        z = !commandOrAttackTarget.isTouchingWater();
                    }
                    boolean z2 = !orderableUnit.Q();
                    if (z && z != z2) {
                        issueCommand(orderableUnit, AttackSubmarine.j.getActionId());
                    }
                    if (!z && z != z2) {
                        issueCommand(orderableUnit, AttackSubmarine.k.getActionId());
                    }
                }
                if (orderableUnit instanceof AmphibiousJet) {
                    boolean z3 = true;
                    BaseUnit commandOrAttackTarget2 = orderableUnit.getCommandOrAttackTarget();
                    if (commandOrAttackTarget2 != null && orderableUnit.isWithinEngagementRange(commandOrAttackTarget2)) {
                        z3 = !commandOrAttackTarget2.Q();
                    }
                    boolean z4 = !orderableUnit.Q();
                    if (z3 && z3 != z4) {
                        issueCommand(orderableUnit, AmphibiousJet.y.getActionId());
                    }
                    if (!z3 && z3 != z4) {
                        issueCommand(orderableUnit, AmphibiousJet.z.getActionId());
                    }
                }
                if (orderableUnit.be() == UnitBehaviorType.bomber && orderableUnit.hasNoCurrentWaypoint() && orderableUnit.getCommandOrAttackTarget() != null) {
                    Command commandNewCommandForTeam = GameEngine.getInstance().commandController.newCommandForTeam(this);
                    commandNewCommandForTeam.addUnitToCommand(orderableUnit);
                    commandNewCommandForTeam.setAttackTarget(orderableUnit.getCommandOrAttackTarget());
                }
            }
        }
    }

    /* JADX INFO: renamed from: c */
    public AttackMode getAttackModeForUnit(OrderableUnit orderableUnit) {
        if (orderableUnit.aS()) {
            boolean z = true;
            if (orderableUnit.canUnitAttack()) {
                z = false;
            }
            if (isNonCombatCustomUnit(orderableUnit)) {
                z = false;
            }
            if (z) {
                if (this.isAggressive) {
                    return AttackMode.aggressive;
                }
                return AttackMode.outOfRange;
            }
        }
        return AttackMode.onlyInRange;
    }

    /* JADX INFO: renamed from: ap */
    public ArrayList getReusableList() {
        ArrayList list = tempUnitList.get();
        list.clear();
        return list;
    }

    /* JADX INFO: renamed from: d */
    public void onUnitPreUpdate(OrderableUnit orderableUnit) {
        Iterator it = this.aiBehaviors.iterator();
        while (it.hasNext()) {
            ((AIBehavior) it.next()).onUnitAdded(this, orderableUnit);
        }
    }

    /* JADX INFO: renamed from: e */
    public void onUnitPostUpdate(OrderableUnit orderableUnit) {
        Iterator it = this.aiBehaviors.iterator();
        while (it.hasNext()) {
            ((AIBehavior) it.next()).onUnitRemoved(this, orderableUnit);
        }
    }

    /* JADX INFO: renamed from: m */
    public void updateCoreLogic(float f) {
        boolean z;
        BaseUnit randomIdleUnit;
        GameEngine gameEngine = GameEngine.getInstance();
        // RWX 2026-12-20：工厂池变化时重建单位池（单位池来自工厂可产，不再遍历注册表）
        this.rwxRebuildUnitPoolsIfNeeded();
        this.buildPreferenceCache.clearBuildingCaches();
        Iterator it = this.aiBehaviors.iterator();
        while (it.hasNext()) {
            ((AIBehavior) it.next()).updateCore(secondsToMilliseconds(f), this);
        }
        int i = 0;
        BaseUnit[] baseUnitArrA = rwxTeamUnits(); // RWX：本队快照
        int size = Math.min(this.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        for (int i2 = 0; i2 < size; i2++) {
            BaseUnit baseUnit = baseUnitArrA[i2];
            if (baseUnit.team == this && !baseUnit.u()) {
                i++;
                if (baseUnit instanceof OrderableUnit orderableUnit) {
                    if (!orderableUnit.isVisible) {
                        orderableUnit.isVisible = true;
                        onUnitPreUpdate(orderableUnit);
                    }
                    if (baseUnit.transportContainer == null) {
                        BaseZone baseZone = orderableUnit.aC;
                        orderableUnit.aC = findNearestZoneForUnit(orderableUnit);
                        if (orderableUnit.aC != null && baseZone != orderableUnit.aC) {
                            if (orderableUnit.bI()) {
                                orderableUnit.aD = isPathPossibleBetweenPoints(baseUnit.posX, baseUnit.posY, orderableUnit.aC.posX, orderableUnit.aC.posY, UnitMovementType.LAND);
                                if (!orderableUnit.aD && orderableUnit.r().p()) {
                                    orderableUnit.aD = isPathPossibleBetweenPoints(baseUnit.posX, baseUnit.posY + 15.0f, orderableUnit.aC.posX, orderableUnit.aC.posY, UnitMovementType.LAND);
                                }
                            } else {
                                orderableUnit.aD = isPathPossibleBetweenPoints(baseUnit.posX, baseUnit.posY, orderableUnit.aC.posX, orderableUnit.aC.posY, UnitMovementType.LAND);
                            }
                        }
                    }
                }
            }
        }
        long rwxSpT = io.github.rwx.probe.RwxPerf.now();
        updateSpecialUnits(f);
        long rwxModeT = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_SPECIAL, rwxSpT);
        // RWX：1536：本队快照替代全场遍历（谓词保留作保险）
        BaseUnit[] rwxAr1536 = rwxTeamUnits();
        int rwxSz1536 = Math.min(this.rwxSnapSize, rwxAr1536.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, rwxSz1536);
        for (int rwxIx1536 = 0; rwxIx1536 < rwxSz1536; rwxIx1536++) {
            BaseUnit baseUnit2 = rwxAr1536[rwxIx1536];
            if (baseUnit2.team == this && (baseUnit2 instanceof OrderableUnit)) {
                OrderableUnit orderableUnit2 = (OrderableUnit) baseUnit2;
                AttackMode attackModeForUnit = getAttackModeForUnit(orderableUnit2);
                if (orderableUnit2.attackMode != attackModeForUnit && isEligibleUnitForRandomSelection(orderableUnit2)) {
                    Command commandNewCommandForTeam = gameEngine.commandController.newCommandForTeam(this);
                    commandNewCommandForTeam.addUnitToCommand(orderableUnit2);
                    commandNewCommandForTeam.setAttackMode(attackModeForUnit);
                }
                if (orderableUnit2.canUnitAttack() && orderableUnit2.isExperimental() && orderableUnit2.aB == null && isEligibleUnitForRandomSelection(orderableUnit2)) {
                    UnitGroup.createHuntGroup(this, orderableUnit2);
                }
            }
        }
        io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_MODE, rwxModeT);
        if (i == 0 && !this.isTeamObserver) {
            this.enableScouting = true;
        }
        this.attackTimersUpdateCounter = Utility.moveTowardsZero(this.attackTimersUpdateCounter, f);
        this.globalTimer = Utility.moveTowardsZero(this.globalTimer, f);
        if (isInsaneDifficulty()) {
            this.globalTimer = Utility.moveTowardsZero(this.globalTimer, 4.0f * f);
        }
        if (this.globalTimer == 0.0f) {
            int i3 = 0;
            for (AIStrategyNode aIStrategyNode : this.activeStrategies) {
                if ((aIStrategyNode instanceof BaseZone baseZone) && (baseZone).stage == BaseZoneStage.Pre) {
                    i3++;
                }
            }
            boolean z2 = false;
            if (i3 > 2) {
                z2 = true;
            }
            if (z2) {
                this.globalTimer = 300.0f;
            } else {
                PointF randomUnitTilePosition = getRandomUnitTilePosition();
                if (randomUnitTilePosition != null) {
                    randomUnitTilePosition.y += gameEngine.tileMap.tileWorldSizeY;
                    if (findZoneContainingPoint(randomUnitTilePosition.x, randomUnitTilePosition.y) == null && isSafePointForOutpost(randomUnitTilePosition)) {
                        this.globalTimer = 2000.0f;
                        BaseZone baseZone2 = new BaseZone(this, randomUnitTilePosition.x, randomUnitTilePosition.y);
                        baseZone2.radius = 360.0f;
                        baseZone2.stage = BaseZoneStage.Pre;
                        baseZone2.zoneType = BaseZoneType.ResourceOutpost;
                        this.mapSeed++;
                    }
                }
            }
        }
        if (this.attackTimersUpdateCounter == 0.0f) {
            this.attackTimersUpdateCounter = 100.0f;
            int i4 = 0;
            for (AIStrategyNode aIStrategyNode2 : this.activeStrategies) {
                if ((aIStrategyNode2 instanceof BaseZone baseZone) && (baseZone).zoneType == BaseZoneType.ForwardOutpost) {
                    i4++;
                }
            }
            if (i4 < 3 && (randomIdleUnit = getRandomIdleUnit()) != null) {
                PointF pointF = this.rwxScratchPoint;
                pointF.x = randomIdleUnit.posX;
                pointF.y = randomIdleUnit.posY;
                if (pointF != null && findZoneContainingPoint(pointF.x, pointF.y) == null && assignTaskToUnitType(pointF)) {
                    this.attackTimersUpdateCounter = 5000.0f;
                    BaseZone baseZone3 = new BaseZone(this, pointF.x, pointF.y);
                    baseZone3.radius = 310.0f;
                    baseZone3.stage = BaseZoneStage.Pre;
                    baseZone3.zoneType = BaseZoneType.ForwardOutpost;
                    this.mapSeed++;
                }
            }
        }
        this.buildingCount = 0;
        this.unitProductionTimer = 0;
        this.unitCount = 0;
        BaseUnit[] baseUnitArrA2 = rwxTeamUnits(); // RWX：本队快照
        int size2 = Math.min(this.rwxSnapSize, baseUnitArrA2.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size2);
        for (int i5 = 0; i5 < size2; i5++) {
            BaseUnit baseUnit3 = baseUnitArrA2[i5];
            if (baseUnit3.team == this && (baseUnit3 instanceof OrderableUnit)) {
                OrderableUnit orderableUnit3 = (OrderableUnit) baseUnit3;
                if (!baseUnit3.bI()) {
                    if (orderableUnit3.aB != null && orderableUnit3.aB.isDefensive()) {
                        this.unitCount++;
                    } else if (isCombatCustomUnit(orderableUnit3) && !orderableUnit3.isActive) {
                        if (orderableUnit3.getMovementType() == UnitMovementType.WATER) {
                            this.buildingCount++;
                        } else {
                            this.unitProductionTimer++;
                        }
                    }
                }
            }
        }
        this.resourceMultiplierHard = Utility.moveTowardsZero(this.resourceMultiplierHard, f);
        this.resourceMultiplierInsane += f;
        if (this.resourceMultiplierHard == 0.0f) {
            int i6 = 0;
            int i7 = 0;
            int i8 = 0;
            int i9 = 0;
            // RWX：1638：本队快照替代全场遍历（谓词保留作保险）
            BaseUnit[] rwxAr1638 = rwxTeamUnits();
            int rwxSz1638 = Math.min(this.rwxSnapSize, rwxAr1638.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, rwxSz1638);
            for (int rwxIx1638 = 0; rwxIx1638 < rwxSz1638; rwxIx1638++) {
                BaseUnit baseUnit4 = rwxAr1638[rwxIx1638];
                if (baseUnit4.team == this && baseUnit4.isAlive()) {
                    if (((baseUnit4 instanceof LandFactory) || (baseUnit4 instanceof AirFactory) || (baseUnit4 instanceof SeaFactory)) && (baseUnit4 instanceof AirFactory)) {
                        i7++;
                        if (((AirFactory) baseUnit4).getUpgradeLevel() > 1) {
                            i6++;
                        }
                    }
                    if (baseUnit4.r().p()) {
                        i8++;
                        if (AbstractUnitAction.isActionIdSpecified(baseUnit4.cm())) {
                            i9++;
                        }
                    }
                }
            }
        }

            // RWX：高优先级动作（含模组标了 ai_isHighPriority 的开局选择）不受升级机会门槛限制
            {
                // RWX 2026-12-23：建造者锁——建筑自身的建造/刷兵动作（如 安东星基地 [action_星港]、
                // 建筑 hiddenAction_AI生产 spawnUnits）不经过 BaseZone/tryBuildUnit/buildUnit，
                // 锁定时必须在这里跳过“会新增建造者”的动作（convertTo 1→1 不算）。
                final boolean rwxLockedNow = this.rwxIsBuilderLocked(gameEngine == null ? 0L : gameEngine.currentTick);
                // RWX：1655：本队快照替代全场遍历（谓词保留作保险）
                BaseUnit[] rwxAr1655 = rwxTeamUnits();
                int rwxSz1655 = Math.min(this.rwxSnapSize, rwxAr1655.length);
                io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, rwxSz1655);
                for (int rwxIx1655 = 0; rwxIx1655 < rwxSz1655; rwxIx1655++) {
                    BaseUnit baseUnit5 = rwxAr1655[rwxIx1655];
                    if (baseUnit5.team == this && (baseUnit5 instanceof OrderableUnit)) {
                        OrderableUnit orderableUnit4 = (OrderableUnit) baseUnit5;
                        if (orderableUnit4.hasAiHighPriorityAction()) {
                            ArrayList<AbstractUnitAction> arrayListN = orderableUnit4.getAvailableActions();
                            ArrayList reusableList = getReusableList();
                            for (AbstractUnitAction abstractUnitAction : arrayListN) {
                                // RWX 2026-12-20：模组里 ai_isDisabled:true 的动作（如 ACGN 的步兵排/重武器排）
                                // 不能再被高优先级循环选中——否则 AI 无视禁用反复往队列里塞，队列被塞爆。
                                // RWX 2026-12-21：被条件锁定的动作（[action_*] isLocked/isLockedAlt/isLockedAlt2，
                                // UI 显示 Locked）同样不能进候选，否则随机元素可能抽中锁定动作白白消耗本轮机会。
                                // RWX 2026-12-23：建造者锁——锁定时跳过建造/刷出建造者类型的动作。
                                if (abstractUnitAction.isAiHighPriority(orderableUnit4)
                                        && !abstractUnitAction.isAiDisabled(orderableUnit4)
                                        && !abstractUnitAction.isNotAvailable(orderableUnit4)
                                        && !(rwxLockedNow && rwxActionBuildsOrSpawnsBuilder(abstractUnitAction))) {
                                    reusableList.add(abstractUnitAction);
                                }
                            }
                            // RWX 2026-12-20：队列已有内容时不再重复下高优先级动作。
                            // 旧实现每轮（updateCoreLogic）对每栋建筑都发一条命令，不看队列——
                            // 实测 ACGN总部T3 单厂队列 534 项、全队排队 10 万单位，单位数被顶到 1406
                            // （上限 1000）后，船厂 canBuild_*（QueueUnitAction 属于高优先级）全被
                            // 单位上限静默拒收 → 升级后的船厂不造单位。现在只在队列空闲时发一条。
                            boolean rwxQueueBusy = false;
                            try {
                                if (orderableUnit4 instanceof com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface factoryQueueInterface) {
                                    com.corrodinggames.rts.gameFramework.utility.FastArrayList rwxQ =
                                            (factoryQueueInterface).dx();
                                    rwxQueueBusy = rwxQ != null && rwxQ.size > 0;
                                }
                            } catch (Throwable ignored) {
                            }
                            if (reusableList.size() > 0 && !rwxQueueBusy) {
                                issueUnitAction(orderableUnit4, (AbstractUnitAction) AIUnitActionUtils.getRandomElement(reusableList));
                            }
                        }
                    }
                }
            }
            // RWX：升级权重 = 可升级建筑数（正向）+ 选项造价总和（负向），不看收入 / 存款
            float[] rwxUpgrade = rwxUpgradeOpportunity();
            if (rwxUpgrade[0] > 0.0f) {
                float rwxChance;
                if (io.github.rwx.ai.node.UpgradeDecisionNode.isNodePathOn()) {
                    // 节点化示范路径：概率由独立的、可单测的决策节点计算（数值与旧公式等价）。
                    io.github.rwx.ai.node.AiBlackboard rwxBoard =
                            new io.github.rwx.ai.node.AiBlackboard(this.teamId,
                                    com.corrodinggames.rts.gameFramework.GameEngine.getInstance().gameTimeMillis);
                    rwxBoard.upgradeCount = rwxUpgrade[0];
                    rwxBoard.upgradePriceSum = rwxUpgrade[1];
                    new io.github.rwx.ai.node.UpgradeDecisionNode().tick(rwxBoard, rwxBoard.nowMs);
                    rwxChance = rwxBoard.upgradeChancePct;
                } else {
                    // 旧路径（默认）：保持原有数值行为，随时可回退。
                    rwxChance = RWX_UPGRADE_BASE_PCT
                            + Math.min(12.0f, rwxUpgrade[0]) * RWX_UPGRADE_PER_BUILDING_PCT
                            - Math.min(RWX_UPGRADE_MAX_PRICE_PCT,
                                    (rwxUpgrade[1] / RWX_UPGRADE_PRICE_SCALE) * 10.0f);
                    if (rwxChance < 3.0f) {
                        rwxChance = 3.0f;
                    }
                    if (rwxChance > RWX_UPGRADE_MAX_PCT) {
                        rwxChance = RWX_UPGRADE_MAX_PCT;
                    }
                }
                int rwxIssued = 0;
                BaseUnit[] rwxAr1676 = rwxTeamUnits();
                int rwxSz1676 = Math.min(this.rwxSnapSize, rwxAr1676.length);
                io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, rwxSz1676);
                for (int rwxIx1676 = 0; rwxIx1676 < rwxSz1676; rwxIx1676++) {
                    BaseUnit baseUnit6 = rwxAr1676[rwxIx1676];
                    if (baseUnit6.team == this && (baseUnit6 instanceof OrderableUnit)) {
                        OrderableUnit orderableUnit5 = (OrderableUnit) baseUnit6;
                        ActionId actionIdCm = orderableUnit5.cm();
                        if (!AbstractUnitAction.isActionIdSpecified(actionIdCm)) {
                            continue;
                        }
                        if (Utility.getRandomInt(100) >= rwxChance) {
                            continue;
                        }
                        // RWX：不再随机换一个动作。前面机会评估统计的就是 cm() 指向的
                        // 那个可升级选项；换令后 validateActionId 往往变成另一个不可用的动作，
                        // 结果机会算到了、令却一次也没发出去（压测里 chance=19% 仍 issued=0）。
                        boolean z4 = false;
                        AbstractUnitAction abstractUnitActionA = orderableUnit5.validateActionId(actionIdCm);
                        if (abstractUnitActionA != null) {
                            if (abstractUnitActionA.isAiDisabled(orderableUnit5)) {
                                z4 = true;
                            }
                            if (abstractUnitActionA.getActionType() == ActionType.targetGround) {
                                z4 = true;
                            }
                            if (!abstractUnitActionA.b(orderableUnit5)) {
                                z4 = true;
                            }
                            // RWX 2026-12-21：锁定动作不升级（UI 显示 Locked 的升级选项 AI 也不点）
                            if (abstractUnitActionA.isNotAvailable(orderableUnit5)) {
                                z4 = true;
                            }
                            if (!abstractUnitActionA.canAfford((BaseUnit) orderableUnit5, false)) {
                                z4 = true;
                            }
                            // RWX 2026-12-23：建造者锁——锁定时不点“会新增建造者”的升级/刷兵动作。
                            if (this.rwxIsBuilderLocked(gameEngine == null ? 0L : gameEngine.currentTick)
                                    && rwxActionBuildsOrSpawnsBuilder(abstractUnitActionA)) {
                                z4 = true;
                            }
                        } else {
                            z4 = true;
                        }
                        if (!z4) {
                            issueCommand(orderableUnit5, actionIdCm);
                            processAIVariable(orderableUnit5, abstractUnitActionA.getPrice(), true);
                            this.resourceMultiplierHard = 900.0f;
                            this.resourceMultiplierInsane = 0.0f;
                            rwxIssued++;
                            if (rwxIssued >= RWX_UPGRADE_MAX_PER_TICK) {
                                break;
                            }
                        }
                    }
                }
                if (rwxUpgradeLogCount < 8) {
                    rwxUpgradeLogCount++;
                    io.github.rwx.probe.RwxFullProbe.out("RWX_AI_UPGRADE chance=" + (int) rwxChance
                            + " count=" + (int) rwxUpgrade[0]
                            + " priceSum=" + (int) rwxUpgrade[1]
                            + " issued=" + rwxIssued);
                }
            }
        for (AIStrategyNode aIStrategyNode3 : this.strategyNodes) {
            if (aIStrategyNode3 instanceof AIUnitGroupBase aIUnitGroupBase) {
                (aIUnitGroupBase).updateCore(f);
            }
        }
    }

    /* JADX INFO: renamed from: a */
    public boolean issueUnitAction(OrderableUnit orderableUnit, AbstractUnitAction abstractUnitAction) {
        GameEngine gameEngine = GameEngine.getInstance();
        // RWX 2026-12-21：锁定动作（isNotAvailable）不得由 AI 点进队列
        if (!abstractUnitAction.isNotAvailable(orderableUnit) && abstractUnitAction.b(orderableUnit) && abstractUnitAction.canAfford((BaseUnit) orderableUnit, false)) {
            Command commandNewCommandForTeam = gameEngine.commandController.newCommandForTeam(this);
            commandNewCommandForTeam.addUnitToCommand(orderableUnit);
            commandNewCommandForTeam.setActionId(abstractUnitAction.getQueueId());
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: a */
    public boolean pathCheck(OrderableUnit orderableUnit, AbstractUnitAction abstractUnitAction, PointF pointF, BaseUnit baseUnit) {
        GameEngine gameEngine = GameEngine.getInstance();
        // RWX 2026-12-21：锁定动作不得由 AI 点进队列
        if (!abstractUnitAction.isNotAvailable(orderableUnit) && abstractUnitAction.b(orderableUnit) && abstractUnitAction.canAfford((BaseUnit) orderableUnit, false)) {
            Command commandNewCommandForTeam = gameEngine.commandController.newCommandForTeam(this);
            commandNewCommandForTeam.addUnitToCommand(orderableUnit);
            commandNewCommandForTeam.setActionTarget(abstractUnitAction.getQueueId(), pointF, baseUnit);
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: aq */
    public void checkZoneIntegrity() {
        for (AIStrategyNode aIStrategyNode : this.strategyNodes) {
            if (aIStrategyNode instanceof BaseZone baseZone) {
                (baseZone).fixOverlaps();
            }
        }
        for (AIStrategyNode aIStrategyNode2 : this.strategyNodes) {
            for (AIStrategyNode aIStrategyNode3 : this.strategyNodes) {
                if (aIStrategyNode2 != aIStrategyNode3 && aIStrategyNode2.strategyId == aIStrategyNode3.strategyId) {
                    GameEngine.logErrorColored("Id overlap on:" + aIStrategyNode2.strategyId);
                    GameEngine.logErrorColored("zone x:" + aIStrategyNode2.posX);
                    GameEngine.logErrorColored("zone y:" + aIStrategyNode2.posY);
                    GameEngine.logErrorColored("zone radius:" + aIStrategyNode2.radius);
                    GameEngine.logErrorColored("zone type:" + aIStrategyNode2.getClass().getName());
                }
            }
        }
        int i = 0;
        Iterator it = this.strategyNodes.iterator();
        while (it.hasNext()) {
            if (((AIStrategyNode) it.next()) instanceof BaseZone) {
                i++;
            }
        }
        int i2 = 0;
        for (AIStrategyNode aIStrategyNode4 : this.strategyNodes) {
            if (aIStrategyNode4 instanceof BaseZone) {
                for (AIStrategyNode aIStrategyNode5 : this.strategyNodes) {
                    if ((aIStrategyNode5 instanceof BaseZone) && aIStrategyNode4 != aIStrategyNode5 && Utility.distanceSq(aIStrategyNode4.posX, aIStrategyNode4.posY, aIStrategyNode5.posX, aIStrategyNode5.posY) < 400.0f) {
                        i2++;
                    }
                }
            }
        }
        if (i2 > 0) {
            setDebugKeyState("baseOverlapCount:" + i2);
        }
    }

    @Override // com.corrodinggames.rts.game.PlayerTeam
    /* JADX INFO: renamed from: a */
    public void onUnitBuilt(OrderableUnit orderableUnit) {
        if (orderableUnit.team == this) {
            this.buildPreferenceCache.invalidateBuiltUnit(orderableUnit);
        }
    }

    /* JADX INFO: renamed from: n */
    public void updateAILogic(float f) {
        int i;
        UnitCommand currentWaypoint;
        BaseZone baseZoneFindNearestZoneForUnit;
        GameEngine gameEngine = GameEngine.getInstance();
        this.buildPreferenceCache.clearUnitCountCaches();
        Iterator it = this.aiBehaviors.iterator();
        while (it.hasNext()) {
            ((AIBehavior) it.next()).updateAI(secondsToMilliseconds(f), this);
        }
        for (AIStrategyNode aIStrategyNode : this.strategyNodes) {
            if (aIStrategyNode instanceof AIUnitGroupBase aIUnitGroupBase1) {
                (aIUnitGroupBase1).updateAI(f);
            }
        }
        if (this.avoidDamageZone != null) {
            Iterator it2 = this.strategyNodes.iterator();
            while (true) {
                if (!it2.hasNext()) {
                    break;
                }
                AIStrategyNode aIStrategyNode2 = (AIStrategyNode) it2.next();
                if (this.avoidDamageZone.a(aIStrategyNode2.posX, aIStrategyNode2.posY)) {
                    if (aIStrategyNode2 instanceof BaseZone) {
                        aIStrategyNode2.destroy();
                        break;
                    } else if (aIStrategyNode2 instanceof UnitGroup) {
                        PointF pointFA = this.avoidDamageZone.a(aIStrategyNode2.posX, aIStrategyNode2.posY, aIStrategyNode2.radius + 20.0f);
                        aIStrategyNode2.posX = pointFA.x;
                        aIStrategyNode2.posY = pointFA.y;
                    }
                }
            }
        }
        this.attackRangeMultiplier = Utility.moveTowardsZero(this.attackRangeMultiplier, f);
        int i2 = 0;
        Iterator it3 = this.activeStrategies.iterator();
        while (it3.hasNext()) {
            if (((AIStrategyNode) it3.next()) instanceof BaseZone) {
                i2++;
            }
        }
        if (i2 < 1) {
            Iterator it4 = BaseUnit.bE.iterator();
            while (true) {
                if (!it4.hasNext()) {
                    break;
                }
                BaseUnit baseUnit = (BaseUnit) it4.next();
                if (baseUnit.team == this && (baseUnit instanceof CommandCenter)) {
                    BaseZone baseZone = new BaseZone(this, baseUnit.posX, baseUnit.posY);
                    baseZone.radius = 420.0f;
                    baseZone.stage = BaseZoneStage.Active;
                    baseZone.zoneType = BaseZoneType.Main;
                    baseZone.landUnitsScore = 0.0f; // RWX：开局第一窗口就允许尝试出兵/补建造者
                    i2++;
                    break;
                }
            }
            if (i2 < 1) {
                Iterator it5 = BaseUnit.bE.iterator();
                while (true) {
                    if (!it5.hasNext()) {
                        break;
                    }
                    BaseUnit baseUnit2 = (BaseUnit) it5.next();
                    if (baseUnit2.team == this && this.fabricatorUnitBuildStrategy.hasUnitPriority(baseUnit2.r())) {
                        BaseZone baseZone2 = new BaseZone(this, baseUnit2.posX, baseUnit2.posY);
                        baseZone2.radius = 420.0f;
                        baseZone2.stage = BaseZoneStage.Active;
                        baseZone2.zoneType = BaseZoneType.Main;
                        baseZone2.landUnitsScore = 0.0f;
                        i2++;
                        break;
                    }
                }
            }
            if (i2 < 1) {
                Iterator it6 = BaseUnit.bE.iterator();
                while (true) {
                    if (!it6.hasNext()) {
                        break;
                    }
                    BaseUnit baseUnit3 = (BaseUnit) it6.next();
                    if (baseUnit3.team == this && (baseUnit3 instanceof OrderableUnit)) {
                        OrderableUnit orderableUnit = (OrderableUnit) baseUnit3;
                        boolean z = false;
                        Iterator it7 = this.fabricatorUnitBuildStrategy.unitPriorities.iterator();
                        while (true) {
                            if (it7.hasNext()) {
                                if (orderableUnit.canUseActionForUnitType(((UnitBuildPriority) it7.next()).unitType, true)) {
                                    z = true;
                                    break;
                                }
                            } else {
                                break;
                            }
                        }
                        if (z) {
                            BaseZone baseZone3 = new BaseZone(this, baseUnit3.posX, baseUnit3.posY);
                            baseZone3.radius = 420.0f;
                            baseZone3.stage = BaseZoneStage.Active;
                            baseZone3.zoneType = BaseZoneType.Main;
                            baseZone3.landUnitsScore = 0.0f;
                            i2++;
                            break;
                        }
                    }
                }
            }
            if (i2 < 1) {
                Iterator it8 = BaseUnit.bE.iterator();
                while (true) {
                    if (!it8.hasNext()) {
                        break;
                    }
                    BaseUnit baseUnit4 = (BaseUnit) it8.next();
                    if (baseUnit4.team == this && (baseUnit4 instanceof OrderableUnit orderableUnit1) && (orderableUnit1).hasHighPriorityAction()) {
                        BaseZone baseZone4 = new BaseZone(this, baseUnit4.posX, baseUnit4.posY);
                        baseZone4.radius = 420.0f;
                        baseZone4.stage = BaseZoneStage.Active;
                        baseZone4.zoneType = BaseZoneType.Main;
                        baseZone4.landUnitsScore = 0.0f;
                        i2++;
                        break;
                    }
                }
            }
            // RWX 2026-12-22：**第 5 条主 zone 锚点判据——「自己就是建造者的基地」**。
            // 模组基地（迷你基地A / MC基地B / 人机安东星基地 / ACGN总部…）既不是 CommandCenter，
            // 也不会出现在 fabricatorUnitBuildStrategy 的池里（池里是它能造的单位/建筑，不含它自己），
            // hasHighPriorityAction 开局也是假——前四条一条都命不中，主 zone 根本建不出来。
            // 实测 8 队里 5 队要等到 tick 700~1200 才由随机前哨分支生成第一个 zone（还不在基地旁，
            // builderScan inZone=0/passed=0），首个建造令拖到 tick 2014~3255（67~108 秒）。
            // 这里补一条：建筑型 + 能建造（useAsBuilder）+ 动作表里真有建筑可造 → 以它为中心建主 zone。
            if (i2 < 1) {
                Iterator it9 = BaseUnit.bE.iterator();
                while (true) {
                    if (!it9.hasNext()) {
                        break;
                    }
                    BaseUnit baseUnit6 = (BaseUnit) it9.next();
                    if (baseUnit6.team == this && (baseUnit6 instanceof OrderableUnit)) {
                        UnitType rwxAnchorType = baseUnit6.r();
                        if (rwxAnchorType != null && rwxAnchorType.isBuildingUnit()
                                && this.isBuilderUnit(baseUnit6)
                                && BaseZone.rwxHasAnyBuildActionForAI((OrderableUnit) baseUnit6)) {
                            BaseZone baseZone6 = new BaseZone(this, baseUnit6.posX, baseUnit6.posY);
                            baseZone6.radius = 420.0f;
                            baseZone6.stage = BaseZoneStage.Active;
                            baseZone6.zoneType = BaseZoneType.Main;
                            baseZone6.landUnitsScore = 0.0f;
                            i2++;
                            break;
                        }
                    }
                }
            }
            // RWX 2026-12-22：主 zone 刚建好就立刻把本队单位挂上去（aC / aD），别等
            // updateCoreLogic（首次约 tick 200~500）。否则 ACGN 这类「工厂产建造者」的基地
            // 因 aD 仍为 false 被 findFactoryForUnitType 拒掉，第一次出兵白失败一轮。
            if (i2 > 0) {
                // RWX 2026-12-23：新主 zone 预置 resourceScore=50 → 下一个 25 tick 窗口立刻处理
                // （原来要从 0 攒到 50，白等 1~2 个窗口）。
                if (!this.strategyNodes.isEmpty()) {
                    for (AIStrategyNode rwxLastNode : this.strategyNodes) {
                        if (rwxLastNode instanceof BaseZone rwxNewZone) {
                            if (rwxNewZone.resourceScore < 50.0f) {
                                rwxNewZone.resourceScore = 50.0f;
                            }
                        }
                    }
                }
                this.rwxAssignUnitsToZones();
            }
            if (!this.enableExperimentalUnits) {
                this.enableExperimentalUnits = true;
                if (countUnitsForBuildStrategyWithFilter(this.landFactoryUnitBuildStrategy, UnitFilterMode.include) >= 1) {
                    for (int i4 = 0; i4 < gameEngine.tileMap.unitObjects.size(); i4++) {
                        Point point = (Point) gameEngine.tileMap.unitObjects.get(i4);
                        gameEngine.tileMap.setCursorTileIndexFromTileIndex(point.worldX, point.worldY);
                        this.debugPoint.a(gameEngine.tileMap.cursorTileX, gameEngine.tileMap.cursorTileY);
                        PointF pointF = this.debugPoint;
                        pointF.y += gameEngine.tileMap.tileWorldSizeY;
                        if (findZoneContainingPoint(pointF.x, pointF.y) == null && addAITask(this.landFactoryUnitBuildStrategy, pointF.x, pointF.y, 200) >= 1 && isSafePointForOutpost(pointF)) {
                            BaseZone baseZone5 = new BaseZone(this, pointF.x, pointF.y);
                            baseZone5.radius = 360.0f;
                            baseZone5.stage = BaseZoneStage.Pre;
                            baseZone5.zoneType = BaseZoneType.ResourceOutpost;
                        }
                    }
                }
            }
        }
        BaseUnit[] baseUnitArrA = rwxTeamUnits(); // RWX：本队快照
        int size = Math.min(this.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        for (int i5 = 0; i5 < size; i5++) {
            BaseUnit baseUnit5 = baseUnitArrA[i5];
            if (baseUnit5.team == this && baseUnit5.transportContainer == null && (baseUnit5 instanceof OrderableUnit) && baseUnit5.canUnitAttack() && isEligibleUnitForRandomSelection(baseUnit5)) {
                OrderableUnit orderableUnit2 = (OrderableUnit) baseUnit5;
                if (findZoneForUnit((BaseUnit) orderableUnit2) != null) {
                    if (orderableUnit2.hasNoCurrentWaypoint()) {
                    }
                } else if (orderableUnit2.hasNoCurrentWaypoint() && (baseZoneFindNearestZoneForUnit = findNearestZoneForUnit(orderableUnit2)) != null) {
                    PointF pointFW = baseZoneFindNearestZoneForUnit.getRandomPointInside(this.rwxScratchPoint);
                    Command commandNewCommandForTeam = gameEngine.commandController.newCommandForTeam(this);
                    commandNewCommandForTeam.addUnitToCommand(orderableUnit2);
                    commandNewCommandForTeam.setMoveTarget(pointFW.x, pointFW.y);
                }
            }
        }
        int size2 = size; // RWX：沿用 1989 处捕获的本队快照长度，语义等价且不再读全场
        for (int i6 = 0; i6 < size2; i6++) {
            BaseUnit baseUnit6 = baseUnitArrA[i6];
            if (baseUnit6.team == this && (baseUnit6 instanceof OrderableUnit)) {
                OrderableUnit orderableUnit3 = (OrderableUnit) baseUnit6;
                if (orderableUnit3.wayPointTimer > 2400.0f && isEligibleUnitForRandomSelection(orderableUnit3)) {
                    if (!orderableUnit3.aN || orderableUnit3.wayPointTimer >= 24000.0f) {
                        Command commandNewCommandForTeam2 = gameEngine.commandController.newCommandForTeam(this);
                        commandNewCommandForTeam2.addUnitToCommand(orderableUnit3);
                        commandNewCommandForTeam2.setClearExistingOrders();
                        if (!orderableUnit3.canUnitAttack()) {
                        }
                    }
                } else if (!orderableUnit3.canUnitAttack() && isEligibleUnitForRandomSelection(orderableUnit3) && (currentWaypoint = orderableUnit3.getCurrentWaypoint()) != null && currentWaypoint.getCommandType() == UnitCommandType.build && orderableUnit3.wayPointTimer > 700.0f) {
                    Command commandNewCommandForTeam3 = gameEngine.commandController.newCommandForTeam(this);
                    commandNewCommandForTeam3.addUnitToCommand(orderableUnit3);
                    commandNewCommandForTeam3.setClearExistingOrders();
                }
            }
        }
        if (!this.isTeamObserver) {
            updateUnitCounts();
            int i7 = 1;
            boolean z2 = true;
            if (isAggressiveMode()) {
                i7 = 1 + 1;
                z2 = false;
            }
            if (this.advancedBaseCount > 6) {
                i7 = 2;
            }
            if (this.advancedBaseCount > 11) {
                i7 = 3;
            }
            if (this.builderGroupCount < i7) {
                UnitGroup unitGroup = new UnitGroup(this, false);
                // RWX：建造组放大到 20/30，让一次投入的工程力能撑起整条扩张链。
                unitGroup.maxUnits = 20;
                if (isInsaneDifficulty()) {
                    unitGroup.maxUnits = 30;
                }
                unitGroup.selectNewPosition();
                this.mapHeight++;
            }
            if ((this.waterBuilderGroupCount >= i7 || this.totalBuilderUnits > 6) && this.landAttackGroupCount < 1 && z2) {
                UnitGroup unitGroup2 = new UnitGroup(this, true);
                // RWX：进攻队列放大到一次 20-30 个单位（原来 3/5/7，疯狂 14/18）。
                if (this.mapWidth < 2) {
                    unitGroup2.maxUnits = 8;
                } else if (this.mapWidth < 5) {
                    unitGroup2.maxUnits = 14;
                } else {
                    unitGroup2.maxUnits = 20;
                    if (isInsaneDifficulty()) {
                        if (this.mapWidth < 25) {
                            unitGroup2.maxUnits = 24;
                        } else {
                            unitGroup2.maxUnits = 30;
                        }
                    }
                }
                unitGroup2.selectNewPosition();
                this.mapWidth++;
            }
            if (isPathfindingOverloaded() && this.airAttackGroupCount < 1 && z2) {
                UnitGroup unitGroup3 = new UnitGroup(this, true);
                unitGroup3.isSeaGroup = true;
                unitGroup3.maxUnits = 10;
                if (isInsaneDifficulty()) {
                    unitGroup3.maxUnits = 20;
                }
                unitGroup3.selectNewPosition();
            }
            if (isAttackBlockedByConditions() && this.transporterGroupCount < 3) {
                TransporterGroup transporterGroup = new TransporterGroup(this);
                transporterGroup.capacity = 1;
                transporterGroup.selectNewPosition();
            }
        }
        if (this.isTeamObserver) {
            if (this.attackRangeMultiplier > 30.0f) {
                this.attackRangeMultiplier = 30.0f;
            }
            if (this.attackRangeMultiplier == 0.0f) {
                this.pathfindingUpdateTimer++;
                if (this.pathfindingUpdateTimer == 1) {
                    this.attackRangeMultiplier = 1000.0f;
                    return;
                }
                if (this.pathfindingUpdateTimer == 2) {
                    this.attackRangeMultiplier = 3000.0f;
                    BaseUnit randomEnemyUnit = getRandomEnemyUnit();
                    if (randomEnemyUnit != null) {
                        if (this.isTeamObserver) {
                            i = 0;
                        } else {
                            i = 2;
                            if (this.unitProductionTimer < 4) {
                                i = 5;
                            }
                        }
                        Command commandNewCommandForTeam4 = gameEngine.commandController.newCommandForTeam(this);
                        int size3 = size; // RWX：同上
                        for (int i8 = 0; i8 < size3; i8++) {
                            BaseUnit baseUnit7 = baseUnitArrA[i8];
                            if (baseUnit7.team == this && (baseUnit7 instanceof OrderableUnit)
                                    && !isBuilderUnit(baseUnit7)) {
                                OrderableUnit orderableUnit4 = (OrderableUnit) baseUnit7;
                                if (!orderableUnit4.isActive && canUnitEngageTarget(orderableUnit4, randomEnemyUnit)) {
                                    if (i <= 0) {
                                        commandNewCommandForTeam4.addUnitToCommand(orderableUnit4);
                                    } else {
                                        i--;
                                    }
                                }
                            }
                        }
                        commandNewCommandForTeam4.setAttackMoveTarget(randomEnemyUnit.posX, randomEnemyUnit.posY);
                        return;
                    }
                    return;
                }
                this.pathfindingUpdateTimer = 0;
            }
        }
    }

    /* JADX INFO: renamed from: i */
    public boolean isEligibleUnitForRandomSelection(BaseUnit baseUnit) {
        if (baseUnit.u() || baseUnit.t() || baseUnit.canNotBeGivenOrdersByPlayer() || baseUnit.isAIUnit) {
            return false;
        }
        // 建造者不参与随机选兵（战斗集结/狩猎组/攻击移动都走这里）。
        // 建造侧 findBuilderForUnitType 另有 || rwxIsBuilderCapable 兜底，不受影响。
        if (isBuilderUnit(baseUnit)) {
            return false;
        }
        return true;
    }

    /* JADX INFO: renamed from: ar */
    public BaseUnit getRandomIdleUnit() {
        BaseUnit baseUnit = null;
        // RWX：两遍扫描都走本队快照，且同一个数组同一长度，
        // 计数与选中遍历之间不会再看到不同的成员集合
        BaseUnit[] baseUnitArrA = rwxTeamUnits();
        int size = Math.min(this.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        int i = 0;
        for (int i2 = 0; i2 < size; i2++) {
            BaseUnit baseUnit2 = baseUnitArrA[i2];
            if (!baseUnit2.isDead && baseUnit2.transportContainer == null && this == baseUnit2.team && isCombatCustomUnit(baseUnit2)) {
                i++;
            }
        }
        int iRandom = (int) (Utility.random() * ((double) i));
        int i3 = 0;
        for (int i4 = 0; i4 < size; i4++) {
            BaseUnit baseUnit3 = baseUnitArrA[i4];
            if (!baseUnit3.isDead && baseUnit3.transportContainer == null && this == baseUnit3.team && isCombatCustomUnit(baseUnit3)) {
                if (i3 == iRandom) {
                    baseUnit = baseUnit3;
                    break;
                }
                i3++;
            }
        }
        return baseUnit;
    }

    /* JADX INFO: renamed from: as */
    public BaseUnit getRandomEnemyUnit() {
        BaseUnit baseUnit = null;
        int i = 0;
        BaseUnit[] baseUnitArrA = BaseUnit.bE.a();
        int size = BaseUnit.bE.size();
        for (int i2 = 0; i2 < size; i2++) {
            BaseUnit baseUnit2 = baseUnitArrA[i2];
            if (!baseUnit2.isDead && baseUnit2.transportContainer == null && !baseUnit2.u() && c(baseUnit2.team) && isUnitAllowedForSelection(baseUnit2)) {
                i++;
            }
        }
        int iRandom = (int) (Utility.random() * ((double) i));
        int i3 = 0;
        Iterator it = BaseUnit.bE.iterator();
        while (true) {
            if (!it.hasNext()) {
                break;
            }
            BaseUnit baseUnit3 = (BaseUnit) it.next();
            if (!baseUnit3.isDead && baseUnit3.transportContainer == null && !baseUnit3.u() && c(baseUnit3.team) && isUnitAllowedForSelection(baseUnit3)) {
                if (i3 == iRandom) {
                    baseUnit = baseUnit3;
                    break;
                }
                i3++;
            }
        }
        return baseUnit;
    }

    /* JADX INFO: renamed from: at */
    public PointF getRandomEligibleUnitPosition() {
        BaseUnit baseUnit = null;
        int i = 0;
        BaseUnit[] baseUnitArrA = BaseUnit.bE.a();
        int size = BaseUnit.bE.size();
        for (int i2 = 0; i2 < size; i2++) {
            BaseUnit baseUnit2 = baseUnitArrA[i2];
            if (!baseUnit2.isDead && baseUnit2.transportContainer == null && !baseUnit2.u() && c(baseUnit2.team) && isUnitAllowedForSelection(baseUnit2)) {
                i++;
            }
        }
        int iRandom = (int) (Utility.random() * ((double) i));
        int i3 = 0;
        Iterator it = BaseUnit.bE.iterator();
        while (true) {
            if (!it.hasNext()) {
                break;
            }
            BaseUnit baseUnit3 = (BaseUnit) it.next();
            if (!baseUnit3.isDead && baseUnit3.transportContainer == null && !baseUnit3.u() && c(baseUnit3.team) && isUnitAllowedForSelection(baseUnit3)) {
                if (i3 == iRandom) {
                    baseUnit = baseUnit3;
                    break;
                }
                i3++;
            }
        }
        if (baseUnit != null) {
            return new PointF(baseUnit.posX, baseUnit.posY);
        }
        return null;
    }

    /* JADX INFO: renamed from: a */
    public static BaseUnit findEnemyUnitInRange(PlayerTeam playerTeam, float f, float f2, float f3) {
        BaseUnit[] baseUnitArrA = BaseUnit.bE.a();
        int size = BaseUnit.bE.size();
        for (int i = 0; i < size; i++) {
            BaseUnit baseUnit = baseUnitArrA[i];
            if (baseUnit.posX + f3 > f && baseUnit.posX - f3 < f && baseUnit.posY + f3 > f2 && baseUnit.posY - f3 < f2 && baseUnit.team != playerTeam && isPathPossibleForUnit(baseUnit, f, f2, f3) && baseUnit.team.c(playerTeam)) {
                return baseUnit;
            }
        }
        return null;
    }

    /* JADX INFO: renamed from: a */
    public static int countEnemyUnitsInRangeWithFilter(PlayerTeam playerTeam, float f, float f2, float f3, boolean z) {
        int i = 0;
        BaseUnit[] baseUnitArrA = BaseUnit.bE.a();
        int size = BaseUnit.bE.size();
        for (int i2 = 0; i2 < size; i2++) {
            BaseUnit baseUnit = baseUnitArrA[i2];
            if (baseUnit.posX + f3 > f && baseUnit.posX - f3 < f && baseUnit.posY + f3 > f2 && baseUnit.posY - f3 < f2 && baseUnit.team != playerTeam && isPathPossibleForUnit(baseUnit, f, f2, f3) && baseUnit.team.d(playerTeam) && (!z || baseUnit.bI())) {
                i++;
            }
        }
        return i;
    }

    /* JADX INFO: renamed from: b */
    public static int countEnemyUnitsInRange(PlayerTeam playerTeam, float f, float f2, float f3) {
        int i = 0;
        BaseUnit[] baseUnitArrA = BaseUnit.bE.a();
        int size = BaseUnit.bE.size();
        for (int i2 = 0; i2 < size; i2++) {
            BaseUnit baseUnit = baseUnitArrA[i2];
            if (baseUnit.posX + f3 > f && baseUnit.posX - f3 < f && baseUnit.posY + f3 > f2 && baseUnit.posY - f3 < f2 && baseUnit.team != playerTeam && isPathPossibleForUnit(baseUnit, f, f2, f3) && baseUnit.team.c(playerTeam)) {
                i++;
            }
        }
        return i;
    }

    /* JADX INFO: renamed from: a */
    public int addAITask(UnitBuildStrategy unitBuildStrategy, float f, float f2, int i) {
        int iShouldIssueActionForUnitType = 0;
        Iterator it = unitBuildStrategy.unitPriorities.iterator();
        while (it.hasNext()) {
            iShouldIssueActionForUnitType += countUnitsOfTypeInRange(((UnitBuildPriority) it.next()).unitType, f, f2, i);
        }
        return iShouldIssueActionForUnitType;
    }

    /* JADX INFO: renamed from: a */
    public int countUnitsOfTypeInRange(UnitType unitType, float f, float f2, int i) {
        int i2 = 0;
        GameEngine gameEngine = GameEngine.getInstance();
        bI.clear();
        gameEngine.unitSpatialIndex.a(this, f, f2, i, bI);
        BaseUnit[] baseUnitArrA = bI.a();
        int size = bI.size();
        for (int i3 = 0; i3 < size; i3++) {
            BaseUnit baseUnit = baseUnitArrA[i3];
            if (baseUnit.team == this && baseUnit.unitType == unitType && isPathPossibleForUnit(baseUnit, f, f2, i)) {
                i2++;
            }
        }
        return i2;
    }

    /* JADX INFO: renamed from: au */
    public int countAllUnits() {
        int i = 0;
        BaseUnit[] baseUnitArrA = BaseUnit.bE.a();
        int size = BaseUnit.bE.size();
        for (int i2 = 0; i2 < size; i2++) {
            BaseUnit baseUnit = baseUnitArrA[i2];
            i++;
        }
        return i;
    }

    @Override // com.corrodinggames.rts.game.PlayerTeam
    /* JADX INFO: renamed from: T */
    public void onTeamActivated() {
        if (this.enableScouting && countAllUnits() != 0) {
            GameEngine.log("waking up AI");
            this.enableScouting = false;
        }
    }

    @Override // com.corrodinggames.rts.game.PlayerTeam
    /* JADX INFO: renamed from: d */
    public void onUnitRemoved(BaseUnit baseUnit) {
        if (!(baseUnit instanceof OrderableUnit)) {
            return;
        }
        OrderableUnit orderableUnit = (OrderableUnit) baseUnit;
        orderableUnit.isVisible = false;
        if (orderableUnit.aC != null) {
            orderableUnit.aC.removeUnit(orderableUnit);
            orderableUnit.aC = null;
        }
        if (orderableUnit.aB != null) {
            orderableUnit.aB.removeUnit(orderableUnit);
            orderableUnit.aB = null;
        }
        onUnitPostUpdate(orderableUnit);
    }

    /* JADX INFO: renamed from: a */
    public void processAIVariable(OrderableUnit orderableUnit, UnitPrice unitPrice, boolean z) {
        if (orderableUnit.aC != null) {
            orderableUnit.aC.recordBuiltFactoryUnit(orderableUnit, unitPrice, z);
        }
    }

    /* JADX INFO: renamed from: j */
    public boolean isUnitAllowedForSelection(BaseUnit baseUnit) {
        if (!baseUnit.isVisibleToEnemies() && c(baseUnit.team)) {
            return false;
        }
        return true;
    }

    /* JADX INFO: renamed from: a */
    public boolean isPathPossibleBetweenPoints(UnitPrice unitPrice, BaseUnit baseUnit) {
        return canUnitReachPoint(unitPrice, baseUnit, false);
    }

    /* JADX INFO: renamed from: a */
    public boolean canUnitReachPoint(UnitPrice unitPrice, BaseUnit baseUnit, boolean z) {
        return unitPrice.b(baseUnit);
    }

    /* JADX INFO: renamed from: a */
    public void addAIBehavior(AIBehavior aIBehavior) {
        if (!this.aiBehaviors.contains(aIBehavior)) {
            this.aiBehaviors.add(aIBehavior);
        } else {
            c("Skipping add of component: " + aIBehavior.getBehaviorType().name());
        }
    }
}
