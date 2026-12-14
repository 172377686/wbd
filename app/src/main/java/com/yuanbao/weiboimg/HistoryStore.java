package com.yuanbao.weiboimg;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 历史记录持久化：只保存解析过的微博元信息（博主、地址、微博日期、首次/最后解析日期），
 * 不保存任何媒体文件、Cookie 或下载内容。数据只在本机 SharedPreferences 里。
 */
public final class HistoryStore {

    private static final String PREF = "weibo_history";
    private static final String KEY = "records";

    private final SharedPreferences sp;

    public HistoryStore(Context ctx) {
        // 用 applicationContext，避免持有 Activity 引用
        sp = ctx.getApplicationContext()
                .getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** 按写入顺序（最新在前）返回全部记录；兼容 v2.8 只有 parseDate 的旧数据。 */
    public List<HistoryLogic.Record> load() {
        List<HistoryLogic.Record> out = new ArrayList<HistoryLogic.Record>();
        String raw = sp.getString(KEY, "");
        if (raw == null || raw.length() == 0) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                HistoryLogic.Record r = new HistoryLogic.Record();
                r.id = o.optString("id", "");
                r.author = o.optString("author", "");
                r.url = o.optString("url", "");
                r.statusDate = o.optString("statusDate", "");
                r.parseDate = o.optString("parseDate", "");
                r.parseMillis = o.optLong("parseMillis", 0L);
                r.firstParseDate = o.optString("firstParseDate", "");
                r.lastParseDate = o.optString("lastParseDate", "");
                r.firstParseMillis = o.optLong("firstParseMillis", 0L);
                r.lastParseMillis = o.optLong("lastParseMillis", 0L);
                r.ensureDates();
                if (r.id.length() > 0) {
                    out.add(r);
                }
            }
        } catch (Exception ignored) {
            // 旧数据损坏时从空列表开始，不影响主流程
        }
        return out;
    }

    /** 同 ID 更新并置顶（保留首次、刷新最后），最多保留 HistoryLogic.MAX_RECORDS 条。 */
    public void upsert(HistoryLogic.Record fresh) {
        List<HistoryLogic.Record> merged =
                HistoryLogic.merge(load(), fresh, HistoryLogic.MAX_RECORDS);
        JSONArray arr = new JSONArray();
        for (HistoryLogic.Record r : merged) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", nullToEmpty(r.id));
                o.put("author", nullToEmpty(r.author));
                o.put("url", nullToEmpty(r.url));
                o.put("statusDate", nullToEmpty(r.statusDate));
                o.put("parseDate", nullToEmpty(r.parseDate));
                o.put("parseMillis", r.parseMillis);
                o.put("firstParseDate", nullToEmpty(r.firstParseDate));
                o.put("lastParseDate", nullToEmpty(r.lastParseDate));
                o.put("firstParseMillis", r.firstParseMillis);
                o.put("lastParseMillis", r.lastParseMillis);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        sp.edit().putString(KEY, arr.toString()).apply();
    }

    public int size() {
        return load().size();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
