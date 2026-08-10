package com.poi.arriveplanfill;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从「瓶颈+订单看板」提取「到料计划」：
 * 有替代组 → sheet「到料计划」（组内物料号展开，周值相同）；
 * 无替代组 → sheet「到料计划2」（按源表顺序罗列）。
 */
@Slf4j
@Service
public class ArrivePlanFillService {

    static final String SOURCE_SHEET = "瓶颈+订单看板";
    static final String OUT_SHEET = "到料计划";
    static final String OUT_SHEET_NO_ALT = "到料计划2";
    static final String ITEM_ARRIVE = "到料计划";
    static final String HDR_PN = "物料号";
    static final String HDR_ALT = "替代组";

    private static final Pattern WEEK_RANGE = Pattern.compile(
            "(\\d{1,2})/(\\d{1,2})\\s*[-~～–—`]\\s*(\\d{1,2})/(\\d{1,2})");
    /** 11月 / 11月份 / 2026年11月 */
    private static final Pattern MONTH_CN = Pattern.compile(
            "^(?:(\\d{2,4})年)?([1-9]|1[0-2])月份?$");
    /** Mar-27 / mar-27 */
    private static final Pattern MONTH_ABB = Pattern.compile(
            "^(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)-\\d{1,2}$",
            Pattern.CASE_INSENSITIVE);

    private static final DataFormatter FORMATTER = new DataFormatter(Locale.ROOT);

    public ResponseEntity<byte[]> processAndDownload(MultipartFile file) throws Exception {
        validateExcel(file);

        byte[] outputBytes;
        ExpandStats stats;
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(file.getBytes()))) {
            stats = expandArrivePlanSheet(wb);
            try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                wb.write(bos);
                outputBytes = bos.toByteArray();
            }
        }

        String downloadName = buildProcessedName(file.getOriginalFilename());
        String encodedName = URLEncoder.encode(downloadName, StandardCharsets.UTF_8.name()).replace("+", "%20");

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.add("Content-Disposition",
                "attachment; filename=\"" + encodedName + "\"; filename*=UTF-8''" + encodedName);
        headers.add("X-Alt-Group-Count", String.valueOf(stats.groupCount));
        headers.add("X-Output-Row-Count", String.valueOf(stats.outputRows));
        headers.add("X-Output-Row-Count-2", String.valueOf(stats.outputRowsNoAlt));
        headers.add("X-Week-Col-Count", String.valueOf(stats.weekColCount));
        headers.add("Access-Control-Expose-Headers",
                "Content-Disposition, X-Alt-Group-Count, X-Output-Row-Count, X-Output-Row-Count-2, X-Week-Col-Count");

        log.info("到料计划展开完成: file={}, groups={}, outRows={}, outRows2={}, weeks={}",
                file.getOriginalFilename(), stats.groupCount, stats.outputRows,
                stats.outputRowsNoAlt, stats.weekColCount);
        return ResponseEntity.ok().headers(headers).body(outputBytes);
    }

    /**
     * 读看板 → 有替代组写「到料计划」，无替代组写「到料计划2」。
     */
    ExpandStats expandArrivePlanSheet(Workbook wb) {
        Sheet source = findSheet(wb, SOURCE_SHEET);
        if (source == null) {
            throw new IllegalArgumentException("未找到 sheet「" + SOURCE_SHEET + "」");
        }

        HeaderLayout layout = resolveHeaderLayout(source);
        List<SourceRow> rows = collectSourceRows(source, layout);
        Map<String, AltGroup> groups = groupByAlt(rows);

        List<String> periodHeaders = layout.periodHeaders;
        List<OutRow> withAlt = buildAltGroupOutputRows(groups);
        List<OutRow> noAlt = buildNoAltOutputRows(rows);

        writeOutSheet(wb, OUT_SHEET, periodHeaders, withAlt);
        writeOutSheet(wb, OUT_SHEET_NO_ALT, periodHeaders, noAlt);

        ExpandStats stats = new ExpandStats();
        stats.groupCount = groups.size();
        stats.outputRows = withAlt.size();
        stats.outputRowsNoAlt = noAlt.size();
        stats.weekColCount = periodHeaders.size();
        return stats;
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
            int score = (cand.pnCol >= 0 ? 10 : 0)
                    + (cand.altCol >= 0 ? 10 : 0)
                    + (cand.itemCol >= 0 ? 10 : 0)
                    + cand.periodCols.size();
            if (score > bestScore) {
                bestScore = score;
                best = cand;
            }
        }

        if (best == null || best.pnCol < 0 || best.altCol < 0 || best.itemCol < 0 || best.periodCols.isEmpty()) {
            throw new IllegalArgumentException(
                    "未能识别表头：需含「物料号/料号」「替代组」「项目」及日期表头（周如 8/1-8/7，月如 11月）");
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

        // 先认固定列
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

        // 日期相关列：本行 + 下一行（周/月可能分两行），按列号去重，保留原表头文案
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

        if (layout.pnCol < 0 && layout.altCol < 0 && layout.itemCol < 0) {
            return null;
        }
        return layout;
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

    List<SourceRow> collectSourceRows(Sheet sheet, HeaderLayout layout) {
        List<SourceRow> list = new ArrayList<>();
        int dataStart = Math.max(layout.headerRow, layout.weekHeaderRow) + 1;
        int last = sheet.getLastRowNum();
        String carryAlt = "";
        boolean seenArriveInCarry = false;

        for (int r = dataStart; r <= last; r++) {
            String altCell = normalizePn(cellTextWithMerge(sheet, r, layout.altCol));
            String pn = normalizePn(cellTextWithMerge(sheet, r, layout.pnCol));
            String item = compact(cellText(sheet, r, layout.itemCol));

            boolean blank = altCell.isEmpty() && pn.isEmpty() && item.isEmpty();
            if (blank) {
                carryAlt = "";
                seenArriveInCarry = false;
                continue;
            }

            String altGroup;
            if (!altCell.isEmpty()) {
                // 显式/合并得到的替代组
                if (!altCell.equals(carryAlt)) {
                    seenArriveInCarry = false;
                }
                altGroup = altCell;
                carryAlt = altCell;
            } else if (!pn.isEmpty()) {
                // 新物料号且替代组为空：
                // 仅当当前替代组尚未出现「到料计划」时，视为组内后续料号；否则视为无替代组
                if (!carryAlt.isEmpty() && !seenArriveInCarry) {
                    altGroup = carryAlt;
                } else {
                    altGroup = "";
                    carryAlt = "";
                    seenArriveInCarry = false;
                }
            } else {
                // 无物料号续行：可继承当前替代组（如组内「到料计划」行）
                altGroup = carryAlt;
            }

            SourceRow sr = new SourceRow();
            sr.rowIndex = r;
            sr.altGroup = altGroup;
            sr.partNo = pn;
            sr.effectivePn = pn;
            sr.item = item;

            if (ITEM_ARRIVE.equals(item)) {
                sr.weekValues = new double[layout.periodCols.size()];
                for (int i = 0; i < layout.periodCols.size(); i++) {
                    sr.weekValues[i] = cellNumber(sheet, r, layout.periodCols.get(i));
                }
                if (!altGroup.isEmpty()) {
                    seenArriveInCarry = true;
                }
            }
            list.add(sr);
        }
        return list;
    }

    Map<String, AltGroup> groupByAlt(List<SourceRow> rows) {
        Map<String, AltGroup> groups = new LinkedHashMap<>();
        for (SourceRow sr : rows) {
            if (sr.altGroup == null || sr.altGroup.isEmpty()) {
                continue;
            }
            AltGroup g = groups.computeIfAbsent(sr.altGroup, AltGroup::new);
            if (sr.partNo != null && !sr.partNo.isEmpty()) {
                g.partNos.add(sr.partNo);
            }
            // 到料计划周值：必须挂在非空替代组上（续行继承的也算）
            if (ITEM_ARRIVE.equals(sr.item) && sr.weekValues != null) {
                if (g.arriveWeeks == null) {
                    g.arriveWeeks = sr.weekValues;
                    g.arriveSourceRow = sr.rowIndex;
                }
            }
        }
        return groups;
    }

    /** 有替代组：组内每个物料号一行，周值相同；组顺序/料号顺序按源表出现顺序 */
    List<OutRow> buildAltGroupOutputRows(Map<String, AltGroup> groups) {
        List<OutRow> out = new ArrayList<>();
        for (AltGroup g : groups.values()) {
            if (g.partNos.isEmpty() || g.arriveWeeks == null) {
                continue;
            }
            for (String pn : g.partNos) {
                OutRow or = new OutRow();
                or.partNo = pn;
                or.weekValues = g.arriveWeeks;
                or.altGroup = g.altKey;
                out.add(or);
            }
        }
        return out;
    }

    /**
     * 无替代组：只取「到料计划」且本行有物料号、替代组为空的行，按源表顺序罗列。
     * 不向下继承物料号，避免空替代组误取值。
     */
    List<OutRow> buildNoAltOutputRows(List<SourceRow> rows) {
        List<OutRow> out = new ArrayList<>();
        for (SourceRow sr : rows) {
            if (!ITEM_ARRIVE.equals(sr.item) || sr.weekValues == null) {
                continue;
            }
            if (sr.altGroup != null && !sr.altGroup.isEmpty()) {
                continue;
            }
            if (sr.partNo == null || sr.partNo.isEmpty()) {
                continue;
            }
            OutRow or = new OutRow();
            or.partNo = sr.partNo;
            or.altGroup = "";
            or.weekValues = sr.weekValues;
            out.add(or);
        }
        return out;
    }

    void writeOutSheet(Workbook wb, String sheetName, List<String> weekHeaders, List<OutRow> outRows) {
        int exist = wb.getSheetIndex(sheetName);
        if (exist >= 0) {
            wb.removeSheetAt(exist);
        }
        Sheet out = wb.createSheet(sheetName);

        Row hdr = out.createRow(0);
        hdr.createCell(0).setCellValue(HDR_PN);
        hdr.createCell(1).setCellValue(HDR_ALT);
        for (int i = 0; i < weekHeaders.size(); i++) {
            hdr.createCell(i + 2).setCellValue(weekHeaders.get(i));
        }

        int r = 1;
        for (OutRow or : outRows) {
            Row row = out.createRow(r++);
            row.createCell(0).setCellValue(or.partNo);
            row.createCell(1).setCellValue(or.altGroup == null ? "" : or.altGroup);
            if (or.weekValues == null) {
                continue;
            }
            for (int i = 0; i < weekHeaders.size(); i++) {
                double v = i < or.weekValues.length ? or.weekValues[i] : 0d;
                row.createCell(i + 2).setCellValue(v);
            }
        }

        out.setColumnWidth(0, 14 * 256);
        out.setColumnWidth(1, 10 * 256);
        for (int i = 0; i < weekHeaders.size(); i++) {
            out.setColumnWidth(i + 2, 12 * 256);
        }
    }

    /** 周区间 / 中文月 / 英文月缩写 等日期相关表头 */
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
        if (MONTH_CN.matcher(compact).matches()) {
            return true;
        }
        return MONTH_ABB.matcher(compact).matches();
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
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            return "";
        }
        String text = FORMATTER.formatCellValue(cell);
        return text == null ? "" : text.trim();
    }

    /** 合并单元格取左上角值，避免替代组/物料号只在首格有值时读成空 */
    private String cellTextWithMerge(Sheet sheet, int rowIdx, int colIdx) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.isInRange(rowIdx, colIdx)) {
                return cellText(sheet, region.getFirstRow(), region.getFirstColumn());
            }
        }
        return cellText(sheet, rowIdx, colIdx);
    }

    private double cellNumber(Sheet sheet, int rowIdx, int colIdx) {
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            return 0d;
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            return 0d;
        }
        try {
            if (cell.getCellType() == CellType.NUMERIC) {
                return cell.getNumericCellValue();
            }
            if (cell.getCellType() == CellType.FORMULA) {
                if (cell.getCachedFormulaResultType() == CellType.NUMERIC) {
                    return cell.getNumericCellValue();
                }
                return parseNumber(FORMATTER.formatCellValue(cell));
            }
            return parseNumber(FORMATTER.formatCellValue(cell));
        } catch (Exception e) {
            return 0d;
        }
    }

    private static double parseNumber(String raw) {
        if (raw == null) {
            return 0d;
        }
        String s = raw.trim().replace(",", "").replace("，", "");
        if (s.isEmpty() || "-".equals(s) || "—".equals(s)) {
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

    static final class HeaderLayout {
        int headerRow;
        int weekHeaderRow;
        int pnCol = -1;
        int altCol = -1;
        int itemCol = -1;
        /** 日期相关列（周区间 + 月份等），按列号顺序 */
        final List<Integer> periodCols = new ArrayList<>();
        /** 原始表头文本，输出 sheet 原样使用 */
        final List<String> periodHeaders = new ArrayList<>();
    }

    static final class SourceRow {
        int rowIndex;
        String altGroup;
        /** 本行物料号（可空） */
        String partNo;
        /** 本行或向上继承的物料号 */
        String effectivePn;
        String item;
        double[] weekValues;
    }

    static final class AltGroup {
        final String altKey;
        final Set<String> partNos = new LinkedHashSet<>();
        double[] arriveWeeks;
        int arriveSourceRow = -1;

        AltGroup(String altKey) {
            this.altKey = altKey;
        }
    }

    static final class OutRow {
        String partNo;
        String altGroup;
        double[] weekValues;
    }

    static final class ExpandStats {
        int groupCount;
        int outputRows;
        int outputRowsNoAlt;
        int weekColCount;
    }
}
