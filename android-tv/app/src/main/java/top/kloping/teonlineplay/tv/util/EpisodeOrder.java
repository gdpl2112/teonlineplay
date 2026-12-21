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

    public static List<Episode> sorted(List<Episode> episodes, boolean descending) {
        List<Episode> copy = new ArrayList<>(episodes);
        Collections.sort(copy, new Comparator<Episode>() {
            @Override
            public int compare(Episode a, Episode b) {
                if (a.index == b.index) {
                    return 0;
                }
                return a.index < b.index ? -1 : 1;
            }
        });
        if (descending) {
            Collections.reverse(copy);
        }
        return copy;
    }
}
