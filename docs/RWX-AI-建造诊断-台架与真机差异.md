# AI 建造诊断：headless 台架为什么不能当基准

## 1. 一句话结论

**不要用 `--render-backend=headless --team-layout=2sides` 的台架去判断
「某个 AI 队伍建造得多不多」。** 它的初始条件和真机对不上，
同一份代码在两边给出的建筑曲线可以完全相反。

## 2. 证据

同一张图（`[z;p10]Crossing Large (10p).tmx`），3 号队（MC 阵营，`MC基地B`）：

| tick | 真机 GUI（用户实测） | headless 台架 |
|---|---|---|
| 309 | buildings=**2**（含 `通用炮塔`） | buildings=**1** |
| 909 | buildings=**5** | buildings=1 |
| 1509 | buildings=5 | buildings=2 |
| 2109 | buildings=5 | buildings=2 |

真机在 tick=309 就多出一座 `通用炮塔`，说明**初始单位集不同**。
根因是 `--team-layout=2sides` 只决定队伍分边，不还原玩家在战斗室里
实际选定的初始部队/建筑配置；`--auto-start-battleroom` 也不放这些预设。

于是台架上 AI 从更穷的状态起步，整条建造节奏被推迟，
拿它做 A/B 得到的"优化/退化"结论全部失真。

## 3. 我在这上面踩过的坑（按代价排序）

1. **把「修复后变差」当成修复方向错误**，反复回退又重改，来回四轮。
   实际是台架噪声。
2. **拿一个来历不明的旧 jar 当基线**。部署目录里的 jar 不一定是当前 HEAD 构建的，
   对比前必须确认 `md5sum` 与刚构建产物一致，否则等于在比两份不同代码。
3. **用 `grep "RWX_LOAD_PHASE cycle=1" | tail -1` 切"本局"**。
   这个文件是跨启动追加的，一次启动里会有多次 `cycle=1`（菜单背景、重载模组、进图），
   切出来的段落里可能还混着上一局。
   正确的切法是找**最后一次开局信号**：`RWX_AI_FACTION team=N tick=2`，
   它在整份日志里每局只出现一次。
4. **把"日志没有"当成"行为没有"**。
   `RWX_AI_BUILD_SRC` 有硬上限 `rwxBuildSrcLogs < 40`（每个 zone 实例），
   `RWX_AI_BUILD_FAILED` 上限 40，`RWX_AI_BUILD_STAGE` 上限 60。
   超过上限后什么都不打，看起来就像"AI 停止建造了"。

## 4. 日志切分与阅读的正确姿势

```bash
# 1) 找到本局起点：team=N tick=2 的开局选择，每局只出现一次
grep -an "RWX_AI_FACTION team=3 tick=2" logs/rwx-full.log | tail -1

# 2) 从那一行切到文件末尾
sed -n '<行号>,$p' logs/rwx-full.log > /tmp/thisgame.log

# 3) 确认本局最大 tick，避免把"日志还没写到"当成"AI 没动作"
grep -aoE "tick=[0-9]+" /tmp/thisgame.log | cut -d= -f2 | sort -n | tail -1
```

日志编码是 **UTF-8**（引擎的 `rwx.log` 才是 GBK），不要盲目 `iconv`，
否则中文会变成 `閫夋嫨涓撶簿` 这种双重编码乱码。

## 5. 判断「某队不建造」该看哪几行

按这个顺序排除，能定位到具体环节：

| 埋点 | 说明 | 判读 |
|---|---|---|
| `RWX_AI_FACTION team=N tick=2/10` | 开局两段选择 | 只有 tick=2 没有 tick=10 → 卡在第二段选择器 |
| `RWX_TEAM_DIAG ... builderScan{...}` | 建造者链路 | `passed=0` 才是没有建造者；`passed=1` 说明建造者没问题，别在这里找 |
| `RWX_TEAM_DIAG ... peakScore=` | zone 分数区间峰值 | 恒为 0 才叫"卡在门槛"；单看 `bestScore` 会被锯齿波混叠骗 |
| `RWX_AI_BUILD_SRC ... pick=` | 本轮挑了哪栋楼 | 只有前 40 条，之后静默 |
| `RWX_AI_BUILD_STAGE ... stage=` | 失败阶段 | `action-unavailable`=买不起/动作不可用；`no-location*`=放不下 |
| `RWX_AI_BUILD_FAILED ...` | 兜底落点也失败 | 配 `team=/zone=/tick=` 才能定位时间点 |

## 6. 已知仍未解决

3 号队在真机上的确定事实（本局 tick 309~2109）：

- 开局正常：`tick=2` 选阵营、`tick=10` 变 `MC基地B`
- 建造者全程可用且空闲：`builderScan{capable=1 inZone=1 buildAction=1 idle=1 passed=1}`
- zone 分数正常推进：`peakScore` 49 → 60 → 50 → 50
- **但 tick=909 之后 1200 tick 建筑数恒为 5，且 `unitCount` 全程为 0**

即：不是没有建造者、不是 zone 卡门槛，而是**建造入口没有被触发**，
同时**一个兵都没生产**。下一步要在 `AiEconomy.rwxCanStart` 与
`updateZone` 的 `tryBuildFromStrategy` 之间加一条"为什么这轮什么都没做"的诊断，
而不是继续在 `getBestBuildingToBuild` 里找原因。
