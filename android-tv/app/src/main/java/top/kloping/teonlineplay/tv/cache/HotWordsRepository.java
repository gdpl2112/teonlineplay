package top.kloping.teonlineplay.tv.cache;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import top.kloping.teonlineplay.tv.R;
import top.kloping.teonlineplay.tv.net.TlsSupport;

/**
 * 首页「推荐搜索」词库：
 * <ol>
 *   <li>固定前两个：{@code 斗罗大陆}、{@code 最强大脑}（resources arrays.xml）；</li>
 *   <li>随后追加 uapis.cn 电影榜单 {@code channel=cinema} 前 5 与 {@code channel=web} 前 5（去重、去空白）。</li>
 * </ol>
 * 榜单实时变化：成功结果仅保存在进程内存并缓存 30 分钟；失败/无网络时保留固定词与旧列表，
 * 不写入 SharedPreferences。HTTPS 使用 {@link TlsSupport}（TLS 1.2 + 内置 ISRG 根证书，兼容 Android 4.4）。
 */
public final class HotWordsRepository {

    private static final String TAG = "TV-HOT";
    private static final String RANK_URL = "https://uapis.cn/api/v1/misc/movie-rating-rank?channel=";
    private static final String CHANNEL_CINEMA = "cinema";
    private static final String CHANNEL_WEB = "web";
    private static final int TOP_N = 5;
    private static final long CACHE_TTL_MS = 30L * 60L * 1000L;
    private static final long FAILURE_BACKOFF_MS = 60L * 1000L;
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Safari/537.36 Edg/159.0.0.0";

    public interface Listener {
        void onHotWords(List<String> words);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "tv-hot-words");
            t.setDaemon(true);
            return t;
        }
    });

    private static volatile OkHttpClient httpClient;
    private static volatile List<String> cached;
    private static volatile long cachedAt;
    private static volatile boolean fetching;
    private static volatile long lastFailureAt;

    private HotWordsRepository() {
    }

    /** 固定推荐词（resources arrays.xml）。 */
    public static List<String> baseWords(Context context) {
        List<String> result = new ArrayList<>();
        String[] words = context.getResources().getStringArray(R.array.hot_words);
        for (String word : words) {
            addWord(result, word);
        }
        return result;
    }

    /** 未过期的合并列表（固定词 + 榜单）副本；无缓存或已过期返回 null。 */
    public static List<String> getCached() {
        List<String> value = cached;
        if (value == null || System.currentTimeMillis() - cachedAt > CACHE_TTL_MS) {
            return null;
        }
        return new ArrayList<>(value);
    }

    /** 异步获取榜单并合并固定词；限流：并发/连续失败退避。成功后主线程回调。 */
    public static void refreshAsync(final Context context, final Listener listener) {
        if (fetching || System.currentTimeMillis() - lastFailureAt < FAILURE_BACKOFF_MS) {
            return;
        }
        fetching = true;
        final Context app = context.getApplicationContext();
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                List<String> merged = null;
                try {
                    merged = fetchMerged(app);
                } catch (Throwable t) {
                    if (Log.isLoggable(TAG, Log.DEBUG)) {
                        Log.d(TAG, "rank fetch error: " + t.getClass().getSimpleName());
                    }
                } finally {
                    fetching = false;
                }
                if (merged == null) {
                    lastFailureAt = System.currentTimeMillis();
                    if (Log.isLoggable(TAG, Log.DEBUG)) {
                        Log.d(TAG, "rank fetch failed; keep fixed words");
                    }
                    return;
                }
                cached = merged;
                cachedAt = System.currentTimeMillis();
                final List<String> result = merged;
                if (Log.isLoggable(TAG, Log.DEBUG)) {
                    Log.d(TAG, "hot words updated: total=" + result.size());
                }
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (listener != null) {
                            listener.onHotWords(new ArrayList<>(result));
                        }
                    }
                });
            }
        });
    }

    private static List<String> fetchMerged(Context context) {
        OkHttpClient client = client(context);
        List<String> names = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        String[] base = context.getResources().getStringArray(R.array.hot_words);
        for (String word : base) {
            addWord(names, word);
            seen.add(trim(word));
        }
        boolean anyRank = false;
        String[] channels = {CHANNEL_CINEMA, CHANNEL_WEB};
        for (String channel : channels) {
            List<String> top = fetchTopNames(client, channel);
            if (!top.isEmpty()) {
                anyRank = true;
            }
            for (String name : top) {
                String clean = trim(name);
                if (!clean.isEmpty() && seen.add(clean)) {
                    names.add(clean);
                }
            }
        }
        return anyRank ? names : null;
    }

    /** 请求单个频道的榜单，取 groups 内列表的前 5 个非空 name（trim），失败返回空列表。 */
    private static List<String> fetchTopNames(OkHttpClient client, String channel) {
        List<String> names = new ArrayList<>();
        Response response = null;
        try {
            Request request = new Request.Builder()
                    .url(RANK_URL + channel)
                    .header("Accept", "application/json, text/plain, */*")
                    .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    .header("User-Agent", UA)
                    .get()
                    .build();
            response = client.newCall(request).execute();
            int status = response.code();
            if (status != 200 || response.body() == null) {
                if (Log.isLoggable(TAG, Log.DEBUG)) {
                    Log.d(TAG, "rank " + channel + " -> HTTP " + status);
                }
                return names;
            }
            String text = response.body().string();
            JSONObject root = new JSONObject(text);
            JSONArray groups = root.optJSONArray("groups");
            if (groups == null) {
                return names;
            }
            for (int g = 0; g < groups.length() && names.size() < TOP_N; g++) {
                JSONObject group = groups.optJSONObject(g);
                if (group == null) {
                    continue;
                }
                JSONArray list = group.optJSONArray("list");
                if (list == null) {
                    continue;
                }
                for (int i = 0; i < list.length() && names.size() < TOP_N; i++) {
                    JSONObject item = list.optJSONObject(i);
                    if (item == null) {
                        continue;
                    }
                    String name = trim(item.optString("name", ""));
                    if (!name.isEmpty()) {
                        names.add(name);
                    }
                }
            }
        } catch (Exception e) {
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                Log.d(TAG, "rank " + channel + " failed: " + e.getClass().getSimpleName());
            }
        } finally {
            if (response != null) {
                response.close();
            }
        }
        return names;
    }

    private static OkHttpClient client(Context context) {
        OkHttpClient value = httpClient;
        if (value == null) {
            synchronized (HotWordsRepository.class) {
                value = httpClient;
                if (value == null) {
                    value = TlsSupport.createClient(context);
                    httpClient = value;
                }
            }
        }
        return value;
    }

    private static void addWord(List<String> target, String word) {
        String clean = trim(word);
        if (!clean.isEmpty() && !target.contains(clean)) {
            target.add(clean);
        }
    }

    private static String trim(String value) {
        return value == null ? "" : value.replace('\u00a0', ' ').trim();
    }
}
