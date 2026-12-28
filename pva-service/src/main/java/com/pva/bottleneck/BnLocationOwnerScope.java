package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

/**
 * 瓶颈明细「库位归属」全库统一一份：由飞书表格每周一同步到
 * {@link #LOCATION_OWNER_UPLOAD_USER} 下的 BN_LocationOwner。
 * 读取优先全局；全局为空（尚未首次同步）时回退本人历史行，兼容迁移期。
 *
 * <p>注意：全局账号必须与大替代组、库存禁用的全局账号互相独立——
 * 批次激活/清理按账号隔离，共用账号会互删对方数据。</p>
 */
public final class BnLocationOwnerScope {

    /** BN_LocationOwner 全局统一账号，与其它全局数据集隔离。 */
    public static final String LOCATION_OWNER_UPLOAD_USER = "@库位归属统一";

    private BnLocationOwnerScope() {
    }

    /** SQL 形如 {@code ... WHERE UploadUser=? ORDER BY Id}；user 仅为回退时绑定。 */
    public static List<Map<String, Object>> queryForList(JdbcTemplate jdbc, String sql, String user) {
        List<Map<String, Object>> global = BnUserDataScope.queryForList(jdbc, sql, LOCATION_OWNER_UPLOAD_USER);
        if (!global.isEmpty()) {
            return global;
        }
        return BnUserDataScope.queryForList(jdbc, sql, user);
    }
}
