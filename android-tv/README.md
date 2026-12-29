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

## 当前状态与正式版本（2026-12-21）

- **P0 ~ P5 开发完成**：协议层、播放层、图片缓存、四个正式页面（搜索/结果/详情/播放 OSD）、遥控器按键、全屏主题、R8 混淆与正式签名。
- **正式版本**：`dist/teonlineplay-tv-1.1-release.apk`（**1.29 MB，versionCode 2 / versionName 1.1**，R8 收缩，v1+v2 签名校验通过）。v1.1 更换天鹅主题 Launcher 图标（`mipmap-*/ic_launcher.png`，源图与生成脚本在 `brand/`），首页新增 Logo 品牌区、作者「作者 github@kloping」与版本号 `v1.1`。
- **正式签名**：独立发布密钥 `keystore/teonlineplay-release.jks`（alias `teonlineplay`，证书 SHA-256 指纹 `AC:59:AE:D2:A3:CD:F4:A8:96:0C:3F:6D:7A:38:39:3F:1F:82:0B:AE:FE:BF:56:A4:A9:FE:CD:EE:C4:18:11:DD`，有效期 10000 天）；口令与路径在 `keystore.properties`（两者均已加入 `.gitignore`，不入库）。**务必备份 keystore 与口令；丢失后无法对已安装用户进行覆盖升级。**
- **清理测试内容**：已删除 `app/src/debug` 协议/播放探针、移除 JUnit 测试依赖、移除结果页临时调试日志；R8 规则去除 `Log.v/Log.d`（保留 `Log.w` 用于线上排障）。
- **从旧测试包升级**：旧测试包使用 Android debug keystore 临时签名，与正式包签名不同，真机上需先卸载旧测试包再安装正式包（会清除应用内搜索历史/设备标识等本地数据）：
  `adb uninstall top.kloping.teonlineplay.tv`，再执行下方安装命令。
- **已完成功能**：协议层（MD5 签名、AES 解密、访客 token）；搜索/详情/选集/换源/播放全流程；播放 OSD 右上角半透明实时网速（每秒刷新，统计当前 HLS 流实际下载字节，如 `978KB/S`、`1.02MB/S`，OSD 隐藏时同步隐藏）；首页推荐搜索（固定第 1 斗罗大陆、第 2 最强大脑 + uapis.cn 电影榜单 cinema/web 各前 5，失败时仅显示固定两项）；结果页 **5 列 × 2 行、每页最多 10 条**，卡片高度随屏幕自适应，上游多余条目存入内存缓冲 `SearchBuffer`，翻页优先内存切页、不足时再请求上游下一页（`下一页` 始终可用）；详情支持分集分页（按屏幕可见整行×5列）、上一页/下一页与「跳集」数字键盘面板直达任意集数，重复集序号（如正常集与 SP 特别篇）稳定相邻并区分显示、按唯一分集 id 播放与记录观看位置；播放页左右键随时 ±10 秒快进快退，OSD 按钮焦点切换、自动隐藏、重试/换源/重新取源容错、三段式播放/缓冲进度条；APK 内置 DigiCert 与 Let's Encrypt ISRG Root X1/X2 证书兼容 Android 4.4 的 TLS 栈。
- **已在 MuMu（Android 12）验证**：正式包安装启动、搜索 `test` 32 条、第 1/2 页 5×2=10 卡片、翻页正常、无 FATAL；截图 `docs/screenshot-official-home-result.png`。此前同一代码基线的 release 包已验证搜索→详情→播放（起播约 1.6s、暂停/快进 10s/换源）→返回栈→搜索历史，以及失败转移/重新取源探针场景。
- **上游实况**：样本的默认源 `zd.hjhggs.com` 当前返回 HTTP 错误，外部源与备用高清2（`chw.ycblhs.com`）可播；应用会自动换源恢复。
- **待真机验证**：Android 4.4 上内置证书 + TLS 1.2、遥控器实体按键、4.4 解码与性能、30 分钟连续播放、内存占用（T3-04/T2-08/T6）。
- 正式版安装：

```powershell
& 'C:\envs\android-sdk\platform-tools\adb.exe' uninstall top.kloping.teonlineplay.tv
& 'C:\envs\android-sdk\platform-tools\adb.exe' install 'D:\Projects\kloping\teonlineplay\android-tv\dist\teonlineplay-tv-1.1-release.apk'
```

## 构建环境说明

本机环境（2026-12-21 已就绪）：

- **JDK 17**：`C:\envs\jdk-17.0.15`（AGP 8.5.2 / Gradle 8.7 要求 JDK 17+；`C:\envs\jdk8` 不适用）
- **Android SDK**：`C:\envs\android-sdk`，已安装 `platforms;android-34`、`build-tools;34.0.0`、`platform-tools`；`android-tv/local.properties` 已指向该目录（不入库）
- **Gradle**：未全局安装，由工程内 Wrapper（Gradle 8.7）提供，首次构建自动下载

运行 `gradlew` 前把 `JAVA_HOME` 指向 JDK 17：

```powershell
$env:JAVA_HOME = 'C:\envs\jdk-17.0.15'
.\gradlew.bat assembleRelease
# 产物：app\build\outputs\apk\release\app-release.apk（已由 keystore.properties 中的正式密钥签名）
```

> 发布签名读取 `android-tv/keystore.properties`（`storeFile/storePassword/keyAlias/keyPassword`），该文件与 `keystore/` 均被 `.gitignore` 忽略；请单独保管并备份。

## 模拟器调试（MuMu Android 12）

- MuMu 启动后连接：`adb connect 127.0.0.1:16384`（具体端口以 `MuMuManager.exe info -v 0` 返回的 `adb_port` 为准）。
- 安装并启动：`adb -s 127.0.0.1:16384 install -r dist\teonlineplay-tv-1.1-release.apk`，`adb -s 127.0.0.1:16384 shell am start -n top.kloping.teonlineplay.tv/.ui.SearchActivity`。
- 适用：页面/焦点/遥控器按键（`adb shell input keyevent DPAD_*`）、搜索/详情/播放等大部分功能调试。
- 不适用：Android 4.4 专属行为（v1 签名安装、旧 TLS 栈与 CA 库、旧版 `Theme.Holo` 表现、低内存与老盒子硬解性能）必须在真实 4.4 盒子复验。
- 原协议/播放调试探针（`app/src/debug`）与 JUnit 测试依赖已从正式工程移除。

## 输入与测试约定

- 遥控器输入默认方案：内置热词 + 搜索历史 + 系统输入法；若盒子无可用中文输入法，再启用计划书中的 v2 局域网手机输入方案。
- 按项目约定，**测试/回归任务不在未确认前执行**；`TASKS.md` 中 P6 阶段任务均标注「需确认后执行」。
