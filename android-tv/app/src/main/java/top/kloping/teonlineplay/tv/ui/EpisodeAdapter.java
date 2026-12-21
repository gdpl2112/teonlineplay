package top.kloping.teonlineplay.tv.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;

import top.kloping.teonlineplay.tv.R;
import top.kloping.teonlineplay.tv.model.Episode;
import top.kloping.teonlineplay.tv.util.DurationUtil;

/** 分集网格适配器：显示「分集名 + 分钟时长」，列表项可获焦并回调点击。 */
public class EpisodeAdapter extends BaseAdapter {

    public interface OnEpisodeClickListener {
        void onEpisodeClick(Episode episode);
    }

    private final LayoutInflater inflater;
    private final OnEpisodeClickListener listener;
    private List<Episode> items = Collections.emptyList();

    public EpisodeAdapter(Context context, OnEpisodeClickListener listener) {
        this.inflater = LayoutInflater.from(context);
        this.listener = listener;
    }

    public void setItems(List<Episode> newItems) {
        this.items = newItems == null ? Collections.<Episode>emptyList() : newItems;
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Episode getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public boolean hasStableIds() {
        return false;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_episode, parent, false);
            holder = new ViewHolder();
            holder.name = (TextView) convertView.findViewById(R.id.tv_episode_name);
            holder.duration = (TextView) convertView.findViewById(R.id.tv_episode_duration);
            convertView.setTag(holder);
            FocusAnimator.attach(convertView);
            convertView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Object tag = v.getTag();
                    if (tag instanceof ViewHolder && listener != null) {
                        ViewHolder h = (ViewHolder) tag;
                        if (h.episode != null) {
                            listener.onEpisodeClick(h.episode);
                        }
                    }
                }
            });
        } else {
            holder = (ViewHolder) convertView.getTag();
        }
        Episode episode = items.get(position);
        holder.episode = episode;
        holder.name.setText(episode.displayName());
        String minutes = DurationUtil.formatMinutes(episode.duration);
        holder.duration.setText(minutes);
        holder.duration.setVisibility(minutes.isEmpty() ? View.GONE : View.VISIBLE);
        return convertView;
    }

    private static final class ViewHolder {
        TextView name;
        TextView duration;
        Episode episode;
    }
}
