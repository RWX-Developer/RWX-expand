# 业界巨量单位 RTS 优化方案调研

> 调研时间：2026-12-18
> 目的：为 RWX「10000 单位低负荷共存」方案补充业界参照，核对我们的 P0-P4 路线与优先级。

## 一、业界主流手法（六大类）

### 1. 模拟架构：数据导向 + 多线程任务系统
- **Oxide Games / Nitrous 引擎（《奇点灰烬》《Star Swarm》）**：为支撑数千单位与大陆级地图从零重写引擎；把工作拆成细粒度任务由任务系统调度到多核（含超线程局部性调度：共享缓存数据的任务放到同一物理核的兄弟逻辑核）；渲染走原生 64 位 + DX12 多线程命令列表；官方演示《Star Swarm》同屏渲染 10000+ 单位。Oxide 的 AI 采用**分层方法**（不逐单位独立决策，让部队协作发挥各单位相对优势）。
  - 来源：Intel 技术文章（线程在《奇点灰烬》中为何重要）、Oxide Games 百科、Steam《Star Swarm Stress Test》。
- **Unity DOTS（ECS + Jobs + Burst）**：实体数据按组件连续存储（SoA）提升缓存命中；系统与数据分离、Jobs 自动多线程。代表作《Cataclismo》用 DOTS 做目标选择与群体逻辑、Jobs 写流场、GPU Instancing + 烘焙动画渲染上千敌人。
  - 来源：Unity DOTS 介绍、《Cataclismo》技术分享。
- **天美 GDC 分享（千人同屏 SLG）**：逻辑与显示分离、资源异步加载；对部分 System **逻辑降频与错帧**（移动逻辑降到 12 帧、MoveJob/AnimatorJob 错帧执行），让单帧耗时平滑并降低功耗；合批信息生成多线程化。
  - 来源：网易《天美GDC分享SLG新技术：千人同屏实时战斗是怎么做出来的？》。
- **Paradox Clausewitz（《钢铁雄心 IV》）**：动态 LOD 按镜头远近切换（地面单位远距 2D 精灵、近距简化 3D）；舰队按战斗节点分组减少逐单位计算；空战用优化粒子系统代替逐机渲染。
  - 来源：Foro3D《Clausewitz引擎：钢铁雄心四中的大规模优化》。

### 2. 模拟降频 / 逻辑 LOD / 错帧
- 业界共识：**不是所有单位每帧都需要全量模拟**。
  - 远处/不可见/无指令单位降频更新（模拟 LOD）。
  - 逻辑 tick 与渲染帧解耦：如 LEGION 引擎以 **15Hz 确定性锁步**跑模拟（每 tick 约 66ms 挂钟预算分给寻路/移动/避让/战斗）。
  - 移动逻辑、动画、AI 等重系统分帧错峰（天美：12 帧降频 + 错帧）。
- 对应 RWX：`OrderableUnit.rwxLodStride()`（hot/warm/cold 1/2/4，`RWX_UNIT_LOD_MAX` 可到 8）已是这个思路；缺的是更深的休眠档与事件唤醒（见第三节）。

### 3. 寻路与移动：流场 + 分层分簇缓存 + 避让分离
- **流场（Flow Field）**：经典出处 Elijah Emerson（Gas Powered Games，《最高指挥官 2》）《Crowd Pathfinding and Steering Using Flow Field Tiles》（Game AI Pro）：为目标点做一次全图 BFS/Dijkstra 得到每格方向，单位每 tick 只查一次格子；千单位同目标的开销与单单位相同。被《行星的毁灭》、openage 等沿用。
  - 来源：dx.doi.org/10.1201/b16725-29；CSDN 流场综述；知乎流场详解。
- **按簇缓存流场（10 万单位级）**：整图场随“订单数”增长会爆炸；把地图切成 32×32 单元格的簇，建粗粒度图（节点=相邻簇的开口/传送门，边=簇内传送门连通），缓存键从「目的地」变成 **(cluster, portal)**：
  - 单场仅 1024 格；LRU 容量 4000 场 × 1 字节/格 ≈ 4MB；命中率高到集成开销不再需要 profile；
  - **失效**：每簇维护版本号，簇内可行走性变化才递增；流场记录构建时版本号，过期下次查询重建；相邻簇不受影响（除非传送门开合，修补粗图）。
  - **确定性**（锁步必需）：整数代价、Dijkstra 前沿固定顺序、平局按单元格索引打破、缓存淘汰由模拟步计数驱动（不能用墙钟时间）。
  - **避让与寻路分离**：不要把“拥挤”写进代价场（否则每个 tick 全场失效）；拥挤是局部避让问题。移动目标只在切换簇时重算局部小场，最后几格交给避让/转向。
  - 来源：Desarius Consulting《10万单位流场：按簇缓存而非按单位缓存》（2026-09）。
- **AOI / 兴趣域休眠（SLG 大地图）**：按格订阅、活跃度计数器，连续多帧无玩家订阅的格子整体休眠，不参与实时演算；只有玩家可见/可交互范围全量模拟。
  - 来源：idctop《策略SLG大地图实时演算怎样压服务器CPU》。

### 4. 渲染：实例化 / 剔除 / LOD / 批处理
- **GPU Instancing + 共享顶点缓冲 + 图集/参数化材质**：NCSOFT《Project G》（UE5，1 万活跃实体）每个单位共享精简顶点缓冲，图集纹理 + 参数化材质避免增加 draw call；动态 LOD + 视锥裁剪 + 层次遮挡剔除。
  - 来源：Foro3D《Project G: La revolución técnica de miles de unidades en UE5》。
- **烘焙动画 / 简化表现**：Cataclismo（DOTS）用 GPU Instancing + 烘焙动画；HoI4 远距用 2D 精灵、舰队分组、粒子替代逐机。
- **对象空间渲染（OSR）**：Nitrous 不用延迟渲染，按对象空间渲染，支持超多单位与光源（《奇点灰烬》）。
- **批处理与文本合批**：我们在安卓端已做的 GL 命令录制/回放、文本合批、颜色 uniform 预分配属同类；缺屏幕裁剪与单位表现 LOD。

### 5. AI 与触发器：分层、预算、事件驱动
- **分层 AI**：Oxide 明确用分层方法管理大规模军队（战略层调度 + 战术层执行），而非逐单位独立 AI。
- **事件驱动替代轮询**：不要每帧轮询所有对象状态（如“敌人进入范围”“资源耗尽”），改为事件队列 + 订阅者响应，只有变化时才计算。
  - 来源：thdlrt 游戏开发笔记《性能优化》；天美 GDC（逻辑降频）。
- 对应 RWX：`RWX_AI_PHASE` 相位错峰、`RWX_AI_TRYB_BUDGET_MS` 出兵预算、布局缓存 per-team 版本、`RWX_LOCK_N` 跳过高成本扫描都已是预算/错峰/缓存思路；缺口在触发器与 AI 决策的事件化。

### 6. 确定性 / 网络
- 锁步 RTS 的流场/模拟必须跨机器逐位一致：整数/定点运算、固定迭代顺序、确定性平局规则、缓存淘汰由模拟步驱动（见上）。
- 对 RWX：多人/回放依赖确定性，任何引入多线程或浮点并行的优化都必须先证明分区后结果与单线程逐位一致。

## 二、对照 RWX 现状矩阵

| 业界手法 | RWX 现状 | 结论 |
|---|---|---|
| 单位模拟降频（simulation LOD） | 已有 `rwxLodStride()` 1/2/4（可配到 8），相位分桶对齐 | 已有；缺深度休眠档 + 事件唤醒 |
| 空间分割 | 已有 `UnitSpatialIndex`（32×32 网格） | 已有；本次已把 `rwxNavalTerritoryScan` 也改走索引 |
| 流场寻路 | 引擎已有 `FlowField` + `FlowFieldPathPositionProvider`（原版） | 部分：无簇/传送门 LRU 缓存、无版本失效、无移动目标局部场 |
| 避让与寻路分离 | 原版路径 + 碰撞队列分离（uCollQ/uApply 分段） | 基本已有；需避免把拥挤写进代价 |
| AI 相位错峰 / 预算 | 已有 `RWX_AI_PHASE`、`RWX_AI_TRYB_BUDGET_MS`、`RWX_LOCK_N` | 已有；AI 决策事件化/分层仍可做 |
| 触发器/逻辑事件化 | 触发器逐帧求值（长局 600 tick 窗口 cb 访问约 67 万次） | 缺口：事件驱动唤醒/静态触发器缓存 |
| 渲染屏幕裁剪 / 单位视觉 LOD | 安卓端有 GL 录制回放 + 文本合批；无屏幕裁剪/精灵 LOD/阴影腿脚降级 | 缺口（P0 已列） |
| GPU Instancing / 共享顶点缓冲 | 安卓 GL 管线未用 instancing（兼容性受限） | 可做图集合批 + 顶点缓冲复用替代 |
| 数据导向 / 对象池 | Java 对象模型，无池化/SoA | 缺口（P2 已列） |
| 多线程模拟 | 逻辑单线程（锁步） | 保守：只对可交换的纯任务并行，需确定性证明 |
| 逻辑 tick 与渲染帧解耦 | 逻辑/渲染已分离（headless 可脱离渲染跑） | 频率解耦（15-30Hz）未做，需评估手感/确定性 |
| AOI 兴趣域休眠 | 无（休眠仅按 LOD 档） | 可并入深度休眠档：远离玩家视野/无战斗的单位更深休眠 |

## 三、对 10000 单位目标的落地建议（结合已有 P0-P4）

1. **P0（最高性价比，直接对应业界共识）**
   - 深度休眠档：`stride` 16–32 + 事件唤醒（受击/接敌/收到命令/出生首帧必醒），把“不活跃且不可见”的单位从每 4 帧降到每 16–32 帧。
   - 渲染屏幕裁剪 + 单位视觉 LOD（屏幕尺寸小于阈值时跳过阴影/腿脚/特效层）。
   - 触发器事件化：静态/低频触发器（战场等级、昼夜）改为状态变化才重算；动态触发器订阅事件而非逐帧轮询。
2. **P1**
   - 复用现有 `FlowField`，为大规模同目标移动加 **簇+传送门 LRU 流场缓存**（32×32 簇、每簇版本号失效、整数代价+固定平局规则、淘汰由 tick 驱动）；移动目标只做局部小场。参考 10 万单位文章的缓存键设计。
   - 对象池 / 热点字段数组化（SoA）降低 GC 停顿与缓存缺失；单位、路径、临时 List 先池化。
3. **P2（谨慎）**
   - 多线程：先并行渲染/特效/AI 等非锁步关键路径；逻辑模拟的多线程必须按确定性分区并做逐位一致性验证。
   - 渲染：按图集/材质合批 + 顶点缓冲复用（安卓 GLES 上替代 instancing）。
   - 逻辑 tick 频率与渲染帧解耦（行业常见 15–30Hz 模拟 + 插值渲染），需评估操作手感与回放兼容。

## 四、参考链接
- Desarius Consulting《10万单位流场：按簇缓存而非按单位缓存》 https://desarius.consulting/zh-Hans/insights/flow-fields-100k-units/
- Elijah Emerson《Crowd Pathfinding and Steering Using Flow Field Tiles》(Game AI Pro) https://dx.doi.org/10.1201/b16725-29
- 网易《天美GDC分享SLG新技术：千人同屏实时战斗是怎么做出来的？》 https://www.163.com/dy/article/I0M7NB1305268BP2.html
- Intel《为什么线程在〈奇点灰烬〉中至关重要》（阿里云话题译文） https://topic.alibabacloud.com/tc/a/python-basic-syntax_1_29_30331306.html
- Oxide Games / Nitrous 百科 https://baike.baidu.com/item/Oxide%20Games/67420194
- Star Swarm Stress Test https://store.steampowered.com/app/267130/Star_Swarm_Stress_Test/
- Foro3D《Project G: La revolución técnica de miles de unidades en UE5》 https://foro3d.com/ch-cn/2026/mayo/project-g-la-revolucion-tecnica-de-miles-de-unidades-en-ue5.html
- Foro3D《Clausewitz引擎：钢铁雄心四中的大规模优化》 https://foro3d.com/ch-cn/2026/mayo/clausewitz-engine-optimizacion-masiva-en-hearts-of-iron-iv.html
- 次世代模型库《学习Unity引擎下的RTS游戏如何同时在屏幕上展示数千个实体》 https://www.nextmodel.cn/knowledges/image-text/9176/
- idctop《策略SLG大地图实时演算怎样压服务器CPU》 https://idctop.com/article/628630.html
- thdlrt《性能优化》游戏开发笔记 https://thdlrt.github.io/CsNotes/%E5%85%B6%E4%BB%96%E5%86%85%E5%AE%B9/%E6%B8%B8%E6%88%8F%E5%BC%80%E5%8F%91%26%E5%9B%BE%E5%BD%A2%E5%AD%A6/%E6%B8%B8%E6%88%8F%E5%BC%80%E5%8F%91/%E6%80%A7%E8%83%BD%E4%BC%98%E5%8C%96
