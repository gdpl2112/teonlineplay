package top.kloping.teonlineplay.tv.model;

import org.json.JSONObject;

import top.kloping.teonlineplay.tv.util.JsonUtil;

/** m3u8_json 中的一条备用源（字段名见取证报告 BaseM3U8JsonEntry）。 */
public final class M3u8Entry {

    public final String name;
    public final String url;
    public final String headerJson;
    public final String type;
    public final int collection;
    public final boolean checked;

    private M3u8Entry(JSONObject item) {
        String zname = JsonUtil.text(item, "zname");
        String plainName = JsonUtil.text(item, "name");
        String title = JsonUtil.text(item, "title");
        this.name = !zname.isEmpty() ? zname : (!plainName.isEmpty() ? plainName : title);
        this.url = JsonUtil.text(item, "url");
        this.headerJson = JsonUtil.text(item, "header_json");
        this.type = JsonUtil.text(item, "type");
        this.collection = JsonUtil.optInt(item, "collection", 0);
        this.checked = JsonUtil.optInt(item, "isCheck", 0) == 1;
    }

    public static M3u8Entry fromJson(JSONObject item) {
        return new M3u8Entry(item);
    }
}
