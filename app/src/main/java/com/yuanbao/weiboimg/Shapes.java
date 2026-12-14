package com.yuanbao.weiboimg;

import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

/** M3 Expressive 形状：大圆角容器、全圆角 pill、只圆结束边的模态抽屉、state layer。 */
public final class Shapes {

    private Shapes() {
    }

    /** 28dp 级大圆角卡片。 */
    public static GradientDrawable card(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    /** 全圆角 pill（按钮 / chip / active indicator）。 */
    public static GradientDrawable pill(int color, float heightPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(heightPx / 2f);
        return d;
    }

    public static GradientDrawable pillOutline(int color, int strokeColor,
                                               float heightPx, int strokePx) {
        GradientDrawable d = pill(color, heightPx);
        d.setStroke(strokePx, strokeColor);
        return d;
    }

    /** 模态抽屉：只圆结束边（右侧）28dp。 */
    public static GradientDrawable drawer(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadii(UiLogic.endCornerRadii(radiusPx));
        return d;
    }

    /** 圆形 icon button 的 state layer 底。 */
    public static GradientDrawable circle(int color, float sizePx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        d.setSize((int) sizePx, (int) sizePx);
        return d;
    }

    /** pill 形状的 ripple，按压反馈裁剪成 pill（M3 state layer）。 */
    public static RippleDrawable ripplePill(int contentColor, int rippleColor,
                                            float heightPx) {
        GradientDrawable content = pill(contentColor, heightPx);
        GradientDrawable mask = pill(0xFFFFFFFF, heightPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    public static RippleDrawable ripplePillOutline(int contentColor, int strokeColor,
                                                   int rippleColor, float heightPx,
                                                   int strokePx) {
        GradientDrawable content = pillOutline(contentColor, strokeColor,
                heightPx, strokePx);
        GradientDrawable mask = pill(0xFFFFFFFF, heightPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
    }

    /** 缩略图圆角（左上角标用），返回可直接设给 ImageView 的 drawable。 */
    public static GradientDrawable thumb(int color, float radiusPx) {
        return card(color, radiusPx);
    }

    public static Drawable circleRipple(int rippleColor, float sizePx) {
        GradientDrawable mask = circle(0xFFFFFFFF, sizePx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask);
    }
}
