package com.pva.proddemand;

import com.pva.excel.CellValues;
import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 在用户上传模版（或内置模版）上回填 DB 数据，保留表头颜色、框线、合并单元格与数字格式。
 */
public class PpTemplateExporter {

    private static final int BETA_HEADER_ROW = 1;
    private static final int BETA_DATA_START = 2;
    private static final int YIELD_HEADER_ROW = 3;
    private static final int YIELD_DATA_START = 4;
    private static final int DETAIL_DATA_START = 4;

    private static final int COL_PC = 5;
    private static final int COL_ITEM_BETA = 14;
    private static final int COL_ITEM_YIELD = 14;
    private static final int COL_PRIORITY_DETAIL = 15;
    private static final int COL_ITEM_DETAIL = 16;

    private static final Pattern CN_MONTH = Pattern.compile("^(\\d{1,2})\\s*月\\s*$");

    private final JdbcTemplate jdbc;

    public PpTemplateExporter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public byte[] fill(Path templateFile, String uploadUser, String versionNo) throws Exception {
        return fill(templateFile, uploadUser, versionNo, null);
    }

    public byte[] fill(Path templateFile, String uploadUser, String versionNo, String projectType)
            throws Exception {
        try (InputStream in = PvaExcelBytes.openExcelStream(templateFile);
             Workbook wb = WorkbookFactory.create(in);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            List<Sheet> projectSheets = detectProjectSheets(wb);
            Sheet yield = findSheet(wb, "良率", null);
            Sheet detail = findSheet(wb, "投产明细", "填写");
            for (Sheet ps : projectSheets) {
                String pt = cleanProjectType(ps.getSheetName());
                if (projectType != null && !projectType.isEmpty() && !projectType.equals(pt)) {
                    continue;
                }
                patchProjectSheet(ps, pt, uploadUser, versionNo);
            }
            if (yield != null && (projectType == null || projectType.isEmpty())) {
                patchYield(yield, uploadUser, versionNo);
            }
            if (detail != null && (projectType == null || projectType.isEmpty())) {
                patchDetail(detail, uploadUser, versionNo);
            }
            // 自动加投产明细差异对比 sheet（全量导出时）
            if (projectType == null || projectType.isEmpty()) {
                addDiffSheet(wb, uploadUser, versionNo);
            }
            removeAllAutoFilters(wb);
            wb.setForceFormulaRecalculation(true);
            wb.write(out);
            return stripAutoFilterFromZip(out.toByteArray());
        }
    }

    /** 在导出 Excel 末尾加「较上一版变动差异」sheet，自动对比库内上一版。 */
    private void addDiffSheet(Workbook wb, String user, String curVersion) {
        String prevVersion = findPrevVersion(user, curVersion);
        if (prevVersion == null) {
            return;
        }
        // 同版本内对比最新两批
        Map<String, Object> diff = new PpProdDetailDiff(jdbc).compute(user, curVersion, curVersion);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) diff.get("rows");
        @SuppressWarnings("unchecked")
        List<String> weeks = (List<String>) diff.get("weeks");

        String sheetName = "较上一版变动差异";
        int idx = wb.getSheetIndex(sheetName);
        if (idx >= 0) {
            wb.removeSheetAt(idx);
        }
        Sheet sheet = wb.createSheet(sheetName);

        org.apache.poi.ss.usermodel.CellStyle headerStyle = wb.createCellStyle();
        org.apache.poi.ss.usermodel.Font headerFont = wb.createFont();
        headerFont.setBold(true);
        headerStyle.setFont(headerFont);
        headerStyle.setFillForegroundColor(org.apache.poi.ss.usermodel.IndexedColors.GREY_25_PERCENT.getIndex());
        headerStyle.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        headerStyle.setBorderTop(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        headerStyle.setBorderBottom(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        headerStyle.setBorderLeft(org.apache.poi.ss.usermodel.BorderStyle.THIN);
        headerStyle.setBorderRight(org.apache.poi.ss.usermodel.BorderStyle.THIN);

        org.apache.poi.ss.usermodel.Font upFont = wb.createFont();
        upFont.setColor(org.apache.poi.ss.usermodel.IndexedColors.GREEN.getIndex());
        org.apache.poi.ss.usermodel.CellStyle upStyle = wb.createCellStyle();
        upStyle.setFont(upFont);
        org.apache.poi.ss.usermodel.Font downFont = wb.createFont();
        downFont.setColor(org.apache.poi.ss.usermodel.IndexedColors.RED.getIndex());
        org.apache.poi.ss.usermodel.CellStyle downStyle = wb.createCellStyle();
        downStyle.setFont(downFont);

        // 标题行
        Row titleRow = sheet.createRow(0);
        org.apache.poi.ss.usermodel.Cell titleCell = titleRow.createCell(0);
        titleCell.setCellValue("当前版本 " + curVersion + "  vs  对比版本 " + prevVersion
                + "  ·  变动 " + diff.get("totalChanged") + " 项  ·  净增减 " + diff.get("totalNet"));
        sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, weeks.size() + 4));

        // 表头
        Row h = sheet.createRow(1);
        String[] headers = {"PM", "项目名称", "Item"};
        for (int i = 0; i < headers.length; i++) {
            org.apache.poi.ss.usermodel.Cell c = h.createCell(i);
            c.setCellValue(headers[i]);
            c.setCellStyle(headerStyle);
        }
        for (int i = 0; i < weeks.size(); i++) {
            org.apache.poi.ss.usermodel.Cell c = h.createCell(headers.length + i);
            c.setCellValue(weeks.get(i));
            c.setCellStyle(headerStyle);
        }
        org.apache.poi.ss.usermodel.Cell netH = h.createCell(headers.length + weeks.size());
        netH.setCellValue("净差异");
        netH.setCellStyle(headerStyle);

        // 数据行
        int rowIdx = 2;
        for (Map<String, Object> r : rows) {
            Row row = sheet.createRow(rowIdx++);
            row.createCell(0).setCellValue(str(r.get("PM")));
            row.createCell(1).setCellValue(str(r.get("ProjectName")));
            row.createCell(2).setCellValue(str(r.get("Item")));
            @SuppressWarnings("unchecked")
            Map<String, BigDecimal> weekDiffs = (Map<String, BigDecimal>) r.get("weeks");
            for (int i = 0; i < weeks.size(); i++) {
                String wk = "W" + parseDate(weeks.get(i));
                BigDecimal d = weekDiffs.get(wk);
                org.apache.poi.ss.usermodel.Cell c = row.createCell(headers.length + i);
                if (d != null && d.compareTo(BigDecimal.ZERO) != 0) {
                    c.setCellValue(d.doubleValue());
                    if (d.compareTo(BigDecimal.ZERO) > 0) {
                        c.setCellStyle(upStyle);
                    } else {
                        c.setCellStyle(downStyle);
                    }
                }
            }
            BigDecimal net = (BigDecimal) r.get("netDiff");
            if (net != null && net.compareTo(BigDecimal.ZERO) != 0) {
                org.apache.poi.ss.usermodel.Cell c = row.createCell(headers.length + weeks.size());
                c.setCellValue(net.doubleValue());
                c.setCellStyle(net.compareTo(BigDecimal.ZERO) > 0 ? upStyle : downStyle);
            }
        }
        sheet.setColumnWidth(0, 2500);
        sheet.setColumnWidth(1, 6000);
        sheet.setColumnWidth(2, 3000);
    }

    /** 同版本内是否有上一批次（不同 UploadTime）。 */
    private String findPrevVersion(String user, String curVersion) {
        Integer cnt = jdbc.queryForObject(
                "SELECT COUNT(DISTINCT UploadTime) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?",
                Integer.class, user, curVersion);
        return (cnt != null && cnt >= 2) ? curVersion : null;
    }

    private static String parseDate(String label) {
        try {
            String[] parts = label.split("/");
            return parts[0] + "-" + (parts[1].length() < 2 ? "0" + parts[1] : parts[1]) + "-"
                    + (parts[2].length() < 2 ? "0" + parts[2] : parts[2]);
        } catch (Exception e) {
            return label;
        }
    }

    /** ZIP 后处理：直接从 sheet XML 删 <autoFilter> 元素，确保导出文件无筛选。 */
    private static byte[] stripAutoFilterFromZip(byte[] xlsxBytes) throws java.io.IOException {
        java.io.ByteArrayInputStream bin = new java.io.ByteArrayInputStream(xlsxBytes);
        java.io.ByteArrayOutputStream result = new java.io.ByteArrayOutputStream(xlsxBytes.length);
        try (java.util.zip.ZipInputStream zin = new java.util.zip.ZipInputStream(bin);
             java.util.zip.ZipOutputStream zout = new java.util.zip.ZipOutputStream(result)) {
            java.util.zip.ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                zout.putNextEntry(new java.util.zip.ZipEntry(entry.getName()));
                if (entry.getName().startsWith("xl/worksheets/sheet") && entry.getName().endsWith(".xml")) {
                    String xml = readAll(zin);
                    // 删 <autoFilter .../> 或 <autoFilter ...></autoFilter>
                    xml = xml.replaceAll("<autoFilter[^>]*/>", "");
                    xml = xml.replaceAll("<autoFilter[^>]*>.*?</autoFilter>", "");
                    zout.write(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } else {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        zout.write(buf, 0, n);
                    }
                }
                zout.closeEntry();
            }
        }
        return result.toByteArray();
    }

    private static String readAll(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        return bos.toString("UTF-8");
    }

    /** 清除所有 Sheet 的自动筛选，避免导出后打开只看到筛选后的行。 */
    private static void removeAllAutoFilters(Workbook wb) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet s = wb.getSheetAt(i);
            if (s instanceof org.apache.poi.xssf.usermodel.XSSFSheet) {
                try {
                    ((org.apache.poi.xssf.usermodel.XSSFSheet) s).getCTWorksheet().unsetAutoFilter();
                } catch (Exception ignored) {
                    // 没有 autoFilter 时忽略
                }
            }
            // 清除行隐藏状态（filter 会隐藏行）
            for (int r = 0; r <= s.getLastRowNum(); r++) {
                Row row = s.getRow(r);
                if (row != null && row.getZeroHeight()) {
                    row.setZeroHeight(false);
                }
            }
        }
    }

    /** 识别项目类型 Sheet（与导入一致）。 */
    private static List<Sheet> detectProjectSheets(Workbook wb) {
        List<Sheet> list = new java.util.ArrayList<>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name == null || isExcludedSheet(name)) {
                continue;
            }
            Sheet sheet = wb.getSheetAt(i);
            Row header = sheet.getRow(0);
            if (header == null) {
                continue;
            }
            int itemCol = findColumn(header, "Item", -1);
            if (itemCol >= 10 && itemCol <= 16) {
                list.add(sheet);
            }
        }
        return list;
    }

    private static boolean isExcludedSheet(String name) {
        String n = name.trim();
        return n.contains("良率")
                || n.contains("投产明细")
                || n.contains("总结")
                || n.contains("投产汇总")
                || n.contains("项目投产汇总")
                || n.contains("参考代码")
                || n.toLowerCase().startsWith("sheet")
                || n.toLowerCase().contains("moduleoutput");
    }

    private static String cleanProjectType(String sheetName) {
        if (sheetName == null) {
            return "Unknown";
        }
        String n = sheetName.trim().replace("项目", "").replaceAll("\\s+", "");
        return n.isEmpty() ? sheetName.trim() : n;
    }

    private void patchProjectSheet(Sheet sheet, String projectType, String user, String versionNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, Item, ItemSort, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, "
                        + "ProcessStage, ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, QtyValue "
                        + "FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=? AND ProjectType=? "
                        + "AND UploadTime=(SELECT MAX(UploadTime) FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=? AND ProjectType=?) "
                        + "ORDER BY RowNo, ItemSort, PeriodColNo", user, versionNo, projectType, user, versionNo, projectType);
        if (rows.isEmpty()) {
            return;
        }
        Map<Integer, Map<String, Object>> meta = new LinkedHashMap<>();
        Map<Integer, Map<Integer, BigDecimal>> byCol = new LinkedHashMap<>();
        Map<Integer, Map<LocalDate, BigDecimal>> weeks = new LinkedHashMap<>();
        int maxRowNo = 0;
        for (Map<String, Object> r : rows) {
            int rowNo = intVal(r.get("RowNo"));
            maxRowNo = Math.max(maxRowNo, rowNo);
            meta.putIfAbsent(rowNo, r);
            BigDecimal qty = dec(r.get("QtyValue"));
            if (qty == null) {
                continue;
            }
            int colNo = intVal(r.get("PeriodColNo"));
            byCol.computeIfAbsent(rowNo, k -> new HashMap<>()).put(colNo, qty);
            if (PpPeriodHeader.KIND_WEEK.equals(str(r.get("PeriodKind")))) {
                LocalDate d = toLocalDate(r.get("PeriodDate"));
                if (d != null) {
                    weeks.computeIfAbsent(rowNo, k -> new HashMap<>()).put(d, qty);
                }
            }
        }
        Map<String, Integer> headerCols = scanHeaderColumns(sheet, BETA_HEADER_ROW, COL_ITEM_BETA + 1);
        for (Map.Entry<Integer, Map<String, Object>> e : meta.entrySet()) {
            int rowNo = e.getKey();
            int excelRow = BETA_DATA_START + rowNo - 1;
            Map<String, Object> m = e.getValue();
            PpCellWriter.set(sheet, excelRow, COL_PC, m.get("PC"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 1, m.get("ProductFamily"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 2, m.get("PM"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 3, m.get("ProjectName"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 4, m.get("ProjectCode"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 5, m.get("BatchQty"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 6, m.get("LineType"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 7, m.get("ProcessStage"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 8, m.get("ProcessSub"));
            PpCellWriter.set(sheet, excelRow, COL_ITEM_BETA, m.get("Item"));
            Map<Integer, BigDecimal> cols = byCol.getOrDefault(rowNo, Collections.<Integer, BigDecimal>emptyMap());
            for (Map.Entry<Integer, BigDecimal> pe : cols.entrySet()) {
                PpCellWriter.set(sheet, excelRow, pe.getKey(), pe.getValue());
            }
            writeMonthAndYearTotals(sheet, excelRow, weeks.get(rowNo), headerCols);
        }
        int lastExcelRow = BETA_DATA_START + maxRowNo - 1;
        int lastCol = lastUsedCol(sheet, BETA_HEADER_ROW);
        PpCellWriter.clearRange(sheet, lastExcelRow + 1, Math.max(lastExcelRow + 1, sheet.getLastRowNum() + 1),
                COL_PC, lastCol);
    }

    private void patchYield(Sheet sheet, String user, String versionNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, "
                        + "ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub, Item, PeriodColNo, PeriodKind, "
                        + "PeriodDate, YieldValue FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=? "
                        + "AND UploadTime=(SELECT MAX(UploadTime) FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=?) "
                        + "ORDER BY RowNo, PeriodColNo", user, versionNo, user, versionNo);
        if (rows.isEmpty()) {
            return;
        }
        Map<Integer, Map<String, Object>> meta = new LinkedHashMap<>();
        Map<Integer, Map<Integer, BigDecimal>> byCol = new LinkedHashMap<>();
        int maxRowNo = 0;
        for (Map<String, Object> r : rows) {
            int rowNo = intVal(r.get("RowNo"));
            maxRowNo = Math.max(maxRowNo, rowNo);
            meta.putIfAbsent(rowNo, r);
            BigDecimal y = dec(r.get("YieldValue"));
            if (y == null) {
                continue;
            }
            byCol.computeIfAbsent(rowNo, k -> new HashMap<>()).put(intVal(r.get("PeriodColNo")), y);
        }
        for (Map.Entry<Integer, Map<String, Object>> e : meta.entrySet()) {
            int rowNo = e.getKey();
            int excelRow = YIELD_DATA_START + rowNo - 1;
            Map<String, Object> m = e.getValue();
            PpCellWriter.set(sheet, excelRow, 1, m.get("JoinColA"));
            PpCellWriter.set(sheet, excelRow, 2, m.get("JoinColB"));
            PpCellWriter.set(sheet, excelRow, 3, m.get("JoinColC"));
            PpCellWriter.set(sheet, excelRow, 4, m.get("JoinColD"));
            PpCellWriter.set(sheet, excelRow, COL_PC, m.get("PC"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 1, m.get("ProductFamily"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 2, m.get("PM"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 3, m.get("ProjectName"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 4, m.get("ProjectCode"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 5, m.get("BatchQty"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 6, m.get("LineType"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 7, m.get("ProcessStage"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 8, m.get("ProcessSub"));
            PpCellWriter.set(sheet, excelRow, COL_ITEM_YIELD, m.get("Item"));
            for (Map.Entry<Integer, BigDecimal> pe : byCol.getOrDefault(rowNo,
                    Collections.<Integer, BigDecimal>emptyMap()).entrySet()) {
                if (!isFormulaCell(sheet, excelRow, pe.getKey())) {
                    PpCellWriter.set(sheet, excelRow, pe.getKey(), pe.getValue());
                }
            }
        }
        int lastExcelRow = YIELD_DATA_START + maxRowNo - 1;
        PpCellWriter.clearRange(sheet, lastExcelRow + 1, Math.max(lastExcelRow + 50, sheet.getLastRowNum() + 1),
                1, lastUsedCol(sheet, YIELD_HEADER_ROW));
    }

    private void patchDetail(Sheet sheet, String user, String versionNo) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, "
                        + "ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub, PriorityLevel, Item, PeriodColNo, "
                        + "PeriodKind, PeriodDate, QtyValue FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "AND UploadTime=(SELECT MAX(UploadTime) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?) "
                        + "ORDER BY RowNo, PeriodColNo", user, versionNo, user, versionNo);
        if (rows.isEmpty()) {
            return;
        }
        Map<Integer, Map<String, Object>> meta = new LinkedHashMap<>();
        Map<Integer, Map<Integer, BigDecimal>> byCol = new LinkedHashMap<>();
        Map<Integer, Map<LocalDate, BigDecimal>> weeks = new LinkedHashMap<>();
        int maxRowNo = 0;
        for (Map<String, Object> r : rows) {
            int rowNo = intVal(r.get("RowNo"));
            maxRowNo = Math.max(maxRowNo, rowNo);
            meta.putIfAbsent(rowNo, r);
            BigDecimal qty = dec(r.get("QtyValue"));
            if (qty == null) {
                continue;
            }
            byCol.computeIfAbsent(rowNo, k -> new HashMap<>()).put(intVal(r.get("PeriodColNo")), qty);
            if (PpPeriodHeader.KIND_WEEK.equals(str(r.get("PeriodKind")))) {
                LocalDate d = toLocalDate(r.get("PeriodDate"));
                if (d != null) {
                    weeks.computeIfAbsent(rowNo, k -> new HashMap<>()).put(d, qty);
                }
            }
        }
        Map<String, Integer> headerCols = scanHeaderColumns(sheet, YIELD_HEADER_ROW, COL_ITEM_DETAIL + 1);
        for (Map.Entry<Integer, Map<String, Object>> e : meta.entrySet()) {
            int rowNo = e.getKey();
            int excelRow = DETAIL_DATA_START + rowNo - 1;
            Map<String, Object> m = e.getValue();
            PpCellWriter.set(sheet, excelRow, 1, m.get("JoinColA"));
            PpCellWriter.set(sheet, excelRow, 2, m.get("JoinColB"));
            PpCellWriter.set(sheet, excelRow, 3, m.get("JoinColC"));
            PpCellWriter.set(sheet, excelRow, 4, m.get("JoinColD"));
            PpCellWriter.set(sheet, excelRow, COL_PC, m.get("PC"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 1, m.get("ProductFamily"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 2, m.get("PM"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 3, m.get("ProjectName"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 4, m.get("ProjectCode"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 5, m.get("BatchQty"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 6, m.get("LineType"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 7, m.get("ProcessStage"));
            PpCellWriter.set(sheet, excelRow, COL_PC + 8, m.get("ProcessSub"));
            PpCellWriter.set(sheet, excelRow, COL_PRIORITY_DETAIL, m.get("PriorityLevel"));
            PpCellWriter.set(sheet, excelRow, COL_ITEM_DETAIL, m.get("Item"));
            for (Map.Entry<Integer, BigDecimal> pe : byCol.getOrDefault(rowNo,
                    Collections.<Integer, BigDecimal>emptyMap()).entrySet()) {
                PpCellWriter.set(sheet, excelRow, pe.getKey(), pe.getValue());
            }
            writeMonthAndYearTotals(sheet, excelRow, weeks.get(rowNo), headerCols);
        }
        int lastExcelRow = DETAIL_DATA_START + maxRowNo - 1;
        PpCellWriter.clearRange(sheet, lastExcelRow + 1, Math.max(lastExcelRow + 50, sheet.getLastRowNum() + 1),
                1, lastUsedCol(sheet, YIELD_HEADER_ROW));
    }

    private static void writeMonthAndYearTotals(Sheet sheet, int excelRow, Map<LocalDate, BigDecimal> weekMap,
                                                Map<String, Integer> headerCols) {
        if (weekMap == null || weekMap.isEmpty() || headerCols.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Integer> h : headerCols.entrySet()) {
            String label = h.getKey();
            Integer col = h.getValue();
            if (col == null) {
                continue;
            }
            java.util.regex.Matcher mm = CN_MONTH.matcher(label);
            if (mm.matches()) {
                int month = Integer.parseInt(mm.group(1));
                BigDecimal sum = sumMonth(weekMap, month);
                if (sum != null) {
                    PpCellWriter.set(sheet, excelRow, col, sum);
                }
                continue;
            }
            String lower = label.toLowerCase();
            if (lower.contains("total")) {
                Integer year = parseYearLabel(label);
                if (year != null) {
                    BigDecimal sum = sumYear(weekMap, year);
                    if (sum != null) {
                        PpCellWriter.set(sheet, excelRow, col, sum);
                    }
                }
            }
        }
    }

    private static Map<String, Integer> scanHeaderColumns(Sheet sheet, int headerRow1, int fromCol1) {
        Map<String, Integer> map = new LinkedHashMap<>();
        Row row = sheet.getRow(headerRow1 - 1);
        if (row == null) {
            return map;
        }
        int last = Math.min(row.getLastCellNum(), 160);
        for (int c = fromCol1 - 1; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell == null) {
                continue;
            }
            String text = headerText(cell);
            if (!text.isEmpty()) {
                map.put(text, c + 1);
            }
        }
        return map;
    }

    private static String headerText(Cell cell) {
        if (cell.getCellType() == CellType.NUMERIC
                && org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell)) {
            java.util.Date d = cell.getDateCellValue();
            if (d != null) {
                LocalDate ld = d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
                return PpPeriodHeader.formatWeekLabel(ld);
            }
        }
        return CellValues.rawCellText(cell).trim();
    }

    private static int lastUsedCol(Sheet sheet, int headerRow1) {
        Row row = sheet.getRow(headerRow1 - 1);
        if (row == null) {
            return 120;
        }
        return Math.max(row.getLastCellNum(), 80);
    }

    private static boolean isFormulaCell(Sheet sheet, int row1, int col1) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            return false;
        }
        Cell cell = row.getCell(col1 - 1);
        return cell != null && cell.getCellType() == CellType.FORMULA;
    }

    private static BigDecimal sumMonth(Map<LocalDate, BigDecimal> weeks, int month) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (Map.Entry<LocalDate, BigDecimal> e : weeks.entrySet()) {
            if (e.getKey().getMonthValue() == month && e.getValue() != null) {
                sum = sum.add(e.getValue());
                any = true;
            }
        }
        return any ? sum : null;
    }

    private static BigDecimal sumYear(Map<LocalDate, BigDecimal> weeks, int year) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (Map.Entry<LocalDate, BigDecimal> e : weeks.entrySet()) {
            if (e.getKey().getYear() == year && e.getValue() != null) {
                sum = sum.add(e.getValue());
                any = true;
            }
        }
        return any ? sum : null;
    }

    private static Integer parseYearLabel(String label) {
        String t = label.toLowerCase();
        if (t.contains("y26") || t.contains("2026")) {
            return 2026;
        }
        if (t.contains("y27") || t.contains("2027")) {
            return 2027;
        }
        for (int i = 0; i + 3 < label.length(); i++) {
            if (Character.isDigit(label.charAt(i))) {
                try {
                    return Integer.parseInt(label.substring(i, i + 4));
                } catch (NumberFormatException ignored) {
                    // continue
                }
            }
        }
        return null;
    }

    private static int findColumn(Row header, String name, int fallback) {
        if (header == null) {
            return fallback;
        }
        int limit = Math.min(header.getLastCellNum(), 160);
        for (int c = 0; c < limit; c++) {
            Cell cell = header.getCell(c);
            String t = cell == null ? "" : CellValues.rawCellText(cell).trim();
            if (name.equalsIgnoreCase(t)) {
                return c;
            }
        }
        return fallback;
    }

    private static Sheet findSheet(Workbook wb, String mustContain, String alsoContain) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name == null || !name.contains(mustContain)) {
                continue;
            }
            if (alsoContain != null && !name.contains(alsoContain)) {
                continue;
            }
            return wb.getSheetAt(i);
        }
        return null;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int intVal(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(str(o));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static BigDecimal dec(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
        }
        try {
            return new BigDecimal(str(o));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static LocalDate toLocalDate(Object o) {
        if (o instanceof Date) {
            return ((Date) o).toLocalDate();
        }
        if (o instanceof java.util.Date) {
            return ((java.util.Date) o).toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        }
        if (o instanceof LocalDate) {
            return (LocalDate) o;
        }
        return null;
    }
}
