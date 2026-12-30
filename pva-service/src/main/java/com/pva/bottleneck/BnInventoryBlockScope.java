package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

/**
 * 瓶颈明细「库存禁用」全库统一一份：由「库存禁用上传」页一人上传全量
 * （WMS禁用合并 sheet）写到 {@link #INVENTORY_BLOCK_UPLOAD_USER} 下的 BN_InventoryBlock。
 * 生成瓶颈时按本人 BOM 料号及其同大替代组成员过滤；全局为空时回退本人历史行。
 *
 * <p>注意：全局账号必须与大替代组、库位归属的全局账号互相独立——
 * 批次激活/清理按账号隔离，共用账号会互删对方数据。</p>
 */
public final class BnInventoryBlockScope {

    /** BN_InventoryBlock 全局统一账号，与其它全局数据集隔离。 */
    public static final String INVENTORY_BLOCK_UPLOAD_USER = "@库存禁用统一";

    private BnInventoryBlockScope() {
    }

    /** SQL 形如 {@code ... WHERE UploadUser=? ORDER BY Id}；只返回本人 BOM 料号。 */
    public static List<Map<String, Object>> queryForList(JdbcTemplate jdbc, String sql, String user) {
        return BnBomScopedGlobal.inventoryBlock(jdbc, user);
    }

    /** 不过滤 BOM，仅给测试桩 / 迁移回退用。 */
    static List<Map<String, Object>> queryForListUnfiltered(JdbcTemplate jdbc, String sql, String user) {
        List<Map<String, Object>> global = BnUserDataScope.queryForList(jdbc, sql, INVENTORY_BLOCK_UPLOAD_USER);
        if (!global.isEmpty()) {
            return global;
        }
        return BnUserDataScope.queryForList(jdbc, sql, user);
    }
}
