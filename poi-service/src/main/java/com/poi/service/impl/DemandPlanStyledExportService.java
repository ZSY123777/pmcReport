package com.poi.service.impl;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 需求计划样式导出。
 * <ul>
 *   <li>无模板：第 1~6 行写切片说明，第 7 行表头，第 8 行起数据，并冻结首 7 行。</li>
 *   <li>有模板：默认保留第 1~10 行（切片器等）；默认第 10 行读表头做列匹配；默认从 <b>第 11 行起</b>写入数据（覆盖旧数据区）。</li>
 *   <li>模板填充的特例 sheet：根据你的要求，部分 sheet 的表头/数据起始行会被下调。</li>
 * </ul>
 */
@Service
public class DemandPlanStyledExportService {

    private static final Logger log = LoggerFactory.getLogger(DemandPlanStyledExportService.class);

    private static final Pattern WEEK_HEADER_PATTERN = Pattern.compile("^\\d{1,2}/\\d{1,2}$");
    /** 与前端 CHANGE_DATA_DATE_LABELS 一致：2026/1/1 */
    private static final Pattern WEEK_HEADER_PATTERN_FULL = Pattern.compile("^\\d{4}/\\d{1,2}/\\d{1,2}$");
    /** 表头展示 YY/M/D，如 26/1/1 */
    private static final Pattern WEEK_HEADER_PATTERN_SHORT_YEAR = Pattern.compile("^\\d{1,2}/\\d{1,2}/\\d{1,2}$");
    private static final Pattern MONTH_HEADER_PATTERN = Pattern.compile("^\\d{1,2}月$");
    /** 月度列 prop：2026/1 */
    private static final Pattern MONTH_KEY_PROP_PATTERN = Pattern.compile("^\\d{4}/\\d{1,2}$");

    /** 模板默认：前 10 行（Excel 行 1~10，下标 0~9）不写入 */
    private static final int DEFAULT_TEMPLATE_HEADER_ROW_INDEX = 9;  // 第 10 行：表头（由模板提供，只读匹配）
    private static final int DEFAULT_TEMPLATE_DATA_START_ROW_INDEX = 10; // 第 11 行起：数据（下标 10 -> Excel 第 11 行）

    /** 特例 sheet：表头 Excel 第 3 行（下标 2），数据从 Excel 第 4 行起（下标 3） */
    private static final Set<String> SPECIAL_TEMPLATE_SHEETS = new HashSet<>(Arrays.asList(
            "投产明细", "Beta~Ramp项目", "良率"
    ));

    private int templateHeaderRowIndex(String sheetName) {
        // 「总结」单独约定：表头在第 4 行（下标 3），数据从第 5 行（下标 4）起，避免与模板切片区/旧行错位导致“看不到数据”
        if ("总结".equals(sheetName)) {
            return 3; // Excel row 4
        }
        if (sheetName != null && SPECIAL_TEMPLATE_SHEETS.contains(sheetName)) {
            return 2; // Excel row 3
        }
        return DEFAULT_TEMPLATE_HEADER_ROW_INDEX;
    }

    private int templateDataStartRowIndex(String sheetName) {
        if ("总结".equals(sheetName)) {
            return 4; // Excel row 5
        }
        if ("Beta~Ramp项目".equals(sheetName)) {
            return 1; // Excel row 2
        }
        if (sheetName != null && SPECIAL_TEMPLATE_SHEETS.contains(sheetName)) {
            return 3; // Excel row 4
        }
        return DEFAULT_TEMPLATE_DATA_START_ROW_INDEX;
    }

    public byte[] exportWorkbook(List<Map<String, Object>> sheets, List<String> slicerLines, byte[] templateData) throws Exception {
        boolean templateMode = templateData != null && templateData.length > 0;
        try (Workbook workbook = templateMode
                ? WorkbookFactory.create(new ByteArrayInputStream(templateData))
                : new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Map<Short, CellStyle> headerStyleCache = new HashMap<>();
            Map<String, CellStyle> rgbStyleCache = new HashMap<>();
            CellStyle normalStyle = createNormalStyle(workbook, HorizontalAlignment.LEFT, null);
            CellStyle rightStyle = createNormalStyle(workbook, HorizontalAlignment.RIGHT, null);
            CellStyle rightRedStyle = createRightRedStyle(workbook);
            CellStyle yellowStyle = createNormalStyle(workbook, HorizontalAlignment.RIGHT, IndexedColors.LEMON_CHIFFON);

            for (Map<String, Object> sheetData : sheets) {
                String sheetName = str(sheetData.get("name"));
                if (sheetName.isEmpty()) continue;
                short headerColor = resolveHeaderColor(sheetName);
                CellStyle headerStyle = headerStyleCache.computeIfAbsent(headerColor, c -> createHeaderStyle(workbook, c));
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> columns = (List<Map<String, Object>>) sheetData.getOrDefault("columns", Collections.emptyList());
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> rows = (List<Map<String, Object>>) sheetData.getOrDefault("rows", Collections.emptyList());

                if (templateMode) {
                    Sheet sheet = findSheetByLogicalName(workbook, sheetName);
                    if (sheet == null) {
                        log.warn("模板中未找到与「{}」对应的工作表，已跳过填充", sheetName);
                        continue;
                    }
                    writeSheetTemplate(workbook, sheet, sheetName, columns, rows, normalStyle, rightStyle, rightRedStyle, rgbStyleCache);
                } else {
                    writeSheetGenerated(workbook, sheetName, columns, rows, slicerLines, headerStyle, normalStyle, rightStyle, rightRedStyle, yellowStyle, rgbStyleCache);
                }
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }

    /**
     * 与业务 Tab 名称一致匹配工作表（去空白、非法字符替换后仍与模板内名称 trim 后相等）。
     */
    private Sheet findSheetByLogicalName(Workbook wb, String logicalName) {
        String ln = normalizeSheetNameForMatch(logicalName);
        if (ln.isEmpty()) return null;

        // 可选：先尝试一个简单的 getSheet（可能匹配不到也没关系，后面会全量归一化匹配）
        String safe = sanitizeSheetName(ln);
        Sheet s = wb.getSheet(safe);
        if (s != null) return s;

        String want = ln;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sh = wb.getSheetAt(i);
            String n = sh.getSheetName();
            if (n == null) continue;
            String nn = normalizeSheetNameForMatch(n);
            if (nn.isEmpty()) continue;
            if (nn.equals(want) || nn.contains(want) || want.contains(nn)) {
                return sh;
            }
        }
        // 额外打印：方便定位 sheet 名字符差异（全角/半角/空格等）
        try {
            List<String> names = new ArrayList<>();
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sh = wb.getSheetAt(i);
                if (sh == null) continue;
                String nm = sh.getSheetName();
                names.add(i + ":" + (nm == null ? "" : nm));
            }
            log.warn("模板 sheet 名列表（用于匹配失败排查）logicalName='{}', normalized='{}', safe='{}' => {}", logicalName, want, safe, names);
        } catch (Exception ignore) {}
        return null;
    }

    private void writeSheetTemplate(Workbook wb, Sheet sheet, String sheetName,
                                    List<Map<String, Object>> columns, List<Map<String, Object>> rows,
                                    CellStyle normalStyle, CellStyle rightStyle, CellStyle rightRedStyle,
                                    Map<String, CellStyle> rgbStyleCache) {
        int colCount = columns.size();
        if (colCount == 0) return;

        // 模板中部分 sheet 可能没有完整表头文字，导出时强制按前端 columns 重写表头
        boolean forceWriteTemplateHeader =
                "总结".equals(sheetName) ||
                "投产汇总-周".equals(sheetName) ||
                "项目投产汇总-月度".equals(sheetName);
        int headerRowIndex = templateHeaderRowIndex(sheetName);
        int dataStartRowIndex = templateDataStartRowIndex(sheetName);
        log.info("模板填充 sheet={}, headerRow(excel)={}, dataStartRow(excel)={}, rows={}",
                sheetName, headerRowIndex + 1, dataStartRowIndex + 1, rows.size());

        Row headerRow = sheet.getRow(headerRowIndex);
        int[] colMap;
        if (forceWriteTemplateHeader) {
            if (headerRow == null) headerRow = sheet.createRow(headerRowIndex);
            short headerColor = resolveHeaderColor(sheetName);
            CellStyle summaryHeaderStyle = createHeaderStyle(wb, headerColor);
            colMap = new int[colCount];
            for (int i = 0; i < colCount; i++) {
                colMap[i] = i;
                Map<String, Object> col = columns.get(i);
                String label = str(col.get("label"));
                String prop = str(col.get("prop"));
                Cell hc = headerRow.getCell(i);
                if (hc == null) hc = headerRow.createCell(i);
                hc.setCellValue(label.isEmpty() ? prop : label);
                hc.setCellStyle(summaryHeaderStyle);
                int width = parseInt(col.get("width"), 88);
                sheet.setColumnWidth(i, Math.max(8, Math.min(60, width / 8)) * 256);
            }
        } else {
            int[] mapped = buildColumnMapping(sheet, headerRowIndex, headerRow, columns);
            colMap = mapped;
        }

        List<String> labels = new ArrayList<>();
        List<String> props = new ArrayList<>();
        for (Map<String, Object> col : columns) {
            labels.add(str(col.get("label")));
            props.add(str(col.get("prop")));
        }

        int maxColUsed = 0;
        for (int v : colMap) maxColUsed = Math.max(maxColUsed, v);
        int maxColClear = Math.max(maxColUsed, colCount + 8);

        // 模板兜底：导出涉及到的列统一取消隐藏，避免“数据已写入但看不到”
        unhideTemplateColumns(sheet, colMap, maxColClear);
        clearTemplateDataArea(sheet, dataStartRowIndex, maxColClear);

        Set<Integer> rightCols = new HashSet<>();
        for (int i = 0; i < labels.size(); i++) {
            String h = labels.get(i);
            String p = props.get(i);
            if (isWeekOrMonthColumnHeader(h, p)) {
                rightCols.add(i);
            }
        }

        Set<String> zeroBlankSheets = new HashSet<>(Arrays.asList("投产汇总-周", "项目投产汇总-月度", "总结"));

        for (int r = 0; r < rows.size(); r++) {
            Map<String, Object> data = rows.get(r);
            int excelRow = dataStartRowIndex + r;
            Row row = sheet.getRow(excelRow);
            if (row == null) row = sheet.createRow(excelRow);

            boolean inputReachRow = isInputReachRow(data);
            @SuppressWarnings("unchecked")
            Map<String, Object> cellBgMap = (Map<String, Object>) data.get("__cellBg");

            for (int ci = 0; ci < props.size(); ci++) {
                int sc = colMap[ci];
                if (sc < 0) continue;
                Cell cell = row.getCell(sc);
                if (cell == null) cell = row.createCell(sc);

                Object v = getCellData(data, props.get(ci));
                boolean right = rightCols.contains(ci);
                CellStyle style = right ? rightStyle : normalStyle;

                String propKey = props.get(ci);
                String hexBg = null;
                if (cellBgMap != null && propKey != null) {
                    Object hb = cellBgMap.get(propKey);
                    if (hb != null) hexBg = str(hb);
                }

                if (hexBg != null && hexBg.startsWith("#") && hexBg.length() >= 7 && wb instanceof XSSFWorkbook) {
                    style = getOrCreateRgbCellStyle((XSSFWorkbook) wb, rgbStyleCache, hexBg, right ? HorizontalAlignment.RIGHT : HorizontalAlignment.LEFT);
                } else if (right) {
                    double n = parseDouble(v);
                    if (zeroBlankSheets.contains(sheetName) && Double.compare(n, 0d) == 0) {
                        v = "";
                    }
                    style = rightStyle;
                }
                if (right && inputReachRow) {
                    v = ensurePercentText(v);
                    style = rightRedStyle;
                }

                cell.setCellStyle(style);
                setCellValue(cell, v);
            }
        }

        // 总结 tab：动态补齐单元格合并逻辑（前端 summaryIrrelevantSpanMethod）
        if ("总结".equals(sheetName)) {
            applySummaryIrrelevantMerges(sheet, colMap, props, rows, dataStartRowIndex);
        }

        // 投产明细 / Beta~Ramp：模板模式下也需要做“最多 3 行合并”的单元格合并
        if ("投产明细".equals(sheetName) || "Beta~Ramp项目".equals(sheetName)) {
            applyDetailMergesTemplate(sheet, rows, props, colMap, dataStartRowIndex);
        }

        // 投产汇总-周 / 项目投产汇总-月度：模板模式下确保表头有筛选下拉（AutoFilter）
        if ("投产汇总-周".equals(sheetName) || "项目投产汇总-月度".equals(sheetName)) {
            int firstRow = headerRowIndex;
            int lastRow = Math.max(headerRowIndex, dataStartRowIndex + rows.size() - 1);
            if (colCount > 0 && lastRow >= firstRow) {
                sheet.setAutoFilter(new CellRangeAddress(firstRow, lastRow, 0, colCount - 1));
            }
        }

        // 模板模式：保留模板冻结窗格与自动筛选；不覆盖表头与切片区
    }

    private void applyDetailMergesTemplate(Sheet sheet,
                                            List<Map<String, Object>> rows,
                                            List<String> props,
                                            int[] colMap,
                                            int dataStartRowIndex) {
        // 投产明细 & Beta~Ramp：PC~制程周期 9 列，按连续分组最多合并 3 行
        List<String> mergeProps = Arrays.asList("PC", "产品组", "PM", "项目名称", "项目代码", "厂区", "线别", "制程", "制程周期");
        Map<String, Integer> propIndex = new HashMap<>();
        for (int i = 0; i < props.size(); i++) propIndex.put(props.get(i), i);

        int i = 0;
        while (i < rows.size()) {
            String key = detailGroupKey(rows.get(i));
            int j = i + 1;
            while (j < rows.size() && j - i < 3 && detailGroupKey(rows.get(j)).equals(key)) j++;

            if (j - i > 1) {
                int excelFirstRow = dataStartRowIndex + i;
                int excelLastRow = dataStartRowIndex + (j - 1);
                for (String p : mergeProps) {
                    Integer pi = propIndex.get(p);
                    if (pi == null) continue;
                    int excelCol = (colMap != null && pi < colMap.length) ? colMap[pi] : -1;
                    if (excelCol < 0) continue;

                    removeMergedRegionsOverlapping(sheet, excelFirstRow, excelLastRow, excelCol, excelCol);
                    addMergedRegionSafe(sheet, excelFirstRow, excelLastRow, excelCol, excelCol);

                    // 清空占位单元格，避免合并区域外仍“看起来有值”
                    for (int rr = i + 1; rr < j; rr++) {
                        Row row = sheet.getRow(dataStartRowIndex + rr);
                        if (row == null) continue;
                        Cell c = row.getCell(excelCol);
                        if (c != null) c.setBlank();
                    }
                }
            }
            i = j;
        }
    }

    private void applySummaryIrrelevantMerges(Sheet sheet,
                                              int[] colMap,
                                              List<String> props,
                                              List<Map<String, Object>> rows,
                                              int dataStartRowIndex) {
        int productLinkExcelCol = -1;
        int procExcelCol = -1;
        for (int ci = 0; ci < props.size(); ci++) {
            String p = props.get(ci);
            if ("product_link".equals(p)) productLinkExcelCol = colMap[ci];
            if ("厂别+线别+制程".equals(p)) procExcelCol = colMap[ci];
        }
        if (productLinkExcelCol < 0 || procExcelCol < 0) return;

        int firstRow = dataStartRowIndex;
        int lastRow = dataStartRowIndex + Math.max(0, rows.size() - 1);

        // 清理模板内可能存在的“产品组/厂别+线别+制程”合并占位，避免与动态合并冲突
        removeMergedRegionsOverlapping(sheet, firstRow, lastRow, productLinkExcelCol, productLinkExcelCol);
        removeMergedRegionsOverlapping(sheet, firstRow, lastRow, procExcelCol, procExcelCol);

        // 1) 产品组：按连续 product_link 合并（非相干一段、相干一段）
        int r = 0;
        while (r < rows.size()) {
            String cur = str(rows.get(r).get("product_link"));
            int end = r + 1;
            while (end < rows.size() && Objects.equals(str(rows.get(end).get("product_link")), cur)) end++;
            if (end - r > 1) {
                addMergedRegionSafe(sheet, dataStartRowIndex + r, dataStartRowIndex + end - 1, productLinkExcelCol, productLinkExcelCol);
                for (int rr = r + 1; rr < end; rr++) {
                    Row row = sheet.getRow(dataStartRowIndex + rr);
                    if (row == null) continue;
                    Cell c = row.getCell(productLinkExcelCol);
                    if (c != null) c.setBlank();
                }
            }
            r = end;
        }

        // 2) 厂别+线别+制程：每 3 行合并（Plan/Real/input 达成）
        for (int i = 0; i < rows.size(); i += 3) {
            int rowspan = Math.min(3, rows.size() - i);
            if (rowspan > 1) {
                addMergedRegionSafe(sheet, dataStartRowIndex + i, dataStartRowIndex + i + rowspan - 1, procExcelCol, procExcelCol);
                for (int rr = i + 1; rr < i + rowspan; rr++) {
                    Row row = sheet.getRow(dataStartRowIndex + rr);
                    if (row == null) continue;
                    Cell c = row.getCell(procExcelCol);
                    if (c != null) c.setBlank();
                }
            }
        }
    }

    private void removeMergedRegionsOverlapping(Sheet sheet,
                                                int firstRow, int lastRow,
                                                int firstCol, int lastCol) {
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress ex = sheet.getMergedRegion(i);
            if (ex == null) continue;
            boolean rowOverlap = ex.getFirstRow() <= lastRow && ex.getLastRow() >= firstRow;
            boolean colOverlap = ex.getFirstColumn() <= lastCol && ex.getLastColumn() >= firstCol;
            if (rowOverlap && colOverlap) {
                try {
                    sheet.removeMergedRegion(i);
                } catch (Exception ignore) {
                    // 如果模板没有该接口/该区域不可移除，则继续
                }
            }
        }
    }

    private void addMergedRegionSafe(Sheet sheet,
                                       int firstRow, int lastRow,
                                       int firstCol, int lastCol) {
        // 保险：如果仍然存在重叠合并区域，则跳过
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress existing = sheet.getMergedRegion(i);
            if (existing == null) continue;
            boolean overlap = existing.getFirstRow() <= lastRow && existing.getLastRow() >= firstRow
                    && existing.getFirstColumn() <= lastCol && existing.getLastColumn() >= firstCol;
            if (overlap) return;
        }
        sheet.addMergedRegion(new CellRangeAddress(firstRow, lastRow, firstCol, lastCol));
    }

    private void clearTemplateDataArea(Sheet sheet, int dataStartRowIndex, int maxColIndex) {
        int last = sheet.getLastRowNum();
        for (int r = dataStartRowIndex; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            for (int c = 0; c <= maxColIndex; c++) {
                Cell cell = row.getCell(c);
                if (cell != null) {
                    cell.setBlank();
                    cell.removeCellComment();
                }
            }
        }
    }

    private void unhideTemplateColumns(Sheet sheet, int[] colMap, int maxColClear) {
        if (sheet == null) return;
        Set<Integer> cols = new HashSet<>();
        if (colMap != null) {
            for (int c : colMap) {
                if (c >= 0) cols.add(c);
            }
        }
        for (int c = 0; c <= Math.max(0, maxColClear); c++) {
            cols.add(c);
        }
        for (Integer c : cols) {
            if (c == null || c < 0) continue;
            if (sheet.isColumnHidden(c)) {
                sheet.setColumnHidden(c, false);
            }
        }
    }

    /**
     * 根据模板第 10 行表头，将业务列映射到列下标；无法匹配时按顺序占用列。
     */
    private int[] buildColumnMapping(Sheet sheet, int headerRowIndex, Row headerRow, List<Map<String, Object>> columns) {
        int n = columns.size();
        int[] map = new int[n];
        Arrays.fill(map, -1);
        if (headerRow == null) {
            for (int i = 0; i < n; i++) map[i] = i;
            return map;
        }

        int headerLast = Math.max(headerRow.getLastCellNum(), 0);
        Set<Integer> used = new HashSet<>();

        for (int i = 0; i < n; i++) {
            Map<String, Object> col = columns.get(i);
            String label = normHeader(str(col.get("label")));
            String prop = normHeader(str(col.get("prop")));
            int found = -1;
            for (int c = 0; c < headerLast; c++) {
                String hv = normHeader(getCellValueWithMerged(sheet, headerRowIndex, c));
                if (hv.isEmpty()) continue;
                if (hv.equals(label) || hv.equals(prop) || label.equals(hv) || prop.equals(hv)) {
                    found = c;
                    break;
                }
            }
            if (found >= 0) {
                map[i] = found;
                used.add(found);
            }
        }

        int next = 0;
        for (int i = 0; i < n; i++) {
            if (map[i] >= 0) continue;
            while (used.contains(next) && next < 512) next++;
            map[i] = next;
            used.add(next);
            next++;
        }
        return map;
    }

    private String getCellValueWithMerged(Sheet sheet, int rowIdx, int colIdx) {
        int r = rowIdx;
        int c = colIdx;
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.isInRange(rowIdx, colIdx)) {
                r = region.getFirstRow();
                c = region.getFirstColumn();
                break;
            }
        }
        Row row = sheet.getRow(r);
        if (row == null) return "";
        Cell cell = row.getCell(c);
        return cellToString(cell);
    }

    private String cellToString(Cell cell) {
        if (cell == null) return "";
        try {
            switch (cell.getCellType()) {
                case STRING:
                    return cell.getStringCellValue().trim();
                case NUMERIC:
                    if (DateUtil.isCellDateFormatted(cell)) {
                        return cell.getDateCellValue().toString();
                    }
                    return String.valueOf(cell.getNumericCellValue());
                case BOOLEAN:
                    return String.valueOf(cell.getBooleanCellValue());
                case FORMULA:
                    try {
                        return cell.getStringCellValue().trim();
                    } catch (Exception e) {
                        return String.valueOf(cell.getNumericCellValue());
                    }
                default:
                    return "";
            }
        } catch (Exception e) {
            return "";
        }
    }

    private String normHeader(String s) {
        if (s == null) return "";
        String t = s.trim().replace('\u3000', ' ');
        while (t.contains("  ")) t = t.replace("  ", " ");
        return t;
    }

    /** 周列：显示名常为 1/1 或 26/1/1，prop 为 2026/1/1；两者都要识别为右对齐数字列 */
    private boolean isWeekOrMonthColumnHeader(String label, String prop) {
        String[] cand = {normHeader(label), normHeader(prop)};
        for (String s : cand) {
            if (s.isEmpty()) continue;
            if (WEEK_HEADER_PATTERN.matcher(s).matches()) return true;
            if (WEEK_HEADER_PATTERN_FULL.matcher(s).matches()) return true;
            if (WEEK_HEADER_PATTERN_SHORT_YEAR.matcher(s).matches()) return true;
            if (MONTH_HEADER_PATTERN.matcher(s).matches()) return true;
            if (MONTH_KEY_PROP_PATTERN.matcher(s).matches()) return true;
        }
        return false;
    }

    /**
     * 反序列化后的行 Map 取单元格值：优先精确 key，再按 trim/全角斜杠 等与 prop 归一化匹配（避免周列 key 与前端略不一致时整列空）。
     */
    private Object getCellData(Map<String, Object> data, String prop) {
        if (data == null || prop == null) return null;
        if (data.containsKey(prop)) return data.get(prop);
        String want = normDateKey(prop);
        if (!want.isEmpty()) {
            for (Map.Entry<String, Object> e : data.entrySet()) {
                if (want.equals(normDateKey(e.getKey()))) return e.getValue();
            }
        }
        return null;
    }

    private String normDateKey(Object key) {
        if (key == null) return "";
        return normHeader(String.valueOf(key)).replace('／', '/');
    }

    private void writeSheetGenerated(Workbook wb, String sheetName, List<Map<String, Object>> columns, List<Map<String, Object>> rows,
                                     List<String> slicerLines, CellStyle headerStyle, CellStyle normalStyle, CellStyle rightStyle,
                                     CellStyle rightRedStyle, CellStyle yellowStyle,
                                     Map<String, CellStyle> rgbStyleCache) {
        String safeName = sanitizeSheetName(sheetName);
        Sheet sheet = wb.getSheet(safeName);
        if (sheet == null) sheet = wb.createSheet(safeName);
        int colCount = columns.size();

        Row headerRow = sheet.getRow(0);
        if (headerRow == null) headerRow = sheet.createRow(0);
        List<String> labels = new ArrayList<>();
        List<String> props = new ArrayList<>();
        for (int i = 0; i < columns.size(); i++) {
            Map<String, Object> col = columns.get(i);
            String label = str(col.get("label"));
            String prop = str(col.get("prop"));
            labels.add(label);
            props.add(prop);
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(label.isEmpty() ? prop : label);
            cell.setCellStyle(headerStyle);
            int width = parseInt(col.get("width"), 88);
            sheet.setColumnWidth(i, Math.max(8, Math.min(60, width / 8)) * 256);
        }

        Set<Integer> rightCols = new HashSet<>();
        for (int i = 0; i < labels.size(); i++) {
            if (isWeekOrMonthColumnHeader(labels.get(i), props.get(i))) {
                rightCols.add(i);
            }
            if ("__row_total".equals(props.get(i))) {
                rightCols.add(i);
            }
        }

        Set<String> zeroBlankSheets = new HashSet<>(Arrays.asList("投产汇总-周", "项目投产汇总-月度", "总结"));
        for (int r = 0; r < rows.size(); r++) {
            Map<String, Object> data = rows.get(r);
            Row row = sheet.getRow(r + 1);
            if (row == null) row = sheet.createRow(r + 1);
            boolean inputReachRow = isInputReachRow(data);
            for (int c = 0; c < props.size(); c++) {
                Cell cell = row.createCell(c);
                Object v = data.get(props.get(c));
                boolean right = rightCols.contains(c);
                CellStyle style = right ? rightStyle : normalStyle;
                @SuppressWarnings("unchecked")
                Map<String, Object> cellBgMap = (Map<String, Object>) data.get("__cellBg");
                String propKey = props.get(c);
                String hexBg = null;
                if (cellBgMap != null && propKey != null) {
                    Object hb = cellBgMap.get(propKey);
                    if (hb != null) hexBg = str(hb);
                }

                if (hexBg != null && hexBg.startsWith("#") && hexBg.length() >= 7 && wb instanceof XSSFWorkbook) {
                    style = getOrCreateRgbCellStyle((XSSFWorkbook) wb, rgbStyleCache, hexBg, right ? HorizontalAlignment.RIGHT : HorizontalAlignment.LEFT);
                } else if (right) {
                    if ("__row_total".equals(props.get(c)) && "-".equals(str(v))) {
                        style = rightStyle;
                    } else {
                        double n = parseDouble(v);
                        if (zeroBlankSheets.contains(sheetName) && Double.compare(n, 0d) == 0) {
                            v = "";
                        }
                        if (n > 0) style = yellowStyle;
                    }
                }
                if (right && inputReachRow && !"__row_total".equals(props.get(c))) {
                    v = ensurePercentText(v);
                    style = rightRedStyle;
                }

                cell.setCellStyle(style);
                setCellValue(cell, v);
            }
        }

        sheet.createFreezePane(0, 1);
        if (colCount > 0) {
            sheet.setAutoFilter(new CellRangeAddress(0, Math.max(0, rows.size()), 0, colCount - 1));
        }

        if ("投产明细".equals(sheetName) || "Beta~Ramp项目".equals(sheetName)) {
            applyDetailMerges(sheet, rows, props);
        }
    }

    private void applyDetailMerges(Sheet sheet, List<Map<String, Object>> rows, List<String> props) {
        List<String> mergeProps = Arrays.asList("PC", "产品组", "PM", "项目名称", "项目代码", "厂区", "线别", "制程", "制程周期");
        Map<String, Integer> propIndex = new HashMap<>();
        for (int i = 0; i < props.size(); i++) propIndex.put(props.get(i), i);
        int i = 0;
        while (i < rows.size()) {
            String key = detailGroupKey(rows.get(i));
            int j = i + 1;
            while (j < rows.size() && j - i < 3 && detailGroupKey(rows.get(j)).equals(key)) j++;
            if (j - i > 1) {
                for (String p : mergeProps) {
                    Integer c = propIndex.get(p);
                    if (c == null) continue;
                    sheet.addMergedRegion(new CellRangeAddress(i + 1, j, c, c));
                }
            }
            i = j;
        }
    }

    private String detailGroupKey(Map<String, Object> row) {
        return String.join("||",
                str(row.get("PC")),
                str(row.get("产品组")),
                str(row.get("PM")),
                str(row.get("项目名称")),
                str(row.get("项目代码")),
                str(row.get("厂区")),
                str(row.get("线别")),
                str(row.get("制程")),
                str(row.get("制程周期")));
    }

    private short resolveHeaderColor(String sheetName) {
        if ("Beta~Ramp项目".equals(sheetName)) return IndexedColors.LIGHT_GREEN.getIndex();
        if ("投产汇总-周".equals(sheetName) || "项目投产汇总-月度".equals(sheetName)) return IndexedColors.LIGHT_YELLOW.getIndex();
        // 总结表头：用更柔和的底色，避免过于艳丽
        if ("总结".equals(sheetName)) return IndexedColors.LAVENDER.getIndex();
        if ("良率".equals(sheetName)) return IndexedColors.LAVENDER.getIndex();
        return IndexedColors.PALE_BLUE.getIndex();
    }

    private CellStyle createHeaderStyle(Workbook wb, short bgColorIndex) {
        CellStyle style = wb.createCellStyle();
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setFillForegroundColor(bgColorIndex);
        Font f = wb.createFont();
        f.setBold(true);
        style.setFont(f);
        return style;
    }

    private CellStyle createNormalStyle(Workbook wb, HorizontalAlignment align, IndexedColors bg) {
        CellStyle style = wb.createCellStyle();
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setAlignment(align);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        if (bg != null) {
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            style.setFillForegroundColor(bg.getIndex());
        }
        return style;
    }

    private CellStyle createRightRedStyle(Workbook wb) {
        CellStyle style = createNormalStyle(wb, HorizontalAlignment.RIGHT, null);
        Font font = wb.createFont();
        font.setColor(IndexedColors.RED.getIndex());
        style.setFont(font);
        return style;
    }

    private void setCellValue(Cell cell, Object v) {
        if (v == null) {
            cell.setBlank();
            return;
        }
        if (v instanceof Number) {
            cell.setCellValue(((Number) v).doubleValue());
            return;
        }
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) {
            cell.setBlank();
            return;
        }
        try {
            String normalized = s.replace(",", "");
            double d = Double.parseDouble(normalized);
            cell.setCellValue(d);
        } catch (Exception ignore) {
            cell.setCellValue(s);
        }
    }

    private String sanitizeSheetName(String name) {
        if (name == null) return "Sheet";
        String t = name.trim();
        if (t.isEmpty()) return "Sheet";
        return t.replaceAll("[\\\\/?*\\[\\]:]", "_");
    }

    /**
     * 为“模板 sheet 名匹配”做归一化：去首尾空白、去内部空白差异、统一波浪号字符。
     */
    private String normalizeSheetNameForMatch(String name) {
        if (name == null) return "";
        String t = name.trim();
        // 去掉全角/不间断空格等
        t = t.replace('\u00A0', ' ').replace('\u3000', ' ');

        // “都去掉符号”：只保留中日韩、字母、数字，其它全部移除（包含 ~、-、空格、全角/半角符号等）
        return t.replaceAll("[^\\p{IsHan}\\p{IsAlphabetic}\\p{IsDigit}]+", "");
    }

    private int parseInt(Object v, int def) {
        try {
            return Integer.parseInt(String.valueOf(v));
        } catch (Exception e) {
            return def;
        }
    }

    private double parseDouble(Object v) {
        if (v == null) return 0d;
        try {
            return Double.parseDouble(String.valueOf(v).replace(",", "").trim());
        } catch (Exception e) {
            return 0d;
        }
    }

    private boolean isInputReachRow(Map<String, Object> row) {
        String rowType = str(row.get("rowType"));
        if (rowType.isEmpty()) rowType = str(row.get("RowType"));
        if (rowType.isEmpty()) rowType = str(row.get("行类型"));
        return "input 达成".equalsIgnoreCase(rowType) || "input达成".equalsIgnoreCase(rowType);
    }

    private Object ensurePercentText(Object v) {
        String s = str(v);
        if (s.isEmpty()) return "";
        if (s.endsWith("%")) return s;
        return s + "%";
    }

    private CellStyle getOrCreateRgbCellStyle(XSSFWorkbook wb, Map<String, CellStyle> cache,
                                              String hex, HorizontalAlignment align) {
        String key = hex + "|" + align.name();
        return cache.computeIfAbsent(key, k -> {
            XSSFCellStyle st = wb.createCellStyle();
            st.setBorderTop(BorderStyle.THIN);
            st.setBorderBottom(BorderStyle.THIN);
            st.setBorderLeft(BorderStyle.THIN);
            st.setBorderRight(BorderStyle.THIN);
            st.setAlignment(align);
            st.setVerticalAlignment(VerticalAlignment.CENTER);
            byte[] rgb = parseHexRgb(hex);
            if (rgb != null) {
                st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                st.setFillForegroundColor(new XSSFColor(rgb, null));
            }
            return st;
        });
    }

    private static byte[] parseHexRgb(String hex) {
        if (hex == null || hex.length() < 7 || !hex.startsWith("#")) return null;
        try {
            int r = Integer.parseInt(hex.substring(1, 3), 16);
            int g = Integer.parseInt(hex.substring(3, 5), 16);
            int b = Integer.parseInt(hex.substring(5, 7), 16);
            return new byte[]{(byte) r, (byte) g, (byte) b};
        } catch (Exception e) {
            return null;
        }
    }

    private String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }
}
