package com.yuanbao.weiboimg;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * M3 Expressive 风格的线性进度指示器（总进度条）。
 *
 * 相比系统 ProgressBar 的细线，这里做成：
 * <ul>
 *   <li>12dp 高的全圆角 pill track，颜色取自系统派生的 tonal 容器；</li>
 *   <li>同高的 pill active indicator，颜色取系统动态强调色；</li>
 *   <li>indicator 末端带 6dp 的 stop indicator 圆点（M3 规范），完成 100% 时收起；</li>
 *   <li>解析阶段跑 indeterminate 段动画，emphasized 观感；</li>
 *   <li>所有颜色都从系统当前调色板传入，系统色调一变整条一起变。</li>
 * </ul>
 */
public class ExpressiveProgress extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private int trackColor = 0x22000000;
    private int indicatorColor = 0xFF6200EE;
    private int stopColor = 0xFF6200EE;

    private float fraction = 0f;
    private boolean indeterminate = false;
    private float phase = 0f;
    private ValueAnimator anim;

    private final float barH;
    private final float stopR;
    private final float gap;

    public ExpressiveProgress(Context c) {
        super(c);
        float d = getResources().getDisplayMetrics().density;
        barH = 12f * d;
        stopR = 3f * d;
        gap = 5f * d;
    }

    public void setColors(int track, int indicator, int stop) {
        trackColor = track;
        indicatorColor = indicator;
        stopColor = stop;
        invalidate();
    }

    /** 0..1 的总进度。 */
    public void setFraction(float f) {
        fraction = UiLogic.clamp01(f);
        invalidate();
    }

    public void setProgress(int done, int total) {
        setFraction(UiLogic.progressFraction(done, total));
    }

    public void setIndeterminate(boolean b) {
        if (indeterminate == b) {
            return;
        }
        indeterminate = b;
        if (b) {
            startAnim();
        } else {
            stopAnim();
        }
        invalidate();
    }

    private void startAnim() {
        stopAnim();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(1300);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                phase = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.start();
    }

    private void stopAnim() {
        if (anim != null) {
            anim.cancel();
            anim.removeAllUpdateListeners();
            anim = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (indeterminate) {
            startAnim();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnim();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) {
            return;
        }
        float bh = Math.min(h, barH);
        float top = (h - bh) / 2f;
        float bottom = top + bh;
        float r = bh / 2f;

        // tonal track
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(trackColor);
        rect.set(0f, top, w, bottom);
        canvas.drawRoundRect(rect, r, r, paint);

        paint.setColor(indicatorColor);
        if (indeterminate) {
            // 一段 35% 宽的 pill 从左到右循环
            float seg = w * 0.35f;
            float start = -seg + (w + seg) * phase;
            float left = Math.max(0f, start);
            float right = Math.min(w, start + seg);
            if (right - left > 1f) {
                rect.set(left, top, right, bottom);
                canvas.drawRoundRect(rect, r, r, paint);
            }
        } else if (fraction > 0f) {
            float end = w * fraction;
            // 末端留出 gap 给 stop indicator
            float segEnd = Math.max(0f, end - gap);
            if (segEnd > r) {
                rect.set(0f, top, segEnd, bottom);
                canvas.drawRoundRect(rect, r, r, paint);
            }
            // 完成 100% 时 stop indicator 收起
            if (fraction < 0.999f && end > stopR * 2f) {
                paint.setColor(stopColor);
                float cx = Math.min(w - stopR, end - stopR);
                canvas.drawCircle(cx, h / 2f, stopR, paint);
            }
        }
    }
}
