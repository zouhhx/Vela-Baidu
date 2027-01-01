# IMPLEMENTATION_STATUS.md — v3.0.0+ 实施记录与历史索引

> 基线：**v3.2.11 / versionCode 60**（发行 tag `v3.2.11`，2027-01-01，已推送 `origin` 且公开包已上传 GitHub Release）。
> 本文只记录 **v3.0.0 及之后** 的实施；v2.9.2 → v3.0.0 的全部历史明细已冷归档（见 §3 历史索引）。
> 纪律：**代码修改不等于问题解决；未执行的测试不记为通过。**

---

## 1. 状态口径（沿用，勿改语义）

`尚未开始` / `正在处理` / `代码已修改，等待验证` / `已验证解决` / `部分解决` / `等待产品决策` / `等待设备或真实道路验证` / `暂缓处理` / `不再适用/已撤回` / `回归`

- “代码已修改，等待验证”= 有实际代码变更但无真机/道路验收，**不得写成已解决**。
- “部分解决”= 只覆盖部分触发路径，剩余路径仍保留在原记录中。
- 证据等级见 `README.md` §8（【代码确认】/【单测确认】/【真机确认】/【未验证】/【阻塞】/【历史】）。

---

## 2. 当前发版基线事实（v3.2.11 / 60）

| 项 | 值 |
|---|---|
| 版本 | `versionName "3.2.11"` / `versionCode 60`（`2.10.0` 按既定规则跳过） |
| 发行 tag | `v3.2.11`（已推送 `origin`，公开 APK 已上传 GitHub Release `v3.2.11`）；历史 tag `v3.2.10`（`19f64b0`）/`v3.2.9`（`d0bda2d`）/`v3.2.8`（`4822baf`）/`v3.2.7`（`8ad814f`）/`v3.2.6`（`2a31dcc`）/`v3.2.5`（`5cbab91`）/`v3.2.4`（`f80912b`）/`v3.2.3`（`5ea0559`）/`v3.2.2`（`717fb6c`）/`v3.2.1`（`15b06b0`）/`v3.2.0`（`0b469e8`）/`v3.1.9`（`1957db4`）/`v3.1.8`（`03ca5c5`）/`v3.1.7`（`6850a1b`）/`v3.1.6`（`5b31133`）/`v3.1.5`（`8af6a35`）/`v3.1.4`（`7a42824`）/`v3.1.3`（`bf93a8a`）/`v3.1.2`（`e8ae5bd`）/`v3.1.1`/`v3.1.0`（`4e2e071`）/`v3.0.0`（`069c57f`）/`v2.9.5`（`d589dcd`）/`v2.9.4`/`v2.9.3`/`v2.9.2` 保留 |
| 远端 | `origin` = `https://github.com/zouhhx/Vela-Baidu.git` |
| 自动化基线 | JVM **473 / 471 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，全部位于 `app/src/test`；v3.2.11/60 较 v3.2.10 净增 +13 条单测）；`assembleDebug` 与 `assembleRelease`（含 `lintVitalRelease`）均通过；instrumentation 4/4 为 2.9.4 历史记录 |
| 公开发行包 | `<工作区>/Velora-Baidu/Vela-v3.2.11-public.apk`（不纳入 Git，由 `tools/release-apk.ps1` 一键构建对齐并签名，已上传 GitHub Release `v3.2.11`；`125,554,715` bytes / 119.74 MiB，SHA-256 `94433C51542B0DDEEDEF6658266EA6EAF58F8999CE0F9EDE4AF0EB30EB5E01CE`，`debuggable=false`，16 KB 对齐，按统一策略内置 `local.properties` 全部公开体验密钥以支持开箱即用，**不含** `ProbeActivity`，包含 7 连点版本号隐藏开发者选项的「诊断与日志」及演示/零百模拟入口，签名 SHA-1 与既有正式包一致；Git 源码保持零密钥） |
| 本机调试包 | 按需经 `gradlew.bat assembleDebug` 或 `.\build.ps1` 本地构建（含 `local.properties` 凭据且 `debuggable=true`，**不外发**）；旧 `dist/Velora-preview-debug.apk` 冻结包已清理 |
| 备份分支 | 无额外本地分支（`backup/full-audit-20261203`、`exp/nav-activity` 与旧 `public-main` 均已清理，仅保留 `main`） |
| 目录结构（2026-12-15 重组） | 本工程根目录已由 `SpeedLimitMeter/` 更名为 **`Velora-Baidu/`**；原内部 `web/` 子目录已物理剥离至平级目录 `Velora-Web/`（已在本仓库单独本地提交移除）；上级工作区根目录已新增全局 `README.md` 统筹三端总览 |

### 2.1 v3.0.0 由哪些批次组成（摘要，明细见归档）

| 批次 | 提交 | 一句话 | 归档位置 |
|---|---|---|---|
| B17 | `a19f41f` | 导航态电子眼/区间/超速提醒对齐主页（`NavAlertResolver`）、HTTP 巡航码值 53 与丢星重置修复、`PassedCameraTracker` 过点淘汰、主页 160 满表动态限速牌与贴底三档排版、Debug 双演示沙盒 | `archive/IMPLEMENTATION_STATUS_2.9.5_TO_3.0.0.md` §39 |
| B18 | `6ccbf0c` | 历史审计高危项加固：`SecretStore` 瞬时异常保盘、算路回调异常护栏 + `_state` 原子更新、`TtsPlayer` 离主线程 `prepare()` 与孤儿 WAV 清理、Horizon 红绿灯 1Hz 轮询去冻结、`CruiseUiState` 脱敏、零百定位引用计数与 FUSED 卫星数对齐 | 同上 §40 |
| B19 | `00f59f7` | 冷启动首次展开小地图掉帧优化：`bindHost` 零 I/O 绑定 + `shouldTriggerNaviInit` 延后 `BaiduNaviManager.init()`、`MapChrome` 空闲离布局预热、根部 6 字段 `CruiseShellSettings` 遥测隔离、展开首帧冗余 JNI 守卫 | 同上 §41 |
| 发版 | `ee7e347` / `069c57f` | 版本号 3.0.0/38、源码零密钥核验、公开 Release 包构建与安全核验、v3.0.0 展示页与根 `README.md` 更新 | 同上 §42 |

---

## 3. 历史索引（冷归档，按需翻查）

| 想查什么 | 去哪里 |
|---|---|
| v2.9.2 原始全量技术审计（**只读原件，禁止修改**） | `archive/VELORA_TECHNICAL_AUDIT_MASTER_REPORT_2.9.2.md` |
| v2.9.2 → v2.9.5 封版前实施详情（B1–B8、§3–§31） | `archive/IMPLEMENTATION_STATUS_2.9.2_TO_2.9.5.md` |
| v2.9.5 → v3.0.0 累计实施明细（B9–B19、§32–§42，含批次总览表） | `archive/IMPLEMENTATION_STATUS_2.9.5_TO_3.0.0.md` |
| UI 重构阶段 0–4 施工总纲与逐阶段交接日志 | `archive/UI_REFACTOR_PLAN.md`（现行规范见 `DESIGN_SYSTEM.md`） |
| 独立 NavActivity 实验失败结项 | 已按 Q-14 清理（2026-12-20 删除分支与归档文档） |
| 2.9.3/2.9.4 地图恢复专项验收 | `archive/MAP_RESTORE_ACCEPTANCE.md` |
| 早期版本演进与失败尝试 | `archive/DEVELOPMENT_HISTORY.md` |
| 2.9.2 时代 Bug 正文 / 冻结期结论 / 编号历史 | `archive/BUG_TRACKER_2.9.2_TO_2.9.5.md` |
| Q-01～Q-28 全部历史问题（含已关闭项论证） | `archive/OPEN_QUESTIONS_2.9.2_TO_2.9.5.md` |
| 已被推翻的历史阶段性决策（如 2.9.2 冻结期规则） | `archive/DECISIONS_2.9.2_TO_2.9.5.md` |

---

## 4. v3.0.0+ 实施记录

> 新批次在此追加，格式沿用归档文件的「背景 / 实际改动 / 验证状态（严格区分证据等级）」三段式。
> 记录时必须写明：提交 hash、日期、涉及符号、**证据等级**（单测 / 室内冒烟 / 真机演示 / 真实道路路测），以及未验证项的去向（`BUG_TRACKER.md` 或 `OPEN_QUESTIONS.md`）。

### 4.1 v3.1.0（versionCode 39）零百加速重构、本地 MiMo 离线语音与设置页收口（2026-12-10，tag `v3.1.0`）

- **背景**：零百加速原界面文字过载（顶栏双文字胶囊、圆环 3 行堆叠、下方说明与双操作按钮）且与主页仪表视觉不统一；加速过程缺少低延迟离线 60/100 语音提示；终点确认 `endKmh - 2.0` 对真实驾驶松油门/电车动能回收过严；历史记录单条删除缺防误触确认且显示多余的 `1.0 Hz`；设置页「导航视角高度」下方小字偏繁琐。
- **实际改动（严格限定零百模块 + 设置页 1 行删除，不触碰导航/巡航/定位/共享组件）**：
  1. **测速核心与状态机**（`ZeroHundredSession.java`、`AccelViewModel.kt`）：
     - `FINISH_PENDING` 放宽正常减速容差至 `12 km/h`（0–100 时下一帧 `≥ 88 km/h` 确认有效），同时在过终点帧增加 `25 m/s²` 瞬移防护；`t0Ns` 严格保持在纯 GNSS 时钟域（不混用跨时钟域 IMU 时间戳）；新增运行中实时 `getCrossing60Ms()`；
     - 自动待命流程（进页自动待命，去除「开始准备」「重置」）；日常低速误触（`< 40 km/h`）静默回退待命、不弹错误、不写入 SQLite 历史；修复 `INVALID` 时进度弧误跳 100% 的问题。
  2. **本地预制 MiMo 离线语音**（`AccelMilestoneTracker.kt`、`AccelVoiceCuePlayer.kt`、`res/raw/accel_*.wav`）：
     - 预生成 5 套 MiMo 音色（默认/冰糖/茉莉/苏打/白桦）×「六十」「一百」共 10 个裁剪后 WAV（总计 291.4 KiB），经 `SoundPool` 离线低延迟播报并申请 `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` 混音压低；
     - 严格由原生 GNSS 速度触发（不用预测显示速度）；零百默认使用**冰糖**音色（独立存 `velora_accel_prefs`，不影响导航与设置页音色）。
  3. **零百极简 UI 重做与历史页精修**（`AccelScreen.kt`）：
     - 顶栏改用统一 `SlmTopBar` + 纯图标语音/历史按钮；表盘对齐主页 `SpeedGauge` 渐变弧、`Light` 字重、无定位呼吸态 `—` 与 60 km/h 刻度点；精简下方说明与底部按钮（按需仅显「取消」/「重测」）；
     - 历史页单条删除 `×` 增加极简 `SlmDialog` 二次确认（「删除这条记录？」+「取消 / 删除」），元信息行去除 `1.0 Hz` 采样率文字。
  4. **Debug 专属零百桌面模拟器**（`app/src/debug/.../feature/accel/{AccelDebugSimulator,ui/AccelDebugControls}.kt` + `app/src/release/` 空壳桩）：
     - 仅在 Debug 包提供「模拟」面板（5 套 1 Hz 合成剧本 + 5 音色离线试听 + 可选写入历史），Release 包零包含（DEX 类描述符实测 0 命中）。
  5. **设置页微调**（`SettingsScreen.kt`）：仅删除「导航视角高度」下方 1 行 `hint` 小字。
  6. **发版配置与文档**：`app/build.gradle` 升至 `3.1.0 / 39`，同步根 `README.md` 与 `project-docs/`，构建并签发 `Velora-v3.1.0-public.apk`。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **320 / 318 passed / 0 failures / 2 live skipped**（+12 条：`AccelMilestoneTrackerTest` 5、`ZeroHundredSessionTest` 2、`AccelHistoryFormatterTest` 1、`AccelDebugSimulatorTest` 4）。
  - **【构建与安全核验确认】**：`assembleRelease`（含 `lintVitalRelease`）、`zipalign -P 16`、`apksigner verify`（原签名 SHA-1 不变）、16 KB 核验、`debuggable=false`、DEX 零 Debug/模拟类残留、10 个 WAV 打包、源码零密钥核验均通过。
  - **【真机模拟确认（2026-12-10）】**：用户在真机通过 Debug 桌面模拟面板与试听器验收通过零百界面、深浅色风格、自动待命交互、离线冰糖语音效果与历史页单删弹窗。
  - **【未验证（等待真实道路 / 有车后实测）】**：真实道路 1 Hz 0–100 成绩精度、实车 100 km/h 听语音松油门/电车动能回收减速与 `12 km/h` 终点容差匹配、实车振动下 `AccelAssistSensor` 误触率、车载蓝牙闲置唤醒是否吞字 —— 均保留为待验证项，登记于 `BUG_TRACKER.md` §3.3 与 `HANDOFF.md` §3。

### 4.2 v3.1.1（versionCode 40）全端警示口径统一、巡航全屏红光闪烁与移除超速提示音（2026-12-11，tag `v3.1.1`）

- **背景**：核查发现在超视距过期/断开、仅剩 HTTP 巡航时，主页 `CruiseViewModel` 仍硬传 `road.speedLimit` 导致主表永不标红，且导航态 `NavAlertResolver` 为道路限速优先；巡航态严重超速仅表盘/徽章轻呼吸，余光提醒不足；真机实听超速提示音后决定彻底移除超速提示音，严重超速聚焦极简纯视觉警示。
- **实际改动**：
  1. **巡航主页**（`CruiseViewModel.kt`）：抽出纯函数 `buildCruiseUiState` 与 `isCruiseSevereAlertActive`；彻底划清「提示（道路限速仅展示）」与「警示（仅以当前活跃电子眼/区间自身限速判定，绝不回退道路限速）」；补齐 `approachingNear` 防止远距相机遮蔽接近区间；彻底移除巡航/导航超速提示音触发与 `soundEnabled`。
  2. **导航态**（`NavAlertResolver.kt`、`CruiseScreen.kt`）：`enforcementLimit` 移除 `displayRoadLimit` 参与，全端统一仅以活跃电子眼/区间自身限速判定警示；移除 `onNavSevereAlert` 提示音调用。
  3. **巡航态全屏四边红光闪烁**（`ui/component/SevereEdgeGlow.kt`、`NavHud.kt`、`CruiseScreen.kt`、`CruiseDemoActivity.kt`）：将导航态原四边红光抽为共享纯绘制组件 `SevereEdgeGlow`（100% 触摸穿透），接入巡航主页 `CruiseLayer` 与巡航演示页，在单点或区间均速 `SEVERE` 时同步呼吸闪烁。
  4. **彻底移除超速提示音与设置项**（`SettingsScreen.kt`、`SettingsActivity.kt`、`SettingsRepository.kt`、`CruiseDemoActivity.kt`、`NavAlertDemoActivity.kt`、`CruiseDemoScenario.kt`、`NavAlertDemoScenario.kt`）：删去设置页「超速提示音」开关、相关设置字段与双演示沙盒中的提示音触发及「有声/静音」状态标签（`BeepPlayer` 仅保留供百度原生导航 TTS 音效占位符使用，不再参与超速提醒）。
  5. **多源共存与纯 HTTP 降级核验**：`BaiduHorizonProvider`、`BaiduCruiseProvider`、`RoadDataMerger` 在超视距过期/断开时可平滑降级至纯 HTTP 巡航（道路限速牌隐藏，电子眼/过点淘汰/区间测速及电子眼限速警示闭环），已补单测锁定。
  6. **发版配置与文档**：`app/build.gradle` 升至 `3.1.1 / 40`，同步根 `README.md` 与 `project-docs/`，构建并签发 `Velora-v3.1.1-public.apk`。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **332 / 330 passed / 0 failures / 2 live skipped**（+12 条：`CruiseAlertLogicTest` 7、`NavAlertResolverTest` +1、`RoadDataMergerTest` +2、`BeepWaveformTest` 2；同步更新 `CruiseDemoScenarioTest`）。
  - **【构建与安全核验确认】**：`assembleRelease`（含 `lintVitalRelease`）、`zipalign -P 16`、`apksigner verify`（原签名 SHA-1 不变）、16 KB 核验、`debuggable=false`、DEX 零 Debug/演示/模拟类残留、10 个零百 WAV 打包、源码零密钥核验均通过。
  - **【真机演示确认（2026-12-10）】**：用户在真机经 Debug 演示页验收通过电子眼自身限速标红逻辑与巡航态全屏四边红光闪烁效果。
  - **【未验证（等待真实道路 / 有车后实测）】**：超视距过期纯 HTTP 巡航降级、基于电子眼/区间自身限速的巡航与导航实车标红/红光警示表现仍为【未验证】，登记于 `BUG_TRACKER.md` §3.1 与 `HANDOFF.md` §3。

### 4.3 v3.1.2（versionCode 41）统一「诊断与日志」页、正式版轮转日志与演示/模拟入口开放（2026-12-13，tag `v3.1.2`）

- **背景**：此前正式版（release）屏蔽了 7 连点版本号入口且 `NavTrace`/`CameraTrace` 不写盘，导致实车使用正式版遇到问题时无法导出排障日志；旧诊断入口拆分为「超视距路测诊断」与「导航诊断与日志」两项且后者含两个分享按钮，操作冗余；同时用户希望在正式版的隐藏开发者选项中保留导航提醒演示、主页巡航演示与零百加速模拟。
- **实际改动**：
  1. **正式版开放 7 连点开发者选项与演示/模拟页迁入 `main`**（`SettingsScreen.kt`、`AndroidManifest.xml`、`app/src/debug/AndroidManifest.xml`、`AccelActivity.kt`、`AccelScreen.kt`、`AccelDebugControls.kt`、`AccelDebugSimulator.kt`、`CruiseDemoActivity.kt`、`NavAlertDemoActivity.kt`、`.gitignore`）：
     - 移除 `SettingsScreen` 中 7 连点版本号与「开发者选项」的 `BuildConfig.DEBUG` 门控；开发者选项收敛为 4 项：**诊断与日志** / **导航提醒效果演示** / **主页巡航胶囊效果演示** / **零百加速模拟**；
     - 演示与零百模拟迁入 `app/src/main/` 并删除 `app/src/release/` 空壳桩与旧 `NavDiagActivity`/`HorizonDiagActivity`（`ProbeActivity` 保留在 `app/src/debug/`）；所有新增 Activity 声明 `exported="false"`；
     - 正式版从「设置 → 工具与服务 → 零百加速」正常进入仍保持极简无「模拟」按钮，仅从开发者选项带 `EXTRA_ENABLE_SIMULATOR`（或 Debug 包）进入时启用并展开模拟面板；
     - 修正 `.gitignore` 放行 `app/src/*/java/com/zouhu/speedlimit/diag/` 源码目录。
  2. **统一「诊断与日志」页与综合排障报告**（`diag/DiagActivity.kt`、`diag/DiagReportBuilder.kt`、`res/xml/diag_file_paths.xml`）：
     - 遵循 `DESIGN_SYSTEM.md` 实现 `DiagActivity`（含独立 `DiagFileProvider`，支持深浅色与屏幕常亮）：顶部 `SlmTopBar` + 4 格状态摘要卡（百度 / 巡航 / 导航 / 定位）+ `SlmSegmented`（日志 / 实时）+ 可选字等宽日志区 + 底部「清空」（配 `SlmDialog` 二次确认）与蓝色「分享日志」主按钮；
     - 「实时」Tab 纯被动订阅现有进程流（不另开 WebSocket、不注册额外 GPS、不耗额外配额）；「分享日志」在 IO 线程打包 7 段完整排障报告 `velora-diag-yyyyMMdd-HHmmss.txt`（设备权限、运行态/配置快照、`ApplicationExitInfo`、`crash.log`、`nav-trace.log` 尾部、`camera-trace.jsonl` 尾部、实时缓冲）。
  3. **正式版带轮转落盘、故障日志补齐与双重防泄密**（`NavTrace.kt`、`CameraTrace.kt`、`SecretRedaction.kt`、`AppGraph.kt`、`BaiduMapSdk.kt`、`BaiduHorizonProvider.kt`、`BaiduCruiseProvider.kt`、`BaiduNavSource.kt`、`TtsPlayer.kt`、`CruiseService.kt`）：
     - `NavTrace`（`nav-trace.log` 2 MB × 2、`crash.log` 512 KB × 2）与 `CameraTrace`（`camera-trace.jsonl` 2 MB × 2）全构建启用严格大小轮转，总磁盘上限 `< 9 MB`；新增进程内 `NavTrace.liveEvents` 供实时页订阅；
     - 补齐地图 SDK 初始化、Provider 切换、超视距认证/断连/过期、红绿灯失败、HTTP 巡航错误详情、MiMo TTS 上游失败、前台服务生命周期及轻量 `AppGraph.navRuntime` 状态快照；
     - `SecretRedaction` 扩展 `password`/`secret`/`api_key` 等正则并新增 `redactWithKnownSecrets`，导出报告仅记录密钥是否配置与长度并在落盘前精确擦除运行时已知真实密钥。
  4. **历史技术债与文档矛盾集中收口**（`SearchRanking.kt`、`MapSceneController.kt`、`BaiduCruiseProvider.kt`、`tools/release-apk.ps1`、`docs/VELORA_MAP_SPEC_2.9.2.md`）：
     - 修复 `Q-30`：`SearchRanking.AUXILIARY_INTENT_TOKENS` 移除裸字符 `"门"`，改为具体方位/类型门词 + `NUMBERED_GATE_INTENT` 正则（+2 单测），避免「厦门北站」「澳门」等含“门”地名关闭附属设施降权；
     - 关闭 `Q-17`：删除全仓零调用死代码 `MapSceneController.applyNaviZoom()`、`LimitTransitionDetector.kt` 与 `JsonlDebugLogger.kt`（含 `BaiduCruiseProvider` 冗余参数）；
     - 关闭 `Q-31`：新增零密钥脚本 `tools/release-apk.ps1` 统一执行 Release 单测、`assembleRelease`、`zipalign -P 16`、`apksigner` 签名与 `debuggable=false` / 无 `ProbeActivity` 校验，并清理过期的 `dist/Velora-preview-debug.apk` 冻结包；
     - 关闭 `Q-03` 与 `Q-29`：给 `docs/VELORA_MAP_SPEC_2.9.2.md` 补【历史快照】头声明；在 `DECISIONS_AND_BOUNDARIES.md` 明确 `RoadData.confidence` 暂不做展示门控、校准公开 Release 包统一内置全部体验密钥的口径；在 `ARCHITECTURE.md` 显式补全搜索路线预览独立短生命周期 `TextureMapView` 说明。
  5. **发版配置与文档**：`app/build.gradle` 升至 `3.1.2 / 41`，同步根 `README.md` 与 `project-docs/`，经 `tools/release-apk.ps1` 构建并签发 `Velora-v3.1.2-public.apk`。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **338 / 336 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过；新增 `DiagReportBuilderTest` 3、`SecretRedactionTest` +1、`SearchRankingTest` +2，原 `testDebug` 8 条迁入 `app/src/test`）。
  - **【构建与安全核验确认】**：`assembleDebug`、`assembleRelease`（含 `lintVitalRelease`）、`lintDebug`（本次新增/改动文件 0 errors / 0 warnings）、`zipalign -c -P 16`、`apksigner verify`（原签名 SHA-1 不变）、`debuggable=false`、`ProbeActivity` 零残留、源码零密钥核验均通过。
  - **【真机实测确认（2026-12-13）】**：用户在真机安装正式版签名包实测 7 连点版本号唤出开发者选项、统一「诊断与日志」页（状态卡/日志与实时双 Tab/清空/脱敏分享）及正式版演示与零百模拟隔离，反馈满意通过。
  - **【未验证（等待真实道路 / 真机复测）】**：`Q-30` 搜索「门」修复的真机在线排序（`厦门北站`/`澳门`/`昆山南`）目前仅【单测确认】，真机【未验证】；其余真实道路巡航/导航/零百实车项状态未变，仍登记于 `BUG_TRACKER.md` §3 与 `HANDOFF.md` §3。

### 4.4 v3.1.3（versionCode 42）红队审计 6 项修补与仓库改名发版（2026-12-16，tag `v3.1.3`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`tools/release-apk.ps1` 签名核验并发布 GitHub Release `v3.1.3`；6 项修补的真机体验与真实道路表现仍为【未验证】）。
- **主要改动（`f1a658d` + `64d8d49` + v3.1.3 发版）**：
  1. **`RoadDataMerger` 800m 近端相机优先**：`MergedBaiduProvider.kt` 改为优先采用 800m 内存在测速相机的源，防止 Horizon `> 800m` 远端电子眼遮蔽 HTTP `≤ 800m` 近端电子眼，同时保留 Horizon 道路限速/车道/红绿灯（`RoadDataMergerTest` +2）。
  2. **主页巡航区间胶囊文案对齐导航 HUD**：`IntervalEngine` 抽取共享 `insideBannerLabel` / `insideDistanceText`（`INTERVAL_END_APPROACH_M = 500.0`），`CruiseViewModel`、`NavAlertResolver`、`CruiseDemoScenario` 统一在 `INSIDE && lengthM > 1 && remainingM <= 500m` 才切「区间测速结束」（`CruiseAlertLogicTest` +1、`CruiseDemoScenarioTest` 断言补强）。
  3. **超视距红绿灯缺失时间戳禁止回退本地 `now`**：`BaiduHorizonProvider.localTrafficLightTimestampMs` 对 `rawStamp <= 0L` 返回 `0L`（对齐 `DECISIONS` §2.4 / `LampDynamicClient` / Web 端），`trafficLightInfo()` 过滤无时间戳 WS 候选灯以免遮蔽有效 HTTP 动态灯回退（`TrafficLightTimestampTest` 同步更新）。
  4. **零百加速样本精度门控与辅助默认值对齐**：`isUsableAccelSample` 直接复用 `LocationQuality.canShowSpeed`（补齐水平精度/速度精度/3s 新鲜度门控）；`AccelAssistPolicy.DEFAULT_ASSIST_ENABLED = false` 对齐 PRD 与 Web 端默认关闭（`AccelSampleGateTest` +2）。
  5. **落盘密钥二次擦除与诊断分享默认轨迹脱敏**：`SecretRedaction` 新增进程级运行时密钥注册集合（由 `SecretStore` / `SettingsRepository` 自动注册），使 `NavTrace` / `CameraTraceJson` 等所有落盘 `redact()` 调用具备双重擦除；`DiagReportBuilder` 默认 `includeExactLocation = false`（清洗坐标并将 `camera-trace.jsonl` 折叠为无坐标统计摘要），`DiagActivity` 分享弹窗新增默认关闭的「包含精确轨迹（路测用）」`SlmSwitch`（`SecretRedactionTest` +1、`DiagReportBuilderTest` +1）。
  6. **Android 12+ 仅授「大致位置」引导优化**：`MainActivity` / `CruiseScreen` 区分 `LocationPermissionState`（`DENIED` / `COARSE_ONLY` / `FINE`），仅粗定位时主页展示「需要精确位置」引导卡并优先尝试系统精确位置升级弹窗；`AccelActivity` 仅以 `ACCESS_FINE_LOCATION` 判定零百权限就绪（`CruiseAlertLogicTest` +1）。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **346 / 344 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 v3.1.2 净增 +8 条单测）。
  - **【构建与安全核验确认】**：`tools/release-apk.ps1` 端到端通过（`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Velora-v3.1.3-public.apk`（`124,501,788` bytes / 118.73 MiB，SHA-256 `325175A49F3BA848B1DF711BE2481E60E7653C3DE4B1B0E9A708E8E2CFC256FC`）并上传 GitHub Release `v3.1.3`。
  - **【未验证】**：以上 6 项在真机与真实道路下的实际表现（含大致位置升级弹窗、分享脱敏弹窗与实车巡航/零百链路）均仍为【未验证】。

### 4.5 v3.1.4（versionCode 43）路线预览卡片横向滑动与预估高速过路费（2026-12-17，tag `v3.1.4`）

- **状态**：`已验证解决`（已通过双端单测、`tools/release-apk.ps1` 签名核验、发布 GitHub Release `v3.1.4`，并于 2026-12-17 完成正式版签名包真机实测确认通过）。
- **主要改动**：
  1. **百度 SDK 收费字段接入（字节码核实无小客车权限门控）**：反汇编 `carnavi:9.0.2` 确认 `BNRoutePlanItem.getToll()` 仅在货车模式（`Vehicle.TRUCK == 3`）下校验 `hasEtcPermission()`，默认小客车模式（`Vehicle.CAR == 1`）直接读取算路回包 `Cars$Content$Routes.getToll()`；`BaiduNavSource.RouteTab` 新增 `tollYuan: Int = 0`，`captureRoute()` 补充读取 `tab.toll.coerceAtLeast(0)` 并记入 `NavTrace`（`/¥${it.tollYuan}`）。
  2. **路线卡片横向滑动 + 极简方案 A 排版**：`NavSearchScreen` 抽取 `RouteTabBar` / `RouteTabCard`、`formatRouteToll` 与 `resolveRouteTabCardWidthDp`；`1–2` 条路线保持等宽 `Row`，`3` 条及以上路线切换横向 `LazyRow`（间距 `8dp`、单卡宽度按屏宽自适应 `148dp–196dp`，完整展示 2 张并露出第 3 张边缘，选中视野外卡片自动滚入）；首行左侧标签 `weight(1f)` + `8dp` 间距 + 右侧仅 `tollYuan > 0` 时展示 `¥金额`（免费路线零冗余文案），第 2 行时长与第 3 行距离/红绿灯拥有完整宽度不再截断。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **348 / 346 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过；`NavHudFormatTest` 新增 +2 条用例锁定 `formatRouteToll` 与 `resolveRouteTabCardWidthDp`）。
  - **【构建与安全核验确认】**：`tools/release-apk.ps1` 端到端通过（`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Velora-v3.1.4-public.apk`（`124,518,172` bytes / 118.75 MiB，SHA-256 `3419C4CA0D6A8C15E5C732D9FBEC5C29A4A624CB2E66349F41FB2283E2CFF333`）并上传 GitHub Release `v3.1.4`。
  - **【真机实测确认（2026-12-17）】**：用户安装 `Velora-v3.1.4-public.apk` 正式版签名包真机实测路线预览页多路线横滑卡片排版与预估高速过路费展示，反馈通过、效果满意。

### 4.6 v3.1.5（versionCode 44）三向组合车道箭头重绘与 MiMo TTS 转向读音加固（2026-12-17，tag `v3.1.5`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`tools/release-apk.ps1` 签名核验并发布 GitHub Release `v3.1.5`；真机导航三向车道显示与 MiMo TTS 实机听感仍为【未验证】）。
- **主要改动**：
  1. **三向组合车道箭头 `FORK_BOTH` 重绘与克制宽格适配**（`ui/component/LaneGuide.kt`）：原 `drawForkBothPath` 在正方形画布内直行箭头与左右箭头翼片圆头中心距 `0.103 < 0.105` 发生粘连且左右支路过短；改为 `1.28:1` 宽画布、抬高直行箭头（`y = 0.14..0.29`）并将左右 90° 圆角支路下移至 `armY = 0.57`（拉开约 `4.4dp` 翼片净空并对齐 `drawForkPath` 臂长），描边改为锚定竖向高度 `h * 0.105f`（`LANE_STROKE_RATIO`）保持全套图标物理线宽一致；新增 `laneGlyphAspectRatio` 与 `laneCellMinWidthFor`，仅对 `FORK_BOTH` 单格最小宽适度放宽至 `maxOf(baseMinWidth, iconWidth + 14.dp)`（导航嵌入式约 `44dp → 50.5dp`，巡航态约 `46dp → 54.8dp`），保持 `60dp` 车道托盘高度与其余所有车道格零变动。
  2. **MiMo TTS 转向读音加固**（`data/tts/NavVoiceText.kt`、`data/tts/TtsPlayer.kt`）：同步高德端实测经验，应对小米 `mimo-v2.5-tts` 在“米 + 左 + 转”三上声无停顿连读时偶发将「转」误读为第四声 `zhuàn` 的问题：① `NavVoiceText` 在 `米` 后加入中文逗号停顿（`"前方300米，左转进入..."`，去重 `key` 不变）；② `TtsPlayer` 提取纯函数 `ttsStyleInstruction(text)`，仅在播报文本命中 `左转`/`右转`/`转弯`/`转向` 时于 `user` 风格指令末尾追加第三声（`zhuǎn`）发音提示（不误伤 `转盘` 等无关词，同时覆盖精简播报与百度原生播报）。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **353 / 351 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 v3.1.4 净增 +5 条：`LaneGlyphTest` +2、`NavVoiceTextTest` +1、`TtsStyleInstructionTest` +2）。
  - **【构建与安全核验确认】**：`tools/release-apk.ps1` 端到端通过（`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Velora-v3.1.5-public.apk`（`124,518,172` bytes / 118.75 MiB，SHA-256 `9F45D0B914D7689D4EAFA307E02D4686B68F935CDAD34CD1B4901366CB8DEADB`）并上传 GitHub Release `v3.1.5`。
  - **【未验证】**：真机导航中单/多车道三向箭头实际显示观感，以及 MiMo TTS 实机转向播报听感均仍为【未验证】。

### 4.7 v3.1.6（versionCode 45）百度端复合车道推荐方向分支级高亮（2026-12-18，tag `v3.1.6`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`tools/release-apk.ps1` 签名核验并发布 GitHub Release `v3.1.6`；真机导航观感与真实道路 `resName` 样本仍为【未验证】）。
- **背景**：高德端 M14（`eba344e`）复合车道分支级高亮已真机验收，用户要求推广到百度端；百度端需先核实 `BNavLineItem.resName` 是否编码分支推荐及 `BaiduLane.direction_highlight` 是否可用于导航态。
- **数据条件核实（只读字节码）**：无 `adb`/连接设备，未采集新真机样本；反汇编 `carnavi:9.0.2` AAR：`BNavLineItem.resName` 来自 `model.m.a(RGLineItem)`；`model.m.b(RGLineItem)` 构建 15 位方向位掩码（bus 标志 + 左/右/直/掉头/右后掉头/左前/右前各 active/bright 位），`model.m` / `nplane.a` / `nplane.b` 将位掩码 1:1 映射为 `nsdk_ic_lane_*` / `ba_ic_lane_*` / `nsdk_np_ic_lane_*` 资源名，三前缀同名资源位掩码一致；`2cross_turn_left`=左亮直暗、`2cross_left_straight`=直亮左暗、`3cross_turn_left/right/straight`=单支亮、`*_bright`=全亮、`*_gray`=无推荐。既有真机样本见 `docs/legacy/2026-11-19/PHASE0_G0.md`。`BaiduDtos.BaiduLane.direction_highlight` 仅用于 `BaiduMappers.selectCruiseLanes` 的 HTTP 巡航 `lane_info`，不是导航 `onLaneInfoUpdate` 数据源，本次未切换。
- **实际改动**：
  1. `NavLane` 新增 `recommendedDirections: List<LaneDirection> = emptyList()`（默认空保持旧整格统一高亮）。
  2. `LaneDrawableMapper` 内置 63 个普通复合资源后缀的推荐分支映射（按 `model.m`/`nplane` 位掩码核实）；`_bright` 全方向、`_gray`/非推荐/特殊为空；未列入表的推荐方向型资源默认全方向推荐；兼容三前缀与夜间后缀。
  3. `LaneGuide` 新增 `LaneBranch` / `resolveHighlightedLaneBranches`（单方向、非推荐、特殊、空推荐、全覆盖、无交集回退 `null` 整支统一色）；复合路径支持按分支子集绘制且完整绘制几何不变；双层叠画底层置灰完整箭头 + 上层原色高亮分支，嵌入推荐格置灰 `White 36% alpha`、非嵌入 `tint 32% alpha`；胶囊/间距/宽度/高度/字体/`FORK_BOTH` 宽画布与描边均未改。
  4. 单测新增 +5 条（`NavMappersTest` +3、`LaneGlyphTest` +2）。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **358 / 356 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 v3.1.5 发版基线 353 净增 +5）。
  - **【构建与安全核验确认】**：`tools/release-apk.ps1` 端到端通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Velora-v3.1.6-public.apk`（`124,518,172` bytes / 118.75 MiB，SHA-256 `D43E2C349E33F22DC2FD28D653E0397A3B9AADE00BB5C7A0E116879A7BE1A4FF`）并上传 GitHub Release `v3.1.6`；`tools/check_16kb_alignment.py` 显示 6 个 arm64 库 OK，仅已知百度导航库 `libapp_BaiduNaviApplib.so` 为 4 KB（既有 SDK 边界，未变）。
  - **【未验证】**：真机导航中复合车道分支分色的实际观感（浅色/深色、360dp 窄屏、`FORK_BOTH` 宽画布、置灰分支强光可读性）与真实导航下新 `resName` 变体样本待真机/路试确认。
- **发版**：版本号升至 3.1.6 / 45，已提交、推送 `main` 与 tag `v3.1.6`，公开包上传 GitHub Release `v3.1.6`。

### 4.8 v3.1.7（versionCode 46）修复「到达进入目的地」错误播报文案（2026-12-19，tag `v3.1.7`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`tools/release-apk.ps1` 签名核验并发布 GitHub Release `v3.1.7`；真机/实机听感【未验证】）。
- **背景**：高德端已修复「到达进入目的地」错误播报，用户转达高德经验并确认方案后同步到百度端；百度精简播报 `navVoiceCue` 对 `ARRIVE` 套用通用模板时把 `到达` + `进入` + `roadName=目的地` 拼成错误文案。
- **实际改动**：
  1. `data/tts/NavVoiceText.kt`：`navVoiceCue` 在通用模板前特判 `turn.maneuver == NavManeuver.ARRIVE`，固定 `road="目的地"`、文案 `前方${spokenM}米，到达目的地`、key `turn|ARRIVE|目的地|${node}`；保留 `arrived > reroute > turn` 优先级、`resolveVoiceDistance` 节点、`maneuverText(ARRIVE)=="到达"` 与 `nav.arrived` 的「已到达目的地」分支。
  2. `data/tts/VoiceConfig.kt`：`BaiduTtsTextSanitizer.sanitize` 精确替换「到达进入目的地」→「到达目的地」，覆盖百度原生 TTS 回调，不影响普通「进入{道路名}」。
  3. 单测 +3 条：`NavVoiceTextTest` +2（ARRIVE 固定文案/节点/key、arrived 优先于 stale ARRIVE turn），`VoiceConfigTest` +1（原生清洗边界）。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **361 / 359 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 v3.1.6 发版基线 358 净增 +3）。
  - **【构建与安全核验确认】**：`tools/release-apk.ps1` 端到端通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Velora-v3.1.7-public.apk`（`124,518,172` bytes / 118.75 MiB，SHA-256 `9E3524ADD06E8416F5717428F6EDD82C110DBD72130F5FD171789E2C8573194D`）并上传 GitHub Release `v3.1.7`；`tools/check_16kb_alignment.py` 显示 6 个 arm64 库 OK，仅已知百度导航库 `libapp_BaiduNaviApplib.so` 为 4 KB（既有 SDK 边界，未变）。
  - **【未验证】**：真机导航到达播报听感与百度原生模式下 SDK 实际是否下发「到达进入目的地」待真机确认。
- **发版**：版本号升至 3.1.7 / 46，已提交、推送 `main` 与 tag `v3.1.7`，公开包上传 GitHub Release `v3.1.7`。

### 4.9 v3.1.8（versionCode 47）搜索排序 CE-006 加固与三向掉头车道伴随分支优选（2026-12-20，tag `v3.1.8`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`tools/release-apk.ps1` 签名核验并发布 GitHub Release `v3.1.8`；真机搜索复测与三向掉头车道实景【未验证】）。
- **背景**：跨端台账 CE-006（高德 M16 `251b83c`）记录搜索排序被同名公交站/编号出入口与标点差异干扰；主开发回归复核临时接手期改动时，进一步发现 `NUMBERED_ENTRANCE_INTENT` 正则缺左右边界会误伤「3M口腔诊所」「360口腔医院」「Nike口碑店」「e口岸大厦」、`AUXILIARY_INTENT_TOKENS` 缺「巴士」、连字符子点判断未判 `compact(q).isNotEmpty()`，以及 `LaneGuide` 三向掉头车道 `UTURN_COMBO` 机械取首个非掉头方向可能丢弃推荐分支，遂一并修补发版。
- **实际改动**：
  1. **搜索排序 CE-006 加固与边界收口**（`data/search/SearchRanking.kt`、`SearchRankingTest.kt`）：
     - 新增 `compact()` 标点无关匹配，用于 `categoryTier` / `specificBucket` / `tightnessGroup` 与连字符子点判断（并补 `compactQ.isNotEmpty()` 防纯标点查询误判，显示名不变）；
     - `AUXILIARY_NAME_CONTAINS` 增加「公交站」、`AUXILIARY_TAG_KEYWORDS` 增加「公交站/公交/巴士」、`AUXILIARY_INTENT_TOKENS` 补齐「巴士」豁免；
     - `NUMBERED_ENTRANCE_INTENT` 收紧为带左右边界的 `(?<![a-z])(?:\d+[a-z]?|[a-z]\d*)(?:号)?(?:出入口|口)(?=$|[()（）\[\]【】\-－—·•、/\s东南西北])`，覆盖 `1号口`/`2口`/`A口`/`B1口`/`1号出入口` 同时不误伤「厦门」「汉口」「3M口腔诊所」「360口腔医院」「Nike口碑店」「e口岸大厦」；
     - 新增 `TransitMode`（地铁/轨道 vs 公交/巴士）错配降权（具体查询第 5 档 + 分类排序在距离前惩罚）；
     - 单测 +3（含医疗/商业地标防误伤与「巴士」/纯标点边界断言），既有 Q-30/昆山南/厦门北站/澳门测试不回归。
  2. **三向掉头组合车道伴随分支优选**（`ui/component/LaneGuide.kt`、`LaneGlyphTest.kt`、`LaneDrawableMapper.kt`）：
     - 新增 `resolveUturnCompanionDirection(dirs, recommendedDirections)` 供 `resolveHighlightedLaneBranches` 与 `LaneVectorIcon` 共享：在 `UTURN_COMBO` 含 3+ 方向（如 `straight_left_around` 推荐 `STRAIGHT`、`right_around_left` 推荐 `RIGHT`）时优先选取非 `UTURN` 的推荐方向作为伴随分支，避免丢弃主推荐方向；无推荐时回退既有首个方向。同步修正 `LaneDrawableMapper.kt` 注释 `(v3.1.6+)` 并新增 +1 单测。
  3. **跨端台账与文档收口**：`CROSS_END_REGISTRY.md` 更新 Baidu 列（`CE-005` / `CE-007` / `CE-008` 标为 `不适用` 并注明代码核实原因，`CE-006` 更新为 `v3.1.8` 提交）。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **365 / 363 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 v3.1.7 发版基线 361 净增 +4：`SearchRankingTest` +3、`LaneGlyphTest` +1）。
  - **【构建与安全核验确认】**：`tools/release-apk.ps1` 端到端通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Velora-v3.1.8-public.apk`（`124,518,172` bytes / 118.75 MiB，SHA-256 `E3DF1076A8CD6BB0577C2C2B201B8C333DE555D60887B0B0206CB06E21419F08`）并上传 GitHub Release `v3.1.8`。
  - **【未验证】**：真机搜索排序复测（标点、公交站、编号出入口、地铁/公交错配与商业地标样本）与真机导航三向掉头车道观感均仍为【未验证】。

### 4.10 v3.1.9（versionCode 48）搜索排序 CE-009 加固、CE-010 核销与仓库旧账清仓（2026-12-20，tag `v3.1.9`）

- **状态**：`代码已修改，等待验证`（CE-009 已通过双端单测、`tools/release-apk.ps1` 签名核验并发布 GitHub Release `v3.1.9`；搜索排序真机复测【未验证】；同期用户真机确认通过复合车道分支高亮、到达播报与 12 月初 5 组老项）。
- **背景**：跨端台账新增 `CE-009`（分类排序未降权地铁编号出入口、附近分类半径 5 km 过窄）与 `CE-010`（到达后 4 秒硬计时掐断播报）；核对百度源码发现 `specificBucket` 已先判错配，但分类排序确需补地铁出入口降权与 50 km 附近半径，`CE-010` 因百度无到达后自动退出定时器而不适用。同时经用户批准集中清理废弃旧目录/旧分支/旧 tag 并销账过时文档条目。
- **实际改动**：
  1. **搜索排序 CE-009 加固**（`data/search/SearchRanking.kt`、`ui/nav/NavSearchScreen.kt`、`SearchRankingTest.kt`）：
     - 新增 `SearchRanking.NEARBY_CATEGORY_RADIUS_M = 50_000` 并替换 `NavSearchScreen` 原 5 km 附近分类半径，兼顾高速「服务区/收费站」与郊区「换电站/地铁站」召回；
     - 新增 `isCategorySubFacility` 仅对地铁分类（「地铁站」「附近地铁站」）降权编号出入口（含 `1号口(暂未开放)` 等尾括号状态）与附属设施，不误伤「充电」等其他分类下的地库充电站；分类排序前置错配与地铁子设施降权；
     - 新增 +2 条回归单测锁定意图词豁免不遮蔽错配降权、地铁分类压出入口不伤地库充电站与 50 km 常量。
  2. **仓库与历史旧账清理**：删除 `docs/legacy/`、`docs/evidence/`、11 篇 11 月旧分析稿、`backend/`、`prototype/`、`project-docs/archive/EXP_NAV_ACTIVITY.md`、本地旧分支 `exp/nav-activity` 与 `backup/full-audit-20261203`、以及本地临时 tag `v2.9.4-public`；关闭 `Q-11`/`Q-14`/`Q-15`/`O02`，按用户真机反馈销账 `CE-001`/`CE-002` 及 12 月初 5 组老项，并在 `CROSS_END_REGISTRY.md` 更新 Baidu 列。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **367 / 365 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 v3.1.8 发版基线 365 净增 +2：`SearchRankingTest` +2）。
  - **【构建与安全核验确认】**：`tools/release-apk.ps1` 端到端通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Velora-v3.1.9-public.apk`（`124,518,172` bytes / 118.75 MiB，SHA-256 `22017594B4F85DD0659A2F93D244B5416CC0FA8D0A5B3E89D371E78819287C76`）并上传 GitHub Release `v3.1.9`。
  - **【未验证】**：真机搜索排序复测（`Q-30` / `CE-006` / `CE-009`）与全部真实道路/实车项仍为【未验证】。

### 4.11 v3.2.0（versionCode 49）产品更名 `Velora → Vela` 与新图标「D · 仪表弧 2.0」落地（2026-12-21，tag `v3.2.0`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`assembleDebug`、`tools/release-apk.ps1` 签名核验并发布 GitHub Release `v3.2.0`；真机桌面与状态栏图标实机观感【未验证】）。
- **背景**：按 Q-09 产品规划完成品牌更名 `Velora → Vela` 与新图标「D · 仪表弧 2.0」落地，并同步 GitHub 远端仓库重命名为 `zouhhx/Vela-Baidu`；全程严守包名（`com.zouhu.speedlimit`）、签名 SHA-1 与全部本地持久化名零改动红线。
- **实际改动**：
  1. **新图标资产（D · 仪表弧 2.0）**：更新 `ic_launcher_foreground.xml`（`108×108`，圆心 `(54, 57)`、`r=21.5`、`strokeWidth=5.6`，淡轨 `#E8ECF4` + `aapt:attr` 电光蓝线性渐变 `#1E5BFF → #3B82FF` 激活弧与 `r=4.2` 圆心点）、`values/colors.xml` 与 `values-night/colors.xml`（`ic_launcher_bg=#FFFFFF` 固定纯白、`ic_launcher_fg=#1E5BFF`）、`ic_launcher_monochrome.xml`（纯白实线单弧 `6.2` + 圆心点 `4.6`，无淡轨）及原地更新 `ic_stat_velora.xml`（`24×24`，纯白仪表弧 `r=7.6` / `strokeWidth=2.6` + 圆心点 `2.2`，保留文件名）。
  2. **展示层、脚本与文档同步**：`strings.xml` `app_name` → `Vela`；`CruiseService.kt` 通知标题 → `Vela · 巡航中`；`SettingsScreen.kt` 展示名/剪贴板标签/GitHub 链接同步为 `Vela` / `github.com/zouhhx/Vela-Baidu`；`tools/release-apk.ps1` 与 `build.ps1` 产物名同步为 `Vela-v<versionName>-public.apk` / `Vela-preview-debug.apk`；`docs/index.html`、`docs/interactive.html`、根 `README.md` 与 `project-docs/` 热文档同步并关闭 Q-09。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **367 / 365 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过）。
  - **【构建与安全核验确认】**：`assembleDebug` 与 `tools/release-apk.ps1` 均通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Vela-v3.2.0-public.apk`（`124,518,286` bytes / 118.75 MiB，SHA-256 `9533FEEEF99F6607D71C2DC500B9139BCF339C4C485FDBFE12F66F8F4A217FF2`）并上传 GitHub Release `v3.2.0`。
  - **【未验证】**：新图标在真机浅色/深色桌面、主题单色图标及状态栏中的实机观感待实机确认。

### 4.12 v3.2.1（versionCode 50）「小地图 ↔ 全屏大地图」零重绘平滑过渡改造（2026-12-21，tag `v3.2.1`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`assembleDebug`、`tools/release-apk.ps1` 签名核验并发布 GitHub Release `v3.2.1`；真机展开/收回丝滑度与两态观感【未验证】）。
- **背景**：真机实测与截图对比证实，旧版竖屏双 Zoom 反向补偿（小地图 `18.0` 缩 `0.38×` ↔ 大地图 `16.604`）在展开/收回中途跨级切换百度矢量瓦片 LOD，引发路名/POI 两态不一致（如红圈处小地图缺「文成东路」而显校园细楼栋 POI）、文字延迟浮现及两条动画曲线不同步；叠加全屏 `Offscreen + DstOut` FBO 拷贝、`MapEdgeBlur` 瞬断与 `view.map.snapshot()` 全屏 GL 读回，导致展开/收回不丝滑。
- **实际改动**：
  1. **统一 Zoom 与零相机重绘策略**（`ui/screen/MapScreen.kt`、`ui/nav/NavSearchScreen.kt`）：
     - 统一常量 `MAP_DEFAULT_ZOOM = 16.8f`，移除 `HOME_MAP_ZOOM = 18f` 与 `detailMapZoom(homeScale)`；
     - 展开时 0 相机调用；收回时经纯函数 `shouldRestoreHomeCamera` 判稳（未拖动/缩放/旋转/倾斜则 0 调用，仅脏相机时单次 480ms 归中复位 `16.8f` + `overlook=0` + `rotate=0`）；
     - 新增纯函数 `resolveDesiredTraffic` 双向锁定展开与收回过渡态路况开关（展开落稳 `mapSettled` 才开、收回落稳 `homeSettled` 才关）；
     - 移除 `MapEdgeBlur`、`MapEdgeUnionMask` 与 `view.map.snapshot()` 全屏读回链路；归中按钮与退导航复位同步对齐 `MAP_DEFAULT_ZOOM`。
  2. **1:1 纯 GPU 平移 + 零离屏幕布揭示 + `CruiseLayer` 离布局常驻**（`ui/screen/CruiseScreen.kt`）：
     - 对称维护 `mapSettled` 与 `homeSettled`；
     - `MapTransitionLayer` 保持 `TextureMapView` 1:1 全屏尺寸不缩放，仅靠纯 GPU `graphicsLayer` 平移（竖屏 `(+0.31W, -0.31H)`、横屏 `(+0.25W, 0)`，首页按压微缩 `0.985f`），移除全屏 `CompositingStrategy.Offscreen` 与 `BlendMode.DstOut`；
     - 新增 `MapFeatherCurtains`（`colors.bg` `drawWithCache` 缓存渐变幕布 + 同步滑开 + `1 - p²` 淡出 + 落稳卸载）；
     - `CruiseLayer` 改为与 `MapChromeHost` 对称的隐藏态离布局常驻（`layout(0, 0) {}` + `clearAndSetSemantics {}` + `emptyFlow()`，并门控隐藏态严重超速红光脉冲）。
  3. **单测与文档**：`MapExpandPolicyTest.kt` 新增 +3 条单测覆盖 `shouldRestoreHomeCamera`、`resolveDesiredTraffic` 与 `isCruiseLayerVisible`，同步 `DESIGN_SYSTEM.md` 与 `DECISIONS_AND_BOUNDARIES.md`。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **370 / 368 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 v3.2.0 净增 +3）。
  - **【构建与安全核验确认】**：`assembleDebug` 与 `tools/release-apk.ps1` 均通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Vela-v3.2.1-public.apk`（`124,518,286` bytes / 118.75 MiB，SHA-256 `35451888C9F23C81BB6D43A4791329BEF2D3B409D467F4E875E22CC04CF9CA8F`）并上传 GitHub Release `v3.2.1`。
  - **【未验证】**：真机上小地图 ↔ 大地图展开/收回丝滑度、路名与 POI 零跳变、深浅色幕布融合及拖动后收回归位观感待真机实测确认。

### 4.13 v3.2.2（versionCode 51）离线极简自定义底图（`.sty`）与大地图右下角风格切换（2026-12-21，tag `v3.2.2`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`assembleDebug`、`tools/release-apk.ps1` 签名核验并发布 GitHub Release `v3.2.2`；真机自定义底图渲染、切换与进退导航恢复【未验证】）。
- **背景**：百度默认矢量底图商业 POI 图标/文字噪音较多、绿地/水系与道路描边对比偏重，偏离 Vela 极简风格；同时参考高德端大地图右下角按钮规范，需在不增加设置页负担的前提下，支持默认使用极简自定义底图并随时一键切回百度标准底图。
- **实际改动**：
  1. **双套离线 `.sty` 资产与缓存**（`app/src/main/assets/vela_map_{light,dark}.sty`、`data/map/baidu/BaiduMapStyle.kt`）：
     - 基于百度个性化地图编辑器（Studio / Android SDK >= 7.4.1）制作并导出浅色（`1,539,407` B）与深色（`1,380,015` B）两套极简 `.sty`：保留全部道路名/路号牌、国省界及行政区划地名、水系及水系名、火车站/机场/大型景区/地铁站大锚点，关闭商业与细碎设施图标/文字；
     - `BaiduMapStyle.resolve` 产出带 `signature` 的幂等状态；`BaiduMapStyleFiles` 按版本号一次性原子解压至 `filesDir/map_styles/v1/` 并常驻内存路径，启动时 `Dispatchers.IO` 预热。
  2. **持久化与三场景同步**（`SettingsRepository.kt`、`CruiseViewModel.kt`、`DiagReportBuilder.kt`、`MapSceneController.kt`、`MapScreen.kt`、`CruiseScreen.kt`、`NavSearchScreen.kt`）：
     - 持久化 `mapStyle`（默认 `"vela"` 极简自定义，不入设置页），同步覆盖首页小地图、展开大地图与路线预览；
     - 依据 9.0.2 字节码事实，封装 `MapSceneController.applyCustomMapStyle` 将 `setMapCustomStylePath` 与 `setMapCustomStyleEnable(true)` 配对；全程保持 `showMapPoi(true)` 让 `.sty` 分类生效；进入导航强制 `setMapCustomStyleEnable(false)` 交回标准导航日/夜底图；退导航 `resetKey` 连贯执行 `restoreTextureMapController → setMapType(MAP_TYPE_NORMAL) → showMapPoi(true) → applyMapTheme → 重设 .sty + setMapCustomStyleEnable(true)`；
     - 大地图右下角按钮栈对齐为「底图风格 → 实时路况 → 定位回正」（自绘双层叠层菱形图标、仅展开态高亮、左侧同心圆角浮层菜单 `MapStylePopover` 2 档 `极简自定义` / `百度标准`、无 Toast、`BackHandler` 与多路径自动收起保护）。
  3. **单测**：新增 `BaiduMapStyleTest.kt`（+5 条覆盖归一化、2 档选项、浅/深 `.sty` 解析、导航强制关闭及资产文件存在性）并补充 `MapExpandPolicyTest.kt` 对 `CruiseShellSettings.mapStyle` 变更校验。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **375 / 373 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 v3.2.1 净增 +5）。
  - **【构建与安全核验确认】**：`assembleDebug` 与 `tools/release-apk.ps1` 均通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Vela-v3.2.2-public.apk`（`125,472,795` bytes / 119.66 MiB，SHA-256 `3C6B69E4FC6534554D61208BC32C9486FB9534AECB7EAB2C7487940084B94DDF`）并上传 GitHub Release `v3.2.2`。
  - **【未验证】**：冷启动首帧防闪、浅/深色 `.sty` 实机观感、`极简自定义 ↔ 百度标准` 动态切换以及进/退导航底图恢复待真机实测。

### 4.14 v3.2.3（versionCode 52，tag `v3.2.3`）离线 `.sty` 深度清洗与深↔浅切换基座复位加固（2026-12-21）

- **状态**：`已验证解决`（已通过双端单测、`assembleDebug` 与 `tools/release-apk.ps1` 签名核验，**2026-12-21 用户真机实测通过**，已推送 `origin` 并发布 GitHub Release `v3.2.3`）。
- **背景**：`v3.2.2` 与首轮 `v3.2.3` 真机复测确认离线 `.sty` 加载、右下角极简↔标准切换、路线预览、高缩放水系不黑与路名字号链路正常，同时暴露并定位两类样式/切换问题：① 首轮修复高缩放黑河（旧模板水系 `field 7` `MapRes/water1/2/3`）、路名字号偏大（`24–26`）与深色桥涵残留日间配色（`#D3DDF0/#ADBDD8`）；② 二轮真机复测发现浅→深→浅回切后「朝阳中路」下方两条短条卡死深色 `#415168`（旧模板在 `z=16/17` 缺失 `60529, 61728–61734, 71553` 导致回退原生 `mode_1`/`mode_21`，且开着自定义样式直接深切浅时基座未从 `mode_21` 复位回 `mode_1`），以及极致放大下「长江中路」路口出现未改色的亮绿中央分隔带/三角岛（`fid=501723` 顶面 `#A2DBBE`+白缘、`501778/501785/61848–61949` 纯色 `#A8EDC1`，且深色版同样残留白天亮绿）。
- **实际改动**：
  1. **幂等 `.sty` Protobuf 清洗脚本**（`tools/patch_map_styles.py`、`app/src/main/assets/vela_map_{light,dark}.sty`）：
     - 剥离浅/深各 12 处水系 `field 7`（`MapRes/water1/2/3`）并对齐 6 处模板残余蓝水色；将浅/深路名字号 `22–36` 收拢至 `18–21`；压暗深色桥涵多边形（`61203, 504181–504188` → `#222832/#2E3644`）与亮白设施线（`#2A3342/#1E2530`）；
     - 按严格升序 `fid` 补齐两套 `.sty` 中 `z=14–17` 缺失的 36 处通道/次级线及 `z=19` 立体隔离带 `501723` 定义（彻底脱离原生 `mode_1`/`mode_21` 回退）；
     - 按方案 A 将高缩放精细路面绿化隔离带与三角岛（`501723` `t6`、`501778/501785/61848–61949/502438/503675–503676` `t5`、`501716` `t4`）统一调柔和为低饱和灰绿 `#DCE6DD`（浅色，路缘 `#DCE1E8`）/ `#1F2A24`（深色，路缘 `#2C323E`）。
  2. **深↔浅切换时序加固**（`MapSceneController.kt`、`MapScreen.kt`）：`MapSceneController.applyMapTheme` 新增 `forceBrowseTheme`（仅非导航态使用），调用 `forceSetMapThemeScene(themeId, 0, Bundle())` 绕过 `MapController.setMapTheme` 同值短路；`MapScreen.applyEffectiveMapStyle` 在浏览态发生浅↔深切换且自定义样式已开启时，先 `setMapCustomStyleEnable(false)` → 强制复位底层基座主题 → 再重新启用目标 `.sty`（不影响导航态 `NAV-13` 零顿挫路径）。
  3. **自动清缓存与二进制回归单测**（`BaiduMapStyle.kt`、`BaiduMapStyleTest.kt`、`app/build.gradle`）：`CACHE_VERSION` 升至 `3`（覆盖安装自动清旧缓存）；新增 +4 条二进制 `.sty` 断言（较 v3.2.2 净增 +4）锁定黑河零残留、路名字号 `<= 21`、深色桥涵压暗、中低缩放缺失 `fid` 升序补全与高缩放绿化隔离带/三角岛柔和绿。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **379 / 377 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 v3.2.2 净增 +4）。
  - **【构建与安全核验确认】**：`assembleDebug` 与 `tools/release-apk.ps1` 均通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出本地复测包 `Vela-v3.2.3-public.apk`（`125,472,795` bytes / 119.66 MiB，SHA-256 `EF3B73790DA281DB229AB2C6FA54814DE1E72FED2324DD21444BA4511A4008FC`）。
  - **【真机确认（2026-12-21）】**：用户覆盖安装 `Vela-v3.2.3-public.apk` 真机实测通过——高缩放水系纯色不黑、路名字号紧凑、深色桥涵压暗、浅→深→浅来回切换无残留深条，以及高缩放路口绿化分隔带与三角岛柔和灰绿观感全部正常。

### 4.15 v3.2.4（versionCode 53，tag `v3.2.4`）Compose 离布局隐藏动画停转与根部导航态低频隔离（2026-12-22，登记 `CE-011`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`assembleDebug` 与 `tools/release-apk.ps1` 签名核验，已推送 `origin` 并发布 GitHub Release `v3.2.4`；真机【未验证】）。
- **背景**：对照 Google 官方 `jetpack-compose-performance` 7 类规范体检源码，发现两处可轻量根治的主线程空转点：① 展开大地图或导航时，`CruiseLayer` 离布局常驻（`layout(0, 0) {}`）并冻结了状态流，但未将 `visible` 透传进 `CruiseContent`，导致未锁速呼吸（`rememberSearchingBreathAlpha`）、严重超速闪烁（`rememberSeverePulseAlpha`）、黄闪（`rememberFlashingAlphaState`）及红绿灯 250ms 倒计时协程在不可见态持续空转；② `CruiseScreen` 根部直接订阅全量 1Hz `navSource.state`，但根部仅需低频 `route` 与 `fullView`。
- **实际改动**：
  1. **隐藏主页层停转无限动画与 250ms ticker**（`SpeedGauge.kt`、`TrafficLightCapsule.kt`、`CruiseScreen.kt`）：`SpeedGauge` 新增 `animateInfinite: Boolean = true`（`shouldRunSeverePulse` / `shouldRunSearchingBreath`）；`TrafficLightCapsule` 新增 `active: Boolean = true`（`shouldRunTrafficLightTicker` / `shouldRunTrafficLightFlash`，不可见时取消 250ms 循环但不清空 `rows` 避免收回闪烁）；`CruiseLayer` 将 `visible` 透传进 `CruiseContent` → `GaugeWithSign` → `SpeedGauge` 及横/竖屏 3 处 `TrafficLightCapsule`。
  2. **根部导航态低频隔离**（`CruiseScreen.kt`）：新增 `CruiseShellNavState(route, fullView)` 经 `distinctUntilChanged()` 供根部传给 `MapTransitionLayer`；移除 `MapChromeHost` 的 `nav` 参数，将全量 `navSource.state` 订阅下沉至 `AnimatedVisibility(visible = navActive)` 内按需订阅。
  3. **单测、版本与台账**（`MapExpandPolicyTest.kt`、`app/build.gradle`、`CROSS_END_REGISTRY.md`）：新增 +2 条单测锁定低频投影与隐藏态动画/ticker 停转；`app/build.gradle` 升至 `3.2.4 / 53`；在 `CROSS_END_REGISTRY.md` 新增 `CE-011` 通知其他端排查。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **381 / 379 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 v3.2.3 净增 +2）。
  - **【构建与安全核验确认】**：`assembleDebug` 与 `tools/release-apk.ps1` 均通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出本地签名包 `Vela-v3.2.4-public.apk`（`125,472,795` bytes / 119.66 MiB，SHA-256 `F8C2D67EBBB539D467595600C06B8E9EA19E512C0A428C9E75D39670B9F3BF79`）。
  - **【未验证】**：真机运行表现待后续顺路确认（纯性能隔离与动画门控，无视觉/交互口径变更）。

### 4.16 v3.2.5（versionCode 54，tag `v3.2.5`，代码提交 `99aa0cc`）实车导航路测专项修补：HTTP 电子眼前方门控与导航路线匹配、高速提前刷新与隐藏导航态自绘蓝点（2026-12-22，登记 `CE-012`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`assembleDebug` 与 `tools/release-apk.ps1` 签名核验，已推送 `origin` 并发布 GitHub Release `v3.2.5`；真实道路与真机【未验证】）。
- **背景**：2026-12-22 用户十几公里真实道路导航路测（`horizon=EXPIRED`、`ap=0`，顶部测速横条完全依赖 HTTP `/api_cruise`）暴露 3 类问题：① 顶部横条出现已过电子眼距离反向增长（245m → 393m，系 `PassedCameraTracker` Path B `120 m` 上限 + 无前方半球门控）、多分支岔路串道与 60/80 错配（`/api_cruise` 多候选 `routes` 盲取首条且 25 点长轨迹拖尾）、以及 80 km/h 下 30s 刷新造成 667m 盲区；② 拐弯时百度 60fps 3D 三角车标下方露出滞后跳动的圆圈阴影（进入导航未移除自绘 1Hz 2D 蓝点 `markerHolder`）；③ 左下角 HUD 与原生测速气泡重叠及单指拖离气泡消失经字节码核查确认属 C++ 引擎行为与 `setCarIconOffsetForNavi` 副作用边界，按用户拍板维持现状。
- **实际改动**：
  1. **前方半球门控与远端 Path B 淘汰**（`PassedCameraTracker.kt`）：移除 Path B `120 m` 初始距离上限、后向锥角收至 `120°`；新增 `isBehindMovingVehicle()`（行驶中带有效航向时，距车 `> 35 m` 且后向夹角 `≥ 115°` 的单点电子眼不选作 `nearest`，区间起终点 `rawType == 5/9` 严格豁免）。
  2. **导航态激活路线透传、多候选择优、走廊过滤与轨迹收紧**（`CoordUtil.kt`、`BaiduDtos.kt`、`BaiduMappers.kt`、`SpeedLimitProvider.kt`、`MergedBaiduProvider.kt`、`AppGraph.kt`、`CruiseScreen.kt`、`BaiduCruiseProvider.kt`）：新增 `CoordUtil.bd09ToGcj02` 与 `BaiduStep.path`；导航态透传 `shellNav.route` 经 `AppGraph`（支持 AK 切换重放与退出清空）进 `BaiduCruiseProvider`，在 `BaiduMappers.toRoadData` 中对多候选 `routes` 按 `steps[].path` 走廊命中率与平均距离择优，过滤偏离导航路线走廊的岔路电子眼（单点 `45 m` / 区间 `60 m`），并将 `point_list` 轨迹窗由 `25` 收紧至 `12` 点。
  3. **高速提前刷新**（`CruiseRequestPolicy.kt`）：行驶中新增 `elapsed >= 15s && distance >= 350m` 早刷条件（80 km/h 盲区由 667 m 压半至 ~350–444 m，120 km/h 封顶 4 次/分，静止 0 请求与 `302` 15 分钟退避不变）。
  4. **导航态隐藏自绘 1Hz 浏览蓝点**（`MapScreen.kt`，登记 `CE-012`）：新增 `shouldShowBrowseCarMarker(!navActive && hasPosition && hasTarget)`，`navActive == true` 时移除 `markerHolder` 仅留百度原生 3D 车标，退出导航自动重建恢复。
  5. **单测、版本与文档**（`PassedCameraTrackerTest.kt`、`BaiduMappersTest.kt`、`CruiseRequestPolicyTest.kt`、`BaiduCruiseProviderLifecycleTest.kt`、`MapExpandPolicyTest.kt`、`app/build.gradle`、`CROSS_END_REGISTRY.md`）：净增 +8 条单测；`app/build.gradle` 升至 `3.2.5 / 54`。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **389 / 387 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 v3.2.4 净增 +8）。
  - **【构建与安全核验确认】**：`assembleDebug` 与 `tools/release-apk.ps1` 均通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出本地签名包 `Vela-v3.2.5-public.apk`（`125,472,795` bytes / 119.66 MiB，SHA-256 `91CA67F31CCEAD6C965F649C154808AFD7AA8C9C6B0957EEC88F78711D38000C`）。
  - **【未验证】**：全部真实道路表现（顶部测速横条消除反向增长/岔路串道与缩短盲区、高架/地面 2D 正叠天然边界、以及实车拐弯 3D 车标下方无滞后圆圈与退导航恢复蓝点）均待用户安装 `Vela-v3.2.5-public.apk` 实车复测。

### 4.17 v3.2.6（versionCode 55，tag `v3.2.6`，代码提交 `7ab3f2e`）巡航车道尺寸放大、1 Hz 本地跨路口推进与转弯换路刷新（2026-12-23，登记 `CE-013`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`assembleDebug` 与 `tools/release-apk.ps1` 签名核验，已推送 `origin` 并发布 GitHub Release `v3.2.6`；真机观感与真实道路【未验证】）。
- **背景**：2026-12-23 用户在真实道路巡航实测（`v3.2.5`）反馈：① 巡航态车道卡片过小（SM-S9210 360×780dp 实测白卡仅 `43×36–40dp`、箭头净高 `21dp`，根因为 `CruiseScreen.resolveCruiseLowerMetrics` 的 `tightBelow = belowHeight < 225.dp` 将 `belowHeight ≈ 205dp` 单组件页面一刀切压入 `COMPACT`）；② 巡航车道存在驶入新路延迟 50–100m/十几秒才出现、驶入下一条路仍挂旧车道、同路中途消失又重现三类稳定性问题（根因为 `BaiduMappers.selectCruiseLanes` 丢弃后续路口坐标、`BaiduCruiseProvider` 1Hz 更新只算电子眼不算车道、城市低速死锁 30s 刷新且拐弯不触发重查、以及多候选 `routes` 盲取首条）；③ 同时核查切后台 30–60s 回前台速度短暂归零问题，日志精确证实 `14:55:28 → 14:56:03` 后台 35.5s 零定位回调与三星 MARs 管控，属系统电源策略叠加 5.5s 陈旧速度保护，按用户确认不动代码。
- **实际改动**：
  1. **巡航车道放大与分档修复**（`CruiseScreen.kt`、`LaneGuide.kt`，登记 `CE-013`）：按用户拍板保持现有白底黑图标独立卡片样式；修正 `resolveCruiseLowerMetrics` 分档不再仅因 `belowHeight < 225dp` 误压单/双组件入 `COMPACT`，将竖屏三档放大至 `68×58 / 58×50 / 48×42 dp`（极限并发+矮屏 `42×38 dp`）、横屏调至 `48×42 dp`，`LaneGuide` 非内嵌箭头占格比由 `0.59f` 提至 `0.64f`（导航态 `embedded = true` 未动）。
  2. **1 Hz 本地车道推进与过线/转弯淘汰**（新增 `domain/engine/CruiseLaneTracker.kt`、`BaiduMappers.kt`、`BaiduCruiseProvider.kt`）：`BaiduMappers.extractCruiseLaneSegments` 保留整条路线所有前方路口 `show/hide` 坐标与路口航向；`CruiseLaneTracker` 随 1 Hz GPS 本地切换至下一个前方路口（同步放开无电子眼路段 1Hz 更新分支），停止线落到车后（`> 20 m` 且 `≥ 110°`）或转入交叉路（航向偏离 `≥ 65°`）即时清除旧车道，等红灯静止（`speed = 0`）不误消，同路直行单次 HTTP 空 `lane_info` 回包在 `≤ 45 s` 内平滑保持前方未过路口防闪断。
  3. **转弯换路提前刷新、轨迹裁剪与顺向分支择优**（`CruiseRequestPolicy.kt`、`BaiduCruiseProvider.kt`、`BaiduMappers.kt`）：`CruiseRequestPolicy` 新增转弯提前刷新（移动中 `≥ 5 km/h`、`≥ 8 s`、`≥ 40 m` 且航向变化 `≥ 45°`；直行 30s、高速 `15s/350m` 与 `302` 退避不变）；`BaiduCruiseProvider` 轮询检查周期缩至 `2 s` 并新增 `trimTrackAfterTurn` 在大转弯（`≥ 50°`）新路满 3 点后裁剪旧路轨迹；`BaiduMappers.selectCruiseRouteByHeading` 在巡航态按当前车头航向择优多候选路线，并严格拒绝借用交叉支路车道。
  4. **单测、版本与文档**（新增 `CruiseLaneTrackerTest.kt`，更新 `CruiseLayoutMetricsTest.kt`、`CruiseRequestPolicyTest.kt`、`BaiduMappersTest.kt`、`BaiduCruiseProviderLifecycleTest.kt`、`app/build.gradle`、`CROSS_END_REGISTRY.md`）：净增 +10 条单测；`app/build.gradle` 升至 `3.2.6 / 55`。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **399 / 397 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 v3.2.5 净增 +10）。
  - **【构建与安全核验确认】**：`assembleDebug` 与 `tools/release-apk.ps1` 均通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出本地签名包 `Vela-v3.2.6-public.apk`（`125,489,179` bytes / 119.68 MiB，SHA-256 `F063E894D876A31309615E12B93753A8F11BBD05BF73AD7ADAA4EC3512ABD7D4`）。
  - **【未验证】**：S24 真机巡航大尺寸车道视觉观感，以及真实道路上的巡航车道 1 Hz 过路口切换、转弯提前刷新、轨迹裁剪与防闪断表现均待用户安装 `Vela-v3.2.6-public.apk` 实车复测。

### 4.18 v3.2.7（versionCode 56，tag `v3.2.7`，代码提交 `4c56a5f`）导航语音播报专项修复：锁屏保活与音频焦点、精简播报 1A+2A 节奏防打断、多音字 3A（2026-12-24，登记 `CE-014` & `CE-015`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`assembleDebug` 与 `tools/release-apk.ps1` 签名核验，已推送 `origin` 并发布 GitHub Release `v3.2.7`；实车听感、防打断节奏、生僻地名读音与长时锁屏播报均为【未验证】）。
- **背景**：2026-12-24 实车导航使用与同日 `velora-diag` 日志证实（当时运行在默认 `compact` 精简模式、`sdkMode=2`）：① 锁屏 6–26 秒后（`12:25:36 → 12:32:16`、`13:07:07 → 13:07:16`）主线程连 2 秒 `HEARTBEAT` 都被 CPU 休眠/三星 MARs 彻底冻结长达 400 秒，解锁后瞬间恢复；② `NavVoiceText` `0–500 m` 无条件向上虚报档位上限（实测 `314 m → 500 m`、`244 m → 300 m`、`133 m → 300 m`、`51 m → 100 m` 紧接 `50 m`），叠加 `BaiduNavSource.attachVoice` 使用 `collectLatest + speaker.stop()` 硬打断导致路名尾字被掐断，且 `15:15:09` 偶发 `IOException` 断流无重试；③ 「甪直」等生僻地名缺乏读音提示，且百度原生链路剥离 `(pinyin)` 后直接丢弃。按用户拍板严守“全端无超速提示音”铁律，不加测速/超速人声，不动百度原生模板。
- **实际改动**：
  1. **#5 锁屏保活、音频焦点与重试观测**（`BaiduNavSource.kt`、`TtsPlayer.kt`，登记 `CE-015`）：`BaiduNavSource` 在主动导航进行中（`guideActive == true`）持有有限时长 `PARTIAL_WAKE_LOCK`（`Velora:nav-guide`，4 小时上限、仅失效时于心跳续持；`stop()` / `failGuideStart()` / `detach()` 严格释放，巡航期绝不持锁）；宿主 `ON_STOP`/`ON_START` 联动 `guideManager?.onBackground()`/`onForeground()`；`TtsPlayer` 设置 `AudioAttributes(USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, CONTENT_TYPE_SPEECH)` 并申请/按播完、报错、取消与 `stop()` 严格释放 `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`，新增单次 `IOException` 250ms 快重试与轻量 `[TTS]` 埋点。
  2. **精简播报 1A 实距 4 档 + 2A 非打断调度**（`NavVoiceText.kt`、新增 `CompactTtsDispatcher.kt`、`BaiduNavSource.kt`，登记 `CE-014`）：`resolveVoiceDistance` 改为 `1000 / 500 / 200 / 50 m` 四档宽间距并按实距取整；新增纯 JVM `CompactTtsDispatcher` 在 `BaiduNavSource.attachVoice` 替换原 `collectLatest + speaker.stop()`，走 `speakAndWait` 播完当前句、单待播槽覆盖防积压、同转向防连报冷却与 6s 过期丢弃，仅到达/偏航或 `≤100 m` 紧迫新路口立即抢占；百度原生队列与模板零改动。
  3. **多音字与生僻地名 3A 读音引导**（`VoiceConfig.kt`、`NavSpeaker.kt`、`NativeTtsDispatcher.kt`、`TtsPlayer.kt`、`BaiduNavSource.kt`）：`BaiduTtsTextSanitizer` 剥离 `(lu4)` 等拼音标注前先提取 `PolyphonicHint` 经 `NativeTtsDispatcher` 透传；`TtsPlayer` 新增 `formatNumberedPinyin` 与精确整词生僻地名表（含「甪直」「甪里」「浒墅关」「六安」「莘庄」等），在 `user` 指令追加读音引导且自动与词表去重。
  4. **单测**（新增 `CompactTtsDispatcherTest.kt`，更新 `NavVoiceTextTest.kt`、`TtsStyleInstructionTest.kt`、`VoiceConfigTest.kt`、`NativeTtsDispatcherTest.kt`）：净增 +8 条单测。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **407 / 405 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 `v3.2.6` 基线 399 / 397 净增 +8）。
  - **【构建与安全核验确认】**：`assembleDebug` 与 `tools/release-apk.ps1` 均通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出本地签名包 `Vela-v3.2.7-public.apk`（`125,489,179` bytes / 119.68 MiB，SHA-256 `992B62A6673D4B07FD517A97378BF54C11E2641D6A101B66088B986ED3FEDCCC`）。
  - **【未验证（等待真机 / 实车路测）】**：精简播报 4 档节奏与连续路口不掐断路名的实车听感、MiMo-V2.5-TTS 对「甪直」等生僻地名 `user` 提示的实听服从度，以及锁屏导航 1–3 分钟以上在三星 S24（配合系统电池“不受限制”）上的持续播报稳定性均待装包实车复测。

### 4.19 v3.2.8（versionCode 57，tag `v3.2.8`，代码提交 `53da13b`）导航车道中途消失修复、高架桥下观测与多候选限速择优、巡航静止航向保持（2026-12-25，登记 `CE-016`）

- **状态**：`代码已修改，等待验证`（已通过双端单测、`assembleDebug` 与 `tools/release-apk.ps1` 签名核验，已推送 `origin` 并发布 GitHub Release `v3.2.8`；实车表现【未验证】）。
- **背景**：2026-12-25 实车导航/巡航日志与 14:00 截图定位出 3 项可改进问题：① `13:59:52` 百度 SDK 正常下发长江中路 × 第二大道 4 车道，但 `14:00:03` 距庆丰西路跨越 ~1.5 km 时转向预览图标从 `STRAIGHT` 切换为 `RIGHT`，触发 `BaiduNavSource.onGuideInfoUpdate` 的 `maneuverChanged` 强行将 `lanes` 清空长达 59 秒（精确复现 14:00 截图）；② 高架桥下地面行驶时纯 2D HTTP `/api_cruise` 缺乏高程与桥上/桥下观测日志，且 2D 重叠的高架/地面多候选未利用导航引擎已知道路限速择优；③ 巡航等红灯静止（`speed=0`、`hasBearing=false`）时 `selectCruiseRouteByHeading` 直接回退 `routes[0]`。
- **实际改动**：
  1. **P0 修复导航车道中途消失**（`BaiduNavSource.kt`，登记 `CE-016`）：抽出纯函数 `resolveNavGuideTurnUpdate`，移除 `onGuideInfoUpdate` 按 `maneuverChanged` 抢清 `lanes` 的逻辑，车道显隐交还 `onLaneInfoUpdate(SHOW/UPDATE/HIDE)` + 偏航 + 到达 + 退导航；`info.roadName` 为空时优先保留上帧转向路名再回退 `currentRoad`；`[LANE]` 日志追加 `parsed=` 计数。
  2. **P1 高架桥下观测与导航态多候选限速相容择优**（`BaiduNavSource.kt`、`AppGraph.kt`、`SpeedLimitProvider.kt`、`MergedBaiduProvider.kt`、`BaiduCruiseProvider.kt`、`BaiduMappers.kt`）：接入 `IBNaviListener.onMainSideBridgeUpdate` 只读 `[BRIDGE]` 日志与 `BaiduCruiseProvider` 去重 `[CAM]` 日志（记录候选路线限速与 `navLimit`）；导航态 `onSpeedUpdate` 道路限速经 `AppGraph` 透传至 `BaiduMappers.selectRoute`，当 2D 走廊内存在紧密重叠（`meanDist ≤ 25 m`）的高架/地面多候选时优先避开与当前道路限速明显冲突（`≥ navLimit + 20 km/h`）的高架候选（不惩罚低限速相机，不改变分叉走廊占比主判定）。
  3. **P1 巡航静止航向保持**（`BaiduCruiseProvider.kt`、`BaiduMappers.kt`）：`BaiduCruiseProvider` 保留 90 秒内最近一次有效移动航向（`≥ 1.5 m/s`），在等红灯静止刷新时继续辅助 `selectCruiseRouteByHeading` 择优顺向路线。
  4. **单测与发版**（`NavMappersTest.kt`、`BaiduMappersTest.kt`、`BaiduCruiseProviderLifecycleTest.kt`、`app/build.gradle`、`CROSS_END_REGISTRY.md`）：净增 +7 条单测；`app/build.gradle` 升至 `3.2.8 / 57`。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **414 / 412 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 `v3.2.7` 基线 407 / 405 净增 +7）。
  - **【构建与安全核验确认】**：`assembleDebug` 与 `tools/release-apk.ps1` 均通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出本地签名包 `Vela-v3.2.8-public.apk`（`125,505,563` bytes / 119.69 MiB，SHA-256 `F8F043DA411B2DAB274738EF85217C437B5992D644BD07046AEB350EFF415BAE`）。
  - **【未验证（等待真机 / 实车路测）】**：导航长直路段途经中间红绿灯不误消车道、高架桥下 `[BRIDGE]`/`[CAM]` 日志与多候选限速择优效果、以及巡航红灯静止顺向择优表现均待实车复测。

### 4.20 v3.2.9（versionCode 58，tag `v3.2.9`，代码提交 `2a0b40d`）导航顶部一体化引导卡单行扁平紧凑化与车道退场防闪空（2026-12-26，登记 `CE-017`）

- **状态**：`已验证解决`（已通过双端单测、`assembleDebug`、`tools/release-apk.ps1` 签名核验，并经 2026-12-26 用户装包真机预览确认满意；已推送 `origin` 并发布 GitHub Release `v3.2.9`）。
- **背景**：v3.2.8 导航顶部一体化引导卡的最上层转向区将距离与路名上下两行堆叠（单行 `84dp`、折两行 `104dp`），右侧大面积留白而纵向占地过大，叠加 `60dp` 车道托盘与 `60dp` 测速条后总高达 `205–225dp`，压迫 2D 地图前方路面与路口视野；同时车道层 `AnimatedVisibility` 退场时直接传空列表存在收起瞬塌隐患。
- **实际改动**：
  1. **转向层单行横向扁平重构**（`ui/nav/NavHud.kt`，登记 `CE-017`）：新增 `NavCompactTurnRow`、`NavTopCardSpec`、`resolveNavTurnRowMetrics` 与 `estimateNavTopCardHeightDp`，将最上层改为 `56dp` 恒定高度单行横向排布（左箭头 + 距离数值/单位基线对齐 + 路名 `weight(1f)` 单行省略）；按可用宽度与系统字体缩放切 `REGULAR`（`38dp` 箭头 / `32sp` 距离 / `17sp` 路名，≥8 字微收 `15.5sp`）与 `COMPACT`（`34dp` 箭头 / `28sp` 距离 / `15sp` 路名）两档，优先保距离完整且长路名绝不折行撑高。
  2. **车道条/测速条克制收紧与退场防闪空**（`ui/nav/NavHud.kt`）：保留嵌入式车道 `44×46dp` 单格、图标占比、推荐高亮与分支分色不变，仅收紧托盘垂直内边距至 `5dp`（总高 `56dp`）；保留测速条 `36dp` 限速圆牌、`20dp` 相机图标、`15sp` 文案、`19sp` 距离与红粉底色不变，最小高度收至 `48dp`（垂直内边距 `6dp`）；整卡外圆角微调为标准 `SlmShapes.lg (20dp)`；三层 `AnimatedVisibility` 均缓存最后非空内容（`renderedTurn`/`renderedLanes`/`renderedBanner`），全开总高由 `205–225dp` 降至 `161dp`。
  3. **单测、版本与文档**（`NavHudFormatTest.kt`、`app/build.gradle`、`DESIGN_SYSTEM.md`、`ARCHITECTURE.md`、`PRODUCT_REQUIREMENTS.md`、`CROSS_END_REGISTRY.md`）：净增 +4 条单测；`app/build.gradle` 升至 `3.2.9 / 58`。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **418 / 416 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 `v3.2.8` 基线 414 / 412 净增 +4）。
  - **【构建与安全核验确认】**：`assembleDebug` 与 `tools/release-apk.ps1` 均通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出本地签名包 `Vela-v3.2.9-public.apk`（`125,505,563` bytes / 119.69 MiB，SHA-256 `9D6D9CAEEC5DF48A4F5084CD116081220768455033D2E70E3CDABF55D04BACF6`）。
  - **【真机确认（2026-12-26）】**：用户装包真机查看顶部导航卡布局、尺寸比例与观感并明确确认满意。

### 4.21 已提交、未发版预览（`0a21b5f`）：导航「自动」双近景自适应视角策略与轻触中止归位（2026-12-28，未推送/未发版，登记 `CE-018`）

- **状态**：`代码已修改，等待验证`（已作为本地预览基线提交 `0a21b5f`，双端单测与 `assembleDebug` 预览包已通过；未推送、未打 tag、未发版，真实导航/实车仍待用户装包验收）。
- **背景与实测标定**：用户 2026-12-28 夜间实车截图证实百度标准矢量底图在足够近的 `mapLevel` 下可完整绘制多车道分道虚线、双白实线、导流带、斑马线与立交结构，但百度原生黑盒 `setAutoScale(true)` 经常自动拉回低细节远景。直接解析 `BaiduMapSDK_Map-Navi:9.0.2` 内置 `mode_1/navimap.sty`（白天）与 `mode_21/navimap.sty`（夜间）确认 `lvl[20]`（`zoom >= 20.0f`）为 444 个精细路面要素与 64+ 条车道标线的硬起跳门槛；结合两张同路段实车截图像素倍率（`1.76–1.80×`，`+0.82~0.85` 级）与百度 Mercator 分辨率反演，标定宽近景参考 ≈ `20.0f`、近近景参考 ≈ `20.8f`（距 `NAV_MAX_SCALE_LEVEL_GUIDE = 21` 留 `0.2` 余量）。
- **实际改动**：
  1. **双近景迟滞状态机与插值**（`NavCameraConfig.kt`）：新增 `AUTO_ZOOM_WIDE_CLOSE = 20.0f`、`AUTO_ZOOM_NEAR_CLOSE = 20.8f`、`AutoCameraTier`、`AutoNavCameraController`、`effectiveTargetZoom`、`interpolateAutoZoom`、`needsAutoZoomReconcile` 及 `resolveReturnZoom(..., activeAutoZoom)`；速度迟滞 `45/65 km/h`、路口距离迟滞 `260/320..450 m`、`0.6s`（路口，≤200m 豁免 4s 冷却）/ `2.0s`（低速）/ `2.5s`（高速）防抖 + `4.0s` 冷却；保留持久化键 `nav_camera_height` 与 4 档设置不变，不引入 HD 授权、路口放大图或 3D 建筑。
  2. **轻量步进与手势/总览/回正协同**（`MapSceneController.kt`、`BaiduNavSource.kt`、`MapScreen.kt`、`CruiseScreen.kt`）：`MODE_AUTO` 始终关闭百度黑盒 `setAutoScale(false, 0)`，以 `650ms` SmoothStep（每 `50ms` 调纯内存 `updateNaviFixedZoomStep(zoom)`，尾帧调 `applyNaviCameraHeight` 并打 `[CAM]` 实测 `level`/`overlook`）在 `20.8f ↔ 20.0f` 间平滑切换，带精准到点预约与 `heartbeat` 兜底；手势拖离或「总览」立即让权，「回正」与退出「总览」精准锚定当前活跃双近景档位。
  3. **时序审查与最小归位修补**（`NavCameraConfig.kt`、`BaiduNavSource.kt`）：核查确认回正滑行 340ms 期间原生 `isNavBrowseStatus()` 仍为 `true`（不会被 `onNavBrowseStateChanged(false)` 并发写相机，保持现状）；但识别出自动缩放步进途中用户轻触屏幕（`ACTION_DOWN` 调 `onUserNavGestureStarted()` 取消动画但未拖离触发回正）会导致控制器已切新档而相机永久卡在中间缩放值，已补充 `needsAutoZoomReconcile(appliedAutoZoom, decision.tier)` 在恢复锁定时平滑补完归位。
  4. **单测**（`NavCameraConfigTest.kt`）：净增 +6 条 JVM 单测。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **424 / 422 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 `v3.2.9` 主线 418 / 416 净增 +6）。
  - **【构建确认】**：`assembleDebug` 通过，预览包 `<工作区>/Velora-Baidu/app/build/outputs/apk/debug/app-debug.apk` 就绪（不外发；已提交本地预览 `0a21b5f`，未推送/未发版）。
  - **【未验证（等待实车验收）】**：城市低速、路口、快速路/高速、白天/夜间及手动总览后回正的真实道路观感、详细车道保持与 `650ms` 步进平滑度均待用户装包实测。

### 4.22 v3.2.10（versionCode 59，tag `v3.2.10`）双近景自动视角发版、搜索召回/回顶、车标平滑、TTS 超时离线兜底与分阶段日志、巡航降频及车道持续显示（2026-12-29）

- **状态**：`代码已修改，等待验证`（含 §4.21 双近景自动视角 `0a21b5f` 一并正式发版；双端 460 条单测、`tools/release-apk.ps1` 签名与安全核验全绿；搜索召回已真机确认，其余实车表现待装包路测验证）。
- **实际改动**：
  1. **搜索召回、排序与列表刷新**（`NavSearchScreen.kt`、`SearchRanking.kt`、`SearchDiag.kt`）：≥2 字非分类输入联想并行 `PoiCitySearch(scope=2, pageCapacity=20, setCenter, extendChildPoi=true)` 与 `SuggestionSearch`（350ms 防抖）；`SearchRanking` Bucket 2 新增 `isSubstantialQuerySubmatch` 防止 2 字泛品牌词反超官方别名匹配；`NavSearchScreen` 列表 `LazyColumn` 在 `publish()` 与清空时自动 `requestScrollToItem(0)` 修复 Compose key 锚定误滚动；新增 `[SEARCH]` 脱敏诊断日志。
  2. **巡航/浏览态车标纯显示层平滑**（`BrowseCarMarkerSmoother.kt`、`MapScreen.kt`）：仅在显示层以 `withFrameNanos` 做线性 BD-09 补间（`0.8–200m`、`≤5s`、尊重减弱动态效果与生命周期暂停，隧道瞬移与进退导航立即归位），绝不回流限速/电子眼/路线数据，导航态继续移除自绘蓝点。
  3. **导航 TTS 超时治理、系统离线兜底（2A）与分阶段日志**（`TtsPlayer.kt`、`LocalTtsFallback.kt`、`TtsHttpTiming.kt`、`AndroidManifest.xml`、`CruiseScreen.kt`）：`OkHttpClient` 新增 `callTimeout=4.5s`（`connect/write=3s`、`read=4.5s`），仅对 `≤1.5s` 非超时瞬断做单次重试；合成/失败超过 `6s` 静默丢弃不再播陈旧提示；超时/失败/空 Key 自动切 `AndroidLocalTtsFallback`（并行预热、共享导航音频焦点，Manifest 补齐 `TTS_SERVICE` `<queries>`，`CruiseScreen` 销毁调 `tts.release()`）；接入 `TtsHttpTimingListener` 输出脱敏 `[TTS] http totalMs/dnsMs/tcpMs/tlsMs/ttfbMs/bodyMs/reused/connects/proto/status/bodyB/reqId`。
  4. **巡航 HTTP 配额收敛与脱敏遥测**（`CruiseRequestPolicy.kt`、`BaiduCruiseProvider.kt`）：常规行驶间隔 `30s → 60s`（`detectionStaleMs 60s → 120s`）、高速里程刷新 `15s/350m → 30s/800m`、巡航转弯刷新 `8s/40m/45° → 15s/80m/50°` 且主动导航态禁用转弯刷新、静止无数据重试 `30s → 90s`；新增 `[HTTP] req` 原因与频率遥测日志。
  5. **巡航 HTTP 车道持续显示**（`CruiseLaneTracker.kt`、`BaiduCruiseProvider.kt`）：取消 `500m` 显示门控，只要存在有效前方路口车道即持续展示（跨 500m 零闪烁）；新增 `SEGMENT_MAX_AGE_MS = 150s` 过期清除与缺失 `approachBearingDeg` 时回退 `cachedHeadingDeg` 偏航清除；导航态 `onLaneInfoUpdate` 保持不动。
  6. **单测、版本与发版**（`SearchDiagTest.kt`、`SearchRankingTest.kt`、`BrowseCarMarkerSmootherTest.kt`、`TtsFallbackPolicyTest.kt`、`TtsHttpTimingTest.kt`、`CruiseRequestPolicyTest.kt`、`CruiseLaneTrackerTest.kt`、`BaiduMappersTest.kt`、`app/build.gradle`）：净增 +36 条单测（相对 `v3.2.9` 累计净增 +42 条）；`app/build.gradle` 升至 `3.2.10 / 59`。
- **验证状态（严格区分证据等级）**：
  - **【单测确认】**：JVM **460 / 458 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过）。
  - **【构建与安全核验确认】**：`tools/release-apk.ps1` 全流程通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 原签名 SHA-1 不变、`debuggable=false`、`ProbeActivity` 零残留），产出 `Vela-v3.2.10-public.apk`（`125,538,331` bytes / 119.72 MiB，SHA-256 `9135F3317FBFADED33025326A67DAE532B11DABC7F98EBE4A2AC23D284408B56`）。
  - **【真机确认（局部）】**：搜索“盒马NB招商花园里”目标门店已确认召回；其余实车项（双近景导航自动视角、车标平滑、TTS 超时/离线兜底与分阶段耗时日志、巡航降频与无漏报、巡航车道远距离持续显示）为【未验证】，待用户装包实车验收。

### 4.23 v3.2.11（versionCode 60，tag `v3.2.11`，代码提交 `fc91055`）巡航/浏览态背景地图/相机同帧平滑跟随与展开态手势让权（2027-01-01，登记 `CE-025`）

- **状态**：`代码已修改，等待验证`（【源码确认 + 单测确认，真机/实车未验证】；双端 473 条单测、`assembleDebug` 与 `tools/release-apk.ps1` 签名和安全核验全通过，已推送 `origin` 并发布 GitHub Release `v3.2.11`）。
- **背景与根因**：`v3.2.10` 合入巡航/浏览态车标平滑（`CE-019`）后，用户实测反馈行驶中车标先偏离小地图中心数米到十几米，随后背景地图/相机突然硬切拉回中心形成周期性跳动。经源码核查确认小地图与展开大地图共用同一套 `LiveBaiduMap` 浏览跟随逻辑，原相机跟随仍保留 `20 m+` 死区（`maxOf(20.0, accuracyM * 0.8)`）叠加 `450 ms` `animateMapStatus(newLatLng(rawTarget))` 硬追，与车标 `~1000 ms` 线性滑行形成明显相位与速度错配。
- **实际改动（纯显示层，严禁回流真实数据）**：
  1. **新增 `BrowseMapCameraFollower`**（`ui/screen/BrowseMapCameraFollower.kt`）：纯 Kotlin 状态机。行驶中（`moving == true`）或良好室外 GNSS（`accuracyM <= 25 m`）下零死区，与 `BrowseCarMarkerSmoother` 在同一 `withFrameNanos` 帧内同频锁定地图中心（静止 `< 0.15 m` 跳过冗余写入）；仅在静止且 `accuracyM > 25 m` 保留室内防抖；离开死区、缩放/回中/收起动画结束或粗定位转精定位产生残余偏移时采用 `420 ms` 三次缓出相对偏移衰减平滑追赶；隧道跃迁（`> 200 m`）、断定 `> 5 s`、锁屏/后台返回及 `reducedMotion` 随车标同步直切。
  2. **接入 `MapScreen` 与手势让权**（`ui/screen/MapScreen.kt`、`ui/screen/BrowseCarMarkerSmoother.kt`、`ui/screen/CruiseScreen.kt`）：移除旧 `lastFollowed` + 20 m 死区 `animateMapStatus` 协程；经 `MapController.setMapStatus(next, false)` 仅改 `centerPtX/centerPtY`（`hasAnimation = 0`，保留当前缩放/旋转/俯仰，公开 `BaiduMap.setMapStatus` 兜底）；展开大地图单指拖图超 `PAN_SLOP_PX` 脱离跟随、双指/双击缩放暂停写入并保留新缩放，点「回到当前位置」/收起回小地图/退出导航恢复跟随并平滑衔接；`BrowseCarMarkerSmoother` 仅新增只读属性 `lastTargetHardSnapped` 不改 CE-019 既有行为；`CruiseScreen` `MapTarget` 仅透传低频布尔 `moving`。
  3. **单测、版本与台账**（新增 `BrowseMapCameraFollowerTest.kt`、`app/build.gradle`、`CROSS_END_REGISTRY.md`）：新增 +13 条纯逻辑单测；`app/build.gradle` 升至 `3.2.11 / 60`；跨端台账顺延登记 `CE-025`（Baidu=`已修(单测)`，AMap/Web=`待查`）。
- **验证状态（严格区分证据等级）**：
  - **【源码确认】**：根因、小地图与展开大地图双端影响范围、零业务数据回流、导航态与路线预览隔离及 `CoordUtil.ll2mc` 坐标链一致均已核实。
  - **【单测确认】**：JVM **473 / 471 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 `v3.2.10` 基线 460 净增 +13 条）。
  - **【构建与安全核验确认】**：`assembleDebug` 与 `tools/release-apk.ps1` 全流程通过（`testReleaseUnitTest`、`assembleRelease`、`lintVitalRelease`、`zipalign -c -P 16`、`apksigner verify` 签名 SHA-1 与既有正式包一致、`debuggable=false`、`ProbeActivity` 零残留），产出 `Vela-v3.2.11-public.apk`（`125,554,715` bytes / 119.74 MiB，SHA-256 `94433C51542B0DDEEDEF6658266EA6EAF58F8999CE0F9EDE4AF0EB30EB5E01CE`）；`tools/check_16kb_alignment.py` 确认 6/7 arm64 库 16 KB 对齐，仅既有百度导航库 `libapp_BaiduNaviApplib.so` 为 4 KB（SDK 硬边界未变）。
  - **【真机 / 实车未验证】**：小地图与展开大地图行驶连续性、静止/起步/转向、展开态拖图/缩放/回中/收起切换及切后台/进退导航表现均待真机与实车路测核对。

### 4.24 待办（截至 2027-01-01）

- 当前已发版基线为 `v3.2.11`（60，`Vela-v3.2.11-public.apk`）；待用户装包实车验收 §4.23（巡航/浏览态相机平滑跟随）与 §4.21–§4.22 各项（双近景导航自动视角、TTS 分阶段耗时日志与离线兜底、巡航配额与持续车道）；其余未决与待真实道路验证项统一维护在 `OPEN_QUESTIONS.md` 与 `BUG_TRACKER.md`。
