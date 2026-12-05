# 信号地图 · Android 客户端

[![android-ci](https://github.com/qi-1021/signal-map-android/actions/workflows/ci.yml/badge.svg)](https://github.com/qi-1021/signal-map-android/actions/workflows/ci.yml)

[信号地图](https://github.com/qi-1021/signal-map-server) 的 Android 客户端。测量移动网络
信号、时延、下行/上行、抖动与丢包，按 H3 格网显示个人记录和公共服务端聚合的 4G/5G
运营商覆盖地图。

- 项目名：信号地图 / Signal Map
- 服务端仓库：<https://github.com/qi-1021/signal-map-server>
- 完整开发计划：[`docs/PLAN.md`](docs/PLAN.md)
- 许可证：AGPL-3.0-or-later

## 当前状态

这是第一条可运行纵向切片的客户端骨架：

- Kotlin + Jetpack Compose，单 Activity；
- 读取运营商、卡槽、制式、频段、RSRP/RSRQ/SINR；
- 4G / 5G NSA / 5G SA 分类；
- 位置通过平台 `LocationManager` 获取，H3 Java 计算 res 9 格网；
- APK 当前只打包 `arm64-v8a`，H3 原生库随 APK 一起分发；
- 探针绑定当前蜂窝 Network，测量 ping、下载、上传；
- ECDSA P-256 Android Keystore 身份，签名上传；
- Room 保存本地原始样本；
- WorkManager 上传队列；
- 签名删除服务端贡献；
- MapLibre + 高德精细栅格底图，显示服务端 H3 GeoJSON 热力层；
- 高精度 GPS 定位，地图打开即持续更新（约 1 秒），不需要手动按定位键；
- 位置超过 60 秒未更新会显示“定位已过期”，定位点变橙色并提示可能不准确；
- 持续测量在后台需要“始终允许”位置权限，会话期间持有前台服务与部分 WakeLock；
- 地图先读本机 Room 样本并立即画点，公共地图服务不可达时仍可用；
- 快速测量本地优先：先保存信号/定位，探针短超时，上传交给 WorkManager；
- 公网可达性优先：探测 B 站、淘宝、抖音、知乎、百度、腾讯等日常站点，全部失败则记录“无法访问互联网”，服务端评分强制为 0；
- 吞吐测试不依赖地图服务端：日常站点（淘宝/抖音/知乎）与阿里云、腾讯云、华为云镜像共同做公网下载，上传回退到 Cloudflare speed 端点；
- 评分标尺按日常体验校准：100Mbps 下行、30Mbps 上行、50ms 级时延为高分区间，红/橙/黄/绿/深绿对应 0–20/20–40/40–60/60–80/80+；
- 本机或内网服务端只影响上传落点，不再把 loopback 当成移动网络速度；
- 持续测量前台服务，采样间隔可在 5–300 秒内设置，达到会话流量上限自动停止。

尚未完成：TelephonyDisplayInfo 的 OEM 5G 图标校正、UDP 丢包探针、地图瓦片缓存、
等高线图层、机型过滤、跨重装身份备份、Play/F-Droid 发布配置。

## 构建

需要 Android Studio 或本机 Android SDK（compileSdk 35、Build Tools、JDK 17）。

```bash
./gradlew :app:assembleDebug
```

仓库已带 Gradle Wrapper（Gradle 8.9，分发地址使用可访问的镜像）。也可以直接用
Android Studio 打开。

首次运行前启动服务端：

```bash
cd signal-map-server
go run ./cmd/signalmapd serve
```

客户端设置里的服务器地址：

- Android 模拟器访问宿主机：`http://10.0.2.2:8080`
- 真机：宿主机局域网 IP 或 HTTPS 域名；本机 Termux 服务端可用 http://127.0.0.1:18080
- 默认底图是内置的 `builtin://amap` 高德精细栅格瓦片，覆盖层在显示时做 WGS84 → GCJ-02 转换
- 自定义 MapLibre 样式按 WGS84 处理

## 权限

| 权限 | 用途 |
|---|---|
| `ACCESS_FINE_LOCATION` | GPS 定位与 CellInfo；上传只保留 H3 索引 |
| `READ_PHONE_STATE` | 运营商、卡槽、制式、信号 |
| `POST_NOTIFICATIONS` | 持续测量前台通知 |
| `FOREGROUND_SERVICE_LOCATION` | 锁屏持续采样 |
| `ACCESS_BACKGROUND_LOCATION` | 锁屏持续测量；需在系统设置里选“始终允许” |

手机号不读取、不上传。`IdentityManager` 为“安装 + SIM 卡”生成 ECDSA P-256 密钥，
服务端用公钥指纹作为贡献者 ID。重装应用会生成新 ID。

## 数据与流量

- 快速测量：约 1–2MB。
- 持续测量：默认 30 秒一次，约 10–15MB/小时；10 秒间隔约 30–40MB/小时。
- 默认不上传公共地图。开启上传后会向服务端发送 H3 格网记录，可能消耗移动数据。
- 达到设置中的会话上限后，持续测量自动停止。
- 原始观测保存在本机 Room；服务端只接收上传后的观测。

## 目录

```text
app/src/main/java/io/github/qi1021/signalmap/
  data/          Room、DataStore、Keystore 身份
  geo/           H3 格网
  location/      平台定位
  measurement/   采集编排、前台服务、上传队列
  model/         领域模型
  network/       API、签名、DTO
  probe/         ping/下行/上行探针
  telephony/     运营商、制式、信号读取
  ui/            Compose 页面与 ViewModel
```

## 已知限制

- 同一张 SIM 同一时刻只有一条数据链路，4G/5G 是按采样时刻归档，不是并行测量。
- Android 公共 API 没有强制锁网入口；4G/5G 对比需要用户用系统设置切换制式。
- 当前 5G NSA/SA 用 `dataNetworkType` + `CellInfoNr` 判断；部分 OEM 会把 NSA 上报成
  NR，后续接 `TelephonyDisplayInfo` 校正。
- 探针只绑定已经激活的蜂窝 Network；开着 Wi-Fi 或 VPN 时会提示先关闭对应网络。
- 默认底图使用高德瓦片服务，地图视野会发送给高德；需要完全自托管时把底图换成 WGS84 MapLibre 样式。
- 公网下载/上传探针使用第三方公共端点，结果代表到这些端点的实际路径；地图服务端即使部署在本机也能生成吞吐数据。
- 第三方原生库说明见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。
- 地图当前消费服务端 GeoJSON，服务端瓦片与等高线尚未完成。

## 许可证

代码以 AGPL-3.0-or-later 发布。地图聚合数据计划使用 ODbL-1.0。
