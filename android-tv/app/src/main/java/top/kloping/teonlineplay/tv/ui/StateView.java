package top.kloping.teonlineplay.tv.ui;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import top.kloping.teonlineplay.tv.R;

/**
 * 可复用状态视图：加载中 / 空结果 / 错误（可重试）。
 * 由各页面以覆盖层方式叠加在内容之上；错误态的重试按钮可获得焦点。
 */
public class StateView extends LinearLayout {

    private final ProgressBar progress;
    private final TextView message;
    private final Button action;

    public StateView(Context context) {
        this(context, null);
    }

    public StateView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setBackgroundColor(getResources().getColor(R.color.bg));
        setClickable(true);
        setFocusable(false);
        int pad = Ui.dp(context, 24);
        setPadding(pad, pad, pad, pad);

        progress = new ProgressBar(context);
        addView(progress, new LayoutParams(Ui.dp(context, 44), Ui.dp(context, 44)));

        message = new TextView(context);
        message.setTextColor(getResources().getColor(R.color.text_secondary));
        message.setTextSize(16f);
        message.setGravity(Gravity.CENTER);
        LayoutParams messageParams = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        messageParams.topMargin = Ui.dp(context, 14);
        addView(message, messageParams);

        action = Ui.pillButton(context, context.getString(R.string.retry), 15f);
        LayoutParams actionParams = new LayoutParams(LayoutParams.WRAP_CONTENT, Ui.dp(context, 42));
        actionParams.topMargin = Ui.dp(context, 18);
        addView(action, actionParams);
        action.setVisibility(GONE);

        setVisibility(GONE);
    }

    public void showLoading(String text) {
        setVisibility(VISIBLE);
        progress.setVisibility(VISIBLE);
        message.setText(text == null ? "" : text);
        message.setVisibility(VISIBLE);
        action.setVisibility(GONE);
        action.setOnClickListener(null);
    }

    public void showEmpty(String text) {
        setVisibility(VISIBLE);
        progress.setVisibility(GONE);
        message.setText(text == null ? "" : text);
        message.setVisibility(VISIBLE);
        action.setVisibility(GONE);
        action.setOnClickListener(null);
    }

    public void showError(String text, OnClickListener retryListener) {
        setVisibility(VISIBLE);
        progress.setVisibility(GONE);
        message.setText(text == null || text.isEmpty() ? getContext().getString(R.string.retry) : text);
        message.setVisibility(VISIBLE);
        action.setText(R.string.retry);
        action.setVisibility(VISIBLE);
        action.setOnClickListener(retryListener);
        focusAction();
    }

    public void hide() {
        setVisibility(GONE);
        action.setOnClickListener(null);
    }

    public boolean isShowing() {
        return getVisibility() == VISIBLE;
    }

    /** 把焦点置于「重试」按钮（错误态）。 */
    public void focusAction() {
        if (action.getVisibility() == VISIBLE) {
            action.post(new Runnable() {
                @Override
                public void run() {
                    action.requestFocus();
                }
            });
        }
    }
}
