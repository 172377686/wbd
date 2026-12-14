package com.yuanbao.weiboimg;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从一条微博里解析出全部可下载媒体项。
 *
 * 关键点：PC ajax 接口在访客态下 pics 可能为 null、看不到 Live Photo 信息，
 * 而 m.weibo.cn/statuses/show 能返回完整 pics[]（type=livephoto + videoSrc）。
 * 因此两个接口都请求并合并，PC 主要补 pic_infos[].video 与 page_info 视频。
 */
public final class WeiboClient {

    public interface Log {
        void on(String s);
    }

    private static final Pattern SIZE_SEG = Pattern.compile(
            "(?<=/)(?:thumb\\d+|orj\\d+|wap\\d+|square|bmiddle|mw\\d+|large|original|oslarge|woriginal|small|thumbnail)(?=/)");
    private static final Pattern NUM_LABEL = Pattern.compile("(\\d{3,4})[pP]");

    static {
        // m.weibo.cn 未带访客态时会 302 到 visitor.passport，回跳后需带回它下发的 Cookie。
        // 启用标准 CookieManager，让 HttpURLConnection 自动完成这一流程。
        try {
            if (java.net.CookieHandler.getDefault() == null) {
                java.net.CookieManager cm = new java.net.CookieManager();
                cm.setCookiePolicy(java.net.CookiePolicy.ACCEPT_ALL);
                java.net.CookieHandler.setDefault(cm);
            }
        } catch (Throwable ignored) {
        }
    }

    private WeiboClient() {
    }

    /** 从链接 / 纯 ID 中求出微博 ID（数字 mid 或 base62 短码）。 */
    public static String extractId(String raw) {
        String s = raw.trim();
        Matcher idParam = Pattern.compile("(?:\\?|&)id=([A-Za-z0-9]+)").matcher(s);
        if (idParam.find()) {
            return idParam.group(1);
        }
        int q = s.indexOf('?');
        if (q > 0) {
            s = s.substring(0, q);
        }
        int h = s.indexOf('#');
        if (h > 0) {
            s = s.substring(0, h);
        }
        s = s.replace('\\', '/');
        if (s.startsWith("http://") || s.startsWith("https://")) {
            String[] parts = s.split("/");
            for (int i = parts.length - 1; i >= 0; i--) {
                if (parts[i].length() > 0) {
                    return parts[i].trim();
                }
            }
            return "";
        }
        return s.trim();
    }

    /** 一次解析的结果：博主名 + 微博发布日期 + 媒体列表。 */
    public static class ParseResult {
        /** 微博作者昵称（已清洗，可直接当目录名）；取不到时为 null。 */
        public String author;
        /** 微博发布日期（created_at 归一化后的文本，取不到为 null）。 */
        public String statusDate;
        public List<MediaItem> items;
    }

    /** 解析入口：两个接口都试，合并去重，按 图片 → 动态视频 → 原始视频 排序。 */
    public static ParseResult fetchMedia(String id, String cookie, Log log) throws Exception {
        String enc = URLEncoder.encode(id, "UTF-8");
        LinkedHashMap<String, MediaItem> items = new LinkedHashMap<String, MediaItem>();
        String author = null;
        String dateH5 = null;
        String datePc = null;

        // H5 优先：Live Photo 信息最完整
        try {
            String json = httpGet(
                    "https://m.weibo.cn/statuses/show?id=" + enc,
                    Net.UA_H5, "https://m.weibo.cn/", cookie, true);
            int before = items.size();
            parseInto(json, true, items);
            author = firstNonEmpty(author, extractAuthor(json, true));
            dateH5 = firstNonEmpty(dateH5, extractStatusDate(json, true));
            log.on("H5 接口已响应，新增 " + (items.size() - before) + " 项");
        } catch (Exception e) {
            log.on("H5 接口不可用：" + brief(e));
        }

        // PC 补充：pic_infos[].video、page_info.media_info.playback_list
        try {
            String json = httpGet(
                    "https://weibo.com/ajax/statuses/show?id=" + enc
                            + "&locale=zh-CN&isGetLongText=true",
                    Net.UA_PC, "https://weibo.com/", cookie, false);
            int before = items.size();
            parseInto(json, false, items);
            author = firstNonEmpty(author, extractAuthor(json, false));
            datePc = firstNonEmpty(datePc, extractStatusDate(json, false));
            log.on("PC 接口已响应，新增 " + (items.size() - before) + " 项");
        } catch (Exception e) {
            log.on("PC 接口不可用：" + brief(e));
        }

        if (items.isEmpty()) {
            throw new Exception("未解析到媒体：微博可能不存在/需要登录，或接口结构已变；"
                    + "可尝试填 weibo.com 的 Cookie 后重试");
        }
        List<MediaItem> out = dedupByImageUrl(new ArrayList<MediaItem>(items.values()));
        Collections.sort(out, new Comparator<MediaItem>() {
            @Override
            public int compare(MediaItem a, MediaItem b) {
                return a.type - b.type;
            }
        });
        int[] no = {0, 0, 0};
        String[] pre = {"图 ", "动态 ", "视频 "};
        for (MediaItem m : out) {
            no[m.type]++;
            m.label = pre[m.type] + (no[m.type] < 10 ? "0" : "") + no[m.type];
        }
        ParseResult r = new ParseResult();
        r.author = author;
        r.statusDate = preferAbsoluteDate(dateH5, datePc);
        r.items = out;
        return r;
    }

    /**
     * H5 常返回「2小时前」这类相对时间，PC 常返回完整时间戳；
     * 历史记录里优先展示带年月日的绝对日期。
     */
    static String preferAbsoluteDate(String a, String b) {
        boolean absA = a != null && a.matches("^\\d{4}-\\d{2}-\\d{2}.*");
        boolean absB = b != null && b.matches("^\\d{4}-\\d{2}-\\d{2}.*");
        if (absA) {
            return a;
        }
        if (absB) {
            return b;
        }
        return firstNonEmpty(a, b);
    }

    /** 取这条微博的发布日期（created_at），优先本条，转发时回退被转发微博。 */
    static String extractStatusDate(String json, boolean h5) {
        try {
            JSONObject root = new JSONObject(json);
            JSONObject data = h5 ? root.optJSONObject("data") : root;
            if (data == null) {
                data = root;
            }
            JSONObject rt = data.optJSONObject("retweeted_status");
            return normalizeStatusDate(firstNonEmpty(
                    str(data, "created_at"),
                    rt == null ? null : str(rt, "created_at"),
                    str(data, "created_at_zh")));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 把 H5 / PC 各种 created_at 写法归一成 yyyy-MM-dd HH:mm。
     * 纯字符串处理，不依赖 Locale / 时区，便于单测，也不会因系统语言解析失败。
     * 相对时间（「刚刚」「2小时前」「今天 12:34」）保留接口原文。
     */
    static String normalizeStatusDate(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.length() == 0) {
            return null;
        }
        Matcher iso = Pattern.compile(
                "^(\\d{4})-(\\d{1,2})-(\\d{1,2})[ T](\\d{1,2}):(\\d{2})").matcher(s);
        if (iso.find()) {
            return iso.group(1) + "-" + pad2(iso.group(2)) + "-" + pad2(iso.group(3))
                    + " " + pad2(iso.group(4)) + ":" + iso.group(5);
        }
        Matcher day = Pattern.compile("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$").matcher(s);
        if (day.find()) {
            return day.group(1) + "-" + pad2(day.group(2)) + "-" + pad2(day.group(3));
        }
        // PC：Thu Jan 02 12:34:56 +0800 2025
        Matcher pc = Pattern.compile(
                "^[A-Za-z]{3}\\s+([A-Za-z]{3})\\s+(\\d{1,2})\\s+"
                        + "(\\d{2}):(\\d{2}):\\d{2}\\s+\\S+\\s+(\\d{4})").matcher(s);
        if (pc.find()) {
            int m = month(pc.group(1));
            if (m > 0) {
                return pc.group(5) + "-" + pad2(String.valueOf(m)) + "-"
                        + pad2(pc.group(2)) + " " + pc.group(3) + ":" + pc.group(4);
            }
        }
        // H5 年内简写：01-02 12:34
        Matcher shortDate = Pattern.compile(
                "^(\\d{1,2})-(\\d{1,2})\\s+(\\d{1,2}):(\\d{2})").matcher(s);
        if (shortDate.find()) {
            return pad2(shortDate.group(1)) + "-" + pad2(shortDate.group(2))
                    + " " + pad2(shortDate.group(3)) + ":" + shortDate.group(4);
        }
        return s.length() > 24 ? s.substring(0, 24) : s;
    }

    private static String pad2(String s) {
        return s.length() < 2 ? "0" + s : s;
    }

    private static int month(String s) {
        String[] names = {"jan", "feb", "mar", "apr", "may", "jun",
                "jul", "aug", "sep", "oct", "nov", "dec"};
        String low = s.toLowerCase();
        for (int i = 0; i < names.length; i++) {
            if (low.startsWith(names[i])) {
                return i + 1;
            }
        }
        return 0;
    }

    /**
     * 取这条微博的作者昵称。
     * 顶层 user 是「发布这条微博的人」；拿不到时再退回被转发微博的作者。
     */
    static String extractAuthor(String json, boolean h5) {
        try {
            JSONObject root = new JSONObject(json);
            JSONObject data = h5 ? root.optJSONObject("data") : root;
            if (data == null) {
                data = root;
            }
            JSONObject rt = data.optJSONObject("retweeted_status");
            JSONObject[] users = {
                    data.optJSONObject("user"),
                    data.optJSONObject("author"),
                    rt == null ? null : rt.optJSONObject("user")
            };
            for (JSONObject u : users) {
                if (u == null) {
                    continue;
                }
                String name = firstNonEmpty(str(u, "screen_name"), str(u, "name"),
                        str(u, "nick_name"), str(u, "remark"));
                if (!blank(name)) {
                    return name;
                }
            }
            // 有些响应把昵称直接平铺在根节点
            String flat = firstNonEmpty(str(data, "screen_name"), str(data, "user_name"));
            return blank(flat) ? null : flat;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 最后一道保险：图片一律按 URL 文件名身份再合并一次。
     * 非图片项保留原 key，避免把不同 Live Photo / 不同视频误并成一项。
     */
    static List<MediaItem> dedupByImageUrl(List<MediaItem> in) {
        LinkedHashMap<String, MediaItem> seen = new LinkedHashMap<String, MediaItem>();
        for (MediaItem m : in) {
            String sig;
            if (m.type == MediaItem.IMAGE) {
                String id = identity(m.urls.get(0), null);
                sig = "img:" + (id == null ? "u" + m.urls.get(0).hashCode() : id);
            } else {
                sig = m.key;
            }
            if (!seen.containsKey(sig)) {
                seen.put(sig, m);
            } else if (m.type != MediaItem.IMAGE) {
                MediaItem old = seen.get(sig);
                for (String u : m.urls) {
                    if (!old.urls.contains(u)) {
                        old.urls.add(u);
                    }
                }
            }
        }
        return new ArrayList<MediaItem>(seen.values());
    }

    /** 解析单个接口的 JSON，结果累积到 items（按 key 去重）。 */
    static void parseInto(String json, boolean h5,
                          LinkedHashMap<String, MediaItem> items) throws JSONException {
        JSONObject root = new JSONObject(json);
        JSONObject data = h5 ? root.optJSONObject("data") : root;
        if (data == null) {
            throw new JSONException("响应里没有 data 字段");
        }
        List<JSONObject> statuses = new ArrayList<JSONObject>();
        JSONObject cur = data;
        for (int depth = 0; cur != null && depth < 4; depth++) {
            statuses.add(cur);
            cur = cur.optJSONObject("retweeted_status");
        }
        for (JSONObject status : statuses) {
            collectPics(status, items);
            collectPicInfos(status, items);
            collectPageVideo(status, items);
        }
        collectRootLive(data, items);
    }

    // ---------- 图片 / Live Photo（pics[]，H5 主路径） ----------

    private static void collectPics(JSONObject status,
                                    LinkedHashMap<String, MediaItem> items) {
        JSONArray pics = status.optJSONArray("pics");
        if (pics == null) {
            return;
        }
        for (int i = 0; i < pics.length(); i++) {
            Object o = pics.opt(i);
            if (o instanceof String) {
                addImage(items, (String) o, null, null);
                continue;
            }
            if (!(o instanceof JSONObject)) {
                continue;
            }
            JSONObject p = (JSONObject) o;
            String pid = str(p, "pid");
            String big = firstUrl(p.optJSONObject("large"),
                    p.optJSONObject("bmiddle"), str(p, "url"),
                    p.optJSONObject("thumbnail"));
            String thumb = thumbOf(p.optJSONObject("thumbnail"), big);
            boolean isLive = "livephoto".equalsIgnoreCase(str(p, "type"))
                    || p.has("videoSrc") || p.has("video");
            addImage(items, big, thumb, pid);
            if (isLive) {
                List<String> vids = videoUrlsFrom(p,
                        "videoSrc", "live_photo_url", "livephoto_url", "video");
                if (!vids.isEmpty()) {
                    addLive(items, identity(big, pid), vids, thumb);
                }
            }
        }
    }

    // ---------- 图片 / Live Photo（pic_ids + pic_infos，PC 主路径） ----------

    private static void collectPicInfos(JSONObject status,
                                        LinkedHashMap<String, MediaItem> items) {
        JSONArray ids = status.optJSONArray("pic_ids");
        JSONObject infos = status.optJSONObject("pic_infos");
        if (ids == null) {
            return;
        }
        for (int i = 0; i < ids.length(); i++) {
            String pid = ids.optString(i, null);
            if (blank(pid)) {
                continue;
            }
            JSONObject pi = infos == null ? null : infos.optJSONObject(pid);
            String big = null;
            String thumb = null;
            List<String> vids = new ArrayList<String>();
            if (pi != null) {
                big = firstUrl(pi.optJSONObject("large"), pi.optJSONObject("bmiddle"),
                        str(pi, "url"), pi.optJSONObject("thumbnail"));
                thumb = thumbOf(pi.optJSONObject("thumbnail"), big);
                vids = videoUrlsFrom(pi,
                        "video", "livephoto", "live_photo_url", "videoSrc", "video_src");
            }
            if (empty(big)) {
                big = guess(pid);
            }
            addImage(items, big, thumb, pid);
            if (!vids.isEmpty()) {
                addLive(items, identity(big, pid), vids, thumb);
            }
        }
    }

    // ---------- 原始视频（page_info） ----------

    private static void collectPageVideo(JSONObject status,
                                         LinkedHashMap<String, MediaItem> items) {
        JSONObject page = status.optJSONObject("page_info");
        if (page == null) {
            return;
        }
        String objectType = str(page, "object_type");
        if ("topic".equals(objectType) || "search".equals(objectType)
                || "place".equals(objectType)) {
            return; // 超话/话题/地点卡片，不是真视频
        }
        JSONObject media = page.optJSONObject("media_info");
        if (media == null) {
            media = page;
        }
        List<String> urls = collectVideoUrls(media);
        if (urls.isEmpty()) {
            return;
        }
        String cover = coverOf(page, media);
        // object_id 在 PC / H5 两个接口里最稳定；page_id 形态常不一致，容易误判成两个视频。
        String rawId = firstNonEmpty(str(page, "object_id"), str(media, "object_id"),
                str(page, "page_id"), fileNameOf(urls.get(0)));
        String vid = sanitize(rawId);
        String key = "vid:" + (vid == null ? "u" + urls.get(0).hashCode() : vid);
        if (items.containsKey(key)) {
            MediaItem old = items.get(key);
            for (String u : urls) {
                if (!old.urls.contains(u)) {
                    old.urls.add(u);
                }
            }
            return;
        }
        String best = urls.get(0);
        String ext = extOfUrl(best);
        String note = m3u8(best) ? "HLS 流" : "最高画质";
        items.put(key, new MediaItem(MediaItem.VIDEO, key, "视频", cover, urls, ext, note));
    }

    private static List<String> collectVideoUrls(JSONObject media) {
        List<VideoCandidate> ranked = new ArrayList<VideoCandidate>();
        JSONArray list = media.optJSONArray("playback_list");
        if (list == null) {
            list = media.optJSONArray("playback_list_v2");
        }
        if (list != null) {
            for (int i = 0; i < list.length(); i++) {
                JSONObject entry = list.optJSONObject(i);
                if (entry == null) {
                    continue;
                }
                JSONObject info = entry.optJSONObject("play_info");
                if (info == null) {
                    info = entry;
                }
                String u = str(info, "url");
                if (!looksVideo(u)) {
                    continue;
                }
                VideoCandidate v = new VideoCandidate();
                v.url = clean(u);
                v.score = 1000;
                String mime = str(info, "mime");
                if (m3u8(u) || "m3u8".equalsIgnoreCase(mime)) {
                    v.score -= 5000;
                }
                v.score += num(str(info, "width")) * num(str(info, "height")) / 1000;
                String label = firstNonEmpty(str(info, "label"),
                        str(info, "quality_desc"), str(info, "format_id"));
                Matcher m = NUM_LABEL.matcher(label == null ? "" : label);
                if (m.find()) {
                    v.score += Integer.parseInt(m.group(1));
                }
                v.score += num(str(info, "bitrate"));
                ranked.add(v);
            }
        }

        // media_info 上的直链字段（按清晰度优先级）
        String[] fields = {"mp4_hd_url", "mp4_720p_mp4", "stream_url_hd",
                "stream_url", "replay_hd", "mp4_sd_url", "h5_url",
                "url", "video_src"};
        int bonus = 900;
        for (String f : fields) {
            String u = str(media, f);
            if (looksVideo(u)) {
                VideoCandidate v = new VideoCandidate();
                v.url = clean(u);
                v.score = bonus - (m3u8(u) ? 5000 : 0);
                ranked.add(v);
            }
            bonus -= 60;
        }

        // video_sources：{"1":url360,"2":url720,"3":url1080} 或 "1=url&2=url"
        Object vs = media.opt("video_sources");
        if (vs instanceof JSONObject) {
            JSONObject o = (JSONObject) vs;
            JSONArray names = o.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String k = names.optString(i, "");
                    String u = str(o, k);
                    if (k.matches("\\d+") && looksVideo(u)) {
                        VideoCandidate v = new VideoCandidate();
                        v.url = clean(u);
                        v.score = 800 + Integer.parseInt(k) * 10 - (m3u8(u) ? 5000 : 0);
                        ranked.add(v);
                    }
                }
            }
        } else if (vs instanceof String) {
            for (String part : ((String) vs).split("&")) {
                int eq = part.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String k = part.substring(0, eq).trim();
                String u = part.substring(eq + 1).trim();
                if (k.matches("\\d+") && looksVideo(u)) {
                    VideoCandidate v = new VideoCandidate();
                    v.url = clean(u);
                    v.score = 800 + Integer.parseInt(k) * 10 - (m3u8(u) ? 5000 : 0);
                    ranked.add(v);
                }
            }
        }

        Collections.sort(ranked, new Comparator<VideoCandidate>() {
            @Override
            public int compare(VideoCandidate a, VideoCandidate b) {
                return b.score - a.score;
            }
        });
        LinkedHashSet<String> out = new LinkedHashSet<String>();
        for (VideoCandidate v : ranked) {
            out.add(v.url);
        }
        return new ArrayList<String>(out);
    }

    private static class VideoCandidate {
        String url;
        int score;
    }

    // ---------- 根节点 live_photo 列表兜底 ----------

    private static void collectRootLive(JSONObject data,
                                        LinkedHashMap<String, MediaItem> items) {
        JSONArray arr = data.optJSONArray("live_photo");
        if (arr == null) {
            arr = data.optJSONArray("live_photos");
        }
        if (arr == null) {
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            Object o = arr.opt(i);
            List<String> vids = videoUrlsFrom(o, "videoSrc", "url", "video", "live_photo_url");
            if (vids.isEmpty()) {
                continue;
            }
            String thumb = null;
            if (o instanceof JSONObject) {
                thumb = firstUrl(((JSONObject) o).optJSONObject("thumbnail"),
                        str((JSONObject) o, "pic"));
            }
            // 根节点 live_photo 常与 pics[] 里的实况是同一段视频，按 URL 交集合并
            MediaItem target = null;
            for (MediaItem m : items.values()) {
                if (m.type != MediaItem.LIVE) {
                    continue;
                }
                for (String u : vids) {
                    if (m.urls.contains(u)) {
                        target = m;
                        break;
                    }
                }
                if (target != null) {
                    break;
                }
            }
            if (target != null) {
                for (String u : vids) {
                    if (!target.urls.contains(u)) {
                        target.urls.add(u);
                    }
                }
                continue;
            }
            addLive(items, identity(thumb, null), vids, thumb);
        }
    }

    // ---------- 汇总辅助 ----------

    private static void addImage(LinkedHashMap<String, MediaItem> items,
                                 String big, String thumb, String pid) {
        if (empty(big)) {
            return;
        }
        String u = clean(big);
        String id = identity(u, pid);
        String key = "img:" + (id == null ? "u" + u.hashCode() : id);
        if (items.containsKey(key)) {
            return;
        }
        List<String> urls = Collections.singletonList(u);
        items.put(key, new MediaItem(MediaItem.IMAGE, key, "图",
                thumb == null ? smallOf(u) : thumb, urls, "", "原图"));
    }

    private static void addLive(LinkedHashMap<String, MediaItem> items,
                                String id, List<String> vids, String thumb) {
        String key = "live:" + (id == null ? "v" + vids.get(0).hashCode() : id);
        if (items.containsKey(key)) {
            MediaItem old = items.get(key);
            for (String u : vids) {
                if (!old.urls.contains(u)) {
                    old.urls.add(u);
                }
            }
            return;
        }
        List<String> urls = new ArrayList<String>(new LinkedHashSet<String>(vids));
        String ext = extOfUrl(urls.get(0));
        items.put(key, new MediaItem(MediaItem.LIVE, key, "动态",
                thumb, urls, ext, "Live Photo"));
    }

    /** 从对象的若干候选字段里取出所有像视频的地址。 */
    private static List<String> videoUrlsFrom(Object o, String... fields) {
        LinkedHashSet<String> out = new LinkedHashSet<String>();
        if (o instanceof String) {
            if (looksVideo((String) o)) {
                out.add(clean((String) o));
            }
            return new ArrayList<String>(out);
        }
        if (!(o instanceof JSONObject)) {
            return new ArrayList<String>(out);
        }
        JSONObject j = (JSONObject) o;
        for (String f : fields) {
            Object v = j.opt(f);
            collectUrlValue(v, out);
        }
        return new ArrayList<String>(out);
    }

    private static void collectUrlValue(Object v, LinkedHashSet<String> out) {
        if (v instanceof String) {
            if (looksVideo((String) v)) {
                out.add(clean((String) v));
            }
        } else if (v instanceof JSONObject) {
            JSONObject j = (JSONObject) v;
            for (String k : new String[]{"url", "src", "videoSrc", "stream_url",
                    "live_photo_url", "mp4_hd_url"}) {
                collectUrlValue(j.opt(k), out);
            }
        } else if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            for (int i = 0; i < a.length(); i++) {
                collectUrlValue(a.opt(i), out);
            }
        }
    }

    private static boolean looksVideo(String u) {
        if (empty(u)) {
            return false;
        }
        String s = u.toLowerCase();
        return s.contains(".mov") || s.contains(".mp4") || s.contains(".m3u8")
                || s.contains("video.weibo.com/media/play")
                || s.contains("livephoto") || s.contains("video_src=")
                || s.contains("label=");
    }

    private static boolean m3u8(String u) {
        return u != null && u.toLowerCase().contains(".m3u8");
    }

    private static String extOfUrl(String u) {
        String s = u.toLowerCase().split("\\?")[0];
        if (s.endsWith(".mov")) {
            return "mov";
        }
        if (s.endsWith(".m3u8")) {
            return "ts";
        }
        if (s.endsWith(".ts")) {
            return "ts";
        }
        return "mp4";
    }

    private static String coverOf(JSONObject page, JSONObject media) {
        Object c = page.opt("page_pic");
        if (c == null) {
            c = media.opt("page_pic");
        }
        if (c == null) {
            c = page.opt("page_pic_url");
        }
        String u = firstUrl(c, str(page, "page_pic"), str(media, "page_pic"));
        return empty(u) ? null : smallOf(clean(u));
    }

    private static String thumbOf(Object thumbObj, String big) {
        String u = firstUrl(thumbObj);
        if (!empty(u)) {
            return smallOf(clean(u));
        }
        return empty(big) ? null : smallOf(clean(big));
    }

    /** 把大图规格换成小规格，用于预览缩略图。 */
    static String smallOf(String u) {
        Matcher m = SIZE_SEG.matcher(u);
        if (m.find()) {
            return u.substring(0, m.start()) + "wap180" + u.substring(m.end());
        }
        return u;
    }

    /**
     * 统一的媒体身份：取图片 URL 的文件名当 pid，忽略域名、规格段、扩展名、查询串。
     *
     * 之前优先信任接口给的 pid，但 H5 pics[]、PC pic_ids[]、纯字符串 URL、
     * 转发层级 retweeted_status 给出的 pid 形态并不总一致，同一张图会被算成
     * 两个 key，于是相册里出现两张一样的图。归一到 URL 文件名后可彻底消除。
     */
    static String identity(String url, String pid) {
        String id = null;
        if (!blank(url)) {
            id = fileNameOf(url);
        }
        if (blank(id) && !blank(pid)) {
            String p = pid.replace('\\', '/');
            id = fileNameOf(p.indexOf('/') >= 0 ? p : "x/" + p);
        }
        return sanitize(id);
    }

    /** 只保留 [a-z0-9_-]，统一小写，避免同一 pid 的大小写/符号差异。 */
    private static String sanitize(String s) {
        if (blank(s)) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private static String fileNameOf(String u) {
        String path = u.split("\\?")[0];
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        int dot = name.indexOf('.');
        if (dot > 0) {
            name = name.substring(0, dot);
        }
        return name.length() == 0 ? null : name;
    }

    private static String guess(String pid) {
        if (pid == null) {
            return null;
        }
        if (pid.startsWith("http")) {
            return pid;
        }
        String name = fileNameOf(pid.replace('\\', '/'));
        if (name == null) {
            name = pid;
        }
        return "https://wx1.sinaimg.cn/large/" + name + ".jpg";
    }

    private static String firstUrl(Object... candidates) {
        for (Object o : candidates) {
            if (o instanceof JSONObject) {
                String u = str((JSONObject) o, "url");
                if (!empty(u)) {
                    return u;
                }
            } else if (o instanceof String && !empty((String) o)) {
                return (String) o;
            }
        }
        return null;
    }

    private static String clean(String u) {
        String s = Net.normalize(u);
        if (s == null) {
            return null;
        }
        Matcher m = SIZE_SEG.matcher(s);
        if (m.find()) {
            String seg = m.group();
            if (!seg.equals("large") && !seg.equals("original")
                    && !seg.equals("oslarge") && !seg.equals("woriginal")
                    && !m3u8(s) && !s.contains(".mov") && !s.contains(".mp4")) {
                return s.substring(0, m.start()) + "large" + s.substring(m.end());
            }
        }
        return s;
    }

    private static String str(JSONObject o, String key) {
        if (o == null || key == null) {
            return null;
        }
        Object v = o.opt(key);
        if (v == null || v == JSONObject.NULL || v instanceof JSONObject
                || v instanceof JSONArray) {
            return null;
        }
        String s = String.valueOf(v).trim();
        return s.length() == 0 || "null".equals(s) ? null : s;
    }

    private static int num(String s) {
        try {
            return s == null ? 0 : Integer.parseInt(s.replaceAll("[^0-9]", ""));
        } catch (Exception e) {
            return 0;
        }
    }

    /** URL 用：过短的一定不是地址。 */
    private static boolean empty(String s) {
        return s == null || s.length() < 4;
    }

    /** ID 用：微博 pid/page_id 可能是 2~3 位短码，不能按 URL 长度判空。 */
    private static boolean blank(String s) {
        return s == null || s.length() == 0;
    }

    private static String firstNonEmpty(String... ss) {
        for (String s : ss) {
            if (!blank(s)) {
                return s;
            }
        }
        return "";
    }

    private static String httpGet(String url, String ua, String referer,
                                  String cookie, boolean h5) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", ua);
            c.setRequestProperty("Referer", referer);
            c.setRequestProperty("Accept", "application/json, text/plain, */*");
            c.setRequestProperty("X-Requested-With", "XMLHttpRequest");
            if (h5) {
                c.setRequestProperty("MWeibo-Pwa", "1");
            }
            if (cookie != null && cookie.length() > 0) {
                c.setRequestProperty("Cookie", cookie);
            }
            int code = c.getResponseCode();
            if (code != 200) {
                throw new IOException("HTTP " + code);
            }
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            in.close();
            String s = new String(bos.toByteArray(), "UTF-8").trim();
            if (s.length() < 20 || (!s.startsWith("{") && !s.startsWith("["))) {
                throw new IOException("返回内容不是 JSON（多半被登录页拦截）");
            }
            return s;
        } finally {
            c.disconnect();
        }
    }

    private static String brief(Exception e) {
        String m = e.getMessage();
        return m == null || m.length() == 0 ? e.getClass().getSimpleName() : m;
    }
}
