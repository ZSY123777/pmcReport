package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** MC 跨行搬运时，公式按 Excel 相对引用规则平移。 */
class ArrivalPlanSheetCopierFormulaTest {

    @Test
    void relativeAndAbsoluteReferencesFollowExcelRules() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("Sheet1");
            Cell src = sheet.createRow(99).createCell(23);   // X100
            Cell dst = sheet.createRow(199).createCell(24);  // Y200
            String formula = "X100+$X$100+X$100+$X100+SUM(X100:X101)"
                    + "+LOG10(X100)+\"X100\"";
            String moved = ArrivalPlanSheetCopier.translateFormula(src, dst, formula);
            assertEquals("Y200+$X$100+Y$100+$X200+SUM(Y200:Y201)"
                    + "+LOG10(Y200)+\"X100\"", moved);
        }
    }

    @Test
    void sheetQualifiedReferenceKeepsSheetAndMovesRelativeRow() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("My Sheet");
            Cell src = sheet.createRow(99).createCell(23);
            Cell dst = sheet.createRow(199).createCell(23);
            String moved = ArrivalPlanSheetCopier.translateFormula(
                    src, dst, "'My Sheet'!X100+SUM('My Sheet'!X100:X101)");
            assertTrue(moved.contains("!X200"), moved);
            assertTrue(moved.contains("!X200:X201"), moved);
        }
    }

    @Test
    void samePositionKeepsOriginalFormulaText() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("Sheet1");
            Row row = sheet.createRow(199);
            Cell src = row.createCell(23);
            Cell dst = row.createCell(23);
            String formula = "SUM(X100:X101)+1";
            assertEquals(formula,
                    ArrivalPlanSheetCopier.translateFormula(src, dst, formula));
        }
    }

    @Test
    void copiedSheetAndRowsKeepActualHiddenAndCollapsedState() throws Exception {
        try (XSSFWorkbook sourceWb = new XSSFWorkbook();
             XSSFWorkbook targetWb = new XSSFWorkbook()) {
            XSSFSheet source = sourceWb.createSheet("源");
            XSSFRow srcRow = source.createRow(4);
            srcRow.createCell(0).setCellValue("隐藏行数据");
            CTRow srcRowXml = srcRow.getCTRow();
            srcRowXml.setHidden(true);
            srcRowXml.setCollapsed(true);
            srcRowXml.setOutlineLevel((short) 1);

            CTCol srcCol = source.getCTWorksheet().addNewCols().addNewCol();
            srcCol.setMin(3);
            srcCol.setMax(5);
            srcCol.setWidth(12.5);
            srcCol.setCustomWidth(true);
            srcCol.setHidden(true);
            srcCol.setCollapsed(true);
            srcCol.setOutlineLevel((short) 2);

            Sheet copied = ArrivalPlanSheetCopier.copySheet(targetWb, source, "副本");
            XSSFSheet target = (XSSFSheet) copied;
            CTRow dstRow = ((XSSFRow) target.getRow(4)).getCTRow();
            assertTrue(dstRow.getHidden(), "整表复制不能把实际隐藏行展开");
            assertTrue(dstRow.getCollapsed());
            assertEquals(1, dstRow.getOutlineLevel());

            assertEquals(source.getCTWorksheet().sizeOfColsArray(),
                    target.getCTWorksheet().sizeOfColsArray());
            CTCol dstCol = target.getCTWorksheet()
                    .getColsArray(target.getCTWorksheet().sizeOfColsArray() - 1)
                    .getColArray(0);
            assertEquals(3, dstCol.getMin());
            assertEquals(5, dstCol.getMax());
            assertEquals(12.5, dstCol.getWidth(), 0.01);
            assertTrue(dstCol.getHidden(), "整表复制不能把实际隐藏列展开");
            assertTrue(dstCol.getCollapsed());
            assertEquals(2, dstCol.getOutlineLevel());

            Sheet appended = targetWb.createSheet("追加");
            appended.createRow(0).createCell(0).setCellValue("占位");
            ArrivalPlanSheetCopier.appendRows(appended, source, 4, 4, 1);
            CTRow appendedRow = ((XSSFRow) appended.getRow(1)).getCTRow();
            assertTrue(appendedRow.getHidden(), "跨行搬运也要保留实际隐藏状态");
            assertTrue(appendedRow.getCollapsed());
            assertEquals(1, appendedRow.getOutlineLevel());
        }
    }
}