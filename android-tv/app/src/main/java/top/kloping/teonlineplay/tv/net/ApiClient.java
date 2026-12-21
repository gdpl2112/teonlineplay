package top.kloping.teonlineplay.tv.net;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.UnsupportedEncodingException;
import java.net.SocketTimeoutException;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.net.ssl.SSLException;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import top.kloping.teonlineplay.tv.model.CollectionResult;
import top.kloping.teonlineplay.tv.model.SearchItem;
import top.kloping.teonlineplay.tv.model.SearchResult;
import top.kloping.teonlineplay.tv.model.VideoDetail;
import top.kloping.teonlineplay.tv.session.SessionManager;
import top.kloping.teonlineplay.tv.util.JsonUtil;

/**
 * 上游业务接口客户端（单机版内置协议，替代原 Spring Boot 后端）。
 * <p>负责公共请求头、表单编码、每次现算的毫秒时间戳与签名、访客 token 初始化，以及响应解密后的 DTO 解析。
 * 所有同步方法都应从后台线程调用；{@code *Async} 方法统一走 {@link AsyncExecutor}（2 线程池 + 主线程回调）。
 */
public final class ApiClient {

    private static final String TAG = "ApiClient";
    private static final String FORM_MEDIA_TYPE = "application/x-www-form-urlencoded; charset=UTF-8";

    private static volatile ApiClient instance;

    private final OkHttpClient http;
    private final SessionManager session;
    private final AsyncExecutor executor = new AsyncExecutor();
    private final String baseUrl;
    private final Object tokenLock = new Object();

    private ApiClient(Context context) {
        this.session = new SessionManager(context);
        this.http = TlsSupport.createClient(context);
        this.baseUrl = Protocol.BASE_URL.endsWith("/") ? Protocol.BASE_URL : Protocol.BASE_URL + "/";
    }

    public static ApiClient get(Context context) {
        if (instance == null) {
            synchronized (ApiClient.class) {
                if (instance == null) {
                    instance = new ApiClient(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    public SessionManager getSession() {
        return session;
    }

    public AsyncExecutor getExecutor() {
        return executor;
    }

    // ---------------------------------------------------------------- 同步接口

    /** 搜索指定关键词的第 page 页（从 1 开始）。 */
    public SearchResult search(String keyword, int page) throws ApiException {
        LinkedHashMap<String, String> fields = new LinkedHashMap<>();
        fields.put("kw", keyword == null ? "" : keyword);
        fields.put("pn", String.valueOf(page));
        JSONObject body = postWithRetry("/api/search/result", fields);

        List<SearchItem> items = new ArrayList<>();
        JSONArray array = body.optJSONArray("result");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null) {
                    items.add(SearchItem.fromJson(item));
                }
            }
        }
        return new SearchResult(items);
    }

    /**
     * 影片详情与分集列表。需要有效访客 token；若首次返回空 result，会重置 token、重新初始化并重试一次。
     */
    public VideoDetail detail(long vodId) throws ApiException {
        JSONObject result = detailOnce(vodId);
        if (isEmptyResult(result)) {
            session.invalidateToken();
            ensureToken();
            result = detailOnce(vodId);
        }
        if (isEmptyResult(result)) {
            throw new ApiException(ApiException.Type.EMPTY, "详情为空，访客会话可能已失效，请重试");
        }
        return VideoDetail.fromJson(result);
    }

    private JSONObject detailOnce(long vodId) throws ApiException {
        ensureToken();
        LinkedHashMap<String, String> fields = new LinkedHashMap<>();
        fields.put("vod_id", String.valueOf(vodId));
        putChallengeFields(fields);
        JSONObject body = postWithRetry("/api/video/result", fields);
        return body.optJSONObject("result");
    }

    /**
     * 分集播放信息。
     * <p>注意：collectionId 是分集项 id（不是集数），vodToken/curTimeSec 必须来自同一分集项。
     */
    public CollectionResult collection(long vodId, long episodeId, String vodToken, long curTimeSec)
            throws ApiException {
        ensureToken();
        LinkedHashMap<String, String> fields = new LinkedHashMap<>();
        fields.put("vod_token", vodToken == null ? "" : vodToken);
        fields.put("cur_time", String.valueOf(curTimeSec));
        fields.put("vod_id", String.valueOf(vodId));
        fields.put("collection_id", String.valueOf(episodeId));
        putChallengeFields(fields);
        JSONObject body = postWithRetry("/api/video/collection", fields);
        JSONObject result = body.optJSONObject("result");
        if (isEmptyResult(result)) {
            throw new ApiException(ApiException.Type.EMPTY, "该分集暂无播放信息");
        }
        return CollectionResult.fromJson(result);
    }

    // ---------------------------------------------------------------- 访客会话

    /**
     * 确保存在访客 token；并发调用会串行等待。失败抛出 {@link ApiException}，token 保持为空。
     */
    public void ensureToken() throws ApiException {
        synchronized (tokenLock) {
            if (!session.getToken().isEmpty()) {
                return;
            }
            LinkedHashMap<String, String> fields = new LinkedHashMap<>();
            fields.put("invited_by", "");
            fields.put("is_install", "0");
            fields.put("ua", Protocol.WEB_UA);
            JSONObject body = postWithRetry("/api/public/init", fields);
            JSONObject result = body.optJSONObject("result");
            JSONObject userInfo = result == null ? null : result.optJSONObject("user_info");
            String token = userInfo == null ? "" : JsonUtil.text(userInfo, "token");
            if (token.isEmpty()) {
                throw new ApiException(ApiException.Type.EMPTY, "访客初始化未返回 token");
            }
            session.setToken(token);
        }
    }

    // ---------------------------------------------------------------- 异步封装

    public void searchAsync(String keyword, int page, AsyncExecutor.Callback<SearchResult> callback) {
        final String kw = keyword;
        final int pn = page;
        executor.execute(new AsyncExecutor.Job<SearchResult>() {
            @Override
            public SearchResult run() throws ApiException {
                return search(kw, pn);
            }
        }, callback);
    }

    public void detailAsync(long vodId, AsyncExecutor.Callback<VideoDetail> callback) {
        final long id = vodId;
        executor.execute(new AsyncExecutor.Job<VideoDetail>() {
            @Override
            public VideoDetail run() throws ApiException {
                return detail(id);
            }
        }, callback);
    }

    public void collectionAsync(final long vodId, final long episodeId, final String vodToken,
                                final long curTimeSec, AsyncExecutor.Callback<CollectionResult> callback) {
        executor.execute(new AsyncExecutor.Job<CollectionResult>() {
            @Override
            public CollectionResult run() throws ApiException {
                return collection(vodId, episodeId, vodToken, curTimeSec);
            }
        }, callback);
    }

    // ---------------------------------------------------------------- 请求实现

    private JSONObject postWithRetry(String path, Map<String, String> fields) throws ApiException {
        try {
            return post(path, fields);
        } catch (ApiException first) {
            if (!first.isRetryable()) {
                throw first;
            }
            // 搜索/详情/取源均为只读查询，连接失败重试一次
            return post(path, fields);
        }
    }

    private JSONObject post(String path, Map<String, String> fields) throws ApiException {
        long millis = System.currentTimeMillis();
        String deviceId = session.getDeviceId();
        String token = session.getToken();
        String sign = Signer.sign(deviceId, millis);
        String form = encodeForm(fields);

        Request request = new Request.Builder()
                .url(baseUrl + (path.startsWith("/") ? path.substring(1) : path))
                .header("User-Agent", Protocol.API_USER_AGENT)
                .header("app_id", Protocol.APP_ID)
                .header("package_name", Protocol.PACKAGE_NAME)
                .header("version", Protocol.VERSION)
                .header("sys_platform", Protocol.SYS_PLATFORM)
                .header("mob_mfr", Protocol.MOB_MFR)
                .header("mobmodel", Protocol.MOB_MODEL)
                .header("sysrelease", Protocol.SYS_RELEASE)
                .header("channel_code", Protocol.CHANNEL_CODE)
                .header("device_id", deviceId)
                .header("cur_time", String.valueOf(millis))
                .header("token", token)
                .header("sign", sign)
                .post(RequestBody.create(MediaType.parse(FORM_MEDIA_TYPE), form))
                .build();

        long startNs = System.nanoTime();
        Response response = null;
        try {
            response = http.newCall(request).execute();
            int status = response.code();
            byte[] raw = response.body() == null ? new byte[0] : response.body().bytes();
            long costMs = (System.nanoTime() - startNs) / 1_000_000L;
            if (status < 200 || status >= 300) {
                logSummary(path, status, costMs, raw.length, -1);
                throw new ApiException(ApiException.Type.NETWORK, "服务暂时不可用（HTTP " + status + "）");
            }
            Object decoded = ResponseDecoder.decode(raw);
            if (!(decoded instanceof JSONObject)) {
                throw new ApiException(ApiException.Type.PARSE, "响应格式不正确");
            }
            JSONObject body = (JSONObject) decoded;
            int code = JsonUtil.optInt(body, "code", -1);
            logSummary(path, status, costMs, raw.length, code);
            if (code != Protocol.CODE_SUCCESS) {
                String message = JsonUtil.text(body, "message");
                throw new ApiException(ApiException.Type.BUSINESS, code,
                        "接口返回 " + code + "：" + (message.isEmpty() ? "请求失败" : message));
            }
            return body;
        } catch (ApiException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            throw new ApiException(ApiException.Type.TIMEOUT, "连接超时，请检查网络后重试");
        } catch (SSLException e) {
            throw new ApiException(ApiException.Type.TLS, "安全连接失败，请检查网络或稍后重试");
        } catch (UnknownHostException e) {
            throw new ApiException(ApiException.Type.NETWORK, "无法连接服务，请检查网络");
        } catch (InterruptedIOException e) {
            throw new ApiException(ApiException.Type.TIMEOUT, "请求超时，请稍后重试");
        } catch (IOException e) {
            throw new ApiException(ApiException.Type.NETWORK, "网络请求失败，请检查网络连接");
        } catch (RuntimeException e) {
            throw new ApiException(ApiException.Type.UNKNOWN, "请求处理失败，请稍后重试");
        } finally {
            if (response != null) {
                try {
                    response.close();
                } catch (Exception ignored) {
                    // ignore
                }
            }
        }
    }

    private static void putChallengeFields(Map<String, String> fields) {
        for (String name : Protocol.CHALLENGE_FIELDS) {
            fields.put(name, "");
        }
    }

    private static String encodeForm(Map<String, String> fields) throws ApiException {
        StringBuilder out = new StringBuilder();
        try {
            for (Map.Entry<String, String> entry : fields.entrySet()) {
                if (out.length() > 0) {
                    out.append('&');
                }
                out.append(URLEncoder.encode(entry.getKey(), "UTF-8"));
                out.append('=');
                out.append(URLEncoder.encode(entry.getValue() == null ? "" : entry.getValue(), "UTF-8"));
            }
        } catch (UnsupportedEncodingException e) {
            throw new ApiException(ApiException.Type.UNKNOWN, "请求编码失败");
        }
        return out.toString();
    }

    private static boolean isEmptyResult(JSONObject result) {
        return result == null || result.length() == 0;
    }

    /** 仅输出路径、状态、耗时与体积；不打印 URL 参数、token、sign。 */
    private static void logSummary(String path, int status, long costMs, int bytes, int code) {
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "POST " + path + " -> HTTP " + status + " " + costMs + "ms " + bytes + "B"
                    + (code >= 0 ? " code=" + code : ""));
        }
    }
}
