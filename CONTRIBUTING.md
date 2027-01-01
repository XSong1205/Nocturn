# 如果您想对项目进行贡献:

> 感谢你对我项目的认可。以下是一些有用的信息，请查阅

## 从源码构建

环境要求：

- JDK 21
- Node.js 18+
- Android SDK：Compile SDK 37，Target SDK 36，Min SDK 24
- NDK `28.2.13676358`，CMake `3.22.1`

在仓库根目录执行：

```powershell
.\build.bat                   # 构建 Debug APK
.\build.bat release           # 构建签名 Release APK
.\build.bat all               # 同时构建 Debug 和 Release
.\build.bat -Install          # 构建 Debug 并安装到已连接设备
.\build.bat release -Open     # 构建 Release 并打开产物目录
.\build.bat bump              # 递增补丁版本和 versionCode，不构建
```

首次构建会自动安装 Node 依赖、生成内置服务资源，并下载校验固定版本的 Node.js 运行时。APK 输出在 `app/build/outputs/apk/`。Release 签名配置见 [AGENTS.md](AGENTS.md#71-android-release-workflow)。

运行 Windows 桌面版：

```powershell
.\gradlew.bat :desktop:run
```

打包为免安装目录：

```powershell
powershell.exe -NoProfile -File .\desktop\package.ps1
```

运行测试：

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :local-api:hostTest :local-api-android:lintDebug
```

## 项目结构

| 目录 | 内容 |
| --- | --- |
| `app/` | Android 客户端 |
| `desktop/` | Windows 桌面客户端 |
| `local-api/` | 与本地服务通信的 Kotlin 客户端库 |
| `local-api-android/` | Android 端内置服务的生命周期管理 |
| `local-api-node/` | 内置的 Node.js 音乐服务 |
| `lyrics-ui/` | 歌词渲染组件 |
| `scripts/` | 运行时下载与构建脚本 |
| `docs/` | 接口、歌词、导航、运行时等设计文档 |

## 相关文档

| 文档 | 内容 |
| --- | --- |
| [`desktop/README.md`](desktop/README.md) | 桌面版相关 |
| [`docs/API_REFERENCE.md`](docs/API_REFERENCE.md) | 服务接口与上游实现对照 |
| [`docs/LYRICS_UI.md`](docs/LYRICS_UI.md) | 歌词渲染与时钟同步 |
| [`docs/LYRICON.md`](docs/LYRICON.md) | Lyricon 词幕同步 |
| [`docs/NAVIGATION.md`](docs/NAVIGATION.md) | 页面导航与转场 |
| [`docs/NODE_RUNTIME.md`](docs/NODE_RUNTIME.md) | 内置 Node.js 运行时说明 |
| [`local-api-node/README.md`](local-api-node/README.md) | 本地服务的构建与接口约定 |
| [`local-api/README.md`](local-api/README.md) | 客户端库用法与数据模型 |