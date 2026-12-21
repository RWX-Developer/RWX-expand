package com.corrodinggames.rts.game.units.custom.logicBooleans;

import com.corrodinggames.rts.game.units.custom.CustomUnitCondition;
import com.corrodinggames.rts.game.units.custom.condition.resources.Resource;
import com.corrodinggames.rts.game.units.custom.logic.CustomAction;
import com.corrodinggames.rts.game.units.custom.logic.CustomActionDef;

/**
 * RWX：自动触发条件（autoTrigger）的依赖分类与事件化初始化。
 *
 * <p>背景：autoTrigger 的语义是「条件为真就执行动作」，框架按 everyFrame / every4Frames /
 * every8Frames 三种桶对每个单位周期性求值。绝大多数条件在绝大多数时间都是 false，
 * 但每个桶到期都要把整棵表达式树重新读一遍（树形递归 + 虚调用 + 叶子读字段）。
 *
 * <p>做法（负结果缓存 + 依赖版本，见 {@code CustomUnit.rwxTrigBucket}）：
 * <ul>
 *   <li>解析期把条件树按叶子分类，得到「它依赖哪些单位状态」的位掩码；</li>
 *   <li>运行期单位状态变化时只给对应类别的版本号 +1（8 位一圈，存 {@code BaseUnit.rwxTrigState}）；</li>
 *   <li>某个条件上次求值为 false、且它依赖的类别版本都没变 → 本次求值直接跳过（结果必然仍是 false，
 *       不会触发动作，与重新求值等价）；上次为 true 的条件仍每轮求值（动作可能可重复触发）。</li>
 * </ul>
 *
 * <p>只放行「依赖明确、有精确事件钩子」的叶子：
 * <ul>
 *   <li>常量（StaticBoolean / StaticValueBoolean / 单位生命周期内不变的字段）；</li>
 *   <li>HP：{@code self.hp} —— {@code BaseUnit.o(float)} 等所有写血点都打版本；</li>
 *   <li>命令：{@code hasActiveWaypoint} / {@code numberOfQueuedWaypoints} / {@code queueSize}
 *       —— 所有路径点增删改都打版本；</li>
 *   <li>标签/标志：{@code tags} / {@code hasFlag} —— 标签切换与 unitFlags 写入都打版本。</li>
 * </ul>
 * 其它叶子（能量、资源、计时器、范围计数、单位引用、位置等）一律视为未知 → 该条件不可缓存、每轮照旧求值，
 * 保证不会因为漏钩子读到过期结果。
 */
public final class RwxTriggerDeps {

    public static final int CAT_HP = 0;
    public static final int CAT_CMD = 1;
    public static final int CAT_TAG = 2;

    public static final int MASK_HP = 1;
    public static final int MASK_CMD = 2;
    public static final int MASK_TAG = 4;
    /** 单位私有自定义资源（self.resource.X，非队伍共享）。 */
    public static final int MASK_RES = 8;
    /** 单位内存变量（memory.X / self.readUnitMemory）。 */
    public static final int MASK_MEM = 16;

    /** 不可缓存（含未知依赖）。 */
    public static final int UNKNOWN = -1;

    /** 一个条件最多能分配到的缓存位（跨三个桶共 64 位）。 */
    public static final int MAX_CACHED = 64;

    private RwxTriggerDeps() {
    }

    /**
     * 类别位掩码 → 状态 long 里的位段掩码。
     * 布局：bit0-7 HP 版本通道；bit16-23 TAG 版本通道；bit24-39 CMD 现场签名
     * （waypointCount + 当前指令类型 + 是否有目标单位，求值时现算，不依赖写钩子）；
     * bit40-47 RES 版本通道（单位私有资源写入）；bit48-55 MEM 版本通道（单位内存变量写入）。
     */
    public static long expand(int mask) {
        long m = 0L;
        if ((mask & MASK_HP) != 0) {
            m |= 0xFFL;
        }
        if ((mask & MASK_TAG) != 0) {
            m |= 0xFF0000L;
        }
        if ((mask & MASK_CMD) != 0) {
            m |= 0xFFFF000000L;
        }
        if ((mask & MASK_RES) != 0) {
            m |= 0xFFL << 40;
        }
        if ((mask & MASK_MEM) != 0) {
            m |= 0xFFL << 48;
        }
        return m;
    }

    /** 返回条件树依赖的类别位掩码；含未知叶子返回 {@link #UNKNOWN}。 */
    public static int classify(LogicBoolean b) {
        int guard = 0;
        while (b instanceof RwxBoolProgram) {
            LogicBoolean orig = ((RwxBoolProgram) b).rwxOriginal();
            if (orig == null || orig == b || ++guard > 4) {
                return UNKNOWN;
            }
            b = orig;
        }
        if (b == null) {
            return UNKNOWN;
        }
        // 常量
        if (b instanceof LogicBoolean.StaticBoolean || b instanceof LogicBoolean.StaticValueBoolean) {
            return 0;
        }
        // 组合节点
        if (b instanceof LogicBoolean.JoinerBoolean) {
            LogicBoolean[] ch = ((LogicBoolean.JoinerBoolean) b).children;
            if (ch == null) {
                return UNKNOWN;
            }
            int m = 0;
            for (int i = 0; i < ch.length; i++) {
                int cm = classify(ch[i]);
                if (cm == UNKNOWN) {
                    return UNKNOWN;
                }
                m |= cm;
            }
            return m;
        }
        if (b instanceof LogicBoolean.NotBoolean) {
            return classify(((LogicBoolean.NotBoolean) b).child);
        }
        // 有精确钩子的叶子
        if (b instanceof LogicBooleanGameFunctions.HpBoolean) {
            return MASK_HP;
        }
        if (b instanceof LogicBooleanGameFunctions.HasActiveWaypoint
                || b instanceof LogicBooleanGameFunctions.NumberOfQueuedWaypoints
                || b instanceof LogicBooleanGameFunctions.QueueSize) {
            return MASK_CMD;
        }
        if (b instanceof LogicBooleanGameFunctions.TagsBoolean
                || b instanceof LogicBooleanGameFunctions.HasFlagBoolean) {
            return MASK_TAG;
        }
        // 单位私有自定义资源（self.resource.X）：写钩子在 StoredResources 的所有修改方法。
        // 队伍共享资源（Resource.t=true，含 credits/energy/hp 等内置资源）读的是队伍状态，无法用单位版本追踪 → 未知。
        if (b instanceof LogicBooleanGameFunctions.ResourceCountBoolean) {
            Resource r = ((LogicBooleanGameFunctions.ResourceCountBoolean) b).type;
            return (r != null && !r.t) ? MASK_RES : UNKNOWN;
        }
        // 单位内存变量（memory.X）：写钩子在 VariableScope.CachedWriter.writeToUnit。
        // 事件内存（ReadEventMemoryLogicBoolean）读的是事件作用域，不是单位状态 → 未知。
        if (b instanceof VariableScope.KnownMemoryReadLogicBoolean) {
            return MASK_MEM;
        }
        if (b instanceof VariableScope.ReadUnitMemoryLogicBoolean) {
            if (b instanceof VariableScope.ReadEventMemoryLogicBoolean) {
                return UNKNOWN;
            }
            return MASK_MEM;
        }
        // 单位生命周期内真正不变的字段：objectId 与地图尺寸。
        // 注意 maxHp/maxEnergy/maxShield/maxMoveSpeed/builtAmount/priceCredits/teamId 都可能随升级、
        // 建造进度、换队等变化且没有统一钩子，必须归为未知、每轮求值，否则会读到过期结果。
        if (b instanceof LogicBooleanGameFunctions.UnitIdBoolean
                || b instanceof LogicBooleanGameFunctions.GameMapWidthBoolean
                || b instanceof LogicBooleanGameFunctions.GameMapHeightBoolean) {
            return 0;
        }
        return UNKNOWN;
    }

    /** 解析期：给一个桶里的条件分配序号并分类。返回下一个可用序号。 */
    public static int initConditions(CustomUnitCondition[] arr, int idx) {
        if (arr == null) {
            return idx;
        }
        for (int i = 0; i < arr.length; i++) {
            CustomUnitCondition c = arr[i];
            if (c == null) {
                continue;
            }
            LogicBoolean orig = c.logicBoolean;
            int guard = 0;
            while (orig instanceof RwxBoolProgram && ++guard < 8) {
                LogicBoolean o = ((RwxBoolProgram) orig).rwxOriginal();
                if (o == null || o == orig) {
                    break;
                }
                orig = o;
            }
            if (orig instanceof LogicBoolean.StaticBooleanTrue) {
                c.rwxAlwaysTrue = true;
                c.rwxDepMask = 0;
                // RWX 同类合并：autoTrigger:true 的实际门控在动作的 requireConditional 上。
                // 解析期分类它，运行期可直接求值并做「负结果缓存」，命中 false 不再进入动作入口。
                if (c.action instanceof CustomAction) {
                    CustomActionDef ad = ((CustomAction) c.action).actionDef;
                    if (ad != null && ad.requireConditional != null) {
                        c.rwxReq = ad.requireConditional;
                        c.rwxReqDepMask = classify(ad.requireConditional);
                    }
                }
            } else if (orig instanceof LogicBoolean.StaticBooleanFalse) {
                c.rwxNever = true;
                c.rwxDepMask = 0;
            } else {
                c.rwxDepMask = classify(c.logicBoolean);
            }
            if (idx < MAX_CACHED) {
                c.rwxIndex = idx++;
            } else {
                c.rwxIndex = -1;
            }
        }
        return idx;
    }
}
