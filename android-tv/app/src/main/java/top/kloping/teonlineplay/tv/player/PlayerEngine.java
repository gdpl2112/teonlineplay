package top.kloping.teonlineplay.tv.player;

import android.content.Context;
import android.net.Uri;
import android.view.SurfaceView;

import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.SimpleExoPlayer;
import com.google.android.exoplayer2.source.hls.HlsMediaSource;
import com.google.android.exoplayer2.upstream.DataSource;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import top.kloping.teonlineplay.tv.net.Protocol;

/**
 * ExoPlayer 2.18.7 的轻量封装：直接播放上游 HLS（m3u8 + TS），不依赖 AndroidX UI 模块。
 * <p>职责：创建/释放单实例播放器、SurfaceView 绑定、构建 HLS MediaSource（含源级请求头）、
 * 播放/暂停/跳转/进度读取，以及把状态/错误回调转发给多个监听者（控制器 + 界面）。
 */
public final class PlayerEngine {

    /** 播放器事件（均在主线程回调） */
    public interface Listener {
        void onPlaybackStateChanged(int state);

        void onIsPlayingChanged(boolean isPlaying);

        void onPlayerError(PlaybackException error);

        /** 首帧已渲染到画面（每次加载新媒体源触发一次） */
        void onRenderedFirstFrame();
    }

    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 20_000;

    private final SimpleExoPlayer player;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    /** 统计当前播放流的实时下载速度（m3u8 清单 + TS 分片） */
    private final NetworkSpeedMeter speedMeter = new NetworkSpeedMeter();
    private boolean released;

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlaybackStateChanged(int state) {
            for (Listener listener : listeners) {
                listener.onPlaybackStateChanged(state);
            }
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            for (Listener listener : listeners) {
                listener.onIsPlayingChanged(isPlaying);
            }
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            for (Listener listener : listeners) {
                listener.onPlayerError(error);
            }
        }

        @Override
        public void onRenderedFirstFrame() {
            for (Listener listener : listeners) {
                listener.onRenderedFirstFrame();
            }
        }
    };

    public PlayerEngine(Context context) {
        this.player = new SimpleExoPlayer.Builder(context.getApplicationContext()).build();
        this.player.addListener(playerListener);
    }

    public void addListener(Listener listener) {
        if (listener != null && !released) {
            listeners.addIfAbsent(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    /**
     * 加载并准备一个 HLS 播放源。
     *
     * @param url             上游 m3u8 地址（已含时效参数）
     * @param headers         源级自定义请求头（来自 header_json，可为空）
     * @param startPositionMs 起播位置（毫秒，0 为从头）
     * @param playWhenReady   准备完成后是否自动播放
     */
    public void load(String url, Map<String, String> headers, long startPositionMs, boolean playWhenReady) {
        if (released) {
            return;
        }
        DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory()
                .setUserAgent(Protocol.API_USER_AGENT)
                .setConnectTimeoutMs(CONNECT_TIMEOUT_MS)
                .setReadTimeoutMs(READ_TIMEOUT_MS)
                .setAllowCrossProtocolRedirects(true);
        if (headers != null && !headers.isEmpty()) {
            // 仅作为该源的默认请求属性；API 的 token/sign 不得进入这里
            httpFactory.setDefaultRequestProperties(headers);
        }
        // 统计当前流实际下载字节数，供播放 OSD 显示实时网速
        speedMeter.reset();
        DataSource.Factory dataSourceFactory = new CountingDataSource.Factory(httpFactory, speedMeter);
        HlsMediaSource mediaSource = new HlsMediaSource.Factory(dataSourceFactory)
                .createMediaSource(MediaItem.fromUri(Uri.parse(url)));
        player.setMediaSource(mediaSource, Math.max(0L, startPositionMs));
        player.prepare();
        player.setPlayWhenReady(playWhenReady);
    }

    /** 绑定/解绑画面。传 null 可解除当前 SurfaceView。 */
    public void setVideoSurfaceView(SurfaceView surfaceView) {
        if (!released) {
            player.setVideoSurfaceView(surfaceView);
        }
    }

    public void play() {
        if (!released) {
            player.setPlayWhenReady(true);
        }
    }

    public void pause() {
        if (!released) {
            player.setPlayWhenReady(false);
        }
    }

    /** 跳转到指定毫秒位置（自动钳制到 [0, duration-1s]）。 */
    public void seekTo(long positionMs) {
        if (released) {
            return;
        }
        long target = Math.max(0L, positionMs);
        long duration = player.getDuration();
        if (duration > 0 && target >= duration) {
            target = Math.max(0L, duration - 1000L);
        }
        player.seekTo(target);
    }

    public long getCurrentPosition() {
        return released ? 0L : Math.max(0L, player.getCurrentPosition());
    }

    /** 总时长（毫秒）；未知时返回 0。 */
    public long getDuration() {
        if (released) {
            return 0L;
        }
        long duration = player.getDuration();
        return duration > 0 ? duration : 0L;
    }

    /**
     * 已缓冲到的位置（毫秒，时间轴位置），用于界面绘制缓冲进度段。
     * 未知总时长或异常时回退为当前位置 + 向前缓冲时长。
     */
    public long getBufferedPosition() {
        if (released) {
            return 0L;
        }
        long position = getCurrentPosition();
        long duration = getDuration();
        long buffered;
        try {
            buffered = player.getBufferedPosition();
            if (buffered <= 0L) {
                buffered = position + Math.max(0L, player.getTotalBufferedDuration());
            }
        } catch (RuntimeException e) {
            buffered = position;
        }
        if (buffered < position) {
            buffered = position;
        }
        if (duration > 0L && buffered > duration) {
            buffered = duration;
        }
        return buffered;
    }

    public boolean isPlaying() {
        return !released && player.isPlaying();
    }

    public int getPlaybackState() {
        return released ? Player.STATE_IDLE : player.getPlaybackState();
    }

    public boolean isReleased() {
        return released;
    }

    /** 清空网速统计（开始新播放/换集时调用）。 */
    public void resetNetworkSpeed() {
        speedMeter.reset();
    }

    /** 重置采样基准但保留累计（页面恢复前台时调用，避免把后台暂停时长计入速率）。 */
    public void restartNetworkSampling() {
        speedMeter.restart();
    }

    /** 采样当前流的平均下载速率（字节/秒）；由界面每秒调用一次。 */
    public long sampleNetworkSpeedBytesPerSec() {
        return released ? 0L : speedMeter.sampleBytesPerSecond();
    }

    /** 释放播放器（可重复调用）。调用后所有操作变为无操作，不再回调监听者。 */
    public void release() {
        if (released) {
            return;
        }
        released = true;
        listeners.clear();
        try {
            player.removeListener(playerListener);
            player.release();
        } catch (RuntimeException ignored) {
            // 释放阶段的异常不再向上抛
        }
    }
}
