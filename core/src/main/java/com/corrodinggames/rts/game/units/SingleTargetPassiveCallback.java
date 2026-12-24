package com.corrodinggames.rts.game.units;

import com.corrodinggames.rts.game.PlayerTeam;
import com.corrodinggames.rts.game.units.spatial.FilteredUnitCallback;
import com.corrodinggames.rts.gameFramework.Utility;

/**
 * RWX：单目标被动索敌回调。
 *
 * <p>原实现分两遍扫描：aQ 先找「能攻击本单位且距离最近的敌人」，若它不在交战距离内，
 * 再跑一遍 aR 找「距离最近的任意可攻击敌人」。两遍都要遍历同一片空间索引，候选还要各做
 * 一次 {@code b(baseUnit, true)}（含 canAttackUnitType 标签/逻辑求值）。
 *
 * <p>这里合并为单遍：一次扫描同时记录 nearestAny（最近任意合法目标）与 nearestThreat
 * （交战距离内最近、且能攻击本单位的合法目标），扫描结束后优先取 nearestThreat，否则
 * nearestAny。与原两遍逻辑逐条等价（包括距离比较用严格 &lt; 的平局顺序）。
 *
 * <p>另外在调用 {@code b()} 之前先算距离并做剪枝：已经比当前最近目标更远、且不可能在
 * 交战距离内成为威胁的候选直接跳过，不再做昂贵的标签/逻辑判定。
 */
public class SingleTargetPassiveCallback extends FilteredUnitCallback {

    public BaseUnit nearestAny;
    public BaseUnit nearestThreat;

    private float searchRangeSq;
    private float nearestAnyDistSq;
    private float nearestThreatDistSq;
    private float ownerRange;
    private boolean velocityExtended;
    private boolean isReady;

    SingleTargetPassiveCallback() {
    }

    @Override // com.corrodinggames.rts.game.units.spatial.FilteredUnitCallback
    public int excludeTeam(OrderableUnit orderableUnit) {
        return -2;
    }

    @Override // com.corrodinggames.rts.game.units.spatial.FilteredUnitCallback
    public PlayerTeam onlyEnemiesOfTeam(OrderableUnit orderableUnit) {
        return orderableUnit.team;
    }

    public void setSearchRange(float range) {
        this.searchRangeSq = (range * range) + 1.0f;
        this.isReady = true;
    }

    @Override // com.corrodinggames.rts.game.units.spatial.FilteredUnitCallback
    public void setup(OrderableUnit orderableUnit, float f) {
        if (!this.isReady) {
            throw new RuntimeException("PassiveTargetCallback not ready");
        }
        this.isReady = false;
        this.nearestAny = null;
        this.nearestThreat = null;
        this.nearestAnyDistSq = this.searchRangeSq;
        this.nearestThreatDistSq = this.searchRangeSq;
        this.ownerRange = orderableUnit.m();
        this.velocityExtended = orderableUnit.useVelocityExtendedRange();
    }

    @Override // com.corrodinggames.rts.game.units.spatial.UnitSpatialCallback
    public void callback(OrderableUnit orderableUnit, float f, BaseUnit baseUnit) {
        float distanceSq = Utility.distanceSq(orderableUnit.posX, orderableUnit.posY, baseUnit.posX, baseUnit.posY);
        boolean needAny = distanceSq < this.nearestAnyDistSq;
        boolean needThreat = false;
        if (distanceSq < this.nearestThreatDistSq) {
            float engagementRange = this.velocityExtended
                    ? this.ownerRange + orderableUnit.radius + baseUnit.radius
                    : this.ownerRange;
            if (distanceSq < engagementRange * engagementRange) {
                needThreat = true;
            }
        }
        if (!needAny && !needThreat) {
            return;
        }
        if (!orderableUnit.rwxCanBePassivelyTargeted(baseUnit)) {
            return;
        }
        if (needAny) {
            this.nearestAnyDistSq = distanceSq;
            this.nearestAny = baseUnit;
        }
        if (needThreat && baseUnit instanceof OrderableUnit) {
            OrderableUnit other = (OrderableUnit) baseUnit;
            if (other.canAttack() && other.canAttackUnitType(orderableUnit)) {
                this.nearestThreatDistSq = distanceSq;
                this.nearestThreat = baseUnit;
            }
        }
    }
}
