package top.kloping.code.teonlineplay.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

/**
 * 代理类接口共用的目标地址校验与抓取逻辑。
 * <p>只允许 http/https，拒绝内网、回环与链路本地地址，避免接口被当作内网探测代理；
 * 重定向逐跳校验，防止通过跳转绕过上述限制。
 */
final class ProxyTargets {

    private static final Logger log = LoggerFactory.getLogger(ProxyTargets.class);

    /** 上游多为普通 CDN，带浏览器 UA 可避免被反爬规则拦截。 */
    static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";

    private static final int MAX_REDIRECTS = 5;

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private ProxyTargets() {
    }

    /** 解析 query 中的 Base64URL 目标地址，并完成第一轮校验。 */
    static URI decode(String encoded) {
        try {
            String plain = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            return validate(URI.create(plain));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "目标地址无效");
        }
    }

    /**
     * 仅用于日志：尽力还原 Base64URL 参数中的目标地址，解码失败时返回可辨识的占位文本，
     * 不抛异常，也不做任何安全校验（校验仍由 {@link #decode(String)} 完成）。
     */
    static String describe(String encoded) {
        try {
            String plain = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            return plain.isEmpty() ? "(空地址)" : plain;
        } catch (IllegalArgumentException e) {
            return "(无法解码，长度 " + encoded.length() + ")";
        }
    }

    /** 校验协议与主机；解析结果只用于拦截，实际连接仍由 HttpClient 完成。 */
    static URI validate(URI uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "仅支持 http/https 地址");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "目标地址缺少主机名");
        }
        try {
            InetAddress address = InetAddress.getByName(host);
            if (address.isLoopbackAddress() || address.isSiteLocalAddress()
                    || address.isLinkLocalAddress() || address.isAnyLocalAddress()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不允许访问内网地址");
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "目标域名无法解析");
        }
        return uri;
    }

    /**
     * 手动跟随重定向，每一跳都重新校验目标。
     *
     * @param headers 额外请求头，例如 Range、Accept、Referer
     */
    static HttpResponse<InputStream> fetch(URI target, Map<String, String> headers) throws Exception {
        URI current = target;
        for (int hop = 0; ; hop++) {
            HttpRequest.Builder builder = HttpRequest.newBuilder(current)
                    .timeout(Duration.ofSeconds(30))
                    .header("User-Agent", USER_AGENT);
            headers.forEach(builder::header);
            HttpResponse<InputStream> response;
            try {
                response = CLIENT.send(builder.GET().build(), HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("[proxy] 请求上游被中断：{}", current);
                throw e;
            } catch (Exception e) {
                // 连接超时、DNS 失败、TLS 握手失败等，保留目标地址便于定位是哪个 CDN 出问题
                log.warn("[proxy] 请求上游失败：{} -> {}", current, e.toString());
                throw e;
            }
            String location = response.headers().firstValue("Location").orElse(null);
            if (response.statusCode() < 300 || response.statusCode() >= 400 || location == null) {
                return response;
            }
            response.body().close();
            if (hop >= MAX_REDIRECTS) {
                log.warn("[proxy] 重定向超过 {} 次：{}", MAX_REDIRECTS, target);
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "重定向次数过多");
            }
            current = validate(current.resolve(location));
            log.debug("[proxy] 第 {} 跳重定向：{}", hop + 1, current);
        }
    }
}
