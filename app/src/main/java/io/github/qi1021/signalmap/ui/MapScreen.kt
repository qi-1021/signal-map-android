package io.github.qi1021.signalmap.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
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
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).also { it.onCreate(null) }
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }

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
        currentMap.cameraPosition = CameraPosition.Builder()
            .target(LatLng(34.5, 105.0))
            .zoom(3.2)
            .build()
        currentMap.setStyle(settings.mapStyleUrl) { loaded ->
            style = loaded
        }
    }

    LaunchedEffect(style, state.geoJson) {
        val currentStyle = style ?: return@LaunchedEffect
        val geoJson = state.geoJson ?: return@LaunchedEffect
        applyCells(currentStyle, geoJson)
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
                Text("颜色越偏向绿色，综合网络质量越高。透明区域代表没有样本。",
                    style = MaterialTheme.typography.bodySmall)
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
                state.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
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
                    Expression.stop(30, "#ef6c00"),
                    Expression.stop(50, "#fbc02d"),
                    Expression.stop(70, "#7cb342"),
                    Expression.stop(90, "#00695c"),
                ),
            ),
            PropertyFactory.heatmapRadius(48f),
            PropertyFactory.heatmapOpacity(0.72f),
        )
        style.addLayer(layer)
    }
}
