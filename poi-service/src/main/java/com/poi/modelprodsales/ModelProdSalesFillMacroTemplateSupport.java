package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesColumnWidths;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * 填写副本的产销数据模板。这里只写数值、样式号和列宽，不逐格刷样式。
 * 打开文件后由宏按样式号整片填写。
 */
public final class ModelProdSalesFillMacroTemplateSupport {

    static final String SHEET_VALUES = "_格";
    static final String SHEET_STYLES_IDS = "_号";
    static final String SHEET_WIDTHS = "_宽";
    static final String SHEET_STYLE_TABLE = "_样式";
    static final String SHEET_PARAMS = "_参数";

    private static final int STYLE_HEADER = 1;
    private static final int STYLE_TEXT = 20;
    private static final int STYLE_CENTER = 22;
    private static final int STYLE_PERCENT = 23;
    private static final int STYLE_CYCLE = 24;
    private static final int STYLE_MODULE = 25;
    private static final int STYLE_BIZ_GREEN = 13;
    private static final int STYLE_BIZ_CYCLE = 14;
    private static final int STYLE_BIZ_BLUE = 15;
    private static final int STYLE_BIZ_PURPLE = 16;
    private static final int STYLE_BIZ_YELLOW = 17;
    private static final int STYLE_BIZ_PLAIN = 18;

    private static final int[][] MONTH_FILLS = {
            {252, 252, 252},
            {236, 248, 240},
            {236, 242, 250},
            {252, 248, 236},
            {240, 250, 246},
            {246, 240, 250}
    };

    private ModelProdSalesFillMacroTemplateSupport() {
    }

    public static byte[] build(java.time.YearMonth period, List<java.util.Map<String, String>> masters,
                               byte[] pcsBytes) throws IOException {
        byte[] plain = writePayload(period, masters, pcsBytes);
        return ModelProdSalesFillTemplateMacroInject.inject(plain);
    }

    static byte[] writePayload(java.time.YearMonth period, List<java.util.Map<String, String>> masters,
                               byte[] pcsBytes) throws IOException {
        java.time.YearMonth ym = period != null ? period : java.time.YearMonth.now();
        ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(ym);
        String[] shown = headerLabels(cols);
        int bizCol = bizColumn(shown);
        List<String[]> data = ModelProdSalesPersonalDateTemplateSupport.plainFillRows(masters, pcsBytes);
        int nRows = 2 + data.size();
        int nCols = cols.totalCols;

        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            // 下载给用户看的可见页用「项目」；宏填完后用户再上传仍取第一个 Sheet。
            Sheet visible = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            Row note = visible.createRow(0);
            note.createCell(0).setCellValue("请启用宏。启用后，本表会按计算结果整片填上表头、列宽和文字。");
            visible.createRow(1).createCell(0).setCellValue("若已启用仍是空白，请关闭本文件再打开一次。");

            Sheet values = wb.createSheet(SHEET_VALUES);
            Sheet ids = wb.createSheet(SHEET_STYLES_IDS);
            writeGrid(values, ids, cols, shown, bizCol, data);
            writeWidths(wb.createSheet(SHEET_WIDTHS), cols, shown, bizCol);
            writeStyleTable(wb.createSheet(SHEET_STYLE_TABLE));
            writeParams(wb.createSheet(SHEET_PARAMS), nRows, nCols, bizCol);
            wb.setActiveSheet(0);
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static void writeGrid(Sheet values, Sheet ids,
                                  ModelProdSalesPersonalDateTemplateSupport.DateCols cols,
                                  String[] shown, int bizCol, List<String[]> data) {
        int nCols = cols.totalCols;
        Row group = values.createRow(0);
        Row groupId = ids.createRow(0);
        Row header = values.createRow(1);
        Row headerId = ids.createRow(1);
        for (int c = 0; c < nCols; c++) {
            int month = monthAt(cols, c);
            if (c < shown.length) {
                header.createCell(c).setCellValue(shown[c] == null ? "" : shown[c]);
                headerId.createCell(c).setCellValue(STYLE_HEADER);
                group.createCell(c).setCellValue("");
                groupId.createCell(c).setCellValue(STYLE_HEADER);
            } else if (month > 0) {
                java.time.YearMonth ym = monthOf(cols, c);
                String label = ym == null ? "" : ModelProdSalesLayout.periodLabel(ym.getYear(), ym.getMonthValue());
                String week = weekText(cols, c);
                group.createCell(c).setCellValue(label);
                groupId.createCell(c).setCellValue(groupStyle(month));
                header.createCell(c).setCellValue(week);
                headerId.createCell(c).setCellValue(periodStyle(month));
            } else {
                group.createCell(c).setCellValue("");
                groupId.createCell(c).setCellValue(0);
                header.createCell(c).setCellValue("");
                headerId.createCell(c).setCellValue(0);
            }
        }
        for (int r = 0; r < data.size(); r++) {
            String[] line = data.get(r);
            String biz = line != null && bizCol >= 0 && bizCol < line.length ? line[bizCol] : "";
            int bizStyle = bizStyle(biz);
            int dynStyle = dynamicStyle(biz);
            Row row = values.createRow(r + 2);
            Row idRow = ids.createRow(r + 2);
            for (int c = 0; c < nCols; c++) {
                String text = "";
                if (line != null && c < line.length && line[c] != null) {
                    text = line[c];
                }
                row.createCell(c).setCellValue(text);
                int style = c == bizCol ? bizStyle : (c < cols.fixedCount ? STYLE_TEXT : dynStyle);
                idRow.createCell(c).setCellValue(style);
            }
        }
    }

    private static void writeWidths(Sheet sheet, ModelProdSalesPersonalDateTemplateSupport.DateCols cols,
                                    String[] shown, int bizCol) {
        boolean[] fixedHidden = ModelProdSalesHeaderCatalog.fillHiddenFlags();
        Row width = sheet.createRow(0);
        Row hidden = sheet.createRow(1);
        Row level = sheet.createRow(2);
        int group3End = ModelProdSalesPersonalDateTemplateSupport.fillPrevMonthEndCol(cols);
        for (int c = 0; c < cols.totalCols; c++) {
            width.createCell(c).setCellValue(widthChars(c, bizCol, shown, cols));
            boolean hide = c < fixedHidden.length && fixedHidden[c];
            int outline = hide ? 0 : ModelProdSalesPersonalDateTemplateSupport.fillOutlineLevel(c, cols);
            // 最后一组（历史周）默认收缩
            if (!hide && outline > 0 && c >= 21 && c <= group3End) {
                hide = true;
            }
            hidden.createCell(c).setCellValue(hide ? 1 : 0);
            level.createCell(c).setCellValue(outline);
        }
    }

    private static void writeStyleTable(Sheet sheet) {
        String[] head = {"id", "填R", "填G", "填B", "字R", "字G", "字B", "粗", "格式", "字号", "换行"};
        Row header = sheet.createRow(0);
        for (int c = 0; c < head.length; c++) {
            header.createCell(c).setCellValue(head[c]);
        }
        int row = 1;
        row = styleRow(sheet, row, STYLE_HEADER, 0xE8, 0xF5, 0xE9, -1, 1, "@", 11, 0);
        for (int m = 0; m < MONTH_FILLS.length; m++) {
            int[] rgb = MONTH_FILLS[m];
            row = styleRow(sheet, row, periodStyle(m + 1), rgb[0], rgb[1], rgb[2], -1, 1, "@", 11, 0);
            row = styleRow(sheet, row, groupStyle(m + 1), rgb[0], rgb[1], rgb[2], -1, 0, "@", 8, 0);
        }
        row = styleRow(sheet, row, STYLE_TEXT, -1, 0, 0, -1, 0, "@", 11, 1);
        row = styleRow(sheet, row, STYLE_CENTER, -1, 0, 0, -1, 0, "General", 11, 0);
        row = styleRow(sheet, row, STYLE_PERCENT, -1, 0, 0, -1, 0, "0%", 11, 0);
        row = styleRow(sheet, row, STYLE_CYCLE, 0xE3, 0xF2, 0xFD, -1, 0, "General", 11, 0);
        row = styleRow(sheet, row, STYLE_MODULE, 0xFA, 0xF5, 0xFC, -1, 0, "0%", 11, 0);
        row = styleRow(sheet, row, STYLE_BIZ_GREEN, 0xE8, 0xF5, 0xE9, -1, 0, "@", 11, 0);
        row = styleRow(sheet, row, STYLE_BIZ_CYCLE, 0xE3, 0xF2, 0xFD, 0xED7D31, 0, "@", 11, 0);
        row = styleRow(sheet, row, STYLE_BIZ_BLUE, 0xE3, 0xF2, 0xFD, -1, 0, "@", 11, 0);
        row = styleRow(sheet, row, STYLE_BIZ_PURPLE, 0xFA, 0xF5, 0xFC, -1, 0, "@", 11, 0);
        row = styleRow(sheet, row, STYLE_BIZ_YELLOW, 0xFF, 0xF9, 0xE6, -1, 0, "@", 11, 0);
        styleRow(sheet, row, STYLE_BIZ_PLAIN, -1, 0, 0, -1, 0, "@", 11, 0);
    }

    private static int styleRow(Sheet sheet, int rowIndex, int id, int fillRgb, int ignoredG, int ignoredB,
                                int fontRgb, int bold, String format, int size, int wrap) {
        int fillR = fillRgb < 0 ? -1 : (fillRgb >> 16) & 0xFF;
        int fillG = fillRgb < 0 ? -1 : (fillRgb >> 8) & 0xFF;
        int fillB = fillRgb < 0 ? -1 : fillRgb & 0xFF;
        if (fillRgb >= 0 && fillRgb <= 0xFF) {
            fillR = fillRgb;
            fillG = ignoredG;
            fillB = ignoredB;
        }
        int fontR = fontRgb < 0 ? -1 : (fontRgb >> 16) & 0xFF;
        int fontG = fontRgb < 0 ? -1 : (fontRgb >> 8) & 0xFF;
        int fontB = fontRgb < 0 ? -1 : fontRgb & 0xFF;
        Row row = sheet.createRow(rowIndex);
        row.createCell(0).setCellValue(id);
        writeColor(row, 1, fillR, fillG, fillB);
        writeColor(row, 4, fontR, fontG, fontB);
        row.createCell(7).setCellValue(bold);
        row.createCell(8).setCellValue(size);
        row.createCell(9).setCellValue(format == null ? "" : format);
        row.createCell(10).setCellValue(wrap);
        return rowIndex + 1;
    }

    private static void writeColor(Row row, int start, int r, int g, int b) {
        if (r < 0) {
            row.createCell(start).setCellValue("");
            row.createCell(start + 1).setCellValue("");
            row.createCell(start + 2).setCellValue("");
            return;
        }
        row.createCell(start).setCellValue(r);
        row.createCell(start + 1).setCellValue(g);
        row.createCell(start + 2).setCellValue(b);
    }

    private static void writeParams(Sheet sheet, int nRows, int nCols, int bizCol) {
        put(sheet, 0, "说明", "打开后宏按这些数字整片填写");
        put(sheet, 1, "块起始行", "13");
        put(sheet, 2, "块行数", String.valueOf(nRows));
        put(sheet, 3, "块列数", String.valueOf(nCols));
        put(sheet, 7, "隐藏上方行数", "12");
        put(sheet, 8, "冻结行", "14");
        put(sheet, 9, "类别列", String.valueOf(bizCol + 1));
    }

    private static void put(Sheet sheet, int rowIndex, String label, String value) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) {
            row = sheet.createRow(rowIndex);
        }
        row.createCell(0).setCellValue(label);
        row.createCell(1).setCellValue(value);
    }

    private static String[] headerLabels(ModelProdSalesPersonalDateTemplateSupport.DateCols cols) {
        String[] shown = ModelProdSalesHeaderCatalog.fillTemplateHeaders();
        String[] keys = ModelProdSalesHeaderCatalog.fillStoredHeaders();
        if (shown == null || keys == null || shown.length != cols.fixedCount) {
            return keys == null ? new String[0] : keys;
        }
        return shown;
    }

    private static int bizColumn(String[] headers) {
        if (headers == null) {
            return ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
        }
        for (int i = 0; i < headers.length; i++) {
            if (ModelProdSalesHeaderNames.same("业务分类", headers[i])) {
                return i;
            }
        }
        return ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
    }

    private static int periodStyle(int month) {
        int m = month < 1 ? 1 : month;
        return 2 + Math.floorMod(m - 1, MONTH_FILLS.length);
    }

    private static int groupStyle(int month) {
        int m = month < 1 ? 1 : month;
        return 30 + Math.floorMod(m - 1, MONTH_FILLS.length);
    }

    private static int bizStyle(String biz) {
        if (ModelProdSalesConstants.isSalesForecastBizCategory(biz) || "瓶颈物料".equals(biz)) {
            return STYLE_BIZ_GREEN;
        }
        if (biz != null && biz.contains("周期")) {
            return STYLE_BIZ_CYCLE;
        }
        if (biz != null && biz.contains("良率")) {
            return STYLE_BIZ_BLUE;
        }
        if (ModelProdSalesConstants.isModulePlantRatioBizCategory(biz)) {
            return STYLE_BIZ_PURPLE;
        }
        if (biz != null && biz.contains("投产厂别")) {
            return STYLE_BIZ_YELLOW;
        }
        return STYLE_BIZ_PLAIN;
    }

    private static int dynamicStyle(String biz) {
        if (ModelProdSalesConstants.isModulePlantRatioBizCategory(biz)) {
            return STYLE_MODULE;
        }
        if (ModelProdSalesPercentSupport.isPercentBiz(biz)) {
            return STYLE_PERCENT;
        }
        if (biz != null && biz.contains("周期")) {
            return STYLE_CYCLE;
        }
        return STYLE_CENTER;
    }

    private static int monthAt(ModelProdSalesPersonalDateTemplateSupport.DateCols cols, int col0) {
        java.time.YearMonth ym = monthOf(cols, col0);
        return ym == null ? 0 : ym.getMonthValue();
    }

    private static java.time.YearMonth monthOf(ModelProdSalesPersonalDateTemplateSupport.DateCols cols, int col0) {
        if (cols == null || col0 < cols.historyStart) {
            return null;
        }
        int weeks = ModelProdSalesLayout.WEEKS_PER_MONTH;
        int idx = col0 - cols.historyStart;
        int histCols = cols.historyWeeks.size() * weeks;
        if (idx < histCols) {
            return cols.historyWeeks.get(idx / weeks);
        }
        idx -= histCols;
        int rollCols = cols.weekOnly.size() * weeks;
        if (idx < rollCols) {
            return cols.weekOnly.get(idx / weeks);
        }
        idx -= rollCols;
        if (idx >= 0 && idx < cols.monthOnly.size()) {
            return cols.monthOnly.get(idx);
        }
        return null;
    }

    private static String weekText(ModelProdSalesPersonalDateTemplateSupport.DateCols cols, int col0) {
        java.time.YearMonth ym = monthOf(cols, col0);
        if (ym == null || col0 < cols.historyStart) {
            return "";
        }
        int weeks = ModelProdSalesLayout.WEEKS_PER_MONTH;
        int offset = (col0 - cols.historyStart) % weeks;
        if (col0 >= cols.monthStart) {
            return ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue());
        }
        return ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), offset);
    }

    private static int widthChars(int col0, int bizCol, String[] headers,
                                  ModelProdSalesPersonalDateTemplateSupport.DateCols cols) {
        if (col0 >= cols.fixedCount) {
            return col0 >= cols.monthStart ? 11 : 10;
        }
        if (headers != null && col0 >= 0 && col0 < headers.length
                && ModelProdSalesHeaderNames.same(headers[col0], "倍数")) {
            for (int i = 0; i < headers.length; i++) {
                if (ModelProdSalesHeaderNames.same(headers[i], "PIC版本")
                        && i < ModelProdSalesColumnWidths.FIXED_COL_CHARS.length) {
                    return ModelProdSalesColumnWidths.FIXED_COL_CHARS[i];
                }
            }
            return 7;
        }
        if (col0 >= 0 && col0 < ModelProdSalesColumnWidths.FIXED_COL_CHARS.length) {
            return ModelProdSalesColumnWidths.FIXED_COL_CHARS[col0];
        }
        if (col0 == bizCol && ModelProdSalesColumnWidths.FIXED_COL_CHARS.length > 0) {
            return ModelProdSalesColumnWidths.FIXED_COL_CHARS[
                    ModelProdSalesColumnWidths.FIXED_COL_CHARS.length - 1];
        }
        return 10;
    }
}
