# 模拟循环批处理改造（单位 LOD / 碰撞相位 / AI 周期错相）

## 0. 为什么改这三块

上一轮做流场共享池时，A/B 把「寻路不是瓶颈」这件事钉死了：800 单位、313 个同目标移动，
寻路只占 2.52ms 帧时的 0.28ms（11%）。真正的开销在 `objects`（单位 update）和
`collision`（碰撞分离）。

这一轮先把 `objects` 段打开，加了 8 个内部细分计时（`uBase/uMove/uTarget/uCollQ/uApply/
uPath/uState/uToward/uMigrate/uWatch`），2000 单位 headless 台架实测（2400 tick）：

| 分段 | 均值 | 峰值 | 占帧时 |
|---|---|---|---|
| TOTAL | 3.75~4.24 ms | 131.8 ms | 100% |
| objects | 2.36~2.41 | 69.8 | ~57% |
| collision | 0.51~0.79 | 61.2 | ~19% |
| commands | 0.33~0.46 | 76.6 | ~11% |
| teamAI | 0.11~0.19 | 45.4 | ~5% |
| aiZones | 0.07~0.09 | 15.0 | ~2% |

`objects` 内部（窗口末值）：

| 子段 | 均值 | 说明 |
|---|---|---|
| uMove | 1.37 | `updateMovementLogic` 总计 |
| ├ uState | **0.74** | `updateMovementStateFromCommand`（巡检/重寻路/状态） |
| │ ├ uToward | 0.22 | `applyMovementToward` |
| │ ├ uMigrate | 待测 | `rwxMigrateBlockedEndpoint`（RWX 自加） |
| │ └ uWatch | 待测 | `rwxRouteWatch`（RWX 自加） |
| ├ uPath | 0.16 | `updateMoveAttackMovePatrolCommand` |
| ├ uTarget | 0.11 | `updateAttackTargeting` |
| └ uCollQ | 0.00 | 空间索引目标搜索（几乎为 0） |
| uBase | 0.11 | `BaseUnit.update` |
| uApply | 0.07 | `applyPositionChange`（瓦片阻塞判定） |

结论：**单个单位的一次 update 里，最贵的是"指令状态机"，不是位移积分、不是目标搜索**。

## 1. 单位更新 LOD

`OrderableUnit.rwxLodStride()` 按「这一帧不做会不会出事」分三档，只看单位自身状态与 tick
（不看镜头、不看可见性），所以联机锁步下仍然确定：

| 档 | 条件 | 间隔 |
|---|---|---|
| 热 | 在动 / 碰撞活跃 / 有外力位移 / 有路径 / 有攻击目标 / 有指令 / 已死 / 传送中 | 每帧 |
| 温 | 掉血 / 在建 / 有护甲要衰减 | 每 2 帧 |
| 冷 | 满血静止、无指令、无目标 | 每 4 帧 |

跳过期间 `rwxLodAccum` 累加 delta，真正 update 时一次性补上，速度与计时器在平均意义上不变。
由冷转热时**丢弃**累积量：冷档单位速度恒为 0，累积的是「静止时长」，补进去会让它刚接到
命令时瞬移一小段。

相位用 `objectId * 0x9E3779B97F4A7C15` 散列，避免同批刷出的单位同帧爆发。

- 开关：`-Drwx.unitLod=0` 关闭；`-Drwx.unitLodMax=4` 调整冷档间隔（1..8）。
- 诊断：每 600 tick 打一行 `RWX_LOD tick= hot=/warm=/cold=`。

## 2. 碰撞重查相位

`updateAllUnitCollisions` 原本用**数组下标** `i3 % 50` 打散重查相位。但密集交火区里同批
刷出的单位下标连续，相位几乎重合 —— 「每 50ms 重查一次」在时间轴上退化成「每 50ms 全城
一起查」，单帧峰值被放大到 61ms。

改成 `objectId` 乘法散列（`rwxCollisionPhase`），与分配顺序无关。

另外静止单位的重查窗口从 250ms 拉到 400ms：静止单位自己不动，被推开是由**别人**主动调用
`resolveSoftCollisionWithUnit` 完成的，它自己不需要那么勤地查。

## 3. AI 周期错相

台架里 `teamAI` 均值 0.19ms、峰值 45.4ms，`aiLogic` 均值 0.09ms、峰值 42.2ms ——
典型的多路同时爆发：所有 AI 的 `attackTimerEasy`（每 80 帧）和 `resourceMultiplierEasy`
（每 25 帧）都从 0 起算，于是 8 个 AI 的 40ms 级重算撞在同一帧。

首次进入 `updateTeam` 时按 `teamColorId` 给这些计时器加偏移（`shift = teamId * 9`），
单个周期内各 AI 落在不同帧。均值不变、峰值摊平。偏移由队伍号决定，联机两端一致。

- 开关：`-Drwx.aiPhase=0` 关闭。

## 4. 实测

### 4.1 静止场景（2000 单位，1500 tick，两组都关 AI 相位，只差 LOD + 终点节流）

同一张图、同一 bench 参数，世界不分叉，可比：

| 指标 | 关 | 开 | 变化 |
|---|---|---|---|
| TOTAL 均值/峰值 | 2.27 / 28.2 ms | **1.33 / 9.8 ms** | **-41% / -65%** |
| uMove | 0.86 / 6.6 | 0.42 / 3.7 | -51% |
| uState | 0.46 / 5.3 | 0.18 / 0.9 | -61% |
| uMigrate | 0.06 / 5.0 | 0.03 / 0.2 | 峰值 -96% |
| uWatch | 0.07 / 1.5 | 0.03 / 0.6 | -57% |
| `RWX_LOD` | hot=914544 cold=0 | hot=437426 cold=476374 | 冷档覆盖 **52%** |

### 4.2 移动场景（2000 单位，`bench.move=300`）

LOD 收益有限（都在动，热档占 80%），但没有回归：

| 指标 | 关 | 开 |
|---|---|---|
| uMove | 1.49 / 14.9 | 1.51 / 34.4 |
| collision | 0.75 / 31.2 | **0.52 / 48.7** |
| uMigrate | 0.16 / 5.9 | 0.10 / 2.4 |

注意：LOD 会改变每帧的中间状态，两局的世界会**分叉**（战斗结果不同），所以移动场景只能看
量级，不能逐帧对比。碰撞均值稳定下降 30% 左右。

### 4.3 AI 周期错相

7 个 AI 的相位实测（`RWX_AI_PHASE`）：

```
team=1 shift=9  easy=9.0  zone=1.5
team=2 shift=18 easy=18.0 zone=3.0
...
team=7 shift=63 easy=63.0 zone=10.5
```

| 指标 | 错相前 | 错相后 |
|---|---|---|
| aiZones 峰值 | 56.8 ms | **9.5 ms** |
| teamAI 峰值 | 56.9 ms | **18.9 ms** |
| aiLogic 峰值 | 17.5 ms | 18.8 ms |

踩过的两个坑（都已修）：

1. `getTeamColorId()` 是**颜色编号**，7 个 AI 全部返回 3 —— 拿它当相位等于没错开。改用 `teamId`。
2. 偏移必须放在 `updateTeam` 的**所有 return 之前**，且用**赋值**而不是累加。早期 AI 会因
   `canBuild/enableScouting` 先 return，等真正进入管理阶段时计时器已经累积几十帧，
   累加后初值直接跨过阈值，全部立刻触发。

## 5. 怎么验

```bash
# A 组（旧行为）
java -Drwx.unitLod=0 -Drwx.endpointEvery=1 -Drwx.aiPhase=0 -Drwx.flowField=0 \
     -Dbench.target=2000 -Dbench.batch=50 -Dbench.interval=4 -Dbench.move=300 \
     -jar RWX-windows-x64-1.1.4.jar --render-backend=headless --map=<地图> --ticks=2400

# B 组（全开，默认）
java -Drwx.flowField=0 -Dbench.target=2000 ... （同上，去掉三个开关）
```

看三样东西：

1. `RWX_PROF` 行的 `objects` / `collision` / `teamAI` 的 **avg 与 max**；
2. `RWX_LOD` 行的 `hot/warm/cold` —— 冷档占比就是被降频的单位比例；
3. `BENCH tick` 行的 `meanMs/maxMs/over17` —— 玩家真正感受到的掉帧计数。

## 6. 没做的

- **渲染合批**：headless 台架测不到。GUI 里 2000 单位交火如果还是卡，下一步必须量
  `RD_UNITS`（slick 每精灵一次 draw call）。
- **寻路**：上一轮已证明不是瓶颈，流场共享池代码保留但默认关闭。
- **成本图增量**：`PathCostMap` 每 30 tick 全图 `new byte[]`，这轮没动（pathing 段只占 9%）。

## 7. 补充：寻路热路径的大对象复用（2026-12-15）

在排查「安东星两步式建造」时顺带发现的纯性能项，行为逐字节不变：

| 位置 | 原来 | 现在 |
|---|---|---|
| `RwxAStar.find` | 每次寻路 `new float[w*h]` ×2 + `int[w*h]` ×2 + `boolean[w*h]`，350×350 图 ≈ **2.1 MB/次** | `ThreadLocal` 复用缓冲 + dirty 列表，下次调用前只重置本次写过的格子 |
| `PathCostMap.b(OrderableUnit)` 增量刷新 | 每次 `new byte[w*h]` 再整表 `copyByteArray`，≈ **122 KB/次** | 就地重算单位周围那一小片（结果一致） |
| `PathCostMap` 全量重建 `j` 表 | 每次 `new byte[w*h]` | 复用已有数组 + `Arrays.fill` |

### 还没做的候选（按收益/风险排序）

1. `RwxPathSolver2.solve` 同样每次 `new int[w*h]` ×4 —— 但该求解器默认关闭
   （`-Drwx.pathing=2` 才启用），且本身在大图上比旧求解器慢，暂不动。
2. `GameLogic.update` 的 `pendingSnapshot = new ListOperationEntry[pendingCount]`：
   每 tick 都分配，常见 `pendingCount==0` 时也会 new 一个零长数组；可加 `if (pendingCount > 0)` 短路。
3. `PathSolver.e()` 每次返回 `new LinkedList` 路径对象（结果对象，难以避免）。
4. `CustomUnit` 的触发条件求值已经按 `RWX_TRIG_STRIDE` 分帧；若 2000 单位交火仍卡，
   下一步应量 GUI 渲染（`RD_UNITS` 每个精灵一次 draw call），headless 测不到。

## 8. 补充：全场单位查询合批 + 渲染合批/去分配（2026-12-15）

### 8.1 全场单位表遍历：同类查询同 tick 合批

- `FirstUnitReference.getSingleRaw`（模组逻辑 `globalSearchForFirstUnit(...)`）：
  原来每次调用 O(N) 扫 `BaseUnit.bE`。模组 `通用/Rank*.template` 里单位死亡等
  事件会 `sendMessageTo: globalSearchForFirstUnit(withTag='战场等级指示器')`，
  多单位同 tick 查询时是 O(N²)。现在以
  `(tag 对象, relation, 询问方队伍, incompleteBuildings)` 为键，同 tick 只扫一次，
  记录「前两个匹配单位」；返回第一个（若正好是询问者则返回第二个），与原逻辑
  「跳过 orderableUnit == baseUnit」逐条等价。缓存以 tick + `UnitList.modCount`
  判过期（增/删/替换都会 bump）。上限 32 条，满了不缓存。
- `GameLogic.update`：`pendingCount == 0` 短路，不再每 tick new 零长数组。

### 8.2 Slick 渲染：裁剪去重 + 变换栈池化

| 位置 | 原来 | 现在 |
|---|---|---|
| `SlickGraphicsEngine.applyClip` | 每次调用都 `Renderer.flush()`（冲掉 VAO 顶点批）+ `clearClip()/setClip()`（每次 glEnable/glDisable(GL_SCISSOR_TEST) + glScissor） | 缓存上次真正下发的裁剪区（矩形 / 是否为空 / Graphics 实例）；未变直接返回。每帧 `setGraphics` 与切换 Graphics 时强制失效重下发 |
| `SlickGraphicsEngine.i()/j()` | `transform.copy()`（data class）每次分配一个 TransformState；每单位绘制 2~4 次 | `transformPool` 复用 + `copyFrom()`，零分配 |

关键原因：`OrderableUnit.c` 每个单位 `k()/l()` 保存/恢复变换，`l()` 必调
`applyClip()` → 每单位一次 VAO flush + scissor 开关，合批完全失效。
去掉后，连续同贴图绘制可重新攒进 VAO 批次（同屏 5000 顶点一批）。

### 8.3 剩余候选（真机 GUI 渲染仍重时再查，headless 测不到）

1. 单位贴图逐个绑定：不同兵种贴图不同时 `glBindTexture` 仍会冲掉 VAO 批；
   根本解法是图集（atlas），但模组贴图是运行时加载的 PNG，改动面大。
2. `GameLogic.drawGame` 逐帧 `Collections.sort(renderList, ei)` + 多趟全表循环；
   要减只能做"增量排序/脏标"，风险高收益待量。
3. `EffectManager.drawEffect` 每层都遍历整张 effects 数组（固定容量），
   可改成按层活动索引；待真机 RWX_PROF_RENDER 数据验证。
4. 模组逻辑里其它含单位遍历的条件（`numberOfUnitsIn*` 已由 RwxRangeCountCache 缓存）。
