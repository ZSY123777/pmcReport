package com.poi.arriveplanfill;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从「瓶颈+订单看板」按「项目」五件套拆分：
 * <ul>
 *   <li>「到料计划-整」：成套整行堆叠（公式落成值；合并格摊平）</li>
 *   <li>「到料计划-非整」：非整套按原行号保留</li>
 *   <li>「到料计划」：按成套展开料号×周值（替代组统一，空则 AA+序号）</li>
 * </ul>
 */
@Slf4j
@Service
public class ArrivePlanFillService {

    static final String SOURCE_SHEET = "瓶颈+订单看板";
    static final String OUT_SHEET_FULL = "到料计划-整";
    static final String OUT_SHEET_REMAINDER = "到料计划-非整";
    static final String OUT_SHEET_NARROW = "到料计划";

    static final String ITEM_ARRIVE = "到料计划";
    static final String HDR_PN = "料号";
    static final String HDR_ALT = "替代组";

    /** 成套项目顺序（compact 后精确匹配） */
    static final String[] SUITE_ITEMS = {
            "量产需求",
            "研发需求",
            "到料计划",
            "库存缺口",
            "订单缺口"
    };
    static final int SUITE_SIZE = SUITE_ITEMS.length;

    /** 已知项目标签 = 成套五项；其它（空、0、#N/A、客户需求等）在成套续行时一律当空，继续并入 */
    private static final Set<String> KNOWN_ITEM_LABELS =
            Collections.unmodifiableSet(new HashSet<>(Arrays.asList(SUITE_ITEMS)));

    private static final Pattern WEEK_RANGE = Pattern.compile(
            "(\\d{1,2})/(\\d{1,2})\\s*[-~～–—`]\\s*(\\d{1,2})/(\\d{1,2})");
    private static final Pattern MONTH_CN = Pattern.compile(
            "^(?:(\\d{2,4})年)?([1-9]|1[0-2])月份?$");
    private static final Pattern MONTH_ABB = Pattern.compile(
            "^(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)-\\d{1,2}$",
            Pattern.CASE_INSENSITIVE);

    private static final DataFormatter FORMATTER = new DataFormatter(Locale.ROOT);

    public ResponseEntity<byte[]> processAndDownload(MultipartFile file) throws Exception {
        validateExcel(file);
        long t0 = System.nanoTime();

        byte[] outputBytes;
        ExpandStats stats;
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(file.getBytes()))) {
            stats = expandArrivePlanSheet(wb);
            try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                wb.write(bos);
                outputBytes = bos.toByteArray();
            }
        }

        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;
        stats.elapsedMs = elapsedMs;

        String downloadName = buildProcessedName(file.getOriginalFilename());
        String encodedName = URLEncoder.encode(downloadName, StandardCharsets.UTF_8.name()).replace("+", "%20");

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.add("Content-Disposition",
                "attachment; filename=\"" + encodedName + "\"; filename*=UTF-8''" + encodedName);
        headers.add("X-Alt-Group-Count", String.valueOf(stats.suiteCount));
        headers.add("X-Output-Row-Count", String.valueOf(stats.narrowRows));
        headers.add("X-Output-Row-Count-2", String.valueOf(stats.remainderRows));
        headers.add("X-Stacked-Row-Count", String.valueOf(stats.stackedRows));
        headers.add("X-Week-Col-Count", String.valueOf(stats.weekColCount));
        headers.add("X-Process-Ms", String.valueOf(elapsedMs));
        headers.add("Access-Control-Expose-Headers",
                "Content-Disposition, X-Alt-Group-Count, X-Output-Row-Count, X-Output-Row-Count-2, "
                        + "X-Stacked-Row-Count, X-Week-Col-Count, X-Process-Ms");

        log.info("到料计划拆分完成: file={}, suites={}, stacked={}, narrow={}, remainder={}, weeks={}, {}ms",
                file.getOriginalFilename(), stats.suiteCount, stats.stackedRows,
                stats.narrowRows, stats.remainderRows, stats.weekColCount, elapsedMs);
        return ResponseEntity.ok().headers(headers).body(outputBytes);
    }

    ExpandStats expandArrivePlanSheet(Workbook wb) {
        Sheet source = findSheet(wb, SOURCE_SHEET);
        if (source == null) {
            throw new IllegalArgumentException("未找到 sheet「" + SOURCE_SHEET + "」");
        }

        HeaderLayout layout = resolveHeaderLayout(source);
        int dataStart = Math.max(layout.headerRow, layout.weekHeaderRow) + 1;
        int maxCol = resolveMaxCol(source, layout);

        BoardRow[] rows = loadBoardRows(source, layout, maxCol);
        List<int[]> suites = findSuites(rows, dataStart);

        // 兼容旧名清理
        removeSheetIfExists(wb, OUT_SHEET_FULL);
        removeSheetIfExists(wb, OUT_SHEET_REMAINDER);
        removeSheetIfExists(wb, OUT_SHEET_NARROW);
        removeSheetIfExists(wb, "到料计划2");

        writeStackedSuitesSheet(wb, source, rows, dataStart, suites, maxCol);
        writeRemainderSheet(wb, source, rows, suites, maxCol);
        int narrowRows = writeNarrowArrivePlanSheet(wb, rows, layout, suites);

        Set<Integer> suiteRows = suiteRowSet(suites);
        ExpandStats stats = new ExpandStats();
        stats.suiteCount = suites.size();
        stats.stackedRows = countSuiteRows(suites);
        stats.narrowRows = narrowRows;
        stats.remainderRows = countRemainderDataRows(rows, dataStart, suiteRows);
        stats.weekColCount = layout.periodCols.size();
        stats.groupCount = stats.suiteCount;
        stats.outputRows = stats.narrowRows;
        stats.outputRowsNoAlt = stats.remainderRows;
        return stats;
    }

    BoardRow[] loadBoardRows(Sheet sheet, HeaderLayout layout, int maxCol) {
        int last = sheet.getLastRowNum();
        BoardRow[] rows = new BoardRow[last + 1];
        for (int r = 0; r <= last; r++) {
            Row poiRow = sheet.getRow(r);
            if (poiRow == null) {
                continue;
            }
            BoardRow br = new BoardRow();
            br.rowIndex = r;
            br.height = poiRow.getHeight();
            br.cells = new ResolvedCell[maxCol + 1];
            for (int c = 0; c <= maxCol; c++) {
                br.cells[c] = resolveCell(sheet, r, c);
            }
            if (layout.itemCol >= 0 && layout.itemCol <= maxCol && br.cells[layout.itemCol] != null) {
                br.item = normalizeItemLabel(br.cells[layout.itemCol].text);
            }
            if (layout.altCol >= 0 && layout.altCol <= maxCol && br.cells[layout.altCol] != null) {
                br.altGroup = safeTrim(br.cells[layout.altCol].text);
            }
            if (layout.pnCol >= 0 && layout.pnCol <= maxCol && br.cells[layout.pnCol] != null) {
                br.partNo = normalizePn(br.cells[layout.pnCol].text);
            }
            rows[r] = br;
        }
        return rows;
    }

    private ResolvedCell resolveCell(Sheet sheet, int rowIdx, int colIdx) {
        CellRangeAddress merge = findMerge(sheet, rowIdx, colIdx);
        int valueRow = rowIdx;
        int valueCol = colIdx;
        if (merge != null) {
            valueRow = merge.getFirstRow();
            valueCol = merge.getFirstColumn();
        }
        Cell valueCell = getCell(sheet, valueRow, valueCol);
        Cell styleCell = getCell(sheet, rowIdx, colIdx);
        if (styleCell == null) {
            styleCell = valueCell;
        }
        if (valueCell == null && styleCell == null) {
            return null;
        }
        ResolvedCell rc = new ResolvedCell();
        rc.valueCell = valueCell;
        rc.styleCell = styleCell;
        if (valueCell != null) {
            String text = FORMATTER.formatCellValue(valueCell);
            rc.text = text == null ? "" : text.trim();
            rc.hasValue = !rc.text.isEmpty()
                    || valueCell.getCellType() == CellType.NUMERIC
                    || valueCell.getCellType() == CellType.BOOLEAN
                    || valueCell.getCellType() == CellType.FORMULA;
        } else {
            rc.text = "";
            rc.hasValue = false;
        }
        return rc;
    }

    private CellRangeAddress findMerge(Sheet sheet, int rowIdx, int colIdx) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.isInRange(rowIdx, colIdx)) {
                return region;
            }
        }
        return null;
    }

    private static Cell getCell(Sheet sheet, int rowIdx, int colIdx) {
        Row row = sheet.getRow(rowIdx);
        return row == null ? null : row.getCell(colIdx);
    }

    private int resolveMaxCol(Sheet sheet, HeaderLayout layout) {
        int max = 0;
        for (int r = 0; r <= Math.min(sheet.getLastRowNum(), layout.headerRow + 3); r++) {
            Row row = sheet.getRow(r);
            if (row != null && row.getLastCellNum() > max) {
                max = row.getLastCellNum();
            }
        }
        int dataStart = Math.max(layout.headerRow, layout.weekHeaderRow) + 1;
        int probeEnd = Math.min(sheet.getLastRowNum(), dataStart + 40);
        for (int r = dataStart; r <= probeEnd; r++) {
            Row row = sheet.getRow(r);
            if (row != null && row.getLastCellNum() > max) {
                max = row.getLastCellNum();
            }
        }
        return Math.max(max - 1, Math.max(layout.itemCol, Math.max(layout.altCol, layout.pnCol)));
    }

    HeaderLayout resolveHeaderLayout(Sheet sheet) {
        int maxProbe = Math.min(sheet.getLastRowNum(), 12);
        HeaderLayout best = null;
        int bestScore = -1;
        for (int r = 0; r <= maxProbe; r++) {
            HeaderLayout cand = tryParseHeaderRow(sheet, r);
            if (cand == null) {
                continue;
            }
            int score = (cand.itemCol >= 0 ? 20 : 0)
                    + (cand.pnCol >= 0 ? 5 : 0)
                    + (cand.altCol >= 0 ? 5 : 0)
                    + cand.periodCols.size();
            if (score > bestScore) {
                bestScore = score;
                best = cand;
            }
        }
        if (best == null || best.itemCol < 0) {
            throw new IllegalArgumentException("未能识别表头：需含「项目」列");
        }
        return best;
    }

    private HeaderLayout tryParseHeaderRow(Sheet sheet, int hdrRow) {
        Row row = sheet.getRow(hdrRow);
        if (row == null) {
            return null;
        }
        int last = Math.max(row.getLastCellNum(), 80);
        HeaderLayout layout = new HeaderLayout();
        layout.headerRow = hdrRow;
        layout.weekHeaderRow = hdrRow;

        for (int c = 0; c <= last; c++) {
            String raw = cellText(sheet, hdrRow, c);
            String norm = compact(raw);
            if (norm.isEmpty()) {
                continue;
            }
            if (layout.pnCol < 0 && isPnHeader(norm)) {
                layout.pnCol = c;
            } else if (layout.altCol < 0 && ("替代组".equals(norm) || "AlternateGroup".equalsIgnoreCase(norm))) {
                layout.altCol = c;
            } else if (layout.itemCol < 0 && ("项目".equals(norm) || "项目名称".equals(norm))) {
                layout.itemCol = c;
            }
        }

        Map<Integer, String> periodByCol = new LinkedHashMap<>();
        collectPeriodHeadersOnRow(sheet, hdrRow, last, periodByCol);
        if (hdrRow + 1 <= sheet.getLastRowNum()) {
            Row next = sheet.getRow(hdrRow + 1);
            if (next != null) {
                int nextLast = Math.max(next.getLastCellNum(), last);
                int before = periodByCol.size();
                collectPeriodHeadersOnRow(sheet, hdrRow + 1, nextLast, periodByCol);
                if (periodByCol.size() > before) {
                    layout.weekHeaderRow = hdrRow + 1;
                }
            }
        }
        for (Map.Entry<Integer, String> e : periodByCol.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .toList()) {
            layout.periodCols.add(e.getKey());
            layout.periodHeaders.add(e.getValue());
        }
        return layout.itemCol < 0 ? null : layout;
    }

    private void collectPeriodHeadersOnRow(Sheet sheet, int rowIdx, int lastCol, Map<Integer, String> periodByCol) {
        for (int c = 0; c <= lastCol; c++) {
            if (periodByCol.containsKey(c)) {
                continue;
            }
            String raw = cellText(sheet, rowIdx, c);
            if (!isDateRelatedHeader(raw)) {
                continue;
            }
            periodByCol.put(c, raw.trim());
        }
    }

    private static boolean isPnHeader(String norm) {
        return "物料号".equals(norm)
                || "料号".equals(norm)
                || "BOM料号".equalsIgnoreCase(norm)
                || "PN".equalsIgnoreCase(norm);
    }

    List<int[]> findSuites(BoardRow[] rows, int dataStart) {
        List<int[]> suites = new ArrayList<>();
        int last = rows.length - 1;
        int r = dataStart;
        while (r <= last - SUITE_SIZE + 1) {
            if (matchesSuite(rows, r)) {
                int end = extendSuiteWithEmptyItemRows(rows, r + SUITE_SIZE - 1, last);
                suites.add(new int[]{r, end});
                r = end + 1;
            } else {
                r++;
            }
        }
        return suites;
    }

    private boolean matchesSuite(BoardRow[] rows, int startRow) {
        for (int i = 0; i < SUITE_SIZE; i++) {
            BoardRow br = rows[startRow + i];
            String item = br == null ? "" : normalizeItemLabel(br.item);
            if (!SUITE_ITEMS[i].equals(item)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 五件套末行之后：项目为空（或非已知项目标签）的行并入本套；
     * 遇到下一个已知项目标签或表尾停止。
     * <p>红底空单元格、公式落成 0/#N/A 等不能当「新项目」打断成套。
     */
    private int extendSuiteWithEmptyItemRows(BoardRow[] rows, int suiteLastRow, int last) {
        int end = suiteLastRow;
        for (int r = suiteLastRow + 1; r <= last; r++) {
            if (!isContinuableEmptyItem(rows, r)) {
                break;
            }
            end = r;
        }
        return end;
    }

    private static boolean isContinuableEmptyItem(BoardRow[] rows, int rowIdx) {
        if (rowIdx < 0 || rowIdx >= rows.length || rows[rowIdx] == null) {
            return true;
        }
        String item = normalizeItemLabel(rows[rowIdx].item);
        if (item.isEmpty()) {
            return true;
        }
        // 只有明确的项目标签才结束续行；「0」「#N/A」等继续并入本套
        return !KNOWN_ITEM_LABELS.contains(item);
    }

    private static String normalizeItemLabel(String raw) {
        if (raw == null) {
            return "";
        }
        return compact(raw)
                .replace("\u00A0", "")
                .replace("\u200B", "")
                .replace("\uFEFF", "");
    }

    private static int countSuiteRows(List<int[]> suites) {
        int n = 0;
        for (int[] suite : suites) {
            n += suite[1] - suite[0] + 1;
        }
        return n;
    }

    private void writeStackedSuitesSheet(Workbook wb, Sheet source, BoardRow[] rows,
                                         int dataStart, List<int[]> suites, int maxCol) {
        Sheet out = wb.createSheet(OUT_SHEET_FULL);
        int destRow = 0;
        for (int r = 0; r < dataStart; r++) {
            writeBoardRowAsValues(rows, r, out, destRow++, maxCol);
        }
        copyColumnWidths(source, out, maxCol);
        copyMergedRegionsInRange(source, out, 0, dataStart - 1, 0);
        for (int[] suite : suites) {
            for (int r = suite[0]; r <= suite[1]; r++) {
                writeBoardRowAsValues(rows, r, out, destRow++, maxCol);
            }
        }
    }

    /**
     * 「到料计划-非整」：非整套行按顺序写出；连续空行压缩为 1 行空行（不再保原行号）。
     */
    private void writeRemainderSheet(Workbook wb, Sheet source, BoardRow[] rows,
                                     List<int[]> suites, int maxCol) {
        Sheet out = wb.createSheet(OUT_SHEET_REMAINDER);
        Set<Integer> suiteRows = suiteRowSet(suites);
        copyColumnWidths(source, out, maxCol);

        int dest = 0;
        boolean pendingEmpty = false;
        for (int r = 0; r < rows.length; r++) {
            if (suiteRows.contains(r)) {
                // 成套行已进「整」：在非整里视作间隔，可触发空行压缩
                if (dest > 0) {
                    pendingEmpty = true;
                }
                continue;
            }
            if (isBoardRowEmpty(rows[r])) {
                if (dest > 0) {
                    pendingEmpty = true;
                }
                continue;
            }
            if (pendingEmpty) {
                // 数据块之间只留一行空行
                out.createRow(dest);
                dest++;
                pendingEmpty = false;
            }
            writeBoardRowAsValues(rows, r, out, dest, maxCol);
            dest++;
        }
    }

    /** 无业务内容的行（整行空 / 仅空白） */
    private static boolean isBoardRowEmpty(BoardRow br) {
        if (br == null) {
            return true;
        }
        if ((br.item != null && !br.item.isEmpty() && KNOWN_ITEM_LABELS.contains(br.item))
                || (br.partNo != null && !br.partNo.isEmpty())
                || (br.altGroup != null && !br.altGroup.isEmpty())) {
            return false;
        }
        if (br.cells == null) {
            return true;
        }
        for (ResolvedCell rc : br.cells) {
            if (rc != null && rc.hasValue && rc.text != null && !rc.text.trim().isEmpty()) {
                // 纯 0 / #N/A / - 不算“有内容的数据行”，避免周列残留打断压缩
                String t = rc.text.trim();
                if ("0".equals(t) || "0.0".equals(t) || "-".equals(t) || "—".equals(t)
                        || t.startsWith("#")) {
                    continue;
                }
                return false;
            }
        }
        return true;
    }

    /**
     * 按成套生成窄表「到料计划」：料号 | 替代组 | 周/月列（取自套内「到料计划」行的值）。
     */
    int writeNarrowArrivePlanSheet(Workbook wb, BoardRow[] rows, HeaderLayout layout, List<int[]> suites) {
        Sheet out = wb.createSheet(OUT_SHEET_NARROW);
        Row hdr = out.createRow(0);
        hdr.createCell(0).setCellValue(HDR_PN);
        hdr.createCell(1).setCellValue(HDR_ALT);
        for (int i = 0; i < layout.periodHeaders.size(); i++) {
            hdr.createCell(i + 2).setCellValue(layout.periodHeaders.get(i));
        }

        int outR = 1;
        int aaSeq = 1;
        for (int[] suite : suites) {
            String alt = unifyAltGroup(rows, suite);
            if (alt.isEmpty()) {
                alt = "AA" + aaSeq++;
            }
            Set<String> partNos = collectPartNos(rows, suite);
            double[] weeks = readArriveWeekValues(rows, suite, layout);
            if (partNos.isEmpty() || weeks == null) {
                continue;
            }
            for (String pn : partNos) {
                Row row = out.createRow(outR++);
                row.createCell(0).setCellValue(pn);
                row.createCell(1).setCellValue(alt);
                for (int i = 0; i < weeks.length; i++) {
                    row.createCell(i + 2).setCellValue(weeks[i]);
                }
            }
        }

        out.setColumnWidth(0, 14 * 256);
        out.setColumnWidth(1, 10 * 256);
        for (int i = 0; i < layout.periodHeaders.size(); i++) {
            out.setColumnWidth(i + 2, 12 * 256);
        }
        return outR - 1;
    }

    /** 套内替代组：取第一个非空；已解析合并，故续行也应带上 */
    private String unifyAltGroup(BoardRow[] rows, int[] suite) {
        for (int r = suite[0]; r <= suite[1]; r++) {
            BoardRow br = rows[r];
            if (br == null) {
                continue;
            }
            if (br.altGroup != null && !br.altGroup.isEmpty()) {
                return br.altGroup;
            }
        }
        return "";
    }

    private Set<String> collectPartNos(BoardRow[] rows, int[] suite) {
        Set<String> set = new LinkedHashSet<>();
        for (int r = suite[0]; r <= suite[1]; r++) {
            BoardRow br = rows[r];
            if (br == null || br.partNo == null || br.partNo.isEmpty()) {
                continue;
            }
            set.add(br.partNo);
        }
        return set;
    }

    private double[] readArriveWeekValues(BoardRow[] rows, int[] suite, HeaderLayout layout) {
        if (layout.periodCols.isEmpty()) {
            return new double[0];
        }
        for (int r = suite[0]; r <= suite[1]; r++) {
            BoardRow br = rows[r];
            if (br == null || !ITEM_ARRIVE.equals(br.item)) {
                continue;
            }
            double[] weeks = new double[layout.periodCols.size()];
            for (int i = 0; i < layout.periodCols.size(); i++) {
                int col = layout.periodCols.get(i);
                weeks[i] = cellNumberFromResolved(br, col);
            }
            return weeks;
        }
        return null;
    }

    private double cellNumberFromResolved(BoardRow br, int col) {
        if (br.cells == null || col < 0 || col >= br.cells.length || br.cells[col] == null) {
            return 0d;
        }
        Cell cell = br.cells[col].valueCell;
        if (cell == null) {
            return parseNumber(br.cells[col].text);
        }
        try {
            CellType type = cell.getCellType();
            if (type == CellType.FORMULA) {
                type = cell.getCachedFormulaResultType();
            }
            if (type == CellType.NUMERIC) {
                return cell.getNumericCellValue();
            }
            return parseNumber(FORMATTER.formatCellValue(cell));
        } catch (Exception e) {
            return parseNumber(br.cells[col].text);
        }
    }

    /** 写出解析后的值（公式只落缓存结果，不写公式） */
    private void writeBoardRowAsValues(BoardRow[] rows, int srcIdx, Sheet dest, int destRowIdx, int maxCol) {
        if (srcIdx < 0 || srcIdx >= rows.length || rows[srcIdx] == null) {
            return;
        }
        BoardRow br = rows[srcIdx];
        Row destRow = dest.getRow(destRowIdx);
        if (destRow == null) {
            destRow = dest.createRow(destRowIdx);
        }
        destRow.setHeight(br.height);
        if (br.cells == null) {
            return;
        }
        for (int c = 0; c <= maxCol && c < br.cells.length; c++) {
            ResolvedCell rc = br.cells[c];
            if (rc == null || (rc.valueCell == null && rc.styleCell == null)) {
                continue;
            }
            Cell destCell = destRow.getCell(c);
            if (destCell == null) {
                destCell = destRow.createCell(c);
            }
            if (rc.valueCell != null) {
                copyCellAsValue(rc.valueCell, destCell);
            }
            if (rc.styleCell != null) {
                try {
                    CellStyle style = rc.styleCell.getCellStyle();
                    if (style != null) {
                        destCell.setCellStyle(style);
                    }
                } catch (Exception ignored) {
                    // ignore
                }
            }
        }
    }

    /** 公式 → 缓存值；其它类型原样拷值 */
    static void copyCellAsValue(Cell src, Cell dest) {
        if (src == null || dest == null) {
            return;
        }
        CellType type = src.getCellType();
        if (type == CellType.FORMULA) {
            try {
                type = src.getCachedFormulaResultType();
            } catch (Exception e) {
                dest.setCellValue(FORMATTER.formatCellValue(src));
                return;
            }
        }
        switch (type) {
            case NUMERIC:
                dest.setCellValue(src.getNumericCellValue());
                break;
            case STRING:
                dest.setCellValue(src.getStringCellValue());
                break;
            case BOOLEAN:
                dest.setCellValue(src.getBooleanCellValue());
                break;
            case BLANK:
                dest.setBlank();
                break;
            case ERROR:
                // 公式错误（如 #N/A）落成文本，避免再带错公式
                dest.setCellValue(FORMATTER.formatCellValue(src));
                break;
            default:
                dest.setCellValue(FORMATTER.formatCellValue(src));
                break;
        }
    }

    private static Set<Integer> suiteRowSet(List<int[]> suites) {
        Set<Integer> set = new HashSet<>();
        for (int[] suite : suites) {
            for (int r = suite[0]; r <= suite[1]; r++) {
                set.add(r);
            }
        }
        return set;
    }

    private int countRemainderDataRows(BoardRow[] rows, int dataStart, Set<Integer> suiteRows) {
        int count = 0;
        for (int r = dataStart; r < rows.length; r++) {
            if (suiteRows.contains(r) || rows[r] == null) {
                continue;
            }
            BoardRow br = rows[r];
            if ((br.item != null && !br.item.isEmpty())
                    || (br.altGroup != null && !br.altGroup.isEmpty())
                    || (br.partNo != null && !br.partNo.isEmpty())) {
                count++;
            }
        }
        return count;
    }

    private void copyColumnWidths(Sheet src, Sheet dest, int maxCol) {
        for (int c = 0; c <= maxCol; c++) {
            dest.setColumnWidth(c, src.getColumnWidth(c));
        }
    }

    private void copyMergedRegionsInRange(Sheet src, Sheet dest, int srcFirst, int srcLast, int rowDelta) {
        if (srcLast < srcFirst) {
            return;
        }
        for (int i = 0; i < src.getNumMergedRegions(); i++) {
            CellRangeAddress region = src.getMergedRegion(i);
            if (region.getFirstRow() < srcFirst || region.getLastRow() > srcLast) {
                continue;
            }
            CellRangeAddress moved = new CellRangeAddress(
                    region.getFirstRow() + rowDelta,
                    region.getLastRow() + rowDelta,
                    region.getFirstColumn(),
                    region.getLastColumn());
            if (!hasOverlappingMerge(dest, moved)) {
                dest.addMergedRegion(moved);
            }
        }
    }

    private boolean hasOverlappingMerge(Sheet sheet, CellRangeAddress candidate) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            if (sheet.getMergedRegion(i).intersects(candidate)) {
                return true;
            }
        }
        return false;
    }

    private static void removeSheetIfExists(Workbook wb, String name) {
        int idx = wb.getSheetIndex(name);
        if (idx >= 0) {
            wb.removeSheetAt(idx);
        }
    }

    static boolean isDateRelatedHeader(String raw) {
        if (raw == null) {
            return false;
        }
        String s = raw.replace("\n", "").replace("\r", "").replace('\u00A0', ' ').trim();
        if (s.isEmpty()) {
            return false;
        }
        if (!normalizeWeekKey(s).isEmpty()) {
            return true;
        }
        String compact = compact(s);
        return MONTH_CN.matcher(compact).matches() || MONTH_ABB.matcher(compact).matches();
    }

    static String normalizeWeekKey(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.replace("\n", "").replace("\r", "").replace('\u00A0', ' ').trim();
        if (s.isEmpty()) {
            return "";
        }
        Matcher m = WEEK_RANGE.matcher(s);
        if (m.find()) {
            return stripLeadingZeros(m.group(1)) + "/" + stripLeadingZeros(m.group(2))
                    + "-" + stripLeadingZeros(m.group(3)) + "/" + stripLeadingZeros(m.group(4));
        }
        s = s.replace('`', '-').replace('~', '-').replace('～', '-').replace('–', '-').replace('—', '-');
        m = WEEK_RANGE.matcher(s);
        if (m.find()) {
            return stripLeadingZeros(m.group(1)) + "/" + stripLeadingZeros(m.group(2))
                    + "-" + stripLeadingZeros(m.group(3)) + "/" + stripLeadingZeros(m.group(4));
        }
        return "";
    }

    private static String stripLeadingZeros(String n) {
        try {
            return String.valueOf(Integer.parseInt(n.trim()));
        } catch (Exception e) {
            return n.trim();
        }
    }

    private static String compact(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\u3000", "").replace(" ", "").replace("\n", "").replace("\r", "").trim();
    }

    private static String safeTrim(String raw) {
        return raw == null ? "" : raw.trim();
    }

    private static String normalizePn(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.replace('\u00A0', ' ').trim();
        if (s.startsWith("'")) {
            s = s.substring(1).trim();
        }
        return s;
    }

    private static Sheet findSheet(Workbook wb, String name) {
        if (wb == null || name == null) {
            return null;
        }
        Sheet exact = wb.getSheet(name);
        if (exact != null) {
            return exact;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sh = wb.getSheetAt(i);
            if (sh != null && name.equalsIgnoreCase(sh.getSheetName().trim())) {
                return sh;
            }
        }
        return null;
    }

    private String cellText(Sheet sheet, int rowIdx, int colIdx) {
        Cell cell = getCell(sheet, rowIdx, colIdx);
        if (cell == null) {
            return "";
        }
        String text = FORMATTER.formatCellValue(cell);
        return text == null ? "" : text.trim();
    }

    private static double parseNumber(String raw) {
        if (raw == null) {
            return 0d;
        }
        String s = raw.trim().replace(",", "").replace("，", "");
        if (s.isEmpty() || "-".equals(s) || "—".equals(s) || "#N/A".equalsIgnoreCase(s)
                || s.startsWith("#")) {
            return 0d;
        }
        try {
            return Double.parseDouble(s);
        } catch (Exception e) {
            return 0d;
        }
    }

    private static void validateExcel(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        String name = file.getOriginalFilename();
        if (name == null || (!name.toLowerCase(Locale.ROOT).endsWith(".xlsx")
                && !name.toLowerCase(Locale.ROOT).endsWith(".xls"))) {
            throw new IllegalArgumentException("只支持 .xlsx / .xls");
        }
    }

    private static String buildProcessedName(String original) {
        if (original == null || original.isEmpty()) {
            return "到料计划展开.xlsx";
        }
        int dot = original.lastIndexOf('.');
        String base = dot > 0 ? original.substring(0, dot) : original;
        return base + "_到料计划.xlsx";
    }

    static final class BoardRow {
        int rowIndex;
        short height;
        String item = "";
        String altGroup = "";
        String partNo = "";
        ResolvedCell[] cells;
    }

    static final class ResolvedCell {
        Cell valueCell;
        Cell styleCell;
        String text = "";
        boolean hasValue;
    }

    static final class HeaderLayout {
        int headerRow;
        int weekHeaderRow;
        int pnCol = -1;
        int altCol = -1;
        int itemCol = -1;
        final List<Integer> periodCols = new ArrayList<>();
        final List<String> periodHeaders = new ArrayList<>();
    }

    static final class ExpandStats {
        int suiteCount;
        int stackedRows;
        int narrowRows;
        int remainderRows;
        int weekColCount;
        long elapsedMs;
        int groupCount;
        int outputRows;
        int outputRowsNoAlt;
    }
}
