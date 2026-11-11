package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTColor;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

/**
 * 工作表标签色：「项目」「集团汇总」标浅灰（Excel「浅灰」#D9D9D9）。
 * CTColor.rgb 须用 4 字节 AARRGGBB；3 字节会被 Excel/WPS 忽略。
 */
public final class ModelProdSalesSheetTabColors {

    /** Excel「浅灰」RGB */
    private static final byte[] LIGHT_GRAY_RGB = new byte[]{(byte) 0xD9, (byte) 0xD9, (byte) 0xD9};
    /** OOXML tabColor：AARRGGBB */
    private static final byte[] LIGHT_GRAY_ARGB = new byte[]{
            (byte) 0xFF, (byte) 0xD9, (byte) 0xD9, (byte) 0xD9
    };

    private ModelProdSalesSheetTabColors() {
    }

    public static void applyProjectAndSummary(Workbook wb) {
        if (wb == null) {
            return;
        }
        paint(ModelProdSalesConstants.findProjectSummarySheet(wb));
        paint(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
    }

    private static void paint(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        try {
            XSSFColor color = new XSSFColor(LIGHT_GRAY_RGB, new DefaultIndexedColorMap());
            xssf.setTabColor(color);
        } catch (RuntimeException ignored) {
            // fall through to CT
        }
        CTWorksheet ct = xssf.getCTWorksheet();
        CTSheetPr pr = ct.isSetSheetPr() ? ct.getSheetPr() : ct.addNewSheetPr();
        CTColor tab = pr.isSetTabColor() ? pr.getTabColor() : pr.addNewTabColor();
        if (tab.isSetTheme()) {
            tab.unsetTheme();
        }
        if (tab.isSetIndexed()) {
            tab.unsetIndexed();
        }
        if (tab.isSetAuto()) {
            tab.unsetAuto();
        }
        tab.setRgb(LIGHT_GRAY_ARGB);
    }
}
