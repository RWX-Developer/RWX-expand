package com.corrodinggames.rts.game.ai;

import com.corrodinggames.rts.game.PlayerTeam;
import com.corrodinggames.rts.game.units.*;
import com.corrodinggames.rts.game.units.buildings.BaseBuilding;
import com.corrodinggames.rts.game.units.custom.CustomUnitConfig;
import com.corrodinggames.rts.gameFramework.GameEngine;
import com.corrodinggames.rts.gameFramework.Serializable;
import com.corrodinggames.rts.gameFramework.Utility;
import com.corrodinggames.rts.gameFramework.network.GameInputStream;
import com.corrodinggames.rts.gameFramework.network.GameOutputStream;
import com.corrodinggames.rts.gameFramework.utility.GameViewUtils;
import io.github.rwx.ai.layout.BaseGridPlanner;
import io.github.rwx.ai.layout.BaseLayoutPlan;
import io.github.rwx.geometry.PointF;
import io.github.rwx.geometry.Rect;

import java.io.IOException;
import java.util.ArrayList;

/* JADX INFO: renamed from: com.corrodinggames.rts.game.a.o */
/* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/game/a/o.class */
public abstract class AIStrategyNode extends Serializable {

    /* JADX INFO: renamed from: Q */
    public int strategyId;

    /* JADX INFO: renamed from: R */
    protected final AIController aiController;

    /* JADX INFO: renamed from: S */
    public float posX;

    /* JADX INFO: renamed from: T */
    public float posY;

    /* JADX INFO: renamed from: U */
    public float radius;

    /* JADX INFO: renamed from: V */
    public boolean isDestroyed;

    /* JADX INFO: renamed from: W */
    static final ThreadLocal<ArrayList> tempPointList = ThreadLocal.withInitial(ArrayList::new);

    @Override // com.corrodinggames.rts.gameFramework.Serializable
    public void a(GameOutputStream gameOutputStream) throws IOException {
        gameOutputStream.writeFloat(this.posX);
        gameOutputStream.writeFloat(this.posY);
        gameOutputStream.writeFloat(this.radius);
    }

    /* JADX INFO: renamed from: a */
    public void readFromInputStream(GameInputStream gameInputStream) throws IOException {
        this.posX = gameInputStream.readFloat();
        this.posY = gameInputStream.readFloat();
        this.radius = gameInputStream.readFloat();
    }

    public AIStrategyNode(AIController aIController) {
        aIController.nextStrategyId++;
        this.strategyId = aIController.nextStrategyId;
        this.aiController = aIController;
        this.aiController.strategyNodes.add(this);
        this.aiController.activeStrategies.add(this);
    }

    public AIStrategyNode(AIController aIController, float f, float f2) {
        this(aIController);
        this.posX = f;
        this.posY = f2;
    }

    /* JADX INFO: renamed from: p */
    public void destroy() {
        this.aiController.strategyNodes.remove(this);
        this.aiController.activeStrategies.remove(this);
        this.isDestroyed = true;
    }

    /* JADX INFO: renamed from: c */
    public boolean isPointInside(float f, float f2) {
        float fDistanceSq = Utility.distanceSq(this.posX, this.posY, f, f2);
        float f3 = this.radius;
        if (fDistanceSq < f3 * f3) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: b */
    public boolean isUnitInside(BaseUnit baseUnit) {
        io.github.rwx.probe.RwxPerf.aiHit(io.github.rwx.probe.RwxPerf.HIT_DIST);
        float fDistanceSq = Utility.distanceSq(this.posX, this.posY, baseUnit.posX, baseUnit.posY);
        float f = this.radius + baseUnit.radius;
        if (fDistanceSq < f * f) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: a */
    public boolean isUnitInRange(BaseUnit baseUnit, float f) {
        float fDistanceSq = Utility.distanceSq(this.posX, this.posY, baseUnit.posX, baseUnit.posY);
        float f2 = this.radius + baseUnit.radius + f;
        if (fDistanceSq < f2 * f2) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: c */
    public float getDistanceSqToUnit(BaseUnit baseUnit) {
        return Utility.distanceSq(this.posX, this.posY, baseUnit.posX, baseUnit.posY);
    }

    /* JADX INFO: renamed from: a */
    public float getDistanceSqToZone(BaseZone baseZone) {
        return Utility.distanceSq(this.posX, this.posY, baseZone.posX, baseZone.posY);
    }

    /* JADX INFO: renamed from: d */
    public float getDistanceSqToPoint(float f, float f2) {
        return Utility.distanceSq(this.posX, this.posY, f, f2);
    }

    /* JADX INFO: renamed from: w */
    public PointF getRandomPointInside() {
        return getRandomPointInside(new PointF());
    }

    /**
     * RWX：写入调用方提供的 PointF，避免每次随机点都分配对象。
     * 调用方只读取坐标、不长期保留该对象时使用（各 AI 类持有复用的 scratch 字段）。
     */
    public PointF getRandomPointInside(PointF pointF) {
        float fRandom = (float) (Utility.random() * 360.0d);
        float fRandom2 = (float) (Utility.random() * ((double) this.radius));
        float rwxX = this.posX + (Utility.fastCos(fRandom) * fRandom2);
        float rwxY = this.posY + (Utility.fastSin(fRandom) * fRandom2);
        // RWX：zone 贴着地图边缘时，这个圆会伸出图外。目标点越界 → 引擎把它钳到边缘列 →
        // 单位一路开到地图边界停住（老师报的「寻路寻到地图边缘」）。AI 的移动目标都从这里出，
        // 所以在源头夹进图内，而不是等 Path 去钳。
        com.corrodinggames.rts.gameFramework.GameEngine rwxGe = com.corrodinggames.rts.gameFramework.GameEngine.getInstance();
        if (rwxGe != null && rwxGe.tileMap != null) {
            com.corrodinggames.rts.game.map.TileMap rwxTm = rwxGe.tileMap;
            float rwxLimX = (rwxTm.tileCountX - 1) * rwxTm.tileWorldSizeX;
            float rwxLimY = (rwxTm.tileCountY - 1) * rwxTm.tileWorldSizeY;
            if (rwxLimX > 0.0f) {
                if (rwxX < 0.0f) { rwxX = 0.0f; }
                if (rwxX > rwxLimX) { rwxX = rwxLimX; }
            }
            if (rwxLimY > 0.0f) {
                if (rwxY < 0.0f) { rwxY = 0.0f; }
                if (rwxY > rwxLimY) { rwxY = rwxLimY; }
            }
        }
        pointF.a(rwxX, rwxY);
        return pointF;
    }

    // ===== RWX AI v2：基地网格布局 =====
    /**
     * 网格布局开关（rwx-flags.txt 写 RWX_AI_GRID_PLAN=0 关掉）。默认开：
     * 先分区、再按用途在自己的区里放建筑。网格给不出落点时仍回退旧的随机搜索。
     */
    private static final boolean RWX_GRID_PLAN =
            io.github.rwx.probe.RwxFlags.isOnDefault("RWX_AI_GRID_PLAN", true);
    /** 盟友网格软占用开关（RWX_AI_ALLY_GRID=0 关掉，退回各建各的）。 */
    private static final boolean RWX_ALLY_GRID =
            io.github.rwx.probe.RwxFlags.isOnDefault("RWX_AI_ALLY_GRID", true);
    /** 布局方案多久重建一次（毫秒）。地形/敌人位置会变，太久不刷新会一直按老分区放。 */
    private static final long RWX_LAYOUT_TTL_MS =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_LAYOUT_TTL", 15000, 1000, 600000);
    /**
     * RWX：布局重建后的最小静默期（毫秒）。布局要稳定：两次重建至少间隔这么久，
     * 期间即使 TTL 到了也继续复用旧方案（位置/半径/格子尺寸变化不受此限，基地被挪走立即重建）。
     * 默认 8000（= TTL 的一半）；0 = 关闭（回到纯 TTL）。
     */
    private static final long RWX_LAYOUT_MIN_INTERVAL_MS =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_LAYOUT_MIN_INTERVAL", 8000, 0, 600000);
    /** 区块边长下限（格）。实际大小由建筑尺寸 + 建造范围 + 基地/占领区范围现算。 */
    private static final int RWX_GRID_MIN =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_GRID_MIN", 6, 4, 28);
    /** 区块边长上限（格）。 */
    private static final int RWX_GRID_MAX =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_GRID_MAX", 24, 8, 48);
    /**
     * 每座建筑最多校验几个候选（候选要过引擎校验，比较贵）。
     * 分区之后候选是按「本用途得分」排的，靠前的格子会先被占满，所以这里要留够余量，
     * 否则每次建造都在已占满的格子上空转、过早回退到旧随机搜索。
     */
    private static final int RWX_GRID_MAX_TRIES =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_GRID_TRIES", 120, 4, 512);
    /** 落点寻路审计开关（RWX_AI_PLACEMENT_AUDIT=0 关掉）。 */
    private static final boolean RWX_PLACEMENT_AUDIT =
            io.github.rwx.probe.RwxFlags.isOnDefault("RWX_AI_PLACEMENT_AUDIT", true);
    /** 主路宽度下限：再小的基地也至少留 10 格，避免大单位互卡。 */
    private static final int RWX_ROAD_MIN =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_ROAD_MIN", 10, 1, 64);
    /** 主路宽度上限：再大的基地也不留超过 25 格的空走廊。 */
    private static final int RWX_ROAD_MAX =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_ROAD_MAX", 25, 1, 64);
    /** 陆军工厂出口净空：够单位进出即可，不再拿主路宽度当出口要求。 */
    private static final int RWX_FACTORY_EXIT_GAP =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_FACTORY_EXIT_GAP", 4, 2, 25);
    /**
     * 落点审计的出口净空（格）。只要求建筑至少一边能过单位，
     * <b>不等于主路宽度</b>：主路 10..25 格是网格之间的走廊，不是每栋楼四边的空地。
     * 旧实现把两者混用，42x42 基地里 7x7 工厂周围根本留不出 10 格，
     * 于是候选全被 no-egress 拒掉，表现为「AI 不建造建筑」。
     */
    private static final int RWX_AUDIT_GAP =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_AUDIT_GAP", 3, 2, 12);
    /** 陆军工厂离山崖/大岩石的常规间距；网格伸不出去才降到下限值。 */
    private static final int RWX_FACTORY_TERRAIN_STRICT =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_FACTORY_TERRAIN_STRICT", 10, 5, 25);
    private static final int RWX_FACTORY_TERRAIN_RELAXED =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_FACTORY_TERRAIN_RELAXED", 5, 1, 25);
    /** 前方判据只取离本基地最近的敌人：全局重心会把 10p 大图的工厂误导到后方。 */
    private static final int RWX_FRONT_FOE_LIMIT =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_FRONT_FOES", 24, 4, 128);
    /**
     * 建筑型（固定）建造者专用落点开关。固定建造者不能移动，基地级网格给出的格子
     * 常常在它的建造半径之外，于是"有落点却够不着"。开这个走
     * {@link io.github.rwx.ai.layout.FixedBuilderPlanner} 的建造者级网格。
     */
    private static final boolean RWX_FIXED_BUILDER =
            io.github.rwx.probe.RwxFlags.isOnDefault("RWX_AI_FIXED_BUILDER", true);
    /**
     * 强制走固定建造者网格（默认关）。场上有移动建造者时正常情况下仍用基地网格，
     * 开这个可以单独验证「建筑型建造者」这条链（排查用）。
     */
    private static final boolean RWX_FIXED_FORCE =
            io.github.rwx.probe.RwxFlags.isOnDefault("RWX_AI_FIXED_FORCE", false);
    /** 固定建造者网格每栋楼最多校验几个候选。 */
    private static final int RWX_FIXED_TRIES =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_FIXED_TRIES", 48, 4, 256);
    /** 固定建造者网格一次最多生成几个候选（半径小时很快收敛）。 */
    private static final int RWX_FIXED_SPOTS =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_FIXED_SPOTS", 96, 8, 512);

    /**
     * 最近一次 {@link #findBuildLocation} 选中的固定建造者。
     * {@code BaseZone.tryBuildUnit} 下命令时优先用它——落点是按它的建造半径算的，
     * 换成别的建造者（尤其是够不着这个点的移动建造者）就会被引擎拒发。
     */
    protected com.corrodinggames.rts.game.units.OrderableUnit rwxFixedBuilderForLocation = null;

    // ===== RWX：开局锁定的「朝敌方向」 =====
    /**
     * 布局层（frontDepthTiles）与固定建造者网格（rwxFrontDirTiles）以前各算各的：
     * 布局用「最近 N 个敌人的重心」，固定建造者用「最近的那一个敌人」。
     * 两个方向不一致时，工厂分区和建造者网格会互相打架 —— 表现就是空军工厂被推到前线、
     * 经济区跑到背面。现在统一成同一个函数，并在开局第一次算出方向后<em>锁定</em>，
     * 避免敌人一移动布局就整体重排。
     */
    private float rwxLockDirX = 0.0f;
    private float rwxLockDirY = 0.0f;
    private boolean rwxLockDirValid = false;
    private long rwxLockDirStamp = 0L;
    /** 实时方向与锁定方向夹角超过这个度数才重锁（敌人真的换方向了）。 */
    private static final float RWX_FRONT_RELOCK_DEG =
            io.github.rwx.probe.RwxFlags.getInt("RWX_AI_FRONT_RELOCK_DEG", 75, 10, 180);
    private static final boolean RWX_FRONT_LOCK =
            io.github.rwx.probe.RwxFlags.isOnDefault("RWX_AI_FRONT_LOCK", true);
    /** 实时方向缓存的刷新间隔（毫秒）。方向不需要每 tick 重扫全场。 */
    private static final long RWX_FRONT_CACHE_MS = 1500L;
    private float rwxLiveDirX = 0.0f;
    private float rwxLiveDirY = 0.0f;
    private long rwxLiveDirStamp = -1L;
    private static int rwxFrontLogs = 0;

    /**
     * 区块尺寸现算：不再是写死的 10/14 格，而是由四件事共同决定——
     * ① 这栋楼的 footprint；② 建造者的建造范围（{@code UnitType.a()}）；
     * ③ 基地范围（本节点的 radius）；④ 占领区范围（同 AI 所有存活策略节点的最大 radius）。
     *
     * <p>目标是一排约 3 个网格、每个网格至少放得下 1 栋楼还留 2 格路。
     * 建造范围为 0（模组没配）时按不限处理，只受基地/占领区约束。
     */
    private int rwxGridCellSize(UnitType unitType, int fw, int fh, float tileW) {
        int footprint = Math.max(fw, fh);
        float baseTiles = this.radius / tileW;
        float territoryTiles = baseTiles;
        for (java.util.Iterator<AIStrategyNode> it = this.aiController.strategyNodes.iterator(); it.hasNext(); ) {
            AIStrategyNode node = it.next();
            if (node != null && !node.isDestroyed && node.radius > 0.0f) {
                territoryTiles = Math.max(territoryTiles, node.radius / tileW);
            }
        }
        int buildTiles = 0;
        try {
            buildTiles = unitType.a(null);
        } catch (RuntimeException ignored) {
            // 原型还没初始化完，按不限处理
        }
        int cell = BaseGridPlanner.cellSizeFor(footprint, footprint, buildTiles,
                baseTiles, territoryTiles, RWX_GRID_MIN, RWX_GRID_MAX);
        if (rwxCellLogs < 12) {
            rwxCellLogs++;
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_CELL unit=" + unitType.getUnitTypeDescriptionShort()
                    + " footprint=" + footprint + " buildRange=" + buildTiles
                    + " baseTiles=" + (int) baseTiles + " territoryTiles=" + (int) territoryTiles
                    + " -> cell=" + cell);
        }
        return cell;
    }

    /** 主路宽度：由基地/占领区半径决定，夹在 10..25 格。 */
    private int rwxRoadTiles(float tileW) {
        float baseTiles = this.radius / tileW;
        float territoryTiles = baseTiles;
        for (java.util.Iterator<AIStrategyNode> it = this.aiController.strategyNodes.iterator(); it.hasNext(); ) {
            AIStrategyNode node = it.next();
            if (node != null && !node.isDestroyed && node.radius > 0.0f) {
                territoryTiles = Math.max(territoryTiles, node.radius / tileW);
            }
        }
        return BaseGridPlanner.roadTilesFor(baseTiles, territoryTiles, RWX_ROAD_MIN, RWX_ROAD_MAX);
    }

    private static int rwxCellLogs = 0;
    private static int rwxAlignLogs = 0;
    private static int rwxBufferLogs = 0;

    /**
     * RWX AI v2：用网格布局给建筑找落点。
     *
     * <p>流程 = 网格划分 → <b>容量分析</b>（放不下的格子直接跳） → 分区打分 →
     * <b>边缘货架序</b>（从格子边缘往里按行排） → 引擎校验（可建 + 与基地同连通组）。
     *
     * <p>返回 null 表示这块区域放不下，调用方回退到旧的随机搜索。
     */
    private PointF rwxGridPlanBuildLocation(UnitType unitType) {
        GameEngine rwxGe = GameEngine.getInstance();
        if (rwxGe == null || rwxGe.tileMap == null || rwxGe.pathfindingEngine == null) {
            return null;
        }
        com.corrodinggames.rts.game.map.TileMap rwxTm = rwxGe.tileMap;
        float rwxTileW = rwxTm.tileWorldSizeX;
        float rwxTileH = rwxTm.tileWorldSizeY;
        if (rwxTileW <= 0.0f || rwxTileH <= 0.0f) {
            return null;
        }
        // footprint（格）：用原型建筑的占位矩形推，推不出来按 2x2
        int rwxFw = 2;
        int rwxFh = 2;
        BaseUnit rwxProto = BaseUnit.getPrototypeForUnitType(unitType);
        if (rwxProto != null) {
            Rect rwxRect = rwxProto.cd();
            if (rwxRect != null) {
                rwxFw = Math.max(1, rwxRect.c - rwxRect.a + 1);
                rwxFh = Math.max(1, rwxRect.d - rwxRect.b + 1);
            }
        }
        int rwxCellSize = rwxGridCellSize(unitType, rwxFw, rwxFh, rwxTileW);
        // cellSizeFor 看的是"占领区半径"，大图里会算出 21 格这样的巨网格：
        // 42x42 的基地只剩 4 格，陆军工厂只有 1 个候选区，方向一偏就落到后方。
        // 按本次实际基地矩形再压一道，保证横向至少约 3 个网格。
        int rwxHalfCell = (int) (this.radius / rwxTileW);
        if (rwxHalfCell < 6) rwxHalfCell = 6;
        if (rwxHalfCell > 28) rwxHalfCell = 28;
        // 至少沿直径切 4 格，42 格基地得到 cell<=10（约 4x4=16 个网格），
        // 不再出现 21 格巨网格 / 4 个网格 / 生产区只有 1 格的情况。
        int rwxCellCap = Math.max(Math.max(rwxFw, rwxFh) + 2, (rwxHalfCell * 2) / 4);
        if (rwxCellSize > rwxCellCap) {
            rwxCellSize = rwxCellCap;
        }
        if (rwxFw > rwxCellSize || rwxFh > rwxCellSize) {
            return null;
        }
        // RWX：先分区、后建造。方案按基地缓存（基地没挪 / 地形没大变 / 没超时就复用），
        // 建筑只在自己用途的网格里找位置，不再每次重算、各类建筑互相插队。
        BaseLayoutPlan rwxPlan = rwxLayoutPlan(rwxCellSize);
        if (rwxPlan == null) {
            return null;
        }
        // 主路宽度：10..25 格，既决定建筑之间的行距，也决定出口净空。
        int rwxRoad = rwxRoadTiles(rwxTileW);
        // 同类建筑才在同一区块里挨个成排；别的类型占着的区块排到最后
        java.util.List<BaseGridPlanner.Candidate> rwxCands =
                rwxPlan.planForTyped(rwxRoleOf(unitType), String.valueOf(unitType), rwxFw, rwxFh, rwxRoad);
        // 网格与盟友相交时，先在盟友已经占的同一行左右并排补位，
        // 而不是各占一行交错成锯齿 —— 两家 AI 的建筑会连成整齐的一排。
        if (RWX_ALLY_GRID) {
            java.util.List<BaseGridPlanner.Candidate> rwxAligned =
                    rwxPlan.planSideBySideWith(rwxAllyPlacements(), rwxFw, rwxFh, rwxRoad);
            if (!rwxAligned.isEmpty()) {
                if (rwxAlignLogs < 24) {
                    rwxAlignLogs++;
                    io.github.rwx.probe.RwxFullProbe.out("RWX_AI_ALLY_ALIGN unit="
                            + unitType.getUnitTypeDescriptionShort()
                            + " slots=" + rwxAligned.size() + " first=" + rwxAligned.get(0).tileX
                            + "," + rwxAligned.get(0).tileY);
                }
                rwxCands = rwxMergeCandidates(rwxAligned, rwxCands);
            }
        }
        if (rwxCands.isEmpty()) {
            return null;
        }
        rwxGridAuditRejected = false;
        // 区块动工前的寻路审查范围，与 rwxLayoutPlan() 用的基地矩形保持一致
        final com.corrodinggames.rts.gameFramework.path.PathEngine rwxPe = rwxGe.pathfindingEngine;
        io.github.rwx.ai.layout.PlacementSolver.TileGrid rwxGrid = null;
        int rwxAx = 0;
        int rwxAy = 0;
        int rwxAw = 0;
        int rwxAh = 0;
        if (RWX_PLACEMENT_AUDIT) {
            int rwxHalfA = (int) (this.radius / rwxTileW);
            if (rwxHalfA < 6) rwxHalfA = 6;
            if (rwxHalfA > 28) rwxHalfA = 28;
            rwxAx = (int) (this.posX / rwxTileW) - rwxHalfA;
            rwxAy = (int) (this.posY / rwxTileH) - rwxHalfA;
            rwxAw = rwxHalfA * 2;
            rwxAh = rwxHalfA * 2;
            rwxGrid = new io.github.rwx.ai.layout.PlacementSolver.TileGrid() {
                @Override
                public boolean isBlocked(int tileX, int tileY) {
                    return rwxPe.isTileBlockedForMovement(UnitMovementType.LAND, tileX, tileY);
                }
            };
        }
        int rwxCenterTileX = (int) (this.posX / rwxTileW);
        int rwxCenterTileY = (int) (this.posY / rwxTileH);
        // 审计只要求"能过单位"的出口净空；主路宽度 rwxRoad 只用于网格行距，
        // 不能再当 minGap，否则大基地里没有任何一格能通过审计。
        int rwxGap = rwxRoleOf(unitType) == BaseGridPlanner.ROLE_PRODUCTION
                ? Math.max(RWX_AUDIT_GAP, RWX_FACTORY_EXIT_GAP) : RWX_AUDIT_GAP;
        short rwxG0 = GameViewUtils.b(this.posX, this.posY, UnitMovementType.LAND);
        final boolean rwxFactory = rwxRoleOf(unitType) == BaseGridPlanner.ROLE_PRODUCTION;
        final io.github.rwx.ai.layout.PlacementSolver.TileGrid rwxTerrainGrid =
                new io.github.rwx.ai.layout.PlacementSolver.TileGrid() {
                    @Override
                    public boolean isBlocked(int tileX, int tileY) {
                        return rwxPe.isTileHardTerrain(UnitMovementType.LAND, tileX, tileY);
                    }
                };
        // 先做一次与工厂缓冲无关的引擎校验 + 寻路审计，结果缓存下来；
        // 陆军工厂再按 10 格 / 5 格两档只跑便宜的地形净距检查。
        java.util.List<BaseGridPlanner.Candidate> rwxValid =
                new java.util.ArrayList<BaseGridPlanner.Candidate>();
        int rwxTries = 0;
        boolean rwxAuditBudgetHit = false;
        for (BaseGridPlanner.Candidate rwxCand : rwxCands) {
            if (rwxTries++ >= RWX_GRID_MAX_TRIES) {
                break;
            }
            float rwxWx = (rwxCand.tileX + (rwxFw * 0.5f)) * rwxTileW;
            float rwxWy = (rwxCand.tileY + (rwxFh * 0.5f)) * rwxTileH;
            if (!BaseBuilding.canBuildingBePlacedAt(unitType, rwxWx, rwxWy, this.aiController)) {
                continue;
            }
            // 连通组必须与基地一致 —— 就地消灭"盖到水对面"
            short rwxG1 = GameViewUtils.b(rwxWx, rwxWy, UnitMovementType.LAND);
            if (rwxG0 >= 0 && rwxG1 >= 0 && rwxG0 != rwxG1) {
                continue;
            }
            if (rwxGrid != null) {
                if (RWX_AUDIT_PER_TICK > 0) {
                    long rwxATick = ge0Tick();
                    if (rwxATick != 0L) {
                        if (rwxATick != rwxAuditTick) {
                            rwxAuditTick = rwxATick;
                            rwxAuditUsed = 0;
                        }
                        if (rwxAuditUsed >= RWX_AUDIT_PER_TICK) {
                            rwxAuditBudgetRejects++;
                            rwxAuditBudgetHit = true;
                            break;
                        }
                        rwxAuditUsed++;
                    }
                }
                io.github.rwx.ai.layout.PlacementSolver.Result rwxAudit =
                        io.github.rwx.ai.layout.PlacementSolver.audit(rwxGrid, rwxTerrainGrid,
                                rwxAx, rwxAy, rwxAw, rwxAh,
                                rwxCand.tileX, rwxCand.tileY, rwxFw, rwxFh,
                                rwxCenterTileX, rwxCenterTileY, rwxGap);
                if (!rwxAudit.ok) {
                    rwxLogPlacementReject(rwxCand, unitType, rwxAudit);
                    continue;
                }
            }
            rwxValid.add(rwxCand);
        }
        if (rwxAuditBudgetHit && rwxValid.isEmpty()) {
            // 预算用尽不是「这块地方放不下」：别打 no-location-audit-rejected，也别进冷却。
            return null;
        }
        if (rwxValid.isEmpty()) {
            rwxGridAuditRejected = true;
            return null;
        }
        int rwxPasses = rwxFactory ? 2 : 1;
        int rwxRelaxed = Math.min(RWX_FACTORY_TERRAIN_RELAXED, RWX_FACTORY_TERRAIN_STRICT);
        for (int rwxPass = 0; rwxPass < rwxPasses; rwxPass++) {
            int rwxNeed = rwxFactory ? (rwxPass == 0 ? RWX_FACTORY_TERRAIN_STRICT : rwxRelaxed) : 0;
            for (BaseGridPlanner.Candidate rwxCand : rwxValid) {
                if (rwxFactory) {
                    // 缓冲要按「基地范围」量，而不是被单个 cell 边界截断：
                    // 10x10 的 cell 里放 7x7 工厂，四边最多只剩 1 格，永远达不到 10 格。
                    int rwxPad = RWX_FACTORY_TERRAIN_STRICT + 2;
                    int rwxTx0 = Math.min(rwxAx, rwxCand.tileX - rwxPad);
                    int rwxTy0 = Math.min(rwxAy, rwxCand.tileY - rwxPad);
                    int rwxTx1 = Math.max(rwxAx + rwxAw, rwxCand.tileX + rwxFw + rwxPad);
                    int rwxTy1 = Math.max(rwxAy + rwxAh, rwxCand.tileY + rwxFh + rwxPad);
                    int rwxClearance = io.github.rwx.ai.layout.PlacementSolver
                            .terrainClearance(rwxTerrainGrid, rwxTx0, rwxTy0,
                                    rwxTx1 - rwxTx0, rwxTy1 - rwxTy0,
                                    rwxCand.tileX, rwxCand.tileY, rwxFw, rwxFh);
                    if (rwxClearance < rwxNeed) {
                        if (rwxPass == rwxPasses - 1) {
                            rwxGridAuditRejected = true;
                        }
                        continue;
                    }
                    if (rwxPass == 1 && rwxBufferLogs < 24) {
                        rwxBufferLogs++;
                        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_FACTORY_BUFFER relaxed at "
                                + rwxCand.tileX + "," + rwxCand.tileY + " clearance=" + rwxClearance
                                + " < " + RWX_FACTORY_TERRAIN_STRICT);
                    }
                }
                // 同类建筑认领这个区块，后续同类继续在这里接着排；
                // 同时记下 footprint，盟友网格相交时才能在同一行旁边补位。
                rwxPlan.commitCellType(rwxCand, String.valueOf(unitType), rwxFw, rwxFh);
                PointF rwxOut = new PointF();
                rwxOut.a((rwxCand.tileX + (rwxFw * 0.5f)) * rwxTileW,
                        (rwxCand.tileY + (rwxFh * 0.5f)) * rwxTileH);
                return rwxOut;
            }
        }
        return null;
    }

    /** 本轮网格方案的落点全被寻路审查拒掉：按用户要求直接取消建造，不再退回随机撒点。 */
    private boolean rwxGridAuditRejected = false;

    /** 建造诊断用：上一轮网格落点是否因寻路审计而被全部拒绝。 */
    public boolean rwxLastGridAuditRejected() {
        return this.rwxGridAuditRejected;
    }

    /**
     * 旧随机搜索的落点也要过一遍同样的审查，否则网格路径被审计拒光后，
     * 回退路径会把封路 / 堵出口的建筑照原样盖下去。
     */
    private boolean rwxAuditCursorPlacement(UnitType unitType) {
        GameEngine ge = GameEngine.getInstance();
        if (ge == null || ge.tileMap == null) {
            return true;
        }
        return rwxAuditPlacementAt(unitType, ge.tileMap.cursorTileX, ge.tileMap.cursorTileY, null);
    }

    /**
     * 对外暴露的落点审计：兜底落点（建造者旁边）也必须过这一关，
     * 否则前面审得再严，最后还是可能被兜底路径塞一栋堵路口的楼。
     *
     * @param fw,fh 传 null 时按原型 footprint 自动推算
     */
    public boolean rwxAuditPlacementAt(UnitType unitType, int tileX, int tileY, int[] fwFh) {
        return rwxAuditPlacementAt(unitType, tileX, tileY, fwFh, UnitMovementType.LAND);
    }

    /**
     * RWX：每 tick 全局审计预算（按实际执行 PlacementSolver.audit 的次数计）。
     * 实测 gid=1859134941（4514 对象）每 2–10 tick 一次 50–95ms 尖峰，`aiLoc` 26ms / `aiTBU` 29ms：
     * 网格路径每栋楼最多 120 候选、固定建造者 48、兜底 64，全部要跑一次 audit（128×128 网格双 flood）。
     * 多个基地同帧并发时成本叠加。预算用尽后本 tick 的后续审计直接返回 false（视作「被拒」），
     * 不堵死模拟，下一 tick 重新有预算——结果只是把建造决策推迟几 tick。
     * 0 = 关闭。`-Drwx.auditPerTick=…`。
     */
    private static final int RWX_AUDIT_PER_TICK = io.github.rwx.probe.RwxFlags.getInt(
            "RWX_AUDIT_PER_TICK", "rwx.auditPerTick", 8, 0, 4096);
    private static long rwxAuditTick = -1L;
    private static int rwxAuditUsed = 0;
    /**
     * RWX 2026-12-21：海军工厂落点搜索（rwxFindNavalBuildLocation）单次就要审多个候选，
     * 每 tick 8 次的预算会在第一圈就耗尽，导致后续候选全部被「预算拒绝」，
     * 日志里表现为 9×13 的 MC 船厂永远 no-location。搜索期间单独限额（见 rwxNavalAuditLeft），
     * 不占用/不消耗全局每 tick 预算。
     */
    private static boolean rwxAuditInNavalSearch = false;
    private static int rwxNavalAuditLeft = 0;
    /** RWX：审计预算用尽导致的拒绝次数（诊断）。 */
    public static long rwxAuditBudgetRejects = 0L;

    private static long rwxAuditNowTick = -1L;
    private static long rwxAuditNowWall = -1L;

    /** 当前 tick（每 tick 只取一次，避免每个候选都读 GameEngine）。 */
    private static long ge0Tick() {
        GameEngine ge = GameEngine.getInstance();
        if (ge == null) {
            return 0L;
        }
        return ge.currentTick;
    }

    /** 同上，但指定通行图（水面工厂要用 WATER 图，不能用陆地）。 */
    public boolean rwxAuditPlacementAt(UnitType unitType, int tileX, int tileY, int[] fwFh,
                                       UnitMovementType movement) {
        return rwxAuditPlacementAt(unitType, tileX, tileY, fwFh, movement, -1, -1);
    }

    /**
     * 同上，但指定审计窗口/BFS 起点所在格（负值 = 沿用基地中心）。
     * 固定建造者的海军网格可能离基地中心很远，窗口/起点必须围绕建造者展开，
     * 否则水面图里的 BFS 会从基地中心（陆地上）起步、被 nearestFree 挪到窗口边缘的
     * 另一片水域，连通性审计误判。
     */
    public boolean rwxAuditPlacementAt(UnitType unitType, int tileX, int tileY, int[] fwFh,
                                       UnitMovementType movement, int centerTileX, int centerTileY) {
        if (!RWX_PLACEMENT_AUDIT || unitType == UnitTypeEnum.seaFactory) {
            return true;
        }
        if (rwxAuditInNavalSearch) {
            if (rwxNavalAuditLeft <= 0) {
                rwxAuditBudgetRejects++;
                return false;
            }
            rwxNavalAuditLeft--;
        } else if (RWX_AUDIT_PER_TICK > 0) {
            long rwxATick = ge0Tick();
            if (rwxATick != 0L) {
                if (rwxATick != rwxAuditTick) {
                    rwxAuditTick = rwxATick;
                    rwxAuditUsed = 0;
                }
                if (rwxAuditUsed >= RWX_AUDIT_PER_TICK) {
                    rwxAuditBudgetRejects++;
                    return false;
                }
            }
        }
        GameEngine ge = GameEngine.getInstance();
        if (ge == null || ge.tileMap == null || ge.pathfindingEngine == null) {
            return true;
        }
        com.corrodinggames.rts.game.map.TileMap tm = ge.tileMap;
        float tw = tm.tileWorldSizeX;
        float th = tm.tileWorldSizeY;
        if (tw <= 0.0f || th <= 0.0f) {
            return true;
        }
        int fw = 2;
        int fh = 2;
        if (fwFh != null && fwFh.length >= 2) {
            fw = fwFh[0];
            fh = fwFh[1];
        } else {
            BaseUnit proto = BaseUnit.getPrototypeForUnitType(unitType);
            if (proto != null) {
                Rect rect = proto.cd();
                if (rect != null) {
                    fw = Math.max(1, rect.c - rect.a + 1);
                    fh = Math.max(1, rect.d - rect.b + 1);
                }
            }
        }
        int rwxCenterTileX = centerTileX;
        int rwxCenterTileY = centerTileY;
        if (rwxCenterTileX < 0 || rwxCenterTileY < 0) {
            rwxCenterTileX = (int) (this.posX / tw);
            rwxCenterTileY = (int) (this.posY / th);
        }
        int half = (int) (this.radius / tw);
        if (half < 6) half = 6;
        if (half > 28) half = 28;
        final int ax = rwxCenterTileX - half;
        final int ay = rwxCenterTileY - half;
        final int aw = half * 2;
        final int ah = half * 2;
        final com.corrodinggames.rts.gameFramework.path.PathEngine pe = ge.pathfindingEngine;
        // RWX：审计要逐格问几千次通行性，先解析出该移动类型的代价图，避免每次查表都线性扫 v[]。
        final com.corrodinggames.rts.gameFramework.pathfinding.PathCostMap rwxCostMap = pe.a(movement);
        io.github.rwx.ai.layout.PlacementSolver.TileGrid grid =
                new io.github.rwx.ai.layout.PlacementSolver.TileGrid() {
                    @Override
                    public boolean isBlocked(int tileX1, int tileY1) {
                        if (rwxCostMap != null) {
                            return pe.a(rwxCostMap, tileX1, tileY1);
                        }
                        return pe.isTileBlockedForMovement(movement, tileX1, tileY1);
                    }
                };
        int rwxGap = rwxRoleOf(unitType) == BaseGridPlanner.ROLE_PRODUCTION
                ? Math.max(RWX_AUDIT_GAP, RWX_FACTORY_EXIT_GAP) : RWX_AUDIT_GAP;
        if (RWX_AUDIT_PER_TICK > 0) {
            rwxAuditUsed++;
        }
        io.github.rwx.ai.layout.PlacementSolver.TileGrid rwxFallbackTerrain =
                new io.github.rwx.ai.layout.PlacementSolver.TileGrid() {
                    @Override
                    public boolean isBlocked(int tileX1, int tileY1) {
                        return pe.isTileHardTerrain(movement, tileX1, tileY1);
                    }
                };
        io.github.rwx.ai.layout.PlacementSolver.Result r =
                io.github.rwx.ai.layout.PlacementSolver.audit(grid, rwxFallbackTerrain, ax, ay, aw, ah,
                        tileX, tileY, fw, fh,
                        rwxCenterTileX, rwxCenterTileY, rwxGap);
        if (!r.ok) {
            rwxLogPlacementReject(new BaseGridPlanner.Candidate(tileX, tileY, -1, -1), unitType, r);
            return false;
        }
        // 兜底落点同样是陆军工厂时，至少保留 5 格硬地形缓冲（网格路径已先试过 10 格）。
        if (rwxRoleOf(unitType) == BaseGridPlanner.ROLE_PRODUCTION
                && movement == UnitMovementType.LAND) {
            io.github.rwx.ai.layout.PlacementSolver.TileGrid terrainGrid =
                    new io.github.rwx.ai.layout.PlacementSolver.TileGrid() {
                        @Override
                        public boolean isBlocked(int tx, int ty) {
                            return pe.isTileHardTerrain(UnitMovementType.LAND, tx, ty);
                        }
                    };
            // 兜底落点可能在基地矩形外，缓冲测量窗口必须能包住 footprint，
            // 否则 terrainClearance 直接返回 -1，所有兜底候选都会被判死。
            int pad = RWX_FACTORY_TERRAIN_STRICT + 2;
            int tx0 = Math.min(ax, tileX - pad);
            int ty0 = Math.min(ay, tileY - pad);
            int tx1 = Math.max(ax + aw, tileX + fw + pad);
            int ty1 = Math.max(ay + ah, tileY + fh + pad);
            int clear = io.github.rwx.ai.layout.PlacementSolver.terrainClearance(
                    terrainGrid, tx0, ty0, tx1 - tx0, ty1 - ty0, tileX, tileY, fw, fh);
            if (clear < Math.min(RWX_FACTORY_TERRAIN_RELAXED, RWX_FACTORY_TERRAIN_STRICT)) {
                if (rwxBufferLogs < 24) {
                    rwxBufferLogs++;
                    io.github.rwx.probe.RwxFullProbe.out("RWX_AI_FACTORY_BUFFER reject fallback at "
                            + tileX + "," + tileY + " clearance=" + clear);
                }
                return false;
            }
        }
        return true;
    }

    private static int rwxPlacementLogs = 0;

    private static void rwxLogPlacementReject(BaseGridPlanner.Candidate candidate, UnitType unitType,
                                              io.github.rwx.ai.layout.PlacementSolver.Result result) {
        if (rwxPlacementLogs >= 24) {
            return;
        }
        rwxPlacementLogs++;
        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_PLACEMENT reject " + result.reason + " at " + candidate.tileX + ","
                + candidate.tileY + " unit="
                + (unitType == null ? "null" : unitType.getUnitTypeDescriptionShort()) + " " + result);
    }

    /** 建筑用途分类：看它实际能生产/刷出什么单位，不看名字。 */
    private static int rwxRoleOf(UnitType unitType) {
        return RwxFactoryKind.roleOf(unitType);
    }

    // ===== RWX AI v2：分区方案缓存 =====

    /** 一个基地的分区方案 + 重建判据。 */
    private static final class RwxLayoutCache {
        BaseLayoutPlan plan;
        float posX;
        float posY;
        float radius;
        int cellSize;
        long stamp;
        int unitCount;
        int buildingVersion;
        int teamBuildingVersion;
    }

    private static final java.util.WeakHashMap<AIStrategyNode, RwxLayoutCache> RWX_LAYOUTS =
            new java.util.WeakHashMap<AIStrategyNode, RwxLayoutCache>();
    private static int rwxLayoutLogs = 0;

    /** 模组子类清单变化时清空全部分区缓存，下一次建造请求按新面积重新分网格。 */
    public static void rwxInvalidateLayoutCache() {
        synchronized (RWX_LAYOUTS) {
            RWX_LAYOUTS.clear();
        }
    }

    /** 同队（含同一 AI 的其它基地）才算盟友网格，敌方分区与我们无关。 */
    private boolean rwxIsFriendlyTeam(PlayerTeam team) {
        if (team == null) {
            return false;
        }
        if (team == this.aiController) {
            return true;
        }
        return team.d(this.aiController);
    }

    /**
     * 盟友网格软占用强度：扫所有同队基地已经缓存的分区方案，取最大值。
     *
     * <p>强度 2 = 盟友那块地已经有同类建筑成排；1 = 只钉了用途；0.25 = 空网格。
     * 本基地自己的旧方案要跳过，否则每一次重建都会把旧计划当成"盟友"把自己挤走。
     */
    private float rwxAllyPlanPenaltyAt(int tileX, int tileY) {
        float worst = 0.0f;
        synchronized (RWX_LAYOUTS) {
            for (java.util.Map.Entry<AIStrategyNode, RwxLayoutCache> e : RWX_LAYOUTS.entrySet()) {
                AIStrategyNode other = e.getKey();
                RwxLayoutCache cache = e.getValue();
                if (other == null || other == this || other.isDestroyed
                        || cache == null || cache.plan == null) {
                    continue;
                }
                if (!rwxIsFriendlyTeam(other.aiController)) {
                    continue;
                }
                float p = cache.plan.claimPenaltyAt(tileX, tileY);
                if (p > worst) {
                    worst = p;
                }
            }
        }
        return worst;
    }

    /**
     * 分区打分用的盟友占用：网格方案 + 盟友已建/在建建筑的footprint（外扩 1 格）。
     * 建筑的物理占位本来就会被引擎拦住，这里额外留出 1 格缓冲，
     * 避免我们自己的建筑贴着盟友墙根排、把盟友单位出口堵成单格缝。
     */
    /** 盟友网格在该格钉的用途，用来判断"同类共带"还是"抢地"。 */
    private int rwxAllyRoleAt(int tileX, int tileY) {
        synchronized (RWX_LAYOUTS) {
            for (java.util.Map.Entry<AIStrategyNode, RwxLayoutCache> e : RWX_LAYOUTS.entrySet()) {
                AIStrategyNode other = e.getKey();
                RwxLayoutCache cache = e.getValue();
                if (other == null || other == this || other.isDestroyed
                        || cache == null || cache.plan == null) {
                    continue;
                }
                if (!rwxIsFriendlyTeam(other.aiController)) {
                    continue;
                }
                int role = cache.plan.roleAt(tileX, tileY);
                if (role >= BaseLayoutPlan.ROLE_ANY) {
                    return role;
                }
            }
        }
        return -2; // 没有盟友方案覆盖这里
    }

    /** 同队其它基地已经认领的落点：用来在网格相交时并排补位。 */
    private java.util.List<BaseLayoutPlan.Placement> rwxAllyPlacements() {
        java.util.List<BaseLayoutPlan.Placement> out = new java.util.ArrayList<BaseLayoutPlan.Placement>();
        synchronized (RWX_LAYOUTS) {
            for (java.util.Map.Entry<AIStrategyNode, RwxLayoutCache> e : RWX_LAYOUTS.entrySet()) {
                AIStrategyNode other = e.getKey();
                RwxLayoutCache cache = e.getValue();
                if (other == null || other == this || other.isDestroyed
                        || cache == null || cache.plan == null) {
                    continue;
                }
                if (!rwxIsFriendlyTeam(other.aiController)) {
                    continue;
                }
                out.addAll(cache.plan.placements());
            }
        }
        return out;
    }

    /** 并排补位候选优先，重复落点只留一次。 */
    private static java.util.List<BaseGridPlanner.Candidate> rwxMergeCandidates(
            java.util.List<BaseGridPlanner.Candidate> aligned,
            java.util.List<BaseGridPlanner.Candidate> normal) {
        java.util.List<BaseGridPlanner.Candidate> out = new java.util.ArrayList<BaseGridPlanner.Candidate>();
        java.util.HashSet<Long> seen = new java.util.HashSet<Long>();
        java.util.List<java.util.List<BaseGridPlanner.Candidate>> groups =
                new java.util.ArrayList<java.util.List<BaseGridPlanner.Candidate>>(2);
        groups.add(aligned);
        groups.add(normal);
        for (java.util.List<BaseGridPlanner.Candidate> group : groups) {
            if (group == null) {
                continue;
            }
            for (BaseGridPlanner.Candidate c : group) {
                long key = (((long) c.tileX) << 32) | (c.tileY & 0xffffffffL);
                if (seen.add(key)) {
                    out.add(c);
                }
            }
        }
        return out;
    }

    private float rwxAllyPenaltyAt(int tileX, int tileY,
                                   float[] allyX, float[] allyY, float[] allyHalf, int allyCount) {
        if (!RWX_ALLY_GRID) {
            return 0.0f;
        }
        float worst = rwxAllyPlanPenaltyAt(tileX, tileY);
        if (allyX != null) {
            for (int i = 0; i < allyCount; i++) {
                float dx = Math.abs(tileX - allyX[i]);
                float dy = Math.abs(tileY - allyY[i]);
                if (dx > allyHalf[i] + 1.0f || dy > allyHalf[i] + 1.0f) {
                    continue;
                }
                float p = (dx <= allyHalf[i] && dy <= allyHalf[i]) ? 2.0f : 1.0f;
                if (p > worst) {
                    worst = p;
                }
            }
        }
        return worst;
    }

    /**
     * 取这个基地的分区方案，必要时重建。
     *
     * <p>重建判据：第一次、基地挪了 3 格以上、半径变了 15% 以上、或者超过
     * {@link #RWX_LAYOUT_TTL_MS} 没刷新（地形被拆、敌人位置变了）。
     */
    /** 本队建筑结构版本：只统计本队建筑增删，敌方混战不再让我方布局缓存失效。 */
    private int rwxTeamBuildingVersion() {
        if (this.aiController == null || this.aiController.teamStatistics == null) {
            return BaseUnit.rwxBuildingVersion;
        }
        return this.aiController.teamStatistics.rwxBuildingVersion;
    }

    private BaseLayoutPlan rwxLayoutPlan(int cellSize) {
        GameEngine rwxGe = GameEngine.getInstance();
        if (rwxGe == null || rwxGe.tileMap == null || rwxGe.pathfindingEngine == null) {
            return null;
        }
        final com.corrodinggames.rts.game.map.TileMap rwxTm = rwxGe.tileMap;
        final float rwxTileW = rwxTm.tileWorldSizeX;
        final float rwxTileH = rwxTm.tileWorldSizeY;
        if (rwxTileW <= 0.0f || rwxTileH <= 0.0f) {
            return null;
        }
        long rwxNow = rwxGe.gameTimeMillis;
        RwxLayoutCache rwxCache;
        synchronized (RWX_LAYOUTS) {
            rwxCache = RWX_LAYOUTS.get(this);
        }
        long rwxAge = rwxCache == null ? -1L : rwxNow - rwxCache.stamp;
        // RWX：布局稳定化。旧判据把「本队建筑版本变化」也算失效：
        // 后期 AI 每建/毁一栋楼就让该队所有基地的布局缓存同时失效，下一次 findBuildLocation
        // 重建方案（扫全场 4681 单位 + BaseLayoutPlan.build），实测 aiLoc 单次 50–53ms。
        // 布局只该关心宏观状态（基地位置/半径/格子尺寸/敌人方位），个别己方建筑增删
        // 对分区打分影响很小，不值得整体重算。现在：建筑版本只作为「布局是否还在用」
        // 的弱信号——不再触发重建；位置/半径/格子尺寸变化仍立即重建（基地被挪了），
        // TTL 兜底重算，并加最小重建间隔（RWX_LAYOUT_MIN_INTERVAL_MS）防止短时间反复重建。
        boolean rwxPosChanged = rwxCache != null && rwxCache.plan != null
                && (Math.abs(rwxCache.posX - this.posX) > rwxTileW * 3.0f
                || Math.abs(rwxCache.posY - this.posY) > rwxTileH * 3.0f
                || Math.abs(rwxCache.radius - this.radius) > Math.max(rwxTileW *2.0f, this.radius * 0.15f)
                || rwxCache.cellSize != cellSize);
        boolean rwxExpired = rwxAge < 0L || rwxAge > RWX_LAYOUT_TTL_MS;
        // 过期了也先看最小间隔：TTL 小于 MIN 时防止反复重建（MIN 默认 8000 < TTL 15000，不影响正常 TTL 刷新）。
        boolean rwxMinIntervalOk = rwxAge < RWX_LAYOUT_MIN_INTERVAL_MS;
        if (rwxCache != null && rwxCache.plan != null && !rwxPosChanged
                && (!rwxExpired || rwxMinIntervalOk)) {
            return rwxCache.plan;
        }
        int rwxHalf = (int) (this.radius / rwxTileW);
        if (rwxHalf < 6) {
            rwxHalf = 6;
        }
        if (rwxHalf > 28) {
            rwxHalf = 28;
        }
        final int rwxX0 = (int) (this.posX / rwxTileW) - rwxHalf;
        final int rwxY0 = (int) (this.posY / rwxTileH) - rwxHalf;
        // 资源点 / 敌方单位位置快照：重建一次扫一遍全场，比按格逐个查空间索引便宜
        final float[] rwxRes = new float[512];
        final float[] rwxFoe = new float[512];
        // x,y,到基地的平方距离：先收齐，再只留最近的若干敌人做前方判据。
        final float[] rwxFoeAll = new float[256 * 3];
        final float[] rwxAllyX = new float[256];
        final float[] rwxAllyY = new float[256];
        final float[] rwxAllyHalf = new float[256];
        int rwxResCount = 0;
        int rwxFoeCount = 0;
        int rwxAllyCount = 0;
        BaseUnit[] rwxAll = BaseUnit.bE.a();
        int rwxAllSize = BaseUnit.bE.size();
        for (int rwxI = 0; rwxI < rwxAllSize; rwxI++) {
            BaseUnit rwxU = rwxAll[rwxI];
            if (rwxU == null || rwxU.isDead) {
                continue;
            }
            if (rwxU.getResourceRate() > 0.0f) {
                if (rwxResCount < 256) {
                    rwxRes[rwxResCount * 2] = rwxU.posX;
                    rwxRes[rwxResCount * 2 + 1] = rwxU.posY;
                    rwxResCount++;
                }
            } else if (rwxU.team != null && rwxU.team != this.aiController && rwxU.team.c(this.aiController)) {
                if (rwxFoeCount < 256) {
                    float dx = rwxU.posX - this.posX;
                    float dy = rwxU.posY - this.posY;
                    rwxFoeAll[rwxFoeCount * 3] = rwxU.posX;
                    rwxFoeAll[rwxFoeCount * 3 + 1] = rwxU.posY;
                    rwxFoeAll[rwxFoeCount * 3 + 2] = (dx * dx) + (dy * dy);
                    rwxFoeCount++;
                }
            }
            // 盟友建筑（含同队玩家和我们自己其它基地）：只记 footprint 中心与半径，
            // 分区打分时会留 1 格缓冲，避免两家 AI 把建筑贴成一堵墙、互相堵出口。
            if (rwxAllyCount < 256 && RwxFactoryKind.rwxIsBuilding(rwxU) && rwxIsFriendlyTeam(rwxU.team)) {
                float rwxHalfTiles = Math.max(rwxTileW, rwxU.radius) / rwxTileW;
                rwxAllyX[rwxAllyCount] = rwxU.posX / rwxTileW;
                rwxAllyY[rwxAllyCount] = rwxU.posY / rwxTileH;
                rwxAllyHalf[rwxAllyCount] = rwxHalfTiles;
                rwxAllyCount++;
            }
        }
        final int rwxResN = rwxResCount;
        final int rwxFoeTotal = rwxFoeCount;
        // 只取最近的敌人做「敌人在哪边」：以前把所有敌人求重心，
        // 10p 图上对面的兵把重心拉回地图中央，frontDepth 常返回 0，
        // 分层退化成各向同性，工厂就被甩到山崖侧/大后方。
        boolean[] rwxPickedFoe = new boolean[rwxFoeCount];
        int rwxFoeNLocal = 0;
        for (int k = 0; k < RWX_FRONT_FOE_LIMIT && k < rwxFoeCount; k++) {
            int best = -1;
            float bestD2 = Float.MAX_VALUE;
            for (int i = 0; i < rwxFoeCount; i++) {
                if (rwxPickedFoe[i]) {
                    continue;
                }
                float d2 = rwxFoeAll[(i * 3) + 2];
                if (d2 < bestD2) {
                    bestD2 = d2;
                    best = i;
                }
            }
            if (best < 0) {
                break;
            }
            rwxPickedFoe[best] = true;
            rwxFoe[rwxFoeNLocal * 2] = rwxFoeAll[best * 3];
            rwxFoe[(rwxFoeNLocal * 2) + 1] = rwxFoeAll[(best * 3) + 1];
            rwxFoeNLocal++;
        }
        final int rwxFoeN = rwxFoeNLocal;
        final int rwxAllyN = rwxAllyCount;
        final float rwxCxWorld = this.posX;
        final float rwxCyWorld = this.posY;
        // 最近敌人的重心离基地太近（< 基地半径 35%）时方向不可靠，
        // 宁可退回各向同性，也不要把工厂往随机一侧硬推。
        final float rwxFrontMinLen = Math.max(this.radius * 0.35f, rwxTileW * 2.0f);
        BaseLayoutPlan.Context rwxCtx = new BaseLayoutPlan.Context() {
            @Override
            public boolean isBlocked(int tileX, int tileY) {
                if (!rwxTm.isInBounds(tileX, tileY)) {
                    return true;
                }
                return rwxGe.pathfindingEngine.isTileBlockedForMovement(
                        UnitMovementType.LAND, tileX, tileY);
            }

            @Override
            public float resourceDistTiles(float tileX, float tileY) {
                float wx = (tileX + 0.5f) * rwxTileW;
                float wy = (tileY + 0.5f) * rwxTileH;
                float best = Float.MAX_VALUE;
                for (int i = 0; i < rwxResN; i++) {
                    float dx = wx - rwxRes[i * 2];
                    float dy = wy - rwxRes[i * 2 + 1];
                    float d = (dx * dx) + (dy * dy);
                    if (d < best) {
                        best = d;
                    }
                }
                return best == Float.MAX_VALUE ? Float.MAX_VALUE : (float) Math.sqrt(best) / rwxTileW;
            }

            @Override
            public float enemyDistTiles(float tileX, float tileY) {
                float wx = (tileX + 0.5f) * rwxTileW;
                float wy = (tileY + 0.5f) * rwxTileH;
                float best = Float.MAX_VALUE;
                for (int i = 0; i < rwxFoeN; i++) {
                    float dx = wx - rwxFoe[i * 2];
                    float dy = wy - rwxFoe[i * 2 + 1];
                    float d = (dx * dx) + (dy * dy);
                    if (d < best) {
                        best = d;
                    }
                }
                // 没有敌人时给一个固定的"很远"，防御分区自然退化为离中心最远的一侧
                return best == Float.MAX_VALUE ? 64.0f : (float) Math.sqrt(best) / rwxTileW;
            }

            @Override
            public float frontDepthTiles(float tileX, float tileY) {
                // 用敌人重心相对基地中心的方向做「前/后」投影：
                // 正 = 朝敌（该放工厂/炮塔），负 = 背敌（该放经济/杂项）。
                // 只按距离（enemyDist）分层是各向同性的，工厂会随机落到山崖侧/后方。
                if (rwxFoeN == 0) {
                    return 0.0f;
                }
                // 与固定建造者网格共用同一个「开局锁定」方向：两处各算一遍时
                // 只要判据有一点差别（最近 N 个 vs 最近 1 个），工厂分区和建造网格
                // 就会朝相反方向推，空军工厂被顶到前线就是这么来的。
                float[] rwxFd = AIStrategyNode.this.rwxFrontDir(rwxCxWorld, rwxCyWorld);
                float ex = rwxFd[0];
                float ey = rwxFd[1];
                if (ex == 0.0f && ey == 0.0f) {
                    return 0.0f; // 方向不可靠，退回各向同性
                }
                float wx = (tileX + 0.5f) * rwxTileW - rwxCxWorld;
                float wy = (tileY + 0.5f) * rwxTileH - rwxCyWorld;
                return ((wx * ex) + (wy * ey)) / rwxTileW;
            }

            @Override
            public float allyGridPenaltyTiles(float tileX, float tileY) {
                // 盟友网格 + 盟友建筑缓冲：分区时就把这些格子往后放，
                // 而不是等 canBuildingBePlacedAt 撞墙后才临时换角落。
                return rwxAllyPenaltyAt((int) tileX, (int) tileY,
                        rwxAllyX, rwxAllyY, rwxAllyHalf, rwxAllyN);
            }

            @Override
            public int allyRoleAt(float tileX, float tileY) {
                return rwxAllyRoleAt((int) tileX, (int) tileY);
            }

            @Override
            public int subtypeAreaTiles(int role) {
                return RwxFactoryKind.subtypeAreaTiles(role);
            }
        };
        BaseLayoutPlan rwxPlan = BaseLayoutPlan.build(rwxCtx, rwxX0, rwxY0, rwxHalf * 2, rwxHalf * 2,
                cellSize, rwxCxWorld / rwxTileW, rwxCyWorld / rwxTileH);
        if (rwxPlan.cellCount() == 0) {
            return null;
        }
        // 分区重建了，但"哪块地归哪种建筑"要留住，否则同类建筑排到一半就换类型
        rwxPlan.carryOwnersFrom(rwxCache == null ? null : rwxCache.plan);
        // 再把场上实际建筑（含盟友与自家其它基地）补成落点，
        // 这样即使方案刚重建，盟友也能看到这一行已经被谁占了。
        rwxPlan.seedPlacements(rwxAllyX, rwxAllyY, rwxAllyHalf, rwxAllyN);
        rwxCache = new RwxLayoutCache();
        rwxCache.plan = rwxPlan;
        rwxCache.posX = this.posX;
        rwxCache.posY = this.posY;
        rwxCache.radius = this.radius;
        rwxCache.cellSize = cellSize;
        rwxCache.stamp = rwxNow;
        rwxCache.unitCount = BaseUnit.bE.size();
        rwxCache.buildingVersion = BaseUnit.rwxBuildingVersion;
        rwxCache.teamBuildingVersion = rwxTeamBuildingVersion();
        synchronized (RWX_LAYOUTS) {
            RWX_LAYOUTS.put(this, rwxCache);
        }
        if (rwxLayoutLogs < 24) {
            rwxLayoutLogs++;
            // 方向自检：敌人重心在 +x 时 fdX+ 必须 > fdX-；在 +y 时 fdY+ 必须 > fdY-。
            // 若符号相反，就是相对位置查询反了，空军工厂会被推到前线。
            float rwxFoeCx = 0.0f;
            float rwxFoeCy = 0.0f;
            for (int i = 0; i < rwxFoeN; i++) {
                rwxFoeCx += rwxFoe[i * 2];
                rwxFoeCy += rwxFoe[(i * 2) + 1];
            }
            if (rwxFoeN > 0) {
                rwxFoeCx /= rwxFoeN;
                rwxFoeCy /= rwxFoeN;
            }
            float rwxCtX = rwxCxWorld / rwxTileW;
            float rwxCtY = rwxCyWorld / rwxTileH;
            float rwxFdXp = rwxCtx.frontDepthTiles(rwxCtX + 1.0f, rwxCtY);
            float rwxFdXm = rwxCtx.frontDepthTiles(rwxCtX - 1.0f, rwxCtY);
            float rwxFdYp = rwxCtx.frontDepthTiles(rwxCtX, rwxCtY + 1.0f);
            float rwxFdYm = rwxCtx.frontDepthTiles(rwxCtX, rwxCtY - 1.0f);
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_LAYOUT zone=" + this.strategyId + " " + rwxPlan.describe()
                    + " res=" + rwxResN + " foes=" + rwxFoeN + "/" + rwxFoeTotal
                    + " allies=" + rwxAllyN
                    + " edir=" + (rwxFoeCx - rwxCxWorld) + "," + (rwxFoeCy - rwxCyWorld)
                    + " fd=[x+" + rwxFdXp + " x-" + rwxFdXm + " y+" + rwxFdYp + " y-" + rwxFdYm + "]");
        }
        return rwxPlan;
    }

    private static int rwxNavalTerritoryLogs = 0;
    /** 海军工厂落点搜索半径上限（格）与单次搜索的审计候选上限（不占全局每 tick 预算）。 */
    private static final int RWX_NAVAL_SEARCH_RADIUS = io.github.rwx.probe.RwxFlags.getInt(
            "RWX_AI_NAVAL_SEARCH_RADIUS", "rwx.navalSearchRadius", 64, 4, 512);
    private static final int RWX_NAVAL_AUDIT_MAX = io.github.rwx.probe.RwxFlags.getInt(
            "RWX_AI_NAVAL_AUDIT_MAX", "rwx.navalAuditMax", 48, 1, 512);
    /** 占领区判定缓存：每 tick 都可能被问一次，扫全场建筑不便宜。 */
    private boolean rwxNavalReadyCache;
    private long rwxNavalReadyStamp = -1L;
    private static final long RWX_NAVAL_READY_CACHE_MS = 2000L;

    /**
     * 占领区是否已经成型：以本节点为中心、同 AI 所有存活策略节点的最大半径为占领区，
     * 区内己方或友方建筑达到 5 个才允许建海军基地。
     *
     * <p>包内可见：{@link BaseZone} 要在选落点之前先问一次，
     * 没成型就直接跳过，别让它掉进"兜底落点 → 放不下 → BUILD_FAILED"的循环。
     */
    boolean rwxNavalTerritoryReady() {
        GameEngine ge = GameEngine.getInstance();
        long now = ge == null ? 0L : ge.gameTimeMillis;
        if (this.rwxNavalReadyStamp >= 0L && now - this.rwxNavalReadyStamp < RWX_NAVAL_READY_CACHE_MS) {
            return this.rwxNavalReadyCache;
        }
        this.rwxNavalReadyStamp = now;
        this.rwxNavalReadyCache = rwxNavalTerritoryScan();
        return this.rwxNavalReadyCache;
    }

    private boolean rwxNavalTerritoryScan() {
        float territory = this.radius;
        for (java.util.Iterator<AIStrategyNode> it = this.aiController.strategyNodes.iterator(); it.hasNext(); ) {
            AIStrategyNode node = it.next();
            if (node != null && !node.isDestroyed && node.radius > territory) {
                territory = node.radius;
            }
        }
        if (territory <= 0.0f) {
            territory = 400.0f;
        }
        float t2 = territory * territory;
        int count = 0;
        // RWX：改走空间索引局部查询（同 getClosestEnemyUnit 的超集模式）：原实现每 2 秒对每个 zone
        // 全表扫 bE（后期 5000+ 单位），实测单次 1.5~5ms；索引盒是圆形区域的超集，谓词链原样保留。
        com.corrodinggames.rts.gameFramework.GameEngine rwxGe = GameEngine.getInstance();
        Iterable<BaseUnit> rwxCandidates;
        if (rwxGe != null && rwxGe.unitSpatialIndex != null) {
            rwxCandidates = rwxGe.unitSpatialIndex.b(this.posX, this.posY, territory);
        } else {
            BaseUnit[] all = BaseUnit.bE.a();
            int size = Math.min(BaseUnit.bE.size(), all == null ? 0 : all.length);
            java.util.ArrayList<BaseUnit> fallback = new java.util.ArrayList<BaseUnit>(size);
            for (int i = 0; i < size; i++) {
                fallback.add(all[i]);
            }
            rwxCandidates = fallback;
        }
        for (BaseUnit u : rwxCandidates) {
            if (u == null || u.isDead || !u.isAlive() || !RwxFactoryKind.rwxIsBuilding(u)) {
                continue;
            }
            if (!rwxIsFriendlyTeam(u.team)) {
                continue;
            }
            float dx = u.posX - this.posX;
            float dy = u.posY - this.posY;
            if ((dx * dx) + (dy * dy) <= t2) {
                count++;
                if (count >= 5) {
                    return true;
                }
            }
        }
        if (rwxNavalTerritoryLogs < 12) {
            rwxNavalTerritoryLogs++;
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_NAVAL_WAIT zone=" + this.strategyId
                    + " buildings=" + count + " need=5 territory=" + (int) territory);
        }
        return false;
    }

    /**
     * 海军/水面工厂单独找落点：建在水面上，不受基地范围或前后分层限制。
     * 按离基地中心的距离由近到远扫水面，用 WATER 通行图做连通与堵路审查。
     */
    private PointF rwxFindNavalBuildLocation(UnitType unitType) {
        GameEngine ge = GameEngine.getInstance();
        if (ge == null || ge.tileMap == null) {
            return null;
        }
        // 用户要求：海军基地必须在「占领区已有至少 5 个己方/友方建筑」后才建。
        // 开局只有一两个建筑就下海，既守不住也拖垮陆地发展。
        if (!rwxNavalTerritoryReady()) {
            return null;
        }
        com.corrodinggames.rts.game.map.TileMap tm = ge.tileMap;
        float tw = tm.tileWorldSizeX;
        float th = tm.tileWorldSizeY;
        if (tw <= 0.0f || th <= 0.0f) {
            return null;
        }
        int fw = 2;
        int fh = 2;
        BaseUnit proto = BaseUnit.getPrototypeForUnitType(unitType);
        if (proto != null) {
            Rect rect = proto.cd();
            if (rect != null) {
                fw = Math.max(1, rect.c - rect.a + 1);
                fh = Math.max(1, rect.d - rect.b + 1);
            }
        }
        int cx = (int) (this.posX / tw);
        int cy = (int) (this.posY / th);
        // RWX 2026-12-21：旧实现一直扫到地图长边（Many Islands 256+ 格），每圈 8r 个采样、
        // 每个采样对 9×13 的船坞要逐格校验 117 格，一次失败几十万次校验；而且候选共享
        // 每 tick 8 次的全局审计预算，第一圈就耗尽，后面全部被「预算拒绝」——
        // 日志里 MC 的 9×13 船厂永远 stage=no-location。现在限定搜索半径、按 footprint
        // 步长取样，海军搜索用独立审计额度并记录失败分布（placeOk/allySkip/auditReject/原因）。
        int mapMax = Math.max(tm.groundLayer.widthTiles, tm.groundLayer.heightTiles);
        int maxRadius = Math.min(mapMax, RWX_NAVAL_SEARCH_RADIUS);
        int step = Math.max(1, Math.min(fw, fh) / 3);
        int[] footprint = {fw, fh};
        int samples = 0;
        int placeOk = 0;
        int allySkip = 0;
        int auditReject = 0;
        String firstReason = null;
        boolean prevNaval = rwxAuditInNavalSearch;
        rwxAuditInNavalSearch = true;
        rwxNavalAuditLeft = RWX_NAVAL_AUDIT_MAX;
        try {
            for (int r = step; r <= maxRadius; r += step) {
                int ringSamples = Math.max(24, (int) Math.ceil((2.0d * Math.PI * r) / step));
                for (int s = 0; s < ringSamples; s++) {
                    double ang = (Math.PI * 2.0d * s) / ringSamples;
                    int tx = cx + (int) Math.round(Math.cos(ang) * r);
                    int ty = cy + (int) Math.round(Math.sin(ang) * r);
                    if (!tm.isInBounds(tx, ty)) {
                        continue;
                    }
                    float wx = (tx + (fw * 0.5f)) * tw;
                    float wy = (ty + (fh * 0.5f)) * th;
                    samples++;
                    String reason = BaseBuilding.placementFailureReasonAt(unitType, wx, wy, this.aiController);
                    if (reason != null) {
                        if (firstReason == null) {
                            firstReason = reason;
                        }
                        continue;
                    }
                    placeOk++;
                    // 海军不受前后距离限制，但盟友水面网格已经成排的位置就不去叠了。
                    if (RWX_ALLY_GRID && rwxAllyPlanPenaltyAt(tx, ty) >= 2.0f) {
                        allySkip++;
                        continue;
                    }
                    if (rwxNavalAuditLeft <= 0) {
                        rwxLogNavalLoc(unitType, maxRadius, samples, placeOk, allySkip, auditReject,
                                firstReason, true);
                        return null;
                    }
                    if (!rwxAuditPlacementAt(unitType, tx, ty, footprint, UnitMovementType.WATER)) {
                        auditReject++;
                        continue;
                    }
                    PointF out = new PointF();
                    out.a(wx, wy);
                    return out;
                }
            }
        } finally {
            rwxAuditInNavalSearch = prevNaval;
        }
        rwxLogNavalLoc(unitType, maxRadius, samples, placeOk, allySkip, auditReject, firstReason, false);
        return null;
    }

    private static int rwxNavalLocLogs = 0;

    private static void rwxLogNavalLoc(UnitType unitType, int maxR, int samples, int placeOk,
                                       int allySkip, int auditReject, String firstReason, boolean budgetOut) {
        if (rwxNavalLocLogs >= 24) {
            return;
        }
        rwxNavalLocLogs++;
        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_NAVAL_LOC unit="
                + (unitType == null ? "null" : unitType.getUnitTypeDescriptionShort())
                + " maxR=" + maxR + " samples=" + samples + " placeOk=" + placeOk
                + " allySkip=" + allySkip + " auditReject=" + auditReject
                + " budgetOut=" + budgetOut
                + " firstPlaceReason=" + (firstReason == null ? "-" : firstReason));
    }

    /* JADX INFO: renamed from: e */
    /* ---------------- 建筑型（固定）建造者：建造者级网格 ---------------- */

    /** footprint（格）：用原型建筑的占位矩形推，推不出来按 2x2。 */
    private int[] rwxFootprintOf(UnitType unitType) {
        int fw = 2;
        int fh = 2;
        BaseUnit proto = BaseUnit.getPrototypeForUnitType(unitType);
        if (proto != null) {
            Rect rect = proto.cd();
            if (rect != null) {
                fw = Math.max(1, rect.c - rect.a + 1);
                fh = Math.max(1, rect.d - rect.b + 1);
            }
        }
        return new int[]{fw, fh};
    }

    /**
     * 是不是「建筑型/固定」建造者：建筑，或模组里声明为建筑、移动类型 NONE 的单位。
     *
     * <p>不能拿 {@code canMove()} 判——反编译出来的 {@code CustomUnitConfig.l()} 返回的是
     * {@code isBuilder}，不是能不能动。
     */
    public static boolean rwxIsFixedBuilder(BaseUnit u) {
        // 建筑标记优先：模组里的建造基地写的是 moveSpeed:1.1，但解析器会把
        // effectiveMovementType 强制改成 NONE（isBuildingUnit 时），它搬不动蓝图。
        if (RwxFactoryKind.rwxIsBuilding(u)) {
            return true;
        }
        if (!(u instanceof com.corrodinggames.rts.game.units.OrderableUnit)) {
            return false;
        }
        UnitType t = u.r();
        if (t instanceof CustomUnitConfig) {
            CustomUnitConfig c = (CustomUnitConfig) t;
            if (c.isBuildingUnit || c.effectiveMovementType == UnitMovementType.NONE) {
                return true;
            }
        }
        // 非建筑但速度为 0 的单位同样只能原地造，不能拿基地网格的远处格子。
        return ((com.corrodinggames.rts.game.units.OrderableUnit) u).getMoveSpeed() <= 0.01f;
    }

    /**
     * 场上还有没有「能移动」的建造者能干这活。
     *
     * <p>有的话仍然优先走基地网格——移动建造者能跑过去，网格的整齐/分区才有意义。
     * 只有全场只剩建筑型建造者时，才切到建造者级网格。
     */
    private boolean rwxHasMobileBuilderFor(UnitType unitType) {
        BaseUnit[] units = this.aiController.rwxTeamUnits();
        int size = Math.min(this.aiController.rwxSnapSize, units.length);
        for (int i = 0; i < size; i++) {
            BaseUnit u = units[i];
            if (u == null || u.isDead || !u.isAlive() || u.team != this.aiController) {
                continue;
            }
            if (rwxIsFixedBuilder(u)) {
                continue;
            }
            if (!(u instanceof com.corrodinggames.rts.game.units.OrderableUnit)) {
                continue;
            }
            UnitType t = u.r();
            if (t == null || !t.m()) {
                continue;
            }
            if (t instanceof CustomUnitConfig && ((CustomUnitConfig) t).disableUse) {
                continue;
            }
            if (t.o() == UnitMovementType.WATER) {
                continue;
            }
            if (((com.corrodinggames.rts.game.units.OrderableUnit) u).canUseActionForUnitType(unitType, true)) {
                return true;
            }
        }
        return false;
    }

    /** 朝敌方向的单位向量（格坐标），没有敌人返回 {0,0}。以基地中心为原点。 */
    private float[] rwxFrontDirTiles() {
        return rwxFrontDir(this.posX, this.posY);
    }

    /**
     * 朝敌方向的单位向量（世界坐标），以指定原点为准。
     *
     * <p>固定建造者的网格必须按<em>每个建造者对象</em>独立算朝向：
     * 基地中心算出的方向对基地另一头的建造者可能完全相反。
     */
    private float[] rwxFrontDirTiles(float originPxX, float originPxY) {
        return rwxFrontDir(originPxX, originPxY);
    }

    /**
     * 实时朝敌方向：取离原点最近的 {@link #RWX_FRONT_FOE_LIMIT} 个敌人求重心。
     *
     * <p>与布局层 {@code frontDepthTiles} 用同一套判据（最近 N 个 + 重心），
     * 两处算出来的"前/后"才是同一个方向。旧实现这里取"最近的那一个敌人"，
     * 单个侦察兵就能把整片建造网格掰到反方向。
     */
    private float[] rwxLiveFrontDir(float originPxX, float originPxY) {
        BaseUnit[] all = BaseUnit.bE.a();
        int size = Math.min(BaseUnit.bE.size(), all == null ? 0 : all.length);
        int cap = Math.min(size, 512);
        if (cap <= 0) {
            return new float[]{0.0f, 0.0f};
        }
        float[] fx = new float[cap];
        float[] fy = new float[cap];
        float[] fd = new float[cap];
        int n = 0;
        for (int i = 0; i < size && n < cap; i++) {
            BaseUnit u = all[i];
            if (u == null || u.isDead || !u.isAlive() || u.team == null) {
                continue;
            }
            if (u.team == this.aiController || !u.team.c(this.aiController)) {
                continue;
            }
            float dx = u.posX - originPxX;
            float dy = u.posY - originPxY;
            fx[n] = u.posX;
            fy[n] = u.posY;
            fd[n] = (dx * dx) + (dy * dy);
            n++;
        }
        if (n == 0) {
            return new float[]{0.0f, 0.0f};
        }
        int limit = Math.min(RWX_FRONT_FOE_LIMIT, n);
        float sumX = 0.0f;
        float sumY = 0.0f;
        int picked = 0;
        for (int k = 0; k < limit; k++) {
            int best = -1;
            float bestD = Float.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                if (fd[i] < 0.0f) {
                    continue; // 已选
                }
                if (fd[i] < bestD) {
                    bestD = fd[i];
                    best = i;
                }
            }
            if (best < 0) {
                break;
            }
            sumX += fx[best];
            sumY += fy[best];
            fd[best] = -1.0f;
            picked++;
        }
        if (picked == 0) {
            return new float[]{0.0f, 0.0f};
        }
        float ex = (sumX / picked) - originPxX;
        float ey = (sumY / picked) - originPxY;
        float len = (float) Math.sqrt((ex * ex) + (ey * ey));
        // 敌人重心贴着基地时方向不可靠（四面被围 / 只剩贴脸的单位），
        // 宁可返回 0 让调用方退回各向同性，也不要把建筑硬推到某一侧。
        float minLen = 1.0f;
        GameEngine rwxGe = GameEngine.getInstance();
        if (rwxGe != null && rwxGe.tileMap != null) {
            minLen = Math.max(this.radius * 0.35f, rwxGe.tileMap.tileWorldSizeX * 2.0f);
        }
        if (len < minLen) {
            return new float[]{0.0f, 0.0f};
        }
        return new float[]{ex / len, ey / len};
    }

    /**
     * 朝敌方向（开局锁定）。
     *
     * <p>第一次算出非零方向就锁住，之后只有实时方向偏转超过
     * {@link #RWX_FRONT_RELOCK_DEG} 度才重锁 —— 敌人小股部队来回移动不会让
     * 整个基地布局重排，但敌人主力真的换了个方向时仍然跟得上。
     */
    private float[] rwxFrontDir(float originPxX, float originPxY) {
        GameEngine rwxGe = GameEngine.getInstance();
        long now = rwxGe == null ? 0L : rwxGe.gameTimeMillis;
        // 实时方向按 1.5 秒缓存：固定建造者循环里每个对象都会问一次，不能每次全扫。
        if (this.rwxLiveDirStamp < 0L || now < this.rwxLiveDirStamp
                || now - this.rwxLiveDirStamp > RWX_FRONT_CACHE_MS) {
            float[] live = rwxLiveFrontDir(originPxX, originPxY);
            this.rwxLiveDirX = live[0];
            this.rwxLiveDirY = live[1];
            this.rwxLiveDirStamp = now;
        }
        float lx = this.rwxLiveDirX;
        float ly = this.rwxLiveDirY;
        if (!RWX_FRONT_LOCK) {
            return new float[]{lx, ly};
        }
        boolean relock = !this.rwxLockDirValid || now < this.rwxLockDirStamp;
        if (!relock && (lx != 0.0f || ly != 0.0f)) {
            float dot = (this.rwxLockDirX * lx) + (this.rwxLockDirY * ly);
            if (dot < 1.0f) {
                float ang = (float) Math.toDegrees(Math.acos(Math.max(-1.0f, Math.min(1.0f, dot))));
                if (ang > RWX_FRONT_RELOCK_DEG) {
                    relock = true;
                }
            }
        }
        if (relock) {
            if (lx == 0.0f && ly == 0.0f) {
                // 开局还没扫到敌人：先不锁，等有方向了再锁。
                return new float[]{0.0f, 0.0f};
            }
            this.rwxLockDirX = lx;
            this.rwxLockDirY = ly;
            this.rwxLockDirValid = true;
            this.rwxLockDirStamp = now;
            if (rwxFrontLogs < 24) {
                rwxFrontLogs++;
                io.github.rwx.probe.RwxFullProbe.out("RWX_AI_FRONT zone=" + this.strategyId
                        + " dir=" + lx + "," + ly + " at=" + (int) originPxX + "," + (int) originPxY
                        + " locked=1");
            }
        }
        return new float[]{this.rwxLockDirX, this.rwxLockDirY};
    }

    /**
     * 用建筑型建造者自己的建造半径找落点。
     *
     * <p>与 {@link #rwxGridPlanBuildLocation} 的分工：那边是"基地怎么分区"，这边是
     * "这个不能动的建造者够得着哪里"。半径 {@code builder.f(unitType)} 是硬约束，
     * 网格以建造者为中心铺，由内向外给候选。
     *
     * <p>命中时把建造者记进 {@link #rwxFixedBuilderForLocation}，下命令时用它——
     * 换成别的建造者会被引擎按距离拒发。
     */
    private PointF rwxFixedBuilderBuildLocation(UnitType unitType, boolean force) {
        this.rwxFixedBuilderForLocation = null;
        GameEngine ge = GameEngine.getInstance();
        if (ge == null || ge.tileMap == null || ge.pathfindingEngine == null) {
            return null;
        }
        com.corrodinggames.rts.game.map.TileMap tm = ge.tileMap;
        final float tileW = tm.tileWorldSizeX;
        final float tileH = tm.tileWorldSizeY;
        if (tileW <= 0.0f || tileH <= 0.0f) {
            return null;
        }
        int[] fwfh = rwxFootprintOf(unitType);
        final int fw = fwfh[0];
        final int fh = fwfh[1];
        final int role = rwxRoleOf(unitType);
        final com.corrodinggames.rts.gameFramework.path.PathEngine pe = ge.pathfindingEngine;
        io.github.rwx.ai.layout.FixedBuilderPlanner.TileProbe probe =
                new io.github.rwx.ai.layout.FixedBuilderPlanner.TileProbe() {
                    @Override
                    public boolean isBlocked(int tileX, int tileY) {
                        return pe.isTileBlockedForMovement(UnitMovementType.LAND, tileX, tileY);
                    }
                };
        // 基地跨度（格）。固定建造者的建造半径如果盖不住整个基地，
        // 基地网格的格子就有相当一部分够不着 —— 这时才由建造者级网格接管。
        float baseSpanTiles = (2.0f * this.radius) / Math.min(tileW, tileH);
        BaseUnit[] units = this.aiController.rwxTeamUnits();
        int size = Math.min(this.aiController.rwxSnapSize, units.length);
        int tried = 0;
        for (int i = 0; i < size; i++) {
            BaseUnit u = units[i];
            if (u == null || u.isDead || !u.isAlive() || u.team != this.aiController) {
                continue;
            }
            if (!rwxIsFixedBuilder(u)) {
                continue;
            }
            if (!(u instanceof com.corrodinggames.rts.game.units.OrderableUnit)) {
                continue;
            }
            UnitType bt = u.r();
            if (bt == null || !bt.m()) {
                continue;
            }
            if (bt instanceof CustomUnitConfig && ((CustomUnitConfig) bt).disableUse) {
                continue;
            }
            if (bt.o() == UnitMovementType.WATER) {
                continue;
            }
            com.corrodinggames.rts.game.units.OrderableUnit builder =
                    (com.corrodinggames.rts.game.units.OrderableUnit) u;
            if (!builder.canUseActionForUnitType(unitType, true)) {
                continue;
            }
            float rangePx = u.f(unitType);
            if (rangePx <= 0.0f) {
                continue;
            }
            float rangeTiles = rangePx / Math.min(tileW, tileH);
            // 半径够大、且还有移动建造者能干活时，交给基地网格：
            // 网格会做整齐/分区，比贴着建造者堆一圈好看得多。
            if (!force && !RWX_FIXED_FORCE && rangeTiles >= baseSpanTiles * 0.9f) {
                continue;
            }
            int bx = (int) (u.posX / tileW);
            int by = (int) (u.posY / tileH);
            // 每个固定建造者对象独立算朝向：同一张基地图上，基地两头的建造者
            // 朝敌方向可能相反，共用基地中心的方向会把其中一侧的工厂推向后方。
            float[] dir = rwxFrontDirTiles(u.posX, u.posY);
            java.util.List<io.github.rwx.ai.layout.FixedBuilderPlanner.Spot> spots =
                    io.github.rwx.ai.layout.FixedBuilderPlanner.plan(bx, by, rangeTiles,
                            fw, fh, 1, role, dir[0], dir[1], probe, RWX_FIXED_SPOTS);
            if (spots.isEmpty()) {
                continue;
            }
            for (io.github.rwx.ai.layout.FixedBuilderPlanner.Spot s : spots) {
                if (tried++ >= RWX_FIXED_TRIES) {
                    return null;
                }
                float wx = (s.tileX + (fw * 0.5f)) * tileW;
                float wy = (s.tileY + (fh * 0.5f)) * tileH;
                // 引擎对不能移动的建造者按「建造者中心 → 建筑中心」的直线距离校验建造半径
                // （GameUI/validateBuildingPlacement：distanceSq <= f(unitType)^2），
                // 比 FixedBuilderPlanner 的「建造者格 → 建筑矩形边」距离大最多约半个 footprint；
                // 不按真实中心距过滤的话，大 footprint 建筑会下单成功但被引擎静默拒放、反复重试。
                float rwxDx = wx - u.posX;
                float rwxDy = wy - u.posY;
                if ((rwxDx * rwxDx) + (rwxDy * rwxDy) > rangePx * rangePx) {
                    continue;
                }
                if (!BaseBuilding.canBuildingBePlacedAt(unitType, wx, wy, this.aiController)) {
                    continue;
                }
                // 与基地网格同一套寻路审计：不能把路堵死
                if (!rwxAuditPlacementAt(unitType, s.tileX, s.tileY, fwfh)) {
                    continue;
                }
                this.rwxFixedBuilderForLocation = builder;
                if (rwxFixedLogs < 24) {
                    rwxFixedLogs++;
                    io.github.rwx.probe.RwxFullProbe.out("RWX_AI_FIXED_BUILD unit="
                            + unitType.getUnitTypeDescriptionShort()
                            + " builder=" + bt.getUnitTypeDescriptionShort()
                            + " range=" + ((int) rangePx) + "px/" + ((int) rangeTiles) + "t"
                            + " at=" + s.tileX + "," + s.tileY + " ring=" + s.ring
                            + " d=" + s.rectDist
                            + " speed=" + builder.getMoveSpeed());
                }
                return new PointF(wx, wy);
            }
        }
        return null;
    }

    private static int rwxFixedLogs = 0;
    private static int rwxFixedNavalLogs = 0;

    /**
     * 建筑型（固定）建造者的海军建造网格：以固定建造者自身为中心，只在水面格上按 footprint
     * 铺点阵，半径受 {@code builder.f(unitType)} 硬约束。
     *
     * <p>用户要求：固定建造者周围有水域、且塞得下它能造的海军工厂时，就应该能建。
     * 旧实现里海军建筑只走 {@link #rwxFindNavalBuildLocation}（以基地中心为圆心扫），
     * 既不看固定建造者的建造半径，也不按固定建造者手边的水域排网格；实机日志里
     * 固定建造者（人机安东星基地 / MC基地B / 迷你基地A，range=500px/25t）只造过陆地建筑，
     * 海军工厂搜索 placeOk=0（firstPlaceReason={3}）。
     *
     * <p>水面判定用 WATER 通行图：{@code pe.a(waterMap,x,y)==false} 才是「水面且无建筑」，
     * 与 {@code BaseBuilding.a(...)} 返回 {3} 的判据完全一致；候选还要过引擎落点校验
     * （canBuildingBePlacedAt）与水面寻路审计（rwxAuditPlacementAt(..., WATER, bx, by)）。
     * 命中时把建造者记进 {@link #rwxFixedBuilderForLocation}，下命令时优先用它。
     */
    private PointF rwxFixedBuilderNavalBuildLocation(UnitType unitType) {
        this.rwxFixedBuilderForLocation = null;
        GameEngine ge = GameEngine.getInstance();
        if (ge == null || ge.tileMap == null || ge.pathfindingEngine == null) {
            return null;
        }
        if (!rwxNavalTerritoryReady()) {
            return null;
        }
        com.corrodinggames.rts.game.map.TileMap tm = ge.tileMap;
        final float tileW = tm.tileWorldSizeX;
        final float tileH = tm.tileWorldSizeY;
        if (tileW <= 0.0f || tileH <= 0.0f) {
            return null;
        }
        int[] fwfh = rwxFootprintOf(unitType);
        final int fw = fwfh[0];
        final int fh = fwfh[1];
        final int role = rwxRoleOf(unitType);
        final com.corrodinggames.rts.gameFramework.path.PathEngine pe = ge.pathfindingEngine;
        final com.corrodinggames.rts.gameFramework.pathfinding.PathCostMap waterMap =
                pe.a(UnitMovementType.WATER);
        final io.github.rwx.ai.layout.FixedBuilderPlanner.TileProbe probe =
                new io.github.rwx.ai.layout.FixedBuilderPlanner.TileProbe() {
                    @Override
                    public boolean isBlocked(int tileX, int tileY) {
                        if (waterMap != null) {
                            return pe.a(waterMap, tileX, tileY);
                        }
                        return pe.isTileBlockedForMovement(UnitMovementType.WATER, tileX, tileY);
                    }
                };
        BaseUnit[] units = this.aiController.rwxTeamUnits();
        int size = Math.min(this.aiController.rwxSnapSize, units.length);
        int tried = 0;
        int builders = 0;
        int spotsTotal = 0;
        String firstReason = null;
        boolean prevNaval = rwxAuditInNavalSearch;
        rwxAuditInNavalSearch = true;
        rwxNavalAuditLeft = RWX_NAVAL_AUDIT_MAX;
        try {
            for (int i = 0; i < size; i++) {
                if (tried >= RWX_FIXED_TRIES) {
                    break;
                }
                BaseUnit u = units[i];
                if (u == null || u.isDead || !u.isAlive() || u.team != this.aiController) {
                    continue;
                }
                if (!rwxIsFixedBuilder(u)) {
                    continue;
                }
                if (!(u instanceof com.corrodinggames.rts.game.units.OrderableUnit)) {
                    continue;
                }
                UnitType bt = u.r();
                if (bt == null || !bt.m()) {
                    continue;
                }
                if (bt instanceof CustomUnitConfig && ((CustomUnitConfig) bt).disableUse) {
                    continue;
                }
                com.corrodinggames.rts.game.units.OrderableUnit builder =
                        (com.corrodinggames.rts.game.units.OrderableUnit) u;
                if (!builder.canUseActionForUnitType(unitType, true)) {
                    continue;
                }
                float rangePx = u.f(unitType);
                if (rangePx <= 0.0f) {
                    continue;
                }
                float rangeTiles = rangePx / Math.min(tileW, tileH);
                builders++;
                int bx = (int) (u.posX / tileW);
                int by = (int) (u.posY / tileH);
                float[] dir = rwxFrontDirTiles(u.posX, u.posY);
                java.util.List<io.github.rwx.ai.layout.FixedBuilderPlanner.Spot> spots =
                        io.github.rwx.ai.layout.FixedBuilderPlanner.plan(bx, by, rangeTiles,
                                fw, fh, 1, role, dir[0], dir[1], probe, RWX_FIXED_SPOTS);
                if (spots.isEmpty()) {
                    continue;
                }
                spotsTotal += spots.size();
                for (io.github.rwx.ai.layout.FixedBuilderPlanner.Spot s : spots) {
                    if (tried++ >= RWX_FIXED_TRIES) {
                        break;
                    }
                    float wx = (s.tileX + (fw * 0.5f)) * tileW;
                    float wy = (s.tileY + (fh * 0.5f)) * tileH;
                    // 同 rwxFixedBuilderBuildLocation：引擎按「建造者中心 → 建筑中心」校验建造半径，
                    // 必须按真实中心距过滤（rectDist 会低估半个 footprint，大船坞会被引擎静默拒放）。
                    float rwxDx = wx - u.posX;
                    float rwxDy = wy - u.posY;
                    if ((rwxDx * rwxDx) + (rwxDy * rwxDy) > rangePx * rangePx) {
                        continue;
                    }
                    String reason = BaseBuilding.placementFailureReasonAt(unitType, wx, wy, this.aiController);
                    if (reason != null) {
                        if (firstReason == null) {
                            firstReason = reason;
                        }
                        continue;
                    }
                    if (!rwxAuditPlacementAt(unitType, s.tileX, s.tileY, fwfh,
                            UnitMovementType.WATER, bx, by)) {
                        if (firstReason == null) {
                            firstReason = "audit";
                        }
                        continue;
                    }
                    this.rwxFixedBuilderForLocation = builder;
                    if (rwxFixedNavalLogs < 24) {
                        rwxFixedNavalLogs++;
                        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_FIXED_BUILD unit="
                                + unitType.getUnitTypeDescriptionShort()
                                + " builder=" + bt.getUnitTypeDescriptionShort()
                                + " range=" + ((int) rangePx) + "px/" + ((int) rangeTiles) + "t"
                                + " naval=1 at=" + s.tileX + "," + s.tileY + " ring=" + s.ring
                                + " d=" + s.rectDist
                                + " speed=" + builder.getMoveSpeed());
                    }
                    return new PointF(wx, wy);
                }
            }
        } finally {
            rwxAuditInNavalSearch = prevNaval;
        }
        if (builders > 0 && rwxFixedNavalLogs < 24) {
            rwxFixedNavalLogs++;
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_FIXED_NAVAL_FAIL unit="
                    + unitType.getUnitTypeDescriptionShort()
                    + " builders=" + builders + " spots=" + spotsTotal
                    + " tried=" + tried
                    + " firstReason=" + (firstReason == null ? "-" : firstReason));
        }
        return null;
    }

    public PointF findBuildLocation(UnitType unitType) {
        // 每次重新定位都清掉「上次选中的固定建造者」，避免后续普通建造误用它。
        this.rwxFixedBuilderForLocation = null;
        // RWX AI v2：先分区、再建造（RWX_AI_GRID_PLAN=0 关掉）。
        // 网格给不出落点时仍走下面的旧随机搜索，所以它是"加法"而不是"替换"。
        // 只能建在资源池上的建筑（矿场一类）不走分区，交给旧逻辑贴资源点放；
        // 海军/水面工厂走独立的水面搜索：不受基地范围和前后分层限制，用 WATER 通行图审查。
        if (RWX_GRID_PLAN && unitType != UnitTypeEnum.seaFactory && RwxFactoryKind.isNaval(unitType)) {
            // 先试固定建造者的海军网格：以固定建造者自身为中心、只取水面格，半径受其
            // 建造半径约束（周围有水域且塞得下它造的海军工厂就能建）；找不到再退回
            // 以基地中心为圆心的水面搜索。
            if (RWX_FIXED_BUILDER) {
                PointF rwxFixedNaval = rwxFixedBuilderNavalBuildLocation(unitType);
                if (rwxFixedNaval != null) {
                    return rwxFixedNaval;
                }
                // 场上没有能移动的建造者能干这活时，基地中心的水面搜索落点只能交给
                // 固定建造者；固定建造者够不着的落点会被引擎静默拒放（AI 每 ~10 tick
                // 重下一单、建筑永远不出现）。固定建造者自己的水面网格已经按真实
                // 中心距筛过一遍，这里直接交给兜底（围着建造者找水面）。
                if (!rwxHasMobileBuilderFor(unitType)) {
                    return null;
                }
            }
            // 只走水面搜索；返回 null 表示占领区未成型或没有合格水面，
            // 不能再退回下面的陆地随机落点，否则海军工厂会被盖到岸上。
            return rwxFindNavalBuildLocation(unitType);
        }
        // fabricator 保留旧的专用摆放（要贴着已有的一串放）。
        // 矿场一类 p() 建筑以前被排除在网格之外、只走下面的纯随机落点，
        // 结果贴着防线乱放（用户截图图2）。现在也纳入网格：ROLE_ECONOMY 按
        // 「贴资源 + 后方」排序，落点是否真在资源池上由 canBuildingBePlacedAt 兜底。
        if (RWX_GRID_PLAN && unitType != UnitTypeEnum.seaFactory
                && unitType != UnitTypeEnum.fabricator
                && !RwxFactoryKind.isNaval(unitType)) {
            // 建筑型（固定）建造者不能移动，只能在自己建造半径内下蓝图。
            // 半径盖不住基地时，基地网格的格子有大半够不着 —— 直接走建造者级网格
            // （FixedBuilderPlanner），别去撞基地网格。
            if (RWX_FIXED_BUILDER) {
                // 场上没有能移动的建造者能干这活 → 必须贴着固定建造者放（force=true）
                PointF rwxFixedOnly = rwxFixedBuilderBuildLocation(unitType,
                        !rwxHasMobileBuilderFor(unitType));
                if (rwxFixedOnly != null) {
                    return rwxFixedOnly;
                }
            }
            PointF rwxGridPoint = rwxGridPlanBuildLocation(unitType);
            if (rwxGridPoint != null) {
                return rwxGridPoint;
            }
            if (rwxGridAuditRejected) {
                return null; // 这个建筑会阻塞寻路 —— 取消建造，而不是换个随机角落硬塞
            }
            // 网格放不下时再退一档：固定建造者手边还能塞就塞
            if (RWX_FIXED_BUILDER) {
                // 基地网格已经放不下了，固定建造者手边还能塞就塞
                PointF rwxFixedFallback = rwxFixedBuilderBuildLocation(unitType, true);
                if (rwxFixedFallback != null) {
                    return rwxFixedFallback;
                }
            }
        }
        int iC;
        GameEngine gameEngine = GameEngine.getInstance();
        PointF pointF = new PointF();
        float f = this.radius;
        UnitMovementType unitMovementType = UnitMovementType.LAND;
        BaseUnit baseUnitCanAttack = null;
        if (unitType == UnitTypeEnum.seaFactory) {
            // 原版海军工厂同样要求占领区已有 5 个己方/友方建筑。
            if (!rwxNavalTerritoryReady()) {
                return null;
            }
            f = 600.0f;
            unitMovementType = UnitMovementType.WATER;
        }
        for (int i = 0; i < 15; i++) {
            UnitTypeEnum unitTypeEnum = null;
            boolean z = false;
            boolean z2 = false;
            if (this instanceof BaseZone) {
                BaseZone baseZone = (BaseZone) this;
                if (i < 6 && unitType == UnitTypeEnum.fabricator) {
                    unitTypeEnum = UnitTypeEnum.fabricator;
                }
                if (unitTypeEnum != null) {
                    OrderableUnit orderableUnit = null;
                    if (baseUnitCanAttack == null) {
                        baseUnitCanAttack = BaseUnit.getPrototypeForUnitType(unitType);
                    }
                    if (baseUnitCanAttack instanceof OrderableUnit) {
                        orderableUnit = (OrderableUnit) baseUnitCanAttack;
                    }
                    int iCountUnitsOfType = baseZone.countUnitsOfType(unitTypeEnum);
                    if (orderableUnit != null && iCountUnitsOfType > 1) {
                        int i2 = -1;
                        int randomIntInRange = Utility.getRandomIntInRange(0, iCountUnitsOfType - 1);
                        BaseUnit[] baseUnitArrA = BaseUnit.bE.a();
                        int size = BaseUnit.bE.size();
                        for (int i3 = 0; i3 < size; i3++) {
                            BaseUnit baseUnit = baseUnitArrA[i3];
                            if (baseUnit.team == this.aiController && baseZone.countUnitsForStrategy(baseUnit) && baseUnit.isAlive() && this.aiController.isEligibleUnitForRandomSelection(baseUnit) && baseUnit.r() == unitTypeEnum) {
                                i2++;
                                if (i2 == randomIntInRange) {
                                    float f2 = baseUnit.posX;
                                    float f3 = baseUnit.posY;
                                    float fRandomFloatInRange = f2;
                                    float fRandomFloatInRange2 = f3;
                                    if (Utility.getRandomIntInRange(0, 1) == 0) {
                                        fRandomFloatInRange2 += Utility.randomFloatInRange(-150.0f, 150.0f);
                                    } else {
                                        fRandomFloatInRange += Utility.randomFloatInRange(-150.0f, 150.0f);
                                    }
                                    ArrayList rwxTempPointList = tempPointList.get();
                                    rwxTempPointList.clear();
                                    gameEngine.gameUI.drawUnitMovePreview(orderableUnit, f2, f3, fRandomFloatInRange, fRandomFloatInRange2, false, rwxTempPointList, (BaseUnit) null);
                                    if (rwxTempPointList.size() > 0) {
                                        PointF pointF2 = (PointF) rwxTempPointList.get(0);
                                        pointF.a(pointF2.x, pointF2.y);
                                        z = true;
                                    } else {
                                        z2 = true;
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (!z2) {
                if (!z) {
                    float fRandom = (float) (Utility.random() * 360.0d);
                    float fRandom2 = (float) (Utility.random() * ((double) f));
                    pointF.a(this.posX + (Utility.fastCos(fRandom) * fRandom2), this.posY + (Utility.fastSin(fRandom) * fRandom2));
                }
                gameEngine.tileMap.setCursorTileIndexFromWorldPoint(pointF.x, pointF.y);
                int i4 = gameEngine.tileMap.cursorTileX;
                int i5 = gameEngine.tileMap.cursorTileY;
                if (gameEngine.tileMap.isInBounds(i4, i5) && (((iC = GameViewUtils.c(i4, i5, unitMovementType)) > 5 || iC == 0) && BaseBuilding.canBuildingBePlacedAt(unitType, pointF.x, pointF.y, this.aiController))) {
                    // RWX：回退路径同样先审查寻路影响，避免网格方案被拒光后把路堵死
                    if (!rwxAuditCursorPlacement(unitType)) {
                        continue;
                    }
                    return pointF;
                }
                if (unitType == UnitTypeEnum.seaFactory) {
                    f += 100.0f;
                }
            }
        }
        return null;
    }
}
