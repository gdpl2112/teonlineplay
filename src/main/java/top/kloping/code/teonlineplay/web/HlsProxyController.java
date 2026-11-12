package top.kloping.code.teonlineplay.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

/**
 * 播放代理：视频 CDN 不返回 CORS 头，浏览器无法直接播放，因此由后端转发。
 * <p>m3u8 中的相对地址会被重写为指向本代理的地址，保证分片与加密密钥同样走代理。
 * 目标地址使用 Base64URL 编码放在 query 中，避免二次编码问题。
 */
@RestController
public class HlsProxyController {

    private static final long MAX_PLAYLIST_BYTES = 4 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 5;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    /**
     * @param u   Base64URL 编码的目标地址
     * @param raw 是否原样转发（分片、密钥），false 时按 m3u8 重写
     */
    @GetMapping("/api/hls")
    public void proxy(@RequestParam("u") String u,
                      @RequestParam(defaultValue = "false") boolean raw,
                      HttpServletRequest request,
                      HttpServletResponse response) throws Exception {
        URI target = decodeTarget(u);
        HttpResponse<InputStream> upstream = fetch(target, request.getHeader("Range"));
        try (InputStream body = upstream.body()) {
            response.setStatus(upstream.statusCode());
            String type = upstream.headers().firstValue("Content-Type").orElse("");
            upstream.headers().firstValue("Accept-Ranges")
                    .ifPresent(value -> response.setHeader("Accept-Ranges", value));
            upstream.headers().firstValue("Content-Range")
                    .ifPresent(value -> response.setHeader("Content-Range", value));
            response.setHeader("Access-Control-Allow-Origin", "*");
            if (upstream.statusCode() >= 400) {
                return;
            }
            boolean playlist = !raw && (type.contains("mpegurl") || looksLikePlaylist(target));
            if (playlist) {
                response.setContentType("application/vnd.apple.mpegurl;charset=UTF-8");
                response.setCharacterEncoding("UTF-8");
                byte[] source = readLimited(body);
                String text = new String(source, StandardCharsets.UTF_8);
                String rewritten = rewrite(text, upstream.uri());
                response.setContentLength(rewritten.getBytes(StandardCharsets.UTF_8).length);
                response.getOutputStream().write(rewritten.getBytes(StandardCharsets.UTF_8));
            } else {
                response.setContentType(type.isEmpty() ? "application/octet-stream" : type);
                String length = upstream.headers().firstValue("Content-Length").orElse(null);
                String range = request.getHeader("Range");
                if (length != null && range == null) {
                    response.setContentLengthLong(Long.parseLong(length));
                }
                OutputStream out = response.getOutputStream();
                body.transferTo(out);
                out.flush();
            }
        }
    }

    /**
     * 手动跟随重定向，并对每一跳重新校验目标。
     * HttpClient.Redirect.NORMAL 不会校验跳转地址，可能被用来绕过内网限制。
     */
    private HttpResponse<InputStream> fetch(URI target, String range) throws Exception {
        URI current = target;
        for (int hop = 0; ; hop++) {
            HttpRequest.Builder builder = HttpRequest.newBuilder(current)
                    .timeout(Duration.ofSeconds(30))
                    .header("User-Agent", "Mozilla/5.0");
            if (range != null) {
                builder.header("Range", range);
            }
            HttpResponse<InputStream> response =
                    http.send(builder.GET().build(), HttpResponse.BodyHandlers.ofInputStream());
            String location = response.headers().firstValue("Location").orElse(null);
            if (response.statusCode() < 300 || response.statusCode() >= 400 || location == null) {
                return response;
            }
            response.body().close();
            if (hop >= MAX_REDIRECTS) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "重定向次数过多");
            }
            current = validateTarget(current.resolve(location));
        }
    }

    /** 把清单里的分片、变体清单、密钥地址逐个替换成代理地址。 */
    private String rewrite(String playlist, URI base) {
        StringBuilder out = new StringBuilder(playlist.length() * 2);
        for (String line : playlist.split("\r?\n", -1)) {
            String trimmed = line.trim();
            if (trimmed.startsWith("#")) {
                out.append(rewriteAttributes(line, base)).append('\n');
            } else if (trimmed.isEmpty()) {
                out.append(line).append('\n');
            } else {
                out.append(proxyUrl(base.resolve(trimmed), trimmed.endsWith(".m3u8"))).append('\n');
            }
        }
        return out.toString();
    }

    /** #EXT-X-KEY / #EXT-X-MAP / #EXT-X-MEDIA 的 URI="..." 属性。 */
    private String rewriteAttributes(String line, URI base) {
        int index = line.indexOf("URI=\"");
        if (index < 0) {
            return line;
        }
        StringBuilder out = new StringBuilder(line.length() * 2);
        int cursor = 0;
        while (index >= 0) {
            int start = index + 5;
            int end = line.indexOf('"', start);
            if (end < 0) {
                break;
            }
            String uri = line.substring(start, end);
            out.append(line, cursor, start)
                    .append(proxyUrl(base.resolve(uri), uri.endsWith(".m3u8")))
                    .append('"');
            cursor = end + 1;
            index = line.indexOf("URI=\"", cursor);
        }
        return out.append(line.substring(cursor)).toString();
    }

    private String proxyUrl(URI absolute, boolean playlist) {
        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(absolute.toString().getBytes(StandardCharsets.UTF_8));
        return "/api/hls?u=" + encoded + (playlist ? "" : "&raw=true");
    }

    private boolean looksLikePlaylist(URI target) {
        return target.getPath() != null && target.getPath().toLowerCase().endsWith(".m3u8");
    }

    private static byte[] readLimited(InputStream body) throws Exception {
        byte[] data = body.readNBytes((int) MAX_PLAYLIST_BYTES + 1);
        if (data.length > MAX_PLAYLIST_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "清单超过大小上限");
        }
        return data;
    }

    /** 只允许 http/https，并拒绝内网与回环地址，避免被当作内网探测代理。 */
    private static URI decodeTarget(String encoded) {
        String plain;
        try {
            plain = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            return validateTarget(URI.create(plain));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "目标地址无效");
        }
    }

    /** 校验协议与主机；解析结果只用于拦截，实际连接仍由 HttpClient 完成。 */
    private static URI validateTarget(URI uri) {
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
}