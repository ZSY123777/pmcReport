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

    /** 可看全部且可对全表维护、提交（含 Excel 宏提交 / 提交全部）。 */
    static final List<String> INVENTORY_REVIEWERS = Arrays.asList("孙静", "赵永晓", "admin");

    static final List<String> INVENTORY_SUBMIT_SEED = INVENTORY_REVIEWERS;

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
        ensureInventorySubmitUsers();
    }

    /** 库存全量提交白名单（可与登录名不一致时在库中补别名）。 */
    public synchronized void ensureInventorySubmitUsers() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_InventoryFullSubmitUser', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_InventoryFullSubmitUser ("
                        + "Username NVARCHAR(80) NOT NULL CONSTRAINT PK_PVA_InventoryFullSubmitUser PRIMARY KEY, "
                        + "GrantedBy NVARCHAR(80) NULL, "
                        + "CreatedAt DATETIME NOT NULL CONSTRAINT DF_PVA_InvFullSubmit_CreatedAt DEFAULT (GETDATE())"
                        + ");");
        for (String name : INVENTORY_SUBMIT_SEED) {
            jdbcTemplate.update(
                    "IF NOT EXISTS (SELECT 1 FROM dbo.PVA_InventoryFullSubmitUser "
                            + "WHERE LOWER(LTRIM(RTRIM(Username))) = LOWER(LTRIM(RTRIM(?)))) "
                            + "INSERT INTO dbo.PVA_InventoryFullSubmitUser(Username, GrantedBy) VALUES (?, ?)",
                    name, name, "seed");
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

    /**
     * 库存维护 / Excel 提交用的 MC 范围：看全部或「全量提交」白名单与 admin 一样不限制；
     * 普通 MC 仍只限本人项目。避免白名单能批量提交却不能改项目（仍卡在原项目 MC/PC）。
     */
    public String inventoryEditRestrictMc(String viewer) {
        String name = viewer == null ? "" : viewer.trim();
        if (name.isEmpty()) {
            return "";
        }
        if (isViewAll(name) || isInventoryFullSubmitUser(name)) {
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
        boolean inventoryFullSubmit = isInventoryFullSubmitUser(name);
        out.put("inventoryReviewer", Boolean.valueOf(inventoryFullSubmit));
        out.put("label", scopeLabel(name, viewAll, inventoryFullSubmit));
        return out;
    }

    /** 看全部账号只读；登录名与项目清单 MC/PC 一致时可维护本人范围数据。 */
    public boolean canEditMcData(String viewer) {
        String restrictMc = restrictMc(viewer);
        return restrictMc != null && !restrictMc.isEmpty();
    }

    /** 普通 MC 或库存全量提交白名单（孙静/赵永晓/admin 等）可改、提交全表。 */
    public boolean canEditInventoryData(String viewer) {
        return canEditMcData(viewer) || isInventoryFullSubmitUser(viewer);
    }

    /** 仅 admin / 赵永晓 / 孙静等全量账号可改 Excel「项目清单」Sheet 与维护页。 */
    public boolean canEditProjectListSheet(String viewer) {
        return isInventoryFullSubmitUser(viewer);
    }

    public boolean isInventoryReviewer(String viewer) {
        return isInventoryFullSubmitUser(viewer);
    }

    public boolean isInventoryFullSubmitUser(String viewer) {
        String name = viewer == null ? "" : viewer.trim();
        if (name.isEmpty()) {
            return false;
        }
        for (String reviewer : INVENTORY_REVIEWERS) {
            if (reviewer.equalsIgnoreCase(name)) {
                return true;
            }
        }
        ensureInventorySubmitUsers();
        Integer hit = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_InventoryFullSubmitUser "
                        + "WHERE LOWER(LTRIM(RTRIM(Username))) = ?",
                Integer.class, name.toLowerCase(Locale.ROOT));
        return hit != null && hit.intValue() > 0;
    }

    private static String scopeLabel(String name, boolean viewAll, boolean inventoryFullSubmit) {
        if (name.isEmpty()) {
            return "未登录，看不到项目数据";
        }
        if (inventoryFullSubmit && viewAll) {
            return name + " · 可看全部，可维护并提交全部明细";
        }
        if (inventoryFullSubmit) {
            return name + " · 可维护并提交全部明细";
        }
        if (viewAll) {
            return name + " · 可看全部（只读）";
        }
        return name + " · MC/PC 本人范围可改";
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
