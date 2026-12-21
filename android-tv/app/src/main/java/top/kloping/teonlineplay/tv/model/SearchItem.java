package top.kloping.teonlineplay.tv.model;

import org.json.JSONObject;

import top.kloping.teonlineplay.tv.util.JsonUtil;

/** 搜索结果条目（上游 /api/search/result 的 result[] 元素）。 */
public final class SearchItem {

    public final long id;
    public final String name;
    public final String pic;
    public final String blurb;
    public final String actor;
    public final String director;
    public final String year;
    public final String area;
    public final String tag;
    public final String doubanScore;
    public final int serial;
    public final boolean isEnd;

    private SearchItem(JSONObject item) {
        this.id = JsonUtil.optLong(item, "id");
        this.name = JsonUtil.text(item, "vod_name");
        this.pic = JsonUtil.text(item, "vod_pic");
        this.blurb = JsonUtil.text(item, "vod_blurb");
        this.actor = JsonUtil.text(item, "vod_actor");
        this.director = JsonUtil.text(item, "vod_director");
        this.year = JsonUtil.text(item, "vod_year");
        this.area = JsonUtil.text(item, "vod_area");
        this.tag = JsonUtil.text(item, "vod_tag");
        this.doubanScore = JsonUtil.text(item, "vod_douban_score");
        this.serial = JsonUtil.optInt(item, "vod_serial", 0);
        this.isEnd = JsonUtil.optInt(item, "vod_isend", 0) == 1;
    }

    public static SearchItem fromJson(JSONObject item) {
        return new SearchItem(item);
    }
}
