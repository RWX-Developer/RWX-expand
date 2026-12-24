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
 * RWX 2026-12-24：引擎阶段 3 结构性重构——从 GameLogic 抽离的关卡加载器。
 *
 * <p>持有 GameLogic 引用（gl）以访问其加载状态与继承自 GameEngine 的子系统；
 * 方法体逐字搬移自 GameLogic.loadLevel(boolean, boolean, GameMode)，行为逐位一致。
 * GameLogic 保留 loadLevel 覆写入口并委托本类。加载/相机/进度等仍由 GameLogic/GameEngine 承担。
 */
public final class LevelLoader {
    private final GameLogic gl;

    public LevelLoader(GameLogic gl) {
        this.gl = gl;
    }

    public void loadLevel(boolean z, boolean z2, GameMode gameMode) {
        // RWX：经验库的采集账本按局清零。只读、不写游戏状态，不影响锁步。
        io.github.rwx.ai.learn.AiExperienceRecorder.resetForNewGame();
        gl.beginLoadingStatus("Loading map data", 8);
        gl.loadLevel("Loading map data");
        InGameMenuController surfaceHolder;
        gl.maxUnitCap = gl.settingsEngine.teamUnitCapSinglePlayer;
        if (gl.maxUnitCap < 1) {
            gl.maxUnitCap = 1;
        }
        gl.currentUnitCap = gl.maxUnitCap;
        gl.resetGame(z2);
        PlayerTeam.syncAllTeamUnitCaps();
        gl.isGameRecording = false;
        // RWX：桌面端跳过这次全量 GC。243 MB 的 MOD 贴图堆上，一次 full GC 就是几百毫秒到
        // 一秒的纯停顿，正好落在「点进地图」那一刻。Android 保留原行为。
        if (GameEngine.isAndroidPlatform()) {
            System.gc();
        }
        gl.fullReload = true;
        gl.hasLoadedLevel = false;
        gl.isShowingDialog = false;
        gl.exitGameThread = false;
        gl.gameTimeMillis = 0;
        gl.isLookModeEnabled = false;
        gl.networkEngine.a(1L);
        gl.currentTick = 0;
        gl.globalSeed = 0;
        Utility.resetSharedRandomSeed();
        gl.networkEngine.t();
        gl.loadLevel("Resetting game state");
        if (!z2) {
            gl.hasWonGame = false;
            gl.isContinuingAfterGameEnd = false;
            gl.touchStartX = 0.0f;
            gl.shouldAdvanceAfterGameEnd = false;
            gl.hasLostGame = false;
        }
        gl.cleanupCounter = 0;
        if (!z2) {
            gl.targetZoom = 1.0f;
        }
        gl.unitSelectionFadeBase = 0.0f;
        if (!gl.replayEngine.j()) {
            gl.loadLevel("Loading unit data");
            if (!gl.networkEngine.networkGameActive) {
                CustomUnitConfigParser.enableAllCustomUnits(true);
            } else {
                CustomUnitConfigParser.applyPendingNetworkUnits();
            }
        }
        if (!gl.networkEngine.networkGameActive) {
            if (!gl.replayEngine.j() && z) {
                gl.playerTeam = new GameTeam(0);
                gl.playerTeam.teamName = "Player";
                for (int i = 1; i < 8; i++) {
                    new AIController(i);
                }
                gl.networkEngine.updateAiTeamNames();
            }
        } else {
            gl.playerTeam = gl.networkEngine.localPlayerTeam;
            if (gl.playerTeam == null) {
                throw new RuntimeException("cannot find player's team");
            }
            if (gl.playerTeam != PlayerTeam.k(gl.playerTeam.teamId)) {
                GameEngine.logWarningAndStack("Stale playerTeam");
            }
        }
        gl.missionEngine = null;
        gl.tileMap = new TileMap();
        try {
            gl.loadLevel("Loading map data");
            if (gl.remoteMapStream != null) {
                InputStream activeInputStream = gl.remoteMapStream.getActiveInputStream();
                try {
                    activeInputStream.reset();
                } catch (IOException e) {
                    e.printStackTrace();
                }
                gl.tileMap.loadMapFromStream(activeInputStream, z2);
            } else {
                gl.tileMap.loadMap(gl.getCurrentMapPath(), z2);
            }
            if (!gl.tileMap.isCursorActive) {
                GameEngine.log("map did not load, returning");
                gl.fullReload = false;
                return;
            }
            gl.tileMap.fogRenderActive = false;
            PlayerTeam.refreshTeamInstances();
            gl.loadLevel("Preparing teams");
            for (int i2 = 0; i2 < PlayerTeam.TEAM_NEUTRAL; i2++) {
                PlayerTeam playerTeamK = PlayerTeam.k(i2);
                if (playerTeamK != null) {
                    playerTeamK.refreshTeamColorPaints();
                }
            }
            if (!z2) {
                CustomUnitConfig.spawnOnNewMapAccordingToTeamColors();
            }
            if (!gl.networkEngine.networkGameActive && !gl.replayEngine.j()) {
                gl.networkEngine.roomSettings.incomeMultiplier = 1.0f;
                gl.networkEngine.roomSettings.randomSeed = Utility.getRandomIntInRange(1, 1000000000);
            }
            gl.globalSeed = gl.networkEngine.roomSettings.randomSeed;
            GameEngine.log("global Seed: " + gl.globalSeed);
            if (gl.networkEngine.networkGameActive || gl.replayEngine.j()) {
                if (!gl.networkEngine.singleplayerServer) {
                    gl.currentUnitCap = gl.networkEngine.currentUnitCap;
                    gl.maxUnitCap = gl.networkEngine.maxUnitCap;
                }
                GameEngine.log("Unit cap is now: " + gl.maxUnitCap);
                if (gl.networkEngine.roomSettings.fogMode == 0) {
                    gl.tileMap.fogEnabled = false;
                    gl.tileMap.fogPeriodicMaintenanceEnabled = false;
                } else if (gl.networkEngine.roomSettings.fogMode == 1) {
                    gl.tileMap.fogEnabled = true;
                    gl.tileMap.fogPeriodicMaintenanceEnabled = false;
                } else if (gl.networkEngine.roomSettings.fogMode == 2) {
                    gl.tileMap.fogEnabled = true;
                    gl.tileMap.fogPeriodicMaintenanceEnabled = true;
                }
                gl.tileMap.fogRenderActive = gl.networkEngine.roomSettings.revealedMap;
                byte b = 10;
                if (gl.networkEngine.roomSettings.revealedMap) {
                    b = 10;
                }
                for (int i3 = 0; i3 < PlayerTeam.TEAM_NEUTRAL; i3++) {
                    PlayerTeam playerTeamK2 = PlayerTeam.k(i3);
                    if (playerTeamK2 != null) {
                        if (playerTeamK2.fogOfWarData == null) {
                            GameEngine.log("Fog null for team: " + playerTeamK2.teamId);
                        } else {
                            for (int i4 = 0; i4 < gl.tileMap.tileCountX; i4++) {
                                for (int i5 = 0; i5 < gl.tileMap.tileCountY; i5++) {
                                    playerTeamK2.fogOfWarData[i4][i5] = b;
                                }
                            }
                        }
                    }
                }
                int iK = gl.networkEngine.k();
                for (int i6 = 0; i6 < PlayerTeam.TEAM_NEUTRAL; i6++) {
                    PlayerTeam playerTeamK3 = PlayerTeam.k(i6);
                    if (playerTeamK3 != null) {
                        playerTeamK3.credits = iK;
                        if (playerTeamK3.isTeamSpectator) {
                            if (!playerTeamK3.isTeamLocked) {
                                if (playerTeamK3.teamAIDifficultyOverride != null) {
                                    playerTeamK3.teamPingTime = playerTeamK3.teamAIDifficultyOverride.intValue();
                                } else {
                                    playerTeamK3.teamPingTime = gl.networkEngine.roomSettings.aiDifficulty;
                                }
                            } else {
                                playerTeamK3.c("aiDifficulty is locked");
                            }
                        }
                        playerTeamK3.isTeamConnectionActive = gl.networkEngine.roomSettings.sharedControl;
                        boolean z3 = false;
                        boolean z4 = false;
                        int iIntValue = gl.networkEngine.roomSettings.startingUnits;
                        if (playerTeamK3.startingUnitsOverride != null) {
                            iIntValue = playerTeamK3.startingUnitsOverride.intValue();
                        }
                        if (iIntValue != 1) {
                            boolean z5 = true;
                            boolean z6 = true;
                            Float fValueOf = null;
                            Float fValueOf2 = null;
                            Float fValueOf3 = null;
                            Float fValueOf4 = null;
                            if (iIntValue == 5 || iIntValue == 4 || iIntValue > 10) {
                                z6 = false;
                            }
                            if (iIntValue == 5 || iIntValue == 4 || iIntValue == 3 || iIntValue > 10) {
                                z5 = false;
                            }
                            if (iIntValue == 9) {
                                z6 = false;
                                z5 = false;
                            }
                            for (BaseUnit baseUnit : BaseUnit.getGlobalUnitList()) {
                                if ((baseUnit instanceof BaseUnit) && !baseUnit.isDead && baseUnit.team == playerTeamK3) {
                                    if (baseUnit.isBuilder && !z3) {
                                        z3 = true;
                                        fValueOf = Float.valueOf(baseUnit.posX);
                                        fValueOf2 = Float.valueOf(baseUnit.posY);
                                        if (!z5) {
                                            baseUnit.removeFromGame();
                                        }
                                    }
                                    if (baseUnit.isTargetable && !z4) {
                                        z4 = true;
                                        fValueOf3 = Float.valueOf(baseUnit.posX);
                                        fValueOf4 = Float.valueOf(baseUnit.posY);
                                        if (!z6) {
                                            baseUnit.removeFromGame();
                                        }
                                    }
                                }
                            }
                            if (fValueOf == null) {
                                fValueOf = fValueOf3;
                                fValueOf2 = fValueOf4;
                            }
                            if (fValueOf == null) {
                                GameEngine.log("placementLocation==null for team:" + playerTeamK3.teamId);
                            } else {
                                float fFloatValue = fValueOf.floatValue();
                                float fFloatValue2 = fValueOf2.floatValue();
                                if (iIntValue == 2) {
                                    for (int i7 = 0; i7 <= 2; i7++) {
                                        if (i7 != 1) {
                                            BaseUnit baseUnitA = UnitTypeEnum.builder.a();
                                            baseUnitA.setUnitTeam(playerTeamK3);
                                            baseUnitA.posX = (fFloatValue - 50.0f) + (i7 * 50);
                                            baseUnitA.posY = fFloatValue2;
                                            PlayerTeam.c(baseUnitA);
                                        }
                                    }
                                    for (int i8 = 0; i8 <= 2; i8++) {
                                        BaseUnit baseUnitA2 = UnitTypeEnum.heavyTank.a();
                                        baseUnitA2.setUnitTeam(playerTeamK3);
                                        baseUnitA2.posX = (fFloatValue - 50.0f) + (i8 * 50);
                                        baseUnitA2.posY = fFloatValue2 + 50.0f;
                                        PlayerTeam.c(baseUnitA2);
                                    }
                                } else if (iIntValue == 3 || iIntValue == 4) {
                                    for (int i9 = 0; i9 <= 2; i9++) {
                                        UnitType unitTypeByName = UnitTypeEnum.getUnitTypeByName("combatEngineer");
                                        if (unitTypeByName == null) {
                                            NetworkEngine.reportDesync("Could not find: combatEngineer on network.setup.startingUnits==3");
                                        } else {
                                            BaseUnit baseUnitA3 = unitTypeByName.a();
                                            baseUnitA3.setUnitTeam(playerTeamK3);
                                            baseUnitA3.posX = (fFloatValue - 50.0f) + (i9 * 50);
                                            baseUnitA3.posY = fFloatValue2 + 50.0f;
                                            PlayerTeam.c(baseUnitA3);
                                        }
                                    }
                                } else if (iIntValue == 5) {
                                    UnitType unitTypeByName2 = UnitTypeEnum.getUnitTypeByName("experimentalSpider");
                                    if (unitTypeByName2 == null) {
                                        NetworkEngine.reportDesync("Could not find: experimentalSpider on network.setup.startingUnits==5");
                                    } else {
                                        BaseUnit baseUnitA4 = unitTypeByName2.a();
                                        baseUnitA4.setUnitTeam(playerTeamK3);
                                        baseUnitA4.posX = fFloatValue;
                                        baseUnitA4.posY = fFloatValue2;
                                        baseUnitA4.rotationSpeed = 90.0f;
                                        baseUnitA4.posZ = 2.0f;
                                        baseUnitA4.startFalling();
                                        PlayerTeam.c(baseUnitA4);
                                    }
                                } else if (iIntValue != 9 && iIntValue > 10) {
                                    CustomUnitConfig customUnitConfigC = CustomUnitConfig.c(iIntValue);
                                    if (customUnitConfigC == null) {
                                        NetworkEngine.reportDesync("Could not find starting unit on startingUnits==" + iIntValue);
                                    } else {
                                        BaseUnit baseUnitA5 = customUnitConfigC.a();
                                        baseUnitA5.setUnitTeam(playerTeamK3);
                                        baseUnitA5.posX = fFloatValue;
                                        baseUnitA5.posY = fFloatValue2;
                                        if (!baseUnitA5.bI()) {
                                            baseUnitA5.rotationSpeed = 90.0f;
                                        }
                                        if (customUnitConfigC.startFallingWhenStartingUnit) {
                                            baseUnitA5.startFalling();
                                            if (baseUnitA5 instanceof CustomUnit) {
                                                ((CustomUnit) baseUnitA5).dB();
                                            }
                                        }
                                        PlayerTeam.c(baseUnitA5);
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (!z2 && (gl.missionEngine == null || !gl.missionEngine.hasCameraStartMarker)) {
                gl.setViewpoint(0.0f, 0.0f);
                int i10 = 0;
                int i11 = 0;
                boolean z7 = false;
                for (BaseUnit baseUnit2 : BaseUnit.bE) {
                    if (baseUnit2 instanceof Tree) {
                        i11++;
                    } else {
                        i10++;
                    }
                    if (baseUnit2.team == gl.playerTeam && baseUnit2.isTargetable) {
                        gl.centerViewpoint(baseUnit2.posX, baseUnit2.posY);
                        z7 = true;
                    }
                }
                if (!z7) {
                    for (BaseUnit baseUnit3 : BaseUnit.bE) {
                        if (baseUnit3.team == gl.playerTeam && !baseUnit3.t() && !baseUnit3.u()) {
                            gl.centerViewpoint(baseUnit3.posX, baseUnit3.posY);
                        }
                    }
                }
                GameEngine.log("there are " + i10 + " units on this map and " + i11 + " trees");
            }
            gl.gameStateData = GameStateManager.c().b(gl.getCurrentMapPath());
            gl.loadLevel("Preparing map systems");
            gl.pathfindingEngine.a(gl.tileMap, z2);
            gl.minimap.reset(gl.tileMap, z2);
            gl.commandController.clearAllCommands();
            gl.formationEngine.a();
            if (!z2) {
                BuildPreview.clearAll();
            }
            gl.loadLevel("Loading save data");
            gl.gameSaver.resetAutosaveTimers(z2);
            gl.gameUI.toggleGameAndUIState(z2);
            if (!z2) {
                gl.gameUI.clearSelection();
                gl.selectAnyOnScreenBuilder();
                if (gl.isGameStarted) {
                    gl.gameUI.clearSelection();
                }
            } else {
                gl.gameUI.clearSelection();
            }
            gl.unitSpatialIndex.a(gl.tileMap);
            if (!z2) {
                gl.musicManager.onNewGame();
            }
            gl.gameStatistics.a();
            for (BaseUnit baseUnit4 : BaseUnit.bE) {
                if (baseUnit4 instanceof OrderableUnit) {
                    ((OrderableUnit) baseUnit4).c(false);
                }
            }
            gl.gameStateData.isGameStarted = true;
            gl.gameStateManager.a();
            gl.loadLevel("Starting game");
            gl.hasLoadedLevel = true;
            gl.isMenuBackgroundMap = false;
            gl.fullReload = false;
            if (gameMode != GameMode.menu && !gl.settingsEngine.hasPlayedGameOrSeenHelp) {
                gl.settingsEngine.hasPlayedGameOrSeenHelp = true;
                gl.settingsEngine.save();
            }
            // RWX：开局连调 5 次 full GC，桌面上每次都是几百毫秒的硬停顿，合起来就是
            // 「进地图后卡一大截」的主因。Android 上这是低内存设备的回收手段，保留。
            if (GameEngine.isAndroidPlatform()) {
                for (int i12 = 0; i12 < 5; i12++) {
                    System.gc();
                }
            }
            if (!GameEngine.isNonAndroidVersion) {
                Log.info("RustedWarfare", "getNativeHeapSize" + String.valueOf(Debug.getNativeHeapSize()));
                Log.info("RustedWarfare", "getNativeHeapAllocatedSize" + String.valueOf(Debug.getNativeHeapAllocatedSize()));
                Log.info("RustedWarfare", "getNativeHeapFreeSize" + String.valueOf(Debug.getNativeHeapFreeSize()));
                Log.info("RustedWarfare", "Runtime.getRuntime().maxMemory()" + String.valueOf(Runtime.getRuntime().maxMemory()));
            }
            gl.rwxNotifyGameThread();
            gl.accumulator = 0.0f;
            if (gl.networkEngine.singleplayerServer && gl.networkEngine.networkGameActive) {
                GameEngine.log("Disabling network for singleplayer");
                gl.networkEngine.networkGameActive = false;
            }
            gl.markLoadingStatusComplete("Game ready");
            if (!GameEngine.isDedicatedServer()) {
                if (gameMode == GameMode.normalSave) {
                    GameEngine.log("Not starting replay recording as we are loading a save");
                } else {
                    gl.replayEngine.a(z2);
                }
            }
            if (PathEngine.m) {
            }
        } catch (MapLoadException e2) {
            e2.printStackTrace();
            gl.alert("Error loading map: " + e2.getMessage(), 1);
            if (GameEngine.isAutomatedTestMode) {
                GameEngine.log("Crashing on allowed map error because automated testing is active");
                throw new RuntimeException(e2);
            }
            if (!gl.networkEngine.networkGameActive && gl.activeGameView != null && (surfaceHolder = gl.activeGameView.getInGameMenuController()) != null) {
                surfaceHolder.m();
            }
            GameEngine.writeCrashToFile("Map Load Warning", GameEngine.getStackTrace(e2));
            gl.fullReload = false;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
