package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.RegionUtil;
import org.apache.poi.ss.usermodel.BorderStyle;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 导出：先按行写满项目字段，再统一竖向合并（与线上下载模版视觉一致）。 */
final class PpExportProjectMerge {

    private PpExportProjectMerge() {
    }

    static void apply(Sheet sheet, int dataStartRow1, int dataEndRow1, PpSheetLayout layout,
                        List<Map<String, Object>> rowMetaInOrder) {
        if (sheet == null || layout == null || rowMetaInOrder == null || rowMetaInOrder.isEmpty()) {
            return;
        }
        if (dataEndRow1 <= dataStartRow1) {
            return;
        }
        clearDataMergesInColumns(sheet, dataStartRow1 - 1, dataEndRow1 - 1, layout.metaMergeColStart0(),
                layout.metaMergeColEnd0());

        int blockStart = 0;
        while (blockStart < rowMetaInOrder.size()) {
            String key = PpProdDetailDiffMeta.projectBlockKey(rowMetaInOrder.get(blockStart));
            int blockEnd = blockStart + 1;
            while (blockEnd < rowMetaInOrder.size()
                    && key.equals(PpProdDetailDiffMeta.projectBlockKey(rowMetaInOrder.get(blockEnd)))) {
                blockEnd++;
            }
            if (blockEnd - blockStart > 1) {
                int r0 = dataStartRow1 + blockStart;
                int r1 = dataStartRow1 + blockEnd - 1;
                int c0 = layout.metaMergeColStart0() + 1;
                int c1 = layout.metaMergeColEnd0() + 1;
                repeatColumns(sheet, r0, r1, c0, c1);
                for (int c = layout.metaMergeColStart0(); c <= layout.metaMergeColEnd0(); c++) {
                    CellRangeAddress region = new CellRangeAddress(r0 - 1, r1 - 1, c, c);
                    sheet.addMergedRegion(region);
                    applyRegionBorder(sheet, region);
                }
            }
            blockStart = blockEnd;
        }
    }

    private static void clearDataMergesInColumns(Sheet sheet, int dataStartRow0, int dataEndRow0, int colStart0,
                                                 int colEnd0) {
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getLastRow() < dataStartRow0 || region.getFirstRow() > dataEndRow0) {
                continue;
            }
            if (region.getLastColumn() < colStart0 || region.getFirstColumn() > colEnd0) {
                continue;
            }
            sheet.removeMergedRegion(i);
        }
    }

    private static void repeatColumns(Sheet sheet, int blockFirst1, int blockEnd1, int colStart1, int colEnd1) {
        if (blockEnd1 <= blockFirst1) {
            return;
        }
        Row srcRow = sheet.getRow(blockFirst1 - 1);
        if (srcRow == null) {
            return;
        }
        for (int r = blockFirst1 + 1; r <= blockEnd1; r++) {
            Row dstRow = sheet.getRow(r - 1);
            if (dstRow == null) {
                dstRow = sheet.createRow(r - 1);
            }
            for (int c = colStart1; c <= colEnd1; c++) {
                copyCellForMerge(sheet, srcRow, dstRow, blockFirst1, r, c - 1);
            }
        }
    }

    private static void copyCellForMerge(Sheet sheet, Row srcRow, Row dstRow, int srcRow1, int dstRow1, int col0) {
        Cell from = srcRow.getCell(col0);
        Cell to = dstRow.getCell(col0);
        if (to == null) {
            to = dstRow.createCell(col0);
        }
        if (from == null) {
            to.setBlank();
            return;
        }
        if (from.getCellType() == CellType.FORMULA) {
            return;
        }
        switch (from.getCellType()) {
            case STRING:
                to.setCellValue(from.getStringCellValue());
                break;
            case NUMERIC:
                to.setCellValue(from.getNumericCellValue());
                break;
            case BOOLEAN:
                to.setCellValue(from.getBooleanCellValue());
                break;
            default:
                to.setBlank();
                break;
        }
        if (from.getCellStyle() != null) {
            to.setCellStyle(from.getCellStyle());
        }
    }

    private static void applyRegionBorder(Sheet sheet, CellRangeAddress region) {
        RegionUtil.setBorderTop(BorderStyle.THIN, region, sheet);
        RegionUtil.setBorderBottom(BorderStyle.THIN, region, sheet);
        RegionUtil.setBorderLeft(BorderStyle.THIN, region, sheet);
        RegionUtil.setBorderRight(BorderStyle.THIN, region, sheet);
    }

    static Map<String, Object> metaFromDbRow(Map<String, Object> dbRow) {
        Map<String, Object> meta = new LinkedHashMap<>();
        if (dbRow == null) {
            return meta;
        }
        for (PpProdDetailDiffMeta.Field f : PpProdDetailDiffMeta.FIELDS) {
            meta.put(f.key(), dbRow.get(f.key()));
        }
        return meta;
    }
}
