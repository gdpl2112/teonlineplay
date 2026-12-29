package top.kloping.teonlineplay.tv.ui;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;

import top.kloping.teonlineplay.tv.R;
import top.kloping.teonlineplay.tv.model.CollectionResult;
import top.kloping.teonlineplay.tv.model.Episode;
import top.kloping.teonlineplay.tv.model.PlaySource;
import top.kloping.teonlineplay.tv.model.VideoDetail;
import top.kloping.teonlineplay.tv.net.ApiClient;
import top.kloping.teonlineplay.tv.net.ApiException;
import top.kloping.teonlineplay.tv.net.AsyncExecutor;
import top.kloping.teonlineplay.tv.player.NetworkSpeedMeter;
import top.kloping.teonlineplay.tv.player.PlaySourcePolicy;
import top.kloping.teonlineplay.tv.player.PlaybackController;
import top.kloping.teonlineplay.tv.player.PlayerEngine;
import top.kloping.teonlineplay.tv.util.DurationUtil;

/**
 * 播放页：SurfaceView 全屏播放 + 自绘 OSD + 遥控器按键映射 + 换源/重试错误面板。
 * <p>数据流：detail（取分集凭据）→ collection（取时效播放源）→ PlaybackController 直连上游 HLS。
 * OSD 显示 4 秒无操作自动隐藏；隐藏时方向键/确定/菜单/媒体键均可唤起。
 */
public class PlayerActivity extends BaseActivity {

    public static final String EXTRA_VOD_ID = "vod_id";
    public static final String EXTRA_EPISODE_INDEX = "episode_index";
    /** 分集唯一 id（优先于 episode_index 定位，避免同集号的正常集/SP 混淆） */
    public static final String EXTRA_EPISODE_ID = "episode_id";

    private static final long OSD_AUTO_HIDE_MS = 4000L;
    private static final long SEEK_STEP_MS = 10000L;
    private static final long POLL_INTERVAL_MS = 500L;
    private static final long SPEED_INTERVAL_MS = 1000L;

    private FrameLayout rootContainer;
    private SurfaceView surfaceView;
    private LinearLayout bufferingBox;
    private LinearLayout osdTop;
    private LinearLayout osdBottom;
    private LinearLayout errorPanel;
    private StateView loadingView;

    private TextView tvPlayerTitle;
    private TextView tvPlayerSource;
    private TextView tvNetworkSpeed;
    private TextView tvPosition;
    private TextView tvDuration;
    private TextView tvRecovering;
    private TextView tvErrorMessage;
    private BufferedProgressView progressPlay;
    private Button btnPlayPause;
    private Button btnSwitchSource;
    private Button btnExit;
    private Button btnErrorRetry;
    private Button btnErrorSource;
    private Button btnErrorBack;

    private PlayerEngine engine;
    private PlaybackController controller;
    private ApiClient api;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private long vodId;
    private int episodeIndex;
    private long episodeId;
    private int loadSeq;
    private boolean hasSource;
    private boolean loadingShowing;
    private boolean errorShowing;
    private boolean polling;
    private boolean speedTicking;
    private long lastSpeedBps;

    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            if (!polling) {
                return;
            }
            if (isFinishing() || engine == null) {
                polling = false;
                return;
            }
            updateProgressUi();
            if (engine.isPlaying()) {
                handler.postDelayed(this, POLL_INTERVAL_MS);
            } else {
                polling = false;
            }
        }
    };

    /** 每秒更新一次当前播放流的下载速率；OSD 隐藏时仍刷新数值，显示时直接使用最新值。 */
    private final Runnable speedTicker = new Runnable() {
        @Override
        public void run() {
            if (!speedTicking) {
                return;
            }
            if (isFinishing() || engine == null) {
                speedTicking = false;
                return;
            }
            lastSpeedBps = engine.sampleNetworkSpeedBytesPerSec();
            if (tvNetworkSpeed != null) {
                tvNetworkSpeed.setText(NetworkSpeedMeter.formatSpeed(lastSpeedBps));
            }
            // OSD 可见时同步刷新缓冲进度（暂停/缓冲阶段进度轮询会停止，这里兜底每秒更新）
            if (osdBottom.getVisibility() == View.VISIBLE) {
                updateProgressUi();
            }
            handler.postDelayed(this, SPEED_INTERVAL_MS);
        }
    };

    private final Runnable hideOsdRunnable = new Runnable() {
        @Override
        public void run() {
            if (errorShowing || loadingShowing) {
                return;
            }
            hideOsdInternal(true);
        }
    };

    private final PlayerEngine.Listener engineListener = new PlayerEngine.Listener() {
        @Override
        public void onPlaybackStateChanged(int state) {
            if (!hasSource || loadingShowing || errorShowing) {
                return;
            }
            if (state == Player.STATE_BUFFERING || state == Player.STATE_IDLE) {
                bufferingBox.setVisibility(View.VISIBLE);
            } else if (state == Player.STATE_READY || state == Player.STATE_ENDED) {
                bufferingBox.setVisibility(View.GONE);
            }
            if (state == Player.STATE_ENDED) {
                stopPolling();
                updatePlayPauseLabel();
                updateProgressUi();
                showOsd();
            }
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            updatePlayPauseLabel();
            if (isPlaying) {
                bufferingBox.setVisibility(View.GONE);
                tvRecovering.setVisibility(View.GONE);
                startPolling();
            } else {
                stopPolling();
                updateProgressUi();
            }
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            if (hasSource && !loadingShowing && !errorShowing) {
                bufferingBox.setVisibility(View.VISIBLE);
            }
        }

        @Override
        public void onRenderedFirstFrame() {
            if (!errorShowing) {
                bufferingBox.setVisibility(View.GONE);
            }
        }
    };

    private final PlaybackController.Listener controllerListener = new PlaybackController.Listener() {
        @Override
        public void onSourceChanged(PlaySource source, int index, int total) {
            hasSource = true;
            hideErrorPanel();
            hideLoadingState();
            tvPlayerSource.setText(getString(R.string.source_fmt, source.name, index + 1, total));
            updatePlayPauseLabel();
            updateProgressUi();
            if (!errorShowing) {
                bufferingBox.setVisibility(View.VISIBLE);
            }
        }

        @Override
        public void onRecovering(String message) {
            if (errorShowing || loadingShowing) {
                return;
            }
            tvRecovering.setText(message == null ? "" : message);
            tvRecovering.setVisibility(View.VISIBLE);
            bufferingBox.setVisibility(View.VISIBLE);
        }

        @Override
        public void onFatal(ApiException error) {
            boolean canSwitch = controller != null && controller.getSources().size() > 1;
            showErrorPanel(error == null ? null : error.getMessage(), canSwitch);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_player);

        vodId = getIntent().getLongExtra(EXTRA_VOD_ID, 0L);
        episodeIndex = getIntent().getIntExtra(EXTRA_EPISODE_INDEX, 1);
        episodeId = getIntent().getLongExtra(EXTRA_EPISODE_ID, 0L);

        bindViews();
        api = ApiClient.get(this);

        surfaceView = (SurfaceView) findViewById(R.id.surface_view);
        engine = new PlayerEngine(this);
        engine.setVideoSurfaceView(surfaceView);
        engine.addListener(engineListener);
        controller = new PlaybackController(engine, api);
        controller.setListener(controllerListener);

        startLoading();
    }

    private void bindViews() {
        rootContainer = (FrameLayout) findViewById(R.id.root_container);
        surfaceView = (SurfaceView) findViewById(R.id.surface_view);
        bufferingBox = (LinearLayout) findViewById(R.id.buffering_box);
        osdTop = (LinearLayout) findViewById(R.id.osd_top);
        osdBottom = (LinearLayout) findViewById(R.id.osd_bottom);
        errorPanel = (LinearLayout) findViewById(R.id.error_panel);
        loadingView = (StateView) findViewById(R.id.loading_view);

        tvPlayerTitle = (TextView) findViewById(R.id.tv_player_title);
        tvPlayerSource = (TextView) findViewById(R.id.tv_player_source);
        tvNetworkSpeed = (TextView) findViewById(R.id.tv_network_speed);
        tvPosition = (TextView) findViewById(R.id.tv_position);
        tvDuration = (TextView) findViewById(R.id.tv_duration);
        tvRecovering = (TextView) findViewById(R.id.tv_recovering);
        tvErrorMessage = (TextView) findViewById(R.id.tv_error_message);
        progressPlay = (BufferedProgressView) findViewById(R.id.progress_play);

        btnPlayPause = (Button) findViewById(R.id.btn_play_pause);
        btnSwitchSource = (Button) findViewById(R.id.btn_switch_source);
        btnExit = (Button) findViewById(R.id.btn_exit);
        btnErrorRetry = (Button) findViewById(R.id.btn_error_retry);
        btnErrorSource = (Button) findViewById(R.id.btn_error_source);
        btnErrorBack = (Button) findViewById(R.id.btn_error_back);

        btnPlayPause.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlayPause();
                scheduleHideOsd();
            }
        });
        btnSwitchSource.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                switchSourceFromOsd();
            }
        });
        btnExit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        btnErrorRetry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onErrorRetry();
            }
        });
        btnErrorSource.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onErrorSwitchSource();
            }
        });
        btnErrorBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
    }

    // ---------------------------------------------------------------- 初始加载

    private void hideLoadingState() {
        loadingShowing = false;
        loadingView.hide();
    }

    private void startLoading() {
        final int seq = ++loadSeq;
        hasSource = false;
        loadingShowing = true;
        polling = false;
        lastSpeedBps = 0L;
        if (engine != null) {
            engine.resetNetworkSpeed();
        }
        handler.removeCallbacks(progressTicker);
        if (tvNetworkSpeed != null) {
            tvNetworkSpeed.setText(NetworkSpeedMeter.formatSpeed(0L));
            tvNetworkSpeed.setVisibility(View.GONE);
        }
        hideErrorPanel();
        hideOsdInternal(false);
        bufferingBox.setVisibility(View.GONE);
        tvRecovering.setVisibility(View.GONE);
        loadingView.showLoading(getString(R.string.loading_play));

        api.detailAsync(vodId, new AsyncExecutor.Callback<VideoDetail>() {
            @Override
            public void onSuccess(VideoDetail detail) {
                if (isFinishing() || seq != loadSeq) {
                    return;
                }
                if (detail.episodes.isEmpty()) {
                    showErrorPanel(getString(R.string.err_episodes_empty), false);
                    return;
                }
                // 优先按唯一分集 id 定位（同名同集号的正常集/SP 可正确区分），旧入口回退集数序号
                Episode episode = episodeId > 0L ? detail.findEpisodeById(episodeId) : null;
                if (episode == null) {
                    episode = detail.findEpisode(episodeIndex);
                }
                if (episode == null) {
                    episode = detail.episodes.get(0);
                }
                final Episode picked = episode;
                tvPlayerTitle.setText(getString(R.string.player_title_fmt, detail.name, picked.displayName()));
                api.collectionAsync(vodId, picked.id, picked.vodToken, picked.curTime,
                        new AsyncExecutor.Callback<CollectionResult>() {
                            @Override
                            public void onSuccess(CollectionResult collection) {
                                if (isFinishing() || seq != loadSeq) {
                                    return;
                                }
                                if (PlaySourcePolicy.build(collection).isEmpty()) {
                                    showErrorPanel(getString(R.string.err_no_source), false);
                                    return;
                                }
                                controller.start(vodId, picked, collection);
                            }

                            @Override
                            public void onError(ApiException error) {
                                if (isFinishing() || seq != loadSeq) {
                                    return;
                                }
                                showErrorPanel(error.getMessage(), false);
                            }
                        });
            }

            @Override
            public void onError(ApiException error) {
                if (isFinishing() || seq != loadSeq) {
                    return;
                }
                showErrorPanel(error.getMessage(), false);
            }
        });
    }

    // ---------------------------------------------------------------- 错误面板

    private void showErrorPanel(String message, boolean canSwitch) {
        loadingShowing = false;
        loadingView.hide();
        errorShowing = true;
        handler.removeCallbacks(hideOsdRunnable);
        osdTop.setVisibility(View.GONE);
        osdBottom.setVisibility(View.GONE);
        tvNetworkSpeed.setVisibility(View.GONE);
        bufferingBox.setVisibility(View.GONE);
        tvRecovering.setVisibility(View.GONE);

        String text = message == null || message.trim().isEmpty()
                ? getString(R.string.error_title) : message;
        tvErrorMessage.setText(text);
        btnErrorSource.setVisibility(canSwitch ? View.VISIBLE : View.GONE);
        errorPanel.setVisibility(View.VISIBLE);
        btnErrorRetry.post(new Runnable() {
            @Override
            public void run() {
                if (errorShowing && !isFinishing()) {
                    btnErrorRetry.requestFocus();
                }
            }
        });
    }

    private void hideErrorPanel() {
        errorShowing = false;
        errorPanel.setVisibility(View.GONE);
    }

    private void onErrorRetry() {
        hideErrorPanel();
        if (controller == null || controller.getSources().isEmpty()) {
            startLoading();
        } else {
            hasSource = true;
            bufferingBox.setVisibility(View.VISIBLE);
            controller.retry();
        }
    }

    private void onErrorSwitchSource() {
        if (controller == null || controller.getSources().size() <= 1) {
            showErrorPanel(getString(R.string.toast_only_one_source), false);
            return;
        }
        hideErrorPanel();
        hasSource = true;
        bufferingBox.setVisibility(View.VISIBLE);
        controller.switchToNextSource();
    }

    // ---------------------------------------------------------------- 播放控制

    private void togglePlayPause() {
        if (engine == null || !hasSource) {
            return;
        }
        if (engine.isPlaying()) {
            engine.pause();
        } else {
            if (engine.getPlaybackState() == Player.STATE_ENDED) {
                engine.seekTo(0L);
            }
            engine.play();
        }
        updatePlayPauseLabel();
    }

    private void seekBy(long deltaMs) {
        if (engine == null || !hasSource) {
            return;
        }
        long target = engine.getCurrentPosition() + deltaMs;
        engine.seekTo(target);
        updateProgressUi();
    }

    private void switchSourceFromOsd() {
        if (controller == null || controller.getSources().size() <= 1) {
            Toast.makeText(this, R.string.toast_only_one_source, Toast.LENGTH_SHORT).show();
            scheduleHideOsd();
            return;
        }
        bufferingBox.setVisibility(View.VISIBLE);
        controller.switchToNextSource();
        scheduleHideOsd();
    }

    private void updatePlayPauseLabel() {
        if (btnPlayPause == null) {
            return;
        }
        boolean playing = engine != null && engine.isPlaying();
        btnPlayPause.setText(playing ? R.string.label_pause : R.string.label_play);
    }

    private void updateProgressUi() {
        if (engine == null || tvPosition == null) {
            return;
        }
        long pos = engine.getCurrentPosition();
        long duration = engine.getDuration();
        long buffered = engine.getBufferedPosition();
        tvPosition.setText(DurationUtil.formatClock(pos));
        tvDuration.setText(duration > 0
                ? DurationUtil.formatClock(duration) : getString(R.string.error_duration_unknown));
        progressPlay.setProgress(pos, buffered, duration);
    }

    private void startPolling() {
        if (polling) {
            return;
        }
        polling = true;
        handler.removeCallbacks(progressTicker);
        handler.post(progressTicker);
    }

    private void stopPolling() {
        polling = false;
        handler.removeCallbacks(progressTicker);
    }

    // ---------------------------------------------------------------- OSD 显隐

    private boolean osdVisible() {
        return osdBottom.getVisibility() == View.VISIBLE;
    }

    private void showOsd() {
        if (errorShowing || loadingShowing || !hasSource) {
            return;
        }
        osdTop.setVisibility(View.VISIBLE);
        osdBottom.setVisibility(View.VISIBLE);
        tvNetworkSpeed.setText(NetworkSpeedMeter.formatSpeed(lastSpeedBps));
        tvNetworkSpeed.setVisibility(View.VISIBLE);
        updatePlayPauseLabel();
        updateProgressUi();
        scheduleHideOsd();
        btnPlayPause.requestFocus();
    }

    private void scheduleHideOsd() {
        handler.removeCallbacks(hideOsdRunnable);
        handler.postDelayed(hideOsdRunnable, OSD_AUTO_HIDE_MS);
    }

    private void hideOsdInternal(boolean moveFocusToRoot) {
        handler.removeCallbacks(hideOsdRunnable);
        osdTop.setVisibility(View.GONE);
        osdBottom.setVisibility(View.GONE);
        tvNetworkSpeed.setVisibility(View.GONE);
        if (moveFocusToRoot && !errorShowing && !loadingShowing) {
            rootContainer.requestFocus();
        }
    }

    private void startSpeedTicker() {
        if (speedTicking || engine == null) {
            return;
        }
        speedTicking = true;
        engine.restartNetworkSampling();
        handler.removeCallbacks(speedTicker);
        handler.postDelayed(speedTicker, SPEED_INTERVAL_MS);
    }

    private void stopSpeedTicker() {
        speedTicking = false;
        handler.removeCallbacks(speedTicker);
    }

    // ---------------------------------------------------------------- 遥控器按键

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        final int action = event.getAction();
        final int keyCode = event.getKeyCode();
        if (action == KeyEvent.ACTION_DOWN) {
            if (errorShowing) {
                if (keyCode == KeyEvent.KEYCODE_BACK) {
                    finish();
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (loadingShowing) {
                    finish();
                } else if (osdVisible()) {
                    hideOsdInternal(true);
                } else {
                    finish();
                }
                return true;
            }
            if (loadingShowing) {
                return true;
            }
            switch (keyCode) {
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    togglePlayPause();
                    showOrResetOsd();
                    return true;
                case KeyEvent.KEYCODE_MEDIA_PLAY:
                    if (engine != null) {
                        if (engine.getPlaybackState() == Player.STATE_ENDED) {
                            engine.seekTo(0L);
                        }
                        engine.play();
                        updatePlayPauseLabel();
                    }
                    showOrResetOsd();
                    return true;
                case KeyEvent.KEYCODE_MEDIA_PAUSE:
                    if (engine != null) {
                        engine.pause();
                        updatePlayPauseLabel();
                    }
                    showOrResetOsd();
                    return true;
                case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                    seekBy(SEEK_STEP_MS);
                    showOrResetOsd();
                    return true;
                case KeyEvent.KEYCODE_MEDIA_REWIND:
                    seekBy(-SEEK_STEP_MS);
                    showOrResetOsd();
                    return true;
                default:
                    break;
            }
            if (!osdVisible()) {
                switch (keyCode) {
                    case KeyEvent.KEYCODE_DPAD_CENTER:
                    case KeyEvent.KEYCODE_ENTER:
                    case KeyEvent.KEYCODE_BUTTON_A:
                    case KeyEvent.KEYCODE_DPAD_UP:
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                    case KeyEvent.KEYCODE_MENU:
                        showOsd();
                        return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                        seekBy(-SEEK_STEP_MS);
                        showOsd();
                        return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        seekBy(SEEK_STEP_MS);
                        showOsd();
                        return true;
                    default:
                        return super.dispatchKeyEvent(event);
                }
            }
            // OSD 可见：左右始终快退/快进 10 秒（不抢焦点）；上下循环切换 OSD 按钮焦点；确定激活按钮
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    scheduleHideOsd();
                    seekBy(-SEEK_STEP_MS);
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    scheduleHideOsd();
                    seekBy(SEEK_STEP_MS);
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    scheduleHideOsd();
                    focusOsdStep(-1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    scheduleHideOsd();
                    focusOsdStep(1);
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A:
                    scheduleHideOsd();
                    return super.dispatchKeyEvent(event);
                default:
                    scheduleHideOsd();
                    return super.dispatchKeyEvent(event);
            }
        }
        return super.dispatchKeyEvent(event);
    }

    /** OSD 按钮之间循环切换焦点：播放/暂停 → 换源 → 退出 → 播放/暂停。 */
    private void focusOsdStep(int step) {
        Button[] buttons = {btnPlayPause, btnSwitchSource, btnExit};
        View focused = getCurrentFocus();
        int current = -1;
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i] == focused) {
                current = i;
                break;
            }
        }
        int next;
        if (current < 0) {
            next = 0;
        } else {
            next = (current + step + buttons.length) % buttons.length;
        }
        buttons[next].requestFocus();
    }

    private void showOrResetOsd() {
        if (osdVisible()) {
            scheduleHideOsd();
        } else {
            showOsd();
        }
    }

    // ---------------------------------------------------------------- 生命周期

    @Override
    protected void onResume() {
        super.onResume();
        if (engine != null && engine.isPlaying()) {
            startPolling();
        }
        startSpeedTicker();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopPolling();
        stopSpeedTicker();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopPolling();
        stopSpeedTicker();
        if (engine != null && engine.isPlaying()) {
            engine.pause();
        }
    }

    @Override
    protected void onDestroy() {
        stopSpeedTicker();
        handler.removeCallbacksAndMessages(null);
        polling = false;
        if (controller != null) {
            controller.release();
            controller = null;
        }
        engine = null;
        super.onDestroy();
    }
}
