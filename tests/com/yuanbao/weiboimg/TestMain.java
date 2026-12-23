package com.yuanbao.weiboimg;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

public class TestMain {
    public static void main(String[] args) throws Exception {
        testH5LivePhoto();
        testPcPicInfos();
        testPlaybackList();
        testMergeDedup();
        testIdsAndUrls();
        testHls();
        testIdentityNormalize();
        testDuplicateAcrossInterfaces();
        testDifferentImagesNotMerged();
        testVideoDedupAcrossInterfaces();
        testRootLiveMerged();
        testAuthorExtract();
        testFolderPaths();
        testNightModeAndDrawer();
        testSystemColorDerived();
        testM3ExpressiveTokens();
        testProgressFraction();
        testProgressText();
        testStatusDate();
        testHistoryLogic();
        testHistoryFirstLast();
        testClearResetsPreview();
        testDrawerSpacingAndEdgeSwipe();
        testUiStateMachine();
        System.out.println("ALL OK");
    }

    static void testH5LivePhoto() throws Exception {
        String json = "{\"ok\":1,\"data\":{\"pics\":["
                + "{\"pid\":\"lpA\",\"type\":\"livephoto\","
                + "\"large\":{\"url\":\"https://wx1.sinaimg.cn/large/lpA.jpg\"},"
                + "\"thumbnail\":{\"url\":\"https://wx1.sinaimg.cn/wap180/lpA.jpg\"},"
                + "\"videoSrc\":\"https://video.weibo.com/media/play?livephoto=lpA.mov\"},"
                + "{\"pid\":\"pB\",\"large\":{\"url\":\"https://wx2.sinaimg.cn/orj360/pB.png\"}}"
                + "]}}";
        LinkedHashMap<String, MediaItem> m = new LinkedHashMap<String, MediaItem>();
        WeiboClient.parseInto(json, true, m);
        List<MediaItem> l = new ArrayList<MediaItem>(m.values());
        System.out.println("H5 live = " + describe(l));
        check(l.size() == 3, "h5 3 items");
        check(count(l, MediaItem.IMAGE) == 2, "h5 2 images");
        check(count(l, MediaItem.LIVE) == 1, "h5 1 live");
        MediaItem live = find(l, MediaItem.LIVE);
        check(live.urls.get(0).contains("video.weibo.com/media/play"), "live videoSrc");
        check("wap180".equals(thumbSpec(live.thumbUrl)), "live thumb");
        check(find(l, MediaItem.IMAGE).urls.get(0).contains("/large/"), "image large");
    }

    static void testPcPicInfos() throws Exception {
        String json = "{\"pic_ids\":[\"p1\"],\"pic_infos\":{\"p1\":{"
                + "\"large\":{\"url\":\"https://wx1.sinaimg.cn/mw690/p1.jpg\"},"
                + "\"thumbnail\":{\"url\":\"https://wx1.sinaimg.cn/wap180/p1.jpg\"},"
                + "\"video\":{\"url\":\"https://livephoto.us.sinaimg.cn/original/p1.mov\"}"
                + "}}}";
        LinkedHashMap<String, MediaItem> m = new LinkedHashMap<String, MediaItem>();
        WeiboClient.parseInto(json, false, m);
        List<MediaItem> l = new ArrayList<MediaItem>(m.values());
        System.out.println("PC video = " + describe(l));
        check(l.size() == 2, "pc 2 items");
        check(count(l, MediaItem.LIVE) == 1, "pc live from pic_infos.video");
        check(find(l, MediaItem.IMAGE).urls.get(0).contains("/large/"), "pc mw690->large");
    }

    static void testPlaybackList() throws Exception {
        String json = "{\"page_info\":{\"page_id\":\"v1\",\"object_type\":\"video\","
                + "\"page_pic\":{\"url\":\"https://wx1.sinaimg.cn/orj480/cover.jpg\"},"
                + "\"media_info\":{\"playback_list\":["
                + "{\"play_info\":{\"url\":\"https://a.com/low.mp4?label=360p\","
                + "\"width\":\"640\",\"height\":\"360\",\"mime\":\"video/mp4\"}},"
                + "{\"play_info\":{\"url\":\"https://a.com/high.mp4?label=1080p\","
                + "\"width\":\"1920\",\"height\":\"1080\",\"mime\":\"video/mp4\"}},"
                + "{\"play_info\":{\"url\":\"https://a.com/hls.m3u8\","
                + "\"mime\":\"application/x-mpegURL\"}}]}}}";
        LinkedHashMap<String, MediaItem> m = new LinkedHashMap<String, MediaItem>();
        WeiboClient.parseInto(json, false, m);
        List<MediaItem> l = new ArrayList<MediaItem>(m.values());
        System.out.println("VIDEO = " + describe(l));
        check(l.size() == 1, "video 1 item");
        MediaItem v = l.get(0);
        check(v.type == MediaItem.VIDEO, "video type");
        check(v.urls.get(0).contains("high.mp4"), "pick 1080p first");
        check(v.urls.get(v.urls.size() - 1).contains(".m3u8"), "m3u8 last");
        check("mp4".equals(v.ext), "video ext mp4");
        check(v.thumbUrl.contains("wap180"), "video cover thumb");
    }

    static void testMergeDedup() throws Exception {
        LinkedHashMap<String, MediaItem> m = new LinkedHashMap<String, MediaItem>();
        String a = "{\"ok\":1,\"data\":{\"pics\":[{\"pid\":\"same\","
                + "\"large\":{\"url\":\"https://wx1.sinaimg.cn/large/same.jpg\"},"
                + "\"type\":\"livephoto\",\"videoSrc\":\"https://video.weibo.com/media/play?livephoto=same.mov\"}]}}";
        String b = "{\"pic_ids\":[\"same\"],\"pic_infos\":{\"same\":{"
                + "\"large\":{\"url\":\"https://wx1.sinaimg.cn/large/same.jpg\"},"
                + "\"video\":{\"url\":\"https://video.weibo.com/media/play?livephoto=same.mov\"}}}}";
        WeiboClient.parseInto(a, true, m);
        WeiboClient.parseInto(b, false, m);
        System.out.println("MERGE = " + describe(new ArrayList<MediaItem>(m.values())));
        check(m.size() == 2, "merge dedup 2 items");
    }

    static void testIdsAndUrls() {
        check("RnRkOFe9Z".equals(WeiboClient.extractId(
                "https://weibo.com/1234567890/RnRkOFe9Z?refer_flag=1001030103_")), "id url");
        check("5123456789012345".equals(WeiboClient.extractId(
                "https://m.weibo.cn/detail/5123456789012345")), "id h5");
        check("5123456789012345".equals(WeiboClient.extractId(" 5123456789012345 ")), "id plain");
        check("https://x.com/a.jpg?x=1%2C2".equals(
                Net.normalize("http://x.com/a.jpg?x=1,2")), "normalize comma+https");
        check("https://x.com/d/b.mov".equals(
                Net.resolve("https://x.com/p/a.m3u8", "../d/b.mov")), "resolve relative");
        check(WeiboClient.smallOf("https://wx1.sinaimg.cn/large/a.jpg")
                .contains("/wap180/"), "smallOf");
        List<String> c = ImageFetcher.candidates("https://wx1.sinaimg.cn/mw690/a.jpg?x=1,2");
        check(c.get(0).contains("/original/"), "orig first");
        check(c.contains("https://wx1.sinaimg.cn/large/a.jpg?x=1%2C2"), "large fallback");
    }

    static void testHls() {
        String master = "#EXTM3U\n"
                + "#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360\nlow.m3u8\n"
                + "#EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1920x1080\nhigh.m3u8\n";
        check("https://x.com/hls/high.m3u8".equals(
                VideoFetcher.pickVariant(master, "https://x.com/hls/master.m3u8")),
                "pick highest bandwidth");
        String media = "#EXTM3U\n#EXTINF:4.0,\nseg0.ts\n#EXTINF:4.0,\nseg1.ts\n"
                + "#EXT-X-ENDLIST\n";
        List<String> segs = VideoFetcher.segments(media, "https://x.com/hls/list.m3u8");
        System.out.println("HLS segs = " + segs);
        check(segs.size() == 2, "2 segments");
        check(segs.get(1).equals("https://x.com/hls/seg1.ts"), "segment resolve");
    }

    // ---------- 重复图片回归 ----------

    /** 同一 pid 经不同域名、规格、扩展名、大小写应归一到同一个身份。 */
    static void testIdentityNormalize() {
        String[] urls = {
                "https://wx1.sinaimg.cn/large/SamePid.jpg",
                "https://wx3.sinaimg.cn/mw690/SamePid.png",
                "https://tvax2.sinaimg.cn/original/SamePid.webp?x=1",
                "https://wx4.sinaimg.cn/crop.0.0.640.640.640/SamePid.gif"
        };
        String base = WeiboClient.identity(urls[0], null);
        System.out.println("IDENTITY = " + base);
        check("samepid".equals(base), "identity lowercase pid");
        for (String u : urls) {
            check(base.equals(WeiboClient.identity(u, null)), "same identity: " + u);
        }
        check("samepid".equals(WeiboClient.identity(null, "SamePid")), "pid fallback");
        check(!"samepid".equals(WeiboClient.identity(
                "https://wx1.sinaimg.cn/large/other.jpg", null)), "different image");
    }

    /**
     * 复现「偶尔重复」：H5 给的 pid 与 PC pic_ids 形态不同、转发层级又重复一遍、
     * 还有纯字符串 URL 形态，同一步里全部落在同一张图上。
     */
    static void testDuplicateAcrossInterfaces() throws Exception {
        LinkedHashMap<String, MediaItem> m = new LinkedHashMap<String, MediaItem>();
        // H5：pid 与 URL 文件名不一致（旧代码会用它当 key）
        String h5 = "{\"ok\":1,\"data\":{"
                + "\"pics\":[{\"pid\":\"ABC_999\","
                + "\"large\":{\"url\":\"https://wx1.sinaimg.cn/large/SamePid.jpg\"}},"
                + "\"https://wx2.sinaimg.cn/original/SamePid.png?x=1\"],"
                + "\"retweeted_status\":{\"pic_ids\":[\"samePid\"],\"pic_infos\":{"
                + "\"samePid\":{\"large\":{\"url\":"
                + "\"https://tvax3.sinaimg.cn/mw690/SamePid.webp\"}}}}}}";
        // PC：pic_ids 是纯 pid
        String pc = "{\"pic_ids\":[\"SamePid\"],\"pic_infos\":{\"SamePid\":{"
                + "\"large\":{\"url\":\"https://wx4.sinaimg.cn/large/SamePid.jpg\"}}}}";
        WeiboClient.parseInto(h5, true, m);
        WeiboClient.parseInto(pc, false, m);
        List<MediaItem> l = WeiboClient.dedupByImageUrl(new ArrayList<MediaItem>(m.values()));
        System.out.println("DUP = " + describe(l));
        check(count(l, MediaItem.IMAGE) == 1, "same image deduped to 1");
        check(l.size() == 1, "no extra items");
    }

    /** 去重不能误伤：两张不同图片必须都保留。 */
    static void testDifferentImagesNotMerged() throws Exception {
        LinkedHashMap<String, MediaItem> m = new LinkedHashMap<String, MediaItem>();
        String h5 = "{\"ok\":1,\"data\":{\"pics\":["
                + "{\"pid\":\"X1\",\"large\":{\"url\":\"https://wx1.sinaimg.cn/large/picAAA.jpg\"}},"
                + "{\"pid\":\"X2\",\"large\":{\"url\":\"https://wx1.sinaimg.cn/large/picBBB.jpg\"}}"
                + "]}}";
        String pc = "{\"pic_ids\":[\"picAAA\",\"picBBB\"],\"pic_infos\":{"
                + "\"picAAA\":{\"large\":{\"url\":\"https://wx2.sinaimg.cn/mw690/picAAA.png\"}},"
                + "\"picBBB\":{\"large\":{\"url\":\"https://wx2.sinaimg.cn/mw690/picBBB.png\"}}}}";
        WeiboClient.parseInto(h5, true, m);
        WeiboClient.parseInto(pc, false, m);
        List<MediaItem> l = WeiboClient.dedupByImageUrl(new ArrayList<MediaItem>(m.values()));
        System.out.println("DIFF = " + describe(l));
        check(count(l, MediaItem.IMAGE) == 2, "two different images kept");
    }

    /** 两个接口的 page_id 不同但 object_id 相同，视频只应出现一项且候选合并。 */
    static void testVideoDedupAcrossInterfaces() throws Exception {
        LinkedHashMap<String, MediaItem> m = new LinkedHashMap<String, MediaItem>();
        String h5 = "{\"ok\":1,\"data\":{\"page_info\":{\"object_id\":\"1034:FID1\","
                + "\"page_id\":\"P_H5\",\"media_info\":{\"playback_list\":["
                + "{\"play_info\":{\"url\":\"https://a.com/base.mp4\"}}]}}}}";
        String pc = "{\"page_info\":{\"object_id\":\"1034:FID1\",\"page_id\":\"P_PC\","
                + "\"media_info\":{\"playback_list\":["
                + "{\"play_info\":{\"url\":\"https://a.com/high.mp4?label=1080p\"}}]}}}";
        WeiboClient.parseInto(h5, true, m);
        WeiboClient.parseInto(pc, false, m);
        List<MediaItem> l = new ArrayList<MediaItem>(m.values());
        System.out.println("VID DUP = " + describe(l));
        check(count(l, MediaItem.VIDEO) == 1, "one video item");
        check(find(l, MediaItem.VIDEO).urls.size() == 2, "video candidates merged");
    }

    /** 根节点 live_photo 与 pics[] 里的实况是同一段视频，不应产生两个动态视频项。 */
    static void testRootLiveMerged() throws Exception {
        LinkedHashMap<String, MediaItem> m = new LinkedHashMap<String, MediaItem>();
        String h5 = "{\"ok\":1,\"data\":{\"pics\":[{"
                + "\"pid\":\"L1\",\"type\":\"livephoto\","
                + "\"large\":{\"url\":\"https://wx1.sinaimg.cn/large/L1.jpg\"},"
                + "\"videoSrc\":\"https://video.weibo.com/media/play?livephoto=L1.mov\"}],"
                + "\"live_photo\":[{\"videoSrc\":"
                + "\"https://video.weibo.com/media/play?livephoto=L1.mov\"}]}}";
        WeiboClient.parseInto(h5, true, m);
        List<MediaItem> l = new ArrayList<MediaItem>(m.values());
        System.out.println("ROOT LIVE = " + describe(l));
        check(count(l, MediaItem.LIVE) == 1, "one live video item");
        check(count(l, MediaItem.IMAGE) == 1, "one static image");
    }

    // ---------- v2.2 博主名目录回归 ----------

    static void testAuthorExtract() {
        String h5 = "{\"ok\":1,\"data\":{\"user\":{\"screen_name\":\"摄影阿泽\"},"
                + "\"pics\":[{\"pid\":\"p1\",\"large\":{"
                + "\"url\":\"https://wx1.sinaimg.cn/large/p1.jpg\"}}]}}";
        check("摄影阿泽".equals(WeiboClient.extractAuthor(h5, true)), "h5 author");

        String pc = "{\"user\":{\"name\":\"张三\"},\"pic_ids\":[\"p1\"]}";
        check("张三".equals(WeiboClient.extractAuthor(pc, false)), "pc author name fallback");

        String rt = "{\"ok\":1,\"data\":{\"retweeted_status\":{"
                + "\"user\":{\"screen_name\":\"原博主\"}}}}";
        check("原博主".equals(WeiboClient.extractAuthor(rt, true)), "retweet author fallback");

        check(WeiboClient.extractAuthor("{\"ok\":1,\"data\":{}}", true) == null,
                "no author returns null");
        System.out.println("AUTHOR = " + WeiboClient.extractAuthor(h5, true));
    }

    static void testFolderPaths() {
        // 清洗：路径分隔符、冒号、控制字符、首尾点空格
        check("阿泽_摄影".equals(FileSaver.folderName("阿泽/摄影")), "slash replaced");
        check("A_B".equals(FileSaver.folderName("A:B")), "colon replaced");
        check("name".equals(FileSaver.folderName(" ..name. ")), "trim dots and spaces");
        check(FileSaver.FALLBACK_AUTHOR.equals(FileSaver.folderName("")), "empty fallback");
        check(FileSaver.FALLBACK_AUTHOR.equals(FileSaver.folderName(null)), "null fallback");
        check(FileSaver.FALLBACK_AUTHOR.equals(FileSaver.folderName("..")), "dotdot fallback");
        check("中文博主".equals(FileSaver.folderName("中文博主")), "chinese kept");
        StringBuilder longName = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            longName.append('a');
        }
        check(FileSaver.folderName(longName.toString()).length() <= 60, "length capped");

        String img = FileSaver.relativePath("摄影阿泽", false);
        String vid = FileSaver.relativePath("摄影阿泽", true);
        System.out.println("IMG DIR = " + img);
        System.out.println("VID DIR = " + vid);
        check(img.equals("DCIM/WeiboOrig/摄影阿泽/图片"), "image relative path");
        check(vid.equals("DCIM/WeiboOrig/摄影阿泽/视频"), "video relative path");
        check(img.substring(0, img.lastIndexOf('/'))
                .equals(vid.substring(0, vid.lastIndexOf('/'))),
                "image and video under same author folder");

        // 关键：新路径绝不能落到旧版目录，否则会覆盖已保存内容
        check(!img.contains("Pictures") && !vid.contains("Movies"), "no legacy roots");
        check(!img.contains("5123456789012345") && !vid.contains("5123456789012345"),
                "no weibo-id folder");
        check(FileSaver.describePath("摄影阿泽", false, "a.jpg").contains("图片"),
                "describe image path");
    }

    // ---------- v2.3 深色模式 / 抽屉几何回归 ----------

    static void testNightModeAndDrawer() {
        // Configuration.UI_MODE_NIGHT_YES = 0x20, NO = 0x10, MASK = 0x30
        check(UiLogic.isNight(0x20), "night yes");
        check(UiLogic.isNight(0x21 | 0x20), "night with other flags");
        check(!UiLogic.isNight(0x10), "night no");
        check(!UiLogic.isNight(0x00), "night undefined treated as light");

        // 手机 360dp 宽 / 3x：360dp=1080px，320dp=960px，留 56dp=168px → 912px
        int w = UiLogic.drawerWidthPx(1080, 3f);
        System.out.println("DRAWER WIDTH = " + w + "px");
        check(w == 1080 - 168, "drawer leaves 56dp content edge");
        check(UiLogic.drawerWidthPx(3200, 3f) == 1080, "drawer capped at 360dp");

        check(UiLogic.clampTranslation(10f, 900) == 0f, "clamp upper");
        check(UiLogic.clampTranslation(-2000f, 900) == -900f, "clamp lower");
        check(UiLogic.clampTranslation(-450f, 900) == -450f, "clamp middle");

        check(UiLogic.scrimProgress(-900f, 900) == 0f, "scrim closed");
        check(UiLogic.scrimProgress(0f, 900) == 1f, "scrim open");
        check(Math.abs(UiLogic.scrimProgress(-450f, 900) - 0.5f) < 0.001f,
                "scrim half");

        // 位置过半 → 开；快速右滑 → 开；快速左滑 → 关
        check(UiLogic.shouldOpen(-200f, 900, 10f), "position opens");
        check(!UiLogic.shouldOpen(-800f, 900, -10f), "position closes");
        check(UiLogic.shouldOpen(-700f, 900, 400f), "fast right swipe opens");
        check(!UiLogic.shouldOpen(-200f, 900, -400f), "fast left swipe closes");
    }

    // ---------- v2.4 跟随系统色调回归 ----------

    static void testSystemColorDerived() {
        // 强调色上的文字按亮度自动取黑/白，不再为每种系统色硬编码一组前景色
        check(UiLogic.contrastOn(0xFF6200EE) == 0xFFFFFFFF, "deep purple -> white");
        check(UiLogic.contrastOn(0xFFB39DDB) == 0xFF121212, "light purple -> dark");
        check(UiLogic.contrastOn(0xFFD32F2F) == 0xFFFFFFFF, "red -> white");
        check(UiLogic.contrastOn(0xFFFFFFFF) == 0xFF121212, "white -> dark");
        check(UiLogic.contrastOn(0xFF121212) == 0xFFFFFFFF, "dark -> white");

        // 占位/分隔线由系统背景与系统文字按低比例派生，色相不变
        int light = UiLogic.blend(0xFFFAFAFA, 0xFF212121, 0.10f);
        int dark = UiLogic.blend(0xFF121212, 0xFFFFFFFF, 0.10f);
        System.out.println("PLACEHOLDER light=" + Integer.toHexString(light)
                + " dark=" + Integer.toHexString(dark));
        check(((light >> 16) & 0xff) < 0xFA && ((light >> 16) & 0xff) > 0xD0,
                "light placeholder slightly darker than bg");
        check(((dark >> 16) & 0xff) > 0x12 && ((dark >> 16) & 0xff) < 0x40,
                "dark placeholder slightly lighter than bg");
        check(UiLogic.blend(0xFF112233, 0xFF445566, 0f) == 0xFF112233, "blend f=0");
        check(UiLogic.blend(0xFF112233, 0xFF445566, 1f) == 0xFF445566, "blend f=1");
        check(UiLogic.blend(0xFF112233, 0xFF445566, 5f) == 0xFF445566, "blend clamped");
    }

    // ---------- v2.5 Android 17 / M3 Expressive 回归 ----------

    static void testM3ExpressiveTokens() {
        // 模态抽屉规范：360dp 上限、56dp 留边、56dp 高全圆角 active indicator
        check(UiLogic.DRAWER_MAX_DP == 360, "drawer 360dp cap");
        check(UiLogic.DRAWER_EDGE_DP == 56, "56dp content edge");
        check(UiLogic.ACTIVE_ITEM_HEIGHT_DP == 56, "active item 56dp");
        check(UiLogic.ACTIVE_ITEM_RADIUS_DP == 28, "active item full round");
        check(UiLogic.CARD_RADIUS_DP == 28, "expressive card radius");
        check(UiLogic.TOUCH_TARGET_DP == 48, "48dp touch target");
        check(UiLogic.OPEN_DURATION_MS == 300 && UiLogic.CLOSE_DURATION_MS == 250,
                "emphasized open/close durations");

        // 抽屉只圆结束边：右上/右下有值，左上/左下为 0
        float[] radii = UiLogic.endCornerRadii(28f);
        System.out.println("END RADII = " + java.util.Arrays.toString(radii));
        check(radii.length == 8, "8 corner values");
        check(radii[0] == 0f && radii[1] == 0f, "top-left square");
        check(radii[2] == 28f && radii[3] == 28f, "top-right round");
        check(radii[4] == 28f && radii[5] == 28f, "bottom-right round");
        check(radii[6] == 0f && radii[7] == 0f, "bottom-left square");

        // 360dp 屏（1080px @3x）抽屉实际 304dp = 912px
        check(UiLogic.drawerWidthPx(1080, 3f) == 912, "360dp screen leaves 56dp");
        check(UiLogic.drawerWidthPx(4000, 3f) == 1080, "wide screen caps at 360dp");
    }

    // ---------- v2.6 总进度条回归 ----------

    static void testProgressFraction() {
        check(UiLogic.clamp01(-1f) == 0f && UiLogic.clamp01(2f) == 1f
                && UiLogic.clamp01(0.42f) == 0.42f, "clamp01");
        check(UiLogic.progressFraction(0, 5) == 0f, "0 of 5");
        check(UiLogic.progressFraction(2, 5) == 0.4f, "2 of 5");
        check(UiLogic.progressFraction(5, 5) == 1f, "5 of 5");
        check(UiLogic.progressFraction(9, 5) == 1f, "over-complete clamped");
        check(UiLogic.progressFraction(0, 0) == 0f, "zero total");
        check(UiLogic.progressFraction(-3, 5) == 0f, "negative clamped");
        System.out.println("PROGRESS 3/8 = " + UiLogic.progressFraction(3, 8));
    }

    // ---------- v2.7 进度文字提示回归 ----------

    static void testProgressText() {
        // 用户要的样例：第1/6张
        check("第1/6张".equals(UiLogic.progressText(0, 6, "张")), "first of 6 zhang");
        check("第3/6张".equals(UiLogic.progressText(2, 6, "张")), "third of 6 zhang");
        check("第6/6张".equals(UiLogic.progressText(6, 6, "张")), "complete of 6 zhang");
        check("第6/6张".equals(UiLogic.progressText(99, 6, "张")), "over clamped");
        check("第2/5项".equals(UiLogic.progressText(1, 5, "项")), "mixed uses xiang");
        check("第1/1项".equals(UiLogic.progressText(0, 1, null)), "null unit fallback");
        check("待命".equals(UiLogic.progressText(0, 0, "张")), "zero total is idle");
        check("待命".equals(UiLogic.progressText(0, -3, "张")), "negative total is idle");
        System.out.println("PROGRESS TEXT = " + UiLogic.progressText(0, 6, "张"));
    }

    // ---------- v2.8 微博日期 / 历史记录回归 ----------

    static void testStatusDate() throws Exception {
        check("2025-01-02 12:34".equals(
                WeiboClient.normalizeStatusDate("2025-1-2 12:34:56")), "iso datetime");
        check("2025-01-02".equals(
                WeiboClient.normalizeStatusDate("2025-1-2")), "iso date");
        check("2025-01-02 12:34".equals(WeiboClient.normalizeStatusDate(
                "Thu Jan 02 12:34:56 +0800 2025")), "PC english created_at");
        check("01-02 09:05".equals(
                WeiboClient.normalizeStatusDate("1-2 9:05")), "H5 year-less");
        check("刚刚".equals(WeiboClient.normalizeStatusDate("  刚刚  ")), "relative kept");
        check(WeiboClient.normalizeStatusDate(null) == null, "null date");
        check(WeiboClient.normalizeStatusDate("   ") == null, "blank date");

        String h5 = "{\"ok\":1,\"data\":{\"created_at\":\"2小时前\"}}";
        String pc = "{\"created_at\":\"Thu Jan 02 12:34:56 +0800 2025\"}";
        check("2小时前".equals(WeiboClient.extractStatusDate(h5, true)), "h5 relative");
        check("2025-01-02 12:34".equals(WeiboClient.extractStatusDate(pc, false)),
                "pc absolute");
        check("2025-01-02 12:34".equals(WeiboClient.preferAbsoluteDate(
                WeiboClient.extractStatusDate(h5, true),
                WeiboClient.extractStatusDate(pc, false))), "absolute preferred");
        String rt = "{\"ok\":1,\"data\":{\"retweeted_status\":"
                + "{\"created_at\":\"2024-12-31 23:10:00\"}}}";
        check("2024-12-31 23:10".equals(WeiboClient.extractStatusDate(rt, true)),
                "retweet fallback date");
        System.out.println("STATUS DATE = "
                + WeiboClient.extractStatusDate(pc, false));
    }

    static void testHistoryLogic() {
        // 地址规范化
        check(HistoryLogic.normalizeUrl(
                "https://weibo.com/123/RnRk", "RnRk").startsWith("https://"),
                "link kept as-is");
        check("https://m.weibo.cn/detail/5123456789012345".equals(
                HistoryLogic.normalizeUrl("5123456789012345", "5123456789012345")),
                "bare id -> detail url");
        check("https://m.weibo.cn/detail/RnRk".equals(
                HistoryLogic.normalizeUrl("RnRk", "RnRk")), "bid -> detail url");
        check("https://m.weibo.cn/detail/ID1".equals(
                HistoryLogic.normalizeUrl("", "ID1")), "empty raw uses id");

        // 解析日期格式
        String d = HistoryLogic.formatParseDate(1734163200000L);
        System.out.println("PARSE DATE = " + d);
        check(d.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}"), "parse date format");

        // 颜色档位：同博主同色，结果落在合法范围
        int slots = HistoryLogic.COLOR_SLOTS;
        int a = HistoryLogic.colorSlot("摄影阿泽", slots);
        int b = HistoryLogic.colorSlot("摄影阿泽", slots);
        check(a == b && a >= 0 && a < slots, "same author same slot");
        check(HistoryLogic.colorSlot(null, slots) >= 0, "null author safe");
        int[] seen = new int[slots];
        for (int i = 0; i < 40; i++) {
            int s = HistoryLogic.colorSlot("博主" + i, slots);
            check(s >= 0 && s < slots, "slot in range");
            seen[s]++;
        }
        int used = 0;
        for (int n : seen) {
            if (n > 0) {
                used++;
            }
        }
        check(used >= 3, "multiple distinct color slots used");

        // merge：去重、置顶、上限
        HistoryLogic.Record r1 = new HistoryLogic.Record(
                "ID1", "阿泽", "u1", "2025-01-01 10:00", 1000L);
        HistoryLogic.Record r2 = new HistoryLogic.Record(
                "ID2", "小林", "u2", "2025-02-02 11:00", 2000L);
        List<HistoryLogic.Record> l0 = new ArrayList<HistoryLogic.Record>();
        List<HistoryLogic.Record> l1 = HistoryLogic.merge(l0, r1, 10);
        check(l1.size() == 1 && l1.get(0).id.equals("ID1"), "first insert");
        List<HistoryLogic.Record> l2 = HistoryLogic.merge(l1, r2, 10);
        check(l2.size() == 2 && l2.get(0).id.equals("ID2"), "newest on top");
        HistoryLogic.Record r1b = new HistoryLogic.Record(
                "ID1", "阿泽新名", "u1b", "2025-01-01 10:00", 3000L);
        List<HistoryLogic.Record> l3 = HistoryLogic.merge(l2, r1b, 10);
        check(l3.size() == 2, "same id deduped");
        check(l3.get(0).id.equals("ID1") && "阿泽新名".equals(l3.get(0).author),
                "same id updated and moved to top");
        List<HistoryLogic.Record> many = new ArrayList<HistoryLogic.Record>();
        for (int i = 0; i < 12; i++) {
            many.add(new HistoryLogic.Record("X" + i, "A", "u", "d", i));
        }
        check(HistoryLogic.merge(many, r1, 5).size() == 5, "cap to max");
        check(HistoryLogic.merge(l2, null, 10).size() == 2, "null fresh no-op");
        HistoryLogic.Record blank = new HistoryLogic.Record();
        check(HistoryLogic.merge(l2, blank, 10).size() == 2, "blank id no-op");
        System.out.println("HISTORY merge = " + describeHistory(l3));
    }

    static String describeHistory(List<HistoryLogic.Record> l) {
        StringBuilder sb = new StringBuilder("[");
        for (HistoryLogic.Record r : l) {
            sb.append(r.id).append(':').append(r.author).append(' ');
        }
        return sb.append(']').toString();
    }

    // ---------- v2.9 首次/最后解析日期回归 ----------

    static void testHistoryFirstLast() {
        check(HistoryLogic.TAP_WINDOW_MS == 400L, "tap window 400ms");

        // 新记录：首次 = 最后 = 本次解析
        HistoryLogic.Record r1 = new HistoryLogic.Record(
                "ID1", "阿泽", "u1", "2025-01-01 10:00", 1000L);
        check(r1.parseDate.equals(r1.firstParseDate)
                && r1.parseDate.equals(r1.lastParseDate), "fresh first==last");
        check(r1.firstParseMillis == 1000L && r1.lastParseMillis == 1000L,
                "fresh millis");

        // 旧 v2.8 数据（只有 parseDate / parseMillis）自动补出两个日期
        HistoryLogic.Record old = new HistoryLogic.Record();
        old.id = "ID1";
        old.parseDate = "2024-12-01 08:00";
        old.parseMillis = 500L;
        old.ensureDates();
        check("2024-12-01 08:00".equals(old.firstParseDate)
                && "2024-12-01 08:00".equals(old.lastParseDate), "legacy both dates");
        check(old.firstParseMillis == 500L && old.lastParseMillis == 500L,
                "legacy both millis");

        // 同 ID 更新：首次保留历史最早，最后刷新为本次（用真实时间戳，日期文本确实不同）
        long t1 = 1735689600000L; // 2025-01-01
        long t2 = 1735776000000L; // 2025-01-02
        long t3 = 1735862400000L; // 2025-01-03
        List<HistoryLogic.Record> base = new ArrayList<HistoryLogic.Record>();
        HistoryLogic.Record first = new HistoryLogic.Record(
                "ID1", "阿泽", "u1", "2025-01-01 10:00", t1);
        base.add(first);
        HistoryLogic.Record second = new HistoryLogic.Record(
                "ID1", "阿泽", "u1b", "2025-01-01 10:00", t2);
        List<HistoryLogic.Record> l2 = HistoryLogic.merge(base, second, 10);
        check(l2.size() == 1, "same id still deduped");
        HistoryLogic.Record m = l2.get(0);
        check(m.firstParseDate.equals(first.parseDate), "first kept from history");
        check(m.firstParseMillis == t1, "first millis kept");
        check(m.lastParseDate.equals(second.parseDate), "last refreshed");
        check(m.lastParseMillis == t2, "last millis refreshed");
        check(!m.firstParseDate.equals(m.lastParseDate), "first and last differ");
        check(m.parseDate.equals(m.lastParseDate), "compat parseDate = last");

        // 第三次：首次仍是最早，最后继续刷新
        HistoryLogic.Record third = new HistoryLogic.Record(
                "ID1", "阿泽", "u1c", "2025-01-01 10:00", t3);
        List<HistoryLogic.Record> l3 = HistoryLogic.merge(l2, third, 10);
        HistoryLogic.Record n = l3.get(0);
        check(n.firstParseDate.equals(first.parseDate), "first unchanged after 3rd");
        check(n.firstParseMillis == t1, "first millis unchanged");
        check(n.lastParseDate.equals(third.parseDate), "last updated after 3rd");
        check(n.lastParseMillis == t3, "last millis updated after 3rd");
        check(!n.firstParseDate.equals(n.lastParseDate), "still differ after 3rd");

        // 旧数据参与 merge：首次/最后都从 legacy parseDate 起算
        List<HistoryLogic.Record> legacy = new ArrayList<HistoryLogic.Record>();
        legacy.add(old);
        List<HistoryLogic.Record> l4 = HistoryLogic.merge(legacy, third, 10);
        HistoryLogic.Record q = l4.get(0);
        check("2024-12-01 08:00".equals(q.firstParseDate), "legacy first preserved");
        check(q.lastParseDate.equals(third.parseDate), "legacy last refreshed");

        // 不同 ID 互不影响
        HistoryLogic.Record other = new HistoryLogic.Record(
                "ID2", "小林", "u2", "2025-02-02 11:00", 3000L);
        List<HistoryLogic.Record> l5 = HistoryLogic.merge(l3, other, 10);
        check(l5.size() == 2 && l5.get(0).id.equals("ID2")
                && l5.get(1).firstParseDate.equals(first.parseDate),
                "other id does not alter first");
        System.out.println("FIRST/LAST = " + n.firstParseDate + " -> " + n.lastParseDate);
    }

    // ---------- v2.10 清空地址恢复默认回归 ----------

    static void testClearResetsPreview() {
        // 只有「有内容 → 空」触发；初始空、重复空、输入内容都不触发
        check(!UiLogic.shouldResetOnClear(true, true), "initial empty no-op");
        check(!UiLogic.shouldResetOnClear(true, false), "typing no-op");
        check(!UiLogic.shouldResetOnClear(false, false), "still has text no-op");
        check(UiLogic.shouldResetOnClear(false, true), "clear triggers reset");
        // 模拟连续输入 -> 清空 -> 再输入 -> 再清空，两次触发
        boolean wasEmpty = true;
        int triggered = 0;
        boolean[] seq = {true, false, false, true, false, true, true};
        for (boolean nowEmpty : seq) {
            if (UiLogic.shouldResetOnClear(wasEmpty, nowEmpty)) {
                triggered++;
            }
            wasEmpty = nowEmpty;
        }
        check(triggered == 2, "two clears in sequence");
        System.out.println("CLEAR RESET triggers = " + triggered);
    }

    // ---------- v2.11 抽屉位置 / 右滑呼出回归 ----------

    static void testDrawerSpacingAndEdgeSwipe() {
        // 菜单下移与间距：新值都比 v2.10 更宽松
        check(UiLogic.DRAWER_TOP_SPACE_DP == 96 && UiLogic.DRAWER_TOP_SPACE_DP > 12,
                "drawer top space enlarged");
        check(UiLogic.DRAWER_ITEM_GAP_DP == 16 && UiLogic.DRAWER_ITEM_GAP_DP > 0,
                "drawer item gap");
        check(UiLogic.ACTIVE_ITEM_HEIGHT_DP == 56, "M3 item height unchanged");
        int edge = UiLogic.EDGE_SWIPE_WIDTH_DP;
        check(edge == 72 && edge > 24, "edge swipe widened");
        check(UiLogic.EDGE_TOUCH_SLOP_DP == 8 && UiLogic.EDGE_TOUCH_SLOP_DP < 12,
                "edge slop more sensitive");
        check(UiLogic.EDGE_FLING_DP == 24, "fling threshold");

        // 起拖点命中边缘区
        check(UiLogic.isEdgeSwipeStart(0f, edge), "x=0 in edge");
        check(UiLogic.isEdgeSwipeStart(edge - 1f, edge), "x=edge-1 in edge");
        check(UiLogic.isEdgeSwipeStart(edge, edge), "x=edge inclusive");
        check(!UiLogic.isEdgeSwipeStart(edge + 1f, edge), "x=edge+1 out");
        check(!UiLogic.isEdgeSwipeStart(-1f, edge), "negative x out");

        // 水平滑动判定：右滑呼出、左滑关闭都算；垂直滚动与微小位移不算
        check(UiLogic.isHorizontalSwipe(30f, 0f, 8f), "right swipe");
        check(UiLogic.isHorizontalSwipe(-30f, 0f, 8f), "left swipe to close");
        check(!UiLogic.isHorizontalSwipe(30f, 30f, 8f), "diagonal rejected");
        check(!UiLogic.isHorizontalSwipe(5f, 0f, 8f), "below threshold rejected");
        check(!UiLogic.isHorizontalSwipe(-5f, 0f, 8f), "tiny left rejected");

        // 系统手势排除区：高屏收缩到 maxH 并居中，上下仍留 inset
        int[] r1 = UiLogic.gestureExclusionRect(200, 1000, 600, 100);
        check(r1[0] == 0 && r1[1] == 200 && r1[2] == 200 && r1[3] == 800,
                "tall screen rect centered 600px");
        check(r1[3] - r1[1] == 600, "max height honored");
        int[] r2 = UiLogic.gestureExclusionRect(200, 200, 600, 100);
        check(r2[1] == 50 && r2[3] == 150, "short screen keeps inset");
        int[] r3 = UiLogic.gestureExclusionRect(0, 1000, 600, 100);
        check(r3[2] == 0 && r3[3] == 0, "zero width no rect");
        int[] r4 = UiLogic.gestureExclusionRect(200, 0, 600, 100);
        check(r4[3] == 0, "zero height no rect");
        System.out.println("EDGE = " + edge + "dp, EXCLUSION = "
                + java.util.Arrays.toString(r1));
    }

    // ---------- v3.0 UI 顺序守卫状态机回归 ----------

    static void testUiStateMachine() {
        UiState.Phase IDLE = UiState.Phase.IDLE;
        UiState.Phase PARSING = UiState.Phase.PARSING;
        UiState.Phase READY = UiState.Phase.READY;
        UiState.Phase DOWNLOADING = UiState.Phase.DOWNLOADING;

        // 合法主流程
        check(UiState.canTransition(IDLE, PARSING), "idle -> parsing");
        check(UiState.canTransition(PARSING, READY), "parsing -> ready");
        check(UiState.canTransition(READY, DOWNLOADING), "ready -> downloading");
        check(UiState.canTransition(DOWNLOADING, READY), "downloading -> ready");
        check(UiState.canTransition(READY, PARSING), "ready -> reparse");
        // 任意阶段可回 IDLE（清空 / 失败 / 重置），同阶段幂等
        for (UiState.Phase p : UiState.Phase.values()) {
            check(UiState.canTransition(p, IDLE), "any -> idle");
            check(UiState.canTransition(p, p), "same phase idempotent");
        }
        // 非法跳跃
        check(!UiState.canTransition(IDLE, READY), "idle cannot jump to ready");
        check(!UiState.canTransition(IDLE, DOWNLOADING), "idle cannot jump to downloading");
        check(!UiState.canTransition(PARSING, DOWNLOADING), "parsing cannot download");
        check(!UiState.canTransition(DOWNLOADING, PARSING), "downloading cannot parse");
        check(UiState.canTransition(PARSING, PARSING), "parsing self ok");
        check(!UiState.canTransition(null, IDLE), "null from rejected");
        check(!UiState.canTransition(IDLE, null), "null to rejected");

        // 进行态 / 可勾选态 / 步骤条
        check(UiState.isBusy(PARSING) && UiState.isBusy(DOWNLOADING), "busy phases");
        check(!UiState.isBusy(IDLE) && !UiState.isBusy(READY), "stable phases");
        check(UiState.canEditSelection(READY), "only ready editable");
        for (UiState.Phase p : new UiState.Phase[]{IDLE, PARSING, DOWNLOADING}) {
            check(!UiState.canEditSelection(p), "phase not editable: " + p);
        }
        check(UiState.stepIndex(IDLE) == 0 && UiState.stepIndex(PARSING) == 0,
                "step 0 for idle/parsing");
        check(UiState.stepIndex(READY) == 1, "step 1 for ready");
        check(UiState.stepIndex(DOWNLOADING) == 2, "step 2 for downloading");
        check(UiState.phaseHint(READY).contains("勾选"), "ready hint");
        check(UiState.phaseHint(IDLE).contains("解析"), "idle hint");

        // ① 解析守卫：无地址、进行态拦下
        check("请先粘贴微博链接或 ID".equals(UiState.guard(
                IDLE, UiState.Action.PARSE, false, false)), "parse needs input");
        check(UiState.guard(IDLE, UiState.Action.PARSE, true, false) == null,
                "idle parse allowed");
        check(UiState.guard(READY, UiState.Action.PARSE, true, true) == null,
                "ready reparse allowed");
        check(UiState.guard(PARSING, UiState.Action.PARSE, true, false) != null,
                "parsing blocks parse");
        check(UiState.guard(DOWNLOADING, UiState.Action.PARSE, true, true) != null,
                "downloading blocks parse");

        // ③ 下载守卫：顺序、忙态、勾选
        check("请先点 ① 解析预览".equals(UiState.guard(
                IDLE, UiState.Action.DOWNLOAD, true, true)), "download needs parse first");
        check("还没有勾选任何媒体".equals(UiState.guard(
                READY, UiState.Action.DOWNLOAD, true, false)), "download needs checked");
        check(UiState.guard(READY, UiState.Action.DOWNLOAD, true, true) == null,
                "ready download allowed");
        check(UiState.guard(PARSING, UiState.Action.DOWNLOAD, true, true) != null,
                "parsing blocks download");
        check(UiState.guard(DOWNLOADING, UiState.Action.DOWNLOAD, true, true) != null,
                "downloading blocks download");

        // ② 勾选守卫：只有 READY
        for (UiState.Action a : new UiState.Action[]{
                UiState.Action.FILTER, UiState.Action.PICK_ITEM}) {
            check(UiState.guard(READY, a, true, true) == null, "ready allows " + a);
            check(UiState.guard(IDLE, a, true, false) != null, "idle blocks " + a);
            check(UiState.guard(PARSING, a, true, false) != null, "parsing blocks " + a);
            check(UiState.guard(DOWNLOADING, a, true, true) != null,
                    "downloading blocks " + a);
        }

        // 清空与菜单随时放行（清空是合法中断动作）
        for (UiState.Phase p : UiState.Phase.values()) {
            check(UiState.guard(p, UiState.Action.CLEAR, false, false) == null,
                    "clear always allowed from " + p);
            check(UiState.guard(p, UiState.Action.MENU, false, false) == null,
                    "menu always allowed from " + p);
        }
        check(UiState.guard(null, UiState.Action.PARSE, true, true) != null,
                "null phase guarded");
        System.out.println("UI STATE = IDLE→PARSING→READY→DOWNLOADING, guards OK");
    }

    // ---- helpers ----
    static String describe(List<MediaItem> l) {
        StringBuilder sb = new StringBuilder("[");
        for (MediaItem m : l) {
            sb.append(m.typeName()).append(':').append(m.key)
                    .append('(').append(m.urls.size()).append("url) ");
        }
        return sb.append(']').toString();
    }

    static int count(List<MediaItem> l, int type) {
        int n = 0;
        for (MediaItem m : l) {
            if (m.type == type) {
                n++;
            }
        }
        return n;
    }

    static MediaItem find(List<MediaItem> l, int type) {
        for (MediaItem m : l) {
            if (m.type == type) {
                return m;
            }
        }
        return null;
    }

    static String thumbSpec(String u) {
        if (u == null) {
            return "";
        }
        return u.contains("wap180") ? "wap180" : u;
    }

    static void check(boolean ok, String name) {
        if (!ok) {
            throw new RuntimeException("FAIL: " + name);
        }
    }
}
