package top.kloping.teonlineplay.tv.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import top.kloping.teonlineplay.tv.model.Episode;

/** 分集按集数序号排序（正序/倒序），不修改传入列表。 */
public final class EpisodeOrder {

    private EpisodeOrder() {
    }

    /**
     * 正序/倒序排序；同一集序号存在多条时（如正常集 + SP 特别篇）按分集 id 升序稳定排列，
     * 保证正序与倒序下重复序号都相邻且顺序固定，避免排序不稳定造成选择错乱。
     */
    public static List<Episode> sorted(List<Episode> episodes, final boolean descending) {
        List<Episode> copy = new ArrayList<>(episodes);
        Collections.sort(copy, new Comparator<Episode>() {
            @Override
            public int compare(Episode a, Episode b) {
                if (a.index != b.index) {
                    int order = a.index < b.index ? -1 : 1;
                    return descending ? -order : order;
                }
                if (a.id != b.id) {
                    return a.id < b.id ? -1 : 1;
                }
                return 0;
            }
        });
        return copy;
    }
}
