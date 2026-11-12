package top.kloping.code.teonlineplay.tiane;

/** 上游接口或业务校验失败。消息会直接展示给前端。 */
public class TianeException extends RuntimeException {

    public TianeException(String message) {
        super(message);
    }
}