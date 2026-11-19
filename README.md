# 天鹅放映室

Spring Boot 3 + Vue 3 复现「在线搜索、选集、观看视频」的最小可用项目。
接口与签名逻辑参考 `tiane_repro/tiane_client.py`，数据来自上游公开接口。

## 环境

- Java 21、Maven 3.9+
- Node.js 20+（仅前端开发需要）

## 启动

单端口（后端直接托管已构建的前端）：

```powershell
mvn spring-boot:run
```

打开 <http://localhost:8080/>。仓库已包含 `src/main/resources/static` 构建产物，
修改前端后需要重新构建。

前后端分离开发：

```powershell
# 终端 1
mvn spring-boot:run

# 终端 2
cd frontend
npm install
npm run dev
```

开发页 <http://localhost:5173/>，`/api` 已代理到 8080。

生产构建：

```powershell
cd frontend
npm run build
```

Vite 直接输出到 `src/main/resources/static`，随后重启或刷新后端即可。

## 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/search?kw=测试&page=1` | 搜索，返回上游 `list` |
| GET | `/api/video/{vodId}` | 详情与分集列表 |
| GET | `/api/video/{vodId}/play?episode=1` | 该集的候选播放源 |
| GET | `/api/hls?u={base64url}` | HLS 代理，重写清单并转发分片 |
| GET | `/api/img?u={base64url}` | 封面图同源代理，避免 HTTPS 页面加载 http 图片被拦截 |

`/api/hls` 的 `u` 是目标地址的 Base64URL（无填充）。分片和密钥需加
`raw=true` 原样转发，m3u8 清单不加。代理仅允许 http/https，拒绝内网地址，
重定向最多 5 跳且逐跳校验。

`/api/search` 的响应头 `X-Search-Cache` 为 `HIT` 表示命中内存缓存，`MISS` 表示本次回源。

## 配置

`src/main/resources/application.yml`：

```yaml
tiane:
  base-url: https://u.gslock.com/   # 可换备用域名
  device-id: ""                      # 留空则每次启动随机生成
```

`device-id` 固定后可以复用同一访客会话；token 只保存在内存中，
重启后自动重新初始化。

搜索结果在内存中缓存 12 小时（键为「关键词 + 页码」，忽略关键词大小写），
期间重复搜索同一条件不再请求上游：

```yaml
cache:
  search:
    ttl: 12h          # 支持 12h / 30m / 3600s 写法
    max-entries: 256  # 超出后按 LRU 淘汰
```

## 日志

### 接口访问日志

`AccessLogFilter` 为每个请求打印一行，包含客户端 IP、方法、完整 URL、状态码、耗时、体积与 UA：

```
[access] 127.0.0.1 GET http://localhost:13080/api/search?kw=测试&page=1 -> 200 18ms 1.2KB ua="Mozilla/5.0 ..."
```

代理接口的 `u` 是 Base64URL，日志里会解码后放进 `target=`，否则只有一串不可读的编码：

```
[access] 127.0.0.1 GET /api/hls [target=https://cdn.example.com/index.m3u8] -> 200 35ms 4.1KB
```

- 静态资源（页面、JS、CSS、图标）记为 DEBUG，默认 `info` 级别下不输出；需要时把
  `logging.level.top.kloping.code.teonlineplay.web.AccessLogFilter` 调成 `debug`。
- `app.access-log.enabled: false` 可整体关闭访问日志。
- 客户端 IP 依次取 `X-Forwarded-For`（第一段）→ `X-Real-IP` → `CF-Connecting-IP` → `X-Client-IP`，
  都没有时用 TCP 连接地址；本机 IPv6 回环统一显示为 `127.0.0.1`。

### 代理与上游日志

```
[proxy-hls] 127.0.0.1 playlist https://cdn.example.com/index.m3u8 -> 200 35ms 4.1KB
[proxy-hls] 127.0.0.1 segment https://cdn.example.com/seg-1.ts -> 206 88ms 512.0KB range=bytes=0-
[proxy-img] 127.0.0.1 http://img.example.com/1.jpg -> 200 12ms 45.3KB
[tiane] POST /api/search/result -> HTTP 200 code=10000 128ms 10240B
```

- `playlist` 是会被重写的 m3u8 清单，`segment` 是分片与密钥的原样转发，`range=` 表示播放器的拖动请求。
- 上游返回 4xx/5xx、连接超时、重定向次数超限时额外打印 warn；`TianeException` 统一在
  `ApiExceptionHandler` 里记一条 warn 后再返回 502。

## 说明

- 播放地址与 token 由上游实时下发，可能有时效性；失败时重新选集或重启服务。
- 前端优先使用 `out_vod_url`，其次 `vod_url` 与备用源。
- `tiane_repro` 为协议取证与 Python 参考实现，不参与运行。
- FFmpeg 探测、P2P 播放以及 `official_json` / `jx_json` 解析器分支未实现。
- 仅供学习研究，请遵守数据来源方的服务条款。