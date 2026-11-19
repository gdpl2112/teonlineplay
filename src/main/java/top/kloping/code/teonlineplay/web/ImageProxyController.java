package top.kloping.code.teonlineplay.web;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 封面图代理。
 * <p>上游图片地址只有 http，页面通过 HTTPS 访问时浏览器会把 http 图片升级为 https 请求，
 * 而图片域名并未部署证书，混合内容因此全部加载失败（日志里还会出现 TLS 报文直接打到
 * 本服务 HTTP 端口、被 Tomcat 判为非法方法名的报错）。改为同源代理后，浏览器只请求
 * 本服务的 https 地址，由服务端以 http 回源，混合内容问题从根上消失，同时顺带规避
 * 图床的 Referer 防盗链。
 */
@RestController
public class ImageProxyController {

    /** 海报通常只有几十 KB，上限用于防止被当作大文件下载通道。 */
    private static final long MAX_IMAGE_BYTES = 8 * 1024 * 1024;

    /** 只放行常见位图格式；SVG 可在同源下执行脚本，不代理。 */
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp", "image/gif", "image/bmp", "image/avif", "image/x-icon");

    /**
     * @param u Base64URL 编码的上游图片地址
     */
    @GetMapping("/api/img")
    public void image(@RequestParam("u") String u, HttpServletResponse response) throws Exception {
        URI target = ProxyTargets.decode(u);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8");
        // 部分图床校验 Referer，用图片域名自身作为来源，避免被判定为盗链
        headers.put("Referer", target.getScheme() + "://" + target.getHost() + "/");
        HttpResponse<InputStream> upstream = ProxyTargets.fetch(target, headers);
        try (InputStream body = upstream.body()) {
            if (upstream.statusCode() >= 400) {
                response.setStatus(upstream.statusCode());
                return;
            }
            String type = upstream.headers().firstValue("Content-Type").orElse("")
                    .split(";")[0].trim().toLowerCase();
            if (!ALLOWED_TYPES.contains(type)) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "上游返回的不是图片");
            }
            byte[] data = readLimited(body);
            response.setStatus(HttpStatus.OK.value());
            response.setContentType(type);
            response.setContentLength(data.length);
            response.setHeader("Cache-Control", "public, max-age=604800");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.getOutputStream().write(data);
        }
    }

    /** 一次性读入并校验大小：图片体积可控，便于直接给出准确的 Content-Length。 */
    private static byte[] readLimited(InputStream body) throws Exception {
        byte[] data = body.readNBytes((int) MAX_IMAGE_BYTES + 1);
        if (data.length > MAX_IMAGE_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "图片超过大小上限");
        }
        return data;
    }
}
