# 音量平衡（ExoPlayer）

当前的「音量平衡」是**逐曲静态增益**：每首歌开播前根据网易云提供的响度数据算出固定增益，整首歌
保持这个增益不变，不做实时 RMS 跟踪，也不改变歌曲的动态。目标是让不同歌曲的听感音量更一致。

## 数据来源与计算

1. `song/detail`、搜索等歌曲响应里的分音质对象（`hr`/`sq`/`h`/`m`/`l`）带有 `vd` 字段。
   `NeteaseJson.parseSong` 取最高可用音质的 `vd`，按 `loudness = -14 - vd / 10000` LUFS
   换算，并存为 `Song.loudnessGainDb = vd / 10000`（dB），即到 -14 LUFS 目标所需的增益，
   限制在 ±24 dB 内。`TrackLoudness` 集中实现这两个公式。
2. `song/url/v1` 返回的 `peak` 是实际交付码流的线性峰值。`AudioStream.peakLinear` 将它带到
   `PlayableSong.from`；对需要提升的歌曲，静态增益不会超过
   `20 * log10(0.98 / peak)`（且不低于 0 dB），避免把已知峰值推过 0.98 造成削波。
   原本就放得较响、需要衰减的歌曲完整保留负增益。
3. 最终增益写入 `MediaItem` 的 `MediaMetadata.extras`，`PlaybackService` 在
   `onMediaItemTransition` 时读回并调用 `TrackGainAudioProcessor.setTrackGainDb`。
   切歌时每首歌用自己的固定增益；某个来源没有可用 `vd` 时增益为 0 dB（不处理）。

下载文件会把 `loudnessGainDb` 一并持久化到下载索引。旧版本已下载且索引里没有该字段的条目
在重新下载或元数据刷新前按 0 dB 播放。

## 峰值保护

正常情况下 `peak` 已经在选增益时预留了余量。若某个来源没有返回 `peak`，而 `vd` 给出了正增益，
`TrackGainAudioProcessor` 会启用零延迟峰值限制器：峰值包络（120 ms 释放）只限制提升量，
不会把原始满刻度素材压到单位增益以下；负增益不走限制器。增益在 `flush` 或切歌时重置峰值包络。

## 开关与 DSP 扩展

设置持久化键为 `volume-balance-enabled`，默认开启。`PlaybackService` 订阅它并直接更新
`TrackGainAudioProcessor.enabled`：关闭时所有歌曲立即回到单位增益，开启时重新应用当前歌曲的
静态增益，不需要重建 ExoPlayer。

`DspRenderersFactory` 接收一个 `AudioProcessor` 列表并关闭 Float PCM 输出，使自定义处理器链
生效；Media3 默认的静音跳过与倍速处理仍排在其后。以后要加其他 DSP，只需把处理器追加到
`PlaybackService` 传给工厂的列表。

上一版的实时响度均衡器 `VolumeBalanceAudioProcessor` 及其实验测试仍然保留在源码中，方便后续
做 DSP 扩展，但当前播放管线**不会安装它**。

## 验证

- `TrackLoudnessTest`：`vd` 换算、边界、峰值余量封顶、负增益保留。
- `NeteaseJsonSongsTest` / `MediaItemMappingTest`：歌曲与码流元数据解析、增益随队列项传递。
- `TrackGainAudioProcessorTest`：固定增益、静音/关闭透传、衰减、未知峰值时的限制器、切歌切换
  增益、格式切换等。
- `SettingsStoreTest` / `SettingsViewModelTest` / `SettingsScreensTest`：开关持久化与界面。
- 这些都是主机端确定性测试；不同手机、蓝牙耳机与系统音效下的实际听感仍需真机对比。
