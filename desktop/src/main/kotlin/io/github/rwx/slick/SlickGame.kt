package io.github.rwx.slick

import io.github.rwx.probe.RwxFlags

import com.corrodinggames.rts.R
import com.corrodinggames.rts.game.GameLogic
import com.corrodinggames.rts.game.map.LayerBufferManager
import com.corrodinggames.rts.game.map.TileMap
import com.corrodinggames.rts.gameFramework.GameEngine
import com.corrodinggames.rts.gameFramework.GameMode
import com.corrodinggames.rts.gameFramework.InputController
import com.corrodinggames.rts.gameFramework.PlatformCallbacks
import com.corrodinggames.rts.gameFramework.network.GameModeType
import com.corrodinggames.rts.gameFramework.network.PasswordHandler
import com.corrodinggames.rts.gameFramework.utility.SlickToAndroidKeycodes
import io.github.rwx.DesktopInputHandler
import io.github.rwx.ensureDesktopOpenAlMusicFactory
import io.github.rwx.bench.BenchFrameProbe
import io.github.rwx.geometry.Point
import io.github.rwx.input.MultiTouchPointerState
import io.github.rwx.logger
import io.github.rwx.net.CoreUiNetworkCallbacks
import io.github.rwx.platform.CoreGameView
import io.github.rwx.probe.RwxFullProbe
import io.github.rwx.geometry.Viewport
import com.corrodinggames.rts.gameFramework.graphics.GraphicsEngine
import io.github.rwx.session.*
import io.github.rwx.ui.InGameMenuController
import kotlinx.coroutines.CompletableDeferred
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.imageio.ImageIO
import io.github.rwx.DesktopPlatformStorage
import org.newdawn.slick.BasicGame
import org.newdawn.slick.GameContainer
import org.newdawn.slick.Graphics
import org.newdawn.slick.Input
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

internal fun configureLegacyDesktopPlatform() {
    GameEngine.isMenuBackgroundDisabled = true
    GameEngine.isNonAndroidVersion = true
    GameEngine.isDesktopInitialized = true
    GameEngine.isJavaDesktopVersion = true
    GameEngine.isPCOrIOSVersion = true
    InputController.b = DesktopInputHandler()
    ensureDesktopOpenAlMusicFactory()
}

internal class SlickLoadingCallbacks(
    private val onLoadingStatus: (String) -> Unit,
) : PlatformCallbacks() {
    override fun a(str: String, i: Int) = Unit

    override fun a(str: String, str2: String) = Unit

    override fun a(str: String, z: Boolean) {
        onLoadingStatus(str)
    }

    override fun a(th: Throwable) = Unit
}

object SlickGraphicsBinding {
    @Volatile
    private var currentGraphicsEngine: SlickGraphicsEngine? = null

    @JvmStatic
    fun current(): SlickGraphicsEngine? = currentGraphicsEngine

    fun bind(graphicsEngine: SlickGraphicsEngine) {
        currentGraphicsEngine = graphicsEngine
    }
}

private const val SLICK_LAYER_REDRAW_BUDGET_MS = 4
private val SLICK_TARGET_FPS_OVERRIDE: Int? =
    RwxFlags.getInt("RWX_SLICK_TARGET_FPS", "rwx.slickTargetFps", 0, 0, 1000).takeIf { it > 0 }

internal fun shouldDriveSlickGameLoop(
    hasPendingLoad: Boolean,
    hasLoadedLevel: Boolean,
    hasRunningMap: Boolean,
    gameVisible: Boolean,
    runningMenuBackground: Boolean,
    networkGameStarted: Boolean,
): Boolean = hasPendingLoad ||
        (hasLoadedLevel &&
            (runningMenuBackground || networkGameStarted || (gameVisible && hasRunningMap)))

/**
 * 这一帧要不要走「暂停背景」渲染（只画世界、不画 HUD、也不跑游戏循环）。
 *
 * 注意：**不要**把 `gameSpeed == 0` 算进来。
 * gameSpeed=0 是战局内的暂停（沙盒建造者的 Pause Game 动作、空格键都改这个值），
 * 引擎在 `GameLogic.update()` 里已经用 `deltaSpeed *= gameSpeed` 冻结了模拟，
 * 所以循环照常跑就行。一旦在这里跳过整个循环：
 *   1) 走 `drawWorldOnlyThreadSafe()` → HUD 不画，画面上「UI 消失」；
 *   2) `gameUI.updateInput()` 不再执行 → 空格键和建造者的暂停动作收不到输入，
 *      玩家再也解不开暂停，表现为「UI 消失且游戏冻结」。
 * 真正需要停掉循环的只有：Compose 暂停菜单背景（pausedBackground）和引擎自身暂停。
 */
internal fun shouldRenderPausedSlickFrame(
    pausedBackground: Boolean,
    hasLoadedLevel: Boolean,
    gameVisible: Boolean,
    runningMenuBackground: Boolean,
    networkMultiplayerActive: Boolean,
    enginePaused: Boolean = false,
): Boolean = hasLoadedLevel &&
        gameVisible &&
        !runningMenuBackground &&
        !networkMultiplayerActive &&
        (pausedBackground || enginePaused)

internal fun shouldCountSlickReadyFrame(
    hasLoadedLevel: Boolean,
    runningMapPath: String?,
    readyNotifiedMapPath: String?,
): Boolean = hasLoadedLevel &&
        runningMapPath != null &&
        readyNotifiedMapPath != runningMapPath

internal fun shouldAbortStartedGameAfterDisconnect(
    setupComplete: Boolean,
    hasLoadedLevel: Boolean,
    hasActiveConnection: Boolean,
    renderedFrames: Int,
): Boolean = setupComplete &&
        !hasLoadedLevel &&
        !hasActiveConnection &&
        renderedFrames == 0

internal fun shouldRenderSlickBackgroundLayerRedraw(gameLoopDriven: Boolean): Boolean =
    !gameLoopDriven

internal class SlickFrameDelta {
    private var pendingMillis: Int = 0

    fun update(deltaMillis: Int) {
        pendingMillis = deltaMillis.coerceAtLeast(0)
    }

    fun consumeMillis(): Int = pendingMillis.also { pendingMillis = 0 }
}

class SlickModReloadQueue {
    private val pendingRequest = AtomicReference<CompletableDeferred<Unit>?>(null)

    fun request(): CompletableDeferred<Unit> {
        while (true) {
            pendingRequest.get()?.let { return it }
            val request = CompletableDeferred<Unit>()
            if (pendingRequest.compareAndSet(null, request)) {
                return request
            }
        }
    }

    fun cancelPending(request: CompletableDeferred<Unit>): Boolean {
        if (!pendingRequest.compareAndSet(request, null)) {
            return false
        }
        request.cancel()
        return true
    }

    fun takePending(): CompletableDeferred<Unit>? = pendingRequest.getAndSet(null)
}

private data class CompletedModReload(
    val request: CompletableDeferred<Unit>,
    val error: Throwable?,
)

private data class PreparedModReload(
    val request: CompletableDeferred<Unit>,
    val graphicsEngine: GraphicsEngine,
)

internal fun legacySlickDeltaSpeed(deltaMillis: Int): Float = deltaMillis * 0.060000002f

data class SlickTextInputRequest(
    val id: Int,
    val title: String,
    val prompt: String,
    val confirmButtonLabel: String,
    val cancelButtonLabel: String,
)

class SlickGame(
    private val graphicsEngine: SlickGraphicsEngine,
    private val gameSession: GameSession,
    private val initialWidth: Int,
    private val initialHeight: Int,
    initialRequest: SlickSessionRequest? = null,
    private val noFog: Boolean = RwxFlags.isOn("RWX_SLICK_NO_FOG", "rwx.slickNoFog"),
    private val onTextInputRequest: (SlickGame, SlickTextInputRequest) -> Boolean = { _, _ -> false },
    private val onMapReady: (String, Long) -> Unit = { mapPath, _ ->
        logger.info { "Map($mapPath) is ready" }
    },
    private val onMapError: (String, Throwable, Long) -> Unit = { mapPath, error, _ ->
        logger.error(error) {  "Failed to load map:$mapPath"}
    },
    private val onLoadingStatus: (String) -> Unit = {},
) : BasicGame("RWX") {
    private val view = SlickCoreGameView(
        gameSession.inGameMenuController,
        submitPointerEvent = { x, y, down, id -> submitOverlayPointer(x, y, down, id) },
        sendPointerMotion = { x, y -> moveOverlayPointer(x, y) },
    )

    init {
        // RWX：把「截图」暴露给测试桥，等价于按 F12（走同一条 saveScreenshot 路径）。
        RwxInputBridge.screenshotAction = { screenshotRequested = true }
        RwxInputBridge.screenshotDirProvider = {
            runCatching { screenshotDirectory.absolutePath }.getOrDefault("")
        }
    }
    private val debugSlickMenuInput = RwxFlags.isOn("RWX_DEBUG_SLICK_MENU", "rwx.debugSlickMenu")
    private val keyStates = BooleanArray(SLICK_KEY_COUNT)
    private var engine: GameEngine? = null

    /**
     * The one thing this renderer has been asked to show but has not loaded yet.
     *
     * Single-valued on purpose: the previous six parallel `pending*` fields encoded a closed set of
     * mutually-exclusive states, so every request had to null out the other five by hand.
     */
    @Volatile
    private var pendingRequest: SlickSessionRequest? = initialRequest

    @Volatile
    private var runningMapPath: String? = null

    /** 当前世界是由哪一局（会话令牌）加载出来的；同地图重开时令牌不同，不能复用旧世界。 */
    @Volatile
    private var runningSessionToken: Long = 0L

    @Volatile
    private var runningMenuBackground: Boolean = false

    @Volatile
    private var startedBattleRoomGameSetupComplete: Boolean = false

    @Volatile
    private var gameVisible: Boolean = true

    @Volatile
    private var pausedBackground: Boolean = false
    private var readyNotifiedMapPath: String? = null
    private var renderedFramesForRunningMap: Int = 0

    @Volatile
    private var pendingWidth: Int = initialWidth

    @Volatile
    private var pendingHeight: Int = initialHeight

    val modReloadQueue = SlickModReloadQueue()
    private val pendingEngineCommands = ConcurrentLinkedQueue<PendingEngineCommand>()
    private val pendingTextInputRequests = ConcurrentLinkedQueue<SlickTextInputRequest>()
    private val pendingTextInputResponses = ConcurrentLinkedQueue<PendingTextInputResponse>()
    private val pendingTextInputHandlers = ConcurrentHashMap<Int, PasswordHandler>()
    private val pendingInputEvents = ConcurrentLinkedQueue<SlickInputEvent>()
    private val pendingInputEventCount = AtomicInteger(0)
    private val resetViewInput = java.util.concurrent.atomic.AtomicBoolean()
    private val nextTextInputRequestId = AtomicInteger(1)
    private val frameDelta = SlickFrameDelta()
    private val frameProbe by lazy { BenchFrameProbe() }
    private var lastAppliedWidth: Int = 0
    private var lastAppliedHeight: Int = 0
    private var lastAppliedTargetFrameRate: Int = -1
    private var lastAppliedVsync: Boolean? = null
    private var lastAppliedSmoothDeltas: Boolean? = null
    private var pointerCursorApplied: Boolean = false
    private var preparedModReload: PreparedModReload? = null
    private var completedModReload: CompletedModReload? = null

    @Volatile
    private var latestFrameSnapshot: SlickFrameSnapshot? = null
    private var latestFrameSnapshotSequence: Long = 0L
    private val pendingFrameSnapshotRequest = AtomicReference<CompletableFuture<SlickFrameSnapshot?>?>(null)

    /** 剩下还要「合成后再读一次」的帧数；>0 时交换缓冲前会读回整帧。 */
    private val compositedCaptureFrames = AtomicInteger(0)

    /** 加载期间由 EDT 每帧续期：到期前把待重绘的图块全部排干，不等视野内那点预算。 */
    private val urgentLayerDrainDeadlineNanos = java.util.concurrent.atomic.AtomicLong(0L)

    @Volatile
    private var screenshotRequested = false

    private var readyDrainWaitFrames = 0

    private var presentationHoldFrames = 0

    private val lastSnapshotRefreshNanos = java.util.concurrent.atomic.AtomicLong(0L)

    override fun init(container: GameContainer) {
        GameEngine.screenSize = Point(initialWidth, initialHeight)
        SlickGraphicsBinding.bind(graphicsEngine)
        GameEngine.graphicsEngine = graphicsEngine
        GameEngine.externalGameLoopDriver = true
        val activeEngine = gameSession.ensureRendererEngine(
            viewport = Viewport(container.width, container.height),
            graphicsEngine = graphicsEngine,
            view = view,
            platformCallbacks = SlickLoadingCallbacks(onLoadingStatus),
        )
        resetSlickRenderCaches(activeEngine)
        if (activeEngine is GameLogic) {
            // 快照改到交换缓冲前一刻再读：引擎回调触发时 HUD 和 Compose 覆盖层都还没画，
            // 拿到的图永远少一层，主菜单背景的残影就是这么来的。
            activeEngine.worldFrameRenderedListener = null
        }
        installNetworkCallbacks(activeEngine)
        activeEngine.colorizeLogMessage(view, false)
        view.onResume()
        activeEngine.updateWindowResolution(container.width, container.height)
        lastAppliedWidth = container.width
        lastAppliedHeight = container.height
        activeEngine.settingsEngine.numIncompleteLoadAttempts = 0
        activeEngine.settingsEngine.numLoadsSinceRunningGameOrNormalExit = 0
        engine = activeEngine
    }

    private fun applyPointerCursor(container: GameContainer): Boolean =
        runCatching {
            val pointerImage = (graphicsEngine.a(R.drawable.pointer, true) as? SlickTexture)?.image()
            if (pointerImage != null) {
                container.setMouseCursor(pointerImage, 0, 0)
            }
            pointerImage != null
        }.onFailure { error ->
            logger.warn(error) { "Failed to apply Slick mouse cursor" }
        }.getOrDefault(false)

    private fun resetSlickRenderCaches(activeEngine: GameEngine) {
        graphicsEngine.resetBackendState()
        activeEngine.minimap?.bindGraphicsBackend(graphicsEngine)
        TileMap.layerBufferManager.releaseLayerBuffers()
        TileMap.layerBufferManager = LayerBufferManager()
        TileMap.layerBufferManager.bindGraphicsBackend(graphicsEngine)
        TileMap.bindGraphicsBackend(graphicsEngine)
    }

    private fun installNetworkCallbacks(activeEngine: GameEngine) {
        activeEngine.networkEngine?.callbacks = object : CoreUiNetworkCallbacks() {
            override fun onPasswordPrompt(passwordHandler: PasswordHandler): Boolean {
                queueTextInputRequest(passwordHandler)
                return true
            }
        }
    }

    private fun queueTextInputRequest(passwordHandler: PasswordHandler) {
        val requestId = nextTextInputRequestId.getAndIncrement()
        pendingTextInputHandlers[requestId] = passwordHandler
        val request = SlickTextInputRequest(
            id = requestId,
            title = passwordHandler.dialogTitle?.takeIf { it.isNotBlank() } ?: "Password Required",
            prompt = passwordHandler.promptMessage?.takeIf { it.isNotBlank() }
                ?: "This server requires a password to join",
            confirmButtonLabel = passwordHandler.confirmButtonLabel?.takeIf { it.isNotBlank() } ?: "OK",
            cancelButtonLabel = passwordHandler.cancelButtonLabel?.takeIf { it.isNotBlank() } ?: "Cancel",
        )
        val delivered = runCatching {
            onTextInputRequest(this, request)
        }.onFailure { error ->
            logger.warn(error) { "Failed to deliver Slick text input request" }
        }.getOrDefault(false)
        logSlickMenuInput(
            "DesktopSlickGame.queueTextInputRequest" +
                    " id=${request.id}" +
                    " title=\"${request.title}\"" +
                    " delivered=$delivered" +
                    " thread=${Thread.currentThread().name}"
        )
        if (!delivered) {
            pendingTextInputRequests.add(request)
        }
    }

    override fun update(container: GameContainer, delta: Int) {
        frameDelta.update(delta)
    }

    override fun render(container: GameContainer, graphics: Graphics) {
        val activeEngine = engine ?: return
        val probeOn = frameProbe.isEnabled
        val startNanos = if (probeOn) System.nanoTime() else 0L
        try {
        graphicsEngine.setGraphics(graphics, container.width, container.height)
        activeEngine.renderGraphicsEngine = graphicsEngine
        completeModReload(activeEngine)
        applyContainerRuntimeSettings(activeEngine, container)
        if (prepareModReload(activeEngine)) return

        drainPendingWork(activeEngine, container)

        val deltaMillis = frameDelta.consumeMillis()
        val pausedFrame = shouldRenderPausedFrame(activeEngine)
        val gameLoopDriven = !pausedFrame && shouldDriveGameLoop(activeEngine)
        if (pausedFrame) {
            (activeEngine as GameLogic).drawWorldOnlyThreadSafe(0f)
        } else if (gameLoopDriven) {
            activeEngine.gameLoop(legacySlickDeltaSpeed(deltaMillis), deltaMillis)
            RwxFullProbe.endFrame("slick")
        }
        // 地图还没被宣布就绪（加载中的那一段时间）就持续逼图块缓存排干；就绪之后立刻回到
        // 正常的小预算，免得平时缩放平移也跟着排视野外的图块。
        if (runningMapPath != null && readyNotifiedMapPath != runningMapPath) armUrgentLayerBufferDrain()
        if (shouldRenderSlickBackgroundLayerRedraw(gameLoopDriven) || isUrgentLayerDrainActive()) {
            renderPendingLayerRedraws(activeEngine)
        }
        notifyReadyAfterVisibleFrames(activeEngine)
        } finally {
            if (probeOn) frameProbe.frame(System.nanoTime() - startNanos)
        }
    }

    private fun drainPendingWork(activeEngine: GameEngine, container: GameContainer) {
        pollScreenshotHotkeys(activeEngine)
        applyPendingInputEvents(activeEngine)
        applyPendingSize(activeEngine, container)
        applyPendingRequest(activeEngine)
        applyPendingEngineCommands(activeEngine)
        applyPendingTextInputResponses()
        updatePointerCursor(container, activeEngine)
        abortStartedGameAfterDisconnect(activeEngine)
    }

    private fun renderPendingLayerRedraws(activeEngine: GameEngine) {
        val urgent = isUrgentLayerDrainActive()
        synchronized(activeEngine.gameStateLock) {
            if (!activeEngine.hasLoadedLevel || activeEngine.tileMap == null) return
            if (urgent) {
                // 加载页留住画面的时候，视野外的图块也算「还没画好」；只排视野内的会一直卡着，
                // 加载进度就停在 98% 不动，最后靠 15 秒超时兜底。这里把视野外的也一并排干。
                TileMap.layerBufferManager.renderPendingRedraws(SLICK_LAYER_REDRAW_BUDGET_MS_LOADING)
            } else {
                TileMap.layerBufferManager.renderPendingRedraws(SLICK_LAYER_REDRAW_BUDGET_MS)
            }
        }
    }

    /** 加载页每帧调用一次续期；离开加载页后 1 秒内自然失效，不会拖到战局里。 */
    internal fun armUrgentLayerBufferDrain() {
        val deadline = System.nanoTime() + SLICK_URGENT_DRAIN_REUSE_NANOS
        while (true) {
            val current = urgentLayerDrainDeadlineNanos.get()
            if (current >= deadline) return
            if (urgentLayerDrainDeadlineNanos.compareAndSet(current, deadline)) return
        }
    }

    internal fun isUrgentLayerDrainActive(): Boolean = System.nanoTime() < urgentLayerDrainDeadlineNanos.get()

    /** 画面交还给 Compose：加载期的排干压力到此为止，别把它带进战局。 */
    internal fun clearUrgentLayerBufferDrain() {
        urgentLayerDrainDeadlineNanos.set(0L)
    }

    /** 让接下来几帧在交换缓冲前多读一次合成结果（切屏、进战局时用，保证快照面板不是残影）。 */
    internal fun armCompositedCapture(frames: Int = SLICK_CAPTURE_ARM_FRAMES) {
        if (frames <= 0) return
        compositedCaptureFrames.set(maxOf(compositedCaptureFrames.get(), frames))
    }

    /**
     * 交换缓冲前问一句：这一帧能不能给玩家看。新地图没画完整就换缓冲，屏幕上就是
     * 半张地图加残影，HUD 已经切过去了、画面还停在上一幕 —— 进战局不同步就是这个。
     * 拦不住的时候宁可不换，屏幕继续显示上一帧，等首帧画好再一口气换过去。
     */
    /** 渲染线程问一句：这一帧可以呈现了吗（无引擎时默认可以）。 */
    fun shouldSwapBuffers(): Boolean {
        val activeEngine = engine ?: return true
        return shouldSwapBuffers(activeEngine)
    }

    fun shouldSwapBuffers(activeEngine: GameEngine): Boolean {
        val mapPath = runningMapPath
        if (mapPath == null || !activeEngine.hasLoadedLevel) {
            presentationHoldFrames = 0
            return true
        }
        if (readyNotifiedMapPath == mapPath || presentationHoldFrames >= SLICK_PRESENTATION_HOLD_MAX_FRAMES) {
            presentationHoldFrames = 0
            return true
        }
        presentationHoldFrames += 1
        armUrgentLayerBufferDrain()
        return false
    }

    /** 截图请求：真正读像素在合成完的那一帧，见 [captureCompositedFrameSnapshot]。 */
    fun requestScreenshot() {
        screenshotRequested = true
        armCompositedCapture(1)
    }

    private fun shouldDriveGameLoop(activeEngine: GameEngine): Boolean {
        val networkEngine = activeEngine.networkEngine
        return shouldDriveSlickGameLoop(
            hasPendingLoad = pendingRequest?.loadsLevel == true,
            hasLoadedLevel = activeEngine.hasLoadedLevel,
            hasRunningMap = runningMapPath != null,
            gameVisible = gameVisible,
            runningMenuBackground = runningMenuBackground,
            networkGameStarted = activeEngine.isNetworkGameActive() &&
                networkEngine?.gameHasBeenStarted == true,
        )
    }

    private fun shouldRenderPausedFrame(activeEngine: GameEngine): Boolean =
        shouldRenderPausedSlickFrame(
            pausedBackground = pausedBackground,
            hasLoadedLevel = activeEngine.hasLoadedLevel,
            gameVisible = gameVisible,
            runningMenuBackground = runningMenuBackground,
            networkMultiplayerActive = activeEngine.isNetworkGameActive(),
            enginePaused = activeEngine.isPaused || activeEngine.isStopped,
        )

    private fun applyContainerRuntimeSettings(activeEngine: GameEngine, container: GameContainer) {
        val vsync = activeEngine.settingsEngine.renderVsync
        val targetFrameRate = targetFrameRateFor(activeEngine, container)
        if (lastAppliedTargetFrameRate != targetFrameRate) {
            container.setTargetFrameRate(targetFrameRate)
            lastAppliedTargetFrameRate = targetFrameRate
        }
        if (lastAppliedVsync != vsync) {
            container.setVSync(vsync)
            lastAppliedVsync = vsync
        }
        val smoothDeltas = activeEngine.settingsEngine.renderSmoothDelta
        if (lastAppliedSmoothDeltas != smoothDeltas) {
            container.setSmoothDeltas(smoothDeltas)
            lastAppliedSmoothDeltas = smoothDeltas
        }
    }

    private fun targetFrameRateFor(activeEngine: GameEngine, container: GameContainer): Int {
        SLICK_TARGET_FPS_OVERRIDE?.let { return it }
        val highRefreshRate = activeEngine.settingsEngine.highRefreshRate
        return (container as? EmbeddedSlickGameContainer)
            ?.recommendedTargetFrameRate(highRefreshRate)
            ?: if (highRefreshRate) 300 else 120
    }

    private fun applyPendingSize(activeEngine: GameEngine, container: GameContainer) {
        val width = pendingWidth.coerceAtLeast(320)
        val height = pendingHeight.coerceAtLeast(240)
        if (container.width != width || container.height != height) {
            runCatching {
                if (container is EmbeddedSlickGameContainer) {
                    container.setDisplayMode(width, height, false)
                }
            }
        }
        if (lastAppliedWidth != container.width || lastAppliedHeight != container.height) {
            lastAppliedWidth = container.width
            lastAppliedHeight = container.height
            GameEngine.screenSize = Point(container.width, container.height)
            activeEngine.updateWindowResolution(container.width, container.height)
        }
    }

    private fun applyPendingRequest(activeEngine: GameEngine) {
        when (val request = pendingRequest) {
            null,
            SlickSessionRequest.EnginePreparation -> return

            is SlickSessionRequest.StartedGame -> adoptStartedGame(activeEngine, request)

            is SlickSessionRequest.Replay -> {
                // Deliberately skips applyNoFogOverride: a replay must render the fog it recorded.
                gameSession.consumePendingModReload(activeEngine)
                if (loadOrReportError(request.replayName, request.sessionToken) { loadReplay(activeEngine, request.replayName) }) {
                    beginRunningMap(request.replayName, request.sessionToken)
                }
                clearPendingRequest(request)
            }

            is SlickSessionRequest.Map ->
                loadRequestedLevel(activeEngine, request, request.mapPath) {
                    loadDirectMap(activeEngine, request.mapPath)
                }

            is SlickSessionRequest.SavedGame ->
                loadRequestedLevel(activeEngine, request, request.saveName) {
                    loadSavedGame(activeEngine, request.saveName)
                }

            is SlickSessionRequest.BattleRoom ->
                loadRequestedLevel(activeEngine, request, request.config.room.mapPath) {
                    loadBattleRoomMap(activeEngine, request.config, request.sessionToken)
                }

            is SlickSessionRequest.MapSnapshotRequest ->
                loadRequestedLevel(activeEngine, request, request.snapshot.mapPath) {
                    loadMapSnapshot(activeEngine, request.snapshot)
                }

            SlickSessionRequest.MenuBackground -> loadMenuBackground(activeEngine, request)
        }
    }

    private inline fun loadRequestedLevel(
        activeEngine: GameEngine,
        request: SlickSessionRequest,
        mapPath: String,
        load: () -> Unit,
    ) {
        gameSession.consumePendingModReload(activeEngine)
        if (loadOrReportError(mapPath, request.sessionToken, load)) {
            applyNoFogOverride(activeEngine)
            beginRunningMap(mapPath, request.sessionToken)
        }
        clearPendingRequest(request)
    }

    /**
     * Runs [load], reporting a failure as a map error rather than letting it escape.
     *
     * A throw here would propagate out of `render()`, which the embedded container treats as a
     * terminal failure: it stops the loop and tears down the GL context, so one unloadable map
     * would kill the renderer and force a full restart. [onMapError] already tells the session the
     * request failed, which is enough for it to surface the error and offer another map.
     *
     * @return true when [load] completed, so the caller may mark the level running.
     */
    private inline fun loadOrReportError(
        mapPath: String,
        sessionToken: Long = 0L,
        load: () -> Unit,
    ): Boolean =
        try {
            load()
            true
        } catch (error: Throwable) {
            onMapError(mapPath, error, sessionToken)
            false
        }

    private fun beginRunningMap(mapPath: String?, sessionToken: Long = 0L) {
        presentationHoldFrames = 0
        runningMapPath = mapPath
        runningSessionToken = sessionToken
        readyNotifiedMapPath = null
        renderedFramesForRunningMap = 0
    }

    private fun clearPendingRequest(request: SlickSessionRequest) {
        if (pendingRequest == request) {
            pendingRequest = null
        }
    }

    private fun adoptStartedGame(activeEngine: GameEngine, request: SlickSessionRequest.StartedGame) {
        try {
            val networkEngine = activeEngine.networkEngine
                ?: error("Started battle room has no network engine")
            check(networkEngine.hasActiveStartedGameConnection()) {
                "Battle room network connection is no longer active"
            }
            // 只有同一个会话令牌（同一局）已经加载完成时才能复用现有世界。
            // 旧对局即使停在同一张地图上，令牌也不同，必须重新加载，否则“新游戏”会进入旧对局。
            val sameSessionAlreadyLoaded = activeEngine.hasLoadedLevel &&
                    !activeEngine.isMenuBackgroundMap &&
                    runningMapPath == request.mapPath &&
                    request.sessionToken != 0L &&
                    runningSessionToken == request.sessionToken
            if (sameSessionAlreadyLoaded) {
                startedBattleRoomGameSetupComplete = true
                runningMenuBackground = false
                beginRunningMap(
                    gameSession.linkedViewedMapPath ?: networkEngine.selectedMapPath
                        ?: activeEngine.currentMapPath
                        ?: request.mapPath,
                    request.sessionToken,
                )
            } else {
                startedBattleRoomGameSetupComplete = false
                completeStartedBattleRoomGame(activeEngine, request.sessionToken)
            }
            check(networkEngine.hasActiveStartedGameConnection()) {
                "Battle room network connection closed while loading the map"
            }
            check(activeEngine.hasLoadedLevel) { "Started battle room did not load a level" }
            clearPendingRequest(request)
        } catch (error: Throwable) {
            failStartedBattleRoomGame(activeEngine, request.mapPath, error, request.sessionToken)
        }
    }

    private fun abortStartedGameAfterDisconnect(activeEngine: GameEngine) {
        if (gameSession.isMapViewInputBlocked) return
        val networkEngine = activeEngine.networkEngine ?: return
        if (!shouldAbortStartedGameAfterDisconnect(
                setupComplete = startedBattleRoomGameSetupComplete,
                hasLoadedLevel = activeEngine.hasLoadedLevel,
                hasActiveConnection = networkEngine.hasActiveStartedGameConnection(),
                renderedFrames = renderedFramesForRunningMap,
            )
        ) {
            return
        }
        val mapPath = runningMapPath
            ?: (pendingRequest as? SlickSessionRequest.StartedGame)?.mapPath
            ?: return
        val sessionToken = (pendingRequest as? SlickSessionRequest.StartedGame)?.sessionToken
            ?: runningSessionToken
        failStartedBattleRoomGame(
            activeEngine,
            mapPath,
            IllegalStateException("Battle room network connection closed before the first frame"),
            sessionToken,
        )
    }

    private fun failStartedBattleRoomGame(
        activeEngine: GameEngine,
        mapPath: String,
        error: Throwable,
        sessionToken: Long = runningSessionToken,
    ) {
        (pendingRequest as? SlickSessionRequest.StartedGame)?.let(::clearPendingRequest)
        startedBattleRoomGameSetupComplete = false
        beginRunningMap(null)
        activeEngine.networkEngine
            ?.takeIf { it.gameHasBeenStarted }
            ?.onStartGameFailed()
        onMapError(mapPath, error, sessionToken)
    }

    private fun loadReplay(activeEngine: GameEngine, replayName: String) {
        runningMenuBackground = false
        activeEngine.isGameStarted = false
        activeEngine.isStopped = false
        activeEngine.isPaused = false
        check(activeEngine.replayEngine.loadReplay(replayName)) { "Unable to load replay: $replayName" }
    }

    private fun loadDirectMap(activeEngine: GameEngine, mapPath: String) {
        prepareActiveGameLoad(activeEngine)
        activeEngine.currentMapPath = mapPath
        if (noFog) {
            activeEngine.networkEngine.roomSettings.fogMode = 0
            activeEngine.networkEngine.roomSettings.revealedMap = true
        }
        activeEngine.loadGame(true, GameMode.normal)
    }

    private fun loadSavedGame(activeEngine: GameEngine, saveName: String) {
        activeEngine.networkEngine?.disconnectNetworking("loading new save")
        prepareActiveGameLoad(activeEngine)
        check(activeEngine.gameSaver.loadSaveFile(saveName, false)) {
            "Unable to load saved game: $saveName"
        }
        activeEngine.applyLoadedSinglePlayerFogRules()
    }

    private fun loadMapSnapshot(activeEngine: GameEngine, snapshot: MapSnapshot) {
        runningMenuBackground = false
        activeEngine.isStopped = false
        activeEngine.isPaused = false
        activeEngine.restoreMapSnapshot(snapshot)
    }

    private fun loadBattleRoomMap(
        activeEngine: GameEngine,
        config: BattleRoomLaunchConfig,
        sessionToken: Long = 0L,
    ) {
        prepareActiveGameLoad(activeEngine)
        activeEngine.currentMapPath = config.room.mapPath
        val networkEngine = activeEngine.configureLocalBattleRoom(config, "Slick") ?: run {
            if (config.room.isSavedGame) {
                loadSavedGame(activeEngine, config.room.mapPath)
            } else {
                loadDirectMap(activeEngine, config.room.mapPath)
            }
            return
        }

        startedBattleRoomGameSetupComplete = false
        check(networkEngine.startBattleRoomGame()) { "Unable to start Slick battle room game" }
        completeStartedBattleRoomGame(activeEngine, sessionToken)
    }

    private fun loadMenuBackground(activeEngine: GameEngine, request: SlickSessionRequest) {
        // Cleared up front: unlike a level load, a failing menu background must not be retried.
        clearPendingRequest(request)
        val loaded = loadOrReportError(activeEngine.currentMapPath ?: "") {
            activeEngine.isStopped = true
            activeEngine.isPaused = true
            activeEngine.loadMenuBackground()
        }
        if (!loaded) return
        runningMenuBackground = true
        beginRunningMap(activeEngine.currentMapPath, 0L)
    }

    private fun setupBattleRoomGame(activeEngine: GameEngine) {
        val networkEngine = activeEngine.networkEngine
        if (networkEngine.isMapViewer) {
            io.github.rwx.ui.BattleRoomUiBridge.setupGame()
            return
        }
        gameSession.consumePendingModReload(activeEngine)
        prepareActiveGameLoad(activeEngine)
        activeEngine.remoteMapStream = null
        when (networkEngine.roomSettings.gameModeType) {
            GameModeType.savedGame -> {
                if (!networkEngine.isServer) {
                    activeEngine.gameSaver.readSaveFromStream(networkEngine.receivedSaveGameStream, true, false, false)
                    activeEngine.gameUI?.messageManager?.addMessage(null, "Note: Game was started from a saved game.")
                } else {
                    activeEngine.gameSaver.loadSaveFile(networkEngine.roomSettings.mapPath, true)
                }
            }

            GameModeType.customMap -> {
                if (!networkEngine.isServer) {
                    activeEngine.currentMapPath = ""
                    activeEngine.remoteMapStream = networkEngine.receivedCustomMapStream
                    activeEngine.loadGame(true, GameMode.normal)
                    activeEngine.gameUI?.messageManager?.addMessage(
                        null,
                        "Note: Game was started from a custom map on server.",
                    )
                } else {
                    activeEngine.currentMapPath = networkEngine.selectedMapPath
                    activeEngine.loadGame(true, GameMode.normal)
                }
            }

            else -> {
                activeEngine.currentMapPath = networkEngine.selectedMapPath
                activeEngine.loadGame(true, GameMode.normal)
            }
        }
    }

    private fun completeStartedBattleRoomGame(activeEngine: GameEngine, sessionToken: Long = 0L) {
        if (startedBattleRoomGameSetupComplete) return
        val networkEngine = activeEngine.networkEngine ?: return
        startedBattleRoomGameSetupComplete = true
        runCatching {
            setupBattleRoomGame(activeEngine)
            applyNoFogOverride(activeEngine)
            runningMenuBackground = false
            runningMapPath =
                gameSession.linkedViewedMapPath ?: networkEngine.selectedMapPath ?: activeEngine.currentMapPath
            runningSessionToken = sessionToken
            readyNotifiedMapPath = null
            renderedFramesForRunningMap = 0
        }.onFailure { error ->
            startedBattleRoomGameSetupComplete = false
            throw error
        }
    }

    private fun applyNoFogOverride(activeEngine: GameEngine) {
        if (!noFog) return
        activeEngine.tileMap?.fogEnabled = false
        activeEngine.tileMap?.fogPeriodicMaintenanceEnabled = false
        activeEngine.tileMap?.fogRenderActive = true
    }

    private fun prepareActiveGameLoad(activeEngine: GameEngine) {
        runningMenuBackground = false
        activeEngine.isStopped = false
        activeEngine.isPaused = false
        activeEngine.minimap?.release()
    }

    private fun notifyReadyAfterVisibleFrames(activeEngine: GameEngine) {
        val mapPath = runningMapPath ?: return
        if (!shouldCountSlickReadyFrame(
                hasLoadedLevel = activeEngine.hasLoadedLevel,
                runningMapPath = mapPath,
                readyNotifiedMapPath = readyNotifiedMapPath,
            )
        ) {
            return
        }
        // 「就绪」不能只等一帧：图块缓存没排干就报 ready，Compose 会立刻切进战局，
        // 玩家看到的第一帧是半张地图加残影，这是进战局画面不同步的主因之一。
        // 先逼它排干，最多等 SLICK_READY_DRAIN_MAX_FRAMES 帧，超时照样放行，不会把进局卡死。
        if (!layerBuffersSettled()) {
            armUrgentLayerBufferDrain()
            readyDrainWaitFrames += 1
            if (readyDrainWaitFrames <= SLICK_READY_DRAIN_MAX_FRAMES) return
            TileMap.layerBufferManager.renderVisiblePendingRedrawsNow()
        }
        readyDrainWaitFrames = 0
        renderedFramesForRunningMap += 1
        if (renderedFramesForRunningMap >= READY_FRAME_COUNT) {
            readyNotifiedMapPath = mapPath
            onMapReady(mapPath, runningSessionToken)
        }
    }

    private fun layerBuffersSettled(): Boolean =
        runCatching { !TileMap.layerBufferManager.hasVisiblePendingRedraws() }.getOrDefault(true)

    private fun updatePointerCursor(container: GameContainer, activeEngine: GameEngine) {
        val shouldApply = gameVisible &&
                activeEngine.hasLoadedLevel &&
                !activeEngine.isMenuBackgroundMap &&
                activeEngine.tileMap?.isCursorActive == true &&
                runningMapPath != null &&
                !runningMenuBackground
        if (shouldApply == pointerCursorApplied) return
        pointerCursorApplied = if (shouldApply) {
            applyPointerCursor(container)
        } else {
            runCatching { container.setDefaultMouseCursor() }
            false
        }
    }

    fun submit(request: SlickSessionRequest) {
        resetFrameSnapshot()
        startedBattleRoomGameSetupComplete = false
        if (request != SlickSessionRequest.MenuBackground) {
            // The menu background keeps its flag until its own load replaces it.
            runningMenuBackground = false
        }
        pendingRequest = request
    }

    /** 新对局开始前丢弃渲染器里属于旧对局的待加载/运行状态，避免旧世界被当成新对局。 */
    fun resetForNewSession() {
        pendingRequest = null
        runningMapPath = null
        runningSessionToken = 0L
        readyNotifiedMapPath = null
        renderedFramesForRunningMap = 0
        readyDrainWaitFrames = 0
        presentationHoldFrames = 0
        startedBattleRoomGameSetupComplete = false
        runningMenuBackground = false
        clearUrgentLayerBufferDrain()
    }

    /** 渲染器里是否正停留着一局可继续的战场对局（不是菜单背景）。 */
    fun isRunningBattleGame(): Boolean = runningMapPath != null && !runningMenuBackground

    fun currentFrameSnapshot(): SlickFrameSnapshot? = latestFrameSnapshot

    fun requestFrameSnapshot(timeoutMillis: Long): SlickFrameSnapshot? {
        val request = CompletableFuture<SlickFrameSnapshot?>()
        pendingFrameSnapshotRequest.getAndSet(request)?.complete(latestFrameSnapshot)
        return runCatching {
            request.get(timeoutMillis, TimeUnit.MILLISECONDS)
        }.getOrElse {
            pendingFrameSnapshotRequest.compareAndSet(request, null)
            latestFrameSnapshot
        }
    }

    fun setGameVisible(visible: Boolean, pausedBackground: Boolean = false) {
        gameVisible = visible
        this.pausedBackground = pausedBackground
    }

    fun requestSize(width: Int, height: Int) {
        pendingWidth = width
        pendingHeight = height
    }

    /** Queues [command] for the render thread's next drain without waiting for its result. */
    fun postEngineCommand(label: String, command: (GameEngine) -> Any?) {
        pendingEngineCommands.add(PendingEngineCommand(label, command))
    }

    /**
     * Queues [command] and waits for the render thread to run it, returning its result. Returns
     * null when it does not complete within [timeoutMillis] (render thread mid-load or shutting
     * down); the command is then abandoned so it cannot apply late and surprise the caller.
     */
    fun <T> awaitEngineCommand(label: String, timeoutMillis: Long, command: (GameEngine) -> T?): T? {
        val pending = PendingEngineCommand(label) { engine -> command(engine) }
        pendingEngineCommands.add(pending)
        return try {
            @Suppress("UNCHECKED_CAST")
            pending.result.get(timeoutMillis, TimeUnit.MILLISECONDS) as T?
        } catch (error: Exception) {
            pending.abandoned.set(true)
            logger.warn { "Engine command did not complete on the render thread: $label ($error)" }
            null
        }
    }

    fun pollTextInputRequests(): List<SlickTextInputRequest> {
        val requests = mutableListOf<SlickTextInputRequest>()
        while (true) {
            requests += pendingTextInputRequests.poll() ?: break
        }
        return requests
    }

    fun submitTextInput(requestId: Int, text: String) {
        pendingTextInputResponses.add(PendingTextInputResponse(requestId, text, cancel = false))
    }

    fun cancelTextInput(requestId: Int) {
        pendingTextInputResponses.add(PendingTextInputResponse(requestId, null, cancel = true))
    }

    internal fun runPendingNonRenderingWork(drainEngineCommands: Boolean = false): Boolean {
        val activeEngine = engine ?: return false
        var didWork = false
        if (drainEngineCommands) {
            didWork = applyPendingEngineCommands(activeEngine) || didWork
            didWork = applyPendingTextInputResponses() || didWork
        }
        if (completedModReload != null) return didWork
        val reload = preparedModReload ?: return didWork
        preparedModReload = null
        val error = runCatching {
            activeEngine.renderGraphicsEngine = reload.graphicsEngine
            try {
                TileMap.buildFogSmoothAtlas(reload.graphicsEngine)
                reloadMods(activeEngine)
            } finally {
                activeEngine.renderGraphicsEngine = graphicsEngine
            }
        }.exceptionOrNull()
        completedModReload = CompletedModReload(reload.request, error)
        return true
    }

    private fun prepareModReload(activeEngine: GameEngine): Boolean {
        if (preparedModReload != null || completedModReload != null) return false
        val request = modReloadQueue.takePending() ?: return false
        val reloadGraphicsEngine = contextBoundSlickGraphics(graphicsEngine, SlickGlContext(checkNotNull(SlickCanvasHost.gameCanvas() as? SlickAwtGLCanvas)))
        val error = runCatching {
            graphicsEngine.resetBackendState()
            activeEngine.minimap?.bindGraphicsBackend(reloadGraphicsEngine)
            TileMap.layerBufferManager.releaseLayerBuffers()
            TileMap.layerBufferManager = LayerBufferManager()
            TileMap.layerBufferManager.bindGraphicsBackend(reloadGraphicsEngine)
            TileMap.releaseFogSmoothAtlas()
        }.exceptionOrNull()
        if (error == null) {
            preparedModReload = PreparedModReload(request, reloadGraphicsEngine)
        } else {
            completedModReload = CompletedModReload(request, error)
            completeModReload(activeEngine)
        }
        return true
    }

    private fun completeModReload(activeEngine: GameEngine) {
        val completion = completedModReload ?: return
        completedModReload = null
        val cacheResetError = runCatching {
            resetSlickRenderCaches(activeEngine)
        }.exceptionOrNull()
        val error = completion.error?.also { reloadError ->
            cacheResetError?.let(reloadError::addSuppressed)
        } ?: cacheResetError
        if (error == null) {
            completion.request.complete(Unit)
        } else {
            completion.request.completeExceptionally(error)
        }
    }

    private fun reloadMods(activeEngine: GameEngine) {
        try {
            activeEngine.beginLoadingStatus("Loading custom unit data", 12)
            activeEngine.loadLevel("Loading custom unit data")
            activeEngine.modManager.saveModSelection()
            activeEngine.modManager.applyAndSaveMods()
            gameSession.clearPendingModReload()
            activeEngine.markLoadingStatusComplete("Mods reloaded")
            activeEngine.settingsEngine.save()
            activeEngine.gameUI?.showMediumPriorityMessage("Mods reloaded")
        } catch (error: Throwable) {
            logger.warn(error) { "Failed to reload mods" }
            activeEngine.gameUI?.showHighPriorityMessage("Mod reload failed: ${error.message ?: error.javaClass.simpleName}")
            throw error
        }
    }

    private fun applyPendingEngineCommands(activeEngine: GameEngine): Boolean {
        var didWork = false
        while (true) {
            val pending = pendingEngineCommands.poll() ?: break
            didWork = true
            if (pending.abandoned.get()) continue
            val outcome = runCatching { pending.command(activeEngine) }
            outcome.exceptionOrNull()?.let { error ->
                logger.warn(error) { "Engine command failed: ${pending.label}" }
            }
            pending.result.complete(outcome.getOrNull())
        }
        return didWork
    }

    private fun applyPendingTextInputResponses(): Boolean {
        var didWork = false
        while (true) {
            val response = pendingTextInputResponses.poll() ?: break
            didWork = true
            val handler = pendingTextInputHandlers.remove(response.requestId) ?: continue
            runCatching {
                if (response.cancel) {
                    handler.cancelPasswordEntry()
                } else {
                    handler.submitPassword(response.text.orEmpty())
                }
            }.onFailure { error ->
                logger.warn(error) { "Failed to apply Slick text input response" }
            }
        }
        return didWork
    }

    /**
     * 交换缓冲前读回整帧：世界、引擎自己的 HUD、以及 Compose 覆盖层都已经提交，
     * 这份像素才等于屏幕上真正会出现的那一帧。快照面板、退出帧、截图三条路径共用它。
     */
    fun captureCompositedFrameSnapshot(container: GameContainer) {
        val hasPendingRequest = pendingFrameSnapshotRequest.get() != null
        val wantsScreenshot = screenshotRequested
        val wantsRefresh = SlickCanvasHost.snapshotPanelActive && snapshotRefreshDue()
        var armedFrames = compositedCaptureFrames.get()
        var wantsArmed = false
        while (armedFrames > 0) {
            if (compositedCaptureFrames.compareAndSet(armedFrames, armedFrames - 1)) {
                wantsArmed = true
                break
            }
            armedFrames = compositedCaptureFrames.get()
        }
        if (!hasPendingRequest && !wantsScreenshot && !wantsRefresh && !wantsArmed) return
        val snapshot = captureFrameSnapshot(container) ?: return
        pendingFrameSnapshotRequest.get()?.let { completeFrameSnapshotRequest(it, snapshot) }
        if (wantsScreenshot) {
            screenshotRequested = false
            saveScreenshot(snapshot)
        }
    }

    private fun snapshotRefreshDue(): Boolean {
        val now = System.nanoTime()
        val last = lastSnapshotRefreshNanos.get()
        if (now - last < SNAPSHOT_REFRESH_MIN_INTERVAL_NANOS) return false
        return lastSnapshotRefreshNanos.compareAndSet(last, now)
    }

    private fun pollScreenshotHotkeys(activeEngine: GameEngine) {
        val controller = activeEngine.inputController ?: return
        // 引擎里原本挂了两条绑定（CTRL+SHIFT+ALT+S / +D），代码从来没轮询过，等于没实现。
        val requested = runCatching {
            controller.ae?.a() == true || controller.af?.a() == true
        }.getOrDefault(false)
        if (requested) requestScreenshot()
    }

    /** 截图落盘：PNG 写到根目录的 screenshots/，编码丢给后台线程，不卡渲染帧。 */
    private fun saveScreenshot(snapshot: SlickFrameSnapshot) {
        val pixels = snapshot.pixels
        val width = snapshot.width
        val height = snapshot.height
        val name = "rwx-" + screenshotStampFormat.format(Date()) + "-" + width + "x" + height + ".png"
        val out = File(screenshotDirectory, name)
        Thread({
            val result = runCatching {
                val image = java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB)
                image.setRGB(0, 0, width, height, pixels, 0, width)
                screenshotDirectory.mkdirs()
                if (!ImageIO.write(image, "png", out)) error("PNG writer unavailable")
                Unit
            }
            result.onSuccess {
                println("RWX_SCREENSHOT:" + out.absolutePath)
                System.out.flush()
                GameEngine.addUIMessage(null, "截图已保存: " + out.name)
            }.onFailure { error ->
                logger.warn(error) { "Failed to write Slick screenshot" }
                println("RWX_SCREENSHOT_FAILED:" + error.message)
                System.out.flush()
                GameEngine.addUIMessage(null, "截图保存失败: " + (error.message ?: error.javaClass.simpleName))
            }
        }, "rwx-screenshot").start()
    }

    private fun resetFrameSnapshot() {
        latestFrameSnapshot = null
    }

    private fun captureFrameSnapshot(container: GameContainer): SlickFrameSnapshot? {
        val framebufferSize = (container as? EmbeddedSlickGameContainer)?.currentFramebufferSize()
        val width = framebufferSize?.width?.takeIf { it > 0 }
            ?: container.width.takeIf { it > 0 }
        val height = framebufferSize?.height?.takeIf { it > 0 }
            ?: container.height.takeIf { it > 0 }
        if (width == null || height == null) {
            return null
        }
        return runCatching {
            readBackBufferSnapshot(width, height, ++latestFrameSnapshotSequence).also { latestFrameSnapshot = it }
        }.onFailure { error ->
            logger.warn(error) { "Failed to capture Slick frame snapshot" }
        }.getOrNull()
    }

    private fun completeFrameSnapshotRequest(
        request: CompletableFuture<SlickFrameSnapshot?>,
        snapshot: SlickFrameSnapshot?,
    ) {
        if (pendingFrameSnapshotRequest.compareAndSet(request, null)) {
            request.complete(snapshot)
        }
    }

    private var rwxReadBackBuffer: java.nio.ByteBuffer? = null

    private fun readBackBufferSnapshot(width: Int, height: Int, sequence: Long): SlickFrameSnapshot {
        // RWX：堆外回读缓冲复用，只在容量不足时重建（1080p 每次读回原本要新建 16MB 直接内存）。
        var buffer = rwxReadBackBuffer
        if (buffer == null || buffer.capacity() < width * height * 4) {
            buffer = BufferUtils.createByteBuffer(width * height * 4)
            rwxReadBackBuffer = buffer
        }
        buffer.clear()
        GL11.glReadBuffer(GL11.GL_BACK)
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1)
        GL11.glReadPixels(0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer)

        // pixels 每帧新建：saveScreenshot 的后台线程和快照面板都会持有这个数组，
        // 复用会让它们读到下一帧的像素。堆外 buffer 只在函数内使用，可以复用。
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val sourceRow = height - 1 - y
            for (x in 0 until width) {
                val sourceOffset = (sourceRow * width + x) * 4
                val red = buffer.get(sourceOffset).toInt() and 0xff
                val green = buffer.get(sourceOffset + 1).toInt() and 0xff
                val blue = buffer.get(sourceOffset + 2).toInt() and 0xff
                pixels[y * width + x] = 0xff000000.toInt() or (red shl 16) or (green shl 8) or blue
            }
        }
        return SlickFrameSnapshot(width, height, pixels, sequence)
    }

    private fun applyPendingInputEvents(activeEngine: GameEngine) {
        if (resetViewInput.getAndSet(false) || gameSession.isMapViewInputBlocked) {
            keyStates.fill(false)
            view.pointerState.processEvent(0f, 0f, false, -1)
            activeEngine.clearInputState()
        }
        if (gameSession.isMapViewInputBlocked) return
        var pendingMotion: SlickInputEvent.Motion? = null
        while (true) {
            val event = pendingInputEvents.poll() ?: break
            pendingInputEventCount.decrementAndGet()
            if (event is SlickInputEvent.Motion) {
                pendingMotion = event
                continue
            }
            pendingMotion?.let {
                applyInputEvent(activeEngine, it)
            }
            pendingMotion = null
            applyInputEvent(activeEngine, event)
        }
        pendingMotion?.let {
            applyInputEvent(activeEngine, it)
        }
    }

    private fun applyInputEvent(activeEngine: GameEngine, event: SlickInputEvent) {
        when (event) {
            is SlickInputEvent.PointerButton -> {
                view.pointerState.processEvent(event.x, event.y, event.down, event.pointerId)
            }

            is SlickInputEvent.Motion -> {
                view.pointerState.setStart(event.x, event.y)
            }

            is SlickInputEvent.Wheel -> {
                activeEngine.queueMouseWheelDelta(event.change)
            }

            is SlickInputEvent.Key -> {
                setKeyState(activeEngine, event.slickKey, event.down)
            }
        }
    }

    override fun mousePressed(button: Int, x: Int, y: Int) {
        val pointerId = pointerIdForButton(button)
        if (pointerId != -1) {
            enqueueInputEvent(SlickInputEvent.PointerButton(x.toFloat(), y.toFloat(), true, pointerId))
        }
        logSlickMenuInput("slickMousePressed button=$button pointerId=$pointerId xy=$x,$y ${engineTouchState()}")
    }

    override fun mouseReleased(button: Int, x: Int, y: Int) {
        val pointerId = pointerIdForButton(button)
        if (pointerId != -1) {
            enqueueInputEvent(SlickInputEvent.PointerButton(x.toFloat(), y.toFloat(), false, pointerId))
        }
        logSlickMenuInput("slickMouseReleased button=$button pointerId=$pointerId xy=$x,$y ${engineTouchState()}")
    }

    override fun mouseDragged(oldx: Int, oldy: Int, newx: Int, newy: Int) {
        enqueueInputEvent(SlickInputEvent.Motion(newx.toFloat(), newy.toFloat()))
    }

    override fun mouseMoved(oldx: Int, oldy: Int, newx: Int, newy: Int) {
        enqueueInputEvent(SlickInputEvent.Motion(newx.toFloat(), newy.toFloat()))
    }

    override fun mouseWheelMoved(change: Int) {
        enqueueInputEvent(SlickInputEvent.Wheel(change))
    }

    fun submitOverlayPointer(x: Float, y: Float, down: Boolean, pointerId: Int) {
        enqueueInputEvent(SlickInputEvent.PointerButton(x, y, down, pointerId))
    }

    fun moveOverlayPointer(x: Float, y: Float) {
        enqueueInputEvent(SlickInputEvent.Motion(x, y))
    }

    fun submitOverlayMouseWheel(change: Int) {
        enqueueInputEvent(SlickInputEvent.Wheel(change))
    }

    override fun keyPressed(key: Int, c: Char) {
        enqueueInputEvent(SlickInputEvent.Key(key, true))
    }

    override fun keyReleased(key: Int, c: Char) {
        enqueueInputEvent(SlickInputEvent.Key(key, false))
    }

    @Synchronized
    fun clearPendingViewInput() {
        pendingInputEvents.clear()
        pendingInputEventCount.set(0)
        resetViewInput.set(true)
    }

    @Synchronized
    private fun enqueueInputEvent(event: SlickInputEvent) {
        if (gameSession.isMapViewInputBlocked || resetViewInput.get()) return
        pendingInputEventCount.incrementAndGet()
        pendingInputEvents.add(event)
    }

    private fun setKeyState(activeEngine: GameEngine, slickKey: Int, down: Boolean) {
        if (slickKey !in keyStates.indices || keyStates[slickKey] == down) return
        keyStates[slickKey] = down
        val androidKey = SlickToAndroidKeycodes.convertSlickToAndroidKeyCode(slickKey)
        if (androidKey != 0) {
            activeEngine.setKeyState(androidKey, down)
        }
    }

    private fun pointerIdForButton(button: Int): Int = when (button) {
        Input.MOUSE_LEFT_BUTTON -> 1
        Input.MOUSE_RIGHT_BUTTON -> 2
        Input.MOUSE_MIDDLE_BUTTON -> 3
        else -> -1
    }

    private fun logSlickMenuInput(message: String) {
        if (debugSlickMenuInput) {
            logger.info { "RWX_DEBUG_SLICK_MENU $message" }
        }
    }

    private fun engineTouchState(): String {
        val activeEngine = engine ?: return "engine=null"
        return runCatching {
            val pointerCount = activeEngine.getTouchPointerCount()
            val pointerId0 = if (pointerCount > 0) activeEngine.getTouchPointerId(0) else -1
            "touch=${activeEngine.getTouchX()},${activeEngine.getTouchY()} touchDown=${activeEngine.isTouchDown()} pointerCount=$pointerCount pointerId0=$pointerId0 menuDragging=${activeEngine.gameUI?.isDraggingSelection}"
        }.getOrElse { error ->
            "engineTouchStateError=${error.javaClass.simpleName}:${error.message.orEmpty()}"
        }
    }

    private class SlickCoreGameView(
        private val menuController: InGameMenuController,
        // RWX：入队指针入口的转发（等价 AWT 鼠标事件）。视图是嵌套类，拿不到外层 SlickGame，
        // 所以在构造时把外层的方法传进来。
        private val submitPointerEvent: (Float, Float, Boolean, Int) -> Unit,
        private val sendPointerMotion: (Float, Float) -> Unit,
    ) : CoreGameView {
        val pointerState = MultiTouchPointerState()
        private var rendering = true

        override fun pause() {
            rendering = false
        }

        override fun isActive(): Boolean = true

        override fun isContinuousRendering(): Boolean = true

        override fun isRendering(): Boolean = rendering

        override fun getInGameMenuController(): InGameMenuController = menuController

        override fun onResume() {
            rendering = true
        }

        override fun getSettings(): MultiTouchPointerState = pointerState

        init {
            // RWX：把平台层真实的指针入口暴露给测试注入，走的是和 AWT 事件同一条路。
            RwxInputBridge.injector = { x, y, down -> pointerState.processEvent(x, y, down, 0) }
            // 入队路径：和 AWT 鼠标事件一样先排队，再由游戏循环按帧应用（点选/下令要这条）。
            RwxInputBridge.pointerSubmitter = { x, y, down, id -> submitPointerEvent(x, y, down, id) }
            RwxInputBridge.pointerMotion = { x, y -> sendPointerMotion(x, y) }
            RwxInputBridge.stateProbe = { "isDown=" + pointerState.rwxIsDown() + " numPointers=" + pointerState.rwxNumPointers() + " wasDown=" + pointerState.wasDown() + " lastNum=" + pointerState.getLastNumPointers() }
        }

        override fun onSizeChanged() = Unit

        override fun stopRender() {
            rendering = false
        }
    }

    private sealed interface SlickInputEvent {
        data class PointerButton(
            val x: Float,
            val y: Float,
            val down: Boolean,
            val pointerId: Int,
        ) : SlickInputEvent

        data class Motion(
            val x: Float,
            val y: Float,
        ) : SlickInputEvent

        data class Wheel(
            val change: Int,
        ) : SlickInputEvent

        data class Key(
            val slickKey: Int,
            val down: Boolean,
        ) : SlickInputEvent
    }

    private companion object {
        const val SLICK_KEY_COUNT = 224
        const val READY_FRAME_COUNT = 1

        /** 加载期间一次排干图块缓存的时间预算；正常帧只用 [SLICK_LAYER_REDRAW_BUDGET_MS]。 */
        const val SLICK_LAYER_REDRAW_BUDGET_MS_LOADING = 40

        /** 快照面板可见时读回整帧的最小间隔，约 30 帧每秒。 */
        const val SNAPSHOT_REFRESH_MIN_INTERVAL_NANOS = 32_000_000L

        const val SLICK_CAPTURE_ARM_FRAMES = 3

        /** 等待图块缓存排干的上限帧数。 */
        const val SLICK_READY_DRAIN_MAX_FRAMES = 90

        /** 首帧没画好之前最多压住交换缓冲多少帧，超时照常放行，不会把画面冻死。 */
        const val SLICK_PRESENTATION_HOLD_MAX_FRAMES = 3

        /** 加载排干预算的续期窗口。 */
        const val SLICK_URGENT_DRAIN_REUSE_NANOS = 1_000_000_000L

        val screenshotStampFormat = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT)

        val screenshotDirectory: File by lazy { File(DesktopPlatformStorage.defaultRoot(), "screenshots") }
    }
}

/** A session-issued engine mutation waiting for the render thread that owns the engine. */
private class PendingEngineCommand(
    val label: String,
    val command: (GameEngine) -> Any?,
) {
    val result = CompletableFuture<Any?>()

    /** Set when the poster stopped waiting; the drain then skips the command entirely. */
    val abandoned = AtomicBoolean(false)
}

private data class PendingTextInputResponse(
    val requestId: Int,
    val text: String?,
    val cancel: Boolean,
)

data class SlickFrameSnapshot(
    val width: Int,
    val height: Int,
    val pixels: IntArray,
    val sequence: Long,
)

/**
 * RWX：平台层输入注入桥（测试用）。
 * 走的是 SlickInputEvent.PointerButton 同一条链路（pointerState.processEvent），
 * 不经过操作系统，所以窗口在后台也能生效。
 */
object RwxInputBridge {
    @Volatile
    var injector: ((Float, Float, Boolean) -> Unit)? = null

    @Volatile
    var stateProbe: (() -> String)? = null

    @Volatile
    var screenshotAction: (() -> Unit)? = null

    @Volatile
    var screenshotDirProvider: (() -> String)? = null

    /**
     * RWX：走「入队」的指针入口，等价真实鼠标事件。
     * injector 是直接写 pointerState，点选这种一次性的判定吃不到；
     * 这条会进 SlickGame 的 pendingInputEvents，在游戏循环里按同一帧顺序应用。
     */
    @Volatile
    var pointerSubmitter: ((Float, Float, Boolean, Int) -> Unit)? = null

    /** RWX：等价鼠标移动，用来给点选/拖框预设起点。 */
    @Volatile
    var pointerMotion: ((Float, Float) -> Unit)? = null

    fun submitPointer(x: Float, y: Float, down: Boolean, pointerId: Int): Boolean {
        val f = pointerSubmitter ?: return false
        f(x, y, down, pointerId)
        return true
    }

    fun motion(x: Float, y: Float): Boolean {
        val f = pointerMotion ?: return false
        f(x, y)
        return true
    }

    fun screenshot(): Boolean {
        val a = screenshotAction ?: return false
        a()
        return true
    }

    fun screenshotDir(): String = screenshotDirProvider?.invoke() ?: ""

    fun probe(): String = stateProbe?.invoke() ?: "no-probe"

    fun isReady(): Boolean = injector != null

    fun press(x: Float, y: Float): Boolean {
        val f = injector ?: return false
        f(x, y, true)
        return true
    }

    fun release(x: Float, y: Float): Boolean {
        val f = injector ?: return false
        f(x, y, false)
        return true
    }
}
