# Nocturn

<p align="center">
  <strong>第三方 NCM 客户端，使用 Material 3 Expressive 设计</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-API%2024%2B-3DDC84?style=flat&logo=android&logoColor=white" alt="Android API 24+" />
  <img src="https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?style=flat&logo=kotlin&logoColor=white" alt="Kotlin 2.4.21" />
  <img src="https://img.shields.io/badge/UI-Material%203%20Expressive-4285F4?style=flat&logo=jetpackcompose&logoColor=white" alt="Material 3 Expressive" />
  <img src="https://img.shields.io/badge/Playback-Media3-FF6F00?style=flat" alt="Media3" />
  <img src="https://img.shields.io/badge/Service-LocalAPI-00A86B?style=flat" alt="LocalAPI" />
</p>

Nocturn 将 Android 客户端、Kotlin Multiplatform API 客户端和 Node.js 本地服务打包进同一个应用。启动后，应用进程内的 LocalAPI 在 `127.0.0.1` 提供服务，界面、播放、账号与数据访问由一套完整的本地架构协同完成。

**Windows 桌面预览版**可在仓库根目录运行 `.\gradlew.bat :desktop:run`。支持扫码、验证码和密码登录，可加密记住登录、恢复队列和播放进度。桌面版与安卓端共用首页卡片、歌单、搜索和歌词组件，另有单行播放栏、文件拖放、右键菜单和键盘快捷键。详见 [Windows 使用和打包说明](desktop/README.md)。以下功能介绍和截图以 Android 端为准。

> **Android 兼容性**：最低安装版本为 Android 7.0（API 24）。Android 7.0～9 使用基础 Compose 歌词视图，支持 YRC 逐字高亮和 LRC 逐行高亮。Android 10 起使用 Accompanist Lyrics UI。

## 界面

<table>
  <tr>
    <td width="33%" align="center" valign="top">
      <img src="docs/images/readme/home.jpg" width="100%" alt="Nocturn 发现页，包含每日推荐、歌曲推荐和迷你播放器" />
      <br /><sub>发现</sub>
    </td>
    <td width="33%" align="center" valign="top">
      <img src="docs/images/readme/player.jpg" width="100%" alt="Nocturn 正在播放页，展示专辑封面和播放控制" />
      <br /><sub>正在播放</sub>
    </td>
    <td width="33%" align="center" valign="top">
      <img src="docs/images/readme/lyrics.jpg" width="100%" alt="Nocturn 流体歌词页，展示逐字歌词和翻译" />
      <br /><sub>流体歌词</sub>
    </td>
  </tr>
</table>

<p align="center">
  <img src="docs/images/readme/adaptive.png" width="100%" alt="Nocturn 平板宽屏播放器，左侧显示封面与播放控制，右侧显示歌词" />
  <br /><sub>平板宽屏布局</sub>
</p>

## 核心体验

- **完整音乐浏览**：发现、搜索、每日推荐、歌单、排行榜、专辑、歌手、喜欢的音乐与最近播放。歌单类曲目列表只在行尾保留一个「更多」入口，不再显示时长与行内收藏；占位封面统一使用页面背景色与低对比度图标。
- 登录后，首页「根据你喜欢的内容推荐」优先展示私人 FM 的歌曲，再按网易云的风格推荐补充。游客可以浏览公开的「歌曲推荐」。
- **歌单按钮组**：播放全部、心动模式与收藏收纳在同一个 Material 3 Expressive `ButtonGroup` 中；心动模式使用专属的星芒爱心图标。
- **歌曲「更多」菜单**：主页歌曲、歌单 / 专辑 / 歌手 / 搜索 / 喜欢与最近播放列表、播放队列都可在行内打开更多菜单，支持收藏、添加到歌单、离线下载、查看歌曲信息，以及跳转歌手与专辑。
- **播放器「更多」**：按当前会员权益显示可用音质，可随时恢复跟随网络设置。音质、倍速和定时暂停选好后自动返回。「媒体共享中心」调用 Android 系统媒体输出面板，设备列表由系统提供，无法打开时可转到蓝牙设置。
- **沉浸式播放**：Media3 后台播放、系统媒体控制、播放队列、多档音质，以及随封面变化的播放器视觉。
- **离线下载**：下载后的歌曲以本地文件优先播放，可在「我的 → 我的下载」管理、批量播放或删除，断网也能听。
- **流体歌词**：YRC 逐字高亮、LRC 逐行回退、翻译与罗马音、点句跳转、手动浏览恢复跟随和 Lyricon 词幕同步。
- **账号与音乐库**：二维码、验证码和手机号登录，会话由 Android Keystore 加密保存。
- **自适应 Material 3 Expressive**：手机底部导航、平板导航轨、宽屏多栏布局、动态取色、预测性返回和硬件加速模糊。
- **动态取色引擎**：在「个性化 → 取色引擎」选择 Material 3（2021）或 M3 Expressive（2025）。壁纸与自定义种子色都使用对应的 Material Color Utilities 调色规则，两套引擎分别保存取色风格，默认使用标准（Tonal Spot）。
- **自包含 LocalAPI**：应用内置 Node.js Mobile 运行时，通过类型化 Kotlin API 调用本地服务，无需单独部署后端。

## 架构

```text
Android 客户端 (:app)
Compose · Material 3 Expressive · Navigation 3 · Media3
                         │
                         │ 类型化调用
                         ▼
Kotlin Multiplatform 客户端 (:local-api)
Ktor · 数据归一化 · 分页 · YRC/LRC 解析
                         │
                         │ Bearer Token / HTTP 127.0.0.1
                         ▼
Android 运行时管理 (:local-api-android)
生命周期 · 健康检查 · JNI Bridge
                         │
                         ▼
Node.js LocalAPI (local-api-node/)
端点白名单 · Provider 适配 · 资源打包
                         │
                         │ HTTPS
                         ▼
                  网易云音乐服务
```

| 目录 | 职责 |
| --- | --- |
| `app/` | Android 客户端、导航、播放、歌词、账号与自适应 UI。 |
| `desktop/` | Windows x64 客户端、JavaFX 播放、LocalAPI 子进程管理和免安装打包。 |
| `local-api/` | KMP 类型化客户端、数据模型、操作封装与歌词解析。 |
| `local-api-android/` | 内嵌 Node 运行时的 Android 生命周期、JNI、鉴权与健康检查。 |
| `local-api-node/` | 独立 npm 工程，负责白名单端点、Provider 适配和 Android 资源 bundle。 |
| `scripts/` | Node.js Mobile 运行时下载、校验与构建辅助脚本。 |
| `docs/` | API、导航、歌词、词幕和运行时设计文档。 |

## 构建

环境要求：

- JDK 21
- Node.js 18+
- Compile SDK 37，Target SDK 36，Min SDK 24
- NDK `28.2.13676358`
- CMake `3.22.1`

在仓库根目录运行：

```powershell
.\build.bat                   # 构建 Debug APK
.\build.bat release           # 构建签名 Release APK
.\build.bat all               # 构建 Debug 和 Release APK
.\build.bat -Install          # 构建 Debug 并安装到已连接的设备
.\build.bat release -Open     # 构建 Release 并打开产物目录
.\build.bat bump              # 递增补丁版本和 versionCode，不构建 APK
```

常规构建沿用当前版本号。连接多个设备时，可用 `-Install -Device <序列号>` 指定设备。Release 签名配置见 [Android Release Workflow](AGENTS.md#71-android-release-workflow)。

首次构建会自动安装 Node 依赖、生成 LocalAPI bundle，并下载与校验固定版本的 Node.js Mobile 运行时。构建完成后会列出本次 APK 的路径，产物位于 `app/build/outputs/apk/` 下对应的构建类型目录。

运行应用测试与 Lint：

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
```

验证 LocalAPI：

```powershell
.\gradlew.bat :local-api:hostTest :local-api-android:lintDebug

cd local-api-node
npm.cmd ci
npm.cmd test
```

嵌入式运行时面向 4 KB 内存页设备，产物覆盖 `arm64-v8a`、`armeabi-v7a` 和 `x86_64`。

## LocalAPI

Android 端通过挂起函数创建进程级本地服务客户端：

```kotlin
import dev.nocturn.localapi.client.*

val api = createLocalApi(applicationContext)

try {
    val page = api.searchSongPage("夜曲")
    val lyrics = api.songLyrics(page.songs.first().id)
} finally {
    api.close()
}
```

LocalAPI 使用临时 Bearer Token 保护环回请求；账号会话由应用层显式传递并存储在 Android Keystore 中。完整操作、分页模型和歌词类型见 [`local-api/README.md`](local-api/README.md)。

## 工程文档

| 文档 | 内容 |
| --- | --- |
| [`docs/API_REFERENCE.md`](docs/API_REFERENCE.md) | LocalAPI 合约、参数与上游实现对照。 |
| [`docs/DOCS_REFRESH_2026-11-01.md`](docs/DOCS_REFRESH_2026-11-01.md) | 上游文档刷新与接口差异审计。 |
| [`docs/LYRICS_UI.md`](docs/LYRICS_UI.md) | 歌词时钟、滚动、渲染与性能验证。 |
| [`docs/LYRICON.md`](docs/LYRICON.md) | Lyricon Provider 同步模型与验证方式。 |
| [`docs/NAVIGATION.md`](docs/NAVIGATION.md) | Navigation 3、页面栈与预测性返回。 |
| [`docs/NODE_RUNTIME.md`](docs/NODE_RUNTIME.md) | Node.js Mobile、JNI、生命周期与设备验证。 |
| [`local-api-node/README.md`](local-api-node/README.md) | Node 服务构建、启动协议与 HTTP 合约。 |
