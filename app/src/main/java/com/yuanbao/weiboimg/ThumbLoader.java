package com.yuanbao.weiboimg;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 预览缩略图：异步加载 + 内存缓存；带 Referer / 无 Referer 两次兜底。 */
public final class ThumbLoader {

    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final LruCache<String, Bitmap> cache;
    private final String cookie;

    public ThumbLoader(String cookie) {
        this.cookie = cookie;
        int kb = (int) (Runtime.getRuntime().maxMemory() / 1024) / 8;
        cache = new LruCache<String, Bitmap>(Math.min(kb, 12 * 1024)) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };
    }

    public void load(final String url, final ImageView iv) {
        if (url == null || url.length() < 8) {
            return;
        }
        iv.setTag(url);
        Bitmap cached = cache.get(url);
        if (cached != null) {
            iv.setImageBitmap(cached);
            return;
        }
        iv.setImageBitmap(null);
        pool.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap b = fetch(url);
                iv.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!url.equals(iv.getTag())) {
                            return; // GridView 复用，位置已变
                        }
                        if (b != null) {
                            cache.put(url, b);
                            iv.setImageBitmap(b);
                        }
                    }
                });
            }
        });
    }

    private Bitmap fetch(String url) {
        for (int r = 0; r < 2; r++) {
            HttpURLConnection c = null;
            try {
                c = Net.open(url, cookie, r == 0, false);
                InputStream in = c.getInputStream();
                BitmapFactory.Options opt = new BitmapFactory.Options();
                opt.inSampleSize = 1;
                opt.inPreferredConfig = Bitmap.Config.RGB_565;
                Bitmap b = BitmapFactory.decodeStream(in, null, opt);
                in.close();
                if (b != null) {
                    return b;
                }
            } catch (Exception ignored) {
            } catch (OutOfMemoryError ignored) {
            } finally {
                if (c != null) {
                    c.disconnect();
                }
            }
        }
        return null;
    }

    public void shutdown() {
        pool.shutdownNow();
    }
}
