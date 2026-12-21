# TLS 与内置证书说明（T1-04）

## 为什么需要内置证书

- 上游接口 `https://u.gslock.com/` 当前证书链为：

  ```
  CN=u.gslock.com
    └─ CN=Encryption Everywhere DV TLS CA - G2
         └─ CN=DigiCert Global Root G2（根，服务器不下发）
  ```

- 服务器实际下发 2 张证书（叶子 + 中间证书），客户端需信任根证书 `DigiCert Global Root G2`。
- Android 4.4 内置 CA 库较旧（2013 年版本），可能未包含该根；同时 4.4 默认未启用 TLS 1.2。
  因此客户端在 `TlsSupport` 中：
  1. 用 `ConnectionSpec` 显式限定 `TLS_1_2`（实测服务器支持 `ECDHE-RSA-AES128-GCM-SHA256` 等 4.4 可用套件）；
  2. 信任库 = 系统默认信任 + APK 内置证书（根 + 中间证书兜底），任一路校验通过即可；
  3. 不信任全部证书、不关闭主机名校验。

## 随包证书清单

| 资源文件（`app/src/main/res/raw/`） | 主题 | 签发者 | 有效期（UTC） | SHA-256 指纹 | 用途 |
| --- | --- | --- | --- | --- | --- |
| `cert_digicert_global_root_g2.pem` | `C=US, O=DigiCert Inc, OU=www.digicert.com, CN=DigiCert Global Root G2` | 自签名 | 2013-08-01 12:00:00 ~ **2038-01-15 12:00:00** | `CB:3C:CB:B7:60:31:E5:E0:13:8F:8D:D3:9A:23:F9:DE:47:FF:C3:5E:43:C1:14:4C:EA:27:D4:6A:5A:B1:CB:5F` | 根信任锚（必需） |
| `cert_digicert_encryption_everywhere_dv_tls_ca_g2.pem` | `C=US, O=DigiCert Inc, OU=www.digicert.com, CN=Encryption Everywhere DV TLS CA - G2` | `DigiCert Global Root G2` | 2017-11-27 12:46:40 ~ **2027-11-27 12:46:40** | `B1:AC:8C:FB:18:1B:9C:93:54:E1:77:5F:CB:DF:CF:E7:89:8C:5C:C9:A1:7D:76:31:5B:57:C1:12:EE:E5:52:34` | 中间证书兜底 |
| `cert_isrg_root_x1.pem` | `C=US, O=Internet Security Research Group, CN=ISRG Root X1` | 自签名 | 2015-06-04 11:04:38 ~ **2035-06-04 11:04:38** | `96:BC:EC:06:26:49:76:F3:74:60:77:9A:CF:28:C5:A7:CF:E8:A3:C0:AA:E1:1A:8F:FC:EE:05:C0:BD:DF:08:C6` | `uapis.cn`（首页推荐搜索榜单）根信任锚 |
| `cert_isrg_root_x2.pem` | `C=US, O=Internet Security Research Group, CN=ISRG Root X2` | 自签名 | 2020-09-04 00:00:00 ~ **2040-09-17 16:00:00** | `69:72:9B:8E:15:A8:6E:FC:17:7A:57:AF:B7:17:1D:FC:64:AD:D2:8C:2F:CA:8C:F1:50:7E:34:45:3C:CB:14:70` | `uapis.cn` 链备用根（交叉签名） |

- 根证书来源：DigiCert 官方 `https://cacerts.digicert.com/DigiCertGlobalRootG2.crt.pem`；ISRG 官方 `https://letsencrypt.org/certs/isrgrootx1.pem` 与 `https://letsencrypt.org/certs/isrg-root-x2.pem`（均于 2026-12-21 获取）。
- 中间证书来源：2026-12-21 通过 `openssl s_client -connect u.gslock.com:443 -servername u.gslock.com -showcerts` 从服务器证书链提取。
- 代码引用点：`net/TlsSupport.java` 的 `BUNDLED_CERTS` 数组与 `res/raw` 资源名一一对应。

## 两个 HTTPS 主机与证书链（2026-12-21 实测）

### 1. `u.gslock.com`（影视搜索/详情/播放源接口）

```
CN=u.gslock.com
  └─ Encryption Everywhere DV TLS CA - G2          （服务器下发）
       └─ DigiCert Global Root G2                   （内置根信任锚）
```

### 2. `uapis.cn`（首页「推荐搜索」榜单接口）

```
CN=uapis.cn
  └─ Let's Encrypt YE1                              （服务器下发）
       └─ Root YE                                   （服务器下发）
            └─ ISRG Root X2（由 X1 交叉签名）        （服务器下发）
                 └─ ISRG Root X1                    （内置根信任锚；同时内置 X2 兜底）
```

- 实测支持 TLS 1.2 的 `ECDHE-ECDSA-AES128-GCM-SHA256`、`ECDHE-ECDSA-AES256-GCM-SHA384`（OkHttp `ConnectionSpec.MODERN_TLS` 已包含），无需 ChaCha20。
- Android 4.4 既不默认启用 TLS 1.2，也不内置 ISRG Root X1/X2，因此 `TlsSupport` 同步打包这两个根。
- 请求失败（无网络、证书链不通过、接口异常）时 `HotWordsRepository` 仅保留固定推荐词（斗罗大陆、最强大脑），不影响搜索、详情与播放；成功结果只缓存内存 30 分钟。

## 更新与排查

1. **中间证书 2027-11-27 到期**：到期前重新从服务器链提取并替换同名 PEM；若服务器已改用新中间证书，替换即可，根不变则无需改代码。
2. **上游更换根证书/CA**：将新根 PEM 放入 `res/raw/`，在 `TlsSupport.BUNDLED_CERTS` 增加资源 ID，并用真机（尤其 4.4）验证，随后发版。
3. **真机 TLS 失败排查顺序**：
   - 设备系统时间是否正确（时间偏差会导致证书校验失败）；
   - 日志中是否出现 `TlsSupport` 加载证书失败警告（`adb logcat -s TlsSupport:W`）；
   - 用 `openssl s_client -connect u.gslock.com:443 -servername u.gslock.com -showcerts` 核对当前证书链是否仍在上述根下、支持的 TLS 版本与套件是否包含 TLS 1.2 的 ECDHE-RSA-AES-GCM/SHA256 系列；
   - 检查 `TlsSupport` 的 `ConnectionSpec` 是否仍包含 `TLS_1_2`，`ProxyTargets` 等未误改证书设置。
4. 不要采用「信任全部证书」或关闭主机名校验的方式绕过问题。

## 当前验证状态

- 2026-12-21：证书已随 debug APK 打包，`TlsSupport` 无加载失败告警；在 MuMu（Android 12）上 `u.gslock.com` 全链路 HTTPS 请求成功。
- 2026-12-21：新增 ISRG Root X1/X2 后，MuMu 上 debug 与 release 包均成功拉取 `uapis.cn` 两个榜单（首页 12 个推荐词）。
- **待办**：在 Android 4.4 真机上确认两个主机都能仅靠内置根（不依赖系统新 CA 库）通过校验。若首页只显示「斗罗大陆 / 最强大脑」两项而未被榜单词追加，通常表示 4.4 上 `uapis.cn` TLS 未通过（可抓 `adb logcat -s TlsSupport:W TV-HOT:D` 反馈）。
