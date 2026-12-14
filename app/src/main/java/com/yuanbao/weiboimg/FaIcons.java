package com.yuanbao.weiboimg;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * 与 Font Awesome 图标语义/形状匹配的矢量图标。
 *
 * <p>为了保持「零第三方库、不打包外部字体资产」，这里用 Android Path 按 FA 的 24×24
 * 图形轮廓重绘，而不是引入 fontawesome 的 TTF/OTF：
 * <ul>
 *   <li>{@link #fileLines} → FA6 Solid「file-lines」（原 file-text，U+F15C），
 *       用于「更新说明」这类文档/变更记录入口；</li>
 *   <li>{@link #check} → FA6 Solid「check」（U+F00C），用于筛选 chip 的选中态；</li>
 *   <li>{@link #history} → FA6 Solid「clock-rotate-left / history」（U+F1DA），
 *       用于抽屉的「历史记录」入口；</li>
 *   <li>{@link #timesCircle} → FA6 Solid「circle-xmark」（U+F057），
 *       用于地址框末尾的清空按钮。</li>
 * </ul>
 * 颜色由调用方传入（系统当前调色板），所以图标也跟随系统色调。
 */
public final class FaIcons {

    private static final float VIEW = 24f;

    private FaIcons() {
    }

    /** FA「file-lines」：带折角的文档 + 三行文本，对应更新说明/变更记录。 */
    public static Drawable fileLines(int color, int sizePx) {
        Path p = new Path();
        // 文档外轮廓（左上圆角、右上折角）
        p.moveTo(6f, 2f);
        p.lineTo(14f, 2f);
        p.lineTo(18f, 6f);
        p.lineTo(18f, 20f);
        p.quadTo(18f, 22f, 16f, 22f);
        p.lineTo(6f, 22f);
        p.quadTo(4f, 22f, 4f, 20f);
        p.lineTo(4f, 4f);
        p.quadTo(4f, 2f, 6f, 2f);
        p.close();
        // 折角
        p.moveTo(14f, 2f);
        p.lineTo(14f, 6f);
        p.lineTo(18f, 6f);
        // 三行文本
        p.moveTo(7.5f, 11f);
        p.lineTo(14.5f, 11f);
        p.moveTo(7.5f, 14.5f);
        p.lineTo(14.5f, 14.5f);
        p.moveTo(7.5f, 18f);
        p.lineTo(14.5f, 18f);
        return new PathIcon(p, color, 1.9f, sizePx);
    }

    /** FA「check」：勾选，用于 chip 选中态的强提示。 */
    public static Drawable check(int color, int sizePx) {
        Path p = new Path();
        p.moveTo(4.5f, 12.5f);
        p.lineTo(9.5f, 17.5f);
        p.lineTo(19.5f, 6.8f);
        return new PathIcon(p, color, 2.8f, sizePx);
    }

    /** FA「clock-rotate-left / history」：回转箭头 + 时钟轮廓 + 指针。 */
    public static Drawable history(int color, int sizePx) {
        Path p = new Path();
        // 时钟主体圆弧，左上留缺口给回转箭头
        p.addArc(new android.graphics.RectF(3.5f, 3.5f, 20.5f, 20.5f), -55f, 300f);
        // 左上回转箭头折线
        p.moveTo(3.2f, 9.2f);
        p.lineTo(3.2f, 3.2f);
        p.lineTo(9.2f, 3.2f);
        // 时针 / 分针
        p.moveTo(12f, 7f);
        p.lineTo(12f, 12f);
        p.lineTo(16f, 14.2f);
        return new PathIcon(p, color, 1.9f, sizePx);
    }

    /** FA「circle-xmark」：圆 + 叉，用于清空地址。 */
    public static Drawable timesCircle(int color, int sizePx) {
        Path p = new Path();
        p.addArc(new android.graphics.RectF(3f, 3f, 21f, 21f), 0f, 360f);
        p.moveTo(8.6f, 8.6f);
        p.lineTo(15.4f, 15.4f);
        p.moveTo(15.4f, 8.6f);
        p.lineTo(8.6f, 15.4f);
        return new PathIcon(p, color, 1.9f, sizePx);
    }

    private static final class PathIcon extends Drawable {
        private final Path path;
        private final Paint paint;
        private final float stroke;
        private final int size;
        private final Matrix matrix = new Matrix();

        PathIcon(Path path, int color, float stroke, int size) {
            this.path = path;
            this.stroke = stroke;
            this.size = size;
            paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) {
                return;
            }
            float s = Math.min(b.width(), b.height()) / VIEW;
            canvas.save();
            canvas.translate(b.left, b.top);
            matrix.reset();
            matrix.setScale(s, s);
            canvas.concat(matrix);
            paint.setStrokeWidth(stroke);
            canvas.drawPath(path, paint);
            canvas.restore();
        }

        @Override
        public int getIntrinsicWidth() {
            return size;
        }

        @Override
        public int getIntrinsicHeight() {
            return size;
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
}
