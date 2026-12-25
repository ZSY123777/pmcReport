package com.pva.mrp;

import org.springframework.jdbc.core.JdbcTemplate;

/** mrp_routing 表结构补丁（幂等，查询/导入前调用）。 */
final class MrpRoutingSchema {

    private static volatile boolean PROCESS_PLANT_OK = false;

    private MrpRoutingSchema() {
    }

    static void ensureProcessPlant(JdbcTemplate jdbc) {
        if (PROCESS_PLANT_OK) {
            return;
        }
        synchronized (MrpRoutingSchema.class) {
            if (PROCESS_PLANT_OK) {
                return;
            }
            try {
                jdbc.execute("IF COL_LENGTH('dbo.mrp_routing', 'process_plant') IS NULL "
                        + "ALTER TABLE dbo.mrp_routing ADD process_plant NVARCHAR(20) NULL");
                PROCESS_PLANT_OK = true;
            } catch (Exception e) {
                // 下次重试
            }
        }
    }
}