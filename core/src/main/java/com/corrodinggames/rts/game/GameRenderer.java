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

/**
 * RWX 2026-12-24：引擎阶段 2 结构性重构——从 GameLogic 抽离的渲染器。
 *
 * <p>持有 GameLogic 引用（gl）以访问其渲染状态与继承自 GameEngine 的子系统；
 * 方法体逐字搬移自 GameLogic，行为逐位一致。GameLogic 保留
 * drawThreadSafe / drawWorldOnlyThreadSafe 入口（含 drawLock 与 RwxPerf 剖析），
 * 委托本类 draw(f, includeUi)。相机/窗口方法仍留在 GameLogic。
 */
public final class GameRenderer {
    private final GameLogic gl;

    public GameRenderer(GameLogic gl) {
        this.gl = gl;
    }

    public void releaseWaterTextures() {
        if (gl.waterCloudTexture != null) {
            gl.waterCloudTexture.o();
            gl.waterCloudTexture = null;
        }
        if (gl.waterLayer1Texture != null) {
            gl.waterLayer1Texture.o();
            gl.waterLayer1Texture = null;
        }
        if (gl.waterLayer2Texture != null) {
            gl.waterLayer2Texture.o();
            gl.waterLayer2Texture = null;
        }
    }

    /* JADX INFO: renamed from: i */
    public boolean setupPostProcessing() {
        if (gl.postBaseBuffer == null) {
            gl.postBaseBuffer = FrameBufferHelper.postBase();
        }
        if (gl.postDisplacementBuffer == null) {
            gl.postDisplacementBuffer = FrameBufferHelper.postDisplacement();
        }
        gl.postBaseBuffer.a(gl.renderGraphicsEngine);
        gl.postDisplacementBuffer.a(gl.renderGraphicsEngine);
        if (gl.postBaseBuffer.g || gl.postDisplacementBuffer.g) {
            if (!gl.postProcessingFailed) {
                gl.postProcessingFailed = true;
                GameEngine.log("setupPostprocessing: failed");
                return false;
            }
            return false;
        }
        return true;
    }

    /* JADX INFO: renamed from: a */
    public void beginPostProcessing(FrameBufferHelper frameBufferHelper) {
        if (gl.previousRenderGraphicsEngine != null) {
            throw new RuntimeException("Layer already enabled");
        }
        gl.previousRenderGraphicsEngine = gl.renderGraphicsEngine;
        gl.renderGraphicsEngine = frameBufferHelper.b;
        gl.renderGraphicsEngine.i();
        gl.renderGraphicsEngine.a(new Rect(0, 0, gl.renderGraphicsEngine.m(), gl.renderGraphicsEngine.n()));
        gl.renderGraphicsEngine.b(frameBufferHelper.f, frameBufferHelper.e);
    }

    /* JADX INFO: renamed from: b */
    public void endPostProcessing(FrameBufferHelper frameBufferHelper) {
        if (gl.previousRenderGraphicsEngine == null) {
            throw new RuntimeException("Layer not enabled");
        }
        gl.renderGraphicsEngine.j();
        gl.renderGraphicsEngine.p();
        gl.renderGraphicsEngine = gl.previousRenderGraphicsEngine;
        gl.previousRenderGraphicsEngine = null;
        gl.renderGraphicsEngine.b(frameBufferHelper.f, frameBufferHelper.e);
    }

    /* JADX INFO: renamed from: b */
    public void draw(float f) {
        draw(f, true);
    }

    public void draw(float f, boolean includeUi) {
    // RWX 渲染剖析：RD_LOCK
    io.github.rwx.probe.RwxPerf.rendSection(io.github.rwx.probe.RwxPerf.RD_LOCK);
        if (gl.isHeadlessMode) {
            return;
        }
        gl.renderFrameCount++;
        if (gl.shouldAdvanceAfterGameEnd) {
            gl.renderGraphicsEngine.b(ArgbColor.a(0, 0, 0));
            gl.renderGraphicsEngine.a("Loading..", gl.halfScreenWidth, gl.halfScreenHeight, gl.loadingPaint);
            return;
        }
        float f2 = gl.renderSurfaceScale;
        if (f2 != 1.0f) {
            gl.renderGraphicsEngine.i();
            gl.renderGraphicsEngine.a(f2, f2);
        }
        try {
            boolean zIsPostProcessingSupported = GameEngine.isPostProcessingSupported();
            if (zIsPostProcessingSupported && gl.isKeyPressed(113) && gl.isKeyPressed(44)) {
                zIsPostProcessingSupported = false;
            }
            if (zIsPostProcessingSupported && !setupPostProcessing()) {
                zIsPostProcessingSupported = false;
            }
            if (zIsPostProcessingSupported) {
                beginPostProcessing(gl.postBaseBuffer);
                try {
                    gl.renderGraphicsEngine.b(ArgbColor.a(0, 0, 0));
                    gl.performanceProfiler.a(ProfilerSection.draw_game);
                    drawGame(f);
                    gl.performanceProfiler.b(ProfilerSection.draw_game);
                    endPostProcessing(gl.postBaseBuffer);
                    gl.postBaseBuffer.b();
                    if (!gl.postDisplacementBuffer.a()) {
                        beginPostProcessing(gl.postDisplacementBuffer);
                        try {
                            gl.renderGraphicsEngine.b(ArgbColor.a(128, 128, 255));
                            gl.applyZoomTransform();
                            int iDrawEffect = gl.effectManager.drawEffect(f, 3);
                            gl.effectManager.texture = null;
                            endPostProcessing(gl.postDisplacementBuffer);
                            if (iDrawEffect > 0) {
                                gl.postDisplacementBuffer.d.configure(gl.postBaseBuffer.a, 0.2f * gl.zoom);
                                gl.postDisplacementBuffer.b();
                            }
                        } catch (Throwable th) {
                            endPostProcessing(gl.postDisplacementBuffer);
                            throw th;
                        }
                    }
                } catch (Throwable th2) {
                    endPostProcessing(gl.postBaseBuffer);
                    throw th2;
                }
            } else {
                gl.performanceProfiler.a(ProfilerSection.draw_game);
                drawGame(f);
                gl.performanceProfiler.b(ProfilerSection.draw_game);
            }
            notifyWorldFrameRendered();
            boolean isNativeHudVisible = UiRegistry.isNativeHudVisible();
            if (includeUi && !gl.isGamePaused() && isNativeHudVisible) {
                gl.performanceProfiler.a(ProfilerSection.draw_gui);
                drawUI(f);
                gl.performanceProfiler.b(ProfilerSection.draw_gui);
                // RWX 渲染剖析：RD_UI
                io.github.rwx.probe.RwxPerf.rendSection(io.github.rwx.probe.RwxPerf.RD_UI);
            }
            if (includeUi && gl.settingsEngine.showFps && gl.pauseTransition == 0.0f && !gl.isMenuOpen && !gl.isPaused) {
                gl.renderGraphicsEngine.a(gl.fpsString, 100.0f, 35.0f, gl.fpsPaint);
            }
            if (includeUi && gl.safeModeReasonText != null) {
                gl.renderGraphicsEngine.a(gl.safeModeReasonText, 100.0f, 85.0f, gl.fpsPaint);
            }
            // RWX：tail 段细分计时（触屏手势 vs 第 4 层特效），超过 6ms 时限流输出。
            long rwxTouchNs = 0L;
            long rwxFx4Ns = 0L;
            if (includeUi && !gl.isStopped) {
                long rwxT = System.nanoTime();
                gl.gameUI.handleTouchGestures(f, isNativeHudVisible);
                rwxTouchNs = System.nanoTime() - rwxT;
            }
            if (includeUi && !gl.isGamePaused()) {
                long rwxT = System.nanoTime();
                gl.effectManager.drawEffect(f, 4);
                rwxFx4Ns = System.nanoTime() - rwxT;
            }
            if (includeUi && rwxTouchNs + rwxFx4Ns > 6000000L) {
                long rwxNowTick = gl.currentTick;
                if (rwxNowTick < rwxTailSlowBucket || rwxNowTick >= rwxTailSlowBucket + 3000L) {
                    rwxTailSlowBucket = rwxNowTick;
                    rwxTailSlowLogs = 0;
                }
                if (rwxTailSlowLogs++ < 40) {
                    io.github.rwx.probe.RwxPerf.out("RWX_TAIL_SLOW tick=" + rwxNowTick
                            + " touch=" + String.format("%.1f", rwxTouchNs / 1e6)
                            + " fx4=" + String.format("%.1f", rwxFx4Ns / 1e6)
                            + " effects=" + gl.effectManager.nextFreeEffect
                            + " touch=" + gl.isTouchDown());
                }
            }
            CustomUnit.dE();
        } finally {
            if (f2 != 1.0f) {
                gl.renderGraphicsEngine.j();
            }
        }
    }

    // RWX：tail 段慢帧诊断限流（见 draw 末尾）。
    private static int rwxTailSlowLogs = 0;
    private static long rwxTailSlowBucket = -3000L;

    public void notifyWorldFrameRendered() {
        Runnable listener = gl.worldFrameRenderedListener;
        if (listener != null) {
            listener.run();
        }
    }

    /* JADX INFO: renamed from: j */
    public boolean shouldDrawUnitIcons() {
        if (!gl.settingsEngine.showUnitIcons) {
            return false;
        }
        if (gl.zoom >= 0.7d || gl.viewpointWidth < gl.tileMap.getWorldWidth() - 5.0f || gl.visibleWorldHeight < gl.tileMap.getWorldHeight() - 5.0f) {
            return gl.isSpaceGame() ? ((double) gl.zoom) < 0.1d : gl.isPC() ? ((double) gl.zoom) < 0.27d : ((double) gl.zoom) < 0.4d;
        }
        return true;
    }

    /* JADX INFO: renamed from: b */
    public void drawOutOfBoundsBackground(float f) {
        boolean z = false;
        if (gl.visibleWorldRect.a < 0 || gl.visibleWorldRect.b < 0 || gl.visibleWorldRect.c > gl.tileMap.getWorldWidth() || gl.visibleWorldRect.d > gl.tileMap.getWorldHeight()) {
            z = true;
        }
        if (z) {
            gl.renderGraphicsEngine.b(ArgbColor.a(0, 0, 0));
        }
    }

    /* JADX INFO: renamed from: c */
    public void handleFloat(float f) {
    }

    /* JADX WARN: Removed duplicated region for block: B:96:0x044a  */
    /* JADX INFO: renamed from: c */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
        To view partially-correct code enable 'Show inconsistent code' option in preferences
    */

    public void drawGame(float float2) {
        if (gl.hasLoadedLevel) {
            gl.performanceProfiler.a(ProfilerSection.update_game_shouldDraw);
            gl.renderListBuffer.b();
            gl.selectedWaypointDrawCount = 0;
            boolean var3 = false;
            // RWX 崩溃修复：原代码用 BaseUnit.fastGameObjectList.a() 取底层数组、
            // 却用 GameObject.fastGameObjectList.size() 取长度，二者在 add 扩容/remove
            // 竞态下会不同步；且 clear()/池化会把槽位填 null。真实日志出现
            // "Cannot read field shouldDraw because var7 is null" at drawGame:1959，
            // 渲染线程抛异常 -> Slick AWT container failed -> 整屏白。
            // 这里与安卓 pendingOperations 同样做浅快照并跳过 null：
            // 正常无增删时顺序/内容逐字不变，不改变锁步确定性。
            GameObject[] var4 = BaseUnit.fastGameObjectList.a();
            // 统一用同一列表的 size：原代码混用 BaseUnit.a() 与 GameObject.size()，
            // 竞态下 size 可能大于数组长度而越界。
            int var5 = BaseUnit.fastGameObjectList.size();
            GameObject[] rwxArr = var4;
            int rwxCount = Math.min(var5, var4.length);
            if (gl.rwxDrawSnapshot.length < rwxCount) {
                gl.rwxDrawSnapshot = new GameObject[Math.max(rwxCount, gl.rwxDrawSnapshot.length * 2)];
            }
            GameObject[] rwxSnapshot = gl.rwxDrawSnapshot;
            // 只遍历前 rwxCount 个槽位；快照之后的内容不需要清空。
            for (int rwxI = 0; rwxI < rwxCount; rwxI++) {
                rwxSnapshot[rwxI] = rwxArr[rwxI];
            }
            for (int var6 = 0; var6 < rwxCount; var6++) {
                GameObject var7 = rwxSnapshot[var6];
                if (var7 == null) {
                    continue;
                }
                boolean var8 = var7.shouldDraw;
                boolean var9 = var7.a(gl);
                var7.shouldDraw = var9;
                if (var8 != var9) {
                    var3 = true;
                }

                if (var9) {
                    gl.renderListBuffer.add(var7);
                }
            }

            if (gl.renderList.size() != gl.renderListBuffer.size()) {
                var3 = true;
            }

            gl.performanceProfiler.b(ProfilerSection.update_game_shouldDraw);
            gl.performanceProfiler.a(ProfilerSection.update_game_sortRender);
            if (var3) {
                GameObjectArrayList var12 = gl.renderList;
                gl.renderList = gl.renderListBuffer;
                gl.renderListBuffer = var12;
            }

            // RWX 渲染剖析：RD_COLLECT（collect 段：在 sort 之前收口）
            io.github.rwx.probe.RwxPerf.rendSection(io.github.rwx.probe.RwxPerf.RD_COLLECT);
            if (!gl.shouldDrawUnitIcons()) {
                Collections.sort(gl.renderList, GameObject.ei);
            }

            gl.performanceProfiler.b(ProfilerSection.update_game_sortRender);
            gl.performanceProfiler.a(ProfilerSection.draw_setup);
            // RWX 渲染剖析：RD_SORT
            io.github.rwx.probe.RwxPerf.rendSection(io.github.rwx.probe.RwxPerf.RD_SORT);
            gl.performanceProfiler.a(ProfilerSection.draw_setup_clip);
            gl.renderGraphicsEngine.i();
            gl.renderGraphicsEngine.a(gl.screenClipRect);
            gl.performanceProfiler.b(ProfilerSection.draw_setup_clip);
            gl.performanceProfiler.a(ProfilerSection.draw_setup_fill);
            gl.drawOutOfBoundsBackground(float2);
            gl.performanceProfiler.b(ProfilerSection.draw_setup_fill);
            if (gl.settingsEngine.renderFancyWater) {
                GraphicsEngine rootGraphicsBackend = gl.previousRenderGraphicsEngine != null
                        ? gl.previousRenderGraphicsEngine
                        : gl.renderGraphicsEngine;
                if (gl.waterTextureBackend != rootGraphicsBackend) {
                    releaseWaterTextures();
                    gl.waterTextureBackend = rootGraphicsBackend;
                }
                if (gl.waterCloudTexture == null) {
                    gl.waterCloudTexture = rootGraphicsBackend.a(R.drawable.water_cloud);
                }

                if (gl.waterLayer1Texture == null) {
                    gl.waterLayer1Texture = rootGraphicsBackend.a(R.drawable.water_layer1);
                }

                if (gl.waterLayer2Texture == null) {
                    gl.waterLayer2Texture = rootGraphicsBackend.a(R.drawable.water_layer2);
                }

                gl.waterRect.a(gl.screenClipRect);
                gl.waterAnimationTimer += 0.05F * float2;
                if (gl.waterAnimationTimer > 100.0F) {
                    gl.waterAnimationTimer -= 100.0F;
                }

                gl.renderGraphicsEngine.a(gl.waterCloudTexture, gl.waterRect, null, gl.viewpointXInt / 6, gl.viewpointYInt / 6, 1, 1);
                gl.waterRect.a(gl.viewportClipRect);
                gl.waterRectF.a(gl.viewportClipRect);
                gl.renderGraphicsEngine.i();
                gl.applyZoomTransform();
                gl.renderGraphicsEngine.a(gl.waterLayer2Texture, gl.waterRectF, null, gl.viewpointXInt + gl.waterAnimationTimer, gl.viewpointYInt + gl.waterAnimationTimer, 0, 0);
                gl.renderGraphicsEngine.a(gl.waterLayer1Texture, gl.waterRectF, null, (float) gl.viewpointXInt, (float) gl.viewpointYInt, 0, 0);
                gl.renderGraphicsEngine.j();
            }

            gl.performanceProfiler.a(ProfilerSection.draw_setup_drawMap);
            if (gl.tileMap != null && gl.shouldUpdateFogRenderPass()) {
                gl.tileMap.updateFogRenderPass(float2);
            }

            gl.performanceProfiler.b(ProfilerSection.draw_setup_drawMap);
            gl.applyZoomTransform();
            gl.renderGraphicsEngine.a(gl.viewportClipRect);
            boolean var13 = gl.shouldDrawUnitIcons();
            gl.pathfindingEngine.c(float2);
            gl.performanceProfiler.b(ProfilerSection.draw_setup);
            // RWX 渲染剖析：RD_MAP
            io.github.rwx.probe.RwxPerf.rendSection(io.github.rwx.probe.RwxPerf.RD_MAP);
            GameObject[] var14 = gl.renderList.a();
            int var15 = gl.renderList.size();
            gl.shouldDrawHighDetailEffects = true;
            gl.shouldDrawMediumDetailEffects = true;
            gl.shouldDrawSmallUnitShadows = true;
            gl.shouldDrawUnitShadows = true;
            gl.shouldDrawUnitLegDetails = true;
            if (gl.zoom < 0.45) {
                gl.shouldDrawSmallUnitShadows = false;
                gl.shouldDrawHighDetailEffects = false;
                gl.shouldDrawUnitLegDetails = false;
            }

            if (gl.zoom < 0.3) {
                gl.shouldDrawUnitShadows = false;
                gl.shouldDrawMediumDetailEffects = false;
            }

            if (!var13) {
                for (int var16 = 0; var16 < var15; var16++) {
                    GameObject var10 = var14[var16];
                    if (var10.drawLayer == 0) {
                        var10.c(float2);
                    }
                }
            }

            BuildPreview.drawAll(float2);
            gl.performanceProfiler.a(ProfilerSection.draw_game_effects);
            gl.effectManager.getEffectCount(float2);
            gl.effectManager.drawEffect(float2, 1);
            gl.performanceProfiler.b(ProfilerSection.draw_game_effects);
            gl.performanceProfiler.a(ProfilerSection.draw_game_unit);
            if (var13) {
                if (gl.gameUI.getSelectedUnitCount() == 0) {
                    BaseUnit.bI.a(255, 195, 195, 195);
                    BaseUnit.bJ.a(255, 255, 255, 255);
                } else {
                    BaseUnit.bI.a(175, 175, 175, 175);
                    BaseUnit.bJ.a(255, 255, 255, 255);
                }

                for (int var17 = 0; var17 < var15; var17++) {
                    GameObject var24 = var14[var17];
                    if (!var24.f(float2)) {
                        var24.c(float2);
                    }
                }

                for (int var18 = 0; var18 < var15; var18++) {
                    GameObject var25 = var14[var18];
                    var25.a(float2, true);
                    var25.p(float2);
                }
            } else {
                for (int var19 = 0; var19 < var15; var19++) {
                    GameObject var26 = var14[var19];
                    var26.d(float2);
                }

                io.github.rwx.probe.RwxPerf.rendSection(io.github.rwx.probe.RwxPerf.RD_SDRAW);
            for (int var20 = 0; var20 < rwxCount; var20++) {
                    GameObject var27 = rwxSnapshot[var20];
                    if (var27 == null) {
                        continue;
                    }
                    if (!var27.shouldDraw) {
                        if (!(var27 instanceof BaseUnit)) {
                            continue;
                        }

                        BaseUnit var11 = (BaseUnit) var27;
                        if (!var11.isSelected || var11.team != gl.playerTeam && !var11.isVisibleToLocalPlayer()) {
                            continue;
                        }
                    }

                    var27.e(float2);
                    if (!var27.shouldDraw) {
                        var27.p(float2);
                    }
                }

                io.github.rwx.probe.RwxPerf.rendSection(io.github.rwx.probe.RwxPerf.RD_EDRAW);
            for (int var21 = 0; var21 < var15; var21++) {
                    GameObject var28 = var14[var21];
                    if (var28.drawLayer != 0 && var28.drawLayer != 10) {
                        var28.c(float2);
                    }
                }

                io.github.rwx.probe.RwxPerf.rendSection(io.github.rwx.probe.RwxPerf.RD_LAYER);
            for (int var22 = 0; var22 < var15; var22++) {
                    GameObject var29 = var14[var22];
                    var29.a(float2, false);
                    var29.p(float2);
                }

                io.github.rwx.probe.RwxPerf.rendSection(io.github.rwx.probe.RwxPerf.RD_ADRAW);
            PlayerTeam.h(float2);
            }

            gl.shouldDrawSmallUnitShadows = true;
            gl.shouldDrawUnitShadows = true;
            gl.performanceProfiler.b(ProfilerSection.draw_game_unit);
            gl.performanceProfiler.a(ProfilerSection.draw_game_effects);
            // RWX 渲染剖析：RD_UNITS
            io.github.rwx.probe.RwxPerf.rendSection(io.github.rwx.probe.RwxPerf.RD_UNITS);
            io.github.rwx.probe.RwxPerf.renderObjects = var15;
            gl.effectManager.drawEffect(float2, 2);
            gl.performanceProfiler.b(ProfilerSection.draw_game_effects);

            for (int var23 = 0; var23 < var15; var23++) {
                GameObject var30 = var14[var23];
                if (var30.drawLayer == 10) {
                    var30.c(float2);
                }
            }

            gl.cloudRenderer.draw(float2);
            if (gl.missionEngine != null) {
                gl.missionEngine.a(float2);
            }

            gl.handleFloat(float2);
            GameViewUtils.b(float2);
            gl.unitSpatialIndex.c(float2);
            // RWX 渲染剖析：RD_FX
            io.github.rwx.probe.RwxPerf.rendSection(io.github.rwx.probe.RwxPerf.RD_FX);
            gl.performanceProfiler.a(ProfilerSection.draw_end);
            gl.renderGraphicsEngine.j();
            gl.performanceProfiler.b(ProfilerSection.draw_end);
        }
    }


    /* JADX INFO: renamed from: d */
    public void drawUI(float f) {
        gl.gameUI.processTouchInput(f);
        if (gl.missionEngine != null) {
            gl.missionEngine.b(f);
        }
        gl.minimap.draw(f);
        if (gl.settingsEngine.showFps && gl.pauseTransition == 0.0f) {
            gl.performanceProfiler.c();
        }
        if (gl.isLookModeEnabled) {
            gl.renderGraphicsEngine.a("Look Mode", gl.halfScreenWidth, gl.halfScreenHeight, gl.loadingPaint);
        }
        if (gl.showAITeamInfoOverlay) {
            int i = 20;
            for (int i2 = 0; i2 < PlayerTeam.TEAM_NEUTRAL; i2++) {
                PlayerTeam playerTeamK = PlayerTeam.k(i2);
                if (playerTeamK != null && (playerTeamK instanceof AIController)) {
                    AIController aIController = (AIController) playerTeamK;
                    gl.renderGraphicsEngine.a(aIController.teamId + "| c:" + aIController.credits, 20.0f, i, gl.teamInfoPaint);
                    i += 20;
                }
            }
        }
    }

    /* JADX INFO: renamed from: k */
}
