package com.corrodinggames.rts.game.ai;

import com.corrodinggames.rts.game.map.MapTile;
import com.corrodinggames.rts.game.units.*;
import com.corrodinggames.rts.game.units.actions.AbstractUnitAction;
import com.corrodinggames.rts.game.units.buildings.BaseBuilding;
import com.corrodinggames.rts.game.units.buildings.CommandCenter;
import com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface;
import com.corrodinggames.rts.game.units.custom.AnimationSet;
import com.corrodinggames.rts.game.units.custom.AnimationTag;
import com.corrodinggames.rts.game.units.custom.CustomUnitConfig;
import com.corrodinggames.rts.game.units.custom.logic.CustomActionDef;
import com.corrodinggames.rts.game.units.custom.price.UnitPrice;
import com.corrodinggames.rts.game.units.management.UnitListIterator;
import com.corrodinggames.rts.gameFramework.Command;
import com.corrodinggames.rts.gameFramework.GameEngine;
import com.corrodinggames.rts.gameFramework.Utility;
import com.corrodinggames.rts.gameFramework.network.GameInputStream;
import com.corrodinggames.rts.gameFramework.network.GameOutputStream;
import com.corrodinggames.rts.gameFramework.utility.FastArrayList;
import com.corrodinggames.rts.gameFramework.utility.GameViewUtils;
import com.corrodinggames.rts.gameFramework.utility.SlickToAndroidKeycodes;
import com.corrodinggames.rts.gameFramework.utility.UnitList;
import io.github.rwx.geometry.PointF;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;

/* JADX INFO: renamed from: com.corrodinggames.rts.game.a.i */
/* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/game/a/i.class */
public class BaseZone extends AIStrategyNode {

    /* JADX INFO: renamed from: a */
    float resourceScore;

    /* JADX INFO: renamed from: b */
    BaseZoneStage stage;

    /* JADX INFO: renamed from: c */
    BaseZoneType zoneType;

    /* JADX INFO: renamed from: d */
    float reclaimScore;

    /* JADX INFO: renamed from: e */
    float defensiveScore;

    /* JADX INFO: renamed from: f */
    float lastFoundBuildingPriority;

    /* JADX INFO: renamed from: g */
    float updateTimer;

    /* JADX INFO: renamed from: h */
    int lastAttackedTimer;

    /* JADX INFO: renamed from: i */
    float landUnitsScore;

    /* JADX INFO: renamed from: j */
    float airUnitsScore;

    /* JADX INFO: renamed from: k */
    float waterUnitsScore;

    /* JADX INFO: renamed from: l */
    float extractorScore;

    /* JADX INFO: renamed from: m */
    float lastTimeAttackedByEnemy;

    /* JADX INFO: renamed from: n */
    boolean hasResources;

    /* JADX INFO: renamed from: o */
    boolean hasLandAccess;

    /* JADX INFO: renamed from: p */
    FastArrayList unitTypesInZone;

    /* JADX INFO: renamed from: q */
    UnitList unitsInZone;

    /* JADX INFO: renamed from: r */
    UnitList buildingsInZone;

    /* JADX INFO: renamed from: s */
    boolean isUnderAttack;

    /* JADX INFO: renamed from: t */
    boolean isContested;

    /* JADX INFO: renamed from: u */
    float lastTimeScouted;

    /* JADX INFO: renamed from: v */
    float lastTimeReclaimed;

    /* JADX INFO: renamed from: w */
    PointF tempPoint1;

    /* JADX INFO: renamed from: x */
    PointF tempPoint2;

    /* JADX INFO: renamed from: y */
    int lastTimeBuilt;

    /* JADX INFO: renamed from: z */
    UnitType lastBuiltUnitType;

    /* JADX INFO: renamed from: A */
    UnitPrice lastBuiltCustomUnit;

    /* JADX INFO: renamed from: B */
    UnitPrice lastBuiltCustomUnit2;

    /* JADX INFO: renamed from: C */
    int numberOfLandUnits;

    /* JADX INFO: renamed from: D */
    int numberOfAirUnits;

    /* JADX INFO: renamed from: E */
    String debugText;

    /* JADX INFO: renamed from: F */
    int numberOfWaterUnits;

    /* JADX INFO: renamed from: G */
    int numberOfBuildings;

    /* JADX INFO: renamed from: H */
    boolean isInitialized;

    /* JADX INFO: renamed from: I */
    int numberOfExtractors;

    /* JADX INFO: renamed from: J */
    int numberOfFactories;

    /* JADX INFO: renamed from: K */
    int numberOfCombatUnits;

    /* JADX INFO: renamed from: L */
    int numberOfIdleCombatUnits;

    /* JADX INFO: renamed from: M */
    boolean isPrimary;

    /* JADX INFO: renamed from: N */
    ArrayList rallyPoints;
    // RWX：对象池（tryBuildCombatUnits 每个决策周期都会新建一个临时 ArrayList 收集候选兵种）
    private static final io.github.rwx.util.RwxObjectPool<ArrayList> RWX_BUILD_LIST_POOL =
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

    /* JADX INFO: renamed from: O */
    UnitType lastBuiltFactoryType;

    /* JADX INFO: renamed from: P */
    UnitPrice lastBuiltFactoryCustomUnit;

    @Override // com.corrodinggames.rts.game.ai.AIStrategyNode, com.corrodinggames.rts.gameFramework.Serializable
    public void a(GameOutputStream gameOutputStream) throws IOException {
        gameOutputStream.writeEnumOrdinal(this.stage);
        gameOutputStream.writeEnumOrdinal(this.zoneType);
        gameOutputStream.writeFloat(this.reclaimScore);
        gameOutputStream.writeFloat(this.defensiveScore);
        gameOutputStream.writeFloat(this.lastFoundBuildingPriority);
        gameOutputStream.writeFloat(this.updateTimer);
        gameOutputStream.writeFloat(this.landUnitsScore);
        gameOutputStream.writeFloat(this.airUnitsScore);
        gameOutputStream.writeFloat(this.waterUnitsScore);
        gameOutputStream.writeFloat(this.extractorScore);
        gameOutputStream.writeByte(4);
        gameOutputStream.writeFloat(this.lastTimeReclaimed);
        gameOutputStream.writeFloat(this.lastTimeAttackedByEnemy);
        gameOutputStream.writeBoolean(this.hasResources);
        gameOutputStream.writeBoolean(this.hasLandAccess);
        gameOutputStream.writeInt(this.lastAttackedTimer);
        super.a(gameOutputStream);
    }

    @Override // com.corrodinggames.rts.game.ai.AIStrategyNode
    /* JADX INFO: renamed from: a */
    public void readFromInputStream(GameInputStream gameInputStream) throws IOException {
        this.stage = (BaseZoneStage) gameInputStream.readEnumOrdinalOrNull(BaseZoneStage.class);
        this.zoneType = (BaseZoneType) gameInputStream.readEnumOrdinalOrNull(BaseZoneType.class);
        this.reclaimScore = gameInputStream.readFloat();
        this.defensiveScore = gameInputStream.readFloat();
        this.lastFoundBuildingPriority = gameInputStream.readFloat();
        this.updateTimer = gameInputStream.readFloat();
        this.landUnitsScore = gameInputStream.readFloat();
        this.airUnitsScore = gameInputStream.readFloat();
        this.waterUnitsScore = gameInputStream.readFloat();
        this.extractorScore = gameInputStream.readFloat();
        byte b = gameInputStream.readByte();
        if (b >= 1) {
            this.lastTimeReclaimed = gameInputStream.readFloat();
        }
        if (b >= 2) {
            this.lastTimeAttackedByEnemy = gameInputStream.readFloat();
        }
        if (b >= 3) {
            this.hasResources = gameInputStream.readBoolean();
            this.hasLandAccess = gameInputStream.readBoolean();
        }
        if (b >= 4) {
            this.lastAttackedTimer = gameInputStream.readInt();
        }
        super.readFromInputStream(gameInputStream);
    }

    public BaseZone(AIController aIController, float f, float f2) {
        super(aIController, f, f2);
        this.reclaimScore = -1.0f;
        this.updateTimer = 100.0f;
        this.landUnitsScore = 50.0f;
        this.airUnitsScore = 50.0f;
        this.unitTypesInZone = new FastArrayList();
        this.unitsInZone = new UnitList();
        this.buildingsInZone = new UnitList();
        this.lastTimeReclaimed = 0.0f;
        this.tempPoint1 = new PointF();
        this.tempPoint2 = new PointF();
        this.isInitialized = false;
        this.rallyPoints = new ArrayList();
    }

    /* JADX INFO: renamed from: a */
    // RWX：getBestBuildingToBuild 的建筑类型循环里每型最多调 3 次本方法，每次扫
    // (2×半径格+25)² 个格子（约 1.1 万格 × getPathingOverride/BaseBuilding 查询）——
    // 实测 GBB 一次 50~60ms，是 AI_ZONES 尖峰的主源。结果只跟 zone 位置与地图资源态
    // 有关，与本 tick 内调了几次无关，改成按 tick 记忆：每 zone 每 tick 至多扫一遍。
    // 注意 tempPoint1 是本对象复用的 PointF，同 tick 内所有命中返回同一引用（原版语义相同）。
    private int rwxResTick = -1;
    private PointF rwxResCache;

    public PointF findClosestResource() {
        MapTile pathingOverrideTileAt;
        GameEngine gameEngine = GameEngine.getInstance();
        long tFcr = io.github.rwx.probe.RwxPerf.now();
        if (this.rwxResTick == gameEngine.currentTick) {
            io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_FCR, tFcr);
            return this.rwxResCache;
        }
        PointF pointF = null;
        int i = (int) (this.radius * gameEngine.tileMap.tileScaleX);
        // RWX：资源池不总落在 zone 半径内（MC 的矿场必须建在资源池上）。
        // 向外多扫一圈，避免因为「半径内恰好没有池子」就把整类建筑判死。
        int iExtra = i + 12;
        gameEngine.tileMap.setCursorTileIndexFromWorldPoint(this.posX, this.posY);
        int i2 = gameEngine.tileMap.cursorTileX;
        int i3 = gameEngine.tileMap.cursorTileY;
        for (int i4 = i2 - iExtra; i4 <= i2 + iExtra; i4++) {
            for (int i5 = i3 - iExtra; i5 <= i3 + iExtra; i5++) {
                if (gameEngine.tileMap.isInBounds(i4, i5) && (pathingOverrideTileAt = gameEngine.tileMap.getPathingOverrideTileAt(i4, i5)) != null && pathingOverrideTileAt.isResourcePool) {
                    BaseUnit baseUnitB = BaseBuilding.b(i4, i5);
                    boolean z = false;
                    if (baseUnitB == null) {
                        z = true;
                    }
                    if (baseUnitB != null && (baseUnitB instanceof OrderableUnit orderableUnit) && !(orderableUnit).r().p()) {
                        z = true;
                    }
                    if (z) {
                        gameEngine.tileMap.setCursorTileIndexFromTileIndex(i4, i5);
                        if (pointF == null || Utility.getRandomIntInRange(0, 100) < 50) {
                            this.tempPoint1.a(gameEngine.tileMap.cursorTileX + gameEngine.tileMap.halfTileWorldSizeX, gameEngine.tileMap.cursorTileY + gameEngine.tileMap.halfTileWorldSizeY);
                            pointF = this.tempPoint1;
                        }
                    }
                }
            }
        }
        this.rwxResTick = gameEngine.currentTick;
        this.rwxResCache = pointF;
        io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_FCR, tFcr);
        return pointF;
    }

    /* JADX INFO: renamed from: a */
    public void removeUnit(OrderableUnit orderableUnit) {
        this.unitsInZone.remove(orderableUnit);
        rwxBucketRemove(orderableUnit);
    }

    /* JADX INFO: renamed from: b */
    public void updateUnitsInZone() {
        this.unitTypesInZone.clear();
        this.unitsInZone.clear();
        rwxResetBuckets();
        // RWX：updateUnitsInZone：谓词要求 team == aiController，走本队快照
        BaseUnit[] baseUnitArrA = this.aiController.rwxTeamUnits();
        int size = Math.min(this.aiController.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        for (int i = 0; i < size; i++) {
            BaseUnit baseUnit = baseUnitArrA[i];
            if (baseUnit.team == this.aiController && !baseUnit.isDead && !baseUnit.u() && countUnitsForStrategy(baseUnit)) {
                this.unitsInZone.add(baseUnit);
                rwxBucketAdd(baseUnit); // RWX：不变式——unitsInZone 每次 add 都要同步填桶
                UnitType unitType = baseUnit.unitType;
                if (!this.unitTypesInZone.contains(unitType)) {
                    this.unitTypesInZone.add(unitType);
                }
            }
        }
    }

    /* JADX INFO: renamed from: a */
    public boolean hasBuilderFor(UnitType unitType) {
        if (findFactoryForUnitType(unitType, false, true) != null) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: b */
    // RWX：canBuild = 「本 zone 里任一工厂能否造 unitType」。它只依赖 zone 自身的 unitsInZone，
    // 而 getBestBuildingToBuild 每调用一次要对 ~120 个建筑类型各跑一遍（每型 units×types 双层扫），
    // 实测占 GBB 的 97%（CanB 52ms / 尖峰 56ms）。unitsInZone 每 tick 只在 rwxZoneScan 刷新一次，
    // 于是按 (建筑类型 → 结果) 记忆一个 tick：同 tick 内每型只算一次。
    // RWX：canBuild =「本 zone 任一工厂可造该型」，原实现是 类型×unitsInZone×动作 三层嵌套，
    // GBB 每调一次把它对 ~120 个建筑类型各跑一遍——实测 CanB 占尖峰 92%（52/56ms）。
    // 改成每 tick 用「工厂的动作表」直接物化可造类型集合：unitsInZone 每 tick 才刷新，
    // 集合与逐点查询逻辑等价（谓词仍是 canUseActionForUnitType(型,true)），代价 O(工厂×动作)。
    // RWX：区域化名单（-Drwx.zoneBuckets，默认开；设 0 全部回退原路径）。
    // 实测（bench-seed 4000 单位, tick=1800, RWX_PROF aiWin）每 tick 11727 次
    // zone 名单访问里 78%（fact9167）来自 findFactoryForUnitType——它在整份
    // unitsInZone（含全部战斗单位）里找那几座工厂；20%（idle2328）来自
    // countIdleCombatUnits 的 12 连发。
    // 做法：unitsInZone 每次重建时顺手把成员按兵种切成三条「保序子序列」桶，
    // 每条只是原名单的子集、顺序与原名单一致；消费循环仍逐字执行原来的整条
    // 谓词链（含 isActive/canAfford 这些同 tick 内会变的），所以选中的对象、
    // lastTimeBuilt 的自增次数、RNG 消耗次数与改前完全一致。桶在单位存活期间
    // 不会过期（isCombatCustomUnit / instanceof 都是单位类型上的静态性质）。
    public static final boolean rwxZoneBuckets = !"0".equals(io.github.rwx.probe.RwxFlags.resolve("RWX_ZONE_BUCKETS", "RWX_ZONE_BUCKETS", "rwx.zoneBuckets", "1"));
    private final UnitList rwxFactoryUnits = new UnitList();
    private final UnitList rwxIdleCandidateUnits = new UnitList();
    private final UnitList rwxHarvesterUnits = new UnitList();

    /** 与 unitsInZone 同步重建；谓词必须是各消费循环外层谓词链的超集 */
    private void rwxResetBuckets() {
        this.rwxFactoryUnits.clear();
        this.rwxIdleCandidateUnits.clear();
        this.rwxHarvesterUnits.clear();
        // 兵种表：清空每条名单但保留对象复用
        for (Object o : this.rwxTypeBuckets.values()) {
            ((UnitList) o).clear();
        }
    }

    private void rwxBucketAdd(BaseUnit baseUnit) {
        if (!rwxZoneBuckets) {
            return;
        }
        // 工厂桶：与 findFactoryForUnitType 链里那条 instanceof 判定同一条件，纯类型
        if (baseUnit instanceof FactoryQueueInterface && baseUnit instanceof OrderableUnit) {
            this.rwxFactoryUnits.add(baseUnit);
        }
        // 战斗单位桶：isCombatCustomUnit 的链要求 !canUnitAttack()（该方法有 4 处重写：
        // OrderableUnit=r().m()、CustomUnit=unitConfig.useAsBuilder、FireUnit/Tree=false，
        // 全是兵种/配置级常量，tick 内不变）。这里直接调同一个虚方法做分桶，
        // 桶与链的过滤集合逐元素同源，不依赖跨类等价推导。
        if (baseUnit instanceof OrderableUnit && !((OrderableUnit) baseUnit).canUnitAttack()) {
            this.rwxIdleCandidateUnits.add(baseUnit);
        }
        // 采集桶：r().n()（isHarvester）与两个消费循环里的判定同一条件
        if (baseUnit.r().n()) {
            this.rwxHarvesterUnits.add(baseUnit);
        }
        this.rwxTypeBucket(baseUnit.unitType).add(baseUnit);
    }

    private void rwxBucketRemove(BaseUnit baseUnit) {
        if (!rwxZoneBuckets) {
            return;
        }
        this.rwxFactoryUnits.remove(baseUnit);
        this.rwxIdleCandidateUnits.remove(baseUnit);
        this.rwxHarvesterUnits.remove(baseUnit);
        Object rwxTypeBucket = this.rwxTypeBuckets.get(baseUnit.unitType);
        if (rwxTypeBucket != null) {
            ((UnitList) rwxTypeBucket).remove(baseUnit);
        }
    }

    // RWX：等价性自检（-Drwx.zoneVerify=1，默认关）。
    // 跨进程同种子跑两遍来「对答案」在这台机器上行不通：地图与兵营生成还有
    // 没被 -Drwx.seed 覆盖的随机源，两遍本来就不一致。所以改成在同一次运行里
    // 检查这条不变式：
    //    桶 == unitsInZone 按「消费链里那条静态谓词」现场过滤出的保序子序列
    // 消费循环仍逐字执行原来的整条谓词链，链里含该静态谓词，
    // 因此不变式成立 ⇒ 通过链的元素集合与顺序都不变 ⇒ 行为逐位一致
    // （包括 RNG 消耗次数：RNG 只对通过链前段的元素消耗，前段集合未变）。
    public static final boolean rwxZoneVerify = io.github.rwx.probe.RwxFlags.isOn(
            "RWX_ZONE_VERIFY", "rwx.zoneVerify");
    public static long RWX_ZB_CHECKS = 0;
    public static long RWX_ZB_MISMATCH = 0;

    private void rwxVerifyBucket(UnitList bucket, int kind, String name) {
        if (!rwxZoneVerify) {
            return;
        }
        RWX_ZB_CHECKS++;
        if ((RWX_ZB_CHECKS & 4095L) == 1L) {
            io.github.rwx.probe.RwxPerf.out("RWX_ZB checks=" + RWX_ZB_CHECKS + " mismatch=" + RWX_ZB_MISMATCH
                    + " tick=" + GameEngine.getInstance().currentTick);
        }
        BaseUnit[] src = this.unitsInZone.a();
        int n = this.unitsInZone.size();
        BaseUnit[] got = bucket.a();
        int m = bucket.size();
        int k = 0;
        for (int i = 0; i < n; i++) {
            BaseUnit u = src[i];
            boolean want;
            if (kind == 0) {
                want = (u instanceof FactoryQueueInterface) && (u instanceof OrderableUnit);
            } else if (kind == 1) {
                want = (u instanceof OrderableUnit orderableUnit) && !(orderableUnit).canUnitAttack();
            } else {
                want = u.r().n();
            }
            if (!want) {
                continue;
            }
            if (k >= m || got[k] != u) {
                RWX_ZB_MISMATCH++;
                if (RWX_ZB_MISMATCH <= 3) {
                    io.github.rwx.probe.RwxPerf.out("RWX_ZB_MISMATCH bucket=" + name
                            + " idx=" + k + " m=" + m + " n=" + n + " tick=" + GameEngine.getInstance().currentTick);
                }
                return;
            }
            k++;
        }
        if (k != m) {
            RWX_ZB_MISMATCH++;
            if (RWX_ZB_MISMATCH <= 3) {
                io.github.rwx.probe.RwxPerf.out("RWX_ZB_MISMATCH bucket=" + name + " length " + k + "!=" + m
                        + " tick=" + GameEngine.getInstance().currentTick);
            }
        }
    }

    // RWX：「一个区域里同兵种共用一条名单」（老师提的合批方向）。
    // GBB 每调一次就对本模组 ~120 个建筑型各调一次 countUnitsOfType，
    // 而后者每次把整份 unitsInZone 从头扫到尾——同兵种之间、跨类型之间全是重复。
    // 实测 type1385 访问/tick（bench 4000+600 单位, tick=1200 窗口）。
    // 现在 unitsInZone 每次重建时顺手按 baseUnit.unitType 建一张「兵种 → 保序名单」表，
    // countUnitsOfType 只走自己兵种那一条。表只是「原名单按兵种的分组视图」，
    // 消费循环里的整条谓词链（team/unitType/countUnitsForStrategy）照旧逐字重跑，
    // 所以不缓存任何会随移动改变的判定：unitType 在单位存活期间不变 ⇒
    // 候选集合与原循环严格相同 ⇒ 结果逐位一致。
    // 名单对象跨 tick 复用（只 clear 不丢），避免每帧给每个兵种分配数组。
    private final HashMap rwxTypeBuckets = new HashMap();

    private UnitList rwxTypeBucket(UnitType unitType) {
        Object o = this.rwxTypeBuckets.get(unitType);
        if (o == null) {
            o = new UnitList(8);
            this.rwxTypeBuckets.put(unitType, o);
        }
        return (UnitList) o;
    }

    private UnitList rwxFactories() {
        return rwxZoneBuckets ? this.rwxFactoryUnits : this.unitsInZone;
    }

    private UnitList rwxIdleCandidates() {
        return rwxZoneBuckets ? this.rwxIdleCandidateUnits : this.unitsInZone;
    }

    private UnitList rwxHarvesters() {
        return rwxZoneBuckets ? this.rwxHarvesterUnits : this.unitsInZone;
    }

    /** 消费点入口：验证桶与原名单现场过滤结果一致（关闭时只一次布尔判断） */
    private UnitList rwxChecked(UnitList bucket, int kind, String name) {
        if (rwxZoneVerify && bucket != this.unitsInZone) {
            rwxVerifyBucket(bucket, kind, name);
        }
        return bucket;
    }

    // RWX：兵种表校验——桶必须等于 unitsInZone 按「unitType 同一对象」现筛的保序子序列。
    // UnitType/CustomUnitConfig 都没重写 equals，== 就是身份比较，与消费链一致。
    private void rwxVerifyTypeBucket(UnitType unitType, UnitList bucket) {
        if (!rwxZoneVerify) {
            return;
        }
        RWX_ZB_CHECKS++;
        if ((RWX_ZB_CHECKS & 4095L) == 1L) {
            io.github.rwx.probe.RwxPerf.out("RWX_ZB checks=" + RWX_ZB_CHECKS + " mismatch=" + RWX_ZB_MISMATCH
                    + " tick=" + GameEngine.getInstance().currentTick);
        }
        BaseUnit[] src = this.unitsInZone.a();
        int n = this.unitsInZone.size();
        BaseUnit[] got = bucket.a();
        int m = bucket.size();
        int k = 0;
        for (int i = 0; i < n; i++) {
            if (src[i].unitType != unitType) {
                continue;
            }
            if (k >= m || got[k] != src[i]) {
                RWX_ZB_MISMATCH++;
                if (RWX_ZB_MISMATCH <= 3) {
                    io.github.rwx.probe.RwxPerf.out("RWX_ZB_MISMATCH bucket=type idx=" + k + " m=" + m + " n=" + n
                            + " tick=" + GameEngine.getInstance().currentTick);
                }
                return;
            }
            k++;
        }
        if (k != m) {
            RWX_ZB_MISMATCH++;
            if (RWX_ZB_MISMATCH <= 3) {
                io.github.rwx.probe.RwxPerf.out("RWX_ZB_MISMATCH bucket=type length " + k + "!=" + m
                        + " tick=" + GameEngine.getInstance().currentTick);
            }
        }
    }

    private int rwxCanBTick = -1;
    private final HashSet rwxCanBSet = new HashSet();
    /** 本次物化时真正贡献了候选的建造者数量（诊断用）。 */
    private int rwxCanBSrcN = 0;
    /** 本队可建造单位（工厂 + 建筑型/移动建造者）的缓存名单，每 tick 重建。 */
    private final UnitList rwxCanBBuilders = new UnitList();

    // RWX：单个建造者的可建造类型集合（按 tick + 建造者身份缓存）。
    // getBestBuildingToBuild 每 tick 会被调用多次，不能每次都重读动作表。
    private long rwxBuilderCanBTick = -1L;
    private BaseUnit rwxBuilderCanBFor = null;
    private final HashSet rwxBuilderCanBSet = new HashSet();
    /** RWX：rwxBuilderBuildables 产出的「类型 → 代表动作」映射（按 tick+builder 复用）。 */
    private final java.util.HashMap rwxBuilderActionMap = new java.util.HashMap();
    /** RWX：rwxRefreshBuildableSet 单趟扫描用的临时表（复用，避免每 tick 分配）。 */
    private final java.util.HashMap rwxRefreshChosen = new java.util.HashMap();
    private final java.util.HashSet rwxRefreshSatisfied = new java.util.HashSet();

    public boolean canBuild(UnitType unitType) {
        GameEngine gameEngine = GameEngine.getInstance();
        if (gameEngine.isDemo && !unitType.isAvailableInDemo()) {
            return false;
        }
        if (unitType.w()) {
            return false;
        }
        this.rwxRefreshBuildableSet(gameEngine.currentTick);
        return this.rwxCanBSet.contains(unitType);
    }

    /**
     * 物化「本队能造哪些建筑」。
     *
     * <p>候选来自<em>每一个可建造单位自己的动作表</em>，而不是 zone 内的工厂桶：
     * 模组里不少建造者是建筑本身（{@code CustomUnit} + {@code useAsBuilder}，
     * 并不是 {@code FactoryQueueInterface}），以前只扫工厂桶，这些建筑能造的东西
     * 整个 AI 都看不见 —— 表现就是「建筑工厂明明在场，AI 却一直不盖它会盖的楼」。
     *
     * <p>谓词与 {@link #findBuilderForUnitType} 用的是同一个 {@link #rwxIsBuilderCapable}，
     * 所以这里枚举到的建造者，下命令时一定找得到，不会出现「选了类型却没有执行者」。
     */
    private void rwxRefreshBuildableSet(int tick) {
        if (this.rwxCanBTick == tick) {
            return;
        }
        this.rwxCanBTick = tick;
        this.rwxCanBSet.clear();
        this.rwxCanBBuilders.clear();
        this.rwxCanBSrcN = 0;
        BaseUnit[] units = this.aiController.rwxTeamUnits();
        int size = Math.min(this.aiController.rwxSnapSize, units.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        for (int i = 0; i < size; i++) {
            BaseUnit baseUnit = units[i];
            if (baseUnit == null || baseUnit.isDead || baseUnit.team != this.aiController) {
                continue;
            }
            if (!(baseUnit instanceof OrderableUnit) || !rwxIsBuilderCapable(baseUnit)) {
                continue;
            }
            OrderableUnit builder = (OrderableUnit) baseUnit;
            if (builder.r() == null) {
                continue;
            }
            ArrayList actions = builder.getAvailableActions();
            if (actions == null) {
                continue;
            }
            // RWX：单趟扫描动作表。旧实现对外层每个动作的类型都调一次 canUseActionForUnitType(t, true)，
            // 后者内部的 findActionForUnitType 又从头扫整张表并对命中动作调 b()/canAfford()，
            // 是 O(动作数²) —— 实测 GBB 10~24ms 的主要来源。这里逐型复现其语义：
            // 代表动作 = 第一个 b&&canAfford 的动作，否则最后一个匹配的动作；
            // 入集条件 = 代表动作 !isNotAvailable && b。
            java.util.HashMap rwxChosen = this.rwxRefreshChosen;
            java.util.HashSet rwxSat = this.rwxRefreshSatisfied;
            rwxChosen.clear();
            rwxSat.clear();
            boolean contributed = false;
            int rwxActN = actions.size();
            for (int rwxAi = 0; rwxAi < rwxActN; rwxAi++) {
                AbstractUnitAction action = (AbstractUnitAction) actions.get(rwxAi);
                UnitType t = action.getAttachedUnitType();
                // RWX：模组动作可用 aiConsiderSameAsBuilding 指定「AI 应当作建筑」的类型。
                // 引擎原版 findActionForUnitTypeWithQueueSize(z=true) 会用它替换附着类型，
                // 只读 getAttachedUnitType() 会把中间单位当成产物，导致动作表有类型但
                // 与 UnitTypeEnum.ae 完全对不上（types=N pass=0，AI 一个楼也选不出）。
                UnitType consider = action.getAiConsiderSameAsBuildingUnitType();
                if (consider != null) {
                    t = consider;
                }
                if (t == null || this.rwxCanBSet.contains(t)) {
                    continue;
                }
                if (rwxSat.contains(t)) {
                    // 已经有满足 b&&canAfford 的代表动作，保持第一个。
                    continue;
                }
                boolean ok = false;
                try {
                    ok = action.b(builder) && action.canAfford(baseUnit, false);
                } catch (Throwable ignored) {
                    ok = false;
                }
                if (ok) {
                    rwxSat.add(t);
                }
                rwxChosen.put(t, action);
            }
            if (!rwxChosen.isEmpty()) {
                Object[] rwxKeys = rwxChosen.keySet().toArray();
                for (int rwxK = 0; rwxK < rwxKeys.length; rwxK++) {
                    UnitType t = (UnitType) rwxKeys[rwxK];
                    AbstractUnitAction rwxPick = (AbstractUnitAction) rwxChosen.get(t);
                    if (rwxPick == null) {
                        continue;
                    }
                    boolean ok = rwxSat.contains(t);
                    if (!ok) {
                        try {
                            ok = !rwxPick.isNotAvailable(builder) && rwxPick.b(baseUnit);
                        } catch (Throwable ignored) {
                            ok = false;
                        }
                    } else {
                        try {
                            ok = !rwxPick.isNotAvailable(builder);
                        } catch (Throwable ignored) {
                            ok = false;
                        }
                    }
                    if (ok && this.rwxCanBSet.add(t)) {
                        contributed = true;
                    }
                }
            }
            if (contributed) {
                this.rwxCanBSrcN++;
                this.rwxCanBBuilders.add(baseUnit);
            }
        }
    }

    /** 本次物化时贡献了候选的建造者数量（诊断用）。 */
    public int rwxBuildableSourceCount() {
        return this.rwxCanBSrcN;
    }

    /**
     * 单个建造者的可建造建筑类型集合（按 tick + 建造者身份缓存）。
     *
     * <p>返回 {@code null} 表示这个建造者一张建造动作都没有 —— 调用方应退回
     * zone 级并集，否则会因为"挑中的建造者什么都不会"而整轮不建造。
     */
    private HashSet rwxBuilderBuildables(BaseUnit builder, long tick) {
        if (builder == null || !(builder instanceof OrderableUnit)) {
            return null;
        }
        if (this.rwxBuilderCanBTick == tick && this.rwxBuilderCanBFor == builder) {
            return this.rwxBuilderCanBSet.isEmpty() ? null : this.rwxBuilderCanBSet;
        }
        this.rwxBuilderCanBTick = tick;
        this.rwxBuilderCanBFor = builder;
        this.rwxBuilderCanBSet.clear();
        OrderableUnit ou = (OrderableUnit) builder;
        if (builder.r() != null) {
            ArrayList actions = ou.getAvailableActions();
            if (actions != null) {
                // RWX：单趟扫描动作表。旧实现对每个建筑类型调 canUseActionForUnitType(t, true)，
                // 而后者内部的 findActionForUnitType 又从表头重扫整张动作表 —— 动作表大的模组基地
                //（安东星基地实测单次 35~165ms，是 aiGBB 开局尖峰的主因）。
                // 这里逐型复现 findActionForUnitTypeWithQueueSize(t, -1, true) 的语义：
                // 代表动作 = 第一个 b&&canAfford 的动作，否则最后一个匹配的动作；
                // 再按 canUseActionForUnitType 的判据（!isNotAvailable && b）决定是否入集。
                java.util.HashMap rwxChosen = this.rwxBuilderActionMap;
                rwxChosen.clear();
                java.util.HashSet rwxFrozen = new java.util.HashSet();
                int rwxActionN = actions.size();
                if (RWX_AI_GBB_PROBE) {
                    this.rwxGbbProbeActionN = rwxActionN;
                }
                for (int rwxAi = 0; rwxAi < rwxActionN; rwxAi++) {
                    AbstractUnitAction action = (AbstractUnitAction) actions.get(rwxAi);
                    UnitType t = action.getAttachedUnitType();
                    UnitType consider = action.getAiConsiderSameAsBuildingUnitType();
                    if (consider != null) {
                        t = consider;
                    }
                    if (t == null || !t.isBuildingUnit()) {
                        continue;
                    }
                    if (rwxFrozen.contains(t)) {
                        continue;
                    }
                    if (RWX_AI_GBB_PROBE) {
                        this.rwxGbbProbeEvalN++;
                    }
                    boolean rwxBB;
                    long rwxBT = RWX_AI_GBB_PROBE ? System.nanoTime() : 0L;
                    rwxBB = action.b(builder);
                    if (RWX_AI_GBB_PROBE) {
                        this.rwxGbbProbeBNs += System.nanoTime() - rwxBT;
                    }
                    if (rwxBB) {
                        long rwxAT = RWX_AI_GBB_PROBE ? System.nanoTime() : 0L;
                        boolean rwxAff = action.canAfford(builder, false);
                        if (RWX_AI_GBB_PROBE) {
                            this.rwxGbbProbeAffNs += System.nanoTime() - rwxAT;
                        }
                        if (rwxAff) {
                            rwxFrozen.add(t);
                        }
                    }
                    rwxChosen.put(t, action);
                }
                for (int rwxAi = 0; rwxAi < rwxActionN; rwxAi++) {
                    AbstractUnitAction action = (AbstractUnitAction) actions.get(rwxAi);
                    UnitType t = action.getAttachedUnitType();
                    UnitType consider = action.getAiConsiderSameAsBuildingUnitType();
                    if (consider != null) {
                        t = consider;
                    }
                    if (t == null || !t.isBuildingUnit()) {
                        continue;
                    }
                    if (this.rwxBuilderCanBSet.contains(t)) {
                        continue;
                    }
                    AbstractUnitAction rwxPick = (AbstractUnitAction) rwxChosen.get(t);
                    if (rwxPick != null && !rwxPick.isNotAvailable(builder) && rwxPick.b(builder)) {
                        this.rwxBuilderCanBSet.add(t);
                    } else if (RWX_AI_CAND_SKIP_DIAG && this.aiController.teamId == 6 && rwxCandSkipLogs++ < 300) {
                        rwxLogCandSkip(ou, t, tick);
                    }
                }
            }
        }
        return this.rwxBuilderCanBSet.isEmpty() ? null : this.rwxBuilderCanBSet;
    }

    /** 定向诊断：team6 某建筑没进候选池时，把动作/锁/造价状态打一行（限流 300 条）。 */
    private static void rwxLogCandSkip(OrderableUnit ou, UnitType t, long tick) {
        AbstractUnitAction act = ou.findActionForUnitType(t, true);
        StringBuilder sb = new StringBuilder("RWX_AI_CAND_SKIP team=6 tick=").append(tick)
                .append(" type=").append(t.getUnitTypeDescriptionShort());
        if (act == null) {
            io.github.rwx.probe.RwxFullProbe.out(sb.append(" act=null").toString());
            return;
        }
        sb.append(" act=").append(act.getActionIdString())
                .append(" b=").append(act.b(ou))
                .append(" afford=").append(act.canAfford(ou, false))
                .append(" notAvail=").append(act.isNotAvailable(ou));
        if (act instanceof com.corrodinggames.rts.game.units.custom.logic.CustomAction
                && ou instanceof com.corrodinggames.rts.game.units.custom.CustomUnit) {
            com.corrodinggames.rts.game.units.custom.logic.CustomAction ca =
                    (com.corrodinggames.rts.game.units.custom.logic.CustomAction) act;
            com.corrodinggames.rts.game.units.custom.CustomUnit cu =
                    (com.corrodinggames.rts.game.units.custom.CustomUnit) ou;
            sb.append(" afName=").append(ca.actionDef.name)
                    .append(",afStr=").append(ca.actionDef.stringId)
                    .append(",locked=").append(ca.actionDef.isLocked == null ? "-" : String.valueOf(ca.actionDef.isLocked.read(cu)))
                    .append(",lockAlt=").append(ca.actionDef.isLockedAlt == null ? "-" : String.valueOf(ca.actionDef.isLockedAlt.read(cu)))
                    .append(",lockAlt2=").append(ca.actionDef.isLockedAlt2 == null ? "-" : String.valueOf(ca.actionDef.isLockedAlt2.read(cu)));
        }
        com.corrodinggames.rts.game.units.custom.price.UnitPrice p = act.getPrice();
        sb.append(" blockEffect=")
                .append(com.corrodinggames.rts.game.units.g.SpecialActionBlockEffect.a(ou, act.getActionId()))
                .append(" priceOk=").append(p == null ? "-" : String.valueOf(p.b(ou)));
        if (p != null) {
            sb.append(" credits=").append(p.b).append(",c=").append((int) p.c).append(",d=").append((int) p.d)
                    .append(",e=").append((int) p.e).append(",f=").append((int) p.f)
                    .append(",k=").append(p.k == null ? "null" : String.valueOf(p.k.b.size))
                    .append(",stored=").append(p.k == null ? "-"
                            : String.valueOf(com.corrodinggames.rts.game.units.custom.condition.StoredResources.b(p.k, ou)));
        }
        sb.append(" builderEnergy=").append((int) ou.currentEnergy)
                .append(" teamCredits=").append((int) ou.team.credits);
        io.github.rwx.probe.RwxFullProbe.out(sb.toString());
    }

    // RWX：RWX_AI_STATS=1 时统计 AI 建筑选择分布（默认零开销）；RWX_AI_LEGACY=1 回退旧 0.05 平权重行为
    static final boolean RWX_AI_STATS = io.github.rwx.probe.RwxFlags.resolve("RWX_AI_STATS", "RWX_AI_STATS") != null;
    static final boolean RWX_AI_LEGACY = io.github.rwx.probe.RwxFlags.resolve("RWX_AI_LEGACY", "RWX_AI_LEGACY") != null;
    /** 海军/水面工厂自带高优先级（RWX_AI_NAVAL_PRIORITY=0 关掉）。 */
    static final boolean RWX_NAVAL_PRIORITY =
            io.github.rwx.probe.RwxFlags.isOnDefault("RWX_AI_NAVAL_PRIORITY", true);
    /** convertTo 能升级成工厂的建筑在建造评分上的加权，百分制（可调）。 */
    static final float RWX_FACTORY_CONVERSION_BONUS =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_FACTORY_CONVERSION_BONUS_PCT", 40, 0, 500) / 100.0f;
    // RWX：aiGBB 慢调用细分诊断（RWX_AI_GBB_PROBE=1 开启；默认关，不调 nanoTime 零开销）。
    // 单次 getBestBuildingToBuild 在开局实测可达 68ms，但 canBuild/countUnitsOfType 合计 <0.6ms，
    // 需要按阶段（建表/空军策略计数/逐候选评分）定位剩余耗时。
    static final boolean RWX_AI_GBB_PROBE = io.github.rwx.probe.RwxFlags.isOn("RWX_AI_GBB_PROBE");
    // RWX：team6 候选跳过诊断（RWX_AI_CAND_SKIP_DIAG=1 才开）。
    // 曾经常开：每次建造决策对安东星基地打 20+ 条行，每行内含整表扫描+价格求值+同步写日志，
    // 单次 getBestBuildingToBuild 因此多花 40~110ms —— 是开局 aiGBB 尖峰的真凶。
    static final boolean RWX_AI_CAND_SKIP_DIAG = io.github.rwx.probe.RwxFlags.isOn("RWX_AI_CAND_SKIP_DIAG");
    static final int RWX_AI_GBB_SLOW_MS =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_GBB_SLOW_MS", 8, 0, 1000);
    private static int rwxGbbProbeLogs = 0;
    private transient long rwxGbbProbeBudgetNs;
    private transient int rwxGbbProbeActionN;
    private transient int rwxGbbProbeEvalN;
    private transient long rwxGbbProbeBNs;
    private transient long rwxGbbProbeAffNs;

    /** RWX：aiGBB 诊断用——按开关计时，关闭时直通 AiEconomy。 */
    private boolean rwxGbbHasBudgetFor(UnitType type, BaseUnit builder, long tick, double headroom) {
        if (!RWX_AI_GBB_PROBE) {
            return AiEconomy.rwxHasBudgetFor(this.aiController, type, 1, builder, tick, headroom);
        }
        long t0 = System.nanoTime();
        boolean r = AiEconomy.rwxHasBudgetFor(this.aiController, type, 1, builder, tick, headroom);
        this.rwxGbbProbeBudgetNs += System.nanoTime() - t0;
        return r;
    }
    // RWX：AI 并行后统计表可能被多个队伍同时更新，用同步包装保护。
    private static final java.util.Map rwPickCounts = java.util.Collections.synchronizedMap(new HashMap());
    private static int rwPickTotal = 0;
    private static final java.util.Map rwUnitStats = java.util.Collections.synchronizedMap(new HashMap());
    private static int rwUnitAttempts = 0;

    private static void rwNoteUnit(String str) {
        if (!RWX_AI_STATS) {
            return;
        }
        Integer num = (Integer) rwUnitStats.get(str);
        rwUnitStats.put(str, num == null ? 1 : num.intValue() + 1);
        if ((++rwUnitAttempts) % 100 == 0) {
            GameEngine.log("RWX_AISTATS_UNITS n=" + rwUnitAttempts + " " + rwUnitStats);
        }
    }

    /* JADX INFO: renamed from: c */
    public UnitType getBestBuildingToBuild() {
        return getBestBuildingToBuild(null);
    }

    /** RWX：带 builder 的版本会把建造者自身的 energy/hp/ammo/本地资源也算进造价。 */
    public UnitType getBestBuildingToBuild(BaseUnit rwxBuilder) {
        GameEngine gameEngine = GameEngine.getInstance();
        long rwxTick = gameEngine == null ? 0L : gameEngine.currentTick;
        // RWX 2026-12-23：建造者锁（本队建造者 > 全部存活单位的 1/4）——锁定时建造者类型直接不进候选。
        final boolean rwxBuilderLocked = this.aiController.rwxIsBuilderLocked(rwxTick);
        if (this.aiController.isAggressive) {
            return null;
        }
        // RWX：候选必须是<em>这个建造者自己的动作表</em>里有的建筑。
        // 旧实现只看 canBuild()（zone 内任意工厂/建造者能造），选出来的类型
        // 当前这个建造者可能根本造不了，下命令时再去找别人 —— 找不到就 no-builder，
        // 找到了也是"命令不是它自己能执行的"。现在按动作表硬过滤。
        // RWX：aiGBB 慢调用细分诊断（开关关闭时不取时间，零开销）
        final boolean rwxGbbP = RWX_AI_GBB_PROBE;
        final long rwxGbbT0 = rwxGbbP ? System.nanoTime() : 0L;
        this.rwxGbbProbeBudgetNs = 0L;
        this.rwxGbbProbeActionN = 0;
        this.rwxGbbProbeEvalN = 0;
        this.rwxGbbProbeBNs = 0L;
        this.rwxGbbProbeAffNs = 0L;
        HashSet rwxBuilderSet = rwxBuilderBuildables(rwxBuilder, rwxTick);
        final long rwxGbbT1 = rwxGbbP ? System.nanoTime() : 0L;
        int rwxCandN = 0;
        int rwxPassN = 0;
        int iCountEnemyUnitsInRange = countUnitsForBuildStrategy(this.aiController.airFactoryUnitBuildStrategy);
        final long rwxGbbT2 = rwxGbbP ? System.nanoTime() : 0L;
        long rwxGbbNsBudget = 0L;
        long rwxGbbNsPrio = 0L;
        long rwxGbbNsRoute = 0L;
        long rwxGbbNsAfford = 0L;
        long rwxGbbNsNaval = 0L;
        long rwxGbbNsMisc = 0L;
        UnitType unitType = null;
        float f = -1.0f;
        // RWX：「最高分」和「最高分且现在买得起」分开记。
        // 起因：安东星基地E 的 [action_build车厂]（重工ATS）要 EGJ=2025 + 银狮=15550，
        // 而 [action_build矿厂] 只要 EGJ=2000。车厂有工厂转换加成，分数永远最高，
        // 于是 AI 每轮都选它、每轮都因 canAfford=false 拿到 action-unavailable，
        // 一栋楼都盖不出来（真机实测 47 次 action-unavailable、buildings 恒为 2）。
        // 现在选不出「买得起的」就退回最高分，行为与原来一致；
        // 只要有买得起的候选，就优先它——先盖得起便宜的，才有钱盖贵的。
        UnitType rwxAffordableType = null;
        float rwxAffordableScore = -1.0f;
        // RWX：候选池直接用建造者动作表里的类型对象。
        // 以前是遍历 UnitTypeEnum.ae 再用 rwxBuilderSet.contains() 过滤；模组重载后
        // 动作表里的 CustomUnitConfig 与 ae 里的可能是不同实例（equals 未重写 → 身份比较），
        // 于是出现 types=4 / cand=328 / pass=0：读到动作表却一个建筑都认不出来。
        // 动作表本身就是权威来源，直接用它，身份天然一致。
        // RWX 2026-12-20：**去掉 else 回退到 UnitTypeEnum.ae（注册表）**——建造池只来自
        // 建造者动作表能造的建筑（有能造这个建筑的建造者才进池）；没有候选就不造建筑。
        java.util.ArrayList<UnitType> rwxCandidates = new java.util.ArrayList<UnitType>();
        if (rwxBuilderSet != null && !rwxBuilderSet.isEmpty()) {
            rwxCandidates.addAll(rwxBuilderSet);
        }
        for (UnitType unitType2 : rwxCandidates) {
            if (!unitType2.isBuildingUnit()) continue;
            // RWX 2026-12-23：建造者锁——建造者类型（fabricator / 模组基地等）权重为 0，直接排除。
            // 必须在 rwxCandN 之前跳过，避免把锁定的类型算成候选。
            if (rwxBuilderLocked && AIController.isBuilderType(unitType2)) continue;
            rwxCandN++;
            // RWX：不再使用 selfDelete 名单过滤。该名单靠猜测模组动作语义，
            // 会把大量 deleteSelf + convertTo 的升级建筑 / 普通建筑误杀，
            // 实际效果就是 AI 少选或选不到其他阵营的建筑。
            // 这里只排除能确证的隐藏占位建筑：零造价 + 完全隐藏 + 建成即自删。
            if (rwxIsHiddenSelfDeletingPlaceholder(unitType2)) continue;
            rwxPassN++;
            long tCanB = io.github.rwx.probe.RwxPerf.now();
            boolean rwxCanB = canBuild(unitType2);
            io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_CANB, tCanB);
            if (rwxCanB) {
                long tCnt = io.github.rwx.probe.RwxPerf.now();
                int iAssignTaskToUnitTypeOnCommand = this.aiController.assignTaskToUnitTypeOnCommand(unitType2, UnitFilterMode.include);
                int iCountUnitsOfType = countUnitsOfType(unitType2);
                boolean z = false;
                if (unitType2 instanceof CustomUnitConfig customUnitConfig) {
                    z = true;
                    if (customUnitConfig.relatedUnits.size() != 0) {
                        for (UnitType unitType3 : customUnitConfig.relatedUnits) {
                            iAssignTaskToUnitTypeOnCommand += this.aiController.assignTaskToUnitTypeOnCommand(unitType3, UnitFilterMode.include);
                            iCountUnitsOfType += countUnitsOfType(unitType3);
                        }
                    }
                io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_CNT, tCnt);
                }
                float f2 = -2.0f;
                if (unitType2.p() && !z) {
                    int i = iCountUnitsOfType;
                    if (findClosestResource() != null && Utility.getRandomIntInRange(0, 100) < 90) {
                        if (i == 0) {
                            if (!rwxGbbHasBudgetFor(unitType2, rwxBuilder, rwxTick, 0.8d)) {
                                f2 = 0.98f;
                            } else {
                                f2 = 0.58f;
                            }
                        }
                        if (i == 1) {
                            f2 = 0.55f;
                        }
                        if (i == 2) {
                            f2 = 0.4f;
                        }
                        if (i >= 3) {
                            f2 = 0.25f / i;
                        }
                        if (iAssignTaskToUnitTypeOnCommand >= 3) {
                            f2 = (float) (((double) f2) * 0.6d);
                        }
                    }
                }
                if (unitType2 == UnitTypeEnum.landFactory && (iAssignTaskToUnitTypeOnCommand < 5 || iCountEnemyUnitsInRange == 0)) {
                    if (iAssignTaskToUnitTypeOnCommand == 0) {
                        f2 = 0.8f;
                    } else if (iCountUnitsOfType < 2) {
                        f2 = 0.46f / (iAssignTaskToUnitTypeOnCommand + (iCountUnitsOfType * 2));
                    }
                }
                // RWX：原版只在寻路过载时给海军工厂分（平时 f2 留在 -2 = 不建），AI 因此长期不造海军。
                // 现在：地图水面够多（≥15%）且本队还没有海军工厂时，也给基础分（不依赖 overload），
                // 配合下面的「陆降海升」把预算让出来。开关 RWX_AI_NAVAL_WILLING（-Drwx.navalWilling=false 关）。
                boolean rwxNavalWilling = RWX_AI_NAVAL_WILLING && RWX_AI_TERRAIN_SHARE
                        && io.github.rwx.ai.RwxMapTerrainStats.waterFraction() >= 0.15f
                        && !rwxHasNavalFactory();
                if (unitType2 == UnitTypeEnum.seaFactory && (this.aiController.isPathfindingOverloaded() || rwxNavalWilling)
                        && (iAssignTaskToUnitTypeOnCommand < 5 || iCountEnemyUnitsInRange == 0)) {
                    if (iAssignTaskToUnitTypeOnCommand == 0) {
                        f2 = rwxNavalWilling && !this.aiController.isPathfindingOverloaded() ? 0.42f : 0.3f;
                    } else if (iCountUnitsOfType < 1) {
                        f2 = 0.1f / (iAssignTaskToUnitTypeOnCommand + (iCountUnitsOfType * 2));
                    }
                }
                if (unitType2 == UnitTypeEnum.airFactory && (iAssignTaskToUnitTypeOnCommand < 5 || iCountEnemyUnitsInRange == 0)) {
                    if (iAssignTaskToUnitTypeOnCommand == 0) {
                        f2 = 0.48f;
                    } else if (iCountUnitsOfType < 2) {
                        f2 = 0.29f / (iAssignTaskToUnitTypeOnCommand + iCountUnitsOfType);
                    }
                }
                if (unitType2 == UnitTypeEnum.turret) {
                    if (iCountUnitsOfType == 0) {
                        f2 = 0.47f;
                    } else if (iCountUnitsOfType < 3) {
                        f2 = 0.35f / iCountUnitsOfType;
                    } else if (iCountUnitsOfType < 4) {
                        f2 = 0.025f / iCountUnitsOfType;
                    }
                }
                if (unitType2 == UnitTypeEnum.laserDefence && iCountUnitsOfType == 0) {
                    f2 = 0.018f;
                }
                if (unitType2 == UnitTypeEnum.repairbay && iCountUnitsOfType == 0) {
                    f2 = 0.02f;
                }
                if (unitType2 == UnitTypeEnum.antiAirTurret) {
                    if (iCountUnitsOfType == 0) {
                        f2 = 0.42f;
                    } else if (this.aiController.isInsaneDifficulty()) {
                        if (iCountUnitsOfType < 4) {
                            f2 = 0.3f / iCountUnitsOfType;
                        }
                    } else if (iCountUnitsOfType < 3) {
                        f2 = 0.3f / iCountUnitsOfType;
                    } else if (iCountUnitsOfType < 4) {
                        f2 = 0.02f / iCountUnitsOfType;
                    }
                }
                if (unitType2 == UnitTypeEnum.fabricator && iCountUnitsOfType < 5
                        && rwxGbbHasBudgetFor(unitType2, rwxBuilder, rwxTick, 1.2d)) {
                    if (iAssignTaskToUnitTypeOnCommand == 0) {
                        f2 = 0.11f;
                    } else {
                        f2 = 0.07f / ((0.2f * iAssignTaskToUnitTypeOnCommand) + iCountUnitsOfType);
                    }
                }
                if (unitType2 == UnitTypeEnum.AntiNukeLaucher && ((gameEngine == null || !gameEngine.isInGameOrLobby() || !gameEngine.networkEngine.roomSettings.noNukes)
                        && rwxGbbHasBudgetFor(unitType2, rwxBuilder, rwxTick, 1.2d)
                        && iAssignTaskToUnitTypeOnCommand < 4)) {
                    if (iAssignTaskToUnitTypeOnCommand == 0) {
                        f2 = 0.06f;
                    } else if (iCountUnitsOfType < 1) {
                        f2 = 0.05f / (iAssignTaskToUnitTypeOnCommand + (iCountUnitsOfType * 2));
                    }
                }
                if (z) {
                    CustomUnitConfig customUnitConfig2 = (CustomUnitConfig) unitType2;
                    if (customUnitConfig2.disableUse) {
                        f2 = -2.0f;
                    } else if (!RWX_AI_LEGACY && customUnitConfig2.rwAiBuildDefaultsUntouched) {
                        // RWX：没写 [ai] 键的模组建筑按原版同角色阶梯打分（原来只有 0.05 平权重，
                        // 与原版矿场 0.98/工厂 0.8/炮塔 0.47 差 16~20 倍，AI 永远先挑原版建筑）。
                        if (unitType2.p()) {
                            // 矿场：与 mineFactory 分支同构
                            if (findClosestResource() == null) {
                                f2 = -2.0f;
                            } else if (Utility.getRandomIntInRange(0, 100) < 90) {
                                int i3 = iCountUnitsOfType;
                                if (i3 == 0) {
                                    f2 = !rwxGbbHasBudgetFor(unitType2, rwxBuilder, rwxTick, 0.8d) ? 0.98f : 0.58f;
                                }
                                if (i3 == 1) {
                                    f2 = 0.55f;
                                }
                                if (i3 == 2) {
                                    f2 = 0.4f;
                                }
                                if (i3 >= 3) {
                                    f2 = 0.25f / i3;
                                }
                                if (iAssignTaskToUnitTypeOnCommand >= 3) {
                                    f2 = f2 * 0.6f;
                                }
                            }
                        } else if (customUnitConfig2.isFactory) {
                            // 工厂：与 landFactory 分支同构；experimental 工厂取中间档，避免开局砸空家底
                            if (customUnitConfig2.experimental) {
                                if (iAssignTaskToUnitTypeOnCommand == 0
                                        && rwxGbbHasBudgetFor(unitType2, rwxBuilder, rwxTick, 1.6d)) {
                                    f2 = 0.25f;
                                }
                            } else if (iAssignTaskToUnitTypeOnCommand < 5 || iCountEnemyUnitsInRange == 0) {
                                if (iAssignTaskToUnitTypeOnCommand == 0) {
                                    f2 = 0.8f;
                                } else if (iCountUnitsOfType < 2) {
                                    f2 = 0.46f / (iAssignTaskToUnitTypeOnCommand + (iCountUnitsOfType * 2));
                                }
                            }
                        } else if (customUnitConfig2.canAttack) {
                            // 攻击建筑：与 turret 分支同构
                            if (iCountUnitsOfType == 0) {
                                f2 = 0.47f;
                            } else if (iCountUnitsOfType < 3) {
                                f2 = 0.35f / iCountUnitsOfType;
                            } else if (iCountUnitsOfType < 4) {
                                f2 = 0.025f / iCountUnitsOfType;
                            }
                        } else if (customUnitConfig2.canRepairUnits || customUnitConfig2.canRepairBuildings) {
                            // 维修建筑：与 repairbay 分支同构
                            if (iCountUnitsOfType == 0) {
                                f2 = 0.02f;
                            }
                        } else {
                            f2 = customUnitConfig2.buildPriority;
                            if (iCountUnitsOfType == 0) {
                                f2 += customUnitConfig2.nonInBaseExtraPriority;
                            }
                            if (iAssignTaskToUnitTypeOnCommand == 0) {
                                f2 += customUnitConfig2.nonGlobalExtraPriority;
                            }
                        }
                    } else if ((iAssignTaskToUnitTypeOnCommand < customUnitConfig2.maxGlobal || customUnitConfig2.maxGlobal == -1) && (iCountUnitsOfType < customUnitConfig2.maxEachBase || customUnitConfig2.maxEachBase == -1)) {
                        // 作者写过 [ai] 键：保持原行为，不破坏已有平衡
                        f2 = customUnitConfig2.buildPriority;
                        if (iCountUnitsOfType < customUnitConfig2.recommendedInEachBaseNum) {
                            f2 = customUnitConfig2.recommendedInEachBasePriorityIfUnmet;
                        }
                        if (iCountUnitsOfType == 0) {
                            f2 += customUnitConfig2.nonInBaseExtraPriority;
                        }
                        if (iAssignTaskToUnitTypeOnCommand == 0) {
                            f2 += customUnitConfig2.nonGlobalExtraPriority;
                        }
                        if (unitType2.p() && findClosestResource() == null) {
                            // RWX：不再永久排除。留一个极小权重，让建造流程还有机会换个位置放下去，
                            // 而不是「附近没池子 = 这类建筑永远不建」（MC 矿场就是这样被锁死的）。
                            f2 = 0.002f;
                        }
                    }
                }
                if (this.aiController.isHardOrAboveDifficulty() && unitType2 == UnitTypeEnum.experimentalLandFactory
                        && rwxGbbHasBudgetFor(unitType2, rwxBuilder, rwxTick, 2.0d)) {
                    if (iAssignTaskToUnitTypeOnCommand == 0) {
                        f2 = 0.04f;
                    }
                    if (iAssignTaskToUnitTypeOnCommand == 1
                            && rwxGbbHasBudgetFor(unitType2, rwxBuilder, rwxTick, 3.0d)) {
                        f2 = 0.03f;
                    }
                }
                // RWX：0 造价的「空壳建筑」（模组里常见的占位单位，例如名字就叫「空气」）。
                // 它没有产出、不能攻击，但造价为 0 会让 rwxPriorityMultiplier 给出满权重 1.0，
                // 再叠加 [ai] 的 extraPriority 就长期排在真工厂前面，白占布局格和建造令。
                // 保留第一个（可能是升级链/场景前置），之后不再重复造。
                if (f2 > 0.0f && iCountUnitsOfType >= 1 && rwxIsInertFreeBuilding(unitType2)) {
                    // 置 -1（而不是 0）：最终选择条件是 f2 > f，而 f 初值是 -1，
                    // 0 分依然会被选中 —— 于是「已经有一个空气了」还每轮挑它，
                    // 把唯一的建造令浪费在一个不产出的占位建筑上。
                    f2 = -1.0f;
                }
                // RWX：海军/水面工厂自带高优先级——它不占基地陆地分区，少了会直接没有海上力量。
                // 占领区没成型时不给这个加成，否则 AI 每轮都先挑一个造不了的海军工厂，
                // 白白占掉这一轮的建造机会（实测海军工厂占 BUILD_FAILED 的 80%）。
                if (f2 >= 0.0f && RWX_NAVAL_PRIORITY && RwxFactoryKind.isNaval(unitType2)) {
                    long rwxPt = rwxGbbP ? System.nanoTime() : 0L;
                    boolean rwxNavalReady = rwxNavalTerritoryReady();
                    if (rwxGbbP) rwxGbbNsNaval += System.nanoTime() - rwxPt;
                    if (rwxNavalReady) {
                        f2 += 0.35f;
                    }
                }
                // RWX：convertTo 能升级成建筑工厂/其它工厂的建筑加权——升级链是现成的产能，
                // 优先造它才能在出兵之外补上工厂/建造者，避免一直堆兵营却盖不出厂。
                if (f2 >= 0.0f && RwxFactoryKind.hasFactoryConversion(unitType2)) {
                    f2 += RWX_FACTORY_CONVERSION_BONUS;
                }
                // RWX：按「通往敌方总部的道路」调整工厂权重——
                // LAND 不通降陆军工厂，WATER 不通降海军工厂，两者都不通则加权空军工厂。
                if (f2 >= 0.0f) {
                    long rwxPt = rwxGbbP ? System.nanoTime() : 0L;
                    f2 *= rwxRouteWeight(unitType2);
                    if (rwxGbbP) rwxGbbNsRoute += System.nanoTime() - rwxPt;
                }
                // RWX：按地图地形（水面/陆地）占比调整建造偏好：水多的图更愿意造海军工厂，
                // 陆地工厂略降；与上面的通路可达性叠加（占比=地图层面偏好，通路=这局能不能走）。
                if (f2 >= 0.0f && RWX_AI_TERRAIN_SHARE) {
                    f2 *= rwxTerrainShareWeight(unitType2);
                }
                // RWX：最终分数统一乘真实造价系数。自定义资源不足、builder 自身资源不足
                // 都会在这里降权，而不是等实际扣费失败后再反复重试。
                if (f2 >= 0.0f) {
                    long rwxPt = rwxGbbP ? System.nanoTime() : 0L;
                    f2 *= AiEconomy.rwxPriorityMultiplier(this.aiController, unitType2, 1, rwxBuilder, rwxTick);
                    if (rwxGbbP) rwxGbbNsPrio += System.nanoTime() - rwxPt;
                }
                // RWX：最近建不出来的类型短期降权。
                // 改成「按建造者自己的动作表选楼」之后，候选可能只剩 2~4 种；
                // 其中 footprint 最大的那种如果在这个基地里放不下（dead-end / no-egress），
                // 每轮都会因为分数最高被重新选中，AI 就卡在同一个放不下的楼上反复失败。
                if (f2 >= 0.0f && unitType2 == this.rwxBuildFailType && gameEngine != null
                        && gameEngine.gameTimeMillis - this.rwxBuildFailMs < RWX_BUILD_FAIL_COOLDOWN_MS) {
                    f2 *= 0.2f;
                }
                if (f2 >= 0.0f && (f2 > f || Utility.randomFloatInRange(0.0f, 1.0f) < 0.01d)) {
                    f = f2;
                    unitType = unitType2;
                }
                // RWX：同步记一份「买得起」的最高分。口径与 tryBuildUnit 完全一致
                //（同一个动作对象、同一个 canAfford 调用），避免出现
                //「评分说能买、实际下发时又说买不起」的错配。
                if (f2 > rwxAffordableScore) {
                    long rwxPt = rwxGbbP ? System.nanoTime() : 0L;
                    boolean rwxAffNow = rwxIsAffordableNowCached(rwxBuilder, unitType2, rwxTick);
                    if (rwxGbbP) rwxGbbNsAfford += System.nanoTime() - rwxPt;
                    if (rwxAffNow) {
                        rwxAffordableScore = f2;
                        rwxAffordableType = unitType2;
                    }
                }
            }
        }
        // RWX：最高分买不起就退而求其次。只有「选中的那栋确实买不起」才替换，
        // 选中的本身买得起时保持原样（不去选一个更便宜但分数更低的）。
        boolean rwxFinalAff = true;
        if (unitType != null) {
            long rwxPt = rwxGbbP ? System.nanoTime() : 0L;
            rwxFinalAff = rwxIsAffordableNowCached(rwxBuilder, unitType, rwxTick);
            if (rwxGbbP) rwxGbbNsAfford += System.nanoTime() - rwxPt;
        }
        if (unitType != null && !rwxFinalAff && rwxAffordableType != null) {
            unitType = rwxAffordableType;
            f = rwxAffordableScore;
        }
        this.lastFoundBuildingPriority = f;
        // RWX：诊断——本轮候选到底来自谁的动作表。
        // src=builder 表示只考虑了这个建造者自己能造的楼（正常）；
        // src=zone 表示它一张动作表都没贡献，退回 zone 级并集（说明挑中的建造者什么都造不了）。
        rwxDiagTickBucket();
        if (rwxBuildSrcLogs < 200 && rwxBuilder != null) {
            rwxBuildSrcLogs++;
            StringBuilder rwxNames = new StringBuilder();
            if (rwxBuilderSet != null) {
                int rwxN = 0;
                for (Object rwxT : rwxBuilderSet) {
                    if (rwxN++ > 0) rwxNames.append(',');
                    rwxNames.append(((UnitType) rwxT).getUnitTypeDescriptionShort());
                }
            }
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_BUILD_SRC team=" + this.aiController.teamId
                    + " tick=" + rwxTick
                    + " builder=" + rwxBuilder.r().getUnitTypeDescriptionShort()
                    + " src=" + (rwxBuilderSet == null ? "zone" : "builder")
                    + " types=" + (rwxBuilderSet == null ? -1 : rwxBuilderSet.size())
                    + " [" + rwxNames + "]"
                    + " cand=" + rwxCandN + " pass=" + rwxPassN
                    + " pick=" + (unitType == null ? "-" : unitType.getUnitTypeDescriptionShort())
                    + " aff=" + rwxIsAffordableNowCached(rwxBuilder, unitType, rwxTick)
                    + " affAlt=" + (rwxAffordableType == null ? "-" : rwxAffordableType.getUnitTypeDescriptionShort()));
        }
        if (RWX_AI_STATS) {
            String strKey;
            if (unitType == null) {
                strKey = "<none>";
            } else if (unitType instanceof CustomUnitConfig customUnitConfig4) {
                CustomUnitConfig customUnitConfig3 = customUnitConfig4;
                strKey = unitType.getUnitTypeDescriptionShort() + (customUnitConfig3.rwAiBuildDefaultsUntouched && !RWX_AI_LEGACY ? "|mod-ladder" : "|mod-tuned");
            } else {
                strKey = unitType.getUnitTypeDescriptionShort() + "|core";
            }
            Integer num = (Integer) rwPickCounts.get(strKey);
            rwPickCounts.put(strKey, num == null ? 1 : num.intValue() + 1);
            if ((++rwPickTotal) % 150 == 0) {
                GameEngine.log("RWX_AISTATS total=" + rwPickTotal + " " + rwPickCounts);
            }
        }
        // RWX：aiGBB 慢调用细分诊断（仅 RWX_AI_GBB_PROBE=1 时输出，限流 80 条）
        if (rwxGbbP && rwxGbbProbeLogs < 80) {
            long rwxGbbTEnd = System.nanoTime();
            long rwxGbbTotalNs = rwxGbbTEnd - rwxGbbT0;
            if (rwxGbbTotalNs >= RWX_AI_GBB_SLOW_MS * 1_000_000L) {
                rwxGbbProbeLogs++;
                GameEngine.log("RWX_AI_GBB_SLOW tick=" + rwxTick
                        + " team=" + this.aiController.teamId
                        + " total=" + String.format("%.1f", rwxGbbTotalNs / 1e6)
                        + "ms buildables=" + String.format("%.2f", (rwxGbbT1 - rwxGbbT0) / 1e6)
                        + " airCnt=" + String.format("%.2f", (rwxGbbT2 - rwxGbbT1) / 1e6)
                        + " budget=" + String.format("%.2f", this.rwxGbbProbeBudgetNs / 1e6)
                        + " prio=" + String.format("%.2f", rwxGbbNsPrio / 1e6)
                        + " route=" + String.format("%.2f", rwxGbbNsRoute / 1e6)
                        + " afford=" + String.format("%.2f", rwxGbbNsAfford / 1e6)
                        + " naval=" + String.format("%.2f", rwxGbbNsNaval / 1e6)
                        + " cand=" + rwxCandN + " pass=" + rwxPassN
                        + " actN=" + this.rwxGbbProbeActionN + " evalN=" + this.rwxGbbProbeEvalN
                        + " bMs=" + String.format("%.2f", this.rwxGbbProbeBNs / 1e6)
                        + " canAffMs=" + String.format("%.2f", this.rwxGbbProbeAffNs / 1e6)
                        + " builder=" + (rwxBuilder == null ? "-" : rwxBuilder.r().getUnitTypeDescriptionShort()));
            }
        }
        return unitType;
    }

    /**
     * 窄口径识别“隐藏占位建筑”：模组作者用它触发一次性效果，建成立刻删掉自己。
     *
     * <p>典型定义是 {@code 空气}：零造价、编辑器/小地图隐藏、不可选、不可直接攻击、
     * 零视野，且只有一个 {@code hiddenAction_trigger_remove} 在
     * {@code completeAndActive} 时执行 {@code deleteSelf}。这类单位场上计数恒为 0，
     * 旧逻辑“已有 1 个就不再造”拦不住，必须在候选入口直接排除。
     *
     * <p>刻意<b>不使用</b>泛化 selfDelete 名单：普通 {@code convertTo} 升级建筑也可能是
     * {@code deleteSelf + convertTo}，它们仍然允许进入候选。
     */
    private static boolean rwxIsHiddenSelfDeletingPlaceholder(UnitType type) {
        if (!(type instanceof CustomUnitConfig)) {
            return false;
        }
        CustomUnitConfig c = (CustomUnitConfig) type;
        if (c.canAttack || c.isFactory || c.p() || c.canRepairUnits || c.canRepairBuildings) {
            return false;
        }
        if (!c.isUnselectable || !c.canNotBeDirectlyAttacked || c.showInEditor || c.showOnMinimap) {
            return false;
        }
        if (c.unitStats != null && c.unitStats.fogOfWarSightRange > 0) {
            return false;
        }
        UnitPrice price = type.u();
        if (price == null || price.b() > 0) {
            return false;
        }
        java.util.List<CustomActionDef> rwxDefs = c.rwxActionDefs();
        if (rwxDefs == null) {
            return false;
        }
        for (CustomActionDef rwxDef : rwxDefs) {
            if (rwxDef != null && rwxDef.rwxSelfDeleteOnCompleteAndActive) {
                return true;
            }
        }
        return false;
    }

    /**
     * 0 造价 + 无产出 + 不能攻击的「空壳建筑」。
     *
     * <p>模组里常有这类占位单位（实测有一型直接叫「空气」）。造价为 0 时
     * {@link AiEconomy#rwxPriorityMultiplier} 会给出满权重 1.0，再叠加 {@code [ai]}
     * 里的 extraPriority，得分就能压过真正的工厂，于是 AI 反复造它，
     * 既占了布局格（cell），也把建造令浪费在没有任何作用的建筑上。
     */
    private static boolean rwxIsInertFreeBuilding(UnitType type) {
        if (!(type instanceof CustomUnitConfig)) {
            return false;
        }
        CustomUnitConfig c = (CustomUnitConfig) type;
        if (c.canAttack || c.isFactory || c.p() || c.canRepairUnits || c.canRepairBuildings) {
            return false;
        }
        UnitPrice price = type.u();
        if (price == null || price.b() > 0) {
            return false;
        }
        return RwxFactoryKind.roleOf(type) == io.github.rwx.ai.layout.BaseGridPlanner.ROLE_TECH;
    }

    /* ---------------- 敌方总部路径可达性 → 工厂权重 ---------------- */

    /**
     * 路径不可达时的降权百分比（按百分比降权，不是直接乘一个分数）。
     * 70 表示该工厂得分下降 70%，即乘 0.30（2026-12-19 用户要求：45% → 70%）。
     */
    private static final int RWX_ROUTE_PENALTY_PCT =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_ROUTE_PENALTY_PCT", 70, 0, 95);
    /**
     * 陆海都不通时空军工厂的加权百分比。60 表示得分提高 60%，即乘 1.60。
     */
    private static final int RWX_ROUTE_AIR_BONUS_PCT =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_ROUTE_AIR_BONUS_PCT", 60, 0, 200);
    /** 由百分比换算出的实际乘数。 */
    private static final float RWX_ROUTE_PENALTY = 1.0f - (RWX_ROUTE_PENALTY_PCT / 100.0f);
    private static final float RWX_ROUTE_AIR_BONUS = 1.0f + (RWX_ROUTE_AIR_BONUS_PCT / 100.0f);
    /** 连通组查询缓存：2 秒内复用，避免每帧扫全场找总部。 */
    private static final long RWX_ROUTE_CACHE_MS = 2000L;
    /**
     * 环扫半径（格）。基地中心与总部中心常常落在建筑格、不可通行格上，直接拿中心点查连通组
     * 会永远拿到 -1（例如总部在陆地上，WATER 组必然是 -1）。必须向外找最近的
     * 「该移动类型可通行」格，再比较连通组。基地本身可能占 40 格见方，中心到海岸往往超过 20 格，
     * 所以自身查询半径要足够大。
     */
    private static final int RWX_ROUTE_SCAN_TILES =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_ROUTE_SCAN", 32, 2, 96);
    /** 敌方目标只做「逃出自身建筑足迹」的短扫，避免每 2 秒几百次大范围环扫。 */
    private static final int RWX_ROUTE_TARGET_SCAN_TILES =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_ROUTE_TARGET_SCAN", 10, 1, 48);
    /** 总部不可用时，最多再抽查多少个敌方建筑来判定可达性（控制每 2 秒的环扫开销）。 */
    private static final int RWX_ROUTE_MAX_TARGETS =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_ROUTE_TARGETS", 24, 1, 200);

    /** bit0 = 通往敌方总部的 LAND 路径可达；bit1 = WATER 路径可达。 */
    private int rwxRouteBits = 3;
    private long rwxRouteStamp = -1L;
    private static int rwxRouteLogs = 0;

    private int rwxRouteBits() {
        GameEngine ge = GameEngine.getInstance();
        if (ge == null) {
            return 3;
        }
        long now = ge.gameTimeMillis;
        if (this.rwxRouteStamp >= 0L && now - this.rwxRouteStamp < RWX_ROUTE_CACHE_MS) {
            return this.rwxRouteBits;
        }
        this.rwxRouteStamp = now;
        BaseUnit hq = rwxFindEnemyHQ();
        if (hq == null) {
            this.rwxRouteBits = 3;
            return 3;
        }
        short landGroup = rwxNearestGroup(this.posX, this.posY, UnitMovementType.LAND,
                RWX_ROUTE_SCAN_TILES);
        short waterGroup = rwxNearestGroup(this.posX, this.posY, UnitMovementType.WATER,
                RWX_ROUTE_SCAN_TILES);
        // 总部自身也用大半径：敌方总部同样在自家建筑群内部，短扫取不到海岸线。
        short hqLand = rwxNearestGroup(hq.posX, hq.posY, UnitMovementType.LAND,
                RWX_ROUTE_SCAN_TILES);
        short hqWater = rwxNearestGroup(hq.posX, hq.posY, UnitMovementType.WATER,
                RWX_ROUTE_SCAN_TILES);
        int bits = 0;
        if (landGroup > 0 && hqLand == landGroup) {
            bits |= 1;
        }
        if (waterGroup > 0 && hqWater == waterGroup) {
            bits |= 2;
        }
        // 总部本身查不到对应连通组（总部在内陆 → WATER 必然 -1；总部未成形时可能退化到某个
        // 任意敌方单位）时，再抽查敌方建筑：只要能摸到敌方任意一个基地建筑，就算这条路走得通。
        if (bits != 3) {
            if ((bits & 1) == 0 && landGroup > 0 && rwxReachesEnemyBy(UnitMovementType.LAND, landGroup)) {
                bits |= 1;
            }
            if ((bits & 2) == 0 && waterGroup > 0 && rwxReachesEnemyBy(UnitMovementType.WATER, waterGroup)) {
                bits |= 2;
            }
        }
        this.rwxRouteBits = bits;
        if (rwxRouteLogs < 24) {
            rwxRouteLogs++;
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_ROUTE zone=" + this.strategyId
                    + " land=" + ((bits & 1) != 0 ? 1 : 0)
                    + " water=" + ((bits & 2) != 0 ? 1 : 0)
                    + " g=" + landGroup + "/" + hqLand + "," + waterGroup + "/" + hqWater
                    + " pen=" + RWX_ROUTE_PENALTY_PCT + "% air=+" + RWX_ROUTE_AIR_BONUS_PCT + "%"
                    + " hq=" + hq.r().getUnitTypeDescriptionShort());
        }
        return bits;
    }

    /** 我方该连通组能否摸到任意一个敌方建筑（总部已单独查过，这里只补漏）。 */
    private boolean rwxReachesEnemyBy(UnitMovementType mt, short myGroup) {
        BaseUnit[] all = BaseUnit.bE.a();
        int size = Math.min(BaseUnit.bE.size(), all == null ? 0 : all.length);
        int scanned = 0;
        for (int i = 0; i < size && scanned < RWX_ROUTE_MAX_TARGETS; i++) {
            BaseUnit u = all[i];
            if (u == null || u.isDead || !u.isAlive() || !RwxFactoryKind.rwxIsBuilding(u) || !rwxIsEnemyUnit(u)) {
                continue;
            }
            scanned++;
            if (rwxNearestGroup(u.posX, u.posY, mt, RWX_ROUTE_TARGET_SCAN_TILES) == myGroup) {
                return true;
            }
        }
        return false;
    }

    /** 敌方单位（不同队色）。TEAM_ALL 一律不算敌方。 */
    private boolean rwxIsEnemyUnit(BaseUnit u) {
        return u != null && u.team != null && u.team != this.aiController && u.team.c(this.aiController);
    }

    /** 敌方总部：优先原版 commandCenter，其次敌方建筑，最后任意敌方单位。 */
    private BaseUnit rwxFindEnemyHQ() {
        BaseUnit[] all = BaseUnit.bE.a();
        int size = Math.min(BaseUnit.bE.size(), all == null ? 0 : all.length);
        BaseUnit best = null;
        int bestScore = -1;
        for (int i = 0; i < size; i++) {
            BaseUnit u = all[i];
            if (u == null || u.isDead || !u.isAlive() || u.team == null) {
                continue;
            }
            if (u.team == this.aiController || !u.team.c(this.aiController)) {
                continue;
            }
            int score;
            if (u.r() == UnitTypeEnum.commandCenter) {
                score = 100;
            } else if (RwxFactoryKind.rwxIsBuilding(u)) {
                score = 50;
            } else {
                score = 10;
            }
            if (score > bestScore) {
                bestScore = score;
                best = u;
            }
        }
        return best;
    }

    /**
     * 以 (x,y) 所在格为中心向外环扫，返回最近的「该移动类型可通行」格的连通组 id。
     *
     * <p>中心格本身可通行时直接返回，不产生额外开销。找不到返回 -1。
     */
    private short rwxNearestGroup(float x, float y, UnitMovementType mt, int maxRing) {
        GameEngine ge = GameEngine.getInstance();
        if (ge == null || ge.tileMap == null) {
            return -1;
        }
        com.corrodinggames.rts.game.map.TileMap tm = ge.tileMap;
        if (tm.tileWorldSizeX <= 0 || tm.tileWorldSizeY <= 0) {
            return -1;
        }
        int cx = (int) (x * tm.tileScaleX);
        int cy = (int) (y * tm.tileScaleY);
        short g = rwxGroupAt(tm, cx, cy, mt);
        if (g > 0) {
            return g;
        }
        for (int r = 1; r <= maxRing; r++) {
            for (int dx = -r; dx <= r; dx++) {
                int edge = r - Math.abs(dx);
                if (edge == 0) {
                    g = rwxGroupAt(tm, cx + dx, cy, mt);
                    if (g > 0) {
                        return g;
                    }
                } else {
                    g = rwxGroupAt(tm, cx + dx, cy + edge, mt);
                    if (g > 0) {
                        return g;
                    }
                    g = rwxGroupAt(tm, cx + dx, cy - edge, mt);
                    if (g > 0) {
                        return g;
                    }
                }
            }
        }
        return -1;
    }

    private short rwxGroupAt(com.corrodinggames.rts.game.map.TileMap tm, int tx, int ty, UnitMovementType mt) {
        if (!tm.isInBounds(tx, ty)) {
            return -1;
        }
        return GameViewUtils.b((tx + 0.5f) * tm.tileWorldSizeX, (ty + 0.5f) * tm.tileWorldSizeY, mt);
    }

    /**
     * 按地图地形占比调整建造权重（开关 RWX_AI_TERRAIN_SHARE，默认开，-Drwx.terrainShare=false 关）。
     *
     * <p>水面占比越大越愿意造海军工厂/海军相关建筑；陆地占比大时海军工厂略降权。
     * 与 {@link #rwxRouteWeight}（通路可达性）叠加：占比是「地图层面」的偏好，通路是「这局能不能走」。
     * 只在 0.7 ~ 1.5 之间，不压过主权重。
     *
     * <p>RWX：地图水面够多（≥ 15%）时，**无论有没有海军工厂**，陆军工厂（ROLE_PRODUCTION）
     * 长期再 ×0.7 —— 水面占比是地图的客观条件，造出海军工厂也不改变它（2026-12-19 用户要求）。
     */
    private float rwxTerrainShareWeight(UnitType type) {
        if (!RWX_AI_TERRAIN_SHARE || type == null) {
            return 1.0f;
        }
        float water = io.github.rwx.ai.RwxMapTerrainStats.waterFraction();
        if (water <= 0f) {
            return 1.0f;
        }
        int role = RwxFactoryKind.roleOf(type);
        float w = io.github.rwx.ai.RwxMapTerrainStats.roleWeight(role);
        if (role == io.github.rwx.ai.layout.BaseGridPlanner.ROLE_PRODUCTION
                && water >= 0.15f) {
            // 水多图：陆军工厂长期再降 0.7（与 terrainShareWeight 叠加，最低到 0.75*0.7≈0.53）。
            w *= 0.7f;
        }
        return w;
    }

    /** 本队是否已经有海军工厂（任意存活建筑）。带 2 秒缓存，避免每候选都扫。 */
    private boolean rwxHasNavalFactory() {
        long now = io.github.rwx.probe.RwxPerf.now();
        if (this.rwxHasNavalStamp >= 0L
                && now - this.rwxHasNavalStamp < 2_000_000_000L) {
            return this.rwxHasNavalCache;
        }
        this.rwxHasNavalStamp = now;
        boolean found = false;
        BaseUnit[] all = BaseUnit.bE.a();
        int size = Math.min(BaseUnit.bE.size(), all == null ? 0 : all.length);
        for (int i = 0; i < size; i++) {
            BaseUnit u = all[i];
            if (u == null || u.isDead || !u.isAlive()) {
                continue;
            }
            if (!RwxFactoryKind.rwxIsBuilding(u)) {
                continue;
            }
            if (!(u.team == this.aiController || (u.team != null && u.team.d(this.aiController)))) {
                continue;
            }
            UnitType t = u.r();
            if (t != null && RwxFactoryKind.isNaval(t)) {
                found = true;
                break;
            }
        }
        this.rwxHasNavalCache = found;
        return found;
    }

    private long rwxHasNavalStamp = -1L;
    private boolean rwxHasNavalCache = false;

    /** 按角色返回权重乘数：LAND 不通降陆军，WATER 不通降海军，两者都不通升空军。 */
    private float rwxRouteWeight(UnitType type) {
        int bits = rwxRouteBits();
        boolean land = (bits & 1) != 0;
        boolean water = (bits & 2) != 0;
        if (land && water) {
            return 1.0f;
        }
        int role = RwxFactoryKind.roleOf(type);
        if (!land && !water) {
            if (role == io.github.rwx.ai.layout.BaseGridPlanner.ROLE_AIR_FACTORY) {
                return RWX_ROUTE_AIR_BONUS;
            }
            if (role == io.github.rwx.ai.layout.BaseGridPlanner.ROLE_PRODUCTION
                    || role == io.github.rwx.ai.layout.BaseGridPlanner.ROLE_NAVAL_FACTORY) {
                return RWX_ROUTE_PENALTY;
            }
            return 1.0f;
        }
        if (!land && role == io.github.rwx.ai.layout.BaseGridPlanner.ROLE_PRODUCTION) {
            return RWX_ROUTE_PENALTY;
        }
        if (!water && role == io.github.rwx.ai.layout.BaseGridPlanner.ROLE_NAVAL_FACTORY) {
            return RWX_ROUTE_PENALTY;
        }
        return 1.0f;
    }

    /* JADX INFO: renamed from: a */
    public int countUnitsForBuildStrategy(UnitBuildStrategy unitBuildStrategy) {
        int iCountUnitsOfType = 0;
        Iterator it = unitBuildStrategy.unitPriorities.iterator();
        while (it.hasNext()) {
            iCountUnitsOfType += countUnitsOfType(((UnitBuildPriority) it.next()).unitType);
        }
        return iCountUnitsOfType;
    }

    /* JADX INFO: renamed from: c */
    public int countUnitsOfType(UnitType unitType) {
        int i = 0;
        // RWX：同兵种共用一条名单；桶是 unitsInZone 按 unitType 的分组视图，
        // 下面的谓词链与整表扫时逐字相同（unitType 不变 ⇒ 候选集相同 ⇒ 结果相同）。
        UnitList unitList = rwxZoneBuckets ? rwxTypeBucket(unitType) : this.unitsInZone;
        BaseUnit[] baseUnitArrA = unitList.a();
        int size = unitList.size();
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_LIST, size);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_TYPE, size);
        if (rwxZoneBuckets) {
            rwxVerifyTypeBucket(unitType, unitList);
        }
        for (int i2 = 0; i2 < size; i2++) {
            BaseUnit baseUnit = baseUnitArrA[i2];
            if (baseUnit.team == this.aiController && baseUnit.unitType == unitType && countUnitsForStrategy(baseUnit)) {
                i++;
            }
        }
        return i;
    }

    /* JADX INFO: renamed from: d */
    public int countIdleCombatUnits() {
        int i = 0;
        // RWX：区域化名单——isCombatCustomUnit 要求 !canUnitAttack() == !r().m()（静态），
        // 所以「非建造兵种」是它的必要条件；桶保序，谓词链原样再跑一遍。
        UnitList unitList = rwxChecked(rwxIdleCandidates(), 1, "idle");
        BaseUnit[] baseUnitArrA = unitList.a();
        int size = unitList.size();
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_LIST, size);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_IDLE, size);
        for (int i2 = 0; i2 < size; i2++) {
            BaseUnit baseUnit = baseUnitArrA[i2];
            if (baseUnit.team == this.aiController && (baseUnit instanceof OrderableUnit)) {
                OrderableUnit orderableUnit = (OrderableUnit) baseUnit;
                if (belongsToZoneUnit(orderableUnit, false) && !orderableUnit.isActive && orderableUnit.aB == null && this.aiController.isCombatCustomUnit(orderableUnit) && this.aiController.isEligibleUnitForRandomSelection(orderableUnit)) {
                    i++;
                }
            }
        }
        return i;
    }

    /* JADX INFO: renamed from: e */
    public int getNumberOfCombatUnits() {
        return this.numberOfCombatUnits;
    }

    /* JADX INFO: renamed from: f */
    public boolean hasEnemyUnits() {
        return countEnemyUnits() != 0;
    }

    /* JADX INFO: renamed from: g */
    public BaseUnit getClosestEnemyUnit() {
        // RWX：原实现每调用扫一遍全场 bE（约 1100 单位 × 重谓词），是大后期 aiStrat 尖峰主源之一。
        // 改为空间索引局部查询：b(posX,posY,radius+120) 的通过集是原盒判定的超集（|dx|<=R+r_u ⊇ |dx|<R），
        // 谓词链逐字保留，再在命中者里取真·最近（原名 closest，但旧实现返回的是 bE 序第一个，顺手修正）。
        float f = this.radius + 120.0f;
        BaseUnit best = null;
        float bestDs = Float.MAX_VALUE;
        for (BaseUnit baseUnit : GameEngine.getInstance().unitSpatialIndex.b(this.posX, this.posY, f)) {
            if (baseUnit.posX + f > this.posX && baseUnit.posX - f < this.posX && baseUnit.posY + f > this.posY && baseUnit.posY - f < this.posY && baseUnit.team != this.aiController && isUnitInRange(baseUnit, 120.0f) && baseUnit.team.c(this.aiController) && this.aiController.isUnitAllowedForSelection(baseUnit)) {
                float ds = Utility.distanceSq(baseUnit.posX, baseUnit.posY, this.posX, this.posY);
                if (ds < bestDs) {
                    bestDs = ds;
                    best = baseUnit;
                }
            }
        }
        return best;
    }

    /* JADX INFO: renamed from: h */
    public int countEnemyUnits() {
        return countEnemyUnitsInRange(60.0f);
    }

    /* JADX INFO: renamed from: a */
    public int countEnemyUnitsInRange(float f) {
        // RWX：同上——空间索引超集 + 原谓词链逐字保留（含 canAttack / 可见性判定）。
        int i = 0;
        float f2 = this.radius + f;
        for (BaseUnit baseUnit : GameEngine.getInstance().unitSpatialIndex.b(this.posX, this.posY, f2)) {
            if (baseUnit.posX + f2 > this.posX && baseUnit.posX - f2 < this.posX && baseUnit.posY + f2 > this.posY && baseUnit.posY - f2 < this.posY && baseUnit.team != this.aiController && isUnitInRange(baseUnit, f) && baseUnit.team.c(this.aiController) && baseUnit.canAttack() && this.aiController.isUnitAllowedForSelection(baseUnit)) {
                i++;
            }
        }
        return i;
    }

    /* JADX INFO: renamed from: i */
    public void commandUnitsToAttackClosestEnemy() {
        GameEngine gameEngine = GameEngine.getInstance();
        BaseUnit closestEnemyUnit = getClosestEnemyUnit();
        if (closestEnemyUnit != null) {
            Command commandNewCommandForTeam = gameEngine.commandController.newCommandForTeam(this.aiController);
            // RWX：谓词要求 team == aiController，走本队快照
            BaseUnit[] baseUnitArrA = this.aiController.rwxTeamUnits();
            int size = Math.min(this.aiController.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
            // 建造令在途时不要把建造者拉去集结，否则它会丢下工地跑去攻击，建筑永远建不完。
            boolean rwxBuilderBusy = this.rwxLastBuilder != null && this.rwxLastBuildOrderMs > 0L
                    && gameEngine.gameTimeMillis - this.rwxLastBuildOrderMs < RWX_BUILD_ORDER_GRACE_MS;
            for (int i = 0; i < size; i++) {
                BaseUnit baseUnit = baseUnitArrA[i];
                if (rwxBuilderBusy && baseUnit == this.rwxLastBuilder) {
                    continue;
                }
                if (baseUnit instanceof OrderableUnit orderableUnit) {
                    if (baseUnit.team == this.aiController && this.aiController.canUnitEngageTarget(baseUnit, closestEnemyUnit) && this.aiController.isEligibleUnitForRandomSelection(orderableUnit) && orderableUnit.hasNoCurrentWaypoint()) {
                        if (!baseUnit.isActive) {
                            if (AIController.isPathPossibleForUnit(baseUnit, this.posX, this.posY, 800.0f)) {
                                commandNewCommandForTeam.addUnitToCommand(orderableUnit);
                            }
                        } else if (AIController.isPathPossibleForUnit(baseUnit, this.posX, this.posY, 540.0f)) {
                            commandNewCommandForTeam.addUnitToCommand(orderableUnit);
                        }
                    }
                }
            }
            commandNewCommandForTeam.setAttackTarget(closestEnemyUnit);
        }
    }

    /* JADX INFO: renamed from: a */
    public boolean countUnitsForStrategy(BaseUnit baseUnit) {
        return belongsToZone(baseUnit, false);
    }

    /* JADX INFO: renamed from: a */
    public boolean belongsToZone(BaseUnit baseUnit, boolean z) {
        if (baseUnit instanceof OrderableUnit rwxOrderable) {
            if (rwxOrderable.aC == this) {
                if (!z || isUnitInside(baseUnit)) {
                    return true;
                }
                return false;
            }
            // RWX：aC 还没被分配时按位置归属。否则「单位明明站在 zone 里，
            // 却因为这个引用没写上而被当成别家的」，建造者永远找不到。
            if (rwxOrderable.aC == null && isUnitInside(baseUnit)) {
                return true;
            }
        }
        return false;
    }

    /* JADX INFO: renamed from: a */
    public boolean belongsToZoneUnit(OrderableUnit orderableUnit, boolean z) {
        if (orderableUnit.aC == this) {
            if (!z || isUnitInside(orderableUnit)) {
                return true;
            }
            return false;
        }
        // RWX：同上，aC 未分配时按位置归属。
        if (orderableUnit.aC == null && isUnitInside(orderableUnit)) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: j */
    public int countEnemyUnitsInsideZone() {
        int i = 0;
        for (Object zoneUnit : getUnitsInZoneIterator()) {
            BaseUnit baseUnit = (BaseUnit) zoneUnit;
            if (this.aiController != baseUnit.team && baseUnit.team.c(this.aiController) && (baseUnit instanceof OrderableUnit) && isUnitInside(baseUnit)) {
                i++;
            }
        }
        return i;
    }

    /* JADX INFO: renamed from: k */
    public UnitListIterator getUnitsInZoneIterator() {
        return GameEngine.getInstance().unitSpatialIndex.b(this.posX, this.posY, this.radius);
    }

    /* JADX INFO: renamed from: x */
    private OrderableUnit findIdleCombatUnit() {
        return findBuilderForUnitType((UnitType) null, (PointF) null, true);
    }

    /**
     * RWX 通用判定：这个单位能不能承担建造任务。
     * 不看阵营、不看单位名，只看引擎能力字段——所以任何模组的任何单位都适用。
     */
    private static boolean rwxIsBuilderCapable(BaseUnit baseUnit) {
        // 克隆自官方 1.15：com.corrodinggames.rts.game.a.a$13.a(com.corrodinggames.rts.game.units.as)
        // 官方字节码：
        //   u.m()                                   -> useAsBuilder
        //   u instanceof CustomUnitConfig && c.fw   -> disableUse，命中就排除
        //   u.o() == ao.e                           -> 移动类型等于 WATER，命中就排除
        // 结论：官方只问「是不是建造者」，建筑照样可以，唯一排除的是禁用项和水面单位。
        UnitType unitType = baseUnit.r();
        if (!unitType.m()) {
            return false;
        }
        if (unitType instanceof CustomUnitConfig && ((CustomUnitConfig) unitType).disableUse) {
            return false;
        }
        return unitType.o() != UnitMovementType.WATER;
    }

    public OrderableUnit findAvailableBuilderForDiag() {
        return findAvailableBuilderForUnitType(null);
    }

    public int unitsInZoneSize() {
        return this.unitsInZone.size();
    }

    public String zoneUnitNames() {
        StringBuilder sb = new StringBuilder();
        for (Object o : this.unitsInZone) {
            if (!(o instanceof OrderableUnit)) {
                continue;
            }
            OrderableUnit u = (OrderableUnit) o;
            sb.append(u.r().getUnitTypeDescriptionShort());
            sb.append(u.aC == this ? "(here)" : u.aC == null ? "(aC=null)" : "(otherZone)");
            sb.append(u.r().m() ? "[B]" : "[-]");
            sb.append(u.r() instanceof CustomUnitConfig ? (((CustomUnitConfig) u.r()).useAsBuilder ? "U" : "u") : "?");
            // RWX：isPrimary 的三条口径逐条摊开，否则「某阵营几乎不盖楼」只能靠猜。
            // F=是工厂队列 P=动作表里能产出东西 I=被 isUnitInside 认可
            sb.append(u instanceof FactoryQueueInterface ? "F" : "f");
            sb.append(rwxCanProduceAnything(u) ? "P" : "p");
            sb.append(isUnitInside(u) ? "I" : "i");
            sb.append(' ');
        }
        return sb.toString().trim();
    }

    /* JADX INFO: renamed from: y */
    private OrderableUnit findAvailableBuilder() {
        // RWX：轮转挑建造者。
        // 旧实现走 findBuilderForUnitType(null)，pointF==null 时它返回"第一个满足条件的"，
        // 于是同一个建造者永远被选中 —— 如果它是个只会造炮塔的建筑工厂，
        // 陆军工厂/海军工厂就永远轮不到，AI 表现成"有建造者但什么都不盖"。
        // 现在从 rwxBuilderRR 开始环形扫，每个建造者都有机会当"本轮主建造者"，
        // 再由 getBestBuildingToBuild 按它<em>自己的动作表</em>选楼。
        BaseUnit[] units = this.aiController.rwxTeamUnits();
        int size = Math.min(this.aiController.rwxSnapSize, units.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        // RWX：建造者链路诊断。只在进图后头几分钟每 600 tick 打一次，
        // 用来定位「AI 选完阵营就再也不建造」——看队伍快照里到底有没有可用建造者。
        rwxDiagBuilder(size, units);
        if (size <= 0) {
            return null;
        }
        int start = this.rwxBuilderRR % size;
        this.rwxBuilderRR++;
        this.lastTimeBuilt = 0;
        for (int k = 0; k < size; k++) {
            int i = (start + k) % size;
            BaseUnit baseUnit = units[i];
            if (baseUnit == null || baseUnit.isDead || !baseUnit.isAlive() || baseUnit.team != this.aiController) {
                continue;
            }
            if (baseUnit.transportContainer != null) {
                continue;
            }
            if (!(baseUnit instanceof OrderableUnit) || !rwxIsBuilderCapable(baseUnit)) {
                continue;
            }
            if (!(countUnitsForStrategy(baseUnit) || isUnitInside(baseUnit))) {
                continue;
            }
            OrderableUnit ou = (OrderableUnit) baseUnit;
            // RWX：名义建造者 ≠ 会建造。模组里有「选择专精迷你」这类单位，
            // useAsBuilder 为真、却被当成建造者选中，动作表里一条建造动作都没有，
            // 于是 AI 每轮都挑它、每轮都挑不出楼（日志 src=zone types=-1 pick=-）。
            // 这里按动作表把它筛掉，轮转才有机会走到真正的工厂/建造车。
            if (!rwxHasAnyBuildAction(ou)) {
                continue;
            }
            if (!AIUnitActionUtils.isIdleOrReclaiming(ou)) {
                // RWX 2026-12-23：开局期放宽——刚出厂/刚转换出来的建造者常带着一条「走出工厂」的
                // 普通 move 路径点，isIdleOrReclaiming 会一直判它忙（实测 team1 建造者 tick 503 已在
                // 快照里却 idle=0，第一栋楼被拖到 598）。开局期允许直接抢过这条 move 下建造令
                // （新命令会覆盖旧路径点）；只认 move，不碰 build/attack/reclaim 等在途任务。
                if (!(rwxIsOpeningFast() && rwxIsPlainMove(ou))) {
                    continue;
                }
            }
            this.lastTimeBuilt++;
            return ou;
        }
        return null;
    }

    /** RWX 2026-12-23：当前路径点是不是一条普通移动（开局期抢建造者用）。 */
    private static boolean rwxIsPlainMove(OrderableUnit ou) {
        try {
            UnitCommand cw = ou.getCurrentWaypoint();
            return cw != null && cw.getCommandType() == UnitCommandType.move;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 建造者链路诊断：把最近一次扫描的结果存下来，由队伍诊断统一输出。 */
    private int rwxBuilderDiagCount = 0;
    private String rwxBuilderScanSummary = "";

    /** 最近一次建造者扫描的摘要，给 {@code RWX_TEAM_DIAG} 用。 */
    public String rwxBuilderScanSummary() {
        return this.rwxBuilderScanSummary;
    }

    private void rwxDiagBuilder(int size, BaseUnit[] units) {
        // RWX：原来这里要求 currentTick % 600 == 0 才记，但本方法只在 zone 分数够、
        // 真正去挑建造者的那几 tick 被调用（实测是 96/746/946…），永远撞不上 600 的倍数，
        // 于是「AI 有建造者却什么都不盖」这个最需要数据的问题，日志里一行都没有。
        // 现在改成每次扫描都留一份摘要，由 AIController 的队伍诊断按固定节奏打出来。
        if (size <= 0) {
            this.rwxBuilderScanSummary = "snap=0";
            return;
        }
        rwxBuilderDiagCount++;
        int builders = 0, capable = 0, inZone = 0, buildAction = 0, idle = 0, passed = 0;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < size; i++) {
            BaseUnit u = units[i];
            if (u == null || u.isDead || !u.isAlive() || u.team != this.aiController) continue;
            builders++;
            if (sb.length() < 160) {
                sb.append(u.r().getUnitTypeDescriptionShort()).append(' ');
            }
            if (!(u instanceof OrderableUnit) || !rwxIsBuilderCapable(u)) {
                continue;
            }
            capable++;
            OrderableUnit ou = (OrderableUnit) u;
            boolean zoneOk = countUnitsForStrategy(u) || isUnitInside(u);
            boolean hasBuild = rwxHasAnyBuildAction(ou);
            boolean isIdle = AIUnitActionUtils.isIdleOrReclaiming(ou);
            if (zoneOk) inZone++;
            if (hasBuild) buildAction++;
            if (isIdle) idle++;
            if (zoneOk && hasBuild && isIdle) passed++;
        }
        this.rwxBuilderScanSummary = "snap=" + size + " alive=" + builders
                + " capable=" + capable + " inZone=" + inZone
                + " buildAction=" + buildAction + " idle=" + idle
                + " passed=" + passed
                + " units=[" + sb.toString().trim() + "]";
    }

    private int rwxBuilderRR = 0;

    /**
     * 「选出来了但没建成」的建筑类型 → 降权截止时刻（gameTimeMillis）。
     *
     * <p>为什么不是单个槽位：原来是 {@code rwxBuildFailType} 一个字段，只记得最近失败的那一型。
     * 候选只有 2~4 种时会退化成 ping-pong——A 失败记下 A，下一轮 A 被压 0.2 倍于是改选 B，
     * B 也失败就记下 B（把 A 的记录冲掉），下一轮 B 被压于是又选回 A，如此无限循环。
     * 实测 3 队 tick 553~576 每 4 tick 在「MC矿场 / MC战争工厂3」之间来回切，
     * 两栋楼一栋都没盖成，建筑数从此卡死。
     *
     * <p>窗口仍然保持 20 秒（跨不过 zone 周期也没关系）：真正解决 ping-pong 的是「按类型记录」，
     * 不是把窗口拉长。实测把窗口拉到 90 秒反而更糟——候选只有几种时会被长时间全部压制，
     * AI 干脆不扩张（zones 卡在 1，建筑数比改动前还少）。
     */
    /**
     * 最近一次「选出来了但没建成」的建筑类型与时间，用于短期降权。
     *
     * <p>注意：这里保持**单槽**是实测结论，不是偷懒。
     * 曾改成「按类型记录（IdentityHashMap）」来消除 A/B 两型互相顶替的 ping-pong，
     * 逻辑上更对，但实测更差：候选只有 4~7 种时，多个类型同时被压 0.2 倍，
     * AI 反而挑不出楼，3 队建筑数从 3~4 栋掉到 1~2 栋、zones 卡在 1 不扩张。
     * 也试过把窗口从 20 秒拉到 90 秒，结果同样是变差。
     * 所以这里保留原实现，问题记录在 docs 里，等有更好的方案再动。
     */
    private UnitType rwxBuildFailType = null;
    private long rwxBuildFailMs = 0L;
    private static final long RWX_BUILD_FAIL_COOLDOWN_MS = 20000L;
    /** 「买不起」明细日志的条数上限（每 zone 20 条）。 */
    private int rwxBuildAffordLogs = 0;
    private int rwxSerialWaitLogs = 0;
    private int rwxBuildIssueLogs = 0;
    private int rwxCandSkipLogs = 0;
    private String rwxSerialPendingName = "-";
    private float rwxSerialPendingProg = -1.0f;

    /** 记录一次建造失败，让这一型在接下来 20 秒内被压低权重。 */
    private void rwxNoteBuildFail(UnitType t) {
        if (t == null) {
            return;
        }
        this.rwxBuildFailType = t;
        GameEngine ge = GameEngine.getInstance();
        this.rwxBuildFailMs = ge == null ? 0L : ge.gameTimeMillis;
    }

    /**
     * 这个单位自己的动作表里有没有「建造建筑」的动作。
     *
     * <p>只看动作存在性，不看能不能立刻付得起 —— 钱不够也是建造者，
     * 只是这一轮选不上而已。{@code useAsBuilder} 单独为真不算数。
     */
    private static boolean rwxHasAnyBuildAction(OrderableUnit ou) {
        ArrayList actions = ou.getAvailableActions();
        if (actions == null) {
            return false;
        }
        for (Object o : actions) {
            AbstractUnitAction action = (AbstractUnitAction) o;
            UnitType t = action.getAttachedUnitType();
            // RWX：aiConsiderSameAsBuilding 标记的产出才是 AI 眼中的建筑，
            // 与 rwxBuilderBuildables / rwxRefreshBuildableSet 保持同一口径。
            UnitType consider = action.getAiConsiderSameAsBuildingUnitType();
            if (consider != null) {
                t = consider;
            }
            if (t != null && t.isBuildingUnit()) {
                return true;
            }
        }
        return false;
    }

    /**
     * RWX 2026-12-22：给 {@link AIController} 选「主 zone 锚点」用——能建造（useAsBuilder）
     * 且动作表里真的有建筑可造的单位（模组基地本身就是建造者的那一类）。
     */
    public static boolean rwxHasAnyBuildActionForAI(OrderableUnit ou) {
        try {
            return rwxHasAnyBuildAction(ou);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 这个建造者现在能不能真的建起这一型（动作可用 + 付得起）。
     *
     * <p>口径刻意与 {@code tryBuildUnit()} 里的判定逐条对齐——同一个
     * {@code findActionForUnitType}、同一个 {@code b()}、同一个 {@code canAfford}。
     * 如果这里用另一套（比如只看 AiEconomy 的预算模型），就会出现
     * 「评分认为买得起、下发时又说买不起」的错配，那比不判断更糟。
     *
     * <p>{@code builder == null} 时返回 true 表示「不干预」：候选来自 zone 级并集时
     * 没有确定的建造者，此时无从判断，交给后续流程处理。
     */
    /**
     * RWX：带缓存的「现在买得起吗」。GBB 对每个候选都会调一次，旧实现每次都
     * {@code findActionForUnitType} 从头扫动作表（O(动作数)）再算 b()/canAfford；
     * 这里优先复用 {@link #rwxBuilderActionMap} 里本 tick 已扫好的代表动作。
     */
    private boolean rwxIsAffordableNowCached(BaseUnit builderUnit, UnitType type, long tick) {
        if (builderUnit == null || type == null || !(builderUnit instanceof OrderableUnit)) {
            return true;
        }
        if (this.rwxBuilderCanBTick == tick && this.rwxBuilderCanBFor == builderUnit) {
            Object o = this.rwxBuilderActionMap.get(type);
            if (o == null) {
                return false;
            }
            AbstractUnitAction action = (AbstractUnitAction) o;
            try {
                if (action.isNotAvailable(builderUnit)) {
                    return false;
                }
                if (!action.b(builderUnit)) {
                    return false;
                }
                return action.canAfford(builderUnit, false);
            } catch (Throwable ignored) {
                return true;
            }
        }
        return rwxIsAffordableNow(builderUnit, type);
    }

    private static boolean rwxIsAffordableNow(BaseUnit builderUnit, UnitType type) {
        if (builderUnit == null || type == null) {
            return true;
        }
        if (!(builderUnit instanceof OrderableUnit)) {
            return true;
        }
        OrderableUnit builder = (OrderableUnit) builderUnit;
        try {
            AbstractUnitAction action = builder.findActionForUnitType(type, true);
            if (action == null) {
                return false;
            }
            // RWX 2026-12-21：锁定动作（UI 显示 Locked）不参与预算评估
            if (action.isNotAvailable(builderUnit)) {
                return false;
            }
            if (!action.b(builderUnit)) {
                return false;
            }
            return action.canAfford(builderUnit, false);
        } catch (Throwable ignored) {
            // 判断本身出问题时不要影响选择，保守地当作「可负担」。
            return true;
        }
    }

    private static int rwxDiagCounter = 0;

    /**
     * 「能产出东西的建筑也算基地」这条 isPrimary 规则的总开关。
     *
     * <p>默认保持 <b>开启</b>，与已发布包的行为一致，避免引入未验证的变化。
     *
     * <p><b>尚未验证</b>：这条规则的收益/代价都还没测准。原因是我用的 headless 台架
     * 初始条件和真机不同（真机 tick=309 已有 2 栋含「通用炮塔」，headless 恒为 1 栋），
     * 所以台架上的 A/B 不可比——同一份代码在台架和真机上给出的建筑曲线完全对不上。
     * 要判断这条规则该不该留，必须用真机日志对比（看 ACGN 那两队是否因为工厂 zone
     * 变成 primary 而摊薄了主基地的建造机会）。
     */
    private static final boolean RWX_PRIMARY_PRODUCER = true;

    /**
     * 这个单位能不能「产出点什么」（不管产出的是建筑还是兵）。
     *
     * <p>存在的理由：模组里有一类总部（实测 ACGN 的 {@code ACGN总部}）三个特征全不占——
     * 不产资源（{@code getResourceRate()==0}）、不是建造者（{@code useAsBuilder=false}）、
     * 也不是建筑。但它确实是工厂，能产出「建造独眼巨人」这种建造单位。
     *
     * <p>{@code refreshUnitCounts()} 里判断 {@code isPrimary} 的三条老口径
     * （产资源 / 是建造者）对它全部落空，于是 {@code isPrimary} 恒为 false，
     * {@code updateZone()} 里整块建造逻辑被跳过——表现就是「这个阵营的 AI 几乎不盖楼」。
     * 补上「能产出东西」这一条，口径是「这块地方能自己长大」，不按名字硬编码。
     */
    private static boolean rwxCanProduceAnything(BaseUnit baseUnit) {
        // 只有「建筑」才可能是这种基地。加这个前置是为了性能：
        // rwxZoneScan 每个 zone 周期会对区内每个单位跑一次本方法，
        // 大规模对局里一个 zone 能塞上百个单位，直接对战斗单位也遍历动作表纯属浪费。
        if (!baseUnit.r().isBuildingUnit()) {
            return false;
        }
        if (!(baseUnit instanceof FactoryQueueInterface)) {
            return false;
        }
        if (!(baseUnit instanceof OrderableUnit)) {
            return false;
        }
        ArrayList actions = ((OrderableUnit) baseUnit).getAvailableActions();
        if (actions == null) {
            return false;
        }
        for (Object o : actions) {
            AbstractUnitAction action = (AbstractUnitAction) o;
            UnitType consider = action.getAiConsiderSameAsBuildingUnitType();
            if (consider != null) {
                return true;
            }
            if (action.getAttachedUnitType() != null) {
                return true;
            }
            // RWX：造兵动作走的是 QueueUnitAction，产出类型挂在 getUnitType() 上，
            // 而不是 getAttachedUnitType()。ACGN总部 就是这种情况：
            // 它只把「建造独眼巨人」塞进工厂队列，动作表里没有 attached 类型，
            // 只查 attached 会把它判成「什么都不会产」。
            if (action instanceof com.corrodinggames.rts.game.units.actions.QueueUnitAction
                    && action.getUnitType() != null) {
                return true;
            }
        }
        return false;
    }

    /* JADX INFO: renamed from: f */
    private OrderableUnit findAvailableBuilderForUnitType(UnitType unitType) {
        return findBuilderForUnitType(unitType, (PointF) null, false);
    }

    /* JADX INFO: renamed from: a */
    private OrderableUnit findBuilderForUnitType(UnitType unitType, PointF pointF, boolean z) {
        // RWX：诊断实测 combat=0 就是最后一刀。
        // 这一行要求「zone 里至少有一个 useAsBuilder 单位」，否则直接返回 null。
        // 纯建筑型基地（如 MC 基地）在 aC 归属/统计口径上算不进来，于是永远找不到建造者。
        // 能否建造由下面的 rwxIsBuilderCapable 判断，不再用这个计数做前置闸门。
        this.lastTimeBuilt = 0;
        float f = Float.MAX_VALUE;
        OrderableUnit orderableUnit = null;
        GameEngine gameEngine = GameEngine.getInstance();
        if (unitType != null && ((gameEngine.isDemo && !unitType.isAvailableInDemo()) || unitType.w())) {
            return null;
        }
        // RWX：findBuilderForUnitType：谓词要求 team == aiController，走本队快照
        BaseUnit[] baseUnitArrA = this.aiController.rwxTeamUnits();
        int size = Math.min(this.aiController.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        for (int i = 0; i < size; i++) {
            BaseUnit baseUnit = baseUnitArrA[i];
            if (baseUnit.team == this.aiController && (countUnitsForStrategy(baseUnit) || isUnitInside(baseUnit)) && baseUnit.transportContainer == null && rwxIsBuilderCapable(baseUnit) && (baseUnit instanceof OrderableUnit) && (this.aiController.isEligibleUnitForRandomSelection(baseUnit) || rwxIsBuilderCapable(baseUnit))) {
                OrderableUnit orderableUnit2 = (OrderableUnit) baseUnit;
                if ((AIUnitActionUtils.isIdleOrReclaiming(orderableUnit2) || rwxIsBuilderCapable(baseUnit)) && (!z || orderableUnit2.I())) {
                    this.lastTimeBuilt++;
                    if (unitType == null || orderableUnit2.canUseActionForUnitType(unitType, true)) {
                        boolean z2 = false;
                        float fDistanceSq = -1.0f;
                        if (pointF != null) {
                            fDistanceSq = Utility.distanceSq(pointF.x, pointF.y, baseUnit.posX, baseUnit.posY);
                            // RWX：固定建造者（建筑型）不能移动，引擎按「建造者中心 → 建筑中心」
                            // 的直线距离校验建造半径，够不着的落点会被静默拒放（命令看似下发、
                            // 建筑永远不出现，AI 每 ~10 tick 重试一次）。选建造者时就按半径过滤。
                            if (unitType != null && AIStrategyNode.rwxIsFixedBuilder(baseUnit)) {
                                float rwxRange = baseUnit.f(unitType);
                                if (rwxRange > 0.0f && fDistanceSq > rwxRange * rwxRange) {
                                    continue;
                                }
                            }
                        }
                        if (orderableUnit == null) {
                            z2 = true;
                        } else {
                            if (pointF != null && fDistanceSq < f) {
                                z2 = true;
                            }
                            if (Utility.randomFloatInRange(0.0f, 1.0f) < 0.2d) {
                                z2 = true;
                            }
                        }
                        if (z2) {
                            orderableUnit = (OrderableUnit) baseUnit;
                            if (pointF != null) {
                                f = fDistanceSq;
                            }
                        }
                    }
                }
            }
        }
        return orderableUnit;
    }


    /* JADX INFO: renamed from: a */
    private OrderableUnit findHarvesterForBuildTarget(BaseUnit am, PointF pointF, boolean boolean3) {
        if (this.numberOfIdleCombatUnits == 0) {
            return null;
        } else {
            float var4 = Float.MAX_VALUE;
            OrderableUnit var5 = null;
            GameEngine var6 = GameEngine.getInstance();
            // RWX：区域化名单——本循环要求 r().n()（采集兵种），直接走采集桶
            UnitList rwxHarv = rwxChecked(rwxHarvesters(), 2, "harvester");
            BaseUnit[] var7 = rwxHarv.a();
            int var8 = 0;

            io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_BLD, rwxHarv.size());
            for (int var9 = rwxHarv.size(); var8 < var9; var8++) {
                BaseUnit var10 = var7[var8];
                if (var10.team == this.aiController && this.countUnitsForStrategy(var10) && var10.transportContainer == null) {
                    UnitType var11 = var10.r();
                    if (var11.n() && var10 instanceof OrderableUnit && this.aiController.isEligibleUnitForRandomSelection(var10)) {
                        OrderableUnit var12 = (OrderableUnit) var10;
                        boolean var13 = AIUnitActionUtils.isIdle(var12);
                        if (var13 && (!boolean3 || var12.I()) && (am == null || var12.h(am, true))) {
                            boolean var14 = false;
                            if (var11 instanceof CustomUnitConfig var15) {
                                if (var15.onlyUseAsHarvester_ifBaseHasUnitTagged != null && !this.hasUnitWithAnimationTag(var15.onlyUseAsHarvester_ifBaseHasUnitTagged)) {
                                    continue;
                                }
                            }

                            float var16 = -1.0F;
                            if (pointF != null) {
                                var16 = Utility.distanceSq(pointF.x, pointF.y, var10.posX, var10.posY);
                            }

                            if (var5 == null) {
                                var14 = true;
                            } else {
                                if (pointF != null && var16 < var4) {
                                    var14 = true;
                                }

                                if (Utility.randomFloatInRange(0.0F, 1.0F) < 0.2) {
                                    var14 = true;
                                }
                            }

                            if (var14) {
                                var5 = (OrderableUnit) var10;
                                if (pointF != null) {
                                    var4 = var16;
                                }
                            }
                        }
                    }
                }
            }

            return var5;
        }
    }

    /* JADX INFO: renamed from: g */
    /** 同一时刻只允许一栋楼在施工：上一栋没盖完就不再下单。 */
    private static final boolean RWX_SERIAL_BUILD =
            io.github.rwx.probe.RwxFlags.isOnDefault("RWX_AI_SERIAL_BUILD", true);
    /** 建造者死在半路上等兜底超时，避免 AI 永久停工。30 秒足够盖完大多数模组建筑。 */
    private static final long RWX_SERIAL_TIMEOUT_MS =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_SERIAL_TIMEOUT", 30000, 5000, 600000);
    private long rwxSerialWaitSince = -1L;
    /**
     * 超时后进入"放行"状态：只要还有未完工建筑就继续建，不再每帧重新计时。
     * 旧实现超时后把 rwxSerialWaitSince 清空，下一帧又从头等 90 秒，
     * 实际效果是每 90 秒才允许下一次建造尝试，AI 看起来像"基本不建造"。
     */
    private boolean rwxSerialTimedOut = false;
    /**
     * 最近一次成功下发建造令的时间。建筑蓝图出现前，场上还没有 buildProgress&lt;1 的
     * BaseBuilding，串行判定看不到"正在建"，于是每隔几秒又下一道新命令，
     * 把移动建造者的目标反复重置——表现就是"建筑永远建不完"。
     * 这段时间内把建造令视为在途，等建造者走到工地、蓝图出现。
     */
    private static final long RWX_BUILD_ORDER_GRACE_MS =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_BUILD_ORDER_GRACE", 20000, 3000, 120000);
    private long rwxLastBuildOrderMs = -1L;
    /** 最近一次拿到建造令的建造者：在途窗口内不把它拉去集结/攻击。 */
    private OrderableUnit rwxLastBuilder = null;
    private static int rwxSerialLogs = 0;

    /**
     * 队伍里还有未完工建筑时，本轮不下新的建造令。
     * 施工中的建筑（buildProgress < 1）本身也算，蓝图排队没开工的也算。
     */
    private boolean rwxWaitForCurrentBuild() {
        if (!RWX_SERIAL_BUILD) {
            return false;
        }
        GameEngine ge = GameEngine.getInstance();
        if (ge == null) {
            return false;
        }
        boolean pending = false;
        BaseUnit[] arr = this.aiController.rwxTeamUnits();
        int size = Math.min(this.aiController.rwxSnapSize, arr == null ? 0 : arr.length);
        for (int i = 0; i < size; i++) {
            BaseUnit u = arr[i];
            if (u != null && u.team == this.aiController && u.isAlive() && !u.isDead
                    && u.buildProgress < 1.0f && RwxFactoryKind.rwxIsBuilding(u)) {
                pending = true;
                this.rwxSerialPendingName = u.r() == null ? "?" : u.r().getUnitTypeDescriptionShort();
                this.rwxSerialPendingProg = u.buildProgress;
                break;
            }
        }
        long now = ge.gameTimeMillis;
        if (pending) {
            // 建筑已经出现在场上，蓝图窗口不再需要，避免建完后白等一段 grace。
            this.rwxLastBuildOrderMs = -1L;
        } else if (this.rwxLastBuildOrderMs > 0L
                && now - this.rwxLastBuildOrderMs < RWX_BUILD_ORDER_GRACE_MS
                && this.rwxLastBuilder != null
                && !AIUnitActionUtils.isIdleOrReclaiming(this.rwxLastBuilder)) {
            // 命令已下发但建筑还没生成：建造者可能还在路上。此时也算"在途"，
            // 否则下一轮 AI 会再下一道建造令，把移动建造者的目标重置掉。
            // RWX：必须同时要求「建造者还没空闲」。
            // 本方法只在 zone 更新那一刻（约 200 tick 一次）被调用，很容易错过
            // 「建筑正在施工（buildProgress<1）」的那段窗口；如果只凭时间戳，
            // 建筑早就盖完了 grace 还没过期，下一栋楼被白白再挡 20 秒
            //（实测 team6 建完集风器后从 tick 1218 卡到 2317 才动下一栋）。
            // 建造者已经空闲 = 上一道令做完了，grace 就该立刻结束。
            pending = true;
        }
        if (!pending) {
            this.rwxSerialWaitSince = -1L;
            this.rwxSerialTimedOut = false;
            return false;
        }
        if (this.rwxSerialTimedOut) {
            // 已经判定卡死：后续每帧都放行，直到那栋楼完工/消失。
            return false;
        }
        if (this.rwxSerialWaitSince < 0L) {
            this.rwxSerialWaitSince = now;
        }
        if (now - this.rwxSerialWaitSince > RWX_SERIAL_TIMEOUT_MS) {
            if (rwxSerialLogs < 12) {
                rwxSerialLogs++;
                io.github.rwx.probe.RwxFullProbe.out("RWX_AI_BUILD_SERIAL timeout zone=" + this.strategyId
                        + " waited=" + (now - this.rwxSerialWaitSince) + "ms");
            }
            this.rwxSerialTimedOut = true;
            return false;
        }
        return true;
    }

    /**
     * RWX：tryBuildUnit 结果级失败冷却。实测（gid=1859134941，4514 对象）每 30–40 tick 一次
     * `aiLoc` 26ms / `aiTBU` 29ms 的尖峰：大量「候选只有 2~4 种」的基地在同帧对同一类型
     * 反复跑 findBuildLocation（网格 120 候选 × canPlace × PlacementSolver.audit）——
     * 网格全被审计拒（no-location-audit-rejected 315 次）、海军占领区未成型（naval-territory-not-ready
     * 364 次）、兜底也放不下（fallback-no-place 167 次）都每轮重扫。这里只对「确定性无解」
     * 或「兜底已扫完整圈仍无解」（游标扫满）才冷却；no-builder / 买不起 / 动作锁 等立刻会恢复的
     * 情况不冷却。
     */
    /** 海军兵种抽取开关（-Drwx.navalPool=false 回到「仅寻路过载时抽 2 个」的旧行为）。 */
    private static final boolean RWX_AI_NAVAL_POOL = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_NAVAL_POOL", "rwx.navalPool", true);
    /** 地图地形占比调整建造偏好（水多 → 海军工厂加权；-Drwx.terrainShare=false 关）。 */
    private static final boolean RWX_AI_TERRAIN_SHARE = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_TERRAIN_SHARE", "rwx.terrainShare", true);
    /** 水面够多时给海军工厂基础分（不依赖寻路过载），配合陆降海升；-Drwx.navalWilling=false 关。 */
    private static final boolean RWX_AI_NAVAL_WILLING = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_NAVAL_WILLING", "rwx.navalWilling", true);
    private static final int RWX_LOC_FAIL_COOLDOWN = io.github.rwx.probe.RwxFlags.getInt(
            "RWX_LOC_FAIL_COOLDOWN", "rwx.locFailCooldown", 180, 0, 100000);
    /** RWX：缓存无解计数（-XX 诊断用）。 */
    public static long rwxLocFailCached = 0L;

    private boolean tryBuildUnit(UnitType unitType) {
        // RWX：无解类型冷却命中：不再找落点/兜底，直接按「本轮已处理、没建成」返回 false。
        long rwxLocTick = GameEngine.getInstance() == null ? 0L : GameEngine.getInstance().currentTick;
        // RWX 2026-12-23：建造者锁——建筑建造路径（tryBuildUnit）也必须锁：
        // 锁定时拒绝建造建造者类型（含建筑型建造者：MC基地A / 安东星基地 / 迷你基地 / 星际港口 等）。
        // 以前只有候选评分 getBestBuildingToBuild 过滤，执行入口没有闸门。
        if (AIController.isBuilderType(unitType) && this.aiController.rwxIsBuilderLocked(rwxLocTick)) {
            return false;
        }
        // RWX：AI 决策校对器——下发建造令前做最后一层独立复核（类型有效/未被禁用/短时去重）。
        // 经济门槛已由调用方（AiEconomy.rwxCanStart）判过，不在此重复。
        if (!AiAdjudicator.review(this.aiController, unitType, rwxLocTick, false)) {
            return false;
        }
        if (this.rwxLocFailType == unitType && rwxLocTick > 0L && rwxLocTick < this.rwxLocFailUntilTick) {
            rwxLocFailCached++;
            return false;
        }
        // RWX：本轮到底有没有真的下发建造命令。
        // tryBuildUnit 的返回值语义是「本轮已处理，别再重试」，它包含三种情况：
        //   ① 真的下发了命令；② 买不起/动作不可用，什么都没做；③ 卡在串行等待。
        // 调用方原来把「已处理」当成「建成了」，于是 ② 也会 numberOfLandUnits++，
        // AI 以为自己有这栋楼、不再尝试——这就是「建筑数长期不动」的成因之一。
        // 用这个标记把 ① 和 ②③ 分开，调用方只在 ① 时计数。
        // RWX：一栋盖完再开下一栋，避免同时铺一堆蓝图互相抢路
        if (rwxWaitForCurrentBuild()) {
            if (rwxSerialWaitLogs < 20) {
                rwxSerialWaitLogs++;
                io.github.rwx.probe.RwxFullProbe.out("RWX_AI_SERIAL_WAIT team="
                        + this.aiController.teamId
                        + " zone=" + this.strategyId
                        + " tick=" + (GameEngine.getInstance() == null ? -1 : GameEngine.getInstance().currentTick)
                        + " type=" + unitType.getUnitTypeDescriptionShort()
                        + " since=" + this.rwxSerialWaitSince
                        + " timedOut=" + this.rwxSerialTimedOut
                        + " blocker=" + this.rwxSerialPendingName
                        + "@" + String.format("%.3f", Float.valueOf(this.rwxSerialPendingProg)));
            }
            return false;
        }
        this.lastBuiltUnitType = unitType;
        this.lastBuiltCustomUnit = null;
        this.lastBuiltCustomUnit2 = null;
        GameEngine gameEngine = GameEngine.getInstance();
        // RWX：海军工厂的占领区门槛（区内己方/友方建筑 ≥5）没成型时直接跳过。
        // 以前这里会让它掉进 findBuildLocation → null → 兜底落点 → 放不下 → BUILD_FAILED，
        // 每 tick 刷一条，实测占了整份日志的 74%。
        if (RwxFactoryKind.isNaval(unitType) && !rwxNavalTerritoryReady()) {
            rwxLogBuildStage(unitType, "naval-territory-not-ready", null, null);
            rwxNoteLocFail(unitType);
            return false;
        }
        // RWX：建造令可能被落点校验拒发（落点不在建造者同一个陆上连通组 / 落点周围有敌方密集部队）。
        // 老实现拒发后这里照样 return true：AI 以为「已经开工」，defensiveScore 不回退、
        // 也永远不会换个落点重试——表现就是「AI 只出兵、不盖建筑，钱一直花到光」。
        // 现在被拒发就换落点重试；连续失败后在建造者旁边兜底落点
        //（紧邻建造者 ⇒ 必然与建造者同一个陆上连通组 ⇒ 能过落点校验）。
        for (int attempt = 0; attempt < 3; attempt++) {
            PointF pointFE;
            long rwxLocT = io.github.rwx.probe.RwxPerf.now();
            if (unitType.p()) {
                pointFE = findClosestResource();
            } else {
                pointFE = findBuildLocation(unitType);
            }
            io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_LOC, rwxLocT);
            if (pointFE == null) {
                if (unitType.p()) {
                    // 只能建在资源点上的建筑（矿场一类），地图上没有资源点时永远放不下：
                    // 兜底落点也过不了 canBuildingBePlacedAt，只会白刷一条 BUILD_FAILED。
                    rwxLogBuildStage(unitType, "no-resource", null, null);
                    rwxNoteLocFail(unitType);
                    return false;
                }
                rwxLogBuildStage(unitType, this instanceof AIStrategyNode
                                && ((AIStrategyNode) this).rwxLastGridAuditRejected()
                                ? "no-location-audit-rejected" : "no-location",
                        null, null);
                rwxNoteLocFail(unitType);
                break;
            }
            // RWX：固定建造者网格给出的落点，是按那个建造者的建造半径算出来的，
            // 换人（尤其换成够不着该点的移动建造者）会被引擎按距离拒发 —— 优先用它。
            OrderableUnit orderableUnitA = this.rwxFixedBuilderForLocation;
            if (orderableUnitA != null
                    && (orderableUnitA.isDead || !orderableUnitA.isAlive()
                    || !orderableUnitA.canUseActionForUnitType(unitType, true))) {
                orderableUnitA = null;
            }
            if (orderableUnitA == null) {
                long rwxBldT = io.github.rwx.probe.RwxPerf.now();
                orderableUnitA = findBuilderForUnitType(unitType, pointFE, false);
                io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_BUILDER, rwxBldT);
            }
            if (orderableUnitA == null) {
                rwxLogBuildStage(unitType, "no-builder", pointFE, null);
                break;
            }
            if (unitType == UnitTypeEnum.seaFactory || RwxFactoryKind.isNaval(unitType)) {
                int iC = GameViewUtils.c(pointFE.x, pointFE.y, UnitMovementType.WATER);
                this.aiController.getClass();
                if (iC < 3000) {
                    rwxLogBuildStage(unitType, "no-water", pointFE, orderableUnitA);
                    break;
                }
            }
            int queueSize = 1;
            AbstractUnitAction abstractUnitActionFindActionForUnitType = orderableUnitA.findActionForUnitType(unitType, true);
            if (abstractUnitActionFindActionForUnitType == null) {
                GameEngine.logColored("buildBuilding: could not find getBuildUnitAction for builder this shouldn't happen:" + unitType.getUnitTypeDescriptionShort());
                return false;
            }
            queueSize = abstractUnitActionFindActionForUnitType.getQueueSize();
            // RWX 2026-12-21：显式检查 isNotAvailable（锁定动作），不再只靠 canAfford 隐式拦截
            if (!abstractUnitActionFindActionForUnitType.b(orderableUnitA)
                    || abstractUnitActionFindActionForUnitType.isNotAvailable(orderableUnitA)
                    || !abstractUnitActionFindActionForUnitType.canAfford((BaseUnit) orderableUnitA, false)) {
                // RWX：把两个失败理由分开打。
                // 二者以前合并在 "action-unavailable"，排查时分不清「动作被条件锁住」
                //（如模组里的 isLockedAlt: 需要发电厂 / isVisible 条件）还是「真的付不起」。
                // 实测安东星的 重工ATS 就是这里卡死：条件不满足或买不起，日志却看不出来。
                boolean rwxActionOk = abstractUnitActionFindActionForUnitType.b(orderableUnitA);
                boolean rwxLocked = abstractUnitActionFindActionForUnitType.isNotAvailable(orderableUnitA);
                boolean rwxAffordOk = abstractUnitActionFindActionForUnitType.canAfford((BaseUnit) orderableUnitA, false);
                rwxLogBuildStage(unitType,
                        (!rwxActionOk || rwxLocked) ? "action-locked" : "cannot-afford",
                        pointFE, orderableUnitA);
                if (!rwxAffordOk && rwxActionOk) {
                    // 买不起时单独记一条，附上价格缺口，方便判断是缺哪类资源
                    if (rwxBuildAffordLogs++ < 20) {
                        UnitPrice rwxPrice = abstractUnitActionFindActionForUnitType.getPrice();
                        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_CANNOT_AFFORD type="
                                + unitType.getUnitTypeDescriptionShort()
                                + " team=" + this.aiController.teamId
                                + " tick=" + (gameEngine == null ? -1 : gameEngine.currentTick)
                                + " priceEGJ=" + (int) rwxPrice.c
                                + " priceHp=" + (int) rwxPrice.d
                                + " priceShield=" + (int) rwxPrice.e
                                + " priceAmmo=" + (int) rwxPrice.f
                                + " builderEnergy=" + (int) ((BaseUnit) orderableUnitA).currentEnergy);
                    }
                }
                // RWX：这里是「买不起 / 动作暂时不可用」，不是「这栋楼放不下」。
                // 保持原实现 return true（本轮已处理、但没下发命令）。别改成 false——
                // 实测会把它记进失败冷却，候选只有 2~4 种时全部被压制，
                // AI 干脆一栋都不建（3 队 buildings 从 4 掉到 2、zones 卡在 1）。
                if (!this.aiController.isPathPossibleBetweenPoints(abstractUnitActionFindActionForUnitType.getPrice(), orderableUnitA)) {
                    this.lastBuiltCustomUnit = abstractUnitActionFindActionForUnitType.getPrice();
                    this.lastBuiltCustomUnit2 = this.lastBuiltCustomUnit.i(orderableUnitA);
                    return true;
                }
                return true;
            }
            // RWX 2026-12-20：**下单校对器**——盖楼令下发前独立复核：建造者合法 / 本 tick 还没给它下过单 /
            // 动作可用（isVisible/isActive/isNotAvailable/isAiDisabled）/ 付得起。被拒就不下这一单（换轮再试）。
            String rwxOrderReject = AiOrderAdjudicator.reviewBuildingOrder(
                    this.aiController, orderableUnitA, unitType, abstractUnitActionFindActionForUnitType,
                    gameEngine == null ? 0L : gameEngine.currentTick);
            if (rwxOrderReject != null) {
                rwxLogBuildStage(unitType, "order-rejected-" + rwxOrderReject, pointFE, orderableUnitA);
                return false;
            }
            if (rwxBuildIssueLogs++ < 200) {
                io.github.rwx.probe.RwxFullProbe.out("RWX_AI_BUILD_ISSUE team=" + this.aiController.teamId
                        + " tick=" + (gameEngine == null ? -1 : gameEngine.currentTick)
                        + " type=" + unitType.getUnitTypeDescriptionShort()
                        + " action=" + abstractUnitActionFindActionForUnitType.getActionIdString()
                        + " usesTarget=" + abstractUnitActionFindActionForUnitType.usesActionTarget());
            }
            if (abstractUnitActionFindActionForUnitType.usesActionTarget()) {
                Command commandNewCommandForTeam = gameEngine.commandController.newCommandForTeam(this.aiController);
                commandNewCommandForTeam.addUnitToCommand(orderableUnitA);
                commandNewCommandForTeam.setActionTarget(abstractUnitActionFindActionForUnitType.getActionId(), pointFE, (BaseUnit) null);
                // RWX：usesActionTarget() 只有模组自定义动作（CustomAction）会返回 true。
                // 这类动作里有一类是「两步式建造」的第一步（如安东星的
                // [template_actionQueueBuilding2]：addResources: setFlag=N, readyBuilding=1），
                // 它只置 flag、扣资源，**不会产生建筑**；真正放置建筑的是随后可见的
                // [template_placeBuilding]（PlaceBuildingAction，日志里的 b_<建筑名>），
                // 由下一轮用 setBuildTarget 下发。
                // 之前这里写了 rwxLastBuildOrderMs，等于把「第一步」当成「在途建造」，
                // 串行等待靠 20 秒 grace 把后面几十轮全挡掉（实测 team6 在 tick 717 触发第一步后，
                // 直到 2017 才轮下一次，且中间没有任何建筑出现）。不记录在途时间戳，
                // 下一轮 zone 更新就能立刻挑到已经可见的放置动作把建筑落下去。
                this.rwxLastBuilder = orderableUnitA;
                return true;
            }
            Command commandNewCommandForTeam2 = gameEngine.commandController.newCommandForTeam(this.aiController);
            commandNewCommandForTeam2.addUnitToCommand(orderableUnitA);
            commandNewCommandForTeam2.setBuildTarget(pointFE.x, pointFE.y, unitType, queueSize);
            if (commandNewCommandForTeam2.rwxBuildRefused) {
                // RWX：落点被拒发——记一笔，换个落点继续试（别让 AI 以为已经盖上了）。
                // 被拒的命令要从待执行队列里摘掉，否则它会空转进 replay。
                gameEngine.commandController.cancelPendingCommand(commandNewCommandForTeam2);
                // RWX 2026-12-20：订单没真正下发 → 释放本 tick 的建造订单台账，否则换落点重试会被
                // 下单校对器的「builder-busy-this-tick」挡住。
                AiOrderAdjudicator.releaseBuildingOrder(this.aiController, orderableUnitA,
                        gameEngine == null ? 0L : gameEngine.currentTick);
                rwxBuildRefusedCount++;
                rwxLogBuildRefused(unitType, orderableUnitA, pointFE);
                continue;
            }
            this.rwxLastBuildOrderMs = gameEngine.gameTimeMillis;
            this.rwxLastBuilder = orderableUnitA;
            io.github.rwx.probe.RwxProbe.buildingBuilt(this.aiController, unitType, gameEngine.currentTick);
            return true;
        }
        // RWX：兜底——在建造者旁边落子。
        return tryBuildUnitNextToBuilder(unitType);
    }

    // RWX：AI 建造令被拒发的累计次数与日志限流
    private static int rwxBuildRefusedCount = 0;
    private static int rwxBuildRefusedLogCount = 0;

    /** RWX：建造令被拒发的累计次数（诊断用）。 */
    public static int rwxBuildRefusedTotal() {
        return rwxBuildRefusedCount;
    }

    private static int rwxBuildStageLogCount = 0;
    private static int rwxBuildFailedLogCount = 0;
    private static int rwxBuildSrcLogs = 0;
    /** RWX：诊断分档——每 3000 tick 把上面的一次性计数器归零，让后期也能看到建造诊断。 */
    private static long rwxDiagBucketTick = -3000L;
    private static int rwxNavalDebugLogs = 0;
    private static int rwxNavalFailLogs = 0;
    private static int rwxUnitBuiltLogs = 0;
    private static int rwxBuilderTimeGateLogs = 0;

    /** RWX 2026-12-23：建造者时间降权拒绝门控诊断（RWX_AI_BUILDER_TIME_GATE，分档限流）。 */
    private static void rwxLogBuilderTimeGate(AIController ai, long tick, UnitType type, float weight) {
        rwxDiagTickBucket();
        if (rwxBuilderTimeGateLogs >= 16) {
            return;
        }
        rwxBuilderTimeGateLogs++;
        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_BUILDER_TIME_GATE team=" + ai.teamId
                + " tick=" + tick
                + " builders=" + ai.rwxBuilderCount(tick)
                + " weight=" + String.format("%.3f", Float.valueOf(weight))
                + " unit=" + (type == null ? "-" : type.getUnitTypeDescriptionShort()));
    }

    private static void rwxDiagTickBucket() {
        com.corrodinggames.rts.gameFramework.GameEngine ge =
                com.corrodinggames.rts.gameFramework.GameEngine.getInstance();
        long now = ge == null ? 0L : ge.currentTick;
        if (now < rwxDiagBucketTick || now >= rwxDiagBucketTick + 3000L) {
            rwxDiagBucketTick = now;
            rwxBuildStageLogCount = 0;
            rwxBuildFailedLogCount = 0;
            rwxBuildSrcLogs = 0;
            rwxNavalDebugLogs = 0;
            rwxNavalFailLogs = 0;
            rwxUnitBuiltLogs = 0;
            rwxBuilderTimeGateLogs = 0;
        }
    }

    /**
     * RWX：建造失败必须有明确阶段，否则日志里只有 RWX_AI_BUILD_FAILED refused=N，
     * 分不清是"网格被审计拒了"、"没建造者"、"钱不够"还是"兜底也放不下"。
     */
    private void rwxLogBuildStage(UnitType unitType, String stage, PointF pointFE, OrderableUnit builder) {
        rwxDiagTickBucket();
        if (rwxBuildStageLogCount++ >= 60) {
            return;
        }
        String loc = pointFE == null ? "-" : ((int) pointFE.x) + "," + ((int) pointFE.y);
        String who = builder == null ? "-" : builder.r().getUnitTypeDescriptionShort();
        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_BUILD_STAGE type="
                + unitType.getUnitTypeDescriptionShort() + " stage=" + stage
                + " loc=" + loc + " builder=" + who + " refused=" + rwxBuildRefusedCount);
    }

    private void rwxLogBuildRefused(UnitType unitType, OrderableUnit builder, PointF pointFE) {
        rwxDiagTickBucket();
        if (rwxBuildRefusedLogCount++ >= 12) {
            return;
        }
        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_BUILD_REFUSED type=" + unitType.getUnitTypeDescriptionShort()
                + " builder=" + builder.r().getUnitTypeDescriptionShort()
                + " loc=" + (int) pointFE.x + "," + (int) pointFE.y
                + " from=" + (int) builder.posX + "," + (int) builder.posY
                + " total=" + rwxBuildRefusedCount);
    }

    /**
     * RWX：兜底落点——在建造者旁边找一个能放下的位置。
     *
     * <p>为什么必须有兜底：建造落点校验用的是「落点与建造者是否同一个陆上连通组」。
     * AI 的建造落点是在整个 zone 半径里随机取的，而 zone 常常跨水跨山，
     * 于是绝大多数随机落点都会被判成「不可达」而拒发。紧邻建造者的格子必然同组，
     * 所以在建造者身边落子一定能过校验。
     */
    // RWX：兜底建造（tryBuildUnitNextToBuilder）的预算/冷却。
    // 实测（tick 8129）单帧 aiTBU=4204ms 且 aiLoc 只有 11.9ms：耗时全在兜底的 64 个候选点循环
    // （canBuildingBePlacedAt + rwxAuditPlacementAt）。多个基地同帧一起失败时成本叠加。
    // 现在：① 每 tick 限制审计次数，超出就把候选游标存下来下 tick 继续（不重复审已拒点）；
    //       ② 整轮失败后对同 zone+type 冷却一段时间，不再每 tick 重扫 64 点。
    private static final int RWX_FB_AUDIT_PER_TICK = io.github.rwx.probe.RwxFlags.getInt(
            "RWX_FB_AUDIT_PER_TICK", "rwx.fbAuditPerTick", 16, 0, 4096);
    private static final int RWX_FB_FAIL_COOLDOWN = io.github.rwx.probe.RwxFlags.getInt(
            "RWX_FB_FAIL_COOLDOWN", "rwx.fbFailCooldown", 120, 0, 100000);
    private static long rwxFbAuditTick = -1L;
    private static int rwxFbAuditUsed = 0;
    private UnitType rwxFbFailType;
    private long rwxFbFailUntilTick = -1L;
    private UnitType rwxFbCursorType;
    private OrderableUnit rwxFbCursorBuilder;
    private int rwxFbNextIdx;
    /** RWX：tryBuildUnit 结果级失败冷却（见 tryBuildUnit 注释）。 */
    private UnitType rwxLocFailType;
    private long rwxLocFailUntilTick = -1L;

    private void rwxNoteLocFail(UnitType unitType) {
        if (RWX_LOC_FAIL_COOLDOWN > 0 && unitType != null) {
            long tick = GameEngine.getInstance() == null ? 0L : GameEngine.getInstance().currentTick;
            this.rwxLocFailType = unitType;
            this.rwxLocFailUntilTick = tick + RWX_LOC_FAIL_COOLDOWN;
        }
    }

    private boolean tryBuildUnitNextToBuilder(UnitType unitType) {
        long rwxFbT = io.github.rwx.probe.RwxPerf.now();
        try {
            return rwxTryBuildUnitNextToBuilderImpl(unitType);
        } finally {
            io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_FALLBACK, rwxFbT);
        }
    }

    private boolean rwxTryBuildUnitNextToBuilderImpl(UnitType unitType) {
        GameEngine gameEngine = GameEngine.getInstance();
        long rwxNowTick = gameEngine == null ? 0L : gameEngine.currentTick;
        // RWX 2026-12-23：建造者锁——兜底落点建造同样不得绕锁建造建造者类型（含建筑型建造者）。
        if (AIController.isBuilderType(unitType) && this.aiController.rwxIsBuilderLocked(rwxNowTick)) {
            return false;
        }
        if (this.rwxFbFailType == unitType && rwxNowTick < this.rwxFbFailUntilTick) {
            return false;
        }
        long rwxBldT = io.github.rwx.probe.RwxPerf.now();
        OrderableUnit builder = findBuilderForUnitType(unitType, null, false);
        io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_FB_BUILDER, rwxBldT);
        if (builder == null) {
            rwxLogBuildStage(unitType, "fallback-no-builder", null, null);
            this.rwxFbFailType = unitType;
            this.rwxFbFailUntilTick = rwxNowTick + RWX_FB_FAIL_COOLDOWN;
            return false;
        }
        AbstractUnitAction action = builder.findActionForUnitType(unitType, true);
        if (action == null) {
            rwxLogBuildStage(unitType, "fallback-no-action", null, builder);
            this.rwxFbFailType = unitType;
            this.rwxFbFailUntilTick = rwxNowTick + RWX_FB_FAIL_COOLDOWN;
            return false;
        }
        if (!action.b(builder) || !action.canAfford((BaseUnit) builder, false)) {
            rwxLogBuildStage(unitType, "fallback-action-unavailable", null, builder);
            this.rwxFbFailType = unitType;
            this.rwxFbFailUntilTick = rwxNowTick + RWX_FB_FAIL_COOLDOWN;
            return false;
        }
        // RWX 2026-12-20：兜底落点同样要过下单校对器（同一建造者本 tick 已下过单就不再下）。
        String rwxFbOrderReject = AiOrderAdjudicator.reviewBuildingOrder(
                this.aiController, builder, unitType, action, rwxNowTick);
        if (rwxFbOrderReject != null) {
            rwxLogBuildStage(unitType, "order-rejected-" + rwxFbOrderReject, null, builder);
            this.rwxFbFailType = unitType;
            this.rwxFbFailUntilTick = rwxNowTick + RWX_FB_FAIL_COOLDOWN;
            return false;
        }
        int queueSize = action.getQueueSize();
        // RWX：旧兜底半径写死 80..260 世界单位，对 footprint=7 的工厂根本转不开；
        // 海军工厂还要单独找水面，不能拿陆地建造者的坐标当落点。
        int fw = 2;
        int fh = 2;
        BaseUnit proto = BaseUnit.getPrototypeForUnitType(unitType);
        if (proto != null && proto.cd() != null) {
            io.github.rwx.geometry.Rect rect = proto.cd();
            fw = Math.max(1, Math.abs(rect.c - rect.a) + 1);
            fh = Math.max(1, Math.abs(rect.d - rect.b) + 1);
        }
        float tileW = gameEngine.tileMap.tileWorldSizeX;
        float tileH = gameEngine.tileMap.tileWorldSizeY;
        float span = Math.max(fw * tileW, fh * tileH);
        float[] radii = new float[]{Math.max(90.0f, span), span * 1.8f, span * 3.0f, span * 5.0f};
        // RWX：建筑型（固定）建造者不能移动，兜底半径必须压在它自己的建造范围内，
        // 否则"围着建造者转一圈"全在射程外，命令必被引擎拒发。
        if (AIStrategyNode.rwxIsFixedBuilder(builder)) {
            float maxRange = builder.f(unitType);
            if (maxRange > 0.0f) {
                float base = Math.max(20.0f, maxRange);
                radii = new float[]{base * 0.3f, base * 0.55f, base * 0.8f, base * 0.95f};
            }
        }
        boolean naval = unitType == UnitTypeEnum.seaFactory || RwxFactoryKind.isNaval(unitType);
        com.corrodinggames.rts.game.units.UnitMovementType movement = naval
                ? com.corrodinggames.rts.game.units.UnitMovementType.WATER
                : com.corrodinggames.rts.game.units.UnitMovementType.LAND;
        int steps = 16;
        if (this.rwxFbCursorType != unitType || this.rwxFbCursorBuilder != builder) {
            this.rwxFbCursorType = unitType;
            this.rwxFbCursorBuilder = builder;
            this.rwxFbNextIdx = 0;
        }
        int total = radii.length * steps;
        int startIdx = this.rwxFbNextIdx;
        if (startIdx < 0 || startIdx >= total) {
            startIdx = 0;
        }
        for (int k = startIdx; k < total; k++) {
            int r = k / steps;
            int s = k % steps;
            double ang = (Math.PI * 2.0d * s) / steps;
            float x = builder.posX + (float) (Math.cos(ang) * radii[r]);
            float y = builder.posY + (float) (Math.sin(ang) * radii[r]);
            // RWX：预算按「检查过的候选点」计数（canPlace 在 2300 单位密集图上也可能是毫秒级，
            // 只限审计次数的话失败点仍会在同一 tick 扫完整圈 64 点）。超出就记下游标，下 tick 续扫。
            if (rwxNowTick != rwxFbAuditTick) {
                rwxFbAuditTick = rwxNowTick;
                rwxFbAuditUsed = 0;
            }
            if (RWX_FB_AUDIT_PER_TICK > 0 && rwxFbAuditUsed >= RWX_FB_AUDIT_PER_TICK) {
                this.rwxFbNextIdx = k;
                return false;
            }
            rwxFbAuditUsed++;
            long rwxCanT = io.github.rwx.probe.RwxPerf.now();
            boolean rwxCanPlace = BaseBuilding.canBuildingBePlacedAt(unitType, x, y, this.aiController);
            io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_FB_CANPLACE, rwxCanT);
            if (!rwxCanPlace) {
                continue;
            }
            if (naval && GameViewUtils.c(x, y, com.corrodinggames.rts.game.units.UnitMovementType.WATER) < 3000) {
                continue;
            }
            // RWX：兜底落点也要过寻路审计，否则它会绕过区块规划直接堵住路口。
            // 这里必须审计候选自身 (x,y) 转成的格子；旧代码审计的是鼠标光标格子
            // tileMap.cursorTileX/Y，与候选无关，导致兜底要么全被拒、要么真的堵路。
            int rwxTx = (int) (x / tileW);
            int rwxTy = (int) (y / tileH);
            long rwxAuditT = io.github.rwx.probe.RwxPerf.now();
            boolean rwxAuditOk = rwxAuditPlacementAt(unitType, rwxTx, rwxTy, null, movement);
            io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_FB_AUDIT, rwxAuditT);
            if (!rwxAuditOk) {
                continue;
            }
            long rwxCmdT = io.github.rwx.probe.RwxPerf.now();
            Command cmd = gameEngine.commandController.newCommandForTeam(this.aiController);
            cmd.addUnitToCommand(builder);
            cmd.setBuildTarget(x, y, unitType, queueSize);
            boolean rwxRefused = cmd.rwxBuildRefused;
            if (rwxRefused) {
                gameEngine.commandController.cancelPendingCommand(cmd);
                AiOrderAdjudicator.releaseBuildingOrder(this.aiController, builder, rwxNowTick);
                rwxBuildRefusedCount++;
            }
            io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_FB_CMD, rwxCmdT);
            if (rwxRefused) {
                continue;
            }
            this.rwxLastBuildOrderMs = gameEngine.gameTimeMillis;
            this.rwxLastBuilder = builder;
            io.github.rwx.probe.RwxProbe.buildingBuilt(this.aiController, unitType, gameEngine.currentTick);
            this.rwxFbNextIdx = 0;
            this.rwxFbCursorType = null;
            this.rwxFbCursorBuilder = null;
            this.rwxFbFailType = null;
            return true;
        }
        this.rwxFbNextIdx = 0;
        this.rwxFbCursorType = null;
        this.rwxFbCursorBuilder = null;
        this.rwxFbFailType = unitType;
        this.rwxFbFailUntilTick = rwxNowTick + RWX_FB_FAIL_COOLDOWN;
        rwxLogBuildStage(unitType, "fallback-no-place", null, builder);
        rwxNoteLocFail(unitType);
        // RWX：这一行以前完全没限流，一局能刷两万多条（实测占整份日志 74%），
        // 既是 I/O 噪声也是掉帧源。真正的诊断靠上面的 BUILD_STAGE（已限流 60 条）。
        // RWX：补上 tick 与 zone——原来只有 type/builder，没法判断「几时卡住的」，
        // 排查「某队建筑数不再增长」时只能靠猜。
        rwxDiagTickBucket();
        if (rwxBuildFailedLogCount++ < 40) {
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_BUILD_FAILED type=" + unitType.getUnitTypeDescriptionShort()
                    + " builder=" + builder.r().getUnitTypeDescriptionShort()
                    + " refused=" + rwxBuildRefusedCount);
        }
        return false;
    }

    /* JADX INFO: renamed from: z */
    private boolean hasUnitWithHighPriorityAction() {
        // RWX：hasUnitWithHighPriorityAction：谓词要求 team == aiController，走本队快照
        BaseUnit[] baseUnitArrA = this.aiController.rwxTeamUnits();
        int size = Math.min(this.aiController.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        for (int i = 0; i < size; i++) {
            BaseUnit baseUnit = baseUnitArrA[i];
            if (baseUnit.team == this.aiController && countUnitsForStrategy(baseUnit) && baseUnit.isAlive() && !baseUnit.u() && (baseUnit instanceof OrderableUnit orderableUnit) && (orderableUnit).hasHighPriorityAction()) {
                return true;
            }
        }
        return false;
    }

    /* JADX INFO: renamed from: a */
    public boolean hasUnitWithAnimationTag(AnimationSet animationSet) {
        AnimationSet unitCombatAnimation;
        BaseUnit[] baseUnitArrA = this.unitsInZone.a();
        int size = this.unitsInZone.size();
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_LIST, size);
        for (int i = 0; i < size; i++) {
            BaseUnit baseUnit = baseUnitArrA[i];
            if (baseUnit.team == this.aiController && baseUnit.isAlive() && (unitCombatAnimation = baseUnit.getTags()) != null && AnimationTag.a(animationSet, unitCombatAnimation)) {
                return true;
            }
        }
        return false;
    }

    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$UnknownArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:593)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    /* JADX INFO: renamed from: a */
    private OrderableUnit findFactoryForUnitType(UnitType unitType, boolean z, boolean z2) {
        return findFactoryForUnitType(unitType, z, z2, null);
    }

    /**
     * RWX 2026-12-20：带 {@code skip} 的重载——下单校对器拒了某个工厂时（如「本 tick 已给它下过单」），
     * 调用方把这个工厂放进 skip 再找下一个合格工厂，而不是直接放弃这一单。
     */
    private OrderableUnit findFactoryForUnitType(UnitType unitType, boolean z, boolean z2, java.util.Set<BaseUnit> skip) {
        // RWX：区域化名单——只扫工厂桶（原链里就有这两条 instanceof，桶是其超集且保序）
        UnitList rwxList = rwxChecked(rwxFactories(), 0, "factory");
        BaseUnit[] baseUnitArrA = rwxList.a();
        int size = rwxList.size();
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_LIST, size);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_FACT, size);
        // RWX 2026-12-19：负载均衡——不再 return 第一个合格工厂，而是选「队列最短」的那个
        // （dx().size，FactoryQueueInterface.dx() = FactoryQueueManager.c）。原来固定顺序扫桶，
        // 永远抓到同一条（实测 team5/team1 只用 ACGN实验级船坞、team4 只用 迷你战争船坞1）。
        OrderableUnit rwxBestFactory = null;
        int rwxBestQueue = Integer.MAX_VALUE;
        // RWX 2026-12-20：**多工厂轮转**——原来 q==0 就 break，永远返回第一个空闲工厂（多个空闲工厂并存时
        // 只用第一个，其它工厂闲着 → 「不会给多种单位多种工厂下队列命令」）。
        // 改为：收集所有 q==0 的空闲合格工厂 → 按游标轮转返回一个（不同单位/不同次分给不同工厂）。
        java.util.ArrayList<OrderableUnit> rwxIdleFactories = null;
        for (int i = 0; i < size; i++) {
            BaseUnit fireUnit = baseUnitArrA[i];
            if (fireUnit.team == this.aiController && fireUnit.isAlive() && this.aiController.isEligibleUnitForRandomSelection(fireUnit) && (fireUnit instanceof FactoryQueueInterface) && (fireUnit instanceof OrderableUnit) && (skip == null || !skip.contains(fireUnit))) {
                OrderableUnit orderableUnit = (OrderableUnit) fireUnit;
                FactoryQueueInterface factoryQueueInterface = (FactoryQueueInterface) fireUnit;
                AbstractUnitAction unitAction = fireUnit.getUnitAction(unitType);
                // RWX 2026-12-20：**允许「正在产 1 个」的工厂再接 1 个令**（队列上限 1，不是无限排队）。
                // 原来要求 dy()（队列完全空=完全空闲）→ 船坞一直在产便宜单位 → 高价值单位抽到也永远排不上
                // （NAVAL_FAIL_WHY 全是 dy=false，高价值只能靠 mod 的 hiddenAction_AI生产* spawnUnits 刷）。
                // 现在 z 时只要求「队列长度 <= 1」（在产 1 个 + 最多再排 1 个）。
                if (unitAction != null && ((rwxFactoryCanAccept(factoryQueueInterface, z)) && !unitAction.isAiDisabled(fireUnit) && !unitAction.isNotAvailable(orderableUnit) && unitAction.b(orderableUnit) && unitAction.canAfford((BaseUnit) orderableUnit, false) && ((!(fireUnit instanceof CommandCenter) || unitType.m() || getNumberOfExtractors() <= 2 || this.isUnderAttack || !z) && (!z2 || orderableUnit.aD)))) {
                    int q = rwxQueueSize(factoryQueueInterface);
                    if (q <= 1) {
                        if (rwxIdleFactories == null) {
                            rwxIdleFactories = new java.util.ArrayList<OrderableUnit>();
                        }
                        rwxIdleFactories.add(orderableUnit);
                    }
                    if (q < rwxBestQueue) {
                        rwxBestQueue = q;
                        rwxBestFactory = orderableUnit;
                    }
                }
            }
        }
        if (rwxIdleFactories != null && rwxIdleFactories.size() > 0) {
            int pick = rwxFactoryRotate % rwxIdleFactories.size();
            rwxFactoryRotate++;
            return rwxIdleFactories.get(pick);
        }
        // RWX 2026-12-19：跨 zone 回退——本 zone 的 unitsInZone 只含 belongsToZone(aC == this) 的工厂，
        // 实测该队的「ACGN战争船坞」在另一个 zone（aC != this），本 zone 找不到能造的工厂 →
        // buildUnit 永远失败（RWX_AI_NAVAL_FAIL hasNavalFactory=true hasFactory=false，
        // WHY 显示那条船坞 ACGN战争船坞(own):ok dy=true elig=true）。
        // 建造令走 team 级 commandController（不依赖 zone），所以回退到全队找本队工厂是安全的。
        // 开关 RWX_AI_FACTORY_CROSS_ZONE（默认开，-Drwx.factoryCrossZone=false 关）。
        // 2026-12-19 晚：即使本 zone 找到了工厂，只要它有负载（queue>0），也扫全队比一轮负载，
        // 让「其它 zone 里更闲的同类工厂」也能接到令（原先永远守着本 zone 第一个）。
        if (RWX_FACTORY_CROSS_ZONE && this.aiController != null) {
            try {
                BaseUnit[] teamUnits = this.aiController.rwxTeamUnits();
                int tn = Math.min(this.aiController.rwxSnapSize, teamUnits == null ? 0 : teamUnits.length);
                for (int i = 0; i < tn; i++) {
                    BaseUnit fireUnit = teamUnits[i];
                    if (fireUnit == null || fireUnit == null || fireUnit.isDead || !fireUnit.isAlive()) {
                        continue;
                    }
                    if (fireUnit.team != this.aiController) {
                        continue;
                    }
                    if (!(fireUnit instanceof FactoryQueueInterface) || !(fireUnit instanceof OrderableUnit)) {
                        continue;
                    }
                    if (!this.aiController.isEligibleUnitForRandomSelection(fireUnit)) {
                        continue;
                    }
                    if (skip != null && skip.contains(fireUnit)) {
                        continue;
                    }
                    OrderableUnit orderableUnit = (OrderableUnit) fireUnit;
                    FactoryQueueInterface factoryQueueInterface = (FactoryQueueInterface) fireUnit;
                    AbstractUnitAction unitAction = fireUnit.getUnitAction(unitType);
                    if (unitAction != null && ((rwxFactoryCanAccept(factoryQueueInterface, z)) && !unitAction.isAiDisabled(fireUnit) && !unitAction.isNotAvailable(orderableUnit) && unitAction.b(orderableUnit) && unitAction.canAfford((BaseUnit) orderableUnit, false) && ((!(fireUnit instanceof CommandCenter) || unitType.m() || getNumberOfExtractors() <= 2 || this.isUnderAttack || !z) && (!z2 || orderableUnit.aD)))) {
                        int q = rwxQueueSize(factoryQueueInterface);
                        if (q < rwxBestQueue) {
                            rwxBestQueue = q;
                            rwxBestFactory = orderableUnit;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            if (rwxBestFactory != null) {
                return rwxBestFactory;
            }
        }
        return null;
    }

    /** RWX：工厂负载 = 队列长度 + 正在生产（dw()!=null 记 1），用于负载均衡选最空的工厂。 */
    /** RWX 2026-12-20：空闲工厂轮转游标（多工厂并行时让不同单位分给不同工厂）。 */
    private int rwxFactoryRotate = 0;

    private static int rwxQueueSize(FactoryQueueInterface f) {
        try {
            if (f == null) {
                return 0;
            }
            com.corrodinggames.rts.gameFramework.utility.FastArrayList q = f.dx();
            int n = q == null ? 0 : q.size;
            // RWX 2026-12-20：dx()（FactoryQueueManager.c）**已经包含正在生产的那条**（队首，launchDelay 到 0 才移除）
            // → 不再 +1（原来会重复计数：在产时 q=2）。
            return n;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /**
     * RWX 2026-12-20：**工厂能否接令**——z=true 时要求「队列长度 <= 1」：
     * 0 = 完全空闲；1 = 正在产 1 个（可以再排 1 个）。**不是无限排队**（最多排 1 个）。
     * 原因：取消排队（dy()=队列空）后，船坞一直在产便宜单位 → 高价值单位抽到也排不上
     * （NAVAL_FAIL_WHY 全 dy=false）→ 战场上高价值单位基本靠 mod 的 hiddenAction_AI生产* spawnUnits 刷。
     */
    private static boolean rwxFactoryCanAccept(FactoryQueueInterface f, boolean z) {
        if (f == null) {
            return false;
        }
        if (!z) {
            return true;
        }
        try {
            return rwxQueueSize(f) <= 1;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** RWX：跨 zone 找本队工厂（开关）。 */
    private static final boolean RWX_FACTORY_CROSS_ZONE = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_FACTORY_CROSS_ZONE", "rwx.factoryCrossZone", true);
    /**
     * RWX：工厂队列忙时是否允许排队（buildUnit 找不到空闲工厂时回退到队列忙的工厂）。
     *
     * <p>默认 **关**（用户 2026-12-20 要求：「不要给正在生产的工厂加队列」）：给忙工厂排队会导致
     * ① 频繁入队、生产拥挤；② AI 花钱过多、办事极少。只有「队列空（dy()=true）」的工厂才能接令。
     * 需要时可用 -Drwx.factoryQueue=true 打开。
     */
    private static final boolean RWX_FACTORY_ALLOW_QUEUE = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_FACTORY_QUEUE", "rwx.factoryQueue", false);

    /* JADX INFO: renamed from: a */
    private boolean tryBuildFromStrategy(UnitBuildStrategy unitBuildStrategy, boolean z) {
        GameEngine rwxGe = GameEngine.getInstance();
        // RWX 2026-12-23：建造者锁——锁定时建造者类型权重为 0，直接跳过。
        boolean rwxBuilderLocked = this.aiController.rwxIsBuilderLocked(
                rwxGe == null ? 0L : rwxGe.currentTick);
        // unitPriorities 已只含「本队工厂可产」（rebuildUnitMix 遍历工厂池），这里不再重复过滤。
        Iterator it = unitBuildStrategy.getShuffledUnits().iterator();
        while (it.hasNext()) {
            UnitType rwxType = ((UnitBuildPriority) it.next()).unitType;
            if (rwxBuilderLocked && AIController.isBuilderType(rwxType)) {
                continue;
            }
            if (buildUnit(rwxType, z)) {
                return true;
            }
        }
        return false;
    }

    /* JADX INFO: renamed from: a */
    private boolean buildUnit(UnitType unitType, boolean z) {
        return buildUnit(unitType, z, 1);
    }

    /* JADX INFO: renamed from: a */
    private boolean buildUnit(UnitType unitType, boolean z, int i) {
        if (i < 1) {
            GameEngine.log("AI", "buildUnit: quantity cannot be < 1");
            return false;
        }
        // RWX：AI 决策校对器——生产单位前复核类型有效性（null/被禁用/短时去重）。
        {
            GameEngine rwxGe = GameEngine.getInstance();
            if (!AiAdjudicator.review(this.aiController, unitType, rwxGe == null ? 0L : rwxGe.currentTick, false)) {
                return false;
            }
        }
        GameEngine gameEngine = GameEngine.getInstance();
        long rwxOrderTick = gameEngine == null ? 0L : gameEngine.currentTick;
        // RWX 2026-12-23：建造者锁——锁定时建造者类型权重为 0，任何 buildUnit 路径都不再下单。
        if (gameEngine != null && AIController.isBuilderType(unitType)
                && this.aiController.rwxIsBuilderLocked(rwxOrderTick)) {
            return false;
        }
        // RWX 2026-12-23（用户要求）：建造者**时间降权**——工厂平时就给建造者百分比降权，
        // tick 越高降得越狠，15000 tick 降到 0.25（拒绝 75%）；仅当本队建造者数 < 10 时提权(>1)全放行。
        // 补建造者走 tryBuildFromStrategy→getShuffledUnits（纯洗牌、不经抽签权重），故必须在此总闸
        // 按概率放行；限制为非建筑建造者（MC基地车/建造独眼巨人/施工无人机等工厂产单位），
        // 建筑型建造者已由 getBestBuildingToBuild 的 rwxPriorityMultiplier 降权，二者互斥不叠加。
        if (gameEngine != null && AIController.isBuilderType(unitType)) {
            boolean rwxGateBuilding = false;
            try {
                rwxGateBuilding = unitType.isBuildingUnit();
            } catch (Throwable ignored) {
            }
            if (!rwxGateBuilding) {
                float rwxTw = this.aiController.rwxBuilderTimeWeight(rwxOrderTick);
                if (rwxTw < 1.0f && Utility.randomFloatInRange(0.0f, 1.0f) > rwxTw) {
                    rwxLogBuilderTimeGate(this.aiController, rwxOrderTick, unitType, rwxTw);
                    return false;
                }
            }
        }
        // RWX 2026-12-20：**下单校对器**（AiOrderAdjudicator）——选出工厂后，在真正 new Command 前
        // 独立复核这一笔订单：工厂合法 / 队列位置（dx().size + 本 tick 已下订单数 <= 1）/ 动作存在且
        // 可用（isVisible/isActive/isNotAvailable/isAiDisabled）/ 付得起。被拒就换下一个工厂再试
        // （同 tick 的待执行命令不会立刻反映到 dx()，不靠台账挡就会同 tick 重复下单、把队列塞爆）。
        OrderableUnit orderableUnitA = null;
        String rwxLastReject = null;
        java.util.HashSet<BaseUnit> rwxTried = null;
        for (int rwxAttempt = 0; rwxAttempt < 4; rwxAttempt++) {
            OrderableUnit rwxCand = findFactoryForUnitType(unitType, true, z, rwxTried);
            if (rwxCand == null && RWX_FACTORY_ALLOW_QUEUE && rwxAttempt == 0) {
                rwxCand = findFactoryForUnitType(unitType, false, z, rwxTried);
            }
            if (rwxCand == null) {
                break;
            }
            String rwxReject = AiOrderAdjudicator.reviewUnitOrder(this.aiController, rwxCand, unitType, rwxOrderTick);
            if (rwxReject == null) {
                orderableUnitA = rwxCand;
                break;
            }
            rwxLastReject = rwxReject;
            if (rwxTried == null) {
                rwxTried = new java.util.HashSet<BaseUnit>();
            }
            rwxTried.add(rwxCand);
        }
        if (orderableUnitA == null) {
            rwNoteUnit(unitType.getUnitTypeDescriptionShort()
                    + (unitType instanceof CustomUnitConfig ? "|mod|" : "|core|")
                    + (rwxLastReject == null ? "nofactory" : rwxLastReject));
            return false;
        }
        AbstractUnitAction abstractUnitActionE = orderableUnitA.getUnitAction(unitType);
        if (abstractUnitActionE == null) {
            GameEngine.log("AI", "buildUnit: action is null!");
            return false;
        }
        if (!abstractUnitActionE.b(orderableUnitA)) {
            GameEngine.log("AI", "buildUnit: isAvailable==false");
            return false;
        }
        if (!abstractUnitActionE.canAfford((BaseUnit) orderableUnitA, false)) {
            rwNoteUnit(unitType.getUnitTypeDescriptionShort() + (unitType instanceof CustomUnitConfig ? "|mod|noafford" : "|core|noafford"));
            GameEngine.log("AI", "buildUnit: isActive==false");
            return false;
        }
        if (abstractUnitActionE.isNotAvailable(orderableUnitA)) {
            return false;
        }
        if (abstractUnitActionE.isQueuable() && gameEngine.isDemo) {
            return false;
        }
        for (int i2 = 0; i2 < i; i2++) {
            Command commandNewCommandForTeam = gameEngine.commandController.newCommandForTeam(this.aiController);
            commandNewCommandForTeam.addUnitToCommand(orderableUnitA);
            commandNewCommandForTeam.setActionId(abstractUnitActionE.getQueueId());
        }
        io.github.rwx.probe.RwxProbe.unitQueued(this.aiController, unitType, gameEngine.currentTick);
        // RWX 2026-12-20：记录「最近成功建造 tick」——供 UnitBuildStrategy 做冷却衰减，
        // 避免便宜单位反复占满空闲时隙（取消给忙工厂排队后，空闲工厂时隙更宝贵）。
        this.aiController.rwxNoteUnitBuilt(unitType, gameEngine.currentTick);
        // RWX：单位建造令成功（进了队列）的诊断——重点看海军单位是否真的排产。
        // 2026-12-19：筛选条件从 RwxFactoryKind.isNaval（那是「海军工厂」角色）改为
        // 「WATER 移动类型的单位」= 真正的海军单位。
        rwxDiagTickBucket();
        // RWX 2026-12-20：按定义记 isBuilder（[core]isBuilder:true）——不再靠名字猜。
        boolean rwxBuiltIsBuilder = false;
        try {
            rwxBuiltIsBuilder = AIController.isBuilderType(unitType);
        } catch (Throwable ignored) {
        }
        // RWX 2026-12-23：开局期「第一个建造者」出厂加速（只对 AI 自己的第一条建造令，
        // 只在开局窗口内、只加速队首那一条队列项；不改模组 buildSpeed、不影响玩家）。
        // ACGN 这类「工厂产建造者」的阵营，开局第一栋楼前还要等建造者造完（实测约 200 tick），
        // 这条把等待压到约 50 tick。开关 -Drwx.openingBoostBuilder=false 可关。
        if (rwxBuiltIsBuilder) {
            try {
                this.aiController.rwxNoteOpeningBuilderQueued(orderableUnitA, gameEngine.currentTick);
            } catch (Throwable ignored) {
            }
        }
        if (rwxUnitBuiltLogs < 40 && (rwxIsNavalUnit(unitType) || rwxBuiltIsBuilder)) {
            rwxUnitBuiltLogs++;
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_UNIT_BUILT team=" + this.aiController.teamId
                    + " tick=" + gameEngine.currentTick
                    + " naval=" + rwxIsNavalUnit(unitType)
                    + " isBuilder=" + rwxBuiltIsBuilder
                    + " unit=" + unitType.getUnitTypeDescriptionShort()
                    + " factory=" + (orderableUnitA.r() == null ? "-" : orderableUnitA.r().getUnitTypeDescriptionShort()));
        }
        return true;
    }

    /** RWX：是不是**海军单位**（WATER 移动类型）。注意与 RwxFactoryKind.isNaval（海军工厂角色）不同。 */
    private static boolean rwxIsNavalUnit(UnitType t) {
        try {
            return t != null && t.o() == com.corrodinggames.rts.game.units.UnitMovementType.WATER;
        } catch (Throwable ignored) {
            return false;
        }
    }

    BaseZone findNearestSupportZone() {
        BaseZone baseZone;
        float f = -1.0f;
        BaseZone baseZone2 = null;
        for (AIStrategyNode aIStrategyNode : this.aiController.activeStrategies) {
            if ((aIStrategyNode instanceof BaseZone baseZone1) && (baseZone = baseZone1) != this && baseZone.getNumberOfCombatUnits() > 1) {
                float fA = baseZone.getDistanceSqToZone(this);
                if (baseZone2 == null || fA < f) {
                    f = fA;
                    baseZone2 = baseZone;
                }
            }
        }
        return baseZone2;
    }

    /* JADX INFO: renamed from: m */
    public void requestReinforcement() {
        OrderableUnit orderableUnitX;
        GameEngine gameEngine = GameEngine.getInstance();
        BaseZone baseZoneL = findNearestSupportZone();
        if (baseZoneL != null && baseZoneL.getNumberOfCombatUnits() > 1 && (orderableUnitX = baseZoneL.findIdleCombatUnit()) != null) {
            PointF pointFW = getRandomPointInside(this.rwxScratchPoint);
            if (GameViewUtils.a(orderableUnitX, pointFW.x, pointFW.y)) {
                boolean zIsPathPossibleForUnit = this.aiController.isPathPossibleForUnit(orderableUnitX, pointFW.x, pointFW.y);
                if (zIsPathPossibleForUnit || this.aiController.activeTransporterGroupCount != 0) {
                    Command commandNewCommandForTeam = gameEngine.commandController.newCommandForTeam(this.aiController);
                    commandNewCommandForTeam.addUnitToCommand(orderableUnitX);
                    commandNewCommandForTeam.setMoveTarget(pointFW.x, pointFW.y);
                    this.lastAttackedTimer++;
                    this.updateTimer = Utility.getRandomIntInRange(1800, 2500);
                    if (this.lastAttackedTimer >= 2) {
                        this.updateTimer += 11000.0f;
                    }
                    baseZoneL.numberOfCombatUnits--;
                    if (!zIsPathPossibleForUnit) {
                        boolean z = true;
                        if (orderableUnitX.aB != null) {
                            if (!orderableUnitX.aB.isActive()) {
                                orderableUnitX.aB.removeUnit(orderableUnitX);
                            } else {
                                z = false;
                                if (!orderableUnitX.aB.unitsNeedingTransport.contains(orderableUnitX)) {
                                    orderableUnitX.aB.unitsNeedingTransport.add(orderableUnitX);
                                }
                            }
                        }
                        if (z) {
                            RallyGroup rallyGroup = new RallyGroup(this.aiController);
                            rallyGroup.addUnitNeedingTransport(orderableUnitX);
                            rallyGroup.posX = pointFW.x;
                            rallyGroup.posY = pointFW.y;
                        }
                        this.updateTimer = Utility.getRandomIntInRange(12000, 14000);
                    }
                }
            }
        }
    }

    /* JADX INFO: renamed from: A */
    private BaseUnit findRepairTarget() {
        // RWX：findRepairTarget：谓词要求 team == aiController，走本队快照
        BaseUnit[] baseUnitArrA = this.aiController.rwxTeamUnits();
        int size = Math.min(this.aiController.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        for (int i = 0; i < size; i++) {
            BaseUnit baseUnit = baseUnitArrA[i];
            if (baseUnit.team == this.aiController && belongsToZone(baseUnit, true) && baseUnit.bI() && (baseUnit.currentHealth < baseUnit.maxHealth - 1.0f || baseUnit.buildProgress < 1.0f)) {
                return baseUnit;
            }
        }
        return null;
    }

    /* JADX INFO: renamed from: n */
    public void buildRecommendedHarvesters() {
        GameEngine.getInstance();
        if (this.buildingsInZone.size() == 0 || this.isUnderAttack) {
            return;
        }
        rwxHarvesterCalls++;
        for (int i = 0; i < 8; i++) {
            UnitType randomUnitType = this.aiController.extractorUnitBuildStrategy.getRandomUnitType();
            if (randomUnitType == null) {
                rwxHarvesterNoType++;
                continue;
            }
            if (!hasBuilderFor(randomUnitType)) {
                rwxHarvesterNoBuilder++;
                continue;
            }
            if (tryBuildRecommendedHarvester(randomUnitType)) {
                return;
            }
        }
        if (RWX_AI_STATS && rwxHarvesterCalls % 100 == 0) {
            GameEngine.log("RWX_HARVESTERSTATS calls=" + rwxHarvesterCalls + " built=" + rwxHarvesterBuilt
                + " noType=" + rwxHarvesterNoType + " noBuilder=" + rwxHarvesterNoBuilder
                + " pool=" + this.aiController.extractorUnitBuildStrategy.unitPriorities.size()
                + " tick=" + GameEngine.getInstance().currentTick);
        }
    }


    // RWX：模组没声明 whenUsingAsHarvester_* 时不再一概拒绝。
    // 实测整个整合包 0 处配置，原逻辑让「建资源采集者」这条路对所有单位都关着，
    // 资源建筑只能靠常规队列碰运气。这里给未声明的类型一个每基地默认配额（RWX_HARVESTER_PER_BASE，默认 2）。
    private static final int RWX_DEFAULT_HARVESTER_PER_BASE = rwxReadHarvesterPerBase();
    private static int rwxHarvesterBuilt = 0;
    private static int rwxHarvesterCalls = 0;
    private static int rwxHarvesterNoType = 0;
    private static int rwxHarvesterNoBuilder = 0;

    private static int rwxReadHarvesterPerBase() {
        return io.github.rwx.probe.RwxFlags.getInt(
                "RWX_HARVESTER_PER_BASE", "rwx.harvesterPerBase", 2, 0, 100000);
    }

    public boolean tryBuildRecommendedHarvester(UnitType as) {
        if (!(as instanceof CustomUnitConfig)) {
            // RWX：原版资源单位过去在这里被直接拒绝，等于原版提取器永远进不了采集者策略。
            // 交给 buildUnit 自己判定资源与位置。
            return this.buildUnit(as, true);
        } else {
            CustomUnitConfig var2 = (CustomUnitConfig) as;
            int rwxPerBase = var2.whenUsingAsHarvester_recommendedInEachBase;
            int rwxGlobal = var2.whenUsingAsHarvester_recommendedGlobal;
            if (rwxPerBase == -1 && rwxGlobal == -1) {
                rwxPerBase = RWX_DEFAULT_HARVESTER_PER_BASE;
            }
            if (rwxPerBase == -1 && rwxGlobal == -1) {
                return false;
            } else {
                int var3 = 0;
                int var4 = 0;
                boolean var5 = var2.whenUsingAsHarvester_includeOtherHarvesterCounts;
                // RWX：countUnitsForBuildStrategy：谓词要求 team == aiController，走本队快照
                BaseUnit[] var6 = this.aiController.rwxTeamUnits();
                int var7 = 0;
                io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, Math.min(this.aiController.rwxSnapSize, var6.length));
                for (int var8 = Math.min(this.aiController.rwxSnapSize, var6.length); var7 < var8; var7++) {
                    BaseUnit var9 = var6[var7];
                    if (var9.team == this.aiController && var9.transportContainer == null && var9 instanceof OrderableUnit && this.aiController.isEligibleUnitForRandomSelection(var9)) {
                        OrderableUnit var10 = (OrderableUnit) var9;
                        UnitType var11 = var9.r();
                        if (var5 ? var11.n() : var11 == var2 || var2.relatedUnits.contains(var11)) {
                            var4++;
                            if (this.countUnitsForStrategy(var9)) {
                                var3++;
                            }
                        }
                    }
                }

                if (rwxPerBase != -1 && var3 >= rwxPerBase) {
                    return false;
                } else {
                    boolean rwxBuilt = rwxGlobal == -1 || var4 < rwxGlobal ? this.buildUnit(var2, true) : false;
                    if (rwxBuilt && RWX_AI_STATS) {
                        rwxHarvesterBuilt++;
                        GameEngine.log("RWX_HARVESTERSTATS built=" + rwxHarvesterBuilt + " type=" + var2.v() + " perBase=" + rwxPerBase + " global=" + rwxGlobal + " tick=" + GameEngine.getInstance().currentTick);
                    }
                    return rwxBuilt;
                }
            }
        }
    }

    /* RWX：AI 回收保护。原版挑回收目标时没有任何队伍 / 血量 / 用途判断，只要目标
     * resourceRate>0 且在基地范围内，就可能被自己的采集者拆掉换钱。模组一旦给建筑、
     * 建造者配上 resourceRate，AI 就会连满血的关键建筑一起拆。这里补上筛选：
     *   - 敌方 / 中立资源点：照常回收（这是 AI 的正常采集行为）
     *   - 自家单位：只允许回收「已建成 + 非建造者 + 非生产/采集者 + 残血」的
     * 关掉：RWX_AI_RECLAIM_GUARD=0（环境变量或 rwx-flags.txt）
     * 残血阈值：RWX_AI_RECLAIM_OWN_HP=0.5（占最大血量比例，1 表示只要掉血就能拆）
     */
    static final boolean RWX_AI_RECLAIM_GUARD = !"0".equals(
            io.github.rwx.probe.RwxFlags.resolve("RWX_AI_RECLAIM_GUARD", "RWX_AI_RECLAIM_GUARD", "rwx.ai.reclaimGuard", "1"));

    static final float RWX_AI_RECLAIM_OWN_HEALTH_RATIO = rwxReclaimHealthRatio();

    private static float rwxReclaimHealthRatio() {
        String raw = io.github.rwx.probe.RwxFlags.resolve("RWX_AI_RECLAIM_OWN_HP", "RWX_AI_RECLAIM_OWN_HP", "rwx.ai.reclaimOwnHealthRatio", "0.5");
        try {
            float value = Float.parseFloat(raw.trim());
            if (value < 0.0f) {
                return 0.0f;
            }
            return value > 1.0f ? 1.0f : value;
        } catch (RuntimeException ignored) {
            return 0.5f;
        }
    }

    private static int rwxReclaimGuardLogs = 0;

    private static void rwxLogReclaimReject(BaseUnit baseUnit, String reason) {
        if (rwxReclaimGuardLogs >= 20) {
            return;
        }
        rwxReclaimGuardLogs++;
        float ratio = baseUnit.maxHealth > 0.0f ? baseUnit.currentHealth / baseUnit.maxHealth : -1.0f;
        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_RECLAIM skip " + reason + " unit=" + baseUnit.r()
                + " hp=" + ratio + " buildProgress=" + baseUnit.buildProgress + " canBuild=" + baseUnit.bJ());
    }

    /** RWX：这个单位能不能被 AI 的采集者当作回收目标。 */
    public boolean isSafeAiReclaimTarget(BaseUnit baseUnit) {
        if (baseUnit == null || baseUnit.isDead || !baseUnit.isAlive()) {
            return false;
        }
        if (!RWX_AI_RECLAIM_GUARD) {
            return true;
        }
        if (baseUnit.team != this.aiController) {
            return true;
        }
        if (baseUnit.buildProgress < 1.0f) {
            rwxLogReclaimReject(baseUnit, "own-underConstruction");
            return false;
        }
        if (baseUnit.bJ()) {
            rwxLogReclaimReject(baseUnit, "own-builder");
            return false;
        }
        UnitType unitType = baseUnit.r();
        if (unitType != null && (unitType.m() || unitType.n())) {
            rwxLogReclaimReject(baseUnit, "own-economy");
            return false;
        }
        if (baseUnit.maxHealth <= 0.0f) {
            rwxLogReclaimReject(baseUnit, "own-noHealthInfo");
            return false;
        }
        if (baseUnit.currentHealth >= baseUnit.maxHealth * RWX_AI_RECLAIM_OWN_HEALTH_RATIO) {
            rwxLogReclaimReject(baseUnit, "own-tooHealthy");
            return false;
        }
        return true;
    }

    /* JADX INFO: renamed from: o */
    public void sendHarvesterToReclaim() {
        BaseUnit baseUnitR;
        if (this.buildingsInZone.size() != 0 && (baseUnitR = getRandomBuilding()) != null) {
            this.tempPoint2.a(baseUnitR.posX, baseUnitR.posY);
            OrderableUnit orderableUnitA = findHarvesterForBuildTarget(baseUnitR, this.tempPoint2, true);
            if (orderableUnitA != null) {
                issueReclaimCommand(orderableUnitA, baseUnitR);
            }
        }
    }

    /* JADX INFO: renamed from: q */
    public void retargetHarvestersToBetterBuilding() {
        OrderableUnit orderableUnit;
        UnitCommand currentWaypoint;
        BaseUnit targetUnit;
        if (this.buildingsInZone.size() != 0 && this.lastBuiltCustomUnit2 != null) {
            // RWX：区域化名单——判据含 baseUnit.r().n()，走采集桶
            UnitList rwxListR = rwxChecked(rwxHarvesters(), 2, "harvester");
            BaseUnit[] baseUnitArrA = rwxListR.a();
            int size = rwxListR.size();
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_LIST, size);
            for (int i = 0; i < size; i++) {
                BaseUnit baseUnit = baseUnitArrA[i];
                if (baseUnit.team == this.aiController && countUnitsForStrategy(baseUnit) && baseUnit.transportContainer == null && baseUnit.r().n() && (baseUnit instanceof OrderableUnit orderableUnit1) && this.aiController.isEligibleUnitForRandomSelection(baseUnit) && Utility.randomFloatInRange(0.0f, 1.0f) <= 0.3d && (currentWaypoint = (orderableUnit = orderableUnit1).getCurrentWaypoint()) != null && currentWaypoint.getCommandType() == UnitCommandType.reclaim && (targetUnit = currentWaypoint.getTargetUnit()) != null && targetUnit.getResourceRate() > 0.0f && !this.lastBuiltCustomUnit2.c(targetUnit.getBuildPrice())) {
                    // RWX：改派目标也要过回收保护；没挑到安全目标就保持原目标，别发空命令
                    BaseUnit rwxBetterTarget = getRandomBuilding();
                    if (rwxBetterTarget != null) {
                        issueReclaimCommand(orderableUnit, rwxBetterTarget);
                        return;
                    }
                }
            }
        }
    }

    /* JADX INFO: renamed from: r */
    public BaseUnit getRandomBuilding() {
        if (this.buildingsInZone.size() == 0) {
            return null;
        }
        BaseUnit baseUnit = null;
        for (int i = 0; i < 20; i++) {
            baseUnit = this.buildingsInZone.get(Utility.getRandomIntInRange(0, this.buildingsInZone.size() - 1));
            // RWX：跳过自家满血 / 建造者 / 生产 / 采集者等不该拆的目标
            if (!isSafeAiReclaimTarget(baseUnit)) {
                continue;
            }
            if (this.lastBuiltCustomUnit2 == null || this.lastBuiltCustomUnit2.c(baseUnit.getBuildPrice())) {
                break;
            }
        }
        if (!isSafeAiReclaimTarget(baseUnit)) {
            return null;
        }
        return baseUnit;
    }

    /* JADX INFO: renamed from: a */
    public void issueReclaimCommand(OrderableUnit orderableUnit, BaseUnit baseUnit) {
        // RWX：最后一道闸——任何路径都不许把自家满血资产交给回收命令
        if (orderableUnit == null || !isSafeAiReclaimTarget(baseUnit)) {
            return;
        }
        GameEngine gameEngine = GameEngine.getInstance();
        if (orderableUnit.g(baseUnit, true)) {
            Command commandNewCommandForTeam = gameEngine.commandController.newCommandForTeam(this.aiController);
            commandNewCommandForTeam.addUnitToCommand(orderableUnit);
            commandNewCommandForTeam.setReclaimTarget(baseUnit);
        }
    }

    /* JADX INFO: renamed from: s */
    public void repairDamagedBuildings() {
        GameEngine gameEngine = GameEngine.getInstance();
        BaseUnit baseUnitM112A = findRepairTarget();
        if (baseUnitM112A != null) {
            this.tempPoint2.a(baseUnitM112A.posX, baseUnitM112A.posY);
            OrderableUnit orderableUnitA = findBuilderForUnitType((UnitType) null, this.tempPoint2, true);
            if (orderableUnitA != null && orderableUnitA.canRepairTarget(baseUnitM112A) && baseUnitM112A.e(orderableUnitA) < 2) {
                Command commandNewCommandForTeam = gameEngine.commandController.newCommandForTeam(this.aiController);
                commandNewCommandForTeam.addUnitToCommand(orderableUnitA);
                commandNewCommandForTeam.setRepairTarget(baseUnitM112A);
            }
        }
    }

    /* JADX INFO: renamed from: b */
    public void updateZone(float f) {
        // RWX 诊断：直接打印 AI zone 里「有没有建造者」「有多少可动单位」，不再靠事后推断。
        rwxDiagCounter++;
        // RWX：refreshUnitCounts + updateUnitsInZone + hasUnitWithHighPriorityAction 原先各扫一遍
        // BaseUnit.bE（每周期 3 次全场遍历），合并成一次 rwxZoneScan，判据逐一保留。
        this.hasResources = rwxZoneScan();
        int i = this.numberOfFactories;
        int i2 = this.numberOfExtractors;
        if (this.hasResources) {
            this.hasLandAccess = true;
        }
        if (i >= 1) {
            repairDamagedBuildings();
        }
        // RWX：不再用「本区已有提取者」当门。全自定义资源的模组常常一座提取器都不标，
        // 这个门会把经济建筑整条链锁死（T0 有 26 万 EMC 却 45000 tick 不动作）。
        if (this.isPrimary) {
            buildRecommendedHarvesters();
            retargetHarvestersToBetterBuilding();
            sendHarvesterToReclaim();
        }
        if (i < 2 && this.landUnitsScore == 0.0f) {
            this.landUnitsScore = 300.0f;
            int iShouldWriteForUnitType = this.aiController.countUnitsForBuildStrategyWithFilter(this.aiController.fabricatorUnitBuildStrategy, UnitFilterMode.include);
            // RWX 2026-12-23：建造者锁生效时本轮不尝试补建造者（landUnitsScore 正常回退，
            // 等本队建造者占比降到 1/4 以下后自动恢复尝试）。
            GameEngine rwxLockGe = GameEngine.getInstance();
            if (!this.aiController.rwxIsBuilderLocked(rwxLockGe == null ? 0L : rwxLockGe.currentTick)
                    && (!this.isUnderAttack || iShouldWriteForUnitType <= 2)) {
                boolean z = Utility.getRandomIntInRange(0, 100) < 5;
                if (!z && tryBuildFromStrategy(this.aiController.fabricatorUnitBuildStrategy, true)) {
                    this.isInitialized = false;
                    this.landUnitsScore = 900.0f;
                } else {
                    if (!z) {
                        this.isInitialized = true;
                    }
                    // RWX 2026-12-22：开局期没造出建造者（池还没就绪 / 工厂忙 / 钱不够）不要罚 300
                    // （每个 zone 窗口只减 25 → 要等 ~600 tick ≈ 20 秒才再试）。实测 team1 第一轮
                    // 失败后首个建造令被拖到 tick 698、第一栋楼到 1248。开局期压到短冷却。
                    if (rwxIsOpeningFast()) {
                        this.landUnitsScore = RWX_OPENING_RETRY_SCORE;
                    }
                    if (!this.isUnderAttack && this.lastTimeReclaimed == 0.0f && i < 1 && this.updateTimer == 0.0f) {
                        requestReinforcement();
                    }
                }
            }
        }
        int iJ = countEnemyUnitsInsideZone();
        if (i == 0 && i2 == 0) {
            this.waterUnitsScore += f;
            if (iJ > 2) {
                this.waterUnitsScore += 2.0f * f;
            }
            if (iJ > 5) {
                this.waterUnitsScore += 4.0f * f;
            }
        } else {
            this.waterUnitsScore = Utility.moveTowardsZero(this.waterUnitsScore, f);
        }
        if (this.waterUnitsScore > 11000.0f) {
            destroy();
        }
        if (this.stage == BaseZoneStage.Pre && ((i != 0 && i2 != 0) || (i2 > 5 && iJ == 0))) {
            this.extractorScore += f;
            if (this.extractorScore > 2000.0f) {
                this.stage = BaseZoneStage.Active;
            }
        }
        fixOverlaps();
    }

    /* JADX INFO: renamed from: t */
    public void fixOverlaps() {
        if (this.stage == null) {
            GameEngine.logErrorColored("fixOverlaps: this.state==null");
            GameEngine.logErrorColored("id:" + this.strategyId);
            GameEngine.logErrorColored("x:" + this.posX);
            GameEngine.logErrorColored("y:" + this.posY);
            GameEngine.logErrorColored("radius:" + this.radius);
            if (this.aiController != null) {
                GameEngine.logErrorColored("team:" + this.aiController.teamId);
                return;
            }
            return;
        }
        for (AIStrategyNode aIStrategyNode : this.aiController.strategyNodes) {
            if ((aIStrategyNode instanceof BaseZone) && aIStrategyNode != this) {
                BaseZone baseZone = (BaseZone) aIStrategyNode;
                if (Utility.distanceSq(this.posX, this.posY, baseZone.posX, baseZone.posY) < 400.0f) {
                    if (baseZone.stage == null) {
                        GameEngine.logErrorColored("fixOverlaps: targetBase.state==null");
                    } else if (baseZone.stage.getOrdinal() < this.stage.getOrdinal()) {
                        baseZone.destroy();
                    } else {
                        destroy();
                    }
                }
            }
        }
    }

    /* JADX INFO: renamed from: u */
    public int getNumberOfExtractors() {
        return this.numberOfExtractors;
    }

    /* JADX WARN: Multi-variable type inference failed */
    /* JADX WARN: Type inference fix 'apply assigned field type' failed
    java.lang.UnsupportedOperationException: ArgType.getObject(), call class: class jadx.core.dex.instructions.args.ArgType$UnknownArg
    	at jadx.core.dex.instructions.args.ArgType.getObject(ArgType.java:593)
    	at jadx.core.dex.attributes.nodes.ClassTypeVarsAttr.getTypeVarsMapFor(ClassTypeVarsAttr.java:35)
    	at jadx.core.dex.nodes.utils.TypeUtils.replaceClassGenerics(TypeUtils.java:177)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.insertExplicitUseCast(FixTypesVisitor.java:397)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.tryFieldTypeWithNewCasts(FixTypesVisitor.java:359)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.applyFieldType(FixTypesVisitor.java:309)
    	at jadx.core.dex.visitors.typeinference.FixTypesVisitor.visit(FixTypesVisitor.java:94)
     */
    /**
     * RWX：一趟遍历同时完成 updateUnitsInZone、refreshUnitCounts 的计数循环和
     * hasUnitWithHighPriorityAction 的判定。各谓词与原实现逐字一致：
     *  m1 = countUnitsForStrategy（aC==this，或 aC==null 且在圈内）→ unitsInZone / 高优先动作
     *  m2 = belongsToZoneUnit(false) || isUnitInside，再加 isAlive/!u()/资格 → 四个计数
     */
    private boolean rwxZoneScan() {
        this.numberOfExtractors = 0;
        this.numberOfFactories = 0;
        this.numberOfIdleCombatUnits = 0;
        this.numberOfCombatUnits = 0;
        this.isPrimary = false;
        this.buildingsInZone.clear();
        for (Object o : getUnitsInZoneIterator()) {
            BaseUnit baseUnit = (BaseUnit) o;
            if (baseUnit.getResourceRate() > 0.0f && isUnitInside(baseUnit)) {
                // 原版语义：buildingsInZone 是「回收目标候选池」（只有带 resourceRate 的资源点）。
                // 这个池子会被 getRandomBuilding() 直接拿去发回收命令，绝不能混进自家单位。
                this.isPrimary = true;
                this.buildingsInZone.add(baseUnit);
            } else if (rwxIsBuilderCapable(baseUnit) && isUnitInside(baseUnit)) {
                // RWX：纯建筑型基地（MC 这类）自己产 0 资源，isPrimary 会永远 false、整块建造逻辑被跳过。
                // 所以「能承担建造的单位」只提升 isPrimary，不进回收池——之前塞进 buildingsInZone
                // 的后果是 AI 把自家建造者当成回收目标拆掉。
                this.isPrimary = true;
            } else if (RWX_PRIMARY_PRODUCER && rwxCanProduceAnything(baseUnit) && isUnitInside(baseUnit)) {
                // RWX：第三类基地——不产资源、不是建造者，但是个能产东西的工厂
                // （ACGN总部 就是这种）。少了这一条，该阵营的 isPrimary 恒为 false，
                // 建造逻辑整条被跳过，表现是「这个阵营的 AI 几乎不盖楼」。
                // 只抬 isPrimary，不进 buildingsInZone（那是回收目标池）。
                this.isPrimary = true;
            }
        }
        this.unitTypesInZone.clear();
        this.unitsInZone.clear();
        rwxResetBuckets();
        boolean highPriority = false;
        // RWX：判据要求 team == aiController，直接走本队快照，不再全场遍历
        BaseUnit[] baseUnitArrA = this.aiController.rwxTeamUnits();
        int size = Math.min(this.aiController.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        for (int i = 0; i < size; i++) {
            BaseUnit baseUnit = baseUnitArrA[i];
            if (baseUnit.team != this.aiController || !(baseUnit instanceof OrderableUnit)) {
                continue;
            }
            OrderableUnit orderableUnit = (OrderableUnit) baseUnit;
            boolean inside = isUnitInside(baseUnit);
            boolean m1 = orderableUnit.aC == this || (orderableUnit.aC == null && inside);
            boolean m2 = orderableUnit.aC == this || inside;
            if (m1 && !baseUnit.isDead && !baseUnit.u()) {
                this.unitsInZone.add(baseUnit);
                rwxBucketAdd(baseUnit);
                UnitType unitType = baseUnit.unitType;
                if (!this.unitTypesInZone.contains(unitType)) {
                    this.unitTypesInZone.add(unitType);
                }
                if (!highPriority && baseUnit.isAlive() && orderableUnit.hasHighPriorityAction()) {
                    highPriority = true;
                }
            }
            if (m2 && baseUnit.isAlive() && !baseUnit.u() && (this.aiController.isEligibleUnitForRandomSelection(baseUnit) || rwxIsBuilderCapable(baseUnit))) {
                UnitType unitTypeR = baseUnit.r();
                if (unitTypeR.isBuildingUnit()) {
                    this.numberOfExtractors++;
                }
                if (unitTypeR.m()) {
                    this.numberOfFactories++;
                } else if (RWX_PRIMARY_PRODUCER && unitTypeR.isBuildingUnit() && rwxCanProduceAnything(baseUnit)) {
                    // RWX 2026-12-20：模组工厂（ACGN总部/兵营/武器工厂/船坞等）不是内置工厂，
                    // 原来 numberOfFactories 恒为 0 → updateZone 里「i < 2」永远成立，每轮都让
                    // 基地去补造建造者（修复单位上限后实测 10800 tick 堆了 652 个建造独眼巨人M3）。
                    // 按「能产出单位的建筑」计入工厂数，建造者补员回到「工厂不足 2 座」的原本语义。
                    this.numberOfFactories++;
                }
                if ((unitTypeR.m() || rwxIsBuilderCapable(baseUnit)) && (AIUnitActionUtils.isIdleOrReclaiming(orderableUnit) || rwxIsBuilderCapable(baseUnit))) {
                    this.numberOfCombatUnits++;
                }
                if (unitTypeR.n()) {
                    this.numberOfIdleCombatUnits++;
                }
                if (baseUnit instanceof FactoryQueueInterface factoryQueueInterface) {
                    this.numberOfFactories += (factoryQueueInterface).h(UnitTypeEnum.builder);
                }
            }
        }
        return highPriority;
    }

    /* JADX INFO: renamed from: c */
    public void refreshUnitCounts(float f) {
        this.numberOfExtractors = 0;
        this.numberOfFactories = 0;
        this.numberOfIdleCombatUnits = 0;
        this.numberOfCombatUnits = 0;
        this.isPrimary = false;
        this.buildingsInZone.clear();
        for (Object o : getUnitsInZoneIterator()) {
            BaseUnit baseUnit = (BaseUnit) o;
            // RWX：primary 原来只认「产资源的单位」。纯建筑型基地（MC 这类）自己产 0 资源，
            // 于是 isPrimary 永远 false，updateZone 里整块建造逻辑被跳过。
            // 现在「能承担建造的单位」也算 primary——能源/建筑都不靠硬编码名字判断。
            // 注意：这类单位只抬 isPrimary，不进 buildingsInZone（那是回收目标池）。
            if (baseUnit.getResourceRate() > 0.0f && isUnitInside(baseUnit)) {
                this.isPrimary = true;
                this.buildingsInZone.add(baseUnit);
            } else if (rwxIsBuilderCapable(baseUnit) && isUnitInside(baseUnit)) {
                this.isPrimary = true;
            } else if (RWX_PRIMARY_PRODUCER && rwxCanProduceAnything(baseUnit) && isUnitInside(baseUnit)) {
                // RWX：第三类基地——不产资源、不是建造者，但是个能产东西的工厂
                // （ACGN总部 就是这种）。少了这一条，该阵营的 isPrimary 恒为 false，
                // 建造逻辑整条被跳过。只抬 isPrimary，不进 buildingsInZone（回收池）。
                this.isPrimary = true;
            }
        }
        // RWX：refreshUnitCounts：谓词要求 team == aiController，走本队快照
        BaseUnit[] baseUnitArrA = this.aiController.rwxTeamUnits();
        int size = Math.min(this.aiController.rwxSnapSize, baseUnitArrA.length);
        io.github.rwx.probe.RwxPerf.aiHitAdd(io.github.rwx.probe.RwxPerf.HIT_SNAP, size);
        for (int i = 0; i < size; i++) {
            BaseUnit fireUnit = baseUnitArrA[i];
            if (fireUnit.team == this.aiController && (fireUnit instanceof OrderableUnit)) {
                OrderableUnit orderableUnit = (OrderableUnit) fireUnit;
                if ((belongsToZoneUnit(orderableUnit, false) || isUnitInside(fireUnit)) && fireUnit.isAlive() && (this.aiController.isEligibleUnitForRandomSelection(fireUnit) || rwxIsBuilderCapable(fireUnit)) && !fireUnit.u()) {
                    UnitType unitTypeR = fireUnit.r();
                    if (unitTypeR.isBuildingUnit()) {
                        this.numberOfExtractors++;
                    }
                    if (unitTypeR.m()) {
                        this.numberOfFactories++;
                    } else if (RWX_PRIMARY_PRODUCER && unitTypeR.isBuildingUnit() && rwxCanProduceAnything(fireUnit)) {
                        // RWX 2026-12-20：同上（refreshUnitCounts 口径）——模组工厂计入工厂数。
                        this.numberOfFactories++;
                    }
                    // RWX：空闲且「能承担建造」的单位都计入，不再只认 useAsBuilder。
                    // 否则纯建筑基地会让 combat 恒为 0，建造流程整条被封。
                    // RWX：建造者不要求「完全空闲」。基地这类 useAsBuilder 建筑常常一直在忙
                    // （移动/旧命令），严格要求空闲会让它永远算不进，建造入口整条封死。
                    if ((unitTypeR.m() || rwxIsBuilderCapable(fireUnit)) && (AIUnitActionUtils.isIdleOrReclaiming(orderableUnit) || rwxIsBuilderCapable(fireUnit))) {
                        this.numberOfCombatUnits++;
                    }
                    if (unitTypeR.n()) {
                        this.numberOfIdleCombatUnits++;
                    }
                    if (fireUnit instanceof FactoryQueueInterface factoryQueueInterface1) {
                        this.numberOfFactories += (factoryQueueInterface1).h(UnitTypeEnum.builder);
                    }
                }
            }
        }
    }

    /**
     * RWX 2026-12-22：开局决策提速——开局窗口内建造尝试失败 / 过不了经济门槛时，
     * 不再等 defensiveScore 自然回退（270+15+180+180≈630，每个 zone 窗口只减 25 →
     * 约 20 个窗口 ≈ 1000 tick 才重试），而是压到 {@link #RWX_OPENING_RETRY_SCORE}，
     * 下一个决策窗口就重试。只作用于开局窗口，避免中后期频繁重跑 GBB（单次 5~24ms）。
     * 0 = 关闭（回退旧行为）。
     */
    static final int RWX_AI_OPENING_FAST_TICKS =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_OPENING_FAST_TICKS", "rwx.openingFastTicks", 15000, 0, 100000);
    /**
     * RWX 2026-12-23：开局加速模式的单位数阈值——全场存活单位数超过它就退出加速、回到原有决策节奏。
     * 0 = 只看时间上限。默认 500：单位少于 500 时保持 30 tick 快节奏（原有决策不开），
     * 单位超过 500 后恢复原有决策节奏。
     */
    static final int RWX_AI_OPENING_FAST_UNITS =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_OPENING_FAST_UNITS", "rwx.openingFastUnits", 500, 0, 1000000);
    /** 开局决策周期（tick）：zone 窗口 / updateAILogic / 失败重试统一按它对齐。 */
    public static final float RWX_OPENING_DECISION_TICKS = 30.0f;
    /** 开局期失败后的重试分数（每 zone 更新减 30 → 30 = 下一个 zone 窗口就重试）。 */
    private static final float RWX_OPENING_RETRY_SCORE = RWX_OPENING_DECISION_TICKS;

    /**
     * RWX 2026-12-23：开局加速模式判据（供 AIController / BaseZone 复用）。
     *
     * <p>同时满足两个条件才处于开局加速（即「原有决策不开」）：
     * <ul>
     *   <li>全局时间 {@code currentTick < RWX_AI_OPENING_FAST_TICKS}（默认 15000）；</li>
     *   <li>全场存活单位数 {@code <= RWX_AI_OPENING_FAST_UNITS}（默认 500）。</li>
     * </ul>
     * 单位数超过 500 或时间到达 15000 tick 即回到原有决策节奏
     * （zone 窗口 25 tick / updateAILogic 80 tick / 正常冷却）。
     *
     * @param ai 队伍 AI（保留参数；判据按全场单位数，与队伍无关）
     */
    public static boolean rwxOpeningFastNow(AIController ai) {
        if (RWX_AI_OPENING_FAST_TICKS <= 0) {
            return false;
        }
        GameEngine ge = GameEngine.getInstance();
        if (ge == null || ge.currentTick >= RWX_AI_OPENING_FAST_TICKS) {
            return false;
        }
        if (RWX_AI_OPENING_FAST_UNITS <= 0) {
            return true;
        }
        return !rwxGlobalAliveUnitCountExceeds(ge.currentTick, RWX_AI_OPENING_FAST_UNITS);
    }

    // 全场存活单位数的同 tick 缓存：判定在每个 AI / 每个 zone 都会调用，同一 tick 只扫一次。
    private static volatile int rwxOpenFastCountTick = -1;
    private static volatile boolean rwxOpenFastCountExceeded = false;

    /**
     * 全场存活单位数是否超过 {@code limit}（超过即短路返回，最多数 limit+1 个单位）。
     *
     * <p>按 tick 缓存结果：同 tick 内多个队伍/并行 zone 线程拿到同一答案，
     * 避免 9 队 × 每窗口重复扫描全场单位表。
     */
    private static boolean rwxGlobalAliveUnitCountExceeds(int tick, int limit) {
        if (rwxOpenFastCountTick == tick) {
            return rwxOpenFastCountExceeded;
        }
        boolean over = false;
        try {
            BaseUnit[] arr = BaseUnit.bE.a();
            int n = BaseUnit.bE.size();
            int c = 0;
            for (int i = 0; i < n; i++) {
                BaseUnit u = arr[i];
                if (u != null && !u.isDead && u.isAlive()) {
                    c++;
                    if (c > limit) {
                        over = true;
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        rwxOpenFastCountExceeded = over;
        rwxOpenFastCountTick = tick;
        return over;
    }

    private boolean rwxIsOpeningFast() {
        return rwxOpeningFastNow(this.aiController);
    }

    /* JADX INFO: renamed from: d */
    public void updateZoneStrategy(float f) {
        UnitType bestBuildingToBuild;
        this.isUnderAttack = hasEnemyUnits();
        this.isContested = this.isUnderAttack;
        if (this.isUnderAttack) {
            this.lastTimeReclaimed += f;
            this.lastTimeScouted = 100.0f;
        } else {
            this.lastTimeReclaimed = 0.0f;
        }
        if (this.lastTimeReclaimed > 6000.0f) {
            this.isUnderAttack = false;
        }
        this.lastTimeAttackedByEnemy = Utility.moveTowardsZero(this.lastTimeAttackedByEnemy, f);
        this.defensiveScore = Utility.moveTowardsZero(this.defensiveScore, f);
        this.updateTimer = Utility.moveTowardsZero(this.updateTimer, f);
        this.landUnitsScore = Utility.moveTowardsZero(this.landUnitsScore, f);
        this.airUnitsScore = Utility.moveTowardsZero(this.airUnitsScore, f);
        if (this.isUnderAttack && this.airUnitsScore == 0.0f) {
            this.airUnitsScore = 100 + (this.strategyId % 15);
            if (!this.aiController.isAggressive) {
                long rwxAtkT = io.github.rwx.probe.RwxPerf.now();
                commandUnitsToAttackClosestEnemy();
                io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_ATK, rwxAtkT);
            }
        }
        if (this.defensiveScore <= 0.0f) {
            this.defensiveScore = 270 + (this.strategyId % 15);
            if (this.aiController.isInsaneDifficulty()) {
                this.defensiveScore = SlickToAndroidKeycodes.AndroidCodes.KEYCODE_BUTTON_3 + (this.strategyId % 15);
            }
            if (this.lastFoundBuildingPriority < 0.2d) {
                this.defensiveScore += 180.0f;
            }
            if (this.lastFoundBuildingPriority < 0.08d) {
                this.defensiveScore += 180.0f;
            }
            OrderableUnit rwxBuilder = null;
            { long t0 = io.github.rwx.probe.RwxPerf.now(); rwxBuilder = findAvailableBuilder(); io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_FAB, t0); }
            UnitType rwxBestB = null;
            if (rwxBuilder != null) { long t0 = io.github.rwx.probe.RwxPerf.now(); rwxBestB = getBestBuildingToBuild((BaseUnit) rwxBuilder); io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_GBB, t0); }
            if (rwxBestB != null && AiEconomy.rwxCanStart(this.aiController, rwxBestB, 1,
                    (BaseUnit) rwxBuilder,
                    GameEngine.getInstance() == null ? 0L : GameEngine.getInstance().currentTick,
                    this.lastFoundBuildingPriority)) {
                // RWX：计数改成「真的建成了才记」。以前是先把 numberOfLandUnits++ 再去建，
                // 建不出来也照样记成「盖了一座」——于是 AI 的建造统计和真实进度脱节，
                // 加上落点被拒发后不重试，就出现「只出兵不盖房」的观感。
                long tTbu = io.github.rwx.probe.RwxPerf.now();
                boolean rwxBuiltOk = tryBuildUnit(rwxBestB);
                io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_TBU, tTbu);
                if (rwxBuiltOk) {
                    // RWX：注意 numberOfLandUnits 在这里是「建造阶段推进器」而不是真实建筑数。
                    // 试过改成「只有真下发了命令才 ++」，结果 AI 卡在同一栋楼上等钱、
                    // 阶段永不推进，建筑数反而从 4 掉到 2（实测）。所以保持原语义。
                    this.numberOfLandUnits++;
                } else {
                    this.defensiveScore -= 120.0f;
                    this.numberOfAirUnits++;
                    // 记下这一型，让它在冷却期内被压低权重，下一轮换别的楼试。
                    rwxNoteBuildFail(rwxBestB);
                    // RWX 2026-12-22：开局期失败后尽快重试（见 RWX_AI_OPENING_FAST_TICKS）。
                    if (rwxIsOpeningFast()) {
                        this.defensiveScore = Math.min(this.defensiveScore, RWX_OPENING_RETRY_SCORE);
                    }
                }
            } else if (rwxIsOpeningFast()) {
                // RWX 2026-12-22：开局期任何「这一轮没动工」的结局——还没建造者（rwxBuilder==null）、
                // 建造者选不出楼（rwxBestB==null）、或经济门槛没过——都把 defensiveScore 压回短冷却。
                // 旧行为：defensiveScore 停在 ~630（270+15+180+180），每个 zone 窗口只减 25 →
                // 要等约 1260 tick（42 秒）才再试一次；实测 team7 首个建造令被拖到 tick 1305、
                // ACGN 系队伍建造者明明早就造好却要等到 1236/1248 才下第一栋楼。
                this.defensiveScore = Math.min(this.defensiveScore, RWX_OPENING_RETRY_SCORE);
            }
        }
        float fU = getNumberOfExtractors() / 3.0f;
        if (fU < 1.0f) {
            fU = 1.0f;
        }
        // RWX：生产节奏整体提速——所有积累速率翻倍，配合上限 15 与每单位扣 0.5。
        // 这条分数陆/空/海三军共用，改一处四类兵种同时受益。
        if (this.isUnderAttack) {
            this.reclaimScore = (float) (((double) this.reclaimScore) + (((double) f) * 0.03d));
        }
        // RWX：下面 10 次 rwxHasResourceBudget 等价于「单项最大资源 stock >= 门槛 - 0.5」，
        // 原来每次调用都进一次全局 SNAPSHOTS 锁 + 遍历库存，是并行 AI 下的锁竞争点；
        // 这里一次取最大值本地比较，结果逐条一致。
        double rwxMaxRes = AiEconomy.rwxMaxResource(this.aiController) + 0.5d;
        if (this.lastFoundBuildingPriority < 0.6d) {
            if (this.aiController.unitCount < 2) {
                this.reclaimScore = (float) (((double) this.reclaimScore) + (((double) f) * 1.4E-3d * ((double) fU)));
            } else if (rwxMaxRes >= 1200.0d) {
                this.reclaimScore = (float) (((double) this.reclaimScore) + (((double) f) * 2.0E-4d * ((double) fU)));
            }
            if (rwxMaxRes >= 1600.0d) {
                this.reclaimScore = (float) (((double) this.reclaimScore) + (((double) f) * 0.002d));
            }
            if (rwxMaxRes >= 2200.0d) {
                this.reclaimScore = (float) (((double) this.reclaimScore) + (((double) f) * 0.002d));
            }
            if (rwxMaxRes >= 2600.0d) {
                this.reclaimScore = (float) (((double) this.reclaimScore) + (((double) f) * 0.002d));
            }
            if (rwxMaxRes >= 8000.0d) {
                this.reclaimScore = (float) (((double) this.reclaimScore) + (((double) f) * 0.01d));
            }
            if (rwxMaxRes >= 9000.0d) {
                this.reclaimScore = (float) (((double) this.reclaimScore) + (((double) f) * 0.02d));
            }
            if (rwxMaxRes >= 10100.0d) {
                this.reclaimScore = (float) (((double) this.reclaimScore) + (((double) f) * 0.02d));
            }
            if (rwxMaxRes >= 30000.0d) {
                this.reclaimScore = (float) (((double) this.reclaimScore) + (((double) f) * 0.1d));
            }
        }
        if (rwxMaxRes >= 5000.0d) {
            this.reclaimScore = (float) (((double) this.reclaimScore) + (((double) f) * 0.002d));
        }
        // RWX：上限抬到 15 后，穷困压制也要跟着抬，否则一没钱就被压回 1.2，攒不到 15。
        if (rwxMaxRes < 800.0d && !this.isUnderAttack && this.reclaimScore > 5.0f) {
            this.reclaimScore = 5.0f;
        }
        if (this.reclaimScore > 15.0f) {
            this.reclaimScore = 15.0f;
        }
        long rwxTbT = io.github.rwx.probe.RwxPerf.now(); // RWX：aiTryB=12 连发 tryBuildCombatUnits 合计
        // RWX：出兵空转修复。原实现只有成功 buildUnit 才扣 0.5 reclaimScore；
        // 钱不够/没工厂/候选全失败时分数原封不动，12 连发每轮都从头跑完整决策
        // （countIdleCombatUnits + 多次 addRandomUnitTypesForBuild + buildUnit），
        // 是 aiTryB 峰值 232ms 的主因。这里检测"这一轮分数没被消耗"并强制扣减，
        // 让空转也能逐步降到 break 线；成功路径本就扣了，不重复扣。
        // RWX：出兵决策时间预算（毫秒）。单个 zone 的 12 连发在实测里能跑到 232ms，
        // 叠加同帧的建造决策后造成 672ms 帧尖峰。超过预算就停下来，剩余轮次本就是
        // 边际收益递减的出兵尝试，下一 tick 会继续。RWX_AI_TRYB_BUDGET_MS=0 关闭。
        final int rwxTryBudgetMs = io.github.rwx.probe.RwxFlags.getInt(
                "RWX_AI_TRYB_BUDGET_MS", 8, 0, 200);
        for (int i = 0; i < 12; i++) {
            float rwxBefore = this.reclaimScore;
            tryBuildCombatUnits();
            if (this.reclaimScore >= rwxBefore) {
                this.reclaimScore = rwxBefore - 0.5f;
            }
            if (this.reclaimScore < 3.0f
                    || (rwxTryBudgetMs > 0
                        && io.github.rwx.probe.RwxPerf.now() - rwxTbT > rwxTryBudgetMs)) {
                io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_TRYB, rwxTbT);
                return;
            }
        }
        io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_TRYB, rwxTbT);
    }

    /* JADX INFO: renamed from: a */
    public void addRandomUnitTypesForBuild(ArrayList arrayList, UnitBuildStrategy unitBuildStrategy, UnitMovementType unitMovementType, int i) {
        long rwxMixT = io.github.rwx.probe.RwxPerf.now();
        this.rallyPoints.clear();
        for (int i2 = 0; i2 < i; i2++) {
            UnitType randomUnitTypeByMovement = unitBuildStrategy.getRandomUnitTypeByMovement(unitMovementType);
            if (randomUnitTypeByMovement != null && !this.rallyPoints.contains(randomUnitTypeByMovement)) {
                this.rallyPoints.add(randomUnitTypeByMovement);
            }
        }
        arrayList.addAll(this.rallyPoints);
        io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_MIX, rwxMixT);
    }

    /* JADX INFO: renamed from: v */
    public void tryBuildCombatUnits() {
        UnitMovementType unitMovementType;
        BaseUnit closestEnemyUnit;
        long rwxIdleT = io.github.rwx.probe.RwxPerf.now();
        int iCountIdleCombatUnits = countIdleCombatUnits();
        io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_IDLE, rwxIdleT);
        int i = 12;
        int i2 = 50;
        if (this.aiController.isInsaneDifficulty()) {
            i2 = 65;
            i = 16;
        }
        boolean zA = AiEconomy.rwxHasResourceBudget(this.aiController, 25000.0d);
        ArrayList arrayList = RWX_BUILD_LIST_POOL.borrow();
        try {
        boolean zIsAttackBlockedByConditions = this.aiController.isAttackBlockedByConditions();
        boolean zShouldLaunchAttack = this.aiController.shouldLaunchAttack();
        float f = 0.4f;
        float f2 = 0.3f;
        if (!this.aiController.isReadyForAttack) {
            f = 0.1f;
            f2 = 0.5f;
        }
        if (!this.aiController.hasSufficientUnitsForAttack) {
            f = 0.2f;
            f2 = 0.1f;
        }
        float fRandomFloatInRange = Utility.randomFloatInRange(0.0f, 1.0f);
        if (fRandomFloatInRange < f) {
            unitMovementType = UnitMovementType.LAND;
        } else if (fRandomFloatInRange < f + f2) {
            unitMovementType = UnitMovementType.HOVER;
        } else {
            unitMovementType = UnitMovementType.AIR;
        }
        if ((AiEconomy.rwxHasResourceBudget(this.aiController, 1300.0d) && this.reclaimScore >= 1.0f) || (AiEconomy.rwxHasResourceBudget(this.aiController, 300.0d) && this.reclaimScore >= 3.0f)) {
            // RWX：海军单位长期不出。原条件 isPathfindingOverloaded() && buildingCount<i && 随机<35%
            // 三层门：平时（寻路不过载）根本不抽海军；抽中时也只要 2 个候选（陆/空是 4）。
            // 改为：寻路过载时维持原行为；平时也按 35% 概率抽海军、候选数提 2->4，
            // 让海军工厂造起来后真能出海军单位。开关 RWX_AI_NAVAL_POOL（-Drwx.navalPool=false 关）。
            if (RWX_AI_NAVAL_POOL) {
                // RWX 2026-12-19：原 gate 里的 buildingCount < i（i=12）是「早期（建筑少）才抽海军」，
                // 正好反了——实测一局 tick 2000 时各队 buildings 已 6~9，后期远超 12，
                // 于是海军抽签永远不执行，高价值海军「不进队列也不造」（整局 0 条海军单位 ISSUE）。
                // 改为：有海军工厂（能造海军）就抽；海图上（waterFraction>=15%）概率更高。
                // 不再用 buildingCount 设门槛。
                boolean rwxNavalGate = this.rwxHasNavalFactory()
                        && (this.aiController.isPathfindingOverloaded()
                            || Utility.getRandomInt(100) < 35
                            || io.github.rwx.ai.RwxMapTerrainStats.waterFraction() >= 0.15f);
                if (rwxNavalGate) {
                    int rwxBefore = arrayList.size();
                    addRandomUnitTypesForBuild(arrayList, this.aiController.seaUnitBuildStrategy, null, 4);
                    if (rwxNavalDebugLogs < 30 && arrayList.size() > rwxBefore) {
                        rwxDiagTickBucket();
                        rwxNavalDebugLogs++;
                        long rwxNavalTick = -1L;
                        try {
                            if (GameEngine.getInstance() != null) {
                                rwxNavalTick = GameEngine.getInstance().currentTick;
                            }
                        } catch (Throwable ignored) {
                        }
                        StringBuilder rwxDrawNames = new StringBuilder();
                        for (int di = rwxBefore; di < arrayList.size(); di++) {
                            if (rwxDrawNames.length() > 0) rwxDrawNames.append(',');
                            rwxDrawNames.append(((UnitType) arrayList.get(di)).getUnitTypeDescriptionShort());
                        }
                        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_NAVAL_DRAW team=" + this.aiController.teamId
                                + " tick=" + rwxNavalTick
                                + " draws=" + (arrayList.size() - rwxBefore)
                                + " reclaim=" + String.format("%.1f", this.reclaimScore)
                                + " water=" + Math.round(io.github.rwx.ai.RwxMapTerrainStats.waterFraction() * 100f) + "%"
                                + " units=[" + rwxDrawNames + "]");
                    }
                }
            } else if (this.aiController.isPathfindingOverloaded() && this.aiController.buildingCount < i && Utility.getRandomInt(100) < 35) {
                addRandomUnitTypesForBuild(arrayList, this.aiController.seaUnitBuildStrategy, null, 2);
            }
            if (iCountIdleCombatUnits < 3 && this.aiController.unitProductionTimer < i2) {
                if (unitMovementType == UnitMovementType.LAND) {
                    addRandomUnitTypesForBuild(arrayList, this.aiController.builderUnitBuildStrategy, null, 4);
                    if (zA) {
                    }
                } else if (unitMovementType == UnitMovementType.HOVER) {
                    addRandomUnitTypesForBuild(arrayList, this.aiController.landUnitBuildStrategy, null, 4);
                    if (zA) {
                    }
                } else {
                    addRandomUnitTypesForBuild(arrayList, this.aiController.airUnitBuildStrategy, null, 4);
                    if (zA) {
                    }
                }
            }
            if (this.reclaimScore >= 1.0f && zIsAttackBlockedByConditions && this.lastTimeAttackedByEnemy == 0.0f) {
                long rwxCntT = io.github.rwx.probe.RwxPerf.now();
                int iShouldWriteForUnitType = this.aiController.countUnitsForBuildStrategyWithFilter(this.aiController.baseDefenseUnitBuildStrategy, UnitFilterMode.include);
                int iShouldWriteForUnitType2 = iShouldWriteForUnitType + this.aiController.countUnitsForBuildStrategyWithFilter(this.aiController.scoutUnitBuildStrategy, UnitFilterMode.include);
                io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_CNT2, rwxCntT);
                int iCountUnitsInGroups = this.aiController.countUnitsInGroups();
                if ((AiEconomy.rwxHasResourceBudget(this.aiController, 1700.0d) || iCountUnitsInGroups > 10 || (this.aiController.attackCooldownTimer == 0 && iCountUnitsInGroups >= 1 && iShouldWriteForUnitType == 0)) && (iShouldWriteForUnitType2 < 3 || (iCountUnitsInGroups > 20 && iShouldWriteForUnitType2 < 5))) {
                    if (zShouldLaunchAttack && iShouldWriteForUnitType2 < 2) {
                        addRandomUnitTypesForBuild(arrayList, this.aiController.antiNukeUnitBuildStrategy, null, 2);
                    } else {
                        addRandomUnitTypesForBuild(arrayList, this.aiController.antiNukeUnitBuildStrategy, UnitMovementType.AIR, 2);
                    }
                }
            }
        }
        if (arrayList.size() == 0) {
            this.numberOfWaterUnits++;
        }
        // RWX 2026-12-20：**按等价造价升序排序**（最贵的排最后）—— 下面的 while 是倒序取
        // （remove(size-1)），所以**高价值单位先试**。原来顺序随机、倒序取：抽签抽到的
        // 鲨鱼/烈火常排前面 → 先试的是便宜单位（伊魂级/长枪级）并成功 → 高价值永远轮不到
        // （实测 tick 6382：units=[鲨鱼,出发级,伊魂级] → 实际造了伊魂级；鲨鱼抽到 11 次只造 1 次）。
        try {
            java.util.Collections.sort(arrayList, new java.util.Comparator() {
                @Override
                public int compare(Object o1, Object o2) {
                    int a = com.corrodinggames.rts.game.ai.AiEconomy.rwxCreditEquivalent((UnitType) o1, 1);
                    int b = com.corrodinggames.rts.game.ai.AiEconomy.rwxCreditEquivalent((UnitType) o2, 1);
                    return a < b ? -1 : (a > b ? 1 : 0);
                }
            });
        } catch (Throwable ignored) {
        }
        while (arrayList.size() != 0) {
            UnitType unitType = (UnitType) arrayList.remove(arrayList.size() - 1);
            BaseUnit baseUnitFindAttackDamageSource = BaseUnit.findAttackDamageSource(unitType);
            boolean z = true;
            if (this.isUnderAttack && Utility.getRandomInt(100) < 10 && (closestEnemyUnit = getClosestEnemyUnit()) != null && !this.aiController.canUnitEngageTarget(baseUnitFindAttackDamageSource, closestEnemyUnit)) {
                this.numberOfWaterUnits++;
                z = false;
            }
            if (z) {
                long rwxBdT = io.github.rwx.probe.RwxPerf.now();
                boolean rwBuilt = buildUnit(unitType, false);
                io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.AI_BLD, rwxBdT);
                rwNoteUnit(unitType.getUnitTypeDescriptionShort() + (unitType instanceof CustomUnitConfig ? "|mod|" : "|core|") + (rwBuilt ? "ok" : "fail"));
                // RWX：海军单位「抽中但 buildUnit 失败」的诊断——区分 nofactory / noafford。
                // 2026-12-19：筛选改为 WATER 移动类型（真正的海军单位），不再是 isNaval（海军工厂角色）。
                if (!rwBuilt && rwxIsNavalUnit(unitType)) {
                    rwxDiagTickBucket();
                    boolean rwxHasF = this.aiController != null && this.rwxHasNavalFactory();
                    // RWX：只有「队里有海军工厂仍失败」才占诊断额度——原先 hasNavalFactory=false 的
                    // 失败（c_amphibiousJet 等）把 20 条额度吃光，后期真正的失败一条 WHY 都打不出来。
                    if (rwxNavalFailLogs < 20 && (rwxHasF || rwxNavalFailLogs < 5)) {
                        rwxNavalFailLogs++;
                        boolean rwxAff = false;
                        try {
                            OrderableUnit rwxF = findFactoryForUnitType(unitType, true, false);
                            if (rwxF != null) {
                                AbstractUnitAction rwxA = rwxF.getUnitAction(unitType);
                                rwxAff = rwxA != null && rwxA.canAfford(rwxF, false);
                            }
                        } catch (Throwable ignored) {
                        }
                        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_NAVAL_FAIL team=" + this.aiController.teamId
                                + " tick=" + (GameEngine.getInstance() == null ? -1L : GameEngine.getInstance().currentTick)
                                + " unit=" + unitType.getUnitTypeDescriptionShort()
                                + " hasNavalFactory=" + rwxHasF
                                + " hasFactory=" + (this.aiController != null && !rwxHasF ? "?" : (findFactoryForUnitType(unitType, true, false) != null))
                                + " canAfford=" + rwxAff);
                        // RWX：hasNavalFactory=true 仍 hasFactory=false 时，逐个海军工厂看卡在哪个条件。
                        if (rwxHasF && findFactoryForUnitType(unitType, true, false) == null) {
                            StringBuilder rwxWhy = new StringBuilder();
                            try {
                                BaseUnit[] rwxAll = BaseUnit.bE.a();
                                int rwxN = Math.min(BaseUnit.bE.size(), rwxAll == null ? 0 : rwxAll.length);
                                for (int wi = 0; wi < rwxN; wi++) {
                                    BaseUnit wu = rwxAll[wi];
                                    if (wu == null || wu.isDead || !wu.isAlive()) continue;
                                    if (!RwxFactoryKind.rwxIsBuilding(wu)) continue;
                                    UnitType wt = wu.r();
                                    if (wt == null || !RwxFactoryKind.isNaval(wt)) continue;
                                    if (!(wu.team == this.aiController || (wu.team != null && wu.team.d(this.aiController)))) continue;
                                    if (rwxWhy.length() > 0) rwxWhy.append(';');
                                    rwxWhy.append(wt.getUnitTypeDescriptionShort())
                                           .append(wu.team == this.aiController ? "(own)" : "(ally)")
                                           .append(':');
                                    if (wu instanceof OrderableUnit orderableUnit) {
                                        AbstractUnitAction wa = wu.getUnitAction(unitType);
                                        boolean elig = this.aiController.isEligibleUnitForRandomSelection(wu);
                                        boolean dy = false;
                                        try {
                                            if (wu instanceof com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface factoryQueueInterface) {
                                                dy = (factoryQueueInterface).dy();
                                            }
                                        } catch (Throwable ignored) {}
                                        rwxWhy.append(wa == null ? "no-action" :
                                                (!wa.b(orderableUnit) ? "not-avail" :
                                                 (!wa.canAfford(wu, false) ? "no-afford" : "ok")))
                                              .append(" elig=").append(elig)
                                              .append(" dy=").append(dy)
                                              .append(" aiDis=").append(wa == null ? "?" : wa.isAiDisabled(orderableUnit))
                                              .append(" aiUnit=").append(wu.isAIUnit);
                                    } else {
                                        rwxWhy.append("not-orderable");
                                    }
                                }
                            } catch (Throwable ignored) {
                            }
                            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_NAVAL_FAIL_WHY unit="
                                    + unitType.getUnitTypeDescriptionShort() + " navals=[" + rwxWhy + "]");
                        }
                    }
                }
                if (rwBuilt) {
                    this.numberOfWaterUnits++;
                    this.aiController.buildPreferenceCache.invalidateUnitType(unitType);
                    this.reclaimScore -= 0.5f;
                    if (this.aiController.isNonCombatCustomUnit(baseUnitFindAttackDamageSource)) {
                        this.lastTimeAttackedByEnemy = 1000.0f;
                        this.aiController.attackCooldownTimer++;
                        return;
                    }
                    return;
                }
                this.numberOfBuildings++;
            }
        }
        } finally {
            RWX_BUILD_LIST_POOL.release(arrayList);
        }
    }

    /* JADX INFO: renamed from: a */
    public void recordBuiltFactoryUnit(OrderableUnit orderableUnit, UnitPrice unitPrice, boolean z) {
        this.lastBuiltFactoryType = orderableUnit.r();
        if (z) {
            this.lastBuiltFactoryCustomUnit = null;
            this.lastBuiltCustomUnit2 = null;
        } else {
            this.lastBuiltFactoryCustomUnit = unitPrice;
            this.lastBuiltCustomUnit2 = unitPrice.i(orderableUnit);
        }
    }
}
