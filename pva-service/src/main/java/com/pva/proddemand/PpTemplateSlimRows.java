package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * 一次性维护：去掉历史模版顶部说明行 + 月份带（旧版第 3 行才是表头）。
 * 仓库模版已瘦身后，导出路径禁止再调用，避免每次全本 POI shiftRows。
 */
final class PpTemplateSlimRows {

    private PpTemplateSlimRows() {
    }

    static byte[] ensureSlimPcSheets(byte[] xlsx) throws IOException {
        if (xlsx == null || xlsx.length == 0 || !com.pva.excel.PvaExcelBytes.hasZipMagic(xlsx)) {
            return xlsx;
        }
        boolean changed = false;
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(xlsx))) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sh = wb.getSheetAt(i);
                if (slimSheetIfLegacy(sh)) {
                    changed = true;
                }
            }
            if (!changed) {
                return xlsx;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64 * 1024, xlsx.length / 2));
            wb.write(out);
            return out.toByteArray();
        }
    }

    static void slimWorkbookPcSheets(Workbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            slimSheetIfLegacy(wb.getSheetAt(i));
        }
    }

    /** 旧版表头在第 3 行（Item 不在第 1 行）时才 shiftRows，已瘦模版直接跳过。 */
    static boolean workbookNeedsSlim(Workbook wb) {
        if (wb == null) {
            return false;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sh = wb.getSheetAt(i);
            String name = sh == null ? null : sh.getSheetName();
            if (name == null || (!name.contains("投产明细") && !name.contains("良率"))) {
                continue;
            }
            Row headerAt3 = sh.getRow(2);
            if (headerAt3 != null && rowHasItem(headerAt3)) {
                Row headerAt1 = sh.getRow(0);
                if (headerAt1 == null || !rowHasItem(headerAt1)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean slimSheetIfLegacy(Sheet sheet) {
        if (sheet == null) {
            return false;
        }
        String name = sheet.getSheetName();
        if (name == null || (!name.contains("投产明细") && !name.contains("良率"))) {
            return false;
        }
        Row headerAt3 = sheet.getRow(2);
        if (headerAt3 == null || !rowHasItem(headerAt3)) {
            return false;
        }
        Row headerAt1 = sheet.getRow(0);
        if (headerAt1 != null && rowHasItem(headerAt1)) {
            return false;
        }
        int last = sheet.getLastRowNum();
        if (last < 2) {
            return false;
        }
        sheet.shiftRows(2, last, -2);
        return true;
    }

    private static boolean rowHasItem(Row row) {
        if (row == null) {
            return false;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell == null) {
                continue;
            }
            String t = cell.toString().trim();
            if ("Item".equalsIgnoreCase(t)) {
                return true;
            }
        }
        return false;
    }
}