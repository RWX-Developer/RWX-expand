package com.corrodinggames.rts.game.units.custom;

import com.corrodinggames.rts.game.units.custom.logic.CustomAction;
import com.corrodinggames.rts.game.units.custom.logicBooleans.LogicBoolean;

/* JADX INFO: renamed from: com.corrodinggames.rts.game.units.custom.r */
/* JADX INFO: loaded from: game-lib.jar:com/corrodinggames/rts/game/units/custom/r.class */
public class CustomUnitCondition {

    /* JADX INFO: renamed from: a */
    public LogicBoolean logicBoolean;

    /* JADX INFO: renamed from: b */
    String conditionName;

    /* JADX INFO: renamed from: c */
    UpdateFrequency triggerType = UpdateFrequency.everyFrame;

    /* JADX INFO: renamed from: d */
    public CustomAction action;

    // ===== RWX 触发器事件化 =====
    /** 解析期分配的全局条件序号（0..63；-1 = 超出缓存位宽，不缓存）。 */
    public int rwxIndex = -1;

    /**
     * 依赖类别位掩码（见 {@link com.corrodinggames.rts.game.units.custom.logicBooleans.RwxTriggerDeps}）。
     * -1 = 不可缓存（含未知叶子），每次桶到期都要求值。
     */
    public int rwxDepMask = -1;

    /** 条件恒为 true（StaticBooleanTrue）：跳过 read() 直接触发。 */
    public boolean rwxAlwaysTrue;

    /** 条件恒为 false（StaticBooleanFalse）：永不触发。 */
    public boolean rwxNever;

    // ===== RWX 同类合并：常真 autoTrigger 的动作门控（requireConditional）直读缓存 =====
    /** 常真条件对应动作的 requireConditional（无则为 null；仅 rwxAlwaysTrue 时填充）。 */
    public LogicBoolean rwxReq;
    /** requireConditional 的依赖类别掩码（-1 = 未知/不可缓存；0 = 常量）。 */
    public int rwxReqDepMask = -1;
}
