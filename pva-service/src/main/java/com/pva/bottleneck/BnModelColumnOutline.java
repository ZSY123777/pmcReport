package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTOutlinePr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetFormatPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

/**
 * 分机种 Sheet 列横向布局：A~G 辅助列（订单风险/品类/库存）默认折叠成一个「+」；
 * H~V 为用户指定的 15 列，保持可见；W 起为日期列。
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
        // 只折叠挪到前面的辅助列 A~G（品类/库存等），减少冻结列宽；
        // 图上 15 列（H~V）保持可见不折叠，紧贴 W 列日期。
        groupAndCollapse(sheet, BnOutLayout.COL_ORD_RISK, BnOutLayout.COL_MFG_STK_M1000);
    }

    /**
     * 折叠一组列：直接写底层 {@code CTCol}（outlineLevel + hidden + collapsed），
     * 不用 {@code setColumnGroupCollapsed}——它会重写组内 hidden，实际只剩起始列被隐藏。
     */
    private static void groupAndCollapse(XSSFSheet sheet, int colStart1, int colEnd1) {
        if (colEnd1 < colStart1) {
            return;
        }
        sheet.setDisplayGuts(true);
        ensureOutlinePr(sheet);
        for (int c = colStart1; c <= colEnd1; c++) {
            CTCol col = columnFor(sheet, c);
            col.setOutlineLevel((short) 1);
            col.setHidden(true);
            col.setCollapsed(c == colEnd1);
        }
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

    /** 取（或创建）覆盖第 {@code col1} 列的 {@code <col>} 定义；宽度沿用原有定义，没有则给默认值。 */
    private static CTCol columnFor(XSSFSheet sheet, int col1) {
        CTWorksheet ct = sheet.getCTWorksheet();
        CTCols cols;
        if (ct.sizeOfColsArray() > 0) {
            cols = ct.getColsArray(0);
        } else {
            cols = ct.addNewCols();
        }
        for (CTCol existing : cols.getColArray()) {
            if (col1 >= existing.getMin() && col1 <= existing.getMax()) {
                return existing;
            }
        }
        CTCol col = cols.addNewCol();
        col.setMin(col1);
        col.setMax(col1);
        col.setWidth(BnOutSheetTheme.modelMetaColWidth(col1) / 256d);
        col.setCustomWidth(true);
        return col;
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
