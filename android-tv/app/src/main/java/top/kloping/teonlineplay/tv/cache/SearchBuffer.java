package top.kloping.teonlineplay.tv.cache;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import top.kloping.teonlineplay.tv.model.SearchItem;

/**
 * 当前关键词的搜索结果内存缓冲。
 * <p>上游单次可能返回 20～40 条，而界面每页只展示 {@link #PAGE_SIZE} 条（5 列 × 2 行）。
 * 已拉取的条目按顺序保存在内存中供翻页直接切页，只有界面页超出已缓存数量时才继续请求上游下一页。
 * 上游可持续返回后续页，不做“没有更多”判断，下一页始终可继续加载。
 * 约定只在主线程访问（ApiClient 异步回调已切回主线程）。
 */
public final class SearchBuffer {

    /** 界面每页最多展示条数：5 列 × 2 行。 */
    public static final int PAGE_SIZE = 10;

    private String keyword = "";
    private final List<SearchItem> items = new ArrayList<>();
    private final Set<String> keys = new HashSet<>();
    private int nextServerPage = 1;

    /**
     * 切换到指定关键词；关键词变化时清空内存缓冲并重置上游页码。
     *
     * @return true 表示发生了重置（关键词与之前不同）
     */
    public boolean prepare(String keyword) {
        String kw = keyword == null ? "" : keyword;
        if (kw.equals(this.keyword)) {
            return false;
        }
        this.keyword = kw;
        items.clear();
        keys.clear();
        nextServerPage = 1;
        return true;
    }

    public String getKeyword() {
        return keyword;
    }

    public int size() {
        return items.size();
    }

    /** 下一次向上游请求的页码（从 1 开始）。 */
    public int nextServerPage() {
        return nextServerPage;
    }

    /** 该界面页是否已凑满 10 条，可从内存直接渲染；否则需要继续请求上游下一页。 */
    public boolean hasCompletePage(int uiPage) {
        return items.size() >= uiPage * PAGE_SIZE;
    }

    /** 取指定界面页（从 1 开始）的条目副本；越界返回空列表。 */
    public List<SearchItem> slice(int uiPage) {
        if (uiPage < 1) {
            return Collections.emptyList();
        }
        int start = (uiPage - 1) * PAGE_SIZE;
        if (start >= items.size()) {
            return Collections.emptyList();
        }
        int end = Math.min(start + PAGE_SIZE, items.size());
        return new ArrayList<>(items.subList(start, end));
    }

    /**
     * 追加一页上游结果并按 id 去重。
     *
     * @return 实际新增条数（全部重复时为 0）
     */
    public int append(List<SearchItem> list) {
        if (list == null || list.isEmpty()) {
            return 0;
        }
        int added = 0;
        for (SearchItem item : list) {
            if (item == null) {
                continue;
            }
            if (keys.add(itemKey(item))) {
                items.add(item);
                added++;
            }
        }
        return added;
    }

    public void advanceServerPage() {
        nextServerPage++;
    }

    private static String itemKey(SearchItem item) {
        if (item.id != 0) {
            return "id:" + item.id;
        }
        return "n:" + item.name + '|' + item.year + '|' + item.pic;
    }
}
