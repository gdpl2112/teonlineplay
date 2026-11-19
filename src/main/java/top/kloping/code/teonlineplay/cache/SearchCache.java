package top.kloping.code.teonlineplay.cache;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 搜索结果的内存缓存。
 * <p>缓存键为「关键词（忽略大小写）+ 页码」，同一条件在 TTL（默认 12 小时）内直接返回上次结果，
 * 不再回源，降低上游按访客会话限流带来的失败率。
 * <p>实现要点：
 * <ul>
 *   <li>访问序 {@link LinkedHashMap} 实现 LRU，条目数超过上限时淘汰最久未使用的记录，
 *       避免关键词发散导致内存无限增长；</li>
 *   <li>过期采用惰性删除（读取时判断），没有引入定时任务，进程重启后缓存自然清空；</li>
 *   <li>所有读写都在同一把锁内完成，保证 LRU 链表的并发安全，搜索接口本身是低频操作，
 *       锁竞争可以忽略。</li>
 * </ul>
 */
@Component
public class SearchCache {

    /** 一条缓存记录：上游响应 + 绝对过期时间。 */
    private record Entry(JsonNode value, Instant expireAt) {
    }

    private final Map<String, Entry> store;
    private final Duration ttl;

    public SearchCache(@Value("${cache.search.ttl:12h}") Duration ttl,
                       @Value("${cache.search.max-entries:256}") int maxEntries) {
        this.ttl = ttl;
        int capacity = Math.max(16, maxEntries);
        this.store = new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Entry> eldest) {
                return size() > capacity;
            }
        };
    }

    /** 命中且未过期才返回；过期条目顺手移除，让内存随访问自然回落。 */
    public synchronized JsonNode get(String key) {
        Entry entry = store.get(key);
        if (entry == null) {
            return null;
        }
        if (entry.expireAt().isBefore(Instant.now())) {
            store.remove(key);
            return null;
        }
        return entry.value();
    }

    /** 写入或刷新一条记录，TTL 从写入时刻重新计算。 */
    public synchronized void put(String key, JsonNode value) {
        store.put(key, new Entry(value, Instant.now().plus(ttl)));
    }

    /** 当前缓存条目数，便于排查与观察。 */
    public synchronized int size() {
        return store.size();
    }
}
