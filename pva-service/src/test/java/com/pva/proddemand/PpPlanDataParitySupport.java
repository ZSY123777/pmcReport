package com.pva.proddemand;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** 上传 xlsx / 导出 xlsx 周期格快照，与库表对账。 */
final class PpPlanDataParitySupport {

    private PpPlanDataParitySupport() {
    }

    static final class CellKey {
        final int rowNo;
        final String item;
        final int periodColNo;
        final String pc;
        final String projectCode;

        CellKey(int rowNo, String item, int periodColNo, String pc, String projectCode) {
            this.rowNo = rowNo;
            this.item = item == null ? "" : item.trim();
            this.periodColNo = periodColNo;
            this.pc = pc == null ? "" : pc.trim();
            this.projectCode = projectCode == null ? "" : projectCode.trim();
        }

        static CellKey yield(int rowNo, String item, int periodColNo) {
            return new CellKey(rowNo, item, periodColNo, "", "");
        }

        static CellKey detail(int rowNo, String item, int periodColNo, String pc, String projectCode) {
            return new CellKey(rowNo, item, periodColNo, pc, projectCode);
        }

        String detailIdentity() {
            return pc + "|" + projectCode + "|" + item + "|" + periodColNo;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof CellKey)) {
                return false;
            }
            CellKey k = (CellKey) o;
            return rowNo == k.rowNo && periodColNo == k.periodColNo && item.equals(k.item)
                    && pc.equals(k.pc) && projectCode.equals(k.projectCode);
        }

        @Override
        public int hashCode() {
            return Objects.hash(rowNo, item, periodColNo, pc, projectCode);
        }
    }

    static Map<CellKey, BigDecimal> snapshotYield(Path xlsx, PpProdDemandImporter importer) throws Exception {
        try (InputStream in = com.pva.excel.PvaExcelBytes.openExcelStream(xlsx);
             Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = findSheet(wb, "良率", null);
            if (sheet == null) {
                throw new IllegalStateException("missing yield sheet");
            }
            Row header = sheet.getRow(2);
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
            java.util.List<PpPeriodHeader> periods = importer.readPeriodsPublic(header, layout.itemCol + 2);
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            Map<CellKey, BigDecimal> out = new LinkedHashMap<>();
            int rowNo = 0;
            int last = effectiveLastRow(sheet, layout);
            for (int r = 3; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String item = text(row, layout.itemCol, ev);
                if (item.isEmpty() && isRowBlank(row, layout, ev)) {
                    continue;
                }
                rowNo++;
                String pc = text(row, layout.pcCol, ev);
                String projectCode = text(row, layout.projectCodeCol, ev);
                for (PpPeriodHeader ph : periods) {
                    BigDecimal v = importer.yieldDecimalPublic(row, ph.colNo - 1, ev);
                    if (v != null) {
                        out.put(CellKey.detail(rowNo, item, ph.colNo, pc, projectCode), v);
                    }
                }
            }
            return out;
        }
    }

    static Map<CellKey, BigDecimal> snapshotDetail(Path xlsx, PpProdDemandImporter importer, boolean resolveMerge)
            throws Exception {
        try (InputStream in = com.pva.excel.PvaExcelBytes.openExcelStream(xlsx);
             Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = findSheet(wb, "投产明细", "填写");
            if (sheet == null) {
                throw new IllegalStateException("missing detail sheet");
            }
            Row header = sheet.getRow(2);
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
            if (!resolveMerge) {
                PpImportSheetPrep.prepareDataSheet(sheet, 2, 3, layout);
            }
            java.util.List<PpPeriodHeader> periods = importer.readPeriodsPublic(header, layout.itemCol + 1);
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            if (resolveMerge) {
                importer.bindMergeResolver(sheet);
            }
            Map<CellKey, BigDecimal> out = new LinkedHashMap<>();
            int rowNo = 0;
            int last = effectiveLastRow(sheet, layout);
            for (int r = 3; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String item = importer.textPublic(row, layout.itemCol, ev);
                if (item.isEmpty()
                        && importer.isRowBlankPublic(row, layout.blankScanFromCol0(), layout.blankScanToCol0(), ev)) {
                    continue;
                }
                rowNo++;
                String pc = importer.textPublic(row, layout.pcCol, ev);
                String projectCode = importer.textPublic(row, layout.projectCodeCol, ev);
                for (PpPeriodHeader ph : periods) {
                    BigDecimal v = importer.decimalPublic(row, ph.colNo - 1, ev);
                    if (v != null) {
                        out.put(CellKey.detail(rowNo, item, ph.colNo, pc, projectCode), normalize(v));
                    }
                }
            }
            if (resolveMerge) {
                importer.bindMergeResolver(null);
            }
            return out;
        }
    }

    static Map<String, BigDecimal> snapshotDetailByIdentity(Path xlsx, PpProdDemandImporter importer,
                                                          boolean exportMergedLayout) throws Exception {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (Map.Entry<CellKey, BigDecimal> e : snapshotDetail(xlsx, importer, exportMergedLayout).entrySet()) {
            out.put(e.getKey().detailIdentity(), e.getValue());
        }
        return out;
    }

    static Map<CellKey, BigDecimal> loadYieldFromDb(org.springframework.jdbc.core.JdbcTemplate jdbc,
                                                    String user, String version) {
        java.util.List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, Item, PeriodColNo, YieldValue AS Val, PC, ProjectCode FROM dbo.PP_Yield "
                        + "WHERE UploadUser=? AND VersionNo=? AND YieldValue IS NOT NULL",
                user, version);
        Map<CellKey, BigDecimal> out = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            int rowNo = ((Number) r.get("RowNo")).intValue();
            String item = String.valueOf(r.get("Item"));
            int col = ((Number) r.get("PeriodColNo")).intValue();
            String pc = r.get("PC") == null ? "" : String.valueOf(r.get("PC"));
            String projectCode = r.get("ProjectCode") == null ? "" : String.valueOf(r.get("ProjectCode"));
            out.put(CellKey.detail(rowNo, item, col, pc, projectCode), normalize((BigDecimal) r.get("Val")));
        }
        return out;
    }

    static Map<CellKey, BigDecimal> loadDetailFromDb(org.springframework.jdbc.core.JdbcTemplate jdbc,
                                                     String user, String version) {
        java.util.List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, Item, PeriodColNo, QtyValue AS Val, PC, ProjectCode FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=? AND QtyValue IS NOT NULL",
                user, version);
        Map<CellKey, BigDecimal> out = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            int rowNo = ((Number) r.get("RowNo")).intValue();
            String item = String.valueOf(r.get("Item"));
            int col = ((Number) r.get("PeriodColNo")).intValue();
            String pc = r.get("PC") == null ? "" : String.valueOf(r.get("PC"));
            String projectCode = r.get("ProjectCode") == null ? "" : String.valueOf(r.get("ProjectCode"));
            out.put(CellKey.detail(rowNo, item, col, pc, projectCode), normalize((BigDecimal) r.get("Val")));
        }
        return out;
    }

    static Map<String, BigDecimal> detailDbByIdentity(org.springframework.jdbc.core.JdbcTemplate jdbc,
                                                      String user, String version) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (Map.Entry<CellKey, BigDecimal> e : loadDetailFromDb(jdbc, user, version).entrySet()) {
            out.put(e.getKey().detailIdentity(), e.getValue());
        }
        return out;
    }

    static Map<String, BigDecimal> detailDbWeekByIdentity(org.springframework.jdbc.core.JdbcTemplate jdbc,
                                                          String user, String version) {
        java.util.List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT Item, PeriodColNo, QtyValue AS Val, PC, ProjectCode FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=? AND QtyValue IS NOT NULL AND PeriodDate IS NOT NULL",
                user, version);
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            String item = String.valueOf(r.get("Item"));
            int col = ((Number) r.get("PeriodColNo")).intValue();
            String pc = r.get("PC") == null ? "" : String.valueOf(r.get("PC"));
            String projectCode = r.get("ProjectCode") == null ? "" : String.valueOf(r.get("ProjectCode"));
            out.put(CellKey.detail(0, item, col, pc, projectCode).detailIdentity(),
                    normalize((BigDecimal) r.get("Val")));
        }
        return out;
    }

    static Map<String, BigDecimal> snapshotDetailWeekByIdentity(Path xlsx, PpProdDemandImporter importer,
                                                                boolean exportMergedLayout) throws Exception {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        try (InputStream in = com.pva.excel.PvaExcelBytes.openExcelStream(xlsx);
             Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = findSheet(wb, "投产明细", "填写");
            Row header = sheet.getRow(2);
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
            if (!exportMergedLayout) {
                PpImportSheetPrep.prepareDataSheet(sheet, 2, 3, layout);
            }
            java.util.List<PpPeriodHeader> periods = importer.readPeriodsPublic(header, layout.itemCol + 1);
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            if (exportMergedLayout) {
                importer.bindMergeResolver(sheet);
                ev.evaluateAll();
            }
            int last = effectiveLastRow(sheet, layout);
            for (int r = 3; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String item = importer.textPublic(row, layout.itemCol, ev);
                if (item.isEmpty()
                        && importer.isRowBlankPublic(row, layout.blankScanFromCol0(), layout.blankScanToCol0(), ev)) {
                    continue;
                }
                String pc = importer.textPublic(row, layout.pcCol, ev);
                String projectCode = importer.textPublic(row, layout.projectCodeCol, ev);
                for (PpPeriodHeader ph : periods) {
                    if (!PpPeriodHeader.KIND_WEEK.equals(ph.kind)) {
                        continue;
                    }
                    BigDecimal v = importer.decimalPublic(row, ph.colNo - 1, ev);
                    if (v != null) {
                        out.put(CellKey.detail(0, item, ph.colNo, pc, projectCode).detailIdentity(), normalize(v));
                    }
                }
            }
            if (exportMergedLayout) {
                importer.bindMergeResolver(null);
            }
        }
        return out;
    }

    static ParityReport compare(String label, Map<?, BigDecimal> expected, Map<?, BigDecimal> actual) {
        int missingInActual = 0;
        int extraInActual = 0;
        int valueDiff = 0;
        StringBuilder samples = new StringBuilder();
        int sampleCap = 12;
        for (Map.Entry<?, BigDecimal> e : expected.entrySet()) {
            BigDecimal a = actual.get(e.getKey());
            if (a == null) {
                missingInActual++;
                if (samples.length() < 4000 && missingInActual <= sampleCap) {
                    samples.append("  missing in ").append(label).append(": ").append(e.getKey())
                            .append(" upload/db=").append(e.getValue()).append('\n');
                }
            } else if (!close(e.getValue(), a)) {
                valueDiff++;
                if (samples.length() < 4000 && valueDiff <= sampleCap) {
                    samples.append("  diff ").append(label).append(": ").append(e.getKey())
                            .append(" left=").append(e.getValue()).append(" right=").append(a).append('\n');
                }
            }
        }
        for (Object k : actual.keySet()) {
            if (!expected.containsKey(k)) {
                extraInActual++;
            }
        }
        return new ParityReport(label, expected.size(), actual.size(), missingInActual, extraInActual, valueDiff,
                samples.toString());
    }

    static final class ParityReport {
        final String label;
        final int leftCount;
        final int rightCount;
        final int missingInRight;
        final int extraInRight;
        final int valueDiff;
        final String samples;

        ParityReport(String label, int leftCount, int rightCount, int missingInRight, int extraInRight, int valueDiff,
                     String samples) {
            this.label = label;
            this.leftCount = leftCount;
            this.rightCount = rightCount;
            this.missingInRight = missingInRight;
            this.extraInRight = extraInRight;
            this.valueDiff = valueDiff;
            this.samples = samples;
        }

        boolean ok(double maxMissingRatio, int maxValueDiff) {
            if (leftCount == 0) {
                return true;
            }
            double missRatio = (double) missingInRight / leftCount;
            return missRatio <= maxMissingRatio && valueDiff <= maxValueDiff;
        }

        @Override
        public String toString() {
            return label + " left=" + leftCount + " right=" + rightCount + " missingInRight=" + missingInRight
                    + " extraInRight=" + extraInRight + " valueDiff=" + valueDiff + "\n" + samples;
        }
    }

    private static BigDecimal normalize(BigDecimal v) {
        if (v == null) {
            return null;
        }
        return v.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    private static boolean close(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return a.subtract(b).abs().compareTo(new BigDecimal("0.0001")) <= 0;
    }

    private static Sheet findSheet(Workbook wb, String must, String also) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name != null && name.contains(must) && (also == null || name.contains(also))) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }

    private static int effectiveLastRow(Sheet sheet, PpSheetLayout layout) {
        int poiLast = sheet.getLastRowNum();
        int scan = Math.min(poiLast, 8000);
        int from = layout.blankScanFromCol0();
        int to = Math.max(layout.itemCol, layout.blankScanToCol0());
        for (int r = scan; r >= 0; r--) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = from; c <= to; c++) {
                if (!text(row, c, null).isEmpty()) {
                    return r;
                }
            }
        }
        return poiLast;
    }

    private static boolean isRowBlank(Row row, PpSheetLayout layout, FormulaEvaluator ev) {
        for (int c = layout.blankScanFromCol0(); c <= layout.blankScanToCol0(); c++) {
            if (!text(row, c, ev).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String text(Row row, int col0, FormulaEvaluator ev) {
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return "";
        }
        if (ev != null && cell.getCellType() == CellType.FORMULA) {
            try {
                CellValue cv = ev.evaluate(cell);
                if (cv != null) {
                    if (cv.getCellType() == CellType.NUMERIC) {
                        return BigDecimal.valueOf(cv.getNumberValue()).stripTrailingZeros().toPlainString();
                    }
                    if (cv.getCellType() == CellType.STRING) {
                        return cv.getStringValue() == null ? "" : cv.getStringValue().trim();
                    }
                }
            } catch (RuntimeException ignored) {
                // fall through
            }
        }
        return CellValues.rawCellText(cell).trim();
    }

    private static BigDecimal decimal(Row row, int col0, FormulaEvaluator ev) {
        Cell cell = row == null ? null : row.getCell(col0);
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA && ev != null) {
            try {
                CellValue cv = ev.evaluate(cell);
                if (cv != null && cv.getCellType() == CellType.NUMERIC) {
                    return BigDecimal.valueOf(cv.getNumberValue());
                }
            } catch (RuntimeException ignored) {
                // fall through
            }
        }
        if (type == CellType.NUMERIC && !DateUtil.isCellDateFormatted(cell)) {
            return BigDecimal.valueOf(cell.getNumericCellValue());
        }
        String t = CellValues.rawCellText(cell).trim();
        if (t.isEmpty() || "-".equals(t)) {
            return null;
        }
        try {
            return new BigDecimal(t.replace(",", ""));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
