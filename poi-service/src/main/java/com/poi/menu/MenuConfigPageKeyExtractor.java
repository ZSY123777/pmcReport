package com.poi.menu;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 从已落库的菜单配置 JSON 提取可授权 pageKey（与前端 menuConfig 一致：有 pageKey 用 pageKey，否则用 id）。
 */
public final class MenuConfigPageKeyExtractor {

    private MenuConfigPageKeyExtractor() {
    }

    public static Set<String> fromConfigMap(Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return Collections.emptySet();
        }
        try {
            JSONObject root = JSON.parseObject(JSON.toJSONString(config));
            return fromJsonRoot(root);
        } catch (Exception e) {
            return Collections.emptySet();
        }
    }

    public static Set<String> fromConfigJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            return Collections.emptySet();
        }
        try {
            return fromJsonRoot(JSON.parseObject(json));
        } catch (Exception e) {
            return Collections.emptySet();
        }
    }

    private static Set<String> fromJsonRoot(JSONObject root) {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        if (root == null) {
            return keys;
        }
        JSONArray groups = root.getJSONArray("groups");
        if (groups != null) {
            for (int i = 0; i < groups.size(); i++) {
                JSONObject g = groups.getJSONObject(i);
                if (g == null) {
                    continue;
                }
                collectItems(g.getJSONArray("items"), keys);
                JSONArray sections = g.getJSONArray("sections");
                if (sections != null) {
                    for (int s = 0; s < sections.size(); s++) {
                        JSONObject sec = sections.getJSONObject(s);
                        if (sec != null) {
                            collectItems(sec.getJSONArray("items"), keys);
                        }
                    }
                }
            }
        }
        return keys;
    }

    private static void collectItems(JSONArray items, Set<String> keys) {
        if (items == null) {
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            JSONObject item = items.getJSONObject(i);
            if (item == null) {
                continue;
            }
            String pageKey = item.getString("pageKey");
            if (pageKey == null || pageKey.trim().isEmpty()) {
                pageKey = item.getString("id");
            }
            if (looksLikePageKey(pageKey)) {
                keys.add(pageKey.trim());
            }
        }
    }

    static boolean looksLikePageKey(String raw) {
        if (raw == null) {
            return false;
        }
        String s = raw.trim();
        if (s.isEmpty() || s.length() > 64) {
            return false;
        }
        return s.matches("^[a-zA-Z][a-zA-Z0-9_]*$");
    }
}