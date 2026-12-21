package top.kloping.teonlineplay.tv.player;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import com.google.android.exoplayer2.PlaybackException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import top.kloping.teonlineplay.tv.model.CollectionResult;
import top.kloping.teonlineplay.tv.model.Episode;
import top.kloping.teonlineplay.tv.model.PlaySource;
import top.kloping.teonlineplay.tv.net.ApiClient;
import top.kloping.teonlineplay.tv.net.ApiException;
import top.kloping.teonlineplay.tv.net.AsyncExecutor;

/**
 * 播放失败重试与换源状态机（PLAN §6.3）：
 * <pre>
 * 某源出错
 *   ├─ 同源是否已重试 1 次？──否──► 1 秒后重试同一源（保持进度）
 *   ├─ 本轮还有未试过的源？──是──► 切换到下一个未试源（保持进度）
 *   └─ 本轮全部试尽
 *        ├─ 未达最大轮数（2 轮）──► 重新调用 /api/video/collection 获取新时效地址
 *        │                            更新凭据、重建源列表，优先未试过的来源再试一轮
 *        └─ 已达上限 ──► onFatal，由界面展示 重试 / 换源 / 返回
 * </pre>
 * 所有回调均在主线程触发；最多 2 轮，杜绝无限重试。
 */
public final class PlaybackController {

    /** 控制器事件（主线程） */
    public interface Listener {
        /** 已切换到某个源并开始加载 */
        void onSourceChanged(PlaySource source, int index, int total);

        /** 正在自动恢复（同源重试 / 换源 / 重新取源），message 可直接展示 */
        void onRecovering(String message);

        /** 最终失败（或重新取源失败），error.getMessage() 为中文提示 */
        void onFatal(ApiException error);
    }

    public static final int MAX_ROUNDS = 2;
    public static final long RETRY_DELAY_MS = 1000L;

    private final PlayerEngine engine;
    private final ApiClient api;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Listener listener;

    private long vodId;
    private long episodeId;
    private String vodToken = "";
    private long curTimeSec;

    private List<PlaySource> sources = Collections.emptyList();
    private int currentIndex = -1;
    private int round;
    private int retriesForCurrent;
    private final Set<String> attemptedInRound = new HashSet<>();
    private final Set<String> triedIdentities = new HashSet<>();

    private long pendingPositionMs;
    private boolean refreshing;
    private boolean retryScheduled;
    private boolean released;
    /** 操作代次：用于丢弃手动换源/释放后过期的异步刷新回调 */
    private int generation;

    private final Runnable retryRunnable = new Runnable() {
        @Override
        public void run() {
            retryScheduled = false;
            if (released || currentIndex < 0 || currentIndex >= sources.size()) {
                return;
            }
            load(currentIndex, pendingPositionMs, true);
        }
    };

    private final PlayerEngine.Listener engineListener = new PlayerEngine.Listener() {
        @Override
        public void onPlaybackStateChanged(int state) {
            // 状态由界面直接订阅 PlayerEngine
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            // 同上
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            handlePlayerError(error);
        }

        @Override
        public void onRenderedFirstFrame() {
            // 首帧回调由界面直接订阅 PlayerEngine
        }
    };

    public PlaybackController(PlayerEngine engine, ApiClient api) {
        this.engine = engine;
        this.api = api;
        this.engine.addListener(engineListener);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * 用初始分集播放信息启动播放。
     *
     * @param vodId            影片 id
     * @param episode          当前分集（提供 id / vod_token / cur_time）
     * @param initialCollection 首次 /api/video/collection 的返回；传 null 则由控制器先重新取源
     */
    public void start(long vodId, Episode episode, CollectionResult initialCollection) {
        if (released || episode == null) {
            return;
        }
        generation++;
        cancelRetry();
        this.vodId = vodId;
        this.episodeId = episode.id;
        this.vodToken = episode.vodToken == null ? "" : episode.vodToken;
        this.curTimeSec = episode.curTime;
        this.sources = Collections.emptyList();
        this.currentIndex = -1;
        this.attemptedInRound.clear();
        this.triedIdentities.clear();
        this.pendingPositionMs = 0L;
        this.retriesForCurrent = 0;
        this.refreshing = false;
        this.round = 1;

        if (initialCollection == null) {
            refreshSources();
            return;
        }
        updateCredentials(initialCollection);
        List<PlaySource> list = PlaySourcePolicy.build(initialCollection);
        if (list.isEmpty()) {
            notifyFatal(new ApiException(ApiException.Type.EMPTY, "该分集暂无可用播放地址"));
            return;
        }
        applySources(list);
        int index = nextUntriedIndex();
        if (index < 0) {
            notifyFatal(new ApiException(ApiException.Type.EMPTY, "该分集暂无可用播放地址"));
            return;
        }
        load(index, 0L, true);
    }

    /** 手动换源，尽量保持当前播放位置。 */
    public void switchSource(int index) {
        switchSource(index, -1L);
    }

    /**
     * 手动换源。
     *
     * @param keepPositionMs 指定起播位置（毫秒）；传负数表示自动取当前播放位置
     */
    public void switchSource(int index, long keepPositionMs) {
        if (released || index < 0 || index >= sources.size()) {
            return;
        }
        generation++;
        cancelRetry();
        refreshing = false;
        retriesForCurrent = 0;
        round = Math.max(round, 1);
        long position = keepPositionMs >= 0 ? keepPositionMs : safeCurrentPosition();
        if (position <= 0) {
            position = pendingPositionMs;
        }
        pendingPositionMs = Math.max(0L, position);
        load(index, pendingPositionMs, true);
    }

    /** 按列表顺序切到下一个源（循环）。 */
    public void switchToNextSource() {
        if (sources.isEmpty()) {
            return;
        }
        int next = currentIndex < 0 ? 0 : (currentIndex + 1) % sources.size();
        switchSource(next);
    }

    /** 最终失败后由界面「重试」调用：重置轮次，重新尝试现有来源；无来源时重新取源。 */
    public void retry() {
        if (released) {
            return;
        }
        generation++;
        cancelRetry();
        refreshing = false;
        round = 1;
        retriesForCurrent = 0;
        attemptedInRound.clear();
        if (sources.isEmpty()) {
            refreshSources();
            return;
        }
        int index = nextUntriedIndex();
        if (index < 0) {
            index = 0;
        }
        load(index, pendingPositionMs, true);
    }

    public List<PlaySource> getSources() {
        return sources;
    }

    public int getCurrentIndex() {
        return currentIndex;
    }

    public PlaySource getCurrentSource() {
        return currentIndex >= 0 && currentIndex < sources.size() ? sources.get(currentIndex) : null;
    }

    public boolean isRefreshing() {
        return refreshing;
    }

    /** 解除监听并释放引擎，取消所有延时与异步刷新回调。 */
    public void release() {
        if (released) {
            return;
        }
        released = true;
        generation++;
        cancelRetry();
        handler.removeCallbacksAndMessages(null);
        listener = null;
        engine.removeListener(engineListener);
        engine.release();
    }

    // ---------------------------------------------------------------- 引擎错误处理

    private void handlePlayerError(PlaybackException error) {
        if (released || refreshing || retryScheduled) {
            return;
        }
        long position = safeCurrentPosition();
        if (position > 0) {
            pendingPositionMs = position;
        }
        String reason = PlaybackErrors.describe(error);

        // 1) 同一源先重试 1 次
        if (retriesForCurrent < 1) {
            retriesForCurrent++;
            notifyRecovering("播放中断，正在重试（" + reason + "）");
            scheduleRetry();
            return;
        }

        // 2) 本轮还有未尝试的源
        int next = nextUntriedIndex();
        if (next >= 0) {
            retriesForCurrent = 0;
            notifyRecovering("播放源异常，正在切换来源（" + reason + "）");
            load(next, pendingPositionMs, true);
            return;
        }

        // 3) 本轮全部试尽：未到最大轮数则重新取源
        if (round < MAX_ROUNDS) {
            refreshSources();
            return;
        }

        notifyFatal(new ApiException(ApiException.Type.PLAYBACK, reason + "，请重试或更换来源"));
    }

    private void scheduleRetry() {
        cancelRetry();
        retryScheduled = true;
        handler.postDelayed(retryRunnable, RETRY_DELAY_MS);
    }

    private void cancelRetry() {
        handler.removeCallbacks(retryRunnable);
        retryScheduled = false;
    }

    // ---------------------------------------------------------------- 加载与取源

    private void load(int index, long startPositionMs, boolean autoPlay) {
        if (released || index < 0 || index >= sources.size()) {
            return;
        }
        cancelRetry();
        currentIndex = index;
        pendingPositionMs = Math.max(0L, startPositionMs);
        PlaySource source = sources.get(index);
        attemptedInRound.add(source.url);
        triedIdentities.add(identityKey(source));
        Map<String, String> headers = SourceHeaders.resolve(source.headerJson, source.url);
        notifySourceChanged(source, index, sources.size());
        engine.load(source.url, headers, pendingPositionMs, autoPlay);
    }

    /**
     * 本轮全部源失败后重新调用 collection（更新后的时效地址）。
     * 使用 generation 防止过期回调覆盖用户手动换源/重试。
     */
    private void refreshSources() {
        if (released || refreshing) {
            return;
        }
        refreshing = true;
        cancelRetry();
        final int gen = ++generation;
        notifyRecovering("播放地址可能已失效，正在重新获取…");
        api.collectionAsync(vodId, episodeId, vodToken, curTimeSec,
                new AsyncExecutor.Callback<CollectionResult>() {
                    @Override
                    public void onSuccess(CollectionResult result) {
                        if (released || gen != generation) {
                            return;
                        }
                        refreshing = false;
                        updateCredentials(result);
                        List<PlaySource> fresh = PlaySourcePolicy.build(result);
                        if (fresh.isEmpty()) {
                            notifyFatal(new ApiException(ApiException.Type.EMPTY, "该分集暂无可用播放地址"));
                            return;
                        }
                        round = Math.min(MAX_ROUNDS, round + 1);
                        applySources(fresh);
                        int index = nextUntriedIndex();
                        if (index < 0) {
                            index = 0;
                        }
                        load(index, pendingPositionMs, true);
                    }

                    @Override
                    public void onError(ApiException error) {
                        if (released || gen != generation) {
                            return;
                        }
                        refreshing = false;
                        notifyFatal(error);
                    }
                });
    }

    /** 重建源列表：未尝试过的来源（按名称+域名判断）排在前面。 */
    private void applySources(List<PlaySource> fresh) {
        List<PlaySource> preferred = new ArrayList<>(fresh.size());
        List<PlaySource> tried = new ArrayList<>();
        for (PlaySource source : fresh) {
            if (triedIdentities.contains(identityKey(source))) {
                tried.add(source);
            } else {
                preferred.add(source);
            }
        }
        preferred.addAll(tried);
        sources = Collections.unmodifiableList(preferred);
        attemptedInRound.clear();
        retriesForCurrent = 0;
        currentIndex = -1;
    }

    private int nextUntriedIndex() {
        for (int i = 0; i < sources.size(); i++) {
            if (!attemptedInRound.contains(sources.get(i).url)) {
                return i;
            }
        }
        return -1;
    }

    private void updateCredentials(CollectionResult result) {
        if (result == null) {
            return;
        }
        if (result.vodToken != null && !result.vodToken.isEmpty()) {
            vodToken = result.vodToken;
        }
        if (result.curTime > 0) {
            curTimeSec = result.curTime;
        }
    }

    private long safeCurrentPosition() {
        try {
            return engine.getCurrentPosition();
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    private static String identityKey(PlaySource source) {
        String host = "";
        try {
            host = Uri.parse(source.url).getHost();
        } catch (Exception ignored) {
            // ignore
        }
        return source.name + '|' + (host == null ? "" : host);
    }

    private void notifySourceChanged(PlaySource source, int index, int total) {
        Listener current = listener;
        if (current != null) {
            current.onSourceChanged(source, index, total);
        }
    }

    private void notifyRecovering(String message) {
        Listener current = listener;
        if (current != null) {
            current.onRecovering(message);
        }
    }

    private void notifyFatal(ApiException error) {
        Listener current = listener;
        if (current != null) {
            current.onFatal(error);
        }
    }
}
