# Nocturn 桌面预览版 · Windows x64

## 使用免安装版

播放器优先在 `%LOCALAPPDATA%\Nocturn` 存放音乐库和缓存。如果该目录无法写入，会使用应用文件夹同级的 `Nocturn-data`。在线音频会先缓存到临时文件再播放，单曲上限为 128 MiB。切换歌曲时会尝试清理，仍被 Windows 占用的文件在程序退出后再次清理。

本地音乐服务优先使用 `%LOCALAPPDATA%\Nocturn\local-api`。若随包的 Node 无法写入该目录，会使用与应用文件夹同级的 `Nocturn-data\local-api`。请将应用解压到自己的可写目录，分享程序时不要附带该数据目录。

在生成的 `desktop\build\windows-x64\Nocturn` 中打开 `Nocturn.exe`。复制应用时请保留整个目录，包含 `app` 和 `runtime`。应用已带 Java 和 Node.js 运行时，无需另行安装。此脚本生成的本地构建未进行 Windows 代码签名。

打开应用后可以在「首页」播放推荐歌曲，也可以输入歌名或歌手后按回车搜索。选择一首歌曲会将当前列表作为播放队列。播放至最后一首后自动停止。右下角的歌词按钮可以展开或收起歌词，点击歌词可跳转。窄窗下歌词占用内容区，底部播放控件仍然可用。

全屏播放器和歌词面板共用平板的 Accompanist Lyrics UI。逐字歌词按音节扫光，普通 LRC 按行高亮。鼠标滚轮可浏览歌词，停止滚动 3.5 秒后恢复跟随，也可以点击「回到当前歌词」。

「打开音乐」支持多选 MP3、WAV、M4A。实际解码取决于文件编码和 Windows 媒体支持。与歌曲同目录同名的 UTF-8 `.lrc` 文件会自动载入。本地音乐可在断网或音乐服务不可用时播放。

在「我的音乐」扫码登录后，应用用当前 Windows 用户的 DPAPI 加密保存登录状态。下次启动会联网验证，网络故障时保留记录。退出登录会删除本地登录记录。请勿分享数据目录。

首页的「歌曲推荐」最多展示 24 首歌。登录后，这一栏会根据你喜欢的内容推荐歌曲，与「每日推荐」分开。搜索首批最多展示 30 首歌，在线歌曲可播放范围和试听时长由音乐服务决定。

点击播放模式按钮或当前歌曲的更多菜单，选择「倍速与定时停止」。可选择 0.5× 至 2.0× 播放速度、15/30/60/90 分钟定时或播完本首停止。侧栏与全屏共用译文和音译开关。队列面板支持定位当前歌曲。

| 快捷键 | 操作 |
| --- | --- |
| Ctrl + F、Ctrl + O | 搜索、打开音乐 |
| Ctrl + 1 至 4 | 发现、搜索、本地音乐、队列 |
| F5 或 Ctrl + R | 刷新推荐或搜索结果 |
| 空格、Ctrl + M | 暂停或继续、静音或恢复 |
| ← / → | 快退或快进 5 秒，按住 Shift 改为 30 秒 |
| Ctrl + ← / → | 上一首或下一首 |
| Esc | 退出输入或关闭歌词 |

## 从源码运行

在 Windows x64 上准备 JDK 21、x64 Node.js 18+ 和 npm。沿用仓库的 Gradle 与 Android SDK 配置。首次构建需要联网下载依赖。以下命令均在仓库根目录执行。

```powershell
.\gradlew.bat :desktop:run
```

若本机 JDK 与根目录 `gradle.properties` 中的路径不同，可将 `JAVA_HOME` 指向已安装的 JDK 21 并运行以下命令。

```powershell
.\gradlew.bat "-Dorg.gradle.java.home=$env:JAVA_HOME" :desktop:run
```

## 构建免安装目录

```powershell
powershell.exe -NoProfile -File .\desktop\package.ps1
```

脚本使用 JDK 21 的 `jpackage`，将应用和运行时写入 `desktop\build\windows-x64\Nocturn`。请先关闭正在使用该目录的应用。再次打包时，旧目录会加上时间戳保留。清理 Gradle 构建目录前请先复制需要保留的版本。脚本会尝试附带当前 Node.js 版本的许可文件，如出现许可下载警告，分发前需补齐该文件。

## 架构和验证

桌面模块使用 Compose Desktop 和 JavaFX Media，复用 Android 工程的平台无关主题、歌曲行尺寸，以及 `:local-api` 的 JVM 目标。启动时使用现有 `:local-api-android:buildNodeAssets` 任务的服务资源。桌面端独立启动 Node 子进程，服务仅监听 `127.0.0.1` 的随机端口，API 请求使用每次启动新生成的令牌。服务数据位于 `%LOCALAPPDATA%\Nocturn\local-api`。关闭窗口会释放播放器、客户端和服务进程。

```powershell
.\gradlew.bat :desktop:test :local-api:hostTest
.\gradlew.bat :desktop:audioSmoke
```

本地测试使用固定曲目、临时文件和真实本地服务，不依赖在线曲库。不同窗口宽度的离屏渲染保存在 `desktop\build\screenshots`。音频检查要求有可用的 Windows 音频输出设备，使用自动生成的静音 WAV 验证播放、暂停、定位、续播和结束。
