package com.yuanbao.weiboimg;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

import java.util.Collections;

/**
 * 纯 Android 框架实现的 M3 模态 Navigation Drawer（不引入 AndroidX / MDC 库）。
 *
 * Android 17 / Material 3 Expressive 规范：
 * <ul>
 *   <li>compact 断点使用模态抽屉，宽度上限 360dp 且始终留出 56dp 内容边；</li>
 *   <li>只圆结束边（右侧）28dp，背景由外部按 {@link Shapes#drawer} 设置；</li>
 *   <li>层次靠 tonal surface + scrim，不用旧式 16dp elevation 阴影；</li>
 *   <li>打开 300ms emphasized decelerate，关闭 250ms emphasized accelerate；</li>
 *   <li>v2.11：主界面左侧 72dp 内右滑（含快速轻拂）打开；Android 10+ 用系统手势排除区
 *       避免「左滑返回」抢手势，抽屉打开时恢复返回手势；</li>
 *   <li>打开后左滑 / 点遮罩 / 返回键关闭。</li>
 * </ul>
 */
public class SlideDrawerLayout extends FrameLayout {

    private View drawer;
    private View scrim;
    private int width = 0;
    private boolean open = false;

    private float downX;
    private float downY;
    private float startTranslation;
    private boolean maybeDrag;
    private boolean dragging;
    private int touchSlop;
    private int edgeSlop;
    private int edgeTouchSlop;
    private int edgeFlingSlop;
    private final float density;

    /** M3 emphasized decelerate / accelerate（弹簧感的曲线近似，纯框架可实现）。 */
    private final Interpolator openInterp = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
    private final Interpolator closeInterp = new PathInterpolator(0.3f, 0f, 0.8f, 0.15f);

    public SlideDrawerLayout(Context c) {
        this(c, null);
    }

    public SlideDrawerLayout(Context c, AttributeSet a) {
        super(c, a);
        density = getResources().getDisplayMetrics().density;
        touchSlop = (int) (12 * density + 0.5f);
        // 主界面左侧 72dp 内右滑都能呼出抽屉，不再是窄窄一条 24dp 边缘
        edgeSlop = (int) (UiLogic.EDGE_SWIPE_WIDTH_DP * density + 0.5f);
        edgeTouchSlop = (int) (UiLogic.EDGE_TOUCH_SLOP_DP * density + 0.5f);
        edgeFlingSlop = (int) (UiLogic.EDGE_FLING_DP * density + 0.5f);
    }

    /** 绑定抽屉面板与遮罩；二者应为本布局的子 View，且添加顺序在内容之后。 */
    public void bind(View drawerPanel, View scrimView) {
        this.drawer = drawerPanel;
        this.scrim = scrimView;
        drawerPanel.setClickable(true);
        // M3 用 tonal 表面与 scrim 表达层次，不再叠 elevation 阴影
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            drawerPanel.setElevation(0f);
        }
        scrimView.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setOpen(false, true);
            }
        });
        relayout();
    }

    /** 屏幕尺寸/密度变化后重新计算宽度并保持开合状态。 */
    public void relayout() {
        if (drawer == null) {
            return;
        }
        int screen = getWidth() > 0 ? getWidth()
                : getResources().getDisplayMetrics().widthPixels;
        width = UiLogic.drawerWidthPx(screen, density);
        LayoutParams lp = (LayoutParams) drawer.getLayoutParams();
        lp.width = width;
        lp.gravity = android.view.Gravity.START | android.view.Gravity.TOP;
        lp.height = LayoutParams.MATCH_PARENT;
        drawer.setLayoutParams(lp);
        applyState(false);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyGestureExclusion();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        applyGestureExclusion();
    }

    /**
     * Android 10+ 的左边缘「返回」手势会抢走右滑呼出抽屉。
     * 按官方 DrawerLayout 的做法，在左边缘中段声明手势排除区；
     * 顶部/底部仍留给系统状态栏与手势导航栏，抽屉打开时清空排除区，让返回手势恢复。
     */
    private void applyGestureExclusion() {
        if (Build.VERSION.SDK_INT < 29 || open) {
            return;
        }
        int h = getHeight();
        if (h <= 0) {
            return;
        }
        int inset = (int) (UiLogic.GESTURE_EXCLUSION_INSET_DP * density + 0.5f);
        int maxH = (int) (UiLogic.GESTURE_EXCLUSION_MAX_H_DP * density + 0.5f);
        int[] r = UiLogic.gestureExclusionRect(edgeSlop, h, maxH, inset);
        if (r[2] > r[0] && r[3] > r[1]) {
            setSystemGestureExclusionRects(
                    Collections.<Rect>singletonList(
                            new Rect(r[0], r[1], r[2], r[3])));
        }
    }

    public boolean isOpen() {
        return open;
    }

    public void toggle() {
        setOpen(!open, true);
    }

    public void setOpen(boolean target, boolean animate) {
        if (drawer == null) {
            return;
        }
        open = target;
        final float t = target ? 0f : -width;
        if (Build.VERSION.SDK_INT >= 29) {
            if (target) {
                // 抽屉打开后恢复系统返回手势
                setSystemGestureExclusionRects(Collections.<Rect>emptyList());
            } else {
                applyGestureExclusion();
            }
        }
        drawer.animate().cancel();
        scrim.animate().cancel();
        int dur = target ? UiLogic.OPEN_DURATION_MS : UiLogic.CLOSE_DURATION_MS;
        Interpolator interp = target ? openInterp : closeInterp;
        if (animate) {
            drawer.animate().translationX(t).setDuration(dur)
                    .setInterpolator(interp).start();
        } else {
            drawer.setTranslationX(t);
        }
        if (target) {
            scrim.setVisibility(VISIBLE);
            if (animate) {
                scrim.setAlpha(0f);
                scrim.animate().alpha(1f).setDuration(dur)
                        .setInterpolator(interp).start();
            } else {
                scrim.setAlpha(1f);
            }
        } else if (animate) {
            scrim.animate().alpha(0f).setDuration(dur).setInterpolator(interp)
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            if (!open) {
                                scrim.setVisibility(GONE);
                            }
                        }
                    }).start();
        } else {
            scrim.setAlpha(0f);
            scrim.setVisibility(GONE);
        }
    }

    private void applyState(boolean animate) {
        setOpen(open, animate);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (drawer == null) {
            return false;
        }
        int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                startTranslation = drawer.getTranslationX();
                dragging = false;
                // 关闭态：主界面左侧 EDGE_SWIPE_WIDTH_DP 内均可右滑起拖；
                // 打开态：任意位置都可左滑关闭
                maybeDrag = open || UiLogic.isEdgeSwipeStart(downX, edgeSlop);
                break;
            case MotionEvent.ACTION_MOVE:
                if (maybeDrag && !dragging) {
                    float dx = ev.getX() - downX;
                    float dy = ev.getY() - downY;
                    // 边缘起拖用更灵敏的阈值，打开态沿用常规 touchSlop
                    float threshold = open ? touchSlop : edgeTouchSlop;
                    if (UiLogic.isHorizontalSwipe(dx, dy, threshold)) {
                        dragging = true;
                        drawer.animate().cancel();
                        scrim.animate().cancel();
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
                // 快速右滑：还没进入拖拽就已经松手，也直接呼出抽屉。
                // 返回 false 让子 View 正常收到 UP，不把点击吃掉。
                if (maybeDrag && !dragging && !open) {
                    float dx = ev.getX() - downX;
                    float dy = ev.getY() - downY;
                    if (dx > 0f && UiLogic.isHorizontalSwipe(dx, dy, edgeFlingSlop)) {
                        maybeDrag = false;
                        setOpen(true, true);
                        return false;
                    }
                }
                // 不在这里清 dragging，否则 UP 不会被拦截、抽屉会停在拖拽中途
                break;
            case MotionEvent.ACTION_CANCEL:
                break;
            default:
                break;
        }
        return dragging;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (drawer == null) {
            return false;
        }
        int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    float t = UiLogic.clampTranslation(
                            startTranslation + (ev.getX() - downX), width);
                    drawer.setTranslationX(t);
                    float p = UiLogic.scrimProgress(t, width);
                    scrim.setVisibility(p > 0f ? VISIBLE : GONE);
                    scrim.setAlpha(p);
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    float totalDx = ev.getX() - downX;
                    boolean target = UiLogic.shouldOpen(
                            drawer.getTranslationX(), width, totalDx);
                    dragging = false;
                    maybeDrag = false;
                    setOpen(target, true);
                    return true;
                }
                break;
            default:
                break;
        }
        return dragging || super.onTouchEvent(ev);
    }
}
