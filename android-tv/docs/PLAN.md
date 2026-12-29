# 天鹅放映室 Android TV 单机版 · 实施计划书

| 项目 | 内容 |
| --- | --- |
| 版本 | v1.0 |
| 日期 | 2026-12-21 |
| 目标平台 | Android 4.4（API 19）电视盒子 / Android TV，横屏遥控器操作 |
| 交付形态 | 单个 APK，无后端服务，无外部运行时依赖 |
| 关联代码 | `src/.../tiane/TianeClient.java`、`src/.../web/TianeController.java`、`src/.../web/HlsProxyController.java`、`frontend/src/App.vue`、`tiane_repro/报告.md` |

---

## 1. 背景与目标

现有项目是 Spring Boot 3 + Vue 3 的 Web 放映室，播放依赖浏览器 MSE（hls.js）。而 Android 4.4 的 WebView 内核为 Chromium 30/33，没有完整 MSE，无法运行现有 Web 前端。同时按需求，**不部署任何后端**，TV 端必须单机完成全流程。

**目标**：在 `android-tv/` 子工程交付一个单 APK，在 Android 4.4 盒子上独立完成：

> 搜索关键词 → 结果列表 → 影片详情 → 选集 → 实时获取播放源 → 多源回退 → HLS 播放（含暂停、拖动、换源）

数据面直接访问上游接口 `https://u.gslock.com/` 与上游 HLS CDN；上游可达性已由用户确认。

### 1.1 范围（In Scope）

- 搜索（关键词、热词、历史、分页）、详情与选集、播放源解析、播放与换源
- 客户端内协议实现：公共请求头、MD5 签名、AES-CBC 响应解密、访客 token 生命周期
- 图片加载与二级缓存、搜索缓存与历史
- 遥控器（方向键/确定/返回/菜单/媒体键）全流程操作与焦点管理
- Android 4.4 TLS 1.2 与根证书兼容
- 真机验证、Release 签名（v1+v2）与安装说明

### 1.2 不在范围（Out of Scope，v1）

- 任何服务端程序（包括本仓库现有 Spring Boot 后端）
- 服务端转码、H.265 软解兜底（遇到不支持的编码以「换源 + 明确报错」处理）
- 登录、付费、收藏、下载、字幕/音轨切换、投屏、P2P、自动更新
- WebView 页面套壳
- 局域网手机辅助输入（列入 v2 可选增强）

---

## 2. 已确认事实（2026-12-21 核实）

### 2.1 上游接口（来自现有后端与取证报告）

基础地址：`https://u.gslock.com/`

| 接口 | 方法/编码 | 表单字段 | 关键返回 |
| --- | --- | --- | --- |
| `/api/public/init` | POST form | `invited_by=""`、`is_install="0"`、`ua=<WEB_UA>` | `result.user_info.token` |
| `/api/search/result` | POST form | `kw`、`pn`（页码） | `result[]`（搜索条目，`id` 即 `vod_id`） |
| `/api/video/result` | POST form | `vod_id`、`session_id/sig/nc_token/phone/code` 均空串 | `result` 元数据 + `vod_collection[]`（含 `id`、`collection`、`title`、`duration`、`vod_token`、`cur_time`(秒)） |
| `/api/video/collection` | POST form | `vod_id`、`collection_id`（分集项 `id`，非集数）、`vod_token`、`cur_time`（分集项秒级值）、5 个空验证字段 | `out_vod_url`、`vod_url`、`m3u8_json`、`header_json`、`title` |

公共请求头（每个 POST）：

| Header | 值 |
| --- | --- |
| `Content-Type` | `application/x-www-form-urlencoded` |
| `User-Agent` | `okhttp/4.11.0` |
| `app_id` | `tianeshipin` |
| `package_name` | `com.jumpingball.tth` |
| `version` | `43000` |
| `sys_platform` | `2` |
| `mob_mfr` / `mobmodel` / `sysrelease` | `google` / `Pixel 6` / `12` |
| `channel_code` | `tesp_sp01` |
| `device_id` | 16 位十六进制随机串，持久化后固定复用 |
| `cur_time` | 当前**毫秒**时间戳 |
| `token` | 访客 token，初始化前为空串 |
| `sign` | `MD5(SEED + device_id + cur_time) 大写十六进制` |

- `SEED = "zD9[bM4~sF4~uY2)"`
- 响应解码：UTF-8 文本以 `{` 或 `[` 开头则直接解析 JSON；否则 Base64 解码后按 `AES/CBC/PKCS5Padding` 解密（密钥 32 字节、IV 16 字节，取原值 UTF-8 字节）。
- 业务成功码：`code == 10000`。
- 访客 token 仅存内存；详情接口在无 token 时可能返回空 `result`，失败时重新 `init` 并重试一次。
- 易错点：HTTP 头 `cur_time`（毫秒时间戳）与分集表单 `cur_time`（详情响应下发的秒级值）是两个不同字段，不可混用；`vod_token` 也不同于请求头 `token`。

### 2.2 媒体流（来自取证报告）

- 标准 HLS（清单 `#EXTM3U` 版本 3，`#EXTINF` 分片列表），MPEG-TS 分片，H.264 1280×720 + AAC，样本 561 片，无 `#EXT-X-KEY`、无 DRM。
- 支持普通 GET 与 Range（200/206），可直连；样本 `header_json` 为空串。
- 播放地址带时效签名参数，**每次播放/换集/失败都必须重新请求 `/api/video/collection`**，不复用旧地址。
- 播放源优先级：`out_vod_url`（外部源）→ `vod_url`（默认源）→ `m3u8_json` 各项（取 `zname`，否则 `name`/`title`）；按 URL 去重。

### 2.3 网络与 TLS（本次实测）

- `u.gslock.com:443` 支持 TLS 1.2；实测 `ECDHE-RSA-AES128-GCM-SHA256`、`ECDHE-RSA-AES256-GCM-SHA384`、`ECDHE-RSA-AES128-SHA256` 等 Android 4.4 可用的套件均握手成功。
- 证书链（服务器下发 2 张）：`CN=u.gslock.com` → `Encryption Everywhere DV TLS CA - G2` → 根 `DigiCert Global Root G2`。
- Android 4.4 默认未启用 TLS 1.2，且系统 CA 库为 2013 年版本，可能不包含 `DigiCert Global Root G2`。因此客户端**必须显式启用 TLS 1.2 并在 APK 内置该根证书（及中间证书兜底）**。
- 媒体 CDN 为 HTTP 明文：Android 4.4 默认允许明文，无需额外配置。
- 首页推荐搜索接入 `https://uapis.cn/api/v1/misc/movie-rating-rank?channel=cinema|web`（2026-12-21 实测）：Let's Encrypt 新证书链（leaf → YE1 → Root YE → ISRG Root X2（交叉签名）→ ISRG Root X1），TLS 1.2 下支持 `ECDHE-ECDSA-AES128-GCM-SHA256` 等 4.4 可用套件；Android 4.4 不内置该根证书，APK 已内置 ISRG Root X1/X2。榜单取 `groups[].list` 前 5 个非空 `name`（trim、跨列表去重）；请求失败时仅展示固定前两项。

---

## 3. 技术选型

| 项 | 选型 | 版本 | 理由 |
| --- | --- | --- | --- |
| 平台 | Android framework | minSdk **19** / targetSdk 34 / compileSdk 34 | 覆盖 Android 4.4；compileSdk 取可用的稳定版本 |
| 构建 | Gradle + AGP + JDK | Gradle 8.7 / AGP 8.5.2 / JDK 17 | 支持 `minSdk 19` 与 `compileSdk 34`；如 JDK 17 未安装则补充安装 |
| 语言 | Java（source/target 1.8） | — | 不用 Kotlin（省去 stdlib 体积与运行时）；不使用 `java.time`/Stream/Optional 等新 API |
| 网络 | OkHttp | 3.12.13 | 最后支持 API 9+ 的分支；OkHttp 3.13+ 与 4.x 要求 API 21 |
| JSON | `org.json`（系统内置） | — | 零依赖、体积小；字段少，手写映射即可 |
| 播放器 | `com.google.android.exoplayer:exoplayer-core` + `exoplayer-hls` | 2.18.7 | 最后支持 API 16 的版本；Media3 要求 API 21；协议层自研，兼容与容错优于系统 MediaPlayer；不引 `exoplayer-ui`，自绘 OSD |
| 播放数据源 | `DefaultHttpDataSource`（基于 `HttpURLConnection`） | 随 ExoPlayer | 样本源为 HTTP 直连；`header_json` 非空时通过默认请求属性注入 |
| 图片 | 自研加载器（`HttpURLConnection` + `LruCache` + 磁盘缓存） | — | 避免 Glide 等带来的 AndroidX/体积开销，可精确控制 512MB 盒子内存 |
| UI | framework View：`Activity`、`ListView`/`GridView`、`EditText`、`FrameLayout`、`SurfaceView` | — | 无 AndroidX、无 Leanback；主题用 `Theme.Holo`/`DeviceDefault`（`Theme.Material` 需 API 21） |
| 依赖约束 | 不使用 AndroidX / Jetpack / Compose / Media3 / OkHttp 4.x / Kotlin | — | 保证 4.4 可运行与包体 ≤ 5 MB |

> 不移植 `HlsProxyController` 与 `ImageProxyController`：CORS、混合内容、防盗链 Referer 均为浏览器限制，原生播放器与客户端可直接访问。

---

## 4. 总体架构

```
┌─────────────────────────────── 单 APK（API 19+） ───────────────────────────────┐
│  UI 层（framework View，横屏，遥控器焦点）                                      │
│  SearchActivity → ResultActivity → DetailActivity → PlayerActivity              │
│         │               │                │                 │                    │
│  ┌──────┴───────────────┴────────────────┴─────────────────┴──────────────┐    │
│  │ 业务协调：搜索缓存/历史、详情映射、播放源构建、播放控制状态机            │    │
│  └──────┬───────────────────────────────┬───────────────────────────────┬──┘    │
│         │                               │                               │       │
│  ┌──────┴──────┐                 ┌──────┴──────┐                 ┌──────┴─────┐ │
│  │ net         │                 │ image       │                 │ player     │ │
│  │ ApiClient   │                 │ ImageLoader │                 │ ExoPlayer  │ │
│  │ Signer      │                 │ 内存+磁盘缓存│                 │ 重试/换源  │ │
│  │ ResponseDec │                 │ 采样解码     │                 │ 播放 OSD   │ │
│  │ TlsSupport  │                 └──────┬──────┘                 └──────┬─────┘ │
│  └──────┬──────┘                        │                               │       │
│         │ OkHttp 3.12.13 + 内置证书     │ HttpURLConnection             │ ExoPlayer │
└─────────┼───────────────────────────────┼───────────────────────────────┼───────┘
          ▼                               ▼                               ▼
  https://u.gslock.com/            http 图片 CDN                  上游 HLS CDN（http）
  （init/search/detail/collection）                                （m3u8 + TS 分片）
```

### 4.1 包与职责

| 包 | 职责 | 关键类 |
| --- | --- | --- |
| `net` | 公共头、表单编码、MD5 签名、AES 解码、HTTPS 客户端与信任库、异常映射 | `ApiClient`、`Signer`、`ResponseDecoder`、`TlsSupport`、`ApiException` |
| `session` | 设备 ID 生成与持久化、访客 token 的按需初始化与失效重置 | `SessionManager` |
| `model` | 与上游字段对应的 DTO 与解析 | `SearchItem`、`VideoDetail`、`Episode`、`PlaySource` |
| `cache` | 搜索页结果内存缓冲、上游页 LRU+TTL 缓存、搜索历史 | `SearchBuffer`、`SearchCache`、`SearchHistory` |
| `image` | 异步图片加载、内存/磁盘缓存、采样解码 | `ImageLoader` |
| `player` | 播放器生命周期、MediaSource 构建、失败重试/换源状态机 | `PlayerEngine`、`PlaybackController` |
| `ui` | 四个 Activity、Adapter、焦点与按键分发、播放 OSD | `SearchActivity`、`ResultActivity`、`DetailActivity`、`PlayerActivity`、`PlayerOsd` |
| `util` | JSON 容错、时长格式化、线程/主线程工具 | `JsonUtil`、`DurationUtil`、`Threads` |

### 4.2 数据流

1. 启动：`SessionManager.ensureToken()` 在后台调用 `/api/public/init`，token 仅存内存。
2. 搜索：查 `SearchCache`（键 `kw.toLowerCase() + '#' + page`，TTL 12h，LRU 容量 32），未命中则 POST `/api/search/result`。
3. 详情：POST `/api/video/result`，解析元数据与 `vod_collection`（保留每个分集的 `id`、`collection`、`title`、`duration`、`vod_token`、`cur_time`）。
4. 播放：选中分集 → POST `/api/video/collection` → 构建 `List<PlaySource>` → ExoPlayer 直接播放上游 m3u8。
5. 失败：按第 8 节状态机重试/换源/重新取源；最终失败展示错误面板。

---

## 5. 网络层设计

### 5.1 请求与解码

- 表单使用 UTF-8 URL 编码后以 `application/x-www-form-urlencoded` 提交；OkHttp 3.12.13 不支持 `FormBody`（4.x 才有），手工拼接。
- 每次请求现算 `cur_time`（毫秒）与 `sign`，不复用旧签名；`device_id` 首次生成 16 位 hex 并写入 `SharedPreferences`。
- 响应先按文本判断明文 JSON，否则 Base64 + AES 解密；AES 密钥/IV 常量集中在 `Protocol` 类中，与现有 `TianeClient` 保持一致。
- 业务错误：`code != 10000` → `ApiException(业务码, message)`；详情 `result` 为空视为会话失效 → 重置 token 重试一次。
- 线程模型：网络调用统一走 2 线程 `ExecutorService`，回调切回主线程；同一时刻只允许一个 `ensureToken` 执行（双重检查加锁）；搜索/详情支持取消或丢弃过期回调。
- 超时：连接 10s、读取 20s、整体 30s；搜索/详情/取源各支持 1 次网络重试（仅连接失败，不重试业务错误）。
- 日志：`BuildConfig.DEBUG` 下输出脱敏摘要（URL、业务码、耗时、字节数），Release 关闭；**任何日志不得输出 token、sign、url 签名参数**。

### 5.2 TLS 与信任库

- OkHttp `ConnectionSpec` 明确包含 `TLS_1_2` 及 4.4 可用的现代套件（如 `TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256` 等）；连接 `u.gslock.com` 使用该 spec。
- 信任库 = 系统默认信任 + APK 内置证书（`res/raw` 存放 `DigiCert Global Root G2` 根证书与 `Encryption Everywhere DV TLS CA - G2` 中间证书，PEM 解析为 `X509Certificate`）。通过 `TrustManagerFactory` 生成组合校验，**不采用信任全部证书、不关闭主机名校验**。
- 主机名校验保持开启（`OkHostnameVerifier`）。
- 备用域名：`sys_conf.api_url2` 等响应字段保留解析，但仅当主域名连接失败时按需扩展；新增域名必须同样校验证书。接口域名与证书链需持续关注，过期/变更导致的失败可作为后续版本发版内容。

### 5.3 上游变更的应对

无后端意味着协议常量（域名、seed、AES key/iv、请求头）随 APK 发布。应对：全部集中在 `Protocol` 类；接口返回新字段时解析保持宽松（`opt*` 读取）；`device_id` 固定复用；发版说明中记录协议版本。上游若变更签名/AES 算法，需要发布新版 APK，这是单机架构的固有约束。

---

## 6. 播放层设计

### 6.1 播放源构建

按优先级收集并去重：

1. `out_vod_url` → 名称「外部源」
2. `vod_url` → 名称「默认源」
3. `m3u8_json`（可能是 JSON 字符串或数组）逐项：名称取 `zname`，否则 `name`，否则 `title`，否则「备用源 N」

空 URL 忽略；若列表为空，展示「该分集暂无可用播放地址」。

### 6.2 播放器

- `PlayerEngine` 封装 `SimpleExoPlayer`：创建、`setVideoSurfaceView(SurfaceView)`、`prepare()`、`play()`、`release()`、状态与错误回调。
- `DefaultMediaSourceFactory` 构建 `HlsMediaSource`（或直接 `HlsMediaSource.Factory(dataSourceFactory).createMediaSource(MediaItem.fromUri(url))`）；数据源工厂 `DefaultHttpDataSource.Factory` 设置 `User-Agent` 与连接/读取超时。
- 若所选源 `header_json` 非空：按取证报告映射（`UserAgent` → `User-Agent`，`Origin`/`Referer`/`Authority` 非空时添加；`Keywords` 匹配 URL 时生效），并作为该源的默认请求属性；**不得**把 API 的 `token`/`sign` 发给媒体 CDN。样本源 `header_json` 为空，按直连处理。
- 播放页横屏全屏、`FLAG_KEEP_SCREEN_ON`；`onStop/onDestroy` 释放播放器；切集或退出时立即释放并取消所有回调。
- 不做倍速、字幕与音轨切换；画面按原始宽高比居中（`SurfaceView` 适配或设置 `PlayerView` 不使用）。

### 6.3 失败重试与换源状态机

```
播放某源
  └─ ERROR（网络/HTTP 403/404/5xx/解析/解码）
       ├─ 同一源是否已重试 1 次？──否──► 延迟 1s 重新 prepare 同一源
       ├─ 还有下一个源？──────────是──► 切换到下一个源播放（记录已试集合）
       └─ 全部源已试尽
            ├─ 本轮是否已重新取源？──否──► 重新调用 collection（新时效地址）
            │                              重建源列表，优先未试源，再试一轮
            └─ 是──► 展示错误面板：重试 / 换源 / 返回详情
```

- 任何时刻最多 2 轮「取源 + 全源轮询」，避免无限循环。
- 换源时尽量保持当前播放位置（毫秒），从该位置起播。
- 区分错误类型展示文案：网络不可用、源失效/重新取源失败、编码不支持（解码器初始化失败）、未知错误。
- 拖动/暂停/缓冲状态由 `Player.Listener` 驱动 OSD 与进度轮询（Handler 每 500ms，页面不可见时停止）。

---

## 7. 页面与遥控器交互

| 页面 | 主要内容 | 遥控器行为 |
| --- | --- | --- |
| `SearchActivity` | 标题「天鹅放映室」与小字描述、搜索输入框（EditText，系统输入法）、搜索按钮、推荐搜索（固定第 1 斗罗大陆、第 2 最强大脑，其后追加 uapis.cn cinema/web 榜单各前 5，自动换行）、搜索历史（最多 10 条，可清空） | 默认焦点在输入框/热词；方向键在输入框、按钮、热词、历史间移动；确定触发搜索；输入法 `KEYCODE_SEARCH` 等同搜索 |
| `ResultActivity` | 海报网格 **5 列 × 2 行，每页最多展示 10 条**（卡片高度按网格实际高度自适应，正好铺满 2 行）；片名、年份/地区/类型/豆瓣分；上一页/下一页。“下一页”始终可用：已拉取条目缓存在内存 `SearchBuffer` 中按 10 条一页切分，目标页超出缓冲时自动请求上游下一页并去重追加 | 焦点落在首个结果或上次位置；网格内方向键移动、边缘自动滚动；确定进入详情；返回回到搜索页并保留关键词与页码 |
| `DetailActivity` | 海报、片名、元信息、主演/导演、简介、分集列表与正序/倒序切换。分集按整行分页（每页=可见整行×5列），提供上一页/下一页与「跳集」数字键盘面板（纯遥控器输入集数直达）；同集序号（如正常集与 SP 特别篇）稳定相邻并区分显示，播放按唯一分集 id 定位 | 初始焦点：上次观看分集 id（旧版回退集数序号）或第 1 集；方向键页内选集，上键回翻页按钮，确定进入播放页；返回先关跳集面板再回结果页 |
| `PlayerActivity` | 全屏视频、OSD（标题、集数、三段式进度/缓冲进度条、播放/暂停、换源、退出、右上角半透明实时网速）、缓冲指示、错误面板 | 见下表；返回先关 OSD/退出播放 |

### 7.1 播放页按键映射

| 场景 | 按键 | 行为 |
| --- | --- | --- |
| OSD 隐藏 | 确定 | 显示 OSD（焦点在「播放/暂停」） |
| OSD 隐藏 | 左/右 | 快退/快进 10 秒，并显示 OSD（焦点在「播放/暂停」） |
| OSD 隐藏 | 上/菜单 | 显示 OSD |
| OSD 隐藏 | 返回 | 直接退出播放返回详情 |
| OSD 显示 | 左/右 | 快退/快进 10 秒（焦点保持在当前 OSD 按钮，不移动） |
| OSD 显示 | 上/下 | 在 OSD 按钮（播放暂停 → 换源 → 退出）间循环切换焦点 |
| OSD 显示 | 确定 | 激活当前焦点按钮 |
| OSD 显示 | 返回 | 隐藏 OSD（不退出播放） |
| 任意 | `MEDIA_PLAY_PAUSE` / `MEDIA_PLAY` / `MEDIA_PAUSE` | 播放/暂停 |
| 任意 | `MEDIA_FAST_FORWARD` / `MEDIA_REWIND` | ±10 秒 |
| 任意 | 无操作 4 秒 | OSD 自动隐藏（焦点重置于播放/暂停） |

> 2026-12-21 真机反馈修订：早期方案为「OSD 显示时左右键移动焦点」，导致播放中按左右无法快进快退。现改为**左右键始终快进/快退 10 秒**，OSD 按钮焦点改用**上下键循环切换**。暂停状态下 seek 会经过短暂缓冲（OSD 中央显示「缓冲中…」），位置更新为目标时间。
>
> 2026-12-21 新增网速显示：OSD 显示时右上角以半透明字体（`#99FFFFFF`）显示当前播放流的实时下载速度，每秒刷新一次（如 `978KB/S`、`1.02MB/S`）；OSD 隐藏/错误面板时隐藏。数据由 `player/CountingDataSource` 包装 ExoPlayer `DataSource`，统计 HLS m3u8 与 TS 分片实际读取字节，`NetworkSpeedMeter` 按 1 秒窗口换算速率；不统计图片等其他请求。
>
> 2026-12-21 进度条升级：自绘 `ui/BufferedProgressView`（高 10dp、时间标签收窄至 56dp 使轨道更宽），三段展示：底轨 `#33FFFFFF` 未缓冲、`#70FFFFFF` 已缓冲区间（起点到 `Player.getBufferedPosition()`）、`@color/accent` 已播放进度；随 OSD 500ms 轮询及 1s 兜底刷新缓冲段。

- 「换源」：弹出/切换源列表（≤3 个源时轮转并提示当前源名），保持播放位置。
- 「退出」或 OSD 隐藏时按返回：结束播放并回到详情页。
- 焦点规范：所有可操作项 `focusable`，统一 selector（缩放 + 描边/底色）；请求焦点后调用 `requestFocus()` 与 `smoothScrollToPosition`；数据加载完成、换源、刷新后按 ID 恢复焦点，禁止焦点丢失到根布局。
- 安全区：根布局留 5% 边距，规避电视 overscan；字体与尺寸使用 `dp/sp`，适配 720p 与 1080p；不依赖触摸。
- 横屏锁定：Manifest `screenOrientation="landscape"`；主题使用 `Theme.Holo.NoActionBar`（或 `Theme.DeviceDefault.NoActionBar`），深色背景。
- 启动入口：`CATEGORY_LAUNCHER` 与 `CATEGORY_LEANBACK_LAUNCHER`（常量字符串，4.4 无该常量但无害）同时声明；`android.software.leanback` 与 `android.hardware.touchscreen` 均 `required="false"`。

---

## 8. 图片、缓存与内存预算

| 资源 | 预算/策略 |
| --- | --- |
| 搜索缓存 | `LinkedHashMap` LRU（`accessOrder=true`），最多 32 条，TTL 12h（与现有后端一致），主线程外访问时加锁 |
| 搜索历史 | `SharedPreferences`，最多 10 条，去重，最新在前 |
| 图片内存缓存 | `LruCache<String, Bitmap>`，上限 `min(maxMemory/16, 16MB)`（约 4 ~ 16 MB） |
| 图片磁盘缓存 | `filesDir/img-cache`，上限 50 MB，按最后访问时间淘汰（超过时删除最旧文件） |
| 位图解码 | 先读边界，按目标控件尺寸计算 `inSampleSize`；`RGB_565` 可选；捕获 `OutOfMemoryError` 降级为占位图 |
| 图片线程 | 固定 2 线程 + 主线程回调；列表复用/页面销毁时标记取消并避免回调到已回收 View |
| 播放内存 | ExoPlayer 默认缓冲配置（约数十 MB 级）；只保留当前实例，退出即释放 |
| 线程约束 | 主线程禁止网络、JSON 大文件解析、磁盘与 Bitmap 解码；`Handler` 使用主线程 Looper，避免持有 Activity 长生命周期引用 |
| 目标首屏 | 冷启动进入搜索页 ≤ 6 秒（720p 盒子实测目标，视具体硬件） |

---

## 9. 测试与验收

> 按项目约定：**以下测试任务均需先征得用户确认后再执行**（见 `TASKS.md` P6）。未确认时只完成编码与静态检查。

### 9.1 验证层级

1. **离线自检**：用 `tiane_repro` 的样本密文校验 AES 解码；用已知输入校验签名输出。
2. **真机协议回归**：Android 4.4 盒子上执行 `init → search("测试") → detail(80044) → collection`，核对 TLS 握手、token、字段与源列表。
3. **真机播放回归**：直连播放 720p H.264/AAC 样本流，验证暂停、±10s 拖动、换源、重新取源、异常提示、30 分钟连续播放。
4. **遥控器全路径**：四个页面方向键遍历、焦点可见性、返回栈、OSD 自动隐藏、换源、分页、排序、退出重进。
5. **性能与稳定性**：冷启动、首帧时间、内存峰值、APK 体积、无崩溃/ANR。

### 9.2 验收标准（v1）

- [ ] Android 4.4 真机通过 HTTPS 访问 `u.gslock.com` 全链路成功，无 TLS/证书错误
- [ ] 搜索、分页、详情、选集、播放、换源、返回全流程可由遥控器独立完成
- [ ] 样本 720p H.264/AAC HLS 流可起播、暂停/恢复、前后拖动 ±10 秒、连续播放 30 分钟无崩溃/OOM
- [ ] 播放失败（断网、源失效模拟）能自动重试/换源/重新取源，最终给出可读提示与可操作按钮
- [ ] 任一页面所有可操作元素均可达、焦点高亮可见，无焦点丢失死路
- [ ] 冷启动 ≤ 6 秒、首帧起播 ≤ 8 秒（正常网络与 720p 硬件解码盒子，实测记录为准）
- [ ] Release APK ≤ 5 MB（R8 收缩后，含 v1+v2 签名）
- [ ] Release 日志不输出 token/sign/签名 URL；应用退出后播放器与线程全部释放

### 9.3 兼容性边界

- 硬件解码：H.264 720p + AAC 为目标支持组合；1080p/高码率取决于盒子芯片；H.265/HEVC、4K、AC3/DTS 大概率不可播，仅通过换源或错误提示处理。
- 输入法：若盒子无可用中文输入法，仍可通过热词/历史完成搜索；完整输入由系统键盘或 v2 辅助输入解决。
- 模拟器：ExoPlayer 官方说明 API < 23 的官方模拟器不支持，播放验证以真机 4.4 盒子为准。

---

## 10. 里程碑与估算

| 里程碑 | 内容 | 估算 | 通过门槛 |
| --- | --- | --- | --- |
| M0 工程骨架 | 环境、Gradle 工程、Manifest、基线 APK 在 4.4 真机启动 | 6.5 h | `assembleDebug` 成功且真机可打开 |
| M1 协议层（PoC 1） | TLS + 信任库 + 签名/AES + token + 四个接口，真机联调成功 | 14.5 h | 真机能搜到「测试」并解析详情/分集/源 |
| M2 播放层（PoC 2） | ExoPlayer 直连 HLS + 重试/换源状态机，真机播样本流 | 12 h | 起播、拖动、换源、重新取源通过 |
| M3 数据与图片 | 图片二级缓存、时长/排序工具、内存预算 | 5 h | 列表滚动流畅、无 OOM |
| M4 UI 与遥控器 | 四个页面、焦点体系、OSD、错误/空/加载态 | 19.5 h | 遥控器可完成全流程，焦点无死路 |
| M5 健壮性与交付 | 生命周期、ANR/OOM 加固、R8、Release 签名、安装与维护文档 | 9 h | Release APK 可安装运行且 ≤ 5 MB |
| M6 测试与验收 | 真机回归、性能测量（**需确认后执行**）与缺陷修复 | 8 h | 第 9.2 节全部勾选 |

合计约 **74.5 人时（≈ 9.3 人日）**，含 20% 缓冲约 **11 人日**。其中 M1、M2 为技术风险关口，建议先完成这两步再投入 UI 细化。

---

## 11. 风险与对策

| 风险 | 影响 | 对策 |
| --- | --- | --- |
| Android 4.4 默认 TLS 1.2 未启用 / 根证书缺失 | 接口全部失败 | 显式 `TLS_1_2` 套件 + 内置 DigiCert 根/中间证书信任；已实测服务器支持兼容套件；M1 真机首验 |
| 盒子 ROM 魔改 TLS/JSSE | 同上 | 保留可替换的 `TlsSupport`；必要时改用 Conscrypt（体积增加，作为最后手段） |
| 上游接口/密钥/字段变更 | 功能失效 | 协议常量集中、解析宽松、保留 `sys_conf` 备用域名；提前约定发版排查指引 |
| 播放地址时效过期 | 播放 403/断流 | 每次播放重新取源；失败状态机自动重新 `collection`；限制轮次防死循环 |
| 盒子硬解能力不足（H.265/高码率/AC3） | 无法播放或卡顿 | 优先 H.264 720p 源；多源轮换；明确错误提示；v1 不做转码 |
| 遥控器输入法缺失/难用 | 搜索体验差 | 热词、历史兜底；v2 局域网手机辅助输入 |
| 512 MB 内存盒子 OOM | 崩溃、被系统杀 | 图片缓存硬上限 + 采样解码 + 捕获 OOM；播放器单实例及时释放；旋转/退出清理 |
| 无 Android SDK/Gradle 环境 | 无法构建 | M0 安装 SDK（platform 34、build-tools 34.0.0、platform-tools），使用 Gradle Wrapper |
| ExoPlayer 在 4.4 模拟器不可用 | 无法提前自动化验证 | 以真机盒子为唯一播放验收环境；UI 层可先在模拟器粗测 |
| 客户端协议硬编码被抓包/被滥用 | 合规与稳定性 | 仅学习研究；不公开分享签名密钥说明；控制请求频率；遵守来源方条款 |

---

## 12. 假设与后续可选（v2）

**当前假设**：盒子为横屏 TV、内存 ≥ 512 MB、可安装自签 APK、可访问上游域名；目标片源以 H.264/AAC HLS 为主；用户接受 v1 通过热词/历史/系统输入法完成搜索。

**v2 候选**：局域网手机辅助输入（App 内嵌轻量 HTTP 服务，无外部后端）、播放进度记忆、搜索建议接口（`/api/search/suggest`）、分类/筛选（`/api/search/screen`）、字幕/音轨、本地回环 HLS 代理与 P2P、自动更新检查。以上均不纳入 v1。

---

## 13. 文档关系

- 详细可执行任务、依赖与估时见 [`TASKS.md`](TASKS.md)。
- 现有后端与取证结论分别见仓库根目录 `README.md` 与 `tiane_repro/报告.md`，本计划只引用其结论，不修改原后端代码。
