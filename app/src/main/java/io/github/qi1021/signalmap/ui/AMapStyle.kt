package io.github.qi1021.signalmap.ui

object AMapStyle {
    const val URI = "builtin://amap"

    // Raster basemap only. AMap tiles are GCJ-02; overlays and camera positions
    // are converted at render time so the stored data stays WGS84.
    val JSON = """
        {
          "version": 8,
          "name": "信号地图 · 高德精细底图",
          "sources": {
            "amap": {
              "type": "raster",
              "tiles": [
                "https://webrd01.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x={x}&y={y}&z={z}"
              ],
              "tileSize": 256,
              "minzoom": 3,
              "maxzoom": 19,
              "attribution": "© 高德地图"
            }
          },
          "layers": [
            {
              "id": "background",
              "type": "background",
              "paint": {"background-color": "#ecebe7"}
            },
            {
              "id": "amap",
              "type": "raster",
              "source": "amap",
              "minzoom": 3,
              "maxzoom": 19,
              "paint": {"raster-fade-duration": 120}
            }
          ]
        }
    """.trimIndent()
}
