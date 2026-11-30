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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 组织架构图 · 选人候选。
 *
 * 候选来源有两路，合并后供新增行的下拉搜索：
 * 1. **多维表格自身的人员字段**（默认「角色」列）：飞书随记录返回 name / open_id / avatar_url，
 *    不依赖通讯录权限，保证表格里出现过的人一定能搜到、且带真实头像。
 * 2. **飞书通讯录搜索**（directory/v1/employees/search）：用来覆盖表格里还没有的新人。
 *    该接口只回 open_id，姓名取不到时用 open_id 兜底展示；写入人员字段后飞书会自动渲染姓名与头像。
 *
 * 两路都失败时降级为空列表，前端提示「可直接填姓名」。
 */
@Slf4j
@Service
public class OrgChartContactClient {

    private static final String DIRECTORY_SEARCH_URL =
            "https://open.feishu.cn/open-apis/directory/v1/employees/search";
    private static final String TENANT_TOKEN_URL =
            "https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal";

    /** 表格成员缓存（避免每次输入都全量读一遍表格） */
    private volatile List<JSONObject> cache = new ArrayList<>();
    private volatile long cacheAt = 0;
    private static final long CACHE_TTL_MS = 10 * 60 * 1000L;
    /** 单次收集上限，防止超大表格拖垮页面 */
    private static final int MAX_USERS = 5000;

    /** 通讯录应用 token 缓存 */
    private volatile String tokenCache = "";
    private volatile long tokenExpireAt = 0;

    @Autowired
    private OrgChartBitableClient bitableClient;

    @Autowired
    private OrgChartProperties properties;

    /**
     * 按关键词搜索候选人：先查表格成员，再补通讯录搜索结果（去重）。
     *
     * @param keyword 姓名 / 拼音 / 英文名 / 邮箱片段；空则返回前若干人
     * @param limit   最多返回条数
     * @return [{openId,name,enName,email,avatarUrl,department}]
     */
    public List<JSONObject> searchUsers(String keyword, int limit) {
        int size = Math.min(Math.max(limit, 1), 50);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<JSONObject> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();

        // 1) 表格已有成员：姓名 / 头像最完整，优先展示
        for (JSONObject u : loadAllUsers()) {
            if (matches(u, kw) && addUnique(out, seen, u) && out.size() >= size) {
                return out;
            }
        }
        // 2) 通讯录搜索：补齐表格里还没有的新人
        if (StringUtils.hasText(kw)) {
            for (JSONObject u : searchDirectory(kw, size)) {
                if (addUnique(out, seen, u) && out.size() >= size) {
                    break;
                }
            }
        }
        return out;
    }

    private boolean matches(JSONObject u, String kw) {
        if (!StringUtils.hasText(kw)) {
            return true;
        }
        String haystack = (nz(u.getString("name")) + " "
                + nz(u.getString("enName")) + " "
                + nz(u.getString("email")) + " "
                + nz(u.getString("openId")) + " "
                + nz(u.getString("department"))).toLowerCase(Locale.ROOT);
        return haystack.contains(kw);
    }

    /** 按 openId 去重；同名无 openId 时退回按姓名去重 */
    private boolean addUnique(List<JSONObject> out, java.util.Set<String> seen, JSONObject u) {
        if (u == null) {
            return false;
        }
        String openId = nz(u.getString("openId"));
        String name = nz(u.getString("name"));
        String key = StringUtils.hasText(openId) ? openId : ("nm:" + name);
        if (!StringUtils.hasText(openId) && !StringUtils.hasText(name)) {
            return false;
        }
        if (!seen.add(key)) {
            return false;
        }
        out.add(u);
        return true;
    }

    /** 是否已经成功拉到过通讯录（前端可据此提示是否要开通权限） */
    public boolean isAvailable() {
        return !cache.isEmpty();
    }

    /** 清缓存（改了权限范围后不必重启服务） */
    public void invalidateCache() {
        cache = new ArrayList<>();
        cacheAt = 0;
        tokenCache = "";
        tokenExpireAt = 0;
    }

    // ── 飞书通讯录搜索（补新人） ─────────────────────────────

    /**
     * 调 directory/v1/employees/search 搜全公司。
     *
     * 该接口按姓名/拼音/邮箱命中人员并返回 open_id；但当前租户未对应用放开
     * 「字段读取」权限，姓名等字段会进 abnormals（field_errors=2003）。
     * 所以这里用 open_id 作为兜底显示名，写回人员字段后飞书会自动渲染真实姓名与头像。
     */
    private List<JSONObject> searchDirectory(String keyword, int limit) {
        List<JSONObject> out = new ArrayList<>();
        String token = tenantToken();
        if (!StringUtils.hasText(token)) {
            return out;
        }
        JSONObject page = new JSONObject();
        page.put("page_size", Math.max(limit, 10));
        JSONObject body = new JSONObject(true);
        body.put("query", keyword);
        body.put("page_request", page);
        // 必须显式声明字段才会触发人员匹配；本租户未放开字段读取，
        // 命中的 open_id 会落在 abnormals 里（field_errors=2003），从中取出即可。
        JSONArray required = new JSONArray();
        required.add("name");
        body.put("required_fields", required);
        try (HttpResponse response = HttpRequest.post(DIRECTORY_SEARCH_URL)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json; charset=utf-8")
                .body(body.toJSONString())
                .timeout(15000)
                .execute()) {
            String raw = response.body();
            JSONObject json = JSON.parseObject(raw);
            if (json == null || json.getIntValue("code") != 0) {
                log.warn("组织架构图：通讯录搜索失败 resp={}", snippet(raw));
                return out;
            }
            JSONObject data = json.getJSONObject("data");
            if (data == null) {
                return out;
            }
            JSONArray employees = data.getJSONArray("employees");
            if (employees != null) {
                for (int i = 0; i < employees.size(); i++) {
                    JSONObject one = employees.getJSONObject(i);
                    if (one == null) {
                        continue;
                    }
                    String openId = firstText(one, "id", "open_id");
                    String name = firstText(one, "name", "employee_name");
                    out.add(buildItem(openId, StringUtils.hasText(name) ? name : openId,
                            firstText(one, "en_name"), firstText(one, "email"),
                            firstText(one, "avatar_url"), "", ""));
                }
            }
            // 命中但字段被拒：至少把 open_id 交给前端可选
            JSONArray abnormals = data.getJSONArray("abnormals");
            if (abnormals != null) {
                for (int i = 0; i < abnormals.size(); i++) {
                    JSONObject one = abnormals.getJSONObject(i);
                    if (one == null) {
                        continue;
                    }
                    String openId = firstText(one, "id");
                    if (StringUtils.hasText(openId)) {
                        out.add(buildItem(openId, openId, null, null, null, "", ""));
                    }
                }
            }
        } catch (Exception e) {
            log.warn("组织架构图：通讯录搜索异常: {}", e.getMessage());
        }
        return out;
    }

    /** 通讯录应用 token：优先专用通讯录应用，未配置回退读写表格应用 */
    private String tenantToken() {
        long now = Instant.now().getEpochSecond();
        if (StringUtils.hasText(tokenCache) && now < tokenExpireAt - 60) {
            return tokenCache;
        }
        String appId = properties.hasDedicatedContactApp()
                ? properties.resolveContactAppId() : properties.resolveAppId();
        String appSecret = properties.hasDedicatedContactApp()
                ? properties.resolveContactAppSecret() : properties.resolveAppSecret();
        JSONObject req = new JSONObject();
        req.put("app_id", appId);
        req.put("app_secret", appSecret);
        try (HttpResponse response = HttpRequest.post(TENANT_TOKEN_URL)
                .body(req.toJSONString())
                .timeout(15000)
                .execute()) {
            JSONObject json = JSON.parseObject(response.body());
            if (json == null || json.getIntValue("code") != 0) {
                log.warn("组织架构图：通讯录取 token 失败 appId={} resp={}", appId, snippet(response.body()));
                return null;
            }
            String token = json.getString("tenant_access_token");
            tokenCache = token;
            tokenExpireAt = now + Math.max(json.getIntValue("expire"), 300);
            return token;
        } catch (Exception e) {
            log.warn("组织架构图：通讯录取 token 异常: {}", e.getMessage());
            return null;
        }
    }

    private static String snippet(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        return s.length() > 400 ? s.substring(0, 400) + "…" : s;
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
            List<JSONObject> fetched = extractMembersFromRecords();
            if (!fetched.isEmpty()) {
                cache = fetched;
                cacheAt = System.currentTimeMillis();
                log.info("组织架构图：候选成员已从表格人员字段加载 {} 人", fetched.size());
            }
            return fetched;
        }
    }

    // ── 从多维表格人员字段提取候选成员 ─────────────────────────

    /**
     * 表格里的「人员」类型字段（默认「角色」列）由飞书自动带出 name / open_id / avatar_url，
     * 这些信息随记录一起返回，**不依赖任何通讯录权限**，也不会被「通讯录权限范围」裁剪。
     * 因此选人下拉直接复用表格已有成员，保证一定有姓名和头像。
     */
    private List<JSONObject> extractMembersFromRecords() {
        List<JSONObject> out = new ArrayList<>();
        JSONArray records;
        try {
            records = bitableClient.listRecords();
        } catch (Exception e) {
            log.warn("组织架构图：读取表格成员失败: {}", e.getMessage());
            return out;
        }
        if (records == null) {
            return out;
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        String personField = StringUtils.hasText(properties.getFieldPerson())
                ? properties.getFieldPerson().trim() : "角色";
        String nameField = StringUtils.hasText(properties.getFieldName())
                ? properties.getFieldName().trim() : "姓名";
        String deptField = StringUtils.hasText(properties.getFieldDept())
                ? properties.getFieldDept().trim() : "部门";
        String roleField = StringUtils.hasText(properties.getFieldRole())
                ? properties.getFieldRole().trim() : "角色名";

        for (int i = 0; i < records.size(); i++) {
            JSONObject rec = records.getJSONObject(i);
            if (rec == null) {
                continue;
            }
            JSONObject fields = rec.getJSONObject("fields");
            if (fields == null) {
                continue;
            }
            String dept = textOf(fields.get(deptField));
            String role = textOf(fields.get(roleField));
            String textName = textOf(fields.get(nameField));

            JSONArray persons = asArray(fields.get(personField));
            if (persons != null && !persons.isEmpty()) {
                for (int j = 0; j < persons.size(); j++) {
                    JSONObject p = persons.getJSONObject(j);
                    if (p == null) {
                        continue;
                    }
                    String openId = firstText(p, "id", "open_id");
                    String name = firstText(p, "name");
                    if (!StringUtils.hasText(name)) {
                        name = textName;
                    }
                    if (!StringUtils.hasText(name) && !StringUtils.hasText(openId)) {
                        continue;
                    }
                    String key = StringUtils.hasText(openId) ? openId : ("nm:" + name);
                    if (!seen.add(key)) {
                        continue;
                    }
                    out.add(buildItem(openId, name, firstText(p, "en_name"),
                            firstText(p, "email"), firstText(p, "avatar_url"), dept, role));
                }
            }
            // 人员字段为空时，至少把文本姓名收进候选，避免漏人
            if (StringUtils.hasText(textName) && seen.add("nm:" + textName)) {
                out.add(buildItem("", textName, "", "", "", dept, role));
            }
        }
        return out;
    }

    private JSONObject buildItem(String openId, String name, String enName,
                                 String email, String avatarUrl, String dept, String role) {
        JSONObject item = new JSONObject(true);
        item.put("openId", openId == null ? "" : openId);
        item.put("name", name == null ? "" : name);
        item.put("enName", enName == null ? "" : enName);
        item.put("email", email == null ? "" : email);
        item.put("avatarUrl", avatarUrl == null ? "" : avatarUrl);
        StringBuilder d = new StringBuilder();
        if (StringUtils.hasText(dept)) {
            d.append(dept.trim());
        }
        if (StringUtils.hasText(role)) {
            if (d.length() > 0) {
                d.append('·');
            }
            d.append(role.trim());
        }
        item.put("department", d.toString());
        return item;
    }

    /** 兼容人员字段的两种形态：[{...}] 或单个 {...} */
    private static JSONArray asArray(Object raw) {
        if (raw instanceof JSONArray) {
            return (JSONArray) raw;
        }
        if (raw instanceof JSONObject) {
            JSONArray arr = new JSONArray();
            arr.add(raw);
            return arr;
        }
        return null;
    }

    /** 文本 / 单选 / 富文本字段统一取字符串 */
    private static String textOf(Object raw) {
        if (raw == null) {
            return "";
        }
        if (raw instanceof String) {
            return ((String) raw).trim();
        }
        if (raw instanceof JSONObject) {
            JSONObject o = (JSONObject) raw;
            String t = firstText(o, "text", "name", "value");
            return t == null ? "" : t;
        }
        if (raw instanceof JSONArray) {
            JSONArray arr = (JSONArray) raw;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arr.size(); i++) {
                String one = textOf(arr.get(i));
                if (StringUtils.hasText(one)) {
                    if (sb.length() > 0) {
                        sb.append('、');
                    }
                    sb.append(one);
                }
            }
            return sb.toString();
        }
        return String.valueOf(raw).trim();
    }

    /** null → 空串，避免拼接出 "null" */
    private static String nz(String v) {
        return v == null ? "" : v;
    }

    /** 依次尝试多个候选键，取第一个非空字符串 */
    private static String firstText(JSONObject obj, String... keys) {
        if (obj == null) {
            return null;
        }
        for (String key : keys) {
            Object v = obj.get(key);
            if (v == null) {
                continue;
            }
            String s = String.valueOf(v).trim();
            if (!s.isEmpty() && !"null".equalsIgnoreCase(s)) {
                return s;
            }
        }
        return null;
    }
}