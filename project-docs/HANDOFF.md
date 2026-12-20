# HANDOFF.md — Velora 开发交接基线（v3.1.8 / versionCode 47）

> 版本：`app/build.gradle` = **3.1.8 / versionCode 47**；发行 tag **`v3.1.8`**（已推送 `origin` 并发布 GitHub Release `v3.1.8`），在 `v3.1.7`（46）基础上完成 CE-006 搜索排序加固（`compact()` 标点无关匹配、公交站/带左右边界的编号与字母出入口降权、「公交/巴士」意图豁免、地铁↔公交错配降权、空 `compact(q)` 防护）与 `LaneGuide` 三向掉头组合车道 `UTURN_COMBO` 伴随分支优选（优先保留推荐分支避免丢弃主推荐方向）；真机搜索与导航实景均【未验证】；`2.10.0` 按既定规则跳过。
> 产物：公开发布包 `<工作区>/Velora-Baidu/Velora-v3.1.8-public.apk`（由 `tools/release-apk.ps1` 一键构建、16 KB 对齐、签名并校验，已上传 GitHub Release `v3.1.8`；`124,518,172` bytes / 118.75 MiB，SHA-256 `E3DF1076A8CD6BB0577C2C2B201B8C333DE555D60887B0B0206CB06E21419F08`，`debuggable=false`，按统一策略内置全部公开体验密钥，不含 `ProbeActivity`，签名 SHA-1 不变，**不纳入 Git**）；本机调试包按需由 `gradlew.bat assembleDebug` 或 `.\build.ps1` 生成（**不外发**）；旧 `dist/Velora-preview-debug.apk` 冻结包已清理。
> 自动化：JVM **365 / 363 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，全部位于 `app/src/test`；较 v3.1.7 发版基线 361 / 359 净增 +4 条）；`assembleRelease`（含 `lintVitalRelease`）通过；instrumentation 仅 `NavStartWindowTest`（历史 4/4）。
> `dist/` 按 `.gitignore` 不纳入 Git；`archive/VELORA_TECHNICAL_AUDIT_MASTER_REPORT_2.9.2.md` **只读不改**。

---

## 1. 一句话现状

v3.1.8 **已完成开发、双端单测与签名发版**（`main` 与 tag `v3.1.8` 已推送 `origin`，`Velora-v3.1.8-public.apk` 已上传 GitHub Release `v3.1.8`）。本版在 v3.1.7（46）基础上完成：① 跨端台账 CE-006 搜索排序加固与边界修补（`SearchRanking` 增加 `compact()` 标点无关匹配、公交站/带左右边界的编号与字母出入口降权防误伤「3M口腔/360口腔/Nike口碑/e口岸」、补齐「巴士」意图豁免、纯标点查询 `compact(q)` 空值防护、地铁↔公交错配降权）；② `LaneGuide` 抽取 `resolveUturnCompanionDirection`，三向掉头组合车道 `UTURN_COMBO` 优先渲染被推荐伴随分支（避免 `straight_left_around` 等丢弃推荐分支）；**v3.1.8 真机搜索排序复测与三向掉头车道观感【未验证】**；**v3.1.7 到达播报真机/实机听感与原生模式样本【未验证】**；**v3.1.6 分支分色真机观感与真实道路 `resName` 样本【未验证】**；**v3.1.5 三向车道箭头重绘与 MiMo TTS 转向读音加固为【单测确认 / 真机与听感未验证】**；v3.1.4 路线卡片横滑排版与预估高速过路费展示已于 2026-12-17 通过正式版签名包真机实测确认满意；v3.1.2 诊断与模拟入口变动已于 2026-12-13 真机实测确认满意；**v3.1.3 的 6 项修补目前为【单测确认 / 真机与真实道路未验证】，`Q-30` 在线搜索排序与所有涉及真实道路/实车行驶的部分（含纯 HTTP 巡航实车降级、实车警示与零百实车精度）仍为【未验证】**。
v3.0.0 及之前演进明细见 `archive/IMPLEMENTATION_STATUS_2.9.5_TO_3.0.0.md`（§32–§42）；v3.1.0–v3.1.8 实施明细见 `IMPLEMENTATION_STATUS.md` §4。

## 2. 当前事实快照

| 项 | 值 |
|---|---|
| 分支 / 发版 tag | `main` / **`v3.1.8`（47）**（已推送 `origin`，公开 APK 已上传 GitHub Release；`docs/` 下历史短片草稿已加入 `.gitignore`，仅本地留存不推送） |
| 目录结构（2026-12-15 重组） | 本工程根目录已由 `SpeedLimitMeter/` 更名为 **`Velora-Baidu/`**；原内部 `web/` 子目录已物理剥离至平级目录 `Velora-Web/`（已在本仓库单独本地提交移除）；上级工作区根目录已新增全局 `README.md` 统筹三端总览（本端工作边界严格限定在 `Velora-Baidu/` 内） |
| 远端 | `origin` = `https://github.com/zouhhx/Velora-Baidu.git` |
| 历史发行 tag | `v3.1.7`（`6850a1b`，3.1.7 / 46）；`v3.1.6`（`5b31133`，3.1.6 / 45）；`v3.1.5`（`8af6a35`，3.1.5 / 44）；`v3.1.4`（`7a42824`，3.1.4 / 43）；`v3.1.3`（`bf93a8a`，3.1.3 / 42）；`v3.1.2`（`e8ae5bd`，3.1.2 / 41）；`v3.1.1`（3.1.1 / 40）；`v3.1.0`（`4e2e071`，3.1.0 / 39）；`v3.0.0`（`069c57f`，3.0.0 / 38）；`v2.9.5`（`d589dcd`，2.9.5 / 37）；`v2.9.4` / `v2.9.3` / `v2.9.2` 保留 |
| 备份分支 | `backup/full-audit-20261203`（本机留存，未合入）；`exp/nav-activity` 已结项归档；旧公开快照分支 `public-main` 已于 2026-12-09 删除 |
| 自动化验证 | JVM **365 / 363 passed / 0 failures / 2 live skipped**（debug + release 双端；较 v3.1.7 基线 361 / 359 净增 +4）；`assembleRelease` 通过 |
| instrumentation | `NavStartWindowTest`（2.9.4 SM-S9210 历史 4/4；UI 重构阶段未重跑） |
| 发布包签名 | `tools/release-apk.ps1` 一键完成 `zipalign -P 16` + `apksigner` 签名与安全核验（优先读 gitignored `keystore.properties`，否则回退绑定 SHA-1 的本机 Debug 证书，仓库零密钥） |

## 3. 下一会话待办与待验证清单（TODO）

> **原则：以下各项除已标明“已真机验证”者外，均为“代码 + 单测通过，待真机/真实道路验证”；未拿到真实道路实测结果前不得标记为已路测验收。**
> 完整逐项清单与证据等级见 **`BUG_TRACKER.md` §3**；未决/待决策事项见 **`OPEN_QUESTIONS.md` §1**。

### P0（真实道路 / 路试）

1. **巡航与导航态真实道路 HTTP 巡航电子眼 / 区间测速、纯 HTTP 降级与已驶过淘汰路测**（`a19f41f` / v3.1.1）：UI 排版/动效/交互/阈值联动/电子眼自身限速标红与全屏四边红光闪烁**已通过 Debug 双演示页真机复测**（超速提示音已于 v3.1.1 移除）；真实道路上的 HTTP 巡航下发、超视距过期降级纯 HTTP、`53` 非测速过滤、隧道/丢星 >5s 恢复即时重查、`PassedCameraTracker` 30s 窗口内已过摄像头本地淘汰**仍待真实道路路测**。
2. **导航路试修复与语音模式实测**：真实左右转/丁字路口转向图标与语音不再误报“直行”；起步 600–900m 播报就近百米且 500m 内节点准确；`2cross`/`3cross` 组合车道完整显示、直角分叉箭头自然，复合车道推荐方向分支级高亮在真机导航中的实际观感（推荐分支原色 / 其余 `White 36%` 或 `tint 32%` 置灰，含 360dp 窄屏、深浅色、`FORK_BOTH` 宽画布与强光可读性，v3.1.6 字节码核实 + 单测确认，真机【未验证】）；静止起步相机/比例尺无突兀跳变；「精简播报」↔「百度原生（详细/简洁/仅警示/静音）」与 5 种 MiMo 音色切换的队列衔接、抢占打断、无残留拼音/音效占位词、退出导航立即停播、锁屏/切后台继续播报。
3. **主题与导航夜间防眩目实测**：三档外观模式即时生效与冷启动恢复；深色模式白天进导航底图变深色；浅色模式夜间（`18:00–06:00` 或改系统时间）进导航自动深色 + 深色 `NavHud` + 浅色状态栏图标、退出恢复浅色；主页/设置/数据服务/零百/搜索/弹窗无白底或低对比度文字。
4. **零百加速实车验证（v3.1.0 新增，当前无车【未验证】）**：UI、自动待命逻辑、5 音色离线试听与历史单删弹窗**已通过真机 Debug 桌面模拟验收**；但真实道路上的 1 Hz 0–100 成绩表现、听到「一百」立即松油门/电车动能回收减速与 `12 km/h` 终点容差匹配、实车振动下 `AccelAssistSensor` 误触情况、以及车载蓝牙闲置唤醒是否吞字**均未实车验证**。

### P1（真机复测 / 观察）

5. **设置页与原生转场**：地图 ↔ 设置 ↔ 数据服务 / 零百 / 诊断与日志转场流畅不掉帧（**已回退到平台默认转场**）、返回保持滚动位置、「关于 → GitHub」跳转；正式版与调试版连点版本号 7 次唤出「开发者选项」（含诊断与日志 + 3 个演示/模拟入口）、停顿 >3 秒重新计数（v3.1.2 开发者选项与诊断页已真机验证通过）。
6. **全量 Bug 修复真机复测**：退出导航后底图 POI 与单指拖动是否恢复（`MAP-01`）；导航中单指拖动不跳中且松手自动回正、退出总览正常、无备选气泡；导航闲置 >3 分钟不再因 `BNGlide4` 闪退；零百正常进入不闪退；搜索 `厦门北站` / `澳门` / `昆山南` 排序复测（`Q-30` 修复目前仅单测确认，实机【未验证】）；室外实车顺路收集 `VA-C01`/`VA-G01`/`VA-L01` 道路日志与长时二次导航（`O02`）观察。
7. **发版后维护**：未验证项不得写成已解决；道路项只在实车数据齐备后重启。后续版本号不得使用 `2.10.0`。

## 4. 关键技术边界与禁止事项

- **不要**重建/条件移除 `TextureMapView`（拆 GL 上下文会导致持续白屏；v3.0.0 复核：`MapScreen` 内无 `key(...)`，仅挂载一次）。
- **不要**在 `setMapType(MAP_TYPE_NORMAL)` 后忘记重新调用 `MapSceneController.applyMapTheme`（`BaseMapInner` 会内部重置主题为 `1` 白天；全仓仅 2 处 `setMapType`，均已紧随 `applyMapTheme`）。
- **不要**用 `awaitPointerEvent(PointerEventPass.Final)` 在父容器消费事件防穿透（应使用 `.pointerInput(Unit) {}` 或独立 Activity）。
- **不要**重新接入 `setIsOnlyDisplayMainRoute`（`carnavi:9.0.2` 缺 JNI，全仓无调用点）。
- **不要**移除 `io.reactivex:rxjava:1.3.8` 或 `com.github.bumptech.glide:glide:4.16.0`（百度导航运行时防闪退必需，由 `NaviSdkDependencyTest` 守护）。
- **不要**宣称已启用商业 HD 车道级导航（需 `ak_permission & 262144`，当前 AK 为 `0`）或 SDK 导航态电子眼回调（需 `mAp & 4`，当前 AK 为 `0`）。
- **不要**在首次展开弹簧窗口内触发百度导航 SDK 初始化（`shouldTriggerNaviInit` 门控，见 `DECISIONS_AND_BOUNDARIES.md` §12.11）；注意 `ensureInit()` 仍在主线程同步执行，只是**延后触发**。
- **不要**把调试包（`debuggable=true`，含 `ProbeActivity`）外发；**不要**修改 `applicationId`/`namespace`/签名；**不要**修改只读文件 `archive/VELORA_TECHNICAL_AUDIT_MASTER_REPORT_2.9.2.md`；**不要**跑在线百度 API 测试。
- **不要**在文档中写入真实密钥、签名密码或个人绝对路径。
- **跨端问题台账**：工作区根目录 `CROSS_END_REGISTRY.md` 是唯一允许跨端读写的白名单文件；各端只更新自己的状态列（百度端只更新 Baidu 列），不读其他端源码目录；接手/发版前批量核对 `待查` 项。

## 5. 关键代码入口

- 主题与设计系统：`ui/theme/ThemePolicy.kt`、`Theme.kt`、`Color.kt`、`Motion.kt`（`SlmMotion` + `slmPressable` + `SlmReducedMotionCache`）、`Type.kt`、`Shape.kt`、`Space.kt`；自绘组件 `ui/component/Slm{Switch,Segmented,Dialog,Toast,TopBar}.kt`。规范见 `DESIGN_SYSTEM.md`。
- 设置与原生子页：`ui/screen/SettingsActivity.kt`、`SettingsScreen.kt`、`data/settings/SettingsRepository.kt`、`SecretStore.kt`（`SecretRecoveryPolicy`）、`SecretRedaction.kt`。
- 导航与地图场景：`data/nav/BaiduNavSource.kt`（`bindHost` / `attach` / `shouldTriggerNaviInit` / `runGuardedRouteCallback`）、`MapSceneController.kt`、`NavCameraConfig.kt`、`LaneDrawableMapper.kt`、`domain/engine/NavAlertResolver.kt`、`domain/engine/PassedCameraTracker.kt`、`ui/nav/NavHud.kt`、`ui/nav/NavSearchScreen.kt`、`data/search/SearchRanking.kt`、`SearchHistoryStore.kt`、`ui/screen/MapScreen.kt`、`ui/screen/CruiseScreen.kt`（`CruiseShellSettings` / `MapChrome` 预热）。
- 定位与数据：`data/location/LocationRepository.kt`（`LocationOwnerGate`）、`MultiSourceLocationSource.kt`、`LocationQuality.kt`、`provider/baidu/BaiduCruiseProvider.kt`（`PassedCameraTracker` / `resetSession`）、`BaiduHorizonProvider.kt`（`hasNearbyTrafficLight`）、`MergedBaiduProvider.kt`、`data/map/baidu/LampDynamicClient.kt`。
- 语音播报链路：`data/tts/VoiceConfig.kt`、`NativeTtsDispatcher.kt`、`NavVoiceText.kt`、`NavSpeaker.kt`、`TtsPlayer.kt`（`TtsCacheCleaner`）。
- 零百加速：`feature/accel/{AccelViewModel,AccelMilestoneTracker,AccelVoiceCuePlayer,AccelAssistSensor,AccelAssistPolicy}.kt`、`feature/accel/core/{ZeroHundredSession,PerformanceCalculator,TestStore}.java`、`AccelSpeedFilter.kt`、`feature/accel/ui/{AccelActivity,AccelScreen}.kt`、`res/raw/accel_*.wav`（5 音色 × 60/100，默认冰糖）。
- 隐藏开发者工具与演示（正式版与调试版均经 7 连点版本号进入，全部 `exported="false"`）：`diag/{DiagActivity,DiagReportBuilder,NavAlertDemoActivity,NavAlertDemoScenario,CruiseDemoActivity,CruiseDemoScenario}.kt`、`feature/accel/{AccelDebugSimulator,ui/AccelDebugControls}.kt`（普通零百入口不显模拟按钮，仅开发者选项带 `EXTRA_ENABLE_SIMULATOR` 或 Debug 构建可见）；Debug 专属：`app/src/debug/.../probe/{ProbeActivity,ProbeLog}.kt`。
- 诊断日志：`diag/nav-trace.log`（2 MB × 2 轮转）、`diag/crash.log`（512 KB × 2 轮转）、`diag/camera-trace.jsonl`（2 MB × 2 轮转）；正式版与调试版均安全落盘并经 `SecretRedaction` 双重脱敏，可在设置 →「关于」→ 连点版本号 7 次 →「开发者选项」→「诊断与日志」查看、清空与一键分享综合排障报告 `velora-diag-*.txt`。

## 6. 交接顺序（建议阅读路径）

1. `README.md`（版本、技术栈、构建、证据等级）→ 2. `HANDOFF.md`（本文，待办与边界）→ 3. `BUG_TRACKER.md`（现行限制与待验证）→ 4. `OPEN_QUESTIONS.md`（未决与待决策）→ 5. `DECISIONS_AND_BOUNDARIES.md`（决策与禁止事项）→ 6. `ARCHITECTURE.md` / `PRODUCT_REQUIREMENTS.md` / `DESIGN_SYSTEM.md`（按需）→ 7. `IMPLEMENTATION_STATUS.md` §3 历史索引（需要历史时再进 `archive/`）。
