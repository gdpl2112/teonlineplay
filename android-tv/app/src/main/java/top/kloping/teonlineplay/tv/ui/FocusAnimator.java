package top.kloping.teonlineplay.tv.ui;

import android.view.View;

/** 获焦放大动效（1.0 → 1.05），让电视端焦点更醒目。 */
public final class FocusAnimator {

    private static final float FOCUS_SCALE = 1.05f;
    private static final long DURATION_MS = 120L;

    private FocusAnimator() {
    }

    public static void attach(final View view) {
        if (view == null) {
            return;
        }
        view.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                float scale = hasFocus ? FOCUS_SCALE : 1.0f;
                v.animate().cancel();
                v.animate().scaleX(scale).scaleY(scale).setDuration(DURATION_MS).start();
            }
        });
    }
}
