package com.corrodinggames.rts.gameFramework.path;

import com.corrodinggames.rts.game.PlayerTeam;
import com.corrodinggames.rts.game.map.MapLayer;
import com.corrodinggames.rts.game.map.TileMap;
import com.corrodinggames.rts.game.units.BaseUnit;
import com.corrodinggames.rts.game.units.OrderableUnit;
import com.corrodinggames.rts.game.units.UnitMovementType;
import com.corrodinggames.rts.gameFramework.GameEngine;
import com.corrodinggames.rts.gameFramework.Utility;
import com.corrodinggames.rts.gameFramework.pathfinding.Path;
import com.corrodinggames.rts.gameFramework.pathfinding.PathCostMap;
import com.corrodinggames.rts.gameFramework.pathfinding.PathSolver;
import io.github.rwx.geometry.Rect;
import io.github.rwx.render.canvas.Paint;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedList;

/* JADX INFO: renamed from: com.corrodinggames.rts.gameFramework.k.l */
/* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/gameFramework/k/l.class */
public final class PathEngine {
    public static final boolean a = false;
    static boolean b;
    static boolean c;
    static boolean d;
    static boolean f;
    static boolean g;
    static boolean h;
    static int i;
    static boolean j;
    static ArrayList<Path> k;
    public static boolean l;
    public static final boolean m;
    /* JADX INFO: renamed from: q */
    public TileMap tileMap;
    /* JADX INFO: renamed from: r */
    int mapSignature;
    /* JADX INFO: renamed from: s */
    public short widthTiles;
    /* JADX INFO: renamed from: t */
    public short heightTiles;
    /* JADX INFO: renamed from: x */
    // RWX：寻路时间预算下限（毫秒），由环境变量 RWX_PATH_BUDGET_MS 控制，0 = 不启用
    static final float RWX_PATH_BUDGET_MS = io.github.rwx.probe.RwxFlags.getFloat(
            "RWX_PATH_BUDGET_MS", "rwx.pathBudgetMs", 0.0f, 0.0f, 600000.0f);

    public PathCostMap noneCostMap;
    /* JADX INFO: renamed from: y */
    public PathCostMap landCostMap;
    /* JADX INFO: renamed from: z */
    public PathCostMap buildingCostMap;
    /* JADX INFO: renamed from: A */
    public PathCostMap airCostMap;
    public PathCostMap B;
    public PathCostMap C;
    public PathCostMap D;
    public PathCostMap E;
    public boolean n = true;
    PathSolver o = new PathSolver(this);
    boolean p = true;
    public ArrayList u = new ArrayList();
    public PathCostMap[] v = new PathCostMap[0];
    public Paint w = new Paint();
    Paint F = new Paint();
    public Object G = new Object();
    // RWX：队列从 LinkedList 换成 ArrayList，所有遍历改成下标循环。
    // JFR 采样显示对局运行期 PathEngine.d() 的 LinkedList 迭代器是热点分配之一；
    // ArrayList 下标循环不产生任何迭代器对象。
    ArrayList<Path> I = new ArrayList<Path>();
    ArrayList<Path> J = new ArrayList<Path>();
    Object K = new Object();
    ArrayList<PathSolver> H = new ArrayList();

    static {
        b = !GameEngine.isGameBeta;
        c = false;
        d = false;
        f = false;
        g = false;
        h = false;
        i = 20;
        j = false;
        k = new ArrayList();
        l = false;
        m = false;
    }

    public PathCostMap a(UnitMovementType unitMovementType) {
        for (PathCostMap pathCostMap : this.v) {
            if (pathCostMap.a == unitMovementType) {
                return pathCostMap;
            }
        }
        return null;
    }

    public boolean isTileBlockedForMovement(UnitMovementType unitMovementType, int i2, int i3) {
        return a(a(unitMovementType), i2, i3);
    }

    public boolean b(UnitMovementType unitMovementType, int i2, int i3) {
        return a(a(unitMovementType), i2, i3, true);
    }

    /**
     * RWX：只看地形本身（山崖/大物体/水/熔岩/阻挡等级）是否挡路，
     * 不含建筑和单位。陆军工厂和山地保持间距时要排除自家墙的干扰。
     */
    public boolean isTileHardTerrain(UnitMovementType unitMovementType, int tileX, int tileY) {
        if (!this.tileMap.isInBounds(tileX, tileY)) {
            return true;
        }
        // b() 走的是忽略 e[]（建筑/大型单位占位）后的查询，保留 d[]（地形）与 f[]（单位代价）。
        // 普通阻挡 && 忽略占位后仍阻挡，才说明是山崖/水/熔岩这类地形本身不能走。
        return isTileBlockedForMovement(unitMovementType, tileX, tileY)
                && b(unitMovementType, tileX, tileY);
    }

    public boolean a(PathCostMap pathCostMap, int i2, int i3) {
        return a(pathCostMap, i2, i3, false);
    }

    public boolean a(PathCostMap pathCostMap, int i2, int i3, boolean z) {
        if (!this.tileMap.isInBounds(i2, i3)) {
            return true;
        }
        if (pathCostMap.a == UnitMovementType.AIR) {
            return false;
        }
        int i4 = (i2 * this.heightTiles) + i3;
        if ((!z && pathCostMap.e[i4] == -1) || pathCostMap.d[i4] == -1 || pathCostMap.f[i4] == -1) {
            return true;
        }
        return false;
    }

    public final int b(PathCostMap pathCostMap, int i2, int i3) {
        if (!this.tileMap.isInBounds(i2, i3)) {
            return -1;
        }
        if (pathCostMap.a == UnitMovementType.AIR) {
            return 0;
        }
        int i4 = (i2 * this.heightTiles) + i3;
        if (pathCostMap.d[i4] == -1 || pathCostMap.e[i4] == -1 || pathCostMap.f[i4] == -1) {
            return -1;
        }
        return pathCostMap.d[i4] + pathCostMap.e[i4] + (pathCostMap.f[i4] * 10);
    }

    public final int c(PathCostMap pathCostMap, int i2, int i3) {
        if (!this.tileMap.isInBounds(i2, i3)) {
            return -1;
        }
        if (pathCostMap.a == UnitMovementType.AIR) {
            return 4;
        }
        if (pathCostMap.j == null) {
            return -1;
        }
        return pathCostMap.j[(i2 * this.heightTiles) + i3];
    }

    public boolean a(int i2, int i3) {
        if (!this.tileMap.isInBounds(i2, i3)) {
            return true;
        }
        int i4 = (i2 * this.heightTiles) + i3;
        if (this.D.d[i4] != -1 || this.airCostMap.d[i4] == -1) {
            return false;
        }
        return true;
    }

    public boolean b(int i2, int i3) {
        if (!this.tileMap.isInBounds(i2, i3)) {
            return true;
        }
        int i4 = (i2 * this.heightTiles) + i3;
        if (this.C.d[i4] != -1 || this.E.d[i4] == -1) {
            return false;
        }
        return true;
    }

    public synchronized void a(TileMap tileMap, boolean z) {
        d();
        GameEngine.log("PathEngine: Setting up map costs");
        boolean z2 = false;
        if (z && this.tileMap != null && this.tileMap == tileMap && this.widthTiles == tileMap.groundLayer.widthTiles && this.heightTiles == tileMap.groundLayer.heightTiles) {
            if (this.mapSignature == PathCostMap.a(tileMap)) {
                GameEngine.log("PathEngine: Keeping existing map costs");
                z2 = true;
            } else {
                GameEngine.log("PathEngine: Error: Map checksum does not match!!!");
            }
        }
        if (z2) {
        }
        this.tileMap = tileMap;
        this.mapSignature = PathCostMap.a(tileMap);
        this.widthTiles = (short) tileMap.groundLayer.widthTiles;
        this.heightTiles = (short) tileMap.groundLayer.heightTiles;
        this.u.clear();
        this.v = new PathCostMap[0];
        this.noneCostMap = new PathCostMap(this, UnitMovementType.NONE, this.widthTiles, this.heightTiles);
        this.landCostMap = new PathCostMap(this, UnitMovementType.LAND, this.widthTiles, this.heightTiles);
        this.landCostMap.b();
        this.landCostMap.a((OrderableUnit) null);
        this.buildingCostMap = new PathCostMap(this, UnitMovementType.BUILDING, this.widthTiles, this.heightTiles);
        this.airCostMap = new PathCostMap(this, UnitMovementType.WATER, this.widthTiles, this.heightTiles);
        this.airCostMap.b();
        this.airCostMap.a((OrderableUnit) null);
        this.B = new PathCostMap(this, UnitMovementType.AIR, this.widthTiles, this.heightTiles);
        this.C = new PathCostMap(this, UnitMovementType.HOVER, this.widthTiles, this.heightTiles);
        this.C.b();
        this.C.a((OrderableUnit) null);
        this.D = new PathCostMap(this, UnitMovementType.OVER_CLIFF, this.widthTiles, this.heightTiles);
        this.D.b();
        this.D.a((OrderableUnit) null);
        this.E = new PathCostMap(this, UnitMovementType.OVER_CLIFF_WATER, this.widthTiles, this.heightTiles);
        this.E.b();
        this.E.a((OrderableUnit) null);
        Iterator it = this.H.iterator();
        while (it.hasNext()) {
            ((PathSolver) it.next()).a(tileMap);
        }
        this.o.a(tileMap);
        GameEngine.log("PathEngine: Ready");
    }

    public void a() {
        int i2;
        int i3;
        int i4;
        GameEngine gameEngine = GameEngine.getInstance();
        PathCostMap pathCostMap = this.landCostMap;
        Rect rect = new Rect();
        float f2 = gameEngine.viewpointXSnapped;
        float f3 = gameEngine.viewpointYSnapped;
        float f4 = gameEngine.visibleWorldWidth;
        float f5 = gameEngine.visibleWorldHeight;
        MapLayer mapLayer = gameEngine.tileMap.groundLayer;
        int i5 = (int) ((f2 * this.tileMap.tileScaleX) - 1.0f);
        if (i5 < 0) {
            i5 = 0;
        }
        int i6 = (int) ((f3 * this.tileMap.tileScaleY) - 1.0f);
        if (i6 < 0) {
            i6 = 0;
        }
        int i7 = (int) (((f2 + f4) * this.tileMap.tileScaleX) + 1.0f);
        if (i7 > this.widthTiles - 1) {
            i7 = this.widthTiles - 1;
        }
        int i8 = (int) (((f3 + f5) * this.tileMap.tileScaleY) + 1.0f);
        if (i8 > this.heightTiles - 1) {
            i8 = this.heightTiles - 1;
        }
        for (int i9 = i5; i9 < i7 + 1; i9++) {
            for (int i10 = i6; i10 < i8 + 1; i10++) {
                if (mapLayer.getTileAt(i9, i10) != null) {
                    int i11 = i9 * this.tileMap.tileWorldSizeX;
                    int i12 = i10 * this.tileMap.tileWorldSizeY;
                    rect.a(i11, i12, i11 + this.tileMap.tileWorldSizeX, i12 + this.tileMap.tileWorldSizeY);
                    rect.a((int) (-f2), (int) (-f3));
                    boolean zB = rect.b((int) (gameEngine.gameUI.selectionBoxStartX / gameEngine.zoom), (int) (gameEngine.gameUI.selectionBoxStartY / gameEngine.zoom));
                    if (!g || zB) {
                        byte b2 = pathCostMap.d[(i9 * this.heightTiles) + i10];
                        byte b3 = pathCostMap.e[(i9 * this.heightTiles) + i10];
                        int i13 = pathCostMap.f[(i9 * this.heightTiles) + i10];
                        if (b2 == -1) {
                            i2 = 255;
                        } else {
                            i2 = b2 * 2;
                        }
                        if (b3 == -1) {
                            i3 = 255;
                        } else {
                            i3 = b3 * 2;
                        }
                        if (i13 == -1) {
                            i4 = 255;
                        } else {
                            if (i13 != 0) {
                                i13 += 30;
                            }
                            i4 = i13 * 2;
                        }
                        this.F.a(128, i2, i3, i4);
                        gameEngine.renderGraphicsEngine.b(rect, this.F);
                        if (zB && pathCostMap.f != null) {
                            gameEngine.renderGraphicsEngine.a("o:" + ((int) pathCostMap.f[(i9 * this.heightTiles) + i10]), rect.d(), rect.e(), gameEngine.loadingPaint);
                        }
                    }
                }
            }
        }
    }

    public void a(OrderableUnit orderableUnit) {
        if (orderableUnit != null) {
            PlayerTeam.b(orderableUnit);
        }
        for (PathCostMap pathCostMap : this.v) {
            pathCostMap.c(orderableUnit);
        }
        this.landCostMap.a(orderableUnit);
        this.C.a(orderableUnit);
        this.D.a(orderableUnit);
        this.E.a(orderableUnit);
    }

    public void b() {
        for (PathCostMap pathCostMap : this.v) {
            pathCostMap.e();
        }
    }

    public PathEngine() {
        // RWX：求解线程数可配置。默认沿用原版（多核 2 条、单核 1 条），
        // 大场面寻路排队时可用 -Drwx.pathSolvers=N / RWX_PATH_SOLVERS=N 增加线程。
        int rwxSolvers = io.github.rwx.probe.RwxFlags.getInt(
                "RWX_PATH_SOLVERS", "rwx.pathSolvers", 0, 0, 8);
        if (rwxSolvers <= 0) {
            rwxSolvers = io.github.rwx.probe.RwxThreadPolicy.solverThreads();
            GameEngine.log("PathEngine", "RWX_THREAD_POLICY cores=" + io.github.rwx.probe.RwxThreadPolicy.cores()
                    + " budget=" + io.github.rwx.probe.RwxThreadPolicy.budget()
                    + " solver=" + rwxSolvers
                    + " work=" + io.github.rwx.probe.RwxThreadPolicy.queryThreads()
                    + " decode=" + io.github.rwx.probe.RwxThreadPolicy.decodeThreads());
        } else {
            GameEngine.log("PathEngine", "RWX_PATH_SOLVERS override -> solvers=" + rwxSolvers);
        }
        for (int rwxI = 0; rwxI < rwxSolvers; rwxI++) {
            this.H.add(new PathSolver(this));
        }
        for (int rwxI = 0; rwxI < this.H.size(); rwxI++) {
            this.H.get(rwxI).c();
        }
    }

    public void c() {
        for (int rwxI = 0; rwxI < this.I.size(); rwxI++) {
            this.I.get(rwxI).w = true;
            this.I.get(rwxI).rwxQueued = false;
        }
        this.I.clear();
        h();
    }

    public void d() {
        for (int rwxI = 0; rwxI < this.I.size(); rwxI++) {
            this.I.get(rwxI).rwxQueued = false;
            a(this.I.get(rwxI));
        }
        this.I.clear();
        h();
    }

    public void a(PathCostMap pathCostMap, boolean z) {
        GameEngine gameEngine = GameEngine.getInstance();
        if (!z) {
            if (pathCostMap.k + 50 < gameEngine.currentTick) {
                pathCostMap.k = gameEngine.currentTick - 40;
                pathCostMap.e();
            }
            pathCostMap.a(z);
            return;
        }
        if (pathCostMap.k + 30 < gameEngine.currentTick) {
            pathCostMap.k = gameEngine.currentTick;
            pathCostMap.e();
        }
        pathCostMap.a(z);
    }

    // RWX：O(1) 地形可达性预判。与 PathSolver.e() 里「end is blocked on isolated groups」的判定读同一份
    // 静态分组表 PathCostMap.g（纯地形+建筑洪水分组，锁步各端一致），判定语义完全一致：
    // 起点组有效（!= -1）且终点半径窗口内没有任何同组格 → 求解器一定会走「假节点/最近可达点」退化分支，
    // 也就是老师说的「没有任何可以通行的地形抵达目的地」。窗口用请求给的半径（可能大于求解器实际用的），
    // 大窗口找不到同组格 ⇒ 小窗口同样找不到，方向保守，不会误判可达为不可达。
    // 没有分组表（如 AIR 图没调 b()）时返回 false，等于不做预判，行为不变。
    public boolean isEndOnSeparateIsland(UnitMovementType unitMovementType, int i, int i2, int i3, int i4, int i5) {
        PathCostMap pathCostMap = a(unitMovementType);
        if (pathCostMap == null || pathCostMap.g == null) {
            return false;
        }
        short[] sArr = pathCostMap.g;
        int n = pathCostMap.width;
        int n2 = pathCostMap.height;
        if (i < 0 || i2 < 0 || i >= n || i2 >= n2) {
            return false;
        }
        // 终点钳边与 Path.a(short,short,short) 一致
        if (i3 < 0) {
            i3 = 0;
        }
        if (i4 < 0) {
            i4 = 0;
        }
        if (i3 > n - 1) {
            i3 = n - 1;
        }
        if (i4 > n2 - 1) {
            i4 = n2 - 1;
        }
        short s = sArr[(i * n2) + i2];
        if (s == -1) {
            return false;
        }
        int i6 = i5 < 0 ? 0 : i5;
        for (int i7 = i3 - i6; i7 <= i3 + i6; i7++) {
            for (int i8 = i4 - i6; i8 <= i4 + i6; i8++) {
                if (i7 < 0 || i8 < 0 || i7 >= n || i8 >= n2) {
                    continue;
                }
                if (sArr[(i7 * n2) + i8] == s) {
                    return false;
                }
            }
        }
        return true;
    }

    public Path a(boolean z) {
        return new Path(this, z);
    }

    public void a(Path path, boolean z) {
        a(path, z, false);
    }

    public void a(Path path, boolean z, boolean z2) {
        if (!this.p) {
            GameEngine.log("PathEngine", "Cannot start new path, not running");
            return;
        }
        GameEngine gameEngine = GameEngine.getInstance();
        a(a(path.movementType), z);
        path.e();
        path.remainingTimeMs = 300.0f;
        int iAbs = Utility.abs(path.startTileX - path.endTileX);
        int iAbs2 = Utility.abs(path.startTileY - path.endTileY);
        if (iAbs < 15 && iAbs2 < 15) {
            path.remainingTimeMs = 12.0f;
        } else if (iAbs < 50 && iAbs2 < 50) {
            path.remainingTimeMs = 16.0f;
        } else if (iAbs < 200 && iAbs2 < 200) {
            path.remainingTimeMs = 24.0f;
        } else if (iAbs < 400 && iAbs2 < 400) {
            path.remainingTimeMs = 50.0f;
        } else if (iAbs < 1000 && iAbs2 < 1000) {
            path.remainingTimeMs = 100.0f;
        } else if (iAbs < 2000 && iAbs2 < 2000) {
            path.remainingTimeMs = 200.0f;
        }
        if (!gameEngine.networkEngine.networkGameActive && !gameEngine.replayEngine.i()) {
            if (iAbs < 1000 && iAbs2 < 1000) {
                path.remainingTimeMs = 180.0f;
            } else {
                path.remainingTimeMs = 360.0f;
            }
            // RWX：大图长距离寻路默认只给 360ms，绕远路时经常算不完，
            // 失败后单位会退化成「走到最近可达点」看起来像卡在岸边。
            // 设 RWX_PATH_BUDGET_MS 可抬高下限做验证，默认 0 = 保持原行为。
            if (RWX_PATH_BUDGET_MS > 0.0f && path.remainingTimeMs < RWX_PATH_BUDGET_MS) {
                path.remainingTimeMs = RWX_PATH_BUDGET_MS;
            }
        }
        if (path.isLowPriority) {
            path.remainingTimeMs *= 2.0f;
            path.remainingTimeMs += 50.0f;
        }
        path.allowedDelayMs = path.remainingTimeMs;
        if (!this.n || z2) {
            this.o.a(path);
            this.o.b();
            this.I.add(path);
        } else {
            b(path);
            this.I.add(path);
        }
    }

    public void a(float f2) {
        i();
    }

    public void b(float f2) {
        long rwxT = io.github.rwx.probe.RwxPerf.now();
        for (PathCostMap pathCostMap : this.v) {
            pathCostMap.p = 0;
            if (pathCostMap.o) {
                pathCostMap.o = false;
                pathCostMap.c(null);
            }
        }
        rwxT = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.PATH_COST, rwxT);
        i();
        rwxT = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.PATH_SOLVE, rwxT);
        d(f2);
        io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.PATH_WAIT, rwxT);
        synchronized (this.K) {
            io.github.rwx.probe.RwxPerf.pathQueueLen = this.J.size();
            io.github.rwx.probe.RwxPerf.pathInFlightLen = this.I.size();
        }
    }

    public void c(float f2) {
        if (j) {
            for (Path path : k) {
                path.h();
                path.g();
            }
        }
        if (f) {
            a();
        }
        if (h) {
        }
    }

    public boolean e() {
        for (int rwxI = 0; rwxI < this.I.size(); rwxI++) {
            Path path = this.I.get(rwxI);
            if (path.remainingTimeMs <= 0.0f && !path.c()) {
                return true;
            }
        }
        return false;
    }

    public String f() {
        String str = null;
        int i2 = 0;
        for (int rwxI = 0; rwxI < this.I.size(); rwxI++) {
            Path path = this.I.get(rwxI);
            if (path.remainingTimeMs <= 0.0f && !path.c()) {
                if (str == null) {
                    str = "[distance:" + Utility.distance(path.startTileX, path.startTileY, path.endTileX, path.endTileY) + ", allowedDelay:" + path.allowedDelayMs + " lowPriority:" + path.isLowPriority + "]";
                }
                i2++;
            }
        }
        String str2 = "(total:" + i2 + ") ";
        if (str != null) {
            str2 = str2 + str;
        }
        return str2;
    }

    private void d(float f2) {
        for (int rwxI = 0; rwxI < this.I.size(); ) {
            Path path = this.I.get(rwxI);
            // RWX：还在排队等求解器派发的路径不计超时（见 Path.rwxQueued）。
            if (path.rwxQueued) {
                rwxI++;
                continue;
            }
            if (path.remainingTimeMs <= 0.0f) {
                path.remainingTimeMs = 0.0f;
                path.isTimedOut = true;
                if (j) {
                    k.add(path);
                    if (k.size() > 10) {
                        k.remove(0);
                    }
                }
                if (!path.c()) {
                    if (GameEngine.getInstance().isInNetworkOrReplay()) {
                        GameEngine.log("PathEngine", "updateUnfinishedPaths: path wasn't solved, isGoingToBlockThisFrame did not protect");
                    }
                    long rwxWaitT = io.github.rwx.probe.RwxPerf.now();
                    a(path);
                    io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.PATH_WAIT, rwxWaitT);
                }
                if (path.c()) {
                    this.I.remove(rwxI);
                    continue;
                }
            } else {
                path.remainingTimeMs -= f2;
            }
            rwxI++;
        }
    }

    private Path g() {
        // RWX：改为先进先出（旧实现取 remainingTimeMs 最大的路径，长距离请求预算大 360ms、
        // 短距离只有 12ms，会一直插队到短距离请求前面；排队路径不再靠超时阻塞兜底后，
        // 持续涌入的长请求会把短路径饿死，表现同样是「寻路停止」）。J 只由逻辑线程按到达顺序追加。
        if (this.J.isEmpty()) {
            throw new RuntimeException("Failed to find any paths");
        }
        Path path = this.J.remove(0);
        path.rwxQueued = false;
        return path;
    }

    private void b(Path path) {
        synchronized (this.K) {
            path.rwxQueued = true;
            this.J.add(path);
        }
    }

    private void h() {
        synchronized (this.K) {
            for (int rwxI = 0; rwxI < this.J.size(); rwxI++) {
                this.J.get(rwxI).rwxQueued = false;
            }
            this.J.clear();
        }
    }

    private void i() {
        synchronized (this.K) {
            while (!this.J.isEmpty()) {
                PathSolver pathSolverJ = j();
                if (pathSolverJ == null) {
                    break;
                }
                Path pathG = g();
                if (pathG.isSolved) {
                    continue;
                }
                if (!a(pathSolverJ, pathG)) {
                    // 求解器刚被自取线程占用：放回队列，继续找其它空闲求解器
                    b(pathG);
                    continue;
                }
            }
        }
    }

    /**
     * RWX：求解线程空闲时直接从队列取下一个路径（自取任务）。
     *
     * <p>旧实现只在逻辑线程每 tick 的 i() 里派发，最多派发「求解器数」条（通常 2 条）。
     * 大场面一帧涌入几百条寻路请求时队列越积越长，而排队路径又不再靠超时阻塞兜底，
     * 单位会拿着 aU 一直等不到路径，表现就是「单位寻路停止」。
     * 与逻辑线程派发共用 K 锁，避免同一求解器被重复指派。
     */
    public boolean rwxAssignNextTo(PathSolver solver) {
        synchronized (this.K) {
            while (!this.J.isEmpty()) {
                Path p = g();
                if (p.isSolved) {
                    continue;
                }
                if (!solver.s) {
                    b(p);
                    return false;
                }
                synchronized (p) {
                    if (!p.isSolved) {
                        solver.a(p);
                        solver.a();
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private PathSolver j() {
        for (PathSolver pathSolver : this.H) {
            if (pathSolver.s) {
                return pathSolver;
            }
        }
        return null;
    }

    public void a(Path path) {
        PathSolver pathSolverJ;
        if (!path.isSolved) {
            while (true) {
                synchronized (this.G) {
                    pathSolverJ = j();
                    if (pathSolverJ != null) {
                        break;
                    } else {
                        try {
                            this.G.wait(2000L);
                        } catch (InterruptedException e2) {
                        }
                    }
                }
            }
            // RWX：求解器可能在 j() 与绑定之间被自取线程占用，需要重试
            while (!a(pathSolverJ, path)) {
                synchronized (this.G) {
                    while ((pathSolverJ = j()) == null) {
                        try {
                            this.G.wait(2000L);
                        } catch (InterruptedException e2) {
                        }
                    }
                }
            }
        }
        boolean z = false;
        long currentTimeMillis = GameEngine.getCurrentTimeMillis();
        while (true) {
            synchronized (this.G) {
                if (path.c()) {
                    break;
                }
                z = true;
                i();
                try {
                    this.G.wait(2000L);
                } catch (InterruptedException e3) {
                }
            }
            if (!z && b) {
                GameEngine.log("PathEngine", "We were blocked path(" + path.pathId + ") for:" + (GameEngine.getCurrentTimeMillis() - currentTimeMillis));
                return;
            }
        }
        if (!z) {
        }
    }

    /** RWX：绑定路径到空闲求解器并唤醒；返回 false 表示求解器刚被占用（调用方需重试/回队）。 */
    private boolean a(PathSolver pathSolver, Path path) {
        synchronized (this.K) {
            if (!pathSolver.s) {
                return false;
            }
            synchronized (path) {
                if (!path.isSolved) {
                    pathSolver.a(path);
                    pathSolver.a();
                }
            }
            return true;
        }
    }
}
