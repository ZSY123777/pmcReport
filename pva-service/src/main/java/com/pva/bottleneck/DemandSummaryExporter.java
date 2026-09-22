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
import java.util.List;
import java.util.Map;

/**
 * 需求汇总导出：表头配色对齐 RD 总需求；月份列写 Excel 日期 + mmm-yy（Sep-26）。
 * 表头须在 SXSSF flush 后写到底层 XSSF，否则大数据量导出时第 1/2 行底色会丢。
 */
public class DemandSummaryExporter {

    private final JdbcTemplate jdbcTemplate;

    public DemandSummaryExporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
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

    /** 第 1 行：每列都写分配类型（光学投产-DP / 瓶颈分配-物料 等），与原始模板一致不合并。 */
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
