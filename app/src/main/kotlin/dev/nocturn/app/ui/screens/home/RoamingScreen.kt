@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.nocturn.app.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.RoamingPreset
import dev.nocturn.app.data.model.Song
import dev.nocturn.app.data.model.label
import dev.nocturn.app.data.model.description
import dev.nocturn.app.data.model.roamingScenePickerOrder
import dev.nocturn.app.ui.adaptive.LocalWindowWidthClass
import dev.nocturn.app.ui.components.BarBackButton
import dev.nocturn.app.ui.components.BarTitle
import dev.nocturn.app.ui.components.CoverArt
import dev.nocturn.app.ui.components.GlassScaffold
import dev.nocturn.app.ui.components.GlassTopBar
import dev.nocturn.app.ui.components.LargeTitle
import dev.nocturn.app.ui.components.SongRow
import dev.nocturn.app.ui.components.SongTitleText
import dev.nocturn.app.ui.components.bottomContentPadding
import dev.nocturn.app.ui.components.scrolledPast
import dev.nocturn.app.ui.state.PlayerUiState
import dev.nocturn.app.ui.state.RoamingUiState
import dev.nocturn.localapi.client.RoamingMode
import dev.nocturn.localapi.client.RoamingScene

/**
 * Private roaming is one continuous session, not a playlist. Mode changes keep the old queue until
 * the replacement has a playable song; this page only presents state and forwards user intents.
 */
@Composable
fun RoamingScreen(
    state: RoamingUiState,
    player: PlayerUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onStart: () -> Unit = {},
    onMode: (RoamingMode) -> Unit = {},
    onScene: (RoamingScene) -> Unit = {},
    onTogglePlayback: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    onContinue: () -> Unit = {},
    onTrashCurrent: () -> Unit = {},
    onQueueClick: (Int) -> Unit = {},
) {
    var scenesOpen by rememberSaveable { mutableStateOf(false) }
    val wide = LocalWindowWidthClass.current.isAtLeastMedium
    val listState = rememberLazyListState()
    val collapsed by listState.scrolledPast(120)
    val currentId = player.song?.id
    val currentIndex = state.songs.indexOfFirst { it.id == currentId }
    val upcoming = if (state.active && currentIndex >= 0) state.songs.drop(currentIndex + 1) else emptyList()
    val current = if (state.active) state.songs.firstOrNull { it.id == currentId } else null

    GlassScaffold(
        modifier = modifier.testTag("roaming-screen"),
        topBar = {
            GlassTopBar(scrolled = !wide && collapsed) {
                BarBackButton(onBack = onBack, testTag = "roaming-back")
                // The wide layout pins its large title above the panes, so only the compact list
                // swaps its large title for the compact bar title once scrolled away.
                BarTitle(text = "私人漫游", visible = !wide && collapsed)
            }
        },
    ) { topPadding ->
        if (wide) {
            Column(Modifier.fillMaxSize().padding(top = topPadding)) {
                LargeTitle("私人漫游")
                Row(
                    Modifier.weight(1f).fillMaxWidth().padding(start = 20.dp, end = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    Column(
                        Modifier.weight(0.9f).verticalScroll(rememberScrollState())
                            .padding(bottom = bottomContentPadding()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        RoamingHero(state, player, current, currentIndex, onStart, onTogglePlayback, onPrevious, onNext, onTrashCurrent)
                        RoamingStatus(state, onStart, onContinue)
                        RoamingChoices(state, onMode, onScene = { scenesOpen = true })
                    }
                    LazyColumn(
                        Modifier.weight(1.1f).fillMaxSize().testTag("roaming-upcoming"),
                        contentPadding = PaddingValues(top = 12.dp, bottom = bottomContentPadding()),
                    ) {
                        roamingUpcoming(upcoming, currentIndex, onQueueClick)
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().testTag("roaming-list"),
                contentPadding = PaddingValues(top = topPadding, bottom = bottomContentPadding()),
            ) {
                item(key = "title") {
                    LargeTitle("私人漫游")
                }
                item(key = "hero") {
                    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        RoamingHero(state, player, current, currentIndex, onStart, onTogglePlayback, onPrevious, onNext, onTrashCurrent)
                        RoamingStatus(state, onStart, onContinue)
                        RoamingChoices(state, onMode, onScene = { scenesOpen = true })
                    }
                }
                roamingUpcoming(upcoming, currentIndex, onQueueClick)
            }
        }
    }

    if (scenesOpen) {
        ModalBottomSheet(onDismissRequest = { scenesOpen = false }) {
            ScenePicker(
                selected = state.preset.scene,
                onPick = {
                    scenesOpen = false
                    onScene(it)
                },
            )
        }
    }
}

@Composable
private fun RoamingHero(
    state: RoamingUiState,
    player: PlayerUiState,
    current: Song?,
    currentIndex: Int,
    onStart: () -> Unit,
    onTogglePlayback: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onTrashCurrent: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverArt(
                    imageUrl = current?.cover,
                    seed = current?.id?.hashCode() ?: 17,
                    shape = MaterialTheme.shapes.largeIncreased,
                    contentDescription = null,
                    placeholderIcon = Icons.Rounded.Explore,
                    modifier = Modifier.size(116.dp),
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = when {
                            state.active -> state.preset.label
                            state.pendingPreset != null -> "正在准备 · ${state.pendingPreset.label}"
                            else -> "私人漫游"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                    )
                    if (current != null) {
                        SongTitleText(
                            title = current.name,
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = colors.onSurface,
                            maxLines = 2,
                        )
                    } else {
                        Text(
                            text = if (state.active) "等待下一首" else "下一首，交给你的口味",
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                            color = colors.onSurface,
                        )
                    }
                    Text(
                        text = current?.artistText ?: "私人漫游会持续准备符合当前选择的歌曲",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (state.active) {
                LinearProgressIndicator(
                    progress = { player.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onPrevious, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一首")
                    }
                    FilledIconButton(
                        onClick = onTogglePlayback,
                        modifier = Modifier.size(56.dp).testTag("roaming-play"),
                    ) {
                        Icon(
                            if (player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (player.playing) "暂停" else "播放",
                        )
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "下一首")
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onTrashCurrent,
                        enabled = state.trashSongId != current?.id && current != null,
                        modifier = Modifier.testTag("roaming-dislike"),
                    ) {
                        if (state.trashSongId == current?.id) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("不喜欢，移出漫游")
                    }
                }
            } else if (state.pendingPreset == null) {
                Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(48.dp).testTag("roaming-start")) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("开始漫游")
                }
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun RoamingStatus(state: RoamingUiState, onStart: () -> Unit, onContinue: () -> Unit) {
    val error = state.error
    if (error != null) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().testTag("roaming-error"),
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(error, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (!state.active) TextButton(onClick = onStart) { Text("重试") }
            }
        }
    }
    if (state.active) {
        when {
            state.loadingMore -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("正在准备下一批歌曲", style = MaterialTheme.typography.bodySmall)
            }
            state.nextError != null -> Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().testTag("roaming-next-error"),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.nextError, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onContinue) { Text("继续漫游") }
                }
            }
        }
    }
}

@Composable
private fun RoamingChoices(
    state: RoamingUiState,
    onMode: (RoamingMode) -> Unit,
    onScene: () -> Unit,
) {
    val shown = state.pendingPreset ?: state.preset
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("想怎么听", style = MaterialTheme.typography.titleMediumEmphasized)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            RoamingMode.entries.forEach { mode ->
                FilterChip(
                    selected = shown.mode == mode,
                    onClick = {
                        if (mode == RoamingMode.Scene) onScene()
                        else onMode(mode)
                    },
                    label = { Text(mode.label) },
                    leadingIcon = if (shown.mode == mode) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else null,
                    enabled = state.pendingPreset == null || shown.mode == mode,
                    modifier = Modifier.height(48.dp).testTag("roaming-mode-${mode.name}"),
                )
            }
        }
        Text(
            shown.mode.description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("roaming-mode-description"),
        )
        if (shown.mode == RoamingMode.Scene) {
            val scene = shown.scene
            OutlinedButton(onClick = onScene, modifier = Modifier.testTag("roaming-scene-picker")) {
                Text(if (scene == null) "选择场景" else "场景：${scene.label}")
            }
        }
        Text(
            "漫游会按顺序连续准备歌曲；切换模式时，当前歌曲会一直播放到新一批准备好。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.roamingUpcoming(
    upcoming: List<Song>,
    currentIndex: Int,
    onQueueClick: (Int) -> Unit,
) {
    if (upcoming.isEmpty()) return
    item(key = "roaming-upcoming-title") {
        Text(
            "接下来",
            style = MaterialTheme.typography.titleMediumEmphasized,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 6.dp),
        )
    }
    upcoming.forEachIndexed { offset, song ->
        item(key = "roaming-song-${song.id}") {
            SongRow(
                song = song,
                onClick = { onQueueClick(currentIndex + 1 + offset) },
                index = offset + 1,
                modifier = Modifier.testTag("roaming-song-${song.id}"),
            )
        }
    }
}

@Composable
private fun ScenePicker(selected: RoamingScene?, onPick: (RoamingScene) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
        Text("选择场景", style = MaterialTheme.typography.titleLargeEmphasized)
        Spacer(Modifier.height(4.dp))
        Text("选一个此刻想听的场景", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).testTag("roaming-scenes"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(roamingScenePickerOrder, key = { it.name }) { scene ->
                FilterChip(
                    selected = selected == scene,
                    onClick = { onPick(scene) },
                    label = { Text(scene.label, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    leadingIcon = if (selected == scene) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                )
            }
        }
    }
}
