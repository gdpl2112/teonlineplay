package top.kloping.teonlineplay.tv.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import top.kloping.teonlineplay.tv.R;
import top.kloping.teonlineplay.tv.image.ImageLoader;
import top.kloping.teonlineplay.tv.model.Episode;
import top.kloping.teonlineplay.tv.model.VideoDetail;
import top.kloping.teonlineplay.tv.net.ApiClient;
import top.kloping.teonlineplay.tv.net.ApiException;
import top.kloping.teonlineplay.tv.net.AsyncExecutor;
import top.kloping.teonlineplay.tv.session.SessionManager;
import top.kloping.teonlineplay.tv.util.EpisodeOrder;

/**
 * 影片详情与选集页：展示影片信息与分集网格。
 * <ul>
 *   <li>分集按整行分页（每页 = 可见整行数 × 5 列），上一页/下一页翻页，避免超长剧集一次铺满网格；</li>
 *   <li>「跳集」打开纯遥控器数字键盘面板，输入集数后直接定位到所在页并聚焦该集（不依赖输入法）；</li>
 *   <li>正序/倒序切换后回到列表顶部并聚焦首项；同集序号（如正常集与 SP 特别篇）稳定相邻展示并区分名称；</li>
 *   <li>默认焦点落在上次观看的分集（按唯一分集 id 记录），无记录则第 1 集。</li>
 * </ul>
 */
public class DetailActivity extends BaseActivity {

    public static final String EXTRA_VOD_ID = "vod_id";
    public static final String EXTRA_TITLE = "title";

    private static final String KEY_LAST_EPISODE_PREFIX = "last_episode_";
    private static final String KEY_LAST_EPISODE_ID_PREFIX = "last_episode_id_";
    private static final int GRID_COLUMNS = 5;
    private static final int EPISODE_ROW_HEIGHT_DP = 56;
    private static final int EPISODE_ROW_SPACING_DP = 10;

    private long vodId;
    private String fallbackTitle;
    private int loadSeq;
    private boolean descending;
    private int lastWatchedIndex;
    private long lastWatchedEpisodeId;

    /** 全部分集按当前排序后的顺序（分页数据源） */
    private List<Episode> sortedEpisodes = Collections.emptyList();
    private int pageSize = 10;
    private int currentPage = 1;
    private int totalPages = 1;

    private boolean jumpShowing;
    private final StringBuilder jumpDigits = new StringBuilder();

    private ApiClient api;
    private ImageLoader imageLoader;
    private VideoDetail detail;
    private EpisodeAdapter adapter;

    private LinearLayout detailContent;
    private FrameLayout jumpOverlay;
    private LinearLayout layoutJumpKeys;
    private ImageView ivPoster;
    private TextView tvTitle;
    private TextView tvMeta;
    private TextView tvCredit;
    private TextView tvBlurb;
    private TextView tvEpisodePage;
    private TextView tvJumpHint;
    private TextView tvJumpInput;
    private Button btnEpPrev;
    private Button btnEpNext;
    private Button btnJump;
    private Button btnJumpGo;
    private Button btnJumpCancel;
    private Button btnSortAsc;
    private Button btnSortDesc;
    private Button jumpFirstKey;
    private GridView gridEpisodes;
    private StateView stateView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);

        vodId = getIntent().getLongExtra(EXTRA_VOD_ID, 0L);
        fallbackTitle = getIntent().getStringExtra(EXTRA_TITLE);
        api = ApiClient.get(this);
        imageLoader = ImageLoader.get(this);

        detailContent = (LinearLayout) findViewById(R.id.detail_content);
        jumpOverlay = (FrameLayout) findViewById(R.id.jump_overlay);
        layoutJumpKeys = (LinearLayout) findViewById(R.id.layout_jump_keys);
        ivPoster = (ImageView) findViewById(R.id.iv_poster);
        tvTitle = (TextView) findViewById(R.id.tv_title);
        tvMeta = (TextView) findViewById(R.id.tv_meta);
        tvCredit = (TextView) findViewById(R.id.tv_credit);
        tvBlurb = (TextView) findViewById(R.id.tv_blurb);
        tvEpisodePage = (TextView) findViewById(R.id.tv_episode_page);
        tvJumpHint = (TextView) findViewById(R.id.tv_jump_hint);
        tvJumpInput = (TextView) findViewById(R.id.tv_jump_input);
        btnEpPrev = (Button) findViewById(R.id.btn_ep_prev);
        btnEpNext = (Button) findViewById(R.id.btn_ep_next);
        btnJump = (Button) findViewById(R.id.btn_jump);
        btnJumpGo = (Button) findViewById(R.id.btn_jump_go);
        btnJumpCancel = (Button) findViewById(R.id.btn_jump_cancel);
        btnSortAsc = (Button) findViewById(R.id.btn_sort_asc);
        btnSortDesc = (Button) findViewById(R.id.btn_sort_desc);
        gridEpisodes = (GridView) findViewById(R.id.grid_episodes);
        stateView = (StateView) findViewById(R.id.state_view);

        if (fallbackTitle != null && !fallbackTitle.isEmpty()) {
            tvTitle.setText(fallbackTitle);
        }
        lastWatchedIndex = prefs().getInt(KEY_LAST_EPISODE_PREFIX + vodId, 0);
        lastWatchedEpisodeId = prefs().getLong(KEY_LAST_EPISODE_ID_PREFIX + vodId, 0L);

        adapter = new EpisodeAdapter(this, new EpisodeAdapter.OnEpisodeClickListener() {
            @Override
            public void onEpisodeClick(Episode episode) {
                openPlayer(episode);
            }
        });
        gridEpisodes.setAdapter(adapter);

        buildJumpKeypad();

        btnEpPrev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentPage > 1) {
                    ensurePageSize();
                    renderPage(currentPage - 1, 0, btnEpPrev);
                }
            }
        });
        btnEpNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentPage < totalPages) {
                    ensurePageSize();
                    renderPage(currentPage + 1, 0, btnEpNext);
                }
            }
        });
        btnJump.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showJumpDialog();
            }
        });
        btnJumpGo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmJump();
            }
        });
        btnJumpCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideJumpDialog(true);
            }
        });
        btnSortAsc.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleSort(false);
            }
        });
        btnSortDesc.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleSort(true);
            }
        });

        updateSortButtons();
        loadDetail();
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(SessionManager.PREFS_NAME, MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- 数字跳集键盘

    private void buildJumpKeypad() {
        layoutJumpKeys.removeAllViews();
        jumpFirstKey = null;
        String clear = getString(R.string.jump_clear);
        String delete = getString(R.string.jump_delete);
        String[][] rows = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {clear, "0", delete}
        };
        for (int r = 0; r < rows.length; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (r > 0) {
                rowParams.topMargin = Ui.dp(this, 5);
            }
            for (int c = 0; c < rows[r].length; c++) {
                final String label = rows[r][c];
                Button key = Ui.pillButton(this, label, 14f);
                key.setPadding(0, 0, 0, 0);
                LinearLayout.LayoutParams keyParams = new LinearLayout.LayoutParams(
                        0, Ui.dp(this, 34), 1f);
                if (c > 0) {
                    keyParams.leftMargin = Ui.dp(this, 5);
                }
                key.setLayoutParams(keyParams);
                key.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        onJumpKey(label);
                    }
                });
                row.addView(key);
                if (r == 0 && c == 0) {
                    jumpFirstKey = key;
                }
            }
            layoutJumpKeys.addView(row, rowParams);
        }
    }

    private void onJumpKey(String label) {
        if (getString(R.string.jump_clear).equals(label)) {
            jumpDigits.setLength(0);
            resetJumpHint();
            updateJumpInput();
        } else if (getString(R.string.jump_delete).equals(label)) {
            backspaceJump();
        } else {
            appendJumpDigit(label);
        }
    }

    private void appendJumpDigit(String digit) {
        if (!jumpShowing) {
            return;
        }
        int maxDigits = String.valueOf(Math.max(1, sortedEpisodes.size())).length();
        if (jumpDigits.length() >= maxDigits) {
            return;
        }
        if (jumpDigits.length() == 0 && "0".equals(digit)) {
            return;
        }
        jumpDigits.append(digit);
        resetJumpHint();
        updateJumpInput();
    }

    private void backspaceJump() {
        if (jumpDigits.length() > 0) {
            jumpDigits.setLength(jumpDigits.length() - 1);
        }
        resetJumpHint();
        updateJumpInput();
    }

    private void updateJumpInput() {
        tvJumpInput.setText(jumpDigits.length() == 0
                ? getString(R.string.jump_input_empty) : jumpDigits.toString());
    }

    private void resetJumpHint() {
        int total = sortedEpisodes.size();
        tvJumpHint.setText(getString(R.string.jump_hint_fmt, total, total));
    }

    private void showJumpDialog() {
        if (detail == null || sortedEpisodes.isEmpty() || jumpShowing) {
            return;
        }
        jumpShowing = true;
        jumpDigits.setLength(0);
        resetJumpHint();
        updateJumpInput();
        detailContent.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        jumpOverlay.setVisibility(View.VISIBLE);
        jumpFirstKey.post(new Runnable() {
            @Override
            public void run() {
                if (jumpShowing && !isFinishing()) {
                    requestFocusCompat(jumpFirstKey);
                }
            }
        });
    }

    private void hideJumpDialog(boolean restoreFocus) {
        if (!jumpShowing) {
            return;
        }
        jumpShowing = false;
        jumpOverlay.setVisibility(View.GONE);
        detailContent.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        if (restoreFocus) {
            btnJump.post(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing()) {
                        requestFocusCompat(btnJump);
                    }
                }
            });
        }
    }

    private void confirmJump() {
        if (!jumpShowing) {
            return;
        }
        int total = sortedEpisodes.size();
        if (jumpDigits.length() == 0) {
            tvJumpHint.setText(R.string.jump_enter_number);
            return;
        }
        int number;
        try {
            number = Integer.parseInt(jumpDigits.toString());
        } catch (NumberFormatException e) {
            tvJumpHint.setText(R.string.jump_enter_number);
            return;
        }
        if (number < 1 || number > total) {
            tvJumpHint.setText(getString(R.string.jump_out_of_range_fmt, total));
            return;
        }
        int position = findPositionForEpisodeNumber(number);
        if (position < 0) {
            tvJumpHint.setText(getString(R.string.jump_out_of_range_fmt, total));
            return;
        }
        hideJumpDialog(false);
        ensurePageSize();
        renderPage(position / pageSize + 1, position % pageSize, null);
    }

    /** 在当前排序结果中查找指定集数位置；同序号优先正常集，其次特别篇。 */
    private int findPositionForEpisodeNumber(int episodeNumber) {
        int specialFallback = -1;
        for (int i = 0; i < sortedEpisodes.size(); i++) {
            Episode episode = sortedEpisodes.get(i);
            if (episode.index == episodeNumber) {
                if (!episode.isSpecial()) {
                    return i;
                }
                if (specialFallback < 0) {
                    specialFallback = i;
                }
            }
        }
        return specialFallback;
    }

    @Override
    public void onBackPressed() {
        if (jumpShowing) {
            hideJumpDialog(true);
            return;
        }
        super.onBackPressed();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (jumpShowing && event.getAction() == KeyEvent.ACTION_DOWN) {
            int digit = digitForKeyCode(event.getKeyCode());
            if (digit >= 0) {
                appendJumpDigit(String.valueOf(digit));
                return true;
            }
            if (event.getKeyCode() == KeyEvent.KEYCODE_DEL) {
                backspaceJump();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private static int digitForKeyCode(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            return keyCode - KeyEvent.KEYCODE_0;
        }
        if (keyCode >= KeyEvent.KEYCODE_NUMPAD_0 && keyCode <= KeyEvent.KEYCODE_NUMPAD_9) {
            return keyCode - KeyEvent.KEYCODE_NUMPAD_0;
        }
        return -1;
    }

    // ---------------------------------------------------------------- 详情加载与分页

    private void loadDetail() {
        final int seq = ++loadSeq;
        if (jumpShowing) {
            hideJumpDialog(false);
        }
        setEpisodeControlsEnabled(false);
        tvEpisodePage.setText("");
        stateView.showLoading(getString(R.string.loading_detail));
        api.detailAsync(vodId, new AsyncExecutor.Callback<VideoDetail>() {
            @Override
            public void onSuccess(VideoDetail result) {
                if (isFinishing() || seq != loadSeq) {
                    return;
                }
                detail = result;
                bindDetail(result);
            }

            @Override
            public void onError(ApiException error) {
                if (isFinishing() || seq != loadSeq) {
                    return;
                }
                detail = null;
                sortedEpisodes = Collections.emptyList();
                adapter.setItems(null);
                adapter.notifyDataSetChanged();
                setEpisodeControlsEnabled(false);
                stateView.showError(error.getMessage(), new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        loadDetail();
                    }
                });
            }
        });
    }

    private void bindDetail(VideoDetail data) {
        if (data.name != null && !data.name.isEmpty()) {
            tvTitle.setText(data.name);
        }
        tvMeta.setText(buildMeta(data));
        tvMeta.setVisibility(tvMeta.getText().length() == 0 ? View.GONE : View.VISIBLE);
        tvCredit.setText(buildCredit(data));
        tvCredit.setVisibility(tvCredit.getText().length() == 0 ? View.GONE : View.VISIBLE);
        tvBlurb.setText(data.blurb);
        tvBlurb.setVisibility(data.blurb == null || data.blurb.isEmpty() ? View.GONE : View.VISIBLE);
        imageLoader.load(data.pic, ivPoster);

        if (data.episodes.isEmpty()) {
            sortedEpisodes = Collections.emptyList();
            adapter.setItems(null);
            adapter.notifyDataSetChanged();
            setEpisodeControlsEnabled(false);
            tvEpisodePage.setText("");
            stateView.showEmpty(getString(R.string.err_episodes_empty));
            return;
        }
        stateView.hide();
        sortedEpisodes = EpisodeOrder.sorted(data.episodes, descending);
        setEpisodeControlsEnabled(true);
        ensurePageSize();
        int position = findInitialFocusPosition();
        renderPage(position / pageSize + 1, position % pageSize, null);
    }

    /** 初始焦点：优先上次观看的分集 id，其次旧版记录的集数序号，否则第 1 项。 */
    private int findInitialFocusPosition() {
        if (lastWatchedEpisodeId > 0L) {
            for (int i = 0; i < sortedEpisodes.size(); i++) {
                if (sortedEpisodes.get(i).id == lastWatchedEpisodeId) {
                    return i;
                }
            }
        }
        if (lastWatchedIndex > 0) {
            int fallback = -1;
            for (int i = 0; i < sortedEpisodes.size(); i++) {
                Episode episode = sortedEpisodes.get(i);
                if (episode.index == lastWatchedIndex) {
                    if (!episode.isSpecial()) {
                        return i;
                    }
                    if (fallback < 0) {
                        fallback = i;
                    }
                }
            }
            if (fallback >= 0) {
                return fallback;
            }
        }
        return 0;
    }

    /**
     * 按网格实际高度计算每页可完整展示的行数（固定 56dp 行高 + 10dp 间距），
     * 页大小 = 整行数 × 5 列，保证不会出现半截行被裁切或需要页内滚动。
     */
    private int ensurePageSize() {
        int height = gridEpisodes.getHeight();
        if (height > 0) {
            int spacing = Ui.dp(this, EPISODE_ROW_SPACING_DP);
            int rowHeight = Ui.dp(this, EPISODE_ROW_HEIGHT_DP);
            int rows = Math.max(1, (height + spacing) / (rowHeight + spacing));
            pageSize = rows * GRID_COLUMNS;
        }
        if (pageSize <= 0) {
            pageSize = GRID_COLUMNS * 2;
        }
        return pageSize;
    }

    /**
     * 渲染指定页。preferredFocus 非空时优先保持该按钮焦点（连续翻页），
     * 否则聚焦页内 focusPosInPage 对应的分集卡片。
     */
    private void renderPage(final int requestedPage, int focusPosInPage, final View preferredFocus) {
        ensurePageSize();
        int total = sortedEpisodes.size();
        totalPages = Math.max(1, (total + pageSize - 1) / pageSize);
        currentPage = Math.max(1, Math.min(requestedPage, totalPages));
        int start = (currentPage - 1) * pageSize;
        int end = Math.min(start + pageSize, total);
        List<Episode> slice = new ArrayList<>(sortedEpisodes.subList(start, end));
        adapter.setItems(slice);
        adapter.notifyDataSetChanged();

        tvEpisodePage.setText(getString(R.string.episode_page_fmt, currentPage, totalPages, total));
        btnEpPrev.setEnabled(currentPage > 1);
        btnEpNext.setEnabled(currentPage < totalPages);

        final int safeFocus = slice.isEmpty()
                ? 0 : Math.max(0, Math.min(focusPosInPage, slice.size() - 1));
        if (preferredFocus != null) {
            preferredFocus.post(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing()) {
                        return;
                    }
                    if (!preferredFocus.isEnabled() || !requestFocusCompat(preferredFocus)) {
                        focusItem(safeFocus);
                    }
                }
            });
        } else {
            focusItem(safeFocus);
        }
    }

    private void setEpisodeControlsEnabled(boolean enabled) {
        btnSortAsc.setEnabled(enabled);
        btnSortDesc.setEnabled(enabled);
        btnJump.setEnabled(enabled);
        btnEpPrev.setEnabled(false);
        btnEpNext.setEnabled(false);
    }

    private void toggleSort(boolean desc) {
        if (detail == null || detail.episodes.isEmpty()) {
            return;
        }
        if (descending != desc) {
            descending = desc;
            sortedEpisodes = EpisodeOrder.sorted(detail.episodes, descending);
            updateSortButtons();
        }
        // 切换排序或再次点击当前排序：回到新顺序顶部（倒序时即最新一集）
        ensurePageSize();
        renderPage(1, 0, null);
    }

    private void updateSortButtons() {
        btnSortAsc.setSelected(!descending);
        btnSortDesc.setSelected(descending);
    }

    private static boolean requestFocusCompat(View view) {
        return view != null && (view.requestFocus() || view.requestFocusFromTouch());
    }

    private void focusItem(final int position) {
        final int pos = Math.max(0, position);
        gridEpisodes.post(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || adapter.getCount() == 0) {
                    return;
                }
                int safe = Math.min(pos, adapter.getCount() - 1);
                gridEpisodes.setSelection(safe);
                tryFocusGridChild(safe, 12);
            }
        });
    }

    /** 子项可能尚未完成布局，短间隔重试直到卡片挂载后再聚焦。 */
    private void tryFocusGridChild(final int pos, final int attempts) {
        if (isFinishing()) {
            return;
        }
        View child = findGridChild(pos);
        if (requestFocusCompat(child)) {
            return;
        }
        if (attempts <= 0) {
            return;
        }
        gridEpisodes.postDelayed(new Runnable() {
            @Override
            public void run() {
                tryFocusGridChild(pos, attempts - 1);
            }
        }, 40L);
    }

    private View findGridChild(int pos) {
        int first = gridEpisodes.getFirstVisiblePosition();
        int index = pos - first;
        if (index >= 0 && index < gridEpisodes.getChildCount()) {
            View child = gridEpisodes.getChildAt(index);
            if (child != null && gridEpisodes.getPositionForView(child) == pos) {
                return child;
            }
        }
        return null;
    }

    private void openPlayer(Episode episode) {
        lastWatchedIndex = episode.index;
        lastWatchedEpisodeId = episode.id;
        prefs().edit()
                .putInt(KEY_LAST_EPISODE_PREFIX + vodId, episode.index)
                .putLong(KEY_LAST_EPISODE_ID_PREFIX + vodId, episode.id)
                .apply();
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_VOD_ID, vodId);
        intent.putExtra(PlayerActivity.EXTRA_EPISODE_INDEX, episode.index);
        intent.putExtra(PlayerActivity.EXTRA_EPISODE_ID, episode.id);
        startActivity(intent);
    }

    private String buildMeta(VideoDetail data) {
        StringBuilder sb = new StringBuilder();
        appendPart(sb, data.year);
        appendPart(sb, data.area);
        appendPart(sb, data.tag);
        if (!data.doubanScore.isEmpty()) {
            appendPart(sb, getString(R.string.format_douban, data.doubanScore));
        }
        return sb.toString();
    }

    private String buildCredit(VideoDetail data) {
        StringBuilder sb = new StringBuilder();
        if (!data.director.isEmpty()) {
            sb.append(getString(R.string.format_director, data.director));
        }
        if (!data.actor.isEmpty()) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(getString(R.string.format_actor, data.actor));
        }
        return sb.toString();
    }

    private static void appendPart(StringBuilder sb, String part) {
        if (part == null || part.isEmpty()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(" · ");
        }
        sb.append(part);
    }

    @Override
    protected void onResume() {
        super.onResume();
        lastWatchedIndex = prefs().getInt(KEY_LAST_EPISODE_PREFIX + vodId, lastWatchedIndex);
        lastWatchedEpisodeId = prefs().getLong(KEY_LAST_EPISODE_ID_PREFIX + vodId, lastWatchedEpisodeId);
    }
}
