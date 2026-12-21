package top.kloping.teonlineplay.tv.ui;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.Button;

import top.kloping.teonlineplay.tv.R;

/** 少量 UI 构造辅助，避免各页面重复设置按钮样式。 */
public final class Ui {

    private Ui() {
    }

    public static int dp(Context context, float value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** 强调按钮：胶囊样式，获焦为强调色底。 */
    public static Button pillButton(Context context, String text) {
        return pillButton(context, text, 15f);
    }

    public static Button pillButton(Context context, String text, float textSizeSp) {
        Button button = new Button(context);
        button.setBackgroundResource(R.drawable.selector_pill);
        button.setTextColor(context.getResources().getColorStateList(R.color.pill_text));
        button.setTextSize(textSizeSp);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(context, 20), 0, dp(context, 20), 0);
        button.setGravity(Gravity.CENTER);
        button.setAllCaps(false);
        button.setFocusable(true);
        button.setClickable(true);
        button.setText(text);
        return button;
    }

    /** 卡片样式按钮（左对齐），用于历史记录等列表项。 */
    public static Button cardButton(Context context, String text) {
        Button button = pillButton(context, text, 15f);
        button.setBackgroundResource(R.drawable.selector_card);
        button.setTextColor(context.getResources().getColorStateList(R.color.card_text));
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        button.setPadding(dp(context, 16), 0, dp(context, 16), 0);
        return button;
    }
}
