package top.kloping.teonlineplay.tv.model;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import top.kloping.teonlineplay.tv.util.JsonUtil;

/** 分集播放信息（上游 /api/video/collection 的 result）。 */
public final class CollectionResult {

    /** 外部源，优先级最高 */
    public final String outVodUrl;
    /** 默认源 */
    public final String vodUrl;
    public final String title;
    public final String headerJson;
    public final String ck;
    public final String vodToken;
    public final long curTime;
    public final int isP2p;
    /** 解析后的 m3u8_json 备用源列表 */
    public final List<M3u8Entry> m3u8Entries;

    private CollectionResult(JSONObject result) {
        this.outVodUrl = JsonUtil.text(result, "out_vod_url");
        this.vodUrl = JsonUtil.text(result, "vod_url");
        this.title = JsonUtil.text(result, "title");
        this.headerJson = JsonUtil.text(result, "header_json");
        this.ck = JsonUtil.text(result, "ck");
        this.vodToken = JsonUtil.text(result, "vod_token");
        this.curTime = JsonUtil.optLong(result, "cur_time", 0L);
        this.isP2p = JsonUtil.optInt(result, "is_p2p", 0);

        List<M3u8Entry> entries = new ArrayList<>();
        JSONArray array = JsonUtil.optArray(result, "m3u8_json");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null) {
                    entries.add(M3u8Entry.fromJson(item));
                }
            }
        }
        this.m3u8Entries = Collections.unmodifiableList(entries);
    }

    public static CollectionResult fromJson(JSONObject result) {
        return new CollectionResult(result);
    }
}
