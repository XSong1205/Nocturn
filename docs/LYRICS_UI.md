# 歌词界面与性能验证 · 2026-11-02

在 Android 歌词页长按一句歌词可打开[歌词分享面板](LYRICS_SHARE.md)，选句、预览和导出均在本地完成。

手机播放器的歌词按钮用于切换封面和歌词，选中状态表示歌词模式。“译”和“音”悬浮在歌词视口右下角，仅在歌曲提供相应字幕时出现，歌词可滚动到按钮旁。顶部音质标隐藏，歌名与歌手按中轴对齐。

手机竖屏切换歌词时，同一张封面在大图和歌曲信息旁的缩略图之间移动、缩放。两个端点取自实际布局，弹簧使用旧版播放器的阻尼比 0.80 和刚度 380。常规窗口顶部横条距安全区域上沿 8dp，占用 32dp 布局高度，收起按钮的点按区域为 64 × 48dp。

Windows 全屏播放器和侧栏共用平板的 `LyricsView`、歌词转换和插值时钟。`:lyrics-ui` 统一编译带有本地调整的 commonMain，并从同版本的 JVM 源码包提取 jvmMain。JavaFX 在投递到 Swing 之前使用 `System.nanoTime()` 标记采样，跳转时递增当前曲目的序号。拖动预览期间暂停插值。Windows 可用 `:desktop:test --tests "*DesktopLyricsTest"` 检查两种宽度的 Skia 渲染，截图位于 `desktop/build/screenshots/lyrics-*.png`。

Accompanist Lyrics UI 2.0.0-rc.3 使用已有的文字准备与栅格缓存。Nocturn 保持单个 Compose 时钟状态接收 500 ms 播放采样，逐帧只推进高亮时钟；歌曲内容转换、字体样式、跟随参数与时间回调缓存。稳定内容键避免每次采样哈希整首歌词；无障碍正文通过 derivedStateOf 仅在当前行变化时更新。屏幕仍使用采样位置，不接收逐帧进度重组。

全屏歌词将阅读锚点设在视口上部，并给歌曲信息与歌词保留独立的间距。主歌词使用主题的 headlineLarge，紧凑视口使用 headlineMedium。译文和音译在常规视口使用 18 sp、24 sp 行高，在紧凑视口使用 16 sp、21 sp 行高。点按反馈使用主题的小圆角，仅裁剪反馈层。译文和音译共用主歌词的主题文字色，以 68% 不透明度紧贴原文显示，并沿用各自独立的开关。`lyrics-ui` 模块基于 Maven Central 上固定版本的 Accompanist Lyrics UI（Apache-2.0）源码构建，使绘制使用字幕样式的颜色，并同步调整字幕的测量与绘制间距。

时间轴修正：Media3 采样附带 `elapsedRealtimeNanos` 取样时刻、播放速度和位置跳变序号，完整传递到歌词时钟。绘制帧也读取同一单调时钟，补偿采样到 UI 的延迟；普通采样取已显示位置与修正位置的较大值，滞后的校正最多让高亮短暂停留，不会回退到上一个词。明确的拖动预览和 Media3 seek / repeat / item transition 才允许重置位置；不通过大幅倒退阈值猜测真实跳转。播放器无时间戳的离线预览使用接收时刻作为备用锚点。

换行使用 580 ms Apple Music 风格流体缓动曲线 `CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)` 配合高阻尼顺滑弹簧链：stiffness 200、damping 28、coupling 0.15、minResponse 0.75。向前播放时各行保持紧凑连贯的弹性位移；当检测到歌词倒退跳转（进度条快退、点选上一句或重播）时，自动旁路逐行弹簧链以防止负向 offset 引发行间重叠碰撞，确保整体平移对齐阅读锚点。Android 12+ 对非当前行启用按距离递增的缓存图层模糊，blurDelta 1.5；手动浏览时恢复清晰，视口外保活距离为 24 dp。Android 10 / 11 不启用 RenderEffect 模糊。

## 验证

### 0.2.0 歌词沉浸

单栏歌词页在前台静置 4 秒后隐藏字幕切换和播控。字幕使用 280 ms 向下淡出，播控延迟 40 ms 后向下淡出，并在 400 ms 内释放布局空间。点按歌词旁或底部空白恢复控件，左上角缩略封面切回封面模式。歌词点句和滚动由子节点处理，保持沉浸状态。宽屏双栏持续显示播控。

计时跟随播放器可见状态与页面生命周期，控件按住、聚焦、进度预览和队列弹层期间暂停。播放采样与切歌保持当前沉浸状态。超时使用无障碍推荐时长，过渡沿用 Compose 系统动画缩放。字幕按钮采用透明独立背景和较小的 labelLarge 字体，共用容器与辅助播控使用相同的语义色混合，触控范围至少 48 dp。

`LyricsImmersionTest` 覆盖计时、恢复、封面切换、点句与滚动、控件占用、切歌、横屏、平板、隐藏中反转与关闭动画。截图输出为宿主渲染的 `player-lyrics-immersive-dark.png` 和 `player-lyrics-immersive-landscape.png`。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Compose 回归包含 Dock 位置与选中态、译文按钮位于进度条上方右侧、字幕开关在封面 / 歌词切换后保留、顶部无音质标、双语深浅色截图、跨播放采样保持时钟身份、暂停与向后跳转即时校正、换行在过程中逐步移动并最终对齐阅读锚点。原有 YRC / LRC 映射、点击跳转、手动浏览和恢复跟随仍在回归范围内。

布局与模糊调优阶段三个 Gradle 任务全部通过：170 项测试、0 失败；Lint 0 错误、18 项仓库现有警告。该阶段 Debug APK `0.1.8`（versionCode 9）已在连接手机上安装并启动。后续针对逐字闪回的时间轴修正按用户要求不再运行测试、Lint 或设备验证；上述通过记录不涵盖该修正。

截图为 Robolectric 宿主渲染，输出到 `app/build/screenshots/player-lyrics-bilingual-dark.png`、`player-lyrics-bilingual-light.png`。宿主截图用于布局与交互验证，不用于 Android GPU 性能结论。

## 可复现的设备采样入口

Debug APK 提供 `LyricsPerformanceActivity`，独立显示固定双语 YRC 场景，以 500 ms 样本循环播放 100–144 秒区间，不请求网络、不访问账号、不启动音频。该 Activity 仅声明在 `src/debug/AndroidManifest.xml`，不进入 Release APK。

```powershell
adb shell am start -n dev.nocturn.app/.LyricsPerformanceActivity
# 静态截图：添加 --ez paused true；浅色截图：添加 --ez light true。
adb shell dumpsys gfxinfo dev.nocturn.app reset
# 在歌词场景保持前台，采集同一段 20 秒播放。
adb shell dumpsys gfxinfo dev.nocturn.app framestats
```

本次连接的 Redmi / API 37 设备可安装并启动 Debug 场景，但采样期间前台多次切换到首页或通知栏；这些采样已排除，不据此报告性能提升百分比或帧率。原始尝试保存在忽略的 `build/reference/lyrics-tuning-2026-11-02/`。后续对比应独占设备、固定刷新率与温度，并分别确认采样开始 / 结束的前台 Activity；发布性能结论需要重新采集稳定前台的基线与最终版本。
