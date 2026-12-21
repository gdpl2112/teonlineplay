package top.kloping.teonlineplay.tv.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import top.kloping.teonlineplay.tv.R;

/**
 * 带缓冲进度的三段式圆角播放进度条（自绘，兼容 Android 4.4）：
 * <ul>
 *   <li>底色轨道：未缓冲区间；</li>
 *   <li>浅色段：已缓冲区间（从起点到当前已缓冲位置，含已播放部分）；</li>
 *   <li>强调色段：当前已播放进度。</li>
 * </ul>
 */
public final class BufferedProgressView extends View {

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bufferedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private float progressFraction;
    private float bufferedFraction;
    private long lastPositionMs = -1L;
    private long lastBufferedMs = -1L;
    private long lastDurationMs = -1L;

    public BufferedProgressView(Context context) {
        super(context);
        init(context);
    }

    public BufferedProgressView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public BufferedProgressView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        trackPaint.setColor(context.getResources().getColor(R.color.progress_track));
        bufferedPaint.setColor(context.getResources().getColor(R.color.progress_buffered));
        progressPaint.setColor(context.getResources().getColor(R.color.accent));
    }

    /**
     * 更新三段进度。
     *
     * @param positionMs 当前播放位置（毫秒）
     * @param bufferedMs 已缓冲到的位置（毫秒，通常 >= positionMs）
     * @param durationMs 总时长（毫秒，未知传 0）
     */
    public void setProgress(long positionMs, long bufferedMs, long durationMs) {
        if (positionMs == lastPositionMs && bufferedMs == lastBufferedMs && durationMs == lastDurationMs) {
            return;
        }
        lastPositionMs = positionMs;
        lastBufferedMs = bufferedMs;
        lastDurationMs = durationMs;
        float progress = 0f;
        float buffered = 0f;
        if (durationMs > 0L) {
            progress = clamp(positionMs / (float) durationMs, 0f, 1f);
            buffered = clamp(bufferedMs / (float) durationMs, progress, 1f);
        }
        progressFraction = progress;
        bufferedFraction = buffered;
        invalidate();
    }

    private static float clamp(float value, float min, float max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        float fullRadius = height / 2f;
        drawPill(canvas, width, height, fullRadius, trackPaint);
        if (bufferedFraction > 0f) {
            float end = width * bufferedFraction;
            drawPill(canvas, end, height, fullRadius, bufferedPaint);
        }
        if (progressFraction > 0f) {
            float end = width * progressFraction;
            drawPill(canvas, end, height, fullRadius, progressPaint);
        }
    }

    private void drawPill(Canvas canvas, float endX, int height, float fullRadius, Paint paint) {
        if (endX <= 0f) {
            return;
        }
        float radius = Math.min(fullRadius, endX / 2f);
        rect.set(0f, 0f, endX, height);
        canvas.drawRoundRect(rect, radius, radius, paint);
    }
}
