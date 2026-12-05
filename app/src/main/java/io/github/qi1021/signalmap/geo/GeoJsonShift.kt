package io.github.qi1021.signalmap.geo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object GeoJsonShift {
    fun toGcj02(raw: String): String = runCatching {
        val root = Json.parseToJsonElement(raw).jsonObject
        val features = root["features"]?.jsonArray ?: return raw
        val shiftedFeatures = features.map { feature ->
            val obj = feature.jsonObject
            val geometry = obj["geometry"]?.jsonObject ?: return@map feature
            if (geometry["type"]?.jsonPrimitive?.content != "Point") return@map feature
            val coords = geometry["coordinates"]?.jsonArray ?: return@map feature
            if (coords.size < 2) return@map feature
            val lng = coords[0].jsonPrimitive.double
            val lat = coords[1].jsonPrimitive.double
            val (gcjLat, gcjLng) = Gcj02.convert(lat, lng)
            val shiftedGeometry = JsonObject(
                geometry.toMutableMap().apply {
                    put("coordinates", buildJsonArray {
                        add(JsonPrimitive(gcjLng))
                        add(JsonPrimitive(gcjLat))
                    })
                },
            )
            JsonObject(obj.toMutableMap().apply { put("geometry", shiftedGeometry) })
        }
        JsonObject(root.toMutableMap().apply { put("features", JsonArray(shiftedFeatures)) }).toString()
    }.getOrDefault(raw)
}
