package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTOutlinePr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetFormatPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

/**
 * 分机种 Sheet 横向列折叠：仅左侧属性列组（品类/版本/库存等）默认收起；
 * 周/月列与尾部指标（含补单核算）不做分组、不出现「+」折叠。
 */
final class BnModelColumnOutline {

    private BnModelColumnOutline() {
    }

    static void apply(Sheet sheet, BnExportContext ctx) {
        if (ctx == null) {
            return;
        }
        applyCollapsed(toXssfSheet(sheet), ctx.weekCount());
    }

    /**
     * SXSSF flush 后在大纲写入底层 XSSF，保证 Excel 打开为「+」折叠态。
     * 必须遍历 {@link XSSFWorkbook}：flush 后 SXSSF {@code getRow(0)} 常为空，会误判非分机种 sheet。
     */
    static void applyAllModelSheets(SXSSFWorkbook wb, int weekCount) {
        if (wb == null) {
            return;
        }
        XSSFWorkbook xwb = wb.getXSSFWorkbook();
        java.util.Set<String> registered = BnExportSession.modelOutputSheetNames();
        if (!registered.isEmpty()) {
            for (String name : registered) {
                XSSFSheet sheet = xwb.getSheet(name);
                if (sheet != null) {
                    applyCollapsed(sheet, weekCount);
                }
            }
            return;
        }
        for (int i = 0; i < xwb.getNumberOfSheets(); i++) {
            XSSFSheet sheet = xwb.getSheetAt(i);
            if (!isModelOutputSheet(sheet)) {
                continue;
            }
            applyCollapsed(sheet, weekCount);
        }
    }

    static boolean isModelOutputSheet(Sheet sheet) {
        if (sheet == null) {
            return false;
        }
        Row row = sheet.getRow(0);
        if (row == null) {
            return false;
        }
        Cell marker = row.getCell(BnOutLayout.COL_MARKER - 1);
        if (marker == null) {
            return false;
        }
        String text = marker.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING
                ? marker.getStringCellValue()
                : "";
        return BnOutLayout.OUTPUT_MARKER.equals(text == null ? "" : text.trim());
    }

    private static void applyCollapsed(XSSFSheet sheet, int weekCount) {
        if (sheet == null) {
            return;
        }
        sheet.setDisplayGuts(true);
        ensureOutlinePr(sheet);
        groupAndCollapse(sheet, BnOutLayout.COL_CATEGORY, BnOutLayout.COL_BUY);
        groupAndCollapse(sheet, BnOutLayout.COL_VER, BnOutLayout.COL_SUPP);
        groupAndCollapse(sheet, BnOutLayout.COL_OVER_ISSUE, BnOutLayout.COL_RD_OPEN);
    }

    private static void ensureOutlinePr(XSSFSheet sheet) {
        CTWorksheet ct = sheet.getCTWorksheet();
        CTSheetFormatPr fmt = ct.isSetSheetFormatPr() ? ct.getSheetFormatPr() : ct.addNewSheetFormatPr();
        fmt.setOutlineLevelCol((short) 1);
        CTSheetPr pr = ct.isSetSheetPr() ? ct.getSheetPr() : ct.addNewSheetPr();
        CTOutlinePr outline = pr.isSetOutlinePr() ? pr.getOutlinePr() : pr.addNewOutlinePr();
        outline.setSummaryBelow(false);
        outline.setSummaryRight(true);
    }

    private static void groupAndCollapse(XSSFSheet sheet, int colStart1, int colEnd1) {
        if (colEnd1 <= colStart1) {
            return;
        }
        int start0 = colStart1 - 1;
        int end0 = colEnd1 - 1;
        sheet.groupColumn(start0, end0);
        sheet.setColumnGroupCollapsed(start0, true);
        for (int c = start0 + 1; c <= end0; c++) {
            sheet.setColumnHidden(c, true);
        }
    }

    private static XSSFSheet toXssfSheet(Sheet sheet) {
        if (sheet instanceof XSSFSheet) {
            return (XSSFSheet) sheet;
        }
        if (sheet instanceof SXSSFSheet) {
            SXSSFSheet sx = (SXSSFSheet) sheet;
            return sx.getWorkbook().getXSSFWorkbook().getSheet(sx.getSheetName());
        }
        return null;
    }
}
