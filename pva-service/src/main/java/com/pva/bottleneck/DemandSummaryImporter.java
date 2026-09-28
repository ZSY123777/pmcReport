package com.pva.bottleneck;



import org.apache.poi.ss.usermodel.Cell;

import org.apache.poi.ss.usermodel.FormulaEvaluator;

import org.apache.poi.ss.usermodel.Row;

import org.apache.poi.ss.usermodel.Sheet;

import org.apache.poi.ss.usermodel.Workbook;

import org.apache.poi.ss.usermodel.WorkbookFactory;

import org.springframework.jdbc.core.JdbcTemplate;



import java.io.InputStream;

import java.sql.Timestamp;

import java.time.LocalDateTime;

import java.util.ArrayList;

import java.util.HashMap;

import java.util.HashSet;

import java.util.LinkedHashMap;

import java.util.List;

import java.util.Map;

import java.util.Set;



/**

 * 需求汇总导入：固定列按第 2 行表头识别（兼容有无「大替代组优先级」）+ 期间列展开。

 * 每次导入 TRUNCATE 全表后写入。

 */

public class DemandSummaryImporter {



    private static final int NV = java.sql.Types.NVARCHAR;

    private static final int INT = java.sql.Types.INTEGER;



    private final JdbcTemplate jdbcTemplate;



    public DemandSummaryImporter(JdbcTemplate jdbcTemplate) {

        this.jdbcTemplate = jdbcTemplate;

    }



    public Map<String, Object> importWorkbook(InputStream in, String uploadUser) throws Exception {

        Timestamp now = Timestamp.valueOf(LocalDateTime.now());

        try (Workbook wb = WorkbookFactory.create(in)) {

            Sheet sheet = resolveDemandSummarySheet(wb);
            if (sheet == null) {
                throw new IllegalArgumentException("未找到 Sheet「" + DemandSummaryLayout.SHEET_NAME + "」"
                        + "（或旧名「" + DemandSummaryLayout.LEGACY_SHEET_NAME + "」）");
            }
            String sheetLabel = sheet.getSheetName();

            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();

            jdbcTemplate.execute("TRUNCATE TABLE dbo.BN_DemandSummary");

            jdbcTemplate.execute("TRUNCATE TABLE dbo.BN_DemandSummary_Column");

            int rows = importSheet(sheet, uploadUser, now, ev);

            Map<String, Object> out = new LinkedHashMap<String, Object>();

            out.put("sheet", sheetLabel);

            out.put("table", "BN_DemandSummary");

            out.put("importedRows", rows);

            out.put("uploadTime", now);

            return out;

        }

    }



    private int importSheet(Sheet sheet, String user, Timestamp now, FormulaEvaluator ev) {

        Row groupRow = sheet.getRow(DemandSummaryLayout.GROUP_ROW - 1);

        Row header = sheet.getRow(DemandSummaryLayout.HEADER_ROW - 1);

        DemandSummaryFixedLayout fixed = DemandSummaryFixedLayout.parse(header, ev);

        DemandSummaryFixedColumns.RowHeaderLabels headerLabels =
                DemandSummaryFixedColumns.RowHeaderLabels.read(header, ev);

        List<DemandSummaryFixedColumns.FixedCol> fixedCols =
                DemandSummaryFixedColumns.fromLayout(fixed, headerLabels);

        Set<Integer> colsWithQty = scanColsWithQty(sheet, fixed.firstPeriodCol, fixed.colBomMaterialNo, ev);

        PeriodLayout layout = readPeriodLayout(sheet, groupRow, header, fixed, ev, colsWithQty);

        saveColumnMeta(layout.columns, fixedCols);

        BnBulkInserter bulk = new BnBulkInserter(jdbcTemplate, "BN_DemandSummary",

                new String[]{

                        "AuxFormula", "ProjectListName", "ProjectGroup", "MaterialType", "ModelName", "ProjectCode",

                        "ProcessOrPcba", "PcbaEvbVer", "TopPn", "ParentPn", "BomMaterialNo", "VersionRev", "OwnerName",

                        "PartType", "Description", "QtyBom", "ScrapRate", "Supplier", "Remark", "AltGroup", "Priority",

                        "MaterialPhase", "AltGroupLargePriority", "AltGroupLarge", "DemandUsage", "Mc", "PeriodGroup",

                        "PeriodLabel", "PeriodColNo", "QtyValue", "RowNo", "UploadUser"

                },

                BnBulkInserter.mix(NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV, NV,

                        NV, NV, NV, NV, NV, NV, NV, NV, INT, NV, INT, NV));

        int count = 0;

        int rowNo = 0;

        Map<String, String> mcByRowGroup = new HashMap<String, String>();

        for (int r = DemandSummaryLayout.DATA_START_ROW; r <= sheet.getLastRowNum() + 1; r++) {

            Row row = sheet.getRow(r - 1);

            if (isEmptyRow(row, fixed.colBomMaterialNo)) {

                continue;

            }

            rowNo++;

            Object[] fixedVals = readFixed(row, fixed, ev);

            for (PeriodCol pc : layout.periods) {

                String val = DemandSummaryRawCell.rawText(row, pc.col, ev);

                if (DemandSummaryRawCell.isEmptyQty(val)) {

                    continue;

                }

                String mcKey = rowNo + "\t" + pc.group;

                String mc = mcByRowGroup.get(mcKey);

                if (mc == null) {

                    int mcCol = layout.mcColForGroup(pc.group);

                    mc = mcCol > 0 ? DemandSummaryRawCell.rawText(row, mcCol, ev) : null;

                    if (mc == null) {

                        mc = "";

                    }

                    mcByRowGroup.put(mcKey, mc);

                }

                bulk.add(fixedVals[0], fixedVals[1], fixedVals[2], fixedVals[3], fixedVals[4], fixedVals[5],

                        fixedVals[6], fixedVals[7], fixedVals[8], fixedVals[9], fixedVals[10], fixedVals[11],

                        fixedVals[12], fixedVals[13], fixedVals[14], fixedVals[15], fixedVals[16], fixedVals[17],

                        fixedVals[18], fixedVals[19], fixedVals[20], fixedVals[21], fixedVals[22], fixedVals[23],

                        fixedVals[24], mc, pc.group, pc.label, pc.col, val, rowNo, user);

                count++;

            }

        }

        bulk.finish();

        return count;

    }



    private static Object[] readFixed(Row row, DemandSummaryFixedLayout fixed, FormulaEvaluator ev) {

        return new Object[]{

                DemandSummaryRawCell.rawText(row, fixed.colAuxFormula, ev),

                DemandSummaryRawCell.rawText(row, fixed.colProjectListName, ev),

                DemandSummaryRawCell.rawText(row, fixed.colProjectGroup, ev),

                DemandSummaryRawCell.rawText(row, fixed.colMaterialType, ev),

                DemandSummaryRawCell.rawText(row, fixed.colModelName, ev),

                DemandSummaryRawCell.rawText(row, fixed.colProjectCode, ev),

                DemandSummaryRawCell.rawText(row, fixed.colProcessOrPcba, ev),

                DemandSummaryRawCell.rawText(row, fixed.colPcbaEvbVer, ev),

                DemandSummaryRawCell.rawText(row, fixed.colTopPn, ev),

                DemandSummaryRawCell.rawText(row, fixed.colParentPn, ev),

                DemandSummaryRawCell.rawText(row, fixed.colBomMaterialNo, ev),

                DemandSummaryRawCell.rawText(row, fixed.colVersionRev, ev),

                DemandSummaryRawCell.rawText(row, fixed.colOwnerName, ev),

                DemandSummaryRawCell.rawText(row, fixed.colPartType, ev),

                DemandSummaryRawCell.rawText(row, fixed.colDescription, ev),

                DemandSummaryRawCell.rawText(row, fixed.colQtyBom, ev),

                DemandSummaryRawCell.rawText(row, fixed.colScrapRate, ev),

                DemandSummaryRawCell.rawText(row, fixed.colSupplier, ev),

                DemandSummaryRawCell.rawText(row, fixed.colRemark, ev),

                DemandSummaryRawCell.rawText(row, fixed.colAltGroup, ev),

                DemandSummaryRawCell.rawText(row, fixed.colPriority, ev),

                DemandSummaryRawCell.rawText(row, fixed.colMaterialPhase, ev),

                DemandSummaryRawCell.rawText(row, fixed.colAltGroupLargePriority, ev),

                DemandSummaryRawCell.rawText(row, fixed.colAltGroupLarge, ev),

                DemandSummaryRawCell.rawText(row, fixed.colDemandUsage, ev)

        };

    }



    static String headerText(Row row, int col, FormulaEvaluator ev) {

        String raw = DemandSummaryRawCell.rawText(row, col, ev);

        return raw == null ? "" : raw.trim();

    }



    private void saveColumnMeta(List<ColumnMeta> columns, List<DemandSummaryFixedColumns.FixedCol> fixedCols) {

        for (DemandSummaryFixedColumns.FixedCol fc : fixedCols) {

            jdbcTemplate.update(

                    "INSERT INTO dbo.BN_DemandSummary_Column(PeriodColNo, PeriodGroup, PeriodLabel, ColKind) "

                            + "VALUES (?,?,?,?)",

                    fc.col, fc.fieldKey, fc.headerLabel, "FIXED");

        }

        for (ColumnMeta cm : columns) {

            jdbcTemplate.update(

                    "INSERT INTO dbo.BN_DemandSummary_Column(PeriodColNo, PeriodGroup, PeriodLabel, ColKind) "

                            + "VALUES (?,?,?,?)",

                    cm.col, cm.group, cm.label, cm.kind);

        }

    }



    private PeriodLayout readPeriodLayout(Sheet sheet, Row groupRow, Row header, DemandSummaryFixedLayout fixed,

                                          FormulaEvaluator ev, Set<Integer> colsWithQty) {

        Map<String, Integer> mcColByGroup = new HashMap<String, Integer>();

        List<PeriodCol> periods = new ArrayList<PeriodCol>();

        List<ColumnMeta> columns = new ArrayList<ColumnMeta>();

        String carryGroup = "";

        int colNo = 0;

        for (int c = fixed.firstPeriodCol; c <= DemandSummaryLayout.MAX_PERIOD_COL; c++) {

            String group = headerText(groupRow, c, ev);

            if (!group.isEmpty()) {

                carryGroup = group;

            }

            String activeGroup = carryGroup;

            Cell cell = header.getCell(c - 1);

            String label = BnPeriodUtil.importLabel(cell);

            if (label.isEmpty()) {

                label = BnPeriodUtil.importRangeLabel(headerText(header, c, ev));

            }

            if (label.isEmpty()) {

                continue;

            }

            String normalized = normalizeHeader(label);

            if ("NA".equalsIgnoreCase(normalized)) {

                continue;

            }

            if (isMcHeader(label)) {

                if (!activeGroup.isEmpty()) {

                    mcColByGroup.put(activeGroup, c);

                }

                columns.add(new ColumnMeta(c, activeGroup, label, "MC"));

                continue;

            }

            if (skipPeriodHeader(activeGroup, label)) {

                columns.add(new ColumnMeta(c, activeGroup, label, "SKIP"));

                continue;

            }

            if (!BnPeriodUtil.isRecognizedPeriodLabel(label) && !colsWithQty.contains(c)) {

                continue;

            }

            colNo++;

            String kind = BnPeriodUtil.isMonthLabel(label) ? "MONTH" : "WEEK";

            columns.add(new ColumnMeta(c, activeGroup, label, kind));

            periods.add(new PeriodCol(c, colNo, activeGroup, label));

        }

        return new PeriodLayout(periods, mcColByGroup, columns);

    }



    private static Set<Integer> scanColsWithQty(Sheet sheet, int firstPeriodCol, int bomCol, FormulaEvaluator ev) {

        Set<Integer> cols = new HashSet<Integer>();

        for (int r = DemandSummaryLayout.DATA_START_ROW; r <= sheet.getLastRowNum() + 1; r++) {

            Row row = sheet.getRow(r - 1);

            if (isEmptyRow(row, bomCol)) {

                continue;

            }

            for (int c = firstPeriodCol; c <= DemandSummaryLayout.MAX_PERIOD_COL; c++) {

                String val = DemandSummaryRawCell.rawText(row, c, ev);

                if (!DemandSummaryRawCell.isEmptyQty(val)) {

                    cols.add(c);

                }

            }

        }

        return cols;

    }



    private static boolean isMcHeader(String label) {

        return "MC".equalsIgnoreCase(normalizeHeader(label));

    }



    private static boolean skipPeriodHeader(String group, String label) {

        String n = normalizeHeader(label);

        if (n.isEmpty()) {

            return true;

        }

        if (group == null || group.isEmpty()) {

            return true;

        }

        if ("NA".equalsIgnoreCase(n)) {

            return true;

        }

        if (n.contains("6个月总需求") || n.contains("六个月总需求")) {

            return true;

        }

        if ("总需求".equals(n) || "差异".equals(n)) {

            return true;

        }

        if (n.contains("周》") || n.contains("瓶颈物料》")) {

            return true;

        }

        return false;

    }



    private static String normalizeHeader(String label) {

        return DemandSummaryFixedLayout.normalizeHeaderLabel(label);

    }



    private static boolean isEmptyRow(Row row, int bomCol) {

        if (row == null) {

            return true;

        }

        String bom = DemandSummaryRawCell.rawText(row, bomCol, null);

        return bom == null || bom.trim().isEmpty();

    }



    private static final class ColumnMeta {

        final int col;

        final String group;

        final String label;

        final String kind;



        ColumnMeta(int col, String group, String label, String kind) {

            this.col = col;

            this.group = group;

            this.label = label;

            this.kind = kind;

        }

    }



    private static final class PeriodLayout {

        final List<PeriodCol> periods;

        final Map<String, Integer> mcColByGroup;

        final List<ColumnMeta> columns;



        PeriodLayout(List<PeriodCol> periods, Map<String, Integer> mcColByGroup, List<ColumnMeta> columns) {

            this.periods = periods;

            this.mcColByGroup = mcColByGroup;

            this.columns = columns;

        }



        int mcColForGroup(String group) {

            Integer col = mcColByGroup.get(group);

            return col == null ? 0 : col;

        }

    }



    private static final class PeriodCol {

        final int col;

        final int colNo;

        final String group;

        final String label;



        PeriodCol(int col, int colNo, String group, String label) {

            this.col = col;

            this.colNo = colNo;

            this.group = group;

            this.label = label;

        }

    }

    private static Sheet resolveDemandSummarySheet(Workbook wb) {
        Sheet sheet = wb.getSheet(DemandSummaryLayout.SHEET_NAME);
        if (sheet == null) {
            sheet = wb.getSheet(DemandSummaryLayout.LEGACY_SHEET_NAME);
        }
        return sheet;
    }

}


