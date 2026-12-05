package io.github.qi1021.signalmap.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun SettingsScreen(vm: SettingsViewModel = viewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var serverUrl by remember(settings.serverUrl) { mutableStateOf(settings.serverUrl) }
    var mapStyle by remember(settings.mapStyleUrl) { mutableStateOf(settings.mapStyleUrl) }
    var cap by remember(settings.sessionCapMb) { mutableStateOf(settings.sessionCapMb.toString()) }
    var interval by remember(settings.continuousIntervalSec) { mutableStateOf(settings.continuousIntervalSec.toString()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val deleteStatus by vm.deleteStatus.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("设置", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("服务端", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("服务器地址") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { vm.setServerUrl(serverUrl) }) { Text("保存服务器地址") }
                Text(
                    "模拟器访问宿主机通常是 http://10.0.2.2:8080；真机填写公网 HTTPS 域名。本机或内网地址只用于地图/可达性，不执行吞吐测试。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("公共地图上传", style = MaterialTheme.typography.titleMedium)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("上传匿名格网贡献")
                        Text(
                            "开启后会把 H3 格网、运营商、制式、信号和探针结果上传到服务器。上传会消耗流量；可随时关闭。",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = settings.uploadEnabled,
                        onCheckedChange = { vm.setUploadEnabled(it) },
                    )
                }
                Text(
                    "贡献者 ID：${settings.contributorId ?: "尚未注册（首次上传时生成）"}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("服务端贡献", style = MaterialTheme.typography.titleMedium)
                Text(
                    "删除会清除服务端保存的原始观测和格网贡献，本机记录不会删除。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(
                    onClick = { confirmDelete = true },
                    enabled = settings.contributorId != null,
                ) { Text("删除我的服务端贡献") }
                deleteStatus?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text("确认删除？") },
                text = { Text("服务端的观测与格网贡献会被删除，且不能恢复。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmDelete = false
                            vm.deleteContributor()
                        },
                    ) { Text("删除") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = false }) { Text("取消") }
                },
            )
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("持续测量间隔", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = interval,
                    onValueChange = { interval = it.filter(Char::isDigit) },
                    label = { Text("采样间隔（秒，5–300）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { vm.setContinuousInterval(interval.toIntOrNull() ?: 30) },
                ) { Text("保存采样间隔") }
                Text(
                    "步行建议 30–60 秒；骑行建议 10–15 秒。当前约 ${continuousEstimateMbPerHour(interval.toIntOrNull() ?: 30)} MB/小时（只估算测量探针，不含地图瓦片）。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("流量上限", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = cap,
                    onValueChange = { cap = it.filter(Char::isDigit) },
                    label = { Text("每个持续测量会话上限（MB）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { vm.setSessionCap(cap.toIntOrNull() ?: 100) }) { Text("保存上限") }
                Text("快速测量约 0.5–2MB；持续测量按上面的间隔估算，间隔越短采样越密、流量越大。", style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("地图底图", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = mapStyle,
                    onValueChange = { mapStyle = it },
                    label = { Text("底图 URI 或 MapLibre style URL") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { vm.setMapStyle(mapStyle) }) { Text("保存地图样式") }
                Text(
                    "默认 builtin://amap 使用高德精细栅格底图，测量覆盖层在显示时转换到 GCJ-02。自定义 MapLibre 样式按 WGS84 处理，需自行保证底图与坐标一致。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("数据与隐私", style = MaterialTheme.typography.titleMedium)
                Text(
                    "应用读取位置、运营商、制式、频段、信号和探针结果，用于本机记录与匿名格网聚合。手机号不上传；IMEI、IMSI、通讯录不读取。公共服务器只返回聚合数据。默认底图会向高德请求地图瓦片，地图视野会发送给瓦片服务。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "当前版本把原始样本保存在本机 Room 数据库；服务端仅在你开启上传后接收观测。关闭上传后，测量仍会本地保存。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Text("信号地图 · AGPL-3.0 · 数据地图计划 ODbL-1.0", style = MaterialTheme.typography.labelSmall)
    }
}

private fun continuousEstimateMbPerHour(intervalSec: Int): Int =
    (3600.0 / intervalSec.coerceIn(5, 300) * 0.10).toInt()
