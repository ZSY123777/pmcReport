package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 合并区筛选：合并前把首行值复制到块内每一行（对齐关键物料/到料计划模板），
 * 筛选时整块行都会保留。
 */
final class BnFilterableMerge {

    private BnFilterableMerge() {
    }

    static void repeatColumns(Sheet sheet, int blockFirst, int blockEnd, int colStart, int colEnd) {
        if (sheet == null || blockEnd <= blockFirst) {
            return;
        }
        Row srcRow = sheet.getRow(blockFirst - 1);
        if (srcRow == null) {
            return;
        }
        for (int r = blockFirst + 1; r <= blockEnd; r++) {
            Row dstRow = sheet.getRow(r - 1);
            if (dstRow == null) {
                dstRow = sheet.createRow(r - 1);
            }
            for (int c = colStart; c <= colEnd; c++) {
                copyCell(sheet, srcRow, dstRow, blockFirst, r, c - 1);
            }
        }
    }

    private static void copyCell(Sheet sheet, Row srcRow, Row dstRow, int srcRow1, int dstRow1, int col0) {
        Cell from = srcRow.getCell(col0);
        Cell to = dstRow.getCell(col0);
        if (to == null) {
            to = dstRow.createCell(col0);
        }
        BnFormulaRegistry registry = BnExportSession.registry();
        if (registry != null && srcRow1 != dstRow1) {
            String dstRegistered = registry.formulaAt(sheet, dstRow1, col0 + 1);
            String srcRegistered = registry.formulaAt(sheet, srcRow1, col0 + 1);
            if (dstRegistered != null && srcRegistered == null) {
                return;
            }
        }
        if (from == null) {
            if (registry != null && registry.formulaAt(sheet, dstRow1, col0 + 1) != null) {
                return;
            }
            to.setBlank();
            return;
        }
        if (registry != null) {
            String registered = registry.formulaAt(sheet, srcRow1, col0 + 1);
            if (registered != null) {
                // 块内合并列（L/T、尾部指标等）仅首行登记公式；复制行只保留样式供筛选/合并，避免 zip 五倍注入。
                if (from.getCellStyle() != null) {
                    to.setCellStyle(from.getCellStyle());
                }
                to.setBlank();
                return;
            }
        }
        CellType type = from.getCellType();
        if (type == CellType.FORMULA) {
            // 瓶颈导出公式只走登记簿注入，禁止 POI 复制公式格
            return;
        }
        switch (type) {
            case STRING:
                to.setCellValue(from.getStringCellValue());
                break;
            case NUMERIC:
                to.setCellValue(from.getNumericCellValue());
                break;
            case BOOLEAN:
                to.setCellValue(from.getBooleanCellValue());
                break;
            case BLANK:
                to.setBlank();
                break;
            default:
                to.setBlank();
                break;
        }
        if (from.getCellStyle() != null) {
            to.setCellStyle(from.getCellStyle());
        }
    }
}
