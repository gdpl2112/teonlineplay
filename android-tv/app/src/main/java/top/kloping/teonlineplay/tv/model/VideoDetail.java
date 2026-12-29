package top.kloping.teonlineplay.tv.model;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import top.kloping.teonlineplay.tv.util.JsonUtil;

/** 影片详情（上游 /api/video/result 的 result）。 */
public final class VideoDetail {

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
    public final List<Episode> episodes;

    private VideoDetail(JSONObject result) {
        this.id = JsonUtil.optLong(result, "id");
        this.name = JsonUtil.text(result, "vod_name");
        this.pic = JsonUtil.text(result, "vod_pic");
        this.blurb = JsonUtil.text(result, "vod_blurb");
        this.actor = JsonUtil.text(result, "vod_actor");
        this.director = JsonUtil.text(result, "vod_director");
        this.year = JsonUtil.text(result, "vod_year");
        this.area = JsonUtil.text(result, "vod_area");
        this.tag = JsonUtil.text(result, "vod_tag");
        this.doubanScore = JsonUtil.text(result, "vod_douban_score");
        this.serial = JsonUtil.optInt(result, "vod_serial", 0);
        this.isEnd = JsonUtil.optInt(result, "vod_isend", 0) == 1;

        List<Episode> list = new ArrayList<>();
        JSONArray array = JsonUtil.optArray(result, "vod_collection");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null) {
                    list.add(Episode.fromJson(item));
                }
            }
        }
        this.episodes = Collections.unmodifiableList(list);
    }

    public static VideoDetail fromJson(JSONObject result) {
        return new VideoDetail(result);
    }

    /** 按集数序号查找分集，找不到返回 null（同序号多条时返回第一条，仅供旧数据兜底） */
    public Episode findEpisode(int episodeIndex) {
        for (Episode episode : episodes) {
            if (episode.index == episodeIndex) {
                return episode;
            }
        }
        return null;
    }

    /** 按唯一分集 id 查找（同序号正常集与 SP 特别篇不会混淆），找不到返回 null */
    public Episode findEpisodeById(long episodeId) {
        for (Episode episode : episodes) {
            if (episode.id == episodeId) {
                return episode;
            }
        }
        return null;
    }
}
