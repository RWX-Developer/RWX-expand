package com.corrodinggames.rts.game.ai;

import com.corrodinggames.rts.game.units.BaseUnit;
import com.corrodinggames.rts.game.units.UnitMovementType;
import com.corrodinggames.rts.game.units.UnitType;
import com.corrodinggames.rts.game.units.UnitTypeEnum;
import com.corrodinggames.rts.game.units.actions.AbstractUnitAction;
import com.corrodinggames.rts.game.units.actions.QueueUnitAction;
import com.corrodinggames.rts.game.units.buildings.BaseBuilding;
import com.corrodinggames.rts.game.units.custom.CustomUnitConfig;
import com.corrodinggames.rts.game.units.custom.UnitSpawner;
import com.corrodinggames.rts.game.units.custom.hooks.AttachmentSlotDefinition;
import com.corrodinggames.rts.game.units.custom.logic.BuildType;
import com.corrodinggames.rts.game.units.custom.logic.CustomActionDef;
import com.corrodinggames.rts.game.units.custom.logic.actions.AttachmentAction;
import com.corrodinggames.rts.game.units.custom.logic.actions.SpawnUnitAction;
import com.corrodinggames.rts.gameFramework.utility.FastArrayList;
import io.github.rwx.ai.layout.BaseGridPlanner;
import io.github.rwx.geometry.Rect;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * RWX：判断一座建筑"到底是哪种工厂"，而不是靠单位名字或单个标志位猜。
 *
 * <p>产出链是传递的，模组里尤其常见：
 * <pre>
 *   重工ATS
 *     └─ attachment 空生产线
 *          └─ convertTo 战车生产线 / 空军生产线
 *               └─ canBuild_* 具体坦克 / 飞机
 * </pre>
 * 只扫建筑自身一层 actionDef 会把这类工厂判成"杂项"，从而被扔到基地大后方。
 * 因此这里按图遍历：
 * <ol>
 *   <li>建筑自身：{@link QueueUnitAction}、{@code canBuild_*}、{@code convertTo}、
 *       {@link SpawnUnitAction} 的行动产出；</li>
 *   <li>{@code attachment_*} 挂点的 {@code onCreateSpawnUnitOf} 附属物；</li>
 *   <li>附属物/下一级生产线自身还能生产什么，以及它的行动/附属物继续产出什么；</li>
 *   <li>产出的非建筑单位自身能建造/刷出的单位也继续并入；</li>
 *   <li><b>convertTo 目标建筑（"转化后的自己"）自身能生产什么继续展开。</b>
 *       只限 convertTo：canBuild/build/QueueUnitAction 产出的建筑仍按"总部造工厂"跳过。</li>
 * </ol>
 * visited + 深度上限防止模组里 A→B→A 的依赖环导致卡死。
 */
public final class RwxFactoryKind {

    /**
     * 分类结果缓存：原实现每次建造/审计都把模组工厂的全部 actionDef 重扫一遍，
     * 同一局里 `RWX_AI_ROLE` 会刷几十次同样的行，既写日志又分配 List，是明显的掉帧源。
     * UnitType 是静态单例，WeakHashMap 不会拖住已卸载的模组类型。
     */
    private static final java.util.WeakHashMap<UnitType, Integer> ROLE_CACHE =
            new java.util.WeakHashMap<UnitType, Integer>();

    /** 每个工厂类别下所有子类建筑的 footprint 面积总和（格²）。模组重载后失效。 */
    private static int[] SUBTYPE_AREA_TILES = null;

    /** 预热期间不逐条写 RWX_AI_ROLE，避免模组加载日志被几百行分类刷屏。 */
    private static volatile boolean precaching = false;

    /** 行动查看（getAvailableActions）因原型未初始化而失败的次数，预热日志里核对。 */
    private static volatile int rwxActionViewMisses = 0;

    /** 一条产出链最多展开多少个原型，避免畸形模组配置把加载线程拖住。 */
    private static final int MAX_CHAIN_NODES = 48;
    /** 一条产出链最多递归几层。重工→空生产线→战车生产线→坦克已经用了 3 层。 */
    private static final int MAX_CHAIN_DEPTH = 5;

    /**
     * 产出链节点。derived=false 只用于最初被判定类型的那座建筑；
     * viaConvert=true 表示这个节点是 convertTo 的目标（"转化后的自己"），
     * 只有它自己再产出建筑时才继续沿链展开。附属物、canBuild/build、行动刷兵到达的节点
     * viaConvert=false，它们产出的建筑仍然按"总部造工厂"跳过。
     */
    private static final class ChainNode {
        final UnitType type;
        final int depth;
        final boolean derived;
        final boolean viaConvert;

        ChainNode(UnitType type, int depth, boolean derived, boolean viaConvert) {
            this.type = type;
            this.depth = depth;
            this.derived = derived;
            this.viaConvert = viaConvert;
        }
    }

    /** 模组的 actionDef 变了才失效：由 CustomUnitConfigParser 在真正重载时调用。 */
    public static void invalidateCache() {
        synchronized (ROLE_CACHE) {
            ROLE_CACHE.clear();
        }
        SUBTYPE_AREA_TILES = null;
        roleLogCount = 0;
    }

    /**
     * 模组读取完成后主动把所有建筑原型分类并缓存下来。
     *
     * <p>原先缓存是首次建造时懒加载，加载完模组后第一次选址仍会集中重扫 actionDef，
     * 造成开局尖峰。这里在模组注册表重建后预热同一份缓存，后续 roleOf() 直接命中。
     * 预热过程同时把工厂子类面积算好。
     *
     * @return 已缓存的建筑类型数量；原型表尚未就绪时返回 0。
     */
    public static int precacheFactoryTypes() {
        if (precaching) {
            return 0;
        }
        precaching = true;
        try {
            int[] area = subtypeAreaTiles();
            int[] roles = new int[BaseGridPlanner.ROLE_COUNT];
            int cached = 0;
            int convTotal = 0;
            int dbuildTotal = 0;
            int chooserTotal = 0;
            int selfDeleteTotal = 0;
            StringBuilder chooserNames = new StringBuilder();
            rwxActionViewMisses = 0;
            // 必须从原型注册表取类型。getGlobalUnitList() 是"场上活单位"，
            // 模组刚读取时一个单位都没有，旧实现因此永远 precached=0。
            for (UnitType type : BaseUnit.getRegisteredUnitTypes()) {
                if (type == null || !type.isBuildingUnit()) {
                    continue;
                }
                try {
                    int role = roleOf(type);
                    if (role >= 0 && role < roles.length) {
                        roles[role]++;
                    }
                    // 汇总转化链命中：确认"行动/附属物转化后的自己生产什么"确实被展开，
                    // 而不是只看了建筑自身一层 actionDef。
                    int[] stats = collectProduced(type, new LinkedHashSet<UnitType>());
                    convTotal += stats[2];
                    dbuildTotal += stats[3];
                    // RWX：开局选择器 / 自毁占位建筑的识别结果，打在预热行里便于核对
                    if (isStartingChooser(type)) {
                        chooserTotal++;
                        if (chooserNames.length() < 120) {
                            if (chooserNames.length() > 0) {
                                chooserNames.append(',');
                            }
                            chooserNames.append(type.getUnitTypeDescriptionShort());
                        }
                    }
                    if (isSelfDeleting(type)) {
                        selfDeleteTotal++;
                    }
                    cached++;
                } catch (RuntimeException ignored) {
                    // 单个原型配置不完整不能拖垮整次预热
                }
            }
            // roles 顺序：econ/prod/def/tech/air/naval。用它直接确认递归分类有没有把
            // 生产线链底下的陆军/海军工厂算进对应类别，而不是全堆到 tech。
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_FACTORY_CACHE precached=" + cached
                    + " area=" + java.util.Arrays.toString(area)
                    + " roles=" + java.util.Arrays.toString(roles)
                    + " conv=" + convTotal + " dbuild=" + dbuildTotal
                    + " actionMiss=" + rwxActionViewMisses
                    + " choosers=" + chooserTotal + "[" + chooserNames + "]"
                    + " selfDelete=" + selfDeleteTotal);
            return cached;
        } catch (RuntimeException ignored) {
            return 0;
        } finally {
            precaching = false;
        }
    }

    /** 某一类工厂下面所有子类建筑的占地总和，按 ROLE_* 分桶。 */
    public static int subtypeAreaTiles(int role) {
        int[] all = subtypeAreaTiles();
        if (role < 0 || role >= all.length) {
            return 0;
        }
        return all[role];
    }

    private static int[] subtypeAreaTiles() {
        if (SUBTYPE_AREA_TILES != null) {
            return SUBTYPE_AREA_TILES;
        }
        int[] area = new int[BaseGridPlanner.ROLE_COUNT];
        try {
            for (UnitType type : BaseUnit.getRegisteredUnitTypes()) {
                if (type == null || !type.isBuildingUnit()) {
                    continue;
                }
                BaseUnit proto = BaseUnit.getPrototypeForUnitType(type);
                if (proto == null) {
                    continue;
                }
                Rect rect = proto.cd();
                if (rect == null) {
                    continue;
                }
                int fw = Math.abs(rect.c - rect.a) + 1;
                int fh = Math.abs(rect.d - rect.b) + 1;
                area[roleOf(type)] += fw * fh;
            }
        } catch (RuntimeException ignored) {
            // 原型表还没初始化完：返回全 0，让布局层使用旧配额
            return new int[BaseGridPlanner.ROLE_COUNT];
        }
        SUBTYPE_AREA_TILES = area;
        return area;
    }

    public static int roleOf(UnitType buildingType) {
        if (buildingType == null) {
            return BaseGridPlanner.ROLE_TECH;
        }
        Integer cached;
        synchronized (ROLE_CACHE) {
            cached = ROLE_CACHE.get(buildingType);
        }
        if (cached != null) {
            return cached.intValue();
        }
        int role = computeRole(buildingType);
        synchronized (ROLE_CACHE) {
            ROLE_CACHE.put(buildingType, Integer.valueOf(role));
        }
        return role;
    }

    private static int computeRole(UnitType buildingType) {
        // RWX：不能一上来就用 p()（"只能建在资源池上"）判成经济建筑。
        // 模组里的工厂也会带 p()，于是被丢去贴矿的后方——用户截图图2就是这样。
        Set<UnitType> produced = new LinkedHashSet<UnitType>();
        int[] chain = collectProduced(buildingType, produced);

        boolean canAttack = false;
        BaseUnit proto = BaseUnit.getPrototypeForUnitType(buildingType);
        if (proto != null) {
            try {
                if (proto instanceof com.corrodinggames.rts.game.units.custom.CustomUnit) {
                    canAttack = ((com.corrodinggames.rts.game.units.custom.CustomUnit) proto).canAttack();
                } else if (proto instanceof com.corrodinggames.rts.game.units.OrderableUnit) {
                    canAttack = true;
                }
            } catch (RuntimeException ignored) {
                // 原型还没初始化完
            }
        }

        int air = 0;
        int land = 0;
        int water = 0;
        for (UnitType t : produced) {
            UnitMovementType mt = movementOf(t);
            if (mt == UnitMovementType.AIR || mt == UnitMovementType.HOVER) {
                air++;
            } else if (mt == UnitMovementType.WATER || mt == UnitMovementType.OVER_CLIFF_WATER) {
                water++;
            } else if (mt == UnitMovementType.LAND || mt == UnitMovementType.OVER_CLIFF) {
                land++;
            }
        }
        // RWX：建造者/建筑工厂单列。自身是建造单位 → ROLE_BUILDER；
        // 产出链里有建造单位、或 convertTo 目标是建筑 → ROLE_BUILDER_FACTORY。
        boolean isBuilder = isBuilderType(buildingType);
        boolean buildsBuilders = false;
        for (UnitType t : produced) {
            if (isBuilderType(t)) {
                buildsBuilders = true;
                break;
            }
        }
        // convertTo 升级链不参与"重分类"：普通工厂 T1→T2 也是 convertTo，
        // 若据此判成建筑工厂，会把生产/空军工厂全部抢走（实测 186 个误判）。
        // 升级链只在建造评分里加权（hasFactoryConversion），不改角色。
        int role = roleFromProduced(air, land, water, produced.isEmpty(), buildingType.p(), canAttack,
                isBuilder, buildsBuilders, false);
        if (!precaching && roleLogCount < 200) {
            roleLogCount++;
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_ROLE unit="
                    + buildingType.getUnitTypeDescriptionShort()
                    + " produced=" + produced.size() + " air=" + air + " land=" + land
                    + " water=" + water + " chain=" + chain[0] + " deep=" + chain[1]
                    + " conv=" + chain[2] + " dbuild=" + chain[3]
                    + " attack=" + canAttack + " p=" + buildingType.p()
                    + " -> " + io.github.rwx.ai.layout.BaseLayoutPlan.roleName(role));
        }
        return role;
    }

    /**
     * 沿产出图展开，返回 {@code [展开的原型数, 派生链节点数, convertTo 命中数, 转化链上的建筑节点数]}。
     *
     * <p>建筑产出的建筑默认跳过（总部造工厂会吞掉整张科技树）。唯一例外是
     * {@code convertTo} 目标建筑：用户要求的"行动/附属物转化后的自己生产什么"只指这条路径，
     * 所以通过 convertTo 到达的建筑继续展开它自己的产出；canBuild/build 产出的建筑不展开。
     */
    private static int[] collectProduced(UnitType root, Set<UnitType> out) {
        int nodes = 0;
        int deepHits = 0;
        int conversions = 0;
        int derivedBuildings = 0;
        Set<UnitType> visited = new HashSet<UnitType>();
        ArrayDeque<ChainNode> queue = new ArrayDeque<ChainNode>();
        queue.add(new ChainNode(root, 0, false, false));
        while (!queue.isEmpty() && nodes < MAX_CHAIN_NODES) {
            ChainNode node = queue.poll();
            if (node.type == null || !visited.add(node.type)) {
                continue;
            }
            nodes++;
            if (node.derived) {
                deepHits++;
            }
            List<UnitType> ordinary = new ArrayList<UnitType>();
            List<UnitType> line = new ArrayList<UnitType>();
            List<UnitType> converted = new ArrayList<UnitType>();
            conversions += collectOutputs(node.type, ordinary, line, converted);

            // 普通生产/刷兵：建筑产物一律跳过，只有 convertTo 链上才继续展开。
            for (UnitType t : ordinary) {
                if (t == null) {
                    continue;
                }
                if (t.isBuildingUnit()) {
                    if (node.viaConvert) {
                        derivedBuildings++;
                        if (node.depth < MAX_CHAIN_DEPTH) {
                            queue.add(new ChainNode(t, node.depth + 1, true, false));
                        }
                    }
                    continue;
                }
                out.add(t);
                if (node.depth < MAX_CHAIN_DEPTH) {
                    queue.add(new ChainNode(t, node.depth + 1, true, false));
                }
            }
            // 附属物/AttachmentAction 产生的单位：继续展开其产出（用户此前要求的附属物链）。
            for (UnitType t : line) {
                if (t == null) {
                    continue;
                }
                if (!t.isBuildingUnit()) {
                    out.add(t);
                }
                if (node.depth < MAX_CHAIN_DEPTH) {
                    queue.add(new ChainNode(t, node.depth + 1, true, false));
                }
            }
            // convertTo 目标：无论建筑还是单位都继续展开；建筑型目标就是"转化后的自己"。
            for (UnitType t : converted) {
                if (t == null) {
                    continue;
                }
                if (t.isBuildingUnit()) {
                    derivedBuildings++;
                } else {
                    out.add(t);
                }
                if (node.depth < MAX_CHAIN_DEPTH) {
                    queue.add(new ChainNode(t, node.depth + 1, true, true));
                }
            }
        }
        return new int[]{nodes, deepHits, conversions, derivedBuildings};
    }

    /**
     * 收集一个原型的所有直接产出。
     * ordinary=生产/刷出的单位，line=附属物，converted=convertTo 目标（单独成链）。
     * 返回 convertTo 命中数。
     */
    private static int collectOutputs(UnitType type, List<UnitType> ordinary,
                                      List<UnitType> line, List<UnitType> converted) {
        int conversions = 0;
        // RWX：行动查看（getAvailableActions）依赖原型的 specialActionLists 已初始化。
        // 预热阶段原型未必初始化，CustomUnitConfig.a() 会直接抛 RuntimeException。
        // 这道查看必须容错，且绝不能挡住后面从 actionDef 直接读 convertTo 升级链的扫描——
        // 工厂单位自己在场时，它的升级链是现成的，不该因为行动列表查不到就识别失败。
        BaseUnit proto = BaseUnit.getPrototypeForUnitType(type);
        if (proto != null) {
            try {
                ArrayList<AbstractUnitAction> actions = proto.getAvailableActions();
                if (actions != null) {
                    for (AbstractUnitAction action : actions) {
                        if (action instanceof QueueUnitAction) {
                            UnitType t = ((QueueUnitAction) action).getUnitType();
                            if (t != null) {
                                ordinary.add(t);
                            }
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // 原型未初始化时行动列表不可用；后面的 actionDef 扫描不依赖它，照常继续。
                rwxActionViewMisses++;
            }
        }
        UnitType normalized = CustomUnitConfig.c(type);
        CustomUnitConfig cfg = normalized instanceof CustomUnitConfig
                ? (CustomUnitConfig) normalized
                : (type instanceof CustomUnitConfig ? (CustomUnitConfig) type : null);
        if (cfg == null) {
            return conversions;
        }
        try {
            java.util.List<AttachmentSlotDefinition> slots = cfg.rwxAttachmentSlots();
            for (AttachmentSlotDefinition slot : slots) {
                if (slot != null) {
                    addSpawner(line, slot.rwxSpawnUnits());
                }
            }
        } catch (RuntimeException ignored) {
            // 附属配置不完整时继续看 actionDef
        }
        try {
            for (CustomActionDef def : cfg.rwxActionDefs()) {
                if (def == null) {
                    continue;
                }
                if (def.actionType == BuildType.convert && def.convertTo != null) {
                    UnitType convertedType = def.convertTo.c();
                    if (convertedType != null) {
                        converted.add(convertedType);
                        conversions++;
                    }
                } else if (def.actionType == BuildType.build && def.stringId != null
                        && !"setRally".equalsIgnoreCase(def.stringId)
                        && !"reclaim".equalsIgnoreCase(def.stringId)
                        && !"repair".equalsIgnoreCase(def.stringId)
                        && !"NONE".equalsIgnoreCase(def.stringId)) {
                    // canBuild_* 最终生成 QueueUnitAction，但原型阶段未必已填充；
                    // 直接从 stringId 解析，与 CustomUnitConfigParser.parseCanBuildEntry 一致。
                    UnitType built = UnitTypeEnum.getUnitTypeByName(def.stringId);
                    if (built != null) {
                        ordinary.add(built);
                    }
                }
                if (def.logicActions == null) {
                    continue;
                }
                FastArrayList logicActions = def.logicActions;
                for (int i = 0; i < logicActions.size(); i++) {
                    Object logic = logicActions.get(i);
                    if (logic instanceof SpawnUnitAction) {
                        addSpawner(ordinary, ((SpawnUnitAction) logic).produceUnits);
                        addSpawner(ordinary, ((SpawnUnitAction) logic).spawnUnits);
                    } else if (logic instanceof AttachmentAction) {
                        addSpawner(line, ((AttachmentAction) logic).addNewUnits);
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // 模组配置不完整时退回其它判据
        }
        return conversions;
    }

    /**
     * 纯分类判据（可单测）：产出优先于 p()。
     * 有产出 → 按产出的移动类型分空/海/陆工厂；只有识别不出产出时，
     * 才用 p()（只能建资源池）判经济、canAttack 判炮塔。
     *
     * <p>海空并列时判海军：模组的海军工厂经常同时刷舰载机，旧判据
     * "air >= water 即空军"会把它们判成空军工厂，送到基地后方陆地上。
     */
    public static int roleFromProduced(int air, int land, int water,
                                       boolean noProduced, boolean resourcePoolOnly, boolean canAttack) {
        return roleFromProduced(air, land, water, noProduced, resourcePoolOnly, canAttack,
                false, false, false);
    }

    /**
     * RWX：带建造者/建筑工厂识别的分类。
     *
     * @param isBuilder        自己就是建造单位（useAsBuilder/isBuilder）
     * @param buildsBuilders   产出链里有建造单位 → 这是"建筑工厂"
     * @param convertsToFactory convertTo 目标是建筑工厂或其它工厂 → 升级链工厂，单列
     */
    public static int roleFromProduced(int air, int land, int water,
                                       boolean noProduced, boolean resourcePoolOnly, boolean canAttack,
                                       boolean isBuilder, boolean buildsBuilders, boolean convertsToFactory) {
        if (isBuilder) {
            return BaseGridPlanner.ROLE_BUILDER;
        }
        if (buildsBuilders || convertsToFactory) {
            return BaseGridPlanner.ROLE_BUILDER_FACTORY;
        }
        if (!noProduced) {
            if (air > 0 && air > land && air > water) {
                return BaseGridPlanner.ROLE_AIR_FACTORY;
            }
            if (water > 0 && water >= land && water >= air) {
                return BaseGridPlanner.ROLE_NAVAL_FACTORY;
            }
            if (land > 0 && land >= air && land >= water) {
                return BaseGridPlanner.ROLE_PRODUCTION;
            }
            if (air > 0) {
                return BaseGridPlanner.ROLE_AIR_FACTORY;
            }
            if (water > 0) {
                return BaseGridPlanner.ROLE_NAVAL_FACTORY;
            }
            if (land > 0) {
                return BaseGridPlanner.ROLE_PRODUCTION;
            }
        }
        if (noProduced && resourcePoolOnly) {
            return BaseGridPlanner.ROLE_ECONOMY;
        }
        return canAttack ? BaseGridPlanner.ROLE_DEFENSE : BaseGridPlanner.ROLE_TECH;
    }

    /**
     * 场上这个单位是不是建筑。
     *
     * <p>不能只判 {@code instanceof BaseBuilding}：那只有原版的 FactoryWithQueue /
     * RepairBay / CrystalResource 三个子类，模组建筑（ACGN总部、重工ATS、安东星基地…）
     * 全都是 {@code CustomUnit} + {@code unitConfig.isBuildingUnit}。
     * 之前占领区统计、敌方总部识别、盟友缓冲都用错了这个判据，
     * 结果「占领区建筑数」恒为 0、敌方总部退化成任意一个兵。
     */
    public static boolean rwxIsBuilding(BaseUnit u) {
        if (u == null) {
            return false;
        }
        if (u instanceof BaseBuilding) {
            return true;
        }
        UnitType t = u.r();
        return t != null && t.isBuildingUnit();
    }

    /** 该类型是否有 convertTo 升级到建筑/工厂的链（用于建造评分加权）。 */
    public static boolean hasFactoryConversion(UnitType type) {
        if (type == null) {
            return false;
        }
        Set<UnitType> out = new LinkedHashSet<UnitType>();
        int[] chain = collectProduced(type, out);
        return chain[2] > 0 && chain[3] > 0;
    }

    /** 建造单位判定：useAsBuilder(m) 或 isBuilder(l)。 */
    private static boolean isBuilderType(UnitType type) {
        if (type == null) {
            return false;
        }
        try {
            return type.m() || type.l();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /** 建筑工厂判定：产出建造者、或 convertTo 升级链目标含建筑。 */
    public static boolean isBuilderFactory(UnitType type) {
        return roleOf(type) == BaseGridPlanner.ROLE_BUILDER_FACTORY;
    }

    /** 建造者判定（走角色缓存）。 */
    public static boolean isBuilder(UnitType type) {
        return roleOf(type) == BaseGridPlanner.ROLE_BUILDER;
    }

    /** 海军/水面工厂：建在水面上，不受基地前后距离分层约束。 */
    public static boolean isNaval(UnitType type) {
        return roleOf(type) == BaseGridPlanner.ROLE_NAVAL_FACTORY;
    }

    /* ---------------- 开局选择器（选阵营 / 选专精） ---------------- */

    /** 开局选择器判定缓存。UnitType 是静态单例，WeakHashMap 不会拖住已卸载的模组类型。 */
    private static final java.util.WeakHashMap<UnitType, Boolean> CHOOSER_CACHE =
            new java.util.WeakHashMap<UnitType, Boolean>();

    /** 建成即自毁的占位建筑判定缓存。 */
    private static final java.util.WeakHashMap<UnitType, Boolean> SELF_DELETE_CACHE =
            new java.util.WeakHashMap<UnitType, Boolean>();

    /**
     * 开局选择器：建筑型、带 {@code convertTo} 到<b>建筑</b>的动作、且自身没有任何非零造价的产出。
     *
     * <p>「选择阵营 / 选择专精」这类单位唯一的作用就是把自己换成真正的基地，换完才有产能。
     * AI 必须在开局第一时间执行它。这类单位一旦被当成普通建造者，
     * 就会拿着唯一的建造令去盖「空气」这种 0 造价占位建筑，
     * 整局都没有基地、没有经济 —— 表现就是「AI 不选阵营、不进行任何行动」。
     *
     * <p>反过来，真正的工厂（有非零造价产出的）不算选择器：
     * 它的 convertTo 是 T1→T2 升级，得按经济节奏来，不能开局就抢着升级。
     */
    public static boolean isStartingChooser(UnitType type) {
        if (type == null) {
            return false;
        }
        Boolean cached = CHOOSER_CACHE.get(type);
        if (cached != null) {
            return cached.booleanValue();
        }
        boolean result = computeStartingChooser(type);
        CHOOSER_CACHE.put(type, Boolean.valueOf(result));
        return result;
    }

    private static boolean computeStartingChooser(UnitType type) {
        try {
            if (!type.isBuildingUnit()) {
                return false;
            }
        } catch (RuntimeException ignored) {
            return false;
        }
        CustomUnitConfig cfg = rwxConfigOf(type);
        if (cfg == null) {
            return false;
        }
        // 选择器不产资源：矿场 / 提取器之类会被 convertTo 升级，但它们是成熟基地，不是开局选项
        if (cfg.resourceRate > 0.0f) {
            return false;
        }
        boolean convertToBuilding = false;
        try {
            for (CustomActionDef def : cfg.rwxActionDefs()) {
                if (def == null) {
                    continue;
                }
                // 任何「持续出兵」动作都说明这是工厂，不是选择器。
                // minv 的 spawnUnits 是开局赠品（spawnUnits 字段），不算出兵能力；
                // 轻工 ATS 的 produceUnits 才是真产能。
                if (def.logicActions != null) {
                    FastArrayList logic = def.logicActions;
                    for (int i = 0; i < logic.size(); i++) {
                        Object item = logic.get(i);
                        if (item instanceof com.corrodinggames.rts.game.units.custom.logic.actions.SpawnUnitAction) {
                            UnitSpawner produced = ((com.corrodinggames.rts.game.units.custom.logic.actions.SpawnUnitAction) item).produceUnits;
                            if (produced != null && produced.rwxProducedTypes().length > 0) {
                                return false;
                            }
                        }
                    }
                }
                if (def.guiBuildUnit != null) {
                    return false;
                }
                if (def.actionType == BuildType.convert && def.convertTo != null) {
                    // 选择器的 convertTo 不该有造价；工厂的 T1→T2 升级都是要花钱的。
                    if (def.price != null && def.price.d()) {
                        return false;
                    }
                    UnitType target = def.convertTo.c();
                    if (target != null && target.isBuildingUnit()) {
                        convertToBuilding = true;
                    }
                } else if (def.actionType == BuildType.build && def.stringId != null
                        && !"setRally".equalsIgnoreCase(def.stringId)
                        && !"reclaim".equalsIgnoreCase(def.stringId)
                        && !"repair".equalsIgnoreCase(def.stringId)
                        && !"NONE".equalsIgnoreCase(def.stringId)) {
                    UnitType built = UnitTypeEnum.getUnitTypeByName(def.stringId);
                    if (built != null && rwxHasAnyCost(built)) {
                        // 有真产出（含自定义资源造价）→ 这是工厂，不是选择器
                        return false;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            return false;
        }
        return convertToBuilding;
    }

    /**
     * 建成即自毁的占位建筑（模组里的「空气」：price 0、completeAndActive 时 deleteSelf）。
     * 它永远不该进 AI 的建造候选——建完就消失，等于把建造令扔进水里；
     * 更糟的是它会自我删除，场上计数恒为 0，于是每 tick 都被重新选中。
     */
    public static boolean isSelfDeleting(UnitType type) {
        if (type == null) {
            return false;
        }
        Boolean cached = SELF_DELETE_CACHE.get(type);
        if (cached != null) {
            return cached.booleanValue();
        }
        boolean result = computeSelfDeleting(type);
        SELF_DELETE_CACHE.put(type, Boolean.valueOf(result));
        return result;
    }

    private static boolean computeSelfDeleting(UnitType type) {
        CustomUnitConfig cfg = rwxConfigOf(type);
        if (cfg == null) {
            return false;
        }
        // RWX：真正的「建完即消失」占位建筑（模组里的「空气」）有两个硬特征：
        //   1) 零造价——它不消耗任何资源；
        //   2) deleteSelf 且没有 convertTo 产出——建完不留任何后继。
        // 之前只查 deleteSelf，把模组里大量「deleteSelf + convertTo」的升级建筑
        // 全判成了占位（预热 selfDelete=222 / 328），导致建造者能造的楼全被过滤，
        // AI 一个建筑都不盖。有造价、或带 convertTo 产出的，都不是占位建筑。
        if (rwxHasAnyCost(type)) {
            return false;
        }
        try {
            boolean hasDeleteSelf = false;
            for (CustomActionDef def : cfg.rwxActionDefs()) {
                if (def == null) {
                    continue;
                }
                // convertTo 到建筑 = 升级链，不是「建完消失」。
                if (def.actionType == BuildType.convert && def.convertTo != null
                        && def.convertTo.c() != null) {
                    return false;
                }
                if (def.logicActions == null) {
                    continue;
                }
                FastArrayList actions = def.logicActions;
                for (int i = 0; i < actions.size(); i++) {
                    Object logic = actions.get(i);
                    if (logic instanceof com.corrodinggames.rts.game.units.custom.logic.actions.UnitStatsAction
                            && ((com.corrodinggames.rts.game.units.custom.logic.actions.UnitStatsAction) logic)
                            .rwxDeletesSelf()) {
                        hasDeleteSelf = true;
                    }
                }
            }
            return hasDeleteSelf;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /** 单位是否有任何造价（credits 或自定义资源）。取不到时按「没有」处理。 */
    private static boolean rwxHasAnyCost(UnitType type) {
        if (type == null) {
            return false;
        }
        try {
            com.corrodinggames.rts.game.units.custom.price.UnitPrice price = type.d(0);
            return price != null && price.d();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 真正的「开局可选单位」：模组标了 {@code isPickableStartingUnit} 的选择器。
     * AI 扫描时优先选这类，避免把普通基地的升级动作误当成选阵营。
     */
    public static boolean isPickableStartingChooser(UnitType type) {
        if (!isStartingChooser(type)) {
            return false;
        }
        CustomUnitConfig cfg = rwxConfigOf(type);
        return cfg != null && cfg.isPickableStartingUnit;
    }

    /** 归一化到 CustomUnitConfig；非自定义单位返回 null。 */
    private static CustomUnitConfig rwxConfigOf(UnitType type) {
        if (type == null) {
            return null;
        }
        try {
            UnitType normalized = CustomUnitConfig.c(type);
            if (normalized instanceof CustomUnitConfig) {
                return (CustomUnitConfig) normalized;
            }
        } catch (RuntimeException ignored) {
            // 非自定义类型时 c() 会抛，退回直接用 type 判
        }
        return type instanceof CustomUnitConfig ? (CustomUnitConfig) type : null;
    }

    private static int roleLogCount = 0;

    private static void addSpawner(List<UnitType> out, UnitSpawner spawner) {
        if (spawner == null) {
            return;
        }
        UnitType[] types = spawner.rwxProducedTypes();
        for (UnitType t : types) {
            if (t != null) {
                out.add(t);
            }
        }
    }

    private static UnitMovementType movementOf(UnitType type) {
        if (type == null) {
            return UnitMovementType.NONE;
        }
        BaseUnit p = BaseUnit.getPrototypeForUnitType(type);
        return p == null ? UnitMovementType.NONE : p.getMovementType();
    }

    private RwxFactoryKind() {
    }
}
