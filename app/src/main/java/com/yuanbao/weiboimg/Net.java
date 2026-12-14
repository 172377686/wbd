package com.yuanbao.weiboimg;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;

/** 统一处理微博/新浪图床的地址规范化与重定向（含跨协议 302 与防盗链兜底）。 */
public final class Net {

    public static final String UA_IMG =
            "Mozilla/5.0 (Linux; Android 12; Pixel 5) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36";
    public static final String UA_PC =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
    public static final String UA_H5 =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 "
                    + "(KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1";

    private Net() {
    }

    /** 升级到 https、转义逗号（微博签名 URL 里的逗号必须编码）。 */
    public static String normalize(String u) {
        if (u == null) {
            return null;
        }
        String s = u.trim().replace(",", "%2C");
        if (s.startsWith("//")) {
            s = "https:" + s;
        } else if (s.startsWith("http://")) {
            s = "https://" + s.substring(7);
        }
        return s;
    }

    /**
     * 打开一个可读连接，手动跟随 301/302/303/307/308（HttpURLConnection 不跨协议跟随）。
     * withReferer=false 用于绕过新浪图床的 Referer 防盗链。
     */
    public static HttpURLConnection open(String url, String cookie,
                                         boolean withReferer, boolean video)
            throws IOException {
        String u = normalize(url);
        if (u == null || !u.startsWith("https://")) {
            throw new IOException("非法地址");
        }
        IOException last = null;
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(u).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(15000);
                c.setReadTimeout(video ? 40000 : 20000);
                c.setRequestProperty("User-Agent", video ? UA_IMG : UA_PC);
                if (withReferer) {
                    c.setRequestProperty("Referer", "https://weibo.com/");
                }
                c.setRequestProperty("Accept", video
                        ? "video/*,image/*,*/*;q=0.8"
                        : "image/webp,image/*,*/*;q=0.8");
                if (cookie != null && cookie.length() > 0) {
                    c.setRequestProperty("Cookie", cookie);
                }
                int code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = c.getHeaderField("Location");
                    String next = loc == null ? null : resolve(u, loc);
                    c.disconnect();
                    if (next == null) {
                        throw new IOException("重定向缺少 Location");
                    }
                    u = next;
                    continue;
                }
                if (code / 100 != 2) {
                    c.disconnect();
                    throw new IOException("HTTP " + code);
                }
                return c;
            } catch (IOException e) {
                if (c != null) {
                    c.disconnect();
                }
                last = e;
                throw e;
            }
        }
        throw last == null ? new IOException("重定向次数过多") : last;
    }

    static String resolve(String base, String loc) {
        try {
            String full = new URI(base).resolve(loc.trim()).toString();
            return normalize(full);
        } catch (Exception e) {
            if (loc.startsWith("http")) {
                return normalize(loc);
            }
            return null;
        }
    }
}
