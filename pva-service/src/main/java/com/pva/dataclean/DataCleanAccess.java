package com.pva.dataclean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据清洗页面的操作权限。
 *
 * <p><b>口径</b>：只有<b>在权限矩阵里被勾选到「数据清洗」页面</b>的账号，才能看到入口、
 * 才能上传。没授权的账号即使直接调接口（绕过菜单）也会被拒绝 —— 前端藏菜单只是体验，
 * 真正的关卡在这里。</p>
 *
 * <p>为什么直接查库而不调 poi-service 接口：两个服务连同一个 ProjMTR 库，
 * {@code portal_user_role / portal_role_page} 就在本地，少一次 HTTP 往返、
 * 也不会因为 poi 临时不可用而误放行（fail-closed）。</p>
 *
 * <p><b>超管例外</b>：{@code admin} 与 {@code 赵永晓} 与其它页面同一口径，
 * 走 {@code file-vault.auth.manager-usernames} 那套（不落 portal_user_role），
 * 所以这里显式放行，否则矩阵里根本没有他们可勾的行。</p>
 */
@Component
public final class DataCleanAccess {

    private static final Logger log = LoggerFactory.getLogger(DataCleanAccess.class);

    /** 页面 pageKey：必须与前端 menuConfig、PvaPageCatalog、PortalPageCatalog 完全一致。 */
    public static final String PAGE_KEY = "pvaDataClean";

    /** 库外超管：与 poi 的 file-vault.auth.bootstrap-username 同口径。 */
    private static final String[] BOOTSTRAP_USERS = {"admin", "赵永晓"};

    private static volatile DataCleanAccess instance;

    private final JdbcTemplate jdbc;

    public DataCleanAccess(@Qualifier("jdbcTemplate") JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Autowired
    void register() {
        instance = this;
    }

    /**
     * 该账号是否有「数据清洗」权限。
     *
     * @param viewer 登录名（可含英文前缀，取中文名后比较）
     */
    public static boolean allowed(String viewer) {
        String me = plainName(viewer);
        if (me.isEmpty()) {
            return false;
        }
        for (String boot : BOOTSTRAP_USERS) {
            if (boot.equalsIgnoreCase(me)) {
                return true;
            }
        }
        DataCleanAccess self = instance;
        if (self == null) {
            return false;   // 尚未初始化：收敛，不放行
        }
        return self.hasPageInMatrix(viewer.trim());
    }

    /** 没有权限时抛出可直接展示给用户的错误。 */
    public static void require(String viewer) {
        if (!allowed(viewer)) {
            throw new IllegalArgumentException(
                    "没有「数据清洗」权限：请在 系统与权限 → 权限矩阵 里给该账号勾选「数据清洗」页面");
        }
    }

    /**
     * 查权限矩阵：{@code portal_user_role} 里该用户的角色 → {@code portal_role_page} 是否有本页。
     *
     * <p>没单独配角色的走「全员默认」角色（与 poi 的 resolveUserPageKeys 一致）。
     * 任何异常都按无权限处理（fail-closed），避免权限表临时不可读时全体放行。</p>
     */
    private boolean hasPageInMatrix(String username) {
        try {
            List<Long> effective = new ArrayList<Long>();
            List<Long> roleIds = jdbc.queryForList(
                    "SELECT role_id FROM dbo.portal_user_role WHERE LTRIM(RTRIM(username)) = ?",
                    Long.class, username);
            for (Long id : roleIds) {
                if (id != null) {
                    effective.add(id);
                }
            }
            if (effective.isEmpty()) {
                List<Long> def = jdbc.queryForList(
                        "SELECT id FROM dbo.portal_role WHERE role_key = N'default'", Long.class);
                if (!def.isEmpty() && def.get(0) != null) {
                    effective.add(def.get(0));
                }
            }
            if (effective.isEmpty()) {
                return false;
            }
            StringBuilder in = new StringBuilder();
            for (int i = 0; i < effective.size(); i++) {
                in.append(i > 0 ? ",?" : "?");
            }
            String sql = "SELECT COUNT(1) FROM dbo.portal_role_page"
                    + " WHERE can_view = 1 AND page_key = ? AND role_id IN (" + in + ")";
            List<Object> args = new ArrayList<Object>();
            args.add(PAGE_KEY);
            args.addAll(effective);
            Integer hit = jdbc.queryForObject(sql, Integer.class, args.toArray());
            return hit != null && hit.intValue() > 0;
        } catch (RuntimeException e) {
            log.warn("读取权限矩阵失败 user={}（按无权限处理）: {}", username, e.getMessage());
            return false;
        }
    }

    /** 与 ArrivalPlanArchiveFilter.plainName 同口径：去掉英文前缀，只留中文名。 */
    private static String plainName(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) {
            return "";
        }
        int sp = s.lastIndexOf(' ');
        if (sp >= 0 && sp < s.length() - 1) {
            String tail = s.substring(sp + 1).trim();
            if (!tail.isEmpty() && !tail.matches("[A-Za-z0-9._-]+")) {
                return tail;
            }
        }
        return s;
    }
}
