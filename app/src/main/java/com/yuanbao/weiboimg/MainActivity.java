package com.yuanbao.weiboimg;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.AdapterView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.Toolbar;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 微博单条微博媒体批量下载器 v3.0：UI 全量推倒重做，仅适配 Android 9–16（API 28–36），
 * 视觉语言按 Android 17 / Material 3 Expressive。
 *
 * <ul>
 *   <li>自上而下按操作顺序分区：三步指引条 → 地址/Cookie → ①解析 / ③下载 → 进度
 *       → 筛选 chip + 预览网格 → 运行日志；</li>
 *   <li>{@link UiState} 顺序守卫：IDLE→PARSING→READY→DOWNLOADING，按钮启用态、
 *       点击拦截与拒绝提示全部由状态机推导；</li>
 *   <li>M3 Expressive：大圆角卡片 + tonal 分层表面、pill 按钮/chip、56dp 触摸目标；</li>
 *   <li>M3 模态抽屉：仅结束边圆角、56dp active indicator、emphasized 动效、左滑右出；</li>
 *   <li>颜色全部来自系统当前主题与动态取色；说明文字只保留使用指引与运行日志。</li>
 * </ul>
 * 全部使用 Android 框架控件，零第三方依赖。
 */
public class MainActivity extends Activity {

    private SlideDrawerLayout drawerRoot;
    private LinearLayout mainRoot;
    private Toolbar toolbar;
    private ImageButton navButton;
    private View scrim;
    private LinearLayout drawerPanel;
    private TextView menuChangelog;
    private TextView menuHistory;

    private LinearLayout guideCard;
    private LinearLayout inputCard;
    private LinearLayout previewCard;
    private LinearLayout logCard;
    private TextView tvGuide;
    private TextView tvPhaseHint;
    private final TextView[] steps = new TextView[3];
    private TextView tvLogLabel;
    private EditText etInput;
    private EditText etCookie;
    private ImageButton btnClearInput;
    private final TextView[] chips = new TextView[3];
    private final boolean[] chipOn = {true, true, true};
    /** UI 顺序状态机当前的阶段。 */
    private volatile UiState.Phase phase = UiState.Phase.IDLE;
    private TextView tvLog;
    private TextView tvProgress;
    private ExpressiveProgress totalProgress;
    /** 本次下载项的量词：全是图片用「张」，含视频用「项」。 */
    private volatile String progressUnit = "项";
    private ScrollView outerScroll;
    private ScrollView scroll;
    private GridView grid;
    private Button btnParse;
    private Button btnDownload;

    private final List<MediaItem> items = new ArrayList<MediaItem>();
    private MediaAdapter adapter;
    private ThumbLoader thumbs;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private volatile boolean guarding = false;
    private String currentId = "";
    private String currentAuthor = "";

    /** 地址栏上一次是否为空：只在「非空 → 空」时恢复预览默认。 */
    private boolean lastInputEmpty = true;
    /** 解析代次：清空地址时自增，让在途解析结果不再回填预览。 */
    private volatile int parseGeneration = 0;

    private HistoryStore historyStore;
    private long lastHistoryClick = 0L;
    private int lastHistoryPos = -1;
    /** 单击延迟执行跳转确认；双击/长按时取消，避免误弹确认框。 */
    private final Handler historyHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingHistoryOpen;
    private AlertDialog historyDialog;

    private Palette palette;
    private boolean lastNight;

    private class Sink implements WeiboClient.Log, ImageFetcher.Log, VideoFetcher.Log {
        @Override
        public void on(String s) {
            appendLog(s);
        }
    }

    private final Sink sink = new Sink();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Configuration cfg = getResources().getConfiguration();
        lastNight = UiLogic.isNight(cfg.uiMode);
        setTheme(lastNight ? R.style.AppTheme_Dark : R.style.AppTheme_Light);
        super.onCreate(savedInstanceState);
        palette = Palette.get(this, cfg);
        historyStore = new HistoryStore(this);

        setupEdgeToEdge();
        buildUi();
        setContentView(drawerRoot);
        applyPalette();
        bindListeners();

        // 运行日志说明
        appendLog("只下载你有权保存的内容，遵守微博条款与版权；请勿高频抓取。");
        appendLog("保存 → DCIM/WeiboOrig/<博主名>/图片 与 .../视频；旧版文件保留不动。\n---");
    }

    // ---------------- Android 17 风格 edge-to-edge（API 28+） ----------------

    private void setupEdgeToEdge() {
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            w.setStatusBarContrastEnforced(false);
            w.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            // Android 16（targetSdk 36）强制 edge-to-edge，这里主动按新规范实现
            w.setDecorFitsSystemWindows(false);
        } else {
            // 仅 Android 9/10 需要旧式 flag
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    // ---------------- 界面构建 ----------------

    private void buildUi() {
        drawerRoot = new SlideDrawerLayout(this);

        mainRoot = new LinearLayout(this);
        mainRoot.setOrientation(LinearLayout.VERTICAL);
        mainRoot.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        // 内容只避开系统栏，背景仍由 window 延伸到全屏
        mainRoot.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(insets.getSystemWindowInsetLeft(),
                        insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(),
                        insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        drawerRoot.addView(mainRoot);

        // M3 Expressive top app bar：标准 Toolbar 容器内放 48dp 圆形 icon button
        toolbar = new Toolbar(this);
        toolbar.setContentInsetsAbsolute(0, 0);
        toolbar.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(64)));
        navButton = new ImageButton(this);
        navButton.setContentDescription("打开菜单");
        navButton.setScaleType(ImageView.ScaleType.CENTER);
        Toolbar.LayoutParams nlp = new Toolbar.LayoutParams(dp(48), dp(48));
        nlp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        nlp.leftMargin = dp(8);
        toolbar.addView(navButton, nlp);
        mainRoot.addView(toolbar);

        ScrollView outer = new ScrollView(this);
        outerScroll = outer;
        outer.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        outer.setClipToPadding(false);
        mainRoot.addView(outer);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(4), dp(16), dp(12));
        content.setClipToPadding(false);
        content.setLayoutParams(new ScrollView.LayoutParams(-1, -2));
        outer.addView(content);

        // 卡片 1：使用指引 + 三步顺序指示（顺序守卫的视觉表达）
        guideCard = card(-2);
        tvGuide = new TextView(this);
        tvGuide.setText("使用指引 · 按顺序操作，未到步骤的按钮自动置灰");
        tvGuide.setTextSize(13);
        tvGuide.setTypeface(Typeface.DEFAULT_BOLD);
        tvGuide.setLineSpacing(dp(3), 1f);
        guideCard.addView(tvGuide, new LinearLayout.LayoutParams(-1, -2));

        String[] stepText = {"① 解析预览", "② 勾选媒体", "③ 下载选中项"};
        LinearLayout stepRow = new LinearLayout(this);
        stepRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(-1, -2);
        srLp.topMargin = dp(12);
        for (int i = 0; i < 3; i++) {
            steps[i] = new TextView(this);
            steps[i].setText(stepText[i]);
            steps[i].setTextSize(11);
            steps[i].setTypeface(Typeface.DEFAULT_BOLD);
            steps[i].setGravity(Gravity.CENTER);
            steps[i].setMinHeight(dp(40));
            steps[i].setSingleLine(true);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            if (i > 0) {
                sp.leftMargin = dp(6);
            }
            stepRow.addView(steps[i], sp);
        }
        guideCard.addView(stepRow, srLp);

        tvPhaseHint = new TextView(this);
        tvPhaseHint.setText(UiState.phaseHint(UiState.Phase.IDLE));
        tvPhaseHint.setTextSize(11);
        LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(-1, -2);
        phLp.topMargin = dp(8);
        guideCard.addView(tvPhaseHint, phLp);
        content.addView(guideCard, cardLp(0, 0, 0, dp(12)));

        // 卡片 2：地址 → Cookie → 两个主按钮（按 ① → ③ 顺序横排）
        inputCard = card(-2);
        etInput = field("粘贴微博链接或 ID，例如 weibo.com/1234567890/RnRkOFe9Z", 14);
        // 右侧留出 52dp 给清空按钮，避免文字被图标压住
        etInput.setPadding(dp(16), dp(14), dp(52), dp(14));
        FrameLayout inputWrap = new FrameLayout(this);
        inputWrap.addView(etInput, new FrameLayout.LayoutParams(-1, -2));
        btnClearInput = new ImageButton(this);
        btnClearInput.setContentDescription("清空地址");
        btnClearInput.setScaleType(ImageView.ScaleType.CENTER);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(40), dp(40));
        clp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        clp.rightMargin = dp(6);
        inputWrap.addView(btnClearInput, clp);
        btnClearInput.setVisibility(View.GONE);
        inputCard.addView(inputWrap, fieldLp(0, 0, 0, dp(10)));
        etCookie = field("Cookie（可选，仅访问需要登录的微博时填）", 13);
        inputCard.addView(etCookie, fieldLp(0, 0, 0, dp(14)));

        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        btnParse = pillButton("① 解析预览");
        btnDownload = pillButton("③ 下载选中项");
        buttonRow.addView(btnParse, new LinearLayout.LayoutParams(0, dp(56), 1f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(56), 1f);
        bp.leftMargin = dp(12);
        buttonRow.addView(btnDownload, bp);
        inputCard.addView(buttonRow, new LinearLayout.LayoutParams(-1, -2));
        content.addView(inputCard, cardLp(0, 0, 0, dp(10)));

        // 进度文字提示：「第1/6张」，颜色跟随系统强调色
        tvProgress = new TextView(this);
        tvProgress.setText("待命");
        tvProgress.setTextSize(13);
        tvProgress.setTypeface(Typeface.DEFAULT_BOLD);
        tvProgress.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(-1, dp(22));
        tipLp.leftMargin = dp(4);
        tipLp.rightMargin = dp(4);
        tipLp.bottomMargin = dp(4);
        content.addView(tvProgress, tipLp);

        // 总进度条：常驻在预览框架上方，独立于卡片
        totalProgress = new ExpressiveProgress(this);
        LinearLayout.LayoutParams totalLp = new LinearLayout.LayoutParams(-1, dp(24));
        totalLp.leftMargin = dp(2);
        totalLp.rightMargin = dp(2);
        totalLp.bottomMargin = dp(10);
        content.addView(totalProgress, totalLp);

        // 卡片 3：筛选 chip 与预览同卡，按钮就在它作用的对象上方
        previewCard = card(-2);
        LinearLayout.LayoutParams previewLp = cardLp(0, 0, 0, dp(12));

        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chips[0] = chip("图片", 0);
        chips[1] = chip("动态视频", 1);
        chips[2] = chip("原始视频", 2);
        for (int i = 0; i < 3; i++) {
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(48), 1f);
            if (i > 0) {
                cp.leftMargin = dp(8);
            }
            chipRow.addView(chips[i], cp);
        }
        previewCard.addView(chipRow, new LinearLayout.LayoutParams(-1, -2));

        grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(dp(10));
        grid.setHorizontalSpacing(dp(10));
        adapter = new MediaAdapter();
        grid.setAdapter(adapter);
        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(-1, dp(336));
        gridLp.topMargin = dp(12);
        previewCard.addView(grid, gridLp);
        content.addView(previewCard, previewLp);

        // 卡片 4：运行日志说明（压缩高度，把空间让给预览）
        logCard = card(-2);
        logCard.setPadding(dp(18), dp(12), dp(18), dp(10));
        tvLogLabel = new TextView(this);
        tvLogLabel.setText("运行日志");
        tvLogLabel.setTextSize(13);
        tvLogLabel.setTypeface(Typeface.DEFAULT_BOLD);
        logCard.addView(tvLogLabel, new LinearLayout.LayoutParams(-1, -2));

        tvLog = new TextView(this);
        tvLog.setText("");
        tvLog.setTextSize(10);
        tvLog.setLineSpacing(dp(2), 1f);
        scroll = new ScrollView(this);
        scroll.setPadding(0, dp(6), 0, 0);
        scroll.setClipToPadding(false);
        scroll.addView(tvLog, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams logInner = new LinearLayout.LayoutParams(-1, dp(60));
        logInner.topMargin = dp(6);
        logCard.addView(scroll, logInner);
        content.addView(logCard, cardLp(0, 0, 0, 0));

        // 遮罩与 M3 模态抽屉
        scrim = new View(this);
        scrim.setClickable(true);
        scrim.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        drawerRoot.addView(scrim);

        drawerPanel = new LinearLayout(this);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setClickable(true);
        drawerPanel.setPadding(dp(12), dp(20), dp(12), dp(16));
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(dp(360), -1);
        dlp.gravity = Gravity.START;
        drawerRoot.addView(drawerPanel, dlp);

        // 顶部留白加大：菜单整体下移，但不添加任何装饰性文字
        View topSpace = new View(this);
        topSpace.setLayoutParams(new LinearLayout.LayoutParams(
                -1, dp(UiLogic.DRAWER_TOP_SPACE_DP)));
        drawerPanel.addView(topSpace);

        menuChangelog = drawerItem(getString(R.string.menu_changelog));
        drawerPanel.addView(menuChangelog, drawerItemLp());
        menuHistory = drawerItem(getString(R.string.menu_history));
        // 菜单之间加大间距，两项不再紧挨
        LinearLayout.LayoutParams historyLp = drawerItemLp();
        historyLp.topMargin = dp(UiLogic.DRAWER_ITEM_GAP_DP);
        drawerPanel.addView(menuHistory, historyLp);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        drawerPanel.addView(spacer);

        drawerRoot.bind(drawerPanel, scrim);
    }

    /** M3 抽屉里 56dp 高、28dp 全圆角的 active indicator 菜单项。 */
    private TextView drawerItem(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(dp(UiLogic.ACTIVE_ITEM_HEIGHT_DP));
        t.setPadding(dp(28), dp(8), dp(16), dp(8));
        t.setCompoundDrawablePadding(dp(16));
        return t;
    }

    private LinearLayout.LayoutParams drawerItemLp() {
        LinearLayout.LayoutParams p =
                new LinearLayout.LayoutParams(-1, dp(UiLogic.ACTIVE_ITEM_HEIGHT_DP));
        p.leftMargin = 0;
        p.rightMargin = 0;
        return p;
    }

    private LinearLayout card(int height) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        c.setLayoutParams(new LinearLayout.LayoutParams(-1, height));
        return c;
    }

    private LinearLayout.LayoutParams cardLp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.leftMargin = l;
        p.topMargin = t;
        p.rightMargin = r;
        p.bottomMargin = b;
        return p;
    }

    private EditText field(String hint, float size) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextSize(size);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        e.setPadding(dp(16), dp(14), dp(16), dp(14));
        e.setBackground(null);
        return e;
    }

    private LinearLayout.LayoutParams fieldLp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.leftMargin = l;
        p.topMargin = t;
        p.rightMargin = r;
        p.bottomMargin = b;
        return p;
    }

    private TextView chip(final String text, final int type) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        return t;
    }

    private Button pillButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setMinHeight(dp(56));
        return b;
    }

    private void bindListeners() {
        navButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                drawerRoot.toggle();
            }
        });
        btnParse.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // parse() 内部再过一次守卫，防止状态在点击与执行之间被清空/打断
                parse();
            }
        });
        btnDownload.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                download();
            }
        });
        for (int i = 0; i < 3; i++) {
            final int type = i;
            final TextView c = chips[i];
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (guarding || !guardAction(UiState.Action.FILTER)) {
                        return;
                    }
                    chipOn[type] = !chipOn[type];
                    for (MediaItem m : items) {
                        if (m.type == type) {
                            m.checked = chipOn[type];
                        }
                    }
                    adapter.notifyDataSetChanged();
                    applyChipStyles();
                    applyState(); // 勾选变化会改变 ③ 下载按钮的可用态
                }
            });
        }
        menuChangelog.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                drawerRoot.setOpen(false, true);
                showChangelog();
            }
        });
        menuHistory.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                drawerRoot.setOpen(false, true);
                showHistory();
            }
        });
        btnClearInput.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 统一走 TextWatcher 的「非空 → 空」分支，手删清空与点 × 行为一致
                etInput.setText("");
                etInput.requestFocus();
            }
        });
        etInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                boolean nowEmpty = s.length() == 0;
                btnClearInput.setVisibility(nowEmpty ? View.GONE : View.VISIBLE);
                if (UiLogic.shouldResetOnClear(lastInputEmpty, nowEmpty)) {
                    resetPreviewAfterClear();
                }
                lastInputEmpty = nowEmpty;
                // 地址有/无决定 ① 解析按钮能不能点，实时刷新守卫
                applyState();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        grid.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view,
                                    int position, long id) {
                if (!guardAction(UiState.Action.PICK_ITEM) || position >= items.size()) {
                    return;
                }
                MediaItem m = items.get(position);
                m.checked = !m.checked;
                adapter.notifyDataSetChanged();
                syncChips();
                applyState();
            }
        });
    }

    // ---------------- 更新说明 ----------------

    private void showChangelog() {
        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.changelog_v3_0)).append("\n\n")
                .append(getString(R.string.changelog_v2_12)).append("\n\n")
                .append(getString(R.string.changelog_v2_11)).append("\n\n")
                .append(getString(R.string.changelog_v2_10)).append("\n\n")
                .append(getString(R.string.changelog_v29)).append("\n\n")
                .append(getString(R.string.changelog_v28)).append("\n\n")
                .append(getString(R.string.changelog_v27)).append("\n\n")
                .append(getString(R.string.changelog_v26)).append("\n\n")
                .append(getString(R.string.changelog_v25)).append("\n\n")
                .append(getString(R.string.changelog_v24)).append("\n\n")
                .append(getString(R.string.changelog_v23)).append("\n\n")
                .append(getString(R.string.changelog_v22)).append("\n\n")
                .append(getString(R.string.changelog_v21)).append("\n\n")
                .append(getString(R.string.changelog_v20)).append("\n\n")
                .append(getString(R.string.changelog_v10));

        TextView body = new TextView(this);
        body.setText(sb.toString());
        body.setTextSize(13);
        body.setTextColor(palette.textPrimary);
        body.setLineSpacing(dp(4), 1f);

        ScrollView sv = new ScrollView(this);
        sv.setPadding(dp(20), dp(16), dp(20), dp(12));
        sv.setClipToPadding(false);
        sv.setBackground(Shapes.card(palette.surface, dp(28)));
        sv.addView(body, new ScrollView.LayoutParams(-1, -2));

        new AlertDialog.Builder(this)
                .setTitle(R.string.changelog_title)
                .setView(sv)
                .setPositiveButton(R.string.changelog_close, null)
                .show();
    }

    // ---------------- 历史记录 ----------------

    /**
     * 抽屉「历史记录」：列出全部解析过的微博。
     * 单击 → 二次确认后跳转微博 App；双击 → 回填地址重新解析；长按 → 复制地址。
     * 单击延迟 TAP_WINDOW_MS 执行，双击/长按时会取消延迟，避免误弹确认框。
     */
    private void showHistory() {
        final List<HistoryLogic.Record> records = historyStore.load();
        final Palette p = palette;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(8), dp(16), dp(8));

        TextView hint = new TextView(this);
        hint.setText("共 " + records.size() + " 条 · 颜色按博主区分 · 单击跳转微博 / 双击重新解析 / 长按复制地址");
        hint.setTextSize(11);
        hint.setTextColor(p.textSecondary);
        hint.setLineSpacing(dp(2), 1f);
        hint.setPadding(dp(4), dp(2), dp(4), dp(10));
        root.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        if (records.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无历史记录，解析一条微博后会自动记录。");
            empty.setTextSize(13);
            empty.setTextColor(p.textSecondary);
            empty.setGravity(Gravity.CENTER);
            empty.setMinHeight(dp(120));
            root.addView(empty, new LinearLayout.LayoutParams(-1, dp(120)));
        } else {
            ListView list = new ListView(this);
            list.setDivider(null);
            list.setDividerHeight(0);
            list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            list.setAdapter(new HistoryAdapter(records));
            root.addView(list, new LinearLayout.LayoutParams(-1, dp(380)));

            lastHistoryClick = 0L;
            lastHistoryPos = -1;
            cancelPendingHistoryOpen();
            list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                @Override
                public void onItemClick(AdapterView<?> parent, View view,
                                        int position, long id) {
                    long now = SystemClock.elapsedRealtime();
                    cancelPendingHistoryOpen();
                    if (position == lastHistoryPos
                            && now - lastHistoryClick < HistoryLogic.TAP_WINDOW_MS) {
                        // 双击：取消跳转确认，回到主页重新解析
                        lastHistoryPos = -1;
                        lastHistoryClick = 0L;
                        dismissHistoryDialog();
                        reopenFromHistory(records.get(position));
                    } else {
                        // 单击：延迟弹二次确认；窗口内若来第二次点击会被上面分支吃掉
                        lastHistoryPos = position;
                        lastHistoryClick = now;
                        final HistoryLogic.Record rec = records.get(position);
                        pendingHistoryOpen = new Runnable() {
                            @Override
                            public void run() {
                                pendingHistoryOpen = null;
                                confirmOpenInWeibo(rec);
                            }
                        };
                        historyHandler.postDelayed(
                                pendingHistoryOpen, HistoryLogic.TAP_WINDOW_MS);
                    }
                }
            });
            list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
                @Override
                public boolean onItemLongClick(AdapterView<?> parent, View view,
                                                int position, long id) {
                    cancelPendingHistoryOpen();
                    lastHistoryPos = -1;
                    lastHistoryClick = 0L;
                    copyHistoryUrl(records.get(position));
                    return true;
                }
            });
            historyDialog = new AlertDialog.Builder(this)
                    .setTitle(R.string.menu_history)
                    .setView(root)
                    .setPositiveButton(R.string.changelog_close, null)
                    .create();
            historyDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(DialogInterface d) {
                    cancelPendingHistoryOpen();
                    historyDialog = null;
                }
            });
            historyDialog.show();
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.menu_history)
                .setView(root)
                .setPositiveButton(R.string.changelog_close, null)
                .show();
    }

    private void cancelPendingHistoryOpen() {
        if (pendingHistoryOpen != null) {
            historyHandler.removeCallbacks(pendingHistoryOpen);
            pendingHistoryOpen = null;
        }
    }

    private void dismissHistoryDialog() {
        if (historyDialog != null) {
            historyDialog.dismiss();
            historyDialog = null;
        }
    }

    /** 长按：把该条微博地址写入系统剪贴板。 */
    private void copyHistoryUrl(HistoryLogic.Record r) {
        String url = r.url;
        if (url == null || url.length() == 0) {
            url = HistoryLogic.normalizeUrl("", r.id);
        }
        if (url.length() == 0) {
            toast("这条记录没有可复制的地址");
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("微博地址", url));
            toast("地址已复制");
            appendLog("已复制地址：" + url);
        } else {
            toast("剪贴板不可用");
        }
    }

    /** 单击：二次确认后才跳转微博 App 查看这条微博。 */
    private void confirmOpenInWeibo(final HistoryLogic.Record r) {
        final String url = (r.url == null || r.url.length() == 0)
                ? HistoryLogic.normalizeUrl("", r.id) : r.url;
        if (url.length() == 0) {
            toast("这条记录没有可打开的地址");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.jump_title)
                .setMessage(getString(R.string.jump_message) + "\n\n" + url)
                .setPositiveButton(R.string.jump_positive,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                dismissHistoryDialog();
                                openInWeibo(r, url);
                            }
                        })
                .setNegativeButton(R.string.jump_negative, null)
                .show();
    }

    /**
     * 跳转微博 App：优先微博详情页 scheme，其次按包名交给微博处理网页地址，
     * 都没有时回退系统默认（一般是浏览器）。每一步都单独兜底，不让 Activity 崩。
     */
    private void openInWeibo(HistoryLogic.Record r, String url) {
        if (r.id != null && r.id.length() > 0) {
            try {
                Intent app = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("sinaweibo://detail?mblogid=" + Uri.encode(r.id)));
                app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(app);
                appendLog("已跳转微博 App：" + url);
                return;
            } catch (ActivityNotFoundException ignored) {
            }
        }
        try {
            Intent byPkg = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            byPkg.setPackage("com.sina.weibo");
            byPkg.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(byPkg);
            appendLog("已跳转微博 App：" + url);
            return;
        } catch (ActivityNotFoundException ignored) {
        }
        try {
            Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(web);
            appendLog("未检测到微博 App，已用系统默认应用打开：" + url);
        } catch (ActivityNotFoundException e) {
            toast("没有可用应用打开该地址");
        }
    }

    /** 双击历史记录：关闭抽屉/对话框、回填地址、重新解析这条微博。 */
    private void reopenFromHistory(HistoryLogic.Record r) {
        String url = r.url;
        if (url == null || url.length() == 0) {
            url = HistoryLogic.normalizeUrl("", r.id);
        }
        etInput.setText(url);
        etInput.setSelection(url.length());
        btnClearInput.setVisibility(url.length() == 0 ? View.GONE : View.VISIBLE);
        drawerRoot.setOpen(false, true);
        if (outerScroll != null) {
            outerScroll.smoothScrollTo(0, 0);
        }
        appendLog("从历史记录重新解析：" + r.author + " · " + url);
        parse();
    }

    private class HistoryAdapter extends BaseAdapter {
        private final List<HistoryLogic.Record> records;

        HistoryAdapter(List<HistoryLogic.Record> records) {
            this.records = records;
        }

        @Override
        public int getCount() {
            return records.size();
        }

        @Override
        public Object getItem(int position) {
            return records.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final Palette p = palette;
            HistoryLogic.Record r = records.get(position);
            int slot = HistoryLogic.colorSlot(r.author, HistoryLogic.COLOR_SLOTS);
            int mark = p.historyColor(slot);
            int rowBg = UiLogic.blend(p.windowBg, mark, 0.14f);

            LinearLayout wrapper;
            HistoryHolder h;
            if (convertView == null) {
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(dp(10), dp(10), dp(12), dp(10));
                View bar = new View(MainActivity.this);
                LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                        dp(6), LinearLayout.LayoutParams.MATCH_PARENT);
                barLp.rightMargin = dp(12);
                row.addView(bar, barLp);

                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                TextView name = new TextView(MainActivity.this);
                name.setTextSize(14);
                name.setTypeface(Typeface.DEFAULT_BOLD);
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(name, new LinearLayout.LayoutParams(-1, -2));
                TextView url = new TextView(MainActivity.this);
                url.setTextSize(11);
                url.setSingleLine(true);
                url.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                url.setPadding(0, dp(3), 0, 0);
                col.addView(url, new LinearLayout.LayoutParams(-1, -2));
                TextView dates = new TextView(MainActivity.this);
                dates.setTextSize(10);
                dates.setSingleLine(true);
                dates.setEllipsize(TextUtils.TruncateAt.END);
                dates.setPadding(0, dp(4), 0, 0);
                col.addView(dates, new LinearLayout.LayoutParams(-1, -2));
                TextView first = new TextView(MainActivity.this);
                first.setTextSize(10);
                first.setSingleLine(true);
                first.setEllipsize(TextUtils.TruncateAt.END);
                first.setPadding(0, dp(2), 0, 0);
                col.addView(first, new LinearLayout.LayoutParams(-1, -2));
                TextView last = new TextView(MainActivity.this);
                last.setTextSize(10);
                last.setTypeface(Typeface.DEFAULT_BOLD);
                last.setSingleLine(true);
                last.setEllipsize(TextUtils.TruncateAt.END);
                last.setPadding(0, dp(2), 0, 0);
                col.addView(last, new LinearLayout.LayoutParams(-1, -2));
                row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
                row.setMinimumHeight(dp(92));

                // 行间留白，让每条记录的颜色块互相分开
                wrapper = new LinearLayout(MainActivity.this);
                wrapper.setOrientation(LinearLayout.VERTICAL);
                wrapper.setPadding(0, dp(3), 0, dp(3));
                wrapper.addView(row);
                h = new HistoryHolder();
                h.row = row;
                h.bar = bar;
                h.name = name;
                h.url = url;
                h.dates = dates;
                h.first = first;
                h.last = last;
                wrapper.setTag(h);
            } else {
                wrapper = (LinearLayout) convertView;
                h = (HistoryHolder) wrapper.getTag();
            }

            h.row.setBackground(Shapes.card(rowBg, dp(16)));
            h.bar.setBackground(Shapes.card(mark, dp(3)));
            h.name.setText(emptyTo(r.author, "未知博主"));
            h.name.setTextColor(p.textPrimary);
            h.url.setText(emptyTo(r.url, "无地址"));
            h.url.setTextColor(p.textSecondary);
            h.dates.setText("微博 " + emptyTo(r.statusDate, "日期未知"));
            h.dates.setTextColor(p.textSecondary);
            String firstDate = emptyTo(r.firstParseDate, emptyTo(r.parseDate, "—"));
            String lastDate = emptyTo(r.lastParseDate, emptyTo(r.parseDate, "—"));
            h.first.setText("首次解析  " + firstDate);
            h.first.setTextColor(p.textSecondary);
            // 最后解析高亮：系统动态强调色 + 加粗，一眼看出最近一次
            h.last.setText("最后解析  " + lastDate);
            h.last.setTextColor(p.accent);
            return wrapper;
        }
    }

    private static class HistoryHolder {
        LinearLayout row;
        View bar;
        TextView name;
        TextView url;
        TextView dates;
        TextView first;
        TextView last;
    }

    private static String emptyTo(String s, String fallback) {
        return s == null || s.length() == 0 ? fallback : s;
    }

    // ---------------- 系统色调 / 深色模式 ----------------

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        boolean night = UiLogic.isNight(newConfig.uiMode);
        lastNight = night;
        getTheme().applyStyle(
                night ? R.style.AppTheme_Dark : R.style.AppTheme_Light, true);
        palette = Palette.get(this, newConfig);
        applyPalette();
        appendLog("已跟随系统色调刷新（" + (night ? "深色" : "浅色") + "）");
        if (drawerRoot != null) {
            drawerRoot.post(new Runnable() {
                @Override
                public void run() {
                    drawerRoot.relayout();
                }
            });
        }
    }

    @Override
    public void onBackPressed() {
        if (drawerRoot != null && drawerRoot.isOpen()) {
            drawerRoot.setOpen(false, true);
            return;
        }
        super.onBackPressed();
    }

    /** 用当前系统调色板重建所有形状；没有任何写死的色相。 */
    private void applyPalette() {
        final Palette p = palette;
        float cardR = dp(UiLogic.CARD_RADIUS_DP);
        float fieldR = dp(UiLogic.FIELD_RADIUS_DP);
        float pillH = dp(56);
        float chipH = dp(48);

        mainRoot.setBackgroundColor(p.windowBg);
        toolbar.setBackgroundColor(Color.TRANSPARENT);
        navButton.setImageDrawable(new HamburgerDrawable(p.textPrimary, dp(24)));
        navButton.setBackground(Shapes.circleRipple(p.ripple, dp(48)));

        guideCard.setBackground(Shapes.card(p.surfaceHigh, cardR));
        inputCard.setBackground(Shapes.card(p.surface, cardR));
        previewCard.setBackground(Shapes.card(p.surface, cardR));
        logCard.setBackground(Shapes.card(p.surfaceHigh, cardR));

        tvGuide.setTextColor(p.textPrimary);
        tvPhaseHint.setTextColor(p.textSecondary);
        tvLogLabel.setTextColor(p.textPrimary);

        etInput.setBackground(Shapes.card(p.surfaceVariant, fieldR));
        etInput.setTextColor(p.fieldText);
        etInput.setHintTextColor(p.textSecondary);
        etCookie.setBackground(Shapes.card(p.surfaceVariant, fieldR));
        etCookie.setTextColor(p.fieldText);
        etCookie.setHintTextColor(p.textSecondary);
        btnClearInput.setImageDrawable(FaIcons.timesCircle(p.textSecondary, dp(22)));
        btnClearInput.setBackground(Shapes.circleRipple(p.ripple, dp(40)));

        btnParse.setBackground(Shapes.ripplePill(p.surfaceHigh, p.ripple, pillH));
        btnParse.setTextColor(p.textPrimary);
        btnDownload.setBackground(Shapes.ripplePill(p.accent, p.ripple, pillH));
        btnDownload.setTextColor(p.onAccent);

        // 总进度条：track 用系统派生的 tonal 容器，indicator / stop 用系统动态强调色
        totalProgress.setColors(p.accentContainer, p.accent, p.accent);
        tvProgress.setTextColor(p.accent);
        grid.setBackgroundColor(Color.TRANSPARENT);
        scroll.setBackgroundColor(Color.TRANSPARENT);
        tvLog.setTextColor(p.textPrimary);

        scrim.setBackgroundColor(p.scrim);
        drawerPanel.setBackground(Shapes.drawer(p.drawerSurface,
                dp(UiLogic.ACTIVE_ITEM_RADIUS_DP)));
        float itemH = dp(UiLogic.ACTIVE_ITEM_HEIGHT_DP);
        menuChangelog.setBackground(Shapes.ripplePill(p.accentContainer, p.ripple, itemH));
        menuChangelog.setTextColor(p.textPrimary);
        // FA「file-lines」(U+F15C)：文档 / 变更记录
        menuChangelog.setCompoundDrawablesWithIntrinsicBounds(
                FaIcons.fileLines(p.textPrimary, dp(24)), null, null, null);
        menuHistory.setBackground(Shapes.ripplePill(p.accentContainer, p.ripple, itemH));
        menuHistory.setTextColor(p.textPrimary);
        // FA「clock-rotate-left / history」(U+F1DA)：历史记录
        menuHistory.setCompoundDrawablesWithIntrinsicBounds(
                FaIcons.history(p.textPrimary, dp(24)), null, null, null);

        // 透明系统栏 + 按深浅切换图标明暗
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        // minSdk 28：LIGHT_STATUS_BAR / LIGHT_NAVIGATION_BAR 均可直接用
        View decor = w.getDecorView();
        int f = decor.getSystemUiVisibility()
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (UiLogic.isNight(getResources().getConfiguration().uiMode)) {
            f &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            f &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        } else {
            f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(f);
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        // 最后统一按状态机刷新：按钮启用态、输入框、步骤条、chip 禁用态
        applyState();
    }

    private void applyChipStyles() {
        Palette p = palette;
        float h = dp(48);
        boolean editable = UiState.canEditSelection(phase);
        for (int i = 0; i < 3; i++) {
            TextView c = chips[i];
            if (!editable) {
                // 未到 ② 勾选阶段：chip 整体弱化为 disabled 态
                c.setBackground(Shapes.ripplePillOutline(
                        p.surfaceVariant, p.outline, p.ripple, h, dp(1)));
                c.setTextColor(p.textSecondary);
                c.setTypeface(Typeface.DEFAULT);
                c.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null);
            } else if (chipOn[i]) {
                // 选中：系统强调色实心填充 + 对比文字 + FA 勾选，强高亮
                c.setBackground(Shapes.ripplePill(p.accent, p.ripple, h));
                c.setTextColor(p.onAccent);
                c.setTypeface(Typeface.DEFAULT_BOLD);
                c.setCompoundDrawablePadding(dp(4));
                c.setCompoundDrawablesWithIntrinsicBounds(
                        FaIcons.check(p.onAccent, dp(14)), null, null, null);
            } else {
                // 未选中：中性容器 + 细描边 + 次级文字，明显弱化
                c.setBackground(Shapes.ripplePillOutline(
                        p.surfaceVariant, p.outline, p.ripple, h, dp(1)));
                c.setTextColor(p.textSecondary);
                c.setTypeface(Typeface.DEFAULT);
                c.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null);
            }
        }
    }

    private void syncChips() {
        guarding = true;
        for (int type = 0; type < 3; type++) {
            chipOn[type] = allChecked(type);
        }
        guarding = false;
        applyChipStyles();
    }

    // ---------------- 清空地址 ----------------

    /**
     * 地址栏被清空（点 × 或手动删空）：预览恢复默认、三个 chip 取消对勾。
     * 同时自增解析代次，让仍在途的解析结果不再回填到已经清空的预览里。
     */
    private void resetPreviewAfterClear() {
        parseGeneration++;
        items.clear();
        adapter.notifyDataSetChanged();
        // 空列表经 allChecked 推导为 false：chip 去掉 FA 勾、回到未选中弱态
        syncChips();
        currentId = "";
        currentAuthor = "";
        if (thumbs != null) {
            thumbs.shutdown();
            thumbs = null;
        }
        if (phase == UiState.Phase.DOWNLOADING) {
            // 下载中清空：保持 DOWNLOADING 守卫，防止并发起新任务；完成后回到 IDLE
            appendLog("地址已清空，下载继续，完成后回到初始状态");
            applyState();
        } else {
            setPhase(UiState.Phase.IDLE);
            totalProgress.setIndeterminate(false);
            totalProgress.setFraction(0f);
            tvProgress.setText("待命");
            appendLog("地址已清空，预览与勾选已恢复默认");
        }
    }

    // ---------------- 解析 ----------------

    private void parse() {
        final String raw = etInput.getText().toString().trim();
        String reject = UiState.guard(phase, UiState.Action.PARSE,
                raw.length() > 0, anyChecked());
        if (reject != null) {
            toast(reject);
            appendLog("顺序守卫：" + reject);
            return;
        }
        final String id = WeiboClient.extractId(raw);
        if (id.length() == 0) {
            toast("没能识别出微博 ID");
            appendLog("顺序守卫：没能识别出微博 ID");
            return;
        }
        final String cookie = etCookie.getText().toString().trim();
        final int gen = parseGeneration;

        setPhase(UiState.Phase.PARSING);
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                totalProgress.setIndeterminate(true);
                tvProgress.setText("解析中…");
            }
        });
        currentId = id;
        currentAuthor = "";
        items.clear();
        adapter.notifyDataSetChanged();
        appendLog("\n=== 解析 " + id + " ===");

        if (thumbs != null) {
            thumbs.shutdown();
        }
        thumbs = new ThumbLoader(cookie);

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final WeiboClient.ParseResult r =
                            WeiboClient.fetchMedia(id, cookie, sink);
                    final List<MediaItem> found = r.items;
                    final String author = FileSaver.folderName(r.author);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (gen != parseGeneration) {
                                appendLog("地址已清空，已丢弃本次解析结果");
                                return;
                            }
                            currentAuthor = author;
                            items.addAll(found);
                            adapter.notifyDataSetChanged();
                            // 新解析的项默认可下载，chip 与格子保持一致
                            syncChips();
                            int img = count(MediaItem.IMAGE);
                            int live = count(MediaItem.LIVE);
                            int vid = count(MediaItem.VIDEO);
                            appendLog("博主：" + author
                                    + (r.author == null ? "（接口未返回昵称，已用默认目录）" : ""));
                            appendLog("保存目录：DCIM/WeiboOrig/" + author
                                    + "/图片 与 .../视频");
                            // 记录历史：博主名 / 地址 / 微博日期 / 解析日期
                            historyStore.upsert(new HistoryLogic.Record(
                                    id, author,
                                    HistoryLogic.normalizeUrl(raw, id),
                                    r.statusDate, System.currentTimeMillis()));
                            appendLog("已记入历史记录（当前共 "
                                    + historyStore.size() + " 条）");
                            appendLog("共 " + found.size() + " 项：图片 " + img
                                    + "、动态视频 " + live + "、原始视频 " + vid);
                            appendLog("缩略图加载中… 可点格子单独勾选，或按上方 chip 批量勾选。");
                            if (live == 0 && vid == 0) {
                                appendLog("提示：若这条微博确实有 Live Photo，填 weibo.com 的 Cookie "
                                        + "后再解析一次（访客态常看不到实况视频字段）。");
                            }
                            // 有结果才能进入 ② 勾选；零结果退回 IDLE
                            setPhase(found.isEmpty()
                                    ? UiState.Phase.IDLE : UiState.Phase.READY);
                        }
                    });
                } catch (final Exception e) {
                    appendLog("✘ " + brief(e));
                    setPhase(UiState.Phase.IDLE);
                } finally {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            totalProgress.setIndeterminate(false);
                            totalProgress.setFraction(0f);
                            tvProgress.setText("待命");
                            // 阶段已由成功/失败分支决定，这里只刷新控件
                            applyState();
                        }
                    });
                }
            }
        }, "weibo-parse").start();
    }

    // ---------------- 下载 ----------------

    private void download() {
        final LinkedHashMap<String, MediaItem> uniq = new LinkedHashMap<String, MediaItem>();
        int checkedCount = 0;
        for (MediaItem m : items) {
            if (m.checked) {
                checkedCount++;
                uniq.put(m.key, m);
            }
        }
        final List<MediaItem> picked = new ArrayList<MediaItem>(uniq.values());
        String reject = UiState.guard(phase, UiState.Action.DOWNLOAD,
                etInput.getText().toString().trim().length() > 0, !picked.isEmpty());
        if (reject != null) {
            toast(reject);
            appendLog("顺序守卫：" + reject);
            return;
        }
        ensureStoragePermission();
        if (checkedCount > picked.size()) {
            appendLog("已合并 " + (checkedCount - picked.size()) + " 个重复项，跳过不重复保存");
        }
        final String cookie = etCookie.getText().toString().trim();
        final String id = currentId.length() == 0 ? "weibo" : currentId;
        final String author = currentAuthor.length() == 0
                ? FileSaver.FALLBACK_AUTHOR : currentAuthor;
        // 全是静态图就按「张」，含动态视频/原始视频按「项」
        boolean allImages = true;
        for (MediaItem m : picked) {
            if (m.type != MediaItem.IMAGE) {
                allImages = false;
                break;
            }
        }
        progressUnit = allImages ? "张" : "项";
        final String label0 = UiLogic.progressText(0, picked.size(), progressUnit);

        setPhase(UiState.Phase.DOWNLOADING);
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                totalProgress.setIndeterminate(false);
                totalProgress.setProgress(0, picked.size());
                tvProgress.setText(label0);
            }
        });
        appendLog("\n=== 下载选中 " + picked.size() + " 项 ===");
        appendLog("目标目录：DCIM/WeiboOrig/" + author + "/图片 与 .../视频");
        appendLog("旧版 Pictures/WeiboOrig、Movies/WeiboOrig 里的内容保持原样，不会改动。");

        new Thread(new Runnable() {
            @Override
            public void run() {
                final AtomicInteger ok = new AtomicInteger(0);
                final AtomicInteger fail = new AtomicInteger(0);
                final CountDownLatch latch = new CountDownLatch(picked.size());
                for (int i = 0; i < picked.size(); i++) {
                    final MediaItem m = picked.get(i);
                    final int no = i + 1;
                    pool.execute(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                downloadOne(m, id, author, no, picked.size(),
                                        cookie, ok, fail);
                            } finally {
                                latch.countDown();
                            }
                        }
                    });
                }
                try {
                    latch.await();
                } catch (InterruptedException ignored) {
                }
                appendLog("=== 完成：成功 " + ok.get() + " 项，失败 " + fail.get() + " 项 ===");
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        boolean cleared = etInput.getText().toString().trim().length() == 0;
                        setPhase(cleared ? UiState.Phase.IDLE : UiState.Phase.READY);
                        totalProgress.setFraction(1f);
                        tvProgress.setText(UiLogic.progressText(
                                picked.size(), picked.size(), progressUnit));
                        if (cleared) {
                            // 下载期间清空过地址：预览已是默认态，进度也收回待命
                            totalProgress.setFraction(0f);
                            tvProgress.setText("待命");
                        }
                        applyState();
                    }
                });
            }
        }, "weibo-download").start();
    }

    private void downloadOne(MediaItem m, String id, String author, int no, int total,
                             String cookie, AtomicInteger ok, AtomicInteger fail) {
        String tag = "[" + two(no) + "/" + total + "] " + m.label + " ";
        try {
            if (m.type == MediaItem.IMAGE) {
                ImageFetcher.Result r = ImageFetcher.fetch(m.urls.get(0), cookie, sink);
                String name = safe(id) + "_img_" + seq(m) + "_" + hash8(m.key) + r.ext;
                String where = FileSaver.saveImage(this, r.data, name, r.mime, author);
                ok.incrementAndGet();
                appendLog(tag + "✔ " + name + "  " + (r.data.length / 1024)
                        + " KB  规格=" + r.usedSpec + "\n    " + where);
            } else {
                VideoFetcher.Opened o = VideoFetcher.probe(m.urls, cookie, sink);
                String suffix = m.type == MediaItem.LIVE ? "live_" + seq(m) : "video";
                String name = safe(id) + "_" + suffix + "_" + hash8(m.key) + "." + o.ext;
                FileSaver.Sink s = FileSaver.openVideo(this, name, o.mime, author);
                long size;
                try {
                    size = VideoFetcher.streamTo(o, s.os, cookie, sink);
                    FileSaver.finishVideo(this, s);
                } catch (Exception e) {
                    FileSaver.discardVideo(this, s);
                    throw e;
                }
                ok.incrementAndGet();
                appendLog(tag + "✔ " + name + "  " + (size / 1024) + " KB\n    " + s.path);
            }
        } catch (Exception e) {
            fail.incrementAndGet();
            appendLog(tag + "✘ " + brief(e));
        }
        final int done = ok.get() + fail.get();
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                totalProgress.setProgress(done, total);
                tvProgress.setText(UiLogic.progressText(done, total, progressUnit));
            }
        });
    }

    // ---------------- 预览适配器 ----------------

    private class MediaAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Holder h;
            View v = convertView;
            if (v == null) {
                LinearLayout cell = new LinearLayout(MainActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);

                FrameLayout frame = new FrameLayout(MainActivity.this);
                ImageView iv = new ImageView(MainActivity.this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                frame.addView(iv, new FrameLayout.LayoutParams(-1, dp(88)));
                CheckBox cb = new CheckBox(MainActivity.this);
                cb.setClickable(false);
                cb.setFocusable(false);
                cb.setMinWidth(0);
                cb.setMinHeight(0);
                FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-2, -2);
                cp.gravity = Gravity.TOP | Gravity.END;
                cp.topMargin = dp(4);
                cp.rightMargin = dp(4);
                frame.addView(cb, cp);
                cell.addView(frame, new LinearLayout.LayoutParams(-1, dp(88)));

                TextView lb = new TextView(MainActivity.this);
                lb.setGravity(Gravity.CENTER);
                lb.setTextSize(10);
                lb.setPadding(0, dp(4), 0, 0);
                cell.addView(lb, new LinearLayout.LayoutParams(-1, -2));

                v = cell;
                h = new Holder();
                h.iv = iv;
                h.cb = cb;
                h.lb = lb;
                v.setTag(h);
            } else {
                h = (Holder) v.getTag();
            }

            final MediaItem m = items.get(position);
            Palette p = palette;
            float r = dp(16);
            android.graphics.drawable.GradientDrawable thumb =
                    Shapes.thumb(p.thumbPlaceholder, r);
            if (m.checked) {
                thumb.setStroke(dp(3), p.accent);
            }
            h.iv.setBackground(thumb);
            // minSdk 28：outline 裁剪恒可用
            h.iv.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            h.iv.setClipToOutline(true);
            h.lb.setTextColor(p.textSecondary);
            h.cb.setButtonTintList(
                    android.content.res.ColorStateList.valueOf(p.accent));
            h.lb.setText(m.label);
            h.cb.setChecked(m.checked);
            h.iv.setImageBitmap(null);
            if (thumbs != null) {
                thumbs.load(m.thumbUrl, h.iv);
            }
            return v;
        }
    }

    private static class Holder {
        ImageView iv;
        CheckBox cb;
        TextView lb;
    }

    // ---------------- 交互辅助 ----------------

    private boolean allChecked(int type) {
        boolean any = false;
        for (MediaItem m : items) {
            if (m.type == type) {
                any = true;
                if (!m.checked) {
                    return false;
                }
            }
        }
        return any;
    }

    private int count(int type) {
        int n = 0;
        for (MediaItem m : items) {
            if (m.type == type) {
                n++;
            }
        }
        return n;
    }

    private void ensureStoragePermission() {
        // 适配范围里只有 Android 9（API 28）需要 WRITE_EXTERNAL_STORAGE；
        // 10 及以上一律走 MediaStore，无需权限
        if (Build.VERSION.SDK_INT == 28
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1001);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == 1001) {
            boolean granted = results.length > 0
                    && results[0] == PackageManager.PERMISSION_GRANTED;
            appendLog(granted ? "已获得存储权限"
                    : "未获得存储权限；Android 10 以上仍可通过系统相册保存");
        }
    }

    // ---------------- 顺序守卫 / 状态机 ----------------

    /** 切换阶段并刷新全部控件（可从后台线程调用）。 */
    private void setPhase(final UiState.Phase target) {
        if (UiState.canTransition(phase, target)) {
            phase = target;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                applyState();
            }
        });
    }

    /** 动作守卫：拒绝时给 toast + 运行日志，避免「点了没反应」的困惑。 */
    private boolean guardAction(UiState.Action action) {
        String reject = UiState.guard(phase, action,
                etInput.getText().toString().trim().length() > 0, anyChecked());
        if (reject != null) {
            toast(reject);
            appendLog("顺序守卫：" + reject);
            return false;
        }
        return true;
    }

    private boolean anyChecked() {
        for (MediaItem m : items) {
            if (m.checked) {
                return true;
            }
        }
        return false;
    }

    /** 单一入口：所有按钮、输入框、步骤条、chip 的可用态都由 phase 推导。 */
    private void applyState() {
        if (btnParse == null || palette == null) {
            return;
        }
        final Palette p = palette;
        boolean hasInput = etInput.getText().toString().trim().length() > 0;
        boolean hasChecked = anyChecked();
        boolean canParse = UiState.guard(phase, UiState.Action.PARSE,
                hasInput, hasChecked) == null;
        boolean canDownload = UiState.guard(phase, UiState.Action.DOWNLOAD,
                hasInput, hasChecked) == null;
        boolean editable = UiState.canEditSelection(phase);
        float pillH = dp(56);

        setButtonState(btnParse, canParse,
                Shapes.ripplePill(p.surfaceHigh, p.ripple, pillH), p.textPrimary);
        setButtonState(btnDownload, canDownload,
                Shapes.ripplePill(p.accent, p.ripple, pillH), p.onAccent);

        boolean inputEnabled = !UiState.isBusy(phase);
        etInput.setEnabled(inputEnabled);
        etCookie.setEnabled(inputEnabled);
        etInput.setAlpha(inputEnabled ? 1f : 0.6f);
        etCookie.setAlpha(inputEnabled ? 1f : 0.6f);
        // 清空按钮即使在忙碌态也可用：它是「中断并回到 IDLE」的合法动作
        btnClearInput.setEnabled(true);
        btnClearInput.setAlpha(hasInput ? 1f : 0.6f);

        for (int i = 0; i < 3; i++) {
            chips[i].setEnabled(editable);
            chips[i].setAlpha(editable ? 1f : 0.5f);
        }
        grid.setEnabled(editable);
        grid.setAlpha(editable ? 1f : 0.78f);
        applyChipStyles();

        int active = UiState.stepIndex(phase);
        float stepH = dp(40);
        for (int i = 0; i < 3; i++) {
            boolean on = phase != UiState.Phase.IDLE && i == active;
            steps[i].setBackground(on
                    ? Shapes.pill(p.accentContainer, stepH)
                    : Shapes.pill(p.surfaceVariant, stepH));
            steps[i].setTextColor(on ? p.accent : p.textSecondary);
            steps[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        tvPhaseHint.setText(UiState.phaseHint(phase));
    }

    private void setButtonState(Button b, boolean on,
                                android.graphics.drawable.Drawable enabledBg,
                                int enabledText) {
        b.setEnabled(on);
        if (on) {
            b.setBackground(enabledBg);
            b.setTextColor(enabledText);
            b.setAlpha(1f);
        } else {
            // M3 disabled 态：淡容器 + 次级文字 + 整体降透明度
            b.setBackground(Shapes.ripplePillOutline(palette.surfaceVariant,
                    palette.outline, palette.ripple, dp(56), dp(1)));
            b.setTextColor(palette.textSecondary);
            b.setAlpha(0.45f);
        }
    }

    private void appendLog(final String s) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                tvLog.append(s + "\n");
                scroll.post(new Runnable() {
                    @Override
                    public void run() {
                        scroll.fullScroll(View.FOCUS_DOWN);
                    }
                });
            }
        });
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private static String seq(MediaItem m) {
        String s = m.label.replaceAll("[^0-9]", "");
        return s.length() == 0 ? "01" : (s.length() < 2 ? "0" + s : s);
    }

    private static String hash8(String s) {
        int h = s == null ? 0 : s.hashCode();
        char[] hex = "0123456789abcdef".toCharArray();
        char[] out = new char[8];
        for (int i = 7; i >= 0; i--) {
            out[i] = hex[h & 0xf];
            h >>>= 4;
        }
        return new String(out);
    }

    private static String two(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    private static String safe(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length() && sb.length() < 40; i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                sb.append(c);
            } else {
                sb.append('_');
            }
        }
        return sb.length() == 0 ? "weibo" : sb.toString();
    }

    private static String brief(Exception e) {
        String m = e == null ? null : e.getMessage();
        return m == null || m.length() == 0 ? "未知错误" : m;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelPendingHistoryOpen();
        if (historyDialog != null) {
            historyDialog.dismiss();
            historyDialog = null;
        }
        if (thumbs != null) {
            thumbs.shutdown();
        }
        pool.shutdownNow();
    }
}
