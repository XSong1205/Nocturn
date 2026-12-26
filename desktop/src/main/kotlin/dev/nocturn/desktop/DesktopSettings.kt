@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package dev.nocturn.desktop

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.nocturn.app.data.model.ColorEngine
import dev.nocturn.app.data.model.ColorSchemeKey
import dev.nocturn.app.data.model.displayName
import dev.nocturn.app.ui.screens.settings.ColorPaletteSwatch
import dev.nocturn.app.ui.screens.settings.ColorSwatchBadge
import dev.nocturn.app.ui.screens.settings.CustomColorAddButton
import dev.nocturn.app.ui.screens.settings.CustomSeedColorDialog
import dev.nocturn.app.ui.theme.resolvePalettePreview
import dev.nocturn.localapi.client.AudioQuality
import java.util.Properties

private val desktopVersion by lazy {
    Properties().apply {
        DesktopState::class.java.getResourceAsStream("/nocturn-version.properties")?.use(::load)
    }.getProperty("versionName", "")
}

@Composable
internal fun DesktopSettings(ui: DesktopState) {
    Dialog(
        onDismissRequest = { ui.settings = false },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        DesktopSettingsContent(ui, Modifier.padding(16.dp).widthIn(max = 836.dp).heightIn(max = 700.dp))
    }
}

@Composable
internal fun DesktopSettingsContent(ui: DesktopState, modifier: Modifier = Modifier) {
    val data = ui.library.data
    val player = ui.player
    val scroll = rememberScrollState()
    var playbackOptions by remember { mutableStateOf(false) }
    Surface(modifier, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("设置", style = MaterialTheme.typography.headlineSmallEmphasized, modifier = Modifier.weight(1f))
                ActionIcon(Icons.Rounded.Keyboard, "键盘快捷键") { ui.settings = false; ui.help = true }
                ActionIcon(Icons.Rounded.Close, "关闭设置") { ui.settings = false }
            }
            BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                val wide = maxWidth >= 704.dp * LocalDensity.current.fontScale
                @Composable
                fun sections(modifier: Modifier) {
                    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SettingsGroup("外观", Icons.Rounded.Palette) {
                            SettingToggle("深色模式", data.dark) { ui.library.save(ui.library.data.copy(dark = it)) }
                            DesktopPalette(ui.library)
                        }
                        SettingsGroup("启动", Icons.Rounded.History) {
                            SettingToggle("记住播放队列和进度", data.rememberQueue, ui::saveQueue)
                            Note("下次打开时停在上次的位置，按播放继续。")
                        }
                    }
                    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SettingsGroup("播放", Icons.Rounded.Headphones) {
                            Text("在线音质", style = MaterialTheme.typography.titleSmall)
                            val choices = listOf(AudioQuality.Standard, AudioQuality.Exhigh)
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                choices.forEachIndexed { index, quality ->
                                    SegmentedButton(
                                        selected = player.quality == quality,
                                        onClick = { player.quality = quality },
                                        shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) { Text(quality.displayName()) }
                                }
                            }
                            Note("下一首生效，实际音质取决于音源和账号权限。")
                            TextButton({ playbackOptions = true }) {
                                Icon(Icons.Rounded.Speed, null)
                                Spacer(Modifier.width(8.dp))
                                Text("倍速与定时停止")
                            }
                        }
                        SettingsGroup("歌词", Icons.Rounded.Lyrics) {
                            SettingToggle("显示译文", player.showTranslation) { player.showTranslation = it }
                            SettingToggle("显示音译", player.showRomanization) { player.showRomanization = it }
                            SettingToggle("补充逐字歌词", data.qqLyrics) { ui.library.save(ui.library.data.copy(qqLyrics = it)) }
                            Note("缺少逐字歌词时，用歌名和歌手在 QQ 音乐中匹配。")
                        }
                    }
                }
                Column(
                    Modifier.fillMaxWidth().verticalScroll(scroll).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (wide) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { sections(Modifier.weight(1f)) }
                    } else sections(Modifier.fillMaxWidth())
                    Note("Nocturn  $desktopVersion  ·  Windows x64")
                }
                VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            }
        }
    }
    if (playbackOptions) PlaybackOptions(player) { playbackOptions = false }
}

@Composable
private fun DesktopPalette(library: LibraryStore) {
    val data = library.data
    var editing by remember { mutableStateOf(false) }
    val engine = ColorEngine.Default
    Text("配色 · " + data.palette.displayName(), style = MaterialTheme.typography.titleSmall)
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        desktopPalettes.forEach { key ->
            if (key == ColorSchemeKey.Custom && key != data.palette) {
                CustomColorAddButton(onClick = { editing = true })
            } else {
                val preview = remember(key, data.dark, data.customSeed, data.variant) {
                    resolvePalettePreview(key, data.customSeed, data.dark, engine, data.variant, null)
                }
                ColorPaletteSwatch(
                    preview = preview, isSelected = key == data.palette,
                    badge = when (key) {
                        ColorSchemeKey.M3eOfficial -> ColorSwatchBadge.M3E
                        ColorSchemeKey.M3Baseline -> ColorSwatchBadge.M3
                        ColorSchemeKey.Custom -> ColorSwatchBadge.Eyedropper
                        else -> ColorSwatchBadge.None
                    },
                    contentDescription = key.displayName(),
                    onClick = {
                        if (key == ColorSchemeKey.Custom) editing = true
                        else library.save(library.data.copy(palette = key))
                    },
                )
            }
        }
    }
    if (data.palette == ColorSchemeKey.Custom) {
        TextButton({ editing = true }) { Text("编辑自定义颜色") }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (variant in engine.variants) {
                FilterChip(
                    selected = data.variant == variant,
                    onClick = { library.save(library.data.copy(variant = variant)) },
                    label = { Text(variant.label) },
                    leadingIcon = if (data.variant == variant) { { Icon(Icons.Rounded.Check, null) } } else null,
                )
            }
        }
    }
    if (editing) CustomSeedColorDialog(
        initialColor = Color(data.customSeed), engine = engine, variant = data.variant, onDismiss = { editing = false },
        onConfirm = { color ->
            library.save(library.data.copy(palette = ColorSchemeKey.Custom, customSeed = color.toArgb().toLong() and 0xffffffffL))
            editing = false
        },
    )
}

@Composable
private fun SettingsGroup(name: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(
                Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Text(name, style = MaterialTheme.typography.titleMediumEmphasized)
            }
            content()
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SettingToggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(value, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(value, null)
    }
}
