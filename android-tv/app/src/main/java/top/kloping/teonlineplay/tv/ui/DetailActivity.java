package top.kloping.teonlineplay.tv.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;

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
 * 影片详情与选集页：展示影片信息与分集网格，支持正序/倒序切换；
 * 默认焦点落在上次观看的分集（无记录则第 1 集），选中分集后进入播放页。
 */
public class DetailActivity extends BaseActivity {

    public static final String EXTRA_VOD_ID = "vod_id";
    public static final String EXTRA_TITLE = "title";

    private static final String KEY_LAST_EPISODE_PREFIX = "last_episode_";

    private long vodId;
    private String fallbackTitle;
    private int loadSeq;
    private boolean descending;
    private int lastWatchedIndex;

    private ApiClient api;
    private ImageLoader imageLoader;
    private VideoDetail detail;
    private EpisodeAdapter adapter;

    private ImageView ivPoster;
    private TextView tvTitle;
    private TextView tvMeta;
    private TextView tvCredit;
    private TextView tvBlurb;
    private Button btnSortAsc;
    private Button btnSortDesc;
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

        ivPoster = (ImageView) findViewById(R.id.iv_poster);
        tvTitle = (TextView) findViewById(R.id.tv_title);
        tvMeta = (TextView) findViewById(R.id.tv_meta);
        tvCredit = (TextView) findViewById(R.id.tv_credit);
        tvBlurb = (TextView) findViewById(R.id.tv_blurb);
        btnSortAsc = (Button) findViewById(R.id.btn_sort_asc);
        btnSortDesc = (Button) findViewById(R.id.btn_sort_desc);
        gridEpisodes = (GridView) findViewById(R.id.grid_episodes);
        stateView = (StateView) findViewById(R.id.state_view);

        if (fallbackTitle != null && !fallbackTitle.isEmpty()) {
            tvTitle.setText(fallbackTitle);
        }
        lastWatchedIndex = prefs().getInt(KEY_LAST_EPISODE_PREFIX + vodId, 0);

        adapter = new EpisodeAdapter(this, new EpisodeAdapter.OnEpisodeClickListener() {
            @Override
            public void onEpisodeClick(Episode episode) {
                openPlayer(episode);
            }
        });
        gridEpisodes.setAdapter(adapter);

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

    private void loadDetail() {
        final int seq = ++loadSeq;
        btnSortAsc.setEnabled(false);
        btnSortDesc.setEnabled(false);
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
            adapter.setItems(null);
            adapter.notifyDataSetChanged();
            btnSortAsc.setEnabled(false);
            btnSortDesc.setEnabled(false);
            stateView.showEmpty(getString(R.string.err_episodes_empty));
            return;
        }
        btnSortAsc.setEnabled(true);
        btnSortDesc.setEnabled(true);
        stateView.hide();
        refreshEpisodesAndFocus(false);
    }

    private void toggleSort(boolean desc) {
        if (detail == null || detail.episodes.isEmpty()) {
            return;
        }
        if (descending == desc) {
            // 再次点击当前排序：直接回到列表顶部（倒序时为最新一集）
            focusItem(0);
            return;
        }
        descending = desc;
        updateSortButtons();
        // 切换排序后聚焦新顺序的首项：正序→第 1 集；倒序→最新一集
        refreshEpisodesAndFocus(true);
    }

    private void updateSortButtons() {
        btnSortAsc.setSelected(!descending);
        btnSortDesc.setSelected(descending);
    }

    /**
     * @param focusTop true 表示固定聚焦新列表首项（切换排序时）；
     *                 false 表示初始进入时优先聚焦上次观看的分集，否则第 1 项
     */
    private void refreshEpisodesAndFocus(boolean focusTop) {
        List<Episode> sorted = EpisodeOrder.sorted(detail.episodes, descending);
        adapter.setItems(sorted);
        adapter.notifyDataSetChanged();
        int focusPos = 0;
        if (!focusTop) {
            for (int i = 0; i < sorted.size(); i++) {
                if (sorted.get(i).index == lastWatchedIndex) {
                    focusPos = i;
                    break;
                }
            }
        }
        focusItem(focusPos);
    }

    private void focusItem(final int position) {
        final int pos = Math.max(0, position);
        gridEpisodes.post(new Runnable() {
            @Override
            public void run() {
                gridEpisodes.setSelection(pos);
                gridEpisodes.post(new Runnable() {
                    @Override
                    public void run() {
                        int first = gridEpisodes.getFirstVisiblePosition();
                        View child = gridEpisodes.getChildAt(pos - first);
                        if (child != null) {
                            child.requestFocus();
                        } else if (gridEpisodes.getChildCount() > 0) {
                            gridEpisodes.getChildAt(0).requestFocus();
                        }
                    }
                });
            }
        });
    }

    private void openPlayer(Episode episode) {
        lastWatchedIndex = episode.index;
        prefs().edit().putInt(KEY_LAST_EPISODE_PREFIX + vodId, episode.index).apply();
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_VOD_ID, vodId);
        intent.putExtra(PlayerActivity.EXTRA_EPISODE_INDEX, episode.index);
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
    }
}
