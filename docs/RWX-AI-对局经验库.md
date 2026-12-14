# RWX AI 对局经验库（离线累积）

## 1. 为什么不是"在线学习"

RWX 是锁步（lockstep）RTS：所有客户端每个 tick 必须算出完全相同的状态哈希。
在线学习会让 AI 的决策依赖"本局已经发生过什么"，掉帧、重连、观战接入、
甚至 GC 暂停都可能让某个客户端跳过一次采样，哈希立刻分叉。

所以选择**离线累积**：

| 阶段 | 做什么 | 是否碰游戏状态 |
|---|---|---|
| 开局前 | 从磁盘读历史记录，算一张统计表 | 否 |
| 对局中 | 只读这张表，给建造权重乘一个系数 | 否 |
| 结束后 | 写一行账本到磁盘 | 否 |

对局中没有任何写入，不存在"本局学习"这回事，天然确定。

## 2. 数据长什么样

文本文件、一行一局、追加写。**按模组组合分文件存放**，因为不同模组的
兵种名、阵营名、经济节奏完全不同，混在一个库里检索出来的"胜率最高的阵营"
会指向当前这局根本不存在的东西。

| 当前启用的模组 | 文件路径 |
|---|---|
| 无模组（vanilla） | `<storageRoot>/ai-experience.log` |
| 有模组 | `<storageRoot>/ai-experience/<modkey>.log` |

`<modkey>` 的构造方式：

1. 取所有**启用中**的模组（跳过 `disabled` / `isBuiltIn` / `isCoreMod`），
   每个取 `shortName`，为空则退回 `dirName`；
2. 名字排序后拼成一个字符串（排序保证同一组模组不因加载顺序产生不同键）；
3. 键 = `安全化后的名字串` + `-` + `Integer.toHexString(名字串.hashCode())`。

例：`MCvsMNv1.1pre-3.36.3_bench_ramp-731f48c8`

**刻意不用模组 uuid 作为键**：uuid 随模组文件内容变化，玩家更新一次模组
（哪怕只改一个数值）就会换 uuid，整库经验直接失联。用名字 + 名字串哈希，
更新内容仍能续用同一个库；只有增删模组才会换库——这符合直觉：
换了模组组合本来就是另一个游戏。

行格式（不分模组，字段一致）：

```
v=1|map=[p2]Beach landing (2p) [by hxyy].tmx|diff=normal|outcome=win|ticks=24000|faction=选择专精迷你|atk=3200|peak=320|built=280|lost=180|spent=45000|units=lightGunship:120,helicopter:40
```

刻意不用 JSON：AI 生产代码是 Java，core 模块没有 org.json 依赖，
为十几个字段引入序列化库不划算。扁平 key=value 的坏处是不能表达嵌套，
好处是坏行直接跳过、加字段向后兼容、人能直接打开看。

每个文件容量上限 400 条，超了重写成最近的 400 条。上限是**按文件**算的，
所以模组再多也不会让单个文件无限膨胀。

## 3. 三条链路

### 采集（结束写）

`AiExperienceRecorder` 只记账不改状态：

- `resetForNewGame()` — `GameLogic.loadLevel(boolean,boolean,GameMode)` 开头
- `noteFaction()` — `AIController.rwxIssueStartingChoice()` 成功时
- `noteFirstAttack()` — `UnitGroup.updateAttackAI()` 首次下发 attack/attackMove 时
- `sampleTick()` — 主循环每 60 tick 采一次本方单位数取峰值
- `onGameEnd()` — `GameUI.startGameEndSequence()` / `endGameSequence()`

**样本队伍固定为 teamId=1**（第一个 AI）。阵营、进攻时机、单位统计都取它，
口径必须一致，否则检索出来的"阵营"和"战绩"不是同一个对象。

### 检索（开局读）

`AiExperienceAdvice.from(records, MIN_SAMPLE=4)`：

- 只读**当前模组组合**对应的那个文件（跨模组不串味）
- 按 (地图文件名, 难度) 精确过滤
- 样本 < 4 直接返回 EMPTY，避免"一局定终身"
- 阵营：胜率优先、样本数次级排序，且必须显著高于整体胜率才推荐
- 兵种：`胜局出现率 - 败局出现率 ≥ 0.10` 才入选，按差值降序，最多 8 个
- 进攻时机：只统计胜局里有进攻记录的局，取平均
- 置信度：`min(1, 样本数/12)`

这不是神经网络，是一张**可解释的关联表**：每条建议都能追到具体几局。
出问题删掉文件就回到原始 AI。

### 应用（对局中只读）

唯一入口是 `AiEconomy.rwxPriorityMultiplier()`：

```java
mult *= (float) advice.unitWeight(type.getUnitTypeDescriptionShort());
```

`unitWeight` 给排第一的兵种 +30%，往后每项 -4%（下限 +6%），
再乘置信度。最终乘数仍会被原来的 `[0.02, 2.5]` 区间夹住，
所以最坏情况也只是"略微偏好某兵种"，不会让 AI 只造一种单位。

`AiExperience.adviceFor()` 内部按 (模组键, 地图, 难度) 缓存，对局中重复调用只是一次 HashMap 查找。
`AiExperienceStore` 实例也按模组键缓存，切换模组不必重启进程。

## 4. 开关

| 参数 | 默认 | 作用 |
|---|---|---|
| `-Drwx.aiLearn=0` | 1 | 整体关闭（读、写、加权全停） |

诊断行走 `RwxFullProbe.out()`，落在 `logs/rwx-full.log`：

- `RWX_AI_LEARN_ADVICE` — 开局检索结果（`mod=` 模组键、样本数、胜率、阵营、兵种、进攻时机）
- `RWX_AI_LEARN_RECORD` — 结束时写入结果（含 `mod=`）

`mod=` 字段是排查"为什么这局没吃到经验"的第一现场：
如果它显示 `mod=vanilla` 而你以为在玩模组，说明模组没被识别为启用状态。

## 5. 已知局限

1. **样本冷启动**：前 4 局完全不生效。这是刻意的，宁可没建议也不要噪声。
2. **只采样 1 号 AI**：多 AI 对局里其他队伍的经验没进库。好处是口径干净，
   坏处是样本积累慢。后续可以改成"每个 AI 队伍各写一条，用 teamId 区分"。
3. **进攻时机目前只在 UnitGroup 主目标攻击时记录**：防御反击、骚扰不算。
4. **`creditsSpent` 暂为 0**：StatisticsData 里没有可靠的花费累计字段，
   目前记录格式预留了这个 key，但采集端没填。
5. **跨图不泛化**：每张图独立检索。这样最安全，但样本更稀疏。
   后续可以加一层"同难度跨图"的兜底。
6. **换模组组合 = 换库**：加一个无关的小模组也会生成新的 modkey，旧库不参与检索。
   这是分模组存放的必然代价。缓解办法是把模组当"牌组"用：常用组合固定下来，
   不要频繁加减。真要合并，可以直接把旧 `.log` 的内容追加到新文件里——
   行格式与模组无关，合并是安全的。

## 6. 测试

`desktop/src/test/kotlin/io/github/rwx/ui/AiExperienceTest.kt`，10 个用例：

- 记录行序列化往返（所有字段）
- 未知字段忽略 / 版本不符拒绝
- 地图路径归一化
- 存储追加与重载
- 不可用记录拒绝入库
- 样本数门槛
- 胜局兵种排序与权重
- 阵营推荐门槛
- 进攻时机只统计胜局
- 置信度随样本增长并饱和

命令：
```
./gradlew :desktop:test --tests "io.github.rwx.ui.AiExperienceTest"
```
