# Nocturn 桌面预览版 · Windows x64

## 使用免安装版

播放器优先在 `%LOCALAPPDATA%\Nocturn` 存放音乐库和缓存。如果该目录无法写入，会使用应用文件夹同级的 `Nocturn-data`。在线音频会先缓存到临时文件再播放，单曲上限为 128 MiB。切换歌曲时会尝试清理，仍被 Windows 占用的文件在程序退出后再次清理。

本地音乐服务优先使用 `%LOCALAPPDATA%\Nocturn\local-api`。若随包的 Node 无法写入该目录，会使用与应用文件夹同级的 `Nocturn-data\local-api`。请将应用解压到自己的可写目录，分享程序时不要附带该数据目录。

在生成的 `desktop\build\windows-x64\Nocturn` 中打开 `Nocturn.exe`。复制应用时请保留整个目录，包含 `app` 和 `runtime`。应用已带 Java 和 Node.js 运行时，无需另行安装。此脚本生成的本地构建未进行 Windows 代码签名。

## 听歌与操作

- 底栏将封面和歌曲信息、上一首、播放或暂停、下一首、进度、播放模式、音量、歌词和队列排成一行。缩小窗口时，点扬声器打开音量滑杆。空间不足时只显示封面，悬停可查看完整曲目信息。
- 点封面或歌名展开播放页。点左下方胶囊里的扬声器，音量调节会从胶囊正下方弹出。点击空白处或按 Esc 关闭。播放模式菜单里可以切换顺序、列表循环、单曲循环和随机播放，另有 0.5× 至 2.0× 倍速、定时停止和播完本首停止。
- 底栏的歌词按钮可展开右侧歌词面板。窄窗中歌词会占用内容区，播放栏仍可用。播放页和面板都复用安卓平板的 Accompanist Lyrics UI。鼠标滚轮浏览歌词，点击歌词可定位，停止滚动 3.5 秒后恢复跟随。可在设置里开关译文、音译及 QQ 音乐逐字歌词补充。
- 默认记住播放队列、进度、播放偏好、外观和窗口状态。重新打开时保持暂停，点播放后才获取音频。取消「设置 → 记住播放队列和进度」会移除保存的队列。
- 「打开音乐」或把文件拖入窗口即可导入本机 MP3、WAV、M4A。同名 UTF-8 `.lrc` 会自动载入。解码能力取决于文件编码和 Windows 媒体支持。本地音乐可离线播放。

## 账号与曲库

在「我的」中选择扫码、短信验证码或手机号和密码登录。默认勾选「在这台电脑上记住登录」，用当前 Windows 账户的 DPAPI 加密保存会话。密码和验证码不会写入音乐库。取消勾选后登录只在本次运行期间有效。应用重启后验证保存的会话，网络故障时保留记录并提供重试。退出登录会清除登录记录和队列中的在线歌曲，本机喜欢、最近播放和本地文件会保留。

首页有每日推荐、时光雷达、私人漫游、歌曲推荐、歌单推荐和官方榜单。私人漫游展示推荐曲目。搜索支持单曲、歌单、专辑和歌手，各分类分别记住加载结果与滚动位置。点击「播放全部」可先从歌单已加载的歌曲开始，再按原顺序补齐后续曲目。列表内搜索筛选当前已加载的内容。实际可播放范围、音质和试听时长取决于音乐服务和账号权限。

在「我喜欢的音乐」或「最近播放」中切换云端和本机。右键歌曲或点「更多」可管理喜欢、添加到歌单、安排下一首或查看歌手和专辑。设置中可选深浅主题、固定配色和自定义颜色。

| 快捷键 | 操作 |
| --- | --- |
| Ctrl + F、Ctrl + L | 全局搜索、列表内搜索 |
| Ctrl + Tab、Ctrl + Shift + Tab | 切换搜索分类 |
| Ctrl + O、Ctrl + 逗号 | 打开音乐、设置 |
| Ctrl + 1 至 4 | 首页、搜索、我的、播放队列 |
| F5 或 Ctrl + R | 刷新当前在线内容 |
| 空格、Ctrl + M | 暂停或继续、静音或恢复 |
| ← / → | 快退或快进 5 秒，按住 Shift 改为 30 秒 |
| Ctrl + ← / → | 上一首或下一首 |
| Esc、Alt + ← | 退出输入、收起弹层或返回 |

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

脚本从 `app/version.properties` 读取版本，使用 JDK 21 的 `jpackage`，将应用和运行时写入 `desktop\build\windows-x64\Nocturn`。请先关闭正在使用该目录的应用。再次打包时，旧目录会加上时间戳保留。清理 Gradle 构建目录前请先复制需要保留的版本。脚本会尝试附带当前 Node.js 版本的许可文件，如出现许可下载警告，分发前需补齐该文件。

## 架构和验证

桌面模块使用 Compose Desktop 和 JavaFX Media，复用 Android 工程中的 `SharedMusicRepository`、登录控制器、主题与图标、首页卡片、歌曲行、歌单详情、账号组件、搜索分类、播放控件和歌词，以及 `:local-api` 的 JVM 目标。Windows 端负责窗口、键盘与鼠标、DPAPI、文件库和播放引擎。启动时使用现有 `:local-api-android:buildNodeAssets` 任务的服务资源。桌面端独立启动 Node 子进程，服务仅监听 `127.0.0.1` 的随机端口，API 请求使用每次启动新生成的令牌。服务数据位于 `%LOCALAPPDATA%\Nocturn\local-api`。关闭窗口会释放播放器、客户端和服务进程。

```powershell
.\gradlew.bat :desktop:test :local-api:hostTest
.\gradlew.bat :desktop:audioSmoke
```

本地测试通过模拟账号响应和实际 DPAPI 核对三种登录、会话恢复和退出。固定曲目用于验证分页、队列、重启和鼠标交互，另有真实本地服务生命周期测试，均不依赖在线曲库。不同窗口宽度的离屏渲染保存在 `desktop\build\screenshots`。音频检查要求有可用的 Windows 音频输出设备，使用自动生成的静音 WAV 验证播放、暂停、定位、续播和结束。
