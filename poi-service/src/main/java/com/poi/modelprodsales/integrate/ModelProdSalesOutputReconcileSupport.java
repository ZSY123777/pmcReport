package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesPoiBootstrap;
import com.poi.modelprodsales.integrate.ModelProdSalesUserSuiteSheetSupport.Suite;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.formula.FormulaParser;
import org.apache.poi.ss.formula.FormulaRenderer;
import org.apache.poi.ss.formula.FormulaShifter;
import org.apache.poi.ss.formula.FormulaType;
import org.apache.poi.ss.formula.ptg.Ptg;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFEvaluationWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 再次生成产销时，按「项目」里的套对齐分厂、汇总、集团汇总。
 * 已有的套不改那些表；新套从本次重算结果末尾追加；项目里没有、集团汇总里还有的套从各表删掉。
 * 公式用相对引用，删行、复制套时跟着行走。
 */
public final class ModelProdSalesOutputReconcileSupport {

    private ModelProdSalesOutputReconcileSupport() {
    }

    public static byte[] reconcile(byte[] previousBytes, byte[] freshBytes) throws Exception {
        if (previousBytes == null || previousBytes.length == 0
                || freshBytes == null || freshBytes.length == 0) {
            return freshBytes;
        }
        try (Workbook previous = ModelProdSalesPoiBootstrap.openWorkbook(previousBytes, "增量生成");
             Workbook fresh = ModelProdSalesPoiBootstrap.openWorkbook(freshBytes, "本次项目");
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            if (ModelProdSalesUserSuiteSheetSupport.findInfoSheet(previous) == null
                    || ModelProdSalesUserSuiteSheetSupport.findInfoSheet(fresh) == null) {
                return freshBytes;
            }
            unprotectAll(previous);
            ModelProdSalesHeaderLayoutMigrator.apply(previous);
            List<Suite> oldSuites = ModelProdSalesUserSuiteSheetSupport.extract(previous);
            List<Suite> newSuites = ModelProdSalesUserSuiteSheetSupport.extract(fresh);
            if (oldSuites.isEmpty()) {
                return freshBytes;
            }
            boolean[] kept = new boolean[oldSuites.size()];
            boolean[] placed = new boolean[newSuites.size()];
            Sheet oldInfo = ModelProdSalesUserSuiteSheetSupport.findInfoSheet(previous);
            Sheet newInfo = ModelProdSalesUserSuiteSheetSupport.findInfoSheet(fresh);
            int oldHeader = ModelProdSalesUserSuiteSheetSupport.findHeader(oldInfo);
            int newHeader = ModelProdSalesUserSuiteSheetSupport.findHeader(newInfo);
            for (int i = 0; i < newSuites.size(); i++) {
                String key = keyOf(newSuites.get(i), i);
                for (int j = 0; j < oldSuites.size(); j++) {
                    if (kept[j] || !key.equals(keyOf(oldSuites.get(j), j))) {
                        continue;
                    }
                    kept[j] = true;
                    placed[i] = true;
                    ModelProdSalesUserSuiteSheetSupport.writeFields(
                            oldInfo, oldHeader, oldSuites.get(j).sheetRow0, newSuites.get(i).fields);
                    break;
                }
            }
            List<Integer> removed = new ArrayList<Integer>();
            for (int j = 0; j < oldSuites.size(); j++) {
                if (!kept[j]) {
                    removed.add(Integer.valueOf(j));
                }
            }
            deleteSuites(previous, oldInfo, oldHeader, oldSuites, removed);
            List<int[]> freshInfoSpans = ModelProdSalesUserSuiteSheetSupport.suiteSpans(newInfo, newHeader);
            for (int i = 0; i < newSuites.size(); i++) {
                if (placed[i] || i >= freshInfoSpans.size()) {
                    continue;
                }
                appendSuite(previous, fresh, i, freshInfoSpans.get(i));
            }
            com.poi.modelprodsales.ModelProdSalesWorkbookFinish.write(previous, bos);
            return bos.toByteArray();
        } finally {
            ModelProdSalesCellReader.clearCaches();
        }
    }

    private static void deleteSuites(Workbook wb, Sheet info, int header0, List<Suite> suites, List<Integer> removed) {
        if (removed == null || removed.isEmpty()) {
            return;
        }
        List<int[]> infoSpans = ModelProdSalesUserSuiteSheetSupport.suiteSpans(info, header0);
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || sheet == info) {
                continue;
            }
            boolean group = ModelProdSalesConstants.isGroupSummarySheetName(sheet.getSheetName());
            boolean summary = ModelProdSalesConstants.isSummarySheetName(sheet.getSheetName());
            boolean plant = ModelProdSalesConstants.isPlantOutputSheetName(sheet.getSheetName());
            if (!group && !summary && !plant) {
                continue;
            }
            List<int[]> blocks = ModelProdSalesUserSuiteSheetSupport.salesBlocks(sheet, group);
            for (int k = removed.size() - 1; k >= 0; k--) {
                int index = removed.get(k).intValue();
                if (index < 0 || index >= blocks.size()) {
                    continue;
                }
                int[] block = blocks.get(index);
                cutRows(wb, sheet, block[0], block[1]);
            }
        }
        for (int k = removed.size() - 1; k >= 0; k--) {
            int index = removed.get(k).intValue();
            if (index < 0 || index >= infoSpans.size()) {
                continue;
            }
            if (index >= suites.size()) {
                continue;
            }
            int[] span = infoSpans.get(index);
            cutRows(wb, info, span[0], span[1]);
        }
    }

    private static void appendSuite(Workbook dest, Workbook src, int suiteIndex, int[] infoSpan) {
        Sheet srcInfo = ModelProdSalesUserSuiteSheetSupport.findInfoSheet(src);
        Sheet destInfo = ModelProdSalesUserSuiteSheetSupport.findInfoSheet(dest);
        List<Sheet> srcSheets = new ArrayList<Sheet>();
        List<Sheet> destSheets = new ArrayList<Sheet>();
        List<int[]> spans = new ArrayList<int[]>();
        srcSheets.add(srcInfo);
        destSheets.add(destInfo);
        spans.add(infoSpan);
        for (int i = 0; i < src.getNumberOfSheets(); i++) {
            Sheet sheet = src.getSheetAt(i);
            if (sheet == null || sheet == srcInfo) {
                continue;
            }
            String name = sheet.getSheetName();
            boolean group = ModelProdSalesConstants.isGroupSummarySheetName(name);
            boolean summary = ModelProdSalesConstants.isSummarySheetName(name);
            boolean plant = ModelProdSalesConstants.isPlantOutputSheetName(name);
            if (!group && !summary && !plant) {
                continue;
            }
            Sheet target = dest.getSheet(name);
            if (target == null) {
                continue;
            }
            List<int[]> blocks = ModelProdSalesUserSuiteSheetSupport.salesBlocks(sheet, group);
            if (suiteIndex < 0 || suiteIndex >= blocks.size()) {
                continue;
            }
            srcSheets.add(sheet);
            destSheets.add(target);
            spans.add(blocks.get(suiteIndex));
        }
        int[] destStart = new int[srcSheets.size()];
        for (int i = 0; i < srcSheets.size(); i++) {
            int start = destSheets.get(i).getLastRowNum() + 1;
            if (start < 1) {
                start = 1;
            }
            destStart[i] = start;
        }
        for (int i = 0; i < srcSheets.size(); i++) {
            int srcStart = spans.get(i)[0];
            int srcEnd = spans.get(i)[1];
            copyRows(srcSheets.get(i), srcStart, srcEnd, destSheets.get(i), destStart[i]);
            if (!(dest instanceof XSSFWorkbook)) {
                continue;
            }
            for (int j = 0; j < srcSheets.size(); j++) {
                int amount = destStart[j] - spans.get(j)[0];
                if (amount == 0) {
                    continue;
                }
                FormulaShifter shifter = FormulaShifter.createForRowCopy(
                        dest.getSheetIndex(destSheets.get(j)),
                        destSheets.get(j).getSheetName(),
                        spans.get(j)[0],
                        spans.get(j)[1],
                        destStart[j],
                        SpreadsheetVersion.EXCEL2007);
                adjustSheet(dest, shifter, destSheets.get(i), destStart[i], destStart[i] + (srcEnd - srcStart));
            }
        }
    }

    private static void cutRows(Workbook wb, Sheet sheet, int start0, int end0) {
        int last = sheet.getLastRowNum();
        int firstMoved = end0 + 1;
        int amount = -(end0 - start0 + 1);
        ModelProdSalesUserSuiteSheetSupport.removeRows(sheet, start0, end0);
        if (!(wb instanceof XSSFWorkbook) || firstMoved > last || amount == 0) {
            return;
        }
        FormulaShifter shifter = FormulaShifter.createForRowShift(
                wb.getSheetIndex(sheet),
                sheet.getSheetName(),
                firstMoved,
                last,
                amount,
                SpreadsheetVersion.EXCEL2007);
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet other = wb.getSheetAt(i);
            if (other == null || other == sheet) {
                continue;
            }
            adjustSheet(wb, shifter, other, 0, other.getLastRowNum());
        }
    }

    private static void copyRows(Sheet src, int srcStart, int srcEnd, Sheet dest, int destStart) {
        int delta = destStart - srcStart;
        for (int r = srcStart; r <= srcEnd; r++) {
            Row srcRow = src.getRow(r);
            Row destRow = dest.createRow(destStart + (r - srcStart));
            if (srcRow == null) {
                continue;
            }
            destRow.setHeight(srcRow.getHeight());
            short last = srcRow.getLastCellNum();
            for (int c = 0; c < last; c++) {
                Cell srcCell = srcRow.getCell(c);
                if (srcCell == null || srcCell.getCellType() == CellType.BLANK) {
                    continue;
                }
                Cell destCell = destRow.createCell(c);
                CellStyle style = dest.getWorkbook().createCellStyle();
                if (srcCell.getCellStyle() != null) {
                    style.cloneStyleFrom(srcCell.getCellStyle());
                }
                destCell.setCellStyle(style);
                if (srcCell.getCellType() == CellType.FORMULA) {
                    destCell.setCellFormula(srcCell.getCellFormula());
                } else if (srcCell.getCellType() == CellType.NUMERIC) {
                    destCell.setCellValue(srcCell.getNumericCellValue());
                } else if (srcCell.getCellType() == CellType.BOOLEAN) {
                    destCell.setCellValue(srcCell.getBooleanCellValue());
                } else if (srcCell.getCellType() == CellType.STRING) {
                    destCell.setCellValue(srcCell.getStringCellValue());
                }
            }
        }
        for (int i = 0; i < src.getNumMergedRegions(); i++) {
            CellRangeAddress region = src.getMergedRegion(i);
            if (region.getFirstRow() < srcStart || region.getLastRow() > srcEnd) {
                continue;
            }
            dest.addMergedRegion(new CellRangeAddress(
                    region.getFirstRow() + delta,
                    region.getLastRow() + delta,
                    region.getFirstColumn(),
                    region.getLastColumn()));
        }
    }

    private static void adjustSheet(Workbook wb, FormulaShifter shifter, Sheet sheet, int row0, int row1) {
        if (!(wb instanceof XSSFWorkbook) || sheet == null) {
            return;
        }
        XSSFEvaluationWorkbook eval = XSSFEvaluationWorkbook.create((XSSFWorkbook) wb);
        int sheetIx = wb.getSheetIndex(sheet);
        for (int r = row0; r <= row1; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short last = row.getLastCellNum();
            for (int c = 0; c < last; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                String formula;
                try {
                    formula = cell.getCellFormula();
                } catch (RuntimeException ex) {
                    continue;
                }
                if (formula == null || formula.isEmpty()) {
                    continue;
                }
                try {
                    Ptg[] ptgs = FormulaParser.parse(formula, eval, FormulaType.CELL, sheetIx);
                    if (shifter.adjustFormula(ptgs, sheetIx)) {
                        cell.setCellFormula(FormulaRenderer.toFormulaString(eval, ptgs));
                    }
                } catch (RuntimeException ex) {
                    // 解析不了的公式保持原样
                }
            }
        }
    }

    private static String keyOf(Suite suite, int index) {
        String id = text(suite, "项目号");
        String model = text(suite, "机种-DP/MRP");
        String key = (id + "\n" + model).trim();
        if (key.isEmpty()) {
            return "\0" + index;
        }
        return key;
    }

    private static String text(Suite suite, String header) {
        if (suite == null || suite.fields == null || suite.fields.get(header) == null) {
            return "";
        }
        return suite.fields.get(header).trim();
    }

    private static void unprotectAll(Workbook wb) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (!(sheet instanceof org.apache.poi.xssf.usermodel.XSSFSheet)) {
                continue;
            }
            org.apache.poi.xssf.usermodel.XSSFSheet xssf = (org.apache.poi.xssf.usermodel.XSSFSheet) sheet;
            if (xssf.getCTWorksheet().isSetSheetProtection()) {
                xssf.getCTWorksheet().unsetSheetProtection();
            }
        }
    }
}
