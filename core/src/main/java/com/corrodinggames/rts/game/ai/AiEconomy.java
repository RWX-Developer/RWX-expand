package com.corrodinggames.rts.game.ai;

import com.corrodinggames.rts.game.units.BaseUnit;
import com.corrodinggames.rts.game.units.UnitType;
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
     * 队伍的加权资源总量：credits + 所有自定义资源 × 稀缺权重。
     *
     * <p>专门用来替换旧代码里写死的 {@code hasCredits(1200/1700/...30000)} 经济门槛。
     * <b>注意它只是「经济规模」的粗粒度判据</b>，不能拿一种资源抵另一种资源的债；
     * 真正能不能付得起仍然逐项判定（{@link #rwxHasBudgetFor} / {@link #evaluate}）。
     *
     * <p>{@link Resource#D} 是 credits 对应的资源，已单独计入，这里跳过避免重复。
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

    /** 用统一资源口径替代 {@code hasCredits(x)}。 */
    public static boolean rwxHasResourceBudget(AIController ai, double amount) {
        return rwxResourceBudget(ai) + 0.5d >= amount;
    }

    /** 队伍资源快照的有效期（tick）。只影响打分，不影响真正扣费。 */
    private static final long SNAPSHOT_TTL = 20L;

    /** 收入折算窗口（tick）。用近期收入补足当前库存，避免「暂时买不起」被永久判死刑。 */
    private static final long INCOME_WINDOW_TICKS = 60L;

    private static final HashMap<Integer, Snapshot> SNAPSHOTS = new HashMap<Integer, Snapshot>();
    private static int costLogs = 0;

    /** 模组重载后 Resource 对象会被替换，必须清掉按对象身份缓存的快照。 */
    public static void invalidateCache() {
        synchronized (SNAPSHOTS) {
            SNAPSHOTS.clear();
        }
        costLogs = 0;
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

    /** 一次造价评估的结果。weight 只用于打分/抽取，affordable 才是硬门槛。 */
    public static final class Cost {
        public final double creditCost;
        public final double creditStock;
        public final double creditDeficit;
        public final double customDeficit;
        public final double localDeficit;
        public final double burden;
        public final boolean affordable;
        public final float weight;

        Cost(double creditCost, double creditStock, double creditDeficit,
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
        }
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
        if (cost <= 0.0d) {
            return 1.0d;
        }
        double available = Math.max(1.0d, Math.max(0.0d, stock)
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
            return new Cost(0.0d, 0.0d, 0.0d, 0.0d, 0.0d, 0.0d, true, 1.0f);
        }
        UnitPrice price;
        try {
            price = type.d(queue);
        } catch (Throwable ignored) {
            price = null;
        }
        if (price == null || price.c()) {
            return new Cost(0.0d, 0.0d, 0.0d, 0.0d, 0.0d, 0.0d, true, 1.0f);
        }
        Snapshot s = snapshot(ai, tick);

        double creditCost = Math.max(0, price.b);
        double creditDeficit = rwxDeficitFor(creditCost, s.credits);
        double burden = creditCost / Math.max(1.0d, Math.max(0.0d, s.credits)
                + Math.max(0.0d, s.creditIncome) * INCOME_WINDOW_TICKS);
        double customDeficit = 0.0d;
        double localDeficit = 0.0d;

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
                burden += weight * e.b / Math.max(1.0d, Math.max(0.0d, stock)
                        + incomeOf(s, ai, e.a) * INCOME_WINDOW_TICKS);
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
        return new Cost(creditCost, s.credits, creditDeficit, customDeficit, localDeficit,
                burden, affordable, (float) w);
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
        Cost cost = evaluate(ai, type, queue, builder, tick);
        float mult = cost.weight;
        Snapshot s = snapshot(ai, tick);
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
                                    io.github.rwx.ai.learn.AiExperience.normalizeMapKey(
                                            engine.getCurrentMapPath()),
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
        if (costLogs < 40 && type != null && ai != null) {
            costLogs++;
            io.github.rwx.probe.RwxFullProbe.out("RWX_AI_COST " + type.getUnitTypeDescriptionShort()
                    + " credits=" + (int) cost.creditCost + "/" + (int) cost.creditStock
                    + " resBudget=" + (int) rwxResourceBudget(ai)
                    + " customDeficit=" + (int) cost.customDeficit
                    + " burden=" + (int) (cost.burden * 100) + "%"
                    + " weight=" + String.format("%.3f", Float.valueOf(mult)));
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
