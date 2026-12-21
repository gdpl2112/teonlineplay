package top.kloping.teonlineplay.tv.net;

import java.io.UnsupportedEncodingException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 接口签名：{@code MD5(SEED + deviceId + curTimeMillis)}，输出大写十六进制。
 */
public final class Signer {

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private Signer() {
    }

    /**
     * @param deviceId 与请求头 device_id 相同的设备标识
     * @param millis   与请求头 cur_time 相同的毫秒时间戳
     */
    public static String sign(String deviceId, long millis) {
        String message = Protocol.SEED + deviceId + millis;
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] hash = digest.digest(message.getBytes("UTF-8"));
            return toHex(hash);
        } catch (NoSuchAlgorithmException e) {
            // MD5 是 Android 平台必备算法，正常不会走到这里
            throw new IllegalStateException("MD5 unavailable", e);
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 unavailable", e);
        }
    }

    private static String toHex(byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xFF;
            out[i * 2] = HEX[value >>> 4];
            out[i * 2 + 1] = HEX[value & 0x0F];
        }
        return new String(out);
    }
}
