# RWX AI v2 设计（推翻重做）

> 状态：设计已定，分期落地中。旧 AI 保留为回退路径，开关 `RWX_AI_V2`（rwx-flags.txt）。
>
> **v2 修订说明**：上一版基于二手总结，读完原始源码后纠正了两处关键错误：
> 1. OpenRA 的建筑选择**不是**"优先级队列 + 紧迫度打分"，而是**固定抢占链 + 配额比例巡检**
>    （紧迫度退化成 `count*100 > share*total` 一个布尔判据），候选之间靠 `Shuffle` 随机。
> 2. 0 A.D. Petra 的优先级**挂在队列上，不在单个条目上**；它真正解决的是"钱怎么分"，
>    不是"先造哪个"。核心是**虚拟资金账户制**。
>
> 以下结论均来自原始源码（路径见第 7 节）。

## 1. 为什么要重做

现有 AI 是「反编译 + 局部打补丁」长出来的：`BaseZone` 一个 3000+ 指令的巨型方法里同时管
经济、建造、生产、进攻时机，靠 `reclaimScore` / `defensiveScore` / `resourceScore` 三个自增分数
做时间调度。结构性问题：

1. **没有分层**：经济/生产/军事互相踩，改一个数值连带影响三件事。
2. **失败不可感知**：建造令被拒发后 AI 仍认为已开工（第十四轮已止血，但同类假设到处都有）。
3. **时间语义靠帧数**：`resourceScore > 50` 本质是"约 50 帧后决策一次"，掉帧就漂移。
4. **模组适配是打补丁**：靠 `rwxIsBuilderCapable` 逐个救，没有统一角色模型。
5. **没有地图认知**：不建威胁图/资源图，选址靠 zone 内随机撒点。
6. **没有资金分配**：有钱就花、没钱就停，没有"给哪个方向留钱"的概念。
7. **无法 A/B**：没有总开关。

## 2. 同行原始实现

### 2.1 OpenRA — 建筑选什么

`OpenRA.Mods.Common/Traits/BotModules/BotModuleLogic/BaseBuilderQueueManager.cs`

`ChooseBuildingToBuild()` 是**两条串联逻辑**：

**① 五条硬抢占**（命中即 return，不再往下看）

| 顺序 | 规则 | 触发条件 |
|---|---|---|
| 1 | 电力 | `ExcessPower < minimumExcessPower` 且可造电厂净输出 > 0 |
| 2 | 精炼厂 | `RequestedRefineries.Count > 0 \|\| !HasAdequateRefineryCount()` |
| 3 | 产能建筑 | 现金 `> NewProductionCashThreshold(5000)` 且 `Next(100) < NewProductionChance(50)` |
| 4 | 海军产能 | `waterState == EnoughWater` 且邻近有可建造区域 |
| 5 | 筒仓 | `Resources > 0.8 * ResourceCapacity` |

每条抢占都有"会造成缺电就改造电厂"的回退；选电厂时用 `MaxByOrDefault(p => 输出)` 优先造输出最大的。

**② 配额比例巡检**（兜底）

```csharp
foreach (var frac in baseBuilder.Info.BuildingFractions.Shuffle(world.LocalRandom))
{
    if (BuildingDelays[name] > world.WorldTick) continue;
    var count = playerBuildings.Count(a => a.Info.Name == name || variants.Contains(a.Info.Name))
              + (BuildingsBeingProduced.TryGetValue(name, out var num) ? num : 0);
    if (BuildingLimits.TryGetValue(name, out var limit) && limit <= count) continue;
    if (count * 100 > frac.Value * playerBuildings.Length) continue;   // ← 唯一的"紧迫度"
    return actor;
}
```

关键事实：
- **紧迫度是布尔**，缺口大小不参与比较；欠配额候选**机会均等**（Shuffle 打散，避免同 tick 齐动）。
- 计数**含"正在生产"**，这是防重复下单的核心状态。
- 配额是**占建筑总数的百分比**，不是绝对数量。

**③ 资金地板 + 暂停反压**

```csharp
if (playerResources.GetCashAndResources() < Info.ProductionMinCashRequirement) return false; // 500
bool PauseUnitProduction => !HasMinimalRefineryCount();   // 精炼厂 <1 时请求暂停造兵，把钱让给建筑
```

**④ 节奏**

```csharp
if (WaitTicks > 0) return;
var randomFactor = world.LocalRandom.Next(0, StructureProductionRandomBonusDelay); // 0..10
WaitTicks = active ? StructureProductionActiveDelay + randomFactor     // 25
                   : StructureProductionInactiveDelay + randomFactor;  // 125
```

每个类别每 tick 只入队一条（`itemQueuedThisTick`），源码注释写明原因：
`// PERF: Queue only one actor at a time per category`。

**⑤ 放置失败**（比我第十四轮的"重试 3 次"更成熟）

```csharp
if (location == null) {
    if (++failCount >= MaximumFailedPlacementAttempts) {  // 3
        bot.QueueOrder(Order.CancelProduction(...));      // 取消，不让它卡在队列里
        lastFailedBuilding = currentBuilding.Item;
        // 下一个 Tick 向扩张模块求援：把这个卡住的建造厂挪走
    }
} else { failCount = 0; ... }
// 无扩张模块时：建筑数变多或基地提供者变多才清计数，否则退避 StructureProductionResumeDelay(1500) tick
```

### 2.2 OpenRA — 兵种造什么（份额制）

`UnitBuilderBotModule.cs`，`ChooseRandomUnitToBuild()`：

```csharp
var error = allUnits.Length > 0 ? unitCount * 100 / allUnits.Length - share : -1;
if (error < 0) return unit;          // 任何"低于目标份额"的，立刻造（打乱后第一个命中）
if (error < desiredError) { desiredError = error; desiredUnit = unit; }  // 否则造最接近目标的
```

- `FeedbackTime = 30` tick，源码注释：`a bit over 1s. must be >= netlag`
  —— **这就是"高延迟"的处理方式：决策间隔不得小于网络延迟**。
- 按 `UnitQueues` **轮转**，每 tick 只 tick 一个类别
  （`// PERF: We tick only one type of valid queue at a time`）。
- `ProductionMinCashRequirement = 500` 在入口拦住。
- `IdleBaseUnitsMaximum` 有个**作者自己标注的坑**：
  > "Beware: if it is less than squad size ... the bot might get stuck as there aren't enough idle units to create squad."
  ——"AI 什么都不做"这类死锁同行也踩过，原因是**两个模块的门槛互相卡死**。

### 2.3 0 A.D. Petra — 钱怎么分（账户制）

`binaries/data/mods/public/simulation/ai/petra/queueManager.js`

- 优先级按**队列**计（`this.priorities[queueName]`），条目本身没有 priority 字段。
- 每回合按优先级权重分配剩余资源：
  `toAdd = floor(available * tempPrio / totalPriority)`，上限 `maxNeed`。
- **动态衰减**：队首该项资源已够 → `tempPrio /= 2`（"够了就少给点"）。
- **账户上限**：`maxAccountWanted(0.6)` = 队首成本 + 次项成本 60%，防长队列囤钱。
  源码自评副作用：AI 会常年压着几百资源不花，换阶段时尤其明显。
- **抢夺**：某资源无余量时，`switchResource` 允许高优先级队列从**严格更低优先级**的队列拆借，
  每家每回合只能被拆一次（`switched` 计数防抖）。
- **开工判定**：
  ```js
  if (accounts[name].canAfford(item.getCost()) && item.canStart(gameState)) {
      if (accounts[name].canAfford(item.getCost())) { ... }   // canStart 可能改 cost，必须复检
  }
  ```
- **危机分级**：`checkPausedQueues` 按工人数分四档暂停队列，并把进攻批次数量压到 1。
- 文件头自评：`This system should be improved. It's probably not flexible enough.`

### 2.4 Supreme Commander: FAF — 网格化空间记忆（第四个思路，和前三个都不一样）

`FAForever/fa` → `lua/AI/`。它不靠"分数 + 队列"，而是**把地图切成粗网格，每格是一块共享记忆**，
再按用途派生五张专用网格：

| 网格文件 | 存什么 |
|---|---|
| `Grid.lua` | 基础网格（`Cells[gx][gz]`、世界坐标↔格换算） |
| `GridBrain.lua` | 每格的"脑内状态"：`AssignedScouts`（按 LAND/AIR 分层）、`LastScouted`、`ScoutPriority`、`MustScout`、`IntelCoverage`、`EngineersReclaiming` |
| `GridPresence.lua` | 每格（按质量点 label）的**占领状态**：`Allied` / `Hostile` / `Contested` / `Unoccupied` |
| `GridRecon.lua` | 侦察情报 |
| `GridDeposits.lua` / `GridReclaim.lua` | 资源点 / 可回收残骸 |

`GridPresence` 的算法特别值得看（每约 30 tick 一轮，`WaitTicks(29)`）：

1. 遍历所有质量点，`GetUnitsAroundPoint(..., cSTRUCTURE, pos, 6, 'Enemy'/'Ally')` 统计半径 6 内双方建筑数；
2. 判决：`allied > hostile → Allied`，反之 `Hostile`，相等且 >0 → `Contested`，都没有 → `Unoccupied`；
3. 以非 `Unoccupied` 的格为种子，**随机顺序向 8 邻域洪泛**，写出 `Inferred` ——
   这就是"看不见的地方按邻近推断"的迷雾处理；
4. 再扫一遍：任一邻居状态与本格不同 ⇒ 本格强制 `Contested`（边界自动变成争夺区）；
5. 下一轮**全量重算**，计数直接清零，不做时间衰减。

配套还有三个数据驱动件：`aiarchetype-managerloader.lua`（**archetype = 建造顺序模板**）、
`PlatoonTemplates/`（**小队编成模板**）、`AIBehaviors.lua`（行为列表）。

**对我们最有价值的一点**：RW 也有战争迷雾，而我们的 AI 现在**完全没有地图记忆**——
不知道哪片区域是自己的、哪片被敌人占了。`GridPresence` 的"占领 + 洪泛推断 + 边界争夺"
正好补这个洞，而且实现成本很低（一张粗网格 + 每 30 tick 一次全量重算）。

> 顺带说明：Spring/BAR 的 `CircuitAI`（C++）在 `RecoilEngine` 里只是一个 submodule 指针，
> `rlcevg/CircuitAI` 仓库根目录只有 README/LICENSE，**没有读到源码**，所以本文不对它下结论。

### 2.5 建筑选址：三家做法（专项）

这一节单独抽出来，因为"造什么"和"造在哪"是两个问题，而我们现在的 bug 大多出在"造在哪"。

#### A. 0 A.D. Petra —— 逐格打分图（`queueplanBuilding.js`）

先说三处和直觉不符的地方（读代码才知道）：

- 主方法叫 `findGoodPosition` / `findDockPosition`，**没有** elevation（海拔）项；
- **不是**螺旋/环形搜索，而是对全图 tile **逐格打分取最大**（`placement.findBestTile(radius, obstructions)`）；
- 评分底图直接复制**领土图** `new API3.Map(gameState.sharedScript, "territory")`，不是空白图。

打分流程：

1. **底图种子**：指定了位置 → `addInfluence(x, z, 255)`（255 压倒性权重，等于"就贴这里"）；
   未指定 → 按归属 base 整片 `set(j, 45)`。
2. **己方建筑影响**（`addInfluence(x, z, radius, weight)`，半径都是 `80 / cellSize` 之类）：

| 目标建筑 | 参照物 | 权重 |
|---|---|---|
| 农田/畜栏 | 食物类投放点 | **+50**（贴着种） |
| 其他 | 食物类投放点 | −20（给农田留地） |
| 房屋 | 已有房屋 | **+40**（房挨房） |
| 房屋 | 门/非墙 | −40 |
| 农庄 | 非农田、门/非墙 | −25 |
| 要塞 | 房屋 | −50 |
| 军事建筑 | — | −40（半径更小） |
| 旋转磨坊 | 农田 | +40 |

3. **边境/威胁**：市场在边境 `+50`；非防御建筑在腹地 `+10`；
   **`HQ.isNearInvadingArmy([x,z])` → 该格直接置 0**（硬清零，不是扣分）；指定基地 `+100`。
4. **农庄后处理**：`value -= 木材图[j] / 3`，在地图最外圈再 `/2`（贴木材、离边）。
5. **硬约束先于打分**：一回合只准起一个工地（`turnCache.buildingBuilt`）、`isGo`、
   `template.available`、`hasBuilder`；格子的 `baseAtIndex(j)` 必须等于本基地，否则 `map[j] = 0`；
   `findBestTile` 返回 0 → 直接放弃。
6. **放弃后的冷却**：`buildManager.setUnbuildable(gameState, type, 90, "room")`
   —— 这类建筑 **90 秒**内不再尝试（理由标 `room`）。

它**没有**的东西：没有"位置预留表"，两栋建筑连排时靠每次重新生成 obstruction map 避让；
选址结果不缓存。

#### B. OpenRA —— 环形扫描 + 连通性校验（`BaseBuilderQueueManager.ChooseBuildLocation`）

简单得多：以基地中心为圆心，在 `MinBaseRadius=2` ~ `MaxBaseRadius=20` 的**环带**里
`FindTilesInAnnulus` 取候选，逐个过 `world.IsCellBuildable`，
集结点还要过 `pathFinder.PathMightExistForLocomotorBlockedByImmovable`（**建造者能不能走到**）。
防御建筑按 `PlaceDefenseTowardsEnemyChance = 100` 朝最近敌方建筑方向摆。

要点：**先过连通性再选中**，所以不会出现"点到水对面"。这正是我们现在缺的一环。

#### C. Supreme Commander: FAF —— 声明式 Builder 表（`lua/AI/AIBuilders/*.lua`）

完全不写选址算法，写成**数据表**：

```lua
BuilderGroup {
    BuilderGroupName = 'LandInitialFactoryConstruction',
    BuildersType = 'EngineerBuilder',
    Builder {
        BuilderName = 'T1 Land Factory Builder - Initial',
        PlatoonTemplate = 'EngineerBuilder',
        Priority = 1500,
        BuilderConditions = {
            { UCBC, 'FactoryLessAtLocation', { 'LocationType', 1, categories.LAND } },
            { IBC,  'BrainNotLowPowerMode', {} },
            { EBC,  'MassToFactoryRatioBaseCheck', { 'LocationType' } },
        },
        BuilderType = 'Any',
        BuilderData = { Construction = {
            Location = 'LocationType',
            BuildStructures = { 'T1LandFactory' },
            AdjacencyCategory = categories.ENERGYPRODUCTION,   -- 邻接要求
        }},
    },
}
```

- 每个 Builder = **优先级 + 一组纯谓词条件 + 建造目标 + 位置约束**；
  条件函数来自 `unitcountbuildconditions.lua` / `economybuildconditions.lua` /
  `miscbuildconditions.lua` / `threatbuildconditions.lua` 等模块。
- 优先级实测分档：初始工厂 1500、主工厂 925、路径工厂 950、普通 900、扩张 750、科技门 850。
- `Location` 是**位置标记**抽象（`LocationType` / `MAIN`），
  `AdjacencyCategory` 要求贴着某类建筑（超指有邻接加成），`BuildClose = true` 表示贴着建造者。
- 按用途分文件：经济 111KB、防御 58KB、陆攻 46KB、空攻 40KB、经济升级 52KB……

这套东西的价值不在算法，而在**增量维护**：加一条建造策略 = 加一张表，不改代码。
对应到 RW 正好——模组作者也能写自己的建造表。

#### D. 三家的取舍

| | 优点 | 缺点 | 对 RW 的适用性 |
|---|---|---|---|
| Petra 打分图 | 能表达"贴谁、离谁、避哪"，效果最好 | 全图逐格扫描，`addInfluence` 每次重算 | 好，但要换成**环形局部扫描**才扛得住低端机 |
| OpenRA 环形+连通 | 便宜、绝不会选到走不到的点 | 表达力弱，位置比较"漂" | 硬约束部分**必须抄** |
| SupCom Builder 表 | 数据驱动、可被模组扩展 | 依赖大量条件函数库 | 长期目标，P4 再做 |

### 2.6 AI 把自己路口堵死：业界四类解法

这是个跨项目的老问题，解法分四类，成本从低到高。

#### ① 区域连通性判定（最低成本，防"跨区"，不防"封死"）

**Petra** `mapModule.js: createObstructionMap`：

```js
if (placementType != "shore" && accessIndex && accessIndex !== passMap[i])
    continue;                      // 该格与建造者不在同一个可达区域 → 不可建
```

`passMap` 是 `gameState.ai.accessibility.landPassMap`（每格一个"可达区域 ID"），
`accessIndex` 是建造者所在区域。**同区域才允许建**。
另外它按模板的 `buildPlacementType()` 选 `building-shore` / `building-land` 两套 passability class，
再用 `buildDistance.MinDistance` 做"离某类建筑至少 N 米"的硬性负影响：
`map.addInfluence(x, z, cellDist, -255, "constant")`。

**OpenRA** 同样的思路，只是换成路径存在性：
`pathFinder.PathMightExistForLocomotorBlockedByImmovable(locomotor, from, to)`。

我们已经有等价物（`rwxWalkableTarget` 用 `GameViewUtils.b` 比对连通组 ID），
**它解决"工厂盖到水对面"，但解决不了"把自己基地唯一出口封死"** —— 因为封路时两端仍在同一区域。

#### ② 领地连通性标记（0 A.D. 的巧办法）

Petra 的领土位图带一个 **`TERRITORY_BLINKING_MASK = 0x40`**：

```js
let isConnected = (territoryMap.data[k] & PETRA.TERRITORY_BLINKING_MASK) == 0;
```

引擎会算领土连通性，**被切断的那块领土标记为 "blinking"（闪烁）**。
AI 读这个标记就知道"我刚盖的这栋把自家领地切断了"。
成本几乎为零——判定是引擎做的，AI 只读位图。

这个思路对我们的启发：**不需要 AI 自己跑洪水填充，可以让引擎层把"连通性变化"暴露出来**。
RW 的 `PathCostMap.g`（连通组 ID 矩阵）本来就会在建筑增减后重建，
我们只要在放置前**临时**把 footprint 标为阻挡、重算一次局部连通性即可，不必每次全场 BFS。

#### ③ 坐标模板 / 预定义槽位（SupCom 的做法，最省心）

`lua/basetemplates.lua` 根本不自由选址，而是用**坐标生成器**产出候选点序列：

| 生成器 | 序列形状 |
|---|---|
| `Style1CoordinateGeneration` | 网格，按 x 再按 z 排序，奇偶校验 `(even x, odd z)` |
| `Style2CoordinateGeneration` | 同上但奇偶相反 `(odd x, even z)` |
| `Style3CoordinateGeneration` | **从原点向外扩的同心方环**，每环按"下→上→右→左"走 |
| `Style4CoordinateGeneration` | 同心环，但每边顺序不同、奇偶相反 |

再配两份**按用途分组的建筑清单**：
`UnitList1`（经济/雷达/护盾/墙体/防御，27 项）、`UnitList2`（工厂/实验/炮兵/战略，32 项），
以及 `Adjacency2x2`（邻接用的 `{2,0},{-2,0},{0,2},{0,-2}` 四个偏移）。

模板实例化：`BaseTemplates = {Style1(UnitList1, 30, 0, 0), Style2(UnitList2, 30, 0, 0)}`，
另外还有 8 个**带偏移的副本** `MovedTemplates1..8`（`offset = ±50`）用于扩张基地，
`ExpansionBaseTemplates` 用 `Style3/Style4` 半径 10 的同心环。

为什么这能避免堵路：**建筑沿固定格点生长，且格点按同心环由内向外**，
所以既不会挤在通道口，也不会把出口排在建筑群正中间。取不到位置就换下一个模板/偏移。

#### ④ 洪水填充校验（最直接，但最贵）

放置前把 footprint 临时标为阻挡，从关键点（基地中心 / 资源点 / 地图出口）做一次洪水填充，
若关键点之间不再连通则拒绝。这是 SC2 那类"wall-off 但必须留口"的机器人常用做法
（临时的 `BuildingPlacer` + 保留地块 + 连通性检查）。

成本是 O(区域格数)，所以业界的通用做法是：**先过 ①②③，只有候选通过后才跑 ④ 做最后确认**，
并且给 BFS 一个节点上限，超限按"拒绝"处理（保守优先）。

### 2.7 四个项目共同的形状

| 机制 | OpenRA | Petra | 我们要不要抄 |
|---|---|---|---|
| 抢占链（硬规则优先于配额） | ✅ 5 条 | 部分 | **抄**：治"该造的不造" |
| 配额/份额制自我纠偏 | ✅ 建筑百分比、兵种份额 | 队列优先级 | **抄**：治"兵种失衡" |
| 资金账户制 | ✗（只有现金地板） | ✅ 核心 | **抄**：治"钱花光躺平" |
| 每 tick 只推进一个类别 | ✅ | ✗ | **抄**：治卡帧 |
| 决策间隔 ≥ 网络延迟 | ✅ 30 tick | 每回合 | **抄** |
| 失败计数 + 取消 + 求援 | ✅ 3 次 / 1500 tick | — | **抄**：替换"重试 3 次" |
| 危机分级暂停 | 部分 | ✅ 按工人数 | **抄**：低端机保命 |
| 影响图选址 | 环形打分 | ✅ 更完整 | 抄简化版 |
| 网格化空间记忆 + 迷雾洪泛推断 | ❌ | ❌ | **抄 SupCom**：我们完全没有地图记忆 |
| 选址：逐格打分图（贴谁/避谁） | 弱 | ✅ 强 | **抄 Petra**，改成环形局部扫描 |
| 选址：建造前先验连通性 | ✅ | 部分 | **抄 OpenRA**：治"选到水对面" |
| 声明式建造表（模组可写） | YAML | 部分 | 长期抄 SupCom（P4） |
| 领地连通性闪烁标记 | 无 | 引擎算好、AI 只读位图 | **抄思路**：让引擎暴露连通性变化 |
| 坐标模板/同心环格点 | 无 | `basetemplates.lua` | **抄**：取代随机撒点 |
| 数据驱动的 archetype/编成模板 | 部分（YAML） | 部分 | 抄 SupCom，但要能被模组覆盖 |
| 防御预备队 | ❌ 明确不留守 | ✅ garrison/defenseArmy | **抄 Petra**，不抄 OpenRA |
| LLM / MCTS 进决策环 | — | — | **不抄**：锁步 + 低端机 |

## 3. RW 的特殊约束

1. **模组单位任意**（`units/*/template.ini` 可定义任何东西）⇒ 不许按名字分类，
   只能从引擎字段推角色（`useAsBuilder` / `isHarvester` / `FactoryQueueInterface` /
   `canAttack` / `movementType` / `price` / `buildPriority`）。现有 `rwxIsBuilderCapable` 是雏形。
2. **锁步** ⇒ 只用引擎内确定性 RNG（`Utility.getDeterministicRandom*`），禁止 `java.util.Random`
   与线程时序。注意 OpenRA 的 `Shuffle(world.LocalRandom)` 是**本地随机**（单机无所谓），
   我们要用确定性版本。
3. **低端机** ⇒ 硬预算 + 缓存计划（同 MicroRTS `tick_budget_hint` 思路）。
4. **反编译源码** ⇒ 新代码低侵入、可整体关闭。

## 4. 新架构

```
AIController（保留为宿主）
└── rwxAiV2 : AiDirector              ← 新增，总调度
    ├── AiBlackboard                  ← 只读共享状态
    │    ├── MapModel      地形/连通组/资源点（地图加载后一次，增量更新）
    │    ├── OccupancyGrid 占领图（抄 SupCom 的 GridPresence：己方/敌方/争夺/未占 + 迷雾洪泛推断）
    │    ├── ThreatMap     兵力密度与 DPS 加权（格级，20 tick 重建）
    │    ├── ReconMemory   侦察记忆（每格 lastScouted / intelCoverage，抄 GridBrain）
    │    ├── EconomyModel  收入/支出/存量/在建价值
    │    └── UnitRoles     单位角色（引擎字段推导，按 UnitType 缓存）
    ├── FundingPool                    ← 抄 Petra：三本账户（经济/军事/科技）
    ├── EconomyManager   (每 30 tick)
    ├── ProductionManager(每 15 tick)  ← 抄 OpenRA：抢占链 + 份额巡检 + WaitTicks
    └── MilitaryManager  (每 10 tick；防守事件驱动逐 tick)
```

### 4.1 资金池（抄 Petra，治"钱花光躺平"）

三本虚拟账户 `economy` / `military` / `tech`，各有优先级权重。每 tick：

1. 收入按权重分配进账户，**队首已够钱的账户权重减半**；
2. 账户余额上限 = 队首成本 + 次项成本 60%（防囤积）；
3. 高优先级账户可从严格更低优先级账户拆借，每账户每回合只拆一次；
4. 账户付得起队首 → 开工扣款；`canStart` 改价后必须**复检一次 affordability**。

RW 映射：`economy` = 提取器/资源建筑，`military` = 工厂 + 兵，`tech` = 科技/超前建筑。

### 4.2 占领图与侦察记忆（抄 SupCom FAF）

RW 有战争迷雾，所以 AI 必须知道"哪片是我的、哪片被占了、哪片我还没看过"。
做法照 `GridPresence.lua`，但网格按 RW 的实际情况定（`tileCountX/16` 之类）：

1. 每格保存 `alliedCount` / `hostileCount` / `state{Unoccupied,Allied,Hostile,Contested}`；
2. 每 30 tick 全量重算：对每格统计半径内双方**建筑/战斗单位**；
3. 以非空状态为种子向 8 邻域**洪泛推断**（看不见的地方按邻近推），得到 `inferred`；
4. 邻居状态不一致的格强制标 `Contested`（边界自动成为争夺带）；
5. 不做时间衰减（SupCom 也不做），靠"全量重算 + 推断"保证新鲜度。

`ReconMemory` 只记两样：`lastScoutedTick` 和 `intelCoverage`，用来决定该往哪派侦察、
以及"这块地的敌方信息是不是过期了"。

这三张图合起来解决现有 AI 的两个硬伤：**选址靠随机撒点**、**完全不知道敌人在哪**。

### 4.3 生产（抄 OpenRA）

**建筑**：先跑抢占链（资源瓶颈 → 无工厂 → 防空缺口 → 库存满 → 产能扩张），
再跑配额巡检 `count*100 > share*total ⇒ skip`，欠配额候选**确定性打散**后取第一个。
计数必须**含在建**。节流 `WaitTicks`：有产出 25 tick、无产出 125 tick、随机 +0..10。

**兵种**：份额表 + `error = share - count*100/all`，`error<0` 优先，否则取最接近份额的。
按类别轮转，每 tick 只推进一个类别。

### 4.4 军事

OpenRA `SquadManagerBotModule.cs` 的实测事实（含它自己的缺口，别照抄）：

- 出击门槛 = `SquadSize(8) + LocalRandom.Next(SquadSizeRandomBonus(30))` → **8~37 个单位**，
  **不按地图尺寸缩放**（超大地图偏小、小地图偏大，这是它的已知缺口）。
  最小的 rush 门槛直接复用 `SquadSize = 8`。
- **没有"留守比例"参数**（不存在 `AttackForceTolerance`），凑够就把基地附近地面单位
  全部抽走，源码注释原文：`(don't bother leaving any behind for defense)`。
  ⇒ **这一条不抄**，我们照 Petra 留常驻防守队。
- 防御是**事件驱动**：`RespondToAttack` → 30 tick 冷却（防同一波进攻被反复响应）→
  `ProtectOwn` 组一支 `SquadType.Protection`，够不着攻击者的单位退回池子不丢失。
- 防空/海军各只有**一支** squad（`GetSquadOfType` 用 `FirstOrDefault`，源码自称 `HACK`）。

它的防卡死做法值得直接搬：

| 做法 | 代码 | 解决什么 |
|---|---|---|
| 每 tick 清无效单位 | `CleanSquads()` + `unitCannotBeOrdered` 谓词 | 僵尸 squad 堆积 |
| **延迟注销** | `UnregisterSquad` 只清成员，列表移除交给下次 `CleanSquads` | 遍历中修改集合 |
| **更新摊到多 tick** | `IntegerDivisionRoundingAwayFromZero(count, attackForceTicks)` 保证 `count>0` 时至少消费 1 个 | 单 tick 卡顿 + 队列饿死 |
| 随机初值去同步 | `rushTicks/assignRolesTicks/attackForceTicks = LocalRandom.Next(...)` | 多 AI 同 tick 齐冲 |
| 目标合法性过滤 | `IsPreferredEnemyUnit`：已死/残骸/无 TargetType/被隐藏 ⇒ 不选 | 追隐形目标导致永久 idle |
| 路径不可达过滤 | `FindEnemies` 内 `WithPathFrom` | 返回永远走不到的目标 |
| 基地中心回退 | `GetRandomBaseCenter()` 无建造厂时回退 `initialBaseCenter` | 非法坐标 |

我们这边对应：

- **防守**（逐 tick 事件驱动）：老家/采集线被袭 → 就近预备队回防，**预备队常驻不抽空**（抄 Petra）。
- **集结**：闲置战斗单位进小队，门槛按地图大小分档（OpenRA 的固定值在超大地图上会偏小，
  我们不要复刻这个缺陷）。
- **出击**：目标 = 威胁图最薄弱点 / 敌方资源建筑；撤退用连续评分（血比、DPS 比、友军强度），
  不用硬阈值。
- **反死锁**：小队门槛必须 ≤ 闲置单位上限，否则复现 `IdleBaseUnitsMaximum` 那条互相卡死。

### 4.5 时间与预算

所有阈值改**毫秒制**（`gameTimeMillis` 增量），不再用帧数累加。
每 tick 给 AI 一个微秒预算（`RWX_AI_BUDGET_US`，按设备分档）；
预算用完用**上一轮缓存计划**，而不是跳过决策。

### 4.6 难度档

只调四样：决策间隔、预算、编成侵略性、是否用骚扰/空军/海军。**不做资源作弊**。

### 4.7 选址模块（PlacementSolver）—— 三家合体

目标：**先过硬约束，再打分，只在锚点附近搜**。三类硬约束任一不过就直接换候选，不打分。

**① 硬约束（顺序判定，成本从低到高）**

1. `BaseBuilding.canBuildingBePlacedAt(type, x, y, team)` —— 引擎级合法（地形/重叠/资源池）；
2. **连通性**：在该格放一个探针，`GameViewUtils.b(x, y, movementType)` 必须等于建造者的组 ID
   —— 这一条直接消灭"工厂盖到水对面"（OpenRA 的做法）；
3. **不封路**：从基地中心向图外做一次洪水填充，若放上去之后出口被完全堵死则拒绝
   （我们现在的 AI 会把自己围死）；
4. 不在敌方密集区（沿用现有 `rwxBuildPlacementOk` 的 250px / 4 个敌方地面单位判据）。

**② 打分（抄 Petra 的符号权重，但底图不用领土图，用占领图）**

```
score = 45                                  // 己方占领区基线
score += 50  若邻接同类建筑（工厂群/防御群）   // 对应 Petra 的"房挨房 +40"
score -= 20  若紧贴资源投放点但自己不是资源建筑
score -= 25  若离最近己方建筑过远（> 12 格）
score -= 40  若在威胁图（ThreatMap）高值区
score += 30  资源建筑：到最近资源点的距离评分
score -= 100 若该格是建造者不可达组（兜底，正常已被硬约束 2 挡掉）
```

**③ 搜索方式：环形局部扩张，不是全图**

以"建造者 / 基地中心"为锚点，按切比雪夫环 `r = 1..R`（R 默认 24 格，`RWX_AI_PLACE_R` 可调）
逐环枚举格点；一圈内先按 8 邻域顺序（保证贴边），累计候选满分即停。
成本 O(R²) 而不是 Petra 的 O(整图) —— 这是低端机能跑的前提。

**④ 位置预留表（比 Petra 多做一步）**

`PlacementReservations`：已下单但未落地的工地占住其 footprint + 一圈边距。
避免我们的老问题"两个建造者挑到同一个点，第二个必然失败"。

**⑤ 失败冷却**

某建筑类型连续 3 次选不到位置 → 该类型 `RWX_AI_PLACE_COOLDOWN_MS`（默认 60000ms）内不再尝试，
并把这一事实写进日志（`RWX_AI_PLACE_NOROOM type=...`）。抄 Petra 的 `setUnbuildable(…, 90, "room")`。

**⑥ 邻接（可选，P4）**

RW 没有超指那种邻接加成，但"工厂集中放"有实际价值（防守好守、建造者少跑）。
先用打分的 `+50 邻接同类` 近似；等 P4 上声明式建造表时再引入 `AdjacencyCategory` 这种显式字段。

### 4.8 防堵路（AntiBlockPlanner）—— 四类解法在 RW 的落法

RW 的**建筑会挡路**，而现有 AI 是在 zone 半径里随机撒点，所以"把自己出口封死"是必然偶发。
下面按成本从低到高排，全部塞进 `PlacementSolver` 的硬约束链（见 4.7 的 ①）。

**第 0 层：先认路（一次性）**

地图加载后算一张 `clearance` 图：对陆地可通行格做 BFS，值 = 到最近阻挡格的距离（单位：格）。
`clearance <= 1` 的格就是"走廊"（窄道/路口）。成本 O(地图格数)，只在建图与建筑增减时更新。
这张图同时是后面三层的输入。

**第 1 层：走廊禁建（最便宜，挡住绝大部分）**

- 非防御建筑：footprint 与 `clearance <= 1` 的格相交 → 直接拒绝；
- 防御建筑：**允许**占用走廊，但只在朝向敌方的那一侧（对应 OpenRA 的 `PlaceDefenseTowardsEnemyChance`）。
  防御塔本来就该堵口，这是唯一的例外；
- 采集/资源建筑：`clearance <= 2` 也禁，避免把矿区和基地之间的通道挤窄。

**第 2 层：模板格点优先（抄 SupCom，顺手解决"摆得乱"）**

不再随机撒点，先用**同心环格点**当候选序列（`Style3/Style4` 的简化版：
以锚点为中心，环 `r = 2..R`，每环按 下→上→右→左 走），
环上第一个通过第 1 层 + 4.7 连通性硬约束的格即采用。
环由内向外 = 建筑从基地内部向外生长，天然不会挤在出口。
取不到再退回自由搜索（保留现有 `findBuildLocation` 做兜底）。

**第 3 层：局部洪水校验（最后一道，只对通过前两层的候选跑）**

```text
临时把 footprint 标为阻挡
以建造者为起点做有界 BFS（同连通组，节点上限 20000）
检查两个锚点仍可达：
  A. 基地中心（指挥中心所在格）
  B. 最近的"出口锚点"——基地领土边缘上 clearance 最大的那一格
任一不可达 → 拒绝这个候选（不是拒绝这座建筑，换下一个候选）
节点超上限 → 按拒绝处理（保守优先，宁可这回合不建）
```

关键点：**A 和 B 都要查**。只查 A→B 不够——建筑可能把 A 和 B 之间的路绕到极远，
所以额外加一条软判据：新路径长度 > 原路径 × 2.5 时也拒绝（阈值可配 `RWX_AI_PLACE_DETOUR`）。

**第 4 层：事后修正（兜底）**

若某栋已建成的建筑导致自方连通组缩小超过 X%，把它记进 `BlockingStructures` 黑名单，
后续选址避开同区域；防御建筑除外。

**与现有代码的关系**

- 4.7 的硬约束 ③「不封路」就是这里的第 3 层，实现时合并成一个函数
  `rwxPlacementKeepsConnectivity(footprint, builder)`；
- `clearance` 图可以复用 `PathCostMap.d`（阻挡矩阵）做输入，不必自己再扫地形；
- 走廊令牌桶（`RWX_AI_CORRIDOR_*`）与本模块无关，互不影响。

**验收**：原版 + 一张多路口地图，让 AI 打满 15 分钟，日志里
`RWX_AI_PLACE_BLOCKED` 计数应接近 0，且 `RWX_AI_PLACE_NOROOM` 不持续增长
（持续增长说明禁建过严，AI 建不出东西了）。

### 4.9 基地网格布局（BaseGridPlanner）—— 已实现

按"先算容量、再从边缘排、按区分、地形最后"的顺序重写选址。代码：
`core/src/main/java/io/github/rwx/ai/layout/BaseGridPlanner.java`（纯逻辑、零引擎依赖、自带 `selfTest()`）。

#### 四步流水线（对应用户的设计）

**第 1 步：网格划分 + 极限数量分析**

把基地范围切成 `RWX_AI_GRID_CELL`（默认 10）格见方的单元，
每单元生成行优先的"可建掩码"，然后**在动手建之前**算出该单元能放几个这种建筑：

```java
int cap = BaseGridPlanner.capacity(cell, footprintW, footprintH, spacing);
if (cap <= 0) continue;      // 放不下的格子直接跳过，不参与排序
```

`capacity` 就是货架式排布能排下的个数（含间距），不是"面积除以格数"的近似——
所以它天然包含"这格被地形啃掉一块之后还能放几个"。

**第 2 步：从格子边缘往里排（货架式）**

`shelfPositions()` 的规则：
- 行方向**交替**从单元上边、下边推进（贴边起步，两侧同时向内生长）；
- 同一行内左→右按 `footprintW + spacing` 步长摆，所以天然对齐成列；
- 行步长 `footprintH + spacing`；
- 锚点取建筑左上角。

实测（8×8 单元、2×2 建筑、1 格间距、容量 9）输出顺序：

```
0,0 → 3,0 → 6,0   (上边一行)
0,6 → 3,6 → 6,6   (下边一行)
0,3 → 3,3 → 6,3   (中间一行)
```

这就是"整齐摆放"：先贴两条边，最后才用中间。

**第 3 步：基地分区（每块地适合干什么）**

`scoreRole()` 给每个单元按用途打分，四个用途：
`ROLE_ECONOMY`（贴资源、可离中心远）、`ROLE_PRODUCTION`（靠中心、要腹地）、
`ROLE_DEFENSE`（贴敌方一侧）、`ROLE_TECH`（腹地中等距离）。

建筑用途**只从引擎字段推**，不看名字（模组单位同样适用）：

```java
if (unitType.p()) return ROLE_ECONOMY;      // 资源类
if (unitType.m()) return ROLE_PRODUCTION;   // useAsBuilder → 工厂
return ROLE_TECH;
```

**第 4 步：地形作为最后一道**

地形不参与"摆在哪"，只通过 `TileProbe` 把不可建格从掩码里剔掉
（`isInBounds` + `pathfindingEngine.isTileBlockedForMovement(LAND, x, y)`）。
所以"先布局、后地形"的顺序是成立的：布局决定形状，地形决定可用性。

#### 接到引擎的位置

`AIStrategyNode.findBuildLocation()` 开头（默认关）：

```java
if (RWX_GRID_PLAN && unitType != UnitTypeEnum.seaFactory) {
    PointF rwxGridPoint = rwxGridPlanBuildLocation(unitType);
    if (rwxGridPoint != null) return rwxGridPoint;
}
// 网格给不出落点 → 仍走原来的随机搜索（加法，不是替换）
```

落点最终仍要过 `BaseBuilding.canBuildingBePlacedAt` + **与基地同连通组**两道校验，
所以最坏情况只是"这回合不建"，不会盖出非法位置。

#### 开关

| 键（rwx-flags.txt） | 默认 | 说明 |
|---|---|---|
| `RWX_AI_GRID_PLAN` | **0（关）** | 打开网格布局；关掉立刻回旧逻辑 |
| `RWX_AI_GRID_CELL` | 10 | 单元边长（格），4~24 |
| `RWX_AI_GRID_TRIES` | 48 | 每座建筑最多校验几个候选 |

**为什么默认关**：它改变了建筑摆放的外观和节奏，需要你先打一局看是否顺眼、是否卡。
确认没问题再翻默认。

#### 还没接上的部分

- 4.8 的第 3 层（局部洪水校验"不封路"）和第 4 层（事后黑名单）**还没接**；
- 4.7 的位置预留表**还没接**（两个建造者仍可能挑到相邻的同一格）；
- 防御建筑"允许占走廊"的例外规则还没实现。

这三项都在 `PlacementSolver` 里，等布局本身验证通过后再叠上去。

## 5. 落地分期

| 期 | 内容 | 验收 |
|---|---|---|
| P0 | `RWX_AI_V2` 开关、`AiBlackboard` 骨架、`UnitRoles` 分类器 | 不影响旧 AI；原版 + ≥2 模组分类正确 |
| P1 | `FundingPool` + 建筑抢占链 + 配额巡检 + 失败退避 | 原版 1v1：能开局→扩资源→开二矿，不再"钱花光躺平" |
| P2 | 兵种份额制 + 类别轮转 | 坦克打光后生产自动偏向坦克 |
| P3 | 防守 → 集结 → 出击 + 反死锁 | 老家被袭会回防；不会一个个送 |
| P4a | **网格布局（已实现，`RWX_AI_GRID_PLAN` 默认关）** | 建筑成行成列、先算容量再选址 |
| P4b | 预留表 + 防堵路第 3/4 层 | 不堵路口/不围死自己；两个建造者不抢同一个点 |
| P5 | 难度档 + 调优 + 旧 AI 下线 | 四档手感区分明显 |

每期保留旧路径，`RWX_AI_V2=0` 一键回退。

## 6. 与现有修复的关系

- 第十四轮「建造令被拒 → 换落点重试 / 建造者旁边兜底」是 P1 之前的止血；
  P1 落地后按 OpenRA 的 `failCount → 取消 → 求援` 替换，语义更干净。
- 第十四轮走廊令牌桶（`RWX_AI_CORRIDOR_RATE_MS` / `CAP_MS`）继续有效，服务 P3 的大编队移动。
- `rwxIsOutsideMap`、Minimap 钳制等显示层修复与新 AI 无耦合。

## 7. 参考（均为原始源码）

- OpenRA `OpenRA.Mods.Common/Traits/BotModules/`
  `BaseBuilderBotModule.cs`、`BotModuleLogic/BaseBuilderQueueManager.cs`、
  `UnitBuilderBotModule.cs`、`SquadManagerBotModule.cs`、`HarvesterBotModule.cs`、
  `McvExpansionManagerBotModule.cs`
- Supreme Commander: FAF `FAForever/fa` → `lua/AI/`
  `Grid.lua`、`GridBrain.lua`、`GridPresence.lua`、`GridRecon.lua`、`GridDeposits.lua`、
  `AIBehaviors.lua`、`aiarchetype-managerloader.lua`、`PlatoonTemplates/`
- 0 A.D. `binaries/data/mods/public/simulation/ai/petra/`
  `queueManager.js`（资金账户）、`queueplanBuilding.js`（选址打分）、`headquarters.js`、
  `defenseManager.js`、`attackManager.js`
- Spring/Zero-K `Shard`（Lua，形状与上两者一致，未细读）
