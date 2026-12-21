# 天鹅放映室 · Android TV 单机版

面向 **Android 4.4（API 19）电视盒子** 的独立原生客户端。**不依赖任何后端服务**：
应用内自带协议层（签名、AES 解密、访客会话）、搜索/选集逻辑、图片加载与 HLS 播放器，
单 APK 完成「搜索 → 结果 → 详情选集 → 取源 → 播放」全流程，直连上游接口与 HLS 源。

> 仅供学习研究，请遵守数据来源方的服务条款。

## 文档索引

| 文档 | 说明 |
| --- | --- |
| [docs/PLAN.md](docs/PLAN.md) | 实施计划书：范围、架构、选型、协议规格、TLS 方案、容错/UI 设计、验收标准、里程碑、风险 |
| [docs/TASKS.md](docs/TASKS.md) | 详细任务清单：按阶段拆分的可执行任务、依赖、产出/验收与估时 |
| [docs/TLS-CERTS.md](docs/TLS-CERTS.md) | 内置 DigiCert 根/中间证书清单、指纹、有效期与轮换排查说明 |

## 目录规划

当前仅包含文档与工程配置占位；源码骨架在任务 `T0-02 ~ T0-04` 中创建。

```
android-tv/
├─ README.md
├─ .gitignore
├─ docs/
│  ├─ PLAN.md            计划书
│  └─ TASKS.md           任务清单
├─ settings.gradle
├─ build.gradle
├─ gradle.properties
├─ gradlew / gradlew.bat / gradle/wrapper/
└─ app/
   ├─ build.gradle
   ├─ proguard-rules.pro
   └─ src/main/
      ├─ AndroidManifest.xml
      ├─ java/top/kloping/teonlineplay/tv/
      │  ├─ net/         OkHttp 客户端、签名、AES 解码、TLS 信任配置
      │  ├─ session/     设备 ID 与访客 token 生命周期
      │  ├─ model/       SearchItem、VideoDetail、Episode、PlaySource
      │  ├─ cache/       搜索 LRU+TTL 缓存、搜索历史
      │  ├─ image/       异步图片加载与二级缓存
      │  ├─ player/      ExoPlayer 引擎与重试/换源状态机
      │  ├─ ui/          四个 Activity、Adapter、播放 OSD
      │  └─ util/        JSON、时长格式化、线程工具
      └─ res/            布局、drawable、values、raw 证书
```

## 关键技术基线

- **运行环境**：Android 4.4（API 19）及以上；横屏 TV，遥控器方向键操作
- **构建**：JDK 17 + Gradle 8.7 + AGP 8.5.2；`compileSdk 34` / `targetSdk 34` / `minSdk 19`
- **语言/依赖**：纯 Java（Java 8 语法，不使用 Java 8+ 库 API）；不使用 AndroidX / Kotlin / Compose / Media3
- **网络**：OkHttp 3.12.13（最后支持 API 9+ 的分支）+ 系统 `org.json`
- **播放**：ExoPlayer 2.18.7（`exoplayer-core` + `exoplayer-hls`，最后支持 API 16 的版本），直连上游 HLS
- **图片**：自研 `HttpURLConnection` + `LruCache` + 磁盘缓存
- **界面**：framework 原生 View（`Theme.Holo`/`DeviceDefault`）+ 自绘焦点与播放 OSD
- **签名**：Release 必须同时启用 v1 与 v2 签名（Android 4.4 只识别 v1）
- **预期 APK**：约 3 ~ 5 MB（R8 收缩后）

## 当前状态与真机测试包（2026-12-21）

- **P0 ~ P5 开发完成**：协议层、播放层、图片缓存、四个正式页面（搜索/结果/详情/播放 OSD）、遥控器按键、全屏主题、R8 混淆与 release 构建。
- **真机测试包**：`dist/teonlineplay-tv-1.0.0-release-test.apk`（1.14 MB，R8，v1+v2 签名）。
  **注意：该包使用 Android debug keystore 临时签名，仅用于真机测试，不是正式发布包**；正式发布按 T7-01 换成用户 keystore。
- **调试包（含协议/播放探针）**：`app/build/outputs/apk/debug/app-debug.apk`（5.67 MB）。
- **已在 MuMu（Android 12）验证**：搜索 → 结果 → 详情 → 播放（起播约 1.6s，快进 10s、暂停/恢复、换源）→ 返回栈 → 搜索历史；R8 release 包同样验证通过；播放异常时的重试/换源/重新取源状态机通过探针回归。
- **首页更新（2026-12-21 晚）**：标题改为「天鹅放映室」，小字描述改为「免费播放全网电视剧、电影、综艺、动漫、短剧等…」；「推荐搜索」固定第 1 斗罗大陆、第 2 最强大脑，并动态追加 uapis.cn 电影榜单（cinema/web 各前 5，失败时仅显示固定两项）；热词自动换行；APK 已内置 Let's Encrypt ISRG Root X1/X2 以兼容 Android 4.4；`dist/teonlineplay-tv-1.0.0-release-test.apk` 已更新至 22:27（1.14 MB）。
- **结果页改版（2026-12-21 晚）**：搜索结果页改为 **5 列 × 2 行、每页最多 10 条**，卡片高度随屏幕高度自适应；上游一页返回的较多条目先存入内存缓冲 `SearchBuffer`，翻页优先内存切页，超出缓冲数量时才请求上游下一页（上游相邻页重复项按 id 去重）；「下一页」始终可用；`dist/teonlineplay-tv-1.0.0-release-test.apk` 已更新至 22:44（1.14 MB）。
- **真机反馈修复（2026-12-21 晚）**：
  - 选集排序：切换排序后焦点固定到新列表首项（倒序 → 最新一集；再次点击当前排序按钮也回到顶部）；仅首次进入详情保留「上次观看分集」焦点。
  - 播放快捷键：左右方向键任何时候都是快退/快进 10 秒；OSD 显示时上下键循环切换「播放/暂停 → 换源 → 退出」焦点，确定激活，返回隐藏 OSD。
  - `dist/teonlineplay-tv-1.0.0-release-test.apk` 已于 22:09 重新构建并签名，请真机复测。
- **上游实况**：样本的默认源 `zd.hjhggs.com` 当前返回 HTTP 错误，外部源与备用高清2（`chw.ycblhs.com`）可播；应用会自动换源恢复。
- **待真机验证**：Android 4.4 上内置证书 + TLS 1.2、遥控器实体按键、4.4 解码与性能、30 分钟连续播放、内存占用（T3-04/T2-08/T6）。
- 真机安装：

```powershell
& 'C:\envs\android-sdk\platform-tools\adb.exe' install -r 'D:\Projects\kloping\teonlineplay\android-tv\dist\teonlineplay-tv-1.0.0-release-test.apk'
```

## 构建环境说明

本机环境（2026-12-21 已就绪）：

- **JDK 17**：`C:\envs\jdk-17.0.15`（AGP 8.5.2 / Gradle 8.7 要求 JDK 17+；`C:\envs\jdk8` 不适用）
- **Android SDK**：`C:\envs\android-sdk`，已安装 `platforms;android-34`、`build-tools;34.0.0`、`platform-tools`；`android-tv/local.properties` 已指向该目录（不入库）
- **Gradle**：未全局安装，由工程内 Wrapper（Gradle 8.7）提供，首次构建自动下载

运行 `gradlew` 前把 `JAVA_HOME` 指向 JDK 17：

```powershell
$env:JAVA_HOME = 'C:\envs\jdk-17.0.15'
.\gradlew.bat assembleDebug
.\gradlew.bat assembleRelease
& 'C:\envs\android-sdk\platform-tools\adb.exe' install -r app\build\outputs\apk\debug\app-debug.apk
```

## 模拟器调试（MuMu Android 12）

- MuMu 启动后连接：`adb connect 127.0.0.1:16384`（具体端口以 `MuMuManager.exe info -v 0` 返回的 `adb_port` 为准）。
- 安装并启动：`adb -s 127.0.0.1:16384 install -r app\build\outputs\apk\debug\app-debug.apk`，`adb -s 127.0.0.1:16384 shell am start -n top.kloping.teonlineplay.tv/.ui.SearchActivity`。
- 适用：页面/焦点/遥控器按键（`adb shell input keyevent DPAD_*`）、协议与 TLS、HLS 播放等大部分功能调试。
- 不适用：Android 4.4 专属行为（v1 签名安装、旧 TLS 栈与 CA 库、旧版 `Theme.Holo` 表现、低内存与老盒子硬解性能）必须在真实 4.4 盒子复验。

### 协议探针（仅 debug）

- 入口：`ProtocolProbeActivity`（位于 `app/src/debug`，release 不打包），依次执行 init → 搜索「测试」→ 详情 → 取源并在页面与 logcat 输出脱敏摘要。
- 启动：`adb -s 127.0.0.1:16384 shell am start -n top.kloping.teonlineplay.tv/.debug.ProtocolProbeActivity`
- 日志：`adb -s 127.0.0.1:16384 logcat -d -s TV-PROBE:I`

### 播放探针（仅 debug）

- 入口：`PlaybackProbeActivity`（`app/src/debug`，release 不打包），拉取真实分集/播放源后用 ExoPlayer 2.18.7 直连 HLS（SurfaceView）。
- 模式（Intent extra `mode`）：
  - `normal`：起播 → 暂停 → 恢复 → 快进 10s → 手动切源（含自动容错）→ 校验继续播放，输出 `PLAY_DONE OK`
  - `failover`：首源为不可达地址，验证同源重试 1 次后自动切换可用源，输出 `FAILOVER_OK`
  - `refresh`：初始仅不可达源，验证全源试尽后重新调用 `collection` 取新地址并播放，输出 `REFRESH_OK`
- 启动与日志：

```powershell
adb -s 127.0.0.1:16384 shell am start -n top.kloping.teonlineplay.tv/.debug.PlaybackProbeActivity --es mode normal
adb -s 127.0.0.1:16384 logcat -d -s TV-PLAY:I
```

## 输入与测试约定

- 遥控器输入默认方案：内置热词 + 搜索历史 + 系统输入法；若盒子无可用中文输入法，再启用计划书中的 v2 局域网手机输入方案。
- 按项目约定，**测试/回归任务不在未确认前执行**；`TASKS.md` 中 P6 阶段任务均标注「需确认后执行」。
