package dev.nocturn.app.ui.screens.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nocturn.app.data.model.StreamingNetwork
import dev.nocturn.app.data.model.displayName
import dev.nocturn.app.data.model.MusicMembership
import dev.nocturn.localapi.client.AudioQuality

@Composable
internal fun QualityOrderDialog(
    network: StreamingNetwork,
    saved: List<AudioQuality>,
    membership: MusicMembership,
    onDismiss: () -> Unit,
    onSave: (List<AudioQuality>) -> Unit,
) {
    var draft by rememberSaveable(network, membership) { mutableStateOf<List<String>>(saved.map { it.name }) }
    val enabled = membership.filterOrder(draft.mapNotNull { name -> AudioQuality.entries.find { it.name == name } })
    fun change(order: List<AudioQuality>) { draft = order.map { it.name } }
    fun move(index: Int, offset: Int) {
        val next = enabled.toMutableList()
        next.add(index + offset, next.removeAt(index))
        change(next)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(network.label + " 音质顺序") },
        text = {
            Column {
                Text("按顺序尝试。勾选要使用的音质，用箭头调整顺序。", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                        .testTag("quality-order-list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (enabled + membership.qualities.filterNot { it in enabled }).forEach { quality ->
                        val index = enabled.indexOf(quality)
                        val label = quality.displayName()
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = index >= 0,
                                    enabled = index < 0 || enabled.size > 1,
                                    onCheckedChange = { change(if (it) enabled + quality else enabled - quality) },
                                    modifier = Modifier.semantics { contentDescription = "启用" + label },
                                )
                                Text(
                                    text = if (index < 0) label else "${index + 1}. $label",
                                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (index >= 0) {
                                    IconButton(onClick = { move(index, -1) }, enabled = index > 0) {
                                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "上移" + label)
                                    }
                                    IconButton(onClick = { move(index, 1) }, enabled = index < enabled.lastIndex) {
                                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "下移" + label)
                                    }
                                }
                            }
                        }
                    }
                    TextButton(onClick = { change(membership.filterOrder(network.defaultOrder)) }) { Text("恢复默认顺序") }
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(enabled) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
