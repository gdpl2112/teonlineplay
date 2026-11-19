package top.kloping.code.teonlineplay.tiane;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

/**
 * 天鹅视频接口客户端，复刻自 tiane_repro/tiane_client.py。
 * <p>负责公共请求头、MD5 签名、响应 AES 解密，以及访客 token 的按需初始化。
 * 所有业务接口均为 application/x-www-form-urlencoded 的 POST 请求。
 * <p>每次上游调用打印一行日志（路径、HTTP 状态、业务 code、耗时、响应体积），
 * 失败时降级为 warn 并带上上游 message，便于区分是本服务问题还是上游风控/限流。
 */
@Component
public class TianeClient {

    private static final Logger log = LoggerFactory.getLogger(TianeClient.class);

    /** 签名种子。样本中它是非法 Base64，3DES 解码分支必然失败并回退为原文。 */
    private static final String SEED = "zD9[bM4~sF4~uY2)";
    private static final String AES_KEY = "aZ9$kU5%qI7=yC2=zH2#gM0@pX7^wF3a";
    private static final String AES_IV = "hY2&tN3]kF7,dL7=";
    private static final String WEB_UA = "Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Version/4.0 Chrome/110.0.0.0 Mobile Safari/537.36";
    /** 详情接口的验证字段，未触发风控时传空字符串即可。 */
    private static final String[] CHALLENGE_FIELDS = {"session_id", "sig", "nc_token", "phone", "code"};

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String baseUrl;
    private final String deviceId;
    /** 服务器下发的访客 token，与设备 ID 绑定，仅保存在内存中。 */
    private volatile String token = "";

    public TianeClient(@Value("${tiane.base-url:https://u.gslock.com/}") String baseUrl,
                       @Value("${tiane.device-id:}") String deviceId) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
        this.deviceId = deviceId == null || deviceId.isBlank() ? randomDeviceId() : deviceId;
    }

    public JsonNode search(String keyword, int page) throws TianeException {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("kw", keyword);
        fields.put("pn", String.valueOf(page));
        return post("/api/search/result", fields);
    }

    public JsonNode detail(long vodId) throws TianeException {
        ensureToken();
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("vod_id", String.valueOf(vodId));
        for (String name : CHALLENGE_FIELDS) {
            fields.put(name, "");
        }
        JsonNode body = post("/api/video/result", fields);
        if (body.path("result").isMissingNode() || body.path("result").isEmpty()) {
            throw new TianeException("详情为空，访客会话可能已失效，请重试");
        }
        return body;
    }

    public JsonNode collectionList(long vodId) throws TianeException {
        return post("/api/video/collection_list", Map.of("vod_id", String.valueOf(vodId)));
    }

    /**
     * 请求指定集数的播放信息。vod_token 与 cur_time（秒级）必须来自详情接口的对应分集，
     * 不能复用请求头里的毫秒时间戳或访客 token。
     */
    public JsonNode collection(long vodId, int episode) throws TianeException {
        JsonNode detail = detail(vodId).path("result");
        JsonNode picked = null;
        for (JsonNode item : detail.path("vod_collection")) {
            if (item.path("collection").asInt() == episode) {
                picked = item;
                break;
            }
        }
        if (picked == null && detail.path("vod_collection").size() > 0) {
            picked = detail.path("vod_collection").get(0);
        }
        if (picked == null) {
            throw new TianeException("该影片没有可播放的分集");
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("vod_token", picked.path("vod_token").asText());
        fields.put("cur_time", picked.path("cur_time").asText());
        fields.put("vod_id", String.valueOf(vodId));
        fields.put("collection_id", picked.path("id").asText());
        for (String name : CHALLENGE_FIELDS) {
            fields.put(name, "");
        }
        return post("/api/video/collection", fields);
    }

    private synchronized void ensureToken() throws TianeException {
        if (!token.isEmpty()) {
            return;
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("invited_by", "");
        fields.put("is_install", "0");
        fields.put("ua", WEB_UA);
        String issued = post("/api/public/init", fields)
                .path("result").path("user_info").path("token").asText();
        if (issued.isEmpty()) {
            throw new TianeException("访客初始化未返回 token");
        }
        token = issued;
    }

    private JsonNode post(String path, Map<String, String> fields) throws TianeException {
        try {
            long millis = System.currentTimeMillis();
            StringJoiner form = new StringJoiner("&");
            for (Map.Entry<String, String> field : fields.entrySet()) {
                form.add(encode(field.getKey()) + "=" + encode(field.getValue()));
            }
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path.substring(1)))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("User-Agent", "okhttp/4.11.0")
                    .header("app_id", "tianeshipin")
                    .header("package_name", "com.jumpingball.tth")
                    .header("version", "43000")
                    .header("sys_platform", "2")
                    .header("mob_mfr", "google")
                    .header("mobmodel", "Pixel 6")
                    .header("sysrelease", "12")
                    .header("channel_code", "tesp_sp01")
                    .header("device_id", deviceId)
                    .header("cur_time", String.valueOf(millis))
                    .header("token", token)
                    .header("sign", sign(millis))
                    .POST(HttpRequest.BodyPublishers.ofString(form.toString()))
                    .build();
            long start = System.nanoTime();
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            long costMs = (System.nanoTime() - start) / 1_000_000L;
            JsonNode body = decode(response.body());
            int code = body.path("code").asInt();
            if (code != 10000) {
                log.warn("[tiane] POST {} -> HTTP {} code={} {}ms {}", path, response.statusCode(), code, costMs,
                        body.path("message").asText());
                throw new TianeException("接口返回 " + body.path("code").asText() + "：" + body.path("message").asText());
            }
            log.info("[tiane] POST {} -> HTTP {} code={} {}ms {}B", path, response.statusCode(), code, costMs,
                    response.body().length);
            return body;
        } catch (TianeException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TianeException("请求被中断");
        } catch (Exception e) {
            throw new TianeException("请求 " + path + " 失败：" + e.getClass().getSimpleName());
        }
    }

    /** 普通接口签名：MD5(seed + deviceId + 毫秒时间戳)，结果大写。 */
    String sign(long millis) throws Exception {
        byte[] digest = MessageDigest.getInstance("MD5")
                .digest((SEED + deviceId + millis).getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest).toUpperCase(Locale.ROOT);
    }

    /** 响应既可能是明文 JSON（错误/解析器返回），也可能是 Base64 包裹的 AES-CBC 密文。 */
    JsonNode decode(byte[] raw) throws Exception {
        String text = new String(raw, StandardCharsets.UTF_8).trim();
        if (text.startsWith("{") || text.startsWith("[")) {
            return json.readTree(text);
        }
        byte[] cipherText = java.util.Base64.getDecoder().decode(text.replaceAll("\\s+", ""));
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE,
                new SecretKeySpec(AES_KEY.getBytes(StandardCharsets.UTF_8), "AES"),
                new IvParameterSpec(AES_IV.getBytes(StandardCharsets.UTF_8)));
        return json.readTree(new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String randomDeviceId() {
        byte[] bytes = new byte[8];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}