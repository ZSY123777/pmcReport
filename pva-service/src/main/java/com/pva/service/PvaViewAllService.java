package com.pva.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class PvaViewAllService {

    static final List<String> SEED = Arrays.asList(
            "李敏", "刘贺西", "孙静", "赵永晓", "admin");

    /** 未匹配项目库存由这些人认领、维护并一键提交。 */
    static final List<String> INVENTORY_REVIEWERS = Arrays.asList("孙静", "赵永晓", "admin");

    private final JdbcTemplate jdbcTemplate;

    public PvaViewAllService(@Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public synchronized void ensure() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_ViewAllUser', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_ViewAllUser ("
                        + "Username NVARCHAR(80) NOT NULL CONSTRAINT PK_PVA_ViewAllUser PRIMARY KEY, "
                        + "GrantedBy NVARCHAR(80) NULL, "
                        + "CreatedAt DATETIME NOT NULL CONSTRAINT DF_PVA_ViewAllUser_CreatedAt DEFAULT (GETDATE())"
                        + ");");
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_ViewAllUser", Integer.class);
        if (count == null || count.intValue() == 0) {
            for (String name : SEED) {
                jdbcTemplate.update(
                        "INSERT INTO dbo.PVA_ViewAllUser(Username, GrantedBy) VALUES (?, ?)",
                        name, "seed");
            }
        }
    }

    public String restrictMc(String viewer) {
        String name = viewer == null ? "" : viewer.trim();
        if (name.isEmpty()) {
            return "";
        }
        if (isViewAll(name)) {
            return null;
        }
        return name;
    }

    public boolean isViewAll(String viewer) {
        ensure();
        String name = viewer == null ? "" : viewer.trim();
        if (name.isEmpty()) {
            return false;
        }
        Integer hit = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_ViewAllUser WHERE LOWER(LTRIM(RTRIM(Username))) = ?",
                Integer.class, name.toLowerCase(Locale.ROOT));
        return hit != null && hit.intValue() > 0;
    }

    public Map<String, Object> scope(String viewer) {
        ensure();
        String name = viewer == null ? "" : viewer.trim();
        boolean viewAll = isViewAll(name);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("mc", name);
        out.put("viewAll", Boolean.valueOf(viewAll));
        out.put("canEdit", Boolean.valueOf(canEditInventoryData(name)));
        out.put("inventoryReviewer", Boolean.valueOf(isInventoryReviewer(name)));
        out.put("label", scopeLabel(name, viewAll));
        return out;
    }

    /** 看全部账号只读；普通 MC 可维护本人数据。 */
    public boolean canEditMcData(String viewer) {
        String restrictMc = restrictMc(viewer);
        return restrictMc != null && !restrictMc.isEmpty();
    }

    /** 普通 MC 或未匹配项目审核人（孙静/赵永晓/admin）可改库存。 */
    public boolean canEditInventoryData(String viewer) {
        return canEditMcData(viewer) || isInventoryReviewer(viewer);
    }

    public boolean isInventoryReviewer(String viewer) {
        String name = viewer == null ? "" : viewer.trim();
        if (name.isEmpty()) {
            return false;
        }
        for (String reviewer : INVENTORY_REVIEWERS) {
            if (reviewer.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private static String scopeLabel(String name, boolean viewAll) {
        if (name.isEmpty()) {
            return "未登录，看不到项目数据";
        }
        if (isInventoryReviewerName(name)) {
            return name + " · 可看全部，未匹配项目可维护";
        }
        if (viewAll) {
            return name + " · 可看全部（只读）";
        }
        return name + " · 仅本人可改";
    }

    private static boolean isInventoryReviewerName(String name) {
        for (String reviewer : INVENTORY_REVIEWERS) {
            if (reviewer.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    public List<String> list() {
        ensure();
        List<String> names = jdbcTemplate.queryForList(
                "SELECT Username FROM dbo.PVA_ViewAllUser ORDER BY Username", String.class);
        List<String> out = new ArrayList<String>();
        for (String name : names) {
            if (name != null && !name.trim().isEmpty()) {
                out.add(name.trim());
            }
        }
        return out;
    }

    public List<String> save(String actor, List<String> usernames) {
        ensure();
        String who = actor == null ? "" : actor.trim();
        if (!isViewAll(who) && !isSeedName(who)) {
            throw new IllegalArgumentException("只有已分配「PVA 看全部」的用户才能改这份名单");
        }
        LinkedHashSet<String> uniq = new LinkedHashSet<String>();
        if (usernames != null) {
            for (String raw : usernames) {
                String name = raw == null ? "" : raw.trim();
                if (!name.isEmpty()) {
                    uniq.add(name);
                }
            }
        }
        if (!who.isEmpty()) {
            uniq.add(who);
        }
        jdbcTemplate.update("DELETE FROM dbo.PVA_ViewAllUser");
        for (String name : uniq) {
            jdbcTemplate.update(
                    "INSERT INTO dbo.PVA_ViewAllUser(Username, GrantedBy) VALUES (?, ?)",
                    name, who);
        }
        return list();
    }

    private static boolean isSeedName(String name) {
        for (String item : SEED) {
            if (item.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }
}
