# Android 歌词分享

在正在播放页长按歌词 500 ms，可从这一句向前或向后扩选，也可在右上角切换逐行选择。选满 14 句后，超过上限的操作整次拒绝。点选区内某句仅切换该句，向外延伸时保留已取消的行。清空后下一次选择建立新锚点。空行、纯时间戳和间奏标记不计入数量。重复歌词按原始位置区分，导出顺序始终跟随原曲。

## 行命中与界面

- Accompanist 行内的交互区域同时覆盖原文、换行、译文和音译。渲染器提供源索引，经排序映射还原为歌曲内的原始位置。Android 7–9 的 Legacy 渲染器直接传回列表索引。Desktop 保留自身点击逻辑。
- 固定视口从按下时开始观察位移，按系统 touchSlop 判断，检查历史采样、多指、父级消费和取消。长按成功后消费后续点击，使用项目触感设置，原短按跳转保持不变。TalkBack 提供“分享歌词”长按操作。
- 打开时保留独立歌曲快照，封面须同时匹配歌曲 ID 和封面引用。保留选区、模式、字幕和比例，播放采样与自动切歌不会改变编辑内容。编辑器通过 Compose retain 跨配置变更保留，位图不写入 Bundle。
- 与播放队列共用 GlassModalBottomSheet。Android 12 起，支持并启用跨窗口模糊时，32 dp 模糊随面板位移变化。系统禁用模糊或设备不支持时使用不透明主题容器。手机接近全屏，Medium 居中限宽 600 dp，Expanded 左右双栏。高度不足时歌曲信息移入顶栏。
- 选择行使用主题色、勾选、圆角联动与轻微字形加粗，保持排版度量不变。预览和选择共用面板，返回保留滚动位置。长图可滑动，双指缩放，双击复位。

## 海报与输出

- 封面只读播放器图像或 Coil 离线缓存。112 × 112 的色彩场按色度加权，单独保留亮度，做三轮可分离盒式模糊。局部高光压缩和逐行字幕对比度下限维持可读性。无封面使用现有主题色降级。
- 歌曲信息区沿用海报原背景。从歌词与歌曲信息之间的留白开始，依次混合三档模糊半径的色彩场，到底边时黑色遮罩的不透明度为 40/255（约 16%）。每张封面只计算一次，额外缓存约 147 KiB。预览与导出使用同一坐标映射，歌名、歌手、字标与小封面在背景完成后绘制。海报离屏合成，不依赖系统的窗口模糊开关。
- Android Canvas 和 StaticLayout 以 1080 px 宽度排版。正文 70 px、翻译 41 px、音译 36 px，左右留白 80 px，封面 156 px。预览与导出共享已排好的布局。自适应高度按每句实际高度累计，固定画幅放不下时提示改用自适应。只允许极长歌曲元数据省略。
- 单张位图预算取 40 MiB、最大堆的五分之一和可用堆的一半中的最小值。预览最多 900 × 4096，导出优先 1440 px 宽，再按预算降至 1080、900、720 px。超过安全高度或预算会提示减少选句。预览可取消，导出期间禁用重复操作。渲染、PNG 编码和存储均离开主线程。
- 保存写入 MediaStore 的 Pictures/Nocturn。Android 10 起使用 IS_PENDING，失败回滚。Android 9 及以下仅在保存时请求写入权限。直接分享只生成私有缓存文件，通过 FileProvider、ACTION_SEND、ClipData 和临时读取授权交给系统。JobScheduler 按 24 小时有效期清理，打开面板及再次分享时也检查过期文件。

## 品牌资源

单色新月与音符沿用 ic_launcher_foreground 的矢量路径。字标来自 [Google Sans](https://github.com/google/fonts/tree/main/ofl/googlesans) v14.000，依据 [SIL OFL 1.1](https://github.com/google/fonts/blob/main/ofl/googlesans/OFL.txt) 生成固定的 Nocturn 字形轮廓。字重 600、光学尺寸 18、GRAD 0，启用字偶距并收紧 0.012 em。保留 [SVG](images/ic_nocturn_wordmark.svg) 和 Android 矢量。字标独立于系统字体。

歌词海报的原文、译文、音译、歌名及歌手使用同一套英文排版。仅英文片段（A–Z、a–z、词内撇号与空格）使用 Google Sans，中文、数字及其他文字保留原字体。测量与绘制使用相同的 MetricAffectingSpan。三个静态英文子集位于 app/src/main/res/font，字重为 500、550、700，可离线使用。授权随包保存在 [google_sans_ofl.txt](../app/src/main/assets/licenses/google_sans_ofl.txt)。

子集源自上述 Google Sans v14.000 直立可变字体（Git blob `a5e76cc713206f1cfe9a7fc31cc1b6f035034d81`），使用 fontTools 4.67.0 保留 U+0020、U+0027、U+0041–005A、U+0061–007A 与 U+2019，移除 hinting 后固定 opsz 18、GRAD 0 和对应字重。

## 文件清单

| 目录 | 文件及职责 |
| --- | --- |
| app/ | build.gradle.kts 仅为宿主测试准备 Android 9 SDK，version.properties 记录版本 |
| app/src/main/ | AndroidManifest.xml 声明旧系统权限、Provider 及清理任务 |
| app/src/main/res/ | drawable/ic_nocturn_brand_mark.xml、drawable/ic_nocturn_wordmark.xml、xml/lyrics_share_paths.xml、font/google_sans_english_{500,550,700}.ttf |
| app/src/main/kotlin/dev/nocturn/app/ui/components/ | GlassSheet.kt 透传面板宽度与返回策略 |
| app/src/main/kotlin/dev/nocturn/app/ui/screens/player/ | PlayerScreen.kt、PlayerArtworkState.kt、LyricsView.kt、AndroidLyricsPlatform.kt、LegacyLyricsView.kt、AccompanistLyrics.kt、LyricLinePresses.kt |
| 同上目录的 lyricsshare/ | LyricsSelectionReducer.kt、LyricsShareState.kt、LyricsShareSheet.kt、LyricsShareSelection.kt、LyricsSharePreview.kt |
| 同上目录的 lyricsshare/ | LyricsShareLayout.kt、LyricsShareBackground.kt、LyricsShareBrand.kt、LyricsShareRenderer.kt、LyricsShareExporter.kt、LyricsShareExportControls.kt |
| lyrics-ui/ | build.gradle.kts 为固定版本的歌词源代码提供行交互入口 |
| desktop/src/main/kotlin/dev/nocturn/app/ui/screens/player/ | DesktopLyricsPlatform.kt 适配共享签名 |
| app/src/test/kotlin/dev/nocturn/app/ui/ | LyricsLongPressTest.kt、LyricsSelectionReducerTest.kt、LyricsShareSheetTest.kt、LyricsShareRendererTest.kt、LyricsShareExporterTest.kt |
| docs/ | LYRICS_UI.md、LYRICS_SHARE.md、images/ic_nocturn_wordmark.svg、releases/v0.2.8.md（发布后由 CI 清理） |

## 验证

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :desktop:compileKotlin
```

宿主测试使用固定 PreviewData，输出位于 app/build/screenshots/lyrics-share-*.png。Windows 下 AndroidX FileProvider 的路径判断依赖 Unix 分隔符，宿主测试核对目录配置和 Intent，实际 URI 授权在 Android 模拟器验证。第三方封面不加入离线套件。

## MD3E 自查

| 项目 | 分数 | 检查点 |
| --- | ---: | --- |
| 任务清晰 | 2 | 选句、预览、分享主操作明确 |
| 信息层级 | 2 | 原文、字幕、歌曲信息与署名分层 |
| 组件语义 | 2 | 共用模态面板、勾选行、字幕选择与系统分享 |
| 主题令牌 | 2 | 现有主题、形状与动态配色 |
| 自适应 | 2 | 三档宽度、横屏、短窗口与旋转 |
| 状态反馈 | 2 | 空选、超限、加载、导出、失败重试及画幅恢复 |
| 无障碍 | 2 | 48 dp 操作区、语义长按、选中状态、200% 字号、系统动效和对比度 |
| 表达克制 | 2 | 连选形状联动，海报只保留内容与品牌 |
