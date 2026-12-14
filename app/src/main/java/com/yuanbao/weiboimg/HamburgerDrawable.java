package com.yuanbao.weiboimg;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** 标准 24dp 汉堡图标，颜色由当前调色板提供，随深浅色一起变。 */
public final class HamburgerDrawable extends Drawable {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int sizePx;

    public HamburgerDrawable(int color, int sizePx) {
        this.sizePx = sizePx;
        paint.setColor(color);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) {
            return;
        }
        float cx = (b.left + b.right) / 2f;
        float cy = (b.top + b.bottom) / 2f;
        float w = Math.min(b.width(), b.height()) * 0.72f;
        float left = cx - w / 2f;
        float right = cx + w / 2f;
        float bar = Math.max(1.5f, b.height() * 0.07f);
        float gap = b.height() * 0.27f;
        for (int i = -1; i <= 1; i++) {
            float y = cy + i * gap;
            canvas.drawRect(left, y - bar / 2f, right, y + bar / 2f, paint);
        }
    }

    @Override
    public int getIntrinsicWidth() {
        return sizePx;
    }

    @Override
    public int getIntrinsicHeight() {
        return sizePx;
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
        paint.setColorFilter(cf);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
