package com.yuanbao.weiboimg;

/** 纯计算逻辑，不依赖 Android 类，便于本地单测。 */
public final class UiLogic {

    /** Configuration.UI_MODE_NIGHT_MASK / YES，写成常量避免单测依赖 android.jar。 */
    public static final int UI_MODE_NIGHT_MASK = 0x30;
    public static final int UI_MODE_NIGHT_YES = 0x20;

    // M3 / Android 17 视觉规范里的关键尺寸
    public static final int DRAWER_MAX_DP = 360;       // 模态抽屉上限
    public static final int DRAWER_EDGE_DP = 56;       // 右侧必须留出的内容边
    public static final int ACTIVE_ITEM_HEIGHT_DP = 56;
    public static final int ACTIVE_ITEM_RADIUS_DP = 28; // 全圆角 pill
    public static final int CARD_RADIUS_DP = 28;        // Expressive 大圆角容器
    public static final int FIELD_RADIUS_DP = 16;
    public static final int TOUCH_TARGET_DP = 48;
    public static final int OPEN_DURATION_MS = 300;    // emphasized decelerate
    public static final int CLOSE_DURATION_MS = 250;   // emphasized accelerate

    // v2.11 抽屉位置与主界面边缘手势
    public static final int DRAWER_TOP_SPACE_DP = 96;  // 菜单整体下移的留白
    public static final int DRAWER_ITEM_GAP_DP = 16;   // 菜单项之间的间距
    public static final int EDGE_SWIPE_WIDTH_DP = 72;  // 主界面左侧可右滑呼出的宽度
    public static final int EDGE_TOUCH_SLOP_DP = 8;    // 边缘起拖阈值（比常规 12dp 灵敏）
    public static final int EDGE_FLING_DP = 24;        // 快速右滑（未进入拖拽）也打开
    public static final int GESTURE_EXCLUSION_MAX_H_DP = 200; // 系统手势排除区最大高度
    public static final int GESTURE_EXCLUSION_INSET_DP = 48;  // 顶部/底部留给系统手势

    private UiLogic() {
    }

    public static boolean isNight(int uiMode) {
        return (uiMode & UI_MODE_NIGHT_MASK) == UI_MODE_NIGHT_YES;
    }

    /** 模态抽屉：上限 360dp，且始终留出 56dp 内容边（M3 compact 断点）。 */
    public static int drawerWidthPx(int screenWidthPx, float density) {
        int max = (int) (DRAWER_MAX_DP * density + 0.5f);
        int margin = (int) (DRAWER_EDGE_DP * density + 0.5f);
        int w = Math.min(max, screenWidthPx - margin);
        return Math.max(w, (int) (200f * density + 0.5f));
    }

    /**
     * 抽屉只圆「结束边」（START 侧抽屉即右侧）的圆角数组，供 GradientDrawable 使用。
     * 顺序：左上 x/y、右上 x/y、右下 x/y、左下 x/y。
     */
    public static float[] endCornerRadii(float r) {
        return new float[]{0f, 0f, r, r, r, r, 0f, 0f};
    }

    /** translationX 只能落在 [-width, 0]。 */
    public static float clampTranslation(float v, int width) {
        if (v > 0f) {
            return 0f;
        }
        if (v < -width) {
            return -width;
        }
        return v;
    }

    /** 松手时按当前位置与本次拖动方向决定开合。 */
    public static boolean shouldOpen(float translation, int width, float totalDx) {
        float progress = 1f + translation / (float) Math.max(1, width); // 0=关 1=开
        if (Math.abs(totalDx) > width / 4f) {
            return totalDx > 0f;
        }
        return progress >= 0.5f;
    }

    /** scrim 透明度 = 抽屉露出比例。 */
    public static float scrimProgress(float translation, int width) {
        float p = 1f + translation / (float) Math.max(1, width);
        return p < 0f ? 0f : (p > 1f ? 1f : p);
    }

    public static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    /** 起拖点是否落在主界面左侧的「右滑呼出」区域。 */
    public static boolean isEdgeSwipeStart(float x, int edgePx) {
        return x >= 0f && x <= edgePx;
    }

    /** 是否是一次明确的水平滑动（水平位移过阈值且明显大于垂直位移）。 */
    public static boolean isHorizontalSwipe(float dx, float dy, float thresholdPx) {
        return Math.abs(dx) > thresholdPx && Math.abs(dx) > Math.abs(dy) * 1.2f;
    }

    /**
     * 左边缘中段的系统手势排除区，避免 Android 10+ 的「左滑返回」抢走右滑呼出抽屉。
     * 返回 {left, top, right, bottom}；高度超过 maxHPx 时以中段为中心收缩，
     * 顶部/底部各留 insetPx 给系统状态栏与手势导航栏。
     */
    public static int[] gestureExclusionRect(int widthPx, int heightPx,
                                             int maxHPx, int insetPx) {
        if (widthPx <= 0 || heightPx <= 0) {
            return new int[]{0, 0, 0, 0};
        }
        int inset = Math.max(0, Math.min(insetPx, heightPx / 4));
        int top = inset;
        int bottom = Math.max(top, heightPx - inset);
        if (maxHPx > 0 && bottom - top > maxHPx) {
            int center = (top + bottom) / 2;
            top = Math.max(0, center - maxHPx / 2);
            bottom = Math.min(heightPx, top + maxHPx);
        }
        return new int[]{0, top, widthPx, bottom};
    }

    /**
     * 地址栏「从有内容变空」才需要把预览与勾选恢复默认。
     * 初始本来就是空、重复空、或正在输入内容都不触发，避免误清预览。
     */
    public static boolean shouldResetOnClear(boolean wasEmpty, boolean nowEmpty) {
        return !wasEmpty && nowEmpty;
    }

    /** 总进度条：完成项 / 总项，零项时显示空，越界钳到 [0,1]。 */
    public static float progressFraction(int done, int total) {
        if (total <= 0) {
            return 0f;
        }
        return clamp01(done / (float) total);
    }

    /**
     * 进度条上方的文字提示：「第1/6张」「第3/6项」。
     * 显示的是「当前处理到第几项」＝已完成数 + 1，完成时钳到总数；
     * 量词由调用方按内容给（全是图片用「张」，含视频用「项」）。
     */
    public static String progressText(int done, int total, String unit) {
        if (total <= 0) {
            return "待命";
        }
        int d = done < 0 ? 0 : (done > total ? total : done);
        int current = Math.min(d + 1, total);
        String u = unit == null || unit.length() == 0 ? "项" : unit;
        return "第" + current + "/" + total + u;
    }

    /** 依据系统强调色的感知亮度选前景文字（深底白字 / 浅底黑字）。 */
    public static int contrastOn(int argb) {
        int r = (argb >> 16) & 0xff;
        int g = (argb >> 8) & 0xff;
        int b = argb & 0xff;
        double lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
        return lum > 0.55 ? 0xFF121212 : 0xFFFFFFFF;
    }

    /** 在两个系统色之间按 f 派生（tonal layering），不引入第三方色相。 */
    public static int blend(int a, int b, float f) {
        f = f < 0f ? 0f : (f > 1f ? 1f : f);
        int aa = (a >>> 24) & 0xff;
        int ar = (a >> 16) & 0xff;
        int ag = (a >> 8) & 0xff;
        int ab = a & 0xff;
        int br = (b >> 16) & 0xff;
        int bg = (b >> 8) & 0xff;
        int bb = b & 0xff;
        int r = (int) (ar + (br - ar) * f + 0.5f);
        int g = (int) (ag + (bg - ag) * f + 0.5f);
        int bl = (int) (ab + (bb - ab) * f + 0.5f);
        return (aa << 24) | (r << 16) | (g << 8) | bl;
    }
}
