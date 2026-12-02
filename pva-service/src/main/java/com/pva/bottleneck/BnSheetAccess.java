package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * RD瓶颈（汇总）在线共享表：权限解析。
 *
 * <p>规则：
 * <ul>
 *   <li>管理员（见 {@link #ADMINS}）可导入 Excel、看全部行、改任何格。</li>
 *   <li>其他登录人按「采购」列（默认 C 列）动态匹配，只能看到并修改自己的行。</li>
 *   <li>登录名与表内采购中文名不一致时，用 {@code BN_BottleneckProcurement} 做映射。</li>
 * </ul>
 */
@Service
public class BnSheetAccess {

    /** 导入 Excel / 看全部 / 改任何格的管理员。 */
    static final List<String> ADMINS = List.of("赵永晓", "王月娟", "admin", "孙静");

    public static final String DEFAULT_SHEET_KEY = "RD_BOTTLENECK_SUMMARY";

    private final JdbcTemplate jdbc;

    public BnSheetAccess(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public static String norm(String s) {
        return s == null ? "" : s.trim();
    }

    public static boolean isAdmin(String viewer) {
        String v = norm(viewer);
        if (v.isEmpty()) {
            return false;
        }
        for (String a : ADMINS) {
            if (a.equalsIgnoreCase(v)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 当前登录人对应的「采购」名集合（表内 C 列可能写多个别名）。
     * <p>管理员返回空集合 —— 由 {@link #isAdmin} 判定看全部，不按行过滤。</p>
     */
    public Set<String> procNamesFor(String sheetKey, String viewer) {
        Set<String> out = new LinkedHashSet<>();
        String v = norm(viewer);
        if (v.isEmpty()) {
            return out;
        }
        // 登录名本身即可直接匹配（多数情况表里写的就是姓名）
        out.add(v);
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT ProcName FROM dbo.BN_BottleneckProcurement WHERE SheetKey=? AND LoginName=?",
                    sheetKey, v);
            for (Map<String, Object> r : rows) {
                String p = norm(String.valueOf(r.get("ProcName")));
                if (!p.isEmpty()) {
                    out.add(p);
                }
            }
        } catch (RuntimeException ignored) {
            // 表不存在时退化为「按登录名直接匹配」
        }
        return out;
    }

    /** 管理员可编辑全部；普通采购可编辑自己名下的行。 */
    public boolean canEditRow(boolean admin, Set<String> procNames, String rowOwner) {
        if (admin) {
            return true;
        }
        String owner = norm(rowOwner);
        if (owner.isEmpty()) {
            return false;
        }
        for (String p : procNames) {
            if (p.equalsIgnoreCase(owner)) {
                return true;
            }
        }
        return false;
    }

    /** 权限摘要，返回给前端用于渲染「只读/可编辑」和提示文案。 */
    public Map<String, Object> scopeOf(String sheetKey, String viewer) {
        boolean admin = isAdmin(viewer);
        Set<String> procs = admin ? Set.of() : procNamesFor(sheetKey, viewer);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mc", norm(viewer));
        m.put("viewAll", admin);
        m.put("canImport", admin);
        m.put("procNames", new ArrayList<>(procs));
        m.put("label", admin
                ? norm(viewer) + " · 管理员（全部行可编辑）"
                : (procs.isEmpty()
                    ? norm(viewer) + " · 未匹配到采购名，无可编辑行"
                    : norm(viewer) + " · 仅本人（" + String.join("/", procs) + "）行"));
        return m;
    }

    static String lower(String s) {
        return norm(s).toLowerCase(Locale.ROOT);
    }
}