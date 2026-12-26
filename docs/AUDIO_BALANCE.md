# 音量平衡（ExoPlayer）

`PlaybackService` 的 ExoPlayer 音频管线通过 `VolumeBalanceRenderersFactory` 安装
`VolumeBalanceAudioProcessor`。处理发生在解码后的 PCM 阶段，因此对在线流、下载文件和
第三方匹配音源同样有效，也不依赖歌曲元数据。

## 处理流程

1. 以 10 ms 为一个分析块计算所有声道合起来的 RMS，静音或低于 -55 dBFS 的段落不参与增益决策。
2. 以 -12 dBFS RMS 为目标，得到每块期望增益，并限制在 -12 dB 到 +12 dB 之间。
   - 需要压小时使用 30 ms 的快速 attack；
   - 需要提升时使用 350 ms 的慢速 release，避免呼吸感与抽吸感。
3. 峰值限制器在施加增益前先更新峰值包络（120 ms 释放）。增益最多把峰值推到 0.98（约 -0.2 dBFS），
   并且不会把原始峰值压到单位增益以下，所以原始满刻度素材不会被二次衰减或削波。
4. 每个新的曲目或 seek 都会在 `flush` 时把增益重置为单位增益。

这是实时 RMS 响度均衡，不是经过认证的 EBU R128 / ITU-R BS.1770 积分响度测量，也不改写原始文件。
由于提升幅度受到峰值余量限制，高动态、峰值接近满刻度的安静素材不会像压缩器那样被强行拉平。

## 开关

设置持久化键为 `volume-balance-enabled`，默认开启。`PlaybackService` 订阅该偏好变化并直接更新处理器的
`enabled` 标志：关闭时在约 50 ms 内平滑回到单位增益，开启时重新进入上述均衡过程。处理器的输出格式与输入
一致，始终处于激活状态，因此切换开关不需要重建 ExoPlayer 的 AudioSink。

为让自定义处理器链参与处理，Float PCM 输出在该 RenderersFactory 中关闭；Media3 的默认处理器链仍会在
音量平衡之后追加静音跳过与倍速处理。

## 验证

`VolumeBalanceAudioProcessorTest` 使用内存中合成的 PCM 覆盖：关闭时逐位透传、偏小与偏大的稳态信号收敛到
目标、瞬态峰值限制、安静段落后突然出现满刻度的防溢出、关闭时的淡出、`flush` 重置、格式切换等到
`flush` 后才生效，以及 Float PCM 路径。
Android 主机单元测试不需要真实音频输出设备；真机听感与不同输出设备上的增益仍需设备验证。
