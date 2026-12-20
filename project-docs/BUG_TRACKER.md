# BUG_TRACKER.md — 现行已知限制、SDK 硬边界与待验证项

> 基线：**v3.1.8 / versionCode 47**（发行 tag `v3.1.8` 已推送 `origin` 且公开包已上传 GitHub Release，2026-12-20 更新）。
> 本文**只保留当前仍生效的已知限制、SDK/商务硬边界、以及待真机/真实道路验证项**。
> 已修复并已验证的历史条目、2.9.2 时代正文与冻结期结论已冷归档至 **`archive/BUG_TRACKER_2.9.2_TO_2.9.5.md`**（完整保留，含编号历史）。
> 状态：✅ 真机/单测确认（必注明验证方式）；🟡 代码已改/已实现、待真机或**真实道路路测**；⛔ 外部阻塞；❌ 未修/已知缺口；ℹ️ 非 Bug/架构边界；❓ 待确认；⏸ 暂缓。

---

## 0. 编号约定（消除历史冲突，2026-12-07 起生效）

2.9.2 时代同一编号曾被用于两件事，现已**废弃旧义**：

| 编号 | 现行唯一含义 | 旧义（已废弃，仅存在于归档） |
|---|---|---|
| `MAP-01` | 退出导航后底图 POI / 单指拖动恢复 | ~~跨城搜索能力~~ → 现归 `SEARCH` 组 |
| `MAP-04` | 导航中只显主路线（SDK JNI 缺失） | ~~搜索排序/精准度~~ → 现为 `SEARCH-01` |
| `SEARCH-01` | 目的地搜索排序 / 子 POI / 交互 | — |
| `O02` | 同进程长时连续导航性能（未定位） | 旧称 `NAV-09` |

---

## 1. SDK / 商务硬边界（⛔ / ℹ️，不可按 Bug 处理）

| 项 | 状态 | 事实与证据 |
|---|---|---|
| **MAP-04 导航中只显主路线** | ⛔ SDK 硬边界 | `BNRouteGuider.setIsOnlyDisplayMainRoute` 的 Java 方法存在，但 `carnavi:9.0.2` 的 .so 未实现 JNI，真机抛 `UnsatisfiedLinkError`；调用已移除，改以 `setMultiRouteEnable(false)` + 气泡层清理抑制备选气泡。**不要再重新接入。** |
| **NAV-18 商业高精车道级导航（HD Navi）** | ⛔ 商务权限边界 | 字节码证实 `IBNProfessionalNaviSetting.enableHdNavi(true)` 强校验 `BNaviAuthManager.hasHdNaviPermission()`（位掩码 `mAkPermission & 262144`）；当前普通 AK 鉴权回包 `ak_permission = 0`。已改用免费的「导航视角高度 → 近景 `20.0`」（`setFixedLevel`）触发标准矢量底图沥青路面与地面车道线。**不得在 UI 命名上误导为“车道级导航开关”。** |
| **导航态 SDK 电子眼回调** | ⛔ 商务权限边界 | `carnavi:9.0.2` 的 `IBNaviListener.onCameraInfoChanged` 强校验 `hasCarCameraInfoPermission()`（`mAp & 4`），当前 AK 为 `0` 恒返回 `null`；`onSpeedUpdate` 无门控可下发道路限速；SDK 无区间测速回调。故导航态电子眼/区间改由巡航链路透出（见 `DECISIONS_AND_BOUNDARIES.md` §12.8）。 |
| **CRUISE-02 巡航车道不显示** | ⛔ 关闭/不采购 | 巡航车道依赖百度车信 `lane_arrow`；百度明确为商业收费/授权能力，用户已决定不再讨论、不采购。**不是解析漏读，也不要写成“等待技术修复”。** 导航态 drawable 车道不受影响。 |
| **导航地图原生红绿灯** | ℹ️ 用户接受现状 | `setMapTrafficLightEnable(true)` 仍保留，但真机确认地图无原生红绿灯灯态/倒计时；HUD 灯是独立链路。不作为承诺，也不要再写成待修 Bug。 |
| **16 KB 页大小** | ℹ️ 兼容模式，非真正修复 | 6 个 arm64 原生库中 5 个已 16 KB 对齐，唯一不达标是百度导航库 `libapp_BaiduNaviApplib.so`（`0x1000`）。现用 `compileSdk 36` + `android:pageSizeCompat="enabled"` 让 Android 16 以兼容模式运行并抑制启动对话框；`targetSdk` 仍 34。真正修复需百度提供 16 KB 对齐版本。校验工具 `tools/check_16kb_alignment.py <apk>`，升级百度 SDK 后必须重跑。 |
| **ENG-02 APK 含密钥** | ℹ️ 已知安全事实 | 调试包 `debuggable=true`（含 `ProbeActivity`），**不外发**；公开发布包（`debuggable=false`）按统一发版策略内置 `local.properties` 全部公开体验密钥（地图 AK + 服务端 `HORIZON_AK` + MiMo Key）以支持开箱即用，Git 源码仓库仍严格保持零密钥。 |
| **个性化地图** | ⏸ 未排期 | 用户认可当前地图样式；`.sty` 不影响主页静态图，公开使用需审核/不能沿用标准审图号。不要自行开始重绘实验。 |

---

## 2. 已知缺口 / 未定位问题

| 项 | 状态 | 说明 |
|---|---|---|
| **O02 同进程长时连续导航卡顿** | ❌ 未定位、未修 | 现象：退出导航但不退 App，再次搜索新目的地进入导航会极卡，杀进程后恢复。短时二次导航冒烟正常（2.9.4）。可能方向（**未验证，不要当结论**）：百度 guide/native 引擎 `onDestroy` 后仍保留 GL/路线层/会话资源；`MapSceneController` 清理不彻底；监听器/guideView/TTS 生命周期未彻底释放。待有车复现时直接经正式版「诊断与日志 → 分享日志」结合内存/GPU/`[SCENE]` 日志定位。 |

---

## 3. 待真机 / 待真实道路验证（🟡）

> **原则：以下各项均为“代码 + 单测通过”，未拿到真机/真实道路实测结果前不得标记为已验证。**
> 「真机演示/室内冒烟」与「真实道路路测」是不同证据等级，不得互相替代。

### 3.1 真实道路路测（P0）

| 项 | 状态 | 待验证内容 |
|---|---|---|
| **NAV-19 导航态电子眼 / 区间测速 / 超速提醒**（`a19f41f` / v3.1.1 口径统一） | ✅ UI/动效/交互（Debug 演示页真机复测）+ 单测 / 🟡 真实道路【未验证】 | 真实道路上 `MergedBaiduProvider` 的 HTTP 巡航下发、顶部内嵌提醒栏、左下角竖向三卡、仅以电子眼/区间自身限速触发的标红与 `SEVERE` 全屏四边红光闪烁、共享阈值联动（超速提示音已于 v3.1.1 移除） |
| **CRUISE-06 HTTP 巡航：码值 53 / 丢星重置 / 过点淘汰**（`a19f41f`） | 🟡 | 实车经过单点测速与区间测速路段：确认 `53` 非测速过滤、丢星/隧道 >5s 恢复即时重查（不再空等 30s）、`PassedCameraTracker` 通过后约 25–40m 自动淘汰且路口等红灯不误删、不淘汰区间起终点（`rawType 5/9`） |
| **CRUISE-03 区间测速** | 🟡 | 跨 link、终点缺失、60s cooldown、70% 速度覆盖率隐藏平均圆盘 |
| **CRUISE-04 电子眼 800m / 提示与警示分离 / 巡航全屏红光 / 纯 HTTP 降级**（v3.1.1） | ✅ 真机演示 + 单测 / 🟡 真实道路【未验证】 | 800m 逐段验证；道路限速仅展示、警示唯一依据电子眼/区间自身限速（不回退道路限速）、巡航 `SEVERE` 全屏四边红光闪烁（已真机演示确认）、以及超视距过期降级纯 HTTP 巡航实车表现均为【未验证】 |
| **CRUISE-05 HTTP 巡航 `lane_info` / 区间中点 / 残留 `cameraSpeedLimit` / 配额 302** | 🟡 | `287d06b`/`c33ea81` 代码 + 单测通过，待真机 |
| **CRUISE-01 巡航红绿灯稳定性** | 🟡 | 倒计时是否仍抖动、胶囊首次出现距离是否稳定（300m 是上限不是保证） |

### 3.2 导航路试与语音（P0）

| 项 | 状态 | 待验证内容 |
|---|---|---|
| **NAV-14 真实左右转图标/语音误判“直行”**（`5c8d497`） | 🟡 | 字节码已定位根因（运行时 `turnIconName` 为 `turn_*.png`，旧解析器未剥离前缀导致兜底 `STRAIGHT`），已补齐 96 种映射；**待真机路试** |
| **NAV-15 起步 >500m 播报距离失真**（`5c8d497`） | 🟡 | 550–1000m 就近百米四舍五入 + `cue.key` 去重、501–549m 并入 500 桶；**待真机路试** |
| **NAV-16 组合车道丢方向 / 箭头造型 / 分支级高亮**（`5c8d497` / v3.1.5 `8af6a35` / v3.1.6 / v3.1.8） | 🟡 | `2cross`/`3cross` 解码与 `!isGray` 推荐态、丁字路口直角分叉箭头；v3.1.5 重绘三向 `FORK_BOTH` 为 `1.28:1` 宽画布并仅微扩三向单格宽度；v3.1.6 基于 `carnavi:9.0.2` `model.m`/`nplane` 15 位方向位掩码解析 `NavLane.recommendedDirections`，`LaneGuide` 对推荐分支真子集做双层分色（推荐分支原色，其余 `White 36%` / `tint 32%` 置灰），其余回退整支统一色；v3.1.8 新增 `resolveUturnCompanionDirection` 使三向掉头车道优先绘制推荐伴随分支；**真机导航观感与真实道路 `resName` 样本【未验证】** |
| **NAV-13 进导航视角/比例尺顿挫跳变**（`5c8d497`） | 🟡 | 移除启动期冗余相机写入与重复主题刷新后的静止起步观感 |
| **TTS-01 导航语音双来源 / 百度原生 4 档 / MiMo 5 音色**（v3.1.5 `8af6a35` / v3.1.7 `6850a1b`） | ✅(室内冒烟+单测) / 🟡(听感) | 「精简播报」↔「百度原生（详细/简洁/仅警示/静音）」与 5 音色切换：队列衔接无截断、抢占打断自然、无残留拼音/音效占位词、退出导航立即停播、锁屏/切后台继续播报；v3.1.5 `米，` 停顿与转向词第三声 `zhuǎn` 提示、v3.1.7 `ARRIVE` 固定「前方X米，到达目的地」与原生「到达进入目的地」清洗均待实机听感确认 |

### 3.3 主题 / 设置 / 地图（P0–P1）

| 项 | 状态 | 待验证内容 |
|---|---|---|
| **THEME-01 导航深色模式无效**（`9db33d5`） | 🟡 | 字节码已定位根因并全链路修复（`BMThemeMode 21/1` + `switchDayOrDarkTheme` + 官方 `setDayNightMode` + `setMapType` 后重应用）；**待真机白天/夜间实测** |
| **THEME-02 零百页/弹窗/开始导航按钮深色异常**（`9db33d5`） | 🟡 | 深色模式下无白底、无低对比度文字；冷启动恢复上次外观模式 |
| **MAP-01 退出导航后底图 POI / 单指拖动恢复**（`09d23d3`） | 🟡 | 已改浏览态参数 `0`（`handleMapThemeAndScene(0,0)`/`setNaviMapMode(0)`/`removeNaviMapListener()` + `forceSetMapThemeScene(theme,0)`）；**待真机复验**。绿边/路线/原生气泡已在 2.9.4 验证；`09d23d3` 另补导航期 `setMultiRouteEnable(false)` 与气泡层清理（待复验）。**仍严禁重建 `TextureMapView`。** |
| **NAV-10 导航闲置 2–3 分钟闪退（`BNGlide4`）**（`09d23d3`） | 🟡 | 真机已定位根因（缺 `glide:4.16.0` → `RGFullViewBtn` 抛 `NoClassDefFoundError` → `System.exit(10)`），已补依赖与 `NaviSdkDependencyTest`；**待真机复验** |
| **UI-01 设置页触摸/穿透/零百闪退/返回滚回顶部** | 🟡 | `287d06b`/`0b18a2c`/`c6b614b` 代码已改；平台默认转场与设置页跟手度已真机复测通过（`a4f4f9f`），其余待复验 |
| **UI-02 设置页/数据服务页转场掉帧**（`c6b614b`） | ✅/🟡 | 已改独立原生 Activity；跟手度已真机通过，GitHub 链接跳转待复验 |
| **MAP-05 退出后立即再导航** | ✅/🟡 | 2.9.4 短时冒烟已验；长时连续导航见 §2 `O02` |
| **F10 / F01 / G03** | 🟡 | 2.9.4 正常路径装机通过；极窄后台窗口、320ms 边界与真实道路 `loc.ts` 时钟假设顺路观察 |
| **LOC-01 定位多源/三级** | 🟡 | `6ccbf0c` 补齐 `LocationOwnerGate` 共享生命周期；2.9.4 正常路径冒烟通过，室内/高架/隧道极端场景未测 |
| **零百实车 0–100 精度与语音/终点容差**（v3.1.0） | ✅(真机模拟) / 🟡(实车未验证) | 极简 UI、自动待命、本地 MiMo 离线 60/100 语音试听（默认冰糖）、低速误触静默重置与历史单删二次确认已通过真机 Debug 桌面模拟验收（2026-12-10）；**因当前无车，真实道路 1 Hz 0–100 精度、100 km/h 听语音后松油门/电车动能回收与 `12 km/h` 终点容差匹配、实车振动下加速度计误触率及车载蓝牙闲置唤醒播报均为【未验证】，待有车后实车路测** |
| **主页仪表与胶囊排版实车联调**（`a19f41f`） | ✅(演示页) / 🟡(实车) | 160 满表动态限速牌无裁切、主表锚定、贴底三档自适应已在 Debug 演示页真机复测；实车道路动态联调待路测 |
| **CORE-01 并发 / `SecretStore` / FGS / TTS / `NavTrace`** | ✅(室内冒烟+单测) / 🟡(长时/室外) | B18（`6ccbf0c`）已完成瞬时异常保盘、算路回调护栏、`_state` 原子更新、`TtsPlayer` 离主线程 `prepare()` 与孤儿 WAV 清理、红绿灯 1Hz 去冻结、`CruiseUiState` 脱敏、零百定位引用计数；长时与室外待路测 |

---

## 4. 文档与代码一致性复核（2026-12-13，已收口）

| 项 | 状态 | 事实 |
|---|---|---|
| **Q-30 搜索附属设施降权的「门」意图判定** | ✅ 已修复（单测确认） | `SearchRanking.AUXILIARY_INTENT_TOKENS` 已移除裸字符 `"门"`，改为具体方位/类型门词 + `NUMBERED_GATE_INTENT` 正则，并补齐「厦门北站」「澳门」「东门」「1号门」单测（+2 例）。 |
| **Q-29 `RoadData.confidence` 无消费点** | ✅ 已明确决策（暂不门控） | 写入 `DECISIONS_AND_BOUNDARIES.md` §2.18：缺乏实车 `VA-G01` 对照前暂不做概率阈值门控，避免误隐藏正常限速/电子眼。 |
| **Q-17 死代码清理** | ✅ 已清理 | 已删除无调用的 `MapSceneController.applyNaviZoom()`、`LimitTransitionDetector` 与未接线的 `JsonlDebugLogger`（及 `BaiduCruiseProvider` 冗余 `logger` 形参）。 |
| **Q-03 / ENG-05 2.9.2 历史开发日志标注** | ✅ 已关闭 | 已在 `docs/VELORA_MAP_SPEC_2.9.2.md` 顶部补充【历史快照】声明，明确以源码和 `project-docs/` 为准。 |
| **Q-31 统一 Release 打包与签名脚本** | ✅ 已落地 | 已新增零密钥脚本 `tools/release-apk.ps1`（单测 + `assembleRelease` + `zipalign -P 16` + `apksigner` + 安全校验），并清理过期的 `dist/Velora-preview-debug.apk` 冻结包。 |
| **Q-32 Baseline Profile / `profileinstaller`** | ⏸ 已搁置 | B19 已解决可观测首次展开掉帧，macrobenchmark 维护成本大于收益，按用户决策暂不做。 |
| **单测基线 365 与源码一致** | ✅ 已核实 | 按源码与测试报告统计：`app/src/test` **365**，2026-12-20 v3.1.8 实跑 `testDebugUnitTest` 与 `testReleaseUnitTest` 双端均为 363 passed / 0 failures / 2 live skipped（较 v3.1.7 发版基线 361 / 359 净增 +4：`SearchRankingTest` +3、`LaneGlyphTest` +1）。 |
| **三向组合车道箭头重绘与 MiMo TTS 转向读音加固（v3.1.5，2026-12-17）** | ✅ 单测确认 / 🟡 真机与听感【未验证】 | ① `LaneGuide` 重绘 `FORK_BOTH`（左转+直行+右行）为 `1.28:1` 宽画布、`armY = 0.57` 平滑 90° 圆角与竖向锚定线宽 `h * 0.105f`，仅对三向单格微扩 `iconWidth + 14.dp`（嵌入式约 `50.5dp × 46dp`，托盘总高 `60dp` 与其余单格不变），消除直行与左右箭头翼片圆头粘连；② `NavVoiceText` 在 `米` 后加逗号停顿、`TtsPlayer` 对含 `左转`/`右转`/`转弯`/`转向` 的播报在 `user` 风格指令追加第三声 `zhuǎn` 发音提示（同时覆盖精简与百度原生播报）。双端单测与 `tools/release-apk.ps1` 通过，真机实景与实机听感待验证。 |
| **路线预览横向卡片与预估过路费（v3.1.4，2026-12-17）** | ✅ 真机确认 + 单测确认 | 3+ 条路线切换横向 `LazyRow`（2 满卡 + 第 3 卡露边，消除长途时间/公里/红绿灯截断），接入 `BNRoutePlanItem.getToll()`（小客车模式无 `hasEtcPermission` 门控）于卡片首行右侧仅 `> 0` 显示 `¥金额` 并写 `NavTrace`；**2026-12-17 正式版签名包真机实测通过**。 |
| **红队审计 6 项修补（`f1a658d`，2026-12-16）** | ✅ 单测确认 / 🟡 真机与真实道路【未验证】 | 已完成：① `RoadDataMerger` 800m 近端相机优先不让远端 Horizon 遮蔽近端 HTTP；② 主页巡航区间胶囊 `≤ 500m` 才显示「区间测速结束」并与导航 HUD/演示共享 `IntervalEngine` 纯函数；③ 超视距红绿灯缺时间戳归零不伪造本地 `now` 且不遮蔽 HTTP 动态灯回退；④ 零百 `isUsableAccelSample` 复用 `LocationQuality.canShowSpeed`（精度+新鲜度）且加速度计辅助默认关闭对齐 PRD/Web；⑤ `SecretRedaction` 运行时密钥注册覆盖全端落盘二次擦除，`DiagReportBuilder`/`DiagActivity` 导出默认脱敏精确坐标与轨迹（可选开启路测轨迹）；⑥ Android 12+ 仅大致位置主页引导卡与零百 `ACCESS_FINE_LOCATION` 判定。均已双端单测与 `assembleRelease` 通过，实机与真实道路待验证。 |
| **复合车道推荐方向分支级高亮（v3.1.6，2026-12-18）** | ✅ 字节码核实 + 单测确认 / 🟡 真机观感【未验证】 | `carnavi:9.0.2` `model.m`/`nplane.a`/`nplane.b` 证实 `resName` 对应 15 位方向位掩码（每方向 active/bright 位）；`LaneDrawableMapper` 产出 `NavLane.recommendedDirections`（`2cross_turn_left`=左亮、`2cross_left_straight`=直亮、`3cross_turn_left/right/straight`=单支亮、`*_bright` 全亮、`*_gray`/特殊为空），`LaneGuide` 仅对推荐分支真子集双层分色（嵌入 `White 36%` / 非嵌入 `tint 32%` 置灰其余分支），单方向/非推荐/特殊/空/全覆盖/无交集回退整支统一色；`BaiduDtos.direction_highlight` 仅用于 HTTP 巡航，未切换导航车道数据源。双端单测 `358 / 356 passed / 0 failures / 2 skipped`、`tools/release-apk.ps1` 签名核验通过并发布 GitHub Release `v3.1.6`；真机导航与真实道路样本待验证。 |
| **到达播报文案修复（v3.1.7，2026-12-19）** | ✅ 单测确认 / 🟡 实机听感【未验证】 | `NavVoiceText.navVoiceCue` 对 `NavManeuver.ARRIVE` 固定播报「前方X米，到达目的地」（key `turn|ARRIVE|目的地|${node}`，不拼接终点 `roadName`），`maneuverText(ARRIVE)` 仍为「到达」，`arrived` 优先且保持「已到达目的地」；`BaiduTtsTextSanitizer` 对百度原生 TTS 精确清洗「到达进入目的地」→「到达目的地」。双端单测 `361 / 359 passed / 0 failures / 2 skipped`、`tools/release-apk.ps1` 签名核验通过并发布 GitHub Release `v3.1.7`；真机/实机听感待验证。 |
| **搜索排序 CE-006 加固与三向掉头伴随分支优选（v3.1.8，2026-12-20）** | ✅ 单测确认 / 🟡 真机搜索与导航观感【未验证】 | ① `SearchRanking` 增加 `compact()` 标点无关匹配（含纯标点空串防护）、公交站（名称/标签含公交站或公交/巴士）与带左右边界的编号/字母出入口（`1号口`/`2口`/`A口`/`B1口`/`1号出入口`，不误伤「厦门」「汉口」「3M口腔诊所」「360口腔医院」「Nike口碑店」「e口岸大厦」）降权、显式「公交/巴士/出入口」意图豁免、地铁↔公交错配降权（具体第 5 档 + 分类距离前惩罚），Q-30 门规则不变；② `LaneGuide` 新增 `resolveUturnCompanionDirection` 令三向掉头车道优先绘制推荐伴随分支。双端单测 `365 / 363 passed / 0 failures / 2 skipped`、`tools/release-apk.ps1` 签名核验通过并发布 GitHub Release `v3.1.8`；真机复测待验证。 |

---

## 5. 已修复并已验证的历史（索引）

以下条目**已修复且有验证证据**，正文已冷归档至 `archive/BUG_TRACKER_2.9.2_TO_2.9.5.md` §0.1（含提交、日期与验证方式）：`NAV-11`（导航中单指拖动 `yOffset` + 总览退出竞态，`b81fd2b` 真机复测通过）、`NAV-12`（导航 HUD 重叠，`5c8d497`+`b81fd2b` 真机通过）、`NAV-17`（总览↔跟随高度漂移，`b81fd2b` 真机通过）、`SEARCH-01`（地标缩写霸榜，`e2106a9` 真机验收）、`SEARCH-02`（路线终点圆点，`e2106a9` 真机验收）、`UI-03`（主页限速牌裁切/胶囊顶起/车道双干，`a19f41f` 演示页真机通过）、`UI-04`（冷启动首次展开小地图掉帧，B19 `00f59f7` 真机冷启动实测通过）、`F02`（真实导航/演示互斥）、HTTP 302 静止节流与 `[AUTH]` 脱敏（单测确认）、`exp/nav-activity` 实验结项（失败归档，结论：独立 NavActivity 方向禁止重蹈）。
