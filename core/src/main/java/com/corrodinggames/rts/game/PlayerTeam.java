package com.corrodinggames.rts.game;

import com.corrodinggames.rts.game.ai.AIController;
import com.corrodinggames.rts.game.units.BaseUnit;
import com.corrodinggames.rts.game.units.DummyNonUnitWithTeam;
import com.corrodinggames.rts.game.units.OrderableUnit;
import com.corrodinggames.rts.game.units.UnitType;
import com.corrodinggames.rts.game.units.buildings.CommandCenter;
import com.corrodinggames.rts.game.units.custom.AnimationSet;
import com.corrodinggames.rts.game.units.custom.AnimationTag;
import com.corrodinggames.rts.game.units.custom.CustomUnitAnimationTags;
import com.corrodinggames.rts.game.units.custom.CustomUnitConfig;
import com.corrodinggames.rts.game.units.custom.condition.ResourceConditionChecker;
import com.corrodinggames.rts.game.units.custom.condition.StoredResources;
import com.corrodinggames.rts.game.units.custom.condition.resources.Resource;
import com.corrodinggames.rts.game.units.custom.logicBooleans.VariableScope;
import com.corrodinggames.rts.gameFramework.*;
import com.corrodinggames.rts.gameFramework.graphics.GamePaint;
import com.corrodinggames.rts.gameFramework.graphics.TeamColorTexture;
import com.corrodinggames.rts.gameFramework.graphics.TeamColoring;
import com.corrodinggames.rts.gameFramework.graphics.Texture;
import com.corrodinggames.rts.gameFramework.network.GameInputStream;
import com.corrodinggames.rts.gameFramework.network.GameOutputStream;
import com.corrodinggames.rts.gameFramework.network.NetworkEngine;
import com.corrodinggames.rts.gameFramework.utility.FastArrayList;
import com.corrodinggames.rts.gameFramework.utility.GameViewUtils;
import com.corrodinggames.rts.gameFramework.utility.SlickToAndroidKeycodes;
import io.github.rwx.render.canvas.ArgbColor;
import io.github.rwx.render.canvas.Paint;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;

/* JADX INFO: renamed from: com.corrodinggames.rts.game.n */
/* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/game/n.class */
public abstract class PlayerTeam extends Serializable implements Comparable<PlayerTeam> {

    /* JADX INFO: renamed from: k */
    public int teamId;

    /* JADX INFO: renamed from: l */
    public String MODDER_CREDITS_WARNING = "Note to modifiers: Changing credits will not allow you to cheat in multiplayer games, but it will only break sync";

    /* JADX INFO: renamed from: m */
    public boolean isTeamActive;

    /* JADX INFO: renamed from: n */
    public boolean isTeamControlledByAI;

    /* JADX INFO: renamed from: o */
    public double credits;

    /* JADX INFO: renamed from: p */
    public double energy;

    /* JADX INFO: renamed from: q */
    public int teamUnitCount;

    /* JADX INFO: renamed from: r */
    public int teamColorId;

    /* JADX INFO: renamed from: s */
    public OrderableUnit teamCommandCenter;

    /* JADX INFO: renamed from: t */
    public OrderableUnit teamPrimaryUnit;

    /* JADX INFO: renamed from: u */
    public boolean isTeamDefeated;

    /* JADX INFO: renamed from: v */
    public String teamName;

    /* JADX INFO: renamed from: w */
    public boolean isTeamSpectator;

    /* JADX INFO: renamed from: x */
    public int teamPingTime;

    /* JADX INFO: renamed from: y */
    public boolean isTeamLocked;

    /* JADX INFO: renamed from: z */
    public Integer teamAIDifficultyOverride;

    /* JADX INFO: renamed from: A */
    public Integer startingUnitsOverride;

    /* JADX INFO: renamed from: B */
    public Integer teamAILevelOverride;

    /* JADX INFO: renamed from: C */
    public Integer playerColorOverride;

    /* JADX INFO: renamed from: D */
    public int assignedTeamColorIndex;

    /* JADX INFO: renamed from: at */
    private boolean teamSurrenderTriggered;

    /* JADX INFO: renamed from: au */
    private int surrenderVoteTimeMillis;

    /* JADX INFO: renamed from: E */
    public boolean isTeamVictory;

    /* JADX INFO: renamed from: av */
    private int teamVictoryCleanupStartTimeMillis;

    /* JADX INFO: renamed from: F */
    public boolean isTeamDefeatedTech;

    /* JADX INFO: renamed from: G */
    public boolean isTeamWipedOut;

    /* JADX INFO: renamed from: H */
    public boolean isTeamAlliedVictory;

    /* JADX INFO: renamed from: I */
    public boolean isTeamConnectionActive;

    /* JADX INFO: renamed from: J */
    public boolean isTeamNetworkActive;

    /* JADX INFO: renamed from: K */
    public final Object synchronizationLock;

    /* JADX INFO: renamed from: L */
    public int fogOfWarWidth;

    /* JADX INFO: renamed from: M */
    public int fogOfWarHeight;

    /* JADX INFO: renamed from: N */
    public byte[][] fogOfWarData;

    /* JADX INFO: renamed from: O */
    public String teamSharedControlType;

    /* JADX INFO: renamed from: P */
    public String teamAIHint;

    /* JADX INFO: renamed from: Q */
    public int hostTeamFlag;

    /* JADX INFO: renamed from: R */
    public int maxNonBuildingUnitCountIncludingQueued;

    /* JADX INFO: renamed from: S */
    public boolean isTeamReady;

    /* JADX INFO: renamed from: T */
    public TeamUnitStats teamStatistics;

    /* JADX INFO: renamed from: U */
    public boolean isTeamObserver;

    /* JADX INFO: renamed from: V */
    public byte teamColorIndex;

    /* JADX INFO: renamed from: W */
    public int teamNetworkId;

    /* JADX INFO: renamed from: X */
    public long teamLastPingTime;

    /* JADX INFO: renamed from: Y */
    public long teamLastConnectionTime;

    /* JADX INFO: renamed from: Z */
    public int teamPingCount;

    /* JADX INFO: renamed from: aa */
    public boolean isTeamAutoStart;

    /* JADX INFO: renamed from: ab */
    public boolean isTeamAutoStartQueued;

    /* JADX INFO: renamed from: ac */
    public int teamSortIndex;

    /* JADX INFO: renamed from: ad */
    int teamStatsMismatchCount;

    /* JADX INFO: renamed from: ae */
    public Paint teamColorPaint;

    /* JADX INFO: renamed from: af */
    public Paint teamTextPaint;

    /* JADX INFO: renamed from: ai */
    int defeatCheckDelayTicks;

    /* JADX INFO: renamed from: ak */
    AnimationSet teamAnimationSet;

    /* JADX INFO: renamed from: al */
    StoredResources customResources;

    /* JADX INFO: renamed from: am */
    public ResourceConditionChecker resourceShortageTracker;

    /* JADX INFO: renamed from: an */
    public float resourceShortageTrackerTimer;

    /* JADX INFO: renamed from: aq */
    long displayedCreditsCacheTimeMillis;

    /* JADX INFO: renamed from: ar */
    double cachedDisplayedCreditsTotal;

    /* JADX INFO: renamed from: a */
    static FastArrayList teamStaticHelper = new FastArrayList();

    /* JADX INFO: renamed from: b */
    static PlayerTeam[] teamInstances = new PlayerTeam[0];

    /* JADX INFO: renamed from: c */
    public static int TEAM_NEUTRAL = 10;

    /* JADX INFO: renamed from: d */
    public static int TEAM_ALL_NEUTRAL = 0;

    /* JADX INFO: renamed from: e */
    public static int TEAM_ALLIES = 100;

    /* JADX INFO: renamed from: f */
    public static int TEAM_ENEMIES = TEAM_NEUTRAL + TEAM_ALL_NEUTRAL;

    /* JADX INFO: renamed from: g */
    public static final PlayerTeam TEAM_NULL = new GameTeam(-1, false, "<blank>");

    /* JADX INFO: renamed from: h */
    public static final PlayerTeam TEAM_UNKNOWN = new SystemTeam(-2);

    /* JADX INFO: renamed from: i */
    public static final PlayerTeam TEAM_ALL = new SystemTeam(-1);

    /* JADX INFO: renamed from: as */
    private static PlayerTeam[] teamColorArray = new PlayerTeam[TEAM_ENEMIES];

    /* JADX INFO: renamed from: j */
    public static PlayerTeam TEAM_SELF = new WaveTeam(-99);

    /* JADX INFO: renamed from: ag */
    static int[] teamColorIds = new int[10];

    /* JADX INFO: renamed from: ah */
    static String[] teamColorNames = new String[10];

    /* JADX INFO: renamed from: aj */
    static int cachedAiDifficultyForTeamNames = -99;

    /* JADX INFO: renamed from: ao */
    public static float resourceIncomeRatePeriod = 40.0f;

    /* JADX INFO: renamed from: ap */
    public static float resourceIncomeUpdateInterval = 10.0f;

    @Override // java.lang.Comparable
    /* JADX INFO: renamed from: a, reason: merged with bridge method [inline-methods] */
    public int compareTo(PlayerTeam playerTeam) {
        int i = this.teamSortIndex - playerTeam.teamSortIndex;
        if (i != 0) {
            return i;
        }
        int i2 = this.teamId - playerTeam.teamId;
        if (i2 != 0) {
            return i2;
        }
        if (this.teamName != null && playerTeam.teamName != null) {
            return this.teamName.compareTo(playerTeam.teamName);
        }
        return 0;
    }

    /* JADX INFO: renamed from: b */
    public void writeBasicTeamState(GameOutputStream gameOutputStream) throws IOException {
        gameOutputStream.writeByte(this.teamId);
        gameOutputStream.writeInt((int) this.credits);
        gameOutputStream.writeInt(this.teamColorId);
        gameOutputStream.writeStringNullable(this.teamName);
        gameOutputStream.writeBoolean(this.isTeamObserver);
        if (gameOutputStream.getStreamVersion() > 26) {
            gameOutputStream.writeInt(getTeamId());
            gameOutputStream.writeDebugMessage("lastPingTimeReceivedAt");
            gameOutputStream.writeLong(this.teamLastPingTime);
        }
        if (gameOutputStream.getStreamVersion() >= 55) {
            gameOutputStream.writeBoolean(this.isTeamSpectator);
            gameOutputStream.writeInt(this.teamPingTime);
        }
        if (gameOutputStream.getStreamVersion() >= 91) {
            gameOutputStream.writeInt(this.teamSortIndex);
            gameOutputStream.writeByte(0);
        }
        if (gameOutputStream.getStreamVersion() >= 97) {
            gameOutputStream.writeBoolean(this.isTeamConnectionActive);
            gameOutputStream.writeBoolean(this.isTeamNetworkActive);
        }
        if (gameOutputStream.getStreamVersion() >= 125) {
            gameOutputStream.writeBoolean(this.isTeamVictory);
            gameOutputStream.writeBoolean(this.teamSurrenderTriggered);
            gameOutputStream.writeInt(this.surrenderVoteTimeMillis);
        }
        if (gameOutputStream.getStreamVersion() >= 149) {
            gameOutputStream.writeStringNullable(this.teamAIHint);
            gameOutputStream.writeInt(this.hostTeamFlag);
        }
        if (gameOutputStream.getStreamVersion() >= 156) {
            gameOutputStream.writeIntNullable(this.teamAIDifficultyOverride);
            gameOutputStream.writeIntNullable(this.startingUnitsOverride);
            gameOutputStream.writeIntNullable(this.teamAILevelOverride);
            gameOutputStream.writeIntNullable(this.playerColorOverride);
            gameOutputStream.writeInt(this.assignedTeamColorIndex);
        }
    }

    /* JADX INFO: renamed from: c */
    public void writeNetworkTeamUpdate(GameOutputStream gameOutputStream) throws IOException {
        gameOutputStream.writeByte(0);
        gameOutputStream.writeInt(getTeamId());
        gameOutputStream.writeBoolean(this.isTeamConnectionActive);
        gameOutputStream.writeBoolean(this.isTeamNetworkActive);
    }

    /* JADX INFO: renamed from: a */
    public void readNetworkTeamUpdate(GameInputStream gameInputStream) throws IOException {
        gameInputStream.readByte();
        this.teamNetworkId = gameInputStream.readInt();
        this.teamLastPingTime = System.currentTimeMillis();
        this.isTeamConnectionActive = gameInputStream.readBoolean();
        this.isTeamNetworkActive = gameInputStream.readBoolean();
    }

    /* JADX INFO: renamed from: b */
    public void readBasicTeamState(GameInputStream gameInputStream) throws IOException {
        readBasicTeamState(gameInputStream, false);
    }

    /* JADX INFO: renamed from: a */
    public void readBasicTeamState(GameInputStream gameInputStream, boolean z) throws IOException {
        if (!z) {
            setTeamId((int) gameInputStream.readByte());
            this.credits = gameInputStream.readInt();
            this.energy = 0.0d;
            this.teamUnitCount = 0;
            this.teamColorId = gameInputStream.readInt();
            this.teamName = gameInputStream.readNullableString();
            this.isTeamObserver = gameInputStream.readBoolean();
        } else {
            gameInputStream.readByte();
            gameInputStream.readInt();
            gameInputStream.readInt();
            gameInputStream.readNullableString();
            gameInputStream.readBoolean();
        }
        if (gameInputStream.getProtocolVersion() >= 14) {
            this.teamNetworkId = gameInputStream.readInt();
            gameInputStream.readLong();
            this.teamLastPingTime = System.currentTimeMillis();
        }
        if (gameInputStream.getProtocolVersion() >= 34 && gameInputStream.getStreamVersion() >= 55) {
            boolean z2 = gameInputStream.readBoolean();
            int i = gameInputStream.readInt();
            if (!z) {
                this.isTeamSpectator = z2;
                this.teamPingTime = i;
            }
        } else if (GameEngine.getInstance().networkEngine.networkGameActive) {
            NetworkEngine.reportDesync("AI was skipping in networked game, steam version:" + gameInputStream.getStreamVersion());
        }
        if (gameInputStream.getProtocolVersion() >= 50 && gameInputStream.getStreamVersion() >= 91) {
            this.teamSortIndex = gameInputStream.readInt();
            gameInputStream.readByte();
        }
        if (gameInputStream.getProtocolVersion() >= 52 && gameInputStream.getStreamVersion() >= 97) {
            this.isTeamConnectionActive = gameInputStream.readBoolean();
            this.isTeamNetworkActive = gameInputStream.readBoolean();
        }
        if (gameInputStream.getProtocolVersion() >= 70 && gameInputStream.getStreamVersion() >= 125) {
            boolean z3 = gameInputStream.readBoolean();
            boolean z4 = gameInputStream.readBoolean();
            int i2 = gameInputStream.readInt();
            if (!z) {
                this.isTeamVictory = z3;
                this.teamSurrenderTriggered = z4;
                this.surrenderVoteTimeMillis = i2;
            }
        }
        if (gameInputStream.getProtocolVersion() >= 90 && gameInputStream.getStreamVersion() >= 149) {
            String nullableString = gameInputStream.readNullableString();
            int i3 = gameInputStream.readInt();
            if (!z) {
                this.teamAIHint = nullableString;
                this.hostTeamFlag = i3;
            }
        }
        if (gameInputStream.getProtocolVersion() >= 93 && gameInputStream.getStreamVersion() >= 156) {
            Integer nullableInt = gameInputStream.readNullableInt();
            Integer nullableInt2 = gameInputStream.readNullableInt();
            Integer nullableInt3 = gameInputStream.readNullableInt();
            Integer nullableInt4 = gameInputStream.readNullableInt();
            int i4 = gameInputStream.readInt();
            if (!z) {
                if (this.teamAIDifficultyOverride != nullableInt) {
                    c("readIn aiDifficultyOverride was:" + this.teamAIDifficultyOverride + " now:  " + nullableInt);
                }
                this.teamAIDifficultyOverride = nullableInt;
                this.startingUnitsOverride = nullableInt2;
                this.teamAILevelOverride = nullableInt3;
                this.playerColorOverride = nullableInt4;
                this.assignedTeamColorIndex = i4;
            }
        }
    }

    @Override // com.corrodinggames.rts.gameFramework.Serializable
    public void a(GameOutputStream gameOutputStream) throws IOException {
        gameOutputStream.writeDebugMessage("Writing team: " + this.teamName);
        writeBasicTeamState(gameOutputStream);
        if (gameOutputStream.getStreamVersion() >= 44) {
            gameOutputStream.writeByte(4);
            gameOutputStream.writeBoolean(this.isTeamWipedOut);
            gameOutputStream.writeBoolean(this.isTeamDefeatedTech);
            gameOutputStream.writeBoolean(true);
            writeFogState(gameOutputStream);
            this.customResources.a(gameOutputStream);
            AnimationTag.a(this.teamAnimationSet, gameOutputStream);
            gameOutputStream.writeBoolean(this.isTeamLocked);
        }
    }

    /* JADX INFO: renamed from: c */
    public void readExtendedTeamState(GameInputStream gameInputStream) throws IOException {
        readBasicTeamState(gameInputStream);
        if (gameInputStream.getProtocolVersion() >= 26) {
            byte b = gameInputStream.readByte();
            this.isTeamWipedOut = gameInputStream.readBoolean();
            if (b >= 1) {
                this.isTeamDefeatedTech = gameInputStream.readBoolean();
            }
            if (gameInputStream.readBoolean()) {
                readFogState(gameInputStream);
            }
            if (b >= 2) {
                this.customResources.a(gameInputStream);
            }
            if (b >= 3) {
                a(AnimationTag.a(gameInputStream));
            }
            if (b >= 4) {
                this.isTeamLocked = gameInputStream.readBoolean();
            }
        }
    }

    /* JADX INFO: renamed from: d */
    public void writeFogState(GameOutputStream gameOutputStream) throws IOException {
        GameEngine.getInstance();
        gameOutputStream.writeDebugMessage("-- Saving fog --");
        gameOutputStream.writeBoolean(this.fogOfWarData != null);
        if (this.fogOfWarData != null) {
            gameOutputStream.writeInt(this.fogOfWarWidth);
            gameOutputStream.writeInt(this.fogOfWarHeight);
            for (int i = 0; i < this.fogOfWarWidth; i++) {
                for (int i2 = 0; i2 < this.fogOfWarHeight; i2++) {
                    gameOutputStream.writeByte(this.fogOfWarData[i][i2]);
                }
            }
        }
        gameOutputStream.writeDebugMessage("--End fog--");
    }

    /* JADX INFO: renamed from: d */
    public void readFogState(GameInputStream gameInputStream) throws IOException {
        GameEngine gameEngine = GameEngine.getInstance();
        if (gameInputStream.readBoolean()) {
            this.fogOfWarWidth = gameInputStream.readInt();
            this.fogOfWarHeight = gameInputStream.readInt();
            int i = this.fogOfWarWidth;
            int i2 = this.fogOfWarHeight;
            if (gameEngine.tileMap != null) {
                i = gameEngine.tileMap.tileCountX;
                i2 = gameEngine.tileMap.tileCountY;
                if (this.fogOfWarWidth != i || this.fogOfWarHeight != i2) {
                    GameEngine.logColored("Map size does not match fog size: " + this.fogOfWarWidth + "!=" + i + "|" + this.fogOfWarHeight + "!=" + i2);
                }
            }
            this.fogOfWarData = new byte[i][i2];
            for (int i3 = 0; i3 < this.fogOfWarWidth; i3++) {
                for (int i4 = 0; i4 < this.fogOfWarHeight; i4++) {
                    this.fogOfWarData[i3][i4] = gameInputStream.readByte();
                }
            }
            return;
        }
        this.fogOfWarData = (byte[][]) null;
    }

    /* JADX INFO: renamed from: a */
    public void resetFogOfWar() {
        if (this.fogOfWarData != null) {
            for (int i = 0; i < this.fogOfWarWidth; i++) {
                for (int i2 = 0; i2 < this.fogOfWarHeight; i2++) {
                    this.fogOfWarData[i][i2] = 0;
                }
            }
        }
        GameEngine gameEngine = GameEngine.getInstance();
        if (gameEngine.playerTeam == this) {
            gameEngine.minimap.isFogRefreshPending = true;
            if (gameEngine.tileMap != null) {
                gameEngine.tileMap.resetFogToInvisible();
                gameEngine.tileMap.invalidateAllLayerCells();
            }
        }
    }

    /* JADX INFO: renamed from: b */
    public boolean isSpectatorTeamColor() {
        return this.teamColorId == -3;
    }

    /* JADX INFO: renamed from: a */
    public static ArrayList<PlayerTeam> getSortedTeams(boolean z) {
        ArrayList arrayList = new ArrayList();
        for (int i = 0; i < TEAM_ENEMIES; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null && (z || playerTeam.isSpectatorTeamColor())) {
                arrayList.add(playerTeam);
            }
        }
        Collections.sort(arrayList);
        return arrayList;
    }

    /* JADX INFO: renamed from: c */
    public static ArrayList<PlayerTeam> getTeams() {
        return getTeams(false);
    }

    /* JADX INFO: renamed from: b */
    public static ArrayList getTeams(boolean includeSpectatorTeamColor) {
        ArrayList arrayList = new ArrayList();
        for (int i = 0; i < TEAM_ENEMIES; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null && (includeSpectatorTeamColor || !playerTeam.isSpectatorTeamColor())) {
                arrayList.add(playerTeam);
            }
        }
        return arrayList;
    }

    /* JADX INFO: renamed from: d */
    public static PlayerTeam[] getTeamInstances() {
        return teamInstances;
    }

    /* JADX INFO: renamed from: e */
    public static void refreshTeamInstances() {
        FastArrayList fastArrayList = teamStaticHelper;
        fastArrayList.clear();
        fastArrayList.add(TEAM_ALL);
        fastArrayList.add(TEAM_UNKNOWN);
        for (int i = 0; i < TEAM_NEUTRAL; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null) {
                fastArrayList.add(playerTeam);
            }
        }
        if (teamInstances.length != fastArrayList.size) {
            teamInstances = new PlayerTeam[fastArrayList.size];
        }
        int i2 = fastArrayList.size;
        Object[] objArrA = fastArrayList.a();
        for (int i3 = 0; i3 < i2; i3++) {
            teamInstances[i3] = (PlayerTeam) objArrA[i3];
        }
    }

    /* JADX INFO: renamed from: f */
    public static ArrayList<Integer> getTeamColorIds() {
        ArrayList arrayList = new ArrayList();
        for (int i = 0; i < TEAM_NEUTRAL; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null && !playerTeam.isSpectatorTeamColor() && !arrayList.contains(Integer.valueOf(playerTeam.teamColorId))) {
                arrayList.add(Integer.valueOf(playerTeam.teamColorId));
            }
        }
        Collections.sort(arrayList);
        return arrayList;
    }

    /* JADX INFO: renamed from: a */
    public static int countPlayersWithTeamColor(int teamColorId, boolean excludeSpectators) {
        int i2 = 0;
        for (int i3 = 0; i3 < TEAM_NEUTRAL; i3++) {
            PlayerTeam playerTeam = teamColorArray[i3];
            if (playerTeam != null && playerTeam.teamColorId == teamColorId && !playerTeam.isSpectatorTeamColor() && (!excludeSpectators || !playerTeam.isTeamSpectator)) {
                i2++;
            }
        }
        return i2;
    }

    /* JADX INFO: renamed from: g */
    public static int getRemainingPlayerCount() {
        int i = 0;
        for (int i2 = 0; i2 < TEAM_NEUTRAL; i2++) {
            PlayerTeam playerTeam = teamColorArray[i2];
            if (playerTeam != null && !playerTeam.isSpectatorTeamColor() && !playerTeam.isTeamDefeatedTech && !playerTeam.isTeamWipedOut) {
                i++;
            }
        }
        return i;
    }

    /* JADX INFO: renamed from: b */
    public static void setMaxTeamId(int maxTeamId, boolean allowShrink) throws IOException {
        if (maxTeamId < 10 || maxTeamId == TEAM_NEUTRAL) {
            return;
        }
        if (maxTeamId > TEAM_ALLIES) {
            throw new IOException("setMaxTeamId: " + maxTeamId + " is over limit of:" + TEAM_ALLIES);
        }
        if (!allowShrink && maxTeamId <= TEAM_NEUTRAL) {
            return;
        }
        int teamArraySize = maxTeamId + TEAM_ALL_NEUTRAL;
        PlayerTeam[] resizedTeams = new PlayerTeam[teamArraySize];
        for (int index = 0; index < teamColorArray.length; index++) {
            PlayerTeam playerTeam = teamColorArray[index];
            if (index < resizedTeams.length) {
                resizedTeams[index] = playerTeam;
            }
        }
        teamColorArray = resizedTeams;
        TEAM_NEUTRAL = maxTeamId;
        TEAM_ENEMIES = teamArraySize;
    }

    /* JADX INFO: renamed from: a */
    public static String getTeamSlotLabel(int i) {
        return i == 0 ? "A" : i == 1 ? "B" : i == 2 ? "C" : i == 3 ? "D" : i == 4 ? "E" : i == 5 ? "F" : i == 6 ? "G" : i == 7 ? "H" : i == 8 ? "I" : i == 9 ? "J" : i == 10 ? "K" : i == -3 ? "S" : VariableScope.nullOrMissingString + i;
    }

    /* JADX INFO: renamed from: h */
    public String getTeamSlotLabel() {
        return getTeamSlotLabel(this.teamColorId);
    }

    /* JADX INFO: renamed from: i */
    public void resetVictoryAndSurrenderState() {
        this.isTeamVictory = false;
        this.teamSurrenderTriggered = false;
        this.surrenderVoteTimeMillis = -9999;
    }

    /* JADX INFO: renamed from: j */
    public boolean hasTeamVictory() {
        return this.isTeamVictory;
    }

    /* JADX INFO: renamed from: k */
    public boolean hasSurrenderVote() {
        return this.surrenderVoteTimeMillis >= 0;
    }

    /* JADX INFO: renamed from: l */
    public void recordSurrenderVote() {
        this.surrenderVoteTimeMillis = GameEngine.getInstance().gameTimeMillis;
    }

    /* JADX INFO: renamed from: m */
    public boolean canVoteToSurrender() {
        GameEngine gameEngine = GameEngine.getInstance();
        // A worker's viewer socket does not determine room membership or its surrender quorum.
        boolean disconnectedFromRoom = gameEngine.networkEngine.mapWorkerAdmission == null && isTeamDisconnected();
        if (((this.isTeamDefeatedTech || this.isTeamWipedOut) && !gameEngine.networkEngine.roomSettings.sharedControl) || this.isTeamSpectator || disconnectedFromRoom) {
            return false;
        }
        if (this.isTeamAutoStartQueued && !hasSurrenderVote()) {
            return false;
        }
        return true;
    }

    /* JADX INFO: renamed from: b */
    public static int getSurrenderVoteCount(int teamColorId) {
        int i2 = 0;
        for (int i3 = 0; i3 < TEAM_NEUTRAL; i3++) {
            PlayerTeam playerTeam = teamColorArray[i3];
            if (playerTeam != null && playerTeam.teamColorId == teamColorId && playerTeam.hasSurrenderVote() && playerTeam.canVoteToSurrender()) {
                i2++;
            }
        }
        return i2;
    }

    /* JADX INFO: renamed from: c */
    public static int getSurrenderEligibleCount(int teamColorId) {
        int i2 = 0;
        for (int i3 = 0; i3 < TEAM_NEUTRAL; i3++) {
            PlayerTeam playerTeam = teamColorArray[i3];
            if (playerTeam != null && playerTeam.teamColorId == teamColorId && playerTeam.canVoteToSurrender()) {
                i2++;
            }
        }
        return i2;
    }

    /* JADX INFO: renamed from: n */
    public static void resetAllTeamStates() {
        for (int i = 0; i < TEAM_NEUTRAL; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null) {
                playerTeam.resetTeamState();
            }
        }
        resetSpecialTeamStates();
    }

    /* JADX INFO: renamed from: o */
    public static void clearSurrenderVotes() {
        for (int index = 0; index < TEAM_NEUTRAL; index++) {
            PlayerTeam playerTeam = teamColorArray[index];
            if (playerTeam != null) {
                playerTeam.surrenderVoteTimeMillis = -9999;
            }
        }
    }

    public static void d(int i) {
        GameEngine gameEngine = GameEngine.getInstance();
        if (!gameEngine.networkEngine.isServer || gameEngine.replayEngine.j()) {
            return;
        }
        for (int i2 = 0; i2 < TEAM_NEUTRAL; i2++) {
            PlayerTeam playerTeam = teamColorArray[i2];
            if (playerTeam != null && playerTeam.teamColorId == i && !playerTeam.teamSurrenderTriggered) {
                playerTeam.teamSurrenderTriggered = true;
                Command commandCreateCommand = gameEngine.commandController.createCommand();
                commandCreateCommand.team = playerTeam;
                commandCreateCommand.isSystemAction = true;
                commandCreateCommand.systemActionType = 100;
                gameEngine.networkEngine.a(commandCreateCommand);
            }
        }
    }

    /* JADX INFO: renamed from: e */
    public static void pruneExpiredSurrenderVotes(int teamColorId) {
        int latestSurrenderVoteTime = -9999;
        for (int index = 0; index < TEAM_NEUTRAL; index++) {
            PlayerTeam playerTeam = teamColorArray[index];
            if (playerTeam != null && playerTeam.teamColorId == teamColorId && playerTeam.hasSurrenderVote() && playerTeam.canVoteToSurrender() && playerTeam.surrenderVoteTimeMillis > latestSurrenderVoteTime) {
                latestSurrenderVoteTime = playerTeam.surrenderVoteTimeMillis;
            }
        }
        if (latestSurrenderVoteTime >= 0 && GameViewUtils.a(latestSurrenderVoteTime, 120000)) {
            for (PlayerTeam playerTeam : teamColorArray) {
                if (playerTeam != null && playerTeam.teamColorId == teamColorId) {
                    playerTeam.surrenderVoteTimeMillis = -9999;
                }
            }
        }
    }

    public boolean b(PlayerTeam playerTeam) {
        if (isSharedControlEnabled() && playerTeam != null && d(playerTeam)) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: p */
    public boolean isSharedControlEnabled() {
        if (this.isTeamConnectionActive || this.isTeamNetworkActive) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: q */
    public boolean isCurrentPlayerTeam() {
        if (GameEngine.getInstance().playerTeam == this) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: c */
    public void setHostTeam(boolean z) {
        if (z) {
            this.hostTeamFlag = 1;
        } else {
            this.hostTeamFlag = 0;
        }
    }

    /* JADX INFO: renamed from: r */
    public boolean isHostTeam() {
        return this.hostTeamFlag == 1;
    }

    /* JADX INFO: renamed from: a */
    public final int getUnitCount(boolean z, boolean z2) {
        TeamUnitStats teamUnitStats = this.teamStatistics;
        int i = teamUnitStats.completedUnitCount;
        if (z) {
            i += teamUnitStats.incompleteUnitCount;
        }
        if (z2) {
            i += teamUnitStats.factoryQueueCount;
        }
        return i;
    }

    /* JADX INFO: renamed from: s */
    public final int getTotalUnitCountIncludingQueued() {
        return this.teamStatistics.completedUnitCount + this.teamStatistics.incompleteUnitCount + this.teamStatistics.factoryQueueCount;
    }

    public int getTeamUnitCountInt() {
        return this.teamStatistics.unitCount;
    }

    public int getTeamBuildingCountInt() {
        return this.teamStatistics.a;
    }

    /* JADX INFO: renamed from: a */
    public final int getUnitCountWithTag(AnimationTag animationTag, boolean z, boolean z2) {
        TeamUnitStats teamUnitStats = this.teamStatistics;
        if (teamUnitStats.totalUnitCount == 0) {
            return 0;
        }
        AnimationTagEntry animationTagEntryA = null;
        AnimationTagList animationTagList = teamUnitStats.p;
        AnimationTagEntry[] animationTagEntryArr = animationTagList.b;
        int i = 0;
        int i2 = animationTagList.c;
        while (true) {
            if (i >= i2) {
                break;
            }
            AnimationTagEntry animationTagEntry = animationTagEntryArr[i];
            if (animationTagEntry.a != animationTag) {
                i++;
            } else {
                animationTagEntryA = animationTagEntry;
                break;
            }
        }
        if (animationTagEntryA == null) {
            animationTagEntryA = teamUnitStats.a(animationTag);
            if (animationTagEntryA.e > 50) {
                animationTagList.a(animationTagEntryA);
            }
            animationTagEntryA.e = (short) (animationTagEntryA.e + 1);
        }
        int i3 = animationTagEntryA.b;
        if (z) {
            i3 += animationTagEntryA.c;
        }
        if (z2) {
            i3 += animationTagEntryA.d;
        }
        return i3;
    }

    /* JADX INFO: renamed from: t */
    public boolean hasTeamStatsCacheMismatch() {
        boolean z = false;
        TeamUnitStats teamUnitStatsE = e(false);
        if (this.teamStatistics.unitCount != teamUnitStatsE.unitCount) {
            GameEngine.logColored("unitCountExcludingBuildingsIncludingQueued: " + this.teamStatistics.unitCount + "!=" + teamUnitStatsE.unitCount + " (team:" + this.teamId + " fails: " + this.teamStatsMismatchCount + ")");
            this.teamStatsMismatchCount++;
            z = true;
        }
        if (this.teamStatistics.a != teamUnitStatsE.a) {
            GameEngine.logColored("unitsMax: " + this.teamStatistics.a + "!=" + teamUnitStatsE.a + " (team:" + this.teamId + " fails: " + this.teamStatsMismatchCount + ")");
            this.teamStatsMismatchCount++;
            z = true;
        }
        if (this.teamStatistics.creditIncomeRate != teamUnitStatsE.creditIncomeRate) {
            GameEngine.logColored("incomeRate: " + this.teamStatistics.creditIncomeRate + "!=" + teamUnitStatsE.creditIncomeRate + " (team:" + this.teamId + " fails: " + this.teamStatsMismatchCount + ")");
            this.teamStatsMismatchCount++;
            z = true;
        }
        if (this.teamStatistics.incompleteUnitCount != teamUnitStatsE.incompleteUnitCount) {
            GameEngine.logColored("incompleteUnitCountOfAllTypes: " + this.teamStatistics.incompleteUnitCount + "!=" + teamUnitStatsE.incompleteUnitCount + " (team:" + this.teamId + " fails: " + this.teamStatsMismatchCount + ")");
            this.teamStatsMismatchCount++;
            z = true;
        }
        if (this.teamStatistics.factoryQueueCount != teamUnitStatsE.factoryQueueCount) {
            GameEngine.logColored("queuedCountOfAllTypes: " + this.teamStatistics.factoryQueueCount + "!=" + teamUnitStatsE.factoryQueueCount + " (team:" + this.teamId + " fails: " + this.teamStatsMismatchCount + ")");
            this.teamStatsMismatchCount++;
            z = true;
        }
        if (this.teamStatistics.completedUnitCount != teamUnitStatsE.completedUnitCount) {
            GameEngine.logColored("unitCountOfAllTypesOnlyCompleted: " + this.teamStatistics.completedUnitCount + "!=" + teamUnitStatsE.completedUnitCount + " (team:" + this.teamId + " fails: " + this.teamStatsMismatchCount + ")");
            this.teamStatsMismatchCount++;
            z = true;
        }
        if (!this.teamStatistics.h.e(teamUnitStatsE.h)) {
            GameEngine.logColored("customIncomeRate: " + this.teamStatistics.h + "!=" + teamUnitStatsE.h + " (team:" + this.teamId + " fails: " + this.teamStatsMismatchCount + ")");
            GameEngine.logColored("currentCaches:" + this.teamStatistics.h.a(false, true, 30, true, true));
            GameEngine.logColored("targetUnitCache:" + teamUnitStatsE.h.a(false, true, 30, true, true));
            this.teamStatsMismatchCount++;
            z = true;
        }
        if (!this.teamStatistics.l.e(teamUnitStatsE.l)) {
            GameEngine.logColored("streamingRateNegative (team:" + this.teamId + " fails: " + this.teamStatsMismatchCount + ")");
            GameEngine.logColored("currentCaches:" + this.teamStatistics.l.a(false, true, 30, true, true));
            GameEngine.logColored("targetUnitCache:" + teamUnitStatsE.l.a(false, true, 30, true, true));
            this.teamStatsMismatchCount++;
            z = true;
        }
        if (!this.teamStatistics.k.e(teamUnitStatsE.k)) {
            GameEngine.logColored("streamingRatePositive (team:" + this.teamId + " fails: " + this.teamStatsMismatchCount + ")");
            GameEngine.logColored("currentCaches:" + this.teamStatistics.k.a(false, true, 30, true, true));
            GameEngine.logColored("targetUnitCache:" + teamUnitStatsE.k.a(false, true, 30, true, true));
            this.teamStatsMismatchCount++;
            z = true;
        }
        if (z) {
        }
        return z;
    }

    private TeamUnitStats e(boolean z) {
        GameEngine gameEngine = GameEngine.getInstance();
        TeamUnitStats teamUnitStats = new TeamUnitStats();
        teamUnitStats.a = gameEngine.currentUnitCap;
        BaseUnit[] baseUnitArrA = BaseUnit.bE.a();
        int size = BaseUnit.bE.size();
        for (int i = 0; i < size; i++) {
            BaseUnit baseUnit = baseUnitArrA[i];
            if (baseUnit.team == this && !baseUnit.isTransferUnavailable()) {
                teamUnitStats.a(baseUnit);
                if (z) {
                    baseUnit.isHidden = true;
                }
            }
        }
        if (teamUnitStats.a > gameEngine.maxUnitCap) {
            teamUnitStats.a = gameEngine.maxUnitCap;
        }
        return teamUnitStats;
    }

    public void d(boolean z) {
        if (!z && !this.isTeamReady) {
            return;
        }
        this.teamStatistics = e(true);
        this.isTeamReady = false;
        if (this.maxNonBuildingUnitCountIncludingQueued < this.teamStatistics.unitCount) {
            this.maxNonBuildingUnitCountIncludingQueued = this.teamStatistics.unitCount;
        }
        if (!this.isTeamControlledByAI && this.teamStatistics.hasAdvancedUnit) {
            this.isTeamControlledByAI = true;
        }
        if (!this.isTeamActive && getTotalUnitCountIncludingQueued() > 0) {
            this.isTeamActive = true;
        }
        onTeamActivated();
    }

    /* JADX INFO: renamed from: u */
    public int getEconomyScaledIncomeRate() {
        return (int) (this.teamStatistics.creditIncomeRate * getEconomyMultiplier());
    }

    /* JADX INFO: renamed from: v */
    public int getScaledIncomeRate() {
        return (int) ((getEconomyScaledIncomeRate() * getSpectatorEnergyFactor()) + 0.5f);
    }

    /* JADX INFO: renamed from: a */
    public int getResourceDrainRate(Resource resource) {
        return 0 - ((int) this.teamStatistics.l.a(resource));
    }

    public int b(Resource resource) {
        int iA;
        if (resource == Resource.D) {
            iA = this.teamStatistics.creditIncomeRate;
        } else {
            iA = (int) this.teamStatistics.h.a(resource);
        }
        int iA2 = iA + ((int) this.teamStatistics.k.a(resource));
        GameEngine.getInstance();
        boolean z = false;
        if (resource == Resource.D) {
            z = true;
        }
        if (z) {
            iA2 = (int) (iA2 * getEconomyMultiplier());
        }
        return iA2;
    }

    /* JADX INFO: renamed from: w */
    public int getNonBuildingUnitCountIncludingQueued() {
        return this.teamStatistics.unitCount;
    }

    /* JADX INFO: renamed from: x */
    public int getUnitCap() {
        return this.teamStatistics.a;
    }

    /* JADX INFO: renamed from: y */
    public String getPlayerListTeamSuffix() {
        int teamId = getTeamId();
        if (teamId == -99 || this.isTeamSpectator) {
            return VariableScope.nullOrMissingString;
        }
        if (teamId == -2 || teamId == -1) {
            return "(disconnected)";
        }
        return "(" + teamId + ")";
    }

    public String z() {
        int teamId = getTeamId();
        if (teamId == -99) {
            return "HOST";
        }
        if (this.isTeamSpectator) {
            return "-";
        }
        if (teamId == -1) {
            return "N/A";
        }
        if (teamId == -2) {
            return "-";
        }
        if (isHostTeam()) {
            return teamId + " (HOST)";
        }
        return VariableScope.nullOrMissingString + teamId;
    }

    /* JADX INFO: renamed from: A */
    public int getTeamId() {
        if (this.teamLastPingTime == -1) {
            return -2;
        }
        if (this.teamLastPingTime < System.currentTimeMillis() - 5000) {
            return -1;
        }
        return this.teamNetworkId;
    }

    /* JADX INFO: renamed from: B */
    public boolean isTeamDisconnected() {
        if (this.teamLastPingTime != -99 && this.teamLastPingTime != -1 && this.teamLastPingTime < System.currentTimeMillis() - 15000) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: P */
    public static void markTeamStatsDirtyFromMetadataChange() {
        if (GameEngine.getInstance().isNetworkGameActive()) {
            GameEngine.log("Skipping updateAllCachesFromChangedMetadata due to desync risk");
            return;
        }
        for (int i = 0; i < TEAM_NEUTRAL; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null) {
                playerTeam.isTeamReady = true;
            }
        }
    }

    /* JADX INFO: renamed from: C */
    public final int getTeamColorId() {
        if (this.isTeamLocked) {
            return this.teamPingTime;
        }
        GameEngine gameEngine = GameEngine.getInstance();
        if ((gameEngine.networkEngine.networkGameActive || gameEngine.replayEngine.i()) && !gameEngine.networkEngine.singleplayerServer) {
            if (this.teamAIDifficultyOverride != null && this.teamAIDifficultyOverride.intValue() != this.teamPingTime) {
                c("aiDifficultyOverride:  " + this.teamAIDifficultyOverride + "!=" + this.teamPingTime);
            }
            return this.teamPingTime;
        }
        if (this.teamAIDifficultyOverride != null) {
            return this.teamAIDifficultyOverride.intValue();
        }
        return GameEngine.getInstance().settingsEngine.aiDifficulty;
    }

    /* JADX INFO: renamed from: D */
    public final float getEconomyMultiplier() {
        GameEngine gameEngine = GameEngine.getInstance();
        if (gameEngine.isInGameOrLobby()) {
            return gameEngine.networkEngine.roomSettings.incomeMultiplier;
        }
        return 1.0f;
    }

    /* JADX INFO: renamed from: E */
    public final float getSpectatorEnergyFactor() {
        float f;
        if (!this.isTeamSpectator) {
            return 1.0f;
        }
        int teamColorId = getTeamColorId();
        if (teamColorId > 0) {
            f = 1.0f + (teamColorId * 0.4f);
        } else {
            f = 1.0f + (teamColorId * 0.3f);
        }
        if (teamColorId == 3) {
            f += 1.5f;
        }
        if (f < 0.1f) {
            f = 0.1f;
        }
        return f;
    }

    public final void b(float f) {
        if (!this.isTeamSpectator) {
            addCreditsWithEconomyMultiplier(f);
        } else {
            addCreditsWithEconomyMultiplier(getSpectatorEnergyFactor() * f);
        }
    }

    /* JADX INFO: renamed from: c */
    public final void addCreditsWithEconomyMultiplier(float f) {
        d(f * getEconomyMultiplier());
    }

    public final void d(float f) {
        this.credits += (double) f;
        if (this.credits > 9.99999999E8d) {
            this.credits = 9.99999999E8d;
        }
    }

    /* JADX INFO: renamed from: F */
    public static void resetTeamRegistry() {
        try {
            setMaxTeamId(10, true);
            for (int i = 0; i < teamColorArray.length; i++) {
                teamColorArray[i] = null;
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /* JADX INFO: renamed from: a */
    public static GameTeam findGameTeamBySharedControlId(String str) {
        if (str == null || str.equals(VariableScope.nullOrMissingString)) {
            GameEngine.logColored("findExistingPlayer: No clientId id");
            return null;
        }
        for (int i = 0; i < teamColorArray.length; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null && str.equals(playerTeam.teamSharedControlType)) {
                if (playerTeam instanceof GameTeam gameTeam) {
                    return gameTeam;
                }
                GameEngine.logColored("Player:" + i + " with matching clientId is not an instanceof player");
            }
        }
        return null;
    }

    public static GameTeam b(String str) {
        if (str == null || str.equals(VariableScope.nullOrMissingString)) {
            GameEngine.logColored("No id");
            return null;
        }
        for (int i = 0; i < teamColorArray.length; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null && str.equals(playerTeam.teamAIHint)) {
                if (playerTeam instanceof GameTeam gameTeam) {
                    return gameTeam;
                }
                GameEngine.logColored("Player:" + i + " with matching clientId is not an instanceof player");
            }
        }
        return null;
    }

    /* JADX INFO: renamed from: G */
    public static int getFirstFreePlayerTeamId() {
        for (int i = 0; i < TEAM_NEUTRAL; i++) {
            if (teamColorArray[i] == null) {
                return i;
            }
        }
        return -1;
    }

    /* JADX INFO: renamed from: H */
    public static int getFirstFreeTeamSlotId() {
        for (int i = TEAM_NEUTRAL; i < TEAM_ENEMIES; i++) {
            if (teamColorArray[i] == null) {
                return i;
            }
        }
        for (int i2 = TEAM_NEUTRAL - 1; i2 >= 0; i2--) {
            if (teamColorArray[i2] == null) {
                return i2;
            }
        }
        return -1;
    }

    /* JADX INFO: renamed from: I */
    public void removeFromTeamRegistry() {
        for (int i = 0; i < teamColorArray.length; i++) {
            if (teamColorArray[i] == this) {
                teamColorArray[i] = null;
            }
        }
    }

    public PlayerTeam() {
        this.teamId = -1;
        this.MODDER_CREDITS_WARNING = "Note to modifiers: Changing credits will not allow you to cheat in multiplayer games, but it will only break sync";
        this.credits = 4000.0d;
        this.energy = 0.0d;
        this.teamUnitCount = 0;
        this.teamCommandCenter = DummyNonUnitWithTeam.a(this);
        this.teamPrimaryUnit = DummyNonUnitWithTeam.a(this);
        this.isTeamDefeated = false;
        this.assignedTeamColorIndex = -1;
        this.surrenderVoteTimeMillis = -9999;
        this.teamVictoryCleanupStartTimeMillis = -9999;
        this.synchronizationLock = new Object();
        this.isTeamReady = true;
        this.teamStatistics = new TeamUnitStats();
        this.teamNetworkId = -1;
        this.teamLastPingTime = -1L;
        this.teamLastConnectionTime = -1L;
        this.teamPingCount = -1;
        this.teamSortIndex = 0;
        this.teamColorPaint = new GamePaint();
        this.teamTextPaint = new GamePaint();
        this.defeatCheckDelayTicks = -2;
        this.teamAnimationSet = AnimationTag.d;
        this.customResources = new StoredResources();
        this.resourceShortageTracker = new ResourceConditionChecker();
        this.displayedCreditsCacheTimeMillis = -9999L;
        this.isTeamSpectator = this instanceof AIController;
    }

    public PlayerTeam(int i) {
        this(i, true);
    }

    public PlayerTeam(int i, boolean z) {
        this();
        c(i, z);
    }

    /* JADX INFO: renamed from: f */
    public void setTeamId(int i) {
        c(i, true);
    }

    public void c(int i, boolean z) {
        if (this.teamId != i) {
            if (z) {
                removeFromTeamRegistry();
            }
            this.teamId = i;
            this.teamColorId = i;
            if (z && i != -3) {
                PlayerTeam playerTeam = teamColorArray[i];
                if (playerTeam != null) {
                    playerTeam.c("Being replaced");
                }
                teamColorArray[i] = this;
            }
            refreshTeamColorPaints();
        }
    }

    /* JADX INFO: renamed from: J */
    public void refreshTeamColorPaints() {
        int teamColorArgb = getTeamColorArgb();
        this.teamColorPaint.b(teamColorArgb);
        this.teamTextPaint.b(ArgbColor.a(ArgbColor.a(teamColorArgb), (int) (ArgbColor.b(teamColorArgb) * 0.5f), (int) (ArgbColor.c(teamColorArgb) * 0.5f), (int) (ArgbColor.d(teamColorArgb) * 0.5f)));
    }

    /* JADX INFO: renamed from: a */
    public boolean hasCredits(double d) {
        if (this.credits >= d || d == 0.0d) {
            return true;
        }
        return false;
    }

    /* JADX INFO: renamed from: g */
    public boolean hasCreditsIncludingAntiLagCredit(int i) {
        if (this.credits + this.energy >= i || i == 0) {
            return true;
        }
        return false;
    }

    public final boolean c(PlayerTeam playerTeam) {
        return (playerTeam == TEAM_ALL || this == TEAM_ALL || this.teamColorId == playerTeam.teamColorId) ? false : true;
    }

    public final boolean d(PlayerTeam playerTeam) {
        if (playerTeam == TEAM_ALL && this == TEAM_ALL) {
            return true;
        }
        return (playerTeam == TEAM_ALL || this == TEAM_ALL || this.teamColorId != playerTeam.teamColorId) ? false : true;
    }

    /* JADX INFO: renamed from: K */
    public int getTeamColorArgb() {
        return i(getTeamColorIndex());
    }

    /* JADX INFO: renamed from: L */
    public static void loadTeamColorSettings() {
        GameEngine gameEngine = GameEngine.getInstance();
        try {
            d(gameEngine.settingsEngine.teamColors);
        } catch (IllegalArgumentException e) {
            GameEngine.log("initColors: Failed to read setting: '" + gameEngine.settingsEngine.teamColors + "': " + e.getMessage(), (Throwable) e);
            d("#00ff00,#d02013,#0463f3,#ffff40,#00ffff,#d0f8f7,#000000,#ff00ea,#ff7f18,#9368c4");
        }
        try {
            e(gameEngine.settingsEngine.teamColorsNames);
        } catch (IllegalArgumentException e2) {
            GameEngine.log("initColors: Failed to read setting: '" + gameEngine.settingsEngine.teamColorsNames + "': " + e2.getMessage(), (Throwable) e2);
            e("GREEN,RED,BLUE,YELLOW,CYAN,WHITE,BLACK,PINK,ORANGE,PURPLE");
        }
    }

    private static void d(String str) {
        String[] strArrSplit = str.split(",");
        if (strArrSplit.length != 10) {
            throw new IllegalArgumentException("Expected 10 hex colors");
        }
        for (int i = 0; i < 10; i++) {
            teamColorIds[i] = ArgbColor.a(strArrSplit[i]);
        }
    }

    private static void e(String str) {
        String[] strArrSplit = str.split(",");
        if (strArrSplit.length != 10) {
            throw new IllegalArgumentException("Expected 10 team color names");
        }
        for (int i = 0; i < 10; i++) {
            teamColorNames[i] = strArrSplit[i];
        }
    }

    /* JADX INFO: renamed from: M */
    public int getTeamSlotColorArgb() {
        if (this.teamColorId == -3) {
            return i(-3);
        }
        return h(this.teamId);
    }

    public static int h(int i) {
        if (i >= TEAM_NEUTRAL) {
            return i(-3);
        }
        return i(i % 2);
    }

    public static int i(int i) {
        if (i >= 0 && i < 10) {
            return teamColorIds[i];
        }
        if (i == -3) {
            return ArgbColor.a(SlickToAndroidKeycodes.AndroidCodes.KEYCODE_PROG_YELLOW, 90, 90, 90);
        }
        return -7829368;
    }

    /* JADX INFO: renamed from: N */
    public String getTeamColorDisplayName() {
        if (this.teamId == -1 || this.teamId == -2) {
            return "GRAY";
        }
        return j(getTeamColorIndex());
    }

    public static String j(int i) {
        if (i >= 0 && i < 10) {
            return teamColorNames[i];
        }
        return "GRAY";
    }

    /* JADX INFO: renamed from: a */
    public static Texture[] getTeamColorTextures(Texture texture) {
        return getTeamColorTextures(texture, ColorMode.pureGreen, false);
    }

    /* JADX INFO: renamed from: a */
    public static Texture[] getTeamColorTextures(Texture texture, ColorMode colorMode, boolean z) {
        if (!z || texture.A()) {
            return b(texture, colorMode);
        }
        return a(texture, colorMode);
    }

    public static Texture[] a(Texture texture, ColorMode colorMode) {
        Texture[] textureArr = new Texture[10];
        if ((GameEngine.isNonAndroidVersion && !GameEngine.isPCOrIOSVersion) || colorMode == ColorMode.disabled || texture.A()) {
            for (int i = 0; i < textureArr.length; i++) {
                textureArr[i] = texture;
            }
            return textureArr;
        }
        Texture[] textureArrA = texture.a(colorMode);
        if (textureArrA != null) {
            return textureArrA;
        }
        for (int i2 = 0; i2 < textureArr.length; i2++) {
            int i3 = i(i2);
            if (i2 == 0) {
                textureArr[i2] = texture;
            } else {
                textureArr[i2] = new TeamColorTexture(texture, i3, colorMode, i2);
            }
        }
        texture.a(colorMode, textureArr);
        return textureArr;
    }

    public static Texture[] b(Texture texture, ColorMode colorMode) {
        Texture[] textureArr = new Texture[10];
        if ((GameEngine.isNonAndroidVersion && !GameEngine.isPCOrIOSVersion) || colorMode == ColorMode.disabled || texture.A()) {
            for (int i = 0; i < textureArr.length; i++) {
                textureArr[i] = texture;
            }
            return textureArr;
        }
        Texture[] textureArrA = texture.a(colorMode);
        if (textureArrA != null) {
            return textureArrA;
        }
        PerformanceProfiler performanceProfiler = GameEngine.getInstance().performanceProfiler;
        performanceProfiler.a(ProfilerSection.init_unitcolour);
        int[] teamColors = new int[10];
        int[] teamIndexes = new int[10];
        for (int i = 0; i < teamColors.length; i++) {
            teamColors[i] = i(i);
            teamIndexes[i] = i;
        }
        texture.j();
        int[] sourcePixels = texture.getArgbPixelsCopy();
        for (int i = 1; i < textureArr.length; i++) {
            textureArr[i] = texture.a(texture.m(), texture.l(), false);
            textureArr[i].a("color(" + i + "):" + texture.a());
        }
        if (sourcePixels != null) {
            for (int i = 1; i < textureArr.length; i++) {
                int[] coloredPixels = new int[sourcePixels.length];
                int teamColor = teamColors[i];
                for (int pixelIndex = 0; pixelIndex < sourcePixels.length; pixelIndex++) {
                    int sourceColor = sourcePixels[pixelIndex];
                    if (colorMode == ColorMode.hueAdd) {
                        coloredPixels[pixelIndex] = TeamColoring.hueAdd(sourceColor, teamColor);
                    } else if (colorMode == ColorMode.hueShift) {
                        coloredPixels[pixelIndex] = TeamColoring.hueShift(sourceColor, teamColor);
                    } else {
                        coloredPixels[pixelIndex] = TeamColoring.pureGreen(sourceColor, teamColor);
                    }
                }
                textureArr[i].setCommittedArgbPixels(coloredPixels);
            }
        } else {
            if (colorMode == ColorMode.hueAdd) {
                b(texture, textureArr, teamColors);
            } else if (colorMode == ColorMode.hueShift) {
                a(texture, textureArr, teamColors, teamIndexes);
            } else {
                a(texture, textureArr, teamColors);
            }
        }
        for (Texture teamTexture : textureArr) {
            if (teamTexture != null) {
                teamTexture.p();
                teamTexture.s();
            }
        }
        texture.r();
        textureArr[0] = texture;
        performanceProfiler.b(ProfilerSection.init_unitcolour);
        texture.a(colorMode, textureArr);
        return textureArr;
    }

    public static void a(Texture texture, Texture[] textureArr, int[] teamColors) {
        int width = texture.m();
        int height = texture.l();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int color = texture.a(x, y);
                for (int i = 0; i < textureArr.length; i++) {
                    if (textureArr[i] != null) {
                        textureArr[i].a(x, y, TeamColoring.pureGreen(color, teamColors[i]));
                    }
                }
            }
        }
    }

    public static void a(Texture texture, Texture[] textureArr, int[] teamColors, int[] teamIndexes) {
        int width = texture.m();
        int height = texture.l();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int color = texture.a(x, y);
                for (int i = 0; i < textureArr.length; i++) {
                    if (textureArr[i] != null) {
                        textureArr[i].a(x, y, TeamColoring.hueShift(color, teamColors[i]));
                    }
                }
            }
        }
    }

    public static void b(Texture texture, Texture[] textureArr, int[] teamColors) {
        int width = texture.m();
        int height = texture.l();
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                int color = texture.a(x, y);
                for (int i = 0; i < textureArr.length; i++) {
                    if (textureArr[i] != null) {
                        textureArr[i].a(x, y, TeamColoring.hueAdd(color, teamColors[i]));
                    }
                }
            }
        }
    }

    public static PlayerTeam k(int i) {
        if (i == -1) {
            return TEAM_ALL;
        }
        if (i == -2) {
            return TEAM_UNKNOWN;
        }
        if (i >= TEAM_ENEMIES) {
            GameEngine.logWarningAndStack("team index too high: " + i);
            return null;
        }
        if (i < 0) {
            GameEngine.logWarningAndStack("team index too low: " + i);
            return null;
        }
        return teamColorArray[i];
    }

    public void e(float f) {
        GameEngine gameEngine = GameEngine.getInstance();
        if (gameEngine.missionEngine != null && gameEngine.missionEngine.linkedWorldState != null) return;
        if (this.defeatCheckDelayTicks > 0) {
            this.defeatCheckDelayTicks--;
            return;
        }
        if (this.defeatCheckDelayTicks == -2) {
            this.defeatCheckDelayTicks = this.teamId;
        } else {
            this.defeatCheckDelayTicks = 10;
        }
        if (!this.isTeamWipedOut && !gameEngine.replayEngine.j()) {
            boolean z = false;
            boolean z2 = false;
            boolean z3 = false;
            boolean z4 = gameEngine.networkEngine.roomSettings.sharedControl;
            boolean z5 = false;
            BaseUnit[] baseUnitArrA = BaseUnit.bE.a();
            int size = BaseUnit.bE.size();
            for (int i = 0; i < size; i++) {
                BaseUnit baseUnit = baseUnitArrA[i];
                if (baseUnit.team == this) {
                    if (!baseUnit.isExcludedFromDefeatCheck()) {
                        z = true;
                        if (!this.isTeamDefeatedTech && (baseUnit.bJ() || baseUnit.canMove())) {
                            z2 = true;
                            break;
                        }
                    } else {
                        z5 = true;
                    }
                } else if (z4 && baseUnit.team != null && baseUnit.team.d(this) && !baseUnit.isExcludedFromDefeatCheck()) {
                    z3 = true;
                }
            }
            if (!z && !z3) {
                boolean z6 = false;
                if (z5 && gameEngine.currentTick < 100 && gameEngine.isGameStarted) {
                    z6 = true;
                }
                this.isTeamWipedOut = true;
                resetFogOfWar();
                for (BaseUnit baseUnit2 : BaseUnit.bE) {
                    if (baseUnit2.team == this && !baseUnit2.u()) {
                        if (z6 && !baseUnit2.isDead && baseUnit2.isExcludedFromDefeatCheck()) {
                            UnitType unitTypeR = baseUnit2.r();
                            String str = baseUnit2.getUnitShortName() + " Warning: This unit got ignored in defeated check and now being removed";
                            if ((unitTypeR instanceof CustomUnitConfig customUnitConfig) && (customUnitConfig).canNotBeDirectlyAttacked) {
                                str = str + " (Likely due to canNotBeDirectlyAttacked:true)";
                            }
                            NetworkEngine.a((String) null, str);
                        }
                        baseUnit2.markForDeath();
                    }
                }
                gameEngine.networkEngine.i(this);
            }
            if (!z2 && !this.isTeamDefeatedTech && !this.isTeamWipedOut) {
                this.isTeamDefeatedTech = true;
                gameEngine.networkEngine.h(this);
            }
        }
    }

    /* JADX INFO: renamed from: a */
    public void onUnitBuilt(OrderableUnit orderableUnit) {
    }

    public static void b(OrderableUnit orderableUnit) {
        for (int i = 0; i < TEAM_NEUTRAL; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null) {
                playerTeam.onUnitBuilt(orderableUnit);
            }
        }
    }

    public static void a(BaseUnit baseUnit) {
        if (baseUnit.pendingPortalTransfer != null) return;
        if (baseUnit.team != null && baseUnit.isHidden && baseUnit.isHighlighted) {
            PlayerTeam playerTeam = baseUnit.team;
            baseUnit.isHidden = false;
            playerTeam.teamStatistics.b(baseUnit);
            baseUnit.restoreBorrowedResources();
        }
    }

    public static void b(BaseUnit baseUnit) {
        a(baseUnit);
    }

    public static void c(BaseUnit baseUnit) {
        if (baseUnit.isTransferUnavailable()) return;
        if (baseUnit.team != null && !baseUnit.isHidden && baseUnit.isHighlighted && !baseUnit.isDead) {
            baseUnit.isHidden = true;
            PlayerTeam playerTeam = baseUnit.team;
            playerTeam.teamStatistics.a(baseUnit);
            baseUnit.applyBorrowedResources();
            if (!playerTeam.isTeamControlledByAI && playerTeam.teamStatistics.hasAdvancedUnit) {
                playerTeam.isTeamControlledByAI = true;
            }
            if (!playerTeam.isTeamActive) {
                playerTeam.isTeamActive = true;
            }
            playerTeam.onTeamActivated();
        }
    }

    /* JADX INFO: renamed from: O */
    public static void markAllTeamsReady() {
        TEAM_ALL.isTeamReady = true;
        TEAM_UNKNOWN.isTeamReady = true;
        Iterator it = getTeams().iterator();
        while (it.hasNext()) {
            ((PlayerTeam) it.next()).isTeamReady = true;
        }
    }

    /* JADX INFO: renamed from: a */
    public void updateTeam(float f) {
        this.resourceShortageTrackerTimer += f;
        if (this.resourceShortageTrackerTimer > 90.0f) {
            this.resourceShortageTrackerTimer = 0.0f;
            this.resourceShortageTracker.a();
        }
        this.teamUnitCount++;
        if (this.teamUnitCount > 1000 && this.energy != 0.0d) {
            GameEngine.log("Warning: anti-lag credits is still: " + this.energy + " (force clearing)");
            this.energy = 0.0d;
        }
    }

    /* JADX INFO: renamed from: f */
    // RWX 每队单位快照：bE 结构或队伍归属变化后，首次访问时重建；
    // 「只扫本队」的 AI 循环走快照，O(全场) 降 O(本队)。
    // 不变式：rwxSnap[0 .. rwxSnapSize) 一定非空，且都属于本队。
    // 数组与 size 只发给「本轮登记为持有者」的同一个队伍对象（见 rwxTeamOwners）。
    public BaseUnit[] rwxSnap = new BaseUnit[0];
    public int rwxSnapSize;
    private static int rwxStructureStamp = 1;
    private static int rwxSnapBuilt = 0;
    private static int rwxSnapTick = -1;
    private static int[] rwxTeamCursors = new int[64];
    public static long RWX_SNAP_BUILDS = 0;
    public static long RWX_SNAP_UNITS = 0;
    private static int[] rwxTeamCounts = new int[64];
    // RWX：本轮真正「持有这些单位」的队伍对象，按 teamId 索引，一律以 unit.team 为准。
    // 之前数组按 unit.team 填、size 却按 teamColorArray 发布（k(t3)）。换图重进 / 队伍被
    // "Being replaced" 时 teamColorArray[t] 可能指向另一个 teamId 的队伍，于是把 A 队的
    // 单位数写成了 B 队的 rwxSnapSize，B 队尾部槽位还是 new BaseUnit[n] 的 null，
    // 读到就抛 NullPointerException: Cannot read field "team" because "baseUnit" is null。
    private static PlayerTeam[] rwxTeamOwners = new PlayerTeam[64];
    // 上一轮发布过 size 的队伍；重建前统一清零，避免「这轮没单位却留着旧 size」
    private static PlayerTeam[] rwxSnapPublished = new PlayerTeam[64];
    private static int rwxSnapPublishedN = 0;
    /** 快照尾部出现空槽而被截断的次数（正常应恒为 0，>0 说明还有别的写入路径）。 */
    public static long RWX_SNAP_CLAMPS = 0;

    // RWX 2026-12-22 加速：快照重建时顺带建「本队 unitType → 存活数量」表，
    // 让 AIController.applyAIBuilder 统计建筑数量从「扫整份本队快照 O(n)」降到 O(1)。
    // 与 rwxSnap 同一份数据、同一次重建（rwxEnsureSnapshots 内填充），因此行为严格等价：
    // 原循环统计的是 team==this 且 unitType==目标 的单位数，快照里 unit 已保证 team==this。
    // 开关 RWX_AI_TYPECOUNT=0 关闭，回退到原扫描路径，便于 A/B 对照。
    public static final boolean RWX_AI_TYPECOUNT = !"0".equals(
            io.github.rwx.probe.RwxFlags.resolve("RWX_AI_TYPECOUNT", "RWX_AI_TYPECOUNT", "rwx.aiTypeCount", "1"));
    private final java.util.HashMap rwxTypeCount = new java.util.HashMap();
    // 与快照同批的「工厂队列单位」桶：applyAIBuilder 非建筑分支原本为查 h(unitType)
    // 扫整份本队快照（500+ 单位），实际队列只在少数工厂上。桶把这条路径降到 O(工厂数)。
    private final java.util.ArrayList rwxFactories = new java.util.ArrayList();
    public static long RWX_TYPECOUNT_BUILDS = 0;
    /** RWX：构建时等价自检开关（-Draw.aiTypeCountVerify=1），默认关。 */
    public static final boolean RWX_AI_TYPECOUNT_VERIFY =
            io.github.rwx.probe.RwxFlags.isOn("RWX_AI_TYPECOUNT_VERIFY", "rwx.aiTypeCountVerify");
    public static int RWX_TC_MISMATCH = 0;

    /** 单位增删/换队后调用（逻辑线程） */
    public static void rwxStructureChanged() {
        rwxStructureStamp++;
    }

    public static void rwxEnsureSnapshots() {
        if (rwxSnapBuilt == rwxStructureStamp) {
            return;
        }
        // RWX：重建限频——同一 tick 内单位疯狂死亡会反复标脏，
        // 每 tick 只重建一次；本 tick 后段新增的单位晚一拍可见（AI 语义可接受）
        int tick = com.corrodinggames.rts.gameFramework.GameEngine.getInstance().currentTick;
        if (rwxSnapTick == tick) {
            return;
        }
        rwxSnapTick = tick;
        rwxSnapBuilt = rwxStructureStamp;
        RWX_SNAP_BUILDS++;
        BaseUnit[] baseUnitArrA = BaseUnit.bE.a();
        int size = BaseUnit.bE.size();
        RWX_SNAP_UNITS += size;
        if (rwxTeamCounts.length < TEAM_ENEMIES) {
            rwxTeamCounts = new int[TEAM_ENEMIES];
            rwxTeamCursors = new int[TEAM_ENEMIES];
        }
        if (rwxTeamOwners.length < TEAM_ENEMIES) {
            rwxTeamOwners = new PlayerTeam[TEAM_ENEMIES];
            rwxSnapPublished = new PlayerTeam[TEAM_ENEMIES];
            rwxSnapPublishedN = 0;
        }
        // 三趟：pass1 计数 + 登记持有者（O(size)），pass2 游标写入（O(size)），pass3 发布 size
        java.util.Arrays.fill(rwxTeamCounts, 0, TEAM_ENEMIES, 0);
        java.util.Arrays.fill(rwxTeamOwners, 0, TEAM_ENEMIES, null);
        for (int i2 = 0; i2 < size; i2++) {
            BaseUnit rwxU = baseUnitArrA[i2];
            if (rwxU == null) {
                continue;
            }
            PlayerTeam playerTeam = rwxU.team;
            if (playerTeam != null && playerTeam.teamId >= 0 && playerTeam.teamId < TEAM_ENEMIES) {
                // RWX：登记的是「单位自己的 team 引用」，不是 teamColorArray[t]。
                // 同一个 teamId 出现两个对象（替换中）时，后出现的持有者生效，size 只发给它。
                rwxTeamOwners[playerTeam.teamId] = playerTeam;
                rwxTeamCounts[playerTeam.teamId]++;
            }
        }
        // 上一轮发布过 size 的队伍先清零：这轮没单位的队伍不能留着旧 size（否则读到上局残留）
        for (int p = 0; p < rwxSnapPublishedN; p++) {
            PlayerTeam prev = rwxSnapPublished[p];
            if (prev != null) {
                prev.rwxSnapSize = 0;
            }
        }
        rwxSnapPublishedN = 0;
        // RWX 2026-12-22：本轮要发布的队伍先清空类型计数表（与快照同批，只清当前持有者）
        if (RWX_AI_TYPECOUNT) {
            for (int t = 0; t < TEAM_ENEMIES; t++) {
                PlayerTeam owner = rwxTeamOwners[t];
                if (owner != null) {
                    owner.rwxTypeCount.clear();
                    owner.rwxFactories.clear();
                }
            }
        }
        for (int t = 0; t < TEAM_ENEMIES; t++) {
            rwxTeamCursors[t] = 0;
            PlayerTeam owner = rwxTeamOwners[t];
            if (owner == null) {
                continue;
            }
            int count = rwxTeamCounts[t];
            if (owner.rwxSnap.length < count) {
                // RWX：容量不够才换更大的数组；够用时就地重写前 count 个槽位
                owner.rwxSnap = new BaseUnit[count];
            }
            if (rwxSnapPublishedN < rwxSnapPublished.length) {
                rwxSnapPublished[rwxSnapPublishedN++] = owner;
            }
        }
        for (int i3 = 0; i3 < size; i3++) {
            BaseUnit baseUnit = baseUnitArrA[i3];
            if (baseUnit == null) {
                continue;
            }
            PlayerTeam playerTeam3 = baseUnit.team;
            if (playerTeam3 == null || playerTeam3.teamId < 0 || playerTeam3.teamId >= TEAM_ENEMIES) {
                continue;
            }
            int t2 = playerTeam3.teamId;
            // RWX：只写「本轮登记为持有者」的那个对象，保证数组与 size 落在同一对象上
            if (rwxTeamOwners[t2] != playerTeam3) {
                continue;
            }
            playerTeam3.rwxSnap[rwxTeamCursors[t2]] = baseUnit;
            rwxTeamCursors[t2]++;
            // RWX 2026-12-22：与快照同批填充类型计数（只看写入快照的单位，口径严格一致）
            if (RWX_AI_TYPECOUNT) {
                Integer rwxC = (Integer) playerTeam3.rwxTypeCount.get(baseUnit.unitType);
                playerTeam3.rwxTypeCount.put(baseUnit.unitType, rwxC == null ? 1 : rwxC.intValue() + 1);
                if (baseUnit instanceof com.corrodinggames.rts.game.units.buildings.FactoryQueueInterface) {
                    playerTeam3.rwxFactories.add(baseUnit);
                }
            }
        }
        if (RWX_AI_TYPECOUNT) {
            RWX_TYPECOUNT_BUILDS++;
        }
        // pass3：发布 size。写的是 owner（= unit.team），不是 teamColorArray，杜绝错位。
        // 另外把「首个空槽」当真正的结束位置，任何异常路径都不会让读方越过有效数据。
        for (int t3 = 0; t3 < TEAM_ENEMIES; t3++) {
            PlayerTeam owner = rwxTeamOwners[t3];
            if (owner == null) {
                continue;
            }
            int n = rwxTeamCursors[t3];
            BaseUnit[] arr = owner.rwxSnap;
            if (n > arr.length) {
                n = arr.length;
            }
            for (int k = 0; k < n; k++) {
                if (arr[k] == null) {
                    n = k;
                    if (RWX_SNAP_CLAMPS < 8) {
                        com.corrodinggames.rts.gameFramework.GameEngine.log("RWX_SNAP_CLAMP team=" + owner.teamId
                                + " cursor=" + rwxTeamCursors[t3] + " firstNull=" + k);
                    }
                    RWX_SNAP_CLAMPS++;
                    break;
                }
            }
            owner.rwxSnapSize = n;
        }
        // RWX 2026-12-22：构建时等价自检（仅 RWX_AI_TYPECOUNT_VERIFY=1，主线程单次构建末尾）。
        // 逐队重扫快照核对类型计数表，验证「表 == 原扫描」；默认关闭，零开销。
        if (RWX_AI_TYPECOUNT && RWX_AI_TYPECOUNT_VERIFY) {
            for (int t = 0; t < TEAM_ENEMIES; t++) {
                PlayerTeam owner = rwxTeamOwners[t];
                if (owner == null) {
                    continue;
                }
                java.util.HashMap chk = new java.util.HashMap();
                for (int k = 0; k < owner.rwxSnapSize; k++) {
                    BaseUnit u = owner.rwxSnap[k];
                    if (u == null) {
                        continue;
                    }
                    Integer c = (Integer) chk.get(u.unitType);
                    chk.put(u.unitType, c == null ? 1 : c.intValue() + 1);
                }
                for (Object e : chk.entrySet()) {
                    java.util.Map.Entry en = (java.util.Map.Entry) e;
                    Integer tbl = (Integer) owner.rwxTypeCount.get(en.getKey());
                    if (tbl == null || tbl.intValue() != ((Integer) en.getValue()).intValue()) {
                        if (RWX_TC_MISMATCH < 20) {
                            RWX_TC_MISMATCH++;
                            com.corrodinggames.rts.gameFramework.GameEngine.log("RWX_TC_MISMATCH team=" + t
                                    + " type=" + ((UnitType) en.getKey()).getUnitTypeDescriptionShort()
                                    + " table=" + tbl + " scan=" + en.getValue());
                        }
                    }
                }
            }
        }
    }

    /** 取本队快照数组；须与 rwxSnapSize 配对使用 */
    public BaseUnit[] rwxTeamUnits() {
        rwxEnsureSnapshots();
        return this.rwxSnap;
    }

    /**
     * RWX 2026-12-22：本队某兵种在快照里的存活数。等价于
     * {@code for (u in rwxTeamUnits()) if (u.team==this && u.unitType==t) count++}
     * 但为 O(1)。计数表与快照在同一次 rwxEnsureSnapshots 里构建，调用前先刷新以保证同批。
     * 关闭 RWX_AI_TYPECOUNT 时返回 -1，调用方回退到原扫描路径。
     */
    public int rwxTypeCountOf(UnitType unitType) {
        if (!RWX_AI_TYPECOUNT) {
            return -1;
        }
        rwxEnsureSnapshots();
        Integer n = (Integer) this.rwxTypeCount.get(unitType);
        return n == null ? 0 : n.intValue();
    }

    /** RWX 2026-12-22：本队工厂队列单位桶（与快照同批）。用于 O(工厂数) 查队列，替代全队扫描。 */
    public java.util.ArrayList rwxFactoryBucket() {
        rwxEnsureSnapshots();
        return this.rwxFactories;
    }

    public static void updateAllTeams(float f) {
        int surrenderVoteCount;
        GameEngine gameEngine = GameEngine.getInstance();
        TEAM_ALL.updateTeam(f);
        TEAM_UNKNOWN.updateTeam(f);
        // RWX：AI 每队决策并行 + 命令缓冲。网络局走原串行路径，避免命令时序变化。
        boolean rwxParallelAi = io.github.rwx.ai.RwxAiParallel.USE
                && !gameEngine.networkEngine.networkGameActive;
        if (rwxParallelAi) {
            rwxEnsureSnapshots();
            ArrayList<PlayerTeam> rwxAiTeams = new ArrayList<PlayerTeam>();
            for (int i = 0; i < TEAM_NEUTRAL; i++) {
                PlayerTeam rwxTeam = teamColorArray[i];
                if (rwxTeam instanceof AIController) {
                    rwxAiTeams.add(rwxTeam);
                } else if (rwxTeam != null) {
                    long rwxTS = io.github.rwx.probe.RwxPerf.now();
                    rwxTeam.updateTeam(f);
                    io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.TEAM_AI, rwxTS);
                }
            }
            io.github.rwx.ai.RwxAiParallel.runAndMerge(rwxAiTeams, f);
        }
        for (int i = 0; i < TEAM_NEUTRAL; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null) {
                if (!rwxParallelAi) {
                    long rwxTA = io.github.rwx.probe.RwxPerf.now();
                    playerTeam.updateTeam(f);
                    io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.TEAM_AI, rwxTA);
                }
                long rwxTD = io.github.rwx.probe.RwxPerf.now();
                playerTeam.e(f);
                io.github.rwx.probe.RwxPerf.mark(io.github.rwx.probe.RwxPerf.TEAM_DEFECT, rwxTD);
                if (!playerTeam.teamSurrenderTriggered && (surrenderVoteCount = getSurrenderVoteCount(playerTeam.teamColorId)) > 0) {
                    if (surrenderVoteCount >= getSurrenderEligibleCount(playerTeam.teamColorId)) {
                        d(playerTeam.teamColorId);
                        clearSurrenderVotes();
                    } else {
                        pruneExpiredSurrenderVotes(playerTeam.teamColorId);
                    }
                }
                if (playerTeam.isTeamVictory && (gameEngine.missionEngine == null || gameEngine.missionEngine.linkedWorldState == null)) {
                    if (playerTeam.teamVictoryCleanupStartTimeMillis < 0) {
                        playerTeam.teamVictoryCleanupStartTimeMillis = gameEngine.gameTimeMillis;
                    }
                    if (!playerTeam.isTeamWipedOut) {
                        int i2 = 0;
                        for (BaseUnit baseUnit : BaseUnit.bE) {
                            if (baseUnit.team == playerTeam && !baseUnit.u()) {
                                boolean z = false;
                                int i3 = 1;
                                if (GameViewUtils.a(playerTeam.teamVictoryCleanupStartTimeMillis, 10000)) {
                                    z = true;
                                    i3 = 50;
                                } else if (GameViewUtils.a(playerTeam.teamVictoryCleanupStartTimeMillis, 6000)) {
                                    z = Utility.getDeterministicRandomInt(baseUnit, 0, 100) > 90;
                                    i3 = 20;
                                } else if (GameViewUtils.a(playerTeam.teamVictoryCleanupStartTimeMillis, 2000)) {
                                    z = Utility.getDeterministicRandomInt(baseUnit, 0, 100) > 98;
                                    i3 = 2;
                                }
                                if (baseUnit instanceof CommandCenter) {
                                    z = true;
                                }
                                if (z) {
                                    baseUnit.currentHealth = -1.0f;
                                    i2++;
                                    if (i2 > i3) {
                                        break;
                                    }
                                } else {
                                    continue;
                                }
                            }
                        }
                    }
                }
            }
        }
        if (gameEngine.isSinglePlayerGame() && gameEngine.settingsEngine.aiDifficulty != cachedAiDifficultyForTeamNames) {
            gameEngine.networkEngine.updateAiTeamNames();
            cachedAiDifficultyForTeamNames = gameEngine.settingsEngine.aiDifficulty;
        }
    }

    public static void g(float f) {
        refreshTeamInstances();
        for (PlayerTeam playerTeam : getTeamInstances()) {
            playerTeam.d(false);
        }
    }

    /* JADX INFO: renamed from: Q */
    public static void markRemainingTeamsVictorious() {
        TEAM_ALL.d(false);
        for (int i = 0; i < TEAM_NEUTRAL; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null && !playerTeam.isSpectatorTeamColor() && !playerTeam.isTeamWipedOut && !playerTeam.isTeamDefeatedTech && !playerTeam.isTeamVictory) {
                GameEngine.getInstance().networkEngine.g(playerTeam);
            }
        }
    }

    public static void h(float f) {
        for (int i = 0; i < TEAM_NEUTRAL; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null && (playerTeam instanceof AIController)) {
                ((AIController) playerTeam).renderDebugOverlay(f);
            }
        }
    }

    /* JADX INFO: renamed from: R */
    public int getTeamColorIndex() {
        if (this.assignedTeamColorIndex == -1) {
            return getDefaultTeamColorIndex();
        }
        return this.assignedTeamColorIndex;
    }

    /* JADX INFO: renamed from: S */
    public int getDefaultTeamColorIndex() {
        PlayerTeam playerTeam;
        if (this.teamId == -1 || this.teamId == -2) {
            return 5;
        }
        int i = this.teamId;
        if (i >= 10) {
            i %= 10;
        }
        if (TEAM_NEUTRAL > 10 && (playerTeam = GameEngine.getInstance().networkEngine.localPlayerTeam) != null && playerTeam != this && playerTeam.getTeamColorIndex() == i) {
            if (i != 5) {
                i = 5;
            } else {
                i = 4;
            }
        }
        return i;
    }

    /* JADX INFO: renamed from: T */
    public void onTeamActivated() {
    }

    public void a(AnimationSet animationSet) {
        this.teamAnimationSet = animationSet;
    }

    /* JADX INFO: renamed from: U */
    public AnimationSet getTeamAnimationSet() {
        return this.teamAnimationSet;
    }

    public void b(AnimationSet animationSet) {
        AnimationSet teamAnimationSet = getTeamAnimationSet();
        if (teamAnimationSet == null || teamAnimationSet.b() == 0) {
            a(animationSet);
        } else {
            if (AnimationTag.b(teamAnimationSet, animationSet)) {
                return;
            }
            CustomUnitAnimationTags customUnitAnimationTags = new CustomUnitAnimationTags(teamAnimationSet);
            if (customUnitAnimationTags.a(animationSet)) {
                a(customUnitAnimationTags.a());
            }
        }
    }

    public void c(AnimationSet animationSet) {
        AnimationSet teamAnimationSet = getTeamAnimationSet();
        if (teamAnimationSet == null || teamAnimationSet.b() == 0 || !AnimationTag.a(animationSet, teamAnimationSet)) {
            return;
        }
        CustomUnitAnimationTags customUnitAnimationTags = new CustomUnitAnimationTags(teamAnimationSet);
        if (customUnitAnimationTags.b(animationSet)) {
            a(customUnitAnimationTags.a());
        }
    }

    /* JADX INFO: renamed from: V */
    public StoredResources getCustomResources() {
        return this.customResources;
    }

    public double c(Resource resource) {
        return this.customResources.a(resource);
    }

    public boolean a(TeamRelation teamRelation, PlayerTeam playerTeam) {
        if (teamRelation == TeamRelation.own) {
            return playerTeam == this;
        }
        if (teamRelation == TeamRelation.any) {
            return true;
        }
        if (teamRelation == TeamRelation.ally) {
            return d(playerTeam);
        }
        if (teamRelation == TeamRelation.allyNotOwn) {
            return playerTeam != this && d(playerTeam);
        }
        if (teamRelation == TeamRelation.enemy) {
            return c(playerTeam);
        }
        if (teamRelation == TeamRelation.neutral) {
            return playerTeam == TEAM_ALL;
        }
        if (teamRelation == TeamRelation.notOwn) {
            return playerTeam != this;
        }
        throw new RuntimeException("Unsupported type: " + teamRelation);
    }

    /* JADX INFO: renamed from: d */
    public void onUnitRemoved(BaseUnit baseUnit) {
    }

    /* JADX INFO: renamed from: W */
    public void debugLogUnitCountsByType() {
        GameEngine.log("debugUnitCountByType for team:" + this.teamId);
        FastArrayList<UnitTypeCount> fastArrayList = new FastArrayList();
        BaseUnit[] baseUnitArrA = BaseUnit.bE.a();
        int size = BaseUnit.bE.size();
        for (int i = 0; i < size; i++) {
            BaseUnit baseUnit = baseUnitArrA[i];
            if (baseUnit.team == this && !baseUnit.isDead) {
                UnitType unitType = baseUnit.unitType;
                boolean z = false;
                Iterator it = fastArrayList.iterator();
                while (true) {
                    if (!it.hasNext()) {
                        break;
                    }
                    UnitTypeCount unitTypeCount = (UnitTypeCount) it.next();
                    if (unitTypeCount.unitType == unitType) {
                        unitTypeCount.count++;
                        z = true;
                        break;
                    }
                }
                if (!z) {
                    UnitTypeCount unitTypeCount2 = new UnitTypeCount();
                    unitTypeCount2.unitType = unitType;
                    unitTypeCount2.count = 1;
                    fastArrayList.add(unitTypeCount2);
                }
            }
        }
        GameEngine.log("--- Units ---");
        int i2 = 0;
        for (UnitTypeCount unitTypeCount3 : fastArrayList) {
            if (!unitTypeCount3.unitType.k()) {
                GameEngine.log(unitTypeCount3.unitType.getUnitTypeDescriptionShort() + " - count:" + unitTypeCount3.count);
                i2 += unitTypeCount3.count;
            }
        }
        GameEngine.log("total:" + i2);
        GameEngine.log("--- Buildings/Ignored in count ---");
        int i3 = 0;
        for (UnitTypeCount unitTypeCount4 : fastArrayList) {
            if (unitTypeCount4.unitType.k()) {
                GameEngine.log(unitTypeCount4.unitType.getUnitTypeDescriptionShort() + " - count:" + unitTypeCount4.count);
                i3 += unitTypeCount4.count;
            }
        }
        GameEngine.log("total:" + i3);
    }

    public void c(String str) {
        GameEngine.log("Team(id: " + this.teamId + ", name:" + this.teamName + "):" + str);
    }

    public int b(AnimationTag animationTag, boolean z, boolean z2) {
        int iCanAffordResource = 0;
        if (this == TEAM_ALL) {
            return 0;
        }
        PlayerTeam[] playerTeamArr = teamColorArray;
        int i = TEAM_NEUTRAL;
        for (int i2 = 0; i2 < i; i2++) {
            PlayerTeam playerTeam = playerTeamArr[i2];
            if (playerTeam != null && this != playerTeam && this.teamColorId != playerTeam.teamColorId) {
                if (animationTag == null) {
                    iCanAffordResource += playerTeam.getUnitCount(z, z2);
                } else {
                    iCanAffordResource += playerTeam.getUnitCountWithTag(animationTag, z, z2);
                }
            }
        }
        return iCanAffordResource;
    }

    public int c(AnimationTag animationTag, boolean z, boolean z2) {
        int iCanAffordResource = 0;
        PlayerTeam[] playerTeamArr = teamColorArray;
        int i = TEAM_NEUTRAL;
        for (int i2 = 0; i2 < i; i2++) {
            PlayerTeam playerTeam = playerTeamArr[i2];
            if (playerTeam != null && this != playerTeam && d(playerTeam)) {
                if (animationTag == null) {
                    iCanAffordResource += playerTeam.getUnitCount(z, z2);
                } else {
                    iCanAffordResource += playerTeam.getUnitCountWithTag(animationTag, z, z2);
                }
            }
        }
        return iCanAffordResource;
    }

    /* JADX INFO: renamed from: X */
    public static void syncAllTeamUnitCaps() {
        GameEngine gameEngine = GameEngine.getInstance();
        TEAM_ALL.teamStatistics.a = gameEngine.currentUnitCap;
        TEAM_UNKNOWN.teamStatistics.a = gameEngine.currentUnitCap;
        for (int i = 0; i < TEAM_NEUTRAL; i++) {
            PlayerTeam playerTeam = teamColorArray[i];
            if (playerTeam != null) {
                playerTeam.teamStatistics.a = gameEngine.currentUnitCap;
            }
        }
    }

    /* JADX INFO: renamed from: Y */
    public static void resetSpecialTeamStates() {
        TEAM_ALL.resetTeamState();
        TEAM_UNKNOWN.resetTeamState();
    }

    /* JADX INFO: renamed from: Z */
    public void resetTeamState() {
        this.isTeamActive = false;
        this.isTeamControlledByAI = false;
        this.credits = 4000.0d;
        this.energy = 0.0d;
        this.teamUnitCount = 0;
        this.defeatCheckDelayTicks = -2;
        this.teamSurrenderTriggered = false;
        this.surrenderVoteTimeMillis = -9999;
        this.isTeamVictory = false;
        this.teamVictoryCleanupStartTimeMillis = -9999;
        this.isTeamDefeatedTech = false;
        this.isTeamWipedOut = false;
        this.isTeamAlliedVictory = false;
        this.isTeamConnectionActive = false;
        this.isTeamNetworkActive = false;
        this.resourceShortageTracker.a();
        this.resourceShortageTrackerTimer = 0.0f;
        this.teamStatsMismatchCount = 0;
        this.maxNonBuildingUnitCountIncludingQueued = 0;
        this.isTeamReady = true;
        this.teamStatistics = new TeamUnitStats();
        this.teamStatistics.a = GameEngine.getInstance().currentUnitCap;
        this.teamAnimationSet = AnimationTag.d;
        this.customResources = new StoredResources();
    }

    /* JADX INFO: renamed from: aa */
    public double getDisplayedCreditsTotal() {
        long jCurrentTimeMillis = System.currentTimeMillis();
        if (Utility.abs(this.displayedCreditsCacheTimeMillis - jCurrentTimeMillis) > 166.66666f) {
            this.displayedCreditsCacheTimeMillis = jCurrentTimeMillis;
            this.cachedDisplayedCreditsTotal = this.credits + this.energy;
        }
        return this.cachedDisplayedCreditsTotal;
    }

    /* JADX INFO: renamed from: ab */
    public StoredResources getDisplayedCustomResources() {
        return getCustomResources();
    }
}
