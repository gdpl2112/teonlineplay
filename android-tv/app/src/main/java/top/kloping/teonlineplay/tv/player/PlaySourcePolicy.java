package top.kloping.teonlineplay.tv.player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import top.kloping.teonlineplay.tv.model.CollectionResult;
import top.kloping.teonlineplay.tv.model.M3u8Entry;
import top.kloping.teonlineplay.tv.model.PlaySource;

/**
 * 根据分集播放信息构建播放源列表：
 * <ol>
 *   <li>{@code out_vod_url} → 外部源</li>
 *   <li>{@code vod_url} → 默认源</li>
 *   <li>{@code m3u8_json} 各项 → {@code zname}，缺省 {@code name/title}，再缺省「备用源 N」</li>
 * </ol>
 * 忽略空地址，按 URL 去重，保持顺序。
 */
public final class PlaySourcePolicy {

    private PlaySourcePolicy() {
    }

    public static List<PlaySource> build(CollectionResult collection) {
        if (collection == null) {
            return Collections.emptyList();
        }
        List<PlaySource> result = new ArrayList<>();
        Set<String> seenUrls = new LinkedHashSet<>();

        add(result, seenUrls, "外部源", collection.outVodUrl, collection.headerJson);
        add(result, seenUrls, "默认源", collection.vodUrl, collection.headerJson);

        for (int i = 0; i < collection.m3u8Entries.size(); i++) {
            M3u8Entry entry = collection.m3u8Entries.get(i);
            String name = entry.name.isEmpty() ? ("备用源 " + (i + 1)) : entry.name;
            String headerJson = entry.headerJson.isEmpty() ? collection.headerJson : entry.headerJson;
            add(result, seenUrls, name, entry.url, headerJson);
        }
        return Collections.unmodifiableList(result);
    }

    private static void add(List<PlaySource> result, Set<String> seenUrls, String name,
                            String url, String headerJson) {
        if (url == null) {
            return;
        }
        String trimmed = url.trim();
        if (trimmed.isEmpty() || !seenUrls.add(trimmed)) {
            return;
        }
        result.add(new PlaySource(name, trimmed, headerJson));
    }
}
