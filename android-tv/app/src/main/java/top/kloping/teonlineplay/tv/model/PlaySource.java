package top.kloping.teonlineplay.tv.model;

/** 一个可播放的 HLS 播放源。 */
public final class PlaySource {

    public final String name;
    public final String url;
    /** 该源附带的请求头 JSON（来自 collection 的 header_json 或 m3u8 条目），可为空串 */
    public final String headerJson;

    public PlaySource(String name, String url, String headerJson) {
        this.name = name == null ? "" : name;
        this.url = url == null ? "" : url;
        this.headerJson = headerJson == null ? "" : headerJson;
    }

    @Override
    public String toString() {
        return name + " " + url;
    }
}
