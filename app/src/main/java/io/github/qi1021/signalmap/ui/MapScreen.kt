package io.github.qi1021.signalmap.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.qi1021.signalmap.geo.Gcj02
import io.github.qi1021.signalmap.geo.GeoJsonShift
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.HeatmapLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource

@Composable
fun MapScreen(
    vm: MapViewModel = viewModel(),
    settingsVm: SettingsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val location by vm.location.collectAsStateWithLifecycle()
    val locating by vm.locating.collectAsStateWithLifecycle()
    val locationError by vm.locationError.collectAsStateWithLifecycle()
    var locationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        locationPermission = granted
        if (granted) vm.locate()
    }

    val isAmap = settings.mapStyleUrl.isBlank() || settings.mapStyleUrl == AMapStyle.URI
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).also { it.onCreate(null) }
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var didCenter by remember { mutableStateOf(false) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    val ageSec = location?.let { ((nowMs - it.capturedAtMs) / 1000L).coerceAtLeast(0L) }
    val stale = ageSec != null && ageSec > 60

    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(5_000)
        }
    }

    DisposableEffect(locationPermission) {
        if (locationPermission) vm.startLocation()
        onDispose { vm.stopLocation() }
    }

    DisposableEffect(Unit) {
        mapView.onStart()
        mapView.onResume()
        onDispose {
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(map, settings.mapStyleUrl) {
        val currentMap = map ?: return@LaunchedEffect
        style = null
        didCenter = false
        val builder = if (isAmap) {
            Style.Builder().fromJson(AMapStyle.JSON)
        } else {
            Style.Builder().fromUri(settings.mapStyleUrl)
        }
        currentMap.setStyle(builder) { loaded ->
            currentMap.cameraPosition = CameraPosition.Builder()
                .target(LatLng(34.5, 105.0))
                .zoom(4.2)
                .build()
            style = loaded
        }
    }

    LaunchedEffect(style, state.geoJson, isAmap) {
        val currentStyle = style ?: return@LaunchedEffect
        val geoJson = state.geoJson ?: return@LaunchedEffect
        val displayJson = if (isAmap) GeoJsonShift.toGcj02(geoJson) else geoJson
        applyCells(currentStyle, displayJson)
    }

    LaunchedEffect(style, state.localGeoJson, isAmap) {
        val currentStyle = style ?: return@LaunchedEffect
        val localJson = state.localGeoJson ?: return@LaunchedEffect
        val displayJson = if (isAmap) GeoJsonShift.toGcj02(localJson) else localJson
        applyLocalObservations(currentStyle, displayJson)
    }

    LaunchedEffect(style, location, isAmap, map, stale, didCenter) {
        val currentStyle = style ?: return@LaunchedEffect
        val fix = location ?: return@LaunchedEffect
        val (displayLat, displayLng) = if (isAmap) {
            Gcj02.convert(fix.latitude, fix.longitude)
        } else {
            fix.latitude to fix.longitude
        }
        applyUserLocation(currentStyle, displayLat, displayLng, stale)
        if (!didCenter) {
            map?.animateCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(displayLat, displayLng), 17.0),
                650,
            )
            didCenter = true
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = {
                mapView.also { view ->
                    view.getMapAsync { m -> map = m }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        Card(Modifier.padding(12.dp)) {
            Column(
                Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("公共覆盖地图", style = MaterialTheme.typography.titleMedium)
                Text(
                    "高德精细底图 · 颜色越偏向绿色，综合网络质量越高。透明区域代表没有样本。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "本机记录 ${state.localTotal} 个，当前筛选 ${state.localCount} 个 · 红=公网不可达，灰=未测吞吐；切换运营商/制式会同时筛选本机圆点和公共格网",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (state.localTotal == 0) {
                    Text(
                        "暂无本机样本；完成一次测量后会立即出现在地图上",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (state.localCount == 0) {
                    Text(
                        "当前运营商/制式筛选下没有本机样本",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("ALL" to "全部", "CMCC" to "移动", "CU" to "联通", "CT" to "电信", "CBN" to "广电")
                        .forEach { (value, label) ->
                            FilterChip(
                                selected = state.carrier == value,
                                onClick = { vm.setCarrier(value) },
                                label = { Text(label) },
                            )
                        }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("ALL" to "全部", "LTE" to "4G", "NR_ALL" to "5G", "NR_NSA" to "NSA", "NR_SA" to "SA")
                        .forEach { (value, label) ->
                            FilterChip(
                                selected = state.rat == value,
                                onClick = { vm.setRat(value) },
                                label = { Text(label) },
                            )
                        }
                }
                location?.let {
                    val age = ageSec ?: 0L
                    Text(
                        if (stale) {
                            "定位已过期：${age} 秒未更新，地图点可能不准确"
                        } else {
                            "高精度定位：±${"%.0f".format(it.accuracyM ?: 0f)} m · ${age} 秒前"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (stale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
                (state.error ?: locationError)?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Surface(
            color = Color.Black.copy(alpha = 0.45f),
            contentColor = Color.White,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
        ) {
            Text(
                "底图 © 高德地图",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }

        FloatingActionButton(
            onClick = {
                didCenter = false
                if (locationPermission) vm.startLocation() else permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) {
            if (locating) {
                CircularProgressIndicator(Modifier.padding(10.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Filled.MyLocation, contentDescription = "定位到当前位置")
            }
        }

        if (state.loading) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
    }
}

private fun applyCells(style: Style, geoJson: String) {
    val source = style.getSourceAs<GeoJsonSource>("cells")
        ?: GeoJsonSource("cells", geoJson).also { style.addSource(it) }
    source.setGeoJson(geoJson)
    if (style.getLayer("cells-heat") == null) {
        val layer = HeatmapLayer("cells-heat", "cells").withProperties(
            PropertyFactory.heatmapWeight(Expression.get("score")),
            PropertyFactory.heatmapColor(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.get("score"),
                    Expression.stop(0, "#b71c1c"),
                    Expression.stop(20, "#ef6c00"),
                    Expression.stop(40, "#fbc02d"),
                    Expression.stop(60, "#7cb342"),
                    Expression.stop(80, "#00695c"),
                ),
            ),
            PropertyFactory.heatmapRadius(48f),
            PropertyFactory.heatmapOpacity(0.72f),
        )
        style.addLayer(layer)
    }
}

private fun applyUserLocation(style: Style, latitude: Double, longitude: Double, stale: Boolean) {
    val json = """
        {"type":"FeatureCollection","features":[
          {"type":"Feature","geometry":{"type":"Point","coordinates":[$longitude,$latitude]},"properties":{}}
        ]}
    """.trimIndent()
    val source = style.getSourceAs<GeoJsonSource>("user-location")
        ?: GeoJsonSource("user-location", json).also { style.addSource(it) }
    source.setGeoJson(json)
    val color = if (stale) "#FF8F00" else "#1565C0"
    val accuracy = style.getLayerAs<CircleLayer>("user-accuracy")
    if (accuracy == null) {
        style.addLayer(
            CircleLayer("user-accuracy", "user-location").withProperties(
                PropertyFactory.circleRadius(30f),
                PropertyFactory.circleColor(color),
                PropertyFactory.circleOpacity(0.16f),
            ),
        )
    } else {
        accuracy.setProperties(
            PropertyFactory.circleColor(color),
            PropertyFactory.circleOpacity(0.16f),
        )
    }
    val dot = style.getLayerAs<CircleLayer>("user-dot")
    if (dot == null) {
        style.addLayer(
            CircleLayer("user-dot", "user-location").withProperties(
                PropertyFactory.circleRadius(7.5f),
                PropertyFactory.circleColor(color),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(3f),
            ),
        )
    } else {
        dot.setProperties(PropertyFactory.circleColor(color))
    }
}

private fun applyLocalObservations(style: Style, geoJson: String) {
    val source = style.getSourceAs<GeoJsonSource>("my-observations")
        ?: GeoJsonSource("my-observations", geoJson).also { style.addSource(it) }
    source.setGeoJson(geoJson)
    if (style.getLayer("my-observations-points") == null) {
        style.addLayer(
            CircleLayer("my-observations-points", "my-observations").withProperties(
                PropertyFactory.circleRadius(7f),
                PropertyFactory.circleColor(Expression.get("color")),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(2f),
                PropertyFactory.circleOpacity(0.92f),
            ),
        )
    }
}