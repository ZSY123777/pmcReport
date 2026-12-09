package com.pva;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 原始表维护（上传 / 模板 / 导出 / 锁板 / 项目分布规则 / 自动抓取）的操作权限。
 *
 * <p>口径：<b>权限矩阵里能勾到「基础表数据维护」这个页面的人，就有操作权限</b>。
 * 数据源是 poi-service 的 RBAC 表（portal_user_role / portal_role_page），
 * 两个服务连同一个 ProjMTR 库，这里直接查，不再维护业务人名白名单。</p>
 *
 * <p>唯一的例外是 {@code pva.upload.bootstrap-users}（默认 赵永晓 + admin）：
 * 这两个账号在权限矩阵之外，直接放行——赵永晓是原始表维护的老负责人，
 * admin 与 poi 的 file-vault.auth.bootstrap-username 同为库外超管。
 * 其他人一律走权限矩阵，加人不用改代码、不用重启。</p>
 */
@Component
public final class PvaUploadAccess {

    private static final Logger log = LoggerFactory.getLogger(PvaUploadAccess.class);

    /** 页面 pageKey：与前端 menuConfig、pva-service PvaPageCatalog 对齐。 */
    public static final String PAGE_KEY = "pvaUpload";

    /**
     * 兜底/超管账号，逗号分隔。默认 赵永晓 + admin：
     * 赵永晓是原始表维护的老负责人；admin 与 poi 的 file-vault.auth.bootstrap-username
     * 同一口径，是库外配置的超管（不在 portal_user_role 里），只查矩阵会把它锁死。
     * 其余账号一律走权限矩阵，加人不用改代码。
     */
    private static final String DEFAULT_BOOTSTRAP_USERS = "赵永晓,admin";

    private static volatile PvaUploadAccess instance;

    private final JdbcTemplate jdbcTemplate;

    /** 兜底账号（已归一化为小写），逗号分隔。其余一律走权限矩阵。 */
    private final Set<String> bootstrapUsers;

    public PvaUploadAccess(@Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate,
                           @Value("${pva.upload.bootstrap-users:" + DEFAULT_BOOTSTRAP_USERS + "}")
                           String bootstrapUsers) {
        this.jdbcTemplate = jdbcTemplate;
        this.bootstrapUsers = parseNames(bootstrapUsers);
    }

    @Autowired
    void register() {
        instance = this;
    }

    public static boolean canUpload(String viewer) {
        String name = normalize(viewer);
        if (name.isEmpty()) {
            return false;
        }
        PvaUploadAccess self = instance;
        if (self == null) {
            return false;
        }
        if (self.bootstrapUsers.contains(name)) {
            return true;
        }
        return self.hasPageInMatrix(viewer.trim());
    }

    public static void require(String viewer) {
        if (!canUpload(viewer)) {
            throw new IllegalArgumentException(
                    "没有「基础表数据维护」操作权限：请在 系统与权限 → 权限矩阵 中给该账号勾选该页面");
        }
    }

    /**
     * 该用户在矩阵里是否被授予 {@link #PAGE_KEY}。
     * 取不到（表缺失 / 用户不存在 / 查询异常）一律按无权处理，fail-closed。
     */
    private boolean hasPageInMatrix(String username) {
        try {
            List<Long> roleIds = jdbcTemplate.queryForList(
                    "SELECT role_id FROM dbo.portal_user_role WHERE LTRIM(RTRIM(username)) = ?",
                    Long.class, username);
            List<Long> effective = new ArrayList<Long>();
            for (Long id : roleIds) {
                if (id != null) {
                    effective.add(id);
                }
            }
            if (effective.isEmpty()) {
                // 与 poi 一致：没单独配角色的走「全员默认」
                List<Long> def = jdbcTemplate.queryForList(
                        "SELECT id FROM dbo.portal_role WHERE role_key = N'default'", Long.class);
                if (!def.isEmpty() && def.get(0) != null) {
                    effective.add(def.get(0));
                }
            }
            if (effective.isEmpty()) {
                return false;
            }
            String sql = "SELECT COUNT(1) FROM dbo.portal_role_page WHERE can_view = 1 AND page_key = ?"
                    + " AND role_id IN (" + placeholders(effective.size()) + ")";
            List<Object> args = new ArrayList<Object>();
            args.add(PAGE_KEY);
            args.addAll(effective);
            Integer hit = jdbcTemplate.queryForObject(sql, Integer.class, args.toArray());
            return hit != null && hit.intValue() > 0;
        } catch (RuntimeException e) {
            log.warn("读取权限矩阵失败 user={}（按无权限处理）: {}", username, e.getMessage());
            return false;
        }
    }

    private static String placeholders(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(i > 0 ? ",?" : "?");
        }
        return sb.toString();
    }

    private static Set<String> parseNames(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> out = new LinkedHashSet<String>();
        for (String part : Arrays.asList(raw.split(","))) {
            String name = normalize(part);
            if (!name.isEmpty()) {
                out.add(name);
            }
        }
        return Collections.unmodifiableSet(out);
    }

    private static String normalize(String viewer) {
        return viewer == null ? "" : viewer.trim().toLowerCase(Locale.ROOT);
    }
}
