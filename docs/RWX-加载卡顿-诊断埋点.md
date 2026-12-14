# RWX 加载卡顿：诊断埋点与首轮数据

## 1. 为什么原来的统计看不见

引擎里其实早就有 `PerformanceProfiler.a("loadAllUnits took:", ...)` 和
`CustomUnitConfigParser.logTimingStats()`，但两者都走 `GameEngine.log()`。
当前 release 构建里这个通道被静音（实测 `logs/rwx.log` 只有 21 行），
所以这套统计**从来没人真正看见过**。

本次改动把它们改走 `RwxFullProbe.out()`，直接落 `logs/rwx-full.log`，不需要开关。

## 2. 埋点清单

### `RWX_LOAD_PHASE`（core，默认输出）

来自 `CustomUnitConfigParser.logTimingStats()`，一行打全 14 个 `LoadPhase`：

```
imageLoad, imageLoadOrGet, soundLoad, soundLoadOrGet, iniParse, unitParse,
iniOpen, iniClose, iniSetup, actionParse,
unitParsePartA/B/C/D
```

**口径警告**：`LoadPhase.o` 是所有线程累加的 CPU 时间，并行解析时会达到墙钟的 N 倍，
**不能直接当耗时读**。因此本次同时加了两个字段：

- `cycle=N` — 第几轮统计（1=引擎初始化，2=模组重载/进图）
- `wall=XXXms` — 自上次输出以来的真实墙钟

`sum / wall` 就是有效并行度。玩家等待时间看 `wall`，瓶颈占比看各 phase 的相对值。

### `RWX_AI_FACTORY_CACHE`（core，默认输出）

`RwxFactoryKind.precacheFactoryTypes()` 加了 `cost=XXXms`。
这个预热在 `rebuildUnitTypeListsAsync()` 里，每次模组表重建都跑一遍，
遍历 328 个建筑类型并递归展开转化链。

### `RWX_LOAD_STAGE` / `RWX_LOAD_TOTAL`（desktop，默认开启）

`SlickGameSession.handleLoadingStatus()` 在引擎每次 `loadLevel("...")` 时记时间差：

```
RWX_LOAD_STAGE begin text=Loading map data
RWX_LOAD_STAGE dt=1234ms text=Loading unit data
...
RWX_LOAD_TOTAL total=4400ms lines=7 map=xxx.tmx
```

只打 `dt >= 20ms` 的阶段，且一轮最多 300 行，避免 `Loading units - N`
这种每文件一行的状态把日志淹掉。
关掉：`-Drwx.loadTrace=0`。

## 3. 首轮实测（headless，200 tick）

进程总墙钟 **44.6 秒**：

```
cycle=1 wall=3044ms  sum=46849ms  （并行度 ≈15.4x）
  imageLoadOrGet=9298ms  unitParsePartC=11182ms  unitParsePartD=11198ms
  unitParsePartB=7730ms  unitParsePartA=4835ms   actionParse=1382ms

cycle=2 wall=31248ms sum=832455ms （并行度 ≈26.7x）
  unitParsePartD=197757ms  unitParsePartC=197460ms
  imageLoadOrGet=174696ms  actionParse=121350ms
  unitParsePartA=59216ms   unitParsePartB=71559ms
```

**最反常的是 `actionParse`：第二轮是第一轮的 88 倍**（1382ms → 121350ms 累加）。
`unitParsePartC` 涨 17.7 倍。这说明第二轮不是简单的缓存命中，
而是在做明显更多的解析工作。

`RWX_AI_FACTORY_CACHE cost=502ms / 248ms` —— 预热本身只占几百毫秒，**不是瓶颈**。

## 4. 重要 caveat：headless 路径 ≠ GUI 路径

用户 GUI 日志（`logs/rwx.log`）的时间线是：

```
10:50:58.838  Starting RWX
10:51:04.625  JVM mod registered          ← 5.8s
10:51:53.644  JVM mod activated           ← 49s（模组单位实例化）
10:53:05.483  Adopting started battle room
10:53:09.898  Embedded Slick map ready    ← 4.4s（进图）
```

与 headless 的"初始化 3s / 进图 31s"**正好相反**。
两条启动路径触发 `ModManager.loadAndApply()` 的时机不同，
headless 的数字不能直接套到 GUI 上。

**所以下一步必须由 GUI 实测**：用现在这个 jar 开一局，然后看
`logs/rwx-full.log` 里的 `RWX_LOAD_PHASE` / `RWX_LOAD_STAGE` / `RWX_LOAD_TOTAL`，
才知道 GUI 那 49 秒和 4.4 秒分别花在哪个 phase。

## 5. GUI 实测结果（2026-12-14 12:29，已推翻上面的假设）

用户用 GUI 跑了一局，拿到完整数据。**结论：进游戏根本不卡，卡的是启动到菜单。**

```
RWX_LOAD_TOTAL total=41182ms lines=300 map=maps/menu_background/menu2.tmx
RWX_LOAD_TOTAL total=1472ms  lines=2   map=maps/skirmish/[z;p10]Crossing Large (10p).tmx
```

- 菜单背景（启动到主菜单）：**41.2 秒**
- 真正进战斗地图：**1.47 秒**

所以用户感觉的"进游戏卡顿"= 启动那 41 秒，不是点进地图那一刻。

### cycle=1 与 cycle=2 不是"加载两遍"

之前看到两轮 `RWX_LOAD_PHASE` 曾怀疑重复解析，实际是**按模组切换分段输出**：
`CustomUnitConfigParser:1286` 在 `lastModUsedForInit != modByShortName` 时调
`logAndResetTimingStats()`。证据是 unit 编号连续：

```
cycle=1 wall=3259~4302ms  → Loading units - 1..131  (core units)
cycle=2 wall=24197~29010ms → Loading units - 132..723 (MCvs.mn:战争黎明-v1.12)
```

### 真正的大头

cycle=2（战争黎明模组，592 个单位）wall **24~29 秒**，线程累加：

```
unitParsePartD=140962~188377ms
unitParsePartC=140367~188092ms
imageLoadOrGet=115116~165171ms
actionParse=89804~115650ms   ← 第一轮只有 1077~1266ms（83~107 倍）
unitParsePartA/B=37564~67759ms
```

`actionParse` 第一轮 1.1 秒、第二轮 90~116 秒，是**唯一随单位数量超线性增长**的阶段。
看 `CustomUnitConfigParser:2397`：

```java
if (iniFile.hasKeyStartingWith("core", "action_")) {
    for (int i6 = 0; i6 <= 50; i6++) {
        parseCustomActionDef(..., "core", "action_" + i6 + "_", ...);
    }
}
```

每个单位**无条件循环 51 次** `parseCustomActionDef`，不管这个 action_ 前缀是否存在。
战争黎明 592 个单位 × 51 次 = 3 万次空解析，这就是 90 秒的来源。

core units 阶段（cycle=1）只有 1.1 秒，因为它们多数没有 `action_` 键；
模组单位大量带 `core action_N_`，于是命中即全跑 51 次。

### 修复方向

把 51 次盲试改成"枚举实际存在的 action_ 前缀"：
`IniFile` 已有 `getSectionsStartingWith()` / `hasKeyStartingWith()`，
可以在循环前收集 0..50 中真正存在的编号，只解析这些。
语义完全不变（不存在的索引本来就是空操作），预期 cycle=2 的 `actionParse` 从
90~116 秒降到个位数，启动从 41 秒降到 15 秒以内。

`RWX_AI_FACTORY_CACHE cost=209~997ms` —— 预热仍不是瓶颈，排除。

### 已修复（2026-12-14）

`CustomUnitConfigParser` 的 51 次盲循环改成「一次遍历 core 段键名 → 解析出真实出现的
`action_N_` 索引 → 只跑这些索引」。IGNORE 值的键仍算存在，语义与原来的
`hasKeyStartingWith` 完全一致。

**踩坑**：中间试过「51 次 `hasKeyStartingWith` 逐个判断」，结果更慢
（cycle2 wall 24s → 45s）——因为那个方法每次都全量扫 keySet，51 次扫描比
51 次空解析还贵。必须用 `getSectionsMap().get("core")` 一次拿全量键再解析索引。

**headless A/B**（同地图同参数，取多次稳定值）：

| 指标 | 优化前 | 优化后 | 降幅 |
|---|---|---|---|
| 进程总墙钟 | 44.6s | 35s | −21% |
| cycle=2 wall | 24.2~31.2s | 13.9s | −44~55% |
| actionParse（累加） | 89.8~121.4s | 48.2s | −46~60% |

0 异常。GUI 侧预期：启动从 41 秒降到 20 秒以内（图片加载 `imageLoadOrGet`
那部分还在，属于必要开销）。**待用户 GUI 实测确认**。

## 6. 怎么测

1. 用整合包里的 `launch.bat` 正常开游戏（jar 已替换）
2. 进一局地图，等画面稳定
3. 打开 `logs/rwx-full.log`，筛选：
   ```
   grep "RWX_LOAD" logs/rwx-full.log
   ```
4. 把 `RWX_LOAD_TOTAL` 和它前面几行 `RWX_LOAD_STAGE dt=...` 发回来

诊断默认开启，不需要任何 `-D` 参数。

## 6. 改了哪些文件

- `core/.../units/custom/CustomUnitConfigParser.java` — logTimingStats 改走探针 + wall/cycle
- `core/.../ai/RwxFactoryKind.java` — 预热行加 cost
- `desktop/.../slick/SlickGameSession.kt` — 加载阶段时间戳与总账
