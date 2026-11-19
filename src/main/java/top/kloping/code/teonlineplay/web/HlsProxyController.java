package top.kloping.code.teonlineplay.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 播放代理：视频 CDN 不返回 CORS 头，浏览器无法直接播放，因此由后端转发。
 * <p>m3u8 中的相对地址会被重写为指向本代理的地址，保证分片与加密密钥同样走代理。
 * 目标地址使用 Base64URL 编码放在 query 中，避免二次编码问题。
 * <p>每个代理请求打印一行日志（客户端 IP、类型、上游地址、状态、耗时、体积），
 * 分片请求同样输出，便于确认播放卡顿发生在拉流还是上游。
 */
@RestController
public class HlsProxyController {

    private static final Logger log = LoggerFactory.getLogger(HlsProxyController.class);

    private static final long MAX_PLAYLIST_BYTES = 4 * 1024 * 1024;

    /**
     * @param u   Base64URL 编码的目标地址
     * @param raw 是否原样转发（分片、密钥），false 时按 m3u8 重写
     */
    @GetMapping("/api/hls")
    public void proxy(@RequestParam("u") String u,
                      @RequestParam(defaultValue = "false") boolean raw,
                      HttpServletRequest request,
                      HttpServletResponse response) throws Exception {
        long start = System.nanoTime();
        URI target = ProxyTargets.decode(u);
        Map<String, String> headers = new LinkedHashMap<>();
        String range = request.getHeader("Range");
        if (range != null) {
            headers.put("Range", range);
        }
        HttpResponse<InputStream> upstream = ProxyTargets.fetch(target, headers);
        int status = upstream.statusCode();
        String type = upstream.headers().firstValue("Content-Type").orElse("");
        boolean playlist = !raw && (type.contains("mpegurl") || looksLikePlaylist(target));
        long sent = -1;
        try (InputStream body = upstream.body()) {
            response.setStatus(status);
            upstream.headers().firstValue("Accept-Ranges")
                    .ifPresent(value -> response.setHeader("Accept-Ranges", value));
            upstream.headers().firstValue("Content-Range")
                    .ifPresent(value -> response.setHeader("Content-Range", value));
            response.setHeader("Access-Control-Allow-Origin", "*");
            if (status >= 400) {
                log.warn("[proxy-hls] {} 上游 {} 返回 {}", RequestLogs.ip(request), target, status);
                return;
            }
            if (playlist) {
                response.setContentType("application/vnd.apple.mpegurl;charset=UTF-8");
                response.setCharacterEncoding("UTF-8");
                byte[] source = readLimited(body);
                String text = new String(source, StandardCharsets.UTF_8);
                byte[] rewritten = rewrite(text, upstream.uri()).getBytes(StandardCharsets.UTF_8);
                response.setContentLength(rewritten.length);
                response.getOutputStream().write(rewritten);
                sent = rewritten.length;
            } else {
                response.setContentType(type.isEmpty() ? "application/octet-stream" : type);
                String length = upstream.headers().firstValue("Content-Length").orElse(null);
                if (length != null && range == null) {
                    response.setContentLengthLong(Long.parseLong(length));
                }
                OutputStream out = response.getOutputStream();
                sent = body.transferTo(out);
                out.flush();
            }
        } finally {
            long costMs = (System.nanoTime() - start) / 1_000_000L;
            log.info("[proxy-hls] {} {} {} -> {} {}ms {}{}", RequestLogs.ip(request),
                    playlist ? "playlist" : "segment", target, status, costMs, RequestLogs.size(sent),
                    range == null ? "" : " range=" + range);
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
}
