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
