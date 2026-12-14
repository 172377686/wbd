package com.yuanbao.weiboimg;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.os.Build;

/**
 * 界面上不存在自定义色相：所有颜色都从「系统当前主题」解析。
 *
 * M3 Expressive / Android 17 的要点是「tonal layering」——层次靠同一套系统色调的不同
 * 深浅堆叠，而不是描边和阴影。这里的 surface / surfaceHigh / accentContainer 都是拿
 * 系统背景色与系统动态强调色按不同比例混合出来的，系统色调一变，整屏一起变。
 */
public final class Palette {

    public final int windowBg;
    public final int textPrimary;
    public final int textSecondary;
    public final int accent;
    public final int onAccent;

    /** 卡片、次级卡片、输入框底、选中态等分层表面色，全部由系统色派生。 */
    public final int surface;
    public final int surfaceHigh;
    public final int surfaceVariant;
    public final int accentContainer;
    public final int onAccentContainer;
    public final int outline;
    public final int ripple;
    public final int drawerSurface;
    public final int thumbPlaceholder;
    public final int scrim;
    public final int fieldText;
    private final boolean night;

    private Palette(Context c) {
        windowBg = attr(c, android.R.attr.colorBackground, 0xFFFAFAFA);
        textPrimary = attr(c, android.R.attr.textColorPrimary, 0xFF212121);
        textSecondary = attr(c, android.R.attr.textColorSecondary, 0xFF757575);
        int neutral = UiLogic.blend(windowBg, textPrimary, 0.55f);
        accent = systemAccent(c, attr(c, android.R.attr.colorAccent, neutral));
        onAccent = UiLogic.contrastOn(accent);

        night = UiLogic.isNight(c.getResources().getConfiguration().uiMode);
        // 卡片带一点系统强调色的调子，形成 M3 的大色块层次
        surface = UiLogic.blend(windowBg, accent, night ? 0.07f : 0.045f);
        surfaceHigh = UiLogic.blend(windowBg, accent, night ? 0.13f : 0.09f);
        surfaceVariant = UiLogic.blend(windowBg, textPrimary, night ? 0.09f : 0.055f);
        accentContainer = UiLogic.blend(windowBg, accent, night ? 0.26f : 0.18f);
        onAccentContainer = UiLogic.contrastOn(accentContainer);
        outline = UiLogic.blend(windowBg, textPrimary, 0.18f);
        ripple = Color.argb(night ? 40 : 30, Color.red(accent),
                Color.green(accent), Color.blue(accent));
        thumbPlaceholder = UiLogic.blend(windowBg, textPrimary, 0.08f);
        // Android 17 的模糊/半透明观感：纯框架里用略微透气的 tonal 表面近似
        drawerSurface = Color.argb(night ? 245 : 240, Color.red(surface),
                Color.green(surface), Color.blue(surface));
        scrim = night ? 0x99000000 : 0x52000000; // M3 模态抽屉 60% / 32%
        fieldText = textPrimary;
    }

    static Palette get(Context ctx, Configuration cfg) {
        Context c = ctx.createConfigurationContext(cfg);
        c.setTheme(R.style.AppTheme);
        return new Palette(c);
    }

    /**
     * 历史记录标识色：同一系统强调色的不同 tonal 档位，全部由系统色派生。
     * 不引入任何固定色相，系统色调/深浅一变，整组标识色一起变。
     */
    public int historyColor(int slot) {
        int slots = Math.max(1, HistoryLogic.COLOR_SLOTS);
        int s = ((slot % slots) + slots) % slots;
        float f = 0.22f + 0.62f * (s / (float) Math.max(1, slots - 1));
        if (night) {
            f *= 1.15f; // 深色下把档位提亮，保证与背景区分
        }
        return UiLogic.blend(windowBg, accent, Math.min(f, 0.92f));
    }

    private static int attr(Context c, int attrId, int fallback) {
        TypedArray a = null;
        try {
            a = c.obtainStyledAttributes(new int[]{attrId});
            return a.getColor(0, fallback);
        } catch (Exception e) {
            return fallback;
        } finally {
            if (a != null) {
                a.recycle();
            }
        }
    }

    /** Android 12+ 动态取色：深色用 accent1_200，浅色用 _500；低版本回退系统 colorAccent。 */
    private static int systemAccent(Context c, int fallback) {
        if (Build.VERSION.SDK_INT < 31) {
            return fallback;
        }
        try {
            boolean night = UiLogic.isNight(c.getResources().getConfiguration().uiMode);
            int id = night ? android.R.color.system_accent1_200
                    : android.R.color.system_accent1_500;
            return c.getColor(id);
        } catch (Exception e) {
            return fallback;
        }
    }
}
