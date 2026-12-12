package com.corrodinggames.rts.game.units;

import com.corrodinggames.rts.game.PlayerTeam;
import com.corrodinggames.rts.game.units.custom.AnimationSet;
import com.corrodinggames.rts.game.units.custom.AnimationTag;
import com.corrodinggames.rts.game.units.spatial.FilteredUnitCallback;
import com.corrodinggames.rts.gameFramework.Utility;

/* JADX INFO: renamed from: com.corrodinggames.rts.game.units.ac */
/* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/game/units/ac.class */
public class NearestUnitFinder extends FilteredUnitCallback {

    /* RWX：这个查找器只用于「回收完一个资源点后自动找下一个同类资源」。
     * 原版不区分队伍，模组给自家建筑 / 单位配上 resourceRate 后，采集者会顺着拆自家资产。
     * 默认不再自动把同队单位当作下一个回收目标（玩家手动下令回收自家单位仍然可用）。
     * 关掉：RWX_RECLAIM_NO_SELF_TARGET=0 */
    public static final boolean RWX_NO_SELF_RECLAIM = !"0".equals(
            io.github.rwx.probe.RwxFlags.resolve("RWX_RECLAIM_NO_SELF_TARGET", "RWX_RECLAIM_NO_SELF_TARGET", "rwx.reclaim.noSelfTarget", "1"));

    /* JADX INFO: renamed from: a */
    public float searchPosX;

    /* JADX INFO: renamed from: b */
    public float searchPosY;

    /* JADX INFO: renamed from: c */
    public AnimationSet animationSetFilter;

    /* JADX INFO: renamed from: d */
    public float closestDistanceSq;

    /* JADX INFO: renamed from: e */
    public BaseUnit nearestUnit;

    /* JADX INFO: renamed from: f */
    public boolean checkLineOfSight;

    /* JADX INFO: renamed from: g */
    public boolean includeNonGroundUnits = false;

    @Override // com.corrodinggames.rts.game.units.spatial.FilteredUnitCallback
    public void setup(OrderableUnit orderableUnit, float f) {
    }

    @Override // com.corrodinggames.rts.game.units.spatial.FilteredUnitCallback
    public int excludeTeam(OrderableUnit orderableUnit) {
        return -2;
    }

    @Override // com.corrodinggames.rts.game.units.spatial.FilteredUnitCallback
    public PlayerTeam onlyEnemiesOfTeam(OrderableUnit orderableUnit) {
        return null;
    }

    @Override // com.corrodinggames.rts.game.units.spatial.FilteredUnitCallback
    public PlayerTeam onlyTeam(OrderableUnit orderableUnit) {
        return null;
    }

    @Override // com.corrodinggames.rts.game.units.spatial.UnitSpatialCallback
    public void callback(OrderableUnit orderableUnit, float f, BaseUnit baseUnit) {
        if (this.checkLineOfSight && baseUnit.getResourceRate() <= 0.0f) {
            return;
        }
        // RWX：不要自动续拆同队（自家）单位
        if (RWX_NO_SELF_RECLAIM && orderableUnit != null && baseUnit.team != null && baseUnit.team == orderableUnit.team) {
            return;
        }
        float fDistanceSq = Utility.distanceSq(this.searchPosX, this.searchPosY, baseUnit.posX, baseUnit.posY);
        if (fDistanceSq < this.closestDistanceSq) {
            if (baseUnit.buildProgress < 1.0f && !this.includeNonGroundUnits) {
                return;
            }
            if (this.animationSetFilter != null && !AnimationTag.a(this.animationSetFilter, baseUnit.getTags())) {
                return;
            }
            if ((this.checkLineOfSight && !orderableUnit.g(baseUnit, true)) || baseUnit.transportContainer != null) {
                return;
            }
            this.nearestUnit = baseUnit;
            this.closestDistanceSq = fDistanceSq;
        }
    }
}
