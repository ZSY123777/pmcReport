package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesPoiBootstrap;
import com.poi.modelprodsales.integrate.ModelProdSalesUserSuiteSheetSupport.Suite;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 再次生成产销时直接用本次整本重算。
 * 在旧文件上删套会把良率、厂别比例引用写成 #REF!，项目信息的合并也会丢。
 */
public final class ModelProdSalesOutputReconcileSupport {

    /** 跨工作簿复制样式时按源样式复用，避免一格一个新样式。 */
    private static final ThreadLocal<Map<Integer, CellStyle>> COPIED_STYLES =
            ThreadLocal.withInitial(HashMap::new);

    private ModelProdSalesOutputReconcileSupport() {
    }

    public static byte[] reconcile(byte[] previousBytes, byte[] freshBytes) throws Exception {
        if (previousBytes == null || previousBytes.length == 0
                || freshBytes == null || freshBytes.length == 0) {
            return freshBytes;
        }
        if (!isZip(previousBytes) || !isZip(freshBytes)) {
            return freshBytes;
        }
        // 旧文件上删套会把还在用的良率、厂别比例引用改成 #REF!。
        // 再次生成不改旧表上的套：旧分厂表原样留下，这次的新表用厂别_2，瓶颈周格抄上一张。
        XSSFWorkbook previous = null;
        XSSFWorkbook fresh = null;
        try {
            previous = open(previousBytes);
            fresh = open(freshBytes);
            if (previous == null || fresh == null) {
                return freshBytes;
            }
            if (!ModelProdSalesPlantSheetCarry.carry(fresh, previous)) {
                return freshBytes;
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            fresh.write(bos);
            return bos.toByteArray();
        } catch (Exception ex) {
            return freshBytes;
        } finally {
            if (previous != null) {
                previous.close();
            }
            if (fresh != null) {
                fresh.close();
            }
        }
    }

    private static boolean isZip(byte[] bytes) {
        return bytes.length >= 2 && bytes[0] == 'P' && bytes[1] == 'K';
    }

    private static XSSFWorkbook open(byte[] bytes) {
        try {
            Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(bytes, "再次生成产销");
            if (wb instanceof XSSFWorkbook) {
                return (XSSFWorkbook) wb;
            }
            wb.close();
            return null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static void deleteSuites(Workbook wb, Sheet info, int header0, List<Suite> suites, List<Integer> removed) {
        if (removed == null || removed.isEmpty()) {
            return;
        }
        List<int[]> infoSpans = ModelProdSalesUserSuiteSheetSupport.suiteSpans(info, header0);
        Map<Sheet, List<int[]>> cuts = new IdentityHashMap<Sheet, List<int[]>>();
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
            List<int[]> chosen = new ArrayList<int[]>();
            for (int k = 0; k < removed.size(); k++) {
                int index = removed.get(k).intValue();
                if (index < 0 || index >= blocks.size()) {
                    continue;
                }
                chosen.add(blocks.get(index));
            }
            if (!chosen.isEmpty()) {
                cuts.put(sheet, chosen);
            }
        }
        List<int[]> infoCuts = new ArrayList<int[]>();
        for (int k = 0; k < removed.size(); k++) {
            int index = removed.get(k).intValue();
            if (index < 0 || index >= infoSpans.size() || index >= suites.size()) {
                continue;
            }
            infoCuts.add(infoSpans.get(index));
        }
        if (!infoCuts.isEmpty()) {
            cuts.put(info, infoCuts);
        }
        for (Map.Entry<Sheet, List<int[]>> entry : cuts.entrySet()) {
            ModelProdSalesSheetRowDelete.deleteRanges(wb, entry.getKey(), entry.getValue());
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
                adjustCopiedFormulas(destSheets.get(i), destSheets.get(j).getSheetName(),
                        spans.get(j)[0], spans.get(j)[1], amount,
                        destStart[i], destStart[i] + (srcEnd - srcStart));
            }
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
                CellStyle style = copiedStyle(srcCell, dest.getWorkbook());
                if (style != null) {
                    destCell.setCellStyle(style);
                }
                if (srcCell.getCellType() == CellType.FORMULA) {
                    String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(srcCell);
                    if (formula != null && !formula.isEmpty()) {
                        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(destCell, formula);
                    }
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

    private static CellStyle copiedStyle(Cell srcCell, Workbook destWb) {
        CellStyle src = srcCell.getCellStyle();
        if (src == null || destWb == null) {
            return null;
        }
        Map<Integer, CellStyle> map = COPIED_STYLES.get();
        int key = System.identityHashCode(src);
        CellStyle cached = map.get(Integer.valueOf(key));
        if (cached != null) {
            return cached;
        }
        CellStyle created = destWb.createCellStyle();
        created.cloneStyleFrom(src);
        map.put(Integer.valueOf(key), created);
        return created;
    }

    private static void adjustCopiedFormulas(Sheet formulaSheet, String movedSheet,
                                              int srcStart0, int srcEnd0, int delta,
                                              int row0, int row1) {
        if (delta == 0 || formulaSheet == null || movedSheet == null || row1 < row0) {
            return;
        }
        int last = formulaSheet.getLastRowNum();
        int from = Math.max(0, row0);
        int to = Math.min(last, row1);
        String formulaSheetName = formulaSheet.getSheetName();
        for (int r = from; r <= to; r++) {
            Row row = formulaSheet.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            for (int c = 0; c < n; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
                if (formula == null || formula.isEmpty()) {
                    continue;
                }
                String next = ModelProdSalesFormulaRowShift.shiftCopied(
                        formula, formulaSheetName, movedSheet, srcStart0, srcEnd0, delta);
                if (!formula.equals(next)) {
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, next);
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
