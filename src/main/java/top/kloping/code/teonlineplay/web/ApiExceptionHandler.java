package top.kloping.code.teonlineplay.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import top.kloping.code.teonlineplay.tiane.TianeException;

import java.util.Map;

/** 上游失败统一返回 502，前端只需要读 message。 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(TianeException.class)
    public ResponseEntity<Map<String, String>> onTianeError(TianeException e) {
        return ResponseEntity.status(502).body(Map.of("message", e.getMessage()));
    }
}