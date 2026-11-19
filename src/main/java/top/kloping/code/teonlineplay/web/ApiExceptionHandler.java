package top.kloping.code.teonlineplay.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import top.kloping.code.teonlineplay.tiane.TianeException;

import java.util.Map;

/**
 * 上游失败统一返回 502，前端只需要读 message。
 * <p>同时打印一条 warn 日志：访问日志只能看到 502，具体原因（上游 code、超时、解密失败）
 * 需要在这里留痕。
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(TianeException.class)
    public ResponseEntity<Map<String, String>> onTianeError(TianeException e) {
        log.warn("[api] 上游调用失败：{}", e.getMessage());
        return ResponseEntity.status(502).body(Map.of("message", e.getMessage()));
    }
}
