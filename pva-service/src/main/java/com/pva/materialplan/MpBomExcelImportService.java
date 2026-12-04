package com.pva.materialplan;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * BOM维护 · Excel 导入（整包 RD「BOM清单&amp;需求-DP」或单页「BOM维护」）。
 * <p>表头在第 4 行（RD 整包）或前若干行中分数最高的一行；按列标题对齐 {@link MpMaintainService#BOM_COLUMNS}。</p>
 */
@Service
public class MpBomExcelImportService {

    /** 仅内存解析，不落盘、不存库；超大工作簿会先拒掉以免占满堆内存。 */
    private static final long MAX_UPLOAD_BYTES = 120L * 1024 * 1024;

    private final MpMaintainService maintainService;

    private final DataFormatter formatter = new DataFormatter(Locale.ROOT);

    public MpBomExcelImportService(MpMaintainService maintainService) {
        this.maintainService = maintainService;
    }

  /**
   * @param preview {@code true} 只统计行数/机种，不入库
   */
    public Map<String, Object> importExcel(MultipartFile file, String user, boolean preview) {
        return importExcel(file, user, preview, null);
    }

    public Map<String, Object> importExcel(MultipartFile file, String user, boolean preview,
                                           com.pva.service.PvaViewAllService viewAllService) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择 Excel 文件");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            long mb = file.getSize() / (1024 * 1024);
            throw new IllegalArgumentException(
                    "文件约 " + mb + "MB，超过导入上限（120MB）。"
                            + "系统不会保存整份 Excel，只解析「BOM清单&需求-DP」里的 BOM 固定列写入维护表；"
                            + "请用「整包导出」的 xlsx，或只把 BOM 页另存为较小文件后再导入。");
        }
        Path tmp = null;
        try {
            tmp = Files.createTempFile("mp-bom-import-", ".upload");
            file.transferTo(tmp.toFile());
            try (InputStream headIn = Files.newInputStream(tmp)) {
                ensureReadableWorkbook(headIn);
            }
            Map<String, String> labelToKey = buildLabelMap();
            ParseResult parsed = parseFromFile(tmp, labelToKey);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("sheetName", parsed.sheetName);
            out.put("headerRowIndex", Integer.valueOf(parsed.headerRowIndex));
            out.put("matchedHeaders", Integer.valueOf(parsed.matchedHeaders));
            out.put("skippedRows", Integer.valueOf(parsed.skippedRows));
            out.put("rows", Integer.valueOf(parsed.rows.size()));
            Set<String> models = new LinkedHashSet<String>();
            for (Map<String, Object> row : parsed.rows) {
                String m = stringOrEmpty(row.get("modelName"));
                if (!m.isEmpty()) {
                    models.add(m);
                }
            }
            out.put("models", Integer.valueOf(models.size()));
            out.put("preview", Boolean.valueOf(preview));
            if (preview) {
                return out;
            }
            Map<String, Object> saved = maintainService.saveBom(user, parsed.rows, viewAllService);
            out.putAll(saved);
            return out;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (OutOfMemoryError oom) {
            throw new IllegalStateException(
                    "Excel 过大导致内存不足。请只另存「BOM清单&需求-DP」单页，或使用本站「整包导出」文件再导入。", oom);
        } catch (Exception ex) {
            throw new IllegalStateException("Excel 解析失败：" + ex.getMessage(), ex);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // temp cleanup best-effort
                }
            }
        }
    }

    private ParseResult parseFromFile(Path file, Map<String, String> labelToKey) throws Exception {
        if (isZipXlsx(file)) {
            return MpBomExcelStreamParser.parse(file.toFile(), labelToKey);
        }
        long maxDom = 4L * 1024 * 1024;
        if (Files.size(file) > maxDom) {
            throw new IllegalArgumentException("非 xlsx 或文件过大，请使用 .xlsx 并尽量只含 BOM 单页");
        }
        try (Workbook wb = WorkbookFactory.create(file.toFile())) {
            return parseWorkbook(wb);
        }
    }

    /**
     * xlsx 实为 ZIP（PK 头）。E-SafeNet 等加密壳 Excel 能开、POI 读不了。
     */
    private static boolean isZipXlsx(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] head = new byte[4];
            int n = in.read(head);
            return n >= 2 && head[0] == 'P' && head[1] == 'K';
        }
    }

    private static void ensureReadableWorkbook(InputStream in) throws IOException {
        if (!in.markSupported()) {
            return;
        }
        in.mark(256);
        byte[] head = new byte[256];
        int n = in.read(head);
        in.reset();
        if (n < 4) {
            throw new IllegalArgumentException("文件太短，无法识别为 Excel");
        }
        String ascii = new String(head, 0, Math.min(n, 64), StandardCharsets.US_ASCII);
        if (ascii.contains("E-SafeNet") || ascii.contains("LOCK")) {
            throw new IllegalArgumentException(
                    "该 Excel 带有 E-SafeNet 等加密保护，服务端无法直接解析。"
                            + "请在 Excel 中启用编辑后「另存为」普通 .xlsx，"
                            + "或只把「BOM清单&需求-DP」复制到新工作簿另存后再导入；"
                            + "也可用本站「光学投产汇总 → 整包导出」得到无壳文件。");
        }
        if (head[0] == 'P' && head[1] == 'K') {
            return;
        }
        if (head[0] == (byte) 0xD0 && head[1] == (byte) 0xCF) {
            return;
        }
        throw new IllegalArgumentException(
                "不是可解析的 Excel（.xlsx/.xls）。若文件名是 .xlsx 但来自加密共享盘，请先另存为未加密副本。");
    }

    static final class ParseResult {
        String sheetName;
        int headerRowIndex;
        int matchedHeaders;
        int skippedRows;
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
    }

    static String resolveLabelKey(String label, Map<String, String> map) {
        return resolveKey(label, map);
    }

    static Object parseCellText(String key, String raw) {
        String s = norm(raw);
        if ("qtyBom".equals(key) || "scrapRate".equals(key)) {
            if (s.isEmpty() || "-".equals(s)) {
                return "";
            }
            s = s.replace(",", "");
            try {
                return Double.valueOf(Double.parseDouble(s));
            } catch (NumberFormatException ex) {
                return s;
            }
        }
        return s;
    }

    static boolean isImportableRow(Map<String, Object> row) {
        return importableRow(row);
    }

    private ParseResult parseWorkbook(Workbook wb) {
        Sheet sheet = findBomSheet(wb);
        if (sheet == null) {
            throw new IllegalArgumentException("没找到 BOM 工作表（需要「BOM清单&需求-DP」或「BOM维护」）");
        }
        FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
        Map<String, String> labelToKey = buildLabelMap();

        int headerRowIndex = -1;
        int bestScore = -1;
        int scanMax = Math.min(25, sheet.getLastRowNum() + 1);
        for (int r = 0; r < scanMax; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            int score = scoreHeaderRow(row, labelToKey, ev);
            if (score > bestScore) {
                bestScore = score;
                headerRowIndex = r;
            }
        }
        if (headerRowIndex < 0 || bestScore < 5) {
            throw new IllegalArgumentException("在工作表「" + sheet.getSheetName()
                    + "」前 25 行没找到 BOM 表头（需含「BOM料号」「机种」等）");
        }

        Row header = sheet.getRow(headerRowIndex);
        Map<String, Integer> colByKey = new LinkedHashMap<String, Integer>();
        int lastCol = header.getLastCellNum();
        for (int c = 0; c < lastCol; c++) {
            String label = norm(cellStr(header.getCell(c), ev));
            if (label.isEmpty()) {
                continue;
            }
            String key = resolveKey(label, labelToKey);
            if (key != null && !colByKey.containsKey(key)) {
                colByKey.put(key, Integer.valueOf(c));
            }
        }
        if (!colByKey.containsKey("bomMaterialNo") && !colByKey.containsKey("qtyBom")) {
            throw new IllegalArgumentException("表头未识别到「BOM料号」——当前工作表「" + sheet.getSheetName() + "」");
        }

        ParseResult out = new ParseResult();
        out.sheetName = sheet.getSheetName();
        out.headerRowIndex = headerRowIndex;
        out.matchedHeaders = colByKey.size();
        int skipped = 0;
        int last = sheet.getLastRowNum();
        for (int r = headerRowIndex + 1; r <= last; r++) {
            Row data = sheet.getRow(r);
            if (data == null || rowBlank(data, lastCol, ev)) {
                skipped++;
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            for (Map.Entry<String, Integer> e : colByKey.entrySet()) {
                String key = e.getKey();
                if ("versionNo".equals(key)) {
                    continue;
                }
                Cell cell = data.getCell(e.getValue().intValue());
                row.put(key, cellValue(key, cell, ev));
            }
            if (!importableRow(row)) {
                skipped++;
                continue;
            }
            out.rows.add(row);
        }
        if (out.rows.isEmpty()) {
            throw new IllegalArgumentException("工作表「" + sheet.getSheetName() + "」在表头下没有可导入的 BOM 行");
        }
        out.skippedRows = skipped;
        return out;
    }

    private static Sheet findBomSheet(Workbook wb) {
        Sheet direct = wb.getSheet(MpDemandExportSheets.BOM_DEMAND);
        if (direct != null) {
            return direct;
        }
        direct = wb.getSheet("BOM维护");
        if (direct != null) {
            return direct;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name == null) {
                continue;
            }
            if (name.contains("BOM") && (name.contains("需求") || name.contains("维护") || name.contains("DP"))) {
                return wb.getSheetAt(i);
            }
        }
        if (wb.getNumberOfSheets() == 1) {
            return wb.getSheetAt(0);
        }
        return null;
    }

    private Map<String, String> buildLabelMap() {
        Map<String, String> map = new LinkedHashMap<String, String>();
        for (String[] col : MpMaintainService.BOM_COLUMNS) {
            String key = col[0];
            putLabel(map, col[2], key);
            putLabel(map, col[0], key);
            for (String part : col[2].split("\\s+")) {
                putLabel(map, part, key);
            }
        }
        putLabel(map, "项目号", "projectCode");
        putLabel(map, "制程端", "processOrPcba");
        putLabel(map, "PCBA料号", "processOrPcba");
        putLabel(map, "料号", "bomMaterialNo");
        putLabel(map, "供应商", "supplier");
        putLabel(map, "Supplier", "supplier");
        putLabel(map, "描述", "description");
        putLabel(map, "替代组", "altGroup");
        putLabel(map, "优先级", "priority");
        putLabel(map, "材料阶段", "materialPhase");
        putLabel(map, "材料阶段Material Phase", "materialPhase");
        return map;
    }

    private static void putLabel(Map<String, String> map, String label, String key) {
        String k = norm(label);
        if (k.isEmpty()) {
            return;
        }
        map.put(k, key);
        map.put(k.toLowerCase(Locale.ROOT), key);
        map.put(k.replaceAll("\\s+", ""), key);
    }

    private static String resolveKey(String label, Map<String, String> map) {
        String t = norm(label);
        if (t.isEmpty()) {
            return null;
        }
        String hit = map.get(t);
        if (hit != null) {
            return hit;
        }
        hit = map.get(t.toLowerCase(Locale.ROOT));
        if (hit != null) {
            return hit;
        }
        return map.get(t.replaceAll("\\s+", ""));
    }

    private int scoreHeaderRow(Row row, Map<String, String> labelToKey, FormulaEvaluator ev) {
        int score = 0;
        boolean hasPn = false;
        boolean hasQty = false;
        for (Cell cell : row) {
            if (cell == null) {
                continue;
            }
            String key = resolveKey(cellStr(cell, ev), labelToKey);
            if (key != null) {
                score++;
                if ("bomMaterialNo".equals(key)) {
                    hasPn = true;
                }
                if ("qtyBom".equals(key)) {
                    hasQty = true;
                }
            }
        }
        if (hasPn) {
            score += 3;
        }
        if (hasQty) {
            score++;
        }
        return score;
    }

    private boolean rowBlank(Row row, int lastCol, FormulaEvaluator ev) {
        for (int c = 0; c < lastCol; c++) {
            Cell cell = row.getCell(c);
            if (!norm(cellStr(cell, ev)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static boolean importableRow(Map<String, Object> row) {
        if (!stringOrEmpty(row.get("bomMaterialNo")).isEmpty()) {
            return true;
        }
        boolean core = !stringOrEmpty(row.get("modelName")).isEmpty()
                && (!stringOrEmpty(row.get("processOrPcba")).isEmpty()
                || !stringOrEmpty(row.get("projectCode")).isEmpty());
        if (!core) {
            return false;
        }
        return !stringOrEmpty(row.get("materialType")).isEmpty()
                || !stringOrEmpty(row.get("qtyBom")).isEmpty()
                || !stringOrEmpty(row.get("description")).isEmpty()
                || !stringOrEmpty(row.get("partType")).isEmpty()
                || !stringOrEmpty(row.get("supplier")).isEmpty()
                || !stringOrEmpty(row.get("altGroup")).isEmpty();
    }

    private String cellStr(Cell cell, FormulaEvaluator ev) {
        if (cell == null) {
            return "";
        }
        try {
            return norm(formatter.formatCellValue(cell, ev));
        } catch (Exception ex) {
            return "";
        }
    }

    private Object cellValue(String key, Cell cell, FormulaEvaluator ev) {
        String s = cell == null ? "" : norm(formatter.formatCellValue(cell, ev));
        if ("qtyBom".equals(key) || "scrapRate".equals(key)) {
            if (s.isEmpty() || "-".equals(s)) {
                return "";
            }
            s = s.replace(",", "");
            try {
                return Double.valueOf(Double.parseDouble(s));
            } catch (NumberFormatException ex) {
                return s;
            }
        }
        return s;
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim();
    }

    private static String stringOrEmpty(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}