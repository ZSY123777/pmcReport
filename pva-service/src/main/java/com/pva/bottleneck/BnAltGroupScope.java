package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

/**
 * 瓶颈明细「大替代组」全库统一一份：由数据清洗（RD 物料总需求）后台写入，
 * 各人上传瓶颈表不再维护本 Sheet。
 */
public final class BnAltGroupScope {

    /** BN_AltGroup / BN_UploadLog 上的 UploadUser，与真实 MC 账号隔离。 */
    public static final String GLOBAL_UPLOAD_USER = "@RD清洗统一";

    private BnAltGroupScope() {
    }

    public static List<Map<String, Object>> queryForList(JdbcTemplate jdbc, String sql) {
        return BnUserDataScope.queryForList(jdbc, sql, GLOBAL_UPLOAD_USER);
    }

    public static Object[] bindGlobal(JdbcTemplate jdbc) {
        return BnUserDataScope.bindUser(jdbc, GLOBAL_UPLOAD_USER);
    }
}