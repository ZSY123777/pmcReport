package com.poi.schema;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

/**
 * 把还留在 excel_files.file_data 里的历史字节，按主键搬到 excel_file_data，再把主表收成 0x。
 * 列表查询只走主表索引，不再扫文件内容。
 */
@Slf4j
@Component
public class ExcelFileDataMover {

    private static final String NEXT_ID = "SELECT TOP 1 e.id FROM dbo.excel_files e "
            + "WHERE DATALENGTH(e.file_data) > 0 "
            + "AND ISNULL(e.delete_status, N'') <> N'被删除' "
            + "AND NOT EXISTS (SELECT 1 FROM dbo.excel_file_data d WHERE d.file_id = e.id) "
            + "ORDER BY e.id";

    @Autowired
    private DataSource dataSource;
    @Autowired
    private PlatformTransactionManager transactionManager;
    private JdbcTemplate jdbcTemplate;

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        Thread thread = new Thread(this::run, "excel-file-data-mover");
        thread.setDaemon(true);
        thread.start();
    }

    private void run() {
        jdbcTemplate = new JdbcTemplate(dataSource);
        try {
            String db = jdbcTemplate.queryForObject("SELECT DB_NAME()", String.class);
            log.info("excel_files 搬迁目标库 {}", db);
            if (!waitForTable()) {
                log.warn("excel_file_data 尚未建表，跳过历史文件搬迁");
                return;
            }
            ensureIndex();
            int moved = moveActive();
            int zeroed = zeroCopied();
            int cleared = clearDeleted();
            log.info("excel_files 历史文件搬迁完成 moved={} zeroed={} clearedDeleted={}", moved, zeroed, cleared);
        } catch (Exception e) {
            log.error("excel_files 历史文件搬迁失败: {}", e.getMessage(), e);
        }
    }

    private boolean waitForTable() throws InterruptedException {
        for (int i = 0; i < 15; i++) {
            Integer tables = jdbcTemplate.queryForObject(
                    "SELECT COUNT(1) FROM sys.tables WHERE name = N'excel_file_data'", Integer.class);
            if (tables != null && tables > 0) {
                return true;
            }
            Thread.sleep(2000L);
        }
        return false;
    }

    private void ensureIndex() {
        Integer exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM sys.indexes WHERE name = N'IX_excel_files_category_upload' "
                        + "AND object_id = OBJECT_ID(N'dbo.excel_files')",
                Integer.class);
        if (exists != null && exists > 0) {
            return;
        }
        log.info("正在为 excel_files 建立列表覆盖索引");
        jdbcTemplate.execute("CREATE NONCLUSTERED INDEX IX_excel_files_category_upload "
                + "ON dbo.excel_files (file_category, upload_time DESC, id DESC) "
                + "INCLUDE (file_name, content_type, elapsed_ms, uploader_username, sheet_name, delete_status)");
    }

    private int moveActive() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setTimeout(300);
        int moved = 0;
        while (true) {
            Integer id = jdbcTemplate.query(NEXT_ID, rs -> rs.next() ? rs.getInt(1) : null);
            if (id == null) {
                return moved;
            }
            tx.executeWithoutResult(status -> {
                jdbcTemplate.update(
                        "INSERT INTO dbo.excel_file_data (file_id, file_data) "
                                + "SELECT e.id, e.file_data FROM dbo.excel_files e WHERE e.id = ? "
                                + "AND NOT EXISTS (SELECT 1 FROM dbo.excel_file_data d WHERE d.file_id = e.id)",
                        id);
                jdbcTemplate.update("UPDATE dbo.excel_files SET file_data = 0x WHERE id = ?", id);
            });
            moved++;
            if (moved % 20 == 0) {
                log.info("excel_file_data 已按主键搬迁 {} 个文件", moved);
            }
        }
    }

    private int zeroCopied() {
        int total = 0;
        while (true) {
            int n = jdbcTemplate.update(
                    "UPDATE TOP (20) e SET e.file_data = 0x FROM dbo.excel_files e "
                            + "INNER JOIN dbo.excel_file_data d ON d.file_id = e.id "
                            + "WHERE DATALENGTH(e.file_data) > 0");
            if (n == 0) {
                return total;
            }
            total += n;
        }
    }

    private int clearDeleted() {
        int total = 0;
        while (true) {
            int dropped = jdbcTemplate.update(
                    "DELETE TOP (50) d FROM dbo.excel_file_data d "
                            + "INNER JOIN dbo.excel_files e ON e.id = d.file_id "
                            + "WHERE ISNULL(e.delete_status, N'') = N'被删除'");
            int zeroed = jdbcTemplate.update(
                    "UPDATE TOP (20) dbo.excel_files SET file_data = 0x "
                            + "WHERE ISNULL(delete_status, N'') = N'被删除' AND DATALENGTH(file_data) > 0");
            if (dropped == 0 && zeroed == 0) {
                return total;
            }
            total += dropped + zeroed;
        }
    }
}
