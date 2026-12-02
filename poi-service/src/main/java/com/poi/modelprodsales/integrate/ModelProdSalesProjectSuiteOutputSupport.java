package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 项目套数据的 10 行：补齐类别、差异公式、置灰、锁定写在同一次里。
 * 销售预测行保持原文字（填写模板仍是「销售预测（需填写厂别）」）。
 * 后面的瓶颈物料、良率、周期、厂别比例不动。
 * 投产-光学差异 = 瓶颈投产-产能 − 瓶颈投产-物料。
 * 投产-模块差异 = 模块-产能 − 模块投入。相对引用，不写 $。
 * 差异行的周、月都置灰锁定。PMC 周格置灰锁定，月格可填。
 * 其余类别周格可填，月格置灰锁定。
 */
public final class ModelProdSalesProjectSuiteOutputSupport {

    private static final byte[] GRAY = new byte[]{(byte) 0xD9, (byte) 0xD9, (byte) 0xD9};
    private static final byte[] WHITE = new byte[]{(byte) 255, (byte) 255, (byte) 255};

    /** 与 {@link ModelProdSalesConstants#PROJECT_SUITE_LABELS} 下标一致，单独写死。 */
    private static final int PMC = 1;
    private static final int MATERIAL = 3;
    private static final int OPTICAL = 4;
    private static final int OPTICAL_DIFF = 5;
    private static final int MODULE_CAP = 7;
    private static final int MODULE_DIFF = 8;

    private ModelProdSalesProjectSuiteOutputSupport() {
    }

    /**
     * 按这 10 行补类别和差异公式。项目表和填写模板不再调用。
     * @return 写下公式或置灰的格子数
     */
    public static int apply(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return 0;
        }
        int header0 = findHeader(sheet);
        if (header0 < 0) {
            return 0;
        }
        int bizCol = columnOf(sheet, header0, "业务分类");
        if (bizCol < 0) {
            return 0;
        }
        List<Integer> starts = suiteStarts(sheet, header0, bizCol);
        int painted = 0;
        for (int i = starts.size() - 1; i >= 0; i--) {
            painted += applySuite(sheet, header0, bizCol, starts.get(i).intValue());
        }
        return painted;
    }

    private static int applySuite(Sheet sheet, int header0, int bizCol, int suiteStart) {
        String[] labels = ModelProdSalesConstants.PROJECT_SUITE_LABELS;
        for (int i = 1; i < labels.length; i++) {
            int at = suiteStart + i;
            String biz = ModelProdSalesCellReader.read(sheet, at, bizCol);
            if (biz != null && labels[i].equals(biz.trim())) {
                continue;
            }
            insertRow(sheet, at);
            Cell bizCell = cell(sheet, at, bizCol);
            bizCell.setCellValue(labels[i]);
        }
        List<Integer> weeks = new ArrayList<Integer>();
        List<Integer> months = new ArrayList<Integer>();
        int totalCol = -1;
        Row header = sheet.getRow(header0);
        if (header != null) {
            short last = header.getLastCellNum();
            for (int c = 0; c < last; c++) {
                String text = ModelProdSalesCellReader.read(sheet, header0, c);
                if (text == null) {
                    continue;
                }
                String t = text.trim();
                if (ModelProdSalesProjectBottleneckRollupSupport.isWeekLabel(t)) {
                    weeks.add(Integer.valueOf(c));
                } else if (t.matches("\\d{4}-\\d{2}")) {
                    months.add(Integer.valueOf(c));
                } else if ("Total".equals(t)) {
                    totalCol = c;
                }
            }
        }
        Workbook wb = sheet.getWorkbook();
        DataFormat format = wb.createDataFormat();
        short num = format.getFormat("#,##0");
        Map<Integer, CellStyle> gray = new HashMap<Integer, CellStyle>();
        Map<Integer, CellStyle> open = new HashMap<Integer, CellStyle>();
        int painted = 0;
        for (int i = 1; i < labels.length; i++) {
            int row0 = suiteStart + i;
            boolean pmc = i == PMC;
            boolean diff = i == OPTICAL_DIFF || i == MODULE_DIFF;
            int minuend = i == OPTICAL_DIFF ? OPTICAL : (i == MODULE_DIFF ? MODULE_CAP : -1);
            int sub = i == OPTICAL_DIFF ? MATERIAL : (i == MODULE_DIFF ? MODULE_CAP - 1 : -1);
            for (int w = 0; w < weeks.size(); w++) {
                int col = weeks.get(w).intValue();
                if (diff) {
                    painted += writeDiff(sheet, row0, suiteStart + minuend, suiteStart + sub, col, num, gray);
                } else if (pmc) {
                    painted += writeZeroLocked(sheet, row0, col, num, gray);
                } else {
                    painted += writeOpen(sheet, row0, col, num, open);
                }
            }
            for (int m = 0; m < months.size(); m++) {
                int col = months.get(m).intValue();
                if (diff) {
                    painted += writeDiff(sheet, row0, suiteStart + minuend, suiteStart + sub, col, num, gray);
                } else if (pmc) {
                    painted += writeOpen(sheet, row0, col, num, open);
                } else {
                    painted += writeLockedBlank(sheet, row0, col, num, gray);
                }
            }
            if (totalCol >= 0) {
                painted += writeTotal(sheet, row0, weeks, months, totalCol, num, gray);
            }
        }
        return painted;
    }

    private static int writeDiff(Sheet sheet, int row0, int minuendRow0, int subRow0, int col,
                                 short num, Map<Integer, CellStyle> gray) {
        Cell cell = cell(sheet, row0, col);
        String letter = CellReference.convertNumToColString(col);
        String formula = ModelProdSalesExcelFormula.subtractRefsCoerced(
                letter + (minuendRow0 + 1), letter + (subRow0 + 1));
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula);
        cell.setCellStyle(grayStyle(sheet.getWorkbook(), cell.getCellStyle(), num, gray));
        return 1;
    }

    private static int writeZeroLocked(Sheet sheet, int row0, int col, short num, Map<Integer, CellStyle> gray) {
        Cell cell = cell(sheet, row0, col);
        cell.setCellValue(0);
        cell.setCellStyle(grayStyle(sheet.getWorkbook(), cell.getCellStyle(), num, gray));
        return 1;
    }

    /** 月格没有公式时只置灰锁定，已有数值或公式留着。 */
    private static int writeLockedBlank(Sheet sheet, int row0, int col, short num, Map<Integer, CellStyle> gray) {
        Cell cell = cell(sheet, row0, col);
        cell.setCellStyle(grayStyle(sheet.getWorkbook(), cell.getCellStyle(), num, gray));
        return 1;
    }

    private static int writeOpen(Sheet sheet, int row0, int col, short num, Map<Integer, CellStyle> open) {
        Cell cell = cell(sheet, row0, col);
        cell.setCellStyle(openStyle(sheet.getWorkbook(), cell.getCellStyle(), num, open));
        return 1;
    }

    private static int writeTotal(Sheet sheet, int row0, List<Integer> weeks, List<Integer> months,
                                  int totalCol, short num, Map<Integer, CellStyle> gray) {
        Cell cell = cell(sheet, row0, totalCol);
        String formula = totalFormula(weeks, months, row0 + 1);
        if (formula != null) {
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula);
        }
        cell.setCellStyle(grayStyle(sheet.getWorkbook(), cell.getCellStyle(), num, gray));
        return 1;
    }

    /** 周列一段、月列一段各自相加。不连续就不写公式，只锁定。 */
    private static String totalFormula(List<Integer> weeks, List<Integer> months, int excelRow) {
        String weekSum = contiguousSum(weeks, excelRow);
        String monthSum = contiguousSum(months, excelRow);
        if (weekSum == null) {
            return monthSum;
        }
        if (monthSum == null) {
            return weekSum;
        }
        return weekSum + "+" + monthSum;
    }

    private static String contiguousSum(List<Integer> cols, int excelRow) {
        if (cols == null || cols.isEmpty()) {
            return null;
        }
        int first = cols.get(0).intValue();
        int last = cols.get(cols.size() - 1).intValue();
        if (last - first + 1 != cols.size()) {
            return null;
        }
        return "SUM(" + ModelProdSalesExcelUtils.colLetterFromIndex(first) + excelRow
                + ":" + ModelProdSalesExcelUtils.colLetterFromIndex(last) + excelRow + ")";
    }

    private static void insertRow(Sheet sheet, int at) {
        int n = sheet.getNumMergedRegions();
        for (int i = n - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstRow() < at && region.getLastRow() >= at) {
                sheet.removeMergedRegion(i);
            }
        }
        int last = sheet.getLastRowNum();
        if (last >= at) {
            sheet.shiftRows(at, last, 1, true, false);
        }
        Row existing = sheet.getRow(at);
        if (existing != null) {
            sheet.removeRow(existing);
        }
        sheet.createRow(at);
    }

    private static List<Integer> suiteStarts(Sheet sheet, int header0, int bizCol) {
        List<Integer> starts = new ArrayList<Integer>();
        int last = sheet.getLastRowNum();
        for (int r = header0 + 1; r <= last; ) {
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (!ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                r++;
                continue;
            }
            int len = ModelProdSalesBizSuiteWalkSupport.suiteLengthAt(sheet, r, bizCol, last);
            if (len <= 0) {
                break;
            }
            starts.add(Integer.valueOf(r));
            r += len;
        }
        return starts;
    }

    private static int findHeader(Sheet sheet) {
        int last = Math.min(sheet.getLastRowNum(), 40);
        int found = -1;
        for (int r = 0; r <= last; r++) {
            if (columnOf(sheet, r, "业务分类") >= 0) {
                found = r;
            }
        }
        if (found >= 0) {
            return found;
        }
        return ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
    }

    private static int columnOf(Sheet sheet, int row0, String name) {
        Row row = sheet.getRow(row0);
        if (row == null || name == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, row0, c);
            if (text != null && name.equals(text.trim())) {
                return c;
            }
        }
        return -1;
    }

    private static Cell cell(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        return cell;
    }

    private static CellStyle grayStyle(Workbook wb, CellStyle src, short num, Map<Integer, CellStyle> cache) {
        Integer key = Integer.valueOf(src == null ? -1 : src.getIndex());
        CellStyle hit = cache.get(key);
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle copy = (XSSFCellStyle) wb.createCellStyle();
        if (src != null && src.getIndex() != 0) {
            copy.cloneStyleFrom(src);
        }
        copy.setDataFormat(num);
        copy.setFillForegroundColor(new XSSFColor(GRAY, null));
        copy.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        copy.setLocked(true);
        copy.getCoreXf().setApplyProtection(true);
        cache.put(key, copy);
        return copy;
    }

    private static CellStyle openStyle(Workbook wb, CellStyle src, short num, Map<Integer, CellStyle> cache) {
        Integer key = Integer.valueOf(src == null ? -1 : src.getIndex());
        CellStyle hit = cache.get(key);
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle copy = (XSSFCellStyle) wb.createCellStyle();
        if (src != null && src.getIndex() != 0) {
            copy.cloneStyleFrom(src);
        }
        copy.setDataFormat(num);
        copy.setFillForegroundColor(new XSSFColor(WHITE, null));
        copy.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        copy.setLocked(false);
        copy.getCoreXf().setApplyProtection(true);
        cache.put(key, copy);
        return copy;
    }
}
