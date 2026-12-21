package top.kloping.teonlineplay.tv.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 一页搜索结果。上游只返回当前页条目，total 为当前页条数（沿用后端语义）。 */
public final class SearchResult {

    public final List<SearchItem> items;
    public final int total;

    public SearchResult(List<SearchItem> items) {
        this.items = Collections.unmodifiableList(new ArrayList<>(items));
        this.total = this.items.size();
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }
}
