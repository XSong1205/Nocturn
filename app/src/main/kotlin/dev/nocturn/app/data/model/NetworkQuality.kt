package dev.nocturn.app.data.model

import dev.nocturn.localapi.client.AudioQuality

enum class StreamingNetwork(val label: String, val defaultOrder: List<AudioQuality>) {
    Wifi("Wi-Fi", listOf(AudioQuality.Jymaster, AudioQuality.Hires, AudioQuality.Lossless,
        AudioQuality.Exhigh, AudioQuality.Higher, AudioQuality.Standard)),
    Mobile("移动数据", listOf(AudioQuality.Exhigh, AudioQuality.Higher, AudioQuality.Standard)),
}

enum class DecoderPreference(val label: String) {
    System("系统默认"),
    Software("软件优先"),
    Hardware("硬件优先"),
}
