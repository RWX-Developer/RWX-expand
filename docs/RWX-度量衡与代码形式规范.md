# RWX 度量衡与代码形式规范

本规范适用于本仓库**所有反编译代码（`com.corrodinggames.*`）与新增代码（`io.github.rwx.*`）**。
目标是让「看名字就知道单位、看入口就知道开关怎么调、看目录就知道代码属于哪一层」，
不再出现同一类量多套口径、同一种开关多种读法、新旧代码风格割裂的情况。

硬规则（违反会出事故的）见 `docs/环境契约.md`；本文件只补充「度量衡」与「代码形式」。

---

## 1. 语言与目录边界

| 层 | 语言 | 位置 | 说明 |
| --- | --- | --- | --- |
| 反编译引擎 | Java | `core/src/main/java/com/corrodinggames/**` | 只做 L1 重构（改名/提常量/加 `rwx*` 旁路）；控制流改写必须台架 A/B |
| 核心新增逻辑（AI/寻路/探针/公共层） | Java | `core/src/main/java/io/github/rwx/**` | 新类一律放这里；AI 生产代码 100% Java |
| 应用/UI/会话/渲染/网络/模组 | Kotlin | `core/src/main/kotlin/io/github/rwx/**` | Compose/协程/平台交互层 |
| 桌面/安卓平台层 | Kotlin 为主，Java 兼容门面 | `desktop/src/main/**`、`android/src/main/**` | 启动参数可读系统属性/环境变量，游戏内开关仍走 `RwxFlags` |
| 测试 | Kotlin | `desktop/src/test/kotlin/io/github/rwx/**` | 纯函数优先单测 |

**形式约定**

1. **反编译文件内增量**：字段/方法/局部变量一律 `rwx` 小驼峰前缀（如 `rwxLodStride`、`rwxBuildRefusedTotal`），
   不覆盖、不改名原有混淆标识符；注释用 `// RWX：`（全角冒号）。
2. **新增类**：放 `io.github.rwx.*`，用正常语义命名；引擎侧公共设施用 `Rwx` 前缀
   （`RwxUnits` / `RwxFlags` / `RwxPerf` / `RwxProbe` / `RwxFullProbe` / `RwxRouteTuning` / `RwxFlowFieldPool`），
   领域模型按子包命名（`ai.*` / `pathing.*` / `probe.*` / `ui.*`）。
3. **类级 Javadoc**：新增类必须有中文 Javadoc，第一行写清 `RWX：...` 的用途；
   历史兼容门面（`LegacyAssetBridge`、`*UiBridge`、`*Callbacks` 等）允许只保留单行说明。
4. **换行与缩进**：源码（`.java` / `.kt`）统一 **CRLF**、4 空格缩进、UTF-8；文档（`.md`）可用 LF。
5. **不写混淆命名**：新增代码禁止 `a/b/c/f/z` 这类短名；从反编译代码拷贝逻辑时顺手改成语义名。
6. **Java/Kotlin 互调**：Kotlin 调 Java 静态方法不要用命名参数（编译不过，老坑）。

---

## 2. 度量衡（单位口径）

### 2.1 时间

| 场景 | 规范单位 | 说明 |
| --- | --- | --- |
| 调度 / 超时 / 冷却 / 计时判断 | **毫秒** | 游戏时钟 `GameEngine.gameTimeMillis`，每 tick +16.67ms；配置项优先用毫秒（键名带 `_MS`） |
| 模拟步进 / 分桶相位 / 节流 | **tick** | 1 秒 = 60 tick；1 tick = `1000/60` ms（`RwxUnits.MS_PER_TICK`）；键名带 `_TICKS` |
| 秒 | 仅配置/日志展示边界 | 用 `RwxUnits.secondsToMs` 换算，不进入核心计算 |
| 纳秒 | 仅性能剖析内部 | 字段/局部变量必须带 `*Ns` 后缀；展示前经 `RwxUnits.nsToMs` / `RwxUnits.formatMs` 转毫秒 |

禁止：用自增分/帧数当时间（掉帧会漂移）；在业务代码里手写 `/ 1000000.0`、`* 1_000_000L`、
`16.67f` 这类换算魔数——统一走 `RwxUnits`。

### 2.2 距离

| 场景 | 规范单位 | 说明 |
| --- | --- | --- |
| AI / 决策 / 布局 / 寻路判据 | **格（tile）** | 字段/常量带 `*Tiles` 或 `_TILES` 后缀 |
| 引擎 API 边界（坐标、碰撞、绘制） | 像素（px） | 格边长取 `TileMap.tileWorldSizeX/Y`（默认 20，可被地图覆盖到 60） |

换算一律用 `RwxUnits.pxToTiles` / `tilesToPx` / `distanceTiles` / `withinTiles`，
禁止硬编码 20px 格宽或把像素阈值直接写进 AI 判据。

### 2.3 权重 / 概率

| 口径 | 规范单位 | 说明 |
| --- | --- | --- |
| 计算口径 | **0..1 的 `double` 系数** | 字段带 `*Factor` / `*01` 后缀 |
| 配置 / 日志口径 | 整数百分比 0..100 | 字段/键名带 `*Pct` / `_PCT` 后缀 |

进入计算前用 `RwxUnits.pct(percent)` 转系数，出口用 `RwxUnits.toPct(factor)` 转百分比；
禁止把「倍数」「百分比」「罚分」直接混加（参见 `UpgradeDecisionNode` 踩坑记录）。

### 2.4 资源

统一走 `com.corrodinggames.rts.game.ai.AiEconomy` 的加权造价模型与 `Resource`，
不在业务类里重复实现资源换算或写死 credits 阈值。

### 2.5 命名后缀速查

| 后缀 | 单位/含义 |
| --- | --- |
| `*Ms` / `_MS` | 毫秒 |
| `*Ticks` / `_TICKS` | tick |
| `*Ns` / `_NS` | 纳秒（仅性能计数） |
| `*Tiles` / `_TILES` | 格 |
| `*Px` / `_PX` | 像素 |
| `*Pct` / `_PCT` | 百分比 0..100 |
| `*Factor` / `*01` | 0..1 系数 |
| `*Delta` | 与引擎 `update(deltaSpeed)` 同口径的帧间隔（秒），如 `rwxLodAccumDelta` |
| `*Count` / `*Tries` / `*Limit` / `*Budget` | 计数/次数上限（无单位） |

---

## 3. 公共度量衡层：`io.github.rwx.RwxUnits`

所有换算都是**纯函数**，不读游戏上下文，可直接单测（见 `desktop/src/test/kotlin/io/github/rwx/ui/RwxUnitsTest.kt`）：

- 时间：`MS_PER_SECOND`、`TICKS_PER_SECOND`、`MS_PER_TICK`、`NS_PER_MS`、`NS_PER_SECOND`、
  `elapsed`、`ticksToMs`、`msToTicks`、`secondsToMs`、`nsToMs`、`nsToMsLong`、`msToNs`、`formatMs`
- 距离：`DEFAULT_TILE_PX`、`pxToTiles`、`tilesToPx`、`distanceTiles`、`withinTiles`
- 权重：`pct`、`toPct`、`clamp01`、`scale`、`scaleByPct`、`lerp`

`io.github.rwx.ai.AiMeasure` 保留为兼容门面（全部委托给 `RwxUnits`），新代码直接使用 `RwxUnits`。

---

## 4. 开关形式：`RwxFlags` 是唯一入口

所有 `RWX_*` 运行期开关必须经 `io.github.rwx.probe.RwxFlags` 读取，
禁止在业务代码里直接调用 `System.getProperty` / `System.getenv`（非开关的系统属性、启动路径除外）。

**统一来源与优先级（高 → 低）**

1. 系统属性：`-Drwx.xxx=...`（PC 临时覆盖，最具体）
2. 环境变量：`RWX_XXX`（PC 启动脚本 / 台架）
3. `rwx-flags.txt`：游戏数据根目录下 `RWX_XXX=VALUE`（安卓唯一入口，PC 也可用）
4. 调用方给的默认值

**键名约定**：flags 文件键与环境变量同名（全大写下划线 `RWX_XXX`）；系统属性为小驼峰 `rwx.xxx`；
没有对应系统属性时传 `null`。

**API 选择**

| 需求 | 调用 |
| --- | --- |
| 布尔开关（默认关） | `RwxFlags.isOn("RWX_X", "rwx.x")` |
| 布尔开关（带默认值） | `RwxFlags.isOnDefault("RWX_X", "rwx.x", true)` |
| 整数（带夹紧） | `RwxFlags.getInt("RWX_X", "rwx.x", fallback, min, max)` |
| 长整数 / 浮点 | `RwxFlags.getLong(...)` / `RwxFlags.getFloat(...)` |
| 字符串（带默认） | `RwxFlags.getString("RWX_X", "rwx.x", default)` |
| 只判断是否显式设置 | `RwxFlags.resolve("RWX_X", "RWX_X", "rwx.x", null) != null` |

**特例**：`CoreFileSystem` 的 `rwx.externalStorage` 与桌面/安卓启动器的路径参数（`rwx.assetsDir`、
`launch.dir`、`rwx.slick.nativesDir` 等）属于数据根就绪前的引导配置，允许保留直接读取，
但键名仍遵循同一约定。

---

## 5. 日志与诊断形式

- 诊断行统一前缀 `RWX_<TAG>`，后面跟 `key=value` 空格分隔，单行输出；
  例如 `RWX_PROF tick=600 objects=120 ...`、`RWX_INDICATOR exists=true ...`。
- 高频/逐事件日志必须有限流或条数上限，默认不输出；只有显式开启才打印
  （逐事件调试行走 `RwxPerf.out`，需 `RWX_PROF=1` / `RWX_PROF_VERBOSE=1` / `RWX_FULL_PROBE=1`）。
- 剖析窗口行（`RWX_PROF` / `RWX_PROF_RENDER` / `RWX_SPIKE`）跟随 `RwxPerf.ON`（默认开，`RWX_PROF=0` 关）。
- 时间数字在日志里统一标 `ms`（纳秒先经 `RwxUnits.nsToMs` / `formatMs` 转换）。

---

## 6. 自检命令

```bash
# 1) 业务代码里不应再有直接开关读取（应只剩 RwxFlags 与引导/系统属性）
grep -rn "System\.getenv\|System\.getProperty" --include=*.java --include=*.kt \
  core/src/main/java core/src/main/kotlin desktop/src/main android/src/main \
  | grep -v "RwxFlags.java\|os\.name\|os\.arch\|os\.version\|java\.version\|user\.home\|user\.dir\|user\.language\|user\.country\|launch\.dir\|APPDATA\|XDG_DATA_HOME\|java\.io\.tmpdir\|java\.class\.path\|java\.home\|sun\.java2d\|rwx\.assetsDir\|rwx\.externalStorage\|CoreFileSystem\|LocaleResolver\|setProperty\|RWX_WINDOW_TITLE"

# 2) 业务代码里不应再手写 ns/ms 换算魔数（性能剖析内部除外）
grep -rn "1000000\.0\|1_000_000L\|1000000L" --include=*.java --include=*.kt \
  core/src/main/java/io/github/rwx core/src/main/java/com/corrodinggames/rts/game/ai

# 3) 反编译增量命名与注释标记
grep -rn "RWX:" --include=*.java --include=*.kt core/src/main desktop/src/main android/src/main

# 4) 源码换行符必须是 CRLF（0 个 LF-only 文件）
python -c "
import os
bad=[]
for root in ['core/src/main','desktop/src/main','android/src/main','core/src/test','desktop/src/test']:
    for dp,_,fs in os.walk(root):
        for f in fs:
            if f.endswith(('.java','.kt')):
                b=open(os.path.join(dp,f),'rb').read()
                if b.count(b'\r\n') != b.count(b'\n'): bad.append(os.path.join(dp,f))
print(bad)"
```

---

## 7. 本次收口记录（2026-12-15）

- 新增 `io.github.rwx.RwxUnits` 作为全仓度量衡层；`AiMeasure` 改为委托门面；补 `RwxUnitsTest`。
- `RwxFlags` 统一优先级为 `-D → 环境变量 → rwx-flags.txt → 默认`，补 `getString` / `getInt` / `getLong` / `getFloat` / 布尔重载。
- 迁移散落在核心/桌面层的手写开关读取（`RwxRouteTuning`、`RwxFlowFieldPool`、`RwxRangeCountCache`、`AiExperience`、
  `RwxPerf`、`RwxFullProbe`、`RwxProbe`、`GameLogic`、`OrderableUnit`、`Command`、`PathEngine`、`PathSolver`、
  `RwxAStar`、`AIController`、`BaseZone`、`CustomUnit`、`CustomUnitConfigParser`、`Path`、`ModManager`、
  `LogicBoolean`、`Utility`、`RwxFactoryKind` 及桌面/核心 Kotlin 开关）到 `RwxFlags`。
- `RwxPerf` 纳秒累加字段统一 `*Ns` 后缀（`accNs` / `maxNs` / `frameAccNs` / `raccNs` / `rmaxNs` 等），
  ns/ms 换算改走 `RwxUnits`；`RwxFullProbe`、`RwxFactoryKind`、`Command` 同步收口。
- 单位后缀补齐：`RwxFlowFieldPool.QUANT_TILES`、`BUILD_BUDGET_PER_TICK`；
  `RwxRouteTuning.MIGRATE_MAX_RADIUS_TILES`；`OrderableUnit.rwxLodAccumDelta`。
- 注释标记 `// RWX:` 统一为 `// RWX：`；全部源码换行符统一为 CRLF。
