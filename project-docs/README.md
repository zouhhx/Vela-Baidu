# Vela 项目文档

> 本目录是 **Vela 项目的长期知识库（当前发行版本 v3.2.11 / versionCode 60，tag `v3.2.11`）**，面向后续开发者、模型和 Harness。
> 最后核对时间：**2027-01-01**（2027-01-01 发布 `v3.2.11 / 60`：补齐巡航/浏览态背景地图/相机纯显示层同帧平滑跟随与展开态手势让权 `CE-025`，473 单测全绿，真机/实车未验证；2026-12-29 发布 `v3.2.10 / 59`；2026-12-26 发布 `v3.2.9 / 58`；2026-12-25 发布 `v3.2.8 / 57`；2026-12-24 发布 `v3.2.7 / 56`；2026-12-23 发布 `v3.2.6 / 55`；2026-12-22 发布 `v3.2.5 / 54` 与 `v3.2.4 / 53`；2026-12-21 发布 `v3.2.3 / 52`、`v3.2.2 / 51`、`v3.2.1 / 50`、`v3.2.0 / 49`；2026-12-20 发布 `v3.1.9 / 48` 与 `v3.1.8 / 47`；2026-12-19 发布 `v3.1.7 / 46`；2026-12-18 发布 `v3.1.6 / 45`；2026-12-17 发布 `v3.1.5 / 44` 与 `v3.1.4 / 43`；2026-12-16 发布 `v3.1.3 / 42`）。
> 依据：当前工作区代码 + `git log/status` + 冷归档历史文档。
> 原则：**代码是实现的最终依据；开发日志和旧文档只作线索。改过代码 ≠ 已验证；工作区有代码 ≠ 已进入主线。**

---

## 0. UI 演示与截图

- **在线产品短片**：[`../docs/index.html`](../docs/index.html)（Apple 风格网页产品短片，GitHub Pages 主入口）；旧交互式 UI 演示已归档至 [`../docs/interactive.html`](../docs/interactive.html)。
- **百度 AK 申请图解**：[`../docs/BAIDU_AK_GUIDE.md`](../docs/BAIDU_AK_GUIDE.md)。
- **GitHub Pages**：仓库 Settings → Pages → Source 选 `main` 分支的 `/docs` 目录。
- **截图**：`../docs/images/`（v3.0.0 统一浅色产品演示图 12 张 + 百度控制台参考图 5 张）。
- 演示页与截图**不得**包含真实车牌、住址、账号或密钥。

## 1. 项目是什么

Vela（包名 `com.zouhu.speedlimit`）是一个独立 Android GPS 限速巡航/测速 App，核心是：

- 当前道路限速；前方测速电子眼、区间测速；前方路口红绿灯（多方向灯态 + 倒计时）；
- 车道提示（巡航态由免费 HTTP 巡航 `/api_cruise` 提供路口车道，**不依赖 WebSocket 超视距服务**；导航态由 Navi SDK drawable 提供带推荐高亮与分支级分色的车道）；
- 地图与导航（百度地图/导航 SDK，非自研地图）。

产品视觉强调极简克制、同心圆角与高不透明悬浮材质（`slmFloatingCard`：`0.5dp` 细描边 + `alpha ≤ 10%` 环境阴影），支持全局外观模式（跟随系统 / 浅色模式 / 深色模式）与导航夜间防眩目联动。具体行为见 `PRODUCT_REQUIREMENTS.md`，设计规范见 `DESIGN_SYSTEM.md`。

## 2. 当前版本与状态

| 项 | 值 |
|---|---|
| 当前版本 | **3.2.11 / versionCode 60**（发行 tag `v3.2.11`，已推送 `origin` 并发布 GitHub Release `v3.2.11`）；`2.10.0` 已跳过 |
| 历史发行 tag | `v3.2.10`（`19f64b0`，3.2.10 / 59）；`v3.2.9`（`d0bda2d`，3.2.9 / 58）；`v3.2.8`（`4822baf`，3.2.8 / 57）；`v3.2.7`（`8ad814f`，3.2.7 / 56）；`v3.2.6`（`2a31dcc`，3.2.6 / 55）；`v3.2.5`（`5cbab91`，3.2.5 / 54）；`v3.2.4`（`f80912b`，3.2.4 / 53）；`v3.2.3`（`5ea0559`，3.2.3 / 52）；`v3.2.2`（`717fb6c`，3.2.2 / 51）；`v3.2.1`（`15b06b0`，3.2.1 / 50）；`v3.2.0`（`0b469e8`，3.2.0 / 49）；`v3.1.9`（`1957db4`，3.1.9 / 48）；`v3.1.8`（`03ca5c5`，3.1.8 / 47）；`v3.1.7`（`6850a1b`，3.1.7 / 46）；`v3.1.6`（`5b31133`，3.1.6 / 45）；`v3.1.5`（`8af6a35`，3.1.5 / 44）；`v3.1.4`（`7a42824`，3.1.4 / 43）；`v3.1.3`（`bf93a8a`，3.1.3 / 42）；`v3.1.2`（`e8ae5bd`，3.1.2 / 41）；`v3.1.1`（3.1.1 / 40）；`v3.1.0`（`4e2e071`，3.1.0 / 39）；`v3.0.0`（`069c57f`，3.0.0 / 38）；`v2.9.5`（`d589dcd`）；`v2.9.4` / `v2.9.3` / `v2.9.2` 保留；2.9.2 代码基线 commit `bbdc2a6` |
| 远端 | `origin` = `https://github.com/zouhhx/Vela-Baidu.git` |
| 平台配置 | `compileSdk 36`、`minSdk 26`、`targetSdk 34`、`arm64-v8a` 单 ABI；`pageSizeCompat="enabled"` 兼容百度 4 KB 导航库 |
| 自动化基线 | JVM **473 / 471 passed / 0 failures / 2 live skipped**（`testDebugUnitTest` 与 `testReleaseUnitTest` 双端通过，较 `v3.2.10` 净增 +13 条）；`tools/release-apk.ps1` 全流程通过；instrumentation 仅 `NavStartWindowTest`（历史 4/4） |
| 公开发行包 | `<工作区>/Velora-Baidu/Vela-v3.2.11-public.apk`（不纳入 Git，由 `tools/release-apk.ps1` 一键构建对齐并签名，已上传 GitHub Release `v3.2.11`；`125,554,715` bytes / 119.74 MiB，SHA-256 `94433C51542B0DDEEDEF6658266EA6EAF58F8999CE0F9EDE4AF0EB30EB5E01CE`，`debuggable=false`，16 KB 对齐，按统一策略内置 `local.properties` 全部公开体验密钥以支持开箱即用，不含 `ProbeActivity`，包含 7 连点隐藏开发者选项「诊断与日志」与演示/零百模拟入口，签名 SHA-1 与既有正式包一致；Git 源码保持零密钥） |
| 调试包 | 按需经 `gradlew.bat assembleDebug` 或 `.\build.ps1`（输出至 `dist/Vela-preview-debug.apk`）本地构建（含 `local.properties` 凭据且 `debuggable=true`，**不外发**）；旧 `b81fd2b` 冻结包已清理 |
| 工作区与目录 | 本地工程目录为 `Velora-Baidu/`（远端 GitHub 仓库已重命名为 `zouhhx/Vela-Baidu`）；`main` 与 `v3.2.11` tag 已推送 `origin`（`docs/` 下历史短片草稿已加入 `.gitignore`，仅本地留存不推送）；本地仅保留 `main` 分支 |
| 近期真机验收 | 2026-12-26 用户真机确认通过：`v3.2.9` 导航顶部一体化引导卡单行扁平紧凑化布局与尺寸比例（`CE-017`）；2026-12-21 用户真机确认通过：离线极简 `.sty` 自定义底图全链路与 `v3.2.3` 样式修复（高缩放水系纯色、紧凑路名字号、深色桥涵压暗、浅↔深来回切换无残留深条、高缩放绿化分隔带与三角岛柔和灰绿及右下角极简↔标准切换与进退导航恢复）；2026-12-20 用户真机确认通过：复合车道分支级高亮（v3.1.6）、到达播报文案修复（v3.1.7）、导航深色与全局主题（`THEME-01/02`）、退出导航恢复 POI/单指拖动（`MAP-01`）、导航闲置防闪退（`NAV-10`）、左右转图标与起步距离播报（`NAV-13/14/15`）、设置页与关于页（`UI-01/02`）及连续二次导航不再卡顿（`O02` 关闭）；v3.1.4 路线预览横向滑动卡片与预估高速过路费（2026-12-17）；v3.1.2 隐藏开发者选项与统一「诊断与日志」页（2026-12-13）；v3.1.1 巡航/导航电子眼限速独立标红与巡航全屏红光演示（2026-12-10）；v3.1.0 零百桌面模拟与离线语音试听（2026-12-10）；B19 冷启动展开流畅度、B18 加固、单指拖动回正与搜索排序基础体验 |
| **待真实道路路测** | 2026-12-28 已提交未发版预览 `0a21b5f` 导航「自动」双近景自适应视角（`20.8f ↔ 20.0f` 城市/路口/高速/日夜/总览回正平滑度与详细车道保持，`CE-018`）；v3.2.8 导航车道中途不消失与高架桥下观测/多候选限速择优及巡航静止航向保持；v3.2.7 精简播报 4 档节奏与防打断路名听感、生僻地名读音与锁屏 1–3 分钟持续播报稳定性；v3.2.6 巡航态大尺寸车道观感与 1Hz 跨路口推进/转弯提前刷新/防闪断；v3.2.5 导航态顶部测速横条与隐藏自绘蓝点；巡航/导航基于电子眼/区间自身限速的实车标红、纯 HTTP 降级、HTTP 巡航电子眼 / 区间测速 / `PassedCameraTracker` 过点淘汰 / 码值 `53` 过滤 / 丢星恢复重查；零百实车 0–100 精度、100 km/h 听语音松油门/电车动能回收与 `12 km/h` 终点容差匹配、实车振动下加速度计误触率与车载蓝牙闲置唤醒播报；搜索排序 `Q-30` / `CE-006` / `CE-009` 真机复测；其余见 `BUG_TRACKER.md` §3 |

> 读文档先记住：**当前版本是 `v3.2.11`（versionCode 60）。** 任何“已验证”必须区分「真机演示/模拟/室内冒烟」与「真实道路路测」。

### 2.1 历史沿革（冷归档）

- 2.9.2 真机结论与“冻结修补、只做报告”阶段 → `archive/BUG_TRACKER_2.9.2_TO_2.9.5.md`、`archive/DECISIONS_2.9.2_TO_2.9.5.md` §9（该冻结期已被 B1–B19 与 v3.0.0 发版推翻）。
- 2.9.3/2.9.4 SDK 边界与封版记录 → `archive/MAP_RESTORE_ACCEPTANCE.md`、`archive/IMPLEMENTATION_STATUS_2.9.2_TO_2.9.5.md`。
- 开源加固与 Git 历史重写（2026-12-01 `git filter-repo` 全 refs）→ `archive/IMPLEMENTATION_STATUS_2.9.2_TO_2.9.5.md` §19。
- 完整历史索引见 `IMPLEMENTATION_STATUS.md` §3。

## 3. 技术栈

- Kotlin 2.2.20；Jetpack Compose（**BOM `2025.12.00`**，Compose 1.10 / Material3 1.4）；AGP 8.13.2。
- Android：`compileSdk 36`、`minSdk 26`、`targetSdk 34`；`arm64-v8a` 单 ABI；debug/release 均 `minifyEnabled false`。
- 地图/导航：`com.baidu.lbsyun:BaiduMapSDK_Map-Navi:9.0.2`（自带地图 SDK，**不要**再单独加 `BaiduMapSDK_Map`）；搜索 `com.baidu.lbsyun:BaiduMapSDK_Search:9.0.0`。
- 导航防闪退必需依赖：`io.reactivex:rxjava:1.3.8` 与 `com.github.bumptech.glide:glide:4.16.0`（由 `NaviSdkDependencyTest` 守护，**不得移除**）。
- 网络 OkHttp 4.12；JSON kotlinx.serialization；设置 DataStore Preferences + EncryptedSharedPreferences；音频 `MediaPlayer` + 小米 MiMo TTS（直连，无网关）。
- 构建：Gradle wrapper；`build.ps1` / `test.ps1`（PowerShell，内部调用 `gradlew.bat`）。
- 后端：无自有后端（早期废弃 `backend/` 已于 2026-12-20 清理），**当前 App 直连百度，不走网关**。

## 4. 开发环境与本地密钥

- Windows + PowerShell；JDK 17；Android SDK（compileSdk 36 / build-tools 36）；一台 `arm64-v8a` 真机（当前测试机：三星 SM-S9210 / Android 16）。
- 不需要 Android Studio；有 Gradle wrapper 即可。

`local.properties`（**gitignored，禁止提交/分发**）模板见 `local.properties.example`：

```properties
baidu.map.ak=...      # Android 应用端 AK：地图/导航/检索，绑定包名 + SHA1
horizon.ak=...        # 服务端 AK：超视距 WebSocket + HTTP 巡航 + 红绿灯
horizon.sk=...        # 可选服务端 SK；当前百度接口以 AK 鉴权
mimo.api.key=...      # 小米 MiMo TTS
```

- `app/build.gradle` 把 `baidu.map.ak` 注入 Manifest 占位符与 `BuildConfig.BAIDU_MAP_AK`，`horizon.ak/sk` 注入 `HORIZON_AK/SK`，`mimo.api.key` 注入 `MIMO_API_KEY`。
- **两套 AK 不通用**：地图 AK（Android 应用端，绑定包名 + SHA-1）不能代替服务端 AK；超视距/红绿灯属百度高级服务，需控制台工单单独开通。未开通或到期时按“无有效数据”隐藏，**不崩溃、不伪造**。
- 运行时凭据存 `EncryptedSharedPreferences`（设置 → 数据服务可输入/修改/重置，列表脱敏显示）；服务端 AK 保存后立即重建 Provider 并重连，MiMo Key 下次播报生效，地图 AK 需重启 App。
- 地图 AK 为空且无本机值 → `BaiduMapSdk.available=false` → 走静态图/占位降级（`MapBackdrop` / `MapImageCache`）。
- 开源构建默认不含任何真实密钥；`dist/`、`*.apk`、`*.jks`、`*.keystore`、日志/JSONL 均已 gitignored。

## 5. 构建与运行

```powershell
.\test.ps1                  # 单测（testDebugUnitTest）
.\build.ps1                 # 构建本地调试预览包至 dist/Vela-preview-debug.apk
.\tools\release-apk.ps1     # 一键跑 release 单测 + assembleRelease + 16 KB 对齐 + 签名 + 安全校验 → Vela-v<version>-public.apk
```

- 安装：`adb install -r <apk>`（本机有 adb 时）；路测可不连电脑。
- **包名固定 `com.zouhu.speedlimit`；不要改 `applicationId` 或签名**，否则百度 AK 失效。
- `tools/release-apk.ps1` 优先读取 gitignored 的 `keystore.properties`，否则回退绑定百度 SHA-1 的本机 Android Debug 证书（仓库零密钥）。

## 6. 项目入口与目录

- 应用入口：`app/src/main/java/com/zouhu/speedlimit/ui/MainActivity.kt`（初始化百度地图 SDK、`NavTrace`、定位权限、前台巡航服务、全局 `appearanceMode` 主题与状态栏适配）。
- 主界面：`ui/screen/CruiseScreen.kt`（主页 ↔ 展开地图、搜索、导航 HUD 宿主与主题/夜间防眩目联动）；地图：`ui/screen/MapScreen.kt`。
- 设置与数据服务：`ui/screen/SettingsActivity.kt`（`SettingsActivity` + `DataServicesActivity`）+ `ui/screen/SettingsScreen.kt`。
- 导航：`data/nav/BaiduNavSource.kt` + `ui/nav/NavHud.kt` + `ui/nav/NavSearchScreen.kt`；数据：`provider/baidu/*`、`data/location/*`、`domain/*`。
- 设计系统：`ui/theme/*`、`ui/component/Slm*.kt`（规范见 `DESIGN_SYSTEM.md`）。
- 隐藏开发者工具（正式版与调试版均经设置 → 关于 → 连点版本号 7 次唤出，均 `exported="false"`）：`diag/`（`DiagActivity`、`DiagReportBuilder`、`DiagFileProvider`、`NavAlertDemoActivity`、`CruiseDemoActivity`）与 `feature/accel/`（`AccelDebugSimulator`、`AccelDebugControls`，仅在 Debug 构建或从开发者选项「零百加速模拟」带 `EXTRA_ENABLE_SIMULATOR` 进入时显示）；Debug 专属：`app/src/debug/.../probe/`（`ProbeActivity` / `ProbeLog`）。
- 文档与展示：`project-docs/` 为唯一维护文档，`docs/` 仅保留 GitHub Pages 展示页（`index.html` / `interactive.html` / `images/`）与 `BAIDU_AK_GUIDE.md`（早期旧草稿与原型已于 2026-12-20 清理）。

## 7. 本目录文档职责（冷热分离）

### 主目录（v3.2.9 现行热文档，新会话直接全读）

| 文件 | 只负责 |
|---|---|
| `README.md` | 项目简介、版本状态、技术栈、环境、构建运行、目录、文档索引、证据等级 |
| `HANDOFF.md` | 交接基线、当前事实快照、待办与待验证清单、关键边界、关键代码入口 |
| `IMPLEMENTATION_STATUS.md` | v3.2.9 基线事实、v3.0.0 组成摘要、**历史归档索引**、v3.0.0+ 实施记录区 |
| `PRODUCT_REQUIREMENTS.md` | 产品定位、核心功能、预期行为、当前验收状态 |
| `ARCHITECTURE.md` | 真实架构、模块、依赖、数据流、关键实现、架构边界 |
| `DECISIONS_AND_BOUNDARIES.md` | 仍生效的技术/产品决策、边界、禁止事项（已与 v3.2.9 源码逐条对齐） |
| `BUG_TRACKER.md` | 现行已知限制、SDK/商务硬边界、待真机/真实道路验证项、文档与代码一致性复核 |
| `OPEN_QUESTIONS.md` | 仍未解决 / 待真实道路验证 / 待决策事项 + 已关闭问题极简索引 |
| `DESIGN_SYSTEM.md` | 现行设计 Token、同心圆角、弹簧动效、自绘组件、页面级硬约束、避坑教训 |
| `VA_C01_CAMERA_CAPTURE_FORMAT.md` | 道路实测采集格式（按需查阅） |

### `archive/`（已结项历史冷归档，按需按索引翻查）

| 文件 | 归档内容 |
|---|---|
| `VELORA_TECHNICAL_AUDIT_MASTER_REPORT_2.9.2.md` | 2.9.2 原始全量技术审计总报告（**只读原件，禁止修改**） |
| `IMPLEMENTATION_STATUS_2.9.2_TO_2.9.5.md` | v2.9.2 至 v2.9.5 封版前的实施详情（原 POST §3–§31） |
| `IMPLEMENTATION_STATUS_2.9.5_TO_3.0.0.md` | v2.9.5 → v3.0.0 累计实施明细（B9–B19、§32–§42，含批次总览表） |
| `UI_REFACTOR_PLAN.md` | UI 重构阶段 0–4 施工总纲与逐阶段交接日志（现行规范见 `DESIGN_SYSTEM.md`） |
| `BUG_TRACKER_2.9.2_TO_2.9.5.md` | 2.9.2 时代 Bug 正文、冻结期结论、编号历史 |
| `OPEN_QUESTIONS_2.9.2_TO_2.9.5.md` | Q-01～Q-28 全部历史问题（含已关闭项原始论证） |
| `DECISIONS_2.9.2_TO_2.9.5.md` | 已被推翻的历史阶段性决策（含 2.9.2 冻结期规则 §9） |
| `MAP_RESTORE_ACCEPTANCE.md` | 2.9.3/2.9.4 地图恢复专项验收记录 |
| `DEVELOPMENT_HISTORY.md` | 早期版本演进、失败尝试与历史经验 |
| `TAKEOVER_LOG.md` | 临时接手期开发与复核收口日志（v3.1.6–v3.1.8，主开发已重新接手并结项归档） |

## 8. 证据等级（全文统一）

- **【代码确认】**：当前工作区源码直接可见，未依赖运行。
- **【单测确认】**：`testDebugUnitTest` 与 `testReleaseUnitTest` 双端覆盖；当前 `v3.2.11 (60)` **473 tests / 471 passed / 0 failures / 2 live skipped**（v3.2.10 为 460，v3.2.9 为 418，v3.2.8 为 414，v3.2.7 为 407，v3.2.6 为 399，v3.2.5 为 389，v3.2.4 为 381，v3.2.3 为 379，v3.2.2 为 375，v3.2.1 为 370，v3.2.0 / v3.1.9 为 367，v3.1.8 为 365，v3.1.7 为 361，v3.1.6 为 358，v3.1.5 为 353，v3.1.4 为 348，v3.1.3 为 346，v3.1.2 为 338，3.1.1 为 332，3.1.0 为 320，3.0.0 为 308，2.9.5 为 193，2.9.4 封版时为 166）。**单测绿 ≠ 功能验收。**
- **【真机确认】**：有用户/真机反馈或日志；文档会注明版本/日期，并区分「真机演示/室内冒烟」与「真实道路路测」。
- **【未验证】**：代码存在，但没有真机/独立运行证据。
- **【阻塞】**：依赖百度授权/工单/外部条件。
- **【历史】**：旧版本/旧方案，不代表当前决策（统一在 `archive/`）。

## 9. 重要提醒

1. **不要把“代码能编译 / 单测绿”当成“功能已验证”**；未验证项见 `BUG_TRACKER.md` §3 与 `HANDOFF.md` §3。
2. **不要改包名/签名**：百度 AK 绑定 `com.zouhu.speedlimit` + SHA1。
3. **不要把调试 APK 外发**：`BuildConfig` 内含 `HORIZON_AK` / `MIMO_API_KEY`。
4. **不要修改只读原件** `archive/VELORA_TECHNICAL_AUDIT_MASTER_REPORT_2.9.2.md`。
5. **不要在文档中写入真实密钥、签名密码或个人绝对路径**；产物路径统一用 `<工作区>/…` 或仅写文件名。
6. **开源历史已清理（2026-12-01）**：Git 历史已用 `git filter-repo` 重写（全部 refs/tags），密钥与身份信息已从历史移除；当前策略为 Git 源码严格零密钥、公开发行 Release 包统一内置全部体验密钥（见 `DECISIONS_AND_BOUNDARIES.md` §2.16）。
