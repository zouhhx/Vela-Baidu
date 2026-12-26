# DESIGN_SYSTEM.md — Vela 设计系统（现行生效版）

> 基线：**v3.2.9 / versionCode 58**（2026-12-26 更新）。
> 本文是**改动 UI / 动效前必读**的现行规范；UI 重构阶段 0–4 的完整施工总纲与逐阶段交接日志已冷归档至 `archive/UI_REFACTOR_PLAN.md`。
> **唯一真源是源码**，本文只做索引与约束摘要，冲突时以 `ui/theme/*`、`ui/component/Slm*.kt` 为准。

---

## 1. 气质与不可违背的决策

1. **目标气质**：Apple 式极简克制 + 真实物理流畅感（可打断弹簧、同心圆角、微压感、高可读性）。
2. **自绘 M3 控件**：设置页/搜索页不使用 Material 3 默认 `Switch`、`AlertDialog`、`OutlinedTextField`；统一用 `ui/component/Slm*.kt`。
3. **动效真源唯一**：只用 `ui/theme/Motion.kt` 的 `SlmMotion`；**禁止**在业务文件里再写 `tween(...)` 弹簧参数或复制 `SlmEase`。
4. **悬浮材质**：**禁止无模糊的“假玻璃”半透明**；浮层一律 `slmFloatingCard`（高不透明 `surface` 96%–100% + `0.5dp` 主题自适应 hairline + `alpha ≤ 10%` 环境阴影）。
5. **同心圆角**：`外圆角 = 内圆角 + 间距`（`SlmRadius.concentric`）。
6. **严重超速预警**：**严禁 `LinearEasing`**；用 `SlmMotion.SineBreathEasing` 轻呼吸或进入时单次弹簧脉冲，且主圆弧 / 数字 / 徽章必须同频。
7. **0 重组**：动画值必须在 `Canvas` 绘制期或 `graphicsLayer` 块内读 `State<T>.value`，**禁止**在组合期解包。

---

## 2. 设计 Token（源码真源）

### 2.1 颜色 — `ui/theme/Color.kt` / `Theme.kt`

- `SlmColors`（`@Immutable`）明暗两套：`DarkSlmColors` / `LightSlmColors`；语义别名 `accent = mint`、`accentDim = mintDim`。
- 明暗分离的描边与弱化色：`hairline` / `hairlineStrong`、`mintDim` / `redDim` / `amberDim` / `greenDim`；`dim` 已拉高对比度（亮 `#84848A` ≥3.3:1 / 暗 `#7C7C80` ≥4.0:1）。
- `signInk`（限速牌白底上的数字墨色）明暗一致，**不参与主题色动画**。
- `SpeedLimitMeterTheme(darkTheme)` 对核心色做 `animateColorAsState(SlmMotion.ThemeColorSpec)`，减动效时 `snap()`；`LocalSlmColors` / `LocalSlmDarkTheme` 为 CompositionLocal。
- 主题切换**不得**调用 `AppCompatDelegate.setDefaultNightMode`（会重建 Activity、破坏 `TextureMapView` 与系统深浅色真值）。

### 2.2 字体与排版 — `ui/theme/Type.kt`

- `SlmFontFamily`：Inter Latin+数字子集 6 字重（SIL OFL 1.1，`res/font/inter_{extralight,light,regular,medium,semibold,bold}.ttf`），CJK 回落系统无衬线。
- `SlmTypography` 8 档（统一 `includeFontPadding = false`）：
  `displayLarge 40/42 SemiBold`、`headlineMedium 22/28 SemiBold`、`titleMedium 17/22 SemiBold`、`bodyLarge 15/20 Medium`、`bodyMedium 14/20 Medium`、`labelLarge 13/18 SemiBold`、`bodySmall 12/16 Normal`、`labelSmall 11/14 Medium`（**最小字号 11sp，禁止更小**）。
- `SlmTypeTokens.tabular`（`tnum`，实时数字用）与 `SlmTypeTokens.heroNumber(fontSize, weight = Light)`（`-0.04em` 字距、`0.95em` 行高、`tnum`）。
- 已知遗留：`SlmTypeTokens.tabular` **无 `lineHeight`**，用 `.copy(fontSize = …)` 覆盖后仍无行高（后续可补默认值）。

### 2.3 圆角 — `ui/theme/Shape.kt`

`SlmRadius`：`xs = 7dp`、`sm = 10dp`、`md = 14dp`、`lg = 20dp`、`card = 24dp`、`pill = 999dp`；`concentric(inner, gap) = inner + gap`。
典型同心：设置卡片 `20 → 10 → 10 → 3 → 7dp`（外卡 / 内缩 / 分段槽 / 滑块内缩 / 滑块）；导航 `EtaStrip` `24 → 10 → 14dp`。

### 2.4 间距与触控 — `ui/theme/Space.kt`

`SlmSpace`：`xxs = 3dp`、`xs = 6dp`、`sm = 10dp`、`md = 14dp`、`screenH = 16dp`（统一左边距轴）、`rowV = 13dp`（统一行垂直内边距）、`sectionGap = 20dp`、`touchMin = 44dp`（行内按钮最小热区）。

### 2.5 悬浮材质 — `Modifier.slmFloatingCard(shape = SlmShapes.lg, strongBorder = false, surfaceAlpha = 0.98f, elevation = 10.dp)`

`surfaceAlpha` 内部钳制到 `0.96–1.0`；`0.5dp` hairline（`strongBorder` 用 `hairlineStrong`）；阴影 ambient/spot `alpha` 亮 `0.06/0.08`、暗 `0.10/0.10`。

---

## 3. 动效规范 — `ui/theme/Motion.kt`

| Token | 参数 | 用途 |
|---|---|---|
| `GaugeSpring` | `dampingRatio 0.90 / stiffness 110` | 1Hz GPS 巡航表盘扫动（无过冲） |
| `AccelGaugeSpring` | `0.90 / 220` | 20Hz 零百表盘 |
| `InteractiveSpring` | `0.88 / 420` | 路线预览与整层空间过渡 |
| `MapTransitionSpring` | `1.0 / 170` | 首页 ↔ 展开地图（临界阻尼、~580ms 柔缓长尾、随时可打断） |
| `SnappySpring` | `0.82 / 620` | 胶囊、限速牌、分段滑块、响应式尺寸 |
| `PressSpring` | `0.70 / 900` | 按压微反馈 |
| `FadeInSpec` / `FadeOutSpec` | `200ms` / `140ms`（`FastOutSlowIn`） | 透明度交叉淡入淡出 |
| `MapFadeInSpec` / `MapFadeOutSpec` | `320ms` / `240ms` | 与 `MapTransitionSpring` 配对的地图淡入淡出 |
| `ThemeColorSpec` | `240ms` | 主题色过渡 |
| `SineBreathEasing` | `CubicBezier(0.45, 0, 0.55, 1)` | 警示呼吸（替代 `LinearEasing`） |

- `SlmMotion.motionOrSnap(reducedMotion, spec)`：**所有**动效必须经它门控，系统「移除动画」时 `snap()`。
- `rememberReducedMotion()` 由进程级 `SlmReducedMotionCache` 支撑（全进程 1 次 `Settings.Global.getFloat` + 1 个 `ContentObserver`）。
- `Modifier.slmPressable(enabled, pressedScale = 0.965f, pressedAlpha = 0.86f, haptic = true, role, onClickLabel, onClick)`：关闭默认 Ripple、单 `pressProgress` 动画、在 `graphicsLayer` 内读写（0 重组）+ `CLOCK_TICK` 触觉。

---

## 4. 自绘组件清单 — `ui/component/`

| 组件 | 规格要点 |
|---|---|
| `SlmSwitch.kt` | 46×27dp 轨道 / 21dp 拇指 / 3dp 内缩；`SnappySpring` 拇指 + `ThemeColorSpec` 轨道；`Role.Switch` + `stateDescription`，44dp 热区 |
| `SlmSegmented.kt` | 轨道 + 单滑块（普通 `Box` + `graphicsLayer` 平移，无 `BoxWithConstraints` 子组合）；`Role.Tab` + `selected` + `selectableGroup()`；标签必须 `maxLines = 1 + softWrap = false + Ellipsis` |
| `SlmDialog.kt` | `SlmShapes.card` + `slmFloatingCard(strongBorder)` + 40% scrim + `SnappySpring` 0.94f 缩放入场；可点 scrim 关闭 |
| `SlmToast.kt` | `SlmToastState` + `SlmToastHost`，`liveRegion = Polite`；退出动画保留 `lastMessage` 防中途空白 |
| `SlmTopBar.kt` | 全站唯一顶栏：44dp 圆形返回按钮（`SlmBackButton`）、16dp 水平边距、17sp SemiBold 标题 |
| 其他 | `SpeedGauge`、`LimitSign`/`MiniLimitSign`、`LaneGuide`、`CameraCapsule`、`TrafficLightCapsule`、`IntervalAvgCircle`、`StatusBadge`、`MapBackdrop`、`SettingsButton` |

---

## 5. 页面级硬约束（v3.2.9 生效）

- **主页竖屏主表锚定**：主 `SpeedGauge` 采用 **160 km/h 满表**（`80 km/h` = 正左 `180°`），尺寸与纵坐标仅由安全区决定，**禁止被下方胶囊上推侵占右上角小地图**；`LimitSign` 按当前道路限速沿弧动态定位（40 左下 / 80 正左 / 120 左上）并预留对称安全余量防 `animateContentSize` 裁切。
- **底部胶囊贴底三档自适应与巡航车道尺寸**：`Alignment.BottomCenter` 贴底向上排布，按 `resolveCruiseLowerMetrics` 三档缩放（带可读性下限；常规 360×780dp 单/双非均速组件进 `SPACIOUS` 不误压 `COMPACT`；极端并发时区间均速圆盘与多方向红绿灯水平并排）。巡航车道维持白底黑图标独立卡片（无推荐高亮），三档尺寸 `68×58 / 58×50 / 48×42 dp`（横屏 `48×42 dp`），非内嵌箭头占格比 `0.64f`。
- **车道图标一致性**：`LaneGuide` 所有方向与组合车道（含 `UTURN_COMBO`）共享单垂直主干与竖向锚定统一线宽 `h * 0.105f`（`LANE_STROKE_RATIO`）；三向组合 `FORK_BOTH`（左转 + 直行 + 右行）使用 `1.28:1` 宽画布与 `maxOf(baseMinWidth, iconWidth + 14.dp)` 单格微扩，保持导航嵌入式车道单格 `44dp × 46dp` 不变（托盘垂直内边距 `5dp`、总高 `56dp`）。
- **导航顶部一体化引导卡（单行扁平紧凑排布）**：`UnifiedNavGuideCard` 采用 `SlmShapes.lg`（`20dp` 圆角）与 `slmFloatingCard(strongBorder = true)`；① **转向层**：单行横向 `56dp` 恒定高度（`箭头 + 距离数值/单位基线对齐 + 路名 weight(1f) 单行省略`），由 `resolveNavTurnRowMetrics` 按可用宽度与系统字体缩放切分 `REGULAR`（`38dp` 图标 / `32sp` 距离 / `17sp` 路名，≥8 字路名微收 `15.5sp`）与 `COMPACT`（`34dp` 图标 / `28sp` 距离 / `15sp` 路名）两档，优先保距离完整且绝不折行撑高；② **嵌入式车道层**：保留 `46dp` 单元格与原有图标/高亮/分支分色样式，托盘垂直内边距收至 `5dp`（总高 `56dp`）；③ **嵌入式测速/区间提醒层**：保留 `36dp` 限速圆牌、`20dp` 相机图标、`15sp` 文案与 `19sp` 距离及红/粉警示底色，最小高度收至 `48dp`（垂直内边距 `6dp`）；三层 `AnimatedVisibility` 均缓存最后非空内容防收起退场闪空，全开总高 `161dp`（纯转向 `56dp` / 转向+车道 `112.5dp` / 转向+测速 `104.5dp`）。
- **复合车道分支级分色**：仅用于推荐车道内复合箭头且推荐方向为可见分支真子集时，`LaneGuide` 双层叠画（底层置灰完整箭头 + 上层原色高亮分支）：嵌入推荐格置灰 `White 36% alpha`、非嵌入推荐格 `tint 32% alpha`；整格胶囊背景/推荐状态、车道顺序、宽度、间距、高度、字体与描边几何均不变。单方向、非推荐、特殊车道（公交/可变/HOV/潮汐）、推荐方向为空、覆盖全部可见分支或无交集时一律保持整支统一色。
- **地图展开**：`MapTransitionLayer` 保持底层唯一 `TextureMapView` 1:1 全屏尺寸与统一 `MAP_DEFAULT_ZOOM = 16.8f`（零跨级 LOD 切换、零缩放畸变），仅靠纯 GPU `graphicsLayer` 平移（竖屏 `(+0.31W, -0.31H)`、横屏 `(+0.25W, 0)`）+ 零离屏 `MapFeatherCurtains`（`colors.bg` 缓存渐变同步滑开与 `1 - p²` 淡出，落稳卸载）做 `MapTransitionSpring` 过渡；展开 0 相机调用，收回经 `shouldRestoreHomeCamera` 仅在用户拖动/缩放/旋转过时归位，实时路况经 `resolveDesiredTraffic` 双向锁态至落稳切换；`MapChrome`（750ms 预热）与 `CruiseLayer` 隐藏态均采用 `layout(0, 0) {}` + `clearAndSetSemantics {}` + `emptyFlow()` 离布局常驻，消除双侧首帧冷组合。
- **大地图右下角离线底图风格切换**：大地图浏览态右下角实时路况按钮上方提供 `MapStyleButton` 与左侧同心圆角 `MapStylePopover`（仅展开态高亮，无 Toast），固定 2 档 `极简自定义`（离线 `.sty`，默认）/ `百度标准`；进入导航自动切回标准导航配色，退出导航自动恢复。
- **根部下沉与隐藏层停转**：`CruiseScreen` 根部只订阅低频 7 字段 `CruiseShellSettings` 与 2 字段 `CruiseShellNavState`（`route`/`fullView`），**禁止**在根部 `collectAsStateWithLifecycle()` 全量 1Hz `CruiseUiState` 或全量 `navSource.state`；隐藏离布局主页层透传 `visible` 停转无限动画与 250ms 红绿灯 ticker（不清空已解析行）。
- **零百仪表视觉统一**：`AccelScreen` 顶栏使用统一 `SlmTopBar`（右侧仅纯图形语音/历史按钮），表盘与主页 `SpeedGauge` 保持同源（`296dp`、`45°/270°`、`accent → blue` 渐变弧、`Light` 字重、无定位呼吸态 `—`、60 km/h 刻度点），单条/清空删除统一使用 `SlmDialog`。

---

## 6. 关键避坑教训（务必遵守）

1. **Activity 转场不要自绘**：阶段 4 的 `res/anim/slm_page_*.xml` + `overrideActivityTransition` 已**整体删除**——enter/exit 两侧都带 `<alpha>` 会让两页同时半透明、退出出现叠影。平台默认转场已足够好，且与未改动的诊断页天然一致；自绘收益为零、风险为负。
2. **可折叠分组的展开/收起用 `expandVertically`/`shrinkVertically` + fade 同步**：这是对「去掉子项 `expandVertically`」决策的**局部偏离**（仅限设置页单一用户触发的可折叠分组）。外层纯 fade + 内层 `animateContentSize` 会导致展开先跳高度留白、收起先淡出留空档。
3. **地图羽化采用零离屏 `MapFeatherCurtains`**：首页小地图边缘羽化直接由 `colors.bg` 缓存渐变幕布实现（展开同步滑开、落稳卸载），不再使用全屏 `CompositingStrategy.Offscreen + DstOut` 或 `view.map.snapshot()` 截图模糊，避免全屏 FBO 拷贝与 GL 读回掉帧。
4. **禁止在 Compose 父容器消费 `PointerEventPass.Final`**：会破坏子控件点击与滚动；阻断穿透用 `.pointerInput(Unit) {}` 或独立 Activity。
5. **Kotlin 初始化顺序**：`init {}` 引用的属性必须声明在 `init {}` 之前（曾在 `AccelViewModel` 触发打开即 NPE）。
6. **`configChanges` 顺序约束**：`NavHud` 的 `SimpleDateFormat` locale key 必须**先于**给 `AndroidManifest` 补 `locale` 完成，否则补上后 formatter 会永久持有旧 locale 的 pattern。
7. **展开首帧原生 JNI 去重**：`MapScreen` 对 `setTrafficEnabled`、`marker.position`、`lastAppliedDarkMap` 维持变更守卫，避免冷启动/展开首帧向百度 GL 引擎下发重复 JNI。
8. **诊断页与开发者工具风格**：统一的「诊断与日志」页（`DiagActivity`）已于 v3.1.2 正式接入本设计系统（`SlmTopBar` / `slmFloatingCard` / `SlmSegmented` / `SlmDialog` / `SlmToast` / 深浅色联动）；`NavAlertDemoActivity` / `CruiseDemoActivity` 复用正式 Compose 组件并隐藏于 7 连点版本号入口；Debug 专属早期探针 `ProbeActivity` 保留在 `app/src/debug/` 不做设计系统适配。

---

## 7. 已知遗留（不阻塞发版）

- `SlmTypeTokens.tabular` 无 `lineHeight` 默认值。
- `configChanges` **刻意不补** `density` / `layoutDirection`（动态改系统显示缩放时跳过重建易引起 Compose 密度缓存与百度地图缩放异常，按 2026-12-13 决策维持现状）。
- `NavSearchScreen` 的 `searchPhase` / `planPhase` 未 `rememberSaveable`（`query` / `selected` 已 saveable）。
- 2.9.2 时代「全站 0 阴影 / 裸 M3 控件 / 魔法字号」等问题已在阶段 1–4 收口；新增 UI 必须继续使用本文 Token，**不要**重新引入裸 `fontSize`、`Switch`、`AlertDialog`、`Toast`。
