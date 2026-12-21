package top.kloping.teonlineplay.tv.player;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

import top.kloping.teonlineplay.tv.util.JsonUtil;

/**
 * 解析源附带的 {@code header_json} 为媒体请求头。
 * <p>字段名大小写敏感：{@code UserAgent/Origin/Referer/Authority/Keywords}；
 * 当 {@code Keywords} 非空且不出现在播放 URL 中时，不附加任何自定义头（沿用默认数据源）。
 * 样本源的 header_json 为空，正常走默认分支；不得把接口 token/sign 用于媒体请求。
 */
public final class SourceHeaders {

    private SourceHeaders() {
    }

    public static Map<String, String> resolve(String headerJson, String url) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (headerJson == null || headerJson.trim().isEmpty()) {
            return headers;
        }
        try {
            JSONObject json = new JSONObject(headerJson);
            String keywords = JsonUtil.text(json, "Keywords");
            if (!keywords.isEmpty() && (url == null || !url.contains(keywords))) {
                return headers;
            }
            put(headers, "User-Agent", JsonUtil.text(json, "UserAgent"));
            put(headers, "Origin", JsonUtil.text(json, "Origin"));
            put(headers, "Referer", JsonUtil.text(json, "Referer"));
            put(headers, "Authority", JsonUtil.text(json, "Authority"));
        } catch (Exception ignored) {
            // 非法 header_json 按无附加头处理
        }
        return headers;
    }

    private static void put(Map<String, String> headers, String name, String value) {
        if (value != null && !value.isEmpty()) {
            headers.put(name, value);
        }
    }
}
