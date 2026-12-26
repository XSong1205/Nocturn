package dev.nocturn.app.data.model

import dev.nocturn.localapi.client.AudioQuality

enum class StreamingNetwork(val label: String, val defaultOrder: List<AudioQuality>) {
    Wifi("Wi-Fi", listOf(AudioQuality.Jymaster, AudioQuality.Hires, AudioQuality.Lossless,
        AudioQuality.Exhigh, AudioQuality.Standard)),
    Mobile("移动数据", listOf(AudioQuality.Exhigh, AudioQuality.Standard)),
}

enum class DecoderPreference(val label: String) {
    System("系统默认"),
    Software("软件优先"),
    Hardware("硬件优先"),
}

enum class MusicMembership(val qualities: List<AudioQuality>) {
    Free(listOf(AudioQuality.Standard, AudioQuality.Exhigh)),
    Vip(Free.qualities + listOf(AudioQuality.Lossless, AudioQuality.Hires, AudioQuality.Jyeffect)),
    Svip(selectableQualities);

    fun filterOrder(order: List<AudioQuality>): List<AudioQuality> =
        order.filter { it in qualities }.ifEmpty { StreamingNetwork.Mobile.defaultOrder }
}

fun AccountProfile?.initialMembership(): MusicMembership =
    if ((this?.vipLevel ?: 0) > 0) MusicMembership.Vip else MusicMembership.Free
