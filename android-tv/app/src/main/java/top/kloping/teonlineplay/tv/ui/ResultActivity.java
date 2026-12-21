package top.kloping.teonlineplay.tv.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.GridView;
import android.widget.TextView;

import java.util.List;

import top.kloping.teonlineplay.tv.R;
import top.kloping.teonlineplay.tv.cache.SearchBuffer;
import top.kloping.teonlineplay.tv.cache.SearchCache;
import top.kloping.teonlineplay.tv.model.SearchItem;
import top.kloping.teonlineplay.tv.model.SearchResult;
import top.kloping.teonlineplay.tv.net.ApiClient;
import top.kloping.teonlineplay.tv.net.ApiException;
import top.kloping.teonlineplay.tv.net.AsyncExecutor;

/**
 * 搜索结果页：5 列 × 2 行海报网格，每页最多展示 10 条，上一页/下一页翻页。
 * <p>上游单次返回的条目先存入内存缓冲 {@link SearchBuffer} 并按 10 条一页切分：
 * 目标页已在缓冲内时直接切页、不发请求；只有目标页超出已缓存数量时才继续请求上游下一页。
 * 上游可持续返回后续页，因此“下一页”始终可用（不因数量判断禁用）。
 * 返回本页或从详情返回时保留关键词、页码与焦点位置。
 */
public class ResultActivity extends BaseActivity {

    public static final String EXTRA_KEYWORD = "keyword";
    public static final String EXTRA_PAGE = "page";

    private static final String STATE_PAGE = "state_page";
    private static final String STATE_SCROLL = "state_scroll";
    /** 上游单页结果的内存缓存（关键词+上游页码，TTL 12h，LRU 32 条） */
    private static final SearchCache SEARCH_CACHE = new SearchCache();
    /** 当前关键词已拉取结果的顺序缓冲（供界面按 10 条一页切分） */
    private static final SearchBuffer BUFFER = new SearchBuffer();
    /** 兜底最少允许的连续上游请求次数（正常翻页只需要 1 次；深页恢复时按页码放宽） */
    private static final int MIN_FETCHES_PER_LOAD = 6;

    private static String lastKeyword = "";
    private static int lastPage = 1;
    private static int lastScrollPosition = 0;

    private ApiClient api;
    private String keyword = "";
    private int page = 1;
    private int loadSeq;
    private int fetchCount;
    private int maxFetchesForLoad;
    private int pendingRestorePosition = -1;
    private int pendingRestorePage = -1;

    private TextView tvTitle;
    private TextView tvCount;
    private TextView tvPage;
    private GridView grid;
    private StateView stateView;
    private Button btnPrev;
    private Button btnNext;
    private PosterAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_result);

        keyword = getIntent().getStringExtra(EXTRA_KEYWORD);
        if (keyword == null) {
            keyword = lastKeyword;
        }
        page = getIntent().getIntExtra(EXTRA_PAGE, 1);
        if (savedInstanceState != null) {
            page = savedInstanceState.getInt(STATE_PAGE, page);
            pendingRestorePosition = savedInstanceState.getInt(STATE_SCROLL, -1);
            pendingRestorePage = page;
        } else if (keyword.equals(lastKeyword) && page == lastPage && lastScrollPosition > 0) {
            pendingRestorePosition = lastScrollPosition;
            pendingRestorePage = page;
        }

        api = ApiClient.get(this);
        tvTitle = (TextView) findViewById(R.id.tv_result_title);
        tvCount = (TextView) findViewById(R.id.tv_result_count);
        tvPage = (TextView) findViewById(R.id.tv_page);
        grid = (GridView) findViewById(R.id.grid_results);
        stateView = (StateView) findViewById(R.id.state_view);
        btnPrev = (Button) findViewById(R.id.btn_prev);
        btnNext = (Button) findViewById(R.id.btn_next);

        tvTitle.setText(getString(R.string.result_title_fmt, keyword));
        adapter = new PosterAdapter(this, new PosterAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(SearchItem item) {
                openDetail(item);
            }
        });
        grid.setAdapter(adapter);
        // 卡片高度随网格实际高度自适应，保证 5 列 × 2 行正好铺满一屏
        grid.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if ((right - left) != (oldRight - oldLeft) || (bottom - top) != (oldBottom - oldTop)) {
                    fitCardHeight();
                }
            }
        });
        btnPrev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (page > 1) {
                    loadPage(page - 1);
                }
            }
        });
        btnNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadPage(page + 1);
            }
        });

        loadPage(page);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_PAGE, page);
        outState.putInt(STATE_SCROLL, grid.getFirstVisiblePosition());
    }

    /**
     * 根据网格高度反推海报高度：两行等分网格高度，再扣除卡片内文字与内边距的固定占用。
     * 不同分辨率/密度的盒子都能保证 2 行完整显示，不出现半截卡片或滚动。
     */
    private void fitCardHeight() {
        int gridHeight = grid.getHeight();
        if (gridHeight <= 0) {
            return;
        }
        int rowHeight = (gridHeight - Ui.dp(this, 10)) / 2;
        int posterHeight = rowHeight - Ui.dp(this, 54);
        posterHeight = Math.max(Ui.dp(this, 40), posterHeight);
        if (adapter.setPosterHeight(posterHeight)) {
            adapter.notifyDataSetChanged();
        }
    }

    /**
     * 切换到指定界面页（从 1 开始）。
     * <p>缓冲已满足时立即渲染；不足时显示加载态并按上游页码顺序补拉，直到凑满当前页或确认没有更多。
     */
    private void loadPage(final int targetPage) {
        page = Math.max(1, targetPage);
        final int seq = ++loadSeq;
        BUFFER.prepare(keyword);
        tvPage.setText(getString(R.string.page_fmt, page));
        btnPrev.setEnabled(false);
        btnNext.setEnabled(false);

        if (BUFFER.hasCompletePage(page)) {
            applyPage(BUFFER.slice(page));
            return;
        }
        grid.setVisibility(View.GONE);
        stateView.showLoading(getString(page > 1 ? R.string.loading_more : R.string.loading_search));
        fetchCount = 0;
        // 深页恢复（进程重建后缓冲为空）需要按顺序补拉多页，这里随页码放宽上限
        maxFetchesForLoad = Math.max(MIN_FETCHES_PER_LOAD, page + 1);
        fetchForCurrentPage(seq);
    }

    /** 当前页缓冲不足时，按上游页码依次请求；命中页缓存时直接同步推进。 */
    private void fetchForCurrentPage(final int seq) {
        if (isFinishing() || seq != loadSeq) {
            return;
        }
        if (fetchCount >= maxFetchesForLoad) {
            if (BUFFER.size() == 0) {
                applyEmptyPage();
            } else {
                showError(getString(R.string.err_load_more_failed));
            }
            return;
        }
        fetchCount++;
        final int serverPage = BUFFER.nextServerPage();
        final String cacheKey = SearchCache.key(keyword, serverPage);
        SearchResult cached = SEARCH_CACHE.get(cacheKey);
        if (cached != null) {
            onServerResult(cached, cacheKey, seq);
            return;
        }
        api.searchAsync(keyword, serverPage, new AsyncExecutor.Callback<SearchResult>() {
            @Override
            public void onSuccess(SearchResult result) {
                if (isFinishing() || seq != loadSeq) {
                    return;
                }
                if (!result.items.isEmpty()) {
                    SEARCH_CACHE.put(cacheKey, result);
                }
                onServerResult(result, cacheKey, seq);
            }

            @Override
            public void onError(ApiException error) {
                if (isFinishing() || seq != loadSeq) {
                    return;
                }
                showError(error.getMessage());
            }
        });
    }

    /**
     * 合并一页上游结果：去重追加，已凑满当前界面页则渲染，否则继续拉下一页上游结果。
     * 上游未返回任何新条目时：首屏零数据视为无结果，其余情况提示重试（不永久禁用下一页）。
     */
    private void onServerResult(SearchResult result, String cacheKey, int seq) {
        if (isFinishing() || seq != loadSeq) {
            return;
        }
        int added = BUFFER.append(result.items);
        if (added == 0 && BUFFER.size() == 0) {
            applyEmptyPage();
            return;
        }
        if (added > 0) {
            BUFFER.advanceServerPage();
        }
        if (BUFFER.hasCompletePage(page)) {
            applyPage(BUFFER.slice(page));
            return;
        }
        if (added == 0) {
            // 上游本页无新增（空页或全部重复）：本轮停止，避免原地空转；下一页按钮保持可用，稍后可重试
            showError(getString(R.string.err_load_more_failed));
            return;
        }
        fetchForCurrentPage(seq);
    }

    private void applyPage(List<SearchItem> slice) {
        grid.setVisibility(View.VISIBLE);
        stateView.hide();
        adapter.setItems(slice);
        adapter.notifyDataSetChanged();
        tvCount.setText(getString(R.string.result_count_fmt, BUFFER.size()));
        btnPrev.setEnabled(page > 1);
        // 上游可持续返回后续页：下一页始终可用，缓冲不足时点击会自动请求上游下一页
        btnNext.setEnabled(true);

        int target = 0;
        if (pendingRestorePage == page && pendingRestorePosition >= 0) {
            target = Math.min(pendingRestorePosition, slice.size() - 1);
        }
        pendingRestorePosition = -1;
        pendingRestorePage = -1;
        fitCardHeight();
        focusItem(target);

        lastKeyword = keyword;
        lastPage = page;
        lastScrollPosition = target;
    }

    private void applyEmptyPage() {
        adapter.setItems(null);
        grid.setVisibility(View.GONE);
        tvCount.setText(getString(R.string.result_count_fmt, 0));
        stateView.showEmpty(getString(R.string.result_empty));
        btnPrev.setEnabled(page > 1);
        btnNext.setEnabled(false);
        lastKeyword = keyword;
        lastPage = 1;
        lastScrollPosition = 0;
        focusPager();
    }

    private void showError(String message) {
        adapter.setItems(null);
        grid.setVisibility(View.GONE);
        stateView.showError(message, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadPage(page);
            }
        });
        btnPrev.setEnabled(page > 1);
        btnNext.setEnabled(true);
    }

    private void focusPager() {
        if (btnPrev.isEnabled()) {
            btnPrev.requestFocus();
        } else if (btnNext.isEnabled()) {
            btnNext.requestFocus();
        }
    }

    private void focusItem(final int position) {
        final int pos = Math.max(0, position);
        grid.post(new Runnable() {
            @Override
            public void run() {
                grid.setSelection(pos);
                grid.post(new Runnable() {
                    @Override
                    public void run() {
                        int first = grid.getFirstVisiblePosition();
                        View child = grid.getChildAt(pos - first);
                        if (child != null) {
                            child.requestFocus();
                        } else if (grid.getChildCount() > 0) {
                            grid.getChildAt(0).requestFocus();
                        }
                    }
                });
            }
        });
    }

    private void openDetail(SearchItem item) {
        lastKeyword = keyword;
        lastPage = page;
        lastScrollPosition = grid.getFirstVisiblePosition();
        Intent intent = new Intent(this, DetailActivity.class);
        intent.putExtra(DetailActivity.EXTRA_VOD_ID, item.id);
        intent.putExtra(DetailActivity.EXTRA_TITLE, item.name);
        startActivity(intent);
    }
}
