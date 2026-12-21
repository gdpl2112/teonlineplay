package top.kloping.teonlineplay.tv.session;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;

/**
 * 设备标识与访客 token。
 * <p>device_id 首次生成 16 位十六进制并持久化，之后固定复用；
 * token 只保存在内存中，不写入磁盘、不输出日志。
 */
public final class SessionManager {

    public static final String PREFS_NAME = "app";
    private static final String KEY_DEVICE_ID = "device_id";
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private final SharedPreferences prefs;
    private volatile String deviceId;
    private volatile String token = "";

    public SessionManager(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** 固定设备标识；首次调用时生成并保存。 */
    public String getDeviceId() {
        String value = deviceId;
        if (value == null) {
            synchronized (this) {
                value = deviceId;
                if (value == null) {
                    value = prefs.getString(KEY_DEVICE_ID, "");
                    if (value == null || value.isEmpty()) {
                        value = randomHex(8);
                        prefs.edit().putString(KEY_DEVICE_ID, value).apply();
                    }
                    deviceId = value;
                }
            }
        }
        return value;
    }

    /** 当前访客 token；未初始化时为空串。 */
    public String getToken() {
        return token;
    }

    public void setToken(String value) {
        this.token = value == null ? "" : value;
    }

    public void invalidateToken() {
        this.token = "";
    }

    private static String randomHex(int byteCount) {
        byte[] bytes = new byte[byteCount];
        new SecureRandom().nextBytes(bytes);
        char[] out = new char[byteCount * 2];
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xFF;
            out[i * 2] = HEX[value >>> 4];
            out[i * 2 + 1] = HEX[value & 0x0F];
        }
        return new String(out);
    }
}
