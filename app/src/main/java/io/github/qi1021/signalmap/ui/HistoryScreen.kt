package io.github.qi1021.signalmap.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.qi1021.signalmap.data.ObservationEntity
import io.github.qi1021.signalmap.model.Carrier
import io.github.qi1021.signalmap.model.Rat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun HistoryScreen(vm: HistoryViewModel = viewModel()) {
    val items by vm.observations.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("测量记录", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("本地保留完整样本；服务器只接收你开启上传后的匿名格网贡献。",
            style = MaterialTheme.typography.bodySmall)
        if (items.isEmpty()) {
            Text("还没有记录。先到“测量”页做一次快速测量。",
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 24.dp))
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.id }) { item -> ObservationCard(item) }
            }
        }
    }
}

@Composable
private fun ObservationCard(item: ObservationEntity) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "${carrierLabel(item.carrier)} · ${ratLabel(item.rat)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(formatTime(item.capturedAt), style = MaterialTheme.typography.bodySmall)
            }
            Text(
                "RSRP ${item.rsrpDbm?.let { "$it dBm" } ?: "—"} · 频段 ${item.band ?: "—"}",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "流量 ${formatData(item.dataUsedBytes)} · ${if (item.uploaded) "已上传" else "仅本地"}",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(item.h3, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun carrierLabel(value: String): String =
    Carrier.entries.firstOrNull { it.wire == value }?.label ?: value

private fun ratLabel(value: String): String =
    Rat.entries.firstOrNull { it.wire == value }?.label ?: value

private fun formatTime(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))

private fun formatData(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1_048_576 -> "%.0f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / 1_048_576.0)
}
