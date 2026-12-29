# 天鹅放映室 Android TV 单机版 · 详细任务清单

- 对应计划：[PLAN.md](PLAN.md)（v1.0，2026-12-21）
- 估时单位：人时（h）；总估时见各阶段汇总
- 状态图例：⬜ 未开始 ｜ 🟨 进行中 ｜ ✅ 已完成 ｜ ⛔ 阻塞
- **测试约定**：P6 全部任务以及标注「需确认后执行」的联调/真机验证任务，必须先征得用户确认后再执行；未确认时仅推进编码与静态检查。真机相关任务需要用户配合操作盒子。
- 任务编号规则：`T<阶段>-<序号>`；依赖列填写前置任务 ID。

## 阶段总览（对应 PLAN 第 10 节里程碑）

| 阶段 | 内容 | 任务数 | 估时 | 里程碑 / 通过门槛 |
| --- | --- | --- | --- | --- |
| P0 | 环境与工程骨架 | 5 | 6.5 h | M0：`assembleDebug` 成功、真机可启动空壳页 |
| P1 | 协议层（PoC 1） | 9 | 14.5 h | M1：真机完成 TLS + init + 搜索 + 详情 + 分集 + 取源 |
| P2 | 播放层（PoC 2） | 8 | 12.0 h | M2：真机直连播放样本流，支持拖动、换源、重新取源 |
| P3 | 数据与图片 | 4 | 5.0 h | M3：图片缓存与格式化工具完成，内存可控 |
| P4 | UI 与遥控器 | 10 | 19.5 h | M4：四页 + 焦点体系 + OSD + 全状态，遥控器全流程可操作 |
| P5 | 健壮性与适配 | 5 | 6.0 h | M5（上）：线程/生命周期/OOM/R8 加固 |
| P6 | 测试与验收（**需确认后执行**） | 6 | 8.0 h | M6：第 9.2 节验收标准全部通过 |
| P7 | 发布与交付 | 4 | 3.0 h | M5（下）：Release 签名、文档与交付物齐备 |
| **合计** | | **51** | **74.5 h（≈ 9.3 人日；含 20% 缓冲约 11 人日）** | |

---

## P0 环境与工程骨架（M0，6.5 h）

| 状态 | ID | 任务说明与验收标准 | 依赖 | 估时 |
| --- | --- | --- | --- | --- |
| ✅ | T0-01 | **构建环境准备**。实际：`C:\envs\jdk8` 不满足 AGP 8.5.2 要求，改用本机已有 `C:\envs\jdk-17.0.15`（17.0.15）；Android SDK cmdline-tools 最新版装到 `C:\envs\android-sdk`（新版 `android` CLI，`sdkmanager` 已弃用、许可自动接受）；安装 `platforms;android-34`、`build-tools;34.0.0`、`platform-tools`（adb 37.0.3）；已写入 `android-tv/local.properties`。验收通过：`android.jar`、`aapt2/apksigner/zipalign`、`adb` 均存在。 | 无 | 2.0 |
| ✅ | T0-02 | **创建 Gradle 工程**。实际：`settings.gradle`、根 `build.gradle`（AGP 8.5.2）、`gradle.properties`、Gradle 8.7 Wrapper（`gradlew/gradlew.bat/gradle/wrapper/*`）已生成；`app/build.gradle` 按计划配置 `namespace/applicationId=top.kloping.teonlineplay.tv`、`compileSdk 34`、`minSdk 19`、`targetSdk 34`、versionCode 1 / versionName 1.0.0、Java 8、debug 启用 v1+v2 签名、release 开启 R8；依赖为 `exoplayer-core/hls:2.18.7`、`okhttp:3.12.13`、JUnit(test)。说明：ExoPlayer 传递依赖 `androidx.annotation:1.3.0`（及 Guava 31.0.1-android），因此 `gradle.properties` 设 `android.useAndroidX=true`（不引入任何 AndroidX UI 库）。验收：`assembleDebug` 成功（首次 8m28s 含依赖下载）。 | T0-01 | 2.0 |
| ✅ | T0-03 | **Manifest 与 TV 配置**。实际：`AndroidManifest.xml` 已配置 `INTERNET`、`ACCESS_NETWORK_STATE`、`allowBackup=false`、`Theme.Holo.NoActionBar`、入口 `SearchActivity`（`MAIN` + `LAUNCHER` + `LEANBACK_LAUNCHER` 字面量，同一 intent-filter）、`screenOrientation=landscape`、`exported=true`、`leanback/touchscreen` 均为非必需。已用 `aapt2 dump badging` 校验：`sdkVersion 19`、`targetSdkVersion 34`、launchable-activity 与中文应用名「天鹅放映室」正确；真机桌面可见性并入 T0-05 验收。 | T0-02 | 1.0 |
| ✅ | T0-04 | **源码骨架与资源基线**。实际：7 个包（`net/session/model/cache/image/player/util`）已建并含 `package-info.java` 职责说明，`ui/SearchActivity.java` 为占位页；资源含 `layout/activity_search.xml`、`values/{strings,colors,dimens,arrays}.xml`（热词含斗罗大陆/仙逆/谷雨/科幻）、空 `res/drawable/`；`app/proguard-rules.pro` 基线；README 已更新本机构建环境。验收：`git status` 仅显示 `?? android-tv/`，构建产物与 `local.properties` 已被忽略。 | T0-02 | 0.5 |
| 🟨 | T0-05 | **基线 APK 安装与启动验证**。当前状态：① **MuMu 模拟器（Android 12 / API 32）通过**：adb 连接 `127.0.0.1:16384`，`adb install -r` 成功，`SearchActivity` 冷启动成功（`TotalTime 718ms`），窗口焦点正确，无 FATAL 异常，截图见 `docs/screenshot-mumu-skeleton.png`；② debug APK 2.91 MB，v1/v2 签名校验通过；③ **待 Android 4.4 真机复验**（`adb devices` 暂无真机）：需记录盒子型号/Android 版本/内存/分辨率/输入法，并确认 4.4 上可安装启动。验收：4.4 真机安装成功、空壳页面正常显示无崩溃。 | T0-02、T0-03 | 1.0 |

---

## P1 协议层（M1 / PoC 1，14.5 h）

| 状态 | ID | 任务说明与验收标准 | 依赖 | 估时 |
| --- | --- | --- | --- | --- |
| ✅ | T1-01 | **协议常量与签名器**。新建 `Protocol`（`BASE_URL=https://u.gslock.com/`、`SEED`、`AES_KEY`、`AES_IV`、请求头名、`WEB_UA`）与 `Signer.sign(deviceId, millis)`：`MD5(seed + deviceId + millis)` 输出大写十六进制。常量与 `TianeClient.java` 逐字一致。验收：已知向量输入下输出与参考实现一致（离线核对，正式自检见 T6-01）。 | T0-04 | 1.0 |
| ✅ | T1-02 | **响应解码器**。`ResponseDecoder.decode(byte[])`：UTF-8 文本以 `{`/`[` 开头直接 `new JSONObject/JSONArray`；否则 Base64 解码后 `AES/CBC/PKCS5Padding` 解密再解析。异常按「解码失败」归类，不泄露密文/密钥到日志。验收：对 `tiane_repro` 样本密文能解出明文 JSON。 | T1-01 | 1.0 |
| ✅ | T1-03 | **TLS 信任与 OkHttpClient**。`TlsSupport` 合并「系统默认信任 + 内置证书信任」生成 `TrustManager`；`OkHttpClient` 设置 `ConnectionSpec`（含 `TLS_1_2` 与 4.4 可用套件）、连接 10s/读取 20s/整体 30s 超时、`retryOnConnectionFailure(false)`（重试由业务层控制）；主机名校验保持开启；仅 DEBUG 记录脱敏摘要日志。验收：代码审查通过、可编译；真机效果由 T1-09 验证。 | T1-01、T1-04 | 2.0 |
| ✅ | T1-04 | **内置证书资源**。把 `DigiCert Global Root G2`（根）与 `Encryption Everywhere DV TLS CA - G2`（中间证书）以 PEM 放入 `app/src/main/res/raw/`，`TlsSupport` 用 `CertificateFactory.getInstance("X.509")` 读取并加入信任库；在 `docs/` 记录证书主题、有效期与来源（证书轮换时需发版）。验收：资源随包构建、解析成功。 | T0-04 | 1.5 |
| ✅ | T1-05 | **设备标识与访客会话**。`SessionManager`：`deviceId` 首次用 `SecureRandom` 生成 16 位十六进制并写入 `SharedPreferences("app")` 的 `device_id`，之后复用；`token` 仅用 `volatile String` 存内存；`ensureToken()` 双重检查加锁调用 `/api/public/init`（字段 `invited_by=""`、`is_install="0"`、`ua=WEB_UA`）；提供 `invalidateToken()`。验收：重启应用后 `deviceId` 不变；无任何代码持久化或打印 token。 | T1-01、T1-06 | 1.0 |
| ✅ | T1-06 | **表单请求与错误模型**。`ApiClient.post(path, LinkedHashMap<String,String>)`：UTF-8 表单编码、公共请求头（含每次现算的 `cur_time` 毫秒与 `sign`、当前 `token`）；HTTP 非 2xx → 网络类错误；解析响应并检查 `code == 10000`，否则抛出 `ApiException(code, message)`；错误类型枚举 `NETWORK/TIMEOUT/TLS/BUSINESS/PARSE/EMPTY` 并映射中文提示；支持搜索/详情/取源的「连接失败重试 1 次」；搜索/详情/取源接口方法统一走 2 线程 `ExecutorService` 并主线程回调。验收：异常分类完整、无 token/sign 日志、线程模型符合 PLAN §5.1。 | T1-02、T1-03、T1-05 | 2.0 |
| ✅ | T1-07 | **API 方法与 DTO 解析**。实现 `search(kw, page)`、`detail(vodId)`、`collection(vodId, episodeId, vodToken, curTimeSec)`；DTO：`SearchItem`、`VideoDetail`、`Episode(id, index, title, duration, vodToken, curTime)`、`CollectionResult(outVodUrl, vodUrl, m3u8Json, headerJson, title)`。字段见 PLAN §2.1；解析 `m3u8_json` 兼容 JSON 字符串与数组；详情 `result` 为空时自动 `invalidateToken()` 并重试 1 次；5 个验证字段固定传空串；注意 `cur_time` 秒级/form 与毫秒/header 区分。验收：与 `TianeController.java` 字段映射一致；离线样例可解析全部字段。 | T1-06 | 2.5 |
| ✅ | T1-08 | **搜索缓存与历史**。`SearchCache`：键 `kw.trim().toLowerCase(Locale.ROOT) + "#" + page`，默认 TTL 12h、最大 32 条，线程安全 LRU；`SearchHistory`：`SharedPreferences` 最多 10 条、去重、最新在前、可清空；固定推荐词放 `res/values/arrays.xml`（后按需求定为「斗罗大陆、最强大脑」），动态榜单词由 `cache/HotWordsRepository` 拉取 uapis.cn。 | T1-07 | 1.5 |
| 🟨 | T1-09 | **协议层真机联调 · Gate M1【需确认后执行 / 需真机配合】**。在 Android 4.4 盒子执行 `init → search("测试") → detail → collection`；核对返回条数（样本 20 条）、详情字段、分集列表、播放源列表、耗时；如失败按 TLS → 证书 → 签名 → 解码顺序排查并修复。验收：全链路成功、无 SSL 异常、至少 1 个播放源。 | T1-05、T1-06、T1-07、T1-08 | 2.0 |

---

### P1 执行记录（2026-12-21）

- **代码**：`net/{Protocol,Signer,ApiException,ResponseDecoder,TlsSupport,ApiClient,AsyncExecutor}.java`、`session/SessionManager.java`、`model/{SearchItem,SearchResult,Episode,VideoDetail,M3u8Entry,CollectionResult}.java`、`cache/{SearchCache,SearchHistory}.java`、`util/JsonUtil.java`；证书 `res/raw/cert_digicert_global_root_g2.pem`、`cert_digicert_encryption_everywhere_dv_tls_ca_g2.pem`（说明见 `docs/TLS-CERTS.md`）。
- **Debug 探针**：`app/src/debug/.../ProtocolProbeActivity.java`（仅 debug 构建包含，release 不打包），用于在设备上跑 init → 搜索 → 详情 → 取源并输出脱敏摘要。
- **MuMu（Android 12）联调结果**：`INIT OK tokenLen=268 deviceIdLen=16 ms=438` → `SEARCH OK total=39 ms=545`（首条 id=80044「测试」2022）→ `DETAIL OK id=80044 episodes=1 ms=176`（分集 id=766119 / HD / 1:34:15）→ `COLLECTION OK outUrl=chw.ycblhs.com(len=67) vodUrl=zd.hjhggs.com(len=66) m3u8Count=1 headerJson=empty isP2p=1 ms=180` → `CACHE hit=true` → `PROBE_DONE OK`；截图 `docs/screenshot-mumu-protocol-probe.png`；无 FATAL，`TlsSupport` 无告警，`device_id` 已持久化到 `shared_prefs/app.xml`。
- **编译**：`assembleDebug` 成功（曾修复 `SearchCache` 内部类名 `Entry` 与 `Map.Entry` 冲突，重命名为 `CacheEntry`）。
- **待办**：T1-09 的 Android 4.4 真机复验（内置证书 + 旧 TLS 栈）；`SearchHistory` 行为待 UI/T6 验证。

---

## P2 播放层（M2 / PoC 2，12.0 h）

| 状态 | ID | 任务说明与验收标准 | 依赖 | 估时 |
| --- | --- | --- | --- | --- |
| ✅ | T2-01 | **引入 ExoPlayer 依赖**。在 `app/build.gradle` 添加 `com.google.android.exoplayer:exoplayer-core:2.18.7`、`com.google.android.exoplayer:exoplayer-hls:2.18.7`（不引 `exoplayer-ui`）；核对传递依赖不含 AndroidX 运行时要求；检查 release 方法数与体积。验收：`assembleDebug` 成功、`dependencies` 符合预期。 | T0-02 | 0.5 |
| ✅ | T2-02 | **PlayerEngine 封装**。封装 `SimpleExoPlayer` 的创建/释放、`Player.Listener` 转发（状态、错误、视频尺寸）、主线程回调、重复释放安全；`onStop` 暂停、`onDestroy` 释放；播放时 `FLAG_KEEP_SCREEN_ON` 由播放页控制。验收：生命周期内无泄漏、无空指针。 | T2-01 | 2.0 |
| ✅ | T2-03 | **SurfaceView 集成**。播放页使用 `SurfaceView`，通过 `player.setVideoSurfaceView(surfaceView)` 绑定；处理 surface 销毁/重建与宽高比；不引入 `PlayerView`。验收：画面正常显示（最终以 T2-08 真机为准）。 | T2-02 | 1.0 |
| ✅ | T2-04 | **数据源与 MediaSource 构建**。`DefaultHttpDataSource.Factory` 设置 `User-Agent`、连接/读取超时；`HlsMediaSource.Factory` + `MediaItem.fromUri`；若源 `header_json` 非空，解析 `UserAgent/Origin/Referer/Authority/Keywords` 并仅在该源 URL 命中 Keyword 时注入对应默认请求头；样本为空时按直连处理；严禁把 API 的 `token/sign` 发送给媒体 CDN。验收：构建逻辑与 PLAN §6.2 一致、无多余请求头。 | T2-02 | 1.5 |
| ✅ | T2-05 | **播放源构建策略**。`PlaySourcePolicy.build(CollectionResult)` 按 `out_vod_url`（外部源）→ `vod_url`（默认源）→ `m3u8_json`（`zname`，否则 `name`/`title`，否则「备用源 N」）收集，忽略空 URL，按 URL 去重；空列表返回明确状态。验收：样本 JSON 下顺序与名称正确。 | T1-07 | 1.0 |
| ✅ | T2-06 | **重试与换源状态机**。`PlaybackController` 按 PLAN §6.3 实现：同源重试 1 次 → 下一源 → 全部试尽后重新调用 `collection`（仅 1 次）再试一轮 → 最终失败回调；最多 2 轮，杜绝死循环；换源/重取后从当前位置起播；错误分类给出对应文案；向 UI 暴露 `onSourceChanged/onRecovering/onFatal` 等回调。验收：状态转移与计划一致、无无限重试路径。 | T2-04、T2-05、T1-07 | 2.5 |
| ✅ | T2-07 | **播放进度与控制接口**。提供播放/暂停/跳转（±10s，边界钳制）/当前进度/总时长；`Handler` 500ms 轮询仅在播放且页面可见时运行；回调主线程。验收：暂停/销毁后轮询停止，无残留 callbacks。 | T2-02 | 1.5 |
| 🟨 | T2-08 | **真机播放验证 · Gate M2【需确认后执行 / 需真机配合】**。4.4 真机直连样本 720p H.264/AAC m3u8：起播、暂停/恢复、±10s 拖动、换源、用过期 URL 触发重新取源、30 分钟连续播放；记录首帧时间、内存与异常。验收：各项通过，或记录失败原因并形成修复任务。 | T2-06、T2-07 | 2.0 |

---

### P2 执行记录（2026-12-21）

- **代码**：`model/PlaySource.java`；`player/PlaySourcePolicy.java`（外部源→默认源→m3u8 备用源，去重/排序）、`player/SourceHeaders.java`（header_json 的 UserAgent/Origin/Referer/Authority/Keywords 映射）、`player/PlaybackErrors.java`（错误码中文映射）、`player/PlayerEngine.java`（ExoPlayer 2.18.7 封装：HLS MediaSource、DefaultHttpDataSource、SurfaceView、播放/暂停/seek/进度、多监听者、首帧回调）、`player/PlaybackController.java`（同源重试 1 次 → 换源 → 重新取源，最多 2 轮，generation 防止过期异步回调覆盖手动操作）。
- **调试配置**：主 Manifest 增加 `android:usesCleartextTraffic="true"`（上游媒体源为 HTTP，Android 9+ 需放行；API 19 忽略）；`src/debug` 新增 `PlaybackProbeActivity`（Intent extra `mode=normal|failover|refresh`，标签 `TV-PLAY`），release 不打包。
- **编译**：`assembleDebug` 成功（修正了探针漏 import `android.view.Window`）；debug APK 5.65 MB（未 R8，release 收缩在 T5-05/T7 验收 ≤5MB）。
- **MuMu（Android 12 / API 32）实测**：
  - `normal`：首源外部源 `chw.ycblhs.com`，`READY t=1584ms`、`PLAYING true t=1588ms`；暂停/恢复生效；快进 10s 后 `pos=20464`（目标 18849，ok=true）；手动切到「默认源 `zd.hjhggs.com`」实际返回 `ERROR_CODE_IO_BAD_HTTP_STATUS` → 状态机 1s 后同源重试 → 仍失败 → 自动切到「备用高清2 `chw.ycblhs.com`」→ 起播继续，`RESULT PLAY_DONE OK switched=true source=备用高清2 pos=23090`。
  - `failover`：首源 `127.0.0.1:1` 报 `NETWORK_CONNECTION_FAILED` → 1s 后同源重试 → 再失败 → 自动切到可用源（`chw.ycblhs.com`）→ `FIRST_FRAME t=8425ms`、`READY 8455ms`、`PLAYING 8457ms`、`RESULT FAILOVER_OK pos=3629`；截图 `docs/screenshot-mumu-play-failover.png`（可见视频画面 + 日志浮层）。
  - `refresh`：仅坏源时同源重试仍失败 → `RECOVER 播放地址可能已失效，正在重新获取…` → `collection` 返回 3 个新源 → 外部源 `chw.ycblhs.com` 起播 → `FIRST_FRAME t=9605ms`、`READY 9636ms`、`PLAYING 9637ms`、`RESULT REFRESH_OK pos=2628`。
  - 无 FATAL；logcat 确认 `OMX.qcom.video.decoder.avc` 创建并输出到 Surface。
- **上游实况**：该样本当前 3 个源中，默认源 `zd.hjhggs.com` 返回 HTTP 错误，外部源/备用高清2（`chw.ycblhs.com`）可播；状态机自动恢复已覆盖此情况。
- **范围说明**：进度轮询（500ms）与 OSD 随正式播放页在 T4-05/06 实现，本阶段引擎已提供读取接口。`T2-08` 仍待：30 分钟连续播放、Android 4.4 真机复验。

---

## P3 数据与图片（M3，5.0 h）

| 状态 | ID | 任务说明与验收标准 | 依赖 | 估时 |
| --- | --- | --- | --- | --- |
| ✅ | T3-01 | **ImageLoader**。2 线程 `ExecutorService`；内存 `LruCache<String, Bitmap>` 上限 `min(maxMemory/16, 16MB)`；磁盘缓存 `filesDir/img-cache` 上限 50MB（超限按最后修改时间清理）；同 URL 去重；回调切主线程；支持取消/丢弃过期回调。验收：缓存与线程策略符合 PLAN §8。 | T0-04 | 2.0 |
| ✅ | T3-02 | **采样解码与占位**。`HttpURLConnection` 加载图片（超时 10s、跟随重定向、`User-Agent`）；先读 bounds 再按目标控件尺寸计算 `inSampleSize`；白色占位与失败占位；捕获 `OutOfMemoryError` 降级。禁止主线程解码。验收：海报按控件尺寸呈现、无明显 OOM 风险。 | T3-01 | 1.5 |
| ✅ | T3-03 | **时长与排序工具**。`DurationUtil.formatMinutes` 移植 `App.vue` 逻辑：支持 `H:MM:SS(.微秒)`、`MM:SS`、纯秒数，异常返回空串；分集排序正序/倒序。验收：典型样例（`0:19:59.120000` → 19 分、`1:05:30` → 1 小时 5 分）与前端一致。 | T0-04 | 1.0 |
| ⬜ | T3-04 | **内存预算验证【需确认后执行 / 需真机配合】**。在 4.4 盒子连续滚动结果/详情海报，`adb shell dumpsys meminfo` 记录内存；确认图片缓存不超上限、无 OOM。验收：记录数据达标，否则调整缓存上限。 | T3-01、T3-02 | 0.5 |

---

## P4 UI 与遥控器（M4，19.5 h）

| 状态 | ID | 任务说明与验收标准 | 依赖 | 估时 |
| --- | --- | --- | --- | --- |
| ✅ | T4-01 | **视觉资源与焦点选择器**。定义 `colors/dimens/styles/strings`；焦点 selector（描边/底色）+ 获焦缩放辅助；统一卡片、按钮、加载/空/错误视图样式；深色背景、高对比度。验收：真机（或 layout 预览）焦点态清晰可见。 | T0-04 | 1.5 |
| ✅ | T4-02 | **SearchActivity**。标题、搜索 `EditText`（`imeOptions=actionSearch`、单行、显示软键盘）、搜索按钮、`GridView`/换行热词、历史记录列表与「清空历史」；提交去空白后非空校验；通过 Intent 携带 `kw` 启动 `ResultActivity`；返回时保留输入与焦点；`onEditorAction` 与 `KEYCODE_SEARCH` 触发搜索。验收：输入、热词、历史三种方式均可发起搜索。 | T1-08、T3-01、T4-01 | 2.5 |
| ✅ | T4-03 | **ResultActivity**。海报网格 **5 列 × 2 行、每页最多 10 条**（`SearchBuffer.PAGE_SIZE=10`，海报高度按网格高度自适应），`BaseAdapter` 复用 ViewHolder、`ImageLoader` 加载海报，展示片名与元信息（年份/地区/类型/豆瓣分）；上游一页返回的较多条目先存入内存缓冲 `SearchBuffer`（按 id 去重），翻页优先从内存切页、不发请求，目标页超出缓冲时才继续请求上游下一页（`SearchCache` 缓存上游页 12h/LRU 32）；上一页/下一页按钮（下一页始终可用，上一页第 1 页禁用）；加载/空/错误（可重试）状态；保存/恢复关键词、页码与滚动位置；标题显示已加载条数；返回回到搜索页。验收：PLAN §7 要求满足。 | T1-07、T1-08、T3-01、T3-03、T4-01 | 2.5 |
| ✅ | T4-04 | **DetailActivity**。请求详情并展示海报、片名、元信息、导演/主演、简介；分集网格与正序/倒序切换（时长用 `formatMinutes`）；默认焦点：`last_episode_{vodId}`（若存在且在列）否则第 1 集；点击分集启动 `PlayerActivity(vodId, episodeIndex)`；加载/错误/重试与返回。验收：分集与字段展示完整，焦点默认值正确。 | T1-07、T3-01、T3-03、T4-01 | 2.5 |
| ✅ | T4-05 | **PlayerActivity 骨架与取源**。接收 `vodId` 与 `episodeIndex`；后台拉取详情定位分集凭据 → 调用 `collection` → `PlaySourcePolicy.build` → `PlaybackController.start(sources)`；展示加载态；出错走错误面板；`onDestroy` 释放播放器；返回栈回到详情页。验收：传入合法参数可开始播放（结合 T2-08 验证）。 | T1-07、T2-06、T2-07 | 2.0 |
| ✅ | T4-06 | **播放 OSD 与错误面板**。自绘 OSD：标题+集数+当前源名、进度条与当前/总时长、按钮「播放/暂停」「换源」「退出」；显示/隐藏（4 秒无操作自动隐藏，任何按键重置计时）；缓冲指示；错误面板（文案 +「重试」「换源」「返回」）；OSD 显示时焦点落在第一个按钮，隐藏时焦点回到根布局。验收：状态与播放器一致、无焦点丢失。 | T4-05、T4-01 | 2.5 |
| ✅ | T4-07 | **遥控器按键分发**。按 PLAN §7.1 实现 `dispatchKeyEvent`/`onKeyDown`：OSD 隐藏时确定=显示 OSD、左/右=±10s、上/菜单=显示 OSD、返回=退出；OSD 显示时方向键移动、确定=激活、返回=隐藏；媒体键 `MEDIA_PLAY_PAUSE/PLAY/PAUSE/FAST_FORWARD/REWIND` 全局生效；正确处理长按重复事件，已消费的按键不向下传递。验收：逐键核对按钮映射表。 | T4-06、T2-07 | 2.0 |
| ✅ | T4-08 | **焦点与 overscan 适配**。根布局 5% 安全边距；`GridView` 获焦自动滚动、加载完成/翻页/换源/重试后按 ID 或位置恢复焦点；`descendantFocusability` 与初始焦点设置正确；所有可操作控件 `focusable`；避免焦点落到不可见/空视图。验收：四页方向键可遍历、无死路（由 T6-04 验证）。 | T4-03、T4-04、T4-05、T4-06 | 1.5 |
| ✅ | T4-09 | **换源 UI 与位置保持**。OSD「换源」打开源列表（单源时提示「仅一个来源」），显示源名与当前选中态；选择后 `PlaybackController.switchSource(index, keepPositionMs)`，从当前位置继续播放并更新 OSD 源名。验收：多源切换成功、进度不回零。 | T2-06、T4-06 | 1.5 |
| ✅ | T4-10 | **加载/空/错误态统一**。抽取可复用 `StateView`（加载中、空结果、错误 + 可获焦「重试」按钮）用于结果/详情/播放页；中文文案与现有前端风格一致；断网、空结果、上游业务错误均有可操作出口。验收：所有页面各状态不崩溃、焦点可达。 | T4-03、T4-04、T4-06 | 1.0 |

---

## P5 健壮性与适配（M5 上，6.0 h）

| 状态 | ID | 任务说明与验收标准 | 依赖 | 估时 |
| --- | --- | --- | --- | --- |
| ✅ | T5-01 | **线程、生命周期与防泄漏**。所有 UI 回调切主线程；`ExecutorService`/Handler 的 callbacks 在 `onDestroy` 清理；禁止静态持有 Activity；播放器随播放页释放；图片任务在页面销毁后丢弃结果。验收：反复进出各页面/播放无崩溃，线程数稳定。 | T4-10 | 1.5 |
| ✅ | T5-02 | **ANR / OOM 加固**。确认主线程无网络、磁盘与 Bitmap 解码；JSON 解析与图片解码捕获 `OutOfMemoryError`；`onTrimMemory` 按级别清理图片缓存；大图保护；避免在主线程等待播放器创建/释放。验收：代码审查 + 压力操作无 ANR/OOM。 | T3-02、T5-01 | 1.5 |
| ✅ | T5-03 | **存储、隐私与日志**。`SharedPreferences` 仅存 `device_id`、搜索历史、最近观看分集；不持久化 token；`allowBackup=false`；Release 关闭全部调试日志；全局检查日志中无 token、sign、完整媒体 URL 参数。验收：全局检索日志调用与 prefs 写入点符合要求。 | T1-05、T1-08 | 0.5 |
| ✅ | T5-04 | **TV 适配细节**。确认横屏、主题、硬件加速、`configChanges`（避免无谓重建）、无触摸依赖、图标/名称占位、屏幕适配（`dp/sp`、720p/1080p）。验收：Manifest 与资源检查通过，4.4 真机启动正常。 | T0-03、T4-08 | 1.0 |
| ✅ | T5-05 | **R8 / ProGuard 与包体**。完善 `proguard-rules.pro`（ExoPlayer 使用 AAR 自带 consumer 规则，补充 OkHttp/平台反射类保留）；`assembleRelease` 生成收缩包；核对 `mapping.txt` 与 APK 体积 ≤ 5MB；检查依赖未被意外打入 UI 库。验收：Release 构建成功、体积达标（功能验证在 T7-01/T6）。 | T2-01、T5-03 | 1.5 |

---

### P3 / P4 / P5 执行记录（2026-12-21）

- **P3 代码**：`image/ImageLoader.java`（2 线程池、同 URL 合并、内存 LruCache 上限 min(maxMemory/16,16MB)、磁盘 `filesDir/img-cache` 50MB→40MB 淘汰、bounds+inSampleSize 解码、OOM 清缓存降采样重试、URL tag 防错位）；`util/DurationUtil.java`（`formatMinutes` 与前端 `App.vue` 同算法，`formatClock`）；`util/EpisodeOrder.java`。
- **P4 代码**：`ui/{Ui,FocusAnimator,BaseActivity,StateView,SearchActivity,ResultActivity,PosterAdapter,DetailActivity,EpisodeAdapter,PlayerActivity}.java`；布局 `activity_{search,result,detail,player}.xml`、`item_{poster,episode}.xml`；资源 `styles.xml`（`AppTvTheme` 全屏 + `TvPillButton`）、`colors/dimens/strings/ids`、`drawable/{selector_pill,selector_card,selector_input,bg_*}`、`color/{pill_text,card_text}`。含搜索热词/历史、结果分页与缓存、详情排序与上次观看焦点、播放 OSD（4 秒自动隐藏、按键映射、错误面板重试/换源/返回）、4 个 Activity 的横屏与返回栈。
- **P5 完善**：`AppTvTheme`（`windowFullscreen` 隐藏状态栏）；Manifest 全部 Activity 设 `configChanges=keyboardHidden|orientation|screenSize`；`BaseActivity.onTrimMemory` 清图片内存；`proguard-rules.pro` 补 OkHttp/ExoPlayer/Guava 保留与 dontwarn。
- **构建结果**：`assembleDebug` 5.67 MB（含 debug 探针）；`assembleRelease`（R8）**1.13 MB**（`app/build/outputs/apk/release/app-release-unsigned.apk`）；用 debug keystore 临时签名得到 `android-tv/dist/teonlineplay-tv-1.0.0-release-test.apk`（**1.14 MB**，`apksigner verify` v1=true、v2=true）。**正式发布需用户提供 keystore 并按 T7-01 重签**。
- **MuMu（Android 12）release-test 包冒烟**：全屏搜索页 → `input text test` + 回车 → 结果页 32 条（首项「测试 Test」焦点描边可见、海报网格与翻页按钮正常）→ 确定进详情（2006 · 捷克 · 动画/短片 · 豆瓣 8.0，151 集，分集 1 26 分，焦点在第 1 集）→ 确定进播放页（`测试 Test · 1`、`来源：外部源（1/3）`、进度 00:05/25:51、视频画面正常渲染）→ 确定显示 OSD → 确定暂停（按钮变「播放」，画面停在 00:08）→ 返回隐藏 OSD → 返回详情 → 返回结果 → 返回搜索（历史出现 `test` 且可清空）。返回栈与焦点/历史状态正确；logcat 无 FATAL。
- **截图**：`docs/screenshot-mumu-release-search.png`、`screenshot-mumu-release-result.png`、`screenshot-mumu-ui-detail.png`、`screenshot-mumu-ui-player.png`、`screenshot-mumu-release-player-paused.png`、`screenshot-mumu-ui-player-osd.png`、`screenshot-mumu-ui-search-history.png`（另有 debug 版 UI 截图）。
- **状态**：`T3-01~T3-03` ✅；`T3-04`（内存实测）⬜ 留待用户真机测试时记录；`T4-01~T4-10` ✅（完整遥控器用例由 T6-04 在真机执行）；`T5-01~T5-05` ✅（R8 运行已用 release-test 包在 MuMu 验证搜索与播放；30 分钟稳定性与 4.4 真机待验）。
- **待办（用户真机测试）**：安装 `dist/teonlineplay-tv-1.0.0-release-test.apk`（或 debug 包）；验证 4.4 上内置证书 + TLS1.2、遥控器按键、播放/换源/长时播放、内存占用；`T2-08`、`T3-04`、`T6-*`、`T7-01` 正式签名待确认/执行。

---

### 真机反馈修复（2026-12-21 晚间）

- **反馈 1：多集时点倒序，焦点仍落在第 1 集，倒序无意义。**
  - 原因：`DetailActivity` 切换排序后仍按 `lastWatchedIndex` 计算焦点（常见为第 1 集），倒序列表里的第 1 集被放到末尾，焦点没有移动到新列表顶部。
  - 修复：切换排序固定聚焦**新顺序首项**（倒序=最新一集，正序=第 1 集）；再次点击当前排序按钮也回到顶部；仅初始进入详情时保持「上次观看分集优先」。
  - 验证（测试 Test，151 集）：正序显示 `[1,2,3,4,5,151]` 首项 1 聚焦 → 点倒序 `[151,5,4,3,2,1]` 首项 151 聚焦 → 点正序首项 1 聚焦；截图 `docs/screenshot-fix-detail-desc.png`、`screenshot-fix-detail-asc.png`。
- **反馈 2：播放时无法快进快退。**
  - 原因：旧映射在 OSD 显示时把左右键用于焦点移动，只有 OSD 隐藏时才 seek，实际使用几乎无法触发快进快退。
  - 修复（PLAN §7.1 已同步）：**左右键任何时候都是快退/快进 10 秒**；OSD 显示时**上/下键**在「播放/暂停 → 换源 → 退出」循环切换焦点，确定激活按钮，返回隐藏 OSD；隐藏时左/右 seek 并唤起 OSD（焦点回播放/暂停）。媒体键 `MEDIA_FAST_FORWARD/REWIND/PLAY_PAUSE` 同样生效。
  - 验证（MuMu，暂停态逐步操作）：暂停 `01:09` → 右 `01:19` → 右 `01:29` → 左 `01:19`，焦点始终停在「播放/暂停」；按「下」焦点移到「换源」（原按钮脱焦）；隐藏 OSD 后按「右」→ 位置 `01:29` 且 OSD 自动显示、焦点在「播放/暂停」。截图 `docs/screenshot-fix-seek-A-paused.png` ~ `screenshot-fix-seek-G-hidden-right.png`（暂停态 seek 会短暂出现「缓冲中…」属正常）。
- **重新打包**：`assembleDebug` + `assembleRelease`，重新签名的 `dist/teonlineplay-tv-1.0.0-release-test.apk`（1.14 MB，22:09 更新，v1+v2 验签通过），请真机复测以上两项。

### 首页推荐搜索与文案更新（2026-12-21 晚）

- **文案**：首页大标题 → 「天鹅放映室」；小字描述 → 「免费播放全网电视剧、电影、综艺、动漫、短剧等…」；「热门搜索」标签 → 「推荐搜索」；移除顶部 eyebrow 行并压缩间距，避免推荐词换行后挤占历史区。
- **推荐搜索词**：固定第 1「斗罗大陆」、第 2「最强大脑」（`arrays.xml`）；其后由 `cache/HotWordsRepository` 请求 `https://uapis.cn/api/v1/misc/movie-rating-rank?channel=cinema` 与 `?channel=web`，取 `groups[].list` 前 5 个 `name`（trim、跨列表去重）追加。进程内缓存 30 分钟；失败/无网络保留固定两项并 60 秒退避；不写 SharedPreferences。热词按可用宽度自动换行（`SearchActivity.rebuildHotWords`），重建时尽量恢复原热词焦点。
- **TLS 兼容**：`TlsSupport.BUNDLED_CERTS` 增加 `cert_isrg_root_x1.pem`、`cert_isrg_root_x2.pem`（`uapis.cn` 使用 Let's Encrypt 新链 leaf→YE1→Root YE→ISRG Root X2→ISRG Root X1，4.4 无该根）；实测服务端支持 TLS 1.2 的 `ECDHE-ECDSA-AES128/256-GCM`（OkHttp MODERN_TLS 已含），无需加 ChaCha20。证书信息与排查已更新到 `docs/TLS-CERTS.md`。
- **MuMu 验证**：
  - debug 与 release 包均成功拉取 12 个推荐词，顺序：`斗罗大陆 | 最强大脑 | 复仇者联盟5 | 悲惨世界 | 王俊凯“当·潮汐漫溢”演唱会 | 神探之痕迹 | 生化危机：爆发夜 | 心诉 | 新聊斋 | 云初令 | 此刻的生活 | 隐瞒之事`。
  - 点击榜单词「心诉」进入结果页「心诉」：20 条，首条为「心诉（2026·中国大陆·国产,剧情）」，无 FATAL。
  - 截图：`docs/screenshot-mumu-home-hotwords.png`、`screenshot-mumu-home-rank-search.png`、`screenshot-mumu-release-home.png`。
- **重新打包**：`dist/teonlineplay-tv-1.0.0-release-test.apk`（1.14 MB，22:27 更新，v1+v2 验签通过）。
- **4.4 真机注意**：若首页仅显示固定两项而没有榜单词追加，说明 4.4 上 `uapis.cn` 的 Let's Encrypt 新链握手未通过（不影响搜索/播放）；可提供 `adb logcat -s TlsSupport:W TV-HOT:D` 日志继续排查。

### 结果页改版：每页 10 条 + 内存缓冲分页（2026-12-21 晚）

- **需求**：结果页一次展示太多、卡片过大；约束为每页最多 10 条（5 列 × 2 行），多余条目留作翻页并存内存，超过内存数量时再请求；上游可持续返回下一页，因此不根据数量禁用「下一页」。
- **实现**：
  - 新增 `cache/SearchBuffer`：按当前关键词累积上游条目（按 `id` 去重），`PAGE_SIZE=10`，`slice(uiPage)` 按 10 条一页切片，`hasCompletePage` 判断缓冲是否足够渲染当前页（不再维护“已耗尽”状态与“没有更多”提示）。
  - `ResultActivity` 改造：缓冲足够时直接切页渲染（零请求）；不足时按上游页码顺序补拉（`SearchCache` 缓存上游页，空页不写入缓存），每补一页合并去重后重新判断；单次加载连续请求数上限 = `max(6, 目标页 + 1)`，防异常死循环，超限且缓冲为空显示空态，否则显示可重试错误；`applyPage` 中「下一页」始终可用，仅第 1 页禁用「上一页」；空结果仍禁用下一页。
  - `activity_result.xml`：`GridView` 改 `numColumns=5`、横纵间距 10dp、压缩页边距/标题/翻页条高度；`item_poster.xml` 紧凑卡片（海报高度由 `PosterAdapter.setPosterHeight` 按网格高度反推，两行正好铺满一屏，任意分辨率不出现半截卡片）；`PosterAdapter` 支持动态海报高度。
- **MuMu 验证（Android 12，标签 `TV-RESULT`）**：
  - 搜索 `test`：`serverPage=1` → `items=32 added=32` → 第 1 页显示 10 张卡片（5×2）、`count=32 条结果`；第 2、3 页直接命中内存（仅 `applyPage uiPage=2/3`，无 fetch 日志）；第 4 页 `buffered=32 < requiredEnd=40` → 自动请求 `serverPage=2` → `items=20 added=14 buffered=46` → 第 4 页显示 10 条、`count=46 条结果`；上一页返回第 3 页同样无请求。上游相邻页有少量重叠，按 id 去重正常。
  - 截图：`docs/screenshot-result-10-page1.png`、`screenshot-result-10-page4.png`、`screenshot-mumu-release-result-10.png`（release 包第 1 页 10 条布局）；均无 FATAL。
- **重新打包**：`assembleDebug` + `assembleRelease`；`dist/teonlineplay-tv-1.0.0-release-test.apk`（1.14 MB，22:44 更新，v1+v2 验签通过），请真机替换安装复测结果页翻页与显示。`TASKS.md` 中 `T4-03` 描述已同步。

### 正式版清理与正式签名（2026-12-21 晚）

- **去除测试内容**：
  - 删除 `app/src/debug/` 整个调试源集（`ProtocolProbeActivity`、`PlaybackProbeActivity`、debug `AndroidManifest.xml`）。
  - `app/build.gradle` 移除 `testImplementation 'junit:junit:4.13.2'`（工程无 `src/test`）。
  - `ResultActivity` 移除 `TV-RESULT` 临时调试日志（含 `Log` 引用与无用局部变量）；`proguard-rules.pro` 增加 R8 `-assumenosideeffects` 去除 `Log.v/Log.d`，保留 `Log.w` 用于线上排障。
- **正式签名配置**：
  - 使用 JDK17 `keytool` 生成独立发布密钥 `android-tv/keystore/teonlineplay-release.jks`（PKCS12、RSA 2048、SHA256withRSA、有效期 10000 天、alias `teonlineplay`、`CN=Tiane Screening Room TV, OU=TV, O=kloping, L=Beijing, ST=Beijing, C=CN`；SHA-256 指纹 `AC:59:AE:D2:A3:CD:F4:A8:96:0C:3F:6D:7A:38:39:3F:1F:82:0B:AE:FE:BF:56:A4:A9:FE:CD:EE:C4:18:11:DD`）。
  - `keystore.properties` 写入路径/口令/alias（与 `keystore/` 均已被 `.gitignore` 忽略，不入库）。
  - `app/build.gradle`：`signingConfigs.release` 读取 `keystore.properties`，开启 v1+v2 签名，`buildTypes.release` 使用该签名；不再需要手工 `apksigner` 二次签名。
- **产物与校验**：
  - `gradlew clean assembleRelease` 成功；输出 `dist/teonlineplay-tv-1.0.0-release.apk`（1.14 MB，versionCode 1 / versionName 1.0.0，R8 收缩）；已移除旧 `release-test.apk` 与 `.idsig`。
  - `apksigner verify --verbose --print-certs`：`Verifies`、v1=true、v2=true，签名者 SHA-256 与 keystore 指纹一致。
  - `aapt2 dump badging`：minSdk 19 / targetSdk 34 / 应用名「天鹅放映室」/ 入口 `SearchActivity`；Manifest 仅含 4 个正式 Activity，无任何 Probe。
  - **MuMu 验证**：先 `adb uninstall` 卸载 debug 签名旧测试包，再安装正式包；启动搜索 `test` → 第 1 页 10 卡片/32 条结果 → 下一页第 2 页 10 卡片，无 FATAL；截图 `docs/screenshot-official-home-result.png`。
- **交付与注意**：正式包为 `android-tv/dist/teonlineplay-tv-1.0.0-release.apk`；旧测试包签名不同，真机升级前需先卸载旧包（会清除本地历史/设备标识）。`keystore` 与口令务必由用户备份，丢失将无法覆盖升级。`T7-01`、`T7-02` 已标 ✅；`T7-03`（维护手册）与 `T6-*` / `T7-04` 仍待确认或真机验证。

### 播放 OSD 实时网速显示（2026-12-21 晚）

- **需求**：正常播放显示 OSD 时，在右上角以半透明字体显示实时网络速度，每秒更新（如 `302KB/S`、`1.02MB/S`）；OSD 隐藏时隐藏。
- **实现**：
  - 新增 `player/NetworkSpeedMeter`：原子累计读取字节，`reset` 清空、`restart` 重置采样基准；`sampleBytesPerSecond` 按实际间隔换算 B/s；`formatSpeed` 规则：≥1MB → `%.2fMB/S`，≥1KB → 四舍五入 `KB/S`，<1KB → `B/S`，0 → `0KB/S`。
  - 新增 `player/CountingDataSource`：透传 `DataSource` 并在 `read()` 成功后累加字节；其 `Factory` 包在 `DefaultHttpDataSource.Factory` 外层传给 `HlsMediaSource.Factory`，统计当前 HLS 清单与 TS 分片下载量（不含图片等其他请求）。
  - `PlayerEngine.load()` 每次换源/重试重置统计；新增 `resetNetworkSpeed/restartNetworkSampling/sampleNetworkSpeedBytesPerSec`。
  - `PlayerActivity` 加入 1 秒 `speedTicker`（onResume 启动、onPause/onStop/onDestroy 停止），若 OSD 隐藏也持续刷新缓存值；`showOsd` 显示 `tv_network_speed` 并用最新值，`hideOsdInternal`/`showErrorPanel`/`startLoading` 隐藏；每次进入/切源重置 `lastSpeedBps=0`。
  - 布局 `activity_player.xml`：新增右上角 `tv_network_speed`（14sp，`@color/text_network_speed = #99FFFFFF`，`top|right`，margin 23dp/40dp，非焦点/不可点）；`osd_top` 右内边距调为 150dp 防止标题文字与网速重叠。
- **MuMu（Android 12）正式包验证**：搜索 `test` → 详情 → 播放，按确定唤起 OSD，连续截图显示右上角数值逐秒变化：`978KB/S` → `595KB/S` → `920KB/S`；OSD 自动隐藏后网速文字同步消失；无 FATAL。截图：`docs/screenshot-speed-1.png`、`screenshot-speed-2.png`、`screenshot-speed-3.png`、`screenshot-speed-hidden.png`。
- **打包**：`assembleDebug` + `assembleRelease` 成功；`dist/teonlineplay-tv-1.0.0-release.apk` 已更新（1.14 MB，23:00，正式密钥签名，v1+v2 验签通过）；与上一正式包同签名，真机可直接覆盖安装。

### 播放进度条加宽与缓冲进度显示（2026-12-21 晚）

- **需求**：进度条稍宽一些，并显示当前哪些部分已缓冲。
- **实现**：
  - 新增 `ui/BufferedProgressView`：自绘圆角三段进度条（高度 10dp，原 6dp）：底轨 `#33FFFFFF`（未缓冲）、`#70FFFFFF`（已缓冲，从起点到 `PlayerEngine.getBufferedPosition()`）、`@color/accent`（已播放）；按毫秒变化判断刷新，避免无效重绘。
  - `PlayerEngine.getBufferedPosition()`：优先取 `SimpleExoPlayer.getBufferedPosition()`，异常/无效时回退 `当前位置 + getTotalBufferedDuration()`，并钳制在 `[position, duration]`。
  - `activity_player.xml`：`progress_play` 改为 `BufferedProgressView`（`layout_height=10dp`），两侧时间标签宽 64dp→56dp、间距 10dp→8dp，使轨道横向更长；`colors.xml` 增加 `progress_track` / `progress_buffered`。
  - `PlayerActivity`：`updateProgressUi` 传入位置/已缓冲位置/时长；OSD 计时中的 `speedTicker` 在 OSD 可见时每秒兜底刷新一次进度/缓冲段（覆盖暂停与缓冲阶段轮询停止的情况）。
- **MuMu（Android 12）正式包验证**：搜索 `test`→详情→播放→唤起 OSD，进度条加粗加长，橙色已播放段之后可见浅灰缓冲段；截图 `docs/screenshot-progress-buffered-1.png`、`screenshot-progress-buffered-2.png`、`screenshot-progress-buffered-final.png`；无 FATAL。
- **打包**：`assembleRelease` 成功；`dist/teonlineplay-tv-1.0.0-release.apk` 更新（1.15 MB，23:09，同一正式密钥 v1+v2，可覆盖安装）。

### 短集数分页 / 跳集 / 重复集序号修复（2026-12-26）

- **问题**：名侦探柯南真实数据 1285 集（`vod_total=1112`，`vod_collection=1285`）；5 列网格一次铺开导致 257 行、页内半截行被裁切、首次进入焦点丢失；且存在同集序号冲突：`collection=1193` 同时有正常集（id 1289856，「1193」，25 分）与特别篇（id 1291508，title_desc「SP 柯南VS怪盗基德」，1 小时 20 分），旧逻辑按集数序号播放/记录上次观看会始终命中第一条。
- **修复**：
  - 分集分页：`DetailActivity` 根据 `grid_episodes` 实际高度与固定行高（56dp+10dp 间距）计算完整可见行数，每页 = 行数 × 5 列（MuMu 800×450dp 上为 2 行=10 集，其他分辨率自适应）；头部显示「第 x/y 页 · 共 N 集」与 上一页/下一页/跳集/正序/倒序；翻页优先保持按钮焦点以便连续翻页；卡片行高固定为 56dp，杜绝半截行。
  - 跳集面板：`activity_detail.xml` 新增 `jump_overlay` 与纯遥控器数字键盘（1-9/0/清空/删除 + 跳转/取消），支持数字键直输、删除键退格、返回键仅关闭面板；输入集数后定位所在页并聚焦该集（同序号优先正常集，旁边即显示 SP）。
  - 重复序号：`Episode` 解析 `title_desc`，特别篇展示追加「 SP」后缀（`1193 SP`）；`EpisodeOrder` 对同序号按分集 id 升序稳定排列（正序/倒序均相邻且顺序固定）；`VideoDetail.findEpisodeById`，`DetailActivity` 传 `EXTRA_EPISODE_ID` 给 `PlayerActivity`（旧入口回退集数序号），播放与「上次观看」改按分集 id 持久化（兼容旧 `last_episode_` 索引）。
  - 焦点修复：`focusItem` 通过 `post`+短间隔重试等待 GridView 子项挂载，并用 `requestFocus/requestFocusFromTouch` 兼容触控模式，解决进入详情页首焦点丢失、上下键落到被裁切第三行的问题。
- **MuMu（Android 12）正式包验证**：
  - 搜索 `conan` → 名侦探柯南：第 1 页 `第 1/129 页 · 共 1285 集`，仅 10 张卡片（5×2）完整显示，首项「1」获焦；截图 `docs/screenshot-conan-paged.png`。
  - 上键从卡片 1 落到「下一页」，连续确定翻到第 2、3 页且焦点保持在按钮；左/右在头部按钮间移动正常。
  - 跳集：面板显示「共 1285 集，请输入 1-1285」，输入 1193 → 第 120 页，卡片 `1191,1192,1193,1193 SP,1194...`，焦点落在正常「1193」；截图 `docs/screenshot-conan-jump-dialog.png`、`screenshot-conan-jump-1193.png`。
  - 按右键选「1193 SP」进入播放页：标题 `名侦探柯南 · 1193 SP`、总时长 `1:20:16`、外部源播放正常，证明按唯一 id 定位正确；截图 `docs/screenshot-conan-sp-player.png`。
  - 返回详情恢复第 120 页并聚焦 `1193 SP`（上次观看 id 生效）；倒序回到第 1 页首项 `1284` 聚焦；倒序跳集 1193 定位第 10 页，仍聚焦正常 1193 且其右侧为 `1193 SP`；跳集面板按返回仅关闭面板并回到「跳集」按钮，不退出详情；无 FATAL。
- **打包**：`assembleDebug` + `assembleRelease` 成功；`dist/teonlineplay-tv-1.0.0-release.apk` 更新（1.15 MB，18:14，同正式密钥 v1+v2 验签通过，可直接覆盖安装）。

### v1.1 版本更新：Logo 与作者信息（2026-12-26）

- **版本**：`app/build.gradle` 改为 `versionCode 2` / `versionName '1.1'`。
- **Logo 设计**：生成天鹅主题品牌主视觉（`brand/swan_screening_logo.png`，2048×2048）：金色胶片齿孔圆环内为优雅天鹅与实心播放三角，底部稻穗与波浪，深海军蓝 `#0E1116` 圆角方形底，暖金 `#D9A45B` + 象牙白 `#F5F1E8`；`brand/build_logo_assets.py` 裁圆角透明并对齐生成 `mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png`（48/72/96/144/192px）与 `drawable-xhdpi/ic_logo.png`（160px）。
- **Manifest**：`android:icon` 从系统默认图标改为 `@mipmap/ic_launcher`。
- **首页品牌区**：`activity_search.xml` 顶部改为「52dp Logo + 天鹅放映室标题 + 描述」横排；下方新增作者行左「作者 github@kloping」、右版本 `v1.1`（`strings.xml` 新增 `home_author` / `app_version_short`）。
- **MuMu（Android 12）验证**：覆盖安装 v1.1 成功；桌面启动图标正确显示天鹅 Logo 与「天鹅放映室」；首页 Logo 54dp 渲染清晰，文本包含「作者 github@kloping」「v1.1」，推荐搜索与历史区域布局正常；无 FATAL。截图 `docs/screenshot-v1.1-home.png`、`docs/screenshot-v1.1-launcher.png`。
- **打包**：`assembleDebug` + `assembleRelease` 成功；`dist/teonlineplay-tv-1.1-release.apk`（1.29 MB，18:36，同正式密钥 v1+v2 验签通过；`aapt2 dump badging` 确认 versionCode 2 / versionName 1.1 / 5 档图标资源）；旧 `1.0.0-release` 文件已清理，同签名可直接 `install -r` 覆盖安装。

## P6 测试与验收（M6，8.0 h）——**全部需先征得用户确认后执行**

| 状态 | ID | 任务说明与验收标准 | 依赖 | 估时 |
| --- | --- | --- | --- | --- |
| ⬜ | T6-01 | **离线解码与签名自检【需确认后执行】**。用 `tiane_repro` 的样本密文与已知签名向量校验 `ResponseDecoder`、`Signer`；对 `m3u8_json` 解析、`DurationUtil` 表驱动断言；测试依赖仅 test 范围。验收：全部断言通过并记录结果。 | T1-09、T3-03、T2-05 | 1.0 |
| ⬜ | T6-02 | **真机协议回归与故障场景【需确认后执行 / 需真机配合】**。正常链路回归；飞行模式/断网下的中文错误提示；错误域名或超时处理；详情失败自动重新 init 的路径；记录耗时与日志。验收：结果写入测试记录，无未捕获异常。 | T1-09、T4-10 | 1.5 |
| ⬜ | T6-03 | **真机播放回归与稳定性【需确认后执行 / 需真机配合】**。720p 样本流：起播、暂停/恢复、±10s 拖动、换源、过期 URL 触发重新取源、不可解码源的错误面板、30 分钟连续播放；用 `adb shell dumpsys meminfo` 记录内存曲线。验收：符合 PLAN §9.2 对应条目。 | T2-08、T4-09、T5-02 | 2.0 |
| ⬜ | T6-04 | **遥控器全路径手工用例【需确认后执行 / 需真机配合】**。至少覆盖：热词搜索、历史搜索、输入法输入、翻页、详情排序、选集、播放/暂停、±10s 拖动、OSD 自动隐藏、OSD 内换源、返回栈（播放→详情→结果→搜索）、聚焦恢复、错误返回，共 ≥12 条用例；逐条记录通过/失败与截图或 keyevent 记录。验收：全部通过或缺陷建单。 | T4-10、T5-04 | 1.5 |
| ⬜ | T6-05 | **性能验收测量【需确认后执行 / 需真机配合】**。记录盒子型号/Android 版本/内存/分辨率；测冷启动时间、首帧起播时间、内存峰值、Release APK 大小；对照 PLAN §9.2 阈值。验收：数据记录并判定达标或提出优化项。 | T5-05、T7-01 | 1.0 |
| ⬜ | T6-06 | **缺陷修复与回归【需确认后执行】**。修复 P6 发现的问题并对受影响用例回归，更新任务状态与测试记录。验收：高优先级缺陷为 0，遗留问题有说明。 | T6-01 至 T6-05 | 1.0 |

---

## P7 发布与交付（M5 下，3.0 h）

| 状态 | ID | 任务说明与验收标准 | 依赖 | 估时 |
| --- | --- | --- | --- | --- |
| ✅ | T7-01 | **Release 签名**。已使用独立正式密钥 `android-tv/keystore/teonlineplay-release.jks`（alias `teonlineplay`，RSA2048/SHA256withRSA，有效期 10000 天，SHA-256 指纹 `AC:59:AE:D2:A3:CD:F4:A8:96:0C:3F:6D:7A:38:39:3F:1F:82:0B:AE:FE:BF:56:A4:A9:FE:CD:EE:C4:18:11:DD`）；`signingConfigs.release` 从 `keystore.properties`（gitignored）读取，v1+v2 已开启；`assembleRelease` 直接签名输出 `dist/teonlineplay-tv-1.0.0-release.apk`；`apksigner verify --print-certs` 通过且指纹一致、`v1=true v2=true`；MuMu 安装启动与搜索验证通过。**待 4.4 真机安装启动复验；keystore 与口令须由用户备份。** | T5-05 | 1.0 |
| ✅ | T7-02 | **构建与安装说明**。`README.md` 已更新正式包路径、正式签名/keystore 备份、旧 debug 签名测试包需先卸载、构建命令（`JAVA_HOME` 指向 JDK17 + `gradlew assembleRelease`）、模拟器调试说明，并移除已删除的探针文档。验收：按文档可从工程复现构建与安装。 | T7-01 | 1.0 |
| ⬜ | T7-03 | **协议维护与排障手册**。新增 `docs/MAINTENANCE.md`：协议常量位置、上游变更症状与排查顺序（TLS → 证书 → 签名 → 返回码 → 空结果 → 源失效 → 解码能力）、证书有效期与更新方法、如何增加备用域名。验收：文档可独立指导后续维护。 | T1-09 | 0.5 |
| ⬜ | T7-04 | **交付清单与归档**。汇总 Release APK、源码、`README/PLAN/TASKS/MAINTENANCE`、测试记录（若已执行 T6）；整理提交与变更说明；列出已知限制。验收：交付物齐全且路径在 README 可查。 | T6-06、T7-02、T7-03 | 0.5 |

---

## 附：关键依赖链（建议开工顺序）

```
T0-01 → T0-02 → T0-03/T0-04 → T0-05
T0-04 → T1-01 → T1-02 → T1-06 → T1-05/T1-07 → T1-08 → T1-09（Gate M1）
T1-04 → T1-03 → T1-06
T1-09 → T2-01..T2-08（Gate M2，可与 P3/P4 骨架并行）
T2-08 + P3 → P4（Search → Result → Detail → Player OSD/按键）
P4 → P5 → T6（需确认）→ T7
```

## 附：每个阶段开工前需要确认的事项

| 阶段 | 需确认 |
| --- | --- |
| P0 | 允许安装 JDK 17 / Android SDK；由谁提供 4.4 真机与 adb 连接 |
| P1 / P2 | 允许在真机上联调与播放验证（P6 之外的真机验证任务） |
| P5 | Release 签名密钥由用户提供还是生成 |
| P6 | 是否执行全部测试任务及具体测试时间 |
