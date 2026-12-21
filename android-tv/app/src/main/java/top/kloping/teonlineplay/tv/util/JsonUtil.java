package top.kloping.teonlineplay.tv.util;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * {@code org.json} 读取助手：上游字段可能是数字或字符串、字符串化 JSON 或数组，这里统一容错。
 */
public final class JsonUtil {

    private JsonUtil() {
    }

    /** 读取为字符串；缺失/null 返回空串，数字转为十进制文本。 */
    public static String text(JSONObject object, String key) {
        if (object == null) {
            return "";
        }
        Object value = object.opt(key);
        if (value == null || value == JSONObject.NULL) {
            return "";
        }
        return String.valueOf(value);
    }

    public static long optLong(JSONObject object, String key, long fallback) {
        if (object == null) {
            return fallback;
        }
        Object value = object.opt(key);
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value instanceof String) {
            try {
                return Long.parseLong(((String) value).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    public static long optLong(JSONObject object, String key) {
        return optLong(object, key, 0L);
    }

    public static int optInt(JSONObject object, String key, int fallback) {
        if (object == null) {
            return fallback;
        }
        Object value = object.opt(key);
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof String) {
            try {
                return Integer.parseInt(((String) value).trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    /** 读取数组：兼容直接的 JSONArray 或 JSON 字符串（如 m3u8_json）。 */
    public static JSONArray optArray(JSONObject object, String key) {
        if (object == null) {
            return null;
        }
        Object value = object.opt(key);
        if (value instanceof JSONArray) {
            return (JSONArray) value;
        }
        if (value instanceof String) {
            String text = ((String) value).trim();
            if (text.startsWith("[")) {
                try {
                    return new JSONArray(text);
                } catch (Exception ignored) {
                    return null;
                }
            }
        }
        return null;
    }
}
