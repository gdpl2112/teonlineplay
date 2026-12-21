package top.kloping.teonlineplay.tv.cache;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;

import top.kloping.teonlineplay.tv.session.SessionManager;

/**
 * 搜索历史：持久化在 {@code SharedPreferences("app")} 的 search_history 键中。
 * 最多保留 10 条、去重、最新在前，兼容无输入法场景下的遥控器快捷搜索。
 */
public final class SearchHistory {

    public static final int MAX_ITEMS = 10;
    private static final String KEY = "search_history";

    private final SharedPreferences prefs;

    public SearchHistory(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(SessionManager.PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** 返回历史列表副本（最新在前）。 */
    public synchronized List<String> list() {
        List<String> result = new ArrayList<>();
        String raw = prefs.getString(KEY, "");
        if (raw == null || raw.isEmpty()) {
            return result;
        }
        for (String word : raw.split("\n")) {
            String trimmed = word.trim();
            if (!trimmed.isEmpty() && !result.contains(trimmed)) {
                result.add(trimmed);
                if (result.size() >= MAX_ITEMS) {
                    break;
                }
            }
        }
        return result;
    }

    /** 添加关键词：去重、置顶、截断到 10 条并保存。 */
    public synchronized void add(String keyword) {
        String word = keyword == null ? "" : keyword.replace('\n', ' ').trim();
        if (word.isEmpty()) {
            return;
        }
        List<String> items = list();
        items.remove(word);
        items.add(0, word);
        if (items.size() > MAX_ITEMS) {
            items = new ArrayList<>(items.subList(0, MAX_ITEMS));
        }
        prefs.edit().putString(KEY, TextUtils.join("\n", items)).apply();
    }

    public synchronized void clear() {
        prefs.edit().remove(KEY).apply();
    }
}
