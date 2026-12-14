package com.yuanbao.weiboimg;

import java.util.List;

/** 一条微博里可下载的单个媒体项。 */
public class MediaItem {

    public static final int IMAGE = 0;  // 静态原图
    public static final int LIVE = 1;   // Live Photo 动态视频
    public static final int VIDEO = 2;  // 博文原始视频

    public final int type;
    public final String key;
    /** 由 WeiboClient 在合并去重后统一编号。 */
    public String label;
    public final String thumbUrl;
    /** 下载候选地址，按顺序尝试；图片只有一个，视频可能有多个清晰度。 */
    public final List<String> urls;
    /** 视频首选扩展名（mov / mp4 / ts），图片为空。 */
    public final String ext;
    /** 画质/规格说明，展示在预览角标上。 */
    public final String note;

    public boolean checked = true;

    public MediaItem(int type, String key, String label, String thumbUrl,
                     List<String> urls, String ext, String note) {
        this.type = type;
        this.key = key;
        this.label = label;
        this.thumbUrl = thumbUrl;
        this.urls = urls;
        this.ext = ext;
        this.note = note;
    }

    public String typeName() {
        switch (type) {
            case LIVE:
                return "动态视频";
            case VIDEO:
                return "原始视频";
            default:
                return "图片";
        }
    }
}
