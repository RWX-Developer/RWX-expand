package io.github.rwx.slick

import io.github.rwx.probe.RwxFlags

import com.corrodinggames.rts.gameFramework.GameEngine
import com.corrodinggames.rts.gameFramework.PlatformCallbacks
import com.corrodinggames.rts.gameFramework.graphics.GraphicsEngine
import io.github.rwx.DesktopRenderBackend
import io.github.rwx.PlatformStorage
import io.github.rwx.geometry.Viewport
import io.github.rwx.logger
import io.github.rwx.platform.CoreGameView
import io.github.rwx.render.RenderBackend
import io.github.rwx.session.*
import io.github.rwx.ui.CoreUiEventQueue
import java.awt.Canvas
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.swing.SwingUtilities

class SlickGameSession(
    private val storage: PlatformStorage,
    registerShutdownHook: Boolean = true,
) : GameSession() {
    override val renderBackend: RenderBackend = DesktopRenderBackend.Slick
    private val running = AtomicBoolean(false)
    private val requestState = SlickSessionRequestState()
    private val stopRequested = AtomicBoolean(false)

    private val loadingStatusTracker = SlickLoadingStatusTracker()
    private val textInputBridge = SlickTextInputBridge()

    /**
     * 加载阶段计时。引擎的 `loadLevel("...")` 会在每个阶段边界回调一次状态文本，
     * 这里顺手记时间差，就能得到「点进地图 → 第一帧」的完整分段耗时。
     * 默认开启（只写 logs/rwx-full.log），`-Drwx.loadTrace=0` 关闭。
     */
    private val loadTraceEnabled =
        RwxFlags.getString("RWX_LOAD_TRACE", "rwx.loadTrace", "1") != "0"
    @Volatile
    private var loadTraceStartNanos = 0L
    @Volatile
    private var loadTraceLastNanos = 0L
    @Volatile
    private var loadTraceLines = 0

    /**
     * Wakes [ensureStarted] waiters whenever engine-startup state may have changed. Waiters grab
     * the current future *before* re-checking state, then wait on it, so a signal can never be
     * lost; [signalEngineStartup] swaps in a fresh future and completes the old one.
     */
    private val engineStartupWaiters = AtomicReference(CompletableFuture<Unit>())
    @Volatile
    private var game: SlickGame? = null
    @Volatile
    private var container: EmbeddedSlickGameContainer? = null
    @Volatile
    private var renderThread: Thread? = null

    fun activeGame(): SlickGame? = if (running.get()) game else null

    @Volatile
    private var lastSlickViewport: Viewport = Viewport(1280, 720)

    private val frameSnapshotState =
        AtomicReference<SlickFrameSnapshot?>(null)
    @Volatile
    private var rendererStartupError: Throwable? = null

    @Volatile
    private var gameVisible: Boolean = false

    @Volatile
    private var pausedBackground: Boolean = false

    init {
        SlickCanvasHost.setResizeController(::resizeFromCanvasHost)
        SlickCanvasHost.setRendererShutdown(::stopRendererAndWait)
        if (registerShutdownHook) {
            Runtime.getRuntime().addShutdownHook(
                Thread({
                    stop()
                }, "RWX-slick-embedded-shutdown")
            )
        }
    }

    fun start(
        canvas: Canvas,
        request: SlickSessionRequest,
        viewport: Viewport,
        visible: Boolean,
        pausedBackground: Boolean,
    ): SlickGame {
        val width = viewport.width.coerceAtLeast(320)
        val height = viewport.height.coerceAtLeast(240)
        // `running` is the single-starter gate: exactly one caller flips it and owns the startup
        // sequence below. A losing caller waits out the winner's tiny publish window instead of
        // failing spuriously; only a genuinely stopping runtime raises the error.
        if (!running.compareAndSet(false, true)) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (System.nanoTime() < deadline) {
                game?.let { return it }
                if (stopRequested.get() || !running.get()) break
                Thread.sleep(10)
            }
            return game ?: error("Slick runtime is stopping")
        }

        try {
            stopRequested.set(false)
            configureLegacyDesktopPlatform()
            storage.createDirectories()
            val createdGame = createGame(request, width, height).also { game = it }

            Thread({
                var containerToDestroy: EmbeddedSlickGameContainer? = null
                try {
                    configureLwjgl2Natives()
                    waitForDisplayableCanvas(canvas)
                    if (stopRequested.get()) return@Thread
                    val displayWidth = canvas.width.takeIf { it > 0 } ?: width
                    val displayHeight = canvas.height.takeIf { it > 0 } ?: height
                    createdGame.requestSize(displayWidth, displayHeight)
                    val createdContainer = EmbeddedSlickGameContainer(
                        createdGame,
                        displayWidth.coerceAtLeast(320),
                        displayHeight.coerceAtLeast(240),
                        false,
                        parentCanvas = canvas,
                        onParentCanvasResize = createdGame::requestSize,
                    )
                    containerToDestroy = createdContainer
                    container = createdContainer
                    createdContainer.setDisplayMode(
                        displayWidth.coerceAtLeast(320),
                        displayHeight.coerceAtLeast(240),
                        false,
                    )
                    createdContainer.setForceExit(false)
                    createdContainer.setAlwaysRender(true)
                    createdContainer.setUpdateOnlyWhenVisible(false)
                    createdContainer.setShowFPS(false)
                    createdContainer.setTargetFrameRate(300)
                    SlickCanvasHost.requestGameFocus()
                    if (stopRequested.get()) {
                        createdContainer.requestExitFromAnyThread()
                    }
                    createdContainer.start()
                } catch (error: Throwable) {
                    handleRendererStartupError(error)
                    handleMapError(request.loadingPath.orEmpty(), error, request.sessionToken)
                } finally {
                    // Linux JAWT surfaces retain their creator thread's JNIEnv, so release before this thread exits.
                    runCatching { containerToDestroy?.destroy() }
                        .onFailure { error -> logger.warn(error) { "Failed to destroy the embedded Slick container" } }
                    container = null
                    game = null
                    renderThread = null
                    stopRequested.set(false)
                    running.set(false)
                    handleRendererStopped()
                }
            }, RENDER_THREAD_NAME).apply {
                isDaemon = true
                renderThread = this
                start()
            }

            createdGame.setGameVisible(visible, pausedBackground)
            return createdGame
        } catch (error: Throwable) {
            game = null
            container = null
            renderThread = null
            stopRequested.set(false)
            running.set(false)
            throw error
        }
    }

    fun stop() {
        stopRequested.set(true)
        game = null
        val containerToStop = container
        container = null
        containerToStop?.requestExitFromAnyThread()
    }
    fun stopAndWait(timeoutMillis: Long) {
        val thread = renderThread
        stop()
        if (thread == null || thread === Thread.currentThread() || !thread.isAlive) return
        require(timeoutMillis > 0) { "Renderer join timeout must be positive" }
        thread.join(timeoutMillis)
        check(!thread.isAlive) { "Slick render thread did not exit within ${timeoutMillis}ms; native canvas must remain alive" }
    }
    private fun createGame(request: SlickSessionRequest, width: Int, height: Int): SlickGame =
        SlickGame(
            graphicsEngine = SlickGraphicsEngine(storage),
            gameSession = this,
            initialWidth = width,
            initialHeight = height,
            initialRequest = request,
            onTextInputRequest = textInputBridge::deliver,
            onMapReady = ::handleMapReady,
            onMapError = { mapPath, error, sessionToken -> handleMapError(mapPath, error, sessionToken) },
            onLoadingStatus = ::handleLoadingStatus,
        )
    private fun configureLwjgl2Natives() {
        System.setProperty("org.lwjgl.opengl.contextAPI", "native")
        val nativesDir = RwxFlags.getString("RWX_SLICK_NATIVES_DIR", "rwx.slick.nativesDir", null)
            ?: return
        System.setProperty("org.lwjgl.librarypath", nativesDir)
        System.setProperty("java.library.path", nativesDir)
    }

    private fun waitForDisplayableCanvas(canvas: Canvas) {
        val deadline = System.nanoTime() + CANVAS_DISPLAY_TIMEOUT_NANOS
        while (System.nanoTime() < deadline) {
            var ready = false
            runCatching {
                if (SwingUtilities.isEventDispatchThread()) {
                    ready = canvas.isDisplayable && canvas.isShowing && canvas.width > 0 && canvas.height > 0
                } else {
                    SwingUtilities.invokeAndWait {
                        canvas.addNotify()
                        canvas.requestFocusInWindow()
                        ready = canvas.isDisplayable && canvas.isShowing && canvas.width > 0 && canvas.height > 0
                    }
                }
            }
            if (ready) return
            Thread.sleep(CANVAS_RETRY_MILLIS)
        }
        check(canvas.isDisplayable && canvas.width > 0 && canvas.height > 0) {
            "Slick parent canvas was not displayable"
        }
    }
    override fun ensureRendererEngine(
        viewport: Viewport,
        graphicsEngine: GraphicsEngine,
        view: CoreGameView,
        platformCallbacks: PlatformCallbacks?,
    ): GameEngine =
        runCatching {
            super.ensureRendererEngine(viewport, graphicsEngine, view, platformCallbacks)
        }.onSuccess {
            rendererStartupError = null
            requestState.clearRequestIf { it.desired is SlickSessionRequest.EnginePreparation }
            signalEngineStartup()
        }.onFailure { error ->
            rendererStartupError = error
            signalEngineStartup()
        }.getOrThrow()

    override fun prepareMapAsync(mapPath: String?, viewport: Viewport) {
        val requestedMapPath = mapPath?.takeIf { it.isNotBlank() } ?: return
        if (isMapLoaded(requestedMapPath)) return
        beginRendererMapPreparation(requestedMapPath)
        prepareRendererRequest(
            viewport,
            SlickSessionRequest.Map(requestedMapPath, loadState.sessionToken),
        )
        startSlickGameIfNeeded()
    }

    override fun prepareSavedGameAsync(saveName: String, viewport: Viewport) {
        val requestedSaveName = saveName.takeIf { it.isNotBlank() } ?: return
        if (isMapLoaded(requestedSaveName)) return
        beginRendererMapPreparation(requestedSaveName)
        prepareRendererRequest(
            viewport,
            SlickSessionRequest.SavedGame(requestedSaveName, loadState.sessionToken),
        )
        startSlickGameIfNeeded()
    }

    override fun prepareMapSnapshotAsync(snapshot: MapSnapshot, viewport: Viewport) {
        if (isMapLoaded(snapshot.mapPath)) return
        beginRendererMapPreparation(
            mapPath = snapshot.mapPath,
            mapSnapshot = snapshot,
            battleRoomConfig = snapshot.battleRoomConfig,
        )
        prepareRendererRequest(
            viewport,
            SlickSessionRequest.MapSnapshotRequest(snapshot, loadState.sessionToken),
        )
        startSlickGameIfNeeded()
    }

    override fun prepareBattleRoomAsync(config: BattleRoomLaunchConfig, viewport: Viewport) {
        val requestedMapPath = config.room.mapPath.takeIf { it.isNotBlank() } ?: return
        if (isMapLoaded(requestedMapPath) && activeRendererBattleRoomConfig() == config) return
        beginRendererMapPreparation(
            mapPath = requestedMapPath,
            battleRoomConfig = config,
        )
        prepareRendererRequest(
            viewport,
            SlickSessionRequest.BattleRoom(config, loadState.sessionToken),
        )
        startSlickGameIfNeeded()
    }

   override fun updateFrame(
       viewport: Viewport,
       deltaSeconds: Float,
       drainVisibleLayerBuffers: Boolean,
   ) {
       lastSlickViewport = normalizedViewport(viewport)
       lastViewport = lastSlickViewport
       if (drainVisibleLayerBuffers) {
           // 加载页要求「把图块缓存排干净」；这个参数以前在这里被直接丢掉，
           // 加载进度就永远卡在最后一小截。
           activeGame()?.armUrgentLayerBufferDrain()
       }
       syncRequestedMapFromSession()
        startSlickGameIfNeeded()
        pollSlickFrameSnapshot()
        activeGame()?.let(textInputBridge::poll)
    }

    // Pixels belong to Slick, not to a cross-renderer texture registry.
    internal fun currentSnapshot(): SlickFrameSnapshot? = activeGame()?.currentFrameSnapshot() ?: frameSnapshotState.get()

    override fun loadPendingMapNow() {
        syncRequestedMapFromSession()
        startSlickGameIfNeeded()
        pollSlickFrameSnapshot()
    }

    protected override fun ensureStarted(viewport: Viewport): GameEngine {
        synchronized(gameLock) {
            activeEngineLocked()?.let { return it }
        }
        val requestedViewport = normalizedViewport(viewport)
        lastSlickViewport = requestedViewport
        lastViewport = requestedViewport
        requestState.replaceIfEmpty(SlickSessionRequest.EnginePreparation)
        rendererStartupError = null

        val canvasDeadline = deadlineAfterMillis(SLICK_CANVAS_INSTALL_TIMEOUT_MILLIS)
        while (SlickCanvasHost.gameCanvas() == null && System.nanoTime() < canvasDeadline) {
            Thread.sleep(SLICK_ENGINE_START_POLL_MILLIS)
        }
        val canvas = checkNotNull(SlickCanvasHost.gameCanvas()) {
            "Slick game canvas was not installed within ${SLICK_CANVAS_INSTALL_TIMEOUT_MILLIS}ms"
        }
        val exposedCanvasForStartup = !canvas.isShowing
        if (exposedCanvasForStartup) {
            // AWTGLCanvas cannot create its GL context while hidden. Keep the in-frame loading UI
            // above it so engine preloading can initialize the native renderer without a UI flash.
            SlickCanvasHost.setGameVisible(visible = true, overlay = true)
        }

        try {
            startSlickGameIfNeeded()
            val engineDeadline = deadlineAfterMillis(SLICK_ENGINE_INITIALIZATION_TIMEOUT_MILLIS)
            while (true) {
                // Grab the waiter before re-checking state so a startup signal that fires between
                // the check and the wait completes this future rather than being lost.
                val waiter = engineStartupWaiters.get()
                synchronized(gameLock) {
                    activeEngineLocked()?.let { return it }
                }
                rendererStartupError?.let { error ->
                    throw IllegalStateException("Unable to start the Slick renderer", error)
                }
                val remainingNanos = engineDeadline - System.nanoTime()
                check(remainingNanos > 0L) {
                    "Slick renderer did not initialize within ${SLICK_ENGINE_INITIALIZATION_TIMEOUT_MILLIS}ms"
                }
                try {
                    waiter.get(remainingNanos, TimeUnit.NANOSECONDS)
                } catch (_: TimeoutException) {
                    // Loop re-evaluates the deadline and fails with the message above.
                }
            }
        } finally {
            if (exposedCanvasForStartup && !gameVisible) {
                SlickCanvasHost.setGameVisible(visible = false)
            }
        }
    }

    protected override fun applyViewport(engine: GameEngine, viewport: Viewport) {
        val requestedViewport = normalizedViewport(viewport)
        lastSlickViewport = requestedViewport
        lastViewport = requestedViewport
        val activeGame = activeGame()
        val (gameWidth, gameHeight) = slickGameLogicalSize(requestedViewport)
        activeGame?.requestSize(
            gameWidth.coerceAtLeast(320),
            gameHeight.coerceAtLeast(240),
        )
    }

    /**
     * Slick 渲染线程常驻，不能像其他后端那样直接停掉渲染器；但上一局的世界状态必须在
     * 新房间配置把 nextBlockingFrame 清 0 之前归零。否则同一帧的 gameLoop 会看到
     * currentTick=上一局的大数、nextBlockingFrame=0，抛 "game frame > next step"，
     * 渲染线程随之中止，玩家看到的就是整屏白/卡在加载页。
     *
     * 这里只把引擎状态重置交给渲染线程执行，保留渲染器本身。
     */
    override fun prepareForNewSession() {
        // 旧请求（同地图/同房间配置）必须彻底失效，否则新对局会被 requestState 的去重逻辑吞掉。
        requestState.clearRequest()
        val activeGame = activeGame()
        if (activeGame == null) {
            clearSessionStateForNewSession()
            return
        }
        val resetCompleted = runEngineCommand("prepare slick new session") { engine ->
            runCatching { engine.networkEngine?.disconnectNetworking("new session") }
            engine.hasLoadedLevel = false
            engine.isMenuBackgroundMap = false
            engine.isGameStarted = false
            engine.isStopped = true
            engine.isPaused = true
            engine.currentTick = 0
            engine.gameTimeMillis = 0
            engine.networkEngine?.nextBlockingFrame = 0
            engine.networkEngine?.frameUpdateBlocked = false
            activeGame.resetForNewSession()
            true
        } == true
        // 只做会话级状态复位；引擎字段只能由渲染线程改，不能再走 super.discardRunningGame()。
        clearSessionStateForNewSession()
        if (!resetCompleted && activeGame() === activeGame) {
            logger.warn {
                "Prepare slick new session command did not complete on the render thread; " +
                        "the next load will reset the engine state"
            }
        }
    }

    override fun hasRetainedGame(): Boolean =
        super.hasRetainedGame() || activeGame()?.isRunningBattleGame() == true

    override fun hasProtectedGameForModReload(): Boolean =
        super.hasProtectedGameForModReload() || activeGame()?.isRunningBattleGame() == true

    override fun discardRunningGame() {
        super.discardRunningGame()
        stopRenderer()
    }

    override fun loadingStatus(): GameLoadingStatus {
        return loadingStatusTracker.mergeWith(super.loadingStatus())
    }

    override suspend fun requestReloadTransfer(protectRunningGame: Boolean): Boolean {
        if (protectRunningGame && hasProtectedGameForModReload()) {
            return deferModReloadForProtectedGame()
        }
        val activeCanvas = SlickCanvasHost.gameCanvas()
        val exposedCanvasForReload = activeCanvas != null && !activeCanvas.isShowing
        val activeGame = activeGame() ?: return false
        // The render thread performs the reload; the flag keeps Compose UI reads off the engine
        // (and off gameLock) while it runs.
        modReloadInProgress = true
        val request = activeGame.modReloadQueue.request()
        if (exposedCanvasForReload) {
            SlickCanvasHost.setGameVisible(visible = true, overlay = true)
        }
        try {
            request.await()
            // 立即重载已经应用了当前模组选择，之前排队的延迟重载不应再在下一局重复执行。
            clearPendingModReload()
        } finally {
            modReloadInProgress = false
            if (!request.isCompleted) {
                activeGame.modReloadQueue.cancelPending(request)
            }
            if (exposedCanvasForReload && !gameVisible) {
                SlickCanvasHost.setGameVisible(visible = false)
            }
        }
        return true
    }

    // The Slick render thread owns the engine while it is alive and never takes gameLock, so the
    // base class's inline-under-gameLock execution would race gameLoop(). Hand every engine
    // command to that thread instead; fall back to the base path only when the runtime is not
    // running (no owner to race) or when we are already on the render thread.

    override fun <T> runEngineCommand(label: String, command: (GameEngine) -> T?): T? {
        val activeGame = routedEngineCommandTarget() ?: return super.runEngineCommand(label, command)
        // 延迟的模组重载会在下一个引擎命令里执行（stopAndReset + applyMods 要数秒），
        // 2 秒超时会把“命令其实已经跑完”误报成失败，前端随即弹出 Unable to prepare battle room。
        val timeoutMillis = if (hasPendingModReload()) {
            MOD_RELOAD_ENGINE_COMMAND_TIMEOUT_MILLIS
        } else {
            ENGINE_COMMAND_TIMEOUT_MILLIS
        }
        return activeGame.awaitEngineCommand(label, timeoutMillis, command)
    }

    override fun postEngineCommand(label: String, command: (GameEngine) -> Unit) {
        val activeGame = routedEngineCommandTarget()
        if (activeGame == null) {
            super.postEngineCommand(label, command)
        } else {
            activeGame.postEngineCommand(label, command)
        }
    }

    private fun routedEngineCommandTarget(): SlickGame? {
        // Re-entrant call from render-thread code must run inline or it would deadlock waiting on
        // its own drain.
        if (Thread.currentThread() === renderThread) return null
        return activeGame()
    }


    private fun stopRenderer() {
        requestState.clearRequest()
        rendererStartupError = IllegalStateException("Slick renderer stopped before startup completed")
        gameVisible = false
        pausedBackground = false
        clearFrameSnapshot()
        markRendererSurfaceStopped()
        stop()
        signalEngineStartup()
    }

    fun stopRendererAndWait(timeoutMillis: Long = RENDER_THREAD_JOIN_TIMEOUT_MILLIS) {
        requestState.clearRequest()
        rendererStartupError = IllegalStateException("Slick renderer stopped before startup completed")
        gameVisible = false
        pausedBackground = false
        clearFrameSnapshot()
        markRendererSurfaceStopped()
        signalEngineStartup()
        stopAndWait(timeoutMillis)
    }

    override fun setGameVisible(
        visible: Boolean,
        viewport: Viewport,
        uiOverlay: Boolean,
        pausedBackground: Boolean,
    ) {
        val shouldCaptureExitFrame = gameVisible && !visible
        lastSlickViewport = normalizedViewport(viewport)
        lastViewport = lastSlickViewport
        gameVisible = visible
        this.pausedBackground = pausedBackground
        syncRequestedMapFromSession()
        val activeGame = activeGame()

        if (shouldCaptureExitFrame && pausedBackground) {
            // Prime the pending snapshot with a world-only render. The regular game loop must
            // remain stopped while a paused/resume background is captured.
            activeGame?.setGameVisible(true, pausedBackground = true)
        }
        if (shouldCaptureExitFrame) {
            activeGame?.requestFrameSnapshot(EXIT_FRAME_SNAPSHOT_TIMEOUT_MILLIS)?.let { snapshot ->
                updateFrameSnapshot(snapshot)
            }
        }
        SlickCanvasHost.setGameVisible(visible, uiOverlay)
        activeGame?.setGameVisible(visible, pausedBackground)
        if (visible && !uiOverlay) {
            SlickCanvasHost.requestGameFocus()
        }
        if (!visible) {
            // 画面交还给 Compose 之前留一份最新的合成帧，并把加载期的排干压力撤掉。
            activeGame?.clearUrgentLayerBufferDrain()
            activeGame?.armCompositedCapture(1)
        }
        if (visible) {
            startSlickGameIfNeeded()
        }
    }

    override fun submitPointer(
        screenX: Float,
        screenY: Float,
        isDown: Boolean,
        pointerId: Int,
    ) {
        if (linkedInputBlocked) return
        activeGame()?.submitOverlayPointer(screenX, screenY, isDown, pointerId)
    }

    override fun movePointer(screenX: Float, screenY: Float) {
        if (linkedInputBlocked) return
        activeGame()?.moveOverlayPointer(screenX, screenY)
    }

    override fun submitMouseWheel(amount: Int) {
        if (!linkedInputBlocked && amount != 0) activeGame()?.submitOverlayMouseWheel(amount)
    }

    override fun clearInputState() {
        activeGame()?.clearPendingViewInput()
    }

    override fun adoptStartedGameFromEngine(viewport: Viewport): Boolean {
        val mapPath = synchronized(gameLock) {
            val engine = activeEngineLocked() ?: return@synchronized null
            val networkEngine = engine.networkEngine ?: return@synchronized null
            if (!networkEngine.hasActiveStartedGameConnection()) return@synchronized null
            linkedViewedMapPath ?: networkEngine.selectedMapPath?.takeIf { it.isNotBlank() }
                ?: engine.currentMapPath?.takeIf { it.isNotBlank() }
        } ?: return false
        val normalizedViewport = normalizedViewport(viewport)
        val canLaunch = activeGame() != null || SlickCanvasHost.gameCanvas() != null
        if (!canLaunch) {
            logger.warn { "Unable to adopt started Slick game without an installed canvas: $mapPath" }
            return false
        }

        lastSlickViewport = normalizedViewport
        lastViewport = normalizedViewport
        clearFrameSnapshot()
        beginRendererStartedGamePreparation(mapPath)
        requestState.replace(SlickSessionRequest.StartedGame(mapPath, loadState.sessionToken))
        logger.info { "Adopting started battle room in embedded Slick renderer: $mapPath" }
        startSlickGameIfNeeded()
        return true
    }

    override fun prepareMenuBackgroundAsync(viewport: Viewport) {
        if (requestState.desired is SlickSessionRequest.Replay) {
            return
        }
        if (loadState.menuBackgroundActive || requestState.desired is SlickSessionRequest.MenuBackground) {
            return
        }
        beginRendererStandalonePreparation(MENU_BACKGROUND_REQUEST)
        prepareRendererRequest(viewport, SlickSessionRequest.MenuBackground)
        startSlickGameIfNeeded()
    }

    override fun isMenuBackgroundActive(): Boolean = loadState.menuBackgroundActive

    override fun prepareReplayAsync(replayName: String, viewport: Viewport) {
        val requestedReplayName = replayName.takeIf { it.isNotBlank() } ?: return
        beginRendererStandalonePreparation(requestedReplayName)
        prepareRendererRequest(
            viewport,
            SlickSessionRequest.Replay(requestedReplayName, loadState.sessionToken),
        )
        startSlickGameIfNeeded()
    }

    private fun prepareRendererRequest(
        viewport: Viewport,
        request: SlickSessionRequest,
    ) {
        val requestedViewport = normalizedViewport(viewport)
        lastSlickViewport = requestedViewport
        lastViewport = requestedViewport
        requestState.replace(request)
        rendererStartupError = null
        loadingStatusTracker.reset()
        clearFrameSnapshot()
    }

    private fun signalEngineStartup() {
        engineStartupWaiters.getAndSet(CompletableFuture()).complete(Unit)
    }

    private fun resizeFromCanvasHost(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val device = SlickCanvasHost.gameCanvas()?.deviceSizeFor(width, height)
        lastSlickViewport = if (device != null) {
            Viewport(device.width, device.height)
        } else {
            Viewport(width, height)
        }
        lastViewport = lastSlickViewport
        val activeGame = activeGame()
        activeGame?.requestSize(width.coerceAtLeast(320), height.coerceAtLeast(240))
    }

    private fun syncRequestedMapFromSession() {
        val preparation = rendererPreparationSnapshot()
        val pendingMapSnapshot = preparation.mapSnapshot
        val pendingBattleRoomConfig = preparation.battleRoomConfig
        val pendingMapPath = preparation.mapPath
        val sessionToken = preparation.sessionToken
        if (pendingMapSnapshot == null && pendingMapPath == null) {
            val desired = requestState.desired
            val preservesStandaloneRequest = desired is SlickSessionRequest.MenuBackground ||
                    desired is SlickSessionRequest.Replay ||
                    desired is SlickSessionRequest.SavedGame ||
                    desired is SlickSessionRequest.StartedGame ||
                    desired is SlickSessionRequest.BattleRoom ||
                    desired is SlickSessionRequest.MapSnapshotRequest
            if (preservesStandaloneRequest) {
                return
            }
            val activeMapPath = runningMapPath()
                ?.takeIf { it.isNotBlank() && isMapLoaded(it) }
                ?: return
            requestState.synchronize(SlickSessionRequest.Map(activeMapPath, sessionToken))
            return
        }
        val sessionMapPath = pendingMapSnapshot?.mapPath
            ?: pendingMapPath
            ?: return
        val desiredRequest = requestState.desired
        val request = when {
            pendingMapSnapshot != null -> SlickSessionRequest.MapSnapshotRequest(pendingMapSnapshot, sessionToken)
            pendingBattleRoomConfig != null -> SlickSessionRequest.BattleRoom(pendingBattleRoomConfig, sessionToken)
            desiredRequest is SlickSessionRequest.SavedGame &&
                    desiredRequest.saveName == sessionMapPath &&
                    desiredRequest.sessionToken == sessionToken -> desiredRequest
            desiredRequest is SlickSessionRequest.Replay &&
                    desiredRequest.replayName == sessionMapPath &&
                    desiredRequest.sessionToken == sessionToken -> desiredRequest
            else -> SlickSessionRequest.Map(sessionMapPath, sessionToken)
        }
        if (requestState.synchronize(request)) {
            clearFrameSnapshot()
        }
    }

    private fun pollSlickFrameSnapshot() {
        val snapshot = activeGame()?.currentFrameSnapshot() ?: return
        updateFrameSnapshot(snapshot)
    }

    private fun startSlickGameIfNeeded() {
        val request = requestState.desired ?: return
        val shouldShowGame = gameVisible
        val shouldPauseBackground = pausedBackground
        val viewport = lastSlickViewport
        val existingGame = activeGame()
        val requestToDispatch = if (existingGame != null || !running.get()) {
            requestState.nextDispatch()
        } else {
            null
        }
        if (existingGame != null) {
            val (gameWidth, gameHeight) = slickGameLogicalSize(viewport)
            existingGame.requestSize(gameWidth.coerceAtLeast(320), gameHeight.coerceAtLeast(240))
            requestToDispatch?.let(existingGame::submit)
            return
        }
        if (running.get()) {
            return
        }

        val canvas = SlickCanvasHost.gameCanvas()
        if (canvas == null) {
            requestState.runtimeStopped()
            logger.warn { "Slick game canvas is not installed" }
            return
        }
        runCatching {
            SlickNativeRuntimeEnvironment.nativesDir()
            start(
                canvas = canvas,
                request = request,
                viewport = viewport,
                visible = shouldShowGame,
                pausedBackground = shouldPauseBackground,
            )
        }.onFailure { error ->
            requestState.runtimeStopped()
            handleRendererStartupError(error)
            logger.error(error) { "Failed to launch embedded Slick backend" }
        }
    }

    private fun handleMapReady(mapPath: String, sessionToken: Long) {
        // RWX：不能只看 requestState.dispatched。加载菜单背景的 74 秒里玩家一点菜单，
        // desired/dispatched 就可能已经切到战斗地图；等 menu3 真正 ready 时这里会被误判成
        // 战斗地图就绪，CoreUiEventQueue 永远收不到 menuBackgroundReady，表现就是卡在加载页。
        // 引擎自己的 isMenuBackgroundMap 才是这张图的事实来源，请求状态只作兜底。
        val engineMenuBackground = runCatching {
            GameEngine.getInstance()?.isMenuBackgroundMap == true
        }.getOrDefault(false)
        val dispatchedMenuBackground = requestState.dispatched is SlickSessionRequest.MenuBackground
        val menuBackgroundReady = engineMenuBackground || dispatchedMenuBackground
        val viewport = lastSlickViewport
        // 无论菜单背景还是战斗地图，加载都结束了：先把这一轮的分段计时结账。
        finishLoadTrace(mapPath)
        if (menuBackgroundReady) {
            markRendererMenuBackgroundReady()
            CoreUiEventQueue.requestMenuBackgroundReady()
            logger.info { "Embedded Slick menu background ready: $mapPath" }
            SlickCanvasHost.nudgePresentation()
            return
        }
        markRendererMapReady(mapPath, viewport, sessionToken)
        logger.info { "Embedded Slick map ready: $mapPath (sessionToken=$sessionToken)" }
        // 就绪之后主动多读几帧合成结果：快照面板（暂停页、后台战局）拿到的才是当前画面，
        // 不是退出上一幕时留下的残影。
        activeGame()?.armCompositedCapture()
        println("RWX_SLICK_MAP_READY:$mapPath")
        System.out.flush()
    }

    private fun handleLoadingStatus(text: String) {
        if (loadTraceEnabled) {
            val now = System.nanoTime()
            if (loadTraceStartNanos == 0L) {
                loadTraceStartNanos = now
                loadTraceLastNanos = now
                loadTraceLines = 0
                io.github.rwx.probe.RwxFullProbe.out("RWX_LOAD_STAGE begin text=$text")
            } else {
                val dtMs = (now - loadTraceLastNanos) / 1_000_000L
                loadTraceLastNanos = now
                // 只打超过阈值的阶段：`Loading units - N` 每个模组文件一行，全打会淹掉真正的大头。
                if (dtMs >= 20L && loadTraceLines < 300) {
                    loadTraceLines++
                    io.github.rwx.probe.RwxFullProbe.out("RWX_LOAD_STAGE dt=${dtMs}ms text=$text")
                }
            }
        }
        loadingStatusTracker.update(text)
    }

    /** 地图就绪 = 加载结束，打一行总账并清空计时，下次进图重新开始。 */
    private fun finishLoadTrace(mapPath: String) {
        if (!loadTraceEnabled) return
        val start = loadTraceStartNanos
        loadTraceStartNanos = 0L
        loadTraceLastNanos = 0L
        if (start == 0L) return
        val totalMs = (System.nanoTime() - start) / 1_000_000L
        io.github.rwx.probe.RwxFullProbe.out("RWX_LOAD_TOTAL total=${totalMs}ms lines=$loadTraceLines map=$mapPath")
    }

    private fun handleMapError(mapPath: String, error: Throwable, sessionToken: Long = 0L) {
        val dispatchedRequest = requestState.dispatched
        val failedMapPath = mapPath.takeIf { it.isNotBlank() } ?: dispatchedRequest?.loadingPath
        val engineMenuBackground = runCatching {
            GameEngine.getInstance()?.isMenuBackgroundMap == true
        }.getOrDefault(false)
        val failedMenuBackground = engineMenuBackground ||
                dispatchedRequest is SlickSessionRequest.MenuBackground
        if (failedMenuBackground || failedMapPath == null || dispatchedRequest?.loadingPath == failedMapPath) {
            // Only drop the request that actually failed: a newer request that replaced it in the
            // meantime must survive this error.
            requestState.clearRequestIf { it.dispatched == dispatchedRequest }
        }
        if (failedMenuBackground) {
            markRendererMenuBackgroundError(MENU_BACKGROUND_REQUEST, error)
        } else if (failedMapPath != null) {
            markRendererMapError(failedMapPath, error, sessionToken)
        }
        logger.error(error) { "Embedded Slick map load failed: ${mapPath.ifBlank { "<unknown>" }}" }
    }

    private fun handleRendererStartupError(error: Throwable) {
        rendererStartupError = error
        signalEngineStartup()
    }

    private fun handleRendererStopped() {
        if (activeGame() == null) {
            requestState.runtimeStopped()
        }
    }

    private fun normalizedViewport(viewport: Viewport): Viewport {
        if (viewport.width > 0 && viewport.height > 0) {
            return viewport
        }
        val logical = SlickCanvasHost.gameCanvasSize()?.takeIf { it.width > 0 && it.height > 0 }
        val canvas = SlickCanvasHost.gameCanvas()
        if (canvas != null && logical != null) {
            val device = canvas.deviceSizeFor(logical.width, logical.height)
            return Viewport(device.width, device.height)
        }
        return Viewport(
            width = viewport.width.takeIf { it > 0 } ?: 1280,
            height = viewport.height.takeIf { it > 0 } ?: 720,
        )
    }

    private fun slickGameLogicalSize(deviceViewport: Viewport): Pair<Int, Int> {
        val logical = SlickCanvasHost.gameCanvasSize()?.takeIf { it.width > 0 && it.height > 0 }
        if (logical != null) {
            return logical.width to logical.height
        }
        return deviceViewport.width to deviceViewport.height
    }

    private fun updateFrameSnapshot(snapshot: SlickFrameSnapshot) {
        if (snapshot.width <= 0 || snapshot.height <= 0 || snapshot.pixels.size < snapshot.width * snapshot.height) return
        frameSnapshotState.set(snapshot)
    }

    private fun clearFrameSnapshot() {
        frameSnapshotState.set(null)
    }
    companion object{
        const val RENDER_THREAD_NAME = "RWX-slick-embedded"
        const val CANVAS_DISPLAY_TIMEOUT_NANOS = 5_000_000_000L
        const val CANVAS_RETRY_MILLIS = 16L
    }

}

private const val MENU_BACKGROUND_REQUEST = "<menu-background>"
private const val ENGINE_COMMAND_TIMEOUT_MILLIS = 2_000L
private const val MOD_RELOAD_ENGINE_COMMAND_TIMEOUT_MILLIS = 120_000L
private const val EXIT_FRAME_SNAPSHOT_TIMEOUT_MILLIS = 150L
private const val RENDER_THREAD_JOIN_TIMEOUT_MILLIS = 2_000L
private const val SLICK_CANVAS_INSTALL_TIMEOUT_MILLIS = 15_000L
private const val SLICK_ENGINE_INITIALIZATION_TIMEOUT_MILLIS = 60_000L
private const val SLICK_ENGINE_START_POLL_MILLIS = 50L
private fun deadlineAfterMillis(timeoutMillis: Long): Long =
    System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
