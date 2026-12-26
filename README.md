<div align="center">

# Vela

巡航限速与导航仪表。


<br>

### [▶ 观看在线演示](https://zouhhx.github.io/Vela-Baidu/?v=3.2.5)

<sub>宽屏短片，电脑观看体验更佳 </sub>

<br>

[下载 APK](https://github.com/zouhhx/Vela-Baidu/releases) · [开发文档](project-docs/)

</div>

---

平时开车不想一直开着吵闹的导航，只想知道当前限速是多少、测速拍照在哪里、路口红绿灯还有多少秒；去远方时，点右上角小地图直接搜地点开导航。所有道路与测速数据均来自百度地图开放平台真实接口。

- **巡航功能**：展示当前道路限速、提醒前方测速拍照/区间测速（超速 `<10%` 变红、`>10%` 变红＋全屏四边红光闪烁，无超速提示音）、路口车道引导与红绿灯倒计时。
- **导航功能**：全国地点搜索、多路线选择、车道推荐与测速融合提醒、加入MiMo TTS语音播报。
- **零百**：内置于设置页，纯 GPS 测 0–100 km/h，支持加速度计辅助起步。

## 使用与构建

- **直接安装**：在 [Releases](https://github.com/zouhhx/Vela-Baidu/releases) 下载 `v3.2.9` 公开包即可使用（已内置地图 AK、服务端 AK 与 MiMo Key）。
- **密钥到期**：百度超视距巡航（当前道路限速）与红绿灯服务为 15 天试用；到期后道路限速与红绿灯自动隐藏，**测速电子眼、区间测速与巡航路口车道仍由免费 HTTP 巡航继续提供**。如需恢复道路限速与红绿灯，进 **地图页右上角设置 → 数据服务与密钥** 更换自己的服务端 AK（[百度控制台申请图解](docs/BAIDU_AK_GUIDE.md)）。
- **源码编译**：复制 `local.properties.example` 为 `local.properties` 填入密钥，运行 `.\gradlew.bat assembleDebug`（公开包包名 `com.zouhu.speedlimit`，SHA-1 `BB:27:23:23:0A:06:55:5D:F9:51:2F:D4:F2:FE:07:26:CC:9F:D1:5E`）。

---

<sub>Kotlin 2.2 · Jetpack Compose · Baidu Map/Nav SDK 9.0.2 · OkHttp · EncryptedSharedPreferences</sub>

<br>

**写在结尾**

另外还做了一个全高德的版本，同样内置了 key，下载即用：[高德SDK版](https://github.com/zouhhx/Velora-AMap)。

做这个软件的原因是我开车比较快而且经常超速被拍，开着导航确实就有测速拍照提醒但是因为我不喜欢开着导航听它废话，所以想自己做一个只提醒超速的软件出来，在让gpt调研国内三家地图平台的开放平台之后发现百度给的权限能够满足我的需求，我这个想法是切实可行的，所以就开始着手做了。

另外UI花了挺多时间调的，因为我想要的就是极简和流畅的动画，所以整个软件的设计极其克制。