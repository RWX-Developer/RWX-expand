package com.corrodinggames.rts.game;

import com.corrodinggames.rts.R;
import com.corrodinggames.rts.game.ai.AIController;
import com.corrodinggames.rts.game.map.MapLoadException;
import com.corrodinggames.rts.game.map.TileMap;
import com.corrodinggames.rts.game.units.*;
import com.corrodinggames.rts.game.units.custom.ConfigParseException;
import com.corrodinggames.rts.game.units.custom.CustomUnit;
import com.corrodinggames.rts.game.units.custom.CustomUnitConfig;
import com.corrodinggames.rts.game.units.custom.CustomUnitConfigParser;
import com.corrodinggames.rts.game.units.management.UnitSpatialIndex;
import com.corrodinggames.rts.gameFramework.*;
import com.corrodinggames.rts.gameFramework.GameObject;
import com.corrodinggames.rts.gameFramework.audio.SoundEngine;
import com.corrodinggames.rts.gameFramework.debug.DebugServer;
import com.corrodinggames.rts.gameFramework.effects.BuildPreview;
import com.corrodinggames.rts.gameFramework.effects.CloudRenderer;
import com.corrodinggames.rts.gameFramework.effects.EffectEmitter;
import com.corrodinggames.rts.gameFramework.effects.EffectManager;
import com.corrodinggames.rts.gameFramework.file.FileHelper;
import com.corrodinggames.rts.gameFramework.graphics.GraphicsEngine;
import com.corrodinggames.rts.gameFramework.graphics.Texture;
import com.corrodinggames.rts.gameFramework.local.Locale;
import com.corrodinggames.rts.gameFramework.mod.ModManager;
import com.corrodinggames.rts.gameFramework.network.NetworkEngine;
import com.corrodinggames.rts.gameFramework.path.PathEngine;
import com.corrodinggames.rts.gameFramework.stats.StatGroup;
import com.corrodinggames.rts.gameFramework.stats.StatType;
import com.corrodinggames.rts.gameFramework.steam.DisabledSteamEngine;
import com.corrodinggames.rts.gameFramework.ui.GameUI;
import com.corrodinggames.rts.gameFramework.ui.Minimap;
import com.corrodinggames.rts.gameFramework.utility.*;
import io.github.rwx.AppMetadataBridge;
import io.github.rwx.PlatformBridge;
import io.github.rwx.geometry.Rect;
import io.github.rwx.geometry.RectF;
import io.github.rwx.mod.CommandQueue;
import io.github.rwx.mod.UnitEventRuntime;
import io.github.rwx.mod.impl.ModScheduler;
import io.github.rwx.mod.registry.UiRegistry;
import io.github.rwx.platform.CoreGameView;
import io.github.rwx.render.canvas.ArgbColor;
import io.github.rwx.render.canvas.Paint;
import io.github.rwx.render.canvas.Typeface;
import io.github.rwx.ui.InGameMenuController;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.Timer;
import java.util.concurrent.ConcurrentLinkedQueue;

/* JADX INFO: renamed from: com.corrodinggames.rts.game.i */
/* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/game/i.class */
public class GameLogic extends GameEngine {

    /* JADX INFO: renamed from: a */
    public static String gameVersionName;

    /* JADX INFO: renamed from: b */
    public static boolean isCheatingEnabled;

    /* JADX INFO: renamed from: c */
    public static boolean isSandboxEnabled;

    /* JADX INFO: renamed from: d */
    int allUnitsChecksum;

    /* JADX INFO: renamed from: e */
    public float densityScaleMultiplier;

    /* JADX INFO: renamed from: f */
    public static String safeModeReasonText = null;

    /* JADX INFO: renamed from: i */
    public boolean hasStartedBenchmarkTrace;

    /* JADX INFO: renamed from: j */
    public int cleanupCounter;

    /* JADX INFO: renamed from: k */
    public ConcurrentLinkedQueue gameThreadRunnableQueue;

    public transient Runnable worldFrameRenderedListener;

    Paint l;

    /* JADX INFO: renamed from: m */
    Paint fpsPaint;

    Paint n;

    Paint o;

    Paint p;

    /* JADX INFO: renamed from: q */
    int fpsAccumulator;

    /* JADX INFO: renamed from: r */
    int fpsFrameCounter;

    /* JADX INFO: renamed from: s */
    int fps;

    /* JADX INFO: renamed from: t */
    float averageFrameTime;

    /* JADX INFO: renamed from: u */
    public String fpsString;

    Rect v;

    public ArrayList w;

    Paint x;

    Paint y;

    Paint z;

    public Paint A;

    /* JADX INFO: renamed from: B */
    public GameStateData gameStateData;

    /* JADX INFO: renamed from: C */
    public GameStateManager gameStateManager;

    /* JADX INFO: renamed from: D */
    public CloudRenderer cloudRenderer;

    GameObject E;

    /* JADX INFO: renamed from: F */
    boolean hasCheckedSafeMode;

    /* JADX INFO: renamed from: G */
    float accumulator;

    /* JADX INFO: renamed from: H */
    public float speedMultiplier;

    public float I;

    /* JADX INFO: renamed from: J */
    public float lastDelta;

    /* JADX INFO: renamed from: K */
    FrameBufferHelper postBaseBuffer;

    /* JADX INFO: renamed from: L */
    FrameBufferHelper postDisplacementBuffer;

    /* JADX INFO: renamed from: M */
    boolean postProcessingFailed;

    /* JADX INFO: renamed from: N */
    GraphicsEngine previousRenderGraphicsEngine;

    GraphicsEngine waterTextureBackend;

    /* JADX INFO: renamed from: O */
    Texture waterCloudTexture;

    /* JADX INFO: renamed from: P */
    Texture waterLayer1Texture;

    /* JADX INFO: renamed from: Q */
    Texture waterLayer2Texture;

    /* JADX INFO: renamed from: R */
    float waterAnimationTimer;

    /* JADX INFO: renamed from: S */
    Rect waterRect;

    /* JADX INFO: renamed from: T */
    RectF waterRectF;

    public Texture U;

    public Texture V;

    /* JADX INFO: renamed from: W */
    GameObjectArrayList renderList;
    /** RWX：渲染线程逐帧收集用的快照缓冲，复用避免每帧 new 一次；按需扩容。 */
    GameObject[] rwxDrawSnapshot = new GameObject[0];

    /* JADX INFO: renamed from: X */
    GameObjectArrayList renderListBuffer;

    public ArrayList Z;

    public ArrayList aa;

    /* JADX INFO: renamed from: ab */
    Timer gameTimer;

    boolean ac;

    /* JADX INFO: renamed from: ad */
    Object initLock;

    /* JADX INFO: renamed from: ae */
    int menuLoadFailureCount;

    /* JADX INFO: renamed from: af */
    BaseUnit cameraFocusUnit;

    /* JADX INFO: renamed from: ag */
    BaseUnit nextCameraFocusUnit;

    /* JADX INFO: renamed from: ah */
    float cameraFocusTransition;

    /* JADX INFO: renamed from: ai */
    boolean isCameraFocusing;

    public GameLogic() {
        super();
        this.densityScaleMultiplier = 1.0f;
        this.hasStartedBenchmarkTrace = false;
        this.cleanupCounter = 0;
        this.gameThreadRunnableQueue = new ConcurrentLinkedQueue();
        this.fpsAccumulator = 0;
        this.fpsFrameCounter = 0;
        this.fps = 0;
        this.averageFrameTime = 16.0f;
        this.fpsString = "0fps";
        this.v = new Rect();
        this.w = new ArrayList();
        this.A = new Paint();
        this.cloudRenderer = new CloudRenderer();
        this.accumulator = 0.0f;
        this.speedMultiplier = 1.0f;
        this.waterAnimationTimer = 0.0f;
        this.waterRect = new Rect();
        this.waterRectF = new RectF();
        this.U = null;
        this.V = null;
        this.renderList = new GameObjectArrayList("allOnScreenObjects");
        this.renderListBuffer = new GameObjectArrayList("allOnScreenObjectsDirty");
        this.Z = new ArrayList();
        this.aa = new ArrayList();
        this.initLock = new Object();
        this.menuLoadFailureCount = 0;
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: a */
    public boolean isMessageDisplayPersistent() {
        if (this.gameUI.isDraggingSelection) {
            return true;
        }
        if (this.platformCallbacks != null && this.platformCallbacks.b()) {
            return true;
        }
        return false;
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: a */
    public boolean shouldSkipUpdate(boolean z) {
        if (!z || this.replayEngine.j()) {
            if (this.gameUI.isDraggingSelection || this.isShowingDialog) {
                return true;
            }
            if (this.isStopped && !this.isMenuBackgroundMap) {
                return true;
            }
            if (this.exitGameThread && this.platformCallbacks != null && this.platformCallbacks.b()) {
                return true;
            }
        }
        if ((z && !this.networkEngine.gameHasBeenStarted) || this.networkEngine.shouldGameBePausedForPathfinding()) {
            return true;
        }
        return false;
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: b */
    public int getFps() {
        return this.fps;
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: c */
    public boolean isExtraSafeModeActive() {
        return this.isExtraSafeMode;
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: d */
    public boolean isExtraSafeModeLevel2Active() {
        return this.isExtraSafeModeLevel2;
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: a */
    public synchronized void init() {
        Log.debug("RustedWarfare", "--- ----------------- ----");
        Log.debug("RustedWarfare", "--- GameEngine:init() ----");
        Log.debug("RustedWarfare", "--- ----------------- ----");
        if (this.isInitialized) {
            Log.debug("RustedWarfare", "GameEngine init has already been called");
            return;
        }
        GameEngine.log("Version:" + getVersionNameWithSuffix());
        if (isSpaceGame() && getClass().equals(GameLogic.class)) {
            throw new RuntimeException("inSpace but class is:" + getClass());
        }
        if (GameEngine.isAndroidPlatform()) {
            System.gc();
        }
        loadLevel("Asset Index");
        this.assetIndex = new AssetIndex();
        long jA = PerformanceProfiler.a();
        this.performanceProfiler = new PerformanceProfiler(this);
        this.performanceProfiler.a(ProfilerSection.init_total);
        if (isNonAndroidVersion) {
            this.densityScaleRaw = 1.0f;
        } else {
            int widthPixels = this.currentScreenWidthPixels > 0.0f ? (int) this.currentScreenWidthPixels : 800;
            int heightPixels = this.currentScreenHeightPixels > 0.0f ? (int) this.currentScreenHeightPixels : 600;
            PlatformBridge bridge = org.koin.java.KoinJavaComponent.get(PlatformBridge.class);
            this.densityScaleRaw = bridge.getDisplayDensity();
            GameEngine.log("densityScaleRaw: " + this.densityScaleRaw);
            updateDensity(widthPixels, heightPixels);
        }
        this.densityScaleRaw *= this.densityScaleMultiplier;
        GameEngine.log("densityScaleRaw*densityScaleMultiplier: " + this.densityScaleRaw);
        if (GameEngine.detectDemoPackage()) {
            this.isDemo = true;
        }
        //this.gameObjectE = new Unit();
        this.isGameRecording = false;
        loadLevel("InputController");
        this.inputController = new InputController();
        this.inputController.a();
        loadLevel("SettingsEngine");
        this.settingsEngine = SettingsEngine.getInstance();
        this.settingsEngine.loadKeyBindingsFromPreferences();
        this.settingsEngine.loadMainExternalFolder(true);
        FileHelper.initialize();
        int i = 3;
        if (isIOSVersion) {
            i = 1;
        }
        if (this.settingsEngine.numIncompleteLoadAttempts > 1 || this.settingsEngine.numLoadsSinceRunningGameOrNormalExit > i) {
            this.isSafeMode = true;
            if (this.settingsEngine.numIncompleteLoadAttempts > 2 || this.settingsEngine.numLoadsSinceRunningGameOrNormalExit > 4) {
                this.settingsEngine.forceEnglish = true;
                this.isEnglishForcedBySafeMode = true;
            }
            if (this.settingsEngine.numIncompleteLoadAttempts > 3) {
                this.settingsEngine.newRender = false;
            }
            if (this.settingsEngine.numIncompleteLoadAttempts > 4 || this.settingsEngine.numLoadsSinceRunningGameOrNormalExit > 5) {
                GameEngine.log("Extra safe mode");
                this.isExtraSafeMode = true;
            }
            if (this.settingsEngine.numIncompleteLoadAttempts > 5) {
                GameEngine.log("Extra safe mode x2");
                this.isExtraSafeModeLevel2 = true;
            }
            if (this.settingsEngine.numIncompleteLoadAttempts > 6) {
                GameEngine.log("Extra safe mode x3");
                this.settingsEngine.newRender = false;
                this.settingsEngine.shaderEffects = false;
                this.settingsEngine.teamShaders = false;
            }
            if (this.settingsEngine.newRender && this.settingsEngine.numLoadsSinceRunningGameOrNormalExit > 15) {
                GameEngine.log("Disabling opengl mode");
                this.settingsEngine.newRender = false;
            }
            GameEngine.log("starting game in safe mode, numIncompleteLoadAttempts:" + this.settingsEngine.numIncompleteLoadAttempts + " numLoadsSinceRunningGameOrNormalExit:" + this.settingsEngine.numLoadsSinceRunningGameOrNormalExit);
        }
        if (isCommandLineMode) {
            this.isSafeMode = true;
            this.safeModeReason = "<forced by command line>";
        }
        if (isAutomatedTesting) {
            this.isSafeMode = true;
            this.isExtraSafeMode = true;
            this.isExtraSafeModeLevel2 = true;
            this.safeModeReason = "<forced by command line>";
        }
        this.settingsEngine.numLoadsSinceRunningGameOrNormalExit++;
        this.settingsEngine.numIncompleteLoadAttempts++;
        if (!this.settingsEngine.save() && isIOSVersion) {
            GameEngine.log("starting game in safe mode, failed to save settings");
            this.safeModeReason = "failing to write preferences data";
            this.isSafeMode = true;
        }
        DebugServer.a();
        this.screenScale = getScreenScale();
        GameEngine.log("densityScale(): " + this.screenScale);
        long jA2 = PerformanceProfiler.a();
        Locale.initialize();
        PerformanceProfiler.a("Locale.init took:", jA2);
        PlayerTeam.loadTeamColorSettings();
        this.l = new Paint();
        this.fpsPaint = new Paint();
        this.fpsPaint.a(255, 255, 255, 255);
        this.fpsPaint.a(true);
        updatePaintTextSize(this.fpsPaint, 16.0f);
        this.n = new Paint();
        this.n.a(255, 255, 255, 255);
        this.n.a(true);
        updatePaintTextSize(this.n, 16.0f);
        this.o = new Paint();
        this.o.a(100, 255, 0, 0);
        updatePaintTextSize(this.o, 16.0f);
        this.p = new Paint();
        this.p.a(100, 0, 255, 0);
        updatePaintTextSize(this.p, 16.0f);
        this.teamInfoPaint = new Paint();
        this.centeredPaint = new Paint();
        this.centeredPaint.a(Paint.Align.CENTER);
        this.centeredPaint.a(true);
        this.centeredPaint.a(Typeface.a(Typeface.c, 0));
        updatePaintTextSize(this.centeredPaint, 16.0f);
        this.loadingPaint = new Paint();
        this.loadingPaint.a(255, SlickToAndroidKeycodes.AndroidCodes.KEYCODE_TV_DATA_SERVICE, 255, SlickToAndroidKeycodes.AndroidCodes.KEYCODE_TV_DATA_SERVICE);
        this.loadingPaint.a(true);
        this.loadingPaint.a(Paint.Align.CENTER);
        updatePaintTextSize(this.loadingPaint, 18.0f);
        this.x = new Paint();
        this.x.b(-1);
        this.x.c(100);
        this.y = new Paint();
        this.y.b(-7829368);
        this.y.c(SlickToAndroidKeycodes.AndroidCodes.KEYCODE_TV_SATELLITE_SERVICE);
        this.y.a(Paint.Style.STROKE);
        this.y.a(1.0f);
        long jA3 = PerformanceProfiler.a();
        loadLevel("AudioEngine");
        SoundEngine.noop();
        this.soundEngine = new SoundEngine();
        this.soundEngine.loadSounds();
        PerformanceProfiler.a("AudioEngine took:", jA3);
        loadLevel("MusicController");
        this.musicManager = new MusicManager();
        this.musicManager.init();
        if (GameEngine.graphicsEngine != null) {
            log("init(): using Graphics instance");
            this.renderGraphicsEngine = GameEngine.graphicsEngine;
        } else {
            this.renderGraphicsEngine = org.koin.java.KoinJavaComponent.get(GraphicsEngine.class);
        }
        loadLevel("graphics.init");
        FileChangeEngine.a();
        loadLevel("Fonts");
        refreshPaintSizeTrackers();
        loadLevel("effects.init");
        this.effectManager = new EffectManager();
        this.effectManager.loadContent();
        loadLevel("minimapHandler");
        this.minimap = new Minimap();
        this.minimap.init();
        this.minimap.bindGraphicsBackend(this.renderGraphicsEngine);
        TileMap.layerBufferManager.bindGraphicsBackend(this.renderGraphicsEngine);
        if (screenSize != null) {
            GameEngine.log("We have an initial screen size, can do early setup of image buffers");
            loadLevel("Map Buffers");
            updateWindowResolution(screenSize.worldX, screenSize.worldY);
            updateCameraSystem();
            TileMap.initSoftFogFading();
            TileMap.updateLayerBuffers();
            this.minimap.createImageBuffers();
            if (GameEngine.isPostProcessingSupported()) {
                loadLevel("Setting up postprocessing");
                if (!setupPostProcessing()) {
                    GameEngine.log("Failed to setup postprocessing");
                }
            }
        }
        loadLevel("PathEngine");
        this.pathfindingEngine = new PathEngine();
        loadLevel("GroupController");
        this.formationEngine = new FormationEngine();
        loadLevel("CollisionEngine");
        this.collisionEngine = new CollisionEngine();
        loadLevel("InterfaceEngine");
        this.gameUI = new GameUI();
        this.gameUI.initializeUIResources();
        this.gameStateManager = GameStateManager.c();
        loadLevel("NetworkEngine");
        this.networkEngine = new NetworkEngine();
        this.networkEngine.updateAIDifficulty();
        loadLevel("StatsHandler");
        this.gameStatistics = new GameStatistics();
        loadLevel("ModEngine");
        this.modManager = new ModManager();
        io.github.rwx.p2p.transfer.TransferRecovery.beforeInitialScanOrReset(this);
        this.modManager.loadAndApply();
        if (this.isSafeMode) {
            this.modManager.disableAllMods();
        }
        loadLevel("CommandController");
        this.commandController = new CommandController();
        loadLevel("GameSaver");
        this.gameSaver = new GameSaver();
        loadLevel("ReplayEngine");
        this.replayEngine = new ReplayEngine();
        loadLevel("UnitGeoIndex");
        this.unitSpatialIndex = new UnitSpatialIndex();
        loadLevel("Precalculating map fog");
        TileMap.buildFogSmoothAtlas(this.renderGraphicsEngine);
        loadLevel("ScorchMark.load");
        ScorchMark.b();
        loadLevel("Projectile.load");
        Projectile.c();
        loadLevel("Emitter.load");
        EffectEmitter.initFireEffects();
        loadLevel("Unit.loadAllUnits");
        long jA4 = PerformanceProfiler.a();
        BaseUnit.loadAllUnits();
        PerformanceProfiler.a("loadAllUnits took:", jA4);
        loadLevel("Loading custom unit data");
        long jA5 = PerformanceProfiler.a();
        CustomUnitConfigParser.loadAllCustomUnitsAndMods();
        loadLevel("getAllUnitsChecksum");
        PerformanceProfiler.a("CustomUnits took:", jA5);
        long jA6 = PerformanceProfiler.a();
        this.allUnitsChecksum = BaseUnit.bM();
        PerformanceProfiler.a("allUnitsChecksum took:", jA6);
        this.z = new Paint();
        this.z.a(50, 255, 255, 255);
        onInitialContentLoaded();
        if (GameEngine.isAndroidPlatform()) {
            System.gc();
        }
        this.isInitialized = true;
        GameEngine.log("Init completed");
        PerformanceProfiler.a("Loading took:", jA);
        this.performanceProfiler.b(ProfilerSection.init_total);
        this.performanceProfiler.a(true, true);
        long jA7 = PerformanceProfiler.a();
        loadLevel("Loading map data");
        if (!GameEngine.isMenuBackgroundDisabled) {
            loadMenuBackground();
        }
        PerformanceProfiler.a("loadAMenuMap took:", jA7);
        loadLevel("Last setup");
        setupANRWatchdog();
        this.networkEngine.m();
        loadLevel("init complete");
        if (isUnitImageGenerationMode) {
            UnitTypeEnum.loadUnitTypeImages();
            System.exit(0);
        }
        if (isUnitValidationMode) {
            UnitTypeEnum.loadAllUnitTypes();
            System.exit(0);
        }
        this.isGameMinimized = true;
    }

    /* JADX INFO: renamed from: a */
    public void updateDensity(int i, int i2) {
        float fDistance = Utility.distance(0.0f, 0.0f, i, i2) / 1131.0f;
        GameEngine.log("defaultViewpointZoomDensity: " + fDistance);
        if (fDistance < 0.5f) {
            fDistance = 0.5f;
        }
        if (fDistance > 3.0f) {
            fDistance = 3.0f;
        }
        GameEngine.log("defaultViewpointZoomDensity after limit: " + fDistance);
        this.densityZoomScale = 1.0f;
        if (Utility.abs(fDistance - 1.0f) > 0.1d) {
            this.densityZoomScale = fDistance;
            if (this.densityZoomScale > 2.0f) {
                this.densityZoomScale = 2.0f;
            }
            if (this.densityZoomScale < 0.5f) {
                this.densityZoomScale = 0.5f;
            }
            this.zoom = this.targetZoom * this.densityZoomScale;
        }
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: e */
    public void stopAndReset() {
        stopGameThreadIfNotInGameThread();
        resetFlags();
    }

    /* JADX INFO: renamed from: f */
    public void resetFlags() {
        resetGame(false);
        this.hasLoadedLevel = false;
        this.isMenuBackgroundMap = false;
        this.exitGameThread = false;
        this.isShowingDialog = false;
        this.gameUI.isDraggingSelection = false;
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: a */
    public synchronized void loadGame(boolean z, GameMode gameMode) {
        stopGameThreadIfNotInGameThread();
        loadLevel(z, false, gameMode);
    }

    // RWX 2026-12-24 阶段3：loadLevel 实现已抽至 LevelLoader，此处保留覆写入口委托，调用方零改动。
    public final LevelLoader levelLoader = new LevelLoader(this);

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    public void loadLevel(boolean z, boolean z2, GameMode gameMode) {
        this.levelLoader.loadLevel(z, z2, gameMode);
    }

    /** RWX 阶段3：供 LevelLoader 触发 gameThread.a()（gameThread 为 protected，跨包不可直接访问）。 */
    void rwxNotifyGameThread() {
        if (this.gameThread != null) {
            this.gameThread.a();
        }
    }

    /* JADX INFO: renamed from: aG */
    void selectAnyOnScreenBuilder() {
        this.gameUI.clearSelection();
        for (BaseUnit baseUnit : BaseUnit.bE) {
            if (baseUnit.team == this.playerTeam && (baseUnit instanceof OrderableUnit) && baseUnit.canMove() && baseUnit.isVisibleOnScreen() && baseUnit.isAlive() && !baseUnit.u() && !baseUnit.t()) {
                GameEngine.log("selectAnyOnScreenBuilder: found builder");
                this.gameUI.selectUnit(baseUnit);
                return;
            }
        }
        GameEngine.log("selectAnyOnScreenBuilder: no builder found");
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: g */
    public void clearAllObjects() {
        TransactionalArrayList<GameObject> transactionalArrayListDK = GameObject.dK();
        Iterator it = transactionalArrayListDK.iterator();
        while (it.hasNext()) {
            ((GameObject) it.next()).removeForWorldReset();
        }
        BaseUnit.getGlobalUnitList();
        GameObject.dK();
        int size = transactionalArrayListDK.size();
        if (size != 0) {
            GameEngine.logErrorColored("SHOULD_NOT_HAPPEN: we still had " + size + " objects in gameObjectListForLogic after removeAll");
            for (GameObject gameObject : transactionalArrayListDK) {
                String unitShortName = "Object: " + gameObject.objectId;
                if (gameObject instanceof BaseUnit baseUnit1) {
                    unitShortName = (baseUnit1).getUnitShortName();
                }
                GameEngine.logErrorColored("Remaining object: " + unitShortName);
            }
            if (GameEngine.getInstance().isMissionActive()) {
                throw new RuntimeException("We still had " + size + " objects in gameObjectListForLogic after removeAll");
            }
        }
        BaseUnit.getGlobalUnitList().clear();
        GameObject.dK().clear();
        CustomUnit.dD();
        this.renderList.clear();
    }

    /* JADX INFO: renamed from: b */
    public void resetGame(boolean z) {
        synchronized (this.gameStateLock) {
            if (this.activeGameView != null) {
                this.activeGameView.onSizeChanged();
            }
            this.isLoading = false;
            if (!z) {
                this.replayEngine.g();
            }
            this.pathfindingEngine.c();
            clearAllObjects();
            if (!isPC()) {
                this.musicManager.pause();
            }
            this.effectManager.setBitmapQuality(z);
            if (this.tileMap != null) {
                this.tileMap.clearAllMapData();
                this.tileMap = null;
            }
            if (this.missionEngine != null) {
                this.missionEngine = null;
            }
            if (this.unitSpatialIndex != null) {
                this.unitSpatialIndex.b();
            }
            this.cameraFocusUnit = null;
            this.nextCameraFocusUnit = null;
            this.cleanupCounter = 0;
            PlayerTeam.resetSpecialTeamStates();
            setupTeamStats(StatType.none, StatGroup.player);
        }
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: a */
    public void gameLoop(float f, int i) throws ConfigParseException, IOException {
        io.github.rwx.probe.RwxFullProbe.beginFrame(this.currentTick, i);
        synchronized (this.gameStateLock) {
            runGameLoopFrame(f, i);
        }
    }

    /* JADX WARN: Finally extract failed */
    /* JADX WARN: Removed duplicated region for block: B:314:0x0948 A[EXC_TOP_SPLITTER, SYNTHETIC] */
    /* JADX INFO: renamed from: b */
    public void runGameLoopFrame(float float1, int integer) throws IOException, ConfigParseException {
        rwxPreFrameTasks(float1);
        if (this.activeGameView.isActive()) {
            this.performanceProfiler.a(ProfilerSection.update);

            while (this.gameThreadRunnableQueue.peek() != null) {
                Runnable var3 = (Runnable) this.gameThreadRunnableQueue.poll();
                var3.run();
            }

            if (!this.hasLoadedLevel) {
                if (!this.isStopped) {
                    Log.debug("RustedWarfare", "game running without a loaded level!!!");
                    this.stopAndClose();

                    try {
                        Thread.sleep(10L);
                    } catch (InterruptedException var21) {
                        var21.printStackTrace();
                    }
                }
            } else {
                this.isLoading = true;
                rwxCheckSafeModeOnce();

                if (!this.isMenuBackgroundMap && this.hasLoadedLevel && this.settingsEngine.numLoadsSinceRunningGameOrNormalExit != 0) {
                    this.settingsEngine.numLoadsSinceRunningGameOrNormalExit = 0;
                    this.settingsEngine.save();
                }

                rwxUpdateCameraAndScroll(float1);
                float1 = rwxClampDelta(float1);

                this.renderTimeMillis = (int) (this.renderTimeMillis + float1 * 16.666666F);
                this.updateCameraFocus(float1);
                rwxUpdateFps(integer);
                rwxUpdateInputAndCamera(float1);
                rwxStepSimulation(float1);
                rwxPostUpdateAndDraw(float1);
                rwxHandleAdvanceAfterGameEnd();
                rwxMaybeStartBenchmarkTrace();
                rwxEndOfFrame();
            }
        }
    }

    private void rwxPreFrameTasks(float float1) {
                if (this.currentTick == 2) {
                    this.probeLowMemory();
                } else if (this.currentTick % 10000 == 0 && this.currentTick != 0) {
                    this.probeLowMemory();
                }

                if (isGameThreadActive && !this.hasLoggedHighNativeHeapUsage && isAndroidPlatform() && Debug.getNativeHeapAllocatedSize() > 209715200L) {
                    GameEngine.log("getNativeHeapAllocatedSize: " + Utility.formatByteSize((int) Debug.getNativeHeapAllocatedSize()));
                    this.hasLoggedHighNativeHeapUsage = true;
                }

                this.showMemoryWarningsIfNeeded();
                this.recurringGameThreadTasks.a();
                this.pendingGameThreadTasks.b();
                this.performanceProfiler.a(ProfilerSection.total);
                this.networkEngine.b(float1);
                this.activeGameView = this.pendingGameView;
    }

    private void rwxCheckSafeModeOnce() {
                        if (!this.hasCheckedSafeMode && this.currentTick > 5) {
                            this.hasCheckedSafeMode = true;
                            boolean var25 = false;
                            if (this.settingsEngine.numIncompleteLoadAttempts > 1) {
                                var25 = true;
                            }

                            this.settingsEngine.numIncompleteLoadAttempts = 0;
                            if (this.isSafeMode) {
                                this.settingsEngine.numLoadsSinceRunningGameOrNormalExit = 0;
                            }

                            this.settingsEngine.save();
                            if (this.isSafeMode && (this.isEnglishForcedBySafeMode || this.modManager.getStorageModsCount() > 0)) {
                                if (this.safeModeReason != null) {
                                    this.showMessageBox("Safe mode", "Started game in safe mode due to " + this.safeModeReason + ". Mods have been disabled.");
                                } else if (var25) {
                                    this.showMessageBox("Safe mode", "Started game in safe mode due to failed loading attempts. Mods have been disabled.");
                                } else {
                                    this.showMessageBox("Safe mode", "Started game in safe mode due to multiple loads without starting a game or exiting. Mods have been disabled.");
                                }
                            }
                        }
    }

    private void rwxUpdateCameraAndScroll(float float1) throws IOException {
                        this.gameSaver.updateAutosaveTimer();
                        float var26 = this.targetZoom * this.densityZoomScale;
                        if (var26 != this.zoom) {
                            float var4 = this.mouseX / this.zoom + this.viewpointX;
                            float var5 = this.mouseY / this.zoom + this.viewpointY;
                            this.zoom = var26;
                            this.updateCameraSystem();
                            if (this.shouldRecenterZoomOnPointer) {
                                float var6 = this.mouseX / this.zoom + this.viewpointX;
                                float var7 = this.mouseY / this.zoom + this.viewpointY;
                                this.setViewpoint(this.viewpointX - (var6 - var4), this.viewpointY - (var7 - var5));
                                this.shouldRecenterZoomOnPointer = false;
                            }
                        }

                        if (this.scrollDeltaX != 0.0F || this.scrollDeltaY != 0.0F) {
                            float var27 = 3.0F * float1;
                            float var34 = 0.0F;
                            if (this.scrollDeltaX > 0.0F) {
                                var34 = Utility.min(this.scrollDeltaX, var27);
                            }

                            if (this.scrollDeltaX < 0.0F) {
                                var34 = Utility.max(this.scrollDeltaX, -var27);
                            }

                            var34 += 0.15F * this.scrollDeltaX;
                            float var37 = 0.0F;
                            if (this.scrollDeltaY > 0.0F) {
                                var37 = Utility.min(this.scrollDeltaY, var27);
                            }

                            if (this.scrollDeltaY < 0.0F) {
                                var37 = Utility.max(this.scrollDeltaY, -var27);
                            }

                            var37 += 0.15F * this.scrollDeltaY;
                            if (Utility.abs(this.scrollDeltaX) <= var27) {
                                var34 = this.scrollDeltaX;
                                this.scrollDeltaX = 0.0F;
                            } else {
                                this.scrollDeltaX -= var34;
                            }

                            if (Utility.abs(this.scrollDeltaY) <= var27) {
                                var37 = this.scrollDeltaY;
                                this.scrollDeltaY = 0.0F;
                            } else {
                                this.scrollDeltaY -= var37;
                            }

                            this.viewpointX += var34;
                            this.viewpointY += var37;
                            this.setViewpoint(this.viewpointX, this.viewpointY);
                            this.clampCameraPosition();
                        }

                        if (this.wasPaused != this.isPaused) {
                            this.updateCameraSystem();
                        }
    }

    private float rwxClampDelta(float float1) {
                        if (float1 > 3.0F) {
                            float1 = 3.0F;
                        }

                        if (float1 < 0.0F) {
                            float1 = 0.0F;
                        }

                        if (this.gameSpeedMultiplier >= 0.0F) {
                            float1 = this.gameSpeedMultiplier;
                        }
                return float1;
    }

    private void rwxUpdateFps(int integer) {
                        this.fpsAccumulator += integer;
                        this.fpsFrameCounter++;
                        if (this.fpsFrameCounter >= 40) {
                            if (this.fpsAccumulator == 0) {
                                this.fpsAccumulator = 1;
                            }

                            this.fps = (int) (this.fpsFrameCounter * 1000 / this.fpsAccumulator + 0.5F);
                            this.averageFrameTime = (float) this.fpsAccumulator / this.fpsFrameCounter;
                            this.fpsAccumulator = 0;
                            this.fpsFrameCounter = 0;
                            if (this.settingsEngine.showFps) {
                                this.fpsString = this.fps + "fps";
                            }
                        }
    }

    private void rwxUpdateInputAndCamera(float float1) {
                        this.processPendingInputEvents();

                        for (int var28 = 0; var28 < this.touchPointerEnabled.length; var28++) {
                            this.touchPointerEnabled[var28] = true;
                        }

                        this.rightMouseHoldTimer = Utility.moveTowardsZero(this.rightMouseHoldTimer, 0.1F * float1);
                        this.middleMouseHoldTimer = Utility.moveTowardsZero(this.middleMouseHoldTimer, 0.1F * float1);
                        this.rightMouseHoldTimer = Utility.clamp(this.rightMouseHoldTimer, 5.0F);
                        this.middleMouseHoldTimer = Utility.clamp(this.middleMouseHoldTimer, 5.0F);
                        this.gameUI.updateInput(float1);
                        this.clampCameraPosition();
                        TileMap.updateLayerBuffers();
    }

    private void rwxStepSimulation(float float1) throws IOException {
                        if (this.networkEngine.networkGameActive) {
                            float var29 = float1;
                            if (this.replayEngine.v != 1) {
                                var29 = float1 * this.replayEngine.v;
                            }

                            this.networkEngine.a(var29);
                            if (!this.shouldSkipUpdate(true) && !this.networkEngine.frameUpdateBlocked) {
                                this.accumulator += var29;

                                while (this.accumulator > this.networkEngine.getCurrentStepRate()) {
                                    if (this.networkEngine.shouldGameBePausedForPathfinding()) {
                                        this.networkEngine.frameUpdateBlocked = true;
                                        break;
                                    }

                                    this.accumulator = this.accumulator - this.networkEngine.getCurrentStepRate();
                                    this.networkEngine.a(this.networkEngine.getCurrentStepRate(), false);
                                    if (this.networkEngine.frameUpdateBlocked) {
                                        break;
                                    }

                                    this.update(this.networkEngine.getCurrentStepRate());
                                }

                                if (!this.networkEngine.isServer) {
                                    if (this.networkEngine.catchupFastForwardActive || this.networkEngine.catchupSpeedupActive) {
                                        if (this.networkEngine.catchupFastForwardActive && this.networkEngine.catchupSpeedupActive && this.currentTick < this.networkEngine.nextBlockingFrame - this.networkEngine.commandFrameInterval - 5) {
                                            this.networkEngine.d("nearly within frame range");
                                            this.networkEngine.catchupFastForwardActive = false;
                                        }

                                        if (this.currentTick > this.networkEngine.nextBlockingFrame - 6) {
                                            this.networkEngine.d("we have back within frame range");
                                            this.networkEngine.catchupFastForwardActive = false;
                                            this.networkEngine.catchupSpeedupActive = false;
                                        }
                                    }

                                    if (!this.networkEngine.catchupSpeedupActive && this.currentTick < this.networkEngine.nextBlockingFrame - this.networkEngine.commandFrameInterval - 10) {
                                        this.networkEngine.d("we are slightly out of frame range, speeding up");
                                        this.networkEngine.catchupSpeedupActive = true;
                                    }

                                    if (!this.networkEngine.catchupFastForwardActive && this.currentTick < this.networkEngine.nextBlockingFrame - this.networkEngine.commandFrameInterval - 30) {
                                        this.networkEngine.d("we are out of frame range, fast forwarding (" + this.currentTick + "->" + this.networkEngine.nextBlockingFrame + ")");
                                        this.networkEngine.catchupFastForwardActive = true;
                                    }

                                    if (!this.networkEngine.catchupFastForwardActive && this.networkEngine.catchupSpeedupActive) {
                                        this.networkEngine.catchupSpeedupTimer += float1;
                                        if (this.networkEngine.catchupSpeedupTimer > this.networkEngine.getCurrentStepRate() * 3.0F) {
                                            this.networkEngine.catchupSpeedupTimer = 0.0F;
                                            this.networkEngine.a(this.networkEngine.getCurrentStepRate(), true);
                                            if (!this.networkEngine.frameUpdateBlocked) {
                                                this.update(this.networkEngine.getCurrentStepRate());
                                            }
                                        }
                                    }

                                    if (this.networkEngine.catchupFastForwardActive) {
                                        this.networkEngine.a(this.networkEngine.getCurrentStepRate(), true);
                                        if (!this.networkEngine.frameUpdateBlocked) {
                                            this.update(this.networkEngine.getCurrentStepRate());
                                        }
                                    }

                                    if (this.currentTick < this.networkEngine.nextBlockingFrame - 90) {
                                        this.networkEngine.a(this.networkEngine.getCurrentStepRate(), true);
                                        if (!this.networkEngine.frameUpdateBlocked) {
                                            this.update(this.networkEngine.getCurrentStepRate());
                                        }
                                    }

                                    if (this.currentTick < this.networkEngine.nextBlockingFrame - 120) {
                                        this.networkEngine.a(this.networkEngine.getCurrentStepRate(), true);
                                        if (!this.networkEngine.frameUpdateBlocked) {
                                            this.update(this.networkEngine.getCurrentStepRate());
                                        }
                                    }

                                    if (this.currentTick < this.networkEngine.nextBlockingFrame - 600) {
                                        this.networkEngine.a(this.networkEngine.getCurrentStepRate(), true);
                                        if (!this.networkEngine.frameUpdateBlocked) {
                                            this.update(this.networkEngine.getCurrentStepRate());
                                        }
                                    }
                                }
                            }
                        } else if (this.replayEngine.i()) {
                            float var30 = float1;
                            if (this.replayEngine.v != 1) {
                                var30 = float1 * this.replayEngine.v;
                            }

                            if (this.gameSpeed != 1.0F) {
                                var30 *= this.gameSpeed;
                            }

                            if (!this.shouldSkipUpdate(false)) {
                                this.accumulator += var30;

                                while (this.accumulator > this.networkEngine.getCurrentStepRate()) {
                                    this.accumulator = this.accumulator - this.networkEngine.getCurrentStepRate();
                                    if (this.networkEngine.shouldGameBePausedForPathfinding()) {
                                        break;
                                    }

                                    this.update(this.networkEngine.getCurrentStepRate());
                                }
                            }

                            if (this.accumulator > 100.0F) {
                                this.accumulator = 100.0F;
                            }

                            if (this.accumulator < 0.0F) {
                                this.accumulator = 0.0F;
                            }
                        } else if (!this.shouldSkipUpdate(false)) {
                            this.update(float1);
                        }
    }

    private void rwxPostUpdateAndDraw(float float1) {
                        if (this.shouldSkipUpdate(false)) {
                            try {
                                Thread.sleep(2L);
                            } catch (Exception var22) {
                            }
                        }

                        this.pathfindingEngine.a(float1);
                        this.soundEngine.clearPlayingSounds(float1);
                        this.musicManager.update(float1);
                        this.inputController.b();
                        DisabledSteamEngine.a().a(float1);
                        this.performanceProfiler.b(ProfilerSection.update);
                        this.performanceProfiler.a(ProfilerSection.draw);
                        if (!this.shouldSkipNextDraw) {
                            this.drawThreadSafe(float1);
                        }

                        this.shouldSkipNextDraw = false;
                        this.clearCurrentLoadingStatus();
                        this.performanceProfiler.b(ProfilerSection.draw);
    }

    private void rwxHandleAdvanceAfterGameEnd() {
                        if (this.shouldAdvanceAfterGameEnd) {
                            this.shouldAdvanceAfterGameEnd = false;
                            Integer var33 = getMapLevel(this.currentMapPath);
                            String var36 = null;
                            if (var33 != null) {
                                var36 = findNextLevel(this.currentMapPath);
                            }

                            if (this.networkEngine.networkGameActive) {
                                var36 = null;
                                // java.lang.Thread, java.lang.Runnable
                                new Thread(() -> GameLogic.this.networkEngine.disconnectNetworking("gotoNextLevel")).start();
                            }

                            if (var36 != null) {
                                GameEngine.log("gotoNextLevel: Loading next level: " + var36);
                                this.currentMapPath = var36;
                                this.gameUI.messageManager.clear();
                                this.loadLevel(true, false, GameMode.normal);
                            } else {
                                GameEngine.log("gotoNextLevel: No next level, finishing");
                                this.hasLoadedLevel = false;
                                InGameMenuController var40 = this.activeGameView.getInGameMenuController();
                                if (var40 != null) {
                                    var40.b();
                                    var40.m();
                                } else {
                                    GameEngine.log("gotoNextLevel: Error getInGameMenuController==null");
                                }
                            }
                        }
    }

    private void rwxMaybeStartBenchmarkTrace() {
                        if (!this.isStopped && this.isBenchmarking && !this.hasStartedBenchmarkTrace) {
                            log("starting method trace");
                            Debug.startMethodTracing("lukeTrace", 110000000);
                            this.hasStartedBenchmarkTrace = true;
                        }
    }

    private void rwxEndOfFrame() {
                        this.exitGameThread = true;
                        this.endOfFrameTasks.a();
                        this.performanceProfiler.b(ProfilerSection.total);
                        this.performanceProfiler.b();
    }


    /* JADX INFO: renamed from: com.corrodinggames.rts.game.i$a */
    /* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/game/i$a.class */
    class a extends Thread {
        a() {
        }

        @Override // java.lang.Thread, java.lang.Runnable
        public void run() {
            GameLogic.this.networkEngine.disconnectNetworking("gotoNextLevel");
        }
    }

    /* JADX INFO: renamed from: h */
    public void stopAndClose() {
        InGameMenuController surfaceHolder = this.activeGameView.getInGameMenuController();
        if (surfaceHolder != null) {
            if (!surfaceHolder.c()) {
                surfaceHolder.b();
                return;
            } else {
                GameEngine.logColored("stopAndClose: inGameActivity is isFinishing");
                return;
            }
        }
        GameEngine.logColored("stopAndClose: Error getInGameMenuController==null");
    }

    /* JADX INFO: renamed from: a */
    /** RWX：全局对象列表在更新途中被压缩的次数（应为 0；非 0 说明有直接 remove 的旁路） */
    public static long RWX_OBJECT_NULL_TAIL = 0;

    /** RWX：整轮扫描分批错频总开关。-Drwx.phaseSplit=1 开启（RWX_PHASE_SPLIT=1 同效）。 */
    static final boolean RWX_PHASE_SPLIT = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_PHASE_SPLIT", "rwx.phaseSplit", true);

    /**
     * RWX：单位对象更新「隔帧 + 补偿」。-Drwx.unitStride=N（默认 1＝每个单位每帧都更新）。
     *
     * 白话：把单位按编号分成 N 组，每帧只让其中一组更新，并且把这一帧的时长乘 N 补回去，
     * 所以单位速度、武器节奏在平均意义上不变，只是每个单位变成「每 N 帧动一次、动得远一点」。
     * 好处是每帧要跑的单位从 10000 降到 10000/N；代价是移动观感可能有一点顿,而且这是
     * 会改变模拟结果的开关（确定性仍在：只看 tick，不随机）。
     */
    static final int RWX_UNIT_STRIDE = rwxPropInt("RWX_UNIT_STRIDE", "rwx.unitStride", 1);
    static final int RWX_SPATIAL_STRIDE = rwxPropInt("RWX_SPATIAL_STRIDE", "rwx.spatialStride", 2);
    static final int RWX_COLLISION_STRIDE = rwxPropInt("RWX_COLLISION_STRIDE", "rwx.collisionStride", 2);
    static final int RWX_CUSTOM_STRIDE = rwxPropInt("RWX_CUSTOM_STRIDE", "rwx.customStride", 2);

    /** RWX：单位 LOD 分档命中数（每 600 tick 输出一次），用来验证降频到底覆盖了多少单位。 */
    private static int rwxLodHot, rwxLodWarm, rwxLodCold, rwxLodDeep;

    private static int rwxPropInt(String rwxFlagKey, String rwxPropKey, int rwxDef) {
        return io.github.rwx.probe.RwxFlags.getInt(rwxFlagKey, rwxPropKey, rwxDef, 1, 16);
    }

    public void update(float deltaSpeed) throws IOException {
        long rwxT = io.github.rwx.probe.RwxPerf.beginFrame();
        float f = rwxUpdatePreTick(deltaSpeed);
        if (rwxUpdateTickAndCheckOutcomeFence(f)) {
            return;
        }
        rwxUpdateModsTeamsAndFog(f);
        rwxT = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.COMMANDS, rwxT);
        BaseUnit.getGlobalUnitList();
        TransactionalArrayList transactionalArrayListDK = GameObject.dK();
        Object[] objArrB = transactionalArrayListDK.b();
        int size = transactionalArrayListDK.size();
        boolean zAy = isInNetworkOrReplay();
        f = rwxUpdateObjectLoop(f, objArrB, size, zAy);
        if (isInNetworkOrReplay() && f < 0.1f) {
            NetworkEngine.reportDesync("updateAllGame3: deltaSpeed:" + f + " frame:" + this.currentTick);
        }
        int pendingCount = rwxUpdatePendingObjects(f, transactionalArrayListDK);
        rwxT = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.OBJECTS, rwxT);
        rwxT = rwxUpdatePhaseSplitScans(rwxT, f);
        UnitEventRuntime.drain();
        rwxUpdateDeadUnitCleanup();
        rwxT = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.CUSTOM, rwxT);
        rwxT = rwxUpdateSubsystems(rwxT, f);
        io.github.rwx.probe.RwxPerf.stateSum(this.currentTick, this.networkEngine.stateChecksum);
        rwxLogPeriodicDiagnostics();
        this.gameStatistics.b();
        io.github.rwx.probe.RwxPerf.endFrame(rwxT, this.currentTick, transactionalArrayListDK.size(), System.identityHashCode(this));
        // RWX_FULL：只读计数，不改列表；pendingCount 是本帧开头抓到的快照长度。
        io.github.rwx.probe.RwxFullProbe.endLogic(
                this.currentTick,
                transactionalArrayListDK.size(),
                com.corrodinggames.rts.game.units.BaseUnit.bE.b,
                this.effectManager.activeEffectsCount,
                this.commandController.pendingCommands.size() + this.commandController.queuedCommands.size(),
                pendingCount,
                transactionalArrayListDK.completedOperations.size());
    }

    private float rwxUpdatePreTick(float deltaSpeed) throws IOException {
                if (isInNetworkOrReplay() && deltaSpeed < 0.1f) {
                    NetworkEngine.reportDesync("updateAllGame1: deltaSpeed:" + deltaSpeed + " frame:" + this.currentTick + " network.currentStepRate:" + this.networkEngine.getCurrentStepRate());
                }
                if (this.gameSpeed != 1.0f && !this.networkEngine.networkGameActive && !this.replayEngine.i()) {
                    deltaSpeed *= this.gameSpeed;
                }
                float f = deltaSpeed * this.speedMultiplier;
                this.I = f + 2.0f;
                this.lastDelta = f;
                { long t0 = io.github.rwx.probe.RwxPerf.now(); this.networkEngine.update(f); io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.C_NET, t0); }
                return f;
    }

    private boolean rwxUpdateTickAndCheckOutcomeFence(float f) throws IOException {
                int timeBeforeOutcomeFence = this.gameTimeMillis;
                boolean hadOutcomeFence = this.missionEngine != null && this.missionEngine.linkedWorldState != null
                        && this.missionEngine.linkedWorldState.isOutcomeFenced();
                this.gameTimeMillis = (int) (this.gameTimeMillis + (f * 16.666666f));
                { long t0 = io.github.rwx.probe.RwxPerf.now(); if (!hadOutcomeFence) CommandQueue.drain(); io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.C_DRAIN, t0); }
                { long t0 = io.github.rwx.probe.RwxPerf.now(); this.commandController.executeAllCommands(); io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.C_EXEC, t0); }
                { long t0 = io.github.rwx.probe.RwxPerf.now(); this.replayEngine.update(f); io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.C_REPLAY, t0); }
                this.currentTick++;
                boolean hasOutcomeFence = this.missionEngine != null && this.missionEngine.linkedWorldState != null
                        && this.missionEngine.linkedWorldState.isOutcomeFenced();
                if (hadOutcomeFence || hasOutcomeFence) this.gameTimeMillis = timeBeforeOutcomeFence;
                if (hasOutcomeFence) {
                    io.github.rwx.probe.RwxFullProbe.skipLogic("outcomeFence");
                    return true;
                }
                return false;
    }

    private void rwxUpdateModsTeamsAndFog(float f) {
                { long t0 = io.github.rwx.probe.RwxPerf.now(); ModScheduler.tick(); io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.C_MODS, t0); }
                { long t0 = io.github.rwx.probe.RwxPerf.now(); PlayerTeam.g(f); io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.C_TEAMSG, t0); }
                io.github.rwx.probe.RwxProbe.tick(this.currentTick);
                // RWX：经验库的峰值采样（内部每 60 tick 才遍历一次单位表）
                io.github.rwx.ai.learn.AiExperienceRecorder.sampleTick(this, this.currentTick);
                if (this.tileMap != null) {
                    { long t0 = io.github.rwx.probe.RwxPerf.now(); this.tileMap.updateFogLogicFrame(f); io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.C_FOG, t0); }
                }
                if (isInNetworkOrReplay() && f < 0.1f) {
                    NetworkEngine.reportDesync("updateAllGame2: deltaSpeed:" + f + " frame:" + this.currentTick);
                }
    }

    private float rwxUpdateObjectLoop(float f, Object[] objArrB, int size, boolean zAy) {
                for (int i = 0; i < size; i++) {
                    GameObject gameObject = (GameObject) objArrB[i];
                    // RWX：台架实测崩过一次（tick=341, java.lang.NullPointerException:
                    // "gameObject" is null）。机制：size 在循环外抓取，循环体内某个 update
                    // 直接压缩了这个列表（remove 会把尾部置 null），于是走到位移后的空洞。
                    // 压缩只会把 null 留在尾部，前面的条目全部还在原位，所以遇到 null 就是
                    // 到底了——break 与原意「只更新抓快照时存在的对象」一致，且两侧行为相同。
                    if (gameObject == null) {
                        // 压缩只把 null 留在尾部，前移不会把对象送进未来的下标，
                        // 所以跳过这一个槽位继续走，等价于「更新抓快照时存在的其余对象」。
                        RWX_OBJECT_NULL_TAIL++;
                        if ((RWX_OBJECT_NULL_TAIL & 63L) == 1L) {
                            io.github.rwx.probe.RwxPerf.out("RWX_OBJECT_NULL_TAIL n=" + RWX_OBJECT_NULL_TAIL + " tick=" + this.currentTick);
                        }
                        continue;
                    }
                    if (zAy && f != this.lastDelta) {
                        NetworkEngine.reportDesyncImportant("JIT bug detected, attempting to correct. before object:" + gameObject.objectId + " frame:" + this.currentTick + " deltaSpeed:" + f);
                        f = this.lastDelta;
                    }
                    if (!(gameObject instanceof BaseUnit baseUnit) || !(baseUnit).isTransferUnavailable()) {
                        if (RWX_UNIT_STRIDE > 1) {
                            // RWX：按 (对象编号 + 当前帧) 取模分组。同一个对象每 N 帧轮到一次，
                            // 不同对象错开在不同的帧，于是每帧只处理 1/N。
                            // delta 乘 N 是为了让「每 N 帧挪一次」的总位移和原来一致。
                            if (((int) (((long) this.currentTick) + gameObject.objectId)) % RWX_UNIT_STRIDE != 0) {
                                continue;
                            }
                            gameObject.update(f * RWX_UNIT_STRIDE);
                        } else if (gameObject instanceof OrderableUnit orderableUnit) {
                            // RWX：按单位自身热度的分档 LOD。热档（在动/有指令/有目标/掉血）每帧，
                            // 冷档（满血静止无指令）隔几帧。delta 累加补偿，平均速度不变。
                            OrderableUnit rwxOu = orderableUnit;
                            int rwxStride = rwxOu.rwxLodStride();
                            if (rwxStride > 1) {
                                if (rwxStride == 2) {
                                    rwxLodWarm++;
                                } else if (rwxStride > OrderableUnit.RWX_UNIT_LOD_MAX) {
                                    rwxLodDeep++;
                                } else {
                                    rwxLodCold++;
                                }
                                if (!rwxOu.rwxLodDue(this.currentTick, rwxStride)) {
                                    rwxOu.rwxLodAccumDelta += f;
                                    continue;
                                }
                                float rwxDelta = f + rwxOu.rwxLodAccumDelta;
                                rwxOu.rwxLodAccumDelta = 0.0f;
                                gameObject.update(rwxDelta);
                            } else {
                                rwxLodHot++;
                                // 由冷转热：丢弃累积量。冷档单位速度恒为 0，累积的是「静止时长」，
                                // 补进去会让它刚接到命令时瞬移一小段，观感更差。
                                if (rwxOu.rwxLodAccumDelta != 0.0f) {
                                    rwxOu.rwxLodAccumDelta = 0.0f;
                                }
                                gameObject.update(f);
                            }
                        } else {
                            gameObject.update(f);
                        }
                    }
                }
                return f;
    }

    private int rwxUpdatePendingObjects(float f, TransactionalArrayList transactionalArrayListDK) {
                Object[] pendingArray = transactionalArrayListDK.pendingOperations.a();
                int size2 = transactionalArrayListDK.pendingOperations.size();
                // 取 size 与数组长度的较小者：正常恒有 size<=length（add 会先扩容），
                // 竞态下若抓到旧引用而 size 已变大，也不会用旧数组越界访问。
                int pendingCount = Math.min(size2, pendingArray.length);
                // RWX：绝大多数 tick 没有待处理增删（pendingCount==0），原来也会 new 一个零长数组。
                if (pendingCount > 0) {
                    ListOperationEntry[] pendingSnapshot = new ListOperationEntry[pendingCount];
                    for (int i2 = 0; i2 < pendingCount; i2++) {
                        pendingSnapshot[i2] = (ListOperationEntry) pendingArray[i2];
                    }
                    for (int i2 = 0; i2 < pendingSnapshot.length; i2++) {
                        ListOperationEntry listOperationEntry = pendingSnapshot[i2];
                        if (listOperationEntry != null && listOperationEntry.operation == ListOperation.add) {
                            GameObject gameObject2 = (GameObject) listOperationEntry.value;
                            if (gameObject2 != null && !gameObject2.isDestroyed && (!(gameObject2 instanceof BaseUnit baseUnit) || !(baseUnit).isTransferUnavailable())) {
                                gameObject2.update(f);
                            }
                        }
                    }
                }
                return pendingCount;
    }

    private long rwxUpdatePhaseSplitScans(long rwxT, float f) {
                boolean rwxPhaseOn = RWX_PHASE_SPLIT;
                int rwxTick = this.currentTick;
                if (!rwxPhaseOn || (rwxTick % RWX_SPATIAL_STRIDE) == 0) {
                    this.unitSpatialIndex.a();
                }
                rwxT = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.SPATIAL, rwxT);
                if (!rwxPhaseOn || (rwxTick % RWX_COLLISION_STRIDE) == 0) {
                    OrderableUnit.updateAllUnitCollisions(rwxPhaseOn ? f * RWX_COLLISION_STRIDE : f);
                }
                rwxT = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.COLLISION, rwxT);
                if (!rwxPhaseOn || (rwxTick % RWX_CUSTOM_STRIDE) == 0) {
                    float rwxCustomDelta = rwxPhaseOn ? f * RWX_CUSTOM_STRIDE : f;
                    CustomUnit.s(rwxCustomDelta);
                    CustomUnit.a(rwxCustomDelta, 0);
                }
                return rwxT;
    }

    private void rwxUpdateDeadUnitCleanup() {
                this.cleanupCounter++;
                if (this.cleanupCounter >= 1000) {
                    this.cleanupCounter = 0;
                    int i3 = 0;
                    for (BaseUnit baseUnit : BaseUnit.getGlobalUnitList()) {
                        if (baseUnit.isDead && !(baseUnit instanceof Tree)) {
                            i3++;
                        }
                    }
                    if (i3 > 70) {
                        for (BaseUnit baseUnit2 : BaseUnit.getGlobalUnitList()) {
                            if ((baseUnit2 instanceof BaseUnit) && baseUnit2.isDead && !(baseUnit2 instanceof Tree) && baseUnit2.unitCreationTime < this.gameTimeMillis - 30000 && i3 > 70) {
                                baseUnit2.remove();
                                i3--;
                            }
                        }
                    }
                }
    }

    private long rwxUpdateSubsystems(long rwxT, float f) {
                PlayerTeam.updateAllTeams(f);
                rwxT = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.TEAMS, rwxT);
                this.performanceProfiler.b(ProfilerSection.update_all_team_and_ai);
                BuildPreview.updateAll(f);
                this.effectManager.update(f);
                rwxT = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.FX_MGR, rwxT);
                this.cloudRenderer.update(f);
                GameViewUtils.a(f);
                if (this.missionEngine != null) {
                    this.missionEngine.c(f);
                }
                this.formationEngine.a(f);
                rwxT = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.EFFECTS, rwxT);
                this.minimap.update(f);
                rwxT = io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.MINIMAP, rwxT);
                this.pathfindingEngine.b(f);
                if (this.teamStats != null) {
                    this.teamStats.update();
                }
                return rwxT;
    }

    private void rwxLogPeriodicDiagnostics() {
                if (this.currentTick % 600 == 0) {
                    rwxLogIndicatorDiag();
                    GameEngine.log("RWX_LOD tick=" + this.currentTick
                            + " hot=" + rwxLodHot + " warm=" + rwxLodWarm + " cold=" + rwxLodCold
                            + " deep=" + rwxLodDeep
                            + " lod=" + (OrderableUnit.RWX_UNIT_LOD ? OrderableUnit.RWX_UNIT_LOD_MAX : 0)
                            + " deepMax=" + OrderableUnit.RWX_UNIT_LOD_DEEP
                            + " deepIdle=" + OrderableUnit.RWX_UNIT_LOD_DEEP_IDLE
                            + " tSkip=" + CustomUnit.rwxTrigSkipped
                            + " tEval=" + io.github.rwx.probe.RwxPerf.trigEvalTick);
                    io.github.rwx.probe.RwxFullProbe.out("RWX_AI_ADJUDICATE " + com.corrodinggames.rts.game.ai.AiAdjudicator.stats());
                    // RWX 2026-12-20：每玩家完整队列计入（所有玩家都记，含已灭亡/非 AI；逐工厂/建造者明细 + 实际单位清单）
                    io.github.rwx.ai.AiQueueAccounting.dumpIfNeeded(this);
                    // RWX 2026-12-20：下单校对器汇总——**按玩家分别输出**（范围限定在本玩家，不混所有 AI 的订单）
                    for (int rwxOrderT = 0; rwxOrderT < PlayerTeam.TEAM_NEUTRAL; rwxOrderT++) {
                        PlayerTeam rwxOrderTeam = PlayerTeam.k(rwxOrderT);
                        if (rwxOrderTeam instanceof AIController aIController) {
                            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_ORDER_ADJUDICATE team=" + rwxOrderT + " "
                                    + com.corrodinggames.rts.game.ai.AiOrderAdjudicator.stats(aIController));
                        }
                    }
                    io.github.rwx.probe.RwxFullProbe.out("RWX_MAP_TERRAIN " + io.github.rwx.ai.RwxMapTerrainStats.describe());
                    CustomUnit.rwxTrigSkipped = 0;
                    rwxLodHot = 0;
                    rwxLodWarm = 0;
                    rwxLodCold = 0;
                    rwxLodDeep = 0;
                }
    }


    /**
     * RWX 诊断：战场等级指示器状态（每 600 tick 一行，进 rwx-full.log）。
     * 排查「沙盒观战时战场烈度不升级」：看指示器是否存在/是否被隐藏/自身标签/UP 资源，
     * 以及中立队 TEAM_ALL 上各战争等级标签的计数。
     */
    private static void rwxLogIndicatorDiag() {
        try {
            GameEngine ge = GameEngine.getInstance();
            StringBuilder sb = new StringBuilder("RWX_INDICATOR tick=")
                    .append(ge == null ? -1 : ge.currentTick);
            BaseUnit ind = null;
            BaseUnit[] arr = BaseUnit.bE.a();
            int n = Math.min(BaseUnit.bE.size(), arr.length);
            for (int i = 0; i < n; i++) {
                BaseUnit u = arr[i];
                if (u == null || u.r() == null) {
                    continue;
                }
                if ("战场等级指示器".equals(u.r().getUnitTypeDescriptionShort())) {
                    ind = u;
                    break;
                }
            }
            if (ind == null) {
                sb.append(" exists=false");
            } else {
                sb.append(" exists=true id=").append(ind.objectId)
                        .append(" team=").append(ind.team == null ? "-" : String.valueOf(ind.team.teamId))
                        .append(" bp=").append(ind.buildProgress)
                        .append(" dead=").append(ind.isDead)
                        .append(" hidden=").append(ind.isHidden);
                com.corrodinggames.rts.game.units.custom.AnimationSet tags = ind.getTags();
                sb.append(" tags=[");
                if (tags != null && tags.a != null) {
                    for (int i = 0; i < tags.a.length; i++) {
                        if (i > 0) {
                            sb.append(',');
                        }
                        sb.append(tags.a[i]);
                    }
                }
                sb.append(']');
                if (ind instanceof com.corrodinggames.rts.game.units.custom.CustomUnit
                        && io.github.rwx.probe.RwxFlags.resolve("RWX_INDICATOR_TRIG", "RWX_INDICATOR_TRIG") != null) {
                    try {
                        sb.append(" trig={")
                                .append(((com.corrodinggames.rts.game.units.custom.CustomUnit) ind).rwxDebugConditions())
                                .append('}');
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    com.corrodinggames.rts.game.units.custom.condition.StoredResources sr = ind.getCustomResources();
                    sb.append(" res={");
                    if (sr != null) {
                        Object[] resArr = sr.b.a();
                        boolean first = true;
                        for (int i = 0; i < sr.b.size; i++) {
                            com.corrodinggames.rts.game.units.custom.condition.StoredResourceEntry e =
                                    (com.corrodinggames.rts.game.units.custom.condition.StoredResourceEntry) resArr[i];
                            if (e == null || e.a == null) {
                                continue;
                            }
                            if (!first) {
                                sb.append(',');
                            }
                            first = false;
                            sb.append(e.a.b).append('=').append((int) e.b);
                        }
                    }
                    sb.append('}');
                } catch (Throwable ignored) {
                }
            }
            sb.append(" neutral{");
            String[] names = {"开局中烈度", "开局高烈度", "中烈度战争", "高烈度战争", "战役级", "战略决战"};
            for (int i = 0; i < names.length; i++) {
                if (i > 0) {
                    sb.append(',');
                }
                try {
                    com.corrodinggames.rts.game.units.custom.AnimationTag t =
                            com.corrodinggames.rts.game.units.custom.AnimationTag.c(names[i]);
                    sb.append(names[i]).append('=')
                            .append(PlayerTeam.TEAM_ALL.getUnitCountWithTag(t, false, false));
                } catch (Throwable ignored) {
                    sb.append(names[i]).append("=?");
                }
            }
            sb.append("} total=").append(PlayerTeam.TEAM_ALL.getUnitCount(false, false));
            io.github.rwx.probe.RwxFullProbe.out(sb.toString());
        } catch (Throwable ignored) {
        }
    }

    /* JADX INFO: renamed from: a */
    public void drawThreadSafe(float f) {
        long rwxDrawT = io.github.rwx.probe.RwxPerf.beginRender();
        io.github.rwx.probe.RwxFullProbe.beginRender(this.currentTick);
        synchronized (this.drawLock) {
            draw(f, true);
        }
        io.github.rwx.probe.RwxFullProbe.endRender(this.currentTick);
        io.github.rwx.probe.RwxPerf.endRender(rwxDrawT, this.currentTick, System.identityHashCode(this));
    }

    /** Draws the world for a background frame without painting the in-game HUD. */
    public void drawWorldOnlyThreadSafe(float f) {
        synchronized (this.drawLock) {
            draw(f, false);
        }
    }

    // RWX 2026-12-24 阶段2：以下渲染方法实现已抽至 GameRenderer，此处保留委托转发，调用方零改动。
    public final GameRenderer renderer = new GameRenderer(this);

    private void releaseWaterTextures() {
        this.renderer.releaseWaterTextures();
    }

    public boolean setupPostProcessing() {
        return this.renderer.setupPostProcessing();
    }

    public void beginPostProcessing(FrameBufferHelper frameBufferHelper) {
        this.renderer.beginPostProcessing(frameBufferHelper);
    }

    public void endPostProcessing(FrameBufferHelper frameBufferHelper) {
        this.renderer.endPostProcessing(frameBufferHelper);
    }

    public void draw(float f) {
        this.renderer.draw(f, true);
    }

    private void draw(float f, boolean includeUi) {
        this.renderer.draw(f, includeUi);
    }

    private void notifyWorldFrameRendered() {
        this.renderer.notifyWorldFrameRendered();
    }

    public boolean shouldDrawUnitIcons() {
        return this.renderer.shouldDrawUnitIcons();
    }

    public void drawOutOfBoundsBackground(float f) {
        this.renderer.drawOutOfBoundsBackground(f);
    }

    public void handleFloat(float f) {
        this.renderer.handleFloat(f);
    }

    public void drawGame(float float2) {
        this.renderer.drawGame(float2);
    }

    public void drawUI(float f) {
        this.renderer.drawUI(f);
    }
    public void updateCameraSystem() {
        this.screenScale = getScreenScale();
        updateDensity();
        this.halfScreenWidth = this.screenWidth / 2.0f;
        this.halfScreenHeight = this.screenHeight / 2.0f;
        this.sidebarWidth = (int) (this.screenHeight / 3.0f);
        if (isPC()) {
            this.sidebarWidth = (int) (this.screenHeight / 2.5f);
        }
        float f = (int) (this.screenWidth / 3.0f);
        if (this.sidebarWidth > f) {
            this.sidebarWidth = f;
        }
        this.sidebarWidth = Utility.clampTo255(this.sidebarWidth, 60.0f, (int) (250.0f * this.screenScale));
        float f2 = this.viewpointX + this.halfVisibleWorldWidth;
        float f3 = this.viewpointY + this.halfVisibleWorldHeight;
        if (this.isPaused) {
            this.currentScreenWidthPixels = this.screenWidth;
            this.currentViewpointWidthPixels = this.screenWidth;
        } else {
            this.currentViewpointWidthPixels = (this.screenWidth - this.sidebarWidth) + 1.0f;
            if (GameUI.showModernSidebar) {
                this.currentScreenWidthPixels = this.screenWidth;
            } else {
                this.currentScreenWidthPixels = this.currentViewpointWidthPixels;
            }
        }
        if (this.currentScreenWidthPixels < 1.0f) {
            this.currentScreenWidthPixels = 1.0f;
        }
        if (this.currentViewpointWidthPixels < 1.0f) {
            this.currentViewpointWidthPixels = 1.0f;
        }
        if (this.wasPaused != this.isPaused) {
            if (!this.isPaused) {
                f2 -= (this.sidebarWidth / 2.0f) / this.zoom;
            } else {
                f2 += (this.sidebarWidth / 2.0f) / this.zoom;
            }
        }
        this.wasPaused = this.isPaused;
        this.currentScreenHeightPixels = this.screenHeight;
        this.visibleWorldWidth = this.currentScreenWidthPixels / this.zoom;
        this.visibleWorldHeight = this.currentScreenHeightPixels / this.zoom;
        this.viewpointWidth = this.currentViewpointWidthPixels / this.zoom;
        this.halfVisibleWorldWidth = this.visibleWorldWidth / 2.0f;
        this.halfVisibleWorldHeight = this.visibleWorldHeight / 2.0f;
        this.screenClipRect.a(0, 0, (int) this.currentScreenWidthPixels, (int) this.currentScreenHeightPixels);
        this.viewportClipRect.a(0, 0, ((int) this.visibleWorldWidth) + 1, ((int) this.visibleWorldHeight) + 1);
        this.visibleScreenRect.a(0.0f, 0.0f, this.visibleWorldWidth + 1.0f, this.visibleWorldHeight + 1.0f);
        setViewpoint(f2 - this.halfVisibleWorldWidth, f3 - this.halfVisibleWorldHeight);
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: b */
    public void updateWindowResolution(int i, int i2) {
        updateWindowResolution(i, i2, 1.0f);
    }

    @Override
    public void updateWindowResolution(int i, int i2, float renderSurfaceScale) {
        updateViewpoint(i, i2, renderSurfaceScale);
    }

    /* JADX INFO: renamed from: a */
    public void updateViewpoint(int i, int i2, float f) {
        this.screenWidth = i;
        this.screenHeight = i2;
        this.renderSurfaceScale = f;
        updateCameraSystem();
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: l */
    public String getPackageName() {
        if (GameEngine.isJavaDesktopVersion) {
            return "com.corrodinggames.rts.java";
        }
        if (GameEngine.isGDXVersion) {
            return "com.corrodinggames.rts.gdx";
        }
        if (isNonAndroidVersion) {
            return "com.corrodinggames.rts.server";
        }
        return AppMetadataBridge.packageName();
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: m */
    public String getInstallerPackageName() {
        if (GameEngine.isJavaDesktopVersion) {
            return "java";
        }
        if (GameEngine.isGDXVersion) {
            return "java-gdx";
        }
        if (isNonAndroidVersion) {
            return "dedicatedServer";
        }
        return AppMetadataBridge.installerPackageName();
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: n */
    public boolean isBetaOrPreview() {
        if (getVersionString().contains("p")) {
            return true;
        }
        return false;
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: c */
    public int getVersionCode(boolean z) {
        if (isNonAndroidVersion || z) {
            return 176;
        }
        return AppMetadataBridge.compatibleCoreVersionCode();
    }

    /* JADX INFO: renamed from: o */
    public String getSignature() {
        if (!isAndroidPlatform()) {
            return null;
        }
        return AppMetadataBridge.signature();
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: p */
    public boolean isModdingEnabled() {
        if (!GameEngine.isIOSVersion) {
            if (isNotObfuscated() || isDebugServerActive) {
                return true;
            }
            return false;
        }
        return false;
    }

    /* JADX INFO: renamed from: q */
    public boolean isNotObfuscated() {
        if (OrderableUnit.class.getSimpleName().equals("OrderableUnit")) {
            return true;
        }
        return false;
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: r */
    public String getVersionNameWithSuffix() {
        String versionName = getVersionName();
        return versionName;
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: s */
    public void refreshVersionName() {
        gameVersionName = null;
        getVersionName();
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: t */
    public String getVersionName() {
        if (gameVersionName != null) {
            return gameVersionName;
        }
        String str = "v" + getVersion();
        if (!GameEngine.isGameBeta || isDebugServerActive) {
            str = "DEBUG BUILD - " + str;
        } else if (GameEngine.isTestingBuild) {
            str = "TESTING BUILD - " + str;
        } else if (str.contains("p")) {
            str = "BETA VERSION - " + str;
        }
        if (!GameEngine.isIOSVersion && isNotObfuscated()) {
            str = "RAW - " + str;
        }
        gameVersionName = str;
        return gameVersionName;
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: u */
    public String getVersion() {
        return "1.15";
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: v */
    public String getVersionString() {
        return "1.15";
    }

    /* JADX INFO: renamed from: w */
    public synchronized void stopGameTimer() {
        this.ac = false;
        if (this.gameTimer != null) {
            this.gameTimer.cancel();
            this.gameTimer = null;
        }
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: a */
    public synchronized void colorizeLogMessage(CoreGameView gameView, boolean z) {
        synchronized (this.initLock) {
            if (!isNonAndroidVersion) {
                gameView.pause();
            }
            this.isStopped = z;
            this.isPaused = this.isStopped;
            if (z && !this.hasLoadedLevel && !this.fullReload && !GameEngine.isMenuBackgroundDisabled && !this.networkEngine.networkGameActive) {
                loadMenuBackground();
            }
            CoreGameView gameView2 = this.pendingGameView;
            if (this.activeGameView == null) {
                this.activeGameView = gameView;
            }
            this.pendingGameView = gameView;
            if (gameView2 != null && gameView2 != gameView) {
                gameView2.onResume();
            }
            if (gameView != null) {
                gameView.stopRender();
            }
            if (this.gameUI != null) {
                this.gameUI.initializeLocalizedStrings();
            }
            stopGameTimer();
            startGameThread();
        }
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: x */
    public synchronized void loadMenuBackground() {
        if (this.menuLoadFailureCount > 20) {
            return;
        }
        int i = this.settingsEngine.nextBackgroundMap;
        this.settingsEngine.nextBackgroundMap++;
        if (this.settingsEngine.nextBackgroundMap > 3) {
            this.settingsEngine.nextBackgroundMap = 1;
        }
        this.settingsEngine.save();
        int iDistance = Utility.distance(i, 1, 3);
        this.remoteMapStream = null;
        this.currentMapPath = "maps/menu_background/menu" + iDistance + ".tmx";
        try {
            PlayerTeam.setMaxTeamId(10, true);
            for (int i2 = 0; i2 < PlayerTeam.TEAM_NEUTRAL; i2++) {
                AIController aIController = new AIController(i2);
                if (i2 == 0) {
                    this.playerTeam = aIController;
                }
            }
            loadGame(false, GameMode.menu);
            this.isMenuBackgroundMap = true;
            this.gameUI.clearSelection();
            if (!this.hasLoadedLevel) {
                GameEngine.logWarningAndStack("Menu load failed");
                this.menuLoadFailureCount++;
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /* JADX INFO: renamed from: d */
    void updateCameraFocus(float f) {
        if (this.isStopped && !this.isMenuBackgroundMap) {
            if (this.nextCameraFocusUnit == null) {
                this.nextCameraFocusUnit = findCameraFocusUnit();
                if (this.cameraFocusUnit == this.nextCameraFocusUnit) {
                    this.nextCameraFocusUnit = null;
                }
            }
            if (this.cameraFocusUnit == null) {
                this.cameraFocusUnit = this.nextCameraFocusUnit;
                this.nextCameraFocusUnit = null;
            }
            if (this.cameraFocusTransition != 0.0f && this.nextCameraFocusUnit != null) {
                moveCameraTo(f, this.nextCameraFocusUnit.posX, this.nextCameraFocusUnit.posY, this.cameraFocusTransition * 0.5f);
            }
            if (this.cameraFocusUnit != null) {
                boolean zMoveCameraTo = moveCameraTo(f, this.cameraFocusUnit.posX, this.cameraFocusUnit.posY, (1.0f - this.cameraFocusTransition) * 0.5f);
                if (Utility.distanceSq(this.viewpointX + this.halfVisibleWorldWidth, this.viewpointY + this.halfVisibleWorldHeight, this.cameraFocusUnit.posX, this.cameraFocusUnit.posY) < 6400.0f) {
                    zMoveCameraTo = true;
                }
                if (zMoveCameraTo) {
                    this.isCameraFocusing = true;
                }
            }
            if (this.isCameraFocusing) {
                this.cameraFocusTransition += 0.01f * f;
                if (this.cameraFocusTransition >= 1.0f) {
                    this.cameraFocusTransition = 0.0f;
                    this.cameraFocusUnit = null;
                    this.isCameraFocusing = false;
                }
            }
        }
    }

    /* JADX INFO: renamed from: a */
    BaseUnit findRandomUnit(PlayerTeam playerTeam) {
        int i = 0;
        for (BaseUnit baseUnit : BaseUnit.bE) {
            if (!baseUnit.u() && (baseUnit.team == playerTeam || playerTeam == null)) {
                i++;
            }
        }
        if (i > 0) {
            int randomIntInRange = Utility.getRandomIntInRange(0, i - 1);
            int i2 = 0;
            for (BaseUnit baseUnit2 : BaseUnit.bE) {
                if (!baseUnit2.u() && (baseUnit2.team == playerTeam || playerTeam == null)) {
                    if (i2 == randomIntInRange) {
                        return baseUnit2;
                    }
                    i2++;
                }
            }
            return null;
        }
        return null;
    }

    /* JADX INFO: renamed from: y */
    BaseUnit findCameraFocusUnit() {
        BaseUnit baseUnitFindRandomUnit = findRandomUnit(this.playerTeam);
        if (baseUnitFindRandomUnit != null) {
            return baseUnitFindRandomUnit;
        }
        return findRandomUnit((PlayerTeam) null);
    }

    /* JADX INFO: renamed from: a */
    public boolean moveCameraTo(float f, float f2, float f3, float f4) {
        float angleBetweenPoints = Utility.getAngleBetweenPoints(this.viewpointX + this.halfVisibleWorldWidth, this.viewpointY + this.halfVisibleWorldHeight, f2, f3);
        float fDistanceSq = Utility.distanceSq(this.viewpointX + this.halfVisibleWorldWidth, this.viewpointY + this.halfVisibleWorldHeight, f2, f3);
        float f5 = f4 * f;
        float f6 = 15.0f;
        if (15.0f < f5 + 1.0f) {
            f6 = f5 + 1.0f;
        }
        if (fDistanceSq < f6 * f6 || this.wasCameraClamped) {
            return true;
        }
        this.cameraMovementX += Utility.fastCos(angleBetweenPoints) * f5;
        this.cameraMovementY += Utility.fastSin(angleBetweenPoints) * f5;
        if (Utility.abs(this.cameraMovementX) >= 1.0f || Utility.abs(this.cameraMovementY) >= 1.0f) {
            this.viewpointX += this.cameraMovementX;
            this.viewpointY += this.cameraMovementY;
            this.cameraMovementX = 0.0f;
            this.cameraMovementY = 0.0f;
            setViewpoint(this.viewpointX, this.viewpointY);
            return false;
        }
        return false;
    }

    @Override // com.corrodinggames.rts.gameFramework.GameEngine
    /* JADX INFO: renamed from: z */
    public int getAllUnitsChecksum() {
        return this.allUnitsChecksum;
    }
}