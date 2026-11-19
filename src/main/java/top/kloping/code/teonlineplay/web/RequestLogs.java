package top.kloping.code.teonlineplay.web;

import jakarta.servlet.http.HttpServletRequest;

import java.util.Locale;

/**
 * 访问日志共用的格式化方法。
 * <p>客户端 IP 按常见反向代理头的优先级取第一段（{@code X-Forwarded-For} → {@code X-Real-IP}
 * → {@code CF-Connecting-IP} → {@code X-Client-IP}），都没有时回退到 TCP 连接地址。
 * 这些头由客户端自行构造，仅用于日志展示，不参与任何鉴权或限流判断。
 */
final class RequestLogs {

    /**
     * 单条日志中 URL 的最大展示长度，超出部分截断，避免超长 query 把一行日志撑到无法阅读。
     */
    private static final int MAX_URL_CHARS = 400;

    private RequestLogs() {
    }

    /** 解析客户端 IP，并把 IPv6 回环、IPv4 映射地址统一成常见写法。 */
    static String ip(HttpServletRequest request) {
        for (String name : new String[]{"X-Forwarded-For", "X-Real-IP", "CF-Connecting-IP", "X-Client-IP"}) {
            String value = request.getHeader(name);
            if (value == null || value.isBlank() || "unknown".equalsIgnoreCase(value)) {
                continue;
            }
            String first = value.split(",")[0].trim();
            if (!first.isEmpty()) {
                return normalize(first);
            }
        }
        return normalize(request.getRemoteAddr());
    }

    private static String normalize(String ip) {
        if (ip == null || ip.isBlank()) {
            return "-";
        }
        String value = ip.startsWith("::ffff:") ? ip.substring(7) : ip;
        return switch (value) {
            case "0:0:0:0:0:0:0:1", "::1" -> "127.0.0.1";
            default -> value;
        };
    }

    /** 人类可读的体积，避免日志里出现七八位的字节数。 */
    static String size(long bytes) {
        if (bytes < 0) {
            return "-";
        }
        if (bytes < 1024) {
            return bytes + "B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.ROOT, "%.1fKB", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.1fMB", bytes / (1024.0 * 1024));
    }

    /** 过长文本截断，用于 UA 这类可能上百字符的请求头。 */
    static String shorten(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }

    static int maxUrlChars() {
        return MAX_URL_CHARS;
    }
}
