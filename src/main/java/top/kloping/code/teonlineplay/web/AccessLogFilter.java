package top.kloping.code.teonlineplay.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * 接口访问日志：每个进入服务的请求打印一行，包含客户端 IP、方法、完整 URL、响应状态、
 * 耗时、响应体积与 UA：
 * <pre>
 * [access] 127.0.0.1 GET http://localhost:13080/api/search?kw=测试&amp;page=1 -&gt; 200 18ms 1.2KB ua="..."
 * [access] 127.0.0.1 GET /api/hls [target=https://cdn.example.com/index.m3u8] -&gt; 200 35ms 4.1KB
 * </pre>
 *
 * <p>代理接口（{@code /api/hls}、{@code /api/img}）的目标地址是 Base64URL 参数，
 * 原样打印只有一串不可读的编码，这里解码成真实上游地址单独放在 {@code target=} 字段中。
 *
 * <p>静态资源（页面、JS、CSS、图标）降为 DEBUG，默认 {@code info} 级别下不输出，
 * 避免刷新一次页面就刷出十几行；需要时把 {@code logging.level.top.kloping.code.teonlineplay.web.AccessLogFilter}
 * 调成 {@code debug} 即可。
 *
 * <p>日志本身不能影响业务：拼装或解码抛异常时只降级为调试信息，请求照常返回。
 * 通过 {@code app.access-log.enabled=false} 可整体关闭。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AccessLogFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AccessLogFilter.class);

    /** UA 通常上百字符，截断后保留辨识度又不至于占满整行。 */
    private static final int MAX_UA_CHARS = 160;

    private final boolean enabled;

    public AccessLogFilter(@Value("${app.access-log.enabled:true}") boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!enabled) {
            chain.doFilter(request, response);
            return;
        }
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long costMs = (System.nanoTime() - start) / 1_000_000L;
            try {
                write(request, response, costMs);
            } catch (Exception e) {
                log.debug("[access] 记录访问日志失败：{}", e.toString());
            }
        }
    }

    private void write(HttpServletRequest request, HttpServletResponse response, long costMs) {
        StringBuilder line = new StringBuilder(200)
                .append(RequestLogs.ip(request)).append(' ')
                .append(request.getMethod()).append(' ')
                .append(url(request))
                .append(" -> ").append(response.getStatus())
                .append(' ').append(costMs).append("ms");
        long length = contentLength(response);
        if (length >= 0) {
            line.append(' ').append(RequestLogs.size(length));
        }
        String agent = request.getHeader("User-Agent");
        if (agent != null && !agent.isBlank()) {
            line.append(" ua=\"").append(RequestLogs.shorten(agent, MAX_UA_CHARS)).append('"');
        }
        if (request.getRequestURI().startsWith("/api/")) {
            log.info("[access] {}", line);
        } else {
            log.debug("[access] {}", line);
        }
    }

    /**
     * 响应体积：Servlet 响应对象没有体积的 getter，只能读 Content-Length 头。
     * Tomcat 会把 {@code setContentLength} 的写入结果回显在该头上；
     * 分段传输（chunked）时拿不到，返回 -1 表示未知。
     */
    private long contentLength(HttpServletResponse response) {
        String header = response.getHeader("Content-Length");
        if (header == null) {
            return -1;
        }
        try {
            return Long.parseLong(header);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** 组合出可读的请求地址；代理接口展示解码后的上游目标。 */
    private String url(HttpServletRequest request) {
        String path = request.getRequestURI();
        String encoded = proxyTarget(request, path);
        if (encoded != null) {
            return path + " [target=" + encoded + "]";
        }
        StringBuilder url = new StringBuilder(120)
                .append(scheme(request)).append("://").append(host(request)).append(path);
        String query = readableQuery(request.getQueryString());
        if (!query.isEmpty()) {
            url.append('?').append(RequestLogs.shorten(query, RequestLogs.maxUrlChars()));
        }
        return url.toString();
    }

    /**
     * 代理接口的目标地址。只在这两个 GET 接口上读参数，避免在过滤器里提前解析请求体。
     *
     * @return 解码后的目标地址；非代理接口返回 {@code null}
     */
    private String proxyTarget(HttpServletRequest request, String path) {
        if (!"/api/hls".equals(path) && !"/api/img".equals(path)) {
            return null;
        }
        String encoded = request.getParameter("u");
        if (encoded == null || encoded.isBlank()) {
            return null;
        }
        String target = ProxyTargets.describe(encoded);
        if ("/api/hls".equals(path) && "true".equalsIgnoreCase(request.getParameter("raw"))) {
            target += " (raw)";
        }
        return target;
    }

    /** query 里可能是中文关键词，解一次码后日志更直观；格式异常时保留原样。 */
    private String readableQuery(String query) {
        if (query == null || query.isEmpty()) {
            return "";
        }
        try {
            return URLDecoder.decode(query, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return query;
        }
    }

    private String scheme(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-Proto");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getScheme();
    }

    /** 优先用 Host 头，它才是浏览器实际访问的地址（含端口与自定义域名）。 */
    private String host(HttpServletRequest request) {
        String header = request.getHeader("Host");
        if (header != null && !header.isBlank()) {
            return header;
        }
        String name = request.getServerName();
        int port = request.getServerPort();
        boolean defaultPort = ("http".equalsIgnoreCase(request.getScheme()) && port == 80)
                || ("https".equalsIgnoreCase(request.getScheme()) && port == 443);
        return defaultPort ? name : name + ":" + port;
    }
}
