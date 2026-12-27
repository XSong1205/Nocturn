# 歌词界面与性能验证 · 2026-11-02

在 Android 歌词页长按一句歌词可打开[歌词分享面板](LYRICS_SHARE.md)，选句、预览和导出均在本地完成。

手机播放器的歌词按钮用于切换封面和歌词，选中状态表示歌词模式。“译”和“音”悬浮在歌词视口右下角，仅在歌曲提供相应字幕时出现，歌词可滚动到按钮旁。顶部音质标隐藏，歌名与歌手按中轴对齐。

手机竖屏切换歌词时，同一张封面在大图和歌曲信息旁的缩略图之间移动、缩放。两个端点取自实际布局，弹簧使用旧版播放器的阻尼比 0.80 和刚度 380。常规窗口顶部横条距安全区域上沿 8dp，占用 32dp 布局高度，收起按钮的点按区域为 64 × 48dp。

Windows 全屏播放器和侧栏共用平板的 `LyricsView`、歌词转换和插值时钟。`:lyrics-ui` 统一编译带有本地调整的 commonMain，并从同版本的 JVM 源码包提取 jvmMain。JavaFX 在投递到 Swing 之前使用 `System.nanoTime()` 标记采样，跳转时递增当前曲目的序号。拖动预览期间暂停插值。Windows 可用 `:desktop:test --tests "*DesktopLyricsTest"` 检查两种宽度的 Skia 渲染，截图位于 `desktop/build/screenshots/lyrics-*.png`。

Accompanist Lyrics UI 2.0.0-rc.3 使用已有的文字准备与栅格缓存。Nocturn 保持单个 Compose 时钟状态接收 500 ms 播放采样，逐帧只推进高亮时钟；歌曲内容转换、字体样式、跟随参数与时间回调缓存。稳定内容键避免每次采样哈希整首歌词；无障碍正文通过 derivedStateOf 仅在当前行变化时更新。屏幕仍使用采样位置，不接收逐帧进度重组。

全屏歌词将阅读锚点设在视口上部，并给歌曲信息与歌词保留独立的间距。主歌词使用主题的 headlineLarge，紧凑视口使用 headlineMedium。译文和音译在常规视口使用 18 sp、24 sp 行高，在紧凑视口使用 16 sp、21 sp 行高。点按反馈使用主题的小圆角，仅裁剪反馈层。译文和音译共用主歌词的主题文字色，以 68% 不透明度紧贴原文显示，并沿用各自独立的开关。`lyrics-ui` 模块基于 Maven Central 上固定版本的 Accompanist Lyrics UI（Apache-2.0）源码构建，使绘制使用字幕样式的颜色，并同步调整字幕的测量与绘制间距。

时间轴修正：Media3 采样附带 `elapsedRealtimeNanos` 取样时刻、播放速度和位置跳变序号，完整传递到歌词时钟。绘制帧也读取同一单调时钟，补偿采样到 UI 的延迟；普通采样取已显示位置与修正位置的较大值，滞后的校正最多让高亮短暂停留，不会回退到上一个词。明确的拖动预览和 Media3 seek / repeat / item transition 才允许重置位置；不通过大幅倒退阈值猜测真实跳转。播放器无时间戳的离线预览使用接收时刻作为备用锚点。

换行使用 560 ms 流体缓动曲线 `CubicBezierEasing(0.22f, 0.12f, 0.2f, 1f)` 配合高阻尼顺滑弹簧链：stiffness 280、damping 32（首行阻尼比 ≈ 0.96）、coupling 0.28、distanceFalloff 0.10、minResponse 0.50。非零初速度（控制点 y=0.12）让滚动随人声起步即时响应，长尾缓出使到达阅读锚点无硬停；远距离行阻尼略超临界以收敛柔波、减少果冻抖动。当检测到歌词倒退跳转（进度条快退、点选上一句或重播）或拖动进度预览时，旁路逐行弹簧链防止负向 offset 引发行间重叠；弹簧链开关切换保留当前行偏移并在后台平滑衰减到 0，不再瞬时清零跳变。Android 12+ 对非当前行启用按距离递增的缓存图层模糊（`blurDelta` 以 px 传入 `1.35.dp` 等值像素，`motionConfig` 通过软膝曲线平滑封顶到 `maxRowBlurRadius = 4.dp`）；手动浏览时在 200 ms 内平滑退模糊、恢复跟随后 450 ms 渐回，视口外保活距离为 48 dp。Android 10 / 11 不启用行级 RenderEffect 模糊。

## 歌词动画与渐进模糊参数配置（2026-12-27）

配置入口分两层，保持现有接口签名、默认值语义和整体视觉风格兼容：

1. **优先复用 `KaraokeLyricsView` 现有参数**（在 `LyricsView.kt` 中按 APP 推荐值传入）：`scrollAnimationSpec`、`scrollChain`、`useBlurEffect`、`blurDelta`（单位 px/行距离，非 dp）、`topFade`、`bottomFade`、`anchor`、`keepAliveZone`、`itemSpacing`、`autoScrollResumeDelayMillis`。`LyricsLineItem` 自身的 `activeAlpha` / `inactiveAlpha` / `blurRadius` 参数仍然生效。
2. **新增 `LyricsMotionConfig`**（`:lyrics-ui` 公共不可变配置类，默认值即推荐配置 `LyricsMotionConfig.Default`）：
   - 在 `KaraokeLyricsView` 上追加于 `scrollChain` 之后、`lineInteraction` 之前（保留尾随 lambda 兼容），默认 `LyricsMotionConfig.Default`；通过 `LocalLyricsMotionConfig` 下发到行与字幕显隐内部节点。
   - 在内部 `LyricsView` / `LyricsRenderer` 上以末尾可选参数 `motionConfig: LyricsMotionConfig = LyricsMotionConfig.Default` 暴露，所有现有调用点无需修改。

### 现有参数推荐值（APP `LyricsView`）

| 参数 | 单位 | 调优前 | 推荐值 | 影响与调优建议 |
|---|---|---|---|---|
| `scrollAnimationSpec` | `AnimationSpec<Float>` | `tween(580, (0.25,0.1,0.25,1))` | `tween(560, CubicBezierEasing(0.22f, 0.12f, 0.2f, 1f))` | 560 ms 兼顾长句从容与短句不拖拍；`y1=0.12` 起步跟手，`y2=1, x2=0.2` 收尾极软。相邻换行 <450 ms 时建议降到 480–520 ms。 |
| `scrollChain.stiffness` / `damping` | 弹簧系数 | 200 / 28 | 280 / 32 | 首行 ζ≈0.96 近临界，减少尾段回弹；与 coupling 同步调，不建议单独把 stiffness 提到 400 以上。 |
| `scrollChain.coupling` / `distanceFalloff` / `minResponse` | 比例 | 0.15 / 0.15 / 0.75 | 0.28 / 0.10 / 0.50 | 提高邻行耦合让队列连贯跟随；降低 `minResponse` 使远端行不被迫紧贴主滚动，消除远端行挤堆。 |
| `blurDelta`（`KaraokeLyricsView`） | **px**/距离级 | 1.5f（未乘 density） | `LyricBlurDeltaPerLine(1.35.dp).toPx()` | 上游把 `blurDelta` 直接当像素半径并 `roundToInt()`；1.5 px 在 3x+ 屏幕几乎无感却付出模糊层开销。现在按 dp 折算成 px 传入，并配合软膝封顶。 |
| `useBlurEffect` | Boolean | API ≥ 31 | 不变（`lyricsBlurAvailable`） | 关闭时行模糊目标直接为 0，不创建 RenderEffect，也不扩层边界。字幕显隐模糊另由 `motionConfig.revealBlurEnabled` 控制并自动检查 `RenderEffect.isSupported()`。 |
| `topFade` / `bottomFade` | `LyricsFade` | 常规 0.10 / 0.18；紧凑 0.06 / 0.10 | 常规 **0.12 / 0.20**；紧凑 **0.08 / 0.14** | 视口高度比例；内部渐隐遮罩已从线性渐变改为 7 档 smoothstep 曲线，两端零斜率，消除滚动进入淡出区的“突然变淡”接缝。渐变范围直接改这两个 Fraction 即可。 |
| `anchor` | `LyricsAnchor` | 常规 0.13；紧凑 0.20 | 不变 | 阅读锚点保持在视口上部；`topFade` 结束后锚点处 alpha 为 1。 |
| `keepAliveZone` | Dp | 24.dp | 48.dp | 视口外预组合距离，减少行刚进入渐隐带时才组合/建层导致的微卡顿；模糊有上限后增大的离屏开销很小。 |
| `itemSpacing` / `autoScrollResumeDelayMillis` | Dp / ms | 常规 22、紧凑 12 dp / 3500 ms | 不变 | 行距与手动浏览恢复跟随时间属于交互节奏，保持现状。 |

### 新增 `LyricsMotionConfig` 参数（默认值即推荐值）

| 分组 | 参数（默认值） | 含义与影响 |
|---|---|---|
| 行缩放 | `focusedScale = 1f`、`unfocusedScale = 0.98f`；`focusScaleDurationMillis = 480`、`unfocusScaleDurationMillis = 380`；`scaleEasing = CubicBezier(0.2, 0, 0, 1)` | 行高亮缩放幅度与时序。放大时 480 ms 缓入，退焦 380 ms 收拢；设为 0 时长可单独关闭缩放。不再使用上游 600 ms LinearOutSlowIn / 300 ms EaseInOut 的不对称手感。 |
| 行透明度 | `activeAlpha = 1f`、`inactiveAlpha = 0.42f`；`alphaInDurationMillis = 360`、`alphaOutDurationMillis = 340`；`alphaEasing = LinearOutSlowInEasing` | 替代上游 `animateFloatAsState` 默认 `spring(stiffness=1500)`（约 170 ms 就到位，比 300–600 ms 的缩放先完成造成“闪一下”的跳变）。α 与缩放同步过渡且无过冲。 |
| 行内未唱词透明度 | `unlitAlpha = 0.45f` | 聚焦行内尚未扫到的字词的 alpha；非聚焦行**不再**叠加该系数（修复了上游非聚焦未来行 `0.4 × 0.2 = 0.08` 几乎不可见、过去行反而 0.4 更亮的倒挂）。有效层级：非聚焦 0.42、聚焦未唱 0.45、已唱 1.0。换行时下一行获得焦点，行层 alpha 正从 0.42 动画到 1.0，逐字 alpha 与扫光遮罩都按当前行层 alpha 补偿（有效值 `min(layerAlpha, unlitAlpha)`），因此不会在换行瞬间先掉到 `0.42 × 0.45` 暗一帧再亮起；即使时间轴先一帧进入该行扫描、焦点标记下一帧才随重组生效，遮罩补偿也能覆盖这一帧的交接，不会出现单帧暗闪。 |
| 渐进模糊强度/上限 | `maxRowBlurRadius = 4.dp` | 距离模糊封顶半径。公式为软膝 `maxBlur × (1 − e^(−d·blurDelta/maxBlur))`：d=0 为 0，d=1 约 1.15 dp（按 1.35 dp 步长、4 dp 上限估算），d≥5 渐近封顶，不随距离无限加深或溢出 64 桶。 |
| 渐进模糊过渡节奏 | `blurClearDurationMillis = 200`（手动浏览退模糊）、`blurRestoreDurationMillis = 450`（恢复跟随）、`blurEasing = FastOutSlowInEasing` | 合并原先“每行 distance 动画 × 全局 focusBlurFactor（100/300 ms）”的双重动画相乘，改为单目标、单动画器过渡，消除曲线相乘的非均匀顿挫与手动浏览时 100 ms 模糊骤灭。 |
| 字幕/音译/和声显隐 | `revealDurationMillis = 420`、`revealEasing = CubicBezier(0.2, 0, 0, 1)`、`revealInitialScale = 0.92f` | 显隐高度、缩放、透明度、模糊共用同一 `TweenSpec`，和声显隐、译文间距（captionGap，仍保持 5f）与音译对齐形变同步收敛；字幕切换后自动跟随等待时间也随之缩短。 |
| 显隐模糊强度 | `revealMaxBlur = 2.dp`（上游 8.dp）、`revealBlurEnabled = true` | 上游对 16–18 sp 字幕使用 8 dp（3x 屏 24 px）模糊会糊成色块；2 dp 足以柔化入场。`revealBlurEnabled = false` 可全局关闭显隐模糊只留透明度/缩放。 |
| 显隐 alpha/模糊曲线范围 | `revealAlphaEndFraction = 0.78f`、`revealBlurEndFraction = 0.88f` | 用 smoothstep 将 alpha 在进度 0.78 处零斜率并入平台（替代上游 `progress/0.65` 在 0.65 处斜率突断），模糊在进度 0.88 处归零；在 alpha 达到 1.0 时残余模糊已低于 0.5 px 关闭阈值，消除“文字已全不透明却仍发虚”的阶段。`alphaEndFraction` 与 `blurEndFraction` 建议保持 `blurEndFraction >= alphaEndFraction`。 |
| 离屏层边界 | `blurOutsetMultiplier = 2.5f` | 按当前模糊半径动态计算图层 outsets（清晰或模糊 <0.5 px 时为 `LayerOutsets.Zero`），替代上游每行固定 24 dp 四边外扩。行 blur 宽度约为 `W + 5·r`，聚焦清晰行无外扩离屏缓冲。 |

参数校验（`init` fail-fast）：时长均在 `0..10000 ms`，缩放 `0.5..1.5`，透明度 `0..1`，`maxRowBlurRadius` 为 `0..32.dp`，`revealMaxBlur` 为 `0..24.dp`，`revealInitialScale` 为 `0.5..1`，端点比例 `0.05..1`，`blurOutsetMultiplier` 为 `0..6`。所有时长/曲线均通过 Compose 动画器运行，系统“移除动画”或动画缩放为 0 时自动即时收敛。

### 高亮、扫光与模糊性能改动（默认开启，无接口变化）

- **逐字扫光连续性**：`RowRenderState` 的扫光中心由“每音节线性 `left→right` 并在音节边界重起”改为基于音节边界的单调三次 Hermite（PCHIP）插值，相邻节点最小间隔 16 ms（重叠/过密计时自动合并），位置与速度均 C1 连续、永不回退；首音节起始处仍未唱状态、末音节结束处完全点亮。
- **扫光掩膜 alpha**：`RowRenderState.mask(unlitAlpha)` 随 `motionConfig.unlitAlpha` 缓存复用 Brush，不逐帧新建。
- **辉光包络**：替代上游 `(0,0)-(0.7,1)-(1,0)` 非零端点斜率抛物线，改为双 smoothstep 钟形包络（峰值在 0.45，起止与峰值导数均为 0），辉光不再瞬间亮起/硬切熄灭。未使用 `RowPaints.blurEffects` 的每行 64 个 `BlurEffect` 数组已移除，辉光与行/字幕模糊统一走 `LyricsBlurCache`。
- **`RenderEffect` 共享池**：`LyricsBlurCache` 全进程共享一个按 0.25 px 步长量化、惰性创建上限 1025 槽位的数组（绝大多数槽位为 null，实际驻留通常几十个以内）；返回相同实例使 `GraphicsLayer.renderEffect` 相等性检查跳过重设。`0.5 px` 半径以下直接返回 `null`，首启用桶半径即 `0.5 px`，阈值切换无跳变。低于 API 31（`RenderEffect.isSupported() == false`）不启用模糊。
- **字幕显隐交叉淡化**：音译开关导致折行形变时，`UnitBlend` 移动字词采用 `alphaEndFraction = 1f` 的 smoothstep 互补交叉淡化（`A(p) + A(1−p) == 1`）且缩放固定为 1，消除两份字形缩放重影与中途亮度过曝/下陷。
- **边缘羽化（`LyricEdgeFeather`）**：时长/曲线与沉浸收起播控的 `ImmersionEasing` 对齐（隐藏 400 ms、恢复 300 ms，同为 `CubicBezier(0.2, 0, 0, 1)`），不再与 400 ms 的布局位移脱节；峰值模糊半径默认 2.5 dp 并按羽化开放度同步缩放，Shader 内模糊半径乘以 `fade²`（上半段保持可读，模糊集中在接近透明的底沿），`band ≤ 0.5 px` 或关闭时不挂 RenderEffect；API < 33 或不支持硬件加速时退化为同款平滑 alpha 遮罩。
- **调参接入示例**：
  ```kotlin
  // 直接调上游组合接口（App 与外部调用均兼容）
  KaraokeLyricsView(
      listState = listState,
      lyrics = synced,
      currentPosition = { position },
      onLineClicked = onClick,
      onLinePressed = {},
      blurDelta = with(LocalDensity.current) { 1.35.dp.toPx() },
      topFade = LyricsFade.Fraction(0.12f),
      bottomFade = LyricsFade.Fraction(0.20f),
      motionConfig = LyricsMotionConfig(
          maxRowBlurRadius = 3.5.dp,          // 更轻的景深虚化
          inactiveAlpha = 0.45f,              // 非聚焦行更亮一点
          revealMaxBlur = 1.5.dp,             // 字幕显隐更干净
      ),
  )
  ```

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
