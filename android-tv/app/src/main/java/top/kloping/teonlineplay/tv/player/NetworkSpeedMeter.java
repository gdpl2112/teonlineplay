package top.kloping.teonlineplay.tv.player;

import android.os.SystemClock;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 播放网络测速器：统计 HLS 数据源实际读取到的字节数，并换算为每秒速率。
 * <p>字节计数在播放器加载线程累加（原子读写），采样与格式化在主线程每秒调用一次。
 * 仅统计当前播放流（m3u8 清单与 TS 分片）的下载量，不含图片等其他请求。
 */
public final class NetworkSpeedMeter {

    private final AtomicLong totalBytes = new AtomicLong(0L);
    private long lastSampleBytes;
    private long lastSampleTimeMs;

    /** 播放器读取到网络字节时调用（任意线程）。 */
    public void addBytes(int count) {
        if (count > 0) {
            totalBytes.addAndGet(count);
        }
    }

    /** 重新开始统计（换片/换集时清空累计并重置采样基准）。 */
    public void reset() {
        totalBytes.set(0L);
        lastSampleBytes = 0L;
        lastSampleTimeMs = SystemClock.elapsedRealtime();
    }

    /** 重置采样基准但不清空累计（页面回到前台时避免把暂停期间算进速率）。 */
    public void restart() {
        lastSampleBytes = totalBytes.get();
        lastSampleTimeMs = SystemClock.elapsedRealtime();
    }

    /**
     * 采样自上次调用以来的平均速率，单位字节/秒；采样间隔过短时返回 0。
     * 约定由主线程按固定周期调用（如每 1 秒）。
     */
    public long sampleBytesPerSecond() {
        long now = SystemClock.elapsedRealtime();
        long total = totalBytes.get();
        if (lastSampleTimeMs <= 0L) {
            lastSampleBytes = total;
            lastSampleTimeMs = now;
            return 0L;
        }
        long elapsed = now - lastSampleTimeMs;
        if (elapsed < 200L) {
            return 0L;
        }
        long delta = total - lastSampleBytes;
        if (delta < 0L) {
            // 统计被重置后旧基准失效
            delta = total;
        }
        lastSampleBytes = total;
        lastSampleTimeMs = now;
        return delta * 1000L / elapsed;
    }

    /** 格式化为「302KB/S」「1.02MB/S」；极低速或暂停时显示「0KB/S」。 */
    public static String formatSpeed(long bytesPerSecond) {
        if (bytesPerSecond <= 0L) {
            return "0KB/S";
        }
        if (bytesPerSecond >= 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.2fMB/S", bytesPerSecond / (1024.0 * 1024.0));
        }
        if (bytesPerSecond >= 1024L) {
            return Math.round(bytesPerSecond / 1024.0) + "KB/S";
        }
        return bytesPerSecond + "B/S";
    }
}
