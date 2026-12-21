package top.kloping.teonlineplay.tv.util;

import java.util.Locale;

/**
 * 播放时长格式化（与现有前端 {@code App.vue} 的 formatMinutes 语义保持一致）。
 */
public final class DurationUtil {

    private DurationUtil() {
    }

    /**
     * 把上游时长裁剪到分钟：{@code 0:19:59.120000 → 20 分}、{@code 1:05:30 → 1 小时 5 分}。
     * 兼容 H:MM:SS(.微秒)、MM:SS 与纯秒数三种写法，无法解析时返回空串。
     */
    public static String formatMinutes(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return "";
        }
        String[] parts = text.split(":");
        if (parts.length == 0) {
            return "";
        }
        double[] nums = new double[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                nums[i] = Double.parseDouble(parts[i].trim());
            } catch (NumberFormatException e) {
                return "";
            }
            if (Double.isNaN(nums[i]) || Double.isInfinite(nums[i])) {
                return "";
            }
        }
        double hours = 0;
        double minutes = 0;
        double seconds = 0;
        if (parts.length >= 3) {
            hours = nums[0];
            minutes = nums[1];
            seconds = nums[2];
        } else if (parts.length == 2) {
            minutes = nums[0];
            seconds = nums[1];
        } else {
            seconds = nums[0];
        }
        long totalMinutes = Math.max(1L, Math.round(hours * 60 + minutes + seconds / 60.0));
        long h = totalMinutes / 60;
        long m = totalMinutes % 60;
        if (h == 0) {
            return m + " 分";
        }
        return m == 0 ? (h + " 小时") : (h + " 小时 " + m + " 分");
    }

    /** 毫秒 → 时钟文本（{@code mm:ss} 或 {@code h:mm:ss}）。 */
    public static String formatClock(long positionMs) {
        long totalSeconds = Math.max(0L, positionMs / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
    }
}
