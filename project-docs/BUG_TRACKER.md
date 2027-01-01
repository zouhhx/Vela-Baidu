# BUG_TRACKER.md — 现行已知限制、SDK 硬边界与待验证项

> 基线：**v3.2.11 / versionCode 60**（发行 tag `v3.2.11` 已推送 `origin` 且公开包已上传 GitHub Release，2027-01-01 更新）。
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
| `O02` | 同进程二次导航卡顿（2026-12-20 用户确认已不再复现，已关闭） | 旧称 `NAV-09` |

---

## 1. SDK / 商务硬边界（⛔ / ℹ️，不可按 Bug 处理）

| 项 | 状态 | 事实与证据 |
|---|---|---|
| **MAP-04 导航中只显主路线** | ⛔ SDK 硬边界 | `BNRouteGuider.setIsOnlyDisplayMainRoute` 的 Java 方法存在，但 `carnavi:9.0.2` 的 .so 未实现 JNI，真机抛 `UnsatisfiedLinkError`；调用已移除，改以 `setMultiRouteEnable(false)` + 气泡层清理抑制备选气泡。**不要再重新接入。** |
| **NAV-18 商业高精车道级导航（HD Navi）** | ⛔ 商务权限边界 | 字节码证实 `IBNProfessionalNaviSetting.enableHdNavi(true)` 强校验 `BNaviAuthManager.hasHdNaviPermission()`（位掩码 `mAkPermission & 262144`）；当前普通 AK 鉴权回包 `ak_permission = 0`。已改用免费的「导航视角高度 → 近景 `20.0`」（`setFixedLevel`）触发标准矢量底图沥青路面与地面车道线。**不得在 UI 命名上误导为“车道级导航开关”。** |
| **导航态 SDK 电子眼回调** | ⛔ 商务权限边界 | `carnavi:9.0.2` 的 `IBNaviListener.onCameraInfoChanged` 强校验 `hasCarCameraInfoPermission()`（`mAp & 4`），当前 AK 为 `0` 恒返回 `null`；`onSpeedUpdate` 无门控可下发道路限速；SDK 无区间测速回调。故导航态电子眼/区间改由巡航链路透出（见 `DECISIONS_AND_BOUNDARIES.md` §12.8）。 |
| **CRUISE-02 超视距 WebSocket 车信 `lane_arrow`（历史误称“巡航车道不显示”）** | ℹ️ 仅超视距通道不采购（HTTP 巡航车道已可用） | 此前文档误将“超视距 WS 车信 `lane_arrow` 商业收费不采购”写成“巡航车道完全不可用”。**已核实更正**：百度巡航态路口车道数据只需免费 HTTP 小客车巡航接口（`/api_cruise/v1/detection` & `/refresh` 的 `steps[].guidance.visual_instructions[].lane_info[]`），**不依赖 WebSocket 超视距服务**，2026-12-23 实车路测已证实可在纯 HTTP 下发并展示；v3.2.6 尺寸与 1Hz 稳定性修补待复测（见 `CRUISE-06`）。仅超视距 WS 的商业 `lane_arrow` 维持不采购。 |
| **导航地图原生红绿灯** | ℹ️ 用户接受现状 | `setMapTrafficLightEnable(true)` 仍保留，但真机确认地图无原生红绿灯灯态/倒计时；HUD 灯是独立链路。不作为承诺，也不要再写成待修 Bug。 |
| **16 KB 页大小** | ℹ️ 兼容模式，非真正修复 | 6 个 arm64 原生库中 5 个已 16 KB 对齐，唯一不达标是百度导航库 `libapp_BaiduNaviApplib.so`（`0x1000`）。现用 `compileSdk 36` + `android:pageSizeCompat="enabled"` 让 Android 16 以兼容模式运行并抑制启动对话框；`targetSdk` 仍 34。真正修复需百度提供 16 KB 对齐版本。校验工具 `tools/check_16kb_alignment.py <apk>`，升级百度 SDK 后必须重跑。 |
| **ENG-02 APK 含密钥** | ℹ️ 已知安全事实 | 调试包 `debuggable=true`（含 `ProbeActivity`），**不外发**；公开发布包（`debuggable=false`）按统一发版策略内置 `local.properties` 全部公开体验密钥（地图 AK + 服务端 `HORIZON_AK` + MiMo Key）以支持开箱即用，Git 源码仓库仍严格保持零密钥。 |
| **个性化地图** | ℹ️ 已落地（合规边界留存） | 2026-12-21 已落地双套离线 `.sty` 极简自定义底图（默认开启）与大地图右下角「极简自定义 / 百度标准」切换；开启自定义样式时 `BaseMapInner` 标准审图号 API 返回空串，样式编辑严禁隐藏国界/省界/法定行政地名，且 `.sty` 不影响降级静态图。 |

---

## 2. 已知缺口 / 未定位问题

| 项 | 状态 | 说明 |
|---|---|---|
| **O02 同进程长时连续导航卡顿** | ✅ 已关闭（2026-12-20） | 早期 2.9.2 曾出现二次导航卡顿；2026-12-20 用户确认现版已不再复现并关闭。若日后实车再现，再经「诊断与日志 → 分享日志」抓日志重开。 |

---

## 3. 待真机 / 待真实道路验证（🟡）

> **原则：以下各项均为“代码 + 单测通过”，未拿到真机/真实道路实测结果前不得标记为已验证。**
> 「真机演示/室内冒烟」与「真实道路路测」是不同证据等级，不得互相替代。

### 3.1 真实道路路测（P0）

| 项 | 状态 | 待验证内容 |
|---|---|---|
| **NAV-19 导航态电子眼 / 区间测速 / 超速提醒**（`a19f41f` / v3.1.1 口径统一） | ✅ UI/动效/交互（Debug 演示页真机复测）+ 单测 / 🟡 真实道路【未验证】 | 真实道路上 `MergedBaiduProvider` 的 HTTP 巡航下发、顶部内嵌提醒栏、左下角竖向三卡、仅以电子眼/区间自身限速触发的标红与 `SEVERE` 全屏四边红光闪烁、共享阈值联动（超速提示音已于 v3.1.1 移除） |
| **CRUISE-06 HTTP 巡航：码值 53 / 丢星重置 / 过点淘汰 / 导航路线匹配 / 巡航车道 1 Hz 推进与转弯刷新**（`a19f41f` + v3.2.5 + v3.2.6 `7ab3f2e`） | ✅ 单测确认 / 🟡 真实道路【未验证】 | 2026-12-22 实车导航路测修补（v3.2.5）：去掉 Path B `120 m` 上限并加前方半球门控（`> 35 m` 且 `≥ 115°` 不选作前方电子眼，区间 `5/9` 豁免）、导航态透传激活路线做多候选匹配 + 走廊过滤（单点 `45 m` / 区间 `60 m`）+ `point_list` 收紧至 12 点、`CruiseRequestPolicy` 增加 `≥ 350 m && ≥ 15 s` 高速提前刷新、导航态隐藏自绘 1 Hz 蓝点 `markerHolder`。2026-12-23 实车巡航路测修补（v3.2.6 `7ab3f2e`）：新增 `CruiseLaneTracker` 缓存全部前方路口 `show/hide` 坐标并随 1 Hz GPS 本地推进/过线与转弯即时淘汰/同路空回包抗闪断，`CruiseRequestPolicy` 增加 `≥ 8 s && ≥ 40 m && ≥ 45°` 转弯提前刷新 + `trimTrackAfterTurn` 裁剪旧路轨迹，`BaiduMappers.selectCruiseRouteByHeading` 按车头航向择优分支并拒绝借用交叉支路车道；2D 纯 HTTP 仍存在高架/地面同向正叠与无路口/缺地图数据天然上限，全部实车表现待复测。 |
| **CRUISE-03 区间测速** | 🟡 | 跨 link、终点缺失、60s cooldown、70% 速度覆盖率隐藏平均圆盘 |
| **CRUISE-04 电子眼 800m / 提示与警示分离 / 巡航全屏红光 / 纯 HTTP 降级**（v3.1.1） | ✅ 真机演示 + 单测 / 🟡 真实道路【未验证】 | 800m 逐段验证；道路限速仅展示、警示唯一依据电子眼/区间自身限速（不回退道路限速）、巡航 `SEVERE` 全屏四边红光闪烁（已真机演示确认）、以及超视距过期降级纯 HTTP 巡航实车表现均为【未验证】 |
| **CRUISE-05 HTTP 巡航 `lane_info` / 区间中点 / 残留 `cameraSpeedLimit` / 配额 302** | 🟡 | `287d06b`/`c33ea81` 代码 + 单测通过，待真机 |
| **CRUISE-01 巡航红绿灯稳定性** | 🟡 | 倒计时是否仍抖动、胶囊首次出现距离是否稳定（300m 是上限不是保证） |

### 3.2 导航路试与语音（P0）

| 项 | 状态 | 待验证内容 |
|---|---|---|
| **NAV-14 真实左右转图标/语音误判“直行”**（`5c8d497`） | ✅ 真机确认（2026-12-20） | 已补齐 96 种 `turn_*.png` 映射，用户真机实测通过 |
| **NAV-15 起步 >500m 播报距离失真**（`5c8d497`） | ✅ 真机确认（2026-12-20） | 550–1000m 就近百米四舍五入 + `cue.key` 去重，用户真机实测通过 |
| **NAV-16 组合车道 / 箭头造型 / 分支级高亮**（`5c8d497` / v3.1.5 / v3.1.6 / v3.1.8） | ✅ 真机确认（2026-12-20） | 组合车道解码、三向 `FORK_BOTH` 宽画布、复合车道推荐方向分支级高亮与三向掉头伴随分支优选均已单测通过，用户 2026-12-20 真机实测确认正常 |
| **NAV-13 进导航视角/比例尺顿挫跳变**（`5c8d497`） | ✅ 真机确认（2026-12-20） | 移除启动期冗余相机写入与重复主题刷新，用户真机实测通过 |
| **TTS-01 导航语音双来源 / 到达播报 / 精简节奏防打断 / 生僻地名 / 锁屏保活**（v3.1.5 / v3.1.7 / v3.2.7 `4c56a5f`） | ✅ 到达播报真机通过 / ✅ v3.2.7 修复单测确认 / 🟡 实车听感与锁屏【未验证】 | v3.1.7 到达播报文案已于 2026-12-20 真机通过；v3.2.7（2026-12-24）针对实车日志完成 3 项修补（`CE-014`/`CE-015`）：① 锁屏保活（导航态 `PARTIAL_WAKE_LOCK` + `onBackground/onForeground` + `AudioAttributes`/`AudioFocus` + `IOException` 单次快重试）；② 精简播报 4 档实距取整（`1000/500/200/50 m`）+ `CompactTtsDispatcher` 播完不掐断路名与同转向冷却；③ 「甪直」等生僻地名整词词表与百度原生拼音提取转 `user` 提示。全部听感、防打断与长时锁屏待实车复测（三星机型需同步核对系统电池不受限制） |
| **NAV-20 导航「自动」双近景自适应视角（`20.8f ↔ 20.0f`）与中途轻触归位**（v3.2.10 / `0a21b5f` / `CE-018`） | ✅ 单测确认 / 🟡 实车【未验证】 | 基于 2026-12-28 夜间实车截图与 `mode_1`/`mode_21` `navimap.sty` 标定（`lvl[20]` 即 `zoom >= 20.0f` 启用详细车道绘制），将 `MODE_AUTO` 改为自研 `AutoNavCameraController` 双近景迟滞自适应（城市低速/路口 `20.8f` ↔ 高速/快速路 `20.0f`，650ms 步进 + `needsAutoZoomReconcile` 中途轻触中止归位 + 总览/回正锚定活跃双近景档）。已随 `v3.2.10` 发版，待实车覆盖城市低速、路口、高速、白天/夜间与总览后回正验收 |
| **TTS-02 MiMo TTS 4.5s 超时 + 6s 过期丢弃 + 系统离线兜底（2A）与分阶段耗时日志**（v3.2.10） | ✅ 单测确认 / 🟡 实车【未验证】 | 针对 12-28 实车日志 MiMo HTTP 中位 `5.2–6.4s`、长尾 `16–43s` 问题，收紧 `callTimeout=4.5s`、超时不重试、`6s` 过期静默丢弃、超时/失败自动切换 `AndroidLocalTtsFallback`（补 Manifest `TTS_SERVICE` `<queries>`），并接入 `TtsHttpTimingListener` 输出 `dnsMs/tcpMs/tlsMs/ttfbMs/bodyMs/reused/connects/reqId` 供实车区分建连/VPN 绕行与服务端排队 |
| **CRUISE-07 巡航 HTTP 配额收敛、车标显示平滑与车道持续显示**（v3.2.10） | ✅ 单测确认 / 🟡 实车【未验证】 | ① `CruiseRequestPolicy` 调优至 `60s` 常规 / `30s+800m` 高速 / `15s+80m+50°` 转弯（导航态关闭转弯刷新）/ `90s` 静止无数据重试 + `[HTTP] req` 脱敏频率日志；② `BrowseCarMarkerSmoother` 纯显示层平滑巡航/浏览态车标（绝不回流数据层）；③ `CruiseLaneTracker` 取消 500m 显示门控持续展示有效前方车道，补 `150s` 过期清除与远距离转弯清除 |
| **CRUISE-08 巡航/浏览态背景地图/相机同帧平滑跟随与展开态手势让权**（v3.2.11 / `fc91055` / `CE-025`） | ✅ 源码确认 + 单测确认 / 🟡 真机与实车【未验证】 | 针对 `CE-019` 车标平滑后小地图与展开大地图仍因原 `20 m+` 死区与 `450 ms` `animateMapStatus` 硬追出现周期性偏离与回中跳动的问题，新增纯显示层 `BrowseMapCameraFollower` 在行驶/良好室外 GNSS（`accuracyM <= 25 m`）下与 `BrowseCarMarkerSmoother` 同帧更新相机中心（保留缩放/旋转/俯仰），仅静止低精度保留室内防抖，脱离死区/手势/回中/收起存在残余偏移时 `420 ms` 三次缓出平滑收敛；展开大地图单指拖图脱离跟随、双指缩放暂停并保留新缩放，点回中/收起/退导航恢复。绝不回流业务数据层；小地图与展开大地图行驶连续性、静止/起步/转向、手势与切后台/进退导航表现待真机与实车验证 |

### 3.3 主题 / 设置 / 地图（P0–P1）

| 项 | 状态 | 待验证内容 |
|---|---|---|
| **THEME-01 导航深色模式**（`9db33d5`） | ✅ 真机确认（2026-12-20） | 自托管底图深色主题与夜间防眩目全链路修复，用户真机实测通过 |
| **THEME-02 零百页/弹窗/开始导航按钮深色适配**（`9db33d5`） | ✅ 真机确认（2026-12-20） | 深色模式下无白底与低对比度文字、冷启动恢复外观模式，用户真机实测通过 |
| **MAP-01 退出导航后底图 POI / 单指拖动恢复**（`09d23d3`） | ✅ 真机确认（2026-12-20） | 浏览态参数 `0` 纠偏与复位链已通过用户真机验证（仍严禁重建 `TextureMapView`） |
| **NAV-10 导航闲置 2–3 分钟闪退（`BNGlide4`）**（`09d23d3`） | ✅ 真机确认（2026-12-20） | 已补 `glide:4.16.0` 与 `NaviSdkDependencyTest`，用户真机实测通过 |
| **UI-01 设置页触摸/穿透/零百/返回滚动** | ✅ 真机确认（2026-12-20） | 独立原生 Activity、平台默认转场、返回保持滚动均已通过用户真机验证 |
| **UI-02 设置页/数据服务页转场与 GitHub 链接**（`c6b614b`） | ✅ 真机确认（2026-12-20） | 独立原生 Activity、跟手度与关于页 GitHub 链接跳转均已通过用户真机验证 |
| **MAP-05 退出后立即再导航** | ✅ 已关闭 | 2.9.4 短时冒烟通过；2026-12-20 用户确认现版二次导航不再卡顿（`O02` 已关闭） |
| **F10 / F01 / G03** | ✅ 已销账（2026-12-20） | 2.9.2 古董审计追踪尾巴，按用户确认清理销账 |
| **LOC-01 定位多源/三级** | 🟡 | `6ccbf0c` 补齐 `LocationOwnerGate` 共享生命周期；2.9.4 正常路径冒烟通过，室内/高架/隧道极端场景未测 |
| **零百实车 0–100 精度与语音/终点容差**（v3.1.0） | ✅(真机模拟) / 🟡(实车未验证) | 极简 UI、自动待命、本地 MiMo 离线 60/100 语音试听（默认冰糖）、低速误触静默重置与历史单删二次确认已通过真机 Debug 桌面模拟验收（2026-12-10）；**因当前无车，真实道路 1 Hz 0–100 精度、100 km/h 听语音后松油门/电车动能回收与 `12 km/h` 终点容差匹配、实车振动下加速度计误触率及车载蓝牙闲置唤醒播报均为【未验证】，待有车后实车路测** |
| **主页仪表与胶囊排版实车联调**（`a19f41f`） | ✅(演示页) / 🟡(实车) | 160 满表动态限速牌无裁切、主表锚定、贴底三档自适应已在 Debug 演示页真机复测；实车道路动态联调待路测 |
| **CORE-01 并发 / `SecretStore` / FGS / TTS / `NavTrace`** | ✅(室内冒烟+单测) / 🟡(长时/室外) | B18（`6ccbf0c`）已完成瞬时异常保盘、算路回调护栏、`_state` 原子更新、`TtsPlayer` 离主线程 `prepare()` 与孤儿 WAV 清理、红绿灯 1Hz 去冻结、`CruiseUiState` 脱敏、零百定位引用计数；长时与室外待路测 |

---

## 4. 文档与代码一致性复核（2026-12-13，已收口）

| 项 | 状态 | 事实 |
|---|---|---|
| **Q-30 搜索附属设施降权的「门」意图判定** | ✅ 已修复（单测确认） | `SearchRanking.AUXILIARY_INTENT_TOKENS` 已移除裸字符 `"门"`，改为具体方位/类型门词 + `NUMBERED_GATE_INTENT` 正则，并补齐「厦门北站」「澳门」「东门」「1号门」单测（+2 例）。 |
| **Q-29 `RoadData.confidence` 无消费点** | ✅ 已明确决策（暂不门控） | 写入 `DECISIONS_AND_BOUNDARIES.md` §2.18：缺乏实车高架/主辅路对照前暂不做概率阈值门控，避免误隐藏正常限速/电子眼。 |
| **Q-17 死代码清理** | ✅ 已清理 | 已删除无调用的 `MapSceneController.applyNaviZoom()`、`LimitTransitionDetector` 与未接线的 `JsonlDebugLogger`（及 `BaiduCruiseProvider` 冗余 `logger` 形参）。 |
| **Q-03 / ENG-05 2.9.2 历史开发日志清理** | ✅ 已关闭 | 旧 `docs/VELORA_MAP_SPEC_2.9.2.md` 及 `docs/legacy/`、`docs/evidence/`、`backend/`、`prototype/` 已于 2026-12-20 彻底清理删除。 |
| **Q-31 统一 Release 打包与签名脚本** | ✅ 已落地 | 已新增零密钥脚本 `tools/release-apk.ps1`（单测 + `assembleRelease` + `zipalign -P 16` + `apksigner` + 安全校验），并清理过期的 `dist/Velora-preview-debug.apk` 冻结包。 |
| **Q-32 Baseline Profile / `profileinstaller`** | ⏸ 已搁置 | B19 已解决可观测首次展开掉帧，macrobenchmark 维护成本大于收益，按用户决策暂不做。 |
| **单测基线 473（v3.2.11 已发版）与源码一致** | ✅ 已核实 | 按源码与测试报告统计：`v3.2.11 (60)` 实跑 `testDebugUnitTest` 与 `testReleaseUnitTest` 双端均为 **473 / 471 passed / 0 failures / 2 live skipped**（较 `v3.2.10` 460 净增 +13：`BrowseMapCameraFollowerTest` 13 条覆盖同帧跟随、转向、静止/起步、室内低精度防抖、高速掉帧不滞后、粗定位、隧道/断定直切、锁屏暂停、展开态单指拖图脱离/回中、双指缩放让权、收起归中、进退导航与 `reducedMotion`）。 |
| **导航顶部一体化引导卡单行扁平紧凑化与车道退场防闪空（v3.2.9 `2a0b40d` / `CE-017`）** | ✅ 真机确认（2026-12-26）+ 单测确认 | 将最上层转向由上下两行堆叠（`84–104dp`）重构为 `56dp` 恒定高度单行横向排布（`NavCompactTurnRow` + `resolveNavTurnRowMetrics` 双档自适应，优先保距离清晰、长路名末尾省略不折行）；保持嵌入式车道 `46dp` 单格与测速条内部图标/字号/配色不变，收紧外层上下内边距（车道托盘 `56dp`、测速条 `48dp`，三者全开 `205–225dp → 161dp`，外圆角微调为标准 `SlmShapes.lg 20dp`）；三层退场缓存最后非空内容防收起闪塌。**2026-12-26 用户装包真机预览确认满意。** |
| **导航车道中途消失修复与高架桥下观测/择优（v3.2.8 `53da13b` / `CE-016`）** | ✅ 单测确认 / 🟡 实车【未验证】 | 基于 2026-12-25 实车日志与 14:00 截图完成：① 移除 `BaiduNavSource.onGuideInfoUpdate` 按 `maneuverChanged` 抢清 `lanes`（由 `onLaneInfoUpdate(SHOW/UPDATE/HIDE)` + 偏航/到达/退导航独占，解决长江中路 1.4 km 处 `STRAIGHT→RIGHT` 误清第二大道 4 车道长达 59s 的问题），`info.roadName` 为空优先保留上帧转向路名，并在 `[LANE]` 补 `parsed=` 计数；② 接入 `onMainSideBridgeUpdate` 只读 `[BRIDGE]` 日志与 `[CAM]` 去重日志，导航态 `onSpeedUpdate` 道路限速透传至 `BaiduMappers.selectRoute` 供 2D 重叠高架/地面多候选限速相容择优；③ `BaiduCruiseProvider` 在静止等红灯时保留 90s 内最近有效移动航向辅助 `selectCruiseRouteByHeading`。实车表现与桥下日志待复测。 |
| **导航 TTS 锁屏保活、精简播报 1A+2A 与多音字 3A（v3.2.7 `4c56a5f` / `CE-014` & `CE-015`）** | ✅ 单测确认 / 🟡 实车听感与锁屏【未验证】 | 基于 2026-12-24 实车诊断日志定位并修复：① 锁屏 6–26s 后因缺少导航态 `PARTIAL_WAKE_LOCK` 叠加三星 MARs 导致主线程冻结 400s——改为导航激活期间持有有限时长 `PARTIAL_WAKE_LOCK`（退出/失败/销毁严格释放）、`ON_STOP`/`ON_START` 联动 `guideManager.onBackground()/onForeground()`、`TtsPlayer` 补齐 `AudioAttributes` + `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` 与单次 `IOException` 250ms 快重试及轻量 `[TTS]` 埋点；② 精简播报改为 `1000/500/200/50 m` 4 档实距取整并接入 `CompactTtsDispatcher` 走 `speakAndWait` 防止路名被掐断与同转向连报；③ 「甪直」等整词词表与百度原生 `(pinyin)` 提取转 `user` 指令；不动百度原生简洁模板、不加超速人声或警示音。 |
| **巡航主页车道尺寸放大与 360×780dp 分档修复（v3.2.6 / `CE-013`）** | ✅ 单测确认 / 🟡 真机与实车【未验证】 | 按 2026-12-23 用户确认保持白底黑图标卡片样式不变，修复 `CruiseScreen.resolveCruiseLowerMetrics` 中 `belowHeight < 225dp` 在 S24（`belowHeight ≈ 205dp`）单组件场景下误压进 `COMPACT` 的问题，将三档巡航车道放大为 `68×58 / 58×50 / 48×42 dp`（横屏 `48×42 dp`）、`LaneGuide` 非内嵌箭头占格比提至 `0.64f`；同时从同次日志证实切后台 30–60s 回前台速度短暂归零系三星 MARs 后台定位节流（`14:55:28 → 14:56:03` 零回调）叠加 5.5s 陈旧速度保护，属系统电源策略，不加保活。 |
| **Compose 隐藏层动画停转与根部导航态低频隔离（v3.2.4 / `CE-011`）** | ✅ 单测确认 / 🟡 真机【未验证】 | 将 `CruiseLayer` 的 `visible` 透传至 `CruiseContent` → `SpeedGauge(animateInfinite)` 与 `TrafficLightCapsule(active)`，停掉离布局隐藏主页层的未锁速呼吸/严重超速闪烁/黄闪无限动画与 250ms 倒计时循环；`CruiseScreen` 根部改为订阅低频 `CruiseShellNavState(route, fullView)`，全量 `navSource.state` 下沉至 `NavHud` 的 `AnimatedVisibility(visible = navActive)` 内按需订阅。双端单测与 `release-apk.ps1` 通过，真机体验待顺路确认。 |
| **极简自定义离线 `.sty` 底图与右下角风格切换（v3.2.2 + v3.2.3 样式与切换修复）** | ✅ 真机确认（2026-12-21）+ 单测确认 | v3.2.2 落地双套 `.sty` 与右下角 `MapStyleButton`/`MapStylePopover` 后，v3.2.3 经两轮真机复测完成全部修补：① 高缩放黑河（剥离水系 `field 7`）、② 路名字号收小至 `18–21`、③ 深色桥涵与亮白设施线压暗、④ 浅→深→浅回切后部分通道短条卡死深色 `#415168`（补全 `z=14–17` 缺失 `fid` + 浏览态切主题前先关自定义样式并 `forceSetMapThemeScene` 复位基座）、⑤ 高缩放精细路面绿化隔离带与三角岛偏亮（`501723, 501778, 501785, 61848–61949` 等调柔和为 `#DCE6DD` / `#1F2A24`），并升 `CACHE_VERSION = 3`。**2026-12-21 用户覆盖安装 `Vela-v3.2.3-public.apk` 真机实测确认全部通过。** |
| **三向组合车道箭头重绘与 MiMo TTS 转向读音加固（v3.1.5，2026-12-17）** | ✅ 单测确认 / 🟡 真机与听感【未验证】 | ① `LaneGuide` 重绘 `FORK_BOTH`（左转+直行+右行）为 `1.28:1` 宽画布、`armY = 0.57` 平滑 90° 圆角与竖向锚定线宽 `h * 0.105f`，仅对三向单格微扩 `iconWidth + 14.dp`（嵌入式约 `50.5dp × 46dp`，托盘总高 `60dp` 与其余单格不变），消除直行与左右箭头翼片圆头粘连；② `NavVoiceText` 在 `米` 后加逗号停顿、`TtsPlayer` 对含 `左转`/`右转`/`转弯`/`转向` 的播报在 `user` 风格指令追加第三声 `zhuǎn` 发音提示（同时覆盖精简与百度原生播报）。双端单测与 `tools/release-apk.ps1` 通过，真机实景与实机听感待验证。 |
| **路线预览横向卡片与预估过路费（v3.1.4，2026-12-17）** | ✅ 真机确认 + 单测确认 | 3+ 条路线切换横向 `LazyRow`（2 满卡 + 第 3 卡露边，消除长途时间/公里/红绿灯截断），接入 `BNRoutePlanItem.getToll()`（小客车模式无 `hasEtcPermission` 门控）于卡片首行右侧仅 `> 0` 显示 `¥金额` 并写 `NavTrace`；**2026-12-17 正式版签名包真机实测通过**。 |
| **红队审计 6 项修补（`f1a658d`，2026-12-16）** | ✅ 单测确认 / 🟡 真机与真实道路【未验证】 | 已完成：① `RoadDataMerger` 800m 近端相机优先不让远端 Horizon 遮蔽近端 HTTP；② 主页巡航区间胶囊 `≤ 500m` 才显示「区间测速结束」并与导航 HUD/演示共享 `IntervalEngine` 纯函数；③ 超视距红绿灯缺时间戳归零不伪造本地 `now` 且不遮蔽 HTTP 动态灯回退；④ 零百 `isUsableAccelSample` 复用 `LocationQuality.canShowSpeed`（精度+新鲜度）且加速度计辅助默认关闭对齐 PRD/Web；⑤ `SecretRedaction` 运行时密钥注册覆盖全端落盘二次擦除，`DiagReportBuilder`/`DiagActivity` 导出默认脱敏精确坐标与轨迹（可选开启路测轨迹）；⑥ Android 12+ 仅大致位置主页引导卡与零百 `ACCESS_FINE_LOCATION` 判定。均已双端单测与 `assembleRelease` 通过，实机与真实道路待验证。 |
| **复合车道推荐方向分支级高亮（v3.1.6，2026-12-18）** | ✅ 真机确认（2026-12-20）+ 单测确认 | `carnavi:9.0.2` `model.m`/`nplane.a`/`nplane.b` 证实 `resName` 对应 15 位方向位掩码；`LaneDrawableMapper` 产出 `NavLane.recommendedDirections`，`LaneGuide` 仅对推荐分支真子集双层分色（嵌入 `White 36%` / 非嵌入 `tint 32%` 置灰其余分支），其余回退整支统一色；用户 2026-12-20 真机实测确认通过。 |
| **到达播报文案修复（v3.1.7，2026-12-19）** | ✅ 真机确认（2026-12-20）+ 单测确认 | `NavVoiceText.navVoiceCue` 对 `NavManeuver.ARRIVE` 固定播报「前方X米，到达目的地」（key `turn|ARRIVE|目的地|${node}`），`arrived` 优先保持「已到达目的地」；`BaiduTtsTextSanitizer` 精确清洗「到达进入目的地」→「到达目的地」；用户 2026-12-20 真机实测确认通过。 |
| **搜索排序 CE-006 / CE-009 加固与三向掉头伴随分支优选（v3.1.8+，2026-12-20）** | ✅ 单测确认 / 🟡 真机搜索【未验证】 | ① `SearchRanking` 增加 `compact()` 标点无关匹配（含纯标点空串防护）、公交站与带左右边界的编号/字母出入口降权、显式「公交/巴士/出入口」意图豁免、地铁↔公交错配降权（先于豁免判定），Q-30 门规则不变；并按 CE-009 新增地铁分类 `isCategorySubFacility` 降权出入口（含尾括号状态，不误伤「充电」地库充电站）且将分类附近搜索半径 `NEARBY_CATEGORY_RADIUS_M` 放宽至 50 km；② `LaneGuide` 新增 `resolveUturnCompanionDirection` 令三向掉头车道优先绘制推荐伴随分支（车道分支高亮已于 2026-12-20 真机确认通过）。搜索排序双端单测通过；真机复测待验证。 |

---

## 5. 已修复并已验证的历史（索引）

以下条目**已修复且有验证证据**，正文已冷归档至 `archive/BUG_TRACKER_2.9.2_TO_2.9.5.md` §0.1（含提交、日期与验证方式）：`NAV-11`（导航中单指拖动 `yOffset` + 总览退出竞态，`b81fd2b` 真机复测通过）、`NAV-12`（导航 HUD 重叠，`5c8d497`+`b81fd2b` 真机通过）、`NAV-17`（总览↔跟随高度漂移，`b81fd2b` 真机通过）、`SEARCH-01`（地标缩写霸榜，`e2106a9` 真机验收）、`SEARCH-02`（路线终点圆点，`e2106a9` 真机验收）、`UI-03`（主页限速牌裁切/胶囊顶起/车道双干，`a19f41f` 演示页真机通过）、`UI-04`（冷启动首次展开小地图掉帧，B19 `00f59f7` 真机冷启动实测通过）、`F02`（真实导航/演示互斥）、HTTP 302 静止节流与 `[AUTH]` 脱敏（单测确认）、`exp/nav-activity` 实验结项（失败归档，结论：独立 NavActivity 方向禁止重蹈）。
