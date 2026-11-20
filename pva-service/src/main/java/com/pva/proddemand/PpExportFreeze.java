package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTPane;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetView;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STPane;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STPaneState;

/** 投产明细 / 良率：冻结表头行与左侧元数据列（至 Item 含）。 */
final class PpExportFreeze {

    private PpExportFreeze() {
    }

    static void detailYieldDefault(Sheet sheet, PpSheetLayout layout) {
        if (sheet == null || layout == null) {
            return;
        }
        int headerRow1 = PpPlanSheetRows.HEADER_ROW_1;
        int colSplit = Math.max(layout.itemCol + 1, 1);
        sheet.createFreezePane(colSplit, headerRow1);
        patchXssfPane(sheet, colSplit, headerRow1);
    }

    private static void patchXssfPane(Sheet sheet, int colSplit, int headerRow1) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        CTWorksheet ct = ((XSSFSheet) sheet).getCTWorksheet();
        if (ct.getSheetViews() == null || ct.getSheetViews().sizeOfSheetViewArray() == 0) {
            return;
        }
        CTSheetView view = ct.getSheetViews().getSheetViewArray(0);
        view.setTopLeftCell("A1");
        CTPane pane = view.isSetPane() ? view.getPane() : view.addNewPane();
        pane.setXSplit(colSplit);
        pane.setYSplit(headerRow1);
        pane.setActivePane(STPane.BOTTOM_RIGHT);
        pane.setState(STPaneState.FROZEN);
        String col = org.apache.poi.ss.util.CellReference.convertNumToColString(Math.max(colSplit, 0));
        pane.setTopLeftCell(col + (headerRow1 + 1));
        view.setTopLeftCell("A1");
    }
}