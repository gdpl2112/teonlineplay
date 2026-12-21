package top.kloping.teonlineplay.tv.cache;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import top.kloping.teonlineplay.tv.model.SearchResult;

/**
 * 搜索结果内存缓存：LRU（最多 32 条）+ TTL（默认 12 小时），线程安全。
 * <p>缓存键为「关键词去空白转小写 + # + 页码」，与现有后端的命中规则保持一致。
 */
public final class SearchCache {

    public static final long DEFAULT_TTL_MS = 12L * 60 * 60 * 1000;
    public static final int DEFAULT_MAX_ENTRIES = 32;

    private final long ttlMs;
    private final int maxEntries;
    private final LinkedHashMap<String, CacheEntry> map;

    public SearchCache() {
        this(DEFAULT_TTL_MS, DEFAULT_MAX_ENTRIES);
    }

    public SearchCache(long ttlMs, int maxEntries) {
        if (ttlMs <= 0 || maxEntries <= 0) {
            throw new IllegalArgumentException("ttlMs and maxEntries must be positive");
        }
        this.ttlMs = ttlMs;
        this.maxEntries = maxEntries;
        this.map = new LinkedHashMap<String, CacheEntry>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, CacheEntry> eldest) {
                return size() > SearchCache.this.maxEntries;
            }
        };
    }

    /** 生成缓存键：关键词去空白、忽略大小写，再加页码。 */
    public static String key(String keyword, int page) {
        String word = keyword == null ? "" : keyword.trim();
        return word.toLowerCase(Locale.ROOT) + '#' + page;
    }

    /** 命中且未过期时返回缓存结果，否则返回 null（过期项同时移除）。 */
    public synchronized SearchResult get(String key) {
        CacheEntry entry = map.get(key);
        if (entry == null) {
            return null;
        }
        if (System.currentTimeMillis() > entry.expireAt) {
            map.remove(key);
            return null;
        }
        return entry.value;
    }

    public synchronized void put(String key, SearchResult value) {
        if (value == null) {
            return;
        }
        map.put(key, new CacheEntry(value, System.currentTimeMillis() + ttlMs));
    }

    public synchronized void clear() {
        map.clear();
    }

    public synchronized int size() {
        return map.size();
    }

    private static final class CacheEntry {
        final SearchResult value;
        final long expireAt;

        CacheEntry(SearchResult value, long expireAt) {
            this.value = value;
            this.expireAt = expireAt;
        }
    }
}
