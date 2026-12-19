本文件记录本次接手期间对本项目的全部改动，供后续主开发模型审查。

> **基线声明（2026-12-17）**：本文件下文的全部开发均基于接手前 `main` / `origin/main` 所在的最后一个提交 **`b920907`**（完整哈希 `b9209078f0cff4b1401c0e8b8be359762c69b10d`，提交信息 `docs(readme): add cache-busting version param to online demo link`）。接手时工作区唯一未跟踪文件即本记录；除本记录外无任何改动。如果想要抛弃本基线之后的全部开发，直接回到 `b920907` 这一个提交即可（如 `git reset --hard b920907`；该命令不会删除本记录等未跟踪文件）。

## [001] 接手基线只读核对与建立开发记录 — 2026-12-17

- 动机/来源：用户要求接管本项目，并按规范建立本记录文件；首轮仅做只读核对。
- 涉及文件：`DS开发记录.md`（新建）；无其他文件改动。
- 改动内容：新建本记录文件；按顺序只读 `project-docs/HANDOFF.md`、`DECISIONS_AND_BOUNDARIES.md`、`BUG_TRACKER.md`、`OPEN_QUESTIONS.md`、`ARCHITECTURE.md`、`DESIGN_SYSTEM.md` 六份必读文档；未修改任何源码、构建脚本或项目文档。
- 发现的问题：交接基线写 `main` 与 `origin/main` 同步在 `e69b69a`；实际 `git status --short --branch` 仅显示 `## main`（工作区干净），`git rev-parse HEAD origin/main` 均为 `b9209078f0cff4b1401c0e8b8be359762c69b10d`（在 `e69b69a` 之上多一条 `docs(readme): add cache-busting version param to online demo link`）。文档内版本基线仍为 v3.1.5 / versionCode 44。
- 验证：只读核对与 `git status` / `git log --oneline -5` / `git rev-parse`；无代码改动，未跑单测。
- 遗留/存疑：无项目改动；记录文件本身为未跟踪状态。

## [002] 开发记录文件更名为 TAKEOVER_LOG.md 并确认文档同步规则 — 2026-12-17

- 动机/来源：用户最新指令指定后续开发记录文件名为 `TAKEOVER_LOG.md`，并要求后续有实际实现变化时按需同步 `project-docs/`。
- 涉及文件：`DS开发记录.md`（重命名移除）→ `TAKEOVER_LOG.md`（同名保留原内容并追加本条）；无其他文件改动。
- 改动内容：将 [001] 创建的 `DS开发记录.md` 直接重命名为 `TAKEOVER_LOG.md`，原 [001] 正文保持不变；记录后续规则：每完成一处改动及时追加条目、项目文档仅在实现变化确需同步时更新、不做无意义更新。
- 发现的问题：无。
- 验证：重命名后 `D:\1\Velora-Baidu` 根目录 `.md` 文件为 `README.md` 与 `TAKEOVER_LOG.md`，原 `DS开发记录.md` 已不存在；当前无代码/实现变更，`project-docs/` 未改动。
- 遗留/存疑：无。

当前进度：开发记录文件已按最新命名要求落于 `TAKEOVER_LOG.md`，无进行中的代码改动，等待用户下达具体指令。

## [003] 百度端复合车道推荐方向分支级高亮（字节码核实 + 单测落地） — 2026-12-18

- 动机/来源：用户要求将高德端已真机验收的复合车道分支级高亮能力（M14 / `eba344e`）推广到百度端，并要求先核实百度 `BNavLineItem.resName` 与 `BaiduLane.direction_highlight` 的数据条件，不得照搬高德端假设或伪造推荐分支。
- 涉及文件：`app/src/main/java/com/zouhu/speedlimit/domain/model/NavUiState.kt`、`app/src/main/java/com/zouhu/speedlimit/data/nav/LaneDrawableMapper.kt`、`app/src/main/java/com/zouhu/speedlimit/ui/component/LaneGuide.kt`、`app/src/test/java/com/zouhu/speedlimit/data/nav/NavMappersTest.kt`、`app/src/test/java/com/zouhu/speedlimit/ui/nav/LaneGlyphTest.kt`；同步 `project-docs/`（`DECISIONS_AND_BOUNDARIES.md`、`ARCHITECTURE.md`、`BUG_TRACKER.md`、`DESIGN_SYSTEM.md`、`PRODUCT_REQUIREMENTS.md`、`HANDOFF.md`、`README.md`、`OPEN_QUESTIONS.md`、`IMPLEMENTATION_STATUS.md`）与本记录。
- 改动内容：
  1. **数据条件核实**：本环境无 `adb`/连接设备，未新增真机/模拟导航实时 `resName` 样本；改为只读反汇编 Gradle 缓存中的 `com.baidu.lbsyun:carnavi:9.0.2` AAR 字节码。`BNavLineItem` 的 `resName` 来自 `model.m.a(RGLineItem)`；`model.m.b(RGLineItem)` 将车道拼成 15 位方向位掩码（bus 标志 + 左/右/直/掉头/右后掉头/左前/右前各自 active/bright 位），`model.m` 的 `c` 映射与 `nplane.a`/`nplane.b` 将位掩码 1:1 映射为 `nsdk_ic_lane_*` / `ba_ic_lane_*` / `nsdk_np_ic_lane_*` 资源名，三个前缀的同名资源位掩码逐条一致（无差异）；夜间资源仅在 `drawable-night-*` 限定符下同名存在，`resName` 不含夜间后缀。例如 `2cross_turn_left`=`LEFT bright + STRAIGHT dim`、`2cross_left_straight`=`STRAIGHT bright + LEFT dim`、`2cross_left_straight_bright`=双支全亮、`3cross_turn_left/right/straight`=对应单支高亮、`left_and_right`=左亮右暗、`right_and_left`=右亮左暗。仓库既有真机采集样本见 `docs/legacy/2026-11-19/PHASE0_G0.md`（`nsdk_ic_lane_turn_left_90_gray,…_gray,nsdk_ic_lane_turn_right_90`）。
  2. **`BaiduLane.direction_highlight` 边界**：`BaiduDtos.BaiduLane.direction_highlight` 由 `BaiduMappers.selectCruiseLanes` 用于 HTTP 巡航/视觉引导 `lane_info` 映射（`Lane`），不是导航 `BaiduNavSource.onLaneInfoUpdate` 的 SDK 车道数据源，且无证据表明与 SDK 导航车道回调同步；本次未切换导航车道数据源，也未改动 `BaiduNavSource.onLaneInfoUpdate` 的 Action 语义或调用时机。
  3. **数据结构**：`NavLane` 新增 `recommendedDirections: List<LaneDirection> = emptyList()`（默认空保持旧整格统一高亮，向后兼容）。
  4. **资源名映射**：`LaneDrawableMapper` 内置按 `carnavi:9.0.2` 字节码逐条核实的 63 个普通复合资源后缀 → 推荐分支子集映射（`PARTIAL_HIGHLIGHT_BRANCHES`）；`_bright` 视为全部方向推荐，`_gray`/非推荐/特殊车道（公交/可变/HOV/潮汐）返回空；未列入表中的推荐方向型资源默认全方向推荐（回退统一高亮）；推荐方向按既有显示顺序输出。
  5. **分支分色绘制**：`LaneGuide` 新增 `LaneBranch` 与 `resolveHighlightedLaneBranches`（单方向、非推荐、特殊、空推荐、全覆盖、无交集均返回 `null` 回退整支统一色）；`drawForkPath` / `drawForkBothPath` / `drawDoubleBranchPath` / `drawUturnComboPath` 支持按分支子集绘制且完整绘制几何保持不变；`LaneVectorIcon` 采用底层置灰完整箭头 + 上层原色高亮分支双层叠画；嵌入推荐格置灰用 `White 36% alpha`、非嵌入推荐格用 `tint 32% alpha`；未改车道顺序、宽度/间距/高度、胶囊背景、字体、`FORK_BOTH` `1.28:1` 宽画布与 `h * 0.105f` 描边。
  6. **单测**：新增 5 条（`NavMappersTest` +3：`2cross`/`3cross` 新变体、一般复合变体与三前缀/夜间后缀、特殊与旧构造回退；`LaneGlyphTest` +2：分支高亮解析、各类统一色回退）。
- 发现的问题：① 本环境无真机/adb，无法采集新的真机/模拟导航 `LANE res=` 样本，数据结论来自 SDK 9.0.2 字节码与既有 G0 样本；后续真机运行仍由 `BaiduNavSource.onLaneInfoUpdate` 现有 `NavTrace.log("LANE", "action=… res=…")` 持续留痕可复核。② 既有映射仅做两级 `recommended`，未利用 `model.m` 位掩码中的分支 bright 位；本次为纯增量。③ `model.m` 运行期 `resName` 字符串表为 125 条，`nplane`/`model.m` 资源 ID 表含 161 条（多出部分全亮 `_bright` 与公交变体），映射对两者均兼容。④ `bus_3cross_bright` 等名称按既有分词逻辑仍走特殊公交文本（未改变旧行为）。⑤ 16 KB 对齐检查仍仅百度导航库 `libapp_BaiduNaviApplib.so` 为 4 KB（既有 SDK 边界，非本次引入）。
- 验证：`testDebugUnitTest` 与 `testReleaseUnitTest` 双端 **358 total / 356 passed / 0 failures / 2 live skipped**（较 v3.1.5 基线 +5 条）；`assembleDebug` 与 `assembleRelease`（含 `lintVitalRelease`）均成功；`python tools/check_16kb_alignment.py app/build/outputs/apk/debug/app-debug.apk` 6 个 arm64 库 OK，仅已知 `libapp_BaiduNaviApplib.so` 4 KB。未提交、未推送、未打 Release。
- 遗留/存疑：分支分色在真机导航中的实际观感（浅色/深色、360dp 窄屏、`FORK_BOTH` 宽画布、36%/32% 置灰在强光下是否够清晰）为【未验证】；真实导航下 `resName` 新变体样本待真机路试顺路确认。

当前进度：已完成百度端复合车道分支级高亮代码、单测、`assembleDebug` 与 16 KB 校验，并同步项目文档与本记录；无进行中的代码改动，未提交/推送/发版。未完成事项：真机导航实景观感与真实道路 `resName` 样本采集待用户真机/路试反馈。

## [004] 版本号升至 3.1.6 / 45、同步发布文档并用 release-apk.ps1 构建签名包 — 2026-12-18

- 动机/来源：用户要求按顺序完成文档、提交、构建签名 APK、推送与发版；核对仓库现状：`v3.1.5 / versionCode 44` 已发布且 `main`/`origin/main` 位于 `b920907`，本次复合车道分支级高亮为 v3.1.5 之后的新增量，按既有 patch 递增习惯定为 `v3.1.6 / versionCode 45`（`2.10.0` 仍跳过）。
- 涉及文件：`app/build.gradle`、根 `README.md`、`project-docs/README.md`、`project-docs/HANDOFF.md`、`project-docs/IMPLEMENTATION_STATUS.md`、`project-docs/PRODUCT_REQUIREMENTS.md`、`project-docs/DECISIONS_AND_BOUNDARIES.md`、`project-docs/BUG_TRACKER.md`、`project-docs/OPEN_QUESTIONS.md`、`project-docs/DESIGN_SYSTEM.md`、`project-docs/ARCHITECTURE.md`、`project-docs/VA_C01_CAMERA_CAPTURE_FORMAT.md`、`TAKEOVER_LOG.md`。
- 改动内容：
  1. `app/build.gradle` 升至 `versionCode 45` / `versionName "3.1.6"`；根 `README.md` 的「直接安装」版本改为 `v3.1.6`（在线演示链接 `?v=3.1.5` 保持不变，因演示页内容本次未改）。
  2. 将 `project-docs/` 十份现行热文档的版本基线、当前版本表、历史 tag 列表、发布包信息与验收状态同步至 `v3.1.6 / 45`；`IMPLEMENTATION_STATUS.md` §4.7 从「v3.1.5 后未发版增量」转正为 `v3.1.6` 实施记录，补充 `tools/release-apk.ps1` 构建与安全核验结果；未改冷归档与只读文件。
  3. 本记录追加 [004]，待后续提交/推送/发布结果另记 [005]。
- 发现的问题：`processReleaseResources` 输出 SDK 既有告警 `removing resource com.zouhu.speedlimit:string/nsdk_string_rg_fuzzy_panel_prefix without required default value`（非本次改动引入，构建成功）；16 KB 对齐仍仅百度导航库 `libapp_BaiduNaviApplib.so` 为 4 KB（既有 SDK 边界）。
- 验证：`tools/release-apk.ps1` 端到端成功（`testReleaseUnitTest` 358 total / 356 passed / 0 failures / 2 live skipped、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 `bb2723230a06555df9512fd4f2fe0726cc9fd15e` 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Velora-v3.1.6-public.apk`：`124,518,172` bytes / 118.75 MiB，SHA-256 `D43E2C349E33F22DC2FD28D653E0397A3B9AADE00BB5C7A0E116879A7BE1A4FF`；`aapt2 dump badging` 确认 `versionCode='45' versionName='3.1.6'`；`tools/check_16kb_alignment.py Velora-v3.1.6-public.apk` 6 个 arm64 库 OK、仅已知 `libapp_BaiduNaviApplib.so` 4 KB。
- 遗留/存疑：v3.1.6 分支分色的真机观感与真实道路 `resName` 样本仍为【未验证】；截至本条尚未提交、推送或创建 GitHub Release。

当前进度：`v3.1.6 / 45` 文档已同步、签名公开包已构建校验，下一步执行提交、推送与 GitHub Release 发布并追加 [005]。

## [005] 提交、推送并发布 GitHub Release v3.1.6 — 2026-12-18

- 动机/来源：完成用户要求的收尾流程：提交本地全部改动、推送远端并上传签名安装包到对应 Release。
- 涉及文件：`TAKEOVER_LOG.md`（本条；其余改动见 [003]/[004] 及发版提交 `5b31133078f3e85a2e42b18809449083594e5dcd`）。
- 改动内容：将 [003] 功能改动、[004] 版本与文档同步、`app/build.gradle`（`3.1.6 / 45`）、根 `README.md` 与 `project-docs/` 十份现行文档、本记录一并提交为 `5b31133`（`feat(nav),release: highlight compound lane recommendation branches (v3.1.6)`）；创建并推送附注 tag `v3.1.6`（tag 对象 `2863f150660e181ea9abd5342586b57d76b79fbe`）；上传 `Velora-v3.1.6-public.apk` 到 GitHub Release `v3.1.6`。
- 发现的问题：`gh release view --json isLatest` 字段名不受当前 gh 版本支持，改用 `gh release list` 确认 `Velora v3.1.6` 为 Latest；Release 资产 SHA-256 与本地构建一致。
- 验证：`git push origin main` 成功（`b920907..5b31133`）；`git push origin v3.1.6` 成功；Release `https://github.com/zouhhx/Velora-Baidu/releases/tag/v3.1.6` 已发布（非 Draft、非 Prerelease、Latest），资产 `Velora-v3.1.6-public.apk` `124,518,172` bytes，SHA-256 `d43e2c349e33f22dc2fd28d653e0397a3b9aade00bb5c7a0e116879a7be1a4ff`；`Velora-v3.1.6-public.apk` 由 `tools/release-apk.ps1` 构建并校验（`debuggable=false`、无 `ProbeActivity`、原签名 SHA-1 不变、16 KB zipalign）。
- 遗留/存疑：v3.1.6 复合车道分支分色真机观感与真实道路 `resName` 样本仍为【未验证】；v3.1.5 三向箭头真机观感与 MiMo TTS 听感、v3.1.3 红队 6 项、真实道路/实车项仍为【未验证】。

当前进度：`v3.1.6 / 45` 已完成文档同步、提交、签名构建、推送与 GitHub Release 发布；无进行中的代码改动。未完成事项：v3.1.6 分支分色真机观感与真实道路 `resName` 样本，以及既有真实道路/实车未验证项待真机与路试反馈。

## [006] 修复「到达进入目的地」错误播报文案（精简 + 原生 TTS 清洗） — 2026-12-19

- 动机/来源：用户反馈高德端已修复「到达进入目的地」错误播报文案，按选择 A 向高德端确认 5 点做法后，用户确认按方案执行并一并纳入百度原生 TTS 清洗。
- 涉及文件：`app/src/main/java/com/zouhu/speedlimit/data/tts/NavVoiceText.kt`、`app/src/main/java/com/zouhu/speedlimit/data/tts/VoiceConfig.kt`、`app/src/test/java/com/zouhu/speedlimit/data/tts/NavVoiceTextTest.kt`、`app/src/test/java/com/zouhu/speedlimit/data/tts/VoiceConfigTest.kt`；同步 `project-docs/`（`DECISIONS_AND_BOUNDARIES.md`、`ARCHITECTURE.md`、`PRODUCT_REQUIREMENTS.md`、`BUG_TRACKER.md`、`HANDOFF.md`、`README.md`、`OPEN_QUESTIONS.md`、`IMPLEMENTATION_STATUS.md`）与本记录。
- 改动内容：
  1. **精简播报**：`NavVoiceText.navVoiceCue()` 在通用「`maneuverText` + 进入 + `roadName`」模板前特判 `turn.maneuver == NavManeuver.ARRIVE`，固定 `road = "目的地"`、文案 `前方${spokenM}米，到达目的地`、去重 key `turn|ARRIVE|目的地|${node}`；保留 `nav.arrived > nav.reroute > turn` 优先级、`nav.arrived` 的「已到达目的地」分支、`resolveVoiceDistance` 1000/500/300/100/50 节点与 `maneuverText(ARRIVE) == "到达"`；不改 `BaiduNavSource.compactVoiceCueFlow` 的 `distinctUntilChangedBy { it?.key }` 顺序与 UI 文案。
  2. **百度原生 TTS 清洗**：`VoiceConfig.BaiduTtsTextSanitizer.sanitize()` 增加精确短语替换「到达进入目的地」→「到达目的地」，覆盖 `IBNOuterTTSPlayerCallback` → `NativeTtsDispatcher` 链路，不影响普通「进入{道路名}」「到达目的地」「已到达目的地」。
  3. **单测 +3 条**：`NavVoiceTextTest` +2（`ARRIVE` 带/不带 `roadName`、550–1000m 就近百米与 key；`arrived=true` 且存在 stale `ARRIVE` turn 仍返回「已到达目的地」），`VoiceConfigTest` +1（原生清洗含正常转向/已到达不变）。
- 发现的问题：百度精简播报根因是通用模板把 `ARRIVE` 的「到达」与 `roadName=目的地` 拼成「到达进入目的地」；百度原生 SDK 是否实际下发该错误短语无真机样本，已按高德端建议做低风险防御性精确清洗；`maneuverText(ARRIVE)` 未改，避免影响既有复用与单测。
- 验证：`testDebugUnitTest` 与 `testReleaseUnitTest` 双端 **361 total / 359 passed / 0 failures / 2 live skipped**（较 v3.1.6 发版基线 358 / 356 新增 +3 条）；未升版本号（仍 `3.1.6 / 45`），未提交、未推送、未打 Release。
- 遗留/存疑：真机导航到达播报实际听感与百度原生模式实机表现【未验证】；到达前「前方X米，到达目的地」与到达后「已到达目的地」按高德端做法正常顺序衔接，未额外压制前一句。

当前进度：已完成「到达进入目的地」文案修复（精简播报 `ARRIVE` 固定文案 + 原生 TTS 精确清洗）与双端单测（361 / 359 passed / 2 skipped），并同步项目文档与本记录；未升版本、未提交/推送/发版。未完成事项：真机/实机听感与百度原生模式实际下发样本待验证，以及既有真实道路/实车未验证项待反馈。

## [007] 版本号升至 3.1.7 / 46、同步发布文档并用 release-apk.ps1 构建签名包 — 2026-12-19

- 动机/来源：用户要求提交 commit、构建 Release 包、推送并把 APK 上传到 Release；核对仓库现状：`v3.1.6 / 45` 已发布且 `main`/`origin/main` 位于 `e8d4767`，到达播报文案修复为 v3.1.6 之后的新增量，按既有 patch 递增习惯定为 `v3.1.7 / versionCode 46`（`2.10.0` 仍跳过）。
- 涉及文件：`app/build.gradle`、根 `README.md`、`project-docs/README.md`、`project-docs/HANDOFF.md`、`project-docs/IMPLEMENTATION_STATUS.md`、`project-docs/PRODUCT_REQUIREMENTS.md`、`project-docs/DECISIONS_AND_BOUNDARIES.md`、`project-docs/BUG_TRACKER.md`、`project-docs/OPEN_QUESTIONS.md`、`project-docs/DESIGN_SYSTEM.md`、`project-docs/ARCHITECTURE.md`、`project-docs/VA_C01_CAMERA_CAPTURE_FORMAT.md`、`TAKEOVER_LOG.md`。
- 改动内容：
  1. `app/build.gradle` 升至 `versionCode 46` / `versionName "3.1.7"`；根 `README.md` 的「直接安装」版本改为 `v3.1.7`（在线演示链接 `?v=3.1.5` 保持不变）。
  2. 将 `project-docs/` 十份现行热文档的版本基线、当前版本表、历史 tag 列表、发布包信息与验收状态同步至 `v3.1.7 / 46`；`IMPLEMENTATION_STATUS.md` §4.8 从「v3.1.6 后未发版增量」转正为 `v3.1.7` 实施记录并补充签名构建/发布核验；未改冷归档与只读文件。
  3. 本记录追加 [007]，待后续提交/推送/发布结果另记 [008]。
- 发现的问题：`processReleaseResources` 仍有 SDK 既有告警 `removing resource com.zouhu.speedlimit:string/nsdk_string_rg_fuzzy_panel_prefix without required default value`（非本次引入，构建成功）；16 KB 对齐仍仅百度导航库 `libapp_BaiduNaviApplib.so` 为 4 KB（既有 SDK 边界）。
- 验证：`tools/release-apk.ps1` 端到端成功（`testReleaseUnitTest` 361 total / 359 passed / 0 failures / 2 live skipped、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 `bb2723230a06555df9512fd4f2fe0726cc9fd15e` 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Velora-v3.1.7-public.apk`：`124,518,172` bytes / 118.75 MiB，SHA-256 `9E3524ADD06E8416F5717428F6EDD82C110DBD72130F5FD171789E2C8573194D`；`aapt2 dump badging` 确认 `versionCode='46' versionName='3.1.7'`；`tools/check_16kb_alignment.py Velora-v3.1.7-public.apk` 6 个 arm64 库 OK、仅已知 `libapp_BaiduNaviApplib.so` 4 KB。
- 遗留/存疑：v3.1.7 到达播报文案修复的真机/实机听感与百度原生模式实际下发样本仍为【未验证】；截至本条尚未提交、推送或创建 GitHub Release。

当前进度：`v3.1.7 / 46` 文档已同步、签名公开包已构建校验，下一步执行提交、推送与 GitHub Release 发布并追加 [008]。

## [008] 提交、推送并发布 GitHub Release v3.1.7 — 2026-12-19

- 动机/来源：完成用户要求的提交 commit、构建 Release 包、git push 与上传 APK 到 Release。
- 涉及文件：`TAKEOVER_LOG.md`（本条；其余改动见 [006]/[007] 及发版提交 `6850a1b9cef4c56b810ec38b414532f2519548fb`）。
- 改动内容：将到达播报文案修复、单测、版本号 `3.1.7 / 46` 与项目文档同步一并提交为 `6850a1b`（`fix(tts),release: fix arrival guidance copy and sanitize native TTS (v3.1.7)`）；创建并推送附注 tag `v3.1.7`（tag 对象 `e2f5b1409424dafaf77fbc831a35c8acd9f820a3`）；上传 `Velora-v3.1.7-public.apk` 到 GitHub Release `v3.1.7`。
- 发现的问题：无新增阻塞；SDK 既有 `processReleaseResources` 告警与 4 KB 导航库边界不变。
- 验证：`git push origin main` 成功（`e8d4767..6850a1b`）；`git push origin v3.1.7` 成功；Release `https://github.com/zouhhx/Velora-Baidu/releases/tag/v3.1.7` 已发布（非 Draft、非 Prerelease、Latest），资产 `Velora-v3.1.7-public.apk` `124,518,172` bytes，SHA-256 `9e3524add06e8416f5717428f6edd82c110dbd72130f5fd171789e2c8573194d`；APK 由 `tools/release-apk.ps1` 构建并校验（`testReleaseUnitTest` 361 / 359 passed / 2 skipped、`debuggable=false`、无 `ProbeActivity`、原签名 SHA-1 不变、16 KB zipalign）。
- 遗留/存疑：v3.1.7 到达播报文案修复真机/实机听感与百度原生模式实际下发样本仍为【未验证】；v3.1.6 复合车道分支分色真机观感、v3.1.5 三向箭头与 MiMo TTS 听感、v3.1.3 红队 6 项、真实道路/实车项仍为【未验证】。

当前进度：`v3.1.7 / 46` 已完成文档同步、提交、签名构建、推送与 GitHub Release 发布；无进行中的代码改动。未完成事项：v3.1.7 到达播报实机听感与百度原生样本、v3.1.6 分支分色真机观感，以及既有真实道路/实车未验证项待真机与路试反馈。
