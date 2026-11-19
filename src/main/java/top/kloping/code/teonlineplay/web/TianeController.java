package top.kloping.code.teonlineplay.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.kloping.code.teonlineplay.cache.SearchCache;
import top.kloping.code.teonlineplay.tiane.TianeClient;
import top.kloping.code.teonlineplay.tiane.TianeException;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** 面向前端的接口：搜索、详情、播放源解析。上游字段名保持不变，减少一层映射。 */
@RestController
@RequestMapping("/api")
public class TianeController {

    private final TianeClient client;
    private final SearchCache searchCache;
    private final ObjectMapper json = new ObjectMapper();

    public TianeController(TianeClient client, SearchCache searchCache) {
        this.client = client;
        this.searchCache = searchCache;
    }

    /**
     * 搜索。
     * <p>缓存键为「关键词（忽略大小写）+ 页码」，命中的条件在缓存有效期（默认 12 小时）内直接复用上次结果，
     * 不再请求上游；响应头 {@code X-Search-Cache} 标记 HIT / MISS，便于排查。
     */
    @GetMapping("/search")
    public JsonNode search(@RequestParam String kw, @RequestParam(defaultValue = "1") int page,
                           HttpServletResponse response) {
        String word = kw.trim();
        String key = word.toLowerCase(Locale.ROOT) + '#' + page;
        JsonNode cached = searchCache.get(key);
        if (cached != null) {
            response.setHeader("X-Search-Cache", "HIT");
            return cached;
        }
        JsonNode body = client.search(word, page);
        ObjectNode out = json.createObjectNode();
        out.put("total", body.path("result").size());
        out.set("list", body.path("result"));
        searchCache.put(key, out);
        response.setHeader("X-Search-Cache", "MISS");
        return out;
    }

    @GetMapping("/video/{vodId}")
    public JsonNode detail(@PathVariable long vodId) {
        JsonNode result = client.detail(vodId).path("result");
        ObjectNode out = json.createObjectNode();
        for (String field : new String[]{"id", "vod_name", "vod_pic", "vod_blurb", "vod_actor",
                "vod_director", "vod_year", "vod_area", "vod_tag", "vod_douban_score", "vod_serial",
                "vod_isend"}) {
            out.set(field, result.path(field));
        }
        ArrayNode episodes = out.putArray("episodes");
        for (JsonNode item : result.path("vod_collection")) {
            ObjectNode episode = episodes.addObject();
            episode.put("id", item.path("id").asLong());
            episode.put("name", item.path("title").asText());
            episode.put("index", item.path("collection").asInt(1));
            episode.put("duration", item.path("duration").asText());
        }
        return out;
    }

    /** 返回某个分集的全部候选地址，并标记探测结果，便于前端选择。 */
    @GetMapping("/video/{vodId}/play")
    public JsonNode play(@PathVariable long vodId, @RequestParam(defaultValue = "1") int episode) {
        JsonNode result = client.collection(vodId, episode).path("result");
        Map<String, String> sources = new LinkedHashMap<>();
        if (!result.path("out_vod_url").asText().isEmpty()) {
            sources.put("外部源", result.path("out_vod_url").asText());
        }
        if (!result.path("vod_url").asText().isEmpty()) {
            sources.put("默认源", result.path("vod_url").asText());
        }
        for (JsonNode item : arrayField(result.path("m3u8_json"))) {
            if (!item.path("url").asText().isEmpty()) {
                sources.put(item.path("zname").asText(item.path("name").asText("备用源")), item.path("url").asText());
            }
        }
        ObjectNode out = json.createObjectNode();
        out.put("vod_id", vodId);
        out.put("title", result.path("title").asText());
        ArrayNode list = out.putArray("sources");
        sources.forEach((name, url) -> {
            ObjectNode source = list.addObject();
            source.put("name", name);
            source.put("url", url);
        });
        out.put("header", result.path("header_json").asText());
        return out;
    }

    /** App 返回的若干字段是 JSON 字符串，需二次解析。 */
    private ArrayNode arrayField(JsonNode value) {
        if (value.isArray()) {
            return (ArrayNode) value;
        }
        String text = value.asText("");
        if (text.isBlank()) {
            return json.createArrayNode();
        }
        try {
            JsonNode parsed = json.readTree(text);
            return parsed.isArray() ? (ArrayNode) parsed : json.createArrayNode();
        } catch (Exception e) {
            return json.createArrayNode();
        }
    }
}