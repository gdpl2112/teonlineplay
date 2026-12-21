package top.kloping.teonlineplay.tv.model;

import org.json.JSONObject;

import top.kloping.teonlineplay.tv.util.JsonUtil;

/**
 * 分集项（详情响应 vod_collection[] 的元素）。
 * <p>vodToken 与 curTime（秒级）用于后续 /api/video/collection 请求，不可与请求头 token/毫秒 cur_time 混用。
 */
public final class Episode {

    public final long id;
    /** 集数序号（上游字段 collection） */
    public final int index;
    public final String title;
    public final String duration;
    public final String vodToken;
    /** 秒级时间戳，原样回传给分集接口 */
    public final long curTime;

    private Episode(JSONObject item) {
        this.id = JsonUtil.optLong(item, "id");
        this.index = JsonUtil.optInt(item, "collection", 1);
        this.title = JsonUtil.text(item, "title");
        this.duration = JsonUtil.text(item, "duration");
        this.vodToken = JsonUtil.text(item, "vod_token");
        this.curTime = JsonUtil.optLong(item, "cur_time", 0L);
    }

    public static Episode fromJson(JSONObject item) {
        return new Episode(item);
    }

    /** 界面展示名：优先标题，缺省为「第 N 集」 */
    public String displayName() {
        return title.isEmpty() ? ("第 " + index + " 集") : title;
    }
}
