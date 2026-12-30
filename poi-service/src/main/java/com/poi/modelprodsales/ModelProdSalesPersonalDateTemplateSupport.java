package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesColumnWidths;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesPeriodWindow;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 步骤 2：主数据 → 日期模板（现生成）。
 * <p>
 * 用主数据行匹配公共 PCS_DP_DETAIL（项目代码↔项目号）做字段补全，展开业务分类行。
 * 匹配不上的项目号仍写入模板，补全列留空，不弹提醒。
 * <b>日期模板</b>动态列（与产销表不同，无桥接 Total/差异/备注）：
 * <ul>
 *   <li>历史周（过期区，默认折叠）：项目三年里、锚点之前的月</li>
 *   <li>从锚点月排到项目第三年的 12 月。厂别是 2026、2027 时，项目周列是 2026、2027、2028 的全部周</li>
 *   <li>物理顺序：历史周列 → 近窗周列 → 远月列</li>
 * </ul>
 * 产销表仍是：月列 → 空 → Total/差异/备注 → 空 → 周列（见 {@link ModelProdSalesLayout}）。
 */
public final class ModelProdSalesPersonalDateTemplateSupport {

    /** 生成产销填写模板的结果：文件字节。未匹配项目号不再对外提醒。 */
    public static final class DateTemplateBuildResult {
        private final byte[] bytes;
        private final List<String> unmatchedProjectCodes;

        DateTemplateBuildResult(byte[] bytes, List<String> unmatchedProjectCodes) {
            this.bytes = bytes == null ? new byte[0] : bytes;
            this.unmatchedProjectCodes = unmatchedProjectCodes == null
                    ? List.of()
                    : List.copyOf(unmatchedProjectCodes);
        }

        public byte[] getBytes() {
            return bytes;
        }

        public List<String> getUnmatchedProjectCodes() {
            return unmatchedProjectCodes;
        }

        /** 不再提醒 PCS 未匹配。保留方法以免旧调用方空指针。 */
        public String getWarningMessage() {
            return null;
        }
    }

    /** 自当月起向前滚动覆盖的月数（可跨年） */
    static final int ROLLING_MONTHS = 24;
    /** 窗口内前 N 个月只出周列、不出月列（与 {@link ModelProdSalesPeriodWindow#NEAR_WEEK_MONTHS} 一致） */
    static final int NEAR_TERM_WEEK_MONTHS = ModelProdSalesPeriodWindow.NEAR_WEEK_MONTHS;
    /** 历史周至少保留月数（1–3 月时补上年） */
    static final int MIN_HISTORY_MONTHS = 3;
    /**
     * 兼容旧常量名：历史不再固定 12 月，见 {@link #resolveHistoryMonths}。
     * @deprecated 使用 {@link #resolveHistoryMonths(java.time.YearMonth)}
     */
    @Deprecated
    static final int HISTORY_WEEK_MONTHS = 12;

    private ModelProdSalesPersonalDateTemplateSupport() {
    }

    static byte[] buildEmptyMasterTemplate() throws IOException {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_MASTER_DATA);
            Row header = sheet.createRow(0);
            String[] cols = ModelProdSalesHeaderCatalog.masterFixedHeaders();
            CellStyle headerStyle = ModelProdSalesTemplateFormats.emptyTemplateHeader(wb);
            for (int i = 0; i < cols.length; i++) {
                Cell hc = header.createCell(i);
                hc.setCellValue(cols[i]);
                hc.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, masterColWidthChars(cols[i]) * 256);
            }
            // 全部主数据列均为标识文本；预置文本区，避免「项目代码」等被 Excel 当成日期
            ModelProdSalesTemplateFormats.applyTextEntryArea(
                    sheet, cols.length, ModelProdSalesTemplateFormats.EMPTY_TEMPLATE_DATA_ROWS);
            ModelProdSalesWorkbookFinish.write(wb, bos);
            return bos.toByteArray();
        }
    }

    /** 页面表格保存的项目信息，写成主数据工作簿，供原来的生成逻辑读取。 */
    static byte[] writeMasterGrid(List<Map<String, String>> rows) throws IOException {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_MASTER_DATA);
            String[] cols = ModelProdSalesHeaderCatalog.masterFixedHeaders();
            CellStyle headerStyle = ModelProdSalesTemplateFormats.emptyTemplateHeader(wb);
            Row header = sheet.createRow(0);
            for (int i = 0; i < cols.length; i++) {
                Cell hc = header.createCell(i);
                hc.setCellValue(cols[i]);
                hc.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, masterColWidthChars(cols[i]) * 256);
            }
            int r = 1;
            if (rows != null) {
                for (Map<String, String> rec : rows) {
                    Row row = sheet.createRow(r++);
                    for (int c = 0; c < cols.length; c++) {
                        Cell cell = row.createCell(c);
                        String value = rec == null ? "" : ModelProdSalesConstants.fixedFieldValue(rec, cols[c]);
                        cell.setCellValue(value == null ? "" : value);
                    }
                }
            }
            ModelProdSalesWorkbookFinish.write(wb, bos);
            return bos.toByteArray();
        }
    }

    /**
     * 在线填写用的项目信息表：表头第 1 行，仅配置里的项目信息列。
     * 列宽默认偏窄，只有「大机种」「机种-DP/MRP」加宽；表头与预留行统一细黑框。
     * 「Total良率」整列隐藏，格子和已有值仍在，保存时照原列读回。
     */
    static byte[] buildSuiteInfoWorkbook(List<Map<String, String>> rows) throws IOException {
        String[] cols = ModelProdSalesHeaderCatalog.masterFixedHeaders();
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_MASTER_DATA);
            XSSFCellStyle headerStyle = suiteInfoHeaderStyle(wb);
            XSSFCellStyle dataStyle = suiteInfoDataStyle(wb);
            Row header = sheet.createRow(0);
            header.setHeightInPoints(22);
            for (int i = 0; i < cols.length; i++) {
                Cell hc = header.createCell(i);
                hc.setCellValue(cols[i] == null ? "" : cols[i]);
                hc.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, suiteInfoColWidthChars(cols[i]) * 256);
                sheet.setDefaultColumnStyle(i, dataStyle);
            }
            int next = 1;
            if (rows != null) {
                for (Map<String, String> rec : rows) {
                    if (rec == null || rec.isEmpty()) {
                        continue;
                    }
                    Row row = sheet.createRow(next++);
                    row.setHeightInPoints(18);
                    for (int c = 0; c < cols.length; c++) {
                        Cell cell = row.createCell(c);
                        String value = ModelProdSalesConstants.fixedFieldValue(rec, cols[c]);
                        cell.setCellValue(value == null ? "" : value);
                        cell.setCellStyle(dataStyle);
                    }
                }
            }
            int blankEnd = Math.max(next + 14, 16);
            for (int r = next; r <= blankEnd; r++) {
                Row row = sheet.createRow(r);
                row.setHeightInPoints(18);
                for (int c = 0; c < cols.length; c++) {
                    Cell cell = row.createCell(c);
                    cell.setBlank();
                    cell.setCellStyle(dataStyle);
                }
            }
            hideSuiteTotalYieldColumn(sheet, cols);
            ModelProdSalesWorkbookFinish.writePlain(wb, bos);
            return bos.toByteArray();
        }
    }

    /** 在线表不展示 Total良率。列和格子留下，避免保存时把已有良率读丢。 */
    private static void hideSuiteTotalYieldColumn(Sheet sheet, String[] cols) {
        if (sheet == null || cols == null) {
            return;
        }
        for (int i = 0; i < cols.length; i++) {
            if (ModelProdSalesHeaderNames.same("Total良率", cols[i])) {
                sheet.setColumnHidden(i, true);
            }
        }
    }

    /** 在线项目信息：只有大机种、机种列加宽，其余列统一偏窄。 */
    private static int suiteInfoColWidthChars(String header) {
        if (ModelProdSalesHeaderNames.same("大机种", header)
                || ModelProdSalesHeaderNames.same("机种-DP/MRP", header)) {
            return 28;
        }
        return 11;
    }

    private static XSSFCellStyle suiteInfoHeaderStyle(Workbook wb) {
        XSSFCellStyle st = (XSSFCellStyle) wb.createCellStyle();
        st.setAlignment(HorizontalAlignment.CENTER);
        st.setVerticalAlignment(VerticalAlignment.CENTER);
        st.setWrapText(true);
        Font headerFont = wb.createFont();
        headerFont.setBold(true);
        st.setFont(headerFont);
        ModelProdSalesBorderSupport.applyAllBlack(st);
        return st;
    }

    private static XSSFCellStyle suiteInfoDataStyle(Workbook wb) {
        XSSFCellStyle st = (XSSFCellStyle) wb.createCellStyle();
        st.setDataFormat(wb.createDataFormat().getFormat("@"));
        st.setAlignment(HorizontalAlignment.CENTER);
        st.setVerticalAlignment(VerticalAlignment.CENTER);
        ModelProdSalesBorderSupport.applyAllBlack(st);
        return st;
    }

    /** 项目信息模板列宽：整体加宽，机种/项目号等更宽 */
    private static int masterColWidthChars(String header) {
        if (ModelProdSalesHeaderNames.same("机种-DP/MRP", header)
                || ModelProdSalesHeaderNames.same("WIP(换算成模块产出)", header)
                || ModelProdSalesHeaderNames.same("大机种", header)) {
            return 40;
        }
        if (ModelProdSalesHeaderNames.same("项目号", header)
                || ModelProdSalesHeaderNames.same("上月未开工单", header)
                || ModelProdSalesHeaderNames.same("RD/智禾 PC", header)) {
            return 22;
        }
        if (ModelProdSalesHeaderNames.same("配置", header) || ModelProdSalesHeaderNames.same("客户", header)
                || ModelProdSalesHeaderNames.same("量产PC", header)
                || ModelProdSalesHeaderNames.same("平台", header) || ModelProdSalesHeaderNames.same("SM/MM", header)) {
            return 20;
        }
        if (ModelProdSalesHeaderNames.same("总生产周期", header) || ModelProdSalesHeaderNames.same("PIC版本", header)
                || ModelProdSalesHeaderNames.same("Module 库存", header)
                || ModelProdSalesHeaderNames.same("未清销售PO", header) || "未清销售PC".equals(header)) {
            return 18;
        }
        return 16;
    }

    /**
     * 填写副本「生成模板」用的纯文字行。只含固定列，动态周列留空。不写样式。
     */
    static List<String[]> plainFillRows(List<Map<String, String>> masters, byte[] pcsBytes)
            throws IOException {
        Map<String, Map<String, String>> pcsByProjectNo = indexPcsByProjectNo(pcsBytes);
        String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
        String[] bizCats = ModelProdSalesConstants.activeDateTemplateBizCategories();
        int bizCol = -1;
        for (int i = 0; i < fixed.length; i++) {
            if (ModelProdSalesHeaderNames.same("业务分类", fixed[i])) {
                bizCol = i;
                break;
            }
        }
        List<String[]> rows = new ArrayList<>();
        if (masters == null) {
            return rows;
        }
        for (Map<String, String> master : masters) {
            if (master == null) {
                continue;
            }
            Map<String, String> enriched = enrichFromPcs(master, pcsByProjectNo);
            for (String biz : bizCats) {
                String[] line = new String[fixed.length];
                for (int c = 0; c < fixed.length; c++) {
                    if (c == bizCol) {
                        line[c] = biz == null ? "" : biz;
                    } else {
                        String v = ModelProdSalesConstants.fixedFieldValue(enriched, fixed[c]);
                        line[c] = v == null ? "" : v;
                    }
                }
                rows.add(line);
            }
        }
        return rows;
    }

    static DateTemplateBuildResult buildDateTemplate(byte[] masterBytes, byte[] pcsBytes, String yearsCsv)
            throws IOException {
        return buildDateTemplate(masterBytes, pcsBytes, yearsCsv, java.time.YearMonth.now());
    }

    /**
     * @param masterBytes 用户上传的主数据模板 xlsx
     * @param pcsBytes    公共区 PCS_DP_DETAIL xlsx（必填）
     * @param yearsCsv    保留兼容，忽略
     * @param periodYm    月版本锚点；空则当月
     */
    static DateTemplateBuildResult buildDateTemplate(byte[] masterBytes, byte[] pcsBytes, String yearsCsv,
                                                     java.time.YearMonth periodYm) throws IOException {
        List<Map<String, String>> masters = readMasterRows(masterBytes);
        return buildDateTemplateFromMasterRows(masters, pcsBytes, yearsCsv, periodYm);
    }

    /**
     * 多份主数据行汇总生成产销数据模板（同表头纵向叠加）。
     * 项目号匹配不上 PCS 时仍写入模板，补全列留空，不提醒。
     */
    static DateTemplateBuildResult buildDateTemplateFromMasterRows(List<Map<String, String>> masters,
                                                                   byte[] pcsBytes,
                                                                   String yearsCsv,
                                                                   java.time.YearMonth periodYm)
            throws IOException {
        if (masters == null || masters.isEmpty()) {
            throw new IllegalArgumentException("主数据为空，请先上传有效主数据");
        }
        Map<String, Map<String, String>> pcsByProjectNo = indexPcsByProjectNo(pcsBytes);
        DateCols cols = DateCols.of(periodYm != null ? periodYm : java.time.YearMonth.now());
        // 匹配不到 PCS：仍写入套行，补全列留空，不收集、不提醒

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            // 下载给用户填的模板页签用「项目」；上传入库后仍会收成中间态「产销数据」。
            Sheet sheet = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            Styles styles = Styles.create(wb);

            writeHeaderRows(sheet, styles, cols);

            int rowIdx = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW;
            String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
            String[] bizCats = ModelProdSalesConstants.activeDateTemplateBizCategories();
            int bizCol = -1;
            for (int i = 0; i < fixed.length; i++) {
                if (com.poi.modelprodsales.ModelProdSalesHeaderNames.same("业务分类", fixed[i])) {
                    bizCol = i;
                    break;
                }
            }

            for (Map<String, String> master : masters) {
                Map<String, String> enriched = enrichFromPcs(master, pcsByProjectNo);
                int blockStart = rowIdx;
                for (String biz : bizCats) {
                    Row row = sheet.createRow(rowIdx);
                    for (int c = 0; c < fixed.length; c++) {
                        String key = fixed[c];
                        Cell cell = row.createCell(c);
                        if (com.poi.modelprodsales.ModelProdSalesHeaderNames.same("业务分类", key)) {
                            writeBizCategoryCell(cell, biz, styles);
                        } else {
                            cell.setCellValue(ModelProdSalesConstants.fixedFieldValue(enriched, key));
                            cell.setCellStyle(styles.textCenter);
                        }
                    }
                    for (int c = cols.fixedCount; c < cols.totalCols; c++) {
                        Cell dyn = row.createCell(c);
                        if (ModelProdSalesConstants.isModulePlantRatioBizCategory(biz)) {
                            dyn.setCellStyle(styles.modulePlantCenter);
                        } else if (ModelProdSalesPercentSupport.isPercentBiz(biz)) {
                            dyn.setCellStyle(styles.percentCenter);
                        } else if (biz != null && biz.contains("周期")) {
                            dyn.setCellStyle(styles.cycleCenter);
                        } else {
                            dyn.setCellStyle(styles.center);
                        }
                    }
                    rowIdx++;
                }
                int blockEnd = rowIdx - 1;
                paintDynPeriodBorders(sheet, styles, blockStart, blockEnd, cols, bizCol);
            }

            if (rowIdx <= ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW) {
                throw new IllegalArgumentException("主数据无有效行，未写入填报行。请核对项目信息后重试。");
            }

            applyColumnWidths(sheet, cols, bizCol);
            ModelProdSalesTemplateFormats.applyTextColumnDefaults(sheet, 0, cols.fixedCount);
            com.poi.modelprodsales.integrate.ModelProdSalesQuantityNumericSupport.applySheet(sheet);
            com.poi.modelprodsales.integrate.ModelProdSalesProjectSheetViewSupport.applyHideAndFreeze(sheet);
            com.poi.modelprodsales.integrate.ModelProdSalesProjectInfoLinkSupport.applyFillTemplate(sheet, cols.anchor);

            ModelProdSalesWorkbookFinish.writePlain(wb, bos);
            return new DateTemplateBuildResult(bos.toByteArray(), List.of());
        }
    }

    /** 主数据产品唯一键（= 全部主数据列；同键不合并） */
    static String masterProductKey(Map<String, String> master) {
        if (master == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String h : ModelProdSalesConstants.PRODUCT_UNIQUE_KEY_HEADERS) {
            if (sb.length() > 0) {
                sb.append('\u0001');
            }
            String v = master.get(h);
            sb.append(v == null ? "" : v.trim().toUpperCase(Locale.ROOT));
        }
        return sb.toString();
    }

    /**
     * 表头与空的产销填写模板一致，行内容是当前项目信息，周列留空。
     */
    public static byte[] buildProjectInfoDownload(java.time.YearMonth periodYm,
                                                   List<Map<String, String>> projects) throws IOException {
        String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
        List<String[]> rows = new ArrayList<String[]>();
        if (projects != null) {
            for (Map<String, String> project : projects) {
                if (project == null || project.isEmpty()) {
                    continue;
                }
                boolean any = false;
                String[] line = new String[fixed.length];
                for (int c = 0; c < fixed.length; c++) {
                    String value = ModelProdSalesConstants.fixedFieldValue(project, fixed[c]);
                    line[c] = value == null ? "" : value;
                    if (!line[c].trim().isEmpty() && !"Total良率".equals(fixed[c])) {
                        any = true;
                    }
                }
                if (any) {
                    rows.add(line);
                }
            }
        }
        return buildStyledFromDataRows(periodYm, rows);
    }

    /** 仅表头的填写模板（无主数据行）；下载页签为「项目」。 */
    static byte[] buildHeaderOnlyDateTemplate(java.time.YearMonth periodYm) throws IOException {
        return buildStyledFromDataRows(periodYm, java.util.Collections.emptyList(),
                ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
    }

    /**
     * 将「项目」Sheet 对齐产销数据填写模板：缺历史周则按标签重映射补齐表头/数据，
     * 并按填写模板同一套 CTCol 大纲折叠历史周。
     *
     * @return true 若补齐了缺失的历史周表头
     */
    public static boolean ensureProjectSheetMatchesFill(Sheet sheet, java.time.YearMonth periodYm) {
        if (sheet == null) {
            return false;
        }
        java.time.YearMonth ym = periodYm != null ? periodYm : ModelProdSalesLayout.periodAnchor();
        if (ym == null) {
            ym = java.time.YearMonth.now();
        }
        DateCols cols = DateCols.of(ym);
        boolean realigned = false;
        if (!hasFillHistoryHeaders(sheet, cols)) {
            realignSheetToFillCols(sheet, cols);
            realigned = true;
        }
        reapplyFillColumnOutline(sheet, cols);
        com.poi.modelprodsales.integrate.ModelProdSalesProjectSheetViewSupport.applyHideAndFreeze(sheet);
        return realigned;
    }

    /** 仅按产销数据模板重刷历史周大纲（不改表头/数据）。 */
    public static void reapplyFillColumnOutline(Sheet sheet, java.time.YearMonth periodYm) {
        if (sheet == null) {
            return;
        }
        java.time.YearMonth ym = periodYm != null ? periodYm : ModelProdSalesLayout.periodAnchor();
        if (ym == null) {
            ym = java.time.YearMonth.now();
        }
        reapplyFillColumnOutline(sheet, DateCols.of(ym));
    }

    static void reapplyFillColumnOutline(Sheet sheet, DateCols cols) {
        if (sheet == null || cols == null) {
            return;
        }
        int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
        applyColumnWidths(sheet, cols, bizCol);
    }

    private static boolean hasFillHistoryHeaders(Sheet sheet, DateCols cols) {
        if (cols.historyCount <= 0) {
            return true;
        }
        int hr = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        Row header = sheet.getRow(hr);
        if (header == null) {
            return false;
        }
        String firstHistory = ModelProdSalesLayout.weekHeaderText(
                cols.historyWeeks.get(0).getYear(),
                cols.historyWeeks.get(0).getMonthValue(),
                0);
        for (int c = cols.fixedCount; c < cols.fixedCount + cols.historyCount + 4; c++) {
            Cell cell = header.getCell(c);
            if (cell == null) {
                continue;
            }
            String v = com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(sheet, hr, c);
            if (firstHistory.equals(v != null ? v.trim() : "")) {
                return true;
            }
        }
        return false;
    }

    private static void realignSheetToFillCols(Sheet sheet, DateCols cols) {
        int hr = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int groupIdx = hr - 1;
        List<String> srcHeaders = readHeaderLabels(sheet, hr);
        List<String[]> dataRows = new ArrayList<>();
        int last = sheet.getLastRowNum();
        for (int r = hr + 1; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String[] vals = readRowValues(sheet, r, Math.max(srcHeaders.size(), row.getLastCellNum()));
            if (isEmptyRow(vals)) {
                continue;
            }
            Map<String, String> byHeader = ModelProdSalesPersonalCollectSupport.valuesByHeader(srcHeaders, vals);
            dataRows.add(ModelProdSalesPersonalCollectSupport.mapRowToStandardPeriodCols(vals, byHeader, cols));
        }

        while (sheet.getNumMergedRegions() > 0) {
            sheet.removeMergedRegion(0);
        }
        for (int r = sheet.getLastRowNum(); r >= groupIdx; r--) {
            Row row = sheet.getRow(r);
            if (row != null) {
                sheet.removeRow(row);
            }
        }

        Styles styles = Styles.create(sheet.getWorkbook());
        writeHeaderRows(sheet, styles, cols);
        int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
        int bizPerSet = ModelProdSalesConstants.activeDateTemplateBizCategories().length;
        int rowIdx = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW;
        int i = 0;
        while (i < dataRows.size()) {
            String[] first = dataRows.get(i);
            String biz0 = cellAt(first, bizCol);
            int blockStart = rowIdx;
            int take = 1;
            if (ModelProdSalesConstants.isSalesForecastBizCategory(biz0)) {
                take = Math.min(bizPerSet, dataRows.size() - i);
                for (int k = 1; k < take; k++) {
                    String[] next = dataRows.get(i + k);
                    if (next == null || isEmptyRow(next)) {
                        take = k;
                        break;
                    }
                    if (ModelProdSalesConstants.isSalesForecastBizCategory(cellAt(next, bizCol))) {
                        take = k;
                        break;
                    }
                }
            }
            for (int k = 0; k < take; k++) {
                Row row = sheet.createRow(rowIdx++);
                writeStyledDataRow(row, dataRows.get(i + k), cols, styles, bizCol);
            }
            int blockEnd = rowIdx - 1;
            paintDynPeriodBorders(sheet, styles, blockStart, blockEnd, cols, bizCol);
            i += take;
        }
        applyColumnWidths(sheet, cols, bizCol);
        ModelProdSalesTemplateFormats.applyTextColumnDefaults(sheet, 0, cols.fixedCount);
        com.poi.modelprodsales.integrate.ModelProdSalesQuantityNumericSupport.applySheet(sheet);
    }

    private static List<String> readHeaderLabels(Sheet sheet, int headerRow0) {
        List<String> out = new ArrayList<>();
        Row header = sheet.getRow(headerRow0);
        if (header == null) {
            return out;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String v = com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(sheet, headerRow0, c);
            out.add(v == null ? "" : v.trim());
        }
        return out;
    }

    private static String[] readRowValues(Sheet sheet, int row0, int colCount) {
        int n = Math.max(colCount, 0);
        String[] vals = new String[n];
        for (int c = 0; c < n; c++) {
            String v = com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(sheet, row0, c);
            vals[c] = v == null ? "" : v;
        }
        return vals;
    }

    /**
     * 按与「生成产销数据模板」相同的样式写表头 + 数据行（月集成默认页签「产销数据」）。
     * 数据行按业务分类「销售预测」识别套起点。项目信息列不真实合并，公式由后续格式刷写上。
     */
    static byte[] buildStyledFromDataRows(java.time.YearMonth periodYm, List<String[]> dataRows)
            throws IOException {
        return buildStyledFromDataRows(periodYm, dataRows, ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
    }

    /**
     * @param sheetName 下载模板用「项目」；月集成/滚动中间态仍用「产销数据」
     */
    static byte[] buildStyledFromDataRows(java.time.YearMonth periodYm, List<String[]> dataRows,
                                          String sheetName)
            throws IOException {
        DateCols cols = DateCols.of(periodYm != null ? periodYm : java.time.YearMonth.now());
        String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
        int bizCol = -1;
        for (int i = 0; i < fixed.length; i++) {
            if (com.poi.modelprodsales.ModelProdSalesHeaderNames.same("业务分类", fixed[i])) {
                bizCol = i;
                break;
            }
        }
        String firstBiz = ModelProdSalesConstants.activeDateTemplateBizCategories()[0];
        int bizPerSet = ModelProdSalesConstants.activeDateTemplateBizCategories().length;
        String name = (sheetName == null || sheetName.isBlank())
                ? ModelProdSalesConstants.SHEET_PROD_SALES_DATA
                : sheetName.trim();

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(name);
            Styles styles = Styles.create(wb);
            writeHeaderRows(sheet, styles, cols);

            int rowIdx = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW;
            if (dataRows != null) {
                int i = 0;
                while (i < dataRows.size()) {
                    String[] first = dataRows.get(i);
                    String biz0 = cellAt(first, bizCol);
                    int blockStart = rowIdx;
                    int take = 1;
                    if (ModelProdSalesConstants.isSalesForecastBizCategory(biz0)) {
                        take = Math.min(bizPerSet, dataRows.size() - i);
                        // 若后续不足一整套，仍尽量按连续行合并
                        for (int k = 1; k < take; k++) {
                            String[] next = dataRows.get(i + k);
                            if (next == null || isEmptyRow(next)) {
                                take = k;
                                break;
                            }
                            if (k > 0 && ModelProdSalesConstants.isSalesForecastBizCategory(cellAt(next, bizCol))) {
                                take = k;
                                break;
                            }
                        }
                    }
                    for (int k = 0; k < take; k++) {
                        String[] vals = dataRows.get(i + k);
                        Row row = sheet.createRow(rowIdx++);
                        writeStyledDataRow(row, vals, cols, styles, bizCol);
                    }
                    int blockEnd = rowIdx - 1;
                    paintDynPeriodBorders(sheet, styles, blockStart, blockEnd, cols, bizCol);
                    i += take;
                }
            }

            applyColumnWidths(sheet, cols, bizCol);
            ModelProdSalesTemplateFormats.applyTextColumnDefaults(sheet, 0, cols.fixedCount);
            com.poi.modelprodsales.integrate.ModelProdSalesQuantityNumericSupport.applySheet(sheet);
            com.poi.modelprodsales.integrate.ModelProdSalesProjectSheetViewSupport.applyHideAndFreeze(sheet);
            com.poi.modelprodsales.integrate.ModelProdSalesProjectInfoLinkSupport.applyFillTemplate(sheet, cols.anchor);
            ModelProdSalesWorkbookFinish.writePlain(wb, bos);
            return bos.toByteArray();
        }
    }

    private static void writeStyledDataRow(Row row, String[] vals, DateCols cols, Styles styles, int bizCol) {
        row.setHeightInPoints(14f);
        String biz = cellAt(vals, bizCol);
        boolean percentRow = ModelProdSalesPercentSupport.isPercentBiz(biz);
        int n = Math.max(cols.totalCols, vals == null ? 0 : vals.length);
        for (int c = 0; c < n && c < cols.totalCols; c++) {
            Cell cell = row.createCell(c);
            String v = cellAt(vals, c);
            if (c == bizCol) {
                writeBizCategoryCell(cell, v, styles);
                continue;
            }
            if (percentRow && c >= cols.fixedCount) {
                if (!v.isEmpty() && !"-".equals(v.trim())) {
                    Double fraction = ModelProdSalesPercentSupport.parseToFraction(v);
                    if (fraction != null) {
                        cell.setCellValue(fraction);
                    } else {
                        cell.setCellValue(v);
                    }
                }
                cell.setCellStyle(styles.percentCenter);
                ModelProdSalesPercentSupport.applyYieldIntegerDisplay(cell);
                continue;
            }
            if (!v.isEmpty() && !"-".equals(v.trim())) {
                if (c >= cols.fixedCount) {
                    Double num = parsePlainNumber(v);
                    if (num != null) {
                        cell.setCellValue(num);
                    } else {
                        cell.setCellValue(v);
                    }
                } else {
                    cell.setCellValue(v);
                }
            }
            if (c >= cols.fixedCount && ModelProdSalesConstants.isModulePlantRatioBizCategory(biz)) {
                cell.setCellStyle(styles.modulePlantCenter);
            } else if (c >= cols.fixedCount && biz != null && biz.contains("周期")) {
                cell.setCellStyle(styles.cycleCenter);
            } else if (c < cols.fixedCount) {
                cell.setCellStyle(styles.textCenter);
            } else {
                cell.setCellStyle(styles.center);
            }
        }
    }

    /**
     * 动态列（周/月）按套内位置刷边框：中间灰，外缘仅外侧黑。
     * 固定列保持细黑，不改。良率/投产厂别行整列保持百分比格式（含空格）。
     */
    private static void paintDynPeriodBorders(Sheet sheet, Styles styles,
                                              int blockStart, int blockEnd, DateCols cols, int bizCol) {
        if (sheet == null || styles == null || cols == null || blockEnd < blockStart) {
            return;
        }
        int colStart = cols.fixedCount;
        int colEnd = cols.totalCols - 1;
        if (colEnd < colStart) {
            return;
        }
        for (int r = blockStart; r <= blockEnd; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            boolean percentRow = false;
            boolean cycleRow = false;
            boolean modulePlantRow = false;
            if (bizCol >= 0) {
                String biz = cellText(row.getCell(bizCol));
                percentRow = ModelProdSalesPercentSupport.isPercentBiz(biz);
                cycleRow = biz != null && biz.contains("周期");
                modulePlantRow = ModelProdSalesConstants.isModulePlantRatioBizCategory(biz);
            }
            for (int c = colStart; c <= colEnd; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                int edges = ModelProdSalesBorderSupport.outerEdges(
                        r, c, blockStart, blockEnd, colStart, colEnd);
                boolean percent = percentRow || ModelProdSalesPercentSupport.isPercentFormat(cell);
                // 周期：蓝底；Module 投产厂别：浅紫底（同周期行机制，仅颜色不同）
                cell.setCellStyle(styles.periodCell(percent, edges, cycleRow, modulePlantRow));
                if (percent) {
                    // 良率、投产厂别按格 0%/0.0%/0.00%，不改底层小数
                    ModelProdSalesPercentSupport.applyYieldIntegerDisplay(cell);
                }
            }
        }
    }

    private static String cellAt(String[] vals, int c) {
        if (vals == null || c < 0 || c >= vals.length || vals[c] == null) {
            return "";
        }
        return vals[c].trim();
    }

    /** 数量动态列：文本数字收成 Double；失败返回 null。 */
    private static Double parsePlainNumber(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().replace(",", "");
        if (t.isEmpty() || "-".equals(t) || t.endsWith("%")) {
            return null;
        }
        try {
            return Double.parseDouble(t);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static boolean isEmptyRow(String[] vals) {
        if (vals == null) {
            return true;
        }
        for (String v : vals) {
            if (v != null && !v.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * 日期模板动态列（无桥接）：
     * 历史周 → 锚点起全部滚动月都展开为周列（不再有月列）。
     */
    static final class DateCols {
        final java.time.YearMonth anchor;
        final List<java.time.YearMonth> rollingMonths;
        final List<java.time.YearMonth> weekOnly;
        final List<java.time.YearMonth> monthOnly;
        /** 锚点往前一年（不含当月），时间升序 */
        final List<java.time.YearMonth> historyWeeks;
        final int fixedCount;
        final int historyStart;
        final int historyCount;
        final int weekStart;
        final int weekCount;
        final int monthStart;
        final int monthCount;
        final int totalCols;

        private DateCols(java.time.YearMonth anchor) {
            this.anchor = anchor == null ? java.time.YearMonth.now() : anchor;
            this.rollingMonths = resolveRollingMonths(this.anchor);
            // 项目/填写表动态列全部是周，不再单列远窗月
            this.weekOnly = new ArrayList<>(rollingMonths);
            this.monthOnly = new ArrayList<>();
            this.historyWeeks = resolveHistoryMonths(this.anchor);
            this.fixedCount = ModelProdSalesHeaderCatalog.fillFixedHeaders().length;
            this.historyStart = fixedCount;
            this.historyCount = historyWeeks.size() * ModelProdSalesLayout.WEEKS_PER_MONTH;
            this.weekStart = historyStart + historyCount;
            this.weekCount = weekOnly.size() * ModelProdSalesLayout.WEEKS_PER_MONTH;
            this.monthStart = weekStart + weekCount;
            this.monthCount = monthOnly.size();
            this.totalCols = monthStart + monthCount;
        }

        static DateCols of(java.time.YearMonth anchor) {
            return new DateCols(anchor);
        }

        int weekCol(int weekMonthIndex, int weekIndex) {
            return weekStart
                    + weekMonthIndex * ModelProdSalesLayout.WEEKS_PER_MONTH
                    + weekIndex;
        }

        int historyWeekCol(int historyMonthIndex, int weekIndex) {
            return historyStart
                    + historyMonthIndex * ModelProdSalesLayout.WEEKS_PER_MONTH
                    + weekIndex;
        }

        /** 第 10 行完整期望表头（固定 + 历史周 + 近窗周 + 月） */
        List<String> expectedHeaderLabels() {
            List<String> out = new ArrayList<>();
            out.addAll(java.util.Arrays.asList(ModelProdSalesHeaderCatalog.fillFixedHeaders()));
            for (java.time.YearMonth ym : historyWeeks) {
                for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                    out.add(ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w));
                }
            }
            out.addAll(expectedActivePeriodLabels());
            return out;
        }

        /**
         * 上传/月集成表头校验用：固定列 + 近窗周 + 远月（不含过期历史周）。
         * 历史周随版本滚动变化，旧文件与新口径历史区不一致时不拦集成。
         */
        List<String> expectedActiveHeaderLabels() {
            List<String> out = new ArrayList<>();
            out.addAll(java.util.Arrays.asList(ModelProdSalesHeaderCatalog.fillFixedHeaders()));
            out.addAll(expectedActivePeriodLabels());
            return out;
        }

        private List<String> expectedActivePeriodLabels() {
            List<String> out = new ArrayList<>();
            for (java.time.YearMonth ym : weekOnly) {
                for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                    out.add(ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w));
                }
            }
            for (java.time.YearMonth ym : monthOnly) {
                out.add(ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue()));
            }
            return out;
        }
    }

    /**
     * 锚点月到项目第三年的 12 月，含两端。2026 年 12 月、2027 年 1 月都排到 2028 年 12 月。
     * 锚点之前的月见 {@link #resolveHistoryMonths}。
     */
    static List<java.time.YearMonth> resolveRollingMonths(java.time.YearMonth anchor) {
        java.time.YearMonth start = anchor == null ? java.time.YearMonth.now() : anchor;
        java.util.List<Integer> years = ModelProdSalesProdSalesDataSupport.projectYearsForPeriod(start);
        int endYear = years.get(years.size() - 1);
        java.time.YearMonth windowEnd = java.time.YearMonth.of(endYear, 12);
        java.time.YearMonth windowStart = java.time.YearMonth.of(years.get(0), 1);
        if (start.isBefore(windowStart)) {
            start = windowStart;
        }
        if (start.isAfter(windowEnd)) {
            start = windowEnd;
        }
        List<java.time.YearMonth> out = new ArrayList<>();
        for (java.time.YearMonth ym = start; !ym.isAfter(windowEnd); ym = ym.plusMonths(1)) {
            if (years.contains(Integer.valueOf(ym.getYear()))) {
                out.add(ym);
            }
        }
        return out;
    }

    /**
     * 历史周（不含锚点当月）：项目三年的 1 月起到锚点前一月。不再往这三年外面补。
     */
    public static List<java.time.YearMonth> resolveHistoryMonths(java.time.YearMonth anchor) {
        java.time.YearMonth start = anchor == null ? java.time.YearMonth.now() : anchor;
        java.util.List<Integer> years = ModelProdSalesProdSalesDataSupport.projectYearsForPeriod(start);
        java.time.YearMonth windowStart = java.time.YearMonth.of(years.get(0), 1);
        List<java.time.YearMonth> out = new ArrayList<>();
        for (java.time.YearMonth ym = windowStart; ym.isBefore(start); ym = ym.plusMonths(1)) {
            out.add(ym);
        }
        return out;
    }

    private static void writeHeaderRows(Sheet sheet, Styles styles, DateCols cols) {
        int headerIdx = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int groupIdx = headerIdx - 1;
        String[] fixed = ModelProdSalesHeaderCatalog.fillTemplateHeaders();

        sheet.setDefaultRowHeightInPoints(15f);
        Row groupRow = sheet.createRow(groupIdx);
        Row header = sheet.createRow(headerIdx);
        groupRow.setHeightInPoints(14f);
        header.setHeightInPoints(18f);

        for (int i = 0; i < fixed.length; i++) {
            groupRow.createCell(i).setCellStyle(styles.header);
            Cell cell = header.createCell(i);
            cell.setCellValue(fixed[i]);
            cell.setCellStyle(styles.header);
        }

        // 历史一年：周列在前（按表月版本折叠）
        writeWeekBlockHeaders(groupRow, header, styles, cols.historyWeeks, cols.historyStart);

        // 近 3 月：周列可见
        for (int miWeek = 0; miWeek < cols.weekOnly.size(); miWeek++) {
            java.time.YearMonth ym = cols.weekOnly.get(miWeek);
            String period = ModelProdSalesLayout.periodLabel(ym.getYear(), ym.getMonthValue());
            CellStyle periodHeader = styles.periodHeader(ym.getMonthValue());
            CellStyle periodGroup = styles.periodGroupLabel(ym.getMonthValue());
            for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                int c = cols.weekCol(miWeek, w);
                Cell labelCell = groupRow.createCell(c);
                labelCell.setCellValue(period);
                labelCell.setCellStyle(periodGroup);

                Cell weekCell = header.createCell(c);
                weekCell.setCellValue(ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w));
                weekCell.setCellStyle(periodHeader);
            }
        }

        // 其后月列（底色按月份间隔，与周列同一套色板）
        for (int m = 0; m < cols.monthOnly.size(); m++) {
            java.time.YearMonth ym = cols.monthOnly.get(m);
            int c = cols.monthStart + m;
            CellStyle periodHeader = styles.periodHeader(ym.getMonthValue());
            Cell monthCell = header.createCell(c);
            monthCell.setCellValue(ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue()));
            monthCell.setCellStyle(periodHeader);
            groupRow.createCell(c).setCellStyle(styles.yearBand);
        }
        // 第 13 行：同一年连续月份合并写年份
        int mi = 0;
        while (mi < cols.monthOnly.size()) {
            int year = cols.monthOnly.get(mi).getYear();
            int j = mi + 1;
            while (j < cols.monthOnly.size() && cols.monthOnly.get(j).getYear() == year) {
                j++;
            }
            int c1 = cols.monthStart + mi;
            int c2 = cols.monthStart + j - 1;
            Cell yearCell = groupRow.getCell(c1);
            if (yearCell == null) {
                yearCell = groupRow.createCell(c1);
            }
            yearCell.setCellValue(String.valueOf(year));
            yearCell.setCellStyle(styles.yearBand);
            if (c2 > c1) {
                sheet.addMergedRegion(new CellRangeAddress(groupIdx, groupIdx, c1, c2));
            }
            mi = j;
        }
    }

    private static void writeWeekBlockHeaders(Row groupRow, Row header, Styles styles,
                                              List<java.time.YearMonth> months, int startCol) {
        for (int mi = 0; mi < months.size(); mi++) {
            java.time.YearMonth ym = months.get(mi);
            String period = ModelProdSalesLayout.periodLabel(ym.getYear(), ym.getMonthValue());
            CellStyle periodHeader = styles.periodHeader(ym.getMonthValue());
            CellStyle periodGroup = styles.periodGroupLabel(ym.getMonthValue());
            for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                int c = startCol + mi * ModelProdSalesLayout.WEEKS_PER_MONTH + w;
                Cell labelCell = groupRow.createCell(c);
                labelCell.setCellValue(period);
                labelCell.setCellStyle(periodGroup);

                Cell weekCell = header.createCell(c);
                weekCell.setCellValue(ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w));
                weekCell.setCellStyle(periodHeader);
            }
        }
    }

    private static void applyColumnWidths(Sheet sheet, DateCols cols, int bizCol) {
        int[] widths = new int[cols.totalCols];
        for (int c = 0; c < cols.fixedCount; c++) {
            widths[c] = fixedColWidthChars(c, c == bizCol) * 256;
        }
        for (int c = cols.historyStart; c < cols.weekStart; c++) {
            widths[c] = 10 * 256;
        }
        for (int c = cols.weekStart; c < cols.monthStart; c++) {
            widths[c] = 10 * 256;
        }
        for (int c = cols.monthStart; c < cols.totalCols; c++) {
            widths[c] = 11 * 256;
        }
        // 大纲折叠会 wipe CTCols；必须用预先算好的 widths[]，不能 wipe 后再 getColumnWidth（会丢成默认 8）
        applyHistoryWeekOutlineCollapsed(sheet, cols, widths);
    }

    /** 产销数据模板列组合：A–H / L–U / V–当前月（Excel 字母，0-based）。 */
    private static final int FILL_GROUP1_START = 0;
    private static final int FILL_GROUP1_END = 6;
    private static final int FILL_GROUP2_START = 11;
    private static final int FILL_GROUP2_END = 19;
    private static final int FILL_GROUP3_START = 21;

    /** 锚点「上一月」四周周列的末列（0-based）= 当前月周块前一列。 */
    static int fillPrevMonthEndCol(DateCols cols) {
        if (cols == null) {
            return FILL_GROUP3_START - 1;
        }
        return Math.min(cols.totalCols - 1, cols.weekStart - 1);
    }

    /** 列落在三个组合里的哪一段；不在组合内返回 0。 */
    static int fillOutlineLevel(int col0, DateCols cols) {
        if (col0 < 0) {
            return 0;
        }
        if (col0 >= FILL_GROUP1_START && col0 <= FILL_GROUP1_END) {
            return 1;
        }
        if (col0 >= FILL_GROUP2_START && col0 <= FILL_GROUP2_END) {
            return 1;
        }
        int group3End = fillPrevMonthEndCol(cols);
        if (col0 >= FILL_GROUP3_START && col0 <= group3End) {
            return 1;
        }
        return 0;
    }

    /** 与厂别表同一套 A–S 字符宽。倍数与 PIC版本同宽。业务分类不参与左侧组合。 */
    private static int fixedColWidthChars(int col0, boolean isBizCol) {
        String[] headers = ModelProdSalesHeaderCatalog.fillFixedHeaders();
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
        if (isBizCol && ModelProdSalesColumnWidths.FIXED_COL_CHARS.length > 0) {
            return ModelProdSalesColumnWidths.FIXED_COL_CHARS[
                    ModelProdSalesColumnWidths.FIXED_COL_CHARS.length - 1];
        }
        return 11;
    }

    /**
     * 产销数据模板列组合（同级三组，组间空列隔开）：
     * A–G、L–T、V–上一月（生成时按锚点月判定上一月四周末列）。
     * 前两组默认展开；最后一组（历史周）默认收缩，+/- 落在当前月第一周。
     * 配置里标记隐藏的固定列仍隐藏。用 widths[] 写入 CTCol，避免列宽回退。
     */
    private static void applyHistoryWeekOutlineCollapsed(Sheet sheet, DateCols cols, int[] widths) {
        boolean[] fixedHidden = ModelProdSalesHeaderCatalog.fillHiddenFlags();
        if (!(sheet instanceof org.apache.poi.xssf.usermodel.XSSFSheet)) {
            for (int c = 0; c < cols.totalCols; c++) {
                sheet.setColumnWidth(c, widths[c]);
                boolean hide = c < fixedHidden.length && fixedHidden[c];
                if (!hide) {
                    int level = fillOutlineLevel(c, cols);
                    // 非 XSSF：最后一组直接藏列，模拟默认收缩
                    hide = level > 0 && c >= FILL_GROUP3_START && c <= fillPrevMonthEndCol(cols);
                }
                sheet.setColumnHidden(c, hide);
            }
            return;
        }
        org.apache.poi.xssf.usermodel.XSSFSheet xssf = (org.apache.poi.xssf.usermodel.XSSFSheet) sheet;
        xssf.setDisplayGuts(true);
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet ct = xssf.getCTWorksheet();
        if (ct.getSheetFormatPr() == null) {
            ct.addNewSheetFormatPr();
        }
        ct.getSheetFormatPr().setOutlineLevelCol((short) 1);
        if (ct.getSheetPr() == null) {
            ct.addNewSheetPr();
        }
        if (ct.getSheetPr().getOutlinePr() == null) {
            ct.getSheetPr().addNewOutlinePr();
        }
        ct.getSheetPr().getOutlinePr().setSummaryRight(true);

        int group3End = fillPrevMonthEndCol(cols);
        int group3Summary = group3End + 1; // 当前月第一周：summaryRight 的 +/-

        while (ct.sizeOfColsArray() > 0) {
            ct.removeCols(0);
        }
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols ctCols = ct.addNewCols();
        for (int c = 0; c < cols.totalCols; c++) {
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol col = ctCols.addNewCol();
            long excelCol = c + 1L;
            col.setMin(excelCol);
            col.setMax(excelCol);
            int w = (widths != null && c < widths.length) ? widths[c] : 10 * 256;
            col.setWidth(w / 256.0);
            col.setCustomWidth(true);
            if (c < fixedHidden.length && fixedHidden[c]) {
                col.setHidden(true);
                continue;
            }
            int level = fillOutlineLevel(c, cols);
            boolean inLastGroup = level > 0 && c >= FILL_GROUP3_START && c <= group3End;
            if (level > 0) {
                col.setOutlineLevel((short) level);
                // 最后一组默认收缩；前两组展开
                col.setHidden(inLastGroup);
                if (col.isSetCollapsed()) {
                    col.unsetCollapsed();
                }
            } else if (c == group3Summary && group3End >= FILL_GROUP3_START) {
                // summaryRight：收缩标记画在组右侧第一列
                col.setHidden(false);
                col.setCollapsed(true);
            }
        }
    }

    private static Map<String, String> enrichFromPcs(Map<String, String> master,
                                                     Map<String, Map<String, String>> pcsByProjectNo) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String h : ModelProdSalesHeaderCatalog.masterFixedHeaders()) {
            String v = ModelProdSalesConstants.fixedFieldValue(master, h);
            out.put(h, v == null ? "" : v);
        }

        String projectCode = masterProjectCode(master);
        Map<String, String> pcs = lookupPcs(pcsByProjectNo, projectCode);
        if (pcs != null) {
            String projectNo = blankToEmpty(pcs.get("项目号"));
            if (!projectNo.isEmpty() || !projectCode.isEmpty()) {
                putCurrent(out, "项目号", projectNo.isEmpty() ? projectCode : projectNo);
            }
            if (blankCurrent(out, "大机种")) {
                String major = blankToEmpty(pcs.get("机种"));
                if (!major.isEmpty()) {
                    putCurrent(out, "大机种", major);
                }
            }
            if (blankCurrent(out, "SM/MM")) {
                String sm = blankToEmpty(pcs.get("模块类型"));
                if (!sm.isEmpty()) {
                    putCurrent(out, "SM/MM", sm);
                }
            }
            if (blankCurrent(out, "平台")) {
                String platform = blankToEmpty(pcs.get("系列"));
                if (platform.isEmpty()) {
                    platform = blankToEmpty(pcs.get("光源类型"));
                }
                if (!platform.isEmpty()) {
                    putCurrent(out, "平台", platform);
                }
            }
            if (blankCurrent(out, "机种-DP/MRP")) {
                String desc = blankToEmpty(pcs.get("项目描述"));
                if (!desc.isEmpty()) {
                    putCurrent(out, "机种-DP/MRP", desc);
                }
            }
            if (blankCurrent(out, "客户")) {
                putCurrent(out, "客户", blankToEmpty(pcs.get("客户")));
            }
        } else if (!projectCode.isEmpty() && blankCurrent(out, "项目号")) {
            putCurrent(out, "项目号", projectCode);
        }
        return out;
    }

    private static String masterProjectCode(Map<String, String> master) {
        if (master == null) {
            return "";
        }
        return blankToEmpty(ModelProdSalesConstants.fixedFieldValue(master, "项目号"));
    }

    private static void putCurrent(Map<String, String> out, String logical, String value) {
        String key = ModelProdSalesHeaderNames.canonical("master", logical);
        if (key == null || key.isEmpty()) {
            key = logical;
        }
        out.put(key, value == null ? "" : value);
    }

    private static boolean blankCurrent(Map<String, String> out, String logical) {
        return isBlank(ModelProdSalesConstants.fixedFieldValue(out, logical));
    }

    private static Map<String, String> lookupPcs(Map<String, Map<String, String>> index, String projectCode) {
        if (index == null || index.isEmpty()) {
            return null;
        }
        for (String key : matchKeys(projectCode)) {
            Map<String, String> hit = index.get(key);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    private static String blankToEmpty(String v) {
        return v == null ? "" : v.trim();
    }

    private static Map<String, Map<String, String>> indexPcsByProjectNo(byte[] pcsBytes) throws IOException {
        Map<String, Map<String, String>> index = new HashMap<>();
        if (pcsBytes == null || pcsBytes.length == 0) {
            return index;
        }
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(pcsBytes, "PCS_DP_DETAIL匹配")) {
            Sheet sheet = findSheetForSlot(wb, ModelProdSalesConstants.SHEET_PCS_DP_DETAIL);
            if (sheet == null && wb.getNumberOfSheets() > 0) {
                sheet = wb.getSheetAt(0);
            }
            if (sheet == null) {
                return index;
            }
            HeaderLocate header = locateHeader(sheet, "项目号", "项目代码");
            if (header == null) {
                return index;
            }
            Map<String, Integer> col = header.colIndex;
            Integer projectNoCol = firstCol(col, "项目号", "项目代码");
            if (projectNoCol == null) {
                return index;
            }
            for (int r = header.rowIndex + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String projectNo = cellText(row.getCell(projectNoCol));
                if (isBlank(projectNo)) {
                    continue;
                }
                Map<String, String> rec = new HashMap<>();
                putCell(rec, row, col, "项目描述", "大机种", "项目描述");
                putCell(rec, row, col, "项目号", "项目代码", "项目号");
                putCell(rec, row, col, "模块类型", "SM/MM", "模块类型");
                putCell(rec, row, col, "光源类型", "平台", "光源类型");
                if (isBlank(rec.get("项目号"))) {
                    rec.put("项目号", projectNo);
                }
                for (String key : matchKeys(projectNo)) {
                    index.putIfAbsent(key, rec);
                }
            }
        }
        return index;
    }

    /** 解析主数据行（汇总版多文件合并时复用） */
    static List<Map<String, String>> readMasterRows(byte[] masterBytes) throws IOException {
        List<Map<String, String>> rows = new ArrayList<>();
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(masterBytes, "主数据")) {
            Sheet sheet = findSheet(wb, ModelProdSalesConstants.SHEET_MASTER_DATA);
            // 兼容旧版 Sheet 名「主数据」
            if (sheet == null) {
                sheet = findSheet(wb, "主数据");
            }
            if (sheet == null && wb.getNumberOfSheets() > 0) {
                sheet = wb.getSheetAt(0);
            }
            if (sheet == null) {
                return rows;
            }
            HeaderLocate header = locateHeader(sheet, "项目号", "机种-DP/MRP", "项目代码", "机种");
            if (header == null) {
                throw new IllegalArgumentException(
                        "项目信息未找到表头（需含「项目号」或「机种-DP/MRP」等列）。请使用「下载模板」整理后上传。");
            }
            Map<String, Integer> col = header.colIndex;
            for (int r = header.rowIndex + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isBlankRow(row, Math.max(8, col.size()))) {
                    continue;
                }
                Map<String, String> rec = new LinkedHashMap<>();
                for (String h : ModelProdSalesHeaderCatalog.masterFixedHeaders()) {
                    Integer idx = firstCol(col, h, aliasOf(h));
                    rec.put(h, idx == null ? "" : cellText(row.getCell(idx)));
                }
                if (isBlank(rec.get("项目号"))) {
                    Integer alt = firstCol(col, "项目代码");
                    if (alt != null) {
                        rec.put("项目号", cellText(row.getCell(alt)));
                    }
                }
                if (isBlank(rec.get("机种-DP/MRP")) && isBlank(rec.get("项目号"))) {
                    continue;
                }
                rows.add(rec);
            }
        }
        return rows;
    }

    private static String aliasOf(String header) {
        if ("PIC版本".equals(header)) {
            return "PIC 版本";
        }
        if ("机种-DP/MRP".equals(header)) {
            return "机种";
        }
        return header;
    }

    private static final class HeaderLocate {
        final int rowIndex;
        final Map<String, Integer> colIndex;

        HeaderLocate(int rowIndex, Map<String, Integer> colIndex) {
            this.rowIndex = rowIndex;
            this.colIndex = colIndex;
        }
    }

    /** 在前 30 行内寻找同时包含任一关键健列的表头行 */
    private static HeaderLocate locateHeader(Sheet sheet, String... requiredAny) {
        int max = Math.min(sheet.getLastRowNum(), 29);
        for (int r = 0; r <= max; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            Map<String, Integer> col = headerIndex(row);
            if (col.isEmpty()) {
                continue;
            }
            for (String need : requiredAny) {
                if (firstCol(col, need, aliasOf(need)) != null) {
                    return new HeaderLocate(r, col);
                }
            }
        }
        return null;
    }

    private static void writeBizCategoryCell(Cell cell, String biz, Styles styles) {
        cell.setCellStyle(bizStyle(styles, biz));
        if (biz == null || biz.isEmpty()) {
            return;
        }
        if (ModelProdSalesConstants.BIZ_SALES_FORECAST_TEMPLATE.equals(biz)
                || (ModelProdSalesConstants.isSalesForecastBizCategory(biz)
                && biz.contains("需填写厂别"))) {
            XSSFRichTextString rich = new XSSFRichTextString(biz);
            Font black = styles.bizDefaultFont;
            Font red = styles.bizHintRedFont;
            int split = biz.indexOf('（');
            if (split < 0) {
                split = biz.indexOf('(');
            }
            if (split > 0 && black != null && red != null) {
                rich.applyFont(0, split, black);
                rich.applyFont(split, biz.length(), red);
                cell.setCellValue(rich);
                return;
            }
        }
        cell.setCellValue(biz);
    }

    private static CellStyle bizStyle(Styles styles, String biz) {
        if (ModelProdSalesConstants.isSalesForecastBizCategory(biz) || "瓶颈物料".equals(biz)) {
            return styles.bizGreen;
        }
        if (biz != null && biz.contains("周期")) {
            return styles.bizBlueOrange; // 同蓝底，橙色字（图2）
        }
        if (biz != null && biz.contains("良率")) {
            return styles.bizBlue;
        }
        if (ModelProdSalesConstants.isModulePlantRatioBizCategory(biz)) {
            return styles.bizPurple; // 业务分类列起浅紫（同周期行机制）
        }
        if (biz != null && biz.contains("投产厂别")) {
            return styles.bizYellow; // Optics 投产厂别仍淡黄
        }
        return styles.center;
    }

    private static Sheet findSheet(Workbook wb, String name) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet s = wb.getSheetAt(i);
            if (s != null && name.equalsIgnoreCase(s.getSheetName().trim())) {
                return s;
            }
        }
        return null;
    }

    /** 公共坑位：Sheet 名精确或包含坑位名即可 */
    private static Sheet findSheetForSlot(Workbook wb, String slotName) {
        List<String> names = new ArrayList<>();
        Map<String, Sheet> byName = new LinkedHashMap<>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet s = wb.getSheetAt(i);
            if (s == null || s.getSheetName() == null || s.getSheetName().isBlank()) {
                continue;
            }
            String trimmed = s.getSheetName().trim();
            if (ModelProdSalesConstants.isGeneratedOutputSheet(trimmed)) {
                continue;
            }
            names.add(trimmed);
            byName.putIfAbsent(trimmed, s);
        }
        String picked = ModelProdSalesConstants.pickSheetNameForSlot(names, slotName);
        return picked == null ? null : byName.get(picked);
    }

    private static Map<String, Integer> headerIndex(Row headerRow) {
        Map<String, Integer> map = new HashMap<>();
        short last = headerRow.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String t = cellText(headerRow.getCell(c));
            if (!isBlank(t)) {
                map.put(t.trim(), c);
            }
        }
        return map;
    }

    private static Integer firstCol(Map<String, Integer> col, String... names) {
        if (col == null || names == null) {
            return null;
        }
        for (String name : names) {
            if (name == null || name.isEmpty()) {
                continue;
            }
            Integer hit = findCol(col, name);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    private static Integer findCol(Map<String, Integer> col, String name) {
        if (col.containsKey(name)) {
            return col.get(name);
        }
        String want = compactHeader(name);
        for (Map.Entry<String, Integer> e : col.entrySet()) {
            if (e.getKey() == null) {
                continue;
            }
            if (e.getKey().trim().equalsIgnoreCase(name)) {
                return e.getValue();
            }
            if (compactHeader(e.getKey()).equalsIgnoreCase(want)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static String compactHeader(String s) {
        if (s == null) {
            return "";
        }
        return s.replace(" ", "").replace("\u00A0", "").replace("　", "").trim();
    }

    private static void putCell(Map<String, String> rec, Row row, Map<String, Integer> col,
                                String storeKey, String... aliases) {
        Integer idx = firstCol(col, aliases);
        if (idx == null) {
            idx = findCol(col, storeKey);
        }
        rec.put(storeKey, idx == null ? "" : cellText(row.getCell(idx)));
    }

    private static boolean isBlankRow(Row row, int minCols) {
        int n = Math.max(minCols, row.getLastCellNum());
        for (int c = 0; c < n; c++) {
            if (!isBlank(cellText(row.getCell(c)))) {
                return false;
            }
        }
        return true;
    }

    private static String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        return com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(
                cell, cell.getSheet() == null ? null : cell.getSheet().getWorkbook());
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** 生成多种匹配键：原值、去空格大写、去前导零 */
    private static List<String> matchKeys(String raw) {
        List<String> keys = new ArrayList<>();
        if (raw == null) {
            return keys;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return keys;
        }
        addKey(keys, normalizeKey(trimmed));
        addKey(keys, normalizeKey(trimmed.replace(" ", "").replace("\u00A0", "").replace("　", "")));
        // 纯数字时兼容前导零：000123 ↔ 123
        String digits = trimmed.replaceAll("[^0-9]", "");
        if (!digits.isEmpty() && digits.equals(trimmed.replace(" ", ""))) {
            addKey(keys, normalizeKey(digits.replaceFirst("^0+(?!$)", "")));
            addKey(keys, normalizeKey(digits));
        }
        return keys;
    }

    private static void addKey(List<String> keys, String key) {
        if (key != null && !key.isEmpty() && !keys.contains(key)) {
            keys.add(key);
        }
    }

    private static String normalizeKey(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
    }

    private static final class Styles {
        /** 与产销表周表头同色板：按月份循环间隔（淡色） */
        private static final byte[][] MONTH_PERIOD_FILLS = {
                {(byte) 252, (byte) 252, (byte) 252},
                {(byte) 236, (byte) 248, (byte) 240},
                {(byte) 236, (byte) 242, (byte) 250},
                {(byte) 252, (byte) 248, (byte) 236},
                {(byte) 240, (byte) 250, (byte) 246},
                {(byte) 246, (byte) 240, (byte) 250}
        };

        /** 固定列表头：淡绿 */
        final CellStyle header;
        /** 动态数量列（General） */
        final CellStyle center;
        /** 固定标识列（文本 @，防项目代码变日期） */
        final CellStyle textCenter;
        final CellStyle percentCenter;
        /** Optics/Module 周期动态列：与业务分类同蓝底 */
        final CellStyle cycleCenter;
        /** Module 投产厂别动态列：浅紫底（百分比格式另叠） */
        final CellStyle modulePlantCenter;
        final CellStyle yearBand;
        /** @deprecated 请用 {@link #periodGroupLabel(int)} */
        final CellStyle weekGroupLabel;
        /** 销售预测 / 瓶颈物料：绿底黑字 */
        final CellStyle bizGreen;
        /** Optics/Module 良率：蓝底黑字 */
        final CellStyle bizBlue;
        /** Optics/Module 周期：蓝底橙色字（图2） */
        final CellStyle bizBlueOrange;
        /** @deprecated 兼容旧名，等同 {@link #bizBlueOrange} */
        final CellStyle bizBlueRed;
        /** Optics 投产厂别：淡黄底黑字 */
        final CellStyle bizYellow;
        /** Module 投产厂别业务分类：浅紫底黑字 */
        final CellStyle bizPurple;
        /** 业务分类默认黑字（富文本前缀） */
        final Font bizDefaultFont;
        /** 「（需填写厂别）」红字 */
        final Font bizHintRedFont;
        private final Workbook workbook;
        private final Font boldFont;
        private final Font smallFont;
        private final Map<Integer, CellStyle> periodByKey = new HashMap<>();
        private final Map<Integer, CellStyle> periodHeaderByMonth = new HashMap<>();
        private final Map<Integer, CellStyle> periodGroupByMonth = new HashMap<>();

        private Styles(Workbook workbook, CellStyle header, CellStyle center, CellStyle textCenter,
                       CellStyle percentCenter,
                       CellStyle cycleCenter, CellStyle modulePlantCenter,
                       CellStyle yearBand, CellStyle weekGroupLabel,
                       CellStyle bizGreen, CellStyle bizBlue, CellStyle bizBlueOrange,
                       CellStyle bizYellow, CellStyle bizPurple,
                       Font bizDefaultFont, Font bizHintRedFont,
                       Font boldFont, Font smallFont) {
            this.workbook = workbook;
            this.header = header;
            this.center = center;
            this.textCenter = textCenter;
            this.percentCenter = percentCenter;
            this.cycleCenter = cycleCenter;
            this.modulePlantCenter = modulePlantCenter;
            this.yearBand = yearBand;
            this.weekGroupLabel = weekGroupLabel;
            this.bizGreen = bizGreen;
            this.bizBlue = bizBlue;
            this.bizBlueOrange = bizBlueOrange;
            this.bizBlueRed = bizBlueOrange;
            this.bizYellow = bizYellow;
            this.bizPurple = bizPurple;
            this.bizDefaultFont = bizDefaultFont;
            this.bizHintRedFont = bizHintRedFont;
            this.boldFont = boldFont;
            this.smallFont = smallFont;
        }

        /** 周/月表头底色：按 1–12 月循环间隔 */
        CellStyle periodHeader(int month) {
            int m = month < 1 ? 1 : month;
            return periodHeaderByMonth.computeIfAbsent(Integer.valueOf(m), key -> {
                byte[] fill = MONTH_PERIOD_FILLS[Math.floorMod(key.intValue() - 1, MONTH_PERIOD_FILLS.length)];
                XSSFCellStyle st = (XSSFCellStyle) solidRgb(workbook, fill[0], fill[1], fill[2], boldFont);
                st.setWrapText(false);
                // 周列表头是 27/1/1 这种文本。不锁成文本时，Excel 会当成日期，1 月跨年看起来乱。
                st.setDataFormat(workbook.createDataFormat().getFormat("@"));
                return st;
            });
        }

        /** 周列上方月份分组行：同色板、小字 */
        CellStyle periodGroupLabel(int month) {
            int m = month < 1 ? 1 : month;
            return periodGroupByMonth.computeIfAbsent(Integer.valueOf(m), key -> {
                CellStyle base = periodHeader(key.intValue());
                XSSFCellStyle st = (XSSFCellStyle) workbook.createCellStyle();
                st.cloneStyleFrom(base);
                st.setFont(smallFont);
                return st;
            });
        }

        /** 动态列边框：外缘黑、其余灰；cycleFill 蓝底；modulePlantFill 浅紫底 */
        CellStyle periodCell(boolean percent, int outerEdges) {
            return periodCell(percent, outerEdges, false, false);
        }

        CellStyle periodCell(boolean percent, int outerEdges, boolean cycleFill) {
            return periodCell(percent, outerEdges, cycleFill, false);
        }

        CellStyle periodCell(boolean percent, int outerEdges, boolean cycleFill, boolean modulePlantFill) {
            // fillKind: 0 无底 / 1 周期蓝 / 2 Module 投产浅紫
            int fillKind = modulePlantFill ? 2 : (cycleFill ? 1 : 0);
            int key = fillKind << 5 | (percent ? 1 : 0) << 4 | (outerEdges & 0xF);
            return periodByKey.computeIfAbsent(key, k -> {
                XSSFCellStyle st = (XSSFCellStyle) workbook.createCellStyle();
                if (fillKind == 2) {
                    st.cloneStyleFrom(modulePlantCenter);
                    if (percent) {
                        st.setDataFormat(ModelProdSalesPercentSupport.percentDataFormat(
                                workbook.createDataFormat()));
                    }
                } else if (fillKind == 1) {
                    st.cloneStyleFrom(cycleCenter);
                } else {
                    st.cloneStyleFrom(percent ? percentCenter : center);
                }
                ModelProdSalesBorderSupport.applyPeriodBox(st, outerEdges);
                return st;
            });
        }

        static Styles create(Workbook wb) {
            Font bold = wb.createFont();
            bold.setBold(true);

            Font hintRed = wb.createFont();
            hintRed.setColor(IndexedColors.RED.getIndex());

            Font bizDefault = wb.createFont();

            // 图2：Optics/Module 周期字体色（Excel Accent2 橙 ≈ #ED7D31）
            XSSFFont cycleOrange = (XSSFFont) wb.createFont();
            cycleOrange.setColor(new XSSFColor(new byte[]{(byte) 0xED, (byte) 0x7D, (byte) 0x31}, null));

            Font small = wb.createFont();
            small.setFontHeightInPoints((short) 8);

            XSSFCellStyle header = (XSSFCellStyle) wb.createCellStyle();
            header.setFont(bold);
            header.setAlignment(HorizontalAlignment.CENTER);
            header.setVerticalAlignment(VerticalAlignment.CENTER);
            ModelProdSalesBorderSupport.applyAllBlack(header);
            // 仅固定列表头用淡绿；周/月走 periodHeader(month)
            ModelProdSalesTemplateFormats.applyEmptyTemplateHeaderFill(header);
            header.setWrapText(false);

            XSSFCellStyle center = (XSSFCellStyle) wb.createCellStyle();
            center.setAlignment(HorizontalAlignment.CENTER);
            center.setVerticalAlignment(VerticalAlignment.CENTER);
            ModelProdSalesBorderSupport.applyAllBlack(center);

            XSSFCellStyle textCenter = (XSSFCellStyle) wb.createCellStyle();
            textCenter.cloneStyleFrom(center);
            textCenter.setDataFormat(wb.createDataFormat().getFormat("@"));
            textCenter.setWrapText(true);

            XSSFCellStyle percentCenter = (XSSFCellStyle) wb.createCellStyle();
            percentCenter.cloneStyleFrom(center);
            percentCenter.setDataFormat(ModelProdSalesPercentSupport.percentDataFormat(wb.createDataFormat()));

            CellStyle yearBand = solidRgb(wb, (byte) 0xE8, (byte) 0xF0, (byte) 0xF8, bold);

            // 兼容旧字段：默认取 1 月色，实际写表用 periodGroupLabel(month)
            CellStyle weekGroupLabel = solidRgb(wb,
                    MONTH_PERIOD_FILLS[0][0], MONTH_PERIOD_FILLS[0][1], MONTH_PERIOD_FILLS[0][2], small);

            // 业务分类底色偏淡，避免整行视觉过重；文本格式防标识串被当成日期
            short textFmt = wb.createDataFormat().getFormat("@");
            CellStyle bizGreen = solidRgb(wb, (byte) 0xE8, (byte) 0xF5, (byte) 0xE9, null);
            bizGreen.setDataFormat(textFmt);
            bizGreen.setWrapText(false);
            CellStyle bizBlue = solidRgb(wb, (byte) 0xE3, (byte) 0xF2, (byte) 0xFD, null);
            bizBlue.setDataFormat(textFmt);
            bizBlue.setWrapText(false);
            CellStyle bizBlueOrange = solidRgb(wb, (byte) 0xE3, (byte) 0xF2, (byte) 0xFD, cycleOrange);
            bizBlueOrange.setDataFormat(textFmt);
            bizBlueOrange.setWrapText(false);
            CellStyle bizYellow = solidRgb(wb, (byte) 0xFF, (byte) 0xF9, (byte) 0xE6, null);
            bizYellow.setDataFormat(textFmt);
            bizYellow.setWrapText(false);
            // Module 投产厂别：更浅紫底（≈ #FAF5FC）
            CellStyle bizPurple = solidRgb(wb, (byte) 0xFA, (byte) 0xF5, (byte) 0xFC, null);
            bizPurple.setDataFormat(textFmt);
            bizPurple.setWrapText(false);
            // 周期动态列：同蓝底，黑字（业务分类格用橙色字）
            CellStyle cycleCenter = solidRgb(wb, (byte) 0xE3, (byte) 0xF2, (byte) 0xFD, null);
            // Module 投产厂别动态列：同浅紫底 + 百分比格式
            CellStyle modulePlantCenter = solidRgb(wb, (byte) 0xFA, (byte) 0xF5, (byte) 0xFC, null);
            modulePlantCenter.setDataFormat(
                    ModelProdSalesPercentSupport.percentDataFormat(wb.createDataFormat()));

            return new Styles(wb, header, center, textCenter, percentCenter,
                    cycleCenter, modulePlantCenter, yearBand, weekGroupLabel,
                    bizGreen, bizBlue, bizBlueOrange, bizYellow, bizPurple,
                    bizDefault, hintRed, bold, small);
        }

        private static CellStyle solidRgb(Workbook wb, byte r, byte g, byte b, Font font) {
            XSSFCellStyle s = (XSSFCellStyle) wb.createCellStyle();
            s.setAlignment(HorizontalAlignment.CENTER);
            s.setVerticalAlignment(VerticalAlignment.CENTER);
            ModelProdSalesBorderSupport.applyAllBlack(s);
            s.setFillForegroundColor(new XSSFColor(new byte[]{r, g, b}, null));
            s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            s.setWrapText(true);
            if (font != null) {
                s.setFont(font);
            }
            return s;
        }
    }
}
