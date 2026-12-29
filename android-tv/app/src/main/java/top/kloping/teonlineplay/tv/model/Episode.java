package top.kloping.teonlineplay.tv.model;

import org.json.JSONObject;

import java.util.Locale;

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
    /** 上游 title_desc（如「SP 柯南VS怪盗基德」），用于区分同集号的特别篇 */
    public final String titleDesc;
    public final String duration;
    public final String vodToken;
    /** 秒级时间戳，原样回传给分集接口 */
    public final long curTime;

    private Episode(JSONObject item) {
        this.id = JsonUtil.optLong(item, "id");
        this.index = JsonUtil.optInt(item, "collection", 1);
        this.title = JsonUtil.text(item, "title");
        this.titleDesc = JsonUtil.text(item, "title_desc");
        this.duration = JsonUtil.text(item, "duration");
        this.vodToken = JsonUtil.text(item, "vod_token");
        this.curTime = JsonUtil.optLong(item, "cur_time", 0L);
    }

    public static Episode fromJson(JSONObject item) {
        return new Episode(item);
    }

    /** 特别篇/番外（上游 title_desc 以 SP 等标记开头或包含特别篇关键字） */
    public boolean isSpecial() {
        if (titleDesc == null || titleDesc.isEmpty()) {
            return false;
        }
        String upper = titleDesc.toUpperCase(Locale.ROOT);
        return upper.startsWith("SP") || upper.contains(" SP ")
                || titleDesc.contains("特别篇") || titleDesc.contains("特别版")
                || titleDesc.contains("番外");
    }

    /**
     * 界面展示名：优先标题，缺省为「第 N 集」。
     * <p>同集号的特别篇（如 1193 集正常版与 SP）追加「 SP」后缀，避免两个卡片名称完全一致。
     */
    public String displayName() {
        String base = title.isEmpty() ? ("第 " + index + " 集") : title;
        if (isSpecial()) {
            String upper = base.toUpperCase(Locale.ROOT);
            if (!upper.contains("SP") && !base.contains("特别")) {
                return base + " SP";
            }
        }
        return base;
    }
}
