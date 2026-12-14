# 寻路：流场共享池（-Drwx.flowField=1）

状态：代码已落地，**默认关闭**，等实测。写于 2026-12-13。

## 1. 为什么引擎自带流场却一直关着

引擎里流场是齐的：`DynamicUnitPath` + `FlowField` + `FlowFieldPathPositionProvider`，
`OrderableUnit.L` 一开就走这条路。但 `OrderableUnit.java:342` 是硬编码 `L = false`。

原因在 `PathEngine.java:29`：

```java
public static DynamicUnitPath e;   // 全局只有一个场
```

再加上 `PathSolver.b()` 对 `DynamicUnitPath` 的处理是「每个请求跑一次 `f()` → `g()`」，
而 `g()` 是**全图 Dijkstra**（350×350 图 = 12.25 万格）。

所以开 `L` 的真实含义是：**2000 个单位各跑一次全图 Dijkstra**。
按单次 2~5 ms 算，一次移动命令要 4~10 秒。这就是它被关掉的原因，不是代码没写完。

## 2. 改了什么

### 2.1 新增 `io.github.rwx.pathing.RwxFlowFieldPool`

按「目标格」缓存流场，同目标的单位共享一次搜索结果。

- **key 量化**：目标格按 `rwx.flowQuant`（默认 8 格）量化成簇。
  框选移动时每个单位目标格都不同（队形展开），精确 key 命中率为 0，必须量化。
  场的终点取簇内**第一个请求者的真实目标格**，后续共享者的方向偏差不超过一个簇。
- **LRU 淘汰**：池容量 `rwx.flowMax`（默认 8）。350×350 的场约 245 KB/个，8 个约 2 MB。
- **TTL**：`rwx.flowTtl`（默认 240 tick）未被使用即淘汰。
- **建场预算**：`rwx.flowBuilds`（默认 1 场/tick）。
  一次移动命令会瞬间涌入上千请求，全部同步建场必然爆帧；超预算的请求回退 A*。

### 2.2 `PathSolver.b()` 三路分发

```
DynamicUnitPath 请求
  ├─ 池命中          → 直接用共享场，零计算
  ├─ 未命中且有额度  → f() 建场，结果进池
  └─ 额度耗尽        → e() 走 A*，rwxUseFlow=false
```

第三路必须存在。若回退 A* 却仍返回 `FlowFieldPathPositionProvider`，
单位会去查一个空场拿到 null，把 A* 结果整个丢掉——表现是「下了命令原地不动」。
`DynamicUnitPath.rwxUseFlow` 就是为这条回退路径准备的。

### 2.3 短距离不走流场

`OrderableUnit.createPathToTarget` 里按起终点距离判断，`rwx.flowMinTiles`（默认 20 格）以内仍用 A*。
流场是 O(格数) 的固定成本，两格距离也建全图 Dijkstra 是纯亏。

### 2.4 开关

`OrderableUnit.L` 的初值改成 `RwxFlowFieldPool.ENABLED`，
所以 `-Drwx.flowField=1` 一个开关同时控制「走不走流场」和「池开不开」。
默认 `0`，行为与改动前逐 tick 一致。

| 系统属性 | 缺省 | 含义 |
| --- | --- | --- |
| `rwx.flowField` | 0 | 1 = 启用流场共享 |
| `rwx.flowQuant` | 8 | 目标格量化粒度（格） |
| `rwx.flowMax` | 8 | 池容量 |
| `rwx.flowTtl` | 240 | 未使用多少 tick 后淘汰 |
| `rwx.flowBuilds` | 1 | 单 tick 最多新建几个场 |
| `rwx.flowMinTiles` | 20 | 短于此距离仍用 A* |

## 3. 实测：这个方向在本作里不成立（2026-12-13）

台架：`bench.target=800`（其中 323 个可命令）+ `bench.move=300`（每 300 tick 全队移动到同一个随机点），
2400 tick，`bench.pace=false`，headless，同一张 Beach landing。

| 指标 | 基线 `flowField=0` | 流场 `flowField=1` |
| --- | --- | --- |
| 平均帧耗时 | 1.67 → 1.88 ms | **3.33 → 2.34 ms** |
| 峰值帧耗时 | 18.9 / 60.9 ms | **400.8 / 367.1 ms** |
| 流场池 | — | hit=42 miss=898 **命中率 4%** |
| 建场 / 淘汰 | — | built=45 evicted=37（池容量 8 撑不住） |
| 求解器调用 | g=0 e=20 | g=21 e=21 |

结论三条，都很硬：

1. **命中率只有 4%**。313 个单位虽然指向同一个世界坐标，但 `FormationGroup` 会给每个单位分配
   不同的队形槽位，`endTileX/Y` 各不相同。量化 8 格之后仍然散成几十个簇，8 个池位根本不够，
   于是 45 次建场、37 次淘汰，缓存等于没有。
2. **建场成本压不住**。一次全图 Dijkstra 在这张图上是几十毫秒级，`maxMs` 直接飙到 400 ms。
   预算是「每 tick 建 2 个」，但 2400 tick 里建了 45 个，等于每 53 tick 就有一次全图搜索撞进渲染帧。
3. **原版其实已经有路径共享**。`OrderableUnit.requestPathToTarget` 里有一段
   `FormationGroup.commandTargets` 复用：同目标 10 像素内的单位直接共享同一条 `Path` 对象。
   所以「2000 单位 = 2000 条 A*」这个前提本来就是错的——实测 313 个单位只产生 20 次求解。

**因此 `rwx.flowField` 保持默认 0。** 代码留着做实验，但不要开。

## 4. 真正的瓶颈（同一局 `RWX_PROF` 分段，800 单位）

```
TOTAL=2.52/133.8ms
objects   =1.20/71.2ms   ← 单位 update，均值占 48%，峰值 71 ms
collision =0.40/81.2ms   ← 碰撞分离，峰值 81 ms
teamAI    =0.19/35.8ms
aiZones   =0.11/35.8ms
cMods     =0.22/32.9ms   ← 台架模组自身开销
pathing   =0.28/10.9ms   ← 寻路只占 11%，峰值 10.9 ms
spatial   =0.06/5.3ms
```

`RWX_SPIKE` 的归因也一致：`worst=objects 71.2`、`worst=collision 81.2`。

**寻路不是 2000 单位卡顿的主因。** 真正该动的是：

1. `objects`（单位 update）：`GameLogic.update` 里是无条件全量 for，没有 LOD。
   现成开关 `-Drwx.unitStride=N` 可以隔帧更新，但要处理联机确定性。
2. `collision`：`OrderableUnit.updateAllUnitCollisions` 两趟 O(n)，已有 tick 节流，
   但 800 单位峰值 81 ms 说明节流窗口在密集交火时仍然不够。
3. `teamAI / aiZones / aiStrat`：AI 每帧全量扫描，峰值 35 ms，是第二梯队。

另外 `RWX_UNREACHABLE` 在 2400 tick 里出现 2195 次——大量单位在反复判定目标不可达。
这不贵（pathing 只 0.28 ms），但说明地图/落点判定有问题，值得单独查。

## 5. 怎么验

### 5.1 先看命中率

```
java -Drwx.flowField=1 -jar RWX-windows-x64-1.1.4.jar
```

每 600 tick 打一行：

```
RWX_FLOW flow hit=1832 miss=168 rate=91% built=12 evicted=0 size=6 q=8
```

- **rate < 50%**：说明 `flowQuant=8` 太细，目标簇太多。往上调 12 / 16。
- **built 持续增长、evicted 也在涨**：池太小，加 `flowMax`。
- **rate 高但没变快**：瓶颈不在寻路，去查渲染（`SlickGraphicsEngine` 每精灵一次 draw call）。

### 5.2 再看帧

同一局、同一波移动，A/B 两次：

```
-Drwx.flowField=0   基线
-Drwx.flowField=1   流场
```

对比项：移动命令下达后 1 秒内的帧时间峰值、`RWX_PERF` 里 pathing 段。

### 5.3 观感检查（重点）

量化必然带来偏差，要专门看这三件事：

1. **单位会不会停在离目标几格的地方不动**。会 → 说明场终点离真实目标太远，
   需要把 `flowQuant` 调小，或给 `FlowFieldPathPositionProvider` 加「接近真实目标时返回 null」。
2. **部队会不会挤成一坨**。共享场把所有人指向同一个格，队形会退化。
   这是共享场的固有代价，靠碰撞分离兜底；如果观感不可接受，就得做「目标区域内多源场」
   （Dijkstra 时把区域内所有格以代价 0 入队），而不是单目标场。
3. **回放/联机一致性**。流场结果与 A* 不同，会让重演轨迹变化。
   开 `flowField=1` 的对局不要与旧版本混用回放。

## 6. 没做的

- **多源目标场**：目前是单目标场。真要做到「部队铺满一片区域而不是挤一点」，
  得改 `PathSolver.g()` 的 Dijkstra 初始化，把目标区域所有格以代价 0 入队。
  这是下一步，但会动求解器核心，风险高于本次。
- **分层寻路（HPA\*）**：12 万格全图 Dijkstra 本身就偏贵。真正的解法是切 8×8 簇，
  在簇图上搜，细层只补局部。本次没动。
- **跨 tick 分摊建场**：现在是「本 tick 建不完就回退 A*」。
  更平滑的做法是把一次 Dijkstra 拆到多帧，但要把求解器改成可中断的协程式状态机，工程量大。

## 7. 一句话总结

原本的判断是「让 2000 个单位不要各算一遍」。实测推翻了两件事：
一是原版在 `FormationGroup` 层已经共享过路径，313 个单位只产生 20 次求解；
二是寻路只占 2.52 ms 里的 0.28 ms，**根本不是卡顿主因**。
真正吃掉帧的是 `objects`（1.20 ms / 峰 71 ms）和 `collision`（0.40 ms / 峰 81 ms）。
下一次要动的是那里，不是这里。
