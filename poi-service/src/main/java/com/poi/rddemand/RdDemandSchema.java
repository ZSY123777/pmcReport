package com.poi.rddemand;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 本地库与生产库共用的建表语句。已存在则跳过。
 */
final class RdDemandSchema {

    private static final String[] STATEMENTS = new String[] {
            "IF OBJECT_ID(N'dbo.rd_demand_import', N'U') IS NULL "
                    + "BEGIN "
                    + "CREATE TABLE dbo.rd_demand_import ("
                    + "id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,"
                    + "data_date DATE NOT NULL,"
                    + "file_name NVARCHAR(500) NOT NULL,"
                    + "file_size BIGINT NOT NULL,"
                    + "file_bytes VARBINARY(MAX) NOT NULL,"
                    + "sheet_count INT NOT NULL,"
                    + "row_count INT NOT NULL,"
                    + "source NVARCHAR(40) NULL,"
                    + "imported_at DATETIME2 NOT NULL,"
                    + "prod_copied BIT NOT NULL CONSTRAINT DF_rd_demand_prod_copied DEFAULT (0),"
                    + "prod_copy_error NVARCHAR(1000) NULL,"
                    + "local_import_id BIGINT NULL"
                    + "); "
                    + "END",
            "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_rd_demand_import_date' AND object_id = OBJECT_ID(N'dbo.rd_demand_import')) "
                    + "CREATE INDEX idx_rd_demand_import_date ON dbo.rd_demand_import(data_date, imported_at DESC, id DESC)",
            "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_rd_demand_import_name' AND object_id = OBJECT_ID(N'dbo.rd_demand_import')) "
                    + "CREATE INDEX idx_rd_demand_import_name ON dbo.rd_demand_import(file_name, imported_at DESC, id DESC)",
            "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'ux_rd_demand_import_local_id' AND object_id = OBJECT_ID(N'dbo.rd_demand_import')) "
                    + "CREATE UNIQUE INDEX ux_rd_demand_import_local_id ON dbo.rd_demand_import(local_import_id) WHERE local_import_id IS NOT NULL",
            "IF OBJECT_ID(N'dbo.rd_demand_sheet', N'U') IS NULL "
                    + "BEGIN "
                    + "CREATE TABLE dbo.rd_demand_sheet ("
                    + "id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,"
                    + "import_id BIGINT NOT NULL,"
                    + "data_date DATE NOT NULL,"
                    + "sheet_index INT NOT NULL,"
                    + "sheet_name NVARCHAR(200) NOT NULL,"
                    + "header_row INT NOT NULL,"
                    + "columns_json NVARCHAR(MAX) NOT NULL,"
                    + "rows_json NVARCHAR(MAX) NOT NULL,"
                    + "row_count INT NOT NULL"
                    + "); "
                    + "END",
            "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_rd_demand_sheet_import' AND object_id = OBJECT_ID(N'dbo.rd_demand_sheet')) "
                    + "CREATE INDEX idx_rd_demand_sheet_import ON dbo.rd_demand_sheet(import_id, sheet_index)"
    };

    /** 监视日志：本地库必建；开启 prod-copy 时生产库同样建表并同步。 */
    private static final String[] LOCAL_LOG_STATEMENTS = new String[] {
            "IF OBJECT_ID(N'dbo.rd_demand_watch_log', N'U') IS NULL "
                    + "BEGIN "
                    + "CREATE TABLE dbo.rd_demand_watch_log ("
                    + "id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,"
                    + "logged_at DATETIME2 NOT NULL,"
                    + "event_kind NVARCHAR(20) NOT NULL,"
                    + "message NVARCHAR(2000) NOT NULL,"
                    + "msg_hash CHAR(64) NOT NULL"
                    + "); "
                    + "END",
            "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'ux_rd_demand_watch_log_hash' AND object_id = OBJECT_ID(N'dbo.rd_demand_watch_log')) "
                    + "CREATE UNIQUE INDEX ux_rd_demand_watch_log_hash ON dbo.rd_demand_watch_log(msg_hash)",
            "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_rd_demand_watch_log_time' AND object_id = OBJECT_ID(N'dbo.rd_demand_watch_log')) "
                    + "CREATE INDEX idx_rd_demand_watch_log_time ON dbo.rd_demand_watch_log(logged_at DESC, id DESC)"
    };

    private RdDemandSchema() {
    }

    static void ensure(JdbcTemplate jdbc) {
        for (String sql : STATEMENTS) {
            jdbc.execute(sql);
        }
    }

    static void ensureWatchLog(JdbcTemplate jdbc) {
        for (String sql : LOCAL_LOG_STATEMENTS) {
            jdbc.execute(sql);
        }
    }
}
