package io.github.qi1021.signalmap.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun MeasureScreen(vm: MeasureViewModel = viewModel()) {
    val context = LocalContext.current
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val last by vm.last.collectAsStateWithLifecycle()
    var permissionsGranted by remember { mutableStateOf(hasMeasurePermissions(context)) }
    var backgroundGranted by remember { mutableStateOf(hasBackgroundLocation(context)) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionsGranted = hasMeasurePermissions(context)
        backgroundGranted = hasBackgroundLocation(context)
    }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        backgroundGranted = hasBackgroundLocation(context)
    }
    fun openLocationSettings() {
        settingsLauncher.launch(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("信号地图", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "按采样时的服务制式记录 4G / 5G，网络质量与运营商分别成层。",
            style = MaterialTheme.typography.bodyMedium,
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("当前网络", style = MaterialTheme.typography.titleMedium)
                MetricRow("运营商", telemetry.carrier.label)
                MetricRow("制式", telemetry.rat.label)
                MetricRow("频段", telemetry.band ?: "—")
                MetricRow("RSRP", telemetry.rsrpDbm?.let { "$it dBm" } ?: "—")
                MetricRow("RSRQ", telemetry.rsrqDb?.let { "%.1f dB".format(it) } ?: "—")
                MetricRow("SINR", telemetry.sinrDb?.let { "%.1f dB".format(it) } ?: "—")
                MetricRow("信号等级", telemetry.signalLevel?.toString() ?: "—")
                telemetry.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (!permissionsGranted) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("需要测量权限", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "位置用于生成 H3 格网；电话状态用于读取运营商、制式和信号。手机号不会被读取或上传。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = {
                            launcher.launch(requiredPermissions())
                        },
                    ) { Text("授予权限") }
                }
            }
        }

        if (permissionsGranted && !backgroundGranted) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("后台持续测量", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "锁屏后继续定位需要把系统位置权限设为“始终允许”。否则 Android 会在切到后台时停止定位。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = { openLocationSettings() }) { Text("打开应用位置权限") }
                }
            }
        }

        Button(
            onClick = { vm.quickMeasure() },
            enabled = permissionsGranted && !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.height(20.dp), strokeWidth = 2.dp)
            } else {
                Text("快速测量（约 1–2 MB）")
            }
        }

        if (running) {
            OutlinedButton(
                onClick = { vm.stopContinuous() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("停止持续测量") }
        } else {
            OutlinedButton(
                onClick = {
                    when {
                        !permissionsGranted -> launcher.launch(requiredPermissions())
                        !backgroundGranted -> openLocationSettings()
                        else -> vm.startContinuous()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("开始持续测量（按设置间隔采样）") }
        }

        status?.let {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("状态", style = MaterialTheme.typography.titleSmall)
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                    last?.let { outcome ->
                        HorizontalDivider()
                        Text(
                            "本次：${outcome.carrier.label} ${outcome.rat.label} · ${formatBytes(outcome.dataBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("流量与数据", style = MaterialTheme.typography.titleSmall)
                Text(
                    "快速测量约 0.5–2 MB；持续测量按设置里的采样间隔执行，间隔可在设置中调整。开始持续测量后通知栏会显示已用流量，达到设置上限自动停止。公共上传默认关闭，可在设置中开启；开启后上传会消耗流量。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

private fun requiredPermissions(): Array<String> {
    val permissions = mutableListOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.READ_PHONE_STATE,
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        permissions += Manifest.permission.POST_NOTIFICATIONS
    }
    return permissions.toTypedArray()
}

private fun hasBackgroundLocation(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

private fun hasMeasurePermissions(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val phone = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
        PackageManager.PERMISSION_GRANTED
    return fine && phone
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / 1_048_576.0)
}
