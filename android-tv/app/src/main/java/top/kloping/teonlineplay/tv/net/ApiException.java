package top.kloping.teonlineplay.tv.net;

/**
 * 网络/协议统一异常。{@link #getMessage()} 为可直接展示给用户的中文提示。
 */
public class ApiException extends Exception {

    private static final long serialVersionUID = 1L;

    public enum Type {
        /** 无网络、DNS 失败、HTTP 非 2xx、连接失败 */
        NETWORK,
        /** 连接/读取/整体超时 */
        TIMEOUT,
        /** TLS 握手或证书校验失败 */
        TLS,
        /** 业务码非 10000 */
        BUSINESS,
        /** 响应不是合法 JSON 或解密失败 */
        PARSE,
        /** 响应缺少必要数据（如 token、详情、播放信息） */
        EMPTY,
        /** 播放器错误：同源重试 / 换源 / 重新取源后仍失败 */
        PLAYBACK,
        /** 其他未归类错误 */
        UNKNOWN
    }

    private final Type type;
    private final int code;

    public ApiException(Type type, String message) {
        this(type, 0, message);
    }

    public ApiException(Type type, int code, String message) {
        super(message);
        this.type = type;
        this.code = code;
    }

    public Type getType() {
        return type;
    }

    /** 业务错误码；非 BUSINESS 类型为 0 */
    public int getCode() {
        return code;
    }

    /** 是否适合做一次立即重试（仅连接层/超时错误） */
    public boolean isRetryable() {
        return type == Type.NETWORK || type == Type.TIMEOUT;
    }
}
