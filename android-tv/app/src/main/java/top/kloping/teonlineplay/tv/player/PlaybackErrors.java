package top.kloping.teonlineplay.tv.player;

import com.google.android.exoplayer2.PlaybackException;

/**
 * 将 ExoPlayer 错误码映射为面向用户的中文描述（基于错误码名称前缀，避免绑定具体常量编号）。
 */
public final class PlaybackErrors {

    private PlaybackErrors() {
    }

    public static String describe(PlaybackException error) {
        if (error == null) {
            return "播放出错，请重试";
        }
        String name = "";
        try {
            name = error.getErrorCodeName();
        } catch (Exception ignored) {
            // 保底
        }
        if (name == null) {
            name = "";
        }
        if (name.startsWith("ERROR_CODE_IO_")) {
            if (name.contains("BAD_HTTP_STATUS")) {
                return "播放源不可用，可能需要更换来源";
            }
            if (name.contains("TIMEOUT")) {
                return "网络超时，播放中断";
            }
            if (name.contains("FILE_NOT_FOUND")) {
                return "播放源不存在或已失效";
            }
            return "网络异常，播放中断";
        }
        if (name.startsWith("ERROR_CODE_DECODER_") || name.startsWith("ERROR_CODE_DECODING_")) {
            return "当前设备不支持该视频编码";
        }
        if (name.startsWith("ERROR_CODE_PARSING_")) {
            return "播放源格式异常";
        }
        if (name.startsWith("ERROR_CODE_DRM_")) {
            return "播放源受保护，无法播放";
        }
        return "播放出错，请重试";
    }

    /** 错误码名，用于日志排查（不含 URL 等敏感信息）。 */
    public static String codeName(PlaybackException error) {
        if (error == null) {
            return "";
        }
        try {
            String name = error.getErrorCodeName();
            return name == null ? "" : name;
        } catch (Exception e) {
            return "";
        }
    }
}
