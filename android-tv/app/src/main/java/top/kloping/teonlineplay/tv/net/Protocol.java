package top.kloping.teonlineplay.tv.net;

/**
 * 上游协议常量（移植自 {code TianeClient}）。
 * <p>无后端架构下这些常量随 APK 发布；上游变更时需要发版，改动点集中在本类。
 */
public final class Protocol {

    /** 上游接口基础地址 */
    public static final String BASE_URL = "https://u.gslock.com/";

    /** 普通接口签名种子：MD5(SEED + device_id + cur_time_ms) 大写 */
    public static final String SEED = "zD9[bM4~sF4~uY2)";

    /** 响应 AES-256-CBC 密钥（32 字节 UTF-8） */
    public static final String AES_KEY = "aZ9$kU5%qI7=yC2=zH2#gM0@pX7^wF3a";

    /** 响应 AES-CBC IV（16 字节 UTF-8） */
    public static final String AES_IV = "hY2&tN3]kF7,dL7=";

    /** 访客初始化表单中的 ua 字段 */
    public static final String WEB_UA = "Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Version/4.0 Chrome/110.0.0.0 Mobile Safari/537.36";

    /** 接口请求头 User-Agent */
    public static final String API_USER_AGENT = "okhttp/4.11.0";

    public static final String APP_ID = "tianeshipin";
    public static final String PACKAGE_NAME = "com.jumpingball.tth";
    public static final String VERSION = "43000";
    public static final String SYS_PLATFORM = "2";
    public static final String MOB_MFR = "google";
    public static final String MOB_MODEL = "Pixel 6";
    public static final String SYS_RELEASE = "12";
    public static final String CHANNEL_CODE = "tesp_sp01";

    /** 详情/分集接口的验证字段，未触发风控时传空字符串 */
    public static final String[] CHALLENGE_FIELDS = {"session_id", "sig", "nc_token", "phone", "code"};

    /** 业务成功码 */
    public static final int CODE_SUCCESS = 10000;

    private Protocol() {
    }
}
