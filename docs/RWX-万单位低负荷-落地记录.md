# RWX 万单位低负荷：缺口补齐落地记录

> 日期：2026-12-18
> 依据：`docs/RWX-业界巨量单位RTS优化调研.md` 的现状矩阵与 `docs/RWX-万单位低负荷-架构方案.md` 的 P0-P4 路线。

## 1. 本次落地清单

| 项 | 状态 | 位置 |
|---|---|---|
| 深度休眠档（stride 16）+ 事件唤醒 | 已实现并实测 | `OrderableUnit.rwxLodStride()` / `rwxLodWake()`、`BaseUnit.o(float)`、`OrderableUnit.onCurrentWaypointChanged()` |
| 渲染屏幕裁剪 | 引擎已有（核实） | `BaseUnit.a(GameEngine)`：`bufferedVisibleWorldRectF.b(posX, posY)` 已按视口矩形剔除 |
| 单位视觉 LOD（屏幕投影过小跳过阴影/腿脚） | 已实现 | `OrderableUnit.drawShadow()`、`CustomUnit.c(float)` |
| 触发器：保护锁 / cap 下推 / 范围计数缓存 / everyFrame 分相 | 已有（核实） | `LogicBoolean.AbstractNumberBoolean`、`RwxRangeCountCache`、`CustomUnit` |
| 触发器事件化（负结果缓存 + 依赖版本） | 已实现并实测 | `RwxTriggerDeps`、`CustomUnit.rwxTrigBucket()`、`BaseUnit.rwxTrigState` |
| 范围计数缓存对象池化（平坦开放寻址表） | 已实现 | `RwxRangeCountCache` 重写 |
| 通用对象池 / byte[] 引用计数池 / 热路径去分配 | 已实现并实测 | `RwxObjectPool`、`RwxByteArrayPool`、`AiEconomy.Cost`、`PathCostMap`、`PathEngine`、`CustomUnit.by()` |
| 流场簇+传送门 LRU 缓存 | 暂缓（见 §4） | — |
| 逻辑 tick 解耦 / 多线程模拟 | 暂缓（用户明确放弃多线程） | — |

## 2. 深度休眠档（P0-1）

### 2.1 规则
- 冷档（满血、静止、无指令、无目标）**连续**满足 `RWX_UNIT_LOD_DEEP_IDLE` tick（默认 300 ≈ 5 秒）后，
  stride 从 `RWX_UNIT_LOD_MAX`（默认 4）升到 `RWX_UNIT_LOD_DEEP`（默认 16，1 = 关闭）。
- stride 向上取整到 8 的倍数：模组自动触发 every4Frames / every8Frames 只在
  `(tick + objectId) % 4/8 == 0` 求值，`stride % 8 == 0` 时 `(tick+objectId) % stride == 0`
  必然同时命中 4 与 8 桶（与冷档同一套相位，不漏桶）。
- 只看单位自身状态与 tick，不看镜头/可见性 → 锁步确定性不变。

### 2.2 事件唤醒
- `onCurrentWaypointChanged()`（`queueNextWaypoint` / `appendWaypoint` 都经过）→ `rwxLodWake()`。
- `BaseUnit.o(float)`（受击/治疗/`applyDamage` 统一走这个 setter）→ `rwxLodWake()`。
- 热/暖档条件（在动、有目标、掉血、在建等）本来就在每帧 `rwxLodStride()` 里判定，
  状态一变当帧即回热档；`rwxLodWake()` 只负责清空闲计数，避免"刚唤醒又被判回深度休眠"。

### 2.3 开关
| 系统属性 | 环境变量 | 缺省 | 含义 |
|---|---|---|---|
| `rwx.unitLodDeep` | `RWX_UNIT_LOD_DEEP` | 16 | 深度休眠 stride（1=关，向上取整到 8 的倍数） |
| `rwx.unitLodDeepIdle` | `RWX_UNIT_LOD_DEEP_IDLE` | 300 | 连续空闲多少 tick 进深度休眠 |

### 2.4 实测
- 10000 单位 bench（Beach landing，`-Dbench.target=10000 -Dbench.spread=40`）：
  - `RWX_LOD tick=1200 hot=902893 warm=903 cold=773314 deep=4028441`（600 tick 窗口，约 6700 单位处于深度休眠）。
  - 单帧均值：旧版 6.20 / 7.25 ms → 新版 6.20 / 5.93 ms（objects 4.40 → 4.27 ms）；
    该场景仍有约 1500 单位因互相碰撞（`collisionActive`）保持热档，故降幅有限。
- 密堆 bench（spread=8）：几乎全员碰撞 → 热档，深度休眠不命中（符合设计：碰撞中的单位不能睡）。
- AI 对局（Crossing Large 10p 2sides，3000 tick）：0 异常，SPIKE 仍为 2 条（tick 65/68 已知开局一次性初始化），
  `RWX_LOD` 显示中后期约 25–31 单位/tick 在深度休眠，无回归。

## 3. 渲染（P0-2）

- **屏幕裁剪**：核实 `BaseUnit.a(GameEngine)` 已用 `gameEngine.bufferedVisibleWorldRectF`（视口世界矩形）
  做点判定，屏幕外单位不进 `renderList`。无需再改。
- **视觉 LOD**：新增按单位屏幕投影半径（`radius * zoom`，像素）裁剪纯装饰绘制：
  - 小于 `RWX_UNIT_VISUAL_SHADOW_MIN`（默认 5px）不画阴影；
  - 小于 `RWX_UNIT_VISUAL_LEG_MIN`（默认 7px）不画腿脚细节。
  - 纯渲染侧，不影响模拟；`-Drwx.unitVisualLod=0` 关闭。

## 4. 触发器与缓存（P0-3 / P1）

- 核实已有：`rwxCountLock` 保护锁（全队总数为 O(1) 上界，够不到阈值直接跳过扫描）、
  外层字面量阈值下推（`rwxPushThreshold` → cap 饱和）、范围计数缓存 `RwxRangeCountCache`、
  everyFrame 桶按 `RWX_TRIG_STRIDE` 分相。深度休眠的 stride=16 与 4/8 桶相位对齐，自动降低空闲单位的触发求值频率。
- **对象池化**：`RwxRangeCountCache` 从 `IdentityHashMap<Object, long[]>` 改为平坦开放寻址表
  （`Object[] keys` + 扁平 `long[] vals`，每条 6 槽），消除「每个（条件 × 单位）」一个小数组 + 一条 Entry
  的分配；上限 4096 条，超限清空（与旧行为一致）。

## 5. 暂缓项与理由

- **流场簇+传送门 LRU 缓存**：现有 `RwxFlowFieldPool` 已按「量化目标格（8 格簇）+ LRU + TTL + 建场预算」实现，
  但实测 AI 对局 1300 tick（`-Drwx.flowField=1 -Drwx.profVerbose=1`）`RWX_FLOW hit=0 miss=0 built=0`
  —— 寻路请求根本没走到流场分支（`RWX_PROF` pathing 均值 0.05 ms，非瓶颈）。
  在零请求的路径上重写簇图/传送门缓存收益为 0，且会改寻路结果、风险高，故不做。
- **多线程模拟 / 逻辑 tick 与渲染解耦**：锁步确定性 + 回放兼容约束，需单独设计与逐位一致性验证，不在本轮范围。
- **SoA 数据布局**：Java 对象模型改动面过大，属远期。

## 6. 验证命令

```
# 10000 单位稀疏 bench
runtime\bin\java.exe -Dbench.pace=false -Dbench.target=10000 -Dbench.batch=60 -Dbench.interval=4 -Dbench.spread=40 \
  -jar RWX-windows-x64-1.1.4.jar --render-backend=headless --map="maps\skirmish\[p2]Beach landing (2p) [by hxyy].tmx" --ticks=1500

# AI 对局回归
runtime\bin\java.exe -Dlaunch.dir="D:/Game/RWX-整合包" -jar RWX-windows-x64-1.1.4.jar --render-backend=headless \
  --map="maps\skirmish\[z;p10]Crossing Large (10p).tmx" --team-layout=2sides --auto-start-battleroom --ticks=3000

# 日志
logs/verify-deep-20261218.log        # 密堆 10000
logs/verify-deep-spread40.log        # 稀疏 10000（新版）
logs/verify-deep-spread40-base.log   # 稀疏 10000（旧版基线）
logs/verify-deep-ai-20261218.log     # AI 对局回归
logs/verify-flow-20261218.log        # 流场池验证
logs/verify-trig-ai-20261218.log     # 触发器事件化 AI 对局回归
logs/verify-pool-20261218.log        # 对象池 AI 对局回归
logs/verify-pool2-20261218.log       # 对象池 + by() 复用 AI 对局回归
logs/bench-pool-old.log / bench-pool-new.log   # 10000 单位 bench 新旧对比
logs/gc-old2-20261218.log / gc-new2-20261218.log  # 串行 GC 对比
logs/alloc-20261218.jfr / alloc-pool-20261218.jfr / alloc-pool2-20261218.jfr  # JFR 分配采样
```

## 7. 触发器事件化（P0-3，本轮）

### 7.1 思路
绝大多数 autoTrigger 条件在绝大多数时间为 false，但每个桶到期都要把整棵布尔树重读一遍。
改为「**负结果缓存 + 依赖版本**」：条件上次为 false 且它依赖的单位状态没变 → 直接跳过（结果必然仍为 false，不触发动作）。

### 7.2 依赖分类（`RwxTriggerDeps`）
- 解析期（`CustomUnitConfigParser` 数组化三个桶后调用 `RwxTriggerDeps.initConditions`）递归分类条件树：
  - `HpBoolean` → HP 类别；
  - `HasActiveWaypoint` / `NumberOfQueuedWaypoints` / `QueueSize` → CMD 类别；
  - `TagsBoolean` / `HasFlagBoolean` → TAG 类别；
  - `StaticBoolean/StaticValueBoolean`、`UnitIdBoolean`、`GameMapWidth/Height` → 常量（0）；
  - 组合节点（`JoinerBoolean` / `NotBoolean`）合并子掩码；任何其它叶子（能量、资源、计时器、范围计数、单位引用、位置、maxHp、builtAmount、maxMoveSpeed、priceCredits、teamId 等）→ `UNKNOWN`，**该条件不缓存、照旧每轮求值**，保证不会读到过期结果。
- 跨三个桶共 64 位条件序号（`CustomUnitCondition.rwxIndex`，超出 64 的不缓存）；`rwxAlwaysTrue` / `rwxNever` 直接短路。

### 7.3 状态版本（`BaseUnit.rwxTrigState`）
- 布局：bit0-7 HP 版本、bit16-23 TAG 版本、bit24-39 CMD 现场签名（`waypointCount` + 当前指令类型 + 是否有目标单位）。
- HP：`BaseUnit.o(float)`、`OrderableUnit` 修复/扣血点、`UnitPrice.a(BaseUnit)` 等打版本；另外求值时直接比对 `currentHealth` 与桶上次 seenHp（`hpDirty`）兜底所有直接写 `currentHealth` 的模组动作。
- CMD：现场计算签名（不依赖写钩子），路径点增删改同时打版本。
- TAG：`CustomUnit.a(AnimationSet, boolean)`、`UnitPrice.e(BaseUnit)`、`DynamicResourcePrice.f(BaseUnit)` 打版本。
- 单位换配置（`rwxTrigCfg` 变化）→ 清空三个桶的 seen/seenHp/trueMask。

### 7.4 求值规则（`CustomUnit.rwxTrigBucket`）
- 上次为 true 的条件仍每轮求值（动作可能可重复触发）；
- 条件不可缓存 / 未知依赖 → 照旧求值；冷却刚结束（`z=true`）不再强制整桶全量求值：
  「上次 false 且依赖未变」仍必然为 false，直接跳过（`z` 仅计入跳过的条件数 `trigR` 的 z 段）；
- 仅在「不执行任何动作」的分支跳过，不改变模拟结果，确定性不变（只看单位自身状态与 tick）。
- 开关：`-Drwx.trigEvent=0` 可关闭事件化回退逐条求值；`RWX_LOD` 行新增 `tSkip=`（跳过条数）/`tEval=`（实际求值条数）观测。

## 8. 对象池与热路径去分配（P1，本轮）

> 依据：对同一 AI 对局跑 JFR `jdk.ObjectAllocationSample`（`logs/alloc-20261218.jfr`），
> 运行期（`GameLogic.update` 栈内）Top 分配为：`AiEconomy.evaluate` 的 `AiEconomy$Cost`（9.35 MB）、
> `PathCostMap.c` 的 `byte[]`（10.64 MB）、`PathEngine.d` 的 `LinkedList$ListItr`（2.0 MB），
> 另有 `CustomUnit.by()` 的 `UnitPrice`（后续采样 2.5 MB）等。对象池按实测热点落地：

| 对象 | 做法 | 文件 |
|---|---|---|
| `AiEconomy.Cost` | 改为每线程复用可变实例（`ThreadLocal<Cost>`），evaluate 返回值只保证在下一次同线程 evaluate 前有效（调用方均同步读字段） | `AiEconomy.java` |
| `PathCostMap.e / f` 的 `byte[]` | 新增引用计数 `RwxByteArrayPool`：按长度分桶、`Path.e()/f()` retain/release、`PathCostMap.c()/e()` 换新时 release 旧数组、归零回收复用；用 `WeakHashMap` 记引用数防止取消路径泄漏 | `RwxByteArrayPool.java`、`PathCostMap.java`、`Path.java` |
| `PathEngine` 路径队列迭代器 | `I/J` 由 `LinkedList` 改 `ArrayList`，全部遍历改下标循环（`d(float)` 用 `remove(i)` 保持顺序） | `PathEngine.java` |
| AI 临时列表 | 通用 `RwxObjectPool<ArrayList>`：开局选阵营两个列表、`BaseZone.tryBuildCombatUnits` 候选列表，try/finally 归还并 clear | `RwxObjectPool.java`、`AIController.java`、`BaseZone.java` |
| `CustomUnit.by()` 队列造价 | 每单位复用可变 `UnitPrice` + 原地累加 `rwxAddPrice()`（等价 `UnitPrice.a(UnitPrice,UnitPrice)`），不再每次 `new UnitPrice` | `CustomUnit.java` |
| 随机目标点 `PointF` | `AIStrategyNode.getRandomPointInside(PointF out)` 重载；`AIController`/`BaseZone`/`UnitGroup`/`TransporterGroup` 各持一个 scratch 字段复用 | 各 AI 类 |
| 其它 | `AIController.rwxActionPriceScore` 去掉 `new UnitPrice[2]`；`CustomUnit` 炮塔地面目标循环复用同一 `PointF` | `AIController.java`、`CustomUnit.java` |

### 实测对比（JFR 分配采样，`GameLogic.update` 栈内）
- 基线：`PathCostMap.c` 10.64 MB + `AiEconomy$Cost` 9.35 MB + `PathEngine.d` 迭代器 2.0 MB（合计 ≈ 22.5 MB 采样权重）。
- 对象池版：同一对局运行期仅剩极少量一次性采样（`BaseZone` 字符串拼接隐藏类生成等启动期一次性项），上述三项均不再出现在采样中。
- 串行 GC 对比（同一地图/2200 tick，`-Xlog:gc`）：
  - 旧版：JVM 总耗时 44.6s，Young GC 17 次，暂停合计 568.3ms，最大暂停 63.16ms，堆峰值 364M。
  - 新版：JVM 总耗时 30.1s，Young GC 23 次，暂停合计 429.9ms，最大暂停 44.47ms，堆峰值 303M。
  - （总耗时受文件缓存/启动波动影响；暂停总时长、最大暂停与堆峰值均下降。）
- 10000 单位 bench（spread=40，1500 tick）：旧版 tick1200/1500 `meanMs=5.25/5.05`（`maxMs=12.9/108.2`），
  新版 `5.68/5.68`（`maxMs=19.4/51.0`），tick900 9.65→6.57、`over17` 36→11；单次运行波动较大，帧均值基本持平（瓶颈在移动/寻路），无回归。
- AI 对局回归（Crossing Large 10p 2sides，2200/3000 tick）：0 异常，`RWX_LOD ... tSkip/tEval` 正常输出。

### 部署（TS=20261218-181215）
- 备份 `*.bak-20261218-181215`；
- jar md5 `fdbc41f877bdd8171ed5638eea9770fd`；
- APK md5 `0b6663791b7c744162d6e761b288e0a7`。

## 9. 实测指标约定（2026-12-18 追加）

- **以后性能实测统一以真实渲染对局的帧率变化幅度为主指标**：`RWX_PROF_RENDER` 行的
  `fps=平均/最低`（由帧间隔 `gap` 换算）与 `gap=平均/最大`、`draw=平均/最大`；
  tick 耗时（`RWX_PROF`）、JFR 分配采样、GC 日志只作辅助诊断。
- 对比要求：同一地图/对局/镜头/设置/渲染后端/时长，串行运行；报告“旧版 → 新版”的 FPS 幅度。
- 18:21 真实对局基线（`logs/rwx-prof.log`，gid=1494909236，14 个渲染窗口）：
  - 窗口 FPS 均值 66.1 / 中位 52.2 / 最低 26.5 / 最高 116.1；
  - 中后期 `draw` 10–14ms（`u_layer` 3–5.6ms、`ui` 2–3.5ms），逻辑 `TOTAL` 8–18ms；
  - 已知严重尖峰：tick 8129 `aiTBU=4204ms`（4.2 秒卡顿，位于 `tryBuildUnit` 兜底/校验段），
    以及 `triggers=158ms`、`pathing=284ms` 等单帧尖峰。
- 观测代码：`RwxPerf.endRender()` 已在 `RWX_PROF_RENDER` 行追加 `fps=平均/最低`（TS=20261218-183905 部署）。

## 10. triggers / pathing / tryBuildUnit 尖峰治理（2026-12-18 晚）

依据 18:21 真实对局（gid=1494909236）的 `RWX_PROF` / `RWX_SPIKE` / `RWX_AI_BUILD_*` 日志，三处尖峰分别处理：

### 10.1 tryBuildUnit 长卡顿（tick 8129 `aiTBU=4204ms`）
- 根因：`aiLoc` 仅 11.9ms，说明 `findBuildLocation` 很快；耗时全在 `BaseZone.tryBuildUnitNextToBuilder`
  兜底循环（4 半径 × 16 方向 = 64 候选点），每个候选都要 `BaseBuilding.canBuildingBePlacedAt`
  （逐格 `PlacementRules` + `hasBlockingUnitNearby` 全表扫描）+ `rwxAuditPlacementAt`
  （`PlacementSolver.audit` 64×64 双 flood + 四边 widestSide + 路口 dead-end + 每次 `new boolean[4096]`）。
  多个基地同帧失败时成本叠加；`RWX_AI_BUILD_ISSUE ... usesTarget=false` 表明 3 次 attempt 全被拒后进入兜底。
- 改动：
  - `BaseZone.tryBuildUnitNextToBuilder`：全局每 tick 候选预算 `RWX_FB_AUDIT_PER_TICK`（默认 16，按候选点计，
    含 `canBuildingBePlacedAt`）＋ 失败冷却 `RWX_FB_FAIL_COOLDOWN`（默认 120 tick，按 zone+type）；
    预算用尽时保存候选游标 `rwxFbNextIdx` 下 tick 续扫（不重复审已拒点），行为上只是推迟兜底探测，命令不变。
  - 细分计时段：`aiFb`（总）/`aiFbBld`（找 builder）/`aiFbCanP`（canPlace）/`aiFbAudit`（寻路审计）/`aiFbCmd`（发令）。
  - `PlacementSolver`：`ThreadLocal<Scratch>` 复用 `baseBlocked/withBuilding/seen/queue` 缓冲，`flood` 不再每次分配。
  - `AIStrategyNode.rwxAuditPlacementAt`：预解析 `PathCostMap`，`isBlocked` 直接查代价图（不再逐格线性扫 `v[]`）。
  - `OrderableUnit.hasBlockingUnitNearby`：改走 `unitSpatialIndex.b(x,y,r)`（索引未就绪时回退全表），
    消除 64 候选 × 全表 2300 单位的扫描。

### 10.2 pathing 尖峰（单帧 `pathing=284ms`）
- 根因一：`RwxPerf` 的 `pathing` 段（`accNs[PATHING] += now - rwxT`，`rwxT` 是 MINIMAP mark 之后时刻）
  实际量的是**整帧尾段**（`pathfindingEngine.b(f)` + `stateSum` + `gameStatistics` 等），不是纯寻路。
- 根因二：`PathEngine.d(float)` 对仍在排队 `J` 里未派发的路径也扣 `remainingTimeMs`；短路径预算仅 12ms，
  排队稍久即被判超时 → `a(path)` 在逻辑线程同步 `wait` 求解线程（`wait(2000)`），单帧被拖到几十到几百 ms。
- 改动：
  - `Path.rwxQueued` 标记排队状态；`PathEngine.b(Path)/g()/h()/c()/d()` 维护，`d(float)` 跳过仍在排队的路径不扣超时。
  - `PathEngine.b(f)` 真实分段计时：`pathCost`（清/重建代价图）、`pathSolve`（`i()` 派发）、`pathWait`（`d(f)` 含阻塞等待），
    同步等待段在 `a(path)` 内再单独 `mark(PATH_WAIT)`。

### 10.3 triggers 尖峰（`triggers=158ms`）
- 新增观测：`RwxPerf` 新段 `trigEval`（桶求值总耗时，含动作）、`trigAct`（动作执行耗时，嵌套在 `trigEval` 内）；
  `RWX_SPIKE` 行 `trigR=z/hp/true/unk/dep/act`、`RWX_PROF` 行 `trigRWin=` 原因计数；
  单条动作 >2ms 输出 `RWX_TRIG_ACT_SLOW tick= ms= unit= action= cond=`（限流 80 条）。
- 降本：每桶解析期预计算依赖并集 `rwxTrigMaskF/4/8`：无 CMD 依赖时不再现算指令签名、无 HP 依赖时不比 HP；
  `rwxNever` 恒假条件直接跳过；冷却刚结束（`z=true`）不再强制整桶全量求值（上次 false 且依赖未变仍跳过）。
- 实测（headless Crossing Large 10p 带 MCvsMN 模组，8500 tick）：0 异常；`tSkip` 由 37/窗口升至 490–687/窗口；
  `triggers` 0.04–0.14ms（headless 仅 ~300–700 对象，主要开销是 `rwxAlwaysTrue` 条件的动作执行，`trigAct≈trigEval`）。
  真实对局中 `trigR/trigEval/trigAct/RWX_TRIG_ACT_SLOW` 的分布待下一次 PC 实测确认主导项。

### 验证与部署
- `:core:compileJava`、`:desktop:test`、`:desktop:packageUberJarForCurrentOS`、`:android:assembleDebug` 全绿。
- headless AI 对局回归（Crossing Large 10p 2sides，`-Drwx.forceMods=MCvsMNv1.1pre-3.36.3`，8500 tick，2 次）：
  0 异常，新增段 `aiFb*/pathSolve/pathWait/pathCost/trigEval/trigAct/trigRWin` 正常输出，对象数正常增长。
- 部署（TS=20261218-194345）：备份 `*.bak-20261218-194345`；
  - jar md5 `243e542e8cd89b8d79a47033ec650286`
  - APK md5 `1b8c923e741ae752eace100c6f44822b`
- 待办：下一次真实渲染对局核对 `fps` 前后幅度、tick 8129 是否仍有 `aiTBU` 长尖峰、`triggers` 主导项（eval/act/unk）
  与 `pathing` 尾段/`pathWait` 是否回落。

## 11. 修复：大场面单位寻路停止（2026-12-18 晚补）

### 现象与根因
- 用户实测（gid=1734880052，5493 对象）：大场面下单位不再移动/寻路；日志 `pathing=0.14ms`、
  `pathSolve=0.08ms`、`pathWait=0.04ms`（几乎不耗时），且 `uPath` 仍低，说明不是寻路太慢而是路径请求拿不到结果。
- 根因（本轮 §10.2 改动引入）：
  1. `PathEngine.i()` 只在逻辑线程每 tick 调一次，每次最多派发给「求解器数」（通常 2）条路径；
     大场面一帧涌入几百条路径请求时队列 `J` 越积越长。
  2. 排队路径不再扣 `remainingTimeMs`（§10.2 为避免阻塞卡顿的改动），因此不再走 `d(f)` 的超时阻塞兜底；
     单位 `aU != null` 一直等不到路径，既不移动也不再重寻路。
  3. `PathEngine.g()` 旧逻辑取 `remainingTimeMs` 最大的路径优先（长距离 360ms 预算总插队到短距离 12ms 前），
     持续长请求会把短路径饿死。

### 修复
- `PathSolver.run()`：求解线程空闲时调用 `PathEngine.rwxAssignNextTo(this)` 直接从队列 `J` 自取任务，
  保持求解线程满载（吞吐不再受 tick 频率限制）；与逻辑线程派发共用 `K` 锁，避免重复指派。
- `PathEngine.a(PathSolver, Path)` 改为返回 boolean（求解器被自取占用时返回 false），
  `i()` 放回队列并继续找其它空闲求解器，阻塞 `a(Path)` 重试直到成功。
- `PathEngine.g()` 改为 FIFO（取队首），消除长路径插队造成的短路径饥饿。
- 诊断：`RWX_PROF` 行新增 `pathQ=J/I`（排队等待求解器数 / 未完成路径总数），用于下一次实测确认队列不再堆积。
- 顺带修复触发器常量条件永不求值：`CustomUnit.rwxTrigBucket` 的 `rwxDepMask <= 0`（含 0：UnitId/地图尺寸/StaticValue 常量）
  一律按未分类每轮求值（原判断 `< 0` 会让 depMask==0 的非常量条件首轮被跳过）。

### 验证与部署
- `:core:compileJava`、`:desktop:test`、`:desktop:packageUberJarForCurrentOS`、`:android:assembleDebug` 全绿。
- headless AI 对局 8500 tick（Crossing Large 10p 2sides + MCvsMN 模组）：0 异常；
  `pathQ=0/66..241`（tick 末队列 `J` 已清空，求解线程自取生效），对象数正常增长到 717。
- 部署（TS=20261218-201939）：备份 `*.bak-20261218-201939`；
  - jar md5 `85b2a5c2f46a5503f6d6b12b27c0acc5`
  - APK md5 `5d015cdceb890732bce6e240477a4f67`
- 待实测：真实渲染对局中 `pathQ` 是否维持低值、大场面单位移动/寻路是否恢复。

## 12. 同类单位触发器合并（2026-12-18 深夜）

### 依据
- 真实对局 gid=1734880052：`trigWin` 每 600 tick 约 494 万次求值、约 480 万次动作；每 30–40 tick 出现波峰
  `triggers=50–93ms`、`trigAct≈trigEval`、`act≈108000/波峰`、`trigRWin` 的 `unk≈4800–4900`。
- 模组统计：MCvsMN 419 个 ini 共 1149 条 `autoTrigger`，其中 551 条 `autoTrigger:true`（496 条带
  `requireConditional`：282 条 `memory+resource`、196 条仅 `resource`、14 条 `tags+teamcount`、2 条 `tags`、
  2 条 `isAttacking`、55 条无门控）。同一类型单位的触发器完全相同，默认冷却 60 帧=1s，且同帧批量生成
  → 冷却结束后整批单位在同一 tick 集中求值/执行，形成周期性尖峰。

### 方案（两层）
1. **同类单位错峰分批**（`CustomUnit.b(f,z)`，`RWX_TRIG_BATCH=8`，`-Drwx.trigBatch=1` 关闭）
   - 仅对「含恒真 `autoTrigger` 且 `autoTriggerCooldownTime >= 16` 帧」的配置启用（短冷却单位不参与）。
   - 冷却到期后按 `(tick + objectId) % N` 错峰到各自相位槽再整桶求值；等待期间 `w` 保持 0（不重置冷却），
     槽位命中时 `z=true`（等价冷却刚结束）。
   - **首帧不参与错峰**：调用方传入 `z=true`（新生成/换型单位 `frameAnimationReverse`）时立即全桶求值，
     否则开局「选择阵营战略决战」单位 tick1 不执行 `convertTo`，会被败北判定误杀
     （`StartingUnitDefeatHeadlessTest` 曾报 `tick=1 wipedTeams=[0,1,2,4,5,6,7] playerWiped=true lost=true`）。
2. **`autoTrigger:true + requireConditional` 负结果缓存直读**（`RWX_TRIG_REQ_CACHE` 默认开，`-Drwx.trigReqCache=0` 关闭）
   - 解析期（`RwxTriggerDeps`）给 `requireConditional` 分类：单位私有资源 `self.resource.X` → `MASK_RES`（bit40–47），
     `memory.X`/`readUnitMemory` → `MASK_MEM`（bit48–55）；队伍共享资源、事件内存等 → `UNKNOWN` 照旧每轮求值。
   - 写入打版本：`StoredResources` 各修改方法（`a/b/c`、clear、反序列化）与 `VariableScope.CachedWriter.writeToUnit`。
   - 运行期（`rwxTrigBucket`）：恒真条件且 `rwxReq` 可缓存时，若上次 false 且依赖版本未变（且非首轮），
     直接跳过动作入口 `a()`，只记 `trigReqSkip`；命中变化才求值 `requireConditional`，true 时执行动作。
     条件为 true 期间仍每轮求值（动作可重复触发）；无论是否 fired 都重置冷却（与原语义一致）；
     每次动作后刷新 `state/curHp` 供同桶后续条件使用，桶末用动作前快照写 `seen`（动作改了资源/内存下轮可见）。
   - 新增观测：`RWX_PROF` 行 `trigCWin=reqSkip/reqEval/batchDefer`；`RWX_SPIKE` 行 `trigC=skip/eval/defer`。

### 验证与部署
- `:core:compileJava`、`:desktop:test`（108 个测试全绿）、`:desktop:packageUberJarForCurrentOS`、`:android:assembleDebug` 全绿；
  `StartingUnitDefeatHeadlessTest` 输出 `tick=1 wipedTeams=[] playerWiped=false lost=false`。
- headless AI 对局（Crossing Large 10p 2sides + `-Drwx.forceMods=MCvsMNv1.1pre-3.36.3`，8500 tick，2 次）：
  - 默认开启：0 异常，对象 664，`pathQ=0/196`；末窗口 `trigWin=112081/67594/cb10002`、
    `trigRWin=65048/0/0/5987/184/52825`、`trigCWin=64394/17822/6508`，`triggers=0.21/0.7ms`；
  - 对照（`-Drwx.trigBatch=1 -Drwx.trigReqCache=0`）：0 异常；末窗口 `trigWin=121007/140502/cb20140`、
    `trigRWin=1084/0/30/7050/223/136467`，`triggers=0.24/1.1ms`；
  - 窗口平均条件求值 61463 → 34114（-44.5%），末窗口 140502 → 67594（-51.9%）。
    headless 仅 ~600 对象，耗时差异不显著（均值 0.12→0.14ms，受 tick1800 单点 24.7ms 离群影响），
    真实对局收益待 `RWX_PROF_RENDER` fps 与波峰 `triggers` 验证。
- 部署（TS=20261218-224815）：备份 `*.bak-20261218-224815`；
  - jar md5 `dd942c6040e4747a208e6fe90d12a254`
  - APK md5 `0dd569fbdee2d92968b9470bb06497cf`
- 开关：`-Drwx.trigBatch=1` 关闭错峰；`-Drwx.trigReqCache=0` 关闭负结果缓存。
- 待实测：真实渲染对局中 `triggers` 波峰是否被削平、`trigCWin` 的 skip/eval/defer 比例、`fps` 前后幅度。

### 12.1 2000 对象极限测试（bench 台架）

- 台架增强：`bench-mod` 新增 `-Dbench.trig=N`（默认 0，保持原纯刷兵基线）：给 `bench:fodder` 挂
  N 组 `autoTrigger:true + requireConditional`（1 条 `self.resource.APS > 6` 封顶 + 每组 2 条
  `self.resource.APS < 1 and memory.reload<=0` / `self.resource.APS >= 6 and memory.reload>0`，
  冷却 `0.1s`=6 帧），复刻模组稳态全 false 的 APS 装填/打空模式。新 jar 已部署到
  `mods/units/bench-mod-1.1.4.jar`（旧包备份 `bench-mod-1.1.4.jar.bak-20261218-233600`）。
- 场景：Beach landing，`-Dbench.target=2000 -Dbench.batch=60 -Dbench.interval=4 -Dbench.spread=8 -Dbench.trig=4 --ticks=1800`
  （494 地图对象 + 1506 个带 9 条触发器的 fodder = 2000 对象），串行各 2 轮：

| 指标（稳态窗口 600–1800 tick） | 默认开启 | 对照（`-Drwx.trigBatch=1 -Drwx.trigReqCache=0`） | 变化 |
|---|---|---|---|
| `BENCH meanMs` | 3.60ms（10 窗口） | 4.16ms（10 窗口） | **-13.5%** |
| `BENCH over17` | 8/3000 | 19/3000 | **-58%** |
| `triggers` 均值 / 窗口最大 | 0.29ms / 5.2ms（单点 11.5ms） | 0.77ms / 9.3ms（单点 24.9ms） | **-62%** |
| 条件求值 `trigWin` eval/窗口 | 稳态 ~1100（首窗 1.4 万） | ~133 万 | **-99.9%** |
| `trigCWin` reqSkip/reqEval/batchDefer（窗口均） | 129.1 万 / 4703 / 14 | 0 / 0 / 0 | — |

- 说明：bench 为 headless 逻辑 tick，不含渲染；真实帧率仍以 `RWX_PROF_RENDER` 的 `fps` 为准。
- 日志：`logs/bench-trig-new.log`、`bench-trig-new2.log`、`bench-trig-old.log`、`bench-trig-old2.log`。

### 12.2 unit-counter A/B 与 JFR 分配采样（2026-12-19）

- **unit-counter A/B**（2000 对象 bench + trig，交错 ON/OFF/ON/OFF 各两轮）：`cMods` 在开关状态下均为
  0.05–0.07ms，**无可测差异**；整体 `meanMs` 1.24–2.54ms 的波动来自机器负载/JIT 漂移。
  headless 台架证伪了「unit-counter 是 headless 瓶颈」的假设；真实对局 gid=1734880052 的
  `cMods=2.21ms` 需在真实渲染对局中禁用该 mod 做 A/B 才能确认，不能由 headless 外推。
- **JFR 分配采样**（`-XX:StartFlightRecording=...settings=profile`，2400 tick，4403 条
  `ObjectAllocationSample`，`logs/alloc-trig-2000.jfr`）：
  - 启动阶段：模组 INI 解析（`CustomUnitConfigParser.parseCustomActionDef` 127.9MB、
    `IniFile.getHash/trackReadWithSource/checkForUnusedKeys` 共约 150MB）与纹理加载
    （`SkiaTexture.readPixels` 约 100MB），均为一次性。
  - 稳态（tick 1500+）约 173MB/20s，过滤启动栈后无单一大热点：`char[]` 114MB（栈折叠）、
    `PathCostMap.a()` 的 `ShortPair` 6.7MB、`UnitTypeEnum.values()` 4.5MB（每次 clone 枚举数组）、
    `RwxFactoryKind.collectProduced/collectOutputs` 3.4MB、`UnitPrice.b` 3.1MB。
  - 之前已池化的 `AiEconomy.Cost` / `PathCostMap.byte[]` / `PathEngine ListItr` / `CustomUnit.by UnitPrice`
    在本次 JFR 中不再出现，池化生效；headless bench 的 `gc=0ms`，分配非该场景瓶颈。
- 调整后的优化重点：真实渲染对局 FPS 复测 → 真实对局 unit-counter A/B → objects/uMove 算法/LOD（非分配）→ 渲染 u_layer/ui。

## 13. AI 建造尖峰治理 + 自动索敌周期（2026-12-19 上午）

依据新对局 gid=1859134941（4514 对象，FPS 27.3）的日志：37 条 `RWX_SPIKE`（avg 63.2ms、max 95ms，
`worst=teams` 31/37），段均值 `teamAI 37.5 / aiZones 36.1 / aiStrat 34.3 / aiTBU 29.1 / aiLoc 26.4`。

### 13.1 AI 建造无解结果冷却（`BaseZone.tryBuildUnit`）
- 根因：`tryBuildUnit` 失败后下一轮重试，无解类型每轮重扫 `findBuildLocation`（网格 120 候选 ×
  canPlace × PlacementSolver.audit）。日志显示 `no-location-audit-rejected` 315 次、
  `naval-territory-not-ready` 364 次、`fallback-no-place` 167 次反复出现。
- 改动：新增 `rwxLocFailType/rwxLocFailUntilTick`（`RWX_LOC_FAIL_COOLDOWN` 默认 180 tick，
  `-Drwx.locFailCooldown=0` 关闭），仅在确定性无解分支调用 `rwxNoteLocFail`：
  `no-location(-audit-rejected)`、`no-resource`、`fallback-no-place`（兜底扫完整圈仍无解）、
  `naval-territory-not-ready`。`no-builder` / `cannot-afford` / `action-locked` 不冷却。
- 诊断：`BaseZone.rwxLocFailCached` 计数（缓存命中跳过次数）。

### 13.2 每 tick 全局落点审计预算（`AIStrategyNode.rwxAuditPlacementAt`）
- 根因：一次 `PlacementSolver.audit` 是 64×64 网格双 flood，多个基地同帧并发叠加。
- 改动：`RWX_AUDIT_PER_TICK`（默认 8，`-Drwx.auditPerTick=0` 关闭）全局计数；预算用尽后本 tick
  后续审计直接返回 false（视作被拒，下 tick 重来，不堵死模拟）。`rwxGridPlanBuildLocation` 内联
  计数（预算用尽且无有效候选时返回 null 但不打 no-location 标记、不冷却）；
  `rwxAuditPlacementAt` 入口检查 + 实际 audit 时自增。

### 13.3 自动索敌搜索周期乘数（`OrderableUnit` `RWX_ACQ_PERIOD`）
- 根因：4514 对象时 `uCollQ`（`queryNearbyCollisionUnits` 空间索引目标搜索）2.40ms/帧，
  嵌在 `uTarget` 2.91ms 里（占 82%）；约 184 单位/帧在搜索、每次 13µs（含逐候选
  `canAttackUnitType` 的标签/逻辑求值）。搜索由 `turretRotation` 20~29 帧周期节流。
- 改动：`turretRotation = (20.0f + posX%5 + posY%5) * RWX_ACQ_PERIOD`；`-Drwx.acqPeriod=N`
  （默认 1 = 原版行为，2~8 可拉长周期，搜索频率降到 1/N）。相位仍由 posX/posY 决定，锁步确定性不变。
  注意：默认 1，需真实对局按 `-Drwx.acqPeriod=2` 实测后再决定是否默认开启。

### 验证与部署
- `:core:compileJava`、`:desktop:test`、`:desktop:packageUberJarForCurrentOS`、`:android:assembleDebug` 全绿。
- 2000 对象 bench（Beach landing + `-Dbench.trig=4`，1200 tick）：稳态 meanMs 1.84–2.31ms，0 异常。
- headless AI 对局（Crossing Large 10p 2sides + MCvsMN，8500 tick）：0 异常，`pathQ=0/91–107`。
  （`aiTBU` 仍有一次 51ms 属约 646 对象下首次选址，预算只在无解分支生效。）
- 部署（TS=20261219-111241）：备份 `*.bak-20261219-111241`；
  - jar md5 `fc79ed557cb3de298d78d9549011f230`
  - APK md5 `3af2698f5147f5ab972349f1d25603e1`
- 待真实对局实测：`aiTBU`/`aiLoc` 尖峰是否回落（看 `RWX_SPIKE` 的 `worst=teams` 是否减少）、
  `aiTBU` max 是否由 50–60ms 降到 10ms 内；`-Drwx.acqPeriod=2` 时 `uCollQ`/`uTarget` 是否减半。

### 13.4 索敌逻辑调研与空闲单位周期（2026-12-19 午）

业界 RTS 索敌优化主流：spatial hash grid + 分帧错开（staggered）扫描 + 事件驱动重扫。
核实本引擎现状：
- 空间索引已按 32 格分桶、按队伍分桶（`UnitSpatialIndex`）；
- 已有分帧错开：`turretRotation` 20–29 帧周期、相位由 `posX/posY` 决定；
- 已有“有目标不重扫”：`attackTarget != null` 且射程内（`z3=false`）不搜；
- 已确认 `SingleTargetPassiveCallback` 的 `canAttackUnitType` 对常量 `LogicBoolean` 只做虚调用（开销低），
  `AnimationTag.a` 是线性数组遍历（开销不大）。故 13µs/次的开销主要是空间索引遍历 + 逐候选
  `canAttackUnitType`/`b(baseUnit,true)` 的谓词链。
- 结论：剩余可做的是「空闲单位（attackTarget==null）拉长周期」和「`aQ`/`aR` 两次空间查询合并」，
  无需重做索引。

**改动**：新增 `RWX_ACQ_IDLE_PERIOD`（`-Drwx.acqIdlePeriod=N`，默认 1=原版）：
`attackTarget == null` 的单位搜索周期 = `(20+posX%5+posY%5) * RWX_ACQ_PERIOD * RWX_ACQ_IDLE_PERIOD`；
追击中（有目标但超射程）不受其影响。相位仍由 `posX/posY` 决定，锁步确定性不变。
- 验证与部署（TS=20261219-112815）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `b460ac9dcc13a47622de495540bf8a3a`，
  APK md5 `3be2ec3df791753503676f55f857b6d4`；旧包备份 `*.bak-20261219-112815`。
- 建议实测命令：真实对局加 `-Drwx.acqIdlePeriod=4`，看 `uCollQ`/`uTarget` 与单位反应。

## 14. 布局稳定化：不再因单栋建筑变化整体重建（2026-12-19 中午）

依据新对局 gid=1791413306（4681 对象，FPS 54.7）：AI 建造尖峰从 37 条降到 4 条，
`aiLoc` 窗口均值 2.31→0.25ms（-89%），但单次峰值仍 50–53ms，且 `aiFb=0`（不在兜底路径）。

- 根因：`rwxLayoutPlan` 的缓存失效判据里有 `rwxCache.teamBuildingVersion == rwxTeamBuildingVersion()`。
  `teamBuildingVersion` 在建筑加入/移出队伍时自增（TeamUnitStats.a/b），后期 AI 每建/毁一栋楼
  就让该队**所有基地**的布局缓存同时失效，下一次 `findBuildLocation` 重建：
  扫全场 4681 单位 + `BaseLayoutPlan.build`（网格划分 + 每格打分），单次 50–53ms。
- 改动（`AIStrategyNode.rwxLayoutPlan`）：
  - 去掉 `teamBuildingVersion` 触发重建。布局只关心宏观状态（基地位置/半径/格子尺寸/敌人方位）；
    个别己方建筑增删对分区打分影响很小，不值得整体重算；
  - 位置/半径/格子尺寸变化仍立即重建（基地被挪走必须重算）；
  - TTL（`RWX_AI_LAYOUT_TTL`，默认 15000ms）兜底重算布局；
  - 新增最小重建间隔 `RWX_AI_LAYOUT_MIN_INTERVAL`（默认 8000ms，0 关闭）：TTL 小于该值时
    也至少间隔这么久才重建，防止短路重算。
- 验证与部署（TS=20261219-114700）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `df414c03e0403b179bc79612c06c277f`，
  APK md5 `b7c5f4988f6eca10fc48136b6c9988ae`；旧包备份 `*.bak-20261219-114700`。
- 待实测：真实对局 `aiLoc` 单次峰值是否从 50–53ms 回落；`rwxLayoutPlan` 是否只在
  TTL（15s）或基地移动时重建（可按 `RWX_AI_BUILD_*` 日志间接判断）。

## 15. AI 决策校对器（游戏内，2026-12-19 中午）

- 新增 `AiAdjudicator`（`core/.../game/ai/AiAdjudicator.java`）：AI 在真正下发建造/生产命令前
  的**独立复核层**，只看当前世界硬状态，不信上游中间结论。
- 校对项（任一不通过即拦截、调用方视为本次决策无效）：
  1. 类型有效性：`null` / 模组 `CustomUnitConfig.disableUse`；
  2. 同队同类型短时去重（`DEDUP_TICKS=8` tick，按 teamId 记录，避免上游短时间反复尝试刷屏）；
  3. 可选经济复核：`checkAfford=true` 时调 `AiEconomy.rwxCanStart`（默认调用方已判过，不重复）。
- 接入点：`BaseZone.tryBuildUnit`（建筑决策入口）、`BaseZone.buildUnit`（出兵/生产入口）。
- 开关：`RWX_AI_ADJUDICATE`（`-Drwx.aiAdjudicate=false` 关，默认开）。
- 诊断：每 600 tick 输出 `RWX_AI_ADJUDICATE allowed=.. blocked=.. (null=.. disabled=.. dup=.. runtime=..)`。
- 验证与部署（TS=20261219-120600）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `50da7a4ca7f3e95f6d681ef1112cb3d7`，
  APK md5 `d24d9257ad257a0e0db4c864239ca15c`；旧包备份 `*.bak-20261219-120600`。

## 16. AI 兵种结构：高价值 / 自定义资源 / 海军单位（2026-12-19 下午）

问题：AI 不怎么出高价值单位、自定义资源单位、海军单位。定位到两处：

### 16.1 权重随价格递减（高价值/自定义资源单位被压）
- `AiEconomy.rwxPriorityMultiplier` 里 `mult = cost.weight = 1/(1+burden)`，
  `burden = 造价/队伍可得资源` —— 实测 `RWX_AI_COST`：aaBeamGunship(6000) weight 0.180、
  fireBee(12000) 0.112、mechFlyingTakeoff(8000) 0.150，而 helicopter(650) 0.860。
  抽中概率与价格成反比。
- 改动（`AiEconomy.rwxPriorityMultiplier`，开关 `RWX_AI_VALUE_WEIGHT`，默认开，`-Drwx.valueWeight=false` 关）：
  - **高价值地板**：等价造价 ≥1000 时 `mult = max(mult, 0.35+0.30*min(1, equiv/4000))`
    （1200→0.42，4000→0.60，封顶 0.75）；
  - **自定义资源单位**（`price.k` 含正数条目）：`mult *= 1.5`，且地板 0.35；
  - **海军单位**（原型 `getMovementType()==WATER`）：`mult *= 1.3`。
  - 买不起仍由 `affordable`/`rwxCanStart` 硬否决，不影响真实扣费。

### 16.2 海军兵种平时根本不抽（三层门）
- `tryBuildCombatUnits` 里海军抽取条件：`isPathfindingOverloaded() && buildingCount<i && 随机<35%`，
  且只抽 2 个候选（陆/空是 4）。
- 改动（开关 `RWX_AI_NAVAL_POOL`，默认开，`-Drwx.navalPool=false` 关）：
  `buildingCount<i && (isPathfindingOverloaded() || 随机<35%)` 时抽海军，候选数 2→4。
- 海军工厂建造仍受 `naval-territory-not-ready`（占领区 ≥5 建筑未成型）约束——这是原版规则，未改。

- 验证与部署（TS=20261219-121821）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `d416d008dca9b6177e138a16ee09469f`，
  APK md5 `6a3fd541dc94a027014c72bdbf1fb2f6`；旧包备份 `*.bak-20261219-121821`。
- 待实测：`RWX_AI_COST` 里高价值单位 weight 是否明显抬升；新对局海军单位数量、自定义资源单位数量是否增加。

## 21. 有钱阵营也不出高价值海军：缺资源 → 优先造产该资源的建筑（2026-12-19 下午）

用户指出「其他有钱的阵营几乎不出高价值海军，资源不足这件事我知道」。日志进一步定位：

- 全对局 `RWX_AI_BUILD_ISSUE` 与 `BUILD_FAILED` 里**海军兵种（非工厂）一次都没出现**（ISSUE/FAILED/pick 全空）；
- 但在 `RWX_AI_COST` 里有 392 条海军单位记录（高价值海军被抽中参与权重计算）——
  即它们被抽中，但最后 `buildUnit` 返回 false；
- `buildUnit` 第一步 `findFactoryForUnitType(...)` 要求 `unitAction.canAfford(...)`（按**特定自定义资源库存**判）；
  富阵营 `resBudget=1004225` 但 `customDeficit` 仍旧巨大（从军级战舰 424000、战列舰 56500）→
  `canAfford` 永远 false → `findFactoryForUnitType` 返回 null → 高价值海军“从没造过”。
- 所以「总预算高」≠「那种特定自定义资源够」：总预算把各种资源加权求和，单项库存可能见底。

**修复**（`AiEconomy`，开关 `RWX_AI_RES_PRODUCER`，默认开，`-Drwx.resProducer=false` 关）：
- 新增 `rwxNeededResources(ai, tick)`：遍历 `UnitTypeEnum.ae` 里 WATER 且造价含自定义资源的单位，
  把「队伍库存 < 其需求」的资源记入 needed 集合（每 20 tick 重算，WeakHashMap 按队缓存）；
- `rwxPriorityMultiplier` 里：建筑（有 `generationTemplate`）若产 needed 里的资源 →
  `mult *= 2.2`，让 AI 先造产这种资源的建筑（矿场/工厂），把钱花在「补资源」上，
  攒够后 `canAfford` 才通过、高价值海军才造得出。
- 说明：没有放宽 `canAfford`（不放行欠费建造），只通过“造产资源建筑”间接解决。

- 验证与部署（TS=20261219-145303）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；headless 800 tick 0 异常；
  jar md5 `fa133354f1a3469a9cc9127639010e83`，APK md5 `3597ef2be2dd4d84877cd5bc9325c80d`；
  旧包备份 `*.bak-20261219-145303`。

## 22. 价值计算的量纲问题：customDeficit 是「资源数量相加」而非 credits（2026-12-19 下午）

用户质疑 `customDeficit=424000` 太大、怀疑价值计算有问题。核实结果：

- 新增诊断 `RWX_AI_RES_NEED <unit> need/stock=[资源=需求/库存 x权重,...]`（`rwxPriorityMultiplier` 内，
  超 40 条 COST 限流内一起打）。
- 实测（headless Crossing Large）：`从军级战舰 need/stock=[g_EGJ=24000/-1x1.0, g_银狮=400000/-1x1.0]`；
  查模组 `mods/.../ATS/单位/载具/M3/Alexander Nevsk/战列舰.ini` 第 9 行：`price: EGJ=24000,银狮=400000`。
  → 需求本身是模组原值，不是算错。
- **但量纲确实有问题**：`customDeficit = Σ (need - stock) × resourceWeight(r)`，
  `resourceWeight` 取 `Resource.valueInStats`（模组没写 → 默认 1.0），也就是
  **1 银狮 = 1 EGJ = 1 credits** 直接相加。
  而该模组里银狮是大数资源：`外挂.ini: addResources:银狮=10000000`（开局 1000 万）、
  `重工H.ini: generation_resources:EGJ=4000,银狮=511100`。
  所以：`customDeficit=424000` 是「40 万银狮 + 2.4 万 EGJ 的数量和」，折成 credits 等价大概只有几万。
- 同源问题：`rwxResourceBudget` 也把 `stock × resourceWeight` 直接相加 → 银狮 1000 万让
  `resBudget` 虚高到 100 万+（之前看到的 `resBudget=1004225` 就是这么来的），
  把它当成「有钱」是误判。
- 待定：给 `resourceWeight` 做**跨资源归一化**（按模组产出速率 / 初始资源量 / 该资源实际
  产出建筑的量级），让银狮、联盟币这种「大数资源」不再与 credits 1:1 计。
  这会影响所有用 resourceWeight 的地方（预算、权重、缺口），需用户拍板口径。

- 部署（TS=20261219-150958）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `05fca84f2df504fdd04130ff8dc98ac4`，
  APK md5 `b5fb7d4d5bf9a4aa4c2340f2a167ce1c`；旧包备份 `*.bak-20261219-150958`。

## 44. AI 专属日志 + 每 AI 玩家队列计入 + 无头十倍速 30000 tick 实测（2026-12-20 晚）

用户：「带着 MCvsMN 模组进行无头测试，30000 TICK，游戏十倍速。在测试之前记得专门分个 AI 日志，
然后 AI 日志分一下每个 AI 玩家的队列计入」。

- **AI 专属日志**（`RwxLog`）：新增 `AI` 分类 → `logs/rwx-ai.log`；
  前缀 `RWX_AI_`、`RWX_AISTATS`、`RWX_QUEUE_COMP`、`RWX_FACTORY_POOL`、`RWX_BUILDER`
  从 `rwx-battle.log` 分到 `rwx-ai.log`（桌面 `GameEngine.logError` 与安卓 `FileLoggingTree` 共用同一分流）。
- **每 AI 玩家队列计入**（`AIController.rwxDumpQueueCompositionIfNeeded`，每 3000 tick）：
  - `RWX_AI_QUEUE team=X tick=T factories=F builders=B producing=P queued=Q total=P+Q
    builderProducing=.. builderQueued=.. factoryUnits=[..] builderUnits=[..]` —— 本玩家汇总；
  - `RWX_AI_QUEUE_FACTORY team=X tick=T factory=.. producing=.. queued=[..]` —— 每个有队列的工厂；
  - `RWX_AI_QUEUE_BUILDER team=X tick=T builder=.. producing=.. queued=[..]` —— 每个有队列的建造者；
  - 保留旧 `RWX_QUEUE_COMP team=..` 聚合行。
  - 修正计入口径：`CustomUnit` 全部实现 `FactoryQueueInterface`，新增 `rwxUnitHasProduceAction`
    判「真有产兵动作或队列非空」才算工厂，避免把全部战斗单位计成工厂（team 5 的 `factories` 从 988 降到实际数量）；
    建造者本体（`m()`）队列单独计入 `builder*` 字段，不混入工厂生产队列。
- **无头十倍速**：`HeadlessDesktopRunner` 支持 `-Dbench.speed=N`（默认 1），循环里
  `HeadlessGameSession.setGameSpeed(N)` → `GameEngine.gameSpeed = N`（与游戏内快进同口径）。
  日志验证：`RWX_AI_SERIAL_WAIT team=2 tick=335 ... since=55610`（`since` 为 gameTimeMillis；
  1x 时 tick 335 应约 5583ms，实测 55610ms ≈ 10x）。
- **实测**（`MCvsMNv1.1pre-3.36.3`，Crossing Large 10p，2sides，`--ticks=30000`，`-Dbench.pace=false -Dbench.speed=10`）：
  30000 tick 完成（tick 29999/30000），AI 日志与战斗日志 0 异常；新追加的 battle 日志中 AI 行 0 条
  （全部进入 `rwx-ai.log`，共 7624 行）。
  - 每玩家队列末次采样：team=1 tick=29999 factories=8 builders=312 producing=7 queued=10；
    team=2 tick=27023 factories=8 builders=168 producing=8 queued=9；
    team=3 tick=27022 factories=30 builders=315 producing=15 queued=15；
    team=4 tick=27021 factories=26 builders=374 producing=10 queued=11；
    team=5 tick=3020（3k 后停止更新）；team=7 tick=3017（3k 后停止更新）。
  - 队列内容以建造者（工蚁、余辉筑基虫）与中低阶战斗单位为主；本局 headless 未出现 `RWX_AI_NAVAL_*`，
    无海军/高价值单位进入队列。
  - 下单校对：`RWX_AI_ORDER_ADJUDICATE` 按玩家输出，拒绝原因只有
    `already-ordered-this-tick`(304) 与 `builder-busy-this-tick`(13)，无非法订单。
- 构建：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` + `:android:assembleDebug` 通过。
  部署 TS=`20261220-192911`：jar md5 `d7fdfe703771ab209a37d52514923f6a`，
  APK md5 `aa4720e60495e318b31f74ba843eb029`；日志存档 `logs/ai-verify-10x-30000-v1-20261220.log`（v1）、
  `logs/battle-verify-10x-30000-v1-20261220.log`。

### 44.1 更正：之前测试混入了 WCMOD 遗骸与血统（MOD 没开对）

用户质疑「你确定你开对 MOD 了？」后核对 stdout `Mods data loaded` 发现：
- `-Drwx.forceMods=MCvsMNv1.1pre-3.36.3` **只把匹配模组从 disabled 改成 enabled**，
  不会关闭 `preferences.toml` 里原本 enabled 的其它模组；
- 当时 `preferences.toml` 的 `modSettings` 里 **WCMOD 遗骸与血统0.1L（1779MB）与 unitcounter:hud 是 enabled**，
  所以实际加载的是 **MCvsMN + WCMOD + HUD**；`RWX_AI_QUEUE` 里出现的
  太空浪人/余辉/工蚁/狂战士/HK铁骑/SDD 等全部来自 WCMOD，不是 MCvsMN。
- 修正：`ModManager.loadSelection` 新增 `-Drwx.onlyMods=...`（`RWX_ONLY_MODS` 同效）——
  只启用匹配的非内置/非核心模组，其它一律禁用并打 `loadSelection: rwx.onlyMods disabled:...`。
  带 MCvsMN 做无头测试必须同时传 `-Drwx.forceMods=... -Drwx.onlyMods=...`。
- 另修：MCvsMN 自定义单位的队列 Projectile `unitType` 为 null（只存 actionId `j`），
  新增 `rwxResolveProjectileUnitType` 通过 `validateActionId` 反查 unitType/attached/CustomAction spawn，
  队列明细不再全是空名；每工厂队列按 `名称x数量` 聚合（最多 12 类，超出显示 `...(+N)`）。

**干净 MCvsMN 重跑**（`-Drwx.forceMods=MCvsMNv1.1pre-3.36.3 -Drwx.onlyMods=MCvsMNv1.1pre-3.36.3`，
其余同上，30000 tick、10x）：
- stdout `Mods data loaded`：只有 MCvsMN（245.71MB）未标 disabled，WCMOD/HUD/崩坏3rd/bench 等全部 disabled；
  AI 日志中 WCMOD 单位（太空浪人/余辉/工蚁/狂战士/HK铁骑）0 次，MCvsMN 单位正常出现。
- 30000 tick 完成（tick 29999/30000），AI 日志 6858 行，0 异常；10x 验证 `tick=133 since=22078`
  （1x 应约 2217ms，实测 22078ms ≈ 10x）。
- **各 AI 玩家末次队列计入**：
  - team=1 tick=29999 factories=25 builders=18 producing=6 queued=2257 total=2263
    `factoryUnits=[独眼巨人M2x405,光域铁骑x1,反坦独眼巨人M3x33,掷弹兵x582,反坦独眼巨人M2x464,巨型木星炮核心x2,独眼巨人M3x28,ATS轻步兵x642]`
    明细：轻工ATS 在产 ATS轻步兵 排队 `ATS轻步兵x369,掷弹兵x316`；
    ACGN兵营T2 在产 反坦独眼巨人M2 排队 `反坦独眼巨人M2x270,独眼巨人M2x201,光域铁骑x1,?x1`；
    武器工厂T3 在产 巨型木星炮核心；ACGN总部T3 排队 `?x103,反坦独眼巨人M3x33,独眼巨人M3x28`。
  - team=5 tick=27020 factories=9 builders=13 producing=6 queued=997 total=1003
    `factoryUnits=[独眼巨人M2x409,光域铁骑x2,反坦独眼巨人M3x40,反坦独眼巨人M2x350,巨型木星炮核心x4,独眼巨人M3x49]`。
  - team=6 tick=3018 factories=8 builders=1 producing=2 queued=157（轻工ATS：ATS轻步兵、掷弹兵）。
  - team=2/3/4/7 约 3k tick 后无工厂/无队列（停止更新）。
  - `?` = action 无 unitType 且 spawn 列表未解析出的队列项。
- **关键发现**：干净 MCvsMN 下 AI 队列严重堆积——team=1 从 tick 2999 的 160 涨到 tick 29999 的 2257，
  team=5 最高 997；队列里全是独眼巨人M2/M3、反坦独眼巨人、掷弹兵、ATS轻步兵等中低阶单位，
  仅 6~10 个工厂在产却排了上千个。本局有海军：`RWX_AI_NAVAL_DRAW` 352 次、`naval=true` 380 次，
  伊魂级巡洋舰/长枪级/碧蓝级/出发级护卫舰有抽中与建造（`UNIT_BUILT` 见 tick≈27143+）。
- 部署 TS=`20261220-203826`：jar md5 `c94c080969d0b0261ffd83ed9a61b465`，
  APK md5 `0d2a9e5e2aad4b26db6bf25313db9923`；日志存档
  `logs/ai-MCvsMN-only-30000-10x-20261220.log`（干净重跑）、
  `logs/ai-MCvsMN-only-v1-nonames-30000-20261220.log`（干净但队列名未解析）、
  `logs/ai-polluted-WCMOD-30000-20261220.log`（被 WCMOD 污染，作废）。

### 44.2 队列计入重写：所有玩家、所有队列、按动作+spawnCount（2026-12-20 晚）

用户指出上一版队列计入严重残缺：只记了 team 1/5/6，其它参战玩家全漏；工厂判定依赖「当前可用产兵动作」
会漏掉隐藏/不可用/空队列工厂；队列项只取 `projectile.unitType` 全是 `?`；一个 `produceUnits` 刷多个单位被按 1 计；
且把队列当成单位全部来源（有相当一部分单位是触发器/刷出来的），在数据残缺时下了结论。

重写为 `io.github.rwx.ai.AiQueueAccounting`，由 `GameLogic` 每 600 tick 遍历
`PlayerTeam.k(0..TEAM_NEUTRAL-1)` **所有存在的玩家**（AI / 非 AI / 已灭亡都记）：
- `RWX_AI_ROSTER team=.. tick=.. kind=.. alive=.. units=.. [单位x数量..]`：实际存活单位清单（含刷出来的），与队列分开；
- `RWX_AI_QUEUE team=.. tick=.. kind=.. alive=.. units=.. queueCapable=.. factories=.. builders=.. other=..
  producingEntries=.. producingUnits=.. queuedEntries=.. queuedUnits=..
  producingActions=[..] queuedActions=[..] producingUnitMix=[..] queuedUnitMix=[..]`：汇总；
- `RWX_AI_QUEUE_FACTORY/BUILDER/OTHER team=.. tick=.. factory|builder=.. producing=[..] queuedEntries=.. queuedUnits=.. queued=[..] queuedUnitMix=[..]`：
  **每个队列能力单位一行（含空队列）**；队列项格式 `@动作名[actionId]=>{产出单位x数量,...}x项数`；
  产出数量按 `UnitSpawner.rwxSpawnedUnitCounts()` 的 `spawnCount` 累加（`produceUnits` 与 `spawnUnits` 都读）；
  不产单位的动作按动作名记录，不再出现 `?`；
- 工厂静态判定：`CustomUnitConfig.rwxActionDefs()` 里存在 `SpawnUnitAction`（produceUnits/spawnUnits 非空）即算工厂，
  不看当前动作可见性/资源；建造者按 `useAsBuilder`；其余带队列单位归 `OTHER`，保证不漏；
- 删除 `AIController.rwxDumpQueueCompositionIfNeeded` 及其 `updateCoreLogic` 内调用。

**30000 tick 10x 干净 MCvsMN 重跑**：AI 日志 28163 行、0 异常、`?` 0 次；8 个玩家（team 0..7）各 50 次采样。
各玩家最后存活采样（units/ factories/ builders/ other/ queuedEntries/ queuedUnits）：
- team=0(GameTeam) tick=2400：1/0/1/0/0/0
- team=1 tick=1800：4/3/1/0/4/4
- team=2 tick=4800：35/7/5/3/23/71
- team=3 tick=1800：8/3/1/2/4/4
- team=4 tick=6000：16/10/5/1/9/7
- team=5 tick=30000：**1639/333/131/20/14979/197766**（producingEntries=113, producingUnits=895）
- team=6 tick=1200：24/5/1/0/32/320
- team=7 tick=1200：2/0/1/0/0/0
team=5 tick=30000 明细共 484 行（333+131+20），其中非空队列 118 行：
ACGN兵营T2×41（每个 300~422 项）、武器工厂T3×32、ACGN总部T3×22、OTHER 木星炮塔T3×11/MC矿场T3×5/ACGN反应炉T2×4、MC史诗级工厂×3。
主要队列动作：`Heavy Weapon Platoon[_6]`×6069（每项 反坦独眼巨人M2×10+防空独眼巨人M2×5）、
`Infantry Platoon[_5]`×5993（独眼巨人M2×10+反坦独眼巨人M2×5）、`Infantry Platoon[_2]`×571、
`Heavy Weapon Platoon[_3]`×546、`Convert Raw Ore[_5]`×557、`Convert Originium[_4]`×562、
`Exchange for Alliance Coin[_6]`×537、`ACGN Alliance Giant Jupiter Cannon[_12]`×22、
`_8=>{光域铁骑x1}`×40、`ACGN Alliance Radiant Cavalry[_7]`×41 等。
（部分动作如 Convert/Exchange/Giant Jupiter Cannon/Radiant Cavalry 的 `queuedUnits=0`，即按当前解析没有 spawn 单位，仅按动作计数。）

- 完整报告 `logs/ai-queue-full-report-20261220.txt`（956 行：8 玩家×50 次采样概览 + 各玩家最后存活采样全部明细）。
- 部署 TS=`20261220-214708`：jar md5 `e2018dfce82ddf90cc8d861fb0c5ff84`，
  APK md5 `4a2f53aa423997ec0aa7b55895e9868f`。

### 44.3 换图 MANY ISLANDS LARGE + 20 倍速连跑三次（2026-12-20 晚）

用户要求：地图换成 MANY ISLAND LARGE，20 倍速，跑三次。

- 地图：`maps\skirmish\[z;p10]Many Islands Large (10p).tmx`（8 个参战玩家 team 0..7，其中 team0 为 GameTeam 控制方，其余为 AI）。
- 命令（三次相同，仅日志按次归档）：
  `./runtime/bin/java.exe -Dbench.pace=false -Dbench.speed=20 -Dlaunch.dir="D:/Game/RWX-整合包" -Drwx.forceMods=MCvsMNv1.1pre-3.36.3 -Drwx.onlyMods=MCvsMNv1.1pre-3.36.3 -jar RWX-windows-x64-1.1.4.jar --render-backend=headless --map="maps\skirmish\[z;p10]Many Islands Large (10p).tmx" --team-layout=2sides --auto-start-battleroom --ticks=30000`
- 倍速口径：`-Dbench.speed=20` 每帧设置 `gameSpeed=20`，`GameLogic.update()` 里 `deltaSpeed *= gameSpeed`，
  即与游戏内 20 倍快进同口径（每 step 的模拟时间 ×20，tick 计数仍按 step 递增，采样仍每 600 step）。
- 核对：三次 stdout 的 `Mods data loaded` 均**只有** `MCvs.mn:战争黎明-v1.12`（245.3MB）启用，
  WCMOD 遗骸与血统 / 单位计数 HUD / Bench Ramp / Mega Builders / My First Mod / Voxel Loader / 崩坏3rd 全为 disabled；
  三次 stdout Exception/Error 计数 0；AI 日志各 400 条 `RWX_AI_QUEUE`（8 玩家 × 50 次采样，tick 600..30000），`?` 出现 0 次。
- 注意：`logs/rwx-ai.log` 是追加写入，三次归档已按字节偏移切出干净日志
  `logs/ai-manyisland-20x-run{1,2,3}-clean.log`（否则前一次数据会混进下一次）。

三次结果（各玩家最后存活采样，units / factories / builders / other / queuedEntries / queuedUnits）：

| run | 玩家 | 最后存活 tick | units | fac/bld/oth | qE / qU | 存活到 30000 |
|---|---|---|---|---|---|---|
| 1 | t0(GameTeam) | 1200 | 1 | 0/1/0 | 0 / 0 | 否 |
| 1 | t1 | 2400 | 2 | 1/0/0 | 17 / 121 | 否 |
| 1 | t2 | 3000 | 163 | 3/1/0 | 206 / 2060 | 否 |
| 1 | t3 | 1800 | 2 | 0/1/0 | 0 / 0 | 否 |
| 1 | t4 | 600 | 1 | 0/1/0 | 0 / 0 | 否 |
| 1 | t5 | 4800 | 3 | 2/0/0 | 2 / 2 | 否 |
| 1 | t6 | 30000 | **1987** | 231/280/66 | 36502 / 8422 | **是** |
| 1 | t7 | 1200 | 1 | 0/1/0 | 0 / 0 | 否 |
| 2 | t0(GameTeam) | 2400 | 2 | 0/1/0 | 0 / 0 | 否 |
| 2 | t1 | 1800 | 6 | 4/0/0 | 52 / 363 | 否 |
| 2 | t2 | 2400 | 168 | 2/1/1 | 27 / 260 | 否 |
| 2 | t3 | 30000 | 8 | 8/0/0 | 0 / 0 | **是**（仅 8 辆 MC三轮车M2，无可用产兵动作） |
| 2 | t4 | 3600 | 14 | 5/1/1 | 118 / 2 | 否 |
| 2 | t5 | 30000 | **1407** | 116/51/16 | 11802 / 100769 | **是** |
| 2 | t6 | 1800 | 13 | 2/1/0 | 1 / 0 | 否 |
| 2 | t7 | 3000 | 1 | 1/0/0 | 0 / 0 | 否 |
| 3 | t0(GameTeam) | 600 | 1 | 0/1/0 | 0 / 0 | 否 |
| 3 | t1 | 1200 | 10 | 4/2/0 | 86 / 949 | 否 |
| 3 | t2 | 4200 | 347 | 26/6/1 | 407 / 4000 | 否 |
| 3 | t3 | 30000 | 8 | 8/0/0 | 0 / 0 | **是**（仅 8 辆 MC三轮车M3） |
| 3 | t4 | 600 | 1 | 0/1/0 | 0 / 0 | 否 |
| 3 | t5 | 30000 | **1329** | 38/6/0 | 1793 / 18512 | **是** |
| 3 | t6 | 30000 | **1439** | 99/13/0 | 2218 / 22160 | **是** |
| 3 | t7 | 1200 | 8 | 4/1/2 | 4 / 4 | 否 |

- 存活玩家末期构成（RWX_AI_ROSTER 实际单位，含刷出来的）：
  - run1 t6：1987 单位，含 暗红物质转换厂MN×430、迷你轻步兵×305、施工无人机×279、多功能炮塔T3×120、迷你狙击兵×117、
    迷你能量转换器×66、ATS轻步兵×57、上浮的烈火级攻击潜艇×24、极速号×24、迷你空军基地T32×7 等；
    其队列 qE=36502 中绝大部分是 8 种 `Stacks of ...` 资源类动作（每种 3700+ 项、queuedUnits=0），
    真正产兵的是 `Infantry Squad[_1]`/`Heavy Infantry Squad[_2]`（按采样累计产出 迷你轻步兵/迷你火箭筒步兵/迷你狙击兵 等）。
  - run2 t5：1407 单位，含 反坦独眼巨人M2×307、独眼巨人M2×187、独眼巨人×58、反坦独眼巨人×33、ACGN实验级船坞×33、
    人机MC基地车2×16、出发级护卫舰×15、ACGN反应炉T2×12、ACGN总部T3×10 等；队列主力
    `Heavy Weapon Platoon[_6]`（反坦独眼巨人M2×10+防空独眼巨人M2×5）、`Upgrade - T3[ACGN反应炉T2_0]`、`_13=>{巨型木星炮核心x1}` 等。
  - run3 t5：1329 单位，含 反坦独眼巨人M2×315、反坦独眼巨人M3×297、独眼巨人M3×225、独眼巨人M2×209、
    防空独眼巨人M2×96、防空独眼巨人M3×75、独眼巨人×30 等，全为 ACGN 系，队列以 `Heavy Weapon Platoon[_6]` 为主。
  - run3 t6：1439 单位，含 ATS轻步兵×694、掷弹兵×282、安东星重步×197、ATS迫击炮兵×58、集风器×31、
    安东星潜艇×27、重工ATS×16、战车生产线T3×15、人机安东星基地×11、ATS矿场×7 等；
    队列以 `Airfield[_26]`、`Infantry Squad[_1]`、`Heavy Weapon Squad[_2]`、`Surface-to-air turret[_23]` 等为主。
- 口径提醒：`factories` 是静态判定（动作表含 spawn/produce 即算工厂），run2/run3 的 t3 末期 8 辆 MC三轮车
  因车辆动作表含刷单位动作被计入 factories，但当前无可用产兵动作，故 queuedEntries=0；并非漏记。
- 完整报告 `logs/ai-manyisland-large-20x-3runs-report-20261220.txt`（2750 行：核对、概览、各玩家最后存活采样全部明细含 ROSTER、
  三次全量采样表、按玩家队列动作汇总）；stdout 存档 `logs/stdout-manyisland-20x-run{1,2,3}-20261220-220630.log`，
  原始归档 `logs/ai-manyisland-20x-run{1,2,3}-20261220-220630.log`、`logs/battle-manyisland-20x-run{1,2,3}-20261220-220630.log`。
- 本次未改代码，jar 仍为 TS=`20261220-214708`（md5 `e2018dfce82ddf90cc8d861fb0c5ff84`）。

## 43. 下单校对器 / 单位池扫描：范围限定在本玩家（2026-12-20 下午）

用户：「范围应该限定在本玩家」。

- `AiOrderAdjudicator` 去掉了跨玩家的静态 `LEDGERS` 与全局计数：
  - 台账/统计改为 `State`，挂在 **`AIController.rwxOrderState`**（每个玩家自己一份，随玩家生命周期走）；
  - `reviewUnitOrder` / `reviewBuildingOrder` 只校对 `factory.team == ai` / `builder.team == ai` 的订单
    （不满足直接 `not-own` 拒绝），本 tick 台账、放行/拒绝计数、拒绝日志（每玩家限 60 条）都只记本玩家；
  - `stats(AIController)` 改为按玩家出：`GameLogic` 每 600 tick 遍历 AI 玩家逐个输出
    `RWX_AI_ORDER_ADJUDICATE team=<id> order allowed=.. (unit=.. building=..) rejected=.. [..]`；
  - `reset(AIController)` 清本玩家的台账与计数。
- `AIController` 里「本玩家单位」的扫描不再遍历全局注册表 `BaseUnit.bE`（再按 team 过滤），
  改用本玩家快照 `rwxTeamUnits()` / `rwxSnapSize`：
  `rwxScanFactoryUnits`（工厂池）、`rwxBuilderBuildableUnits`（建筑池）、
  `rwxFactoryQueuedUnitCount`（队列计数）、`rwxDumpQueueCompositionIfNeeded`（队列构成诊断）。
  （`rwxOwnFactoryAvailableNow` 在 §41 已用本玩家快照。）

- 验证：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` + `:android:assembleDebug` 全绿；
  headless 4000 tick 0 异常，输出按玩家分开，例如
  `RWX_AI_ORDER_ADJUDICATE team=5 order allowed=7 (unit=4 building=3) rejected=0 []`、
  `team=1 ... rejected=2`（`already-ordered-this-tick`）；`RWX_AI_UNIT_BUILT` 1851、`RWX_AI_BUILD_ISSUE` 8921。
- 部署（TS=20261220-172121）：jar md5 `4994a8eb2fb936575891e0c43b2574e1`，
  APK md5 `96819bf58917cca51b0096f400073169`。

## 42. AI 下单校对器：AiOrderAdjudicator（2026-12-20 下午）

用户：「那可以再加个校对AI用于校对AI下单，使得AI能正确下单」。

**为什么需要**：`CommandController` 的命令是进 `pendingCommands`、稍后才 `executeCommand` 的，
同一 tick 内连发（`tryBuildCombatUnits` 12 连发、多个 zone 同 tick 更新）时
`FactoryQueueInterface.dx()` 还没反映刚下的单 → 只看队列长度会**同 tick 重复下单**：
队列被塞爆（超过「在产 1 个 + 最多排 1 个」上限），或同一个建造者同 tick 被派两笔建造。

**新增 `AiOrderAdjudicator`**（与 `AiAdjudicator` 决策校对分工：那个查类型有效性，这个查**订单本身**）：
- `reviewUnitOrder(ai, factory, unitType, tick)`：工厂存活/本队/`FactoryQueueInterface`/
  `isEligibleUnitForRandomSelection`；`dx().size + 本 tick 已下订单数 <= 1`；
  `getUnitAction(unitType)` 可解析；`!isNotAvailable && b(factory) && !isAiDisabled && canAfford`；非 demo 队列项。
- `reviewBuildingOrder(ai, builder, unitType, action, tick)`：建造者存活/本队/`isBuilderUnit`（或可被选中）；
  建造者本 tick 最多 1 单；`!isNotAvailable && b(builder) && !isAiDisabled && canAfford`。
- `releaseBuildingOrder(...)`：通过校对但落点被拒发（`cancelPendingCommand`）时释放台账，同 tick 换落点重试不被挡。
- 通过返回 `null` 并记入本 tick 台账（每队 `IdentityHashMap`，tick 变了 `clear()`，不每 tick 分配）；
  拒绝返回原因字符串，并计数 + `RWX_AI_ORDER_REJECT reason=... kind=unit|building team= tick= target=`
  （限 60 条）；每 600 tick 输出 `RWX_AI_ORDER_ADJUDICATE order allowed=.. (unit=.. building=..) rejected=.. [原因=次数]`。
- 开关 `RWX_AI_ORDER_ADJUDICATE`（默认开，`-Drwx.orderAdjudicate=false` 关）。

**接入点**：
- `BaseZone.buildUnit`：找工厂改成循环（`findFactoryForUnitType` 新增带 `skip` 集合的重载）——
  候选工厂过 `reviewUnitOrder`，被拒就 skip 它换下一个（最多 4 个），全被拒按最后原因 `rwNoteUnit(...|原因)`；
  原来「找不到工厂」的 `nofactory` 记录改为带拒绝原因。
- `BaseZone.tryBuildUnit`：动作校验通过后、下发命令前 `reviewBuildingOrder`，被拒记
  `RWX_AI_BUILD_STAGE stage=order-rejected-<原因>` 并返回 false；落点被拒发时 `releaseBuildingOrder`。
- `BaseZone.tryBuildUnitNextToBuilder`：兜底落点同样先过 `reviewBuildingOrder`，拒发时释放台账。
- `GameLogic`：每 600 tick 在 `RWX_AI_ADJUDICATE` 后追加 `RWX_AI_ORDER_ADJUDICATE` 汇总。

**验证**：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` + `:android:assembleDebug` 全绿；
headless（Crossing Large 10p，5000 tick）0 异常：
`RWX_AI_ORDER_ADJUDICATE order allowed=79 (unit=14 building=65) rejected=2 [already-ordered-this-tick=2]`，
`RWX_AI_ORDER_REJECT reason=already-ordered-this-tick kind=unit team=1 tick=4224 target=怀特姆恩/小型气垫船`
（同 tick 重复下单确实会发生，已被挡住）；`RWX_AI_UNIT_BUILT` 1846 条、`RWX_AI_BUILD_ISSUE` 8873 条（出兵/盖楼未被误杀）。

- 部署（TS=20261220-163602）：jar md5 `df968ee6616de928972d2602bb995323`，
  APK md5 `dcd94ea0af9202e22e6b4374f1b42e50`。headless 日志另存
  `logs/verify-orderadj-20261220.log`，跑之前的对战日志另存 `logs/battle-before-orderadj-20261220.log`。

## 41. 抽取阶段的「可建造」判据与下单阶段统一（2026-12-20 下午）

用户：「这问题不还是抽单位的时候未能正确识别可建造单位而乱抽吗」。

**定位**（rwx-battle.log 最后一段 tick 2~8121）：
- `RWX_AI_NAVAL_DRAW` 30 组抽签 → `RWX_AI_UNIT_BUILT` 30/30 都是**抽签列表里最后一个**（`tryBuildCombatUnits`
  倒序 `remove(size-1)` 逐个 `buildUnit`，第一个成功就 `return`）。tick 6382 抽到
  `[鲨鱼巡洋舰,出发级护卫舰,伊魂级巡洋舰]` → 造了 `伊魂级巡洋舰`；鲨鱼抽到 9 次只造 2 次。
- 抽取过滤 `rwxOwnFactoryAvailableNow` 用的是一套**近似判据**（「队列<=1 的工厂的 action 表里出现过这个单位」），
  与下单阶段 `BaseZone.findFactoryForUnitType` 不一致：不查 `isAiDisabled`、不查 `canAfford`
  （资源/自定义资源/单动作限制）、不查 `isEligibleUnitForRandomSelection`（建造者本体/不可指挥单位不算工厂）、
  也不校验 `getUnitAction(unitType)` 能否解析（`buildUnit` 是用 `FactoryQueueManager.b` →
  `PopupQueueAction.getUnitType()==unitType` 取动作的）。→ 抽到的单位 `buildUnit` 可能直接失败（乱抽）。
- 工厂池 `rwxFactoryBuildableUnits` 只过滤 `isNotAvailable`，把**隐藏动作**（`hiddenAction_AI生产*`，
  `isVisible=false`，`spawnUnits` 刷 鲨鱼/火风暴/无畏级…）和**条件未满足**的 `canBuild_*`
  （`isVisible: numberOfUnitsInNeutralTeam(withTag="战略决战")` 等）也当成「能造」放进池。

**改动**：
- `AIController.rwxFactoryCanBuildNow(BaseUnit f, UnitType t)`（新增，public）：与
  `BaseZone.findFactoryForUnitType(unitType, true, false)` **完全同口径**——本队/存活/
  `isEligibleUnitForRandomSelection`、`FactoryQueueInterface`+`OrderableUnit`、`dx().size <= 1`、
  `getUnitAction(t) != null`、`!isNotAvailable && b(f) && !isAiDisabled && canAfford(f, false)`。
- `AIController.rwxOwnFactoryAvailableNow(UnitType)` 重写：每 tick 缓存本队合格工厂列表
  （`rwxTeamUnits` 快照），逐 unitType 用 `rwxFactoryCanBuildNow` 判定，能/不能结果都按 tick 记忆
  （`rwxAvailCache` / `rwxUnavailCache`），抽取两遍循环不会重复扫描。删除 `rwxOwnFactoryBuildableUnitsForAvail`。
- `AIController.rwxScanFactoryUnits(list, vanillaSet, modSet)`（去掉 `onlyAcceptable`）：
  工厂要求 `isEligibleUnitForRandomSelection`；action 要求 `!isNotAvailable && b(u) && !isAiDisabled`
  ——隐藏动作与条件未满足的 `canBuild_*` 不再进池（条件满足后池 hash 变化 → `rwxRebuildUnitPoolsIfNeeded`
  自动重建策略池）。`canAfford`/队列长度属逐 tick 波动，留在抽取阶段由 `rwxFactoryCanBuildNow` 判。
- `BaseZone.tryBuildCombatUnits`：`while` 前按 `AiEconomy.rwxCreditEquivalent(type, 1)` 升序排序，
  倒序取 → **抽到的候选里最贵的先试**（抽签顺序不再决定造谁）。

- `AIController.rwxNoteUnitBuilt`：成功下单后把「此刻能造」缓存失效（`rwxAvailTick = -1`），
  同 tick 内 12 连发 `tryBuildCombatUnits` 的下一轮按新队列重算。
- 部署（TS=20261220-154741）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `be99caf9b9e2d55a80881c11b928cc21`，
  APK md5 `8479fb74ad77e6266cc7c4a73a74812d`。

## 40. 清理：删除语义重复 / 不再使用的代码（2026-12-20 下午）

用户：「顺便把在此期间加的一些语义重复和不再使用的代码删了和合并吧」。

**删除**：
- `rwxVanillaFactoryPool()` / `rwxModFactoryPool()` 及 `rwxVanillaPool` / `rwxModPool` 字段（未使用；
  `rwxVanillaSet`/`rwxModSet` 仅用于 `RWX_FACTORY_POOL` 诊断 dump，保留）。
- `rwxOwnFactoryCanProduce()`（unitPriorities 已是工厂池 → 抽取时的二次过滤冗余，删后无引用）：
  连同 `UnitBuildStrategy` 权重缓存的「非工厂可产 → 权重 0」块、两处 `rwxOwnFactoryCanProduce &&` 条件、
  `BaseZone.tryBuildFromStrategy` 的 `rwxPoolFilter` 过滤一并删除。
- `UnitBuildStrategy.rwxIsBuilder()`（与 `AIController.isBuilderUnit` 重复）→ 统一用新增的
  `AIController.isBuilderType(UnitType)`（`isBuilderUnit`、`AiEconomy` 的 `twBuilder` 都改用它）。

**合并**：
- `rwxFactoryBuildableUnits()` 与 `rwxOwnFactoryBuildableUnitsForAvail()` 的重复扫描逻辑 → 抽出
  `rwxScanFactoryUnits(onlyAcceptable, list, vanillaSet, modSet)`（共用 getAvailableActions + spawnQueue 解析）；
  后者缩成 4 行。**统一加 `FactoryQueueInterface` 检查**（原 `rwxFactoryBuildableUnits` 没检查，会把 builder 也当工厂扫）。
- `rwxAvailCache` 由 `HashMap<UnitType,Boolean>` → `HashSet<UnitType>`；更新过时注释（「dy()==true」→「队列<=1」）。

- 部署（TS=20261220-150925）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `b81acf67c2cc0206b5d2b1cd931f6156`，
  APK md5 `e69d136b968946ef5655639208a7b975`。

## 39. 建筑类策略池接入「建筑池」（2026-12-20 下午）

承接 §38：`buildingUnits`/`buildingFactories`/`extractorUnits` 等建筑类 strategy 池原来用工厂池（只含单位、
不含建筑）→ 全空。现在接上「建筑池」。

**改动**：
1. `AIController.rwxBuilderBuildableUnits()`（新，20 tick 缓存）：遍历本队**建造者**（`isBuilderUnit`，
   useAsBuilder）的 `getAvailableActions()`，收 `getAttachedUnitType()` / `getAiConsiderSameAsBuildingUnitType()`
   里 `isBuildingUnit()` 的建筑（`!isNotAvailable && b(builder)`）—— 与 `BaseZone.rwxBuilderBuildables` 同源。
2. `UnitBuildStrategy.rebuildUnitMix()`：候选 = 工厂池（单位）∪ 建筑池（建筑），再 `canBuildUnit` 分类过滤
   （建筑类 canBuildUnit 检查 `isBuildingUnit()`，单位类检查 `shouldIssueActionForUnitType`/移动类型）。
3. `rwxRebuildUnitPoolsIfNeeded` 的 hash 纳入建筑池（建造者能造的建筑变化也触发重建）。

- 部署（TS=20261220-145305）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `4ee6a14878ab7b6c1b52c305493edd68`，
  APK md5 `7e06251875b0bfe3282d5ce381e4bc27`。

## 38. 建造池 / 资源需求 也不再遍历注册表（2026-12-20 下午）

用户：「把单位池和建造池的范围缩小，不能让它再遍历单位注册表了」。

**改动**（AI 包里已无 `UnitTypeEnum.ae` 遍历，只剩注释）：
1. **建造池**（`BaseZone` 建筑候选 `rwxCandidates`）：去掉 `else rwxCandidates.addAll(UnitTypeEnum.ae)` 的
   注册表回退——候选只来自 `rwxBuilderBuildables(builder, tick)`（建造者动作表里 `isBuildingUnit()` 的建筑）。
   没有能造这个建筑的建造者 → 不进池；没有候选就不造建筑。
2. **`AiEconomy.rwxNeededResources`**：`for (UnitType t : UnitTypeEnum.ae)` → 遍历 `ai.rwxFactoryBuildableUnits()`
   （只算本队工厂可产的单位需要什么资源）。

**验证**：编译/测试通过；AI 包 grep `UnitTypeEnum.ae` 仅剩注释。

- 部署（TS=20261220-144139）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `31deccdafb6bdba2790cdec8dcbae1ad`，
  APK md5 `a2f9f2e4cb33898368a6616d22e74532`。

## 37. 单位池不再遍历注册表：rebuildUnitMix 直接遍历工厂池（2026-12-20 下午）

用户：「你的意思是还是在单位注册表里面遍历啊」。

**改动**：
1. `UnitBuildStrategy.rebuildUnitMix()`：**不再遍历 `UnitTypeEnum.ae`（注册表）**，直接遍历
   `aiController.rwxFactoryBuildableUnits()`（本队工厂可产：工厂 getAvailableActions() 的产出单位）。
   原版工厂产原版单位、模组工厂产模组单位，有对应工厂才进池；`canBuildUnit` 只做策略分类
   （land/hover/air/water/builder/extractor…）。
2. `AIController.rwxFactoryBuildableUnits()`：**只过滤 `isNotAvailable`（硬不可用），不再过滤 `a.b(u)`
   （enabledCondition 条件）**——工厂池 = 「工厂能产的单位」，不随条件/资源波动；条件/资源在抽取/建造时再查。
   （原来 `a.b(u)` 把条件未满足的滤掉 → 池只剩建筑/建造者 → 重建后为空。）
3. 加回 **周期重建** `rwxRebuildUnitPoolsIfNeeded()`（`updateCoreLogic` 开头，每 60 tick 检查工厂池 hash，
   变化才重建各策略池）——工厂逐步建/升级，新产出的单位要能进池。
4. 去掉 `getRandomUnitType` 的 `no units in unitMix` 刷屏日志（池空是正常的：没有对应工厂就没有该池）。

**验证**（headless 5000 tick 诊断）：`RWX_POOL_REBUILD team=6 pool=7 [ǻس/bldr ATSᲽ/unit ز/unit …]`
→ `attackingUnitsLand:4 builderUnits:1`（非空），Hover/Air/Water/transport 为 0（无对应工厂，正常）。

- 部署（TS=20261220-142755）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `519495dd06800eca2a896c5ebbbb4ae4`，
  APK md5 `15534b083fd88a439cf793eb7d127154`。

## 36. 日志定位「高价值单位都是刷出来的」：dy() 让船坞永远接不了高价值令（2026-12-20 下午）

用户：「再看一下日志吧，感觉还是战场上大部分高价值单位都是刷出来的」。

**日志证据（13:54 rwx-battle.log 多局拼接；最后一段 tick 2~8604，新 jar 含 isBuilder 诊断）**：
- **模组自带「AI 生产」触发器**：`MN/建筑物/海军工厂/控制/迷你海军工厂T3.ini` 有
  `[hiddenAction_AI生产中烈度战争]` `spawnUnits: 极速号C,维修船*8`、
  `[hiddenAction_AI生产高烈度战争]` `spawnUnits: 维京级驱逐舰C*3,海盗级护卫舰,鲨鱼巡洋舰*2,烈火级攻击潜艇C*7`、
  `[hiddenAction_AI生产战略决战]` `spawnUnits:火风暴级核潜艇,无畏级导弹舰`
  —— **高价值单位（鲨鱼巡洋舰/火风暴级核潜艇/无畏级导弹舰）是 mod 的 spawnUnits 刷的**，不经过 AI 建造队列。
- AI 建造记录里高价值极少：全日志 `RWX_AI_UNIT_BUILT` 鲨鱼 5、火风暴 5、无畏 3；
  最后一局 UNIT_BUILT 只有 长枪级27/出发级22/伊魂级11/碧蓝级7 + builder（施工无人机14/建造独眼巨人11/MC基地车2 9）。
- 抽签 `RWX_AI_NAVAL_DRAW`（10:58 局后期 925 次）：鲨鱼 48、无畏 32、火风暴 25 —— 抽到过但极少；
  最后一局 68 次只抽到 长枪级/出发级/伊魂级/碧蓝级（4 种）。
- 失败原因：`RWX_AI_NAVAL_FAIL` 高价值单位全 `hasFactory=false`；`WHY` 全 `ACGN实验级船坞(own):ok elig=true dy=false`
  —— **船坞在产（不空闲）→ 找不到工厂**。`canAfford=false` 是 hasFactory=false 的连带结果（不是真买不起：
  RES_NEED 显示资源充足，COST burden 1%）。

**根因**：取消排队后要求 `dy()`（队列完全空）→ 船坞一直在产便宜单位 → 高价值单位永远排不上 → 只能靠 mod 刷。

**改动**：**工厂接令上限 = 1**（在产 1 个 + 最多再排 1 个，不是无限排队）：
- `BaseZone.rwxFactoryCanAccept(f, z)`：z=true 时 `rwxQueueSize(f) <= 1`（0=空闲，1=在产）才可接令；
- `findFactoryForUnitType` 两处 `(factoryQueueInterface.dy() || !z)` → `rwxFactoryCanAccept(factoryQueueInterface, z)`；
  收集 `q <= 1` 的合格工厂轮转（`rwxFactoryRotate`）；
- `rwxQueueSize` 去掉 `dw()!=null?1:0`（`dx()`=FactoryQueueManager.c 已含在产，原来在产时重复计成 2）；
- `AIController.rwxOwnFactoryBuildableUnitsForAvail`：`!dy()` → `dx().size > 1` 才算不可用。

- 部署（TS=20261220-140754）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `b97293d0c1a2973c0fe8e4bcada052d1`，
  APK md5 `5182e56d481b3a3a370ed1766c64ed51`。

## 35. 排除 isBuilder 单位 + 多工厂轮转（2026-12-20 上午）

用户：「排除 ISBUILDER 单位，然后现在 AI 不会给多种单位多种工厂下队列命令」。

**改动**：
1. **排除 isBuilder（useAsBuilder=true，`unitType.m()`）出单位决策池**（`UnitBuildStrategy.getRandomUnitTypeWithPrice`
   两处候选循环：`rwxPool && rwxIsBuilder(unitType) → continue`）。建造者是「建造工具」，不该被当被造单位抽。
   （`isBuilder` 判定 = `UnitType.m()`，与 `CustomUnitConfig.useAsBuilder`、`rwxIsBuilderCapable` 同源。）
2. **多工厂轮转**（`BaseZone.findFactoryForUnitType`）：原来 `q==0 → break` → 永远返回**第一个**空闲合格工厂
   （多个空闲工厂并存时其它工厂闲着 =「不会给多种工厂下命令」）。改为：收集所有 `q==0` 的空闲合格工厂 →
   `rwxFactoryRotate` 游标轮转返回一个（不同单位/不同次分给不同工厂）。跨 zone 回退分支保留 `q` 最小逻辑。

**验证**：编译/测试通过；待实机对局确认（`RWX_AI_UNIT_BUILT` 的 `isBuilder=` 与 `factory=` 是否多样）。

- 部署（TS=20261220-113013）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `fbf5d33b3b59f26041b75f0a8da2e031`，
  APK md5 `d47a6728b07abe905ec0e2fc3c4bb2c9`。

## 34. 定位「后期只出建造者」：时间加权把建造者也推高了（2026-12-20 上午）

用户：「现在的问题是大部分时间 AI 后期只出建造者」。要求按定义（`useAsBuilder`）锁定建造者，不靠看名字猜。

**定位（10:58 那局日志，按定义比对）**：
- 从模组 ini `useAsBuilder:true` 锁定 26 个建造者（MC基地A、安东星基地、星际港口、施工无人机、建造独眼巨人、巨型木星炮…）。
- `RWX_AI_COST` 里建造者共 24 / 4160 次（**决策层占比极低**）——但**它们的权重被时间加权推到了 3.525**：
  `MC基地A weight=0.525 → 2.500 → 3.525`（`credits=0/4000 burden=0%`，属「自定义资源」→被判为高造价 → +1/+2/+3）。
  → 后期抽签疯狂抽到建造者 → 「后期只出建造者」。
- `RWX_AI_UNIT_BUILT`（只记 naval）后期 954 条都是战斗海军（伊魂级 179/长枪级 177/出发级 165/碧蓝级 163…）；
  `RWX_AI_BUILD_SRC` 里「建造独眼巨人」5184 次是**被当作建造工具去建建筑**（builder=...），不是被造的单位。
- `RWX_AI_NAVAL_FAIL_WHY` 后期全是 `ACGN实验级船坞(own):ok elig=true dy=false`（在产→不空闲）。

**改动**：
1. `AiEconomy.rwxPriorityMultiplier` 的时间加权（+1/+2/+3）加条件：**建造者（`type.m()`=useAsBuilder）
   与建筑（`type.isBuildingUnit()`）不享受**——只给战斗单位加。建造者权重回到 0.525。
2. `RWX_AI_UNIT_BUILT` 诊断：按定义打 `isBuilder=unitType.m()`，筛选放宽为「naval 或 isBuilder」都记；
3. `rwxDumpQueueCompositionIfNeeded`（队列构成）：**跳过建造者本体的队列**（`isBuilderUnit(u)`），
   避免它的建造队列混进「工厂生产队列」统计；单位标注 building/builder/unit。

- 部署（TS=20261220-111853）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `0b8a2742ce931b55762cd619a0c5b176`，
  APK md5 `7095ec72d540a05cd2cde235c94e2168`。

## 33. 随时间给高造价单位加权（每 5000 tick +1，最高 +3）（2026-12-20 凌晨）

用户：「AI 还是不愿意造，实在不行加个随时间加权，每 5000 tick 给高造价单位权重 +1，最高 +3」。

**改动**（`AiEconomy.rwxPriorityMultiplier`）：
- 新增 `RWX_VALUE_TIME_WEIGHT`（默认开）：`steps = min(3, tick / 5000)`；
  「高造价」= 等价造价 `equiv >= 1000` 或带自定义资源（`rwxHasCustomResource`，credits=0 配自定义资源的模组单位）。
- **关键**：必须放在 clamp（`mult > 2.5f → 2.5f`）**之后**加——第一次写在 `equiv>=1000` 块里被 clamp 夹回 2.5
  （实测无一条 `weight > 2.5`）；挪到 clamp 之后 → 后期 `weight = 2.5 + steps`（最高 5.5）。

**验证**（30000 tick，`-Dbench.pace=false`）：
- 后期 COST 出现 `weight=5.500`（长枪级/伊魂级巡洋舰等带自定义资源的高造价单位），`count weight>2.5` = 203；
- `NAVAL_DRAW` 66、`UNIT_BUILT` 76、`ISSUE` 429。

- 部署（TS=20261220-020452）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `b128455f7605a3969bbfe483684923a3`，
  APK md5 `0cae1b7679df85e4545f22b1c7cc85be`。

## 32. 单位池系统：按工厂来源分池 + 决策池=工厂可产（2026-12-20 凌晨）

用户：「完全排除原版单位的决策也是错误的，应该使 AI 在 RWX_AI_COST 中只计算它所能生产的单位，
**原版的工厂造原版的单位，模组的工厂造模组的单位**，有相应的工厂就只决策相关能生产单位的生产，
同时应该重新构建一下单位池系统和相关权重系统配合新的池子」。

**查清**：本模组**没有原版工厂**（`RWX_FACTORY_POOL` 的来源全是 `mod`：vanilla=0）→ 原版单位
（battleShip/gunBoat…）确实不在工厂池里、不可产。所以之前「权重 0」的结论对，但那是**池子决定的**，
不是「因为它是原版就排除」：若存在原版工厂，它产的原版单位会进池、会被决策。

**改动**：
1. **按工厂来源分池**（`AIController.rwxFactoryBuildableUnits` 扫描时按 `u.r() instanceof CustomUnitConfig`
   判定工厂来源）：`rwxVanillaPool`（原版工厂 → 原版单位）/ `rwxModPool`（模组工厂 → 模组单位），
   对外 `rwxVanillaFactoryPool()` / `rwxModFactoryPool()`；`RWX_FACTORY_POOL` 诊断打出 `vanilla=N mod=M` 与单位来源。
2. **决策池 = 工厂可产**：抽取时 `rwxOwnFactoryCanProduce`（池成员）+ `rwxOwnFactoryAvailableNow`
   （此刻有空闲工厂）+ 权重缓存里「池外单位权重 0」（RWX_AI_COST 不为池外单位计算）。
3. **尝试并回退**：按工厂池重建 `unitPriorities`（= 工厂池 ∩ canBuildUnit）→ 多数策略池变空
   （`no units in unitMix` 3 万+：transportUnits/Air/Hover/Land 全空）——因为工厂池与 `canBuildUnit`
   的「按移动类型/属性分类」不是同一维度。**回退**（删掉 `rwxRebuildUnitPoolsIfNeeded` /
   `rwxRebuildFromFactoryPool` 的调用与实现）。

**验证**（headless 30000 tick，`-Dbench.pace=false`）：
- `no units in unitMix` 0、`NAVAL_FAIL hasNavalFactory=true` 0、`COST original units` []；
- `RWX_FACTORY_POOL`：`vanilla=0 mod=N`（本模组无原版工厂）；
- `NAVAL_DRAW` 51、`UNIT_BUILT` 45、`ISSUE` 490。

- 部署（TS=20261220-013905）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `05c2e50a2dff8c49a936126705306998`，
  APK md5 `080303d4836fd37707b056b3e964a125`。

## 31. 取消「给忙工厂排队」+ 空闲工厂过滤 + 建造冷却（2026-12-20 凌晨）

用户：「我认为还是不要给正在生产的工厂加队列为好，一是这会导致频繁加入队列导致生产拥挤，二是这样会导致 AI 花钱过多办事极少」。

**改动**：
1. `RWX_FACTORY_ALLOW_QUEUE` 默认 **false**（`buildUnit` 找不到「队列空」工厂时不再回退到队列忙的工厂）。
   `dy() = FactoryQueueManager.c.size == 0`（队列整体空，含在产）；`c` 含正在生产的 projectile
   （队首 `get(0)`，`launchDelay--` 到 0 才 remove）→ 不排队 = 只有完全空闲的工厂接令。
2. **空闲工厂过滤**：`AIController.rwxOwnFactoryAvailableNow(unitType)` —— 此刻是否有「队列空（dy()==true）
   的本队工厂」能造它（每 tick 缓存；与工厂池同源：getAvailableActions + spawnQueue）。
   `UnitBuildStrategy.getRandomUnitTypeWithPrice` 的候选过滤加上它（两处循环）。
   原因：取消排队后，抽到「没有空闲工厂」的单位必败（实测 NAVAL_FAIL 180 条 WHY 全是 dy=false）；
   抽签阶段就要求「此刻有空闲工厂能造」→ 抽到即能造。
3. **建造冷却**：`AIController.rwxNoteUnitBuilt / rwxTicksSinceBuilt`（buildUnit 成功后记录 tick）；
   `UnitBuildStrategy.rwxCooldownDiv`：某单位刚被成功建造过（< RWX_AI_BUILD_COOLDOWN_TICKS 默认 300），
   抽取权重 ÷ RWX_AI_BUILD_COOLDOWN_DIV 默认 4 —— 让出空闲时隙给别的单位（防便宜单位连霸）。
   `getRandomUnitTypeWithPrice` 末尾兜底改为 rwxPool 时返回 null（不再随便返回 get(size-1)）。

**验证**（headless 30000 tick，`-Dbench.pace=false`）：
- `NAVAL_FAIL hasNavalFactory=true` = **0**（原来是 180，全是 dy=false）；
- `NAVAL_DRAW` 120、`UNIT_BUILT` 148、`ISSUE` 452；
- 工厂多样化：team5 用 ACGN实验级船坞 / ACGN / ACGN战争船坞，team4 用两种船坞。

（对照：取消排队但无空闲过滤时 UNIT_BUILT 144 / NAVAL_FAIL 180；再加冷却后 71 / 111；加空闲过滤后 148 / 0。）

- 部署（TS=20261220-010234）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `8da840e6d4419dc985520c0c27fb0e75`，
  APK md5 `a984261c33782ac71765c0414fd759ff`。

## 30. 单位池审视：原版单位还在 unitPriorities 里，权重仍为它们计算（2026-12-19 深夜）

用户：「原版单位是怎么选中的，工厂里面压根不能造原版单位吧？你有审视过单位池吗？残留代码删干净了吗？」

**查实**：
- `UnitBuildStrategy.rebuildUnitMix()` 仍遍历 `UnitTypeEnum.ae` 全表（含原版 `battleShip/gunBoat/...`）→
  `unitPriorities` 是全表属性池。我之前的「工厂池」只是**抽签时过滤**（`getRandomUnitTypeWithPrice`），
  权重仍为原版单位算（`RWX_AI_COST battleShip ...` 仍在日志里，各 4 次）。
- `tryBuildFromStrategy`（`getShuffledUnits()` → 遍历 unitPriorities）**绕过**了抽取过滤 → 原版单位可从
  `fabricatorUnitBuildStrategy` 这条路径被 buildUnit。

**尝试并回退**：把 `rebuildUnitMix` 改成 `unitPriorities = canBuildUnit ∩ 本队工厂可产`（池子本身干净）+
周期 rebuild。实测**多数池变空**（`no units in unitMix` 3 万+ 条、`pool` 往往只有 1 个建筑类单位），
`rwxFactoryBuildableUnits` 在 `updateCoreLogic` 时点内容很少 —— 回退（不再改 unitPriorities 的构成）。

**最终做法**：
1. `getRandomUnitTypeWithPrice` 的权重缓存里：**不是本队工厂可产的单位，权重直接记 0、credits 记 MAX**
   （不调 `rwxWeight`）→ ① 权重 0 永远抽不中 ② `RWX_AI_COST` 不再为原版单位打印。
2. `tryBuildFromStrategy` 也加 `rwxOwnFactoryCanProduce` 过滤（补掉唯一绕过抽取过滤的路径）。
3. 清理残留：删掉周期 rebuild 的空方法与调用、POOLMISS 诊断、`rebuildUnitMix` 的 pool 过滤（已回退原样）。

**验证**（headless 30000 tick，`-Dbench.pace=false`）：
- `COST original units` = **[]**（原版单位彻底退出决策）；
- `NAVAL_DRAW` 270、`UNIT_BUILT` 346、`ISSUE` 398、`no units in unitMix` 0 —— 建造正常。

- 部署（TS=20261220-001927）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `eaf854f94a25ff104066f352cc002f77`，
  APK md5 `f7ccf5a087f79fa6c500f751749e2740`。

## 29. 中后期诊断 + 负载均衡 + 防低价值堵产能（2026-12-19 深夜）

用户：「进了，但是不多，而且 AI 现在死抓一个工厂用，而且也会出现投入的低价值单位太多堵死产能的事情，
可以检测一下中后期都发生了什么」。

**中后期诊断（真实对局 tick 30000）**：
- `RWX_AI_UNIT_BUILT` 按 team+factory：team5(ACGN) 只出 碧蓝级 / 工厂只 `ACGN实验级船坞`；team1 同；
  team4(迷你) 只出 烈火级攻击潜艇 / 只 `迷你战争船坞1`；team8 用了 2 个船坞。
  → 「死抓一个工厂」是 `findFactoryForUnitType` **固定顺序 return 第一个**，没有负载均衡。
- 后期 `RWX_AI_NAVAL_DRAW` 1700+ 次：长枪级 956 / 出发级护卫舰 935（便宜货）占绝大多数，
  伊魂级巡洋舰 688，无畏级导弹舰仅 62 → **便宜单位权重 2.5 被疯狂抽中，占满工厂队列**；
  后期 COST：长枪级/出发级 weight 2.5、gunBoat 1.814、lightSub 1.753，高价值 `heavyBattleship`
  `heavySub` `experiementalCarrier` 仅 1.267。

**改动**：
1. **负载均衡**（`BaseZone.findFactoryForUnitType`）：不再 return 第一个合格工厂，改为扫完选
   「负载最小」的（`rwxQueueSize` = `dx().size` + `dw()!=null?1:0`）；本 zone 找到但 queue>0 时也扫全队
   `rwxTeamUnits()` 比一轮（跨 zone 更闲的同类工厂也能接令）。`q==0` 时提前结束。
2. **防低价值堵产能**（`UnitBuildStrategy.getRandomUnitTypeWithPrice`）：同一单位在工厂队列里已有 q 个时，
   抽取权重 × `1/(1+q*RWX_AI_QUEUE_DECAY_PCT/100)`（默认 0.25）；`RWX_AI_MAX_QUEUED_UNIT`（默认 0=不硬限制）。
   只对战斗单位池生效（采集者池不动）。先试过 q>=3 直接硬排除 → 抽签骤减（NAVAL_DRAW 240→61，UNIT_BUILT
   3），说明太狠，改为温和衰减 + 不做硬排除。
3. **诊断修正**（重要）：`RWX_AI_UNIT_BUILT / RWX_AI_NAVAL_FAIL` 的筛选原来用
   `RwxFactoryKind.isNaval(unitType)` —— 那是「**海军工厂**角色」(ROLE_NAVAL_FACTORY)，不是「海军单位」。
   改为 `rwxIsNavalUnit(t)` = `t.o() == UnitMovementType.WATER`。此前那批 `UNIT_BUILT naval=true` 数字
   (61/119/137) 其实是把海军工厂当海军单位统计的误报，不可比。

**验证**（headless 30000 tick，`-Dbench.pace=false`）：
- 修正诊断后 `UNIT_BUILT`（真实海军/水上单位）= 324 条，按 tick 段均匀（每 5000 tick 40~84 条）；
- 工厂使用多样化：team5 用 3 个（ACGN 164 / ACGN实验级船坞 51 / ACGN战争船坞 32），team4 用 2 个
  （迷你战争船坞1 69 / 迷你实验级船坞1 8）—— 负载均衡生效；
- `RWX_AI_NAVAL_DRAW` 244、`NAVAL_FAIL hasNavalFactory=true` 35（其余 `no-afford` 等，正常）。

- 部署（TS=20261219-230911）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `bd66c99b12762cce385038c05d7128c2`，
  APK md5 `4fc1c28b477c4a090bf90a25121cd790`。

## 28. 建造决策大改：单位池只由本队工厂提供 + 决策→分配（允许在忙队列排队）（2026-12-19 深夜）

用户：「把建造代码大改一下。首先单位池只能由自己已有的工厂提供，友军的不算，然后 AI 决策生产哪些单位，在哪里生产，然后自动分配给工厂」。

**改了什么**：
1. **单位池 = 本队自己工厂可产**（不含友军）：`AIController.rwxFactoryBuildableUnits()` 的成员判定
   从 `u.team.teamId == this.teamId` 改为 **`u.team == this`**（严格对象相等；`d()` 同色友军不算）。
2. **抽取只用工厂池，不再回退全表**：`UnitBuildStrategy.getRandomUnitTypeWithPrice` 去掉「0 候选回退全表」，
   过滤后 0 → 返回 null；采集者池（extractorUnitBuildStrategy）保持原行为（另有 hasBuilderFor 校验）。
3. **决策 → 在哪里生产 → 自动分配给工厂**：`BaseZone.buildUnit` 里先 `findFactoryForUnitType(unitType, true, z)`
   （原逻辑：要求工厂队列空 `dy()`）；**找不到时回退 `findFactoryForUnitType(unitType, false, z)`** ——
   允许把建造令排进**正在生产的工厂的队列**（`dy()=false` 也接受）。开关 `RWX_AI_FACTORY_QUEUE`
   （默认开，`-Drwx.factoryQueue=false` 关）。保留上一轮的跨 zone 回退（`RWX_AI_FACTORY_CROSS_ZONE`）。

**为什么关键**：实测（严格工厂池那局）`NAVAL_FAIL hasNavalFactory=true` 80 条的 WHY 全是
`ACGN战争船坞(own):ok elig=true dy=false` —— `dy()` = `FactoryQueueManager.a()` = `c.size == 0`
（队列是否**空**）。工厂队列被便宜单位占着时 `dy=false` → `z=true` 的 `findFactoryForUnitType` 恒 null
→ 高价值单位抽到了也永远排不上。允许排队后：`UNIT_BUILT naval=true` 11 → **61 条**，
剩余 `NAVAL_FAIL hasNavalFactory=true` 45 条 WHY 变成 `no-afford`（真买不起），不再有 `dy=false`。

**验证**（headless 30000 tick，`-Dbench.pace=false`）：
- `RWX_AI_NAVAL_DRAW` 240；`RWX_AI_UNIT_BUILT naval=true` 61（factory=ACGN战争船坞）；
- 剩余失败 = `no-afford`（资源不足，正常）。

**现状（供后续）**：高价值海军已能进队列；但「大多数高价值单位不被造」还受制于
(a) 资源成本高（`no-afford`，如光域铁骑 660000 联盟币）、(b) 高价值单位出现依赖工厂升级/实验级工厂。
下一步可考虑：给高价值单位预留预算（识别长期买不起 → 优先攒钱/降便宜兵权重）。

- 部署（TS=20261219-220525）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `f4962e099061b9bedcc69841a33a6b3a`，
  APK md5 `0ff03030eddaa66764562bf23a57fb59`。

## 27. 抽取机制改按工厂可产单位 + 跨 zone 找工厂（参考 unit-counter-mod，2026-12-19 晚）

用户：「这样的话那应该改抽取机制了，你可以参考一下 mods/units/unit-counter-mod-1.1.4.jar 是如何计入可生产单位和行动的」。

**读 mod（javap 反编译 `unitcounter.mod.FactoryBridge`）**：
- `scanMyFactories(api, teamId)`：遍历 `BaseUnit.bE`，`team.teamId == teamId` && `instanceof OrderableUnit` →
  `getAvailableActions()` → 过滤 `!isNotAvailable(u)`、`b(u)`、actionId 非空；跳过 `placeBuilding` 与建筑类；
- `producedUnitTypes(action)`：**`CustomAction.actionDef.logicActions` → `SpawnUnitAction.produceUnits`
  （`UnitSpawner`）→ `spawnQueue` → 条目 `unitType.c()`** —— 这才是「这个动作产出的单位」；
  产出非空 → `BuildOption`（可建单位），其余 → `FactoryAction`（行动，`producesUnits` 标记）；
- 执行：`UnitCommands.submit(UnitCommandRequest(teamId, [factoryId], CUSTOM_ACTION, actionId))`。

**按此改造 AI 抽取**：
- `UnitSpawner.rwxSpawnedUnitTypes()`：读 `spawnQueue` → `unitType.c()`（新增 public 方法，避免反射）。
- `AIController.rwxFactoryBuildableUnits()`：本队（`team.teamId == this.teamId`）全部 `OrderableUnit` 的
  `getAvailableActions()` → 过滤 → `CustomAction` 走 `actionDef.logicActions`→`SpawnUnitAction.produceUnits`→
  `rwxSpawnedUnitTypes()`；非 CustomAction 用 `getAttachedUnitType()/getUnitType()`。20 tick 缓存。
- `UnitBuildStrategy.getRandomUnitTypeWithPrice`：**所有池**都按 `rwxOwnFactoryCanProduce`（= 名单包含）
  过滤；过滤后 0 候选时回退原逻辑（防开局没工厂时抽不到）。

**连带发现并修（跨 zone 工厂）**：
- 改完仍见 `NAVAL_FAIL hasNavalFactory=true hasFactory=false`，WHY（加了 own/ally 标记后）显示
  `ACGN战争船坞(own):ok elig=true dy=true aiDis=false` 却 findFactoryForUnitType 为空。
- 根因：`findFactoryForUnitType` 只扫**本 zone 的 `unitsInZone`**（只含 `belongsToZone` 即 `aC == this`
  的工厂）；那条能造的船坞 `aC` 指向了别的 zone → 本 zone 找不到 → buildUnit 失败。
- 修：`BaseZone.findFactoryForUnitType` 在 zone 桶找不到后，**回退到全队找本队工厂**（建造令走 team 级
  `commandController`，与 zone 无关）。开关 `RWX_AI_FACTORY_CROSS_ZONE`（默认开，`-Drwx.factoryCrossZone=false` 关）。

**验证**（headless 30000 tick，`-Dbench.pace=false`）：
- `RWX_AI_NAVAL_DRAW` 270 条（候选 `units=[长枪级, 伊魂级巡洋舰(?)]` 等工厂名单内单位）；
- `RWX_AI_UNIT_BUILT ... naval=true unit=... factory=ACGN战争船坞` **61 条**（tick 20618 起）——
  海军单位**首次真的进了建造队列**（此前整局 0 条）；
- 剩余 `NAVAL_FAIL hasNavalFactory=true` 27 条均为 `dy=false`（工厂队列忙/不可排），属正常。

- 部署（TS=20261219-212338）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `8c3a53b9f44680499dd87043fa8d1519`，
  APK md5 `7ba56a352f32e24583384dd78397899d`。

## 26. 高价值海军「进不了队列」的真正原因：海军池候选不是工厂能造的单位（2026-12-19 晚）

用户：「你抽原版单位搞毛线，读取工厂和它的可建造名单对你来说也不难吧，问题是不怎么出高价值海军单位」。
沿日志 + 模组配置查清：

- **海军池候选错误**：`seaUnitBuildStrategy.canBuildUnit` = 按 WATER 移动类型从全表筛 → 候选里
  有大量当前海军工厂造不了的（`c_amphibiousJet`、`modularSpider_*`、潜艇等，都是别的渠道/本局没有的）。
  抽中后 `findFactoryForUnitType` 返回 null（`getUnitAction` 为 null）→
  实测 `RWX_AI_NAVAL_FAIL_WHY navals=[ACGN:no-action]` → `buildUnit` 失败 → 海军从不进队列。
- **工厂可建造名单本来就拿得到**：`BaseUnit.getAvailableActions()` 返回动作表，
  其中 `PopupQueueAction.getUnitType()` 就是该工厂能造的单位。
  模组原文：`ACGN海军工厂` 的 `canBuild_oceanfan`（长枪级）/ `canBuild_Cship`（出发级护卫舰）——
  且 `isVisible: if ... numberOfUnitsInNeutralTeam(withTag='中烈度战争'...)`（局内条件）。
  高价值（海妖级驱逐舰 / 伊魂级巡洋舰 / C级地效飞行器）只在 `ACGN战争船坞`（T2）的
  `canBuild_Cship_*` 里 → **需要海军工厂升级到 T2 才有高价值海军可造**。
- 诊断又发现：个别 `navals=[ACGN战争船坞:ok dy=true elig=true]` 却仍 `hasFactory=false`——
  **那些是盟友的船坞**（`findFactoryForUnitType` 只认 `fireUnit.team == this`，
  而 `WHY` 扫描把盟友也算进去了）→ 已给 WHY 加 `(own)/(ally)` 标记。

**修复**（`AIController` + `UnitBuildStrategy`）：
- `AIController.rwxNavalBuildableUnits()`：扫描本队**海军工厂**（`RwxFactoryKind.isNaval`）的
  `getAvailableActions()`，收集 `PopupQueueAction.getUnitType()` → 本队海军工厂的可建造名单（20 tick 缓存）。
- `rwxOwnFactoryCanProduce(unitType)` = 该名单包含 unitType；
  `UnitBuildStrategy.getRandomUnitTypeWithPrice` 对**海军池**加此过滤
  （开关 `RWX_AI_NAVAL_PRODUCIBLE`，默认开，`-Drwx.navalProducible=false` 关）。
- 验证：30000 tick（`-Dbench.pace=false`，约 3 分钟）海军抽签候选变为
  `units=[长枪级, 出发级护卫舰]`（工厂名单内的单位），不再是原版混入的单位。

**仍未解决**：高价值海军（海妖级驱逐舰/伊魂级巡洋舰…）需要海军工厂升到 T2（`action_upgradeT2`）
才有 `canBuild_Cship_*` —— AI 的升级逻辑（§ AIController 的 RWX_AI_UPGRADE_*）是否覆盖
海军工厂升级、以及优先级，还要继续查/改。

**测速技巧**：headless 默认 `bench.pace=true` 按 60fps 限速（30000 tick ≈ 12 分钟）；
加 `-Dbench.pace=false` 后 30000 tick ≈ 2.5~3 分钟（快 4~5 倍）。

- 部署（TS=20261219-200955）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `6d53afe55f70501946e1c2228b47f053`，
  APK md5 `623b1f39d2240a5c823cf71cc63ffea1`。

## 25. 诊断前提修正：所有限流都是「全局一次性」，后期什么也看不到（2026-12-19 下午）

用户质疑「旧问题没解决，你是不是只测了前几个 tick」。核查后确认：

- `RWX_TEAM_DIAG`（带 `res={}`）只打到 tick 2321 就没了；
- `RWX_AI_COST`（造价/权重/资源）`costLogs < 40` 是**全局一次性**：40 条打完
  （实测 tick 65~68）后期 0 条；
- `RWX_AI_BUILD_SRC` `rwxBuildSrcLogs < 200`、`BUILD_STAGE < 60`、`BUILD_FAILED < 40`
  同样是全局一次性；后期（tick≥5000）一条都没有。
- → 前面几轮「看资源/权重/海军」的结论全部只覆盖开局。

**修复（诊断分档，非玩法）**：
- `AiEconomy`：`rwxCostLogTickBucket`，每 3000 tick 把 `costLogs` 归零；
  （第一次写的重置条件带 `costLogs < 40 &&` 导致永远不重置，已改掉——这是实测 10000 tick 仍只有 40 条后定位的。）
- `BaseZone`：`rwxDiagTickBucket()` 每 3000 tick 归零 `rwxBuildStageLogCount /
  rwxBuildFailedLogCount / rwxBuildSrcLogs`，在 `rwxLogBuildStage` / `rwxLogBuildRefused` /
  BUILD_SRC / BUILD_FAILED 前调用。

**修复后验证**（headless 10000 tick，Crossing Large 10p）：
- `RWX_AI_COST` 40 条 → **160 条**，覆盖 tick 65 ~ 9065（分 4 档）；
- 后期（tick 6065）实测：`resBudget=862705`、`customDeficit=0`（部分舰艇）、
  `weight=0.5~1.1` —— 后期资源确实攒起来了，与开局完全不同；
- 说明「旧问题没解决」的判断此前建立在开局数据上不可靠，后续以后期诊断为准。

- 部署（TS=20261219-162656）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `6cc30007c121ea1b7627ccb5cff81ede`，
  APK md5 `f3df3eee28b3e797ce78b92e4c94d916`；旧包备份 `*.bak-20261219-162656`。

## 24. 修正：b 口径 = 门槛逐资源逐项判（不是只看 credits）（2026-12-19 下午）

上一节 §23 把 `rwxHasResourceBudget` 误改成「只看 credits」（用户指出「没让只看 credits」）。
按用户确认的 b 口径重做：**加权总和只用于排序打分，门槛判断「逐资源逐项判」**。

- `AiEconomy.rwxHasResourceBudget(ai, amount)`：
  **逐资源判断是否存在某一种资源（credits 或任一自定义资源）其库存单独 ≥ amount**；
  不做跨资源相加（MOD 资源之间、与 credits 之间没有等值关系，不能把银狮和 credits 相加说"有钱"）。
- `AiEconomy.rwxResourceBudget`（加权总和）：仍只用于排序（`evaluate` 的 `budgetFloor`、
  `RWX_AI_COST` 诊断），不用于任何门槛；注释已注明。
- `rwxEnemyPowerRatio`（§23 加的敌我力量对比）保留：自定义资源单位（含高价值海军）的排序权重乘
  己/敌战力比（[0.5, 2.0]）。

- 验证：headless 3000 tick：ISSUE 42、0 异常，AI 正常建造。
- 部署（TS=20261219-154503）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `99ba641c31ee67bcd4dc53da0678fa2c`，
  APK md5 `d30d761be540da993188582e971337cc`；旧包备份 `*.bak-20261219-154503`。

## 23. 价值口径按 b 方案落地：加权只用于排序 + 敌我力量对比（2026-12-19 下午）

用户确认：MOD 资源与 credits 不存在等值关系，采用 b 口径——
**加权只用于排序打分，不用于“能不能造”的硬判；且加权要看敌我力量对比**。

- `AiEconomy.rwxHasResourceBudget(ai, amount)`：**改为只看 credits**（`ai.credits >= amount`），
  不再用 `rwxResourceBudget`（加权总和）。原实现把银狮 1000 万当 1000 万 credits，
  把门槛虚成“有钱”。自定义资源是否能支付仍由 `UnitPrice.b()` 逐资源硬判（保留）。
- `AiEconomy.rwxResourceBudget`：注释改为「只用于排序打分，不能当钱用」，保留供
  `evaluate` 的 `budgetFloor` 与 `RWX_AI_COST` 诊断使用。
- 新增 `AiEconomy.rwxEnemyPowerRatio(ai)`：己方战力/敌方战力（单位数 + 建筑×2），夹在 [0.5, 2.0]；
  在 `rwxPriorityMultiplier` 中对**自定义资源单位**（含高价值海军）乘该 ratio ——
  己方越强越敢造高价值单位，劣势时收敛（只影响排序，不影响硬判）。

- 验证：headless 3000 tick（Crossing Large 10p）：ISSUE 47、COST 40、0 异常，zones=4/buildings=5，
  AI 建造与扩张正常（未因“只看 credits”停摆）。
- 部署（TS=20261219-152551）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `24029aeec1e0ade00f3254997a0270de`，
  APK md5 `79b7be349b998e8d7ae8c5e7e8c86472`；旧包备份 `*.bak-20261219-152551`。

## 20. 扫全 AI 行为：MC 阵营永无海军工厂（2026-12-19 下午）

用户要求先扫在场所有 AI 再下结论。实测 gid=974587617 的 `rwx-battle.log`：

| team | 建造令总数 | 海军工厂 ISSUE | 备注 |
|---|---|---|---|
| 1 / 5 | 768 / 829 | 130 / 207 | ACGN 阵营，正常 |
| 2 / 6 | 1095 / 883 | 412 / 448 | 安东星，正常 |
| 4 / 8 | 1963 / 1025 | 393 / 81 | 迷你系，正常 |
| **3 / 7** | 983 / 1357 | **0 / 0** | **MC 阵营，完全不出海军工厂** |

MC 阵营（team3/7）细节：
- `RWX_AI_BUILD_SRC` 里 `MC海军工厂3` 在候选里，被 pick 452 / 61 次，aff=true；
- `RWX_AI_CELL unit=MC海军工厂3 footprint=13 buildRange=0 baseTiles=21 -> cell=21`；
- 全部失败：`stage=no-location-audit-rejected` 348 次 + `fallback-no-place` 173 次，从未 ISSUE；
- 上下文 `RWX_AI_LAYOUT zone=1 cells=9 econ=0 prod=2 def=1 tech=1 air=0 naval=0 grid=15` → **布局没给 naval 分任何格**。

统计 `RWX_AI_LAYOUT`：`cells=9 → naval=0`（300 次）、`cells=16 → naval=0`（36 次居多）、
`cells=25 → naval=2`（107 次）——**格子少的基地（MC）海军配额被削成 0**。

根因：`BaseLayoutPlan.quotaFor`（第 424-444 行）在 `sum > n` 时的 `shrinkOrder` 把
`ROLE_NAVAL_FACTORY` 排第一位 → 配额溢出先削海军，削到 0。

**修复**（`BaseLayoutPlan.quotaFor`）：
- `shrinkOrder` 改为 `TECH → DEFENSE → PRODUCTION → AIR_FACTORY → ECONOMY → NAVAL_FACTORY`
  （海军最后才削）；
- 削完后若 `n >= 4` 且海军配额 < 1，则从仍有富余的配额（TECH/ECONOMY/DEFENSE/PRODUCTION）挪 1 格给海军；
- 之前 n>=4 时 shrink 前设的 naval 保底（会又被 shrink 削掉）保留原逻辑，shrink 后再补一次。

**验证**：headless 3000 tick（Crossing Large 10p）后 `RWX_AI_LAYOUT`：
`cells=9 → naval=1`（3 次）、`cells=25 → naval=3`（3 次）——小基地已有海军格。

**另发现的独立问题（未改，待定）**：高价值海军单位（弩级战舰/通用级巡洋舰/从军级战舰等）
造价几乎全在自定义资源里（`credits=0`，`customDeficit` 16500 / 39500 / 424000），
`RWX_AI_COST` 的 weight 已被高价值地板抬到 0.68~0.99，但 `AiEconomy.rwxCanStart` 因
`customDeficit>0` 硬否决 → 这些单位“一个都没主动造过”是资源缺口问题，不是权重问题。
如需处理，可在资源缺口不大时允许「排队攒资源」或让 AI 先造该资源的产出建筑（待用户决定）。

- 部署（TS=20261219-135133）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `6e69f3b6963ce98ee8a3fe3a35ce9a26`，
  APK md5 `0487c380ebfd23a84a5dff2512a03667`；旧包备份 `*.bak-20261219-135133`。

## 19.1 陆降海升改为长期生效（2026-12-19 下午，用户修正）

用户指出：水面占比是地图的客观条件，**造出海军工厂也不改变它**——所以陆降海升不能再以
「有没有海军工厂」为前提。已把 `!rwxHasNavalFactory()`（BaseZone 建造侧）和
`teamHasNavalFactory(team)==false`（AiEconomy 出兵侧）两个门槛去掉：

- `BaseZone.rwxTerrainShareWeight`：`ROLE_PRODUCTION` 且 `waterFraction>=0.15` → 长期 ×0.7；
- `AiEconomy.rwxPriorityMultiplier`：非 WATER 兵种在 `waterFraction>=0.15` → 长期 ×0.7；
- 删掉已无引用的 `RwxMapTerrainStats.teamHasNavalFactory` 与 `NAVAL_CACHE`；
- `seaFactory` 基础分（`water>=0.15 且无海军工厂` 时给 0.42）保留，只影响「怎么起建」。

- 验证与部署（TS=20261219-132422）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；headless 800 tick 0 异常；
  jar md5 `4bda79e4862773729ae0a23046756016`，APK md5 `567f31b4b3f6fa7f4fd89fc2d9226d05`；
  旧包备份 `*.bak-20261219-132422`。

## 19. AI 不情愿造海军 → 陆降海升（2026-12-19 下午）

问题：地图水面 ≥15% 但 AI 不造海军工厂（原版 `seaFactory` 只在 `isPathfindingOverloaded()` 时才有分，
平时 f2=-2 = 不建），于是越不造越没海军。

- `BaseZone` 新增「不情愿造海军」判据：
  - `rwxHasNavalFactory()`（实例缓存 2 秒）：本队是否已有存活海军工厂；
  - `rwxTerrainShareWeight`：`ROLE_PRODUCTION` 且 `waterFraction>=0.15` 且无海军工厂 → 陆军工厂再 ×0.7；
  - `seaFactory` 打分：`waterFraction>=0.15` 且无海军工厂时也给基础分（iAssignTask==0 → 0.42），
    不再依赖 `isPathfindingOverloaded()`；开关 `RWX_AI_NAVAL_WILLING`（`-Drwx.navalWilling=false` 关）。
- `AiEconomy.rwxPriorityMultiplier`：非 WATER 兵种（陆/空）在 `waterFraction>=0.15` 且
  `RwxMapTerrainStats.teamHasNavalFactory(team)==false` 时 ×0.7（把出兵预算让给海军）；
  `RwxMapTerrainStats.teamHasNavalFactory`（WeakHashMap<PlayerTeam> 缓存 2 秒）用于该判定。
- 与 §18 的 terrainShare 叠加：水多时海军工厂 ×1.0~1.5、陆军工厂 ×0.75~1.0，不情愿时陆军再 ×0.7。

- 验证与部署（TS=20261219-131051）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；headless（Crossing Large 10p，1300 tick）0 异常，
  `RWX_MAP_TERRAIN water=34% land=66%`；jar md5 `29131206ed30d112da8eb71042811c44`，
  APK md5 `1e536624b19a530c7f9e3554f2479b33`；旧包备份 `*.bak-20261219-131051`。

## 18. 地图地形占比统计与偏好加权（2026-12-19 下午）

新增 `io.github.rwx.ai.RwxMapTerrainStats`：遍历 `TileMap.groundLayer` 一次统计
`isWater` / `isShallowWater` 占比，按（地图路径 + 尺寸）缓存，换图重算；超大图（>400 万格）按步长 2 抽样。
口径：`waterPct = isWater 格数/总格数`，`shallowPct = isShallowWater`，`landPct = 1 - waterPct`。

**加权（开关 `RWX_AI_TERRAIN_SHARE`，`-Drwx.terrainShare=false` 关）**：
- 建造侧（`BaseZone.rwxTerrainShareWeight` → `RwxMapTerrainStats.roleWeight`）：
  - `ROLE_NAVAL_FACTORY`：`1.0 + (w-0.15)*1.43`，夹在 `[1.0, 1.5]`（w=0.15→1.0，0.3→1.21，0.5→1.5）；
  - `ROLE_PRODUCTION`：`1.0 - max(0,w-0.1)*0.4`，夹在 `[0.75, 1.0]`（w=0.3→0.92）；
  - 其它角色 1.0。
- 出兵侧（`AiEconomy.rwxPriorityMultiplier`）：WATER 兵种在原有 ×1.3 之外再乘
  `RwxMapTerrainStats.navalUnitWeight()`（`0.8 + (w-0.05)*1.4`，夹在 `[0.8, 1.5]`）。
- 与 `rwxRouteWeight`（通路可达性，上一节 70% 降权）叠加：占比=地图层面偏好，通路=这局能不能走。

**诊断**：每 600 tick 输出 `RWX_MAP_TERRAIN terrain water=34% shallow=0% land=66%`。

- 验证与部署（TS=20261219-124200）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；headless 对局（Crossing Large 10p，1300 tick）0 异常，
  `RWX_MAP_TERRAIN water=34% land=66%`，`RWX_AI_ADJUDICATE blocked=0`；
  jar md5 `2d96d68487bbe68d4ccba74178946b35`，APK md5 `e527f92d9e7231e0af2caf713a182762`；
  旧包备份 `*.bak-20261219-124200`。

## 17. 地形/通路不可达建筑降权：45% → 70%（2026-12-19 下午）

- 位置：`BaseZone.RWX_AI_ROUTE_PENALTY_PCT`（`-DRWX_AI_ROUTE_PENALTY_PCT=N`），默认由 45 改为 70
  （`rwxRouteWeight` → `rwxRouteBits` 用 LAND/WATER 连通组判断通往敌方总部的路是否可达，
  不可达就对该类工厂降权：乘 `1 - pct/100`，45%→乘 0.55，70%→乘 0.30）。
- 不改 `RWX_AI_ROUTE_AIR_BONUS_PCT`（陆海都不通时空军工厂加权 60%）。
- 部署（TS=20261219-122916）：`:desktop:test` + `:desktop:packageUberJarForCurrentOS` +
  `:android:assembleDebug` 全绿；jar md5 `faa1b65f70f3184d0bfca9cf047afdd6`，
  APK md5 `7b2dec2517482dbdeafec8126552710a`；旧包备份 `*.bak-20261219-122916`。

## 19. 船厂升级后不造单位 / MC 不造船厂 / 高优先级动作重复下单（2026-12-21）

- `AIController.updateCoreLogic` 高优先级动作循环：过滤 `isAiDisabled`，且工厂队列非空（`dx().size>0`）时不再发命令。
  修复前 ACGN 总部每轮重复入队 `action_buildLISG`/`action_buildHISG`/资源转换，单 HQ 534 项、全队 queuedUnits=100769。
- `FactoryQueueManager.a(...)`：AI 队单位上限放宽到 `getUnitCap()+300`（与模组触发器 UnitSpawner 的 cap+300 对齐），
  避免 count>=1000 时 QueueUnitAction 被静默拒收（船厂升级后永远空队列）。
- `BaseZone` 两处 `numberOfFactories`：把 `rwxCanProduceAnything` 的模组建筑也计入，修复 `i<2` 恒成立导致每轮补造建造者。
- `PlacementSolver.audit`：BFS 起点改 `nearestFree`（中心被总部占住时旧实现 reach=0->0）；新增 hardTerrain 重载，
  放完后不可达格与贴海岸/山崖硬地形的 1 格死角不算 dead-end；`AIStrategyNode` 两处审计传硬地形图。
- `AIStrategyNode.rwxFindNavalBuildLocation`：半径上限 64 格、按 footprint 步长取样、独立审计额度（RWX_NAVAL_AUDIT_MAX=48）、
  失败输出 `RWX_AI_NAVAL_LOC`（placeOk/allySkip/auditReject/budgetOut/firstPlaceReason）。
  `BaseBuilding.placementFailureReasonAt` 返回放置失败原因。
- `RwxFactoryKind.computeRole`：`[movement] movementType:WATER` 的建筑一律 ROLE_NAVAL_FACTORY（effectiveMovementType 被强制 NONE，
  旧判据把 9×13 的 MC海军工厂3 分到防御/科技 → 陆地网格审计整片水 → no-egress reach=0->0）。角色缓存 naval 12→58。
- 实测（Many Islands Large 10p，20x，30000 tick）：
  - run5：队列单厂 1~2 项（全队 ≤72），ACGN实验级船坞 tick1800-4200 全部在产（含碧蓝级，首单 tick3065），单位峰值 1474；
    但 ACGN 滚雪球 tick6600 清光其余队，之后无死亡名额满 → 49 座船坞全空。
  - run6：team1 8 座实验级船坞全 30000 tick 持续在产（桶在产比例 14/14→58/58→41/41→28/40…24/40），
    team1 tick12600 出发级591/伊魂级101/碧蓝级20/长枪级125；模组总部触发器刷 建造独眼巨人M3 达 619 仍占 cap。
  - run7（ffa 验证 MC）：MC海军工厂3 走海军落点，tick317 起下单成功，tick600 产海扇、1200 坦克艇、
    1800 战争船坞3 产台风级导弹潜艇、2400/3000 实验级船坞3 产龙卷风级核潜艇/红石巡洋舰；team7 roster 287 单位。
- 部署：TS=20261221-004216（md5 f601cbd9…）、TS=20261221-010537（md5 1989a80e…，含 MC 角色修复），
  APK md5 722c3ddb9e0d129ccc572090e9529190；`:desktop:test` + 打包全绿；run5/run6 日志 Exception/Error=0。
- 备注：`logs/rwx-ai.log` 到 20MB 会轮转为 `rwx-ai.log.1`，切干净日志要按偏移拼接两份；run5/6 报告见
  `logs/ai-manyisland-large-20x-run5-run6-mc-fix-report-20261221.txt`。

## 20. 补回设置页「单位上限」选项（2026-12-21）

- 现象：用户发现设置里原本的「选择单位上限」选项消失。核查：`SettingsEngine` 仍有
  `teamUnitCapSinglePlayer`(默认 1000) / `teamUnitCapHostedGame`(默认 250)，`preferences.toml`
  也有这两个 key，`GameLogic`/`NetworkEngine`/`ReplayEngine` 正常读取；但 Compose 重制设置 UI
  （`SettingsModel` / `SettingsViewModel` / `SettingsUiState` / `SettingsScreen` / `GameSettingsRepository`）
  从未绑定这两个字段，原版 `menus.settings.option.teamUnitCap*` 文案也只剩在旧 `Strings*.properties` 里。
- 修复：在设置 → 游戏(Gameplay) 页补回两个数值输入项（范围 1–20000，失焦/回车提交，下一局生效）：
  - `SettingsModel` 新增 `teamUnitCapSinglePlayer` / `teamUnitCapHostedGame`（Int 状态）。
  - 新增 `SettingNumberInput` / `SettingsPageItem.NumberInput` / `SettingsItemState.NumberInput` /
    `SettingsUiAction.EditNumber`，`SettingsScreen` 渲染 `OutlinedTextField`（仅数字，失焦或 IME Done 提交）。
  - `GameSettingsRepository` 读写 `SettingsEngine` 两个字段并持久化到同名偏好 key。
  - `I18n.kt` 与 `assets/i18n/ui.{en,zh-CN}.properties` 补文案：
    `settings.gameplay.teamUnitCapSinglePlayer`、`teamUnitCapHostedGame`、`teamUnitCapHint`。
- 部署：TS=20261221-021113，jar md5 `5b41fcd2a17cffb5b281c6f4c2965f51`，
  APK md5 `a6b955c8214d12e44aea82a430e9bc44`；构建全绿，旧包备份 `*.bak-20261221-021113`。

## 21. 锁定动作（ACTION）不再被 AI 点进队列（2026-12-21）

- 需求：`[action_*]` / `[hiddenAction_*]` 上 `isLocked` / `isLockedAlt` / `isLockedAlt2` 为真
  （UI 显示 Locked 的按钮）时，AI 不得再把它下发进工厂队列。与 `canBuild_*` 的锁定无关。
- 机制：`CustomAction.isNotAvailable(base)` 读三把锁；`AbstractUnitAction.canAfford` 首行先判
  `isNotAvailable`。因此多数 AI 路径（`issueUnitAction` / `pathCheck` / `BaseZone.buildUnit` /
  `AiOrderAdjudicator` / `rwxScanFactoryUnits`）原本就被 `canAfford` 隐式挡住，缺口在：
  1. `AIController` 高优先级循环把锁定动作也放进候选表（如 `ACGN海军工厂T2` 的
     `[action_upgradeT2]` 在队里没有 `史诗级工厂` 标签时 `isLockedAlt` 恒真，仍被随机抽中，
     `issueUnitAction` 再静默拒收，白耗本轮机会）。
  2. 最终入口没有显式锁检查：`Command` 只判 `b()`（isVisible）；`FactoryQueueManager.a(PopupQueueAction,false)`
     完全没有检查（`alsoQueueAction` 链直接走这里）；`CustomUnit.a(action,z=false)` 在入队被拒前
     还会先播放入队音效/特效。
- 修复（全部显式补 `!isNotAvailable`，不依赖 `canAfford` 隐式路径）：
  - `AIController`：高优先级候选过滤（`isAiHighPriority && !isAiDisabled && !isNotAvailable`）、
    `issueUnitAction` / `pathCheck`、升级循环 `z4`、`rwxUpgradeOpportunity`、开局选择 `rwxAnyBlocked`。
  - `BaseZone`：`findFactoryForUnitType` 两处工厂匹配、`rwxIsAffordableNow`、`buildBuilding`
    （失败日志区分 `action-locked` 与 `cannot-afford`）。
  - `behaviors/NukeBehavior.tryLaunchNuke`。
  - 最终入口：`Command` 下发循环在 `!b()` 后新增 `isNotAvailable` 分支（跳过并输出
    `RWX_ACTION_LOCKED_SKIP team= ai= unit= action= tick=`，上限 200 条）；`FactoryQueueManager`
    的 `a(PopupQueueAction,z=false,...)`、`a(AbstractUnitAction,z=false,...)`、`a(AbstractUnitAction,boolean z=false)`
    显式拒绝锁定动作；`CustomUnit.a(action,z=false,...)` 提前返回（不播放入队音效/特效）。
    取消（`z=true`）一律放行；`alsoQueueAction` 的子动作（`isVisible:false` 的隐藏动作）在模组里均无
    `isLocked*`，`isNotAvailable=false`，不受影响（已核对 60 个 alsoQueueAction 目标）。
- 诊断结论：2500/10000 tick 带 `-Drwx.lockDebug=1` 的 `FactoryQueueManager` 埋点里
  `notAvail=true` 为 0——说明此前确实没有锁定动作真正进入队列（被 `canAfford` 挡住了），
  本次修复的是候选误选/最终入口缺防；另确认 `numberOfUnitsInTeam(withTag=...)` 会计入
  `temporarilyAddTags` 临时标签，光域铁骑的 `isLockedAlt2` 在 2sides 开局下因中立 `战役级` 标记存在
  按模组条件恒假（AI 造光域铁骑是合法行为，不是引擎漏判）。
- 验证：`JAVA_HOME=... ./gradlew :desktop:test :desktop:packageUberJarForCurrentOS :android:assembleDebug --offline --no-daemon`
  全绿；部署 TS=20261221-111336，jar md5 `811ccbcd688d714fba406fc52f10db50`，
  APK md5 `21b05571779c7601e4a738ebc0beb1dc`。无头 30000 tick 20x Many Islands Large 2sides
  （run8）退出码 0、0 异常、0 条 `RWX_ACTION_LOCKED_SKIP`（没有 AI 试图下发锁定动作），
  team5 正常滚雪球（终局 1376 单位：巨型木星炮核心x17、光域铁骑x117、伊魂级巡洋舰x191 等），
  建造/升级/队列日志与 run6 一致，未破坏 `alsoQueueAction` 与产兵链路。

## 22. 后期卡顿根因（每 600 tick 队列统计全量逐行 flush）＋ 固定建造者海军建造网格（2026-12-21）

### 22.1 后期卡顿：实机日志定位与修复

- 现象：用户实机对局（desktop，launch #23，Many Islands Large，gid=608579736）后期明显卡顿，
  `logs/rwx-prof.log` 的 `RWX_PROF_RENDER` 显示 fps 从开局 110+ 跌到 tick21000~23400 的 24~27、
  tick26400 仅 19.0（draw=26.11/169.4ms、gap=52.75/2077.4ms、u_layer=17.78/122.0ms、
  u_adraw=4.11/22.8ms、objs=1704、heap=568MB）。
- 日志线索：`RWX_SPIKE` 几乎每 600 tick 的整倍数出现一次 1.4~2.3s 的整帧卡顿
  （tick=18000 1370ms、21000 1873ms、22800 2304ms、25800 2166ms、26400 2053ms），
  但尖峰行各段（commands/objects/triggers…）合计只有 20~40ms；`RWX_PROF` 的 `pathing` 槽位
  max 1.7~2.2s 实为 endFrame 尾段（MINIMAP 之后的 600 tick 块）。
- 根因定位（`GameLogic` 临时打点，`RWX_T600`，覆盖编译 overlay 跑 7000 tick）：
  `acct`（`AiQueueAccounting.dumpIfNeeded`）在 tick2400=1308ms、3000=1825ms、3600=3043ms、
  4200=4630ms、4800=7015ms，其余段（pf/tstat/state/ind/lod/adjud/ordAdj/terrain/tail）均为 0~5ms。
  原因：
  1. 每 600 tick 遍历全部玩家、每个工厂/建造者/带队列单位输出一条 `RWX_AI_QUEUE_*` 明细，
     实机 tick26400 一次 dump 2911 行/377KB；每行都单独走 `RwxFullProbe.out` →
     `GameEngine.log`（`Log.b` logback 落盘）＋ `RwxLog.writeToFile`（synchronized 内 `writer.flush()`），
     行级 flush 次数随单位数线性增长，单次 1~2 秒并随单位数超线性增长；
  2. `staticProducedTypes(u)` 每个单位每次 dump 都重新遍历 `CustomUnitConfig.rwxActionDefs` /
     `getAvailableActions()`；
  3. 每个队列项 `describeProjectile` + `spawnCounts` 各解析一次动作。
- 修复（日志内容与口径不变，仍每 600 tick 记录所有玩家全部队列/名册）：
  - `AiQueueAccounting`：整次 dump 先拼进一个 `StringBuilder`（各团队/明细行按原顺序，行尾 `\n`），
    最后只调一次 `RwxFullProbe.out(batch)` → `RwxLog` 单次写盘/单次 flush、logback 单次落盘；
  - `isFactoryUnit` 按 `UnitType` 用 `IdentityHashMap` 缓存布尔结果（动作定义整局不变）；
  - `describeProjectile` 一次解析动作同时返回描述与产出数量（`ProjInfo`），不再重复 `validateActionId`/遍历逻辑动作。
- 实测（同地图/设置/无头 20x，tick 600~6000 窗口）：`acct` 从 tick2400 1308ms、4800 7015ms
  降到 9~26ms；600 tick 块总耗时（含 ind/lod/adjud/ordAdj）≤50~70ms，绝大多数窗口已低于 50ms 打印阈值；
  `rwx-ai.log` 行格式与内容逐项核对无变化（ROSTER/QUEUE/FACTORY/BUILDER/OTHER 行数一致）。
- 次要因素备注：渲染侧 `u_layer`/`u_adraw` 后期约 100ms 级（objs 1704、draw 26ms avg），
  去掉 1~2s 整帧冻结后平均帧时间已大幅回落；GC 偶发 5~9 次/18~38ms 属正常。

### 22.2 固定建造者（建筑型）海军建造网格

- 需求：固定建造者周围有水域且塞得下它能造的海军工厂时，就应能建海军工厂（不能只看基地中心）。
- 现状问题：`findBuildLocation` 的 `RwxFactoryKind.isNaval(unitType)` 分支只走
  `rwxFindNavalBuildLocation`（以基地中心为圆心扫 64 格水面），完全不经固定建造者半径；
  实机 `rwx-ai.log.1` 里 24 条 `RWX_AI_NAVAL_LOC unit=ACGN海军工厂 maxR=64 samples=1039 placeOk=0
  firstPlaceReason={3}`（{3}=WATER 通行图判定不是水面/有建筑），且 `RWX_AI_FIXED_BUILD` 从无海军建筑，
  固定建造者（人机安东星基地/MC基地B/迷你基地A，range=500px/25t）只造过陆地建筑。
- 修复：
  - `AIStrategyNode.rwxFixedBuilderNavalBuildLocation(UnitType)`：遍历本队固定建造者
    （`rwxIsFixedBuilder`、`bt.m()`、非 disableUse、`canUseActionForUnitType(unitType,true)`），
    以建造者所在格为中心用 `FixedBuilderPlanner.plan(..., role=ROLE_NAVAL_FACTORY, probe, RWX_FIXED_SPOTS)`
    生成候选；`probe.isBlocked = pe.a(waterMap, x, y)`（WATER 通行图：false 才是水面且无建筑，与 {3} 同判据）；
    候选逐个过 `BaseBuilding.placementFailureReasonAt` 与
    `rwxAuditPlacementAt(unitType, tx, ty, fwfh, UnitMovementType.WATER, bx, by)`（新增审计窗口中心重载，
    水面 BFS 起点/窗口围绕建造者而非基地中心），命中记 `rwxFixedBuilderForLocation` 并打
    `RWX_AI_FIXED_BUILD … naval=1 at= ring= d=`，失败打 `RWX_AI_FIXED_NAVAL_FAIL unit= builders= spots= tried= firstReason=`
    （均限 24 条）；搜索期间沿用独立审计额度 `rwxAuditInNavalSearch`/`RWX_NAVAL_AUDIT_MAX`；
    仍需 `rwxNavalTerritoryReady()`（占领区 ≥5 建筑）门槛。
  - `findBuildLocation`：海军分支先试固定建造者海军网格，再退回 `rwxFindNavalBuildLocation`；
    若场上**没有可移动建造者**能干这活（`!rwxHasMobileBuilderFor(unitType)`）且固定网格失败，
    直接返回 null 交给兜底，避免基地中心水面搜索给出固定建造者够不着的落点
    （引擎按「建造者中心 → 建筑中心」直线距离校验 `f(unitType)`，够不着会静默拒放 → AI 每 ~10 tick 重下同一单、建筑永不出现）。
  - `BaseZone.findBuilderForUnitType`：选建造者时对固定建造者加半径过滤（中心距 ≤ `f(unitType)`），
    杜绝"最近但够不着"的固定建造者被选中。
  - `BaseZone.buildBuilding`：水面检查从仅 `seaFactory` 扩到 `RwxFactoryKind.isNaval(unitType)`（`no-water` 兜底）。
  - `BaseBuilding.placementFailureReasonAt`：`posY` 误用 `getTileOffsetX()` 改为 `getTileOffsetY()`（原版笔误，影响非对称 footprint 校验）。
  - 两个固定建造者网格（陆地/海军）都补真实中心距过滤：`distanceSq(builder.posX, builder.posY, wx, wy) <= rangePx²`
    （`FixedBuilderPlanner.rectDistance` 是"建造者格→建筑矩形边"距离，比引擎的中心距低估约半个 footprint，
    11x13 的船坞会因此被引擎静默拒放、每 ~10 tick 重试；实测 `安东星海军工厂` 在 d=24.84 处反复下单不建成即此因）。
- 验证：构建全绿；无头 20x Many Islands Large 2sides：
  - overlay 15000 tick（跑到 tick12154）：`RWX_AI_FIXED_BUILD … naval=1` 24 条：
    迷你海军工厂1×19（builder=迷你基地A）、MC海军工厂2×3（MC基地A）、MC海军工厂3×2（MC基地B）；
    team4 终局 roster 出现 迷你实验级船坞1x3、迷你战争船坞1x1；0 条 `RWX_AI_FIXED_NAVAL_FAIL`、0 异常。
  - 最终部署包 2600 tick：`RWX_AI_FIXED_BUILD unit=安东星海军工厂 builder=人机安东星基地 naval=1`×4；
    无 "安东星海军工厂 BUILD_ISSUE 循环"（0 条）；`RWX_AI_FIXED_NAVAL_FAIL unit=MC海军工厂3 builders=1 spots=0`（范围内无水面，干净失败不刷屏）；
    `rwx-ai.log` 1169 条 QUEUE 明细、退出码 0、0 异常。
- 部署：TS=20261221-124643，jar md5 `ba6e7f39802bca0aff0e2daac9fa425b`，
  APK md5 `41763211105f84d40f8a9752a3887159`（备份 `*.bak-20261221-123003` 与 `*.bak-20261221-124643`）。
  注：中间部署 TS=20261221-123003（md5 `a4310100f1fec5bee9f50beb1dbe523d` / `a9d77e41b17c79d8a72e757ba83827fb`）
  为未含中心距过滤的版本，已被本次覆盖。

## 23. INI 节继承（层叠覆盖）`[core.1]`（2026-12-21）

- 需求：原版 `copyFrom` 是整文件扁平合并，想在节粒度做继承。约定父子节格式：
  父节 `[core]`，子层节 `[core.1]`、`[core.2]`…（名字以 `.数字` 结尾，且去掉后缀的前缀节在本文件原始节表里存在）。
- 语义（层叠覆盖）：
  - 逻辑节 `core` 的生效内容 = `[core]` 的 key，再按层路径数值顺序叠加 `[core.1]`、`[core.2]`…，
    后者覆盖前者；`[core.1.2]` 排在 `[core.1]` 之后、`[core.2]` 之前（逐段 int 比较，不是字符串比较，`.10` 在 `.2` 后）。
  - 子层节只写差异 key；子层不单独出现在节枚举/解析器里（`getSectionsStartingWith`/`getSectionsMap` 等只返回逻辑节），
    所有既有读取入口按逻辑节名读，自动看到叠加结果。
  - 名字里带点但后缀不是纯数字的节不受影响（如 `[canBuild_DR.yang Tank]`、`[canBuild_76.2mm Anti-Air Vehicle_猎户座]`）；
    没有父节的 `[foo.1]` 按普通节处理（不会凭空造出 `[foo]`）。
  - `copyFrom` 保留并与子层正交：`IniFile.merge` 改为把**源文件的生效视图**（已叠加源文件自身子层）扁平合并进本文件根节，
    本文件已有 key 优先、源文件只补缺；源文件的子层不写入本文件，避免父文件子层反过来盖住子文件自己的根节。
    本文件自己的子层在求值时最后叠加（优先级最高）。
- 实现（`core/src/main/java/com/corrodinggames/rts/gameFramework/utility/IniFile.java`）：
  - `sections` 仍保留原始节表（含子层）；新增按需求值的 `rwxResolvedSections()`（子层折叠进逻辑节、子层本身不出现）、
    `rwxResolvedOrigin`（生效 key → 原始节名）、`rwxResolvedDirty`（parse/merge/setValue 置脏）。
  - 层识别 `rwxLayerInfoOf`：从名字末尾反复剥 `.digits` 收集段，在原始节表里找最近存在的祖先节递归求 `root + path`；
    求值 `rwxResolveInheritance`：根节保持原始顺序，每个 root 先放根节 key 再按 path 排序叠加各层。
  - 全部读取/枚举/校验入口改走生效视图：`getValue/getValueOrThrow`、`getSectionsWithKey*`、`getSectionsStartingWith*`、
    `getSectionsMap`、`getKeysStartingWith*`、`hasKeyStartingWith`、`hasSection`、`isSectionNotEmpty`、
    `checkForUnusedKeys`（按生效视图报未用 key；被覆盖的父 key 不再误报）、`getHash`（按生效视图，扁平写法与分层写法同哈希）。
  - 写回：`setValue/setValueIfMissing` 走 `rwxSetValueInternal`，key 来自子层就写回该子层（保持覆盖关系），
    新 key 落到根节；只改已存在 key 值时同步更新生效缓存，不整表重算（避免变量替换阶段 O(n²)）。
  - `getKeysStartingWith(null, ...)` 保持返回空表不 NPE。
- 测试：`desktop/src/test/kotlin/io/github/rwx/ui/IniFileInheritanceTest.kt` 10 条全绿
  （叠加/隐藏子层、`.10` 数值排序、`[core.1.2]` 嵌套顺序、带点非数字节名、无父节普通节、
  枚举/前缀查询、写回来源层、`checkForUnusedKeys`、`merge` 父层扁平+子根优先、哈希一致）。
- 验证：全量 `:desktop:test :desktop:packageUberJarForCurrentOS :android:assembleDebug` 成功；
  overlay 与最终部署包无头 20x Many Islands Large 2sides 3000/2600 tick：
  `Mods data loaded` 1 行、0 异常/0 未用 key 报错、AI 正常建造成长（team4 units=430、team5=176）。
- 部署：TS=20261221-135739，jar md5 `1380b912a175b525e5bcea0e5f4c5441`，
  APK md5 `3cb0b4793282797b88fa246bd9316f42`（备份 `*.bak-20261221-135739`）。

## 24. 地图加载阶段计时 + 多核/GPU 尝试（2026-12-21）

- 需求：地图侧能否利用多核与 GPU。先补观测，再做两个可量测的尝试。
- **阶段计时**：`TileMap.loadMapFromStream` 输出 `RWX_LOAD_MAP dom/fog/tilesets/decode/buildTiles/objects/atlas/tail/total ms threads layers`
  （经 `RwxLog` 的 `RWX_LOAD_` 前缀落到 `logs/rwx-prof.log`）。此前地图加载没有任何阶段数据。
- **多核尝试（层解码并行）**：把 `MapLayer` 拆成「纯 CPU 解码规格 → gid[]」与「串行建 MapTile」两段：
  `MapLayer.LayerDecodeSpec` 只携带字符串/尺寸（工作线程不碰 DOM），`decodeGids()` 做 base64+gzip/zlib 解压；
  `TileMap` 按 `RWX_MAP_DECODE_THREADS`（`-Drwx.mapDecodeThreads=N`，0=默认串行，1=关）用固定线程池并行解码各层，
  再按原层顺序串行建 tile（`TileMap.uniqueTiles` / `unitObjects` 等共享状态不能并写）。
  - 实测（Many Islands Large，3 层）：4 线程 decode 45.1ms / 15.6ms，1 线程 33.9ms / 13.7ms——
    线程池创建与 JIT 开销大于 gzip 收益，**默认串行**；层数多的大地图可手动打开。
- **GPU/纹理尝试（图集 alpha 判定缓存）**：`TileAtlasCache.allocateSlotForTile` 原每次逐像素扫描源纹理判断 alpha
  （`texture.x()` 锁像素 + `a(x,y)` 取像素），`rebuildTileAtlases` 又会按 pass 重复扫。
  现在 `Tileset` 按 tile 缓存三态（0=未算/1=不透明/2=带 alpha），`initTextureMetrics` 时清空；
  `RWX_TILE_ALPHA_CACHE`（`-Drwx.tileAlphaCache=0` 可关）默认开。
  - A/B（同地图、交替 3 对）：atlas 49.7/52.2/31.1ms（关）→ 33.2/29.8/32.6ms（开）；
    total 246/328/219ms → 188/174/171ms，稳定收益，保留默认开。
- **已否定的尝试**：把 `rebuildTileAtlases` 改成「标记 unique tile → 分配 → 再扫 hasAlpha」的单遍方案，
  实测反而多了两次全图扫描（atlas 49.1/68.8ms vs 原版 23.6/32.3ms），已回退。
  原版两 pass 只是把 ground 层与其余层分开处理，每层实际只扫一次，不是真正的重复扫描。
- **GPU 现状说明**：Slick 有 `slickRendererBatchesQuads`，Android `OpenGLRenderer` 有 `BatchRenderer` + 文本批处理，
  精灵/文本合批已存在；本轮没有做 GPU compute 类改造（Java 引擎 + 锁步确定性，风险收益不成比例）。
- 验证：全量 `:desktop:test :desktop:packageUberJarForCurrentOS :android:assembleDebug` 成功；
  overlay 与部署包无头 20x Many Islands Large 200/2600 tick 均 0 异常、正常加载模组与 AI 产出。
- 部署：TS=20261221-144536，jar md5 `2725ecc685a3213bb32722779c6efbb3`，
  APK md5 `0f2680320cab9f617be4ad72cf5cb039`（备份 `*.bak-20261221-144536`）。

## 25. 日常单位处理的多核/GPU 可行性 + 寻路线程数开关（2026-12-21）

- 用户诉求：寻路/碰撞/索敌/自动触发等高频费性能任务不应只压主线程，想利用多核与 GPU。
- **结论（先说不能做的）**：`GameLogic.update` 的 `for (GameObject : snapshot) update(f)` 不能整体丢线程池——
  锁步确定性 + 重放/联机状态校验要求每 tick 的对象更新顺序与副作用固定；单位 update 内部会 spawn/remove、
  改全局命令队列、改队伍资源、写共享空间索引，且 `OrderableUnit` 的索敌/碰撞查询用**静态共享 scratch**
  （`UnitList aM`、`SingleTargetPassiveCallback aQ/aR/aS`、`MultiTurretPassiveCallback aT`）。
  `resolveSoftCollisionWithUnit(..., true)` 还会读**对方单位**的 `nearbyUnits` 做双向去重，直接并行会写出不确定结果。
- 现有 CPU 并发已经存在：路径求解线程（默认 2 条）、单位配置并行解析、replay 写线程、网络收发线程、
  渲染线程与逻辑线程分离、地图加载走 IO dispatcher。另有降频/错峰（单位 LOD stride、三整轮扫描 phaseSplit、
  触发器 trigStride/trigBatch/事件缓存）压低主线程单帧峰值。
- **本轮落地**：`PathEngine` 求解线程数可配置：`RWX_PATH_SOLVERS` / `-Drwx.pathSolvers=N`（0/缺省=原版多核 2、单核 1，最大 8）。
  - 同地图 20x headless 6000 tick A/B：2 线程 `pathQ` 峰值 330~1190、`pathWait` 峰值 0.1~7.6ms；
    4 线程 `pathQ` 峰值 6~306、`pathWait` 峰值 0.0~0.2ms。排队与等待明显下降。
  - 墙钟时间不可直接比：求解线程数改变路径分配时机 → 单位行为/战局进程不同；FPS 结论仍需真实渲染对局 A/B。
  - **默认仍为 2**，避免多占渲染线程 CPU；大场面可手动 `-Drwx.pathSolvers=4`。
- **GPU 侧**：Android 走 GLES20（`OpenGLRenderer` + `BatchRenderer`），无 compute shader；GLES3 compute 也没有接进抽象层。
  即便接入，逻辑结果需要同步 readback，会抵消收益并破坏锁步确定性。GPU 在本项目的合理分工仍是渲染合批/图集，
  这部分已有（Slick `slickRendererBatchesQuads`、Android 文本/精灵批处理、地图 layer buffer）。
- **后续可安全推进的窄切口**（都需要同局 A/B + 重放一致性验证）：
  1. 索敌查询：把 `aQ/aR/aS/aM` 改 ThreadLocal，抽出纯查询阶段对单位快照并行，主线程只按序写回目标；
  2. 触发器：只并行「条件求值」纯读子集，动作执行仍按 objectId 顺序串行；
  3. AI 每队扫描：各队并行产出命令缓冲，主线程按 team 顺序提交，避免命令队列顺序漂移。
- 验证：全量构建成功；部署包无头 600 tick 0 异常。
- 部署：TS=20261221-151553，jar md5 `1b63079b12f344eddd55ddc18b68b41c`，
  APK md5 `d7c19c3331a3748a86fbb6b13c423468`（备份 `*.bak-20261221-151553`）。

## 26. 索敌查询批处理（第一阶段，默认关）

- 开关：`RWX_TARGET_BATCH` / `-Drwx.targetBatch=N`（N>=2 启用，最大 8；默认 0）。
- 做法：
  - `SingleTargetPassiveCallback` 不再在回调里直接写 `unit.attackTarget`，只记 `rwxChosen`；
    `setup()` 清空，`getResult()` 返回候选。这样回调可在工作线程执行。
  - `OrderableUnit.aQ/aR` 改为 ThreadLocal（`rwxQ()/rwxR()`），各线程独立 scratch。
  - `queryNearbyCollisionUnits` 增加 `rwxUsePre` 重载：预查询模式只写单位自己的
    `rwxPreTarget/rwxPreTargetTick/rwxPreTargetRange`，不写 `attackTarget`；主线程按序复用。
  - 新增 `RwxTargetBatch`：逻辑线程在单位 update 前收集 `canAutoAcquireTargets && turretRotation==0
    && (attackTarget==null || 超射程)` 的单位，固定线程池并行查空间索引，`Future.get()` 等齐。
  - `GameLogic.update` 在命令阶段后、单位循环前插入 beginTick/submit/runAndWait。
  - 写回 `attackTarget` 仍由主线程在 `updateAttackTargeting` 里按单位顺序完成，锁步确定性不受影响。
- 行为差异（用户已确认接受）：候选集合取自 tick 开始时的状态，而不是单位 update 到一半时的状态，
  最多相当于提前 1 tick 看到目标。无候选时不写回，与原逻辑一致（保留旧目标）。
- 实测（overlay，Many Islands Large 20x）：
  - off：`uTarget` 0.50→2.55ms、`uCollQ` 0.18→1.62ms（tick 600→2400）；
  - on(4)：`uTarget` 0.17→1.61ms、`uCollQ` 0.09→1.35ms（tick 600→1800）。
  - **不能直接比**：行为变化导致两边单位数不同（tick1800：off 1277 vs on 992），
    bench:ramp 的 800 个刷兵单位不跑自动索敌（`uTarget` 仅 0.03ms），台架也测不到。
  - 因此**默认保持关闭**，作为可显式开启的实验开关；真实收益需同场景单位数一致的渲染对局 A/B 才能定。
- 验证：全量构建成功；部署包无头 600 tick 0 异常、0 条 worker 失败。
- 部署：TS=20261221-155137，jar md5 `ea07a72fa6a8cab86627ed3c0d4cde98`，
  APK md5 `27b916763024a621a7a8efc4bba6bccb`（备份 `*.bak-20261221-155137`）。
- 多核分工其余阶段（下一步）：碰撞查询并行（ThreadLocal `aM` + 主线程串行 resolve）、
  AI 每队命令缓冲（并行产出、按 team 顺序提交）、EffectManager 分层列表；每阶段单独开关 + A/B。

## 27. 抛射物与 OVERDRAW 审计（2026-12-21）

- **OVERDRAW 现状**：引擎没有名为 OVERDRAW 的开关；实际是渲染分层里的多次绘制：
  - `u_layer`（`GameObject.c()`，drawLayer != 0/10）实测 avg 1.55~6.58ms、max 27.9ms，是 render 段大头；
  - `u_adraw`（`a(float,false)+p(float)`）avg 0.27~2.09ms、max 18.2ms；
  - 独立的 drawLayer==10 「顶层」pass（`GameLogic.java:2324`）只覆盖 3 个昼夜更替模组单位，几乎不构成开销。
- **抛射物绘制路径**：`Projectile.a(float,boolean)` / `d(float)` / `e(float)` 都是空实现（GameObject 抽象要求，不是死代码），
  `f(float)` 恒 false；全部绘制成本在 `c(float)`：
  - 默认贴图：阴影（posZ>0 时）+ 本体 + glow（glowScale>0），2~3 次 draw；
  - beam：Y beam + Z start + ab end 最多 3 次，且旋转件每次 `k()/l()` 存恢复变换；
  - `persistsAfterExplosion`：3 次（be 线 + bd 线 + 圆点）；
  - `renderJitter`：最多 20 段连线，是单发抛射物最重的 overdraw 分支。
- **语义重复/死代码**：
  - `Projectile.update` 里 `fliesToPosition` 的 targetUnit 分支与 `!fliesToPosition` 分支有 4 行完全相同的
    瞄准计算（target.posX/Y/Z + trackOffset、radius、BaseBuilding、shield 判定），可提取但需小心局部变量，未改；
  - `CustomUnit.java:1526` 光效缓存判断里 `effect != null` 重复两次 → 已删一个；
  - `Projectile.c` beam 偏移 `f8 = 0.0f + (...)` 冗余 → 已简化；
  - glow 分支里 `return true` 与函数末尾 `return true` 重复 → 已合并为一次返回；
  - `Projectile.aP` 看似未用，实际被 `CustomUnit` 复用光效，不是死代码；
  - `a/d/e` 空覆写是抽象类要求，不能删。
- **未落地（需 A/B）**：按屏幕投影尺寸给抛射物阴影/glow/jitter 段数做视觉 LOD；
  合并重复的瞄准分支；beam 旋转段在无可见差异时省一次 save/restore。
- 验证：全量构建成功；部署包无头 600 tick 0 异常。
- 部署：TS=20261221-161524，jar md5 `b92841b26abaf6d030c2fb722883de13`，
  APK md5 `b82c5f04769ec233229fc02205dcf987`（备份 `*.bak-20261221-161524`）。

## 28. 按 CPU 核心数分配逻辑线程 + 抛射物视觉 LOD（2026-12-21）

- 新增 `io.github.rwx.probe.RwxThreadPolicy` 统一分配：逻辑/渲染主线程各预留一核，其余按角色分配。
  - `solverThreads()`（寻路求解）：2 核→1、4 核→2、8 核→4，上限 4；
  - `queryThreads()`（索敌查询）：4 核→1、8 核→3、16 核→4，上限 4；
  - `decodeThreads()`（地图层解码）：8 核→2、16 核→4，上限 4；小核数保持串行。
  - 各池仍可用 `RWX_PATH_SOLVERS` / `RWX_TARGET_BATCH` / `RWX_MAP_DECODE_THREADS` 显式覆盖。
  - 本机 8 核实测：启动日志 `We have 8 cores, using 4 solvers`，`RWX_LOAD_MAP threads=2`。
- 抛射物视觉 LOD（用户已确认接受画面变化）：`RWX_PROJ_VISUAL_LOD`（默认开，`-Drwx.projVisualLod=0` 关），
  屏幕投影半径用 `20 * renderScale * zoom` 近似：
  - `< RWX_PROJ_SHADOW_MIN`（默认 4px）跳过阴影（贴图分支与默认分支都生效）；
  - `< RWX_PROJ_GLOW_MIN`（默认 6px）跳过 glow；
  - `< RWX_PROJ_JITTER_MIN`（默认 8px）按比例压缩 jitter 连线段数（下限 2）。
  - 顺手修掉一个原版分支顺序 bug：`renderJitter` 里先判 `<200` 再判 `<100`，导致 `<100` 分支永远进不去；已改为先判短距离。
- 语义重复：把 `Projectile.update` 中两处完全相同的 targetUnit 瞄准计算提取为 `rwxAimFromTarget()`
  + 静态 scratch（逻辑线程单线程调用，零分配），行为逐字等价。
- 验证：全量 `:desktop:test :desktop:packageUberJarForCurrentOS :android:assembleDebug` 成功；
  部署包无头 600 tick 0 异常、0 worker 失败。
- 部署：TS=20261221-163746，jar md5 `7a813a236b152930ca4e43fecac22ddf`，
  APK md5 `9c3bc1095b96fa5372f765b6b253beea`（备份 `*.bak-20261221-163746`）。

## 29. 回退索敌批处理 + 碰撞查询批处理（2026-12-21）

- **回退索敌批处理**（用户判定为错误方向）：删除 `RwxTargetBatch.java`；`SingleTargetPassiveCallback` 恢复
  直接写 `orderableUnit.attackTarget`；`OrderableUnit.aQ/aR` 恢复静态单例；删除 `rwxPreTarget*` 字段与
  `queryNearbyCollisionUnits` 的预查询重载；`GameLogic.update` 删除索敌预查询段。源码中已无 `RwxTargetBatch` 引用。
- **碰撞查询批处理**（新）：`RWX_COLLISION_BATCH` / `-Drwx.collisionBatch=N`，默认取 `RwxThreadPolicy.queryThreads()`
  （8 核=3，2 核=0 关闭）。
  - `OrderableUnit.aM` 保持静态给串行路径用；批处理路径改用 ThreadLocal `UnitList`。
  - 新增 `OrderableUnit.rwxPreQueryCollision`：工作线程只做空间索引查询并把候选邻居拷到单位自己的
    `rwxCollisionCand/rwxCollisionCandSize`，同时更新 `nextCollisionQueryTick` 等状态；
  - `updateAllUnitCollisions` 主线程按原顺序对候选逐个 `resolveSoftCollisionWithUnit(..., true)`，
    双向去重和推挤仍串行；行为差异是查询看到的是推挤前的位置。
  - 无头 20x Many Islands Large 1200 tick 验证：0 异常/0 worker 失败；`collision` avg 0.92~1.22ms、
    max 58~249ms（不同局对象数 675/1018，与关闭局 567 不可直接比；并行查询的线程开销在无头台架上有波动）。
- **AI 命令缓冲未落地**：`AIController.updateTeam` 的决策（zone/strategy/aiLogic）与
  `PlayerTeam.rwxEnsureSnapshots` 的静态共享快照、`CommandController.pendingCommands` 的全局 ArrayList 强耦合，
  直接并行会破坏命令顺序和快照一致性；需要先做 per-team 快照/命令缓冲的大改，本轮未动。
- 验证：全量 `:desktop:test :desktop:packageUberJarForCurrentOS :android:assembleDebug` 成功；
  部署包无头 1200 tick 两次运行均 0 异常。
- 部署：TS=20261221-171447，jar md5 `9fe14319e33ecc7534c3ab64246f5cdc`，
  APK md5 `4edb3cf2ab2f04d2c3942bc07906eba4`（备份 `*.bak-20261221-171447`）。

## 30. AI 命令缓冲 + 每队并行决策骨架（默认关）（2026-12-21）

- `CommandController` 新增线程本地命令缓冲：
  - `beginWorkerCommands()` / `endWorkerCommands()`；`createCommandForTeam` 在工作线程里把命令放进
    当前线程的 `ArrayList<Command>`，不直接碰 `pendingCommands`；`cancelPendingCommand` 同步从线程缓冲移除。
  - 主线程按队伍顺序 `pendingCommands.addAll(buffer)`，保证下一 tick 执行顺序与串行一致。
- 新增 `io.github.rwx.ai.RwxAiParallel`（`RWX_AI_PARALLEL` / `-Drwx.aiParallel=N`，默认 **0**）：
  - `PlayerTeam.updateAllTeams` 在非网络局、且开关开启时：先 `rwxEnsureSnapshots()`，再并行跑所有
    `AIController.updateTeam(f)`（各自命令进线程缓冲），最后按 team 顺序合并；`e(f)`/投降/胜利清理仍串行。
  - `RwxPerf.beginWorker()/endWorker()`：工作线程不写主线程剖析数组（`mark/aiHit/aiHitAdd` 跳过），避免并发累加破坏数据。
- **默认关闭的原因**：实测 `-Drwx.aiParallel=4` 无异常但 AI 行为明显漂移（1200 tick 时部分 AI 队伍停滞/灭亡，
  与串行局差异大）。排查到多处静态共享 scratch 未线程安全：
  `UnitReference.rwxCache*`、`AIController.tempUnitList`、`AIStrategyNode.tempPointList`、
  `BaseZone.rwPickCounts/rwUnitStats`、`AiEconomy.SNAPSHOTS/RWX_NEEDED` 等；并行前必须逐一 ThreadLocal 化或加锁。
- 验证：全量构建成功；默认（AI 并行关）部署包无头 1200 tick 0 异常，AI roster 正常（team5=116 等）。
- 部署：TS=20261221-175019，jar md5 `44f3c254a1914523ef009b4a82095c22`，
  APK md5 `0a47614f6e133c57ce8013a3ac0f291a`（备份 `*.bak-20261221-175019`）。

## 31. 并行 AI 静态缓存线程安全 + 默认按核心开启（2026-12-21）

- 把并行 AI 会踩到的静态共享 scratch 处理掉：
  - `UnitReference.FirstUnitReference` 的全局搜索合批缓存 → `ThreadLocal<RwxCache>`（每线程独立数组）；
  - `AIController.tempUnitList`、`AIStrategyNode.tempPointList` → `ThreadLocal<ArrayList>`；
  - `BaseZone.rwPickCounts/rwUnitStats`、`AiEconomy.RWX_NEEDED`、`AiAdjudicator.lastBlock`、
    `RwxFactoryKind.CHOOSER_CACHE` → `Collections.synchronizedMap` / synchronized 块；
  - `RwxObjectPool.borrow/release` → `synchronized`（AI 的临时 ArrayList 池会被工作线程共用）。
- `RwxAiParallel.THREADS` 默认改回 `RwxThreadPolicy.aiThreads()`（4 核→2、8 核→4，`-Drwx.aiParallel=0` 可关）。
- 实测（8 核 headless，20x Many Islands Large，1200 tick）：
  - 默认并行（4 线程）：0 异常、0 join 失败；AI roster 正常（team4=154、team5=161 等），不再出现之前
    静态缓存竞争导致的「多数 AI 队伍停滞/灭亡」；
  - 注意：并行 AI 工作线程不写主线程 `RwxPerf` 数组，`RWX_PROF` 里 `teamAI/aiZones/aiLogic` 会显示 0，
    这是预期（避免并发累加破坏统计）。
- 验证：全量 `:desktop:test :desktop:packageUberJarForCurrentOS :android:assembleDebug` 成功；
  部署包无头 1200 tick 0 异常。
- 部署：TS=20261221-181230，jar md5 `3f5e075df17f2f1ba574b0fe2f123e00`，
  APK md5 `ff41eba978b597f02fdd23e83eace512`（备份 `*.bak-20261221-181230`）。

## 32. 统一线程预算 + 碰撞任务分块（2026-12-21）

- `RwxThreadPolicy` 改为全局预算：`budget = max(1, cores - 2)`（逻辑/渲染各留一核），
  `solver = max(1, min(3, budget/2))`，`work = max(0, min(4, budget - solver))`；
  `query/ai/decode` 都取 `work`。8 核：budget=6、solver=3、work=3、decode=3；4 核：budget=2、solver=1、work=1；
  2 核：solver=1、work=0。启动日志新增 `RWX_THREAD_POLICY cores=.. budget=.. solver=.. work=.. decode=..`。
- 新增 `RwxWorkPool`：碰撞查询 `RwxCollisionBatch` 与 AI 每队决策 `RwxAiParallel` 共用同一个固定池，
  两者在 tick 内是不同阶段，不再各开一份线程导致总线程数超核心数。
- `RwxCollisionBatch` 任务按 `RWX_COLLISION_CHUNK`（默认 32 单位/任务，1~256）分块提交，
  不再每单位一个任务；`-Drwx.collisionChunk=N` 可调。
- 寻路线程优先级：原版 `PathSolver.c()` 已是 `setPriority(10)`，无需改动。
- 未做：投射物/特效对象池（引用生命周期复杂，需单独验证）、并行 AI 剖析聚合（worker 不写主线程 RwxPerf，
  `teamAI/aiZones/aiLogic` 仍显示 0）。
- 验证：全量构建成功；部署包无头 1200 tick 0 异常，`RWX_THREAD_POLICY cores=8 budget=6 solver=3 work=3 decode=3`，
  AI roster 正常。
- 部署：TS=20261221-184248，jar md5 `ca23456068ef5eae46b2b26fd3e4b3f7`，
  APK md5 `ac555e067b5c90b2e0c54069e5d645c8`（备份 `*.bak-20261221-184248`）。

## 33. 并行 AI 剖析聚合 + 抛射物对象池（2026-12-21）

- **并行 AI 剖析聚合**（完成 §32 未做项）：
  - `RwxPerf` 新增 `WorkerProf`（每 worker 任务一份，ConcurrentLinkedQueue 池复用）：
    `beginWorker()` 取收集器，worker 线程的 `mark/aiHit/aiHitAdd` 写进线程本地收集器（不再直接丢弃），
    `endWorker()` 返回收集器；`RwxAiParallel` 在主线程 join 后逐个 `mergeWorker()`：
    段耗时累加到 `accNs/frameAccNs`、`maxNs` 取各 worker 最大值，AI 计数累加进 `aiHits`。
  - `RwxAiParallel` worker 内补 `TEAM_AI` 埋点（`team.updateTeam(f)` 总耗时），
    `PlayerTeam.updateAllTeams` 并行模式下不再把 `TEAM_AI` 误记在 `e(f)` 上；
    非 AI 队伍仍串行并在主线程记 `TEAM_AI`，`e(f)` 统一记 `TEAM_DEFECT`。
  - 实测 8500 tick（8 核 headless）：`teamAI=0.33/15.7ms`、`aiZones=0.28/15.7ms`、
    `aiStrat=0.24/15.5ms`、`aiLogic=0.01/0.3ms`、`aiCore=0.01/4.1ms` 不再为 0（口径与串行一致：各队之和）。
- **抛射物对象池**（完成 §32 未做项；`Effect` 引擎本身已是 500 个预分配数组池 `EffectManager.effects[]`，无需再池化）：
  - `Projectile` 新增 `RWX_PROJ_POOL`（默认开，`-Drwx.projPool=0` 关）、`RWX_PROJ_POOL_MAX`（默认 2048）。
    发射工厂 `Projectile.a(BaseUnit,float,float)` 改为 `rwxObtain()` 从 `ArrayDeque` 取；`remove()` 后 `rwxRelease()` 回收。
  - 复用流程等价于新建：`objectId=0` → `rwxResetFields()`（重置全部 99 个实例字段 + 基类坐标/标志，objectId 除外）
    → `registerTransferObject()` 重新分配 objectId 并注册进 `GameObject` 全局表 → 加回 `Projectile.a` 列表。
  - 防悬挂引用（回收前处理，否则旧持有者会把复用对象当新弹）：
    - 存在存活子抛射物（`parentProjectile == this`）时不回收，保持子体读父体最后位置的原行为；
    - 清 `CustomUnit.G[]` 缓存（`rwxClearCachedProjectile`）与 `ProjectileInterceptorHook` 拦截锁定（`rwxClearLocks`）；
    - `rwxPooled` 防重复回收；建造队列项是另一套类 `units.buildings.Projectile`，不受影响。
  - 新增 `ProjectilePoolResetTest`：反射把 99 个字段全部改成非默认值后 `rwxResetFields()`，
    与 `new Projectile(true)` 逐字段比对（objectId 除外），漏重置会直接失败。
- 验证：全量 `:desktop:test :desktop:packageUberJarForCurrentOS :android:assembleDebug` 成功（119 测试全过，含核弹拦截场景测试）；
  部署包无头：1200 tick（Crossing Large）对象池开/关各一次 0 异常、AI 阵容完全一致；
  8500 tick（Many Islands Large，触发器动作 5.7 万次，实际交战）0 异常、AI 阵容正常（14~48 单位/队，team4 被灭）、
  `RWX_THREAD_POLICY cores=8 budget=6 solver=3 work=3 decode=3`、`heap=378MB`。
- 部署：TS=20261221-192740，jar md5 `16a6d4913e456897024cc0b304e20927`，
  APK md5 `e932e2a1115f0f069f5828b3ff6f05a4`（备份 `*.bak-20261221-192740`）。

## 34. 简化寻路算法：唯一 A*（目标半径/起点不可走/地形组快速失败）+ 删除实验求解器（2026-12-21）

- 现状：默认已走自研 `RwxAStar`（二叉堆 8 向 A*），但一旦起点/目标格不可走（右键点在被占格/建筑上很常见）
  就 `return null` 回退到 500 行的原版双侧 A*（`PathSolver.e()`，含双侧 open 表、方向角代价、clearance 权重、
  假终点等）；另有默认关闭的实验求解器 `RwxPathSolver2`（`-Drwx.pathing=2`）与流场分支。
- 简化内容：
  - `RwxAStar` 合并原先分散在旧求解器里的规则：目标接受半径（Chebyshev，`Path.n`，目标方框内任意可走格即可，
    启发式改为到方框的 octile 距离）、起点格不可走也照常出发（与旧实现一致）、目标方框全堵/起点与目标方框
    不在同一连通地形组时直接判不可达（置 `endUnreachable`，不再空扫整张图）；展开超 `RWX_ASTAR_MAX_EXPAND`
    仍返回 null 回退旧求解器保底；去掉每邻居重复的 `solver.a()` 查询（一次取 `tileCost` 复用）。
  - `PathSolver.e()`：`start==end`/`NONE`/图外判定提前到 A* 之前；A* 返回空表即不可达直接返回，不再进旧求解器；
    仅 A* 返回 null（超限）才走旧双侧 A*；`-Drwx.astar=0` 仍可强制旧实现。
  - 删除实验性 `RwxPathSolver2` 与 `-Drwx.pathing=2` 分支（实测把帧拖垮）；流场池（`RWX_FLOW_FIELD` 默认 0）
    保留不动，默认零开销。
  - 新增 `RwxAStarTest`：目标格被占时半径吸附、起点不可走仍能出发、目标方框全堵/地形组不一致快速失败。
- 实测（8 核 headless，Many Islands Large 8500 tick）：0 异常，AI 正常建造/交战（team1/2/5/6 等 12~49 单位），
  `pathSolve=0.00/0.1ms`、`pathWait=0.00/0.0ms`、`pathQ=0/10`；全量构建 119 测试 + 新增 4 项通过。
- 部署：TS=20261221-200213，jar md5 `b921e9c9071d7d9d6590428deefdda32`，
  APK md5 `5917e1bcc641d205df11644cd726175d`（备份 `*.bak-20261221-200213`）。

## 35. 删除流场死代码 + 旧求解器与新 A* 共用寻路规则（2026-12-21）

- **删除流场/实验寻路死代码**（默认关闭且实测命中率低，用户确认删除）：
  - 删除文件：`io/github/rwx/pathing/RwxFlowFieldPool.java`、`pathfinding/DynamicUnitPath.java`、
    `pathfinding/FlowField.java`、`pathfinding/FlowFieldPathPositionProvider.java`、`pathfinding/PathPositionProvider.java`。
  - `PathSolver`：删除流场求解入口 `f()`/`g()`（全图 Dijkstra）、`PathEngine.e` 发布、
    `RWX_SOLVER`/`rwxScan*` 诊断、假终点残留（`RWX_FAKE_END_MAX_TILES`/`RWX_FAKEEND_LOG_N`）、无引用的 `static LinkedList t`。
  - `PathEngine`：删除 `public static DynamicUnitPath e`、`a(boolean, boolean flow)` 流场分支、调试绘制里的 `pathPositionProvider`；
    `a(boolean z)` 直接 `new Path(this, z)`。
  - `OrderableUnit`：删除 `pathPositionProvider` 字段与全部判断/清空、`public static boolean L` 流场总开关、`rwxFlow` 距离判定；
    `createPathToTarget` 恢复 `pathEngine.a(z2)`。
  - `Path`：删除已无调用的 `PathPositionProvider a(BaseUnit)`；`GameLogic` 删除每 tick 的 `RwxFlowFieldPool.tick` 与 `RWX_FLOW` 日志。
  - 说明：`NetworkEngine.java:1837` 的 `pathfindingEngine.e()` 是 `PathEngine.e()`（判断未完成路径）方法调用，与已删字段无关，未改动。
- **新旧求解器共用规则 `RwxPathRules`**：
  - 新增 `pathfinding/RwxPathRules.java`：`goalBoxHasWalkable`（目标方框钳地图后可走格检查）、
    `sameTerrainGroup`（起点与目标方框连通地形组一致，`e==null`/起点组 -1 视为不限制）、`withinGoalRadius`（Chebyshev 目标半径）。
  - `RwxAStar` 与 `PathSolver.e()`（旧双侧 A* 兜底）都调用同一套判定：目标方框全堵 / 地形组不一致直接置 `endUnreachable` 返回空路径；
    旧求解器的目标判定也改用 `withinGoalRadius`，保证同输入同可达性结论。
  - 旧求解器保留双侧 open 表、方向角代价、clearance 权重等原有行为，仅作为 `-Drwx.astar=0` 或 A* 展开超限时的兜底。
- 验证：全量 `:desktop:test :desktop:packageUberJarForCurrentOS :android:assembleDebug` 成功；
  部署包无头：Many Islands Large 8500 tick 0 异常、AI 正常（team4~7 各 7~24 单位），
  Crossing Large 1200 tick（默认 A* 与 `-Drwx.astar=0` 旧求解器各一次）0 异常、AI 阵容正常、pathQ=0/0。
- 部署：TS=20261221-203604，jar md5 `67fd381271a087f99b76f0eae6f61753`，
  APK md5 `a23e4568c42662bebd6525e2ecd71db6`（备份 `*.bak-20261221-203604`）。

## 36. 索敌算法优化：单遍合并 + 距离剪枝 + 便宜判定前置（2026-12-21）

- **链路分析**：自动索敌在 `OrderableUnit.updateAttackTargeting`（`uTarget`）里按 20~29 帧周期触发
  `queryNearbyCollisionUnits`（`uCollQ`）→ 空间索引矩形遍历 → 逐候选 `b(baseUnit, true)`（含队伍/攻击模式/
  `canAttackUnitType` 标签逻辑/`baseUnit.d(this)` 目标死亡动画标签）。原实现要扫两遍：
  `aQ`（要求目标能反击）先找最近威胁，若它不在交战距离内再扫 `aR` 找最近任意可攻击目标。
  每次候选都要做完整 `b()`，多炮塔还要逐候选逐炮塔调 `A(i)`；`CustomUnit.canAttackUnitType` 每个炮塔重复 `getTags()`；
  `d()` 对 `canNotBeDirectlyAttacked` 目标仍先遍历标签。
- **改动**：
  - `SingleTargetPassiveCallback`：两遍合并为单遍——一次扫描同时记录 `nearestAny` 与
    `nearestThreat`（交战距离内、能攻击本单位的最近合法目标），优先取 `nearestThreat` 否则 `nearestAny`；
    选目标前先算距离做剪枝（不比当前最近更近且不可能成为交战距离内威胁的候选直接跳过），
    `setup` 缓存 `m()` 与 `useVelocityExtendedRange()`。与旧两遍逻辑逐条等价（含严格 `<` 平局顺序）。
  - `OrderableUnit`：删除 `aR` 与旧 `aQ` 构造；`queryNearbyCollisionUnits` 在自身 transfer 不可用 /
    `holdFire` / `returnFire` 时整次扫描跳过（此时 `b()` 恒 false），扫描后 `attackTarget = nearestThreat ?: nearestAny`；
    新增 `rwxCanBePassivelyTargeted`（等价 `b(baseUnit, true)` 的快速路径，先判 isDead/transfer/transport）；
    `a()` 里把便宜的 `baseUnit.d(this)` 提到 `canAttackUnitType` 之前。
  - `MultiTurretPassiveTargetCallback`：`prepareForUnit` 缓存每炮塔最小射程 `A(i)` 到 `minRangeByTurret`，
    `callback` 先用距离与可选炮塔条件剪枝，通过后才做 `b()` 与 `a(i, baseUnit, true, false)`。
  - `CustomUnit.canAttackUnitType`：`getTags()` 只取一次供所有标签判定复用；
    `CustomUnit.d(BaseUnit)`：先短路 `dH() || canNotBeDirectlyAttacked` 再遍历死亡动画标签。
- **等价性与微基准（新增 `desktop/src/test/kotlin/io/github/rwx/scenario/TargetingQueryHeadlessTest.kt`）**：
  场景根 1200 个真实模组单位（MC轻步兵M2，600 vs 600 两队敌对，range=365），
  对全部 1200 个单位分别跑新版单遍与原版两遍回调，逐个比对选中目标：`mismatches=0`（1200/1200 全一致）；
  交替计时 8 轮：新版 `9.90µs/query`，原版 `53.20µs/query`，**5.38x**。
  跑法：`JAVA_HOME=D:/Game/RWX-整合包/runtime ./gradlew :desktop:test --tests "io.github.rwx.scenario.TargetingQueryHeadlessTest" --offline --no-daemon`。
- **关于真实对局 A/B 的说明**：20x 无头 Many Islands 对局跨次运行本身不确定（同一旧版 jar 连跑两次：
  tick 600/1200 对象数 331/644 vs 322/575，AI 用未固定种子的随机/时序决策），单次对局 A/B 会被对局走势淹没。
  曾观察到新版一次运行中 team7 滚雪球到 5849 个单位密集停在基地（其他队全灭），
  `uTarget/uCollQ` 随局部密度二次增长到 ~28ms、TOTAL 287ms——是空间索引在超密集同队待命群下的固有开销，
  并非本次回调改动变慢；按单位数归一化后与旧版同量级。
- 验证：全量 `:desktop:test :desktop:packageUberJarForCurrentOS :android:assembleDebug` 成功；
  部署包无头 Many Islands Large 8500 tick 0 异常、AI 正常交战（team4 被灭，team5=42、team6=86、team7=7），
  末行 `uTarget=0.05/0.4ms uCollQ=0.02/0.1ms`。
- 部署：TS=20261221-211320，jar md5 `8f78d2cc6563a610edb040fb2caea943`，
  APK md5 `061315fb98ce9911e775910d402c2b9d`（备份 `*.bak-20261221-211320` = §35 版 jar）。

## 37. 手机端三项修复：导入弹窗点不动 / 触屏按键无反应 / 对局掉帧（2026-12-22）

### 37.1 模组导入弹窗（以及所有 Compose Dialog）触摸完全不响应

- **现象**：手机上 Mods 页能点、能打开 Import Mod 弹窗，但弹窗里的 Import / Cancel / 选择文件图标全部点不动；
  键盘 Tab+Enter 却能触发按钮。模拟器（x86_64 debug 包）稳定复现。
- **定位**：探针实测（`androidx.compose.ui` 根节点 `pointerInput(Initial/Main)` 收到 Press/Release 且
  `consumed=false`，但 `Surface`/`Column`/`FlowRow`/按钮的 `pointerInput` 全部收不到事件）：
  命中测试停在 Dialog 内容根节点，**子树的 graphicsLayer 命中变换失效**。
  根因是 `AppDialog` 用 `AnimatedVisibility(enter = scaleIn() + fadeIn())` 包住内容——Compose Multiplatform
  1.12.1 的 Android `Dialog` 独立窗口里，`scaleIn()` 产生的缩放层让子树无法被命中（普通屏幕的
  `fadeIn()/expandIn()` 过渡正常）。
- **修复**：`AppDialog.kt`、`AppLoadingDialog.kt` 去掉 `AnimatedVisibility` 包装（直接渲染 Surface）。
  修复后模拟器实测：点 Import 派发 `PressButton` → 导入失败提示；点 Cancel 关闭弹窗；
  点输入框右侧图标派发 `ChooseInput` → 拉起系统文件选择器（`ACTION_OPEN_DOCUMENT`，DocumentsUI）。

### 37.2 触屏按键/框选无反应

- **根因**：`MultiTouchPointerState.processTouchSnapshot()` 把 Android `MotionEvent.getButtonState()`
  （无实体键恒为 0）直接写进 `MultiTouchController.pointerIndices[i]`，而引擎把该数组当「鼠标键位」
  用（1 左 / 2 中 / 3 右）。于是触屏下 `findTouchPointerIndex(1)`、`isMouseButtonPressed(1)` 永远为 false，
  `GameInterfaceRenderer.handleUnitSelection` 的单指框选分支永不进入，`GameUI.lastTouchCount =
  getTouchPointerId(0)` 恒为 0（与 `mouseOrders=1` 期望的 1 不符，拖动被误判成镜头平移）。
- **修复**：主指针映射为左键位 1（`buttonState != 0 ? buttonState : 1`），副指针为 0；
  `releaseButtonPendingClear = !down && pointerCount > 0`，抬起后保持一帧键位再清空（与桌面 `processEvent` 一致）。
  新增 `desktop/src/test/kotlin/io/github/rwx/ui/MultiTouchPointerStateTest.kt`（4 条全过）。
- 模拟器实战验证：进 Big Island 2p 对局，单指点空地/单位能正常下发指令与选中，不再把拖动当平移。

### 37.3 对局掉帧（logic 重、地图尖峰、日志锁）

手机日志（V1901A，CANVAS，8 核，maxHeap 512MB）显示 `gapAvg 38~47ms`、`logicAvg 15~18ms`、
`renderAvg 5~7ms`，`RWX_FULL_SPIKE` 的 `aiGBB/aiTBU/aiStrat` 45~217ms，`map` 56~80ms。

- **AI 建造决策 GBB 每窗口重跑（最大头）**：
  - `AIController.updateTeam` 把 `resourceScore` 累加给所有 zone，只有前 2 个 zone 被消费并清零；
    zone 多于 2 个（模组资源前哨多）时未选中 zone 分数无限增长（几百~几千），
    而 `updateZoneStrategy(f)` 用这个分数当时间步长减 `defensiveScore`（原设计 ~25/周期），
    结果 `defensiveScore` 一次归零 → 9 队 × 2 zone **几乎每 tick 都在跑 GBB**（手机日志
    tick 3027~3089 每 1~3 tick 一条 `RWX_AI_BUILD_SRC`，13 候选 × 9 队同时打分 + 13 条日志）。
  - 修复：zone 分数封顶 100，传给 `updateZone/updateZoneStrategy` 的步长夹到 25；
    队伍相位间隔从 `(teamId&15)*1.5` 改为 `(teamId&7)*3.0`（掉帧时 f 被夹到 3，原间隔不足一帧，9 队撞同帧）。
  - GBB 自身降价：`rwxRefreshBuildableSet` 由「每类型调 canUseActionForUnitType（内部再全表扫 O(动作²)）」
    改为单趟扫描动作表（语义逐条等价）；`rwxIsAffordableNow` 增加按 tick+builder 的缓存版本
    （复用 `rwxBuilderBuildables` 已扫好的「类型→代表动作」表，不再每候选重扫）；
    `updateZoneStrategy` 里 10 次 `rwxHasResourceBudget`（每次进全局 `SNAPSHOTS` 锁 + 遍历库存）
    合并为一次 `rwxMaxResource` 本地比较。
- **地图整格重绘尖峰（map 56~80ms）**：`LayerBufferManager.setRenderScale` 里雾淡出触发的
  `renderCell` 会把本帧所有达到 `fadeFrameCount` 阈值的可见格一起整格重建。新增每帧淡出重绘时间预算
  `RWX_MAP_FADE_BUDGET_MS`（默认 4ms，`-Drwx.mapFadeBudgetMs`），超预算的格保留 `enableSmoothFade`
  下一帧继续；并加 `RWX_MAP_REDRAW` 慢帧诊断（`cells/needs/fade/ms/cellMax`，限流 40 条/3000 tick）。
  Android 的 `renderVisiblePendingRedrawsNow()` 改为有预算的 `renderVisiblePendingRedraws(4)`，
  且只重画 `needsRedraw` 格（之前把 `enableSmoothFade` 格每帧整格重画，既掐断淡出又造成计时外开销）；
  `hasVisiblePendingRedraws()` 同步只看 `needsRedraw`。
- **日志落盘锁**：`RwxLog.writeToFile` 原来每行 `synchronized(LOCK) + writer.flush()`，并行 AI 的
  3 个 worker 与主线程抢同一把锁 + 每行一次系统调用（手机日志 23:33:21 出现 20+ 行/15ms）。
  改为 `BufferedWriter` 缓冲，攒够 32KB 或间隔 200ms 才 flush，`RWX_FULL_LIFE`（暂停/切后台）时 `flushAll()`。
- **帧内分段诊断（`RWX_FULL_SUM/SPIKE` 新增 `phases=`）**：
  `pre|acq|loop|drain|end|submit|present|update` 的均值/最大（`RwxFullProbe.framePhase`，
  `AndroidGameSession.updateFrame` + `FrameRenderController`）。模拟器实测暴露出 `submit`
  （`lockHardwareCanvas` + Canvas 命令回放 + `unlockCanvasAndPost`）在 CANVAS 后端占大头（软件渲染 200~500ms），
  手机端下一步以此定位剩余帧间隔。另加 `RWX_TAIL_SLOW`（`handleTouchGestures` vs `drawEffect(4)`）与
  `RWX_CMD_SLOW`（单条命令执行 >8ms）慢日志，用于后续真机日志继续归因。

### 验证与部署
- 全量 `:desktop:test :desktop:packageUberJarForCurrentOS :android:assembleDebug`：
  127/128 通过 → 修正新增测试断言后 `MultiTouchPointerStateTest` 4/4 通过（其余 127 条在失败那次运行已全过）。
- 模拟器（x86_64 debug 包）：Mods→Import 弹窗 Cancel/选择文件/Import 均响应；进入 Big Island 2p 对局运行 400+ tick 无异常。
- 部署包无头冒烟（Crossing Large 10p，2500 tick）：0 异常；9 队合计 `RWX_AI_BUILD_SRC` 仅 11 条
  （tick 739/1236/1248/1855/…，平均 ~227 tick 一次，旧实现每窗口每 zone 一次），
  `RWX_AI_BUILD_ISSUE + RWX_AI_UNIT_BUILT` 17 条，`RWX_AI_ROSTER` 显示各 AI 正常出兵/建楼。
- 部署：TS=20261222-040715，jar md5 `82ea8b7c24a03c710d297f052d8d362a`，
  APK md5 `df6e78ca3ac1be75e11a63c1ceb2856e`（备份 `*.bak-20261222-040715`）。
- 推送：`integration-0.1` `ec934c0..ea1a4c4`（GitHub API）。
