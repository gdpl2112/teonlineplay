package top.kloping.teonlineplay.tv.net;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 上游响应解码：明文 JSON 直接解析；否则按 Base64 → AES/CBC/PKCS5Padding 解密后再解析。
 * <p>密钥与 IV 取 {@link Protocol} 中字符串的原始 UTF-8 字节，不能当作十六进制解码。
 */
public final class ResponseDecoder {

    private ResponseDecoder() {
    }

    /**
     * @param raw 上游响应体
     * @return {@link JSONObject} 或 {@link JSONArray}
     * @throws ApiException 解码或 JSON 解析失败（type = PARSE）
     */
    public static Object decode(byte[] raw) throws ApiException {
        if (raw == null || raw.length == 0) {
            throw new ApiException(ApiException.Type.PARSE, "响应内容为空");
        }
        String text = new String(raw, StandardCharsets.UTF_8).trim();
        try {
            if (text.startsWith("{") || text.startsWith("[")) {
                return parse(text);
            }
            byte[] cipherText = Base64.decode(text.replaceAll("\\s+", ""), Base64.DEFAULT);
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            SecretKeySpec key = new SecretKeySpec(Protocol.AES_KEY.getBytes(StandardCharsets.UTF_8), "AES");
            IvParameterSpec iv = new IvParameterSpec(Protocol.AES_IV.getBytes(StandardCharsets.UTF_8));
            cipher.init(Cipher.DECRYPT_MODE, key, iv);
            String plain = new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8).trim();
            return parse(plain);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            // 不把密钥、密文内容放进异常信息
            throw new ApiException(ApiException.Type.PARSE, "响应解析失败");
        }
    }

    private static Object parse(String text) throws Exception {
        if (text.startsWith("{")) {
            return new JSONObject(text);
        }
        if (text.startsWith("[")) {
            return new JSONArray(text);
        }
        throw new ApiException(ApiException.Type.PARSE, "响应解析失败");
    }
}
