package com.yuanbao.weiboimg;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 历史记录的纯计算逻辑（不依赖 Android 类，便于本地单测）。
 * 持久化由 {@link HistoryStore} 负责。
 */
public final class HistoryLogic {

    public static final int MAX_RECORDS = 100;
    /** 颜色档位数：按博主名映射到系统色派生出的 tonal 阶梯。 */
    public static final int COLOR_SLOTS = 6;
    /** 历史列表单击/双击判定窗口：单击延迟这么久后弹跳转确认，双击则直接重解析。 */
    public static final long TAP_WINDOW_MS = 400L;

    private HistoryLogic() {
    }

    /** 一条解析历史。 */
    public static class Record {
        public String id;          // 微博 ID
        public String author;      // 博主名
        public String url;         // 微博地址
        public String statusDate;  // 微博发布日期
        public String parseDate;   // 兼容旧数据的解析日期
        public long parseMillis;   // 兼容旧数据的解析时间戳

        /** 首次解析时间（同一条微博永远保留最早那次）。 */
        public String firstParseDate;
        public long firstParseMillis;
        /** 最后一次解析时间（每次重新解析都刷新，界面高亮显示）。 */
        public String lastParseDate;
        public long lastParseMillis;

        public Record() {
        }

        public Record(String id, String author, String url,
                      String statusDate, long parseMillis) {
            this.id = id;
            this.author = author;
            this.url = url;
            this.statusDate = statusDate;
            this.parseMillis = parseMillis;
            this.parseDate = formatParseDate(parseMillis);
            this.firstParseDate = this.parseDate;
            this.lastParseDate = this.parseDate;
            this.firstParseMillis = parseMillis;
            this.lastParseMillis = parseMillis;
        }

        /** 旧数据迁移：补出首次/最后字段，缺省时用原 parseDate。 */
        public void ensureDates() {
            if (blank(firstParseDate)) {
                firstParseDate = parseDate;
            }
            if (blank(lastParseDate)) {
                lastParseDate = parseDate;
            }
            if (firstParseMillis <= 0) {
                firstParseMillis = parseMillis;
            }
            if (lastParseMillis <= 0) {
                lastParseMillis = parseMillis;
            }
        }
    }

    /**
     * 规范化「地址」：用户粘的是链接就原样保存；只粘了纯 ID / 短码，
     * 补成可点开的详情页地址，方便以后双击回填重新解析。
     */
    public static String normalizeUrl(String raw, String id) {
        String s = raw == null ? "" : raw.trim();
        if (s.length() == 0) {
            return id == null ? "" : "https://m.weibo.cn/detail/" + id;
        }
        if (s.startsWith("http://") || s.startsWith("https://")
                || (s.contains("weibo.") && s.contains("/"))) {
            return s;
        }
        return "https://m.weibo.cn/detail/" + (id == null || id.length() == 0 ? s : id);
    }

    public static String formatParseDate(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(millis));
    }

    /** 同一博主永远拿到同一个颜色档位，便于「按博主看颜色」区分记录。 */
    public static int colorSlot(String author, int slots) {
        if (slots <= 0) {
            return 0;
        }
        int h = author == null ? 0 : author.hashCode();
        return (h & 0x7fffffff) % slots;
    }

    /**
     * 写入一条记录：同 ID 视为同一条微博，更新博主名/地址/日期并置顶，
     * 不产生重复条目；首次解析日期保留最旧那次，最后解析日期刷新为本次；
     * 超过上限时丢弃最旧的记录。
     */
    public static List<Record> merge(List<Record> existing, Record fresh, int max) {
        List<Record> out = new ArrayList<Record>();
        if (existing != null) {
            for (Record r : existing) {
                if (r != null) {
                    r.ensureDates();
                    out.add(r);
                }
            }
        }
        if (fresh == null || blank(fresh.id)) {
            return cap(out, max);
        }
        // 复制一份再改：不就地修改调用方传入的 fresh 对象（它可能被复用）
        Record add = copy(fresh);
        add.ensureDates();
        for (int i = out.size() - 1; i >= 0; i--) {
            Record old = out.get(i);
            if (add.id.equals(old.id)) {
                out.remove(i);
                // 首次永远取历史里最早那次
                if (!blank(old.firstParseDate)) {
                    add.firstParseDate = old.firstParseDate;
                }
                if (old.firstParseMillis > 0
                        && old.firstParseMillis < add.firstParseMillis) {
                    add.firstParseMillis = old.firstParseMillis;
                }
                // 最后取较新的一次（正常情况就是本次）
                if (old.lastParseMillis > add.lastParseMillis) {
                    add.lastParseMillis = old.lastParseMillis;
                    if (!blank(old.lastParseDate)) {
                        add.lastParseDate = old.lastParseDate;
                    }
                }
                add.parseDate = add.lastParseDate;
                add.parseMillis = add.lastParseMillis;
            }
        }
        out.add(0, add);
        return cap(out, max);
    }

    private static Record copy(Record s) {
        Record d = new Record();
        d.id = s.id;
        d.author = s.author;
        d.url = s.url;
        d.statusDate = s.statusDate;
        d.parseDate = s.parseDate;
        d.parseMillis = s.parseMillis;
        d.firstParseDate = s.firstParseDate;
        d.lastParseDate = s.lastParseDate;
        d.firstParseMillis = s.firstParseMillis;
        d.lastParseMillis = s.lastParseMillis;
        return d;
    }

    private static List<Record> cap(List<Record> list, int max) {
        int limit = max <= 0 ? MAX_RECORDS : max;
        if (list.size() <= limit) {
            return list;
        }
        return new ArrayList<Record>(list.subList(0, limit));
    }

    private static boolean blank(String s) {
        return s == null || s.trim().length() == 0;
    }
}
