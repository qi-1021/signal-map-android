# Third-party notices

信号地图 Android 客户端包含以下第三方组件。发布 APK 时保留本文件。

## H3 Java

- Version: 4.5.1
- License: Apache License 2.0
- Upstream: https://github.com/uber/h3-java
- `app/src/main/jniLibs/arm64-v8a/libh3-java.so` is extracted from the upstream
  Maven artifact `com.uber:h3:4.5.1`, because Android Gradle packaging otherwise
  drops the `android-arm64` JAR resource that H3CoreLoader looks for.

## MapLibre Native Android

- Version: 13.8.0
- License: BSD-2-Clause
- Upstream: https://github.com/maplibre/maplibre-native

## AndroidX / Jetpack

- Apache License 2.0
- Upstream: https://developer.android.com/jetpack

## Kotlin / kotlinx

- Apache License 2.0
- Upstream: https://kotlinlang.org

## AMap raster tiles

- Default basemap: `https://webrd01.is.autonavi.com/appmaptile`
- Attribution: © 高德地图
- The app requests raster map tiles from AMap and converts display coordinates
  from WGS84 to GCJ-02. Deployments that cannot use this tile service can set
  `builtin://amap` to a self-hosted MapLibre style in Settings.

## Public reachability / throughput endpoints

- Reachability: Bilibili, Taobao, Douyin, Zhihu, Baidu, Tencent public
  homepages over HTTPS HEAD.
- Download: Taobao, Douyin, Zhihu public pages plus Aliyun, Tencent Cloud,
  Huawei Cloud Ubuntu mirror `ls-lR.gz`, using HTTP Range.
- Upload fallback: Cloudflare `https://speed.cloudflare.com/__up`.

These are runtime network probes, not bundled code. They can be replaced by
self-hosted probe nodes in a later configuration layer.
