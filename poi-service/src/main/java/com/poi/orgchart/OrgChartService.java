package com.poi.orgchart;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 组织架构图：把飞书多维表格的「一行一个人」拍平数据，聚合成
 * 部门 → 小组 → 角色 → 人员 的树，供前端直接渲染架构图。
 *
 * 飞书是唯一真源，本服务不落本地库；写操作直接回写飞书表。
 */
@Slf4j
@Service
public class OrgChartService {

    @Autowired
    private OrgChartBitableClient client;

    @Autowired
    private OrgChartProperties properties;

    /** 页面主数据：树 + 统计 + 配置状态 */
    public Map<String, Object> loadChart() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ready", client.isReady());
        result.put("writable", properties.isWritable());
        result.put("rootTitle", properties.getRootTitle());
        if (!client.isReady()) {
            result.put("reason", client.unavailableReason());
            result.put("tree", new JSONArray());
            result.put("total", 0);
            return result;
        }
        JSONArray records = client.listRecords();
        JSONArray tree = buildTree(records);
        int total = 0;
        for (int i = 0; i < tree.size(); i++) {
            total += tree.getJSONObject(i).getIntValue("count");
        }
        result.put("tree", tree);
        result.put("total", total);
        result.put("recordCount", records.size());
        return result;
    }

    /**
     * 聚合：部门 → 小组 → 角色 → 人员。
     * 部门 / 小组 / 角色 都为空的行归到「未分组」，避免数据静默丢失。
     */
    public JSONArray buildTree(JSONArray records) {
        Map<String, JSONObject> depts = new LinkedHashMap<>();
        for (int i = 0; i < records.size(); i++) {
            JSONObject record = records.getJSONObject(i);
            if (record == null) {
                continue;
            }
            JSONObject fields = record.getJSONObject("fields");
            String dept = text(fields, properties.getFieldDept(), "未分组");
            String group = text(fields, properties.getFieldGroup(), "未分组");
            String role = text(fields, properties.getFieldRole(), "未指定角色");
            /*
             * 姓名以「姓名」列（单选/文本）为准：人员类型字段可能被误选成别人，
             * 用它渲染会串名。只有姓名列空着时才退回人员字段里的 name。
             */
            String name = text(fields, properties.getFieldName(), "");
            JSONObject personUser = firstUser(fields.get(properties.getFieldPerson()));
            if (!StringUtils.hasText(name) && personUser != null) {
                name = firstText(personUser, "name", "en_name");
            }
            if (!StringUtils.hasText(name)) {
                // 没填姓名的行不画进架构图，但仍可在表格里维护
                continue;
            }
            JSONObject deptNode = depts.computeIfAbsent(dept, k -> {
                JSONObject node = new JSONObject(true);
                node.put("dept", k);
                node.put("count", 0);
                node.put("groups", new JSONArray());
                return node;
            });
            JSONArray groups = deptNode.getJSONArray("groups");
            JSONObject groupNode = findByName(groups, "group", group);
            if (groupNode == null) {
                groupNode = new JSONObject(true);
                groupNode.put("group", group);
                groupNode.put("count", 0);
                groupNode.put("roles", new JSONArray());
                groups.add(groupNode);
            }
            JSONArray roles = groupNode.getJSONArray("roles");
            JSONObject roleNode = findByName(roles, "role", role);
            if (roleNode == null) {
                roleNode = new JSONObject(true);
                roleNode.put("role", role);
                roleNode.put("count", 0);
                roleNode.put("people", new JSONArray());
                roles.add(roleNode);
            }
            JSONObject person = new JSONObject(true);
            person.put("recordId", record.getString("record_id"));
            person.put("name", name);
            person.put("dl", bool(fields, properties.getFieldDl()));
            person.put("pending", bool(fields, properties.getFieldPending()));
            person.put("remark", text(fields, properties.getFieldRemark(), ""));
            person.put("sort", number(fields, properties.getFieldSort()));
            // 组号：同一组号里的 PM / PC / MC 在架构图上排成同一行
            person.put("groupNo", number(fields, properties.getFieldGroupNo()));
            // 头像：只在人员字段与姓名对得上时用，否则留空由前端显示首字
            JSONObject avatar = resolveAvatar(fields, personUser, name);
            if (avatar != null) {
                person.put("avatar", avatar);
            }
            person.put("email", personUser != null ? firstText(personUser, "email") : "");
            roleNode.getJSONArray("people").add(person);
            roleNode.put("count", roleNode.getIntValue("count") + 1);
            groupNode.put("count", groupNode.getIntValue("count") + 1);
            deptNode.put("count", deptNode.getIntValue("count") + 1);
        }
        JSONArray tree = new JSONArray();
        depts.values().forEach(dept -> {
            JSONArray groups = dept.getJSONArray("groups");
            for (int gi = 0; gi < groups.size(); gi++) {
                JSONObject group = groups.getJSONObject(gi);
                JSONArray roles = group.getJSONArray("roles");
                // 角色列按 PM → PC → MC → 物料员 → 其他 固定顺序
                sortRoles(roles);
                for (int ri = 0; ri < roles.size(); ri++) {
                    sortPeople(roles.getJSONObject(ri).getJSONArray("people"));
                }
            }
            sortByString(groups, "group", false);
            tree.add(dept);
        });
        return tree;
    }

    /** 角色列排序：PM → PC → MC → 物料员 → 其他（按 roleOrder） */
    private static void sortRoles(JSONArray roles) {
        List<JSONObject> list = toList(roles);
        list.sort((a, b) -> Integer.compare(roleOrder(a.getString("role")), roleOrder(b.getString("role"))));
        rebuild(roles, list);
    }

    /** 人员排序：先按「排序」数字，再按姓名 */
    private static void sortPeople(JSONArray people) {
        List<JSONObject> list = toList(people);
        list.sort((a, b) -> {
            int c = Integer.compare(a.getIntValue("sort"), b.getIntValue("sort"));
            return c != 0 ? c : String.valueOf(a.getString("name")).compareTo(String.valueOf(b.getString("name")));
        });
        rebuild(people, list);
    }

    /** 按指定字段的文本排序；byRole 为 true 时走角色固定顺序 */
    private static void sortByString(JSONArray arr, String key, boolean byRole) {
        List<JSONObject> list = toList(arr);
        if (byRole) {
            list.sort((a, b) -> Integer.compare(roleOrder(a.getString(key)), roleOrder(b.getString(key))));
        } else {
            list.sort((a, b) -> String.valueOf(a.getString(key)).compareTo(String.valueOf(b.getString(key))));
        }
        rebuild(arr, list);
    }

    private static List<JSONObject> toList(JSONArray arr) {
        List<JSONObject> list = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject item = arr.getJSONObject(i);
            if (item != null) {
                list.add(item);
            }
        }
        return list;
    }

    private static void rebuild(JSONArray arr, List<JSONObject> sorted) {
        arr.clear();
        arr.addAll(sorted);
    }

    /** 角色列顺序：PM → PC → MC → 物料员 → 其他，尽量贴近导图习惯 */
    private static int roleOrder(String role) {
        String r = role == null ? "" : role.toUpperCase();
        if (r.startsWith("PM")) return 0;
        if (r.startsWith("PC")) return 1;
        if (r.startsWith("MC")) return 2;
        if (r.contains("物料") || r.startsWith("MAT")) return 3;
        return 9;
    }

    private static JSONObject findByName(JSONArray arr, String key, String name) {
        for (int i = 0; i < arr.size(); i++) {
            JSONObject item = arr.getJSONObject(i);
            if (item != null && name.equals(item.getString(key))) {
                return item;
            }
        }
        return null;
    }

    // ── 写操作：全部直接作用于飞书表 ─────────────────────────

    /**
     * 头像代理：把飞书头像字节流转发给浏览器。
     * 优先用 fileToken 走「下载素材」接口；否则直接用 url（人员字段的 avatar_url 可公开取）。
     */
    public void writeAvatar(String recordId, String fileToken, String url,
                            javax.servlet.http.HttpServletResponse response) throws java.io.IOException {
        if (StringUtils.hasText(fileToken)) {
            byte[] bytes = client.downloadMedia(fileToken.trim());
            if (bytes != null && bytes.length > 0) {
                response.setContentType(guessImageType(bytes));
                response.setHeader("Cache-Control", "private, max-age=86400");
                response.getOutputStream().write(bytes);
                return;
            }
        }
        if (StringUtils.hasText(url)) {
            byte[] bytes = client.fetchUrlBytes(url.trim());
            if (bytes != null && bytes.length > 0) {
                response.setContentType(guessImageType(bytes));
                response.setHeader("Cache-Control", "private, max-age=3600");
                response.getOutputStream().write(bytes);
                return;
            }
        }
        response.sendError(404);
    }

    /** 按魔数猜图片类型，避免依赖飞书返回的 content-type */
    private static String guessImageType(byte[] b) {
        if (b.length > 3 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b.length > 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) {
            return "image/jpeg";
        }
        if (b.length > 11 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F') {
            return "image/gif";
        }
        if (b.length > 11 && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        return "image/jpeg";
    }

    /** 新增人员行 */
    public String createPerson(PersonForm form) {
        requireWritable();
        JSONObject fields = toFields(form);
        String recordId = client.createRecord(fields);
        if (!StringUtils.hasText(recordId)) {
            throw new IllegalStateException("飞书未返回新行 id，新增可能未生效，请刷新核对");
        }
        return recordId;
    }

    /** 修改人员行（局部覆盖：只提交表单里的列） */
    public void updatePerson(String recordId, PersonForm form) {
        requireWritable();
        if (!StringUtils.hasText(recordId)) {
            throw new IllegalArgumentException("缺少 recordId");
        }
        if (!client.updateRecord(recordId, toFields(form))) {
            throw new IllegalStateException("飞书更新未成功，请重试");
        }
    }

    /** 删除人员行（飞书里彻底删除，不进回收站） */
    public void deletePerson(String recordId) {
        requireWritable();
        if (!StringUtils.hasText(recordId)) {
            throw new IllegalArgumentException("缺少 recordId");
        }
        List<String> ids = new ArrayList<>();
        ids.add(recordId.trim());
        if (!client.deleteRecords(ids)) {
            throw new IllegalStateException("飞书删除未成功，请重试");
        }
    }

    private void requireWritable() {
        if (!client.isReady()) {
            throw new IllegalStateException(client.unavailableReason());
        }
        if (!properties.isWritable()) {
            throw new IllegalStateException("当前为只读模式（org-chart.writable=false），请在飞书表格里维护");
        }
    }

    /** 表单 → 飞书 fields（空值不写，避免覆盖成空字符串） */
    private JSONObject toFields(PersonForm form) {
        JSONObject fields = new JSONObject();
        putText(fields, properties.getFieldDept(), form.getDept());
        putText(fields, properties.getFieldGroup(), form.getGroup());
        putText(fields, properties.getFieldRole(), form.getRole());
        putText(fields, properties.getFieldName(), form.getName());
        putText(fields, properties.getFieldRemark(), form.getRemark());
        // 人员类型字段要传 open_id 数组；只有前端给了 openId 才写（避免覆盖成空）
        if (StringUtils.hasText(properties.getFieldPerson()) && StringUtils.hasText(form.getOpenId())) {
            JSONArray users = new JSONArray();
            JSONObject u = new JSONObject();
            u.put("id", form.getOpenId().trim());
            users.add(u);
            fields.put(properties.getFieldPerson().trim(), users);
        }
        if (!StringUtils.hasText(properties.getFieldDl())) {
            return fields;
        }
        fields.put(properties.getFieldDl().trim(), Boolean.TRUE.equals(form.getDl()));
        if (StringUtils.hasText(properties.getFieldPending())) {
            fields.put(properties.getFieldPending().trim(), Boolean.TRUE.equals(form.getPending()));
        }
        if (StringUtils.hasText(properties.getFieldSort())) {
            fields.put(properties.getFieldSort().trim(), form.getSort() == null ? 0 : form.getSort());
        }
        // 组号：决定人员和谁排在同一行
        if (StringUtils.hasText(properties.getFieldGroupNo()) && form.getGroupNo() != null) {
            fields.put(properties.getFieldGroupNo().trim(), form.getGroupNo());
        }
        return fields;
    }

    private static void putText(JSONObject fields, String key, String value) {
        if (!StringUtils.hasText(key) || !StringUtils.hasText(value)) {
            return;
        }
        fields.put(key.trim(), value.trim());
    }

    // ── 字段读取：兼容文本 / 单选 / 人员 / 复选框 等类型 ─────────

    /**
     * 解析人员头像，返回 {url, fileToken}（能取到哪个给哪个）。
     * 1) 「头像」附件列：返回附件临时下载地址 + file_token
     * 2) 任意「人员」类型字段（如「角色」「负责人」列）：飞书字段里的 avatar_url
     * 都取不到返回 null，前端用姓名首字占位。
     */
    private JSONObject resolveAvatar(JSONObject fields, JSONObject personUser, String name) {
        // 人员字段里的头像只在「人」与姓名对得上时使用，否则会张冠李戴
        if (personUser != null) {
            String userName = firstText(personUser, "name", "en_name");
            boolean samePerson = StringUtils.hasText(name)
                    && (name.equals(userName) || userName.contains(name) || name.contains(userName));
            if (samePerson) {
                String url = firstText(personUser, "avatar_url", "avatar_big", "avatar_middle", "avatar_thumb");
                if (StringUtils.hasText(url)) {
                    JSONObject out = new JSONObject(true);
                    out.put("url", url);
                    return out;
                }
            }
        }
        if (fields == null) {
            return null;
        }
        String avatarField = properties.getFieldAvatar();
        if (StringUtils.hasText(avatarField)) {
            Object raw = fields.get(avatarField.trim());
            JSONObject fromAttachment = firstAttachment(raw);
            if (fromAttachment != null) {
                return fromAttachment;
            }
        }
        return null;
    }

    /** 人员类型字段第一个人的完整对象 */
    private static JSONObject firstUser(Object raw) {
        return firstObject(raw);
    }

    /** 附件字段：[{file_token, name, url, tmp_url}] */
    private static JSONObject firstAttachment(Object raw) {
        JSONObject item = firstObject(raw);
        if (item == null) {
            return null;
        }
        String url = firstText(item, "tmp_url", "url");
        String token = firstText(item, "file_token", "fileToken");
        if (!StringUtils.hasText(url) && !StringUtils.hasText(token)) {
            return null;
        }
        JSONObject out = new JSONObject(true);
        if (StringUtils.hasText(url)) {
            out.put("url", url);
        }
        if (StringUtils.hasText(token)) {
            out.put("fileToken", token);
        }
        String name = firstText(item, "name", "file_name");
        if (StringUtils.hasText(name)) {
            out.put("name", name);
        }
        return out;
    }

    /** 人员字段：[{id, name, avatar_url}] */
    private static JSONObject firstUserAvatar(Object raw) {
        JSONObject item = firstObject(raw);
        if (item == null) {
            return null;
        }
        String url = firstText(item, "avatar_url", "avatar_big", "avatar_middle", "avatar_thumb");
        if (!StringUtils.hasText(url)) {
            return null;
        }
        JSONObject out = new JSONObject(true);
        out.put("url", url);
        return out;
    }

    private static JSONObject firstObject(Object raw) {
        if (raw instanceof JSONArray) {
            JSONArray arr = (JSONArray) raw;
            if (arr.isEmpty()) {
                return null;
            }
            return arr.getJSONObject(0);
        }
        if (raw instanceof JSONObject) {
            return (JSONObject) raw;
        }
        return null;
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

    private static String text(JSONObject fields, String key, String fallback) {
        if (fields == null || !StringUtils.hasText(key)) {
            return fallback;
        }
        Object raw = fields.get(key.trim());
        String value = flatten(raw);
        return StringUtils.hasText(value) ? value : fallback;
    }

    /** 飞书字段值可能是字符串 / {text} / [{text}] / {name} / [{name}]，统一取可读文本 */
    private static String flatten(Object raw) {
        if (raw == null) {
            return "";
        }
        if (raw instanceof String || raw instanceof Number || raw instanceof Boolean) {
            return String.valueOf(raw).trim();
        }
        if (raw instanceof JSONArray) {
            JSONArray arr = (JSONArray) raw;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arr.size(); i++) {
                String part = flatten(arr.get(i));
                if (StringUtils.hasText(part)) {
                    if (sb.length() > 0) sb.append('、');
                    sb.append(part);
                }
            }
            return sb.toString();
        }
        if (raw instanceof JSONObject) {
            JSONObject obj = (JSONObject) raw;
            for (String candidate : new String[]{"text", "name", "value", "en_name"}) {
                String v = obj.getString(candidate);
                if (StringUtils.hasText(v)) {
                    return v.trim();
                }
            }
        }
        return "";
    }

    private static boolean bool(JSONObject fields, String key) {
        if (fields == null || !StringUtils.hasText(key)) {
            return false;
        }
        Object raw = fields.get(key.trim());
        if (raw instanceof Boolean) {
            return (Boolean) raw;
        }
        String v = flatten(raw);
        return "true".equalsIgnoreCase(v) || "是".equals(v) || "1".equals(v) || "Y".equalsIgnoreCase(v);
    }

    private static int number(JSONObject fields, String key) {
        if (fields == null || !StringUtils.hasText(key)) {
            return 0;
        }
        Object raw = fields.get(key.trim());
        if (raw instanceof Number) {
            return ((Number) raw).intValue();
        }
        try {
            return Integer.parseInt(flatten(raw));
        } catch (Exception e) {
            return 0;
        }
    }
}
