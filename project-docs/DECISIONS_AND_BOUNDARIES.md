# DECISIONS_AND_BOUNDARIES.md — 已确定决策与开发边界（v3.2.11 现行版）

> 基线：**v3.2.11 / versionCode 60**（发行 tag `v3.2.11` 已推送 `origin` 且公开包已上传 GitHub Release，2027-01-01 更新）。
> 本文只保留**当前仍生效**的决策与禁止/高风险边界，并已与 v3.2.11 源码逐条对齐。
> 已被后续版本推翻的历史阶段性决策（如 2.9.2 冻结期规则）已冷归档至 `archive/DECISIONS_2.9.2_TO_2.9.5.md`；未决问题见 `OPEN_QUESTIONS.md`。
> **编号刻意沿用历史编号**（§1–§12），以便其它文档与归档文件中的交叉引用继续有效；§9 已改为归档指针。

---

## 1. 产品/架构总决策

### 1.1 不做自研地图

- 地图底图、道路、POI 由百度地图 SDK 9.0.2 渲染；我们只做 Compose 界面层和百度 overlay（车标、路线）。
- `MapBackdrop` 只是无 SDK/无 AK 时的占位；`MapImageCache` 只是静态图降级/过渡。**不要写成“自研地图引擎”。**

### 1.2 App 直连百度，不使用自有网关

- `AppGraph` 的活动路径是 direct-only：`MergedBaiduProvider(BaiduCruiseProvider, BaiduHorizonProvider)`。
- 网关实现已按 Q-26 决策 A **删除**（`GatewayApi`/`GatewayDtos`/`RemoteProvider` 及其测试）；**`useRemote()` 已不存在**；仅保留 `GatewaySettingsMigration` 与兼容字段。
- 原废弃 `backend/` 目录已于 2026-12-20 彻底删除；设置页没有网关入口。
- 新增数据能力时优先在手机直连百度；不要恢复网关作为默认路径，除非重新决策。

### 1.3 导航采用 B 方案（ADD_MAP=false）

- 百度导航只跑算路/引导/回调；我们保留自己的 `TextureMapView` + `NavHud`。
- 不使用百度默认导航 UI；不另开独立导航页（2.9.3/2.10.0 实验已失败结项，分支与旧实验文档已按 Q-14 清理）。
- 导航中相机归百度引擎；`navActive` 阻止我们的相机写入。

### 1.4 导航中单指拖动：共享引擎边界与 `yOffset` 保护（`b81fd2b` 已真机复测通过）

1. 导航中 `BNRouteGuider.setBrowseStatus(false)` 会每帧锁回车身，拖前需临时解锁 `setBrowseStatus(true)`；**禁止在退出总览后的 250ms 延迟回调中无条件重写 `setBrowseStatus(false)`**（曾造成 C++ 锁死而 `navBrowseUnlocked` 仍为 `true` 的状态撕裂）；每次拖动/缩放前均须经 `ensureNavBrowseUnlocked` 取消延迟 pin 并核对 C++ 真实 `isNavBrowseStatus()`。
2. **禁止在 `selfPan` 中调用公开 `BaiduMap.setMapStatus(newLatLng)`**——它会清除百度原生相机 `yOffset`，导致车标瞬间跳到屏幕正中；必须通过 `MapController.mapStatus` 保留原有 `yOffset` 平移。
3. 脱离跟随时右下角条件显示「回正」胶囊；手动「回正」与 6 秒闲置自动回正共享平滑 3D 滑行至设定/原始行车姿态后再恢复 `setBrowseStatus(false)`。

### 1.5 不要重建/条件移除 `TextureMapView`

- 2.9.1 曾为清残留在退出后重建 `TextureMapView`，导致共享 GL 上下文被拆、持续白屏。
- 当前规则：**同一个地图视图始终存在**（v3.0.0 复核：`MapScreen` 内无任何 `key(...)`，仅在 `BaiduMapSdk.available` 为真时挂载一次，`destroyMapOnce` 由 `mapDestroyed` CAS 保证幂等）；不要用 `key(...)`/条件分支销毁重建 `AndroidView`。

### 1.6 导航相机高度控制与百度商业 HD 车道级导航权限边界（`b81fd2b` 已真机复测通过）

- **商业高精车道级导航（HD Navi）不可用**：反编译 `carnavi:9.0.2` 证实 `IBNProfessionalNaviSetting.enableHdNavi(true)` 强校验 `BNaviAuthManager.hasHdNaviPermission()`（位掩码 `mAkPermission & 262144`）；当前普通 AK 鉴权回包 `ak_permission = 0`，**不能启用**，也不得在 UI 命名上误导为“车道级导航开关”。
- **标准矢量底图精细路面与官方固定高度接口免费可用（2026-12-28 二进制 + 实车截图二次标定）**：解析 `BaiduMapSDK_Map-Navi:9.0.2` 内置 `mode_1/navimap.sty`（白天）与 `mode_21/navimap.sty`（夜间）证实，全量 444 个精细路面要素与 64+ 条车道标线（分道短虚线、地面箭头、导流带、斑马线、立交桥面）统一在 `lvl[20]`（`zoom >= 20.0f`）启用，`lvl[19]` 及以下退化为低细节道路；结合用户 2026-12-28 夜间实车两张可接受参考截图同截面像素反演（宽近景 ≈ `19.9–20.1`、近近景 ≈ `20.7–20.9`，倍率 `1.76–1.80×`），`setFixedLevelEnable(boolean)` / `setFixedLevel(float)` 与 `setAutoScale(boolean, 0)` 均无 `ak_permission` 校验，导航合法范围 `15..21`。
- **现行策略（`NavCameraConfig` + `AutoNavCameraController` + `MapSceneController`，已提交、未发版预览 `0a21b5f`，待实车验收）**：设置页「显示 → 导航视角高度」仍保留原 4 档与持久化键 `nav_camera_height`——**自动**（默认，已于 2026-12-28 预览提交 `0a21b5f` 关闭百度黑盒 `setAutoScale(false, 0)`，改为自研双近景迟滞自适应：城市低速/路口 **`20.8f`** ↔ 高速/快速路 **`20.0f`**，速度死区 `45–65 km/h`、路口距离死区 `260/320–450 m`、`0.6s/2.0s/2.5s` 防抖 + `4s` 冷却、`650ms` SmoothStep 轻量 `updateNaviFixedZoomStep` 步进及轻触中止归位 `needsAutoZoomReconcile`，两态均锁在详细车道带内绝不掉回低细节远景，登记 `CE-018`）、**高视角 `16.8`**、**标准 `18.2`**、**近景 `20.0`**；不接管整套导航相机、不启用 3D 建筑或路口放大图。
- **退出总览与回正快照防污染**：`RGStateCar3D.onActionMapStatus()` 退出总览时写 `fLevel = -1.0f`（沿用当前缩放），因此必须通过 `NavCameraConfig.shouldCaptureDrivingPose` 防止脱离态临时双指缩放污染 `savedNativeDrivingStatus`，并由 `resolveReturnZoom(..., activeAutoZoom)` 锚定固定档或当前活跃双近景档（`20.8f`/`20.0f`）；拖图/总览时立即中止自动缩放步进让权。

---

## 2. 数据与安全语义

### 2.1 定位三级，不用“未知”文案

- `LocationQuality`：`NONE` / `APPROXIMATE` / `GOOD`。
- 地图只需 `hasPosition`；限速/车道/相机/红绿灯需 `cruiseData`（GOOD + ≤5s）；速度需 `speed`（GOOD + GPS/FUSED + ≤3s + 精度合格）。
- 不显示“限速未知/定位未知”；用少显示/不显示表达。2.5s hold 只用于防止能力闪断，不用于伪造数据。
- 定位生命周期由 `LocationRepository` 的 `LocationOwnerGate`（`acquire`/`release` 引用计数）统一管理，`CruiseService`（`OWNER_SERVICE`）与 `AccelActivity`（`OWNER_ACCEL`）各自独立持有/释放，**禁止直接全局 `stop()` 误伤其他存活调用方**（B18）。

### 2.2 无电子眼不标红 · 提示与警示彻底划清（2026-12-11 v3.1.1 全端统一）

- **提示与警示分离**：当前道路限速（`RoadData.speedLimit` / `NavAlertState.displayRoadLimit`）的唯一意义是日常限速提示，**不再参与**主表/导航车速卡的标红或红光闪烁判定。
- **唯一警示依据**：标红与全屏四边红光闪烁（共享 `SevereEdgeGlow`，100% 触摸穿透）**唯一依据**当前活跃测速电子眼（`cameraSpeedLimit`）或区间测速（`intervalSpeedLimit`）的自身限速值；无有效测速电子眼/区间，或电子眼/区间本身未下发限速值时，无论车速或道路限速如何，**一律不标红、不闪烁**（绝不回退道路限速）。
- **取消超速提示音**：已彻底移除巡航态、导航态与演示沙盒的超速提示音及设置页「超速提示音」开关，严重超速（`SEVERE`）仅保留视觉警示（表盘/车速卡红闪 + 全屏四边红光闪烁）。
- 巡航主页（`CruiseViewModel` / `buildCruiseUiState` / `SevereEdgeGlow`）、导航态（`NavAlertResolver` / `SevereEdgeGlow`）与 Debug 演示（`CruiseDemoScenario`）全端统一遵循本口径；真实道路表现仍为【未验证】。

### 2.3 电子眼 800m

- `CAMERA_ALERT_RANGE_M=800.0`；只在 800m 内显示胶囊/参与超速判定；区间 INSIDE 强制保持。
- 800m 是用户接受的口径；不要无证据改成 500/1000 或按速度自适应。

### 2.4 红绿灯主路线 = static + dynamic（B）

- 巡航红绿灯不使用 `probe_lamp`/鹰眼 service_id/entity_name；`LampDynamicClient`：`static_lamp_search` 找灯 → `dynamic_lamp_search` 取多方向/多相位。
- 倒计时以百度返回的 `timestamp`（数据生成时间）为基准，**不得用本地 now 重置**（`f1a658d` 已同步将超视距 WS 缺失时间戳 `localTrafficLightTimestampMs` 归零并在 `trafficLightInfo` 跳过无戳候选灯，与 `LampDynamicClient`/Web 端一致）；300m 是显示上限，不是保证距离。
- 导航红绿灯是另一条链路（SDK listener），**不得**用巡航链路替代或混为一谈。

### 2.5 区间测速

- `IntervalTracker` 用相机 rawType=5/9 起终点、offset/距离推进；**未真实道路验证**。
- 不要因为代码存在就宣布区间已验收；跨 link/终点缺失/60s cooldown 都需真实道路。

### 2.6 车道

- **巡航态车道（免费 HTTP `/api_cruise` 提供，无需 WebSocket 超视距服务）**：此前误将“超视距 WebSocket 车信 `lane_arrow` 商业收费不采购”笼统写成了“巡航车道不可用”。实证与源码核对均已确认：**百度巡航态路口车道数据只需要免费 HTTP 小客车巡航接口**（`/api_cruise/v1/detection` & `/refresh`，路径 `steps[].guidance.visual_instructions[].lane_info[]`），完全不依赖 WebSocket 超视距或车信商业授权；`MergedBaiduProvider` 在 Horizon 无车道/过期时自动使用 HTTP 车道，已于 2026-12-23 真实道路实测证实可下发并展示（v3.2.6 补齐 `CruiseLaneTracker` 1Hz 本地推进、转弯提前刷新与顺向分支择优，【单测确认 / 真实道路复测待验证】）。仅超视距 WebSocket 通道的商业 `lane_arrow` 维持不采购。
- **巡航态车道展示口径**：巡航无导航目的地，接口内 `direction_highlight[].highlight` 仅是百度对预测分支的猜测，故巡航态全车道等权显示（保持白底黑图标独立卡片，不做蓝色推荐高亮），仅在百度收录并下发该路口数据时展示，未知即隐藏。
- 导航车道仍用 `LaneDrawableMapper`（drawable 方向，不切换为结构化数据源）；按 `carnavi:9.0.2` 字节码查表（`5c8d497`）：须先解码 `2cross_turn_left`/`2cross_turn_right`/`3cross*` 缩写，方向型车道按 `!isGray` 判推荐高亮，特殊车道（HOV/可变/潮汐/公交）按 `_bright` 判推荐高亮。
- **复合车道分支级高亮（v3.1.6，2026-12-18）**：`carnavi:9.0.2` 的 `model.m` / `nplane.a` / `nplane.b` 证实 `resName` 1:1 对应 15 位方向位掩码（每个方向含 active/bright 位），因此可解析 `NavLane.recommendedDirections`（如 `2cross_turn_left`=左亮直暗、`2cross_left_straight`=直亮左暗、`2cross_left_straight_bright`=全亮、`3cross_*` 单支/全亮、`*_gray` 无推荐；`nsdk_ic_lane_`/`nsdk_np_ic_lane_`/`ba_ic_lane_` 同名位掩码一致）。仅当推荐方向是复合箭头可见分支的真子集时，`LaneGuide` 双层分色（推荐分支原色，其余分支半透明置灰：嵌入推荐格 `White 36%`、非嵌入 `tint 32%`）；单方向、非推荐、特殊车道、空推荐、全覆盖、无交集一律回退整支统一色。`BaiduLane.direction_highlight` 仅用于 HTTP 巡航 `lane_info`，不用于导航车道回调。
- 巡航态车道与导航态车道属两条独立数据链（前者来自 HTTP `/api_cruise`，无推荐高亮；后者来自 Navi SDK drawable，带推荐与分支高亮），不得混为一谈。

### 2.7 限速对象三分（用户已确认，B2/B3 已按此实现）

- **当前道路限速、前方摄像头限速、区间限速是三个独立对象，不能互相代替。**
- 当前道路限速未知时**不允许**用前方摄像头限速填充；`RoadData.speedLimit` 只表示道路/link 限速。
- 前方摄像头限速已知时，电子眼提醒区域显示该摄像头自己的限速（`cameraSpeedLimit` → `CruiseUiState.cameraLimit` → `CameraCapsule`）；区间平均判定使用区间自己的限速（`intervalSpeedLimit`）。
- 同一台被选中的相机必须同时提供类型、距离和它的限速；不允许“距离取最近相机、限速取另一台更远相机”。
- 不允许为了保证界面始终有数字而混用数据；**未知就隐藏**。
- 导航态同样严格遵循本条（`NavAlertResolver.displayRoadLimit` 仅取真实道路限速）。

### 2.8 导航语音在后台/锁屏继续播报（2026-11-20 用户确认，v3.2.7 锁屏保活加固）

- 产品口径：**导航切到后台或手机锁屏后，导航语音仍需继续播报**。
- 实现边界：语音触发放在 `BaiduNavSource`（观察自身 `NavUiState`），通过 `NavSpeaker` 调用 `TtsPlayer`；`TtsPlayer` 使用 application context，不依赖 Activity/Compose 生命周期。
- UI 不再持有或触发导航播报；`collectAsStateWithLifecycle` 只服务显示。
- **锁屏保活与音频焦点（2026-12-24，登记 `CE-015`，【单测确认 / 实车未验证】）**：2026-12-24 实车日志证实锁屏 6–26 秒后因仅靠 `FLAG_KEEP_SCREEN_ON`（锁屏失效）且导航态未持续持有 `PARTIAL_WAKE_LOCK`，导致主线程与定位回调随 CPU 休眠冻结长达 400 秒（叠加三星 MARs 限制）。现改为：① 仅在主动导航进行中（`guideActive == true`）由 `BaiduNavSource` 持有有限时长 `PARTIAL_WAKE_LOCK`（`Velora:nav-guide`，退出导航/`failGuideStart`/`detach` 严格释放，巡航期绝不持锁）；② 宿主 `ON_STOP`/`ON_START` 同步通知 `guideManager.onBackground()` / `onForeground()`；③ `TtsPlayer` 为 `MediaPlayer` 声明 `AudioAttributes(USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, CONTENT_TYPE_SPEECH)` 并按播放生命周期严格申请/释放 `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`，同时对偶发网络瞬断 `IOException` 做 1 次 250ms 快速重试。
- 退出导航必须停止当前播报并释放导航 WakeLock；TTS 开关仍受设置控制。**锁屏 1–3 分钟持续播报、切后台、开关切换与退出导航需实车听感确认。**

### 2.9 区间缺速度时隐藏平均（Q-24）

- 区间平均只用“有真实速度样本”的时段累计；`speedCoverage = validSpeedS / elapsedS`。
- **覆盖率低于 70%（缺测 >30%）时隐藏平均圆盘/平均超速判定**（`IntervalEngine.MIN_SPEED_COVERAGE`）；如需更保守/更宽松，只改这个常量并补测试。

### 2.10 旧 `directAk` 迁移（Q-25）

- **保留用户已保存的巡航 AK**，不因升级自动清空；旧 noBackup `direct_ak` 启动时一次性迁移到 `EncryptedSharedPreferences` 后删除明文键。
- 设置 → 数据服务提供“恢复内置服务端 AK”入口（带确认），执行后删除本机加密值并回退 `BuildConfig.HORIZON_AK`。
- 该入口只影响服务端/超视距 AK，不改 Android 应用端 AK、MiMo Key、包名或签名。

### 2.11 退役网关清理（Q-26）

- 已删除 `GatewayApi`、`GatewayDtos`、`RemoteProvider` 及其 22 条测试；**保留** `GatewaySettingsMigration` 与 `AppSettings` 兼容字段（升级兼容，不是活动数据路径）。
- 无 AK 时的占位为 `NoOpProvider`，不再保留“网关可恢复”的假路径。

### 2.12 导航播报节点、防打断调度与双来源语音策略（Q-27，`5c8d497` 扩展，v3.2.7 精简播报与多音字加固）

- 两种**播报内容来源**（默认精简播报）+ **MiMo-V2.5-TTS 音色**（`mimo_default`/`冰糖`/`茉莉`/`苏打`/`白桦`）：
  1. **精简播报（`NavVoiceText` + `CompactTtsDispatcher`，默认，登记 `CE-014`，【单测确认 / 实车听感未验证】）**：收拢为 `1000 / 500 / 200 / 50 m` 四档宽间距并按实际剩余距离取整（`550–1000 m` 最近百米、`501–549 m` 并入 `500`、`225–500 m` 最近 50m、`200–224 m` 并入 `200`、`100–199 m` 最近 50m、`65–99 m` 最近 10m、`0–64 m` 并入 `50 m`），彻底消除 `0–500 m` 向上虚报上限与 `100→50 m` 追报；经 `CompactTtsDispatcher` 走 `speakAndWait` 播完当前句不掐断路名、单待播槽覆盖防积压、同转向防连报冷却（非收口 `<6s` 或 `<80m`、收口 `<5s`）与 6s 过期丢弃，仅到达/偏航或 `≤100 m` 紧迫新路口允许抢占；`米` 后保留逗号停顿，接近终点 `NavManeuver.ARRIVE` 仍固定播报「前方X米，到达目的地」，`nav.arrived` 仍优先播「已到达目的地」；精简模式严守 §2.2 不加任何测速/超速人声或提示音。
  2. **百度原生播报（`IBNOuterTTSPlayerCallback`）**：4 档（`详细/NOVICE=1`、`简洁/VETERAN=0`、`仅警示/JustPlayWarning=3`、`静音/QUITE=2`），经 `BaiduTtsTextSanitizer` 清洗后由 `NativeTtsDispatcher`（有界顺序队列、`preempt` 打断、8s 过期、4s 去重）驱动 `TtsPlayer.speakAndWait()`；`BaiduTtsTextSanitizer` 同时将 SDK 可能下发的错误短语「到达进入目的地」精确改写为「到达目的地」，不影响普通「进入{道路名}」。
- **MiMo TTS 转向多音字与生僻地名读音加固（v3.1.5 + 2026-12-24 方案 3A）**：`TtsPlayer.ttsStyleInstruction` 对含 `左转`/`右转`/`转弯`/`转向` 追加第三声 `zhuǎn` 提示（不误伤 `转盘`）；对精确整词生僻地名表（如 `甪直 → “甪”读第四声 lù`、`浒墅关`、`六安`、`莘庄` 等）追加读音引导；并在百度原生链路剥离 `(lu4)`/`（hang2）` 拼音标注前先提取为 `PolyphonicHint` 经 `formatNumberedPinyin` 转为声调提示写入 `user` 指令（正文仍洁净无拼音）。
- 精简模式或语音关闭时把 SDK 置为 `QUITE (2)` 并忽略原生回调；百度原生模式时隔离 `NavVoiceText`，避免双轨互掐。
- 播报仍由 `BaiduNavSource` 在后台驱动（§2.8）。

### 2.13 缺精度定位不得判 GOOD（Q-28）

- `hasAccuracy=false` / `accuracy<=0` 时定位等级**一律 APPROXIMATE**；NETWORK 源维持 APPROXIMATE。
- 该规则同时约束 UI 门控与 Provider 数据喂入（`LocationQuality` 是唯一来源）。缺航向仍按原样上传 0，未纳入本决策。

### 2.14 搜索排序与双链路检索（Q-21，`e2106a9` 真机验收）

- 字节码核查 `BaiduMapSDK_Search:9.0.0`：`PoiNearbySearchOption.sortType` 从未写入请求；`SuggestionSearchOption` 支持 `city + location + citylimit(false)` 并返回 `address`/`tag`/`poiChildrenInfoList`；`PoiCitySearchOption`/`PoiNearbySearchOption` 开 `scope(2)` + `setExtendChildPoi(true)` 可返回 `naviLocation` 与带坐标子 POI。
- **现行策略**：打字联想（260ms 防抖）单走带 `city + location + citylimit(false)` 的 `SuggestionSearch`（泛品类并行 `PoiNearbySearch(scope=2)`）；点键盘「搜索」主走 `PoiCitySearch(scope=2, setCenter, extendChildPoi=true)` 并融合联想结果。
- **双模式排序（`SearchRanking`）**：特定地名/缩写尊重百度综合顺位、主实体优先、紧密前缀优先，并在用户未请求停车/出入口/门意图时降权附属子设施；泛品类词按相关度分层（T0–T3）+ 层内距离优先；上限 30，2.5s 超时兜底。
- **搜索排序加固（CE-006 / CE-009，2026-12-20）**：`compact()` 做标点无关匹配（不改显示名，连字符子点判断防护空 `compact(q)`）；公交站（名称/标签含公交站或公交/巴士）与带左右边界的编号/字母出入口（`1号口`/`2口`/`A口`/`B1口`/`1号出入口`，含去尾括号状态如 `1号口(暂未开放)`）在无明确意图时降权；新增地铁↔公交类型错配降权（`specificBucket` 先于豁免判定 + 分类排序前置惩罚）；地铁分类搜索（「地铁站」「附近地铁站」）经 `isCategorySubFacility` 降权编号出入口等子设施且不对「充电」等其他分类误伤地库充电站；分类附近搜索半径 `NEARBY_CATEGORY_RADIUS_M` 放宽至 50 km；显式「1号口」「公交」「巴士」等意图词豁免；出入口正则带边界约束，不误伤「厦门」「汉口」「3M口腔诊所」「360口腔医院」「Nike口碑店」「e口岸大厦」，既有 Q-30 门规则不变。
- 子 POI 芯片（最多 4 个）、无坐标子点按需 `searchPoiDetail(uid)`（1.8s 超时回退父坐标）、算路优先 `naviLocation` 与真实终点名、路线预览终点红色 `destinationDot`；路线预览底部 3+ 条路线采用横向 `LazyRow`（2 满卡 + 露边）并接入 `BNRoutePlanItem.getToll()`（字节码核实小客车模式 `Vehicle.CAR=1` 无 `hasEtcPermission` 门控，仅 `tollYuan > 0` 于首行右侧显示 `¥金额`）。
- **Q-30 已修复（2026-12-13）**：`AUXILIARY_INTENT_TOKENS` 已移除裸字符 `"门"`，改为具体方位/类型门词（`东门/西门/南门/北门/东南门/东北门/西南门/西北门/正门/侧门/大门/后门/小门/校门/门岗`）并补充数字门牌正则 `NUMBERED_GATE_INTENT`（`1号门`/`东2门`），确保「厦门北站」「澳门」等含“门”地名查询仍正确降权外围停车场，同时显式搜门入口不受影响（`SearchRankingTest` +2 单测锁定）。

### 2.15 版本与发布节奏（2027-01-01 更新）

- 当前版本基线：**3.2.11（versionCode 60）**，发行 tag `v3.2.11`（已推送 `origin` 且公开包已上传 GitHub Release `v3.2.11`）；历史 tag `v3.2.10`（`19f64b0`）/`v3.2.9`（`d0bda2d`）/`v3.2.8`（`4822baf`）/`v3.2.7`（`8ad814f`）/`v3.2.6`（`2a31dcc`）/`v3.2.5`（`5cbab91`）/`v3.2.4`（`f80912b`）/`v3.2.3`（`5ea0559`）/`v3.2.2`（`717fb6c`）/`v3.2.1`（`15b06b0`）/`v3.2.0`（`0b469e8`）/`v3.1.9`（`1957db4`）/`v3.1.8`（`03ca5c5`）/`v3.1.7`（`6850a1b`）/`v3.1.6`（`5b31133`）/`v3.1.5`（`8af6a35`）/`v3.1.4`（`7a42824`）/`v3.1.3`（`bf93a8a`）/`v3.1.2`（`e8ae5bd`）/`v3.1.1` / `v3.1.0`（`4e2e071`）/ `v3.0.0`（`069c57f`）/ `v2.9.5`（`d589dcd`）/ `v2.9.4`/`v2.9.3`/`v2.9.2` 保留。
- **2.10.0 已跳过**（版本号由 `2.9.5` 直接升至 `3.0.0`）；后续版本不得使用 `2.10.0`。
- 远端：`origin` = `https://github.com/zouhhx/Vela-Baidu.git`。
- 公开发行包 `<工作区>/Velora-Baidu/Vela-v3.2.11-public.apk`（不纳入 Git，由 `tools/release-apk.ps1` 一键构建、16 KB 对齐、签名并校验，已上传 GitHub Release `v3.2.11`）：`debuggable=false`，按统一发版策略内置 `local.properties` 全部公开体验密钥（地图 AK + 服务端 `HORIZON_AK` + MiMo Key，不含 `ProbeActivity`，含 7 连点版本号隐藏开发者选项及演示/零百模拟入口，沿用原签名 SHA-1）；**Git 源码仓库仍严格保持零密钥**。
- 开发暂告一段落；**未验证项不得写成已解决**，后续只在实车道路数据齐备后重启道路项。

### 2.16 开源凭据、公开包统一内置策略与高级服务降级（2026-12-13 校准）

- **源码零密钥 vs Release 统一内置**：Git 源码与历史不得包含真实 AK/SK、MiMo Key、签名密码或个人路径（`local.properties`、`keystore.properties`、`*.jks`、`*.keystore`、`*.apk`、日志/JSONL 均 gitignored）；**公开发行 Release 包按作者决策统一内置全部体验密钥**（地图 AK + 服务端 `HORIZON_AK` + MiMo Key）以实现开箱即用，过期或配额变化由用户在「设置 → 数据服务与密钥」自行替换。
- 两套 AK 严格分离：Android 应用端 AK（地图/导航/搜索，绑定包名 + SHA1）与服务端 AK（超视距/HTTP/lamp，高级服务需百度工单），不得互相替代。
- 运行时凭据存入 `EncryptedSharedPreferences`；设置页只脱敏显示，日志与导出报告统一经 `SecretRedaction` + 运行时已知密钥二次擦除，不得在任何日志/报告中泄露明文。
- 服务端 AK 为空时不创建 Horizon/HTTP/lamp 请求；鉴权失败/到期进入长退避并在设置页温和提示，**不伪造限速、电子眼或红绿灯数据**。
- **Git 历史已于 2026-12-01 用 `git filter-repo` 全 refs 重写**（移除历史密钥与敏感信息）。详见 `archive/IMPLEMENTATION_STATUS_2.9.2_TO_2.9.5.md` §19。

### 2.18 `RoadData.confidence` 暂不做展示门控（Q-29 已结案，2026-12-13）

- `BaiduHorizonProvider` 由 `pos.probability` 产出 `RoadData.confidence` 并经 `MergedBaiduProvider` 透传，目前**刻意不将其作为隐藏限速/电子眼的展示门控**，避免在缺乏真实高架/主辅路对照数据时因拍脑袋定阈值而误隐藏正常测速提醒。
- 后续待实车高架/主辅路对照数据齐备后，再决定是否引入概率阈值门控。

### 2.17 零百性能测试（v3.1.0 更新）

- 零百只从 **设置 → 工具与服务 → 零百加速** 进入独立 `AccelActivity`；巡航主页/地图/导航不得新增入口、按钮或浮层。
- 测试只读订阅现有 `LocationRepository`（经 `OWNER_ACCEL` 引用计数共享），不新建定位会话、不发百度请求、不消耗配额。
- 测速核心状态机/计算/记录放在 `feature/accel/core`，不复用旧项目的赛车仪表盘 UI；**`t0Ns` 严格保持在纯 GNSS 时钟域**（不混用跨时钟域 IMU 时间戳，防止未校准时钟偏差或缓起步伪造虚假纪录）；终点确认允许正常松油门/动能回收回落不超过 `12 km/h`（`≥ 88 km/h`），过终点帧仍防异常跳变（`25 m/s²`）。
- 自动待命交互：进页自动待命，无需手动「开始准备」/「重置」；日常低速误触（`< 40 km/h`）静默回退待命且不写入历史库。
- 离线语音播报：预制 5 套 MiMo 音色 × 60/100 本地 WAV（`res/raw/accel_*.wav`），经 `SoundPool` 离线低延迟播报并带 `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` 混音压低；**默认使用「冰糖」音色**（独立存 `velora_accel_prefs`，不影响导航或设置页音色）；严格依据原生 GNSS 速度触发。
- 随全局外观模式切换 `LightSlmColors` / `DarkSlmColors` 并同步状态栏图标对比度；表盘视觉与主页 `SpeedGauge` 统一。
- 历史记录面板（`velora_accel.db`）：最佳与历次成绩、时间、信号质量（不展示多余采样率）、点击单条平滑展开 0–60 与 10 km/h 分段明细、单条删除带极简 `SlmDialog` 二次确认及一键清空二次确认。
- 测速样本判定 `isUsableAccelSample` 必须与 `LocationQuality.canShowSpeed` 保持一致（`f1a658d` 已直接复用 `canShowSpeed`，统一锁定卫星数 ≥4、未上报精度拒绝、水平/速度精度与 3 秒新鲜度门控）；可选加速度计辅助默认值按 PRD/Web 端统一为关闭（`AccelAssistPolicy.DEFAULT_ASSIST_ENABLED = false`），`AccelActivity` 仅以 `ACCESS_FINE_LOCATION` 判定权限就绪（【单测确认 / 实车未验证】）。
- 零百桌面模拟面板（`AccelDebugSimulator` / `AccelDebugControls`）已于 v3.1.2 迁入 `app/src/main/` 供正式版隐藏开发者选项使用，但普通入口（设置 → 工具与服务 → 零百加速）在 release 下**绝不展示**「模拟」按钮，仅当从「开发者选项 → 零百加速模拟」携带 `AccelActivity.EXTRA_ENABLE_SIMULATOR`（或 Debug 构建）进入时才展示并展开。

---

## 3. 导航显示开关（当前代码事实）

- **不要重新接入 `setIsOnlyDisplayMainRoute`**：`carnavi:9.0.2` 的 .so 缺 JNI，真机抛 `UnsatisfiedLinkError`（v3.0.0 复核：全仓无调用点，仅存注释）；改以 `setMultiRouteEnable(false)` + 气泡层清理抑制备选气泡。
- `setMapTrafficLightEnable(true)` 仍保留；原生灯是否交付/渲染不作为承诺，HUD 灯是独立链。
- 不要根据 2.9.2 开发日志断言“未启用”。

## 4. 导航崩溃与依赖

- **RxJava 1.x**：`RGBottomSheet` 依赖 `rx.subjects.BehaviorSubject`，`carnavi:9.0.2` 未带；缺失 → `NoClassDefFoundError` → `System.exit(10)`。
- **Glide 4**（2026-12-03 真机确认、`09d23d3` 修复）：`BNGlide4` 在导航闲置约 2–3 分钟由 `RGFullViewBtn` 触发图标加载，依赖 `com.bumptech.glide.request.RequestOptions`；缺失同样 `System.exit(10)`。
- 决策：**必须同时保留 `io.reactivex:rxjava:1.3.8`、`com.github.bumptech.glide:glide:4.16.0` 与 `NaviSdkDependencyTest`**（v3.0.0 复核：三者均在）；不得以依赖精简为由移除。
- `NavTrace.arm()`/`guarded()`/`runGuardedRouteCallback` 是取证/防回调杀进程措施，不是根因修复；保留。
- 旧假设（`add_map=false` 地图归属、SUCCESS/TO_NAVI 时序、双地图销毁）已被 2.4.1 证据推翻；不要重新当作根因。

## 5. 地图场景/日夜

- 百度地图 SDK 与导航 SDK 共用进程级 native 引擎；`add_map=false` 不改变引擎归属。
- 进入导航：`MapSceneController.enterNaviScene()`；退出：`restoreCruiseScene("pre-destroy"/"post-destroy"/"verify", dark = appDark)` + `restoreTextureMapController(view, dark = appDark)`。
- 退出清理必须**无条件**执行（即使 `guideManager` 已 null），否则路线/图钉/配色/比例尺会残留。
- 全局外观模式与导航日夜已定稿（Q-05 已关闭，`9db33d5`）：详见 §12.1–§12.2。
- `setDayNightMode`/`setNightMode`/`setMap2DLook`/`setLayerMode`/`setCarLogoVisible`/`switchDayOrDarkTheme` 属 `comapi` 层，只在 9.0.2 验证；升级 SDK 必须重新核对。

## 6. 身份/名称/图标/地图视觉

- 2026-12-20 产品更名与新图标（Q-09）已落地：`strings.xml` `app_name` 改为 `Vela`、通知标题改为 `Vela · 巡航中`、设置页关于与 GitHub 链接同步为 `Vela` / `github.com/zouhhx/Vela-Baidu`；桌面图标升级为「D · 仪表弧 2.0」（固定纯白底 `#FFFFFF` + 电光蓝渐变 `#1E5BFF → #3B82FF`，同步单色主题图标与 `ic_stat_velora.xml` 状态栏小图标）。
- 任何名称/图标落库不得改 `applicationId`、`namespace`、签名证书/SHA1；否则百度 AK 失效。
- 2026-12-21 已落地离线极简自定义底图（`assets/vela_map_light.sty` / `vela_map_dark.sty`，详见 §12.12）；开启自定义样式时百度 SDK 标准审图号 API 会返回空串，公开分发需保留法定国省界与行政区划地名，且 `.sty` 不影响无 SDK 降级静态图。

## 7. 密钥与分发

- `local.properties` / `keystore.properties` 均 gitignored，**严禁进 git**。
- 调试 APK 的 `BuildConfig` 内含 `local.properties` 凭据且 `debuggable=true`（含 `ProbeActivity`），**调试包不外发**。公开发布包（`Vela-v3.2.9-public.apk`）为 `debuggable=false` 的正式签名 Release 包，按统一策略内置全部公开体验密钥（地图 AK + 服务端 `HORIZON_AK` + MiMo Key，不含 `ProbeActivity`），Git 源码严禁出现任何真实密钥。
- 地图 AK 绑定包名 + SHA1；不要改包名/签名。debug/release 签名变化需回百度控制台更新 SHA1。
- **统一 Release 打包/签名脚本（Q-31 已关闭）**：`tools/release-apk.ps1` 负责一键执行 `testReleaseUnitTest`、`assembleRelease`、`zipalign -P 16`、`apksigner` 签名（优先读 gitignored `keystore.properties`，否则回退绑定 SHA-1 的本机 Android Debug 证书）与 `debuggable=false` / 无 `ProbeActivity` 校验。

## 8. 工程与文档边界

- 当前分支 `main`；远端 `origin` = `https://github.com/zouhhx/Vela-Baidu.git`；历史基线 commit `bbdc2a6` / tag `v2.9.2` 不要 reset/覆盖。
- 改代码前先确认工作区；2.9.2 开发日志不是实现证明，遇日志/代码冲突以代码为准。
- 本项目文档以 `project-docs/` 为准；**根目录只有 `README.md`，没有旧版 `HANDOFF.md`/`BUG_TRACKER.md` 快照**（旧 `docs/legacy/` 已于 2026-12-20 清理）。
- 文档冷热分离：主目录为 v3.2.9 现行热文档，`archive/` 为历史冷归档（索引见 `IMPLEMENTATION_STATUS.md` §3）。
- **只读原件**：`archive/VELORA_TECHNICAL_AUDIT_MASTER_REPORT_2.9.2.md` 禁止修改。
- **跨端工作区目录隔离（2026-12-15 重组）**：本工程根目录已由 `SpeedLimitMeter/` 更名为 **`Velora-Baidu/`**；原内部 `web/` 子目录已物理剥离至平级目录 `Velora-Web/`；上级工作区根目录已新增全局 `README.md` 统筹三端总览。百度安卓端工作边界严格限定在 `Velora-Baidu/` 内，严禁触碰 `Velora-AMap/`、`Velora-Web/` 与工作区根目录 `README.md`。
- **跨端问题台账白名单（2026-12-19 用户批准）**：工作区根目录 `CROSS_END_REGISTRY.md` 是唯一允许跨端读写的白名单文件；各端只更新自己那一列（Baidu / AMap / Web），不得读其他端源码目录；其余隔离规则不变。百度端修复跨端可复用根因级问题时须登记并把其他端标为 `待查`。

## 9. 2.9.2 冻结期产品决策 → 已归档

> 2026-11-19 的“冻结修补、只做报告”阶段性规则（含 §9.1–§9.7 全部原文）已被后续 B1–B19 的授权开发与 v3.0.0 发版事实推翻，**不再生效**。
> 其中仍有效的结论已并入本文现行条目：单指拖动已修复（§1.4）、搜索排序已修复并真机验收（§2.14）、超视距车信商业 `lane_arrow` 不采购但免费 HTTP 巡航车道已可用（§2.6）、导航原生红绿灯接受缺失（§3）、离线自定义 `.sty` 底图已于 v3.2.2/v3.2.3 落地（§6 / §12.12）。
> 完整历史原文见 `archive/DECISIONS_2.9.2_TO_2.9.5.md` §9。

## 10. 16 KB 页大小兼容

- 6 个 arm64 原生库中 5 个 `PT_LOAD p_align=0x4000`，唯一不达标是百度导航库 `libapp_BaiduNaviApplib.so`（`0x1000`，4 KB）。
- **临时策略**：`compileSdk 36` + `AndroidManifest` 的 `android:pageSizeCompat="enabled"`，让 Android 16 以兼容模式运行并抑制启动警告对话框；`targetSdk` 仍 34。
- **不是真正修复**：真正的 16 KB 支持需百度提供对齐版本；当前 Maven `BaiduMapSDK_Map-Navi:9.0.2` 内该库仍是 4 KB，不能据此宣称已适配。
- 校验工具 `tools/check_16kb_alignment.py <apk>`；升级百度 SDK 后应立即重跑。
- 真机验证（SM-S9210，实际 `PAGE_SIZE=4096`）：非调试包全新安装不弹框；调试包仍显示“可调试应用”开发者警告（系统行为，不是属性失效）。真正的 16 KB 页设备上仍需验证。

## 11. 2.9.3 / 2.9.4 最终边界决策

### 11.1 退出导航后的底图 POI / 单指拖动（MAP-01）

- `BaiduMapSDK_Map-Navi:9.0.2` + `ADD_MAP=false` 共享引擎下，`setNaviMapMode(NORMAL)`、`handleMapThemeAndScene(1)`、`resetMapOverlays()`、`setMapPoiScene(true)` 均返回成功但 POI 与手势不恢复。
- 决策：**接受为 SDK 硬边界**；按总报告 §12.2 **不重建 TextureMapView**。
- `09d23d3` 已把退出参数纠偏为浏览态 `0`（详见 §12.3），2026-12-20 已由用户真机确认退出导航后 POI 与单指拖动恢复正常（仍严禁重建 `TextureMapView`）。

### 11.2 导航中只显主路线（MAP-04）

- `setIsOnlyDisplayMainRoute` 的 .so 未实现 JNI；决策：**移除调用，接受现状**，不再把备选路线作为待修 Bug。

### 11.3 HTTP 巡航静止节流（`CruiseRequestPolicy`）

- 首次请求立即；移动 ≥5 km/h 常规最多 30s 一次，当已移动 `≥ 350 m` 且距上次请求 `≥ 15 s` 时允许高速提前刷新（80 km/h 盲区由 667 m 压半至 ~350–444 m，120 km/h 上限仍锁 4 次/分），当已移动 `≥ 40 m`、距上次请求 `≥ 8 s` 且相对上次请求航向变化 `≥ 45°` 时允许转弯换路提前刷新一次；静止且已有有效结果位移 <25m 不发；静止无有效结果最多 30s 重试；`status=302` 暂停 15 分钟。
- 目的：避免开发挂机/原地待机耗尽百度日配额；不改变道路数据语义。
- **丢星/隧道恢复必须同步 `requestPolicy.resetSession()`**（`a19f41f` 已补），否则新 fix 要空等旧 30s 定时器。

### 11.4 Horizon 真实采样时间（`HorizonLocStamp`）

- `loc.ts` 使用 `GpsSample.timestampMs`；envelope `ts` 仍为发送时刻；缺失/超过 60s/未来超过 5s 的 fix 直接拒绝。
- 残余：百度服务端对时钟偏移的假设未证实；列为后续可选观察项，不用在线测试验证。

### 11.5 16 KB 与版本

- 仍含 4 KB 对齐的 `libapp_BaiduNaviApplib.so`；保留 `pageSizeCompat`，等百度 SDK 更新。
- 发行基线已由 `v2.9.5` 升至 `v3.0.0`（§2.15）；后续版本号不得使用 `2.10.0`。

---

## 12. post-v2.9.5 新增决策与技术边界

### 12.1 百度 Map-Navi 9.0.2 自托管 `TextureMapView` 底图主题控制链与 `setMapType` 重置机制（字节码证实）

- `ADD_MAP = false` 下百度导航内部 `com.baidu.baidunavis.maplayer.a.a(boolean)` 访问不到我们自建的 `TextureMapView`；仅调 `BNMapController.setDayNightMode(5)` 不会让自建底图变黑。
- **必需调用组合**：① 自建 `TextureMapView` 侧 `BaiduMap.setMapThemeMode(BMThemeMode.MapThemeModeDark / MapThemeModeDefault)`（主题 ID `21`/`1`）+ `MapController.switchDayOrDarkTheme(21/1, dark)`（封装于 `MapSceneController.applyMapTheme`）；② 导航 SDK 侧 `getProfessionalNaviSettingManager().setDayNightMode(AUTO=1 / DAY=2 / NIGHT=3, 0)` + `BNMapController.setNightMode(dark)` + `BNMapController.setDayNightMode(STYLE_NAV_NIGHT/DAY)`。
- **`setMapType` 重置陷阱**：反汇编 `BaseMapInner` 证实 `BaiduMap.setMapType(MAP_TYPE_NORMAL)` 内部会写回 `MapController.setMapTheme(1, Bundle)` 将底图切回白天。**硬规则：任何 `setMapType(MAP_TYPE_NORMAL)` 之后都必须立即重新调用 `MapSceneController.applyMapTheme(view, dark)`**（v3.0.0 复核：全仓仅 2 处 `setMapType`，均紧随 `applyMapTheme`）。

### 12.2 全局外观模式与导航夜间防眩目联动（Q-05 已关闭，`9db33d5`）

- 设置页「外观模式」：`跟随系统`（默认）/ `浅色模式` / `深色模式`（旧键 `map_day_night` 的 `day`/`night` 自动迁移至 `appearance_mode`）。
- 纯函数 `ThemePolicy.resolve` 唯一裁决（6 条单测锁定）：**深色模式**全天强制 UI 深色 + 巡航/导航底图深色 + `DAY_NIGHT_MODE_NIGHT (3)`；**浅色模式**进入导航启用 `DAY_NIGHT_MODE_AUTO (1)`（优先 SDK `onDayNightChanged`，兜底 `18:00–06:00`），退出导航立即恢复浅色；**跟随系统**随系统变化，系统夜晚仍浅色时进入导航同样触发防眩目。
- 切换用 Compose StateFlow 驱动 `SpeedLimitMeterTheme(darkTheme)` + 窗口背景色 + `WindowCompat` 状态栏图标；**不调用** `AppCompatDelegate.setDefaultNightMode`。

### 12.3 退出导航浏览态参数纠偏（`09d23d3`，2026-12-20 已真机确认通过 MAP-01）

- `NavMapManager.handleMapThemeAndScene(1)` / `setNaviMapMode(1)` 中的 `1` 是专业导航态（`mapToNav=true`），普通浏览态参数应为 **`0`**（`NAVI_MAP_MODE_BROWSE`）。
- 退出导航现改为 `handleMapThemeAndScene(0, 0)`、`setNaviMapMode(0)`、`removeNaviMapListener()`、`handleRoadCondition(0)`、`NavMapModeManager.restoreMapMode()`、`BNRouteGuider.setBrowseStatus(true)` 及 `MapController.forceSetMapThemeScene(themeId, 0, Bundle)` + `setMapControlMode(DEFAULT)`。仍严禁重建 `TextureMapView`；2026-12-20 用户真机确认恢复正常。

### 12.4 设置页与数据服务页独立 Activity 化（`c6b614b`）

- 设置页与「数据服务与密钥」拆为 `SettingsActivity` / `DataServicesActivity`（`Theme.SpeedLimitMeter.Page`），与 `AccelActivity` 及诊断页共享系统硬件合成转场，返回栈自动保留滚动位置。
- `SettingsRepository.latest` 内存缓存消除首帧开关闪烁；`AppSigningInfo.sha1` 内存缓存并在 `Dispatchers.IO` 异步加载。
- 二轮跟手度优化（已真机验证）：两页基类改轻量 `ComponentActivity`（`Theme.SpeedLimitMeter.Page` 继承 `android:Theme.Material(.Light).NoActionBar`）；`LiveBaiduMap` 将 `view.onPause()/onResume()` 从 `ON_PAUSE/ON_RESUME` 移至 `ON_STOP/ON_START`（百度 `GLTextureView.onPause()` 在主线程持 `GLThreadShareLock.LOCK.wait()`）；`SlmSegmented` 移除 `BoxWithConstraints` 子组合；`slmPressable` 合并为单 `pressProgress` 动画。
- **转场教训**：阶段 4 曾用 `res/anim/slm_page_*.xml` + `overrideActivityTransition` 自绘转场，真机复测**退化**（enter/exit 两侧都带 `<alpha>` → 两页同时半透明、退出叠影）。**已整体删除**，恢复平台默认转场。**本项目的 Activity 转场不要自绘**。

### 12.4b 正式版隐藏开发者选项、统一「诊断与日志」页与限容轮转日志（v3.1.2 更新，已真机实测）

- **开发者选项入口（正式版与调试版统一）**：设置 →「关于」→ **连点版本号 7 次**（`DEV_TAP_THRESHOLD = 7`，`DEV_TAP_WINDOW_MS = 3000` 超时重置，最后 2 次给"再点 N 次"提示）→「开发者选项」（收敛为 4 项：**诊断与日志** / **导航提醒效果演示** / **主页巡航胶囊效果演示** / **零百加速模拟**；全部 `exported="false"`）。
- **统一「诊断与日志」页（`DiagActivity` + `DiagReportBuilder` + `DiagFileProvider`）**：取代原「超视距路测诊断」与「导航诊断与日志」两项，采用 Vela 设计系统（支持深浅色与屏幕常亮）；「实时」Tab 纯被动订阅现有进程流，**禁止**再像旧 `HorizonDiagActivity` 那样私自另开第二条 WebSocket 或注册独立 GPS 监听。
- **全构建限容轮转、双重密钥擦除与默认轨迹脱敏（`f1a658d` 加固）**：`NavTrace`（`nav-trace.log` 2 MB × 2、`crash.log` 512 KB × 2）与 `CameraTrace`（`camera-trace.jsonl` 2 MB × 2）在正式版与调试版均启用严格轮转（总占用 `< 9 MB`）；`SecretStore`/`SettingsRepository` 启动与变更时向 `SecretRedaction` 注册进程级已知密钥，确保所有落盘与导出均经过「正则 + 已知明文密钥」双重擦除；导出综合报告默认 `includeExactLocation = false`（自动脱敏精确坐标并将 `camera-trace.jsonl` 折叠为无坐标统计摘要），仅当用户在分享弹窗显式勾选「包含精确轨迹（路测用）」时才附带原始轨迹。
- Debug 专属早期探针 `ProbeActivity` 仍留在 `app/src/debug/`，不进入 release。

### 12.5 Compose 触摸防护与 Kotlin 初始化顺序边界（`0b18a2c`）

- **禁止**在 Compose 父容器使用 `awaitPointerEvent(PointerEventPass.Final).changes.forEach { it.consume() }` 阻止触摸穿透；需阻断时用 `.pointerInput(Unit) {}` 或独立 Activity。
- **禁止**在 Kotlin 类中把 `init {}` 引用的属性声明在 `init {}` 之后（曾在 `AccelViewModel` 触发打开即 NPE）。

### 12.6 设置页极简风格与开源仓库入口

- 设置页须保持简洁：不堆砌说明性小字副标题与卡片底部注释，保持单行统一节奏；底部「关于」提供可点击 GitHub 链接 `https://github.com/zouhhx/Vela-Baidu`。

### 12.7 `carnavi:9.0.2` 转向图标名、组合车道与原生 TTS 回调边界（`5c8d497`，字节码证实）

- **转向图标名**：`BNaviInfo.turnIconName` 运行时下发 96 种裸文件名 `turn_<name>.png`；解析器必须剥离扩展名与 `turn_` 等前缀并按主动作优先于分支后缀匹配，否则真实左右转会兜底为 `STRAIGHT`。
- **组合车道与分支级高亮**：`2cross_turn_left`/`2cross_turn_right`/`3cross*` 等文件名对应 `model.m` 15 位方向位掩码的变体，区分复合图形内推荐哪一支（`2cross_turn_left`=左高亮、`2cross_left_straight`=直行高亮、`3cross_turn_left/right/straight`=单支高亮、`*_bright`=全亮）；全部 125 条方向型条目中 `_gray`（34/34）均无高亮位，非 `_gray` 均至少有一个高亮位。`LaneDrawableMapper` 产出 `NavLane.recommendedDirections`，`LaneGuide` 仅对真子集做分支分色，其余情况回退整支统一色。
- **原生 TTS 回调**：`initTTS(IBNOuterTTSPlayerCallback)` 无需百度语音 AppID 即可接管文本，但 `TTSPlayerControl.commonPlayTTS` 的 4 参路径会绕过 SDK 内置多音字正则并可能下发内部音效词（`叮`/`嘀嘀嘀`/`嗒嗒嗒`/`当当`/`嘀咕`/`吁吁吁`）；必须保留 `BaiduTtsTextSanitizer` 清洗与 `getTTSState()` / `TTSPlayerControl.setTTSPlayStatus` 状态回传。

### 12.8 导航态电子眼权限边界、巡航数据透出与过点本地淘汰（`a19f41f`）

- **SDK 电子眼回调权限边界（字节码证实）**：`IBNaviListener.onCameraInfoChanged` 强校验 `hasCarCameraInfoPermission()`（位掩码 `mAp & 4`），当前普通 AK 为 `0` 恒返回 `null`；`onSpeedUpdate` 无门控可下发道路限速；SDK 无区间测速回调。
- **导航态复用巡航链路 + 800m 近端优先合并 + 严格三分限速**：`RoadDataMerger` 按 800m 近端测速相机优先合并（`f1a658d`，防止 Horizon `> 800m` 远端相机遮蔽 HTTP `≤ 800m` 近端相机，同时保留 Horizon 道路限速/车道/红绿灯）；`CruiseViewModel` 在位置质量 `GOOD` 时经 `CruiseUiState.navEnforcement` 透出 `MergedBaiduProvider` 800m 电子眼与区间数据，并与 `NavAlertResolver` 共享 `IntervalEngine.insideBannerLabel`（`≤ 500m` 切「区间测速结束」）；严格遵循 §2.7 与 §2.2，统一复用 `OverspeedDetector`、`IntervalEngine` 与设置页共享超速阈值（严重超速仅保留纯视觉全屏四边红光闪烁，超速提示音已移除；`BeepPlayer` 仅保留供 `BaiduNavSource` 百度原生 TTS 音效占位符使用）。
- **HTTP 巡航码值 53、前方半球门控、导航路线匹配与保守本地过点淘汰**：`BNCameraInfo` 实证码值 `53` 为禁行限行，不得计入 `CameraType.SPEED`；丢星/重置必须调用 `requestPolicy.resetSession()`（保留 `quotaBlockedUntil`）；`PassedCameraTracker` 去掉 Path B `120 m` 初始距离上限（防远端已过相机距离反向递增）、后向锥角收至 `120°`，并新增 `isBehindMovingVehicle`（行驶中且带有效航向时，距车 `> 35 m` 且后向夹角 `≥ 115°` 的单点电子眼不选作前方最近电子眼），**仍严格豁免区间起终点（`rawType == 5/9`）且静止/蠕行（`<1.5 m/s`）永不淘汰**；导航态经 `CruiseScreen` → `AppGraph` → `SpeedLimitProvider.updateNavRoute` 透传激活路线（BD-09 → GCJ-02），`BaiduMappers` 对 `/api_cruise` 多候选 `routes` 按 `steps[].path` 择优匹配（`45 m` 走廊）并过滤偏离路线走廊的岔路电子眼（单点 `45 m` / 区间 `60 m`），`BaiduCruiseProvider` `point_list` 轨迹窗收紧至 12 点；导航态（`navActive == true`）下 `MapScreen` 移除自绘 1 Hz 平面蓝点 `markerHolder`（`shouldShowBrowseCarMarker`），仅留百度原生 60fps 3D 三角车标，退出导航自动恢复。
- **导航态底图气泡与车标偏移边界（2026-12-22 字节码证实）**：左下角指标卡保持现位与现行三分口径（含当前道路限速牌），暂保留百度原生测速气泡供路测对标；单指拖离导致原生“即将抓拍”气泡消失属百度 `carnavi:9.0.2` C++ 引擎行为（`BNRouteGuider.setBrowseStatus(true)` 直调 JNI，无开关可在拖离态保留气泡）；`IBNProfessionalNaviSetting.setCarIconOffsetForNavi(x, y)` 在 `RGStateCar3D` 策略 `strategy.d` 中若任一分量非零会绕过 SDK 默认竖屏底部 Y 偏移计算并持久化进 SDK SharedPreferences，仅传 X 不传适配屏幕的负 Y 会把车标拉回垂直居中，暂不启用。
- **HTTP 巡航车道 1 Hz 推进、转弯裁剪与顺向择优（v3.2.6 `7ab3f2e`，2026-12-23）**：`BaiduMappers.extractCruiseLaneSegments` 完整保留 `/api_cruise` 前方所有路口的 `show/hide` 坐标与路口航向，交由 `CruiseLaneTracker` 随 1 Hz GPS 本地推进（即使 `camera_list` 为空也执行）：停止线落到车后（`> 20 m` 且 `≥ 110°`）或转入交叉路（航向差 `≥ 65°`）即时清除旧车道，等红灯静止（`speed = 0`）不误消，同路直行遭遇单次空 `lane_info` 回包时在 `≤ 45 s` 内平滑保持前方未过路口防闪断；巡航态无导航路线时 `selectCruiseRouteByHeading` 按车头航向校验候选路线，严格拒绝交叉支路车道；大转弯（`≥ 50°`）后新路满 3 点由 `trimTrackAfterTurn` 裁剪旧路轨迹，同时巡航主页车道保持用户确认的**白底黑图标独立卡片样式**，仅放大尺寸（`68×58 / 58×50 / 48×42 dp`，`iconSize` 占比 `0.64f`）并修复 360×780dp 机型分档误压 `COMPACT`（`CE-013`）。
- 以上真实道路链路为**代码与单测通过、待真实道路路测验证**。

### 12.9 主页竖屏主表锚定、160 满表动态限速牌与 Debug 专属演示沙盒（`a19f41f`）

- **主速度计位置硬约束**：竖屏主 `SpeedGauge`（160 km/h 满表，`80 km/h = 180°` 正左）尺寸与纵坐标仅由安全区决定，**禁止被下方胶囊上推侵占右上角微缩地图**；`LimitSign` 沿弧动态定位并预留对称安全余量；底部胶囊贴底向上排布并按 `resolveCruiseLowerMetrics` 三档自适应缩放。
- **组合车道图标一致性**：`LaneGuide` 所有方向与组合车道（含 `UTURN_COMBO`）共享单垂直主干分叉与竖向锚定统一线宽 `h * 0.105f`（`LANE_STROKE_RATIO`）；其中 `FORK_BOTH`（左转 + 直行 + 右行）采用 `1.28:1` 宽画布（`armY = 0.57`）并仅对三向单格微扩至 `maxOf(baseMinWidth, iconWidth + 14.dp)`（托盘总高 `60dp` 与其余单格零变动）；`UTURN_COMBO` 在 3+ 方向车道下通过 `resolveUturnCompanionDirection` 优先选取被推荐的非掉头方向作为伴随分支（v3.1.8）。
- **演示沙盒隔离**：`NavAlertDemoActivity` 与 `CruiseDemoActivity` 已于 v3.1.2 迁入 `app/src/main/`（测试迁入 `app/src/test/`），但始终隐藏于 7 连点版本号开启的「开发者选项」内（`exported="false"`），零侵入正式巡航/导航状态机。

### 12.10 B18 底层高危项加固边界（`6ccbf0c`）

- **SecretStore 瞬时异常禁删原则**：`SecretStore` 仅在 `SecretRecoveryPolicy.isPermanentCorruption` 确认为永久加密/keyset 损坏时才允许重置 `velora_secrets` 与 Keystore 主密钥；瞬时 Keystore/IPC 故障必须保留磁盘，并在恢复后的首次 `update()` 先合并磁盘既有密钥，**禁止用空状态覆写未改动字段**。
- **UI 状态脱敏原则**：`CruiseUiState` 不得携带 `directAk`、`serverSk`、`mimoKey`；仅保留静态图/检索所需的 `mapAk`，且 `CruiseUiState.toString()` 与 `SecretConfig.toString()` 必须统一经 `SecretRedaction.mask` 脱敏。
- **定位生命周期共享原则**：见 §2.1（`LocationOwnerGate`）。
- **TTS 离主线程与临时文件卫生**：`TtsPlayer` **禁止在 Main 线程调用 `MediaPlayer.prepare()`**（已在 `Dispatchers.IO` 执行）；临时 WAV 采用 `velora-tts-$gen-$seq.wav` 独立序号命名，切回主线程与并发 `stop()` 必须确保异常/取消路径释放 `MediaPlayer` 并删除临时文件（`TtsCacheCleaner.pruneOrphans`）。
- **Horizon 红绿灯 1Hz 轮询去冻结**：1Hz/10s 切档必须经 `hasNearbyTrafficLight` 基于实时 `offset`/GPS 距离与新鲜度窗口（WS 灯 30s / lamp 20s / position 5s）判定，**禁止直接依赖可能冻结的 WebSocket `distanceToPos`**。
- **算路回调护栏与原子状态**：`BaiduNavSource` 全部 read-modify-write 统一 `_state.update` / `updateForSession`；算路 `handleMessage`、`scheduleCapture` 重试与 `SelectRouteListener` 统一包入 `runGuardedRouteCallback`（异常只记录并投递失败，不杀主线程）。

### 12.11 B19 冷启动首次展开小地图性能边界（`00f59f7`，真机冷启动实测通过）

- **禁止在首次展开弹簧窗口内触发百度导航 SDK 初始化**：`CruiseScreen` 启动时先调用零 I/O 的 `bindHost(activity)`；重型 `attach()` / `BaiduNaviManager.init()` 必须由 `shouldTriggerNaviInit` 门控至展开弹簧落稳（`mapExpanded && mapSettled`）或用户显式进入搜索/导航时再触发。
  - ⚠️ 精确边界：`ensureInit()` 的目录创建与 `init()` **仍在调用线程（主线程）同步执行**，B19 只是**延后触发时机**，并未移到后台线程；因此不要把它描述为“已异步化”。
- **`MapChrome` / `CruiseLayer` 离布局常驻与根部遥测隔离**：冷启动 750ms（`MAP_CHROME_PREWARM_DELAY_MS`）空闲后离布局预热 `MapChrome`，`CruiseLayer` 展开后亦离布局常驻（隐藏态必须同时 `layout(0, 0) {}` + `clearAndSetSemantics {}` + `emptyFlow()`，零触摸拦截、零过度绘制）；同时须将 `visible` 透传进 `CruiseContent` → `SpeedGauge(animateInfinite)` 与 `TrafficLightCapsule(active)`，确保隐藏离布局态停掉所有无限动画（未锁速呼吸 / 严重超速闪烁 / 黄闪）与 250ms 红绿灯倒计时循环，避免在大地图/导航期间后台空转；`CruiseScreen` 根部只订阅低频 7 字段 `CruiseShellSettings` 与 2 字段 `CruiseShellNavState`（`route` / `fullView`），**禁止**在根部直接 `collectAsStateWithLifecycle()` 全量 1Hz `CruiseUiState` 或全量 `navSource.state`（完整 `navSource.state` 下沉至 `MapChromeHost` 的 `AnimatedVisibility(visible = navActive)` 内按需订阅）。
- **小地图 ↔ 大地图零重绘统一 Zoom 架构（2026-12-21，单测确认 / 真机【未验证】）**：首页与展开态共享 `MAP_DEFAULT_ZOOM = 16.8f` 与 1:1 全屏 `TextureMapView`，彻底移除双 Zoom 反向补偿（`18.0 ↔ 16.604`）、全屏 `Offscreen + DstOut` 与 `MapEdgeBlur` / `map.snapshot()`；`MapTransitionLayer` 仅做纯 GPU 平移 + 零离屏 `MapFeatherCurtains` 滑开揭示；展开 0 相机调用，收回经 `shouldRestoreHomeCamera` 仅脏相机归位，实时路况经 `resolveDesiredTraffic` 锁至 `mapSettled` / `homeSettled` 后切换。
- **展开首帧原生 JNI 去重**：`MapScreen` 对 `setTrafficEnabled`（`lastTrafficApplied`）、`marker.position`（`lastMarkerTarget`）与主题（`lastAppliedDarkMap`）维持变更守卫，避免展开首帧或冷启动期向百度原生 GL 引擎下发重复 JNI。
- **仍可继续优化（未做）**：仓库无 Baseline Profile / `profileinstaller`（v3.0.0 复核），首次执行的 Compose 代码仍走解释器/JIT。

### 12.12 离线极简 `.sty` 底图与大地图右下角风格切换（2026-12-21，单测确认 + 真机实测通过）

- **9.0.2 字节码硬边界**：静态 `TextureMapView.setCustomMapStylePath` / `setMapCustomEnable` 与 `setCustomStyleFilePathAndMode` 在 9.0.2 中无效或为空实现；仅支持 `.sty` 二进制文件路径；实例 `setMapCustomStylePath(path)` **不会自动启用**，必须紧跟 `setMapCustomStyleEnable(true)`（统一收口于 `MapSceneController.applyCustomMapStyle`）。
- **离线资产与缓存**：内置 `app/src/main/assets/vela_map_light.sty` 与 `vela_map_dark.sty`（Studio / Android SDK >= 7.4.1 导出，并经 `tools/patch_map_styles.py` 幂等 Protobuf 清洗：剥离水系高缩放旧版 `field 7` `MapRes/water1/2/3` 避免 9.0.2 高缩放黑河、收小路名字号至 `18–21`、压暗深色残留 `#D3DDF0/#ADBDD8/#AFC0DB` 桥涵多边形与亮白设施线、按升序 `fid` 补齐 `z=14–17` 缺失通道/次级线 `fid` 与 `z=19` 立体隔离带 `501723` 避免回退原生 `mode_1`/`mode_21`、将高缩放路面绿化隔离带与三角岛统一调柔和为 `#DCE6DD` 浅色 / `#1F2A24` 深色；保留全部路名/路号牌、国省界及行政地名、水系及大锚点 POI，关闭商业与细碎 POI）；`BaiduMapStyleFiles` 按 `CACHE_VERSION = 3` 一次性原子解压至 `filesDir/map_styles/v3/`（自动清理旧版缓存目录）并常驻内存路径，启动后异步预热，切换无重复磁盘 I/O。
- **2 档策略与多场景联动（`BaiduMapStyle`）**：默认 `STYLE_CUSTOM ("vela"，极简自定义)`，大地图右下角新增 `MapStyleButton` + 左侧同心圆角 `MapStylePopover`（位于「实时路况」上方，仅菜单展开态高亮，无多余 Toast，设置页不设同步入口），可一键切换 `极简自定义` / `百度标准` 并持久化至 `SettingsRepository.mapStyle`；首页小地图、展开大地图与路线预览全局同步。浏览态发生浅↔深切换时（非导航态），须先关闭自定义样式再经 `MapSceneController.applyMapTheme(view, dark, forceBrowseTheme = true)`（附 `forceSetMapThemeScene` 绕过 `MapController.setMapTheme` 同值短路）复位底层基座主题，再重开目标 `.sty`，防止任何未覆盖要素在深→浅回切后残留 `mode_21` 配色。
- **POI 与导航隔离**：保持 `showMapPoi(true)`（不全局一刀切隐藏 `basepoi`，由 `.sty` 内部精细 POI 规则生效）；进入导航（`navActive == true`）强制 `setMapCustomStyleEnable(false)` 交回标准导航日/夜配色（保留 `NAV-13` 零顿挫）；退出导航在 `resetKey` 中连贯执行 `restoreTextureMapController` → `setMapType(MAP_TYPE_NORMAL)` → `showMapPoi(true)` → `applyMapTheme` → 重设 `.sty` 与 `setMapCustomStyleEnable(true)`，并由 `lastAppliedStyleSig` 保证展开/收回期间零样式 JNI 重绘。

### 12.13 巡航/浏览态车标与背景相机纯显示层平滑边界（`CE-019` / `CE-025`，v3.2.10–v3.2.11，【源码确认 + 单测确认，真机/实车未验证】）

- **严格显示层隔离**：`BrowseCarMarkerSmoother` 与 `BrowseMapCameraFollower` 仅运行于 `LiveBaiduMap` 渲染层，插值坐标**绝不允许**回流到 `LocationRepository`、限速、电子眼、区间测速、车道或路线匹配等任何真实数据判断；进入导航态（`navActive == true`）立即移除自绘蓝点并重置相机跟随器，不影响导航态既有相机策略。
- **同帧跟随与手势让权**：巡航/浏览态（小地图与展开大地图共用）在行驶或良好室外 GNSS（`accuracyM <= 25 m`）下零死区同帧同步地图中心（优先 `MapController.setMapStatus(next, false)` 保留缩放/旋转/俯仰），仅静止低精度保留室内防抖；展开大地图单指拖图脱离跟随、双指缩放暂停并保留新缩放，点「回到当前位置」/收起回小地图/退出导航恢复跟随并以 `420 ms` 相对偏移衰减平滑衔接。
