package com.poi.orgchart;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 组织架构图 · 飞书通讯录选人。
 *
 * 目标：复刻多维表格「人员」字段直接选通讯录的体验 —— 输入姓名/拼音/邮箱，
 * 选中后自动带出姓名、飞书头像、open_id，写入表格人员字段。
 *
 * 实现说明：飞书 search/v1/user 需要 user_access_token（应用身份调不通），
 * contact/v3 的按部门查询用 tenant_access_token 可行，因此这里
 * 先分页拉全量人员并缓存一段时间，再在本地做模糊匹配（团队规模几十到几千人都够快）。
 *
 * 前置条件（开放平台，可选）：开通 contact:user.base:readonly（含 department 则开通部门只读），
 * 并把「通讯录权限范围」设为该应用可访问的部门（一般是全员），发布版本后生效。
 * 不开通不影响架构图读写：姓名走表格「姓名」列，头像退化为姓名首字。
 */
@Slf4j
@Service
public class OrgChartContactClient {

    private static final String USERS_BY_DEPT_URL =
            "https://open.feishu.cn/open-apis/contact/v3/users/find_by_department";

    /** 人员缓存（避免每次输入都全量拉一遍） */
    private volatile List<JSONObject> cache = new ArrayList<>();
    private volatile long cacheAt = 0;
    private static final long CACHE_TTL_MS = 10 * 60 * 1000L;
    /** 单次全量拉取上限，防止超大租户拖垮页面 */
    private static final int MAX_USERS = 5000;

    @Autowired
    private OrgChartBitableClient bitableClient;

    @Autowired
    private OrgChartProperties properties;

    /**
     * 按关键词搜索通讯录人员。
     *
     * @param keyword 姓名 / 拼音 / 英文名 / 邮箱片段；空则返回前若干人
     * @param limit   最多返回条数
     * @return [{openId,name,enName,email,avatarUrl,department}]
     */
    public List<JSONObject> searchUsers(String keyword, int limit) {
        int size = Math.min(Math.max(limit, 1), 50);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<JSONObject> all = loadAllUsers();
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject u : all) {
            if (!StringUtils.hasText(kw)) {
                out.add(u);
            } else {
                String haystack = (nz(u.getString("name")) + " "
                        + nz(u.getString("enName")) + " "
                        + nz(u.getString("email")) + " "
                        + nz(u.getString("department"))).toLowerCase(Locale.ROOT);
                if (haystack.contains(kw)) {
                    out.add(u);
                }
            }
            if (out.size() >= size) {
                break;
            }
        }
        return out;
    }

    /** 是否已经成功拉到过通讯录（前端可据此提示是否要开通权限） */
    public boolean isAvailable() {
        return !cache.isEmpty();
    }

    /** 清缓存（改了权限范围后不必重启服务） */
    public void invalidateCache() {
        cache = new ArrayList<>();
        cacheAt = 0;
    }

    // ── 全量拉取 ─────────────────────────────────────────

    private List<JSONObject> loadAllUsers() {
        long now = System.currentTimeMillis();
        List<JSONObject> snapshot = cache;
        if (!snapshot.isEmpty() && now - cacheAt < CACHE_TTL_MS) {
            return snapshot;
        }
        synchronized (this) {
            if (!cache.isEmpty() && System.currentTimeMillis() - cacheAt < CACHE_TTL_MS) {
                return cache;
            }
            List<JSONObject> fetched = fetchFromRootDepartment();
            if (!fetched.isEmpty()) {
                cache = fetched;
                cacheAt = System.currentTimeMillis();
                log.info("组织架构图：通讯录已加载 {} 人", fetched.size());
            }
            return fetched;
        }
    }

    /**
     * 从根部门（department_id=0）分页拉取全部人员。
     * department_id_type 用 open_department_id，根部门固定传 0。
     */
    private List<JSONObject> fetchFromRootDepartment() {
        List<JSONObject> out = new ArrayList<>();
        String token = bitableClient.tenantToken();
        String pageToken = "";
        for (int page = 0; page < 60 && out.size() < MAX_USERS; page++) {
            String url = USERS_BY_DEPT_URL
                    + "?department_id=0"
                    + "&department_id_type=open_department_id"
                    + "&user_id_type=open_id"
                    + "&page_size=50";
            if (StringUtils.hasText(pageToken)) {
                url += "&page_token=" + pageToken;
            }
            JSONObject json = get(url, token, "find_by_department");
            JSONObject data = json.getJSONObject("data");
            if (data == null) {
                break;
            }
            JSONArray items = data.getJSONArray("items");
            if (items != null) {
                for (int i = 0; i < items.size(); i++) {
                    JSONObject item = toItem(items.getJSONObject(i));
                    if (item != null) {
                        out.add(item);
                    }
                }
            }
            if (!data.getBooleanValue("has_more")) {
                break;
            }
            pageToken = data.getString("page_token");
            if (!StringUtils.hasText(pageToken)) {
                break;
            }
        }
        return out;
    }

    /** 通讯录原始 user 对象 → 前端要的精简结构 */
    private JSONObject toItem(JSONObject u) {
        if (u == null) {
            return null;
        }
        String openId = firstText(u, "open_id", "user_id");
        if (!StringUtils.hasText(openId)) {
            return null;
        }
        String name = firstText(u, "name");
        String enName = firstText(u, "en_name");
        JSONObject item = new JSONObject(true);
        item.put("openId", openId);
        item.put("name", StringUtils.hasText(name) ? name : enName);
        item.put("enName", enName);
        item.put("email", firstText(u, "email"));
        item.put("avatarUrl", firstText(u, "avatar_big", "avatar_url", "avatar_middle", "avatar_thumb"));
        item.put("department", joinIds(u.getJSONArray("department_ids")));
        return item;
    }

    private static String joinIds(JSONArray arr) {
        if (arr == null || arr.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.size(); i++) {
            if (sb.length() > 0) {
                sb.append('、');
            }
            sb.append(arr.getString(i));
        }
        return sb.toString();
    }

    private static String firstText(JSONObject obj, String... keys) {
        for (String key : keys) {
            String v = obj.getString(key);
            if (StringUtils.hasText(v)) {
                return v.trim();
            }
        }
        return "";
    }

    private static String nz(String v) {
        return v == null ? "" : v;
    }

    private JSONObject get(String url, String token, String action) {
        try (HttpResponse response = HttpRequest.get(url)
                .header("Authorization", "Bearer " + token)
                .timeout(20000)
                .execute()) {
            return check(action, response.body());
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("调用飞书 " + action + " 失败：" + e.getMessage());
        }
    }

    private JSONObject check(String action, String body) {
        JSONObject json = JSON.parseObject(body);
        if (json == null || json.getIntValue("code") != 0) {
            String snippet = body == null ? "" : body.trim();
            if (snippet.length() > 500) {
                snippet = snippet.substring(0, 500) + "…";
            }
            log.warn("组织架构图：通讯录 {} 失败 appId={} resp={}", action, properties.maskAppId(), snippet);
            throw new IllegalStateException(humanError(json, snippet));
        }
        return json;
    }

    /** 把飞书常见报错翻成可操作的中文 */
    private String humanError(JSONObject json, String snippet) {
        int code = json == null ? -1 : json.getIntValue("code");
        String msg = json == null ? "" : nz(json.getString("msg"));
        if (code == 40004 || msg.contains("no dept authority") || msg.contains("no user authority")) {
            return "飞书应用没有通讯录数据权限（可选功能，不影响架构图保存）：开放平台 →「通讯录权限范围」→ 选择允许访问的部门"
                    + "（一般选全部），并确认已开通 contact:user.base:readonly，然后创建版本并发布";
        }
        if (snippet.contains("99991672") || snippet.toLowerCase().contains("contact:")) {
            return "飞书应用未开通通讯录权限（可选功能，不影响架构图保存）：开放平台 → 权限管理 → 开通 contact:user.base:readonly"
                    + "（按部门查还需 contact:department.base:readonly），然后创建版本并发布";
        }
        if (snippet.contains("99991663")) {
            return "飞书访问令牌无效：请确认应用的 AppId/Secret 与「通讯录权限范围」属于同一个应用";
        }
        return "通讯录查询失败：" + snippet;
    }
}
