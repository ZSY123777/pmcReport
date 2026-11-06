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
 * 分机种 Sheet 横向列折叠（对齐用户模板默认态）：
 * <ul>
 *   <li>RD库存-5000/2000 保持可见</li>
 *   <li>MFG 三列默认折叠</li>
 *   <li>版本~供应商默认折叠</li>
 *   <li>超领默认折叠</li>
 *   <li>RD库存-1000 / RD未清 / RD OPO / 项目 / 用量保持可见</li>
 * </ul>
 * 周/月列与尾部指标不做分组。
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
        // MFG库存-5000/2000/1000 → 采购左侧「+」
        groupAndCollapse(sheet, BnOutLayout.COL_MFG_STK_M5000, BnOutLayout.COL_MFG_STK_M1000);
        // 版本~供应商 → L/T 左侧「+」
        groupAndCollapse(sheet, BnOutLayout.COL_VER, BnOutLayout.COL_SUPP);
        // 超领 → RD库存-1000 左侧「+」
        groupAndCollapse(sheet, BnOutLayout.COL_OVER_ISSUE, BnOutLayout.COL_OVER_ISSUE);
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
        if (colEnd1 < colStart1) {
            return;
        }
        int start0 = colStart1 - 1;
        int end0 = colEnd1 - 1;
        sheet.groupColumn(start0, end0);
        sheet.setColumnGroupCollapsed(start0, true);
        for (int c = start0; c <= end0; c++) {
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
