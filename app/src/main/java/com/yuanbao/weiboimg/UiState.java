package com.yuanbao.weiboimg;

/**
 * UI 顺序守卫：把「① 解析预览 → ② 勾选媒体 → ③ 下载选中项」固化成状态机。
 *
 * 不依赖 Android 类，便于本地单测。按钮的可用态、点击拦截、拒绝提示全部从这里推导，
 * 避免各处散落 if (busy) 造成状态漂移。
 */
public final class UiState {

    /** 阶段。IDLE/READY 是稳定态，PARSING/DOWNLOADING 是进行态。 */
    public enum Phase {
        IDLE,          // 未解析（或已清空 / 失败）
        PARSING,       // 正在解析
        READY,         // 有解析结果，可勾选、可下载
        DOWNLOADING    // 正在下载
    }

    /** 用户动作。 */
    public enum Action {
        PARSE,         // ① 解析预览
        DOWNLOAD,      // ③ 下载选中项
        FILTER,        // ② 三个筛选 chip
        PICK_ITEM,     // ② 单个缩略图复选框
        CLEAR,         // 清空地址（允许中断进行态）
        MENU           // 抽屉菜单（随时可用）
    }

    private UiState() {
    }

    /** 进行态：输入框禁用，两个主按钮守卫拦下乱序操作。 */
    public static boolean isBusy(Phase p) {
        return p == Phase.PARSING || p == Phase.DOWNLOADING;
    }

    /** 只有 READY 才能改勾选（解析中/下载中/未解析都不允许）。 */
    public static boolean canEditSelection(Phase p) {
        return p == Phase.READY;
    }

    /** 三步指引条里当前高亮哪一步（0-based）。 */
    public static int stepIndex(Phase p) {
        switch (p) {
            case PARSING:
                return 0;
            case READY:
                return 1;
            case DOWNLOADING:
                return 2;
            case IDLE:
            default:
                return 0;
        }
    }

    /** 阶段提示文案，写进使用指引，属于指引文字而非装饰。 */
    public static String phaseHint(Phase p) {
        switch (p) {
            case PARSING:
                return "正在解析，请稍候";
            case READY:
                return "勾选需要的媒体，再点 ③ 下载";
            case DOWNLOADING:
                return "正在下载，请稍候";
            case IDLE:
            default:
                return "等待 ① 解析预览";
        }
    }

    /**
     * 合法状态转换。同阶段视为幂等刷新；任意阶段都可回到 IDLE（清空 / 失败 / 重置）。
     */
    public static boolean canTransition(Phase from, Phase to) {
        if (from == null || to == null) {
            return false;
        }
        if (from == to || to == Phase.IDLE) {
            return true;
        }
        switch (from) {
            case IDLE:
                return to == Phase.PARSING;
            case PARSING:
                return to == Phase.READY;
            case READY:
                return to == Phase.PARSING || to == Phase.DOWNLOADING;
            case DOWNLOADING:
                return to == Phase.READY;
            default:
                return false;
        }
    }

    /**
     * 动作守卫：返回 null 表示放行，否则返回给用户看的拒绝原因（toast / 日志）。
     * 顺序语义由 phase 保证，条件语义由 hasInput / hasChecked 保证。
     */
    public static String guard(Phase phase, Action action,
                               boolean hasInput, boolean hasChecked) {
        if (phase == null || action == null) {
            return "状态异常，请重试";
        }
        switch (action) {
            case MENU:
            case CLEAR:
                return null;
            case PARSE:
                if (phase == Phase.PARSING || phase == Phase.DOWNLOADING) {
                    return "正在忙，请稍候";
                }
                return hasInput ? null : "请先粘贴微博链接或 ID";
            case DOWNLOAD:
                if (phase == Phase.IDLE) {
                    return "请先点 ① 解析预览";
                }
                if (phase == Phase.PARSING) {
                    return "解析进行中，请稍候";
                }
                if (phase == Phase.DOWNLOADING) {
                    return "下载进行中，请稍候";
                }
                return hasChecked ? null : "还没有勾选任何媒体";
            case FILTER:
            case PICK_ITEM:
                if (phase == Phase.PARSING || phase == Phase.DOWNLOADING) {
                    return "正在忙，请稍候";
                }
                return phase == Phase.READY ? null : "请先点 ① 解析预览";
            default:
                return "未知操作";
        }
    }
}
