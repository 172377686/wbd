package com.yuanbao.weiboimg;

import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * 目录结构（v2.2 起）：
 *
 * <pre>
 * DCIM/WeiboOrig/&lt;博主名&gt;/图片/   ← 静态原图
 * DCIM/WeiboOrig/&lt;博主名&gt;/视频/   ← Live Photo 动态视频、原始视频
 * </pre>
 *
 * Android 10+ 的 MediaStore 限制：Images 表的一级目录只能是 DCIM/Pictures，
 * Video 表只能是 DCIM/Movies。要让图片和视频落在**同一个博主文件夹**里，
 * 唯一两边都允许的根就是 DCIM，所以整个 WeiboOrig 挂在 DCIM 下。
 *
 * 旧版文件在 Pictures/WeiboOrig/&lt;微博ID&gt; 与 Movies/WeiboOrig/&lt;微博ID&gt;，
 * 本类完全不读写那些路径；同名覆盖也带 RELATIVE_PATH 精确匹配，不会碰到旧文件。
 */
public final class FileSaver {

    public static final String ROOT = "WeiboOrig";
    /** 一级目录必须是 DCIM，见类注释。 */
    public static final String BASE = "DCIM/" + ROOT;
    public static final String SUB_IMAGE = "图片";
    public static final String SUB_VIDEO = "视频";
    public static final String FALLBACK_AUTHOR = "未知博主";

    /** 视频写入句柄，支持失败时回滚删除占位文件。 */
    public static class Sink {
        public OutputStream os;
        public Uri uri;
        public File file;
        public boolean legacy;
        /** 复用已存在的媒体行；失败时不能删，否则会毁掉上一次成功的下载。 */
        public boolean reused;
        public String path;
    }

    private FileSaver() {
    }

    /**
     * 把博主昵称清洗成合法目录名：保留中文与 emoji，替换文件系统非法字符与控制字符，
     * 去掉首尾空白/点，避免 "." ".." 与路径穿越，长度上限 60 且不切断代理对。
     */
    static String folderName(String author) {
        if (author == null) {
            return FALLBACK_AUTHOR;
        }
        String s = author.trim();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                sb.append('_');
                continue;
            }
            switch (c) {
                case '/': case '\\': case ':': case '*': case '?':
                case '"': case '<': case '>': case '|':
                    sb.append('_');
                    break;
                default:
                    sb.append(c);
            }
        }
        s = sb.toString().trim();
        while (s.startsWith(".") || s.startsWith(" ")) {
            s = s.substring(1);
        }
        while (s.endsWith(".") || s.endsWith(" ")) {
            s = s.substring(0, s.length() - 1);
        }
        if (s.length() > 60) {
            s = s.substring(0, 60);
            // 避免把 emoji / 生僻字的代理对切一半
            if (Character.isHighSurrogate(s.charAt(s.length() - 1))) {
                s = s.substring(0, s.length() - 1);
            }
            s = s.trim();
        }
        if (s.length() == 0 || ".".equals(s) || "..".equals(s)) {
            return FALLBACK_AUTHOR;
        }
        return s;
    }

    /** MediaStore 的相对路径；纯字符串方法，便于单测。 */
    static String relativePath(String author, boolean video) {
        return BASE + "/" + folderName(author) + "/" + (video ? SUB_VIDEO : SUB_IMAGE);
    }

    /** 给用户看的路径文案。 */
    static String describePath(String author, boolean video, String name) {
        return "存储 / DCIM / " + ROOT + " / " + folderName(author)
                + " / " + (video ? SUB_VIDEO : SUB_IMAGE) + " / " + name;
    }

    public static String saveImage(Context ctx, byte[] data, String name,
                                   String mime, String author) throws IOException {
        final String rel = relativePath(author, false);
        String path = describePath(author, false, name);
        if (Build.VERSION.SDK_INT >= 29) {
            Uri collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            // 同名且同目录才覆盖；只按文件名查会误命中旧版目录里的文件并把它改掉。
            Uri uri = findByName(ctx, collection, name, rel);
            boolean reused = uri != null;
            if (!reused) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                v.put(MediaStore.Images.Media.MIME_TYPE, mime);
                v.put(MediaStore.Images.Media.RELATIVE_PATH, rel);
                v.put(MediaStore.Images.Media.IS_PENDING, 1);
                uri = ctx.getContentResolver().insert(collection, v);
                if (uri == null) {
                    throw new IOException("MediaStore 插入失败");
                }
            }
            OutputStream os = ctx.getContentResolver().openOutputStream(uri);
            if (os == null) {
                if (!reused) {
                    ctx.getContentResolver().delete(uri, null, null);
                }
                throw new IOException("无法打开图片输出流");
            }
            try {
                os.write(data);
                os.flush();
            } catch (IOException e) {
                if (!reused) {
                    ctx.getContentResolver().delete(uri, null, null);
                }
                throw e;
            } finally {
                os.close();
            }
            if (!reused) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.Images.Media.IS_PENDING, 0);
                ctx.getContentResolver().update(uri, done, null, null);
            }
            return (reused ? "已覆盖 · " : "") + path;
        }
        File dir = legacyDir(author, false);
        File f = new File(dir, name);
        writeFile(f, data);
        scan(ctx, f);
        return f.getAbsolutePath();
    }

    public static Sink openVideo(Context ctx, String name, String mime,
                                 String author) throws IOException {
        final String rel = relativePath(author, true);
        Sink s = new Sink();
        s.path = describePath(author, true, name);
        if (Build.VERSION.SDK_INT >= 29) {
            Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
            Uri uri = findByName(ctx, collection, name, rel);
            s.reused = uri != null;
            if (!s.reused) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Video.Media.DISPLAY_NAME, name);
                v.put(MediaStore.Video.Media.MIME_TYPE, mime);
                v.put(MediaStore.Video.Media.RELATIVE_PATH, rel);
                v.put(MediaStore.Video.Media.IS_PENDING, 1);
                uri = ctx.getContentResolver().insert(collection, v);
                if (uri == null) {
                    throw new IOException("MediaStore 插入失败");
                }
            }
            OutputStream os = ctx.getContentResolver().openOutputStream(uri);
            if (os == null) {
                if (!s.reused) {
                    ctx.getContentResolver().delete(uri, null, null);
                }
                throw new IOException("无法打开视频输出流");
            }
            s.uri = uri;
            s.os = os;
            return s;
        }
        s.legacy = true;
        File f = new File(legacyDir(author, true), name);
        s.file = f;
        s.reused = f.exists();
        s.os = new FileOutputStream(f);
        s.path = f.getAbsolutePath();
        return s;
    }

    /** 下载成功：结束 IS_PENDING / 触发媒体扫描。 */
    public static void finishVideo(Context ctx, Sink s) throws IOException {
        try {
            s.os.flush();
        } finally {
            s.os.close();
        }
        if (s.legacy) {
            scan(ctx, s.file);
            return;
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.Video.Media.IS_PENDING, 0);
        ctx.getContentResolver().update(s.uri, done, null, null);
    }

    /** 下载失败：删掉占位行或半成品文件，避免留下空文件。 */
    public static void discardVideo(Context ctx, Sink s) {
        try {
            s.os.close();
        } catch (Exception ignored) {
        }
        // 复用的行属于上一次成功的下载，本次失败不能把它删掉
        if (s.reused) {
            return;
        }
        try {
            if (s.legacy) {
                if (s.file != null && s.file.exists()) {
                    s.file.delete();
                }
            } else if (s.uri != null) {
                ctx.getContentResolver().delete(s.uri, null, null);
            }
        } catch (Exception ignored) {
        }
    }

    /** 按「文件名 + 相对路径」精确查同名媒体行，避免覆盖旧版目录里的内容。 */
    private static Uri findByName(Context ctx, Uri collection, String name, String rel) {
        Cursor c = null;
        try {
            String col = MediaStore.MediaColumns.RELATIVE_PATH;
            String sel = MediaStore.MediaColumns.DISPLAY_NAME + "=? AND ("
                    + col + "=? OR " + col + "=?)";
            c = ctx.getContentResolver().query(collection,
                    new String[]{MediaStore.MediaColumns._ID},
                    sel, new String[]{name, rel, rel + "/"}, null);
            if (c != null && c.moveToFirst()) {
                return ContentUris.withAppendedId(collection, c.getLong(0));
            }
        } catch (Exception ignored) {
            // 查询失败就按新建处理，不影响主流程
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    /** Android 9 及以下：DCIM/WeiboOrig/&lt;博主名&gt;/图片|视频。 */
    private static File legacyDir(String author, boolean video) throws IOException {
        File base = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM);
        File dir = new File(base, ROOT + "/" + folderName(author)
                + "/" + (video ? SUB_VIDEO : SUB_IMAGE));
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("无法创建目录：" + dir.getAbsolutePath());
        }
        return dir;
    }

    private static void writeFile(File f, byte[] data) throws IOException {
        FileOutputStream fos = new FileOutputStream(f);
        try {
            fos.write(data);
            fos.flush();
        } finally {
            fos.close();
        }
    }

    private static void scan(Context ctx, File f) {
        try {
            ctx.sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE,
                    Uri.fromFile(f)));
        } catch (Exception ignored) {
        }
    }
}
