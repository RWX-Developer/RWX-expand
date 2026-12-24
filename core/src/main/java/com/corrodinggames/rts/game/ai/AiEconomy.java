package com.corrodinggames.rts.game.ai;

import com.corrodinggames.rts.game.units.BaseUnit;
import com.corrodinggames.rts.game.units.UnitType;
import com.corrodinggames.rts.game.units.UnitTypeEnum;
import com.corrodinggames.rts.game.units.custom.CustomUnitConfig;
import com.corrodinggames.rts.game.units.custom.condition.StoredResourceEntry;
import com.corrodinggames.rts.game.units.custom.condition.StoredResources;
import com.corrodinggames.rts.game.units.custom.condition.resources.Resource;
import com.corrodinggames.rts.game.units.custom.price.UnitPrice;

import java.util.HashMap;
import java.util.Map;

/**
 * RWX 统一造价模型。
 *
 * <p>旧逻辑把「能不能造」和「该不该造」拆成两套互相矛盾的判断：
 * <ul>
 *   <li>建造门槛写死 {@code credits > 1300/1700/...4800}，完全不看这栋楼究竟要多少钱；</li>
 *   <li>单位权重恒为 10，经济开关还默认关闭；</li>
 *   <li>即使打开开关，也只折算了 credits，自定义资源被当成不存在。</li>
 * </ul>
 *
 * <p>这里把唯一真源改为 {@link UnitPrice}：credits、energy/hp/shield/ammo、以及
 * {@code price.k} 里的全部自定义资源。资源名直接来自 {@link Resource} 运行时注册表，
 * {@code equivalentGlobalResourceForAI} 通过 {@link Resource#v} 生效；模组定义里的
 * {@code valueInStats} 通过 {@link Resource#b()} 作为稀缺权重参与打分。
 *
 * <p>快照按队伍缓存，只有模组重载时才清空，避免每次给候选打分都扫全场。
 */
public final class AiEconomy {

    private AiEconomy() {
    }

    /**
     * RWX：队伍的「加权资源量」——**只用于排序打分，不能当钱用**。
     *
     * <p>2026-12-19 用户确认（b 口径）：MOD 资源与 credits 没有等值关系，
     * 把 {@code credits + Σ(stock × valueInStats)} 当成「总预算」是错的——
     * 这个模组里 valueInStats 没写（默认 1.0），银狮 1000 万会被算成 1000 万 credits，
     * 把该模组还出现过的 `resBudget=1004225` 虚高出来。
     *
     * <p>现在它的语义只是「打分权重之和」：**不用于 any 能不能造的判定**，
     * 也不能拿去和 credits 门槛比较（{@link #rwxHasResourceBudget} 已改为逐资源逐项判）。
     */
    public static double rwxResourceBudget(AIController ai) {
        if (ai == null) {
            return 0.0d;
        }
        com.corrodinggames.rts.gameFramework.GameEngine ge =
                com.corrodinggames.rts.gameFramework.GameEngine.getInstance();
        long tick = ge == null ? 0L : ge.currentTick;
        Snapshot s = snapshot(ai, tick);
        double total = Math.max(0.0d, s.credits);
        for (Map.Entry<Resource, Double> entry : s.stock.entrySet()) {
            Resource r = entry.getKey();
            if (r == null || r == Resource.D) {
                continue;
            }
            total += Math.max(0.0d, entry.getValue().doubleValue()) * resourceWeight(r);
        }
        return total;
    }

    /**
     * 出兵/扩张的推进门槛（逐资源逐项判）——**不再用加权总和**。
     *
     * <p>2026-12-19 用户确认 b 口径：加权总和只用于排序打分（{@link #rwxResourceBudget}），
     * 门槛判断要「逐资源逐项判」：看是否存在**某一种**资源（credits 或某个自定义资源）
     * 它的库存单独就达到 amount——不做跨资源相加（MOD 资源与 credits 没有等值关系，
     * 不能把银狮和 credits 相加然后说“有钱”）。
     *
     * <p>与 {@code canAfford} 的区别：这里只是粗粒度推进门槛（凑够就推进出兵/扩张），
     * 真正能不能造仍由 {@code UnitPrice.b()} 逐资源硬判。
     */
    /** 单项资源最大库存（credits 或任一自定义资源）；rwxHasResourceBudget 的批量判定等价形式。 */
    public static double rwxMaxResource(AIController ai) {
        if (ai == null) {
            return 0.0d;
        }
        com.corrodinggames.rts.gameFramework.GameEngine ge =
                com.corrodinggames.rts.gameFramework.GameEngine.getInstance();
        long tick = ge == null ? 0L : ge.currentTick;
        Snapshot s = snapshot(ai, tick);
        double max = s.credits;
        for (Map.Entry<Resource, Double> entry : s.stock.entrySet()) {
            if (entry.getKey() == null || entry.getKey() == Resource.D) {
                continue;
            }
            double v = entry.getValue().doubleValue();
            if (v > max) {
                max = v;
            }
        }
        return max;
    }

    public static boolean rwxHasResourceBudget(AIController ai, double amount) {
        if (ai == null) {
            return false;
        }
        com.corrodinggames.rts.gameFramework.GameEngine ge =
                com.corrodinggames.rts.gameFramework.GameEngine.getInstance();
        long tick = ge == null ? 0L : ge.currentTick;
        Snapshot s = snapshot(ai, tick);
        if (s.credits + 0.5d >= amount) {
            return true;
        }
        for (Map.Entry<Resource, Double> entry : s.stock.entrySet()) {
            if (entry.getKey() == null || entry.getKey() == Resource.D) {
                continue;
            }
            if (entry.getValue().doubleValue() + 0.5d >= amount) {
                return true;
            }
        }
        return false;
    }

    /**
     * 敌我力量对比（用于排序权重）：己方战力 / 敌方战力，夹在 [0.5, 2.0]。
     *
     * <p>力量 = 单位数 + 建筑数×2（粗粒度），己方越强 → 越敢造高价值单位。
     * 只影响打分，不影响硬判定。
     */
    public static float rwxEnemyPowerRatio(AIController ai) {
        if (ai == null) {
            return 1.0f;
        }
        try {
            int friendly = 0;
            int enemy = 0;
            com.corrodinggames.rts.game.units.BaseUnit[] all =
                    com.corrodinggames.rts.game.units.BaseUnit.bE.a();
            int size = Math.min(com.corrodinggames.rts.game.units.BaseUnit.bE.size(),
                    all == null ? 0 : all.length);
            for (int i = 0; i < size; i++) {
                com.corrodinggames.rts.game.units.BaseUnit u = all[i];
                if (u == null || u.isDead || !u.isAlive()) {
                    continue;
                }
                int w = RwxFactoryKind.rwxIsBuilding(u) ? 2 : 1;
                if (u.team == null) {
                    continue;
                }
                if (u.team == ai || u.team.d(ai)) {
                    friendly += w;
                } else {
                    enemy += w;
                }
            }
            if (enemy <= 0) {
                return 2.0f;
            }
            float ratio = (float) friendly / (float) enemy;
            if (ratio < 0.5f) {
                return 0.5f;
            }
            if (ratio > 2.0f) {
                return 2.0f;
            }
            return ratio;
        } catch (Throwable ignored) {
            return 1.0f;
        }
    }

    /** 队伍资源快照的有效期（tick）。只影响打分，不影响真正扣费。 */
    private static final long SNAPSHOT_TTL = 20L;

    /** 收入折算窗口（tick）。用近期收入补足当前库存，避免「暂时买不起」被永久判死刑。 */
    private static final long INCOME_WINDOW_TICKS = 60L;

    private static final HashMap<Integer, Snapshot> SNAPSHOTS = new HashMap<Integer, Snapshot>();
    private static int costLogs = 0;
    /** RWX：COST 诊断的 tick 分档起点（每 3000 tick 重置 costLogs，覆盖整局）。 */
    private static long rwxCostLogTickBucket = -3000L;
    /** RWX：建造者时间降权诊断的 tick 分档与每档条数（每 3000 tick 最多 16 条）。 */
    private static long rwxDecayLogTickBucket = -3000L;
    private static int rwxDecayLogs = 0;

    /** 模组重载后 Resource 对象会被替换，必须清掉按对象身份缓存的快照。 */
    public static void invalidateCache() {
        synchronized (SNAPSHOTS) {
            SNAPSHOTS.clear();
        }
        costLogs = 0;
        rwxCostLogTickBucket = -3000L;
        rwxDecayLogTickBucket = -3000L;
        rwxDecayLogs = 0;
    }

    /** RWX 2026-12-23：建造者时间降权诊断，按 tick 分档限流（RWX_AI_BUILDER_DECAY）。 */
    private static void rwxLogBuilderDecay(AIController ai, long tick, float weight) {
        if (tick < rwxDecayLogTickBucket || tick >= rwxDecayLogTickBucket + 3000L) {
            rwxDecayLogTickBucket = tick;
            rwxDecayLogs = 0;
        }
        if (rwxDecayLogs >= 16) {
            return;
        }
        rwxDecayLogs++;
        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_BUILDER_DECAY team=" + ai.teamId
                + " tick=" + tick
                + " builders=" + ai.rwxBuilderCount(tick)
                + " weight=" + String.format("%.3f", Float.valueOf(weight)));
    }

    private static final class Snapshot {
        final long tick;
        final double credits;
        final double creditIncome;
        final HashMap<Resource, Double> stock = new HashMap<Resource, Double>();
        final HashMap<Resource, Double> income = new HashMap<Resource, Double>();

        Snapshot(long tick, double credits, double creditIncome) {
            this.tick = tick;
            this.credits = credits;
            this.creditIncome = creditIncome;
        }
    }

    /**
     * 一次造价评估的结果。weight 只用于打分/抽取，affordable 才是硬门槛。
     *
     * <p>RWX：JFR 采样显示对局运行期 {@code new Cost} 是最大的分配来源（AiEconomy.evaluate 每次
     * 选兵种都会调）。Cost 只在 evaluate 内部被同步读取、从不被调用方长期持有，所以改为
     * 每线程复用一个可变实例（见 {@link #evaluate}），不再每次分配。
     */
    public static final class Cost {
        public double creditCost;
        public double creditStock;
        public double creditDeficit;
        public double customDeficit;
        public double localDeficit;
        public double burden;
        public boolean affordable;
        public float weight;

        Cost() {
        }

        Cost(double creditCost, double creditStock, double creditDeficit,
             double customDeficit, double localDeficit, double burden,
             boolean affordable, float weight) {
            rwxSet(creditCost, creditStock, creditDeficit, customDeficit, localDeficit,
                    burden, affordable, weight);
        }

        Cost rwxSet(double creditCost, double creditStock, double creditDeficit,
                    double customDeficit, double localDeficit, double burden,
                    boolean affordable, float weight) {
            this.creditCost = creditCost;
            this.creditStock = creditStock;
            this.creditDeficit = creditDeficit;
            this.customDeficit = customDeficit;
            this.localDeficit = localDeficit;
            this.burden = burden;
            this.affordable = affordable;
            this.weight = weight;
            return this;
        }
    }

    /** 每线程一个复用的 Cost 结果对象（evaluate 返回值只保证在下一次同线程 evaluate 前有效）。 */
    private static final ThreadLocal<Cost> RWX_COST_SCRATCH = new ThreadLocal<Cost>() {
        @Override
        protected Cost initialValue() {
            return new Cost();
        }
    };

    private static Cost rwxCost(double creditCost, double creditStock, double creditDeficit,
                                double customDeficit, double localDeficit, double burden,
                                boolean affordable, float weight) {
        return RWX_COST_SCRATCH.get().rwxSet(creditCost, creditStock, creditDeficit,
                customDeficit, localDeficit, burden, affordable, weight);
    }

    private static Snapshot snapshot(AIController ai, long tick) {
        Integer key = Integer.valueOf(ai.teamId);
        synchronized (SNAPSHOTS) {
            Snapshot cached = SNAPSHOTS.get(key);
            if (cached != null && tick - cached.tick >= 0 && tick - cached.tick < SNAPSHOT_TTL) {
                return cached;
            }
        }
        Snapshot s = new Snapshot(tick, ai.credits, Math.max(0.0d, ai.b(Resource.D)));
        try {
            StoredResources sr = ai.getCustomResources();
            if (sr != null) {
                Object[] arr = sr.b.a();
                for (int i = 0; i < sr.b.size; i++) {
                    StoredResourceEntry e = (StoredResourceEntry) arr[i];
                    if (e != null && e.a != null && e.b > 0.0d) {
                        s.stock.put(e.a, Double.valueOf(e.b));
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            for (Object o : Resource.f()) {
                Resource r = (Resource) o;
                if (r == null) {
                    continue;
                }
                int rate = ai.b(r);
                if (rate > 0) {
                    s.income.put(r, Double.valueOf(rate));
                }
            }
        } catch (Throwable ignored) {
        }
        synchronized (SNAPSHOTS) {
            SNAPSHOTS.put(key, s);
        }
        return s;
    }

    /**
     * 自定义资源的经济权重。{@code valueInStats=0} 表示该资源不参与展示统计，
     * 但它仍然是真实造价，所以最低仍按 1 倍处理；只把 1 以上的值当作"更贵"的信号。
     */
    public static double resourceWeight(Resource resource) {
        if (resource == null) {
            return 1.0d;
        }
        float value = resource.b();
        if (value <= 0.0f) {
            return 1.0d;
        }
        if (value < 0.5f) {
            return 0.5d;
        }
        if (value > 4.0f) {
            return 4.0d;
        }
        return value;
    }

    /** 纯数学部分：成本相对「库存 + 近期收入」的压力，越大越该降权。 */
    public static double rwxWeightForBudget(double cost, double stock, double income) {
        return rwxWeightForBudget(cost, stock, income, 1.0d);
    }

    /**
     * 带分母下限的版本。{@code budgetFloor} 传队伍总预算的一部分，
     * 避免「库存/收入恰好为 0」时分母被钳到 1、burden 变成绝对造价、权重打到地板。
     */
    public static double rwxWeightForBudget(double cost, double stock, double income,
                                            double budgetFloor) {
        if (cost <= 0.0d) {
            return 1.0d;
        }
        double available = Math.max(Math.max(1.0d, budgetFloor), Math.max(0.0d, stock)
                + Math.max(0.0d, income) * INCOME_WINDOW_TICKS);
        return 1.0d / (1.0d + cost / available);
    }

    /** 纯数学部分：缺口，永远不为负。 */
    public static double rwxDeficitFor(double cost, double stock) {
        if (cost <= 0.0d) {
            return 0.0d;
        }
        return Math.max(0.0d, cost - Math.max(0.0d, stock));
    }

    /**
     * 资源记账口：全局资源走队伍库存；本地资源有等效全局资源时走队伍库存，
     * 否则走 builder 自己的库存；没有 builder 时无法知道，按"由生产建筑承担"跳过。
     */
    private static double stockOf(Snapshot s, AIController ai, BaseUnit builder, Resource r) {
        Resource account = accountFor(r);
        if (account != null) {
            Double v = s.stock.get(account);
            return v == null ? ai.c(account) : v.doubleValue();
        }
        if (builder != null) {
            return builder.a(r);
        }
        return -1.0d;
    }

    private static double incomeOf(Snapshot s, AIController ai, Resource r) {
        Resource account = accountFor(r);
        if (account == null) {
            return 0.0d;
        }
        Double v = s.income.get(account);
        return v == null ? Math.max(0.0d, ai.b(account)) : v.doubleValue();
    }

    /** equivalentGlobalResourceForAI：本地资源映射到的全局资源。 */
    private static Resource accountFor(Resource r) {
        if (r == null) {
            return null;
        }
        if (r.t) {
            return r;
        }
        return r.v;
    }

    /** 评估一个单位的真实造价。builder 为 null 时只评估队伍级资源。 */
    public static Cost evaluate(AIController ai, UnitType type, int queue, BaseUnit builder, long tick) {
        if (ai == null || type == null) {
            return rwxCost(0.0d, 0.0d, 0.0d, 0.0d, 0.0d, 0.0d, true, 1.0f);
        }
        UnitPrice price;
        try {
            price = type.d(queue);
        } catch (Throwable ignored) {
            price = null;
        }
        if (price == null || price.c()) {
            return rwxCost(0.0d, 0.0d, 0.0d, 0.0d, 0.0d, 0.0d, true, 1.0f);
        }
        Snapshot s = snapshot(ai, tick);

        double creditCost = Math.max(0, price.b);
        double creditDeficit = rwxDeficitFor(creditCost, s.credits);
        double burden = creditCost / Math.max(1.0d, Math.max(0.0d, s.credits)
                + Math.max(0.0d, s.creditIncome) * INCOME_WINDOW_TICKS);
        double customDeficit = 0.0d;
        double localDeficit = 0.0d;

        // RWX：队伍总预算做分母下限。否则某种自定义资源库存/收入恰好为 0 时，
        // burden 会等于该资源的绝对造价（实测 6000~33 万），权重直接打到地板 0.04 ——
        // 表现就是「队伍明明很有钱(resBudget=16 万)，却几乎不出需要该资源的高价值单位」。
        // 这里只保住「想去造」的抽取权重，真正能不能造仍由 affordable / rwxCanStart
        // 逐资源硬否决，不会凭空造出买不起的单位。
        double budgetFloor = Math.max(1.0d, rwxResourceBudget(ai) * 0.05d);
        if (price.k != null && price.k.b.size > 0) {
            Object[] arr = price.k.b.a();
            for (int i = 0; i < price.k.b.size; i++) {
                StoredResourceEntry e = (StoredResourceEntry) arr[i];
                if (e == null || e.a == null || e.b <= 0.0d) {
                    continue;
                }
                double weight = resourceWeight(e.a);
                double stock = stockOf(s, ai, builder, e.a);
                if (stock < 0.0d) {
                    continue; // 本地资源，由 builder 承担；没有 builder 时不猜
                }
                customDeficit += rwxDeficitFor(e.b, stock) * weight;
                // 用带 floor 的同款公式：1/(1+cost/available)，与 credits 口径一致；
                // 缺资源时不再因为分母=1 让 burden 爆炸到绝对造价。
                burden += weight * (1.0d / rwxWeightForBudget(e.b, stock,
                        incomeOf(s, ai, e.a), budgetFloor) - 1.0d);
            }
        }

        if (builder != null) {
            localDeficit += rwxDeficitFor(price.c, builder.currentEnergy);
            localDeficit += rwxDeficitFor(price.d, builder.currentHealth);
            localDeficit += rwxDeficitFor(price.e, builder.shield);
            localDeficit += rwxDeficitFor(price.f, builder.ammo);
            burden += price.c / Math.max(1.0d, builder.currentEnergy);
            burden += price.d / Math.max(1.0d, builder.currentHealth);
            burden += price.e / Math.max(1.0d, builder.shield);
            burden += price.f / Math.max(1.0d, builder.ammo);
        }

        boolean affordable;
        if (builder != null) {
            try {
                affordable = price.b(builder);
            } catch (Throwable ignored) {
                affordable = false;
            }
        } else {
            affordable = creditDeficit <= 0.0d && customDeficit <= 0.0d;
        }

        double w = 1.0d / (1.0d + burden);
        if (creditDeficit > 0.0d || customDeficit > 0.0d || localDeficit > 0.0d) {
            w *= 0.45d;
        }
        if (w < 0.04d) {
            w = 0.04d;
        } else if (w > 1.35d) {
            w = 1.35d;
        }
        return rwxCost(creditCost, s.credits, creditDeficit, customDeficit, localDeficit,
                burden, affordable, (float) w);
    }

    /** 高价值/自定义资源/海军单位权重修正开关（默认开；-Drwx.valueWeight=false 关）。 */
    private static final boolean RWX_VALUE_WEIGHT = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_VALUE_WEIGHT", "rwx.valueWeight", true);
    /** 地图水面占比调整海军兵种权重（-Drwx.terrainShare=false 关）。 */
    private static final boolean RWX_TERRAIN_SHARE = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_TERRAIN_SHARE", "rwx.terrainShare", true);

    /**
     * RWX 2026-12-20（用户要求）：**随时间给高造价单位加权**——每 5000 tick 权重 +1，最高 +3。
     * 起因：「AI 还是不愿意造（高价值单位）」。高造价 = equiv >= 1000 或带自定义资源。
     * 开关 RWX_AI_VALUE_TIME_WEIGHT（默认开）。
     */
    private static final boolean RWX_VALUE_TIME_WEIGHT = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_VALUE_TIME_WEIGHT", "rwx.valueTimeWeight", true);
    /** 加权步长（tick）：每 5000 tick +1。 */
    private static final long RWX_VALUE_TIME_WEIGHT_STEP = 5000L;
    /** 加权上限：+3。 */
    private static final int RWX_VALUE_TIME_WEIGHT_MAX = 3;

    /**
     * RWX：缺资源 → 优先造能产该资源的建筑。
     *
     * <p>实测（gid=974587617）：高价值海军单位（弩级战舰/通用级巡洋舰/从军级战舰等）
     * 造价的 credits=0、几乎全在自定义资源，且各阵营的该资源库存天天见底 →
     * `findFactoryForUnitType` 的 `canAfford` 永远 false → 高价值海军“从没被造过”。
     * 这里两件事：
     * <ol>
     *   <li>记录「当前高价值海军需要哪种资源」：对 WATER 且含自定义资源的单位，
     *       若队伍库存低于其需求，把该资源记为 needed（静态集合，随 tick 刷新）；</li>
     *   <li>对建筑：若它的 `generationTemplate` 产出 needed 里的资源 → 权重 ×2.2，
     *       让 AI 先造产这种资源的建筑（矿场/工厂），攒够资源后高价值海军才造得出。</li>
     * </ol>
     * 开关 RWX_AI_RES_PRODUCER（默认开，-Drwx.resProducer=false 关）。
     */
    private static final boolean RWX_RES_PRODUCER = io.github.rwx.probe.RwxFlags.isOnDefault(
            "RWX_AI_RES_PRODUCER", "rwx.resProducer", true);
    /** needed 资源集合的缓存：队 → 集合；随 tick 刷新（每 20 tick 重算）。 */
    private static final java.util.Map<AIController, Object[]> RWX_NEEDED = new java.util.WeakHashMap<AIController, Object[]>();

    /** 把「高价值海军需要却缺的资源」记进集合（按队缓存 20 tick）。 */
    private static java.util.HashSet<Resource> rwxNeededResources(AIController ai, long tick) {
        Object[] cached;
        synchronized (RWX_NEEDED) {
            cached = RWX_NEEDED.get(ai);
        }
        if (cached != null && tick - (Long) cached[1] < 20L) {
            @SuppressWarnings("unchecked")
            java.util.HashSet<Resource> s = (java.util.HashSet<Resource>) cached[0];
            return s;
        }
        java.util.HashSet<Resource> need = new java.util.HashSet<Resource>();
        try {
            Snapshot s = snapshot(ai, tick);
            // RWX 2026-12-20：**不再遍历单位注册表（UnitTypeEnum.ae）**——只遍历本队工厂可产的单位。
            java.util.ArrayList<UnitType> rwxPool = ai == null ? null : ai.rwxFactoryBuildableUnits();
            if (rwxPool == null) {
                rwxPool = new java.util.ArrayList<UnitType>();
            }
            for (UnitType t : rwxPool) {
                if (t == null || !(t instanceof CustomUnitConfig)) {
                    continue;
                }
                UnitPrice p;
                try {
                    p = t.d(1);
                } catch (Throwable ignored) {
                    continue;
                }
                if (p == null || p.k == null || p.k.b.size == 0) {
                    continue;
                }
                BaseUnit proto = BaseUnit.getPrototypeForUnitType(t);
                boolean water = proto != null
                        && proto.getMovementType() == com.corrodinggames.rts.game.units.UnitMovementType.WATER;
                if (!water) {
                    continue;
                }
                Object[] arr = p.k.b.a();
                for (int i = 0; i < p.k.b.size; i++) {
                    StoredResourceEntry e = (StoredResourceEntry) arr[i];
                    if (e == null || e.a == null || e.b <= 0.0d) {
                        continue;
                    }
                    Resource r = accountFor(e.a);
                    if (r == null) {
                        continue;
                    }
                    Double have = s.stock.get(r);
                    if (have == null || have.doubleValue() < e.b) {
                        need.add(r);
                    }
                }
            }
        } catch (Throwable ignored) {
            // 保守：出错时不做加权
        }
        synchronized (RWX_NEEDED) {
            RWX_NEEDED.put(ai, new Object[]{need, tick});
        }
        return need;
    }

    /** 这个建筑产不产「当前缺的资源」：产 → true。 */
    private static boolean rwxProducesNeeded(UnitType type, java.util.HashSet<Resource> need) {
        if (type == null || need.isEmpty() || !(type instanceof CustomUnitConfig)) {
            return false;
        }
        UnitPrice gen = ((CustomUnitConfig) type).generationTemplate;
        if (gen == null || gen.k == null || gen.k.b.size == 0) {
            return false;
        }
        Object[] arr = gen.k.b.a();
        for (int i = 0; i < gen.k.b.size; i++) {
            StoredResourceEntry e = (StoredResourceEntry) arr[i];
            if (e == null || e.a == null || e.b <= 0.0d) {
                continue;
            }
            Resource r = accountFor(e.a);
            if (r != null && need.contains(r)) {
                return true;
            }
        }
        return false;
    }

    /** 该造价里是否含自定义资源（price.k 有正数条目）。 */
    private static boolean rwxHasCustomResource(UnitPrice price) {
        if (price == null || price.k == null || price.k.b.size <= 0) {
            return false;
        }
        Object[] arr = price.k.b.a();
        for (int i = 0; i < price.k.b.size; i++) {
            StoredResourceEntry e = (StoredResourceEntry) arr[i];
            if (e != null && e.b > 0.0d) {
                return true;
            }
        }
        return false;
    }

    /** 单位是不是资源建筑。两种标记任一成立都算。 */
    public static boolean rwxProducesResource(UnitType type) {
        if (type == null) {
            return false;
        }
        if (type.n()) {
            return true;
        }
        return type instanceof CustomUnitConfig && ((CustomUnitConfig) type).resourceRate > 0.0f;
    }

    /**
     * 建造/出兵权重乘数。造价压力来自全部资源，资源建筑加成也看真实收入，
     * 不再只看 credits。这个逻辑现在默认生效，不再需要隐藏开关。
     */
    public static float rwxPriorityMultiplier(AIController ai, UnitType type, int queue,
                                              BaseUnit builder, long tick) {
        // RWX 2026-12-23：建造者锁——本方建造者数超过本方全部存活单位数的 1/4 时，
        // 建造者类型（useAsBuilder）的建造/出兵权重直接降为 0（不参与任何加权/加成）。
        if (type != null && ai != null && AIController.isBuilderType(type)
                && ai.rwxIsBuilderLocked(tick)) {
            return 0.0f;
        }
        Cost cost = evaluate(ai, type, queue, builder, tick);
        float mult = cost.weight;
        Snapshot s = snapshot(ai, tick);
        // RWX：高价值 / 自定义资源 / 海军单位权重修正。
        // 实测 RWX_AI_COST：weight = 1/(1+burden) 随价格单调递减——aaBeamGunship(6000) 0.180、
        // fireBee(12000) 0.112、mechFlyingTakeoff(8000) 0.150，而 helicopter(650) 0.860。
        // 贵单位抽中概率与价格成反比，AI 几乎不出高价值单位。这里按「等价造价」把地板抬起来，
        // 不再让贵 = 权重低；买不起仍然由 affordable/rwxCanStart 硬否决，不影响真实扣费。
        if (type != null && RWX_VALUE_WEIGHT) {
            UnitPrice vwPrice = null;
            try {
                vwPrice = type.d(queue <= 0 ? 1 : queue);
            } catch (Throwable ignored) {
                vwPrice = null;
            }
            if (vwPrice != null) {
                double equiv = Math.max(0, vwPrice.b);
                boolean customRes = rwxHasCustomResource(vwPrice);
                if (customRes) {
                    // 自定义资源单位：单独给地板（模组里常写成 credits=0 配自定义资源，不看等价造价）
                    mult *= 1.5f;
                    if (mult < 0.35f) {
                        mult = 0.35f;
                    }
                    // RWX：高价值/自定义资源单位的排序权重还要看敌我力量对比——
                    // 己方强于敌方(ratio↑) 更敢造；劣势时收敛一点（0.5~2.0，只影响排序，不影响硬判）。
                    mult *= rwxEnemyPowerRatio(ai);
                }
                if (equiv >= 1000.0d) {
                    // 高价值地板：1200 -> 0.42，4000 -> 0.60，封顶 0.75
                    float floor = 0.35f + 0.30f * (float) Math.min(1.0d, equiv / 4000.0d);
                    if (mult < floor) {
                        mult = floor;
                    }
                }
                // RWX 2026-12-20：**随时间给高造价单位加权**——每 5000 tick 权重 +1，最高 +3。
                // （在 clamp 之后应用，见下面 rwxTimeWeight——否则会被 mult>2.5 上限夹掉。）
                // 「高造价」= equiv >= 1000 或带自定义资源（credits=0 配自定义资源的模组单位）。
                // 海军单位：额外 +30%。用原型（getMovementType 是 public）判 WATER 类型。
                BaseUnit vwProto = BaseUnit.getPrototypeForUnitType(type);
                com.corrodinggames.rts.game.units.UnitMovementType rwxMt =
                        vwProto == null ? null : vwProto.getMovementType();
                boolean rwxIsWaterUnit = rwxMt == com.corrodinggames.rts.game.units.UnitMovementType.WATER;
                boolean rwxIsAirUnit = rwxMt == com.corrodinggames.rts.game.units.UnitMovementType.AIR;
                if (rwxIsWaterUnit) {
                    mult *= 1.3f;
                    // 地图水面占比越大，海军兵种越值得造（0.7 ~ 1.5，与建造侧同一口径）。
                    if (RWX_TERRAIN_SHARE) {
                        mult *= io.github.rwx.ai.RwxMapTerrainStats.navalUnitWeight();
                    }
                } else if (RWX_TERRAIN_SHARE) {
                    // RWX：水多图的陆降海升——地图水面够多（≥15%）时，陆地兵种长期按 0.7 降权，
                    // 把出兵预算让给海军。水面占比是地图的客观条件，造出海军工厂也不改变它
                    // （2026-12-19 用户要求：不再以「有没有海军工厂」为前提）。
                    // 2026-12-19 补充：空军在海图上也有用（跨海打击 / 空中压制），对空军的惩罚要低：
                    // 空军只 ×0.95（几乎不降），陆地/悬停/贴地 ×0.7，海军不受此影响（已在上面加权）。
                    float rwxWater = io.github.rwx.ai.RwxMapTerrainStats.waterFraction();
                    if (rwxWater >= 0.15f) {
                        mult *= rwxIsAirUnit ? 0.95f : 0.7f;
                    }
                }
            }
        }
        if (rwxProducesResource(type)) {
            double income = s.creditIncome;
            for (Map.Entry<Resource, Double> e : s.income.entrySet()) {
                income += e.getValue().doubleValue() * resourceWeight(e.getKey());
            }
            if (income < 300.0d) {
                mult *= 1.8f;
            } else if (income < 1000.0d) {
                mult *= 1.4f;
            }
        }
        // RWX：缺某种自定义资源时，优先造能产这种资源的建筑。
        // 起因：安东星的 轻工ATS/重工ATS 要 银狮，而 银狮 只能由 ATS矿场(+2000)、
        // 动力甲工厂(+200)、生产线 产出。开局 银狮=0 时 AI 只盯着工厂，每轮都因
        // 「买不起」失败（真机实测 47 次 action-unavailable），从不先去造矿场，
        // 于是永远没有工厂 → 永远不出兵。这条规则与阵营名无关：谁能让缺的资源
        // 有进账，就先造谁。
        if (type instanceof CustomUnitConfig) {
            UnitPrice gen = ((CustomUnitConfig) type).generationTemplate;
            if (gen != null && gen.k != null && gen.k.b.size > 0) {
                Object[] genArr = gen.k.b.a();
                for (int gi = 0; gi < gen.k.b.size; gi++) {
                    StoredResourceEntry ge = (StoredResourceEntry) genArr[gi];
                    if (ge == null || ge.a == null || ge.b <= 0.0d) {
                        continue;
                    }
                    Resource account = accountFor(ge.a);
                    if (account == null) {
                        continue;
                    }
                    Double have = s.stock.get(account);
                    if (have == null || have.doubleValue() <= 0.0d) {
                        mult *= 2.5f;
                        break;
                    }
                }
                // RWX：缺「高价值海军要用的资源」时，给能产该资源的建筑额外加权，
                // 让 AI 先造矿场/工厂把资源攒起来（否则 canAfford 永远 false）。
                if (RWX_RES_PRODUCER && ai != null) {
                    mult *= rwxProducesNeeded(type, rwxNeededResources(ai, tick)) ? 2.2f : 1.0f;
                }
            }
        }
        // RWX：对局经验库只在这里施加影响 —— 把历史上"赢的那几局爱造的兵"加权。
        // adviceFor 内部按 (地图,难度) 缓存，对局中只读，不改任何游戏状态，
        // 因此不会破坏锁步确定性；-Drwx.aiLearn=0 可整体关掉。
        if (type != null && io.github.rwx.ai.learn.AiExperience.enabled()) {
            try {
                com.corrodinggames.rts.gameFramework.GameEngine engine =
                        com.corrodinggames.rts.gameFramework.GameEngine.getInstance();
                if (engine != null) {
                    io.github.rwx.ai.learn.AiExperienceAdvice advice =
                            io.github.rwx.ai.learn.AiExperience.adviceFor(
                                    engine.getCurrentMapPath(),
                                    io.github.rwx.ai.learn.AiExperienceRecorder.difficultyName(engine));
                    mult *= (float) advice.unitWeight(type.getUnitTypeDescriptionShort());
                }
            } catch (Throwable ignored) {
                // 经验库出问题就当没有建议，保持原有权重
            }
        }
        if (mult < 0.02f) {
            mult = 0.02f;
        } else if (mult > 2.5f) {
            mult = 2.5f;
        }
        // RWX 2026-12-20（用户要求）：**随时间给高造价单位加权**——每 5000 tick 权重 +1，最高 +3。
        // 放在 clamp(≤2.5) 之后再加，否则会被上限夹掉。高造价 = 等价造价 equiv>=1000 或带自定义资源。
        if (RWX_VALUE_TIME_WEIGHT && type != null && tick > 0) {
            try {
                int steps = (int) Math.min((long) RWX_VALUE_TIME_WEIGHT_MAX, tick / RWX_VALUE_TIME_WEIGHT_STEP);
                if (steps > 0) {
                    UnitPrice twPrice = type.d(queue <= 0 ? 1 : queue);
                    boolean twCustom = twPrice != null && rwxHasCustomResource(twPrice);
                    double twEquiv = twPrice == null ? 0.0d : Math.max(0.0d, twPrice.b);
                    // RWX 2026-12-20：**建造者/建筑不享受「高造价时间加权」**——实测建造者（MC基地A、
                    // 星际港口、安东星基地，useAsBuilder=true、credits=0+自定义资源）被当成「高造价」，
                    // 权重被推高到 3.525，后期抽签疯狂抽到建造者 → 「后期只出建造者」。
                    // 建造者 = type.m()（useAsBuilder）；建筑 = type.isBuildingUnit()。
                    boolean twBuilder = AIController.isBuilderType(type);
                    boolean twBuilding = false;
                    try {
                        twBuilding = type.isBuildingUnit();
                    } catch (Throwable ignored) {
                    }
                    if (!twBuilder && !twBuilding && (twCustom || twEquiv >= 1000.0d)) {
                        mult += steps;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        // RWX 2026-12-23（用户要求）：**建造者随时间百分比降权**——平时即生效，不只在 1/4 占比锁命中时。
        // tick 越高降得越狠，到 15000 tick 降到 ×0.25（降 75%），解决「工厂后期只反复产 MCV/建造者」；
        // 仅当本队建造者数 < 10 时反向提权（×1.5），保证建造者不足时能补上。
        // 放在 clamp 与时间加权之后、COST 日志之前：不被 2.5 上限夹掉，日志也反映最终权重；
        // 锁命中时开头已 return 0，不会再乘这里（避免 builders<10 的提权把锁顶开）。
        if (type != null && ai != null && AIController.isBuilderType(type)) {
            float timeWeight = ai.rwxBuilderTimeWeight(tick);
            mult *= timeWeight;
            rwxLogBuilderDecay(ai, tick, timeWeight);
        }
        // RWX：原限流 costLogs<40 是全局一次性——开局 40 条打完就再也没有 COST/NEED 输出，
        // 后期（tick 数千之后）的资源/权重完全看不到（实测 15:53 那局 tick>=5000 时 0 条）。
        // 改成「按 tick 分档」：每个 3000 tick 窗口有 40 条额度，能覆盖整局。
        if (tick < rwxCostLogTickBucket || tick >= rwxCostLogTickBucket + 3000L) {
            rwxCostLogTickBucket = tick;
            costLogs = 0;
        }
        if (costLogs < 40 && type != null && ai != null) {
            costLogs++;
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_COST " + type.getUnitTypeDescriptionShort()
                    + " credits=" + (int) cost.creditCost + "/" + (int) cost.creditStock
                    + " resBudget=" + (int) rwxResourceBudget(ai)
                    + " customDeficit=" + (int) cost.customDeficit
                    + " burden=" + (int) (cost.burden * 100) + "%"
                    + " weight=" + String.format("%.3f", Float.valueOf(mult)));
            // RWX：诊断——把该造价的每个自定义资源「需求 / 库存」打出来，
            // 核实 customDeficit 到底是需求本身大、还是库存见底 + 权重放大出来的。
            try {
                UnitPrice dp = type.d(queue <= 0 ? 1 : queue);
                if (dp != null && dp.k != null && dp.k.b.size > 0) {
                    Snapshot ds = snapshot(ai, tick);
                    StringBuilder sb = new StringBuilder();
                    Object[] darr = dp.k.b.a();
                    for (int di = 0; di < dp.k.b.size(); di++) {
                        StoredResourceEntry de = (StoredResourceEntry) darr[di];
                        if (de == null || de.a == null || de.b <= 0.0d) {
                            continue;
                        }
                        Resource dr = accountFor(de.a);
                        Double dstock = dr == null ? null : ds.stock.get(dr);
                        if (sb.length() > 0) sb.append(',');
                        sb.append(de.a.b == null ? "?" : de.a.b).append('=')
                          .append((long) de.b).append('/')
                          .append(dstock == null ? -1 : (long) dstock.doubleValue())
                          .append("x").append(String.format("%.1f", resourceWeight(de.a)));
                    }
                    if (sb.length() > 0) {
                        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_RES_NEED " + type.getUnitTypeDescriptionShort()
                                + " need/stock=[" + sb + "]");
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return mult;
    }

    /** 兼容旧调用：缺口 = credits + 自定义资源 + builder 本地资源。 */
    public static double rwxDeficit(AIController ai, UnitType type, int queue, long tick) {
        Cost cost = evaluate(ai, type, queue, null, tick);
        return cost.creditDeficit + cost.customDeficit + cost.localDeficit;
    }

    /** 兼容旧调用：按资源对象身份返回库存，不再用可碰撞的字符串名做键。 */
    public static HashMap<String, Double> rwxStock(AIController ai, long tick) {
        HashMap<String, Double> out = new HashMap<String, Double>();
        Snapshot s = snapshot(ai, tick);
        for (Map.Entry<Resource, Double> e : s.stock.entrySet()) {
            if (e.getKey() != null && e.getKey().b != null) {
                out.put(e.getKey().b, e.getValue());
            }
        }
        return out;
    }

    /**
     * 用在 {@code getRandomUnitTypeWithPrice(..., maxPrice)} 里的价格上限。
     * 自定义资源按模组定义的 valueInStats 折算成 credit 等价，不再只看 {@code price.b}。
     */
    public static int rwxCreditEquivalent(UnitType type, int queue) {
        if (type == null) {
            return 0;
        }
        UnitPrice price;
        try {
            price = type.d(queue);
        } catch (Throwable ignored) {
            return 0;
        }
        if (price == null) {
            return 0;
        }
        double total = Math.max(0, price.b);
        if (price.k != null && price.k.b.size > 0) {
            Object[] arr = price.k.b.a();
            for (int i = 0; i < price.k.b.size; i++) {
                StoredResourceEntry e = (StoredResourceEntry) arr[i];
                if (e != null && e.b > 0.0d) {
                    total += e.b * resourceWeight(e.a);
                }
            }
        }
        return (int) Math.ceil(total);
    }

    /** 是否留有 headroom 倍预算。headroom<1 只用于"高优先级可以稍微透支"的情况。 */
    public static boolean rwxHasBudgetFor(AIController ai, UnitType type, int queue,
                                          BaseUnit builder, long tick, double headroom) {
        if (ai == null || type == null) {
            return false;
        }
        UnitPrice price;
        try {
            price = type.d(queue);
        } catch (Throwable ignored) {
            return false;
        }
        if (price == null) {
            return true;
        }
        Snapshot s = snapshot(ai, tick);
        if (s.credits + 0.5d < Math.max(0, price.b) * headroom) {
            return false;
        }
        if (price.k != null && price.k.b.size > 0) {
            Object[] arr = price.k.b.a();
            for (int i = 0; i < price.k.b.size; i++) {
                StoredResourceEntry e = (StoredResourceEntry) arr[i];
                if (e == null || e.a == null || e.b <= 0.0d) {
                    continue;
                }
                double stock = stockOf(s, ai, builder, e.a);
                if (stock < 0.0d) {
                    continue;
                }
                if (stock + 0.5d < e.b * headroom) {
                    return false;
                }
            }
        }
        if (builder != null) {
            if (builder.currentEnergy + 0.5f < price.c * headroom
                    || builder.currentHealth + 0.5f < price.d * headroom
                    || builder.shield + 0.5f < price.e * headroom
                    || builder.ammo + 0.5d < price.f * headroom) {
                return false;
            }
        }
        return true;
    }

    private static int canStartLogs = 0;

    /**
     * 是否真的可以动工。自定义资源/本地资源不足一律否决；credits 只允许高优先级
     * 建筑在 20% 以内透支，避免旧版"有 1300 就开盖 8000 的楼"。
     */
    public static boolean rwxCanStart(AIController ai, UnitType type, int queue,
                                      BaseUnit builder, long tick, float priority) {
        Cost cost = evaluate(ai, type, queue, builder, tick);
        if (!cost.affordable) {
            if (cost.customDeficit > 0.0d || cost.localDeficit > 0.0d) {
                rwxLogCanStartNo(ai, type, tick, priority, cost, "resourse");
                return false;
            }
            if (priority < 0.8f || cost.creditDeficit > Math.max(1.0d, cost.creditCost * 0.2d)) {
                rwxLogCanStartNo(ai, type, tick, priority, cost, "credits");
                return false;
            }
        }
        double headroom;
        if (priority > 0.8f) {
            headroom = 0.6d;
        } else if (priority > 0.4f) {
            headroom = 0.8d;
        } else if (priority > 0.2f) {
            headroom = 1.0d;
        } else if (priority > 0.1f) {
            headroom = 1.2d;
        } else if (priority > 0.05f) {
            headroom = 1.5d;
        } else {
            headroom = 2.0d;
        }
        boolean ok = rwxHasBudgetFor(ai, type, queue, builder, tick, headroom);
        if (!ok) {
            rwxLogCanStartNo(ai, type, tick, priority, cost, "budget");
        }
        return ok;
    }

    /**
     * 「这一轮为什么没动工」的诊断。
     *
     * <p>以前拾起了候选、打了 pick，却什么都没发生——因为卡在 rwxCanStart 这里直接 return false，
     * 没有任何日志。安东星 AI 一栋楼建不出来、一个兵不出，排查时只能猜。现在把四个否决理由
     * 分清楚：resourse（自定义/本地资源不够）、credits、budget（留余量后预算不够）。
     */
    private static void rwxLogCanStartNo(AIController ai, UnitType type, long tick,
                                         float priority, Cost cost, String reason) {
        if (canStartLogs >= 60 || type == null) {
            return;
        }
        canStartLogs++;
        io.github.rwx.probe.RwxFullProbe.out("RWX_AI_CANSTART_NO reason=" + reason
                + " type=" + type.getUnitTypeDescriptionShort()
                + " team=" + (ai == null ? -1 : ai.teamId)
                + " tick=" + tick
                + " prio=" + String.format("%.2f", Float.valueOf(priority))
                + " affordable=" + cost.affordable
                + " customDeficit=" + (int) cost.customDeficit
                + " localDeficit=" + (int) cost.localDeficit
                + " credit=" + (int) cost.creditCost + "/" + (int) cost.creditStock);
    }
}
