package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCalcPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCalcMode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 生成产销收尾里和宏对齐：
 * PMC 和两行产能的周格留空；项目表里含 #REF! 的公式，能从 SUM 里摘掉就摘掉，否则清空；
 * 销售预测/瓶颈物料（及分厂瓶颈投产-物料）月周强制数量数值格式（与宏样式格式刷一致）；
 * 落盘前把工作簿计算方式标成自动（与宏收尾 Application.Calculation=Automatic 对齐）。
 */
public final class ModelProdSalesMacroGenerateFinish {

    private ModelProdSalesMacroGenerateFinish() {
    }

    public static void apply(Workbook wb, ModelProdSalesIntegrateLog log) {
        if (wb == null) {
            return;
        }
        int blanked = blankCapacityWeeks(wb);
        int cleared = clearDeadProjectFormulas(wb);
        int qtyFixed = ModelProdSalesQuantityNumericSupport.applyWorkbook(wb);
        ensureCalcAutomatic(wb);
        if (log != null) {
            log.info("PMC 与两行产能周格已留空 " + blanked + "，项目废弃公式已处理 " + cleared
                    + "，销售预测/瓶颈物料文本数已收 " + qtyFixed + "，计算方式已标自动");
            log.stat("macro_blank_capacity_weeks", blanked);
            log.stat("macro_dead_formulas", cleared);
            log.stat("macro_qty_numeric_fixed", qtyFixed);
        }
    }

    /** 与宏「计算方式设为自动」对齐：calcMode=auto，打开时全量重算。 */
    static void ensureCalcAutomatic(Workbook wb) {
        if (wb == null) {
            return;
        }
        wb.setForceFormulaRecalculation(true);
        if (!(wb instanceof XSSFWorkbook)) {
            return;
        }
        CTWorkbook ct = ((XSSFWorkbook) wb).getCTWorkbook();
        if (ct == null) {
            return;
        }
        CTCalcPr calcPr = ct.isSetCalcPr() ? ct.getCalcPr() : ct.addNewCalcPr();
        calcPr.setCalcMode(STCalcMode.AUTO);
        calcPr.setFullCalcOnLoad(true);
    }

    /** SUM 里丢掉含 #REF! 的项。还剩引用就返回新公式，否则返回空。不是这种合计也返回空。 */
    static String dropDeadSum(String formula) {
        if (formula == null) {
            return "";
        }
        String body = formula.trim();
        if (body.startsWith("=")) {
            body = body.substring(1).trim();
        }
        if (body.startsWith("@")) {
            body = body.substring(1).trim();
        }
        String upper = body.toUpperCase(Locale.ROOT);
        String prefix = "SUM(";
        if (upper.startsWith("_XLFN.SUM(")) {
            prefix = body.substring(0, "_xlfn.SUM".length() + 1);
        } else if (!upper.startsWith("SUM(")) {
            return "";
        }
        if (!body.endsWith(")")) {
            return "";
        }
        String inner = body.substring(prefix.length(), body.length() - 1);
        List<String> args = splitTop(inner);
        StringBuilder kept = new StringBuilder();
        for (int i = 0; i < args.size(); i++) {
            String piece = args.get(i).trim();
            if (piece.isEmpty() || piece.toUpperCase(Locale.ROOT).contains("#REF!")) {
                continue;
            }
            if (kept.length() > 0) {
                kept.append(',');
            }
            kept.append(piece);
        }
        if (kept.length() == 0) {
            return "";
        }
        return "=SUM(" + kept + ")";
    }

    private static int blankCapacityWeeks(Workbook wb) {
        int n = 0;
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !ModelProdSalesConstants.isPlantOutputSheetName(sheet.getSheetName())) {
                continue;
            }
            int[] weeks = weekColumns(sheet, header0);
            if (weeks.length == 0) {
                continue;
            }
            int span = ModelProdSalesLayout.blockRows(sheet.getSheetName());
            int cat = com.poi.modelprodsales.ModelProdSalesHeaderCatalog.plantCategoryColIndex();
            for (ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block
                    : ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(sheet)) {
                for (int item = 0; item < span; item++) {
                    int row0 = block.row0 + item;
                    String label = ModelProdSalesCellReader.read(sheet, row0, cat);
                    if (!leavesWeekBlank(label)) {
                        continue;
                    }
                    for (int col : weeks) {
                        Cell cell = cell(sheet, row0, col);
                        if (cell == null || cell.getCellType() == CellType.BLANK) {
                            continue;
                        }
                        CellStyle style = cell.getCellStyle();
                        cell.setBlank();
                        if (style != null) {
                            cell.setCellStyle(style);
                        }
                        n++;
                    }
                }
            }
        }
        return n;
    }

    private static boolean leavesWeekBlank(String label) {
        if (label == null) {
            return false;
        }
        String text = label.trim();
        return "PMC回复出货".equals(text)
                || "瓶颈投产-产能".equals(text)
                || "模块-产能".equals(text);
    }

    private static int clearDeadProjectFormulas(Workbook wb) {
        int n = 0;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null || !ModelProdSalesConstants.isProjectSummarySheetName(sheet.getSheetName())) {
                continue;
            }
            int last = sheet.getLastRowNum();
            for (int r = 0; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                short cols = row.getLastCellNum();
                for (int c = 0; c < cols; c++) {
                    Cell cell = row.getCell(c);
                    if (!isMergeOrigin(sheet, r, c) || cell == null || cell.getCellType() != CellType.FORMULA) {
                        continue;
                    }
                    String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
                    if (formula == null || !formula.toUpperCase(Locale.ROOT).contains("#REF!")) {
                        continue;
                    }
                    String cleaned = dropDeadSum(formula);
                    if (cleaned.isEmpty()) {
                        CellStyle style = cell.getCellStyle();
                        cell.setBlank();
                        if (style != null) {
                            cell.setCellStyle(style);
                        }
                    } else {
                        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, cleaned);
                    }
                    clearMarkFill(cell);
                    n++;
                }
            }
        }
        return n;
    }

    private static boolean isMergeOrigin(Sheet sheet, int row, int col) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.isInRange(row, col)) {
                return region.getFirstRow() == row && region.getFirstColumn() == col;
            }
        }
        return true;
    }

    private static void clearMarkFill(Cell cell) {
        CellStyle style = cell.getCellStyle();
        if (!(style instanceof XSSFCellStyle)) {
            return;
        }
        XSSFCellStyle current = (XSSFCellStyle) style;
        if (current.getFillPattern() != FillPatternType.SOLID_FOREGROUND) {
            return;
        }
        XSSFColor color = current.getFillForegroundColorColor();
        if (color == null || !color.isRGB() || color.getRGB() == null || color.getRGB().length < 3) {
            return;
        }
        byte[] rgb = color.getRGB();
        int red = rgb[0] & 0xFF;
        int green = rgb[1] & 0xFF;
        int blue = rgb[2] & 0xFF;
        boolean pureRed = red == 255 && green == 0 && blue == 0;
        boolean paleYellow = red == 255 && green == 255 && blue == 153;
        if (!pureRed && !paleYellow) {
            return;
        }
        XSSFCellStyle next = (XSSFCellStyle) cell.getSheet().getWorkbook().createCellStyle();
        next.cloneStyleFrom(current);
        next.setFillPattern(FillPatternType.NO_FILL);
        cell.setCellStyle(next);
    }

    private static List<String> splitTop(String text) {
        List<String> args = new ArrayList<String>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '(') {
                depth++;
            } else if (ch == ')' && depth > 0) {
                depth--;
            } else if (ch == ',' && depth == 0) {
                args.add(text.substring(start, i));
                start = i + 1;
            }
        }
        args.add(text.substring(start));
        return args;
    }

    private static int[] weekColumns(Sheet sheet, int header0) {
        List<Integer> cols = new ArrayList<Integer>();
        Row header = sheet.getRow(header0);
        if (header == null) {
            return new int[0];
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (ModelProdSalesProjectBottleneckRollupSupport.isWeekLabel(
                    ModelProdSalesCellReader.read(sheet, header0, c))) {
                cols.add(Integer.valueOf(c));
            }
        }
        int[] out = new int[cols.size()];
        for (int i = 0; i < cols.size(); i++) {
            out[i] = cols.get(i).intValue();
        }
        return out;
    }

    private static Cell cell(Sheet sheet, int row0, int col0) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return null;
        }
        return row.getCell(col0);
    }
}
