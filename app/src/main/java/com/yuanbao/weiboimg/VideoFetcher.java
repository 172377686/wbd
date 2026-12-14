package com.yuanbao.weiboimg;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;

/**
 * 视频下载：按候选地址逐个尝试（带/不带 Referer 各一次），流式写入输出流，
 * 不把整段视频读进内存。Live Photo 的 video.weibo.com 包装地址会 302 到 .mov，
 * 由 Net.open 手动跨协议跟随；仅有 HLS 时把 ts 分片顺序拼接成可播放的 .ts。
 */
public final class VideoFetcher {

    public interface Log {
        void on(String s);
    }

    public static class Opened {
        HttpURLConnection conn;
        InputStream in;
        String finalUrl;
        String ext;
        String mime;
        boolean playlist;
        long length;

        void close() {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static final long MAX_BYTES = 600L * 1024 * 1024;

    private VideoFetcher() {
    }

    public static Opened probe(List<String> urls, String cookie, Log log) throws Exception {
        Exception last = null;
        int tried = 0;
        for (String u : urls) {
            for (int r = 0; r < 2; r++) {
                HttpURLConnection c = null;
                tried++;
                try {
                    c = Net.open(u, cookie, r == 0, true);
                    String finalUrl = c.getURL().toString();
                    String ct = c.getContentType();
                    boolean isM3u8 = finalUrl.toLowerCase().contains(".m3u8")
                            || (ct != null && (ct.toLowerCase().contains("mpegurl")
                            || ct.toLowerCase().contains("m3u8")));
                    Opened o = new Opened();
                    o.conn = c;
                    o.finalUrl = finalUrl;
                    o.playlist = isM3u8;
                    o.ext = isM3u8 ? "ts" : extOf(finalUrl, ct);
                    o.mime = "ts".equals(o.ext) ? "video/mp2t"
                            : "video/" + ("mov".equals(o.ext) ? "quicktime" : "mp4");
                    o.length = c.getContentLength();
                    BufferedInputStream bin = new BufferedInputStream(c.getInputStream(), 65536);
                    bin.mark(32);
                    byte[] head = new byte[32];
                    int n = bin.read(head);
                    bin.reset();
                    if (looksHtml(head, n)) {
                        throw new IOException("返回的是网页而非视频数据");
                    }
                    o.in = bin;
                    return o;
                } catch (Exception e) {
                    if (c != null) {
                        c.disconnect();
                    }
                    last = e;
                }
            }
        }
        if (log != null) {
            log.on("视频候选全部失败：" + brief(last));
        }
        throw new Exception("视频地址不可用（尝试 " + tried + " 次 / " + urls.size()
                + " 个候选）：" + brief(last));
    }

    /** 把 probe 到的源写入输出流，返回实际字节数。 */
    public static long streamTo(Opened o, OutputStream out, String cookie, Log log)
            throws Exception {
        try {
            if (o.playlist) {
                return streamPlaylist(o, out, cookie, log);
            }
            return copy(o.in, out, MAX_BYTES);
        } finally {
            o.close();
        }
    }

    // ---------- HLS：主播放列表选最高码率变体，再顺序拼接 ts 分片 ----------

    private static long streamPlaylist(Opened o, OutputStream out,
                                       String cookie, Log log) throws Exception {
        String text = readText(o.in, 2L * 1024 * 1024);
        String base = o.finalUrl;
        if (text.contains("#EXT-X-STREAM-INFO") || text.contains("#EXT-X-I-FRAME-STREAM-INF")) {
            String best = pickVariant(text, base);
            if (best == null) {
                throw new IOException("主播放列表里没有可用变体");
            }
            HttpURLConnection c = Net.open(best, cookie, false, true);
            try {
                base = c.getURL().toString();
                text = readText(c.getInputStream(), 2L * 1024 * 1024);
            } finally {
                c.disconnect();
            }
        }
        List<String> segs = segments(text, base);
        if (segs.isEmpty()) {
            throw new IOException("播放列表里没有 ts 分片");
        }
        if (log != null) {
            log.on("HLS：共 " + segs.size() + " 个分片，顺序合并为 .ts");
        }
        long total = 0;
        int done = 0;
        for (String seg : segs) {
            HttpURLConnection c = Net.open(seg, cookie, false, true);
            try {
                InputStream in = c.getInputStream();
                total += copy(in, out, MAX_BYTES - total);
                in.close();
            } finally {
                c.disconnect();
            }
            done++;
            if (log != null && (done % 10 == 0 || done == segs.size())) {
                log.on("HLS 分片 " + done + "/" + segs.size());
            }
        }
        return total;
    }

    static String pickVariant(String text, String base) {
        String[] lines = text.split("\\r?\\n");
        long bestRate = -1;
        String best = null;
        long pendingRate = -1;
        for (String line : lines) {
            String s = line.trim();
            if (s.startsWith("#EXT-X-STREAM-INF")) {
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("BANDWIDTH=(\\d+)").matcher(s);
                pendingRate = m.find() ? Long.parseLong(m.group(1)) : 0;
            } else if (!s.isEmpty() && !s.startsWith("#")) {
                if (pendingRate > bestRate) {
                    bestRate = pendingRate;
                    best = Net.resolve(base, s);
                }
                pendingRate = -1;
            }
        }
        return best;
    }

    static List<String> segments(String text, String base) {
        List<String> out = new ArrayList<String>();
        for (String line : text.split("\\r?\\n")) {
            String s = line.trim();
            if (s.isEmpty() || s.startsWith("#")) {
                continue;
            }
            String u = Net.resolve(base, s);
            if (u != null) {
                out.add(u);
            }
        }
        return out;
    }

    // ---------- 通用工具 ----------

    private static long copy(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buf = new byte[32768];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            if (total + n > limit) {
                throw new IOException("数据超过上限，已中止");
            }
            out.write(buf, 0, n);
            total += n;
        }
        out.flush();
        return total;
    }

    private static String readText(InputStream in, long limit) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            if (bos.size() + n > limit) {
                throw new IOException("播放列表过大");
            }
            bos.write(buf, 0, n);
        }
        return new String(bos.toByteArray(), "UTF-8");
    }

    /** HTML / JSON 错误页不该被当成视频保存（ts=0x47，mp4=ftyp，m3u8=#EXTM3U）。 */
    private static boolean looksHtml(byte[] head, int n) {
        if (head == null || n <= 0) {
            return false;
        }
        int i = 0;
        if (n >= 3 && (head[0] & 0xff) == 0xEF && (head[1] & 0xff) == 0xBB
                && (head[2] & 0xff) == 0xBF) {
            i = 3;   // UTF-8 BOM
        }
        while (i < n && (head[i] == ' ' || head[i] == '\r' || head[i] == '\n'
                || head[i] == '\t')) {
            i++;
        }
        if (i >= n) {
            return false;
        }
        char c = (char) (head[i] & 0xff);
        return c == '<' || c == '{';
    }

    private static String extOf(String url, String ct) {
        String path = url.toLowerCase().split("\\?")[0];
        if (path.endsWith(".mov")) {
            return "mov";
        }
        if (path.endsWith(".ts")) {
            return "ts";
        }
        if (ct != null && ct.toLowerCase().contains("quicktime")) {
            return "mov";
        }
        return "mp4";
    }

    private static String brief(Exception e) {
        String m = e == null ? null : e.getMessage();
        return m == null || m.length() == 0 ? "未知错误" : m;
    }
}
