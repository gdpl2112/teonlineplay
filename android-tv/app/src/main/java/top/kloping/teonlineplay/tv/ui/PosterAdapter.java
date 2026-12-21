package top.kloping.teonlineplay.tv.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;

import top.kloping.teonlineplay.tv.R;
import top.kloping.teonlineplay.tv.image.ImageLoader;
import top.kloping.teonlineplay.tv.model.SearchItem;

/** 搜索结果海报网格适配器；列表项自身可获焦并回调点击。 */
public class PosterAdapter extends BaseAdapter {

    public interface OnItemClickListener {
        void onItemClick(SearchItem item);
    }

    private final LayoutInflater inflater;
    private final ImageLoader imageLoader;
    private final OnItemClickListener listener;
    private List<SearchItem> items = Collections.emptyList();
    private int posterHeightPx = -1;

    /** 设置海报高度（像素）；返回是否发生变化，调用方据此决定是否刷新列表。 */
    public boolean setPosterHeight(int heightPx) {
        if (heightPx <= 0 || heightPx == posterHeightPx) {
            return false;
        }
        posterHeightPx = heightPx;
        return true;
    }

    public PosterAdapter(Context context, OnItemClickListener listener) {
        this.inflater = LayoutInflater.from(context);
        this.imageLoader = ImageLoader.get(context);
        this.listener = listener;
    }

    public void setItems(List<SearchItem> newItems) {
        this.items = newItems == null ? Collections.<SearchItem>emptyList() : newItems;
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public SearchItem getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return items.get(position).id;
    }

    @Override
    public boolean hasStableIds() {
        return true;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_poster, parent, false);
            holder = new ViewHolder();
            holder.poster = (ImageView) convertView.findViewById(R.id.iv_poster);
            holder.name = (TextView) convertView.findViewById(R.id.tv_name);
            holder.meta = (TextView) convertView.findViewById(R.id.tv_meta);
            convertView.setTag(holder);
            FocusAnimator.attach(convertView);
            convertView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Object tag = v.getTag();
                    if (tag instanceof ViewHolder && listener != null) {
                        ViewHolder h = (ViewHolder) tag;
                        if (h.item != null) {
                            listener.onItemClick(h.item);
                        }
                    }
                }
            });
        } else {
            holder = (ViewHolder) convertView.getTag();
        }
        SearchItem item = items.get(position);
        holder.item = item;
        holder.name.setText(item.name);
        holder.meta.setText(buildMeta(item));
        android.view.ViewGroup.LayoutParams lp = holder.poster.getLayoutParams();
        if (posterHeightPx > 0 && lp.height != posterHeightPx) {
            lp.height = posterHeightPx;
            holder.poster.setLayoutParams(lp);
        }
        imageLoader.load(item.pic, holder.poster);
        return convertView;
    }

    private String buildMeta(SearchItem item) {
        StringBuilder sb = new StringBuilder();
        appendPart(sb, item.year);
        appendPart(sb, item.area);
        appendPart(sb, item.tag);
        if (!item.doubanScore.isEmpty()) {
            appendPart(sb, "豆瓣 " + item.doubanScore);
        }
        return sb.toString();
    }

    private static void appendPart(StringBuilder sb, String part) {
        if (part == null || part.isEmpty()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append(" · ");
        }
        sb.append(part);
    }

    private static final class ViewHolder {
        ImageView poster;
        TextView name;
        TextView meta;
        SearchItem item;
    }
}
