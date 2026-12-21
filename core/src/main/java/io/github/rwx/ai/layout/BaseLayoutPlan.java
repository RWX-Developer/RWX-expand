package io.github.rwx.ai.layout;

import java.util.ArrayList;
import java.util.List;

/**
 * RWX AI v2：基地「先分区、后建造」的布局方案。
 *
 * <p>{@link BaseGridPlanner} 只负责「怎么在格子里排整齐」，每次调用都是无状态的；
 * 结果是同一个基地里经济、生产、防御建筑互相插队——先建的抢了好位置，后建的只能往外挤。
 * 本类把分区<strong>提前固化</strong>下来：
 *
 * <ol>
 *   <li><b>分区</b>：把基地切成网格后，按「到基地中心 / 到最近资源 / 到最近敌人」三个距离
 *       给每个网格算出经济、生产、防御、科技四种用途的分数，按配额一次性把用途钉死在网格上；</li>
 *   <li><b>预留</b>：某个用途的建筑只在自己的网格里找位置，不会侵占别人的区域；
 *       自己的区域满了才降级到「未分配网格」，再满才允许越界（保证 AI 不会因为分区而卡死建造）；</li>
 *   <li><b>稳定</b>：方案建一次缓存起来，基地没挪、地形没大变就复用，建筑摆放位置因此可预测。</li>
 * </ol>
 *
 * <p>与 {@link BaseGridPlanner} 一样不依赖引擎：地形、资源距离、敌人距离都通过 {@link Context} 询问，
 * 因此可以脱离游戏跑 {@link #selfTest()}。
 */
public final class BaseLayoutPlan {

    /** 没有分配到具体用途的网格：任何用途都可以用，作为分区满后的第一级降级。 */
    public static final int ROLE_ANY = -1;

    private static final int ROLE_COUNT = BaseGridPlanner.ROLE_COUNT;

    /** 引擎侧需要提供的信息。所有距离单位都是「格」。 */
    public interface Context {
        /** 该格是否不可建（阻挡 / 水面 / 越界）。 */
        boolean isBlocked(int tileX, int tileY);

        /** 到最近资源点（resourceRate>0 的单位）的距离，没有资源点返回很大的值。 */
        float resourceDistTiles(float tileX, float tileY);

        /** 到最近敌方单位的距离，没有敌人返回很大的值。 */
        float enemyDistTiles(float tileX, float tileY);

        /**
         * RWX：该格在「基地中心 → 敌人重心」方向上的投影（格）。
         * 正值 = 朝敌（前部），负值 = 背敌（后方）。默认 0 = 没有方向信息，
         * 此时前后分层退化为各向同性（旧行为），不会乱猜方向。
         */
        default float frontDepthTiles(float tileX, float tileY) {
            return 0.0f;
        }

        /**
         * RWX：盟友/友军（以及同一 AI 的其它基地）已经规划或占据的网格强度。
         * 0 = 无人认领；1 = 盟友分区已钉用途；2 = 盟友同类网格已成排/已认领。
         *
         * <p>这是<strong>软占用</strong>：不会把格子判成不可建（物理碰撞仍由引擎兜底），
         * 只是在分区打分和货架排序时把盟友网格往后放，避免两个同队 AI 把工厂/炮塔
         * 全挤到同一带、互相堵出入口。默认 0 = 旧行为。
         */
        default float allyGridPenaltyTiles(float tileX, float tileY) {
            return 0.0f;
        }

        /**
         * 盟友网格在该格钉的用途；-2 = 不知道，-1 = 未分配。默认 -2。
         * 用途相同时不算"抢地"：两家 AI 可以在同一带并排造同类建筑。
         */
        default int allyRoleAt(float tileX, float tileY) {
            return -2;
        }

        /**
         * RWX：某个工厂类别下所有子类建筑的 footprint 面积总和（格²）。
         * 默认 0 = 没有模组/原型信息，配额退回旧的固定百分比。
         */
        default int subtypeAreaTiles(int role) {
            return 0;
        }
    }

    /** 一个网格 + 钉在它上面的用途。 */
    public static final class Slot {
        public final BaseGridPlanner.Cell cell;
        public final int role;
        /** 该用途下这个网格的得分，越大越先被填充。 */
        public final float roleScore;
        public final float centerDistTiles;
        public final float resourceDistTiles;
        public final float enemyDistTiles;
        /** 盟友网格软占用强度，越大越应该让给盟友。 */
        public final float allyPenalty;
        /** 盟友在这个网格钉的用途，-2 = 未知。 */
        public final int allyRole;
        /** 各用途的原始得分，便于诊断"为什么这块地给了某个用途"。 */
        public final float[] roleScores;

        Slot(BaseGridPlanner.Cell cell, int role, float roleScore,
             float centerDistTiles, float resourceDistTiles, float enemyDistTiles,
             float allyPenalty, int allyRole, float[] roleScores) {
            this.cell = cell;
            this.role = role;
            this.roleScore = roleScore;
            this.centerDistTiles = centerDistTiles;
            this.resourceDistTiles = resourceDistTiles;
            this.enemyDistTiles = enemyDistTiles;
            this.allyPenalty = allyPenalty;
            this.allyRole = allyRole;
            this.roleScores = roleScores;
        }
    }

    /** 已经认领/建成的建筑落点，用来跟盟友的货架行对齐。 */
    public static final class Placement {
        public final int tileX;
        public final int tileY;
        public final int fw;
        public final int fh;
        public final String typeKey;

        Placement(int tileX, int tileY, int fw, int fh, String typeKey) {
            this.tileX = tileX;
            this.tileY = tileY;
            this.fw = Math.max(1, fw);
            this.fh = Math.max(1, fh);
            this.typeKey = typeKey;
        }
    }

    private final List<Slot> slots;
    private final int tileX0;
    private final int tileY0;
    private final int width;
    private final int height;
    private final int cellSize;
    private final float centerTileX;
    private final float centerTileY;
    /** 各用途分到的网格数，下标 = role。 */
    private final int[] roleCells = new int[ROLE_COUNT];
    /** 网格 → 已经在这块地里成排建造的建筑类型。保证并排的是同类建筑。 */
    private final java.util.HashMap<Long, String> typeOwners = new java.util.HashMap<Long, String>();
    /** 实际认领过的落点（含 footprint），供同队盟友网格做并排补位。 */
    private final List<Placement> placements = new ArrayList<Placement>();

    private BaseLayoutPlan(List<Slot> slots, int tileX0, int tileY0, int width, int height, int cellSize,
                           float centerTileX, float centerTileY) {
        this.slots = slots;
        this.tileX0 = tileX0;
        this.tileY0 = tileY0;
        this.width = width;
        this.height = height;
        this.cellSize = cellSize;
        this.centerTileX = centerTileX;
        this.centerTileY = centerTileY;
        for (Slot s : slots) {
            if (s.role >= 0 && s.role < ROLE_COUNT) {
                this.roleCells[s.role]++;
            }
        }
    }

    // ------------------------------------------------------------------
    // 建方案：一次分区
    // ------------------------------------------------------------------

    /**
     * 划分网格并一次性把用途钉死。
     *
     * @param centerTileX,centerTileY 基地中心（格坐标），用来算「离中心多远」
     */
    public static BaseLayoutPlan build(Context ctx, int tileX0, int tileY0, int width, int height,
                                       int cellSize, float centerTileX, float centerTileY) {
        BaseGridPlanner.TileProbe probe = new BaseGridPlanner.TileProbe() {
            @Override
            public boolean isBlocked(int tileX, int tileY) {
                return ctx.isBlocked(tileX, tileY);
            }
        };
        List<BaseGridPlanner.Cell> cells = BaseGridPlanner.partition(probe, tileX0, tileY0, width, height, cellSize);
        List<Slot> slots = new ArrayList<Slot>(cells.size());
        if (cells.isEmpty()) {
            return new BaseLayoutPlan(slots, tileX0, tileY0, width, height, cellSize, centerTileX, centerTileY);
        }
        int n = cells.size();
        float[] centerDist = new float[n];
        float[] resDist = new float[n];
        float[] enemyDist = new float[n];
        float[] frontDepth = new float[n];
        float[] allyPenalty = new float[n];
        int[] allyRole = new int[n];
        float[][] score = new float[ROLE_COUNT][n];
        for (int i = 0; i < n; i++) {
            BaseGridPlanner.Cell c = cells.get(i);
            float cx = c.x0 + (c.w * 0.5f);
            float cy = c.y0 + (c.h * 0.5f);
            centerDist[i] = (float) Math.hypot(cx - centerTileX, cy - centerTileY);
            resDist[i] = ctx.resourceDistTiles(cx, cy);
            enemyDist[i] = ctx.enemyDistTiles(cx, cy);
            frontDepth[i] = ctx.frontDepthTiles(cx, cy);
            // 盟友网格只做软占用：我们仍可在这里建，但不会优先抢盟友已经排好的地。
            allyPenalty[i] = Math.max(0.0f, ctx.allyGridPenaltyTiles(cx, cy));
            allyRole[i] = ctx.allyRoleAt(cx, cy);
        }
        // 基地等效半径 = 最远网格到中心的距离；前后分层按它缩放，
        // 小基地不会把「离敌 24 格」误当成前线、把工厂顶到炮塔位置。
        float baseRadiusTiles = 8.0f;
        for (int i = 0; i < n; i++) {
            if (cells.get(i).freeTiles > 0 && centerDist[i] > baseRadiusTiles) {
                baseRadiusTiles = centerDist[i];
            }
        }
        // 敌人方向是否可靠：只要有一个格子算出非零投影就认为可靠。
        boolean hasFront = false;
        for (int i = 0; i < n; i++) {
            if (frontDepth[i] != 0.0f) { hasFront = true; break; }
        }
        final float[] fd = frontDepth;
        for (int i = 0; i < n; i++) {
            BaseGridPlanner.Cell c = cells.get(i);
            for (int role = 0; role < ROLE_COUNT; role++) {
                score[role][i] = BaseGridPlanner.scoreRoleScaled(
                        role, centerDist[i], resDist[i], enemyDist[i], c.freeTiles, baseRadiusTiles);
                if (hasFront) {
                    score[role][i] += BaseGridPlanner.frontBonus(role, fd[i], baseRadiusTiles);
                }
                // 盟友已经认领的网格：分区自然让位；
                // 但如果盟友也是同一用途（例如两家的陆军工厂都在中前带），
                // 就不该把它当成"抢地"——否则我们的工厂会被挤去大后方，
                // 正确做法是按并排补位候选接在盟友那一排旁边。
                float effectiveAlly = allyPenalty[i];
                if (allyRole[i] == role) {
                    effectiveAlly *= 0.15f;
                }
                score[role][i] -= effectiveAlly * 18.0f;
            }
        }
        // 完全放不下任何东西的网格（全阻挡）直接标成 ANY，不占配额
        int[] quota = quotas(cells, resDist, cellSize, baseRadiusTiles, ctx);
        boolean[] taken = new boolean[n];
        int[] roleOf = new int[n];
        for (int i = 0; i < n; i++) {
            roleOf[i] = ROLE_ANY;
        }
        // 防御必须先挑：只在最外圈网格里选，再按"贴敌人一侧"排序。
        // 原来防御和普通用途一起按分数贪心，结果炮塔被塞在工厂中间，完全起不到外层屏障的作用。
        float maxCenter = 0.0f;
        for (int i = 0; i < n; i++) {
            if (cells.get(i).freeTiles <= 0) {
                continue;
            }
            if (centerDist[i] > maxCenter) {
                maxCenter = centerDist[i];
            }
        }
        final float outerThreshold = maxCenter * 0.60f;
        final float[] fc = centerDist;
        final float[] fe = enemyDist;
        Integer[] outerOrder = new Integer[n];
        int outerN = 0;
        for (int i = 0; i < n; i++) {
            if (!taken[i] && cells.get(i).freeTiles > 0 && centerDist[i] >= outerThreshold) {
                outerOrder[outerN++] = i;
            }
        }
        final int outerCount = outerN;
        final boolean rwxHasFront = hasFront;
        java.util.Arrays.sort(outerOrder, 0, outerCount, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                // 有敌人方向时，炮塔优先占「朝敌一侧」的外圈，而不是整圈平铺；
                // 没方向时才退回按最近敌人距离（旧行为）。
                if (rwxHasFront) {
                    int c = Float.compare(fd[b], fd[a]); // 投影越大越靠前
                    if (c != 0) return c;
                } else {
                    int c = Float.compare(fe[a], fe[b]); // 越贴敌人越优先
                    if (c != 0) return c;
                }
                // 同一前沿档位里，盟友没碰过的外圈先给炮塔；盟友已占的往后排。
                int allyCmp = Float.compare(allyPenalty[a], allyPenalty[b]);
                if (allyCmp != 0) return allyCmp;
                return Float.compare(fc[b], fc[a]);  // 再取更外围的
            }
        });
        for (int k = 0; k < quota[BaseGridPlanner.ROLE_DEFENSE] && k < outerCount; k++) {
            int i = outerOrder[k];
            taken[i] = true;
            roleOf[i] = BaseGridPlanner.ROLE_DEFENSE;
        }
        // 炮塔之后先给陆军工厂挑中前层，再安排后方/内部的经济、空军、海军和杂项。
        int[] assignOrder = {BaseGridPlanner.ROLE_PRODUCTION, BaseGridPlanner.ROLE_ECONOMY,
                BaseGridPlanner.ROLE_AIR_FACTORY, BaseGridPlanner.ROLE_NAVAL_FACTORY,
                BaseGridPlanner.ROLE_BUILDER_FACTORY, BaseGridPlanner.ROLE_BUILDER,
                BaseGridPlanner.ROLE_TECH};
        for (int role : assignOrder) {
            for (int k = 0; k < quota[role]; k++) {
                int best = -1;
                float bestScore = Float.NEGATIVE_INFINITY;
                for (int i = 0; i < n; i++) {
                    if (taken[i] || cells.get(i).freeTiles <= 0) {
                        continue;
                    }
                    if (score[role][i] > bestScore) {
                        bestScore = score[role][i];
                        best = i;
                    }
                }
                if (best < 0) {
                    break;
                }
                taken[best] = true;
                roleOf[best] = role;
            }
        }
        for (int i = 0; i < n; i++) {
            int role = roleOf[i];
            float roleScore = role >= 0 ? score[role][i] : 0.0f;
            float[] slotScores = new float[ROLE_COUNT];
            for (int roleIdx = 0; roleIdx < ROLE_COUNT; roleIdx++) {
                slotScores[roleIdx] = score[roleIdx][i];
            }
            slots.add(new Slot(cells.get(i), role, roleScore, centerDist[i], resDist[i], enemyDist[i],
                    allyPenalty[i], allyRole[i], slotScores));
        }
        return new BaseLayoutPlan(slots, tileX0, tileY0, width, height, cellSize, centerTileX, centerTileY);
    }

    /**
     * 各用途分几个网格。
     *
     * <p>RWX：模组原型可用时，按「该类工厂下面所有子类建筑 footprint 面积之和」的
     * 2～3 倍换算网格数：{@code wantCells ≈ ceil(area × factor / cellArea)}。
     * 例如 ROLE_PRODUCTION 下所有能造陆军单位的具体工厂都算陆军工厂子类。
     * factor 随基地半径在 2～3 之间插值，小基地偏紧凑、大基地偏宽松。
     *
     * <p>没有原型信息时退回旧百分比配额，保证纯逻辑测试和无模组场景行为不变。
     */
    private static int[] quotas(List<BaseGridPlanner.Cell> cells, float[] resDist,
                                int cellSize, float baseRadiusTiles, Context ctx) {
        int n = cells.size();
        boolean anyResource = false;
        for (int i = 0; i < n; i++) {
            if (resDist[i] < 48.0f) {
                anyResource = true;
                break;
            }
        }
        int[] area = new int[ROLE_COUNT];
        boolean hasArea = false;
        for (int role = 0; role < ROLE_COUNT; role++) {
            area[role] = Math.max(0, ctx.subtypeAreaTiles(role));
            if (area[role] > 0) {
                hasArea = true;
            }
        }
        int[] quota = new int[ROLE_COUNT];
        if (!hasArea) {
            quota[BaseGridPlanner.ROLE_ECONOMY] = anyResource ? Math.round(n * 0.22f) : 0;
            quota[BaseGridPlanner.ROLE_PRODUCTION] = Math.round(n * 0.22f);
            quota[BaseGridPlanner.ROLE_DEFENSE] = Math.round(n * 0.18f);
            quota[BaseGridPlanner.ROLE_AIR_FACTORY] = Math.round(n * 0.10f);
            quota[BaseGridPlanner.ROLE_NAVAL_FACTORY] = Math.round(n * 0.06f);
            // 建筑工厂/建造者默认不占固定配额：这类建筑在模组里通常靠 subtype area 动态分配；
            // 没有时给 0，避免凭空多出两个空分区挤掉真正的工厂。
        } else {
            float t = (baseRadiusTiles - 8.0f) / 32.0f;
            if (t < 0.0f) t = 0.0f;
            if (t > 1.0f) t = 1.0f;
            float factor = 2.0f + t;
            long cellArea = Math.max(1L, (long) cellSize * (long) cellSize);
            int[] want = new int[ROLE_COUNT];
            long totalWant = 0L;
            for (int role = 0; role < ROLE_COUNT; role++) {
                if (!anyResource && role == BaseGridPlanner.ROLE_ECONOMY) {
                    continue;
                }
                if (area[role] <= 0) {
                    continue;
                }
                want[role] = Math.max(1, (int) Math.ceil(area[role] * factor / cellArea));
                totalWant += want[role];
            }
            if (totalWant <= n) {
                for (int role = 0; role < ROLE_COUNT; role++) {
                    quota[role] = want[role];
                }
            } else {
                double scale = n / (double) totalWant;
                double[] fraction = new double[ROLE_COUNT];
                for (int role = 0; role < ROLE_COUNT; role++) {
                    double exact = want[role] * scale;
                    quota[role] = (int) Math.floor(exact);
                    fraction[role] = exact - quota[role];
                }
                int left = n;
                for (int role = 0; role < ROLE_COUNT; role++) {
                    left -= quota[role];
                }
                while (left > 0) {
                    int best = -1;
                    for (int role = 0; role < ROLE_COUNT; role++) {
                        if (want[role] > 0 && fraction[role] >= 0.0d
                                && (best < 0 || fraction[role] > fraction[best])) {
                            best = role;
                        }
                    }
                    if (best < 0) break;
                    quota[best]++;
                    fraction[best] = -1.0d;
                    left--;
                }
            }
        }
        if (n >= 4) {
            if (anyResource && quota[BaseGridPlanner.ROLE_ECONOMY] < 1) quota[BaseGridPlanner.ROLE_ECONOMY] = 1;
            if (quota[BaseGridPlanner.ROLE_PRODUCTION] < 1) quota[BaseGridPlanner.ROLE_PRODUCTION] = 1;
            if (quota[BaseGridPlanner.ROLE_DEFENSE] < 1) quota[BaseGridPlanner.ROLE_DEFENSE] = 1;
            if (quota[BaseGridPlanner.ROLE_AIR_FACTORY] < 1) quota[BaseGridPlanner.ROLE_AIR_FACTORY] = 1;
            if (quota[BaseGridPlanner.ROLE_NAVAL_FACTORY] < 1) quota[BaseGridPlanner.ROLE_NAVAL_FACTORY] = 1;
            // 大一点的地块给陆军工厂至少两个候选网格：一个生产区只有 1 格时，
            // 只要敌人方向或地形缓冲偏一点，整类工厂都会没地方放。
            if (n >= 8 && quota[BaseGridPlanner.ROLE_PRODUCTION] < 2) {
                quota[BaseGridPlanner.ROLE_PRODUCTION] = 2;
            }
        }
        int sum = 0;
        for (int role = 0; role < ROLE_COUNT; role++) {
            sum += quota[role];
        }
        // RWX：配额超出格子数时，原来 shrinkOrder 第一个削的是海军工厂，小基地（cells=9/16）
        // 会被削成 naval=0 → 该阵营永远没有海军工厂落点（实测 MC 阵营 team3/7：naval=0，
        // MC海军工厂3 被 pick 452/61 次但全部 no-location-audit-rejected + fallback-no-place，
        // 从未成功下发过建造令）。海军是长期战略需求（有水的图就该有），降为最后才削，
        // 且削完至少给 1 格保底（n>=4 时，保证该阵营有海军工厂落点）。
        boolean rwxHadNaval = quota[BaseGridPlanner.ROLE_NAVAL_FACTORY] > 0;
        if (sum > n) {
            int[] shrinkOrder = {
                    BaseGridPlanner.ROLE_TECH,
                    BaseGridPlanner.ROLE_DEFENSE,
                    BaseGridPlanner.ROLE_PRODUCTION,
                    BaseGridPlanner.ROLE_AIR_FACTORY,
                    BaseGridPlanner.ROLE_ECONOMY,
                    BaseGridPlanner.ROLE_NAVAL_FACTORY
            };
            int excess = sum - n;
            for (int i = 0; i < shrinkOrder.length && excess > 0; i++) {
                int role = shrinkOrder[i];
                int cut = Math.min(quota[role], excess);
                quota[role] -= cut;
                excess -= cut;
            }
            if (rwxHadNaval && n >= 4 && quota[BaseGridPlanner.ROLE_NAVAL_FACTORY] < 1) {
                // 保底 1 格：从当前最大的非海军配额里挪一格（科技/经济优先挪）
                for (int role : new int[]{BaseGridPlanner.ROLE_TECH, BaseGridPlanner.ROLE_ECONOMY,
                        BaseGridPlanner.ROLE_DEFENSE, BaseGridPlanner.ROLE_PRODUCTION}) {
                    if (quota[role] > 1) {
                        quota[role]--;
                        quota[BaseGridPlanner.ROLE_NAVAL_FACTORY] = 1;
                        break;
                    }
                }
                if (quota[BaseGridPlanner.ROLE_NAVAL_FACTORY] < 1) {
                    quota[BaseGridPlanner.ROLE_NAVAL_FACTORY] = 1;
                }
            }
        }
        int used = 0;
        for (int role = 0; role < ROLE_COUNT; role++) {
            used += quota[role];
        }
        quota[BaseGridPlanner.ROLE_TECH] += Math.max(0, n - used);
        return quota;
    }

    // ------------------------------------------------------------------
    // 取候选落点
    // ------------------------------------------------------------------

    /**
     * 给某用途的建筑产出候选落点，按「该用途得分高 → 货架序」排。
     *
     * @param includeAny       本用途的网格用完后，是否降级到未分配网格（{@link #ROLE_ANY}）
     * @param includeOtherRole 再进一步，是否允许侵占别的用途的网格（最后一档，调用方决定要不要用）
     */
    public List<BaseGridPlanner.Candidate> planFor(int role, int fw, int fh, int spacing,
                                                   boolean includeAny, boolean includeOtherRole) {
        List<BaseGridPlanner.Candidate> out = new ArrayList<BaseGridPlanner.Candidate>();
        appendRole(out, role, fw, fh, spacing);
        if (includeAny) {
            appendRole(out, ROLE_ANY, fw, fh, spacing);
        }
        if (includeOtherRole) {
            for (int other = 0; other < ROLE_COUNT; other++) {
                if (other == role) {
                    continue;
                }
                appendRole(out, other, fw, fh, spacing);
            }
        }
        return out;
    }

    private void appendRole(List<BaseGridPlanner.Candidate> out, int role, int fw, int fh, int spacing) {
        List<Slot> picked = new ArrayList<Slot>();
        for (Slot s : this.slots) {
            if (s.role == role) {
                picked.add(s);
            }
        }
        if (picked.size() > 1) {
            java.util.Collections.sort(picked, new java.util.Comparator<Slot>() {
                @Override
                public int compare(Slot a, Slot b) {
                    return Float.compare(b.roleScore, a.roleScore);
                }
            });
        }
        for (Slot s : picked) {
            // 从区块朝外的一条边起步、挨个往内排，留出靠中心一侧给主路。
            // 防御区因此天然落在基地最外围；其它区也不会从正中间插一栋楼把路截断。
            out.addAll(BaseGridPlanner.shelfPositionsFromOuterEdge(
                    s.cell, fw, fh, spacing, Integer.MAX_VALUE, this.centerTileX, this.centerTileY));
        }
    }

    // ------------------------------------------------------------------
    // 同类建筑成排：网格归属
    // ------------------------------------------------------------------

    private static long cellKeyOf(BaseGridPlanner.Cell cell) {
        return (((long) cell.x0) << 32) | (cell.y0 & 0xffffffffL);
    }

    /** 分区重建时把"哪块地归哪种建筑"迁移过去，避免每次重建就打乱建筑排。 */
    public void carryOwnersFrom(BaseLayoutPlan old) {
        if (old == null) {
            return;
        }
        java.util.HashSet<Long> valid = new java.util.HashSet<Long>();
        for (Slot s : this.slots) {
            valid.add(cellKeyOf(s.cell));
        }
        for (java.util.Map.Entry<Long, String> e : old.typeOwners.entrySet()) {
            if (valid.contains(e.getKey())) {
                this.typeOwners.put(e.getKey(), e.getValue());
            }
        }
        for (Placement p : old.placements) {
            if (p != null && candidateForTile(p.tileX, p.tileY, p.fw, p.fh) != null) {
                addPlacementIfAbsent(p);
            }
        }
    }

    /** 建成了就认领这块网格；以后只有同类建筑才会往这里接着排。 */
    public void commitCellType(BaseGridPlanner.Candidate candidate, String typeKey) {
        commitCellType(candidate, typeKey, 1, 1);
    }

    /** 同上，但带上 footprint：盟友网格要按真实占位在同一行旁边补位。 */
    public void commitCellType(BaseGridPlanner.Candidate candidate, String typeKey, int fw, int fh) {
        if (candidate == null || typeKey == null || candidate.cellIndex < 0
                || candidate.cellIndex >= this.slots.size()) {
            return;
        }
        this.typeOwners.put(cellKeyOf(this.slots.get(candidate.cellIndex).cell), typeKey);
        addPlacementIfAbsent(new Placement(candidate.tileX, candidate.tileY, fw, fh, typeKey));
    }

    /** 从实际建筑快照补落点：分区重建后盟友仍能看到"哪一行已经被占了"。 */
    public void seedPlacements(float[] tileXs, float[] tileYs, float[] halfSizes, int count) {
        if (tileXs == null || tileYs == null || halfSizes == null) {
            return;
        }
        for (int i = 0; i < count && i < tileXs.length && i < tileYs.length && i < halfSizes.length; i++) {
            int fw = Math.max(1, Math.round(halfSizes[i] * 2.0f));
            int fh = fw;
            int tx = Math.round(tileXs[i] - (fw * 0.5f));
            int ty = Math.round(tileYs[i] - (fh * 0.5f));
            if (candidateForTile(tx, ty, fw, fh) != null) {
                addPlacementIfAbsent(new Placement(tx, ty, fw, fh, "seed"));
            }
        }
    }

    private void addPlacementIfAbsent(Placement p) {
        for (Placement old : this.placements) {
            if (old.tileX == p.tileX && old.tileY == p.tileY && old.fw == p.fw && old.fh == p.fh) {
                return;
            }
        }
        this.placements.add(p);
    }

    /** 这块地是否能放下一个 footprint，能的话返回带网格编号的候选。 */
    public BaseGridPlanner.Candidate candidateForTile(int tileX, int tileY, int fw, int fh) {
        for (int i = 0; i < this.slots.size(); i++) {
            BaseGridPlanner.Cell cell = this.slots.get(i).cell;
            if (tileX < cell.x0 || tileY < cell.y0
                    || tileX + fw > cell.x0 + cell.w || tileY + fh > cell.y0 + cell.h) {
                continue;
            }
            boolean fits = true;
            for (int ly = 0; ly < fh && fits; ly++) {
                for (int lx = 0; lx < fw; lx++) {
                    if (!cell.isFree(lx + (tileX - cell.x0), ly + (tileY - cell.y0))) {
                        fits = false;
                        break;
                    }
                }
            }
            if (fits) {
                return new BaseGridPlanner.Candidate(tileX, tileY, i, -1);
            }
        }
        return null;
    }

    /**
     * 网格相交时，按盟友已经占的货架行生成"并排补位"候选。
     *
     * <p>同一行的判定：两栋楼中心对齐（允许 1 格误差）；并排的判定：
     * 紧挨盟友 building 的左右两侧，中间只隔 {@code spacing} 格路。
     */
    public List<BaseGridPlanner.Candidate> planSideBySideWith(
            List<Placement> allies, int fw, int fh, int spacing) {
        List<BaseGridPlanner.Candidate> out = new ArrayList<BaseGridPlanner.Candidate>();
        if (allies == null || allies.isEmpty()) {
            return out;
        }
        java.util.HashSet<Long> seen = new java.util.HashSet<Long>();
        for (Placement p : allies) {
            if (p == null) {
                continue;
            }
            // 中心对齐：盟友楼比我们高/矮时，把我们的行往它的中心靠。
            int rowY = p.tileY + Math.round((p.fh - fh) * 0.5f);
            int[] xs = {p.tileX + p.fw + spacing, p.tileX - fw - spacing};
            for (int x : xs) {
                BaseGridPlanner.Candidate c = candidateForTile(x, rowY, fw, fh);
                if (c == null) {
                    continue;
                }
                long key = (((long) c.tileX) << 32) | (c.tileY & 0xffffffffL);
                if (seen.add(key)) {
                    out.add(c);
                }
            }
        }
        return out;
    }

    /** 候选所属网格的矩形，用来限制陆军工厂「向外延伸」的审计范围。 */
    public BaseGridPlanner.Cell cellAt(int cellIndex) {
        if (cellIndex < 0 || cellIndex >= this.slots.size()) {
            return null;
        }
        return this.slots.get(cellIndex).cell;
    }

    /** 本方案已经认领的落点副本，供同队盟友网格对齐。 */
    public List<Placement> placements() {
        return new ArrayList<Placement>(this.placements);
    }

    public String ownerOf(BaseGridPlanner.Candidate candidate) {
        if (candidate == null || candidate.cellIndex < 0 || candidate.cellIndex >= this.slots.size()) {
            return null;
        }
        return this.typeOwners.get(cellKeyOf(this.slots.get(candidate.cellIndex).cell));
    }

    /** 某个网格钉的用途；不在方案内返回 ROLE_ANY。 */
    public int roleAt(int tileX, int tileY) {
        for (Slot s : this.slots) {
            if (tileX >= s.cell.x0 && tileX < s.cell.x0 + s.cell.w
                    && tileY >= s.cell.y0 && tileY < s.cell.y0 + s.cell.h) {
                return s.role;
            }
        }
        return ROLE_ANY;
    }

    /** 某个网格对指定用途的得分（诊断/测试用），不在方案内返回 NaN。 */
    public float roleScoreFor(int role, int tileX, int tileY) {
        for (Slot s : this.slots) {
            if (tileX >= s.cell.x0 && tileX < s.cell.x0 + s.cell.w
                    && tileY >= s.cell.y0 && tileY < s.cell.y0 + s.cell.h) {
                return role >= 0 && role < ROLE_COUNT ? s.roleScores[role] : Float.NaN;
            }
        }
        return Float.NaN;
    }

    /** 某个网格当前记的盟友软占用强度（诊断/测试用）。 */
    public float allyPenaltyAt(int tileX, int tileY) {
        for (Slot s : this.slots) {
            if (tileX >= s.cell.x0 && tileX < s.cell.x0 + s.cell.w
                    && tileY >= s.cell.y0 && tileY < s.cell.y0 + s.cell.h) {
                return s.allyPenalty;
            }
        }
        return 0.0f;
    }

    /**
     * 把本方案当成「盟友方案」时，向别人报告的占用强度。
     *
     * <p>2 = 这块地已经有同类建筑认领（盟友正在这里成排建造）；
     * 1 = 已经钉死用途；0.25 = 只划了网格还没用。引擎侧取所有盟友方案的最大值。
     */
    public float claimPenaltyAt(int tileX, int tileY) {
        for (Slot s : this.slots) {
            if (tileX < s.cell.x0 || tileX >= s.cell.x0 + s.cell.w
                    || tileY < s.cell.y0 || tileY >= s.cell.y0 + s.cell.h) {
                continue;
            }
            if (this.typeOwners.containsKey(cellKeyOf(s.cell))) {
                return 2.0f;
            }
            return s.role >= 0 ? 1.0f : 0.25f;
        }
        return 0.0f;
    }

    /**
     * 给同类建筑找候选：先去已经归它所有的网格接着排，再去没人占的网格，
     * 最后才去别的类型占着的网格。这样一排里不会出现混搭。
     */
    public List<BaseGridPlanner.Candidate> planForTyped(int role, String typeKey,
                                                        int fw, int fh, int spacing) {
        final String wanted = typeKey;
        List<Integer> order = new ArrayList<Integer>();
        for (int i = 0; i < this.slots.size(); i++) {
            order.add(i);
        }
        final java.util.Map<Integer, Integer> tier = new java.util.HashMap<Integer, Integer>();
        for (Integer idx : order) {
            Slot s = this.slots.get(idx);
            String owner = this.typeOwners.get(cellKeyOf(s.cell));
            boolean mine = wanted != null && wanted.equals(owner);
            boolean free = owner == null;
            int t;
            if (s.role == role) {
                t = mine ? 0 : (free ? 1 : 2);
            } else if (s.role == ROLE_ANY) {
                t = mine ? 3 : (free ? 4 : 5);
            } else {
                t = mine ? 6 : (free ? 7 : 8);
            }
            // 盟友网格在每一档内部再降一级：同类成排仍优先，但不会把盟友的排挤掉。
            int allyTier = s.allyPenalty >= 1.5f ? 3
                    : (s.allyPenalty >= 0.5f ? 2 : (s.allyPenalty > 0.0f ? 1 : 0));
            if (s.allyRole == role) {
                allyTier = 0; // 盟友也在这一带造同类：接在旁边，不要另起后方
            }
            tier.put(idx, (t * 4) + allyTier);
        }
        java.util.Collections.sort(order, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                int c = tier.get(a).intValue() - tier.get(b).intValue();
                if (c != 0) {
                    return c;
                }
                return Float.compare(slots.get(b).roleScore, slots.get(a).roleScore);
            }
        });
        List<BaseGridPlanner.Candidate> out = new ArrayList<BaseGridPlanner.Candidate>();
        for (Integer idx : order) {
            out.addAll(BaseGridPlanner.shelfPositionsFromOuterEdge(
                    this.slots.get(idx).cell, fw, fh, spacing, Integer.MAX_VALUE,
                    this.centerTileX, this.centerTileY, idx));
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 诊断
    // ------------------------------------------------------------------

    public int cellCount() {
        return this.slots.size();
    }

    public int roleCellCount(int role) {
        return role >= 0 && role < ROLE_COUNT ? this.roleCells[role] : 0;
    }

    public int anyCellCount() {
        int n = 0;
        for (Slot s : this.slots) {
            if (s.role == ROLE_ANY) {
                n++;
            }
        }
        return n;
    }

    /** 单行摘要，写日志用。 */
    public String describe() {
        return "cells=" + cellCount()
                + " econ=" + roleCellCount(BaseGridPlanner.ROLE_ECONOMY)
                + " prod=" + roleCellCount(BaseGridPlanner.ROLE_PRODUCTION)
                + " def=" + roleCellCount(BaseGridPlanner.ROLE_DEFENSE)
                + " tech=" + roleCellCount(BaseGridPlanner.ROLE_TECH)
                + " air=" + roleCellCount(BaseGridPlanner.ROLE_AIR_FACTORY)
                + " naval=" + roleCellCount(BaseGridPlanner.ROLE_NAVAL_FACTORY)
                + " any=" + anyCellCount()
                + " grid=" + this.cellSize + " at " + this.tileX0 + "," + this.tileY0
                + " " + this.width + "x" + this.height;
    }

    /** 每个网格的用途与三项距离，排查「为什么盖到那儿」时用。 */
    public String describeSlots() {
        StringBuilder sb = new StringBuilder();
        for (Slot s : this.slots) {
            sb.append("  cell ").append(s.cell.x0).append(',').append(s.cell.y0)
                    .append(" role=").append(roleName(s.role))
                    .append(" score=").append(Math.round(s.roleScore))
                    .append(" center=").append(Math.round(s.centerDistTiles))
                    .append(" res=").append(Math.round(s.resourceDistTiles))
                    .append(" enemy=").append(Math.round(s.enemyDistTiles))
                    .append(" free=").append(s.cell.freeTiles)
                    .append(" ally=").append(s.allyPenalty)
                    .append('\n');
        }
        return sb.toString();
    }

    public static String roleName(int role) {
        switch (role) {
            case BaseGridPlanner.ROLE_ECONOMY:
                return "economy";
            case BaseGridPlanner.ROLE_PRODUCTION:
                return "production";
            case BaseGridPlanner.ROLE_DEFENSE:
                return "defense";
            case BaseGridPlanner.ROLE_TECH:
                return "tech";
            case BaseGridPlanner.ROLE_AIR_FACTORY:
                return "airFactory";
            case BaseGridPlanner.ROLE_NAVAL_FACTORY:
                return "navalFactory";
            case BaseGridPlanner.ROLE_BUILDER_FACTORY:
                return "builderFactory";
            case BaseGridPlanner.ROLE_BUILDER:
                return "builder";
            default:
                return "any";
        }
    }

    // ------------------------------------------------------------------
    // 自检（不依赖引擎）
    // ------------------------------------------------------------------

    /**
     * 纯逻辑自检：合成地形 + 资源点 + 敌人，验证分区确实生效。
     *
     * @return null 表示通过，否则返回失败原因
     */
    public static String selfTest() {
        // 64x64 基地，资源点挤在左上角(4,4)，敌人从右边(60,32)来
        final float resX = 4.0f;
        final float resY = 4.0f;
        final float enemyX = 60.0f;
        final float enemyY = 32.0f;
        Context ctx = new Context() {
            @Override
            public boolean isBlocked(int tileX, int tileY) {
                // 中间挖一条竖沟，验证分区不会把建筑塞进不可建格
                return tileX == 40 && tileY > 8 && tileY < 56;
            }

            @Override
            public float resourceDistTiles(float tileX, float tileY) {
                return (float) Math.hypot(tileX - resX, tileY - resY);
            }

            @Override
            public float enemyDistTiles(float tileX, float tileY) {
                return (float) Math.hypot(tileX - enemyX, tileY - enemyY);
            }
        };
        BaseLayoutPlan plan = build(ctx, 0, 0, 64, 64, 10, 32.0f, 32.0f);
        if (plan.cellCount() != 49) {
            return "cell count expected 49, got " + plan.cellCount();
        }
        for (int role = 0; role < ROLE_COUNT; role++) {
            // 建筑工厂/建造者没有 area 时本就不配额，不要求它们拿到 cell。
            if ((role == BaseGridPlanner.ROLE_BUILDER_FACTORY || role == BaseGridPlanner.ROLE_BUILDER)
                    && ctx.subtypeAreaTiles(role) <= 0) {
                continue;
            }
            if (plan.roleCellCount(role) <= 0) {
                return "role " + roleName(role) + " got no cell: " + plan.describe();
            }
        }
        // 经济区应该比科技区更贴资源，防御区应该比生产区更贴敌人
        float econRes = avgResourceDist(plan, BaseGridPlanner.ROLE_ECONOMY);
        float techRes = avgResourceDist(plan, BaseGridPlanner.ROLE_TECH);
        if (!(econRes < techRes)) {
            return "economy should be closer to resource than tech: " + econRes + " vs " + techRes;
        }
        float defEnemy = avgEnemyDist(plan, BaseGridPlanner.ROLE_DEFENSE);
        float prodEnemy = avgEnemyDist(plan, BaseGridPlanner.ROLE_PRODUCTION);
        if (!(defEnemy < prodEnemy)) {
            return "defense should be closer to enemy than production: " + defEnemy + " vs " + prodEnemy;
        }
        // 分区优先：给生产建筑找位置时，第一个候选必须落在生产区（或 ANY）里
        List<BaseGridPlanner.Candidate> prodOnly = plan.planFor(BaseGridPlanner.ROLE_PRODUCTION, 2, 2, 1, false, false);
        if (prodOnly.isEmpty()) {
            return "no production candidate at all";
        }
        for (BaseGridPlanner.Candidate c : prodOnly) {
            boolean inRole = false;
            for (Slot s : plan.slots) {
                if (s.role != BaseGridPlanner.ROLE_PRODUCTION) {
                    continue;
                }
                if (c.tileX >= s.cell.x0 && c.tileX < s.cell.x0 + s.cell.w
                        && c.tileY >= s.cell.y0 && c.tileY < s.cell.y0 + s.cell.h) {
                    inRole = true;
                    break;
                }
            }
            if (!inRole) {
                return "production candidate outside production cells at " + c.tileX + "," + c.tileY;
            }
        }
        // 三档降级必须包含更多候选
        int onlyRole = plan.planFor(BaseGridPlanner.ROLE_PRODUCTION, 2, 2, 1, false, false).size();
        int withAny = plan.planFor(BaseGridPlanner.ROLE_PRODUCTION, 2, 2, 1, true, false).size();
        int withAll = plan.planFor(BaseGridPlanner.ROLE_PRODUCTION, 2, 2, 1, true, true).size();
        if (!(onlyRole <= withAny && withAny <= withAll)) {
            return "fallback tiers not monotonic: " + onlyRole + " / " + withAny + " / " + withAll;
        }
        // 盟友网格软占用：同类建筑仍排在 front 带，但不会优先挑盟友已认领的格子
        final Context delegated = ctx;
        Context allyCtx = new Context() {
            @Override
            public boolean isBlocked(int tileX, int tileY) {
                return delegated.isBlocked(tileX, tileY);
            }

            @Override
            public float resourceDistTiles(float tileX, float tileY) {
                return delegated.resourceDistTiles(tileX, tileY);
            }

            @Override
            public float enemyDistTiles(float tileX, float tileY) {
                return delegated.enemyDistTiles(tileX, tileY);
            }

            @Override
            public float allyGridPenaltyTiles(float tileX, float tileY) {
                return tileX >= 40.0f && tileX < 60.0f && tileY >= 24.0f && tileY < 40.0f ? 2.0f : 0.0f;
            }
        };
        BaseLayoutPlan allyPlan = build(allyCtx, 0, 0, 64, 64, 10, 32.0f, 32.0f);
        List<BaseGridPlanner.Candidate> allyProd =
                allyPlan.planFor(BaseGridPlanner.ROLE_PRODUCTION, 2, 2, 1, false, false);
        if (!allyProd.isEmpty()) {
            BaseGridPlanner.Candidate first = allyProd.get(0);
            if (allyPlan.allyPenaltyAt(first.tileX, first.tileY) >= 2.0f) {
                return "production should avoid ally-claimed cell first at " + first.tileX + "," + first.tileY;
            }
        }
        // 全阻挡区域：分区不炸、也没有候选
        Context blocked = new Context() {
            @Override
            public boolean isBlocked(int tileX, int tileY) {
                return true;
            }

            @Override
            public float resourceDistTiles(float tileX, float tileY) {
                return Float.MAX_VALUE;
            }

            @Override
            public float enemyDistTiles(float tileX, float tileY) {
                return Float.MAX_VALUE;
            }
        };
        BaseLayoutPlan empty = build(blocked, 0, 0, 32, 32, 10, 16.0f, 16.0f);
        if (!empty.planFor(BaseGridPlanner.ROLE_ECONOMY, 2, 2, 1, true, true).isEmpty()) {
            return "blocked plan should produce no candidate";
        }
        return null;
    }

    private static float avgResourceDist(BaseLayoutPlan plan, int role) {
        float sum = 0.0f;
        int n = 0;
        for (Slot s : plan.slots) {
            if (s.role == role) {
                sum += s.resourceDistTiles;
                n++;
            }
        }
        return n == 0 ? Float.MAX_VALUE : sum / n;
    }

    private static float avgEnemyDist(BaseLayoutPlan plan, int role) {
        float sum = 0.0f;
        int n = 0;
        for (Slot s : plan.slots) {
            if (s.role == role) {
                sum += s.enemyDistTiles;
                n++;
            }
        }
        return n == 0 ? Float.MAX_VALUE : sum / n;
    }
}
