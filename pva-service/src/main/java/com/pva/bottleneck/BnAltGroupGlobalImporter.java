package com.pva.bottleneck;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.LocalDateTime;

/**
 * 从「大替代组」Sheet 全量替换 {@link BnAltGroupScope#GLOBAL_UPLOAD_USER} 下的 BN_AltGroup。
 */
public final class BnAltGroupGlobalImporter {

    private static final int NV = java.sql.Types.NVARCHAR;

    private final JdbcTemplate jdbc;

    public BnAltGroupGlobalImporter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int importSheet(Sheet sheet, String triggeredBy) {
        if (sheet == null) {
            return 0;
        }
        String user = BnAltGroupScope.GLOBAL_UPLOAD_USER;
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        long batchId = BnImportBatch.newBatchId();
        boolean batchImport = BnImportBatch.isEnabled(jdbc);

        if (!batchImport) {
            BnUploadUserCleaner.deleteByUploadUser(jdbc, "BN_AltGroup", user);
        }

        int dataStart = findDataStartRow(sheet);
        BnBulkInserter bulk = BnImportBatch.bulk(jdbc, "BN_AltGroup",
                new String[]{"BomMaterialNo", "Category", "Supplier", "AltGroup", "Remark", "UploadUser"},
                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV), batchId);
        int count = 0;
        for (int r = dataStart; r <= sheet.getLastRowNum() + 1; r++) {
            Row row = sheet.getRow(r - 1);
            if (isEmptyRow(row)) {
                continue;
            }
            String pn = text(row, 1);
            if (pn.isEmpty()) {
                continue;
            }
            bulk.add(pn, text(row, 2), text(row, 3), text(row, 4), text(row, 5), user);
            count++;
        }
        bulk.finish();

        if (batchImport) {
            BnImportBatch.activate(jdbc, user, batchId);
            BnImportBatch.purgeStaleAsync(jdbc, user, batchId);
        }

        String by = triggeredBy == null ? "" : triggeredBy.trim();
        if (by.isEmpty()) {
            by = user;
        }
        jdbc.update(
                "INSERT INTO dbo.BN_UploadLog(UploadUser, SheetName, ImportedRows, UploadTime) VALUES (?,?,?,?)",
                user, BnSheetNames.ALT_GROUP, count, now);
        return count;
    }

    /** RD 物料总需求为第 4 行表头、第 5 行起数据；瓶颈模板为第 1 行表头、第 2 行起。 */
    static int findDataStartRow(Sheet sheet) {
        int last = Math.min(sheet.getLastRowNum() + 1, 12);
        for (int r = 1; r <= last; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            String a = text(row, 1);
            if ("BOM料号".equals(a.trim())) {
                return r + 1;
            }
        }
        return BnSheetLayout.AltGroup.DATA_START_ROW;
    }

    private static boolean isEmptyRow(Row row) {
        if (row == null) {
            return true;
        }
        for (int c = 1; c <= 5; c++) {
            if (!text(row, c).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String text(Row row, int col1) {
        if (row == null) {
            return "";
        }
        Cell c = row.getCell(col1 - 1);
        if (c == null) {
            return "";
        }
        return CellValues.displayCellText(c).trim();
    }
}