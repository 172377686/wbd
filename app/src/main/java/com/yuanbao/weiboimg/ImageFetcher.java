package com.yuanbao.weiboimg;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 新浪图床通过 URL 路径中的规格段控制画质。
 * 这里按 original → oslarge → woriginal → large → mw2000 → bmiddle 依次尝试，
 * 取第一个能返回真实图片数据的最高规格，绕开 CDN 降质副本。
 */
public final class ImageFetcher {

    public interface Log {
        void on(String s);
    }

    public static class Result {
        public byte[] data;
        public String ext;
        public String mime;
        public String usedSpec;
        public String usedUrl;
    }

    private static class Raw {
        byte[] data;
        String contentType;
    }

    private static final Pattern SIZE_SEG = Pattern.compile(
            "(?<=/)(?:thumb\\d+|orj\\d+|wap\\d+|square|bmiddle|mw\\d+|large|original|oslarge|woriginal|small|thumbnail)(?=/)");

    private static final String[] SPEC_ORDER = {
            "original", "oslarge", "woriginal", "large", "mw2000", "bmiddle"
    };

    private static final String UA_IMG =
            "Mozilla/5.0 (Linux; Android 12; Pixel 5) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36";

    private ImageFetcher() {
    }

    public static Result fetch(String sourceUrl, String cookie, Log log) throws Exception {
        List<String> candidates = candidates(sourceUrl);
        Exception last = null;
        for (String url : candidates) {
            try {
                return build(url, get(url, cookie, true));
            } catch (Exception e) {
                last = e;
            }
        }
        // 新浪图床偶发针对 Referer 的防盗链：去掉 Referer 再试最常用两种规格
        String clean = sourceUrl.replace(",", "%2C");
        String[] lastTry = {swapSize(clean, "large"), clean};
        for (String url : lastTry) {
            try {
                return build(url, get(url, cookie, false));
            } catch (Exception e) {
                last = e;
            }
        }
        if (log != null) {
            log.on("规格回退全部失败：" + brief(last));
        }
        throw new Exception("所有规格均失败（" + (candidates.size() + lastTry.length)
                + " 次尝试）：" + (last == null ? "未知错误" : brief(last)));
    }

    private static Result build(String url, Raw raw) throws IOException {
        String mime = sniff(raw.data, raw.contentType);
        if (mime == null) {
            throw new IOException("返回的不是图片数据");
        }
        Result r = new Result();
        r.data = raw.data;
        r.mime = mime;
        r.ext = extOf(mime);
        r.usedSpec = specOf(url);
        r.usedUrl = url;
        return r;
    }

    static List<String> candidates(String u) {
        LinkedHashSet<String> set = new LinkedHashSet<String>();
        String clean = u.replace(",", "%2C");
        for (String spec : SPEC_ORDER) {
            set.add(swapSize(clean, spec));
        }
        set.add(clean);
        return new ArrayList<String>(set);
    }

    private static String swapSize(String u, String spec) {
        Matcher m = SIZE_SEG.matcher(u);
        if (m.find()) {
            return u.substring(0, m.start()) + spec + u.substring(m.end());
        }
        int scheme = u.indexOf("//");
        if (scheme < 0) {
            return u;
        }
        int slash = u.indexOf('/', scheme + 2);
        if (slash < 0) {
            return u;
        }
        return u.substring(0, slash) + "/" + spec + u.substring(slash);
    }

    private static String specOf(String u) {
        Matcher m = SIZE_SEG.matcher(u);
        return m.find() ? m.group() : "default";
    }

    private static Raw get(String url, String cookie, boolean withReferer) throws IOException {
        String u = url;
        if (u.startsWith("//")) {
            u = "https:" + u;
        } else if (u.startsWith("http://")) {
            u = "https://" + u.substring(7);
        }
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        try {
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", UA_IMG);
            if (withReferer) {
                c.setRequestProperty("Referer", "https://weibo.com/");
            }
            c.setRequestProperty("Accept", "image/webp,image/*,*/*;q=0.8");
            if (cookie != null && cookie.length() > 0) {
                c.setRequestProperty("Cookie", cookie);
            }
            int code = c.getResponseCode();
            if (code / 100 != 2) {
                throw new IOException("HTTP " + code);
            }
            Raw raw = new Raw();
            raw.contentType = c.getContentType();
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
                total += n;
                if (total > 40L * 1024 * 1024) {
                    throw new IOException("图片超过 40MB，已跳过");
                }
            }
            in.close();
            raw.data = bos.toByteArray();
            if (raw.data.length < 512) {
                throw new IOException("数据过短 " + raw.data.length + "B");
            }
            return raw;
        } finally {
            c.disconnect();
        }
    }

    private static String sniff(byte[] d, String ct) {
        String magic = null;
        if (d.length >= 3 && (d[0] & 0xff) == 0xFF && (d[1] & 0xff) == 0xD8
                && (d[2] & 0xff) == 0xFF) {
            magic = "image/jpeg";
        } else if (d.length >= 4 && (d[0] & 0xff) == 0x89 && d[1] == 'P'
                && d[2] == 'N' && d[3] == 'G') {
            magic = "image/png";
        } else if (d.length >= 3 && d[0] == 'G' && d[1] == 'I' && d[2] == 'F') {
            magic = "image/gif";
        } else if (d.length >= 12 && d[0] == 'R' && d[1] == 'I' && d[2] == 'F'
                && d[3] == 'F' && d[8] == 'W' && d[9] == 'E' && d[10] == 'B'
                && d[11] == 'P') {
            magic = "image/webp";
        } else if (d.length >= 12 && d[4] == 'f' && d[5] == 't' && d[6] == 'y'
                && d[7] == 'p') {
            magic = "image/heif";
        }
        if (magic != null) {
            return magic;
        }
        if (ct != null && ct.toLowerCase().startsWith("image/")) {
            int semi = ct.indexOf(';');
            return (semi > 0 ? ct.substring(0, semi) : ct).trim().toLowerCase();
        }
        return null;
    }

    private static String extOf(String mime) {
        if (mime.contains("png")) {
            return ".png";
        }
        if (mime.contains("gif")) {
            return ".gif";
        }
        if (mime.contains("webp")) {
            return ".webp";
        }
        if (mime.contains("heif") || mime.contains("heic") || mime.contains("avif")) {
            return ".heic";
        }
        return ".jpg";
    }

    private static String brief(Exception e) {
        String m = e.getMessage();
        return m == null || m.length() == 0 ? e.getClass().getSimpleName() : m;
    }
}
