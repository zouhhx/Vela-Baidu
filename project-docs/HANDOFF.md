# HANDOFF.md — Vela 开发交接基线（v3.2.10 / 59 已发版）

> 版本：`app/build.gradle` = **3.2.10 / versionCode 59**（发行 tag **`v3.2.10`**，2026-12-29，已推送 `origin` 并发布 GitHub Release `v3.2.10`）。本轮发版合入 6 项核心改进：① **导航「自动」双近景自适应视角策略**（`0a21b5f` / `CE-018`，`20.8f ↔ 20.0f` 双近景全程保留详细车道 + `650ms` SmoothStep 步进 + 轻触中止归位，【单测确认 / 实车未验证】）；② **百度搜索召回与列表刷新修复**（联想并行 `PoiCitySearch(scope=2)` + `SearchRanking` Bucket 2 长度比门控 + `LazyColumn` 更新回顶 + `SearchDiag` 脱敏日志，【部分真机确认（目标店已召回）+ 单测确认】）；③ **巡航/浏览态车标纯显示层平滑插值**（`BrowseCarMarkerSmoother`，绝不回流限速/电子眼/路线数据，导航态仍隐藏自绘蓝点，【单测确认 / 实车未验证】）；④ **导航 TTS 防长尾卡顿、系统离线兜底（2A）与分阶段诊断**（`TtsPlayer` `callTimeout=4.5s`、`6s` 过期丢弃、自动回退 `AndroidLocalTtsFallback` + `TTS_SERVICE` `<queries>` + `TtsHttpTimingListener` 分阶段耗时日志，【单测确认 / 实车未验证】）；⑤ **巡航 HTTP API 配额收敛与遥测**（`CruiseRequestPolicy` 60s / 30s+800m / 15s+80m+50° 且导航态禁转弯刷新 / 90s 静止重试 + `[HTTP] req` 原因与频率日志，【单测确认 / 实车未验证】）；⑥ **巡航 HTTP 车道持续显示**（`CruiseLaneTracker` 取消 500m 显示门控，新增 `150s` 过期清除与远距离转弯清除，不动导航态 `onLaneInfoUpdate`，【单测确认 / 实车未验证】）。`2.10.0` 按既定规则跳过。
> 产物：GitHub Release 最新公开包 `<工作区>/Velora-Baidu/Vela-v3.2.10-public.apk`（由 `tools/release-apk.ps1` 构建、16 KB 对齐、签名并校验，已上传 GitHub Release `v3.2.10`；`125,538,331` bytes / 119.72 MiB，SHA-256 `9135F3317FBFADED33025326A67DAE532B11DABC7F98EBE4A2AC23D284408B56`，`debuggable=false`，不含 `ProbeActivity`，签名 SHA-1 不变，**不纳入 Git**）；本机调试包按需由 `gradlew.bat assembleDebug` 或 `.\build.ps1` 生成（**不外发**）。
> 自动化：JVM **460 / 458 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 `v3.2.9` 418 净增 +42 条）；`assembleRelease`（含 `lintVitalRelease`）通过；instrumentation 仅 `NavStartWindowTest`（历史 4/4）。
> `dist/` 按 `.gitignore` 不纳入 Git；`archive/VELORA_TECHNICAL_AUDIT_MASTER_REPORT_2.9.2.md` **只读不改**。

---

## 1. 一句话现状

v3.2.10（59，tag `v3.2.10`，2026-12-29）为当前最新已发版基线（GitHub Release `Vela-v3.2.10-public.apk`），合入双近景导航「自动」视角（`CE-018`）、百度搜索联想召回/排序与列表回顶修复、巡航/浏览态车标纯显示层平滑、TTS `4.5s` 超时 + `6s` 过期丢弃 + 系统离线兜底（2A）+ OkHttp `EventListener` 分阶段耗时日志、巡航 HTTP 配额收敛与请求频率遥测、以及巡航 HTTP 车道取消 500m 门控持续显示。2026-12-26 用户装包真机已确认通过 `v3.2.9` 导航顶部单行扁平引导卡；2026-12-21 已确认通过 `v3.2.3` 离线 `.sty` 自定义底图全链路。**仍为【未验证】项**：`v3.2.10` 本轮全部实车项（双近景导航自动视角、车标平滑、TTS 超时/离线兜底与分阶段日志、巡航降频与无漏报、巡航车道远距离持续显示与转弯/过期清除）与历史真实道路/实车项（详见 `BUG_TRACKER.md` §3）。
v3.0.0 及之前演进明细见 `archive/IMPLEMENTATION_STATUS_2.9.5_TO_3.0.0.md`（§32–§42）；v3.1.0–v3.2.10 实施明细见 `IMPLEMENTATION_STATUS.md` §4。

## 2. 当前事实快照

| 项 | 值 |
|---|---|
| 分支 / 发版 tag | `main`（发行 tag **`v3.2.10`（59）** 已推送 `origin` 并发布 GitHub Release `v3.2.10`） |
| 目录结构（2026-12-15 重组） | 本工程根目录已由 `SpeedLimitMeter/` 更名为 **`Velora-Baidu/`**；原内部 `web/` 子目录已物理剥离至平级目录 `Velora-Web/`（已在本仓库单独本地提交移除）；上级工作区根目录已新增全局 `README.md` 统筹三端总览（本端工作边界严格限定在 `Velora-Baidu/` 内） |
| 远端 | `origin` = `https://github.com/zouhhx/Vela-Baidu.git` |
| 历史发行 tag | `v3.2.10`（3.2.10 / 59）；`v3.2.9`（`d0bda2d`，3.2.9 / 58）；`v3.2.8`（`4822baf`，3.2.8 / 57）；`v3.2.7`（`8ad814f`，3.2.7 / 56）；`v3.2.6`（`2a31dcc`，3.2.6 / 55）；`v3.2.5`（`5cbab91`，3.2.5 / 54）；`v3.2.4`（`f80912b`，3.2.4 / 53）；`v3.2.3`（`5ea0559`，3.2.3 / 52）；`v3.2.2`（`717fb6c`，3.2.2 / 51）；`v3.2.1`（`15b06b0`，3.2.1 / 50）；`v3.2.0`（`0b469e8`，3.2.0 / 49）；`v3.1.9`（`1957db4`，3.1.9 / 48）；`v3.1.8`（`03ca5c5`，3.1.8 / 47）；`v3.1.7`（`6850a1b`，3.1.7 / 46）；`v3.1.6`（`5b31133`，3.1.6 / 45）；`v3.1.5`（`8af6a35`，3.1.5 / 44）；`v3.1.4`（`7a42824`，3.1.4 / 43）；`v3.1.3`（`bf93a8a`，3.1.3 / 42）；`v3.1.2`（`e8ae5bd`，3.1.2 / 41）；`v3.1.1`（3.1.1 / 40）；`v3.1.0`（`4e2e071`，3.1.0 / 39）；`v3.0.0`（`069c57f`，3.0.0 / 38）；`v2.9.5`（`d589dcd`，2.9.5 / 37）；`v2.9.4` / `v2.9.3` / `v2.9.2` 保留 |
| 备份分支 | 无额外本地分支（`backup/full-audit-20261203`、`exp/nav-activity` 与旧 `public-main` 均已清理，仅保留 `main`） |
| 自动化验证 | JVM **460 / 458 passed / 0 failures / 2 live skipped**（debug + release 双端，较 `v3.2.9` 净增 +42 条）；`tools/release-apk.ps1` 全流程通过 |
| instrumentation | `NavStartWindowTest`（2.9.4 SM-S9210 历史 4/4；UI 重构阶段未重跑） |
| 发布包签名 | `tools/release-apk.ps1` 一键完成 `zipalign -P 16` + `apksigner` 签名与安全核验（优先读 gitignored `keystore.properties`，否则回退绑定 SHA-1 的本机 Debug 证书，仓库零密钥） |

## 3. 下一会话待办与待验证清单（TODO）

> **原则：以下各项除已标明“已真机验证”者外，均为“代码 + 单测通过，待真机/真实道路验证”；未拿到真实道路实测结果前不得标记为已路测验收。**
> 完整逐项清单与证据等级见 **`BUG_TRACKER.md` §3**；未决/待决策事项见 **`OPEN_QUESTIONS.md` §1**。

### P0（真实道路 / 实车路试）

1. **巡航与导航态真实道路 HTTP 巡航车道 / 电子眼 / 区间测速、纯 HTTP 降级、过点淘汰与导航态车标复测**（`a19f41f` / v3.1.1 / v3.2.5 `99aa0cc` / v3.2.6 `7ab3f2e`）：UI 排版/动效/交互/阈值联动/电子眼自身限速标红与全屏四边红光闪烁**已通过 Debug 双演示页真机复测**（超速提示音已于 v3.1.1 移除）；v3.2.6 已落地的巡航大尺寸白底黑图标车道（`CE-013`）、`CruiseLaneTracker` 1Hz 本地推进/过线与转弯消除/防闪断、`8s/40m/45°` 转弯提前刷新 + 轨迹裁剪与顺向路线择优，以及 v3.2.5 顶部横条前方半球门控/导航路线匹配/高速提前刷新/导航态隐藏自绘蓝点（`CE-012`）与其余 HTTP 巡航链路**仍待真实道路复测**。
2. **零百加速实车验证（v3.1.0，当前【未验证】）**：UI、自动待命逻辑、5 音色离线试听与历史单删弹窗**已通过真机 Debug 桌面模拟验收**；真实道路上的 1 Hz 0–100 成绩表现、听到「一百」立即松油门/电车动能回收减速与 `12 km/h` 终点容差匹配、实车振动下 `AccelAssistSensor` 误触情况、以及车载蓝牙闲置唤醒是否吞字**仍待实车验证**。

### P1（真机复测 / 顺路观察）

3. **搜索排序真机复测**：搜索 `厦门北站` / `澳门` / `昆山南` / `羊山公园地铁站` / `地铁站` / `服务区` 验证 `Q-30` / `CE-006` / `CE-009` 排序与 50 km 分类附近召回（目前【单测确认 / 真机未验证】）。
4. **导航语音播报与锁屏稳定性实车复测**（v3.2.7 `4c56a5f`，登记 `CE-014` / `CE-015`，当前【单测确认 / 实车与锁屏听感未验证】）：① 锁屏导航 1–3 分钟以上是否不再因 CPU 休眠冻结中断（导航态 `PARTIAL_WAKE_LOCK` + `onBackground`/`onForeground` + `AudioAttributes`/`AudioFocus` + 单次 `IOException` 快重试；三星机型建议同步核对系统电池“不受限制”）；② 精简播报 4 档间距（`1000/500/200/50 m` 按实距取整 + `CompactTtsDispatcher` 播完不掐断路名 + 同转向冷却防连报）；③ 「甪直」等生僻地名读音改善；到达播报与复合车道分支级高亮已于 2026-12-20 真机确认通过。
5. **v3.2.10 本轮实车验收清单（均已合入 `v3.2.10` / 59，当前【单测确认 / 实车未验证】）**：
   - 导航「自动」双近景自适应视角（`CE-018`，`20.8f ↔ 20.0f` 城市/路口/高速/日夜/总览回正平滑度）；
   - 巡航/浏览态车标平滑移动（`BrowseCarMarkerSmoother`：小地图、展开大地图、进出导航、锁屏返回、隧道瞬移、减弱动态效果）；
   - 导航 TTS `4.5s` 超时 + `6s` 过期丢弃 + 系统离线兜底（2A）与 `TtsHttpTimingListener` 分阶段耗时日志（含结合手机直连/VPN 分流验证 `dnsMs/tcpMs/tlsMs/ttfbMs/bodyMs`）；
   - 巡航 HTTP 配额收敛（`[HTTP] req` 日志核对 `rate=/m` 降至 ~1.0–1.5/min 且电子眼/区间无漏报）与巡航车道取消 500m 门控持续显示（远距离展示、过线/转弯/过期清除）。
6. **发版与维护**：未验证项不得写成已解决；后续版本号不得使用 `2.10.0`。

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
- 导航与地图场景：`data/nav/BaiduNavSource.kt`（`bindHost` / `attach` / `shouldTriggerNaviInit` / `runGuardedRouteCallback`）、`MapSceneController.kt`（含 `applyCustomMapStyle`）、`data/map/baidu/BaiduMapStyle.kt`（`BaiduMapStyle` / `BaiduMapStyleFiles` + `assets/vela_map_{light,dark}.sty` + `tools/patch_map_styles.py`）、`NavCameraConfig.kt`、`LaneDrawableMapper.kt`、`domain/engine/NavAlertResolver.kt`、`domain/engine/PassedCameraTracker.kt`、`domain/engine/CruiseLaneTracker.kt`、`ui/nav/NavHud.kt`、`ui/nav/NavSearchScreen.kt`、`data/search/SearchRanking.kt`、`SearchHistoryStore.kt`、`ui/screen/MapScreen.kt`（含 `MapStyleButton` / `MapStylePopover`）、`ui/screen/CruiseScreen.kt`（`CruiseShellSettings` / `MapChrome` 预热）。
- 定位与数据：`data/location/LocationRepository.kt`（`LocationOwnerGate`）、`MultiSourceLocationSource.kt`、`LocationQuality.kt`、`provider/baidu/BaiduCruiseProvider.kt`（`PassedCameraTracker` / `resetSession`）、`BaiduHorizonProvider.kt`（`hasNearbyTrafficLight`）、`MergedBaiduProvider.kt`、`data/map/baidu/LampDynamicClient.kt`。
- 语音播报链路：`data/tts/VoiceConfig.kt`、`CompactTtsDispatcher.kt`、`NativeTtsDispatcher.kt`、`NavVoiceText.kt`、`NavSpeaker.kt`、`TtsPlayer.kt`（`TtsCacheCleaner`）、`LocalTtsFallback.kt`（`TtsPlaybackPolicy` / `AndroidLocalTtsFallback`）、`TtsHttpTiming.kt`（`TtsHttpTimingListener`）。
- 零百加速：`feature/accel/{AccelViewModel,AccelMilestoneTracker,AccelVoiceCuePlayer,AccelAssistSensor,AccelAssistPolicy}.kt`、`feature/accel/core/{ZeroHundredSession,PerformanceCalculator,TestStore}.java`、`AccelSpeedFilter.kt`、`feature/accel/ui/{AccelActivity,AccelScreen}.kt`、`res/raw/accel_*.wav`（5 音色 × 60/100，默认冰糖）。
- 隐藏开发者工具与演示（正式版与调试版均经 7 连点版本号进入，全部 `exported="false"`）：`diag/{DiagActivity,DiagReportBuilder,NavAlertDemoActivity,NavAlertDemoScenario,CruiseDemoActivity,CruiseDemoScenario}.kt`、`feature/accel/{AccelDebugSimulator,ui/AccelDebugControls}.kt`（普通零百入口不显模拟按钮，仅开发者选项带 `EXTRA_ENABLE_SIMULATOR` 或 Debug 构建可见）；Debug 专属：`app/src/debug/.../probe/{ProbeActivity,ProbeLog}.kt`。
- 诊断日志：`diag/nav-trace.log`（2 MB × 2 轮转）、`diag/crash.log`（512 KB × 2 轮转）、`diag/camera-trace.jsonl`（2 MB × 2 轮转）；正式版与调试版均安全落盘并经 `SecretRedaction` 双重脱敏，可在设置 →「关于」→ 连点版本号 7 次 →「开发者选项」→「诊断与日志」查看、清空与一键分享综合排障报告 `velora-diag-*.txt`。

## 6. 交接顺序（建议阅读路径）

1. `README.md`（版本、技术栈、构建、证据等级）→ 2. `HANDOFF.md`（本文，待办与边界）→ 3. `BUG_TRACKER.md`（现行限制与待验证）→ 4. `OPEN_QUESTIONS.md`（未决与待决策）→ 5. `DECISIONS_AND_BOUNDARIES.md`（决策与禁止事项）→ 6. `ARCHITECTURE.md` / `PRODUCT_REQUIREMENTS.md` / `DESIGN_SYSTEM.md`（按需）→ 7. `IMPLEMENTATION_STATUS.md` §3 历史索引（需要历史时再进 `archive/`）。
