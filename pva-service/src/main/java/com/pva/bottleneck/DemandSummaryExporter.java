package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 需求汇总导出：表头配色对齐 RD 总需求；月份列写 Excel 日期 + mmm-yy（Sep-26）。
 * 表头须在 SXSSF flush 后写到底层 XSSF，否则大数据量导出时第 1/2 行底色会丢。
 */
public class DemandSummaryExporter {

    private final JdbcTemplate jdbcTemplate;

    public DemandSummaryExporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 瓶颈导出并行预取：投产 BOM 相关需求汇总行（失败时返回 null，回退 legacy RD）。 */
    public ExportPayload tryLoadRdPayload(String uploadUser) {
        try {
            return loadRdPayload(uploadUser);
        } catch (Exception ex) {
            return null;
        }
    }

    public boolean writeRdSheetForBottleneck(SXSSFWorkbook wb, BnExportStyles styles, ExportPayload rdPayload)
            throws Exception {
        if (rdPayload == null || rdPayload.baseRows.isEmpty()) {
            return false;
        }
        appendToWorkbook(wb, BnSheetNames.RD_DEMAND, styles, rdPayload, rdPayload.baseRows, true);
        return true;
    }

    public byte[] export() throws Exception {
        List<Map<String, Object>> columns = jdbcTemplate.queryForList(
                "SELECT PeriodColNo, PeriodGroup, PeriodLabel, ColKind FROM dbo.BN_DemandSummary_Column "
                        + "WHERE ColKind<>'FIXED' ORDER BY PeriodColNo");
        List<Map<String, Object>> fixedColumnRows = jdbcTemplate.queryForList(
                "SELECT PeriodColNo, PeriodGroup, PeriodLabel FROM dbo.BN_DemandSummary_Column "
                        + "WHERE ColKind='FIXED' ORDER BY PeriodColNo");
        if (columns.isEmpty()) {
            throw new IllegalStateException("无列结构元数据，请先导入需求汇总 Excel");
        }
        List<DemandSummaryFixedColumns.FixedCol> fixedCols =
                DemandSummaryFixedColumns.fromDbRows(fixedColumnRows);
        int lastFixedCol = DemandSummaryFixedColumns.lastCol(fixedCols);
        Map<String, BigDecimal> qtyByRowCol = loadQtyMap();
        Map<String, String> mcByRowGroup = loadMcMap();
        List<Map<String, Object>> baseRows = jdbcTemplate.queryForList(
                "SELECT DISTINCT RowNo, AuxFormula, ProjectListName, ProjectGroup, MaterialType, ModelName, "
                        + "ProjectCode, ProcessOrPcba, PcbaEvbVer, TopPn, ParentPn, BomMaterialNo, VersionRev, "
                        + "OwnerName, PartType, Description, QtyBom, ScrapRate, Supplier, Remark, AltGroup, "
                        + "Priority, MaterialPhase, AltGroupLargePriority, AltGroupLarge, DemandUsage "
                        + "FROM dbo.BN_DemandSummary ORDER BY RowNo");

        List<DemandSummaryExportLayout.ExportCol> layout = DemandSummaryExportLayout.build(columns);
        Map<Integer, BnPeriodLayout.ClassifiedPeriod> classifiedByCol = classifyPeriodColumns(layout);

        SXSSFWorkbook wb = new SXSSFWorkbook(300);
        try {
            Sheet sheet = wb.createSheet(DemandSummaryLayout.SHEET_NAME);
            BnExportStyles styles = BnExportStyles.create(wb);

            int dataRow = DemandSummaryLayout.DATA_START_ROW;
            for (Map<String, Object> base : baseRows) {
                int rowNo = ((Number) base.get("RowNo")).intValue();
                BnSheetTheme.setRowHeight(sheet, dataRow, BnSheetTheme.RdDemand.DATA_HEIGHT);
                writeFixedRow(sheet, dataRow, base, fixedCols, styles);
                writePeriodRow(sheet, dataRow, rowNo, layout, qtyByRowCol, mcByRowGroup, styles);
                dataRow++;
            }

            paintHeaders(wb, layout, fixedCols, lastFixedCol, classifiedByCol, styles, dataRow - 1);
            return BnWorkbookFinish.finishExport(wb, 0, null);
        } finally {
            wb.dispose();
        }
    }

    private static void writePeriodRow(Sheet sheet, int dataRow, int rowNo,
                                       List<DemandSummaryExportLayout.ExportCol> layout,
                                       Map<String, BigDecimal> qtyByRowCol, Map<String, String> mcByRowGroup,
                                       BnExportStyles styles) {
        for (DemandSummaryExportLayout.ExportCol ec : layout) {
            if (ec.isGap()) {
                DemandSummaryQty.writeCell(sheet, dataRow, ec.exportCol, null, styles.qty);
                continue;
            }
            if ("MC".equals(ec.kind)) {
                BnExportCells.textValue(sheet, dataRow, ec.exportCol,
                        mcByRowGroup.get(rowNo + "\t" + ec.group), styles, styles.dengxianData);
            } else if ("MONTH".equals(ec.kind) || "WEEK".equals(ec.kind)) {
                DemandSummaryQty.writeCell(sheet, dataRow, ec.exportCol,
                        qtyByRowCol.get(rowNo + "\t" + ec.sourceCol), styles.qty);
            } else if ("SKIP".equals(ec.kind)) {
                if (ec.sixMonthTotal) {
                    BnExportCells.formula(sheet, dataRow, ec.exportCol,
                            DemandSummarySum.sixMonthFormula(dataRow, layout, ec), styles.qty);
                } else if (ec.totalDemand) {
                    BnExportCells.formula(sheet, dataRow, ec.exportCol,
                            DemandSummarySum.totalFormula(dataRow, layout, ec), styles.qty);
                } else {
                    DemandSummaryQty.writeCell(sheet, dataRow, ec.exportCol, null, styles.qty);
                }
            }
        }
    }

    /** flush 后于底层 XSSF 重绘第 1/2 行表头（含底色；第 1 行分配类型逐列填写，不合并）。 */
    static void paintHeaders(SXSSFWorkbook wb, List<DemandSummaryExportLayout.ExportCol> layout,
                             List<DemandSummaryFixedColumns.FixedCol> fixedCols, int lastFixedCol,
                             Map<Integer, BnPeriodLayout.ClassifiedPeriod> classifiedByCol,
                             BnExportStyles styles, int lastDataRow) throws IOException {
        flushAll(wb);
        XSSFSheet sheet = wb.getXSSFWorkbook().getSheet(DemandSummaryLayout.SHEET_NAME);
        if (sheet == null) {
            return;
        }
        clearAllMergedRegions(sheet);

        BnSheetTheme.setRowHeight(sheet, DemandSummaryLayout.GROUP_ROW, BnSheetTheme.RdDemand.HEADER_HEIGHT);
        BnSheetTheme.setRowHeight(sheet, DemandSummaryLayout.HEADER_ROW, BnSheetTheme.RdDemand.HEADER_HEIGHT);

        for (DemandSummaryFixedColumns.FixedCol fc : fixedCols) {
            BnExportCells.header(sheet, DemandSummaryLayout.GROUP_ROW, fc.col, "", styles.rdFixedHeader);
            BnExportCells.header(sheet, DemandSummaryLayout.HEADER_ROW, fc.col, fc.headerLabel,
                    styles.rdFixedHeader);
        }

        writeGroupRow(sheet, layout, styles.groupHeader);

        for (DemandSummaryExportLayout.ExportCol ec : layout) {
            if (ec.isGap()) {
                BnExportCells.header(sheet, DemandSummaryLayout.GROUP_ROW, ec.exportCol, "", styles.groupHeader);
                BnExportCells.header(sheet, DemandSummaryLayout.HEADER_ROW, ec.exportCol, "", styles.rdFixedHeader);
                continue;
            }
            if ("MONTH".equals(ec.kind)) {
                BnPeriodLayout.ClassifiedPeriod pc = classifiedByCol.get(ec.exportCol);
                if (pc != null) {
                    writeMonthHeader(sheet, DemandSummaryLayout.HEADER_ROW, pc, styles);
                }
            } else if ("WEEK".equals(ec.kind)) {
                writeWeekHeader(sheet, DemandSummaryLayout.HEADER_ROW, ec.exportCol, ec.label, styles);
            } else if ("MC".equals(ec.kind) || "SKIP".equals(ec.kind)) {
                BnExportCells.header(sheet, DemandSummaryLayout.HEADER_ROW, ec.exportCol, ec.label,
                        styles.rdFixedHeader);
            } else {
                BnExportCells.autoSizePeriodColumn(sheet, ec.exportCol, ec.label);
            }
        }
        int fitLastRow = Math.max(lastDataRow, DemandSummaryLayout.DATA_START_ROW);
        applyDefaultFixedWidths(sheet, lastFixedCol);
        fitColumns(sheet, layout, lastFixedCol, fixedCols, fitLastRow);
        applyHeaderAutoFilter(sheet, layout, lastFixedCol, fitLastRow);
    }

    private static void applyHeaderAutoFilter(XSSFSheet sheet,
                                              List<DemandSummaryExportLayout.ExportCol> layout, int lastFixedCol,
                                              int lastDataRow) {
        if (lastDataRow < DemandSummaryLayout.HEADER_ROW) {
            return;
        }
        int lastCol = Math.max(lastFixedCol, DemandSummaryExportLayout.lastExportCol(layout));
        sheet.setAutoFilter(new CellRangeAddress(
                DemandSummaryLayout.HEADER_ROW - 1, lastDataRow - 1,
                DemandSummaryLayout.FIRST_FIXED_COL - 1, lastCol - 1));
    }

    private static void applyDefaultFixedWidths(Sheet sheet, int lastFixedCol) {
        BnSheetTheme.applyColWidths(sheet, BnSheetTheme.RdDemand.COLS, BnSheetTheme.RdDemand.WIDTHS);
        if (lastFixedCol >= DemandSummaryLayout.FIRST_FIXED_COL) {
            BnSheetTheme.applyColWidthRange(sheet, DemandSummaryLayout.FIRST_FIXED_COL, lastFixedCol,
                    BnSheetTheme.RdDemand.DEFAULT_PERIOD_WIDTH);
        }
    }

    private static void fitColumns(XSSFSheet sheet, List<DemandSummaryExportLayout.ExportCol> layout, int lastFixedCol,
                                   List<DemandSummaryFixedColumns.FixedCol> fixedCols, int lastDataRow) {
        int lastCol = Math.max(lastFixedCol, DemandSummaryExportLayout.lastExportCol(layout));
        int firstRow = DemandSummaryLayout.GROUP_ROW;
        for (int col1 = DemandSummaryLayout.FIRST_FIXED_COL; col1 <= lastCol; col1++) {
            fitColumn(sheet, col1, firstRow, lastDataRow, fixedCols);
        }
    }

    private static void fitColumn(Sheet sheet, int col1, int firstRow, int lastRow,
                                  List<DemandSummaryFixedColumns.FixedCol> fixedCols) {
        int col0 = col1 - 1;
        int maxChars = headerMinChars(col1, fixedCols);
        for (int r = firstRow - 1; r <= lastRow - 1; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            maxChars = Math.max(maxChars, cellDisplayLength(row.getCell(col0)));
        }
        int width = Math.min(255 * 256, Math.max(9 * 256, maxChars * 256 + 512));
        int current = sheet.getColumnWidth(col0);
        if (width > current) {
            sheet.setColumnWidth(col0, width);
        }
    }

    private static int headerMinChars(int col1, List<DemandSummaryFixedColumns.FixedCol> fixedCols) {
        for (DemandSummaryFixedColumns.FixedCol fc : fixedCols) {
            if (fc.col == col1) {
                return longestLine(fc.headerLabel);
            }
        }
        return 6;
    }

    private static int longestLine(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int max = 0;
        for (String line : text.split("\n")) {
            max = Math.max(max, line.length());
        }
        return max;
    }

    private static int cellDisplayLength(Cell cell) {
        if (cell == null) {
            return 0;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type == CellType.STRING) {
            return longestLine(cell.getStringCellValue());
        }
        if (type == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(cell)) {
                return 8;
            }
            return BnExportCells.asExportText(cell.getNumericCellValue()).length();
        }
        if (type == CellType.BOOLEAN) {
            return cell.getBooleanCellValue() ? 4 : 5;
        }
        return 0;
    }

    private static void flushAll(SXSSFWorkbook wb) throws IOException {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet instanceof SXSSFSheet) {
                ((SXSSFSheet) sheet).flushRows();
            }
        }
    }

    private static void clearAllMergedRegions(XSSFSheet sheet) {
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            sheet.removeMergedRegion(i);
        }
    }

    /**
     * 第 1 行：每列写分配类型静态文字（光学投产-DP / 瓶颈分配-物料 等），与原始模板一致不合并。
     * 下游汇总/分机种的公式按「这段文字 + 日期」动态定位列，因此这里保持可读文字，不写公式。
     */
    private static void writeGroupRow(Sheet sheet, List<DemandSummaryExportLayout.ExportCol> layout,
                                      CellStyle style) {
        for (DemandSummaryExportLayout.ExportCol ec : layout) {
            if (ec.isGap() || ec.group.isEmpty()) {
                continue;
            }
            BnExportCells.header(sheet, DemandSummaryLayout.GROUP_ROW, ec.exportCol, ec.group, style);
        }
    }

    private static Map<Integer, BnPeriodLayout.ClassifiedPeriod> classifyPeriodColumns(
            List<DemandSummaryExportLayout.ExportCol> layout) {
        List<BnPeriodLayout.ColLabel> periodCols = new ArrayList<BnPeriodLayout.ColLabel>();
        for (DemandSummaryExportLayout.ExportCol ec : layout) {
            if ("MONTH".equals(ec.kind) || "WEEK".equals(ec.kind)) {
                periodCols.add(new PeriodColLabel(ec.exportCol, ec.label));
            }
        }
        Map<Integer, BnPeriodLayout.ClassifiedPeriod> map = new HashMap<Integer, BnPeriodLayout.ClassifiedPeriod>();
        for (BnPeriodLayout.ClassifiedPeriod pc : BnPeriodLayout.classify(periodCols)) {
            map.put(pc.col, pc);
        }
        return map;
    }

    private static void writeMonthHeader(Sheet sheet, int row1, BnPeriodLayout.ClassifiedPeriod pc,
                                         BnExportStyles styles) {
        CellStyle monthStyle;
        switch (pc.band) {
            case PRE_ALLOC:
                monthStyle = styles.rdPeriodPreAllocHeader;
                break;
            case DP_EARLY:
            case DP_LATE:
                monthStyle = styles.rdPeriodDpHeader;
                break;
            default:
                monthStyle = styles.rdPeriodPreAllocHeader;
                break;
        }
        BnExportCells.periodHeader(sheet, row1, pc.col, pc.label, styles, monthStyle, monthStyle);
    }

    /** 周区间：文本格式原样写出（保留 `），表头沿用周区间绿底雅黑样式。 */
    private static void writeWeekHeader(Sheet sheet, int row1, int col1, String dbLabel, BnExportStyles styles) {
        String label = BnPeriodUtil.exportRangeLabel(dbLabel);
        BnExportCells.textValue(sheet, row1, col1, label, styles.rdPeriodRangeHeaderText);
        BnExportCells.autoSizePeriodColumn(sheet, col1, label);
    }

    private Map<String, BigDecimal> loadQtyMap() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT RowNo, PeriodColNo, QtyValue FROM dbo.BN_DemandSummary WHERE QtyValue IS NOT NULL");
        Map<String, BigDecimal> map = new HashMap<String, BigDecimal>();
        for (Map<String, Object> row : rows) {
            map.put(row.get("RowNo") + "\t" + row.get("PeriodColNo"),
                    DemandSummaryQty.fromDb(row.get("QtyValue")));
        }
        return map;
    }

    private Map<String, String> loadMcMap() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT DISTINCT RowNo, PeriodGroup, Mc FROM dbo.BN_DemandSummary "
                        + "WHERE Mc IS NOT NULL AND LTRIM(RTRIM(Mc))<>''");
        Map<String, String> map = new LinkedHashMap<String, String>();
        for (Map<String, Object> row : rows) {
            map.put(row.get("RowNo") + "\t" + string(row.get("PeriodGroup")), string(row.get("Mc")));
        }
        return map;
    }

    private static void writeFixedRow(Sheet sheet, int row1, Map<String, Object> base,
                                      List<DemandSummaryFixedColumns.FixedCol> fixedCols, BnExportStyles styles) {
        for (DemandSummaryFixedColumns.FixedCol fc : fixedCols) {
            Object value = base.get(fc.fieldKey);
            if (fc.qty) {
                DemandSummaryQty.writeCell(sheet, row1, fc.col, DemandSummaryQty.fromDb(value), styles.qty);
            } else {
                BnExportCells.textValue(sheet, row1, fc.col, value, styles, styles.dengxianData);
            }
        }
    }

    private static String string(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static final String BASE_ROW_SELECT =
            "SELECT DISTINCT RowNo, AuxFormula, ProjectListName, ProjectGroup, MaterialType, ModelName, "
                    + "ProjectCode, ProcessOrPcba, PcbaEvbVer, TopPn, ParentPn, BomMaterialNo, VersionRev, "
                    + "OwnerName, PartType, Description, QtyBom, ScrapRate, Supplier, Remark, AltGroup, "
                    + "Priority, MaterialPhase, AltGroupLargePriority, AltGroupLarge, DemandUsage "
                    + "FROM dbo.BN_DemandSummary ";

    ExportPayload loadPayload() {
        return loadPayloadForRowNos(null);
    }

    /**
     * 只读列结构 + 指定行；{@code rowNos} 为空表示全部行（独立「需求汇总导出」用）。
     * <p>瓶颈导出的 RD总需求只需要「投产计划机种 → BOM 料号」对应的行，
     * 不能把 BN_DemandSummary 整表（百万行）读进内存。</p>
     */
    private ExportPayload loadPayloadForRowNos(Set<Integer> rowNos) {
        List<Map<String, Object>> columns = jdbcTemplate.queryForList(
                "SELECT PeriodColNo, PeriodGroup, PeriodLabel, ColKind FROM dbo.BN_DemandSummary_Column "
                        + "WHERE ColKind<>'FIXED' ORDER BY PeriodColNo");
        if (columns.isEmpty()) {
            throw new IllegalStateException("无列结构元数据，请先导入需求汇总 Excel");
        }
        List<Map<String, Object>> fixedColumnRows = jdbcTemplate.queryForList(
                "SELECT PeriodColNo, PeriodGroup, PeriodLabel FROM dbo.BN_DemandSummary_Column "
                        + "WHERE ColKind='FIXED' ORDER BY PeriodColNo");
        List<DemandSummaryFixedColumns.FixedCol> fixedCols =
                DemandSummaryFixedColumns.fromDbRows(fixedColumnRows);
        int lastFixedCol = DemandSummaryFixedColumns.lastCol(fixedCols);
        List<DemandSummaryExportLayout.ExportCol> layout = DemandSummaryExportLayout.build(columns);
        Map<Integer, BnPeriodLayout.ClassifiedPeriod> classifiedByCol = classifyPeriodColumns(layout);
        if (rowNos == null || rowNos.isEmpty()) {
            List<Map<String, Object>> baseRows = jdbcTemplate.queryForList(BASE_ROW_SELECT + "ORDER BY RowNo");
            return new ExportPayload(baseRows, layout, fixedCols, lastFixedCol, classifiedByCol,
                    loadQtyMap(), loadMcMap());
        }
        List<Map<String, Object>> baseRows = loadBaseRowsByRowNos(rowNos);
        return new ExportPayload(baseRows, layout, fixedCols, lastFixedCol, classifiedByCol,
                loadQtyMapForRowNos(rowNos), loadMcMapForRowNos(rowNos));
    }

    /**
     * RD总需求行范围：投产计划机种 → BOM 料号 → 需求汇总里这些料号的行。
     * 料号索引只在 SQL 侧取 (RowNo, BomMaterialNo) 两列，不拉整行。
     */
    private ExportPayload loadRdPayload(String uploadUser) {
        Set<String> planModels = BnProdPlanDemandScope.planModelNames(jdbcTemplate, uploadUser);
        Set<String> bomPns = BnProdPlanDemandScope.bomMaterialNosForPlanModels(jdbcTemplate, uploadUser, planModels);
        if (bomPns.isEmpty()) {
            throw new IllegalStateException("无投产 BOM 料号");
        }
        List<Map<String, Object>> index = jdbcTemplate.queryForList(
                "SELECT DISTINCT RowNo, BomMaterialNo FROM dbo.BN_DemandSummary "
                        + "WHERE BomMaterialNo IS NOT NULL AND LTRIM(RTRIM(BomMaterialNo))<>'' ORDER BY RowNo");
        Set<Integer> rowNos = new LinkedHashSet<>();
        for (Map<String, Object> row : index) {
            String pn = string(row.get("BomMaterialNo"));
            if (bomPns.contains(BnProdPlanDemandScope.pnKey(pn))) {
                Object rn = row.get("RowNo");
                if (rn instanceof Number) {
                    rowNos.add(((Number) rn).intValue());
                }
            }
        }
        if (rowNos.isEmpty()) {
            throw new IllegalStateException("需求汇总无匹配 BOM 行");
        }
        return loadPayloadForRowNos(rowNos);
    }

    private List<Map<String, Object>> loadBaseRowsByRowNos(Set<Integer> rowNos) {
        List<Map<String, Object>> out = new ArrayList<>();
        List<Integer> keys = new ArrayList<>(rowNos);
        final int batch = 400;
        for (int i = 0; i < keys.size(); i += batch) {
            int end = Math.min(i + batch, keys.size());
            List<Integer> slice = keys.subList(i, end);
            String placeholders = String.join(",", java.util.Collections.nCopies(slice.size(), "?"));
            out.addAll(jdbcTemplate.queryForList(
                    BASE_ROW_SELECT + "WHERE RowNo IN (" + placeholders + ") ORDER BY RowNo",
                    slice.toArray()));
        }
        return out;
    }

    private Map<String, BigDecimal> loadQtyMapForRowNos(Set<Integer> rowNos) {
        Map<String, BigDecimal> map = new HashMap<>();
        List<Integer> keys = new ArrayList<>(rowNos);
        final int batch = 400;
        for (int i = 0; i < keys.size(); i += batch) {
            int end = Math.min(i + batch, keys.size());
            List<Integer> slice = keys.subList(i, end);
            String placeholders = String.join(",", java.util.Collections.nCopies(slice.size(), "?"));
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT RowNo, PeriodColNo, QtyValue FROM dbo.BN_DemandSummary "
                            + "WHERE QtyValue IS NOT NULL AND RowNo IN (" + placeholders + ")",
                    slice.toArray());
            for (Map<String, Object> row : rows) {
                map.put(row.get("RowNo") + "\t" + row.get("PeriodColNo"),
                        DemandSummaryQty.fromDb(row.get("QtyValue")));
            }
        }
        return map;
    }

    private Map<String, String> loadMcMapForRowNos(Set<Integer> rowNos) {
        Map<String, String> map = new LinkedHashMap<>();
        List<Integer> keys = new ArrayList<>(rowNos);
        final int batch = 400;
        for (int i = 0; i < keys.size(); i += batch) {
            int end = Math.min(i + batch, keys.size());
            List<Integer> slice = keys.subList(i, end);
            String placeholders = String.join(",", java.util.Collections.nCopies(slice.size(), "?"));
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT DISTINCT RowNo, PeriodGroup, Mc FROM dbo.BN_DemandSummary "
                            + "WHERE Mc IS NOT NULL AND LTRIM(RTRIM(Mc))<>'' AND RowNo IN (" + placeholders + ")",
                    slice.toArray());
            for (Map<String, Object> row : rows) {
                map.put(row.get("RowNo") + "\t" + string(row.get("PeriodGroup")), string(row.get("Mc")));
            }
        }
        return map;
    }

    void appendToWorkbook(SXSSFWorkbook wb, String sheetName, BnExportStyles styles,
                          ExportPayload payload, List<Map<String, Object>> baseRowsOverride,
                          boolean fastHeaderLayout) throws Exception {
        List<Map<String, Object>> rows = baseRowsOverride != null ? baseRowsOverride : payload.baseRows;
        Sheet sheet = wb.getSheet(sheetName);
        if (sheet != null) {
            wb.removeSheetAt(wb.getSheetIndex(sheet));
        }
        sheet = wb.createSheet(sheetName);
        int lastDataRow = DemandSummaryLayout.DATA_START_ROW - 1;
        if (fastHeaderLayout) {
            paintHeadersOnSheet(sheet, payload, styles);
        }
        int dataRow = DemandSummaryLayout.DATA_START_ROW;
        for (Map<String, Object> base : rows) {
            int rowNo = ((Number) base.get("RowNo")).intValue();
            BnSheetTheme.setRowHeight(sheet, dataRow, BnSheetTheme.RdDemand.DATA_HEIGHT);
            writeFixedRow(sheet, dataRow, base, payload.fixedCols, styles);
            writePeriodRow(sheet, dataRow, rowNo, payload.layout, payload.qtyByRowCol, payload.mcByRowGroup, styles);
            dataRow++;
            lastDataRow = dataRow - 1;
        }
        if (!fastHeaderLayout) {
            paintHeaders(wb, payload.layout, payload.fixedCols, payload.lastFixedCol,
                    payload.classifiedByCol, styles, lastDataRow);
        }
    }

    private static void paintHeadersOnSheet(Sheet sheet, ExportPayload payload, BnExportStyles styles) {
        BnSheetTheme.setRowHeight(sheet, DemandSummaryLayout.GROUP_ROW, BnSheetTheme.RdDemand.HEADER_HEIGHT);
        BnSheetTheme.setRowHeight(sheet, DemandSummaryLayout.HEADER_ROW, BnSheetTheme.RdDemand.HEADER_HEIGHT);
        for (DemandSummaryFixedColumns.FixedCol fc : payload.fixedCols) {
            BnExportCells.header(sheet, DemandSummaryLayout.GROUP_ROW, fc.col, "", styles.rdFixedHeader);
            BnExportCells.header(sheet, DemandSummaryLayout.HEADER_ROW, fc.col, fc.headerLabel,
                    styles.rdFixedHeader);
        }
        writeGroupRow(sheet, payload.layout, styles.groupHeader);
        for (DemandSummaryExportLayout.ExportCol ec : payload.layout) {
            if (ec.isGap()) {
                BnExportCells.header(sheet, DemandSummaryLayout.GROUP_ROW, ec.exportCol, "", styles.groupHeader);
                BnExportCells.header(sheet, DemandSummaryLayout.HEADER_ROW, ec.exportCol, "", styles.rdFixedHeader);
                continue;
            }
            if ("MONTH".equals(ec.kind)) {
                BnPeriodLayout.ClassifiedPeriod pc = payload.classifiedByCol.get(ec.exportCol);
                if (pc != null) {
                    writeMonthHeader(sheet, DemandSummaryLayout.HEADER_ROW, pc, styles);
                }
            } else if ("WEEK".equals(ec.kind)) {
                writeWeekHeader(sheet, DemandSummaryLayout.HEADER_ROW, ec.exportCol, ec.label, styles);
            } else if ("MC".equals(ec.kind) || "SKIP".equals(ec.kind)) {
                BnExportCells.header(sheet, DemandSummaryLayout.HEADER_ROW, ec.exportCol, ec.label,
                        styles.rdFixedHeader);
            }
        }
        applyDefaultFixedWidths(sheet, payload.lastFixedCol);
    }

    public static final class ExportPayload {
        public final List<Map<String, Object>> baseRows;
        public final List<DemandSummaryExportLayout.ExportCol> layout;
        public final List<DemandSummaryFixedColumns.FixedCol> fixedCols;
        public final int lastFixedCol;
        public final Map<Integer, BnPeriodLayout.ClassifiedPeriod> classifiedByCol;
        public final Map<String, BigDecimal> qtyByRowCol;
        public final Map<String, String> mcByRowGroup;

        ExportPayload(List<Map<String, Object>> baseRows,
                      List<DemandSummaryExportLayout.ExportCol> layout,
                      List<DemandSummaryFixedColumns.FixedCol> fixedCols,
                      int lastFixedCol,
                      Map<Integer, BnPeriodLayout.ClassifiedPeriod> classifiedByCol,
                      Map<String, BigDecimal> qtyByRowCol,
                      Map<String, String> mcByRowGroup) {
            this.baseRows = baseRows;
            this.layout = layout;
            this.fixedCols = fixedCols;
            this.lastFixedCol = lastFixedCol;
            this.classifiedByCol = classifiedByCol;
            this.qtyByRowCol = qtyByRowCol;
            this.mcByRowGroup = mcByRowGroup;
        }
    }

    private static final class PeriodColLabel implements BnPeriodLayout.ColLabel {
        private final int col;
        private final String label;

        PeriodColLabel(int col, String label) {
            this.col = col;
            this.label = label;
        }

        @Override
        public int getCol() {
            return col;
        }

        @Override
        public String getLabel() {
            return label;
        }
    }
}
