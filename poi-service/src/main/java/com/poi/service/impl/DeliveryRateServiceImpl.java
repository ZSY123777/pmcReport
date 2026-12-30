package com.poi.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.entity.DeliveryRateVersion;
import com.poi.mapper.DeliveryRateVersionMapper;
import com.poi.sapmodel.SapModelMacroLinks;
import com.poi.sapmodel.SapModelTemplateMacroInject;
import com.poi.service.DeliveryRateService;
import com.poi.service.DeliveryRateWorkbookSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetVisibility;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class DeliveryRateServiceImpl implements DeliveryRateService {

    /** 整张已用区域都读，不再按「简单表」把宽表拒掉。上限只为避免一张空到整列的表撑爆内存。 */
    private static final int MAX_COLUMNS = 1024;
    private static final int MAX_ROWS = 30000;
    private static final int MAX_CELL = 2000;
    /** 表头通常在前几行：标题行很疏，真正的表头更密。 */
    private static final int HEADER_SCAN_ROWS = 12;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<String>> HEADER_TYPE = new TypeReference<List<String>>() {
    };
    private static final TypeReference<List<List<String>>> ROW_TYPE = new TypeReference<List<List<String>>>() {
    };

    @Autowired
    private DeliveryRateVersionMapper mapper;

    @Override
    public Map<String, Object> importExcel(String kind, MultipartFile file, String remark, String username) {
        return importExcel(kind, file, remark, username, null);
    }

    @Override
    public Map<String, Object> importExcel(String kind, MultipartFile file, String remark, String username,
                                          String uploadFileName) {
        String normalized = requireKind(kind);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择 Excel 文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        if (uploadFileName != null && !uploadFileName.trim().isEmpty()) {
            name = uploadFileName.trim();
        }
        String lower = name.toLowerCase();
        if (!lower.endsWith(".xlsx") && !lower.endsWith(".xlsm") && !lower.endsWith(".xls")) {
            throw new IllegalArgumentException("只识别 .xlsx / .xlsm / .xls");
        }
        byte[] bytes;
        Parsed parsed;
        try {
            bytes = file.getBytes();
            parsed = "sapmodel".equals(normalized) ? parseSapModelSheet(bytes) : parseFirstSheet(bytes);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("打不开这个 Excel：" + e.getMessage());
        }
        requireSapModelHeaders(normalized, parsed);
        requireSapModelMc(normalized, parsed);
        return insert(normalized, name, remark, parsed, sapModelOwner(normalized, parsed, username), bytes);
    }

    @Override
    public List<Map<String, Object>> listVersions(String kind) {
        String normalized = requireKind(kind);
        List<Map<String, Object>> out = new ArrayList<>();
        List<DeliveryRateVersion> source = "sapmodel".equals(normalized)
                ? mapper.selectMetaWithHeadersByKind(normalized)
                : mapper.selectMetaByKind(normalized);
        for (DeliveryRateVersion row : source) {
            if ("sapmodel".equals(normalized) && !isSapModelFourHeaders(row.getHeadersJson())) {
                continue;
            }
            out.add(meta(row));
        }
        return out;
    }

    @Override
    public Map<String, Object> getVersion(long id, String kind) {
        String normalized = requireKind(kind);
        DeliveryRateVersion row = mapper.selectDetail(id);
        if (row == null || !normalized.equals(row.getKind())) {
            throw new IllegalArgumentException("版本不存在");
        }
        Map<String, Object> data = meta(row);
        try {
            List<String> headers = JSON.readValue(row.getHeadersJson(), HEADER_TYPE);
            JsonNode body = JSON.readTree(row.getRowsJson());
            List<List<String>> rows;
            if (body != null && body.isObject() && body.has("grid")) {
                rows = JSON.convertValue(body.get("grid"), ROW_TYPE);
                data.put("originRow", body.path("originRow").asInt(0));
                data.put("colWidths", JSON.convertValue(body.get("colWidths"), new TypeReference<List<Integer>>() {
                }));
                data.put("rowHeights", JSON.convertValue(body.get("rowHeights"), new TypeReference<List<Integer>>() {
                }));
                data.put("merges", JSON.convertValue(body.get("merges"), new TypeReference<List<Map<String, Integer>>>() {
                }));
                if (body.has("styleMap")) {
                    data.put("styleMap", JSON.convertValue(body.get("styleMap"), new TypeReference<List<Map<String, Object>>>() {
                    }));
                }
                if (body.has("styleGrid")) {
                    data.put("styleGrid", JSON.convertValue(body.get("styleGrid"), new TypeReference<List<Integer>>() {
                    }));
                }
            } else {
                rows = JSON.convertValue(body, ROW_TYPE);
            }
            data.put("headers", headers);
            data.put("rows", rows);
            if ("sapmodel".equals(normalized) && !isSapModelFourHeaderList(headers)) {
                throw new IllegalArgumentException("版本不存在");
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("版本数据损坏");
        }
        return data;
    }

    @Override
    public Map<String, Object> saveGrid(String kind, String remark, String fileName, List<String> headers,
                                        List<List<String>> rows, Map<String, Object> layout, String username) {
        String normalized = requireKind(kind);
        Parsed parsed = layout != null && layout.get("styleGrid") != null
                ? keepGrid(headers, rows, layout)
                : normalizeGrid(headers, rows);
        requireSapModelHeaders(normalized, parsed);
        requireSapModelMc(normalized, parsed);
        String name = fileName == null || fileName.trim().isEmpty() ? "线上编辑" : fileName.trim();
        return insert(normalized, name, remark, parsed, sapModelOwner(normalized, parsed, username), null);
    }

    @Override
    public DeliveryRateVersion getOriginal(long id, String kind) {
        String normalized = requireKind(kind);
        DeliveryRateVersion row = mapper.selectOriginal(id);
        if (row == null || !normalized.equals(row.getKind())) {
            throw new IllegalArgumentException("版本不存在");
        }
        if (row.getFileBytes() == null || row.getFileBytes().length == 0) {
            throw new IllegalArgumentException("这个版本没有保存原文件");
        }
        return row;
    }

    @Override
    public byte[] workbookForOnlyOffice(long id, String kind) {
        return workbookForOnlyOffice(id, kind, null);
    }

    @Override
    public byte[] workbookForOnlyOffice(long id, String kind, String sheetName) {
        return onlyOfficeWorkbook(id, kind, sheetName).bytes;
    }

    @Override
    public String workbookFileNameForOnlyOffice(long id, String kind) {
        return onlyOfficeWorkbook(id, kind).fileName;
    }

    @Override
    public Map<String, Object> sheetInfoForOnlyOffice(long id, String kind) {
        return DeliveryRateWorkbookSupport.sheetInfo(onlyOfficeWorkbook(id, kind).bytes);
    }

    @Override
    public Map<String, Object> saveWorkbook(String kind, String remark, String fileName, byte[] bytes, String username) {
        String normalized = requireKind(kind);
        DeliveryRateWorkbookSupport.requireOnlyOfficeWorkbookKind(normalized);
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("没有读到保存后的表格");
        }
        DeliveryRateWorkbookSupport.OpenWorkbook open = DeliveryRateWorkbookSupport.toOpenable(bytes, fileName);
        Parsed parsed;
        try {
            parsed = parseFirstSheet(open.bytes);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("打不开这个 Excel：" + e.getMessage());
        }
        String name = fileName == null || fileName.trim().isEmpty() ? open.fileName : fileName.trim();
        return insert(normalized, name, remark, parsed, username, open.bytes);
    }

    private DeliveryRateWorkbookSupport.OpenWorkbook onlyOfficeWorkbook(long id, String kind) {
        return onlyOfficeWorkbook(id, kind, null);
    }

    private DeliveryRateWorkbookSupport.OpenWorkbook onlyOfficeWorkbook(long id, String kind, String sheetName) {
        String normalized = requireKind(kind);
        DeliveryRateWorkbookSupport.requireOnlyOfficeWorkbookKind(normalized);
        DeliveryRateVersion original = mapper.selectOriginal(id);
        if (original == null || !normalized.equals(original.getKind())) {
            throw new IllegalArgumentException("版本不存在");
        }
        DeliveryRateVersion detail = mapper.selectDetail(id);
        if (detail == null || !normalized.equals(detail.getKind())) {
            throw new IllegalArgumentException("版本不存在");
        }
        return DeliveryRateWorkbookSupport.openWorkbook(original, detail, sheetName);
    }

    @Override
    public void deleteVersion(long id, String kind) {
        String normalized = requireKind(kind);
        if (mapper.deleteByIdAndKind(id, normalized) <= 0) {
            throw new IllegalArgumentException("版本不存在");
        }
    }

    @Override
    public void deleteSapModelVersion(long id, String username) {
        DeliveryRateVersion row = mapper.selectDetail(id);
        if (row == null || !"sapmodel".equals(row.getKind()) || !isSapModelFourHeaders(row.getHeadersJson())) {
            throw new IllegalArgumentException("版本不存在");
        }
        String me = username == null ? "" : username.trim();
        String owner = row.getCreatedBy() == null ? "" : row.getCreatedBy().trim();
        if (me.isEmpty() || !me.equals(owner)) {
            throw new IllegalArgumentException("只能删除自己上传的版本");
        }
        if (mapper.deleteByIdAndKind(id, "sapmodel") <= 0) {
            throw new IllegalArgumentException("版本不存在");
        }
    }

    @Override
    public byte[] templateExcel(String kind) {
        return templateExcel(kind, "");
    }

    @Override
    public byte[] templateExcel(String kind, String authToken) {
        String normalized = requireKind(kind);
        if (!"sapmodel".equals(normalized)) {
            throw new IllegalArgumentException("这个页面没有模板");
        }
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("机种维护");
            Row row = sheet.createRow(0);
            XSSFCellStyle headerStyle = sapModelHeaderStyle(workbook);
            String[] headers = sapModelHeaderNames();
            for (int i = 0; i < headers.length; i++) {
                Cell cell = row.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, 18 * 256);
            }
            writeSapModelMacroSheet(workbook, authToken);
            workbook.write(out);
            return SapModelTemplateMacroInject.inject(out.toByteArray());
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("模板生成失败");
        }
    }

    @Override
    public byte[] sapModelDownloadExcel(long id, String kind, String authToken) {
        String normalized = requireKind(kind);
        if (!"sapmodel".equals(normalized)) {
            throw new IllegalArgumentException("这个页面没有这种下载");
        }
        Map<String, Object> data = getVersion(id, normalized);
        if (!isSapModelFourHeaderList(castHeaders(data.get("headers")))) {
            throw new IllegalArgumentException("版本不存在");
        }
        @SuppressWarnings("unchecked")
        List<List<String>> rows = (List<List<String>>) data.get("rows");
        return writeSapModelWorkbook(rows, authToken);
    }

    @Override
    public Map<String, Object> sapModelCurrent(String username, String scope) {
        boolean personal = !"all".equalsIgnoreCase(scope == null ? "" : scope.trim());
        String me = username == null ? "" : username.trim();
        List<List<String>> merged = mergeSapModelLatest(personal, me);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("headers", sapModelHeaderList());
        data.put("rows", merged);
        data.put("scope", personal ? "personal" : "all");
        data.put("originRow", 0);
        data.put("rowCount", merged.size());
        return data;
    }

    @Override
    public byte[] sapModelCurrentExcel(String username, String scope, String authToken) {
        Map<String, Object> data = sapModelCurrent(username, scope);
        @SuppressWarnings("unchecked")
        List<List<String>> rows = (List<List<String>>) data.get("rows");
        return writeSapModelWorkbook(rows, authToken);
    }

    private byte[] writeSapModelWorkbook(List<List<String>> rows, String authToken) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("机种维护");
            XSSFCellStyle headerStyle = sapModelHeaderStyle(workbook);
            Row headerRow = sheet.createRow(0);
            String[] headers = sapModelHeaderNames();
            int[] widths = new int[headers.length];
            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
                widths[i] = headers[i].length();
            }
            if (rows != null) {
                for (int r = 0; r < rows.size(); r++) {
                    List<String> line = rows.get(r);
                    Row row = sheet.createRow(r + 1);
                    for (int c = 0; c < headers.length; c++) {
                        String text = line != null && line.size() > c && line.get(c) != null ? line.get(c) : "";
                        row.createCell(c).setCellValue(text);
                        widths[c] = Math.max(widths[c], text.length());
                    }
                }
            }
            for (int c = 0; c < headers.length; c++) {
                sheet.setColumnWidth(c, Math.min(80, Math.max(18, widths[c] + 4)) * 256);
            }
            writeSapModelMacroSheet(workbook, authToken);
            workbook.write(out);
            return SapModelTemplateMacroInject.inject(out.toByteArray());
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("下载失败");
        }
    }

    private static XSSFCellStyle sapModelHeaderStyle(XSSFWorkbook workbook) {
        XSSFCellStyle headerStyle = workbook.createCellStyle();
        headerStyle.setFillForegroundColor(new XSSFColor(new byte[] { (byte) 0x92, (byte) 0xD0, (byte) 0x50 }, null));
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        XSSFFont headerFont = workbook.createFont();
        headerFont.setBold(true);
        headerStyle.setFont(headerFont);
        return headerStyle;
    }

    private static void writeSapModelMacroSheet(XSSFWorkbook workbook, String authToken) {
        Sheet cfg = workbook.createSheet("_机种维护");
        cfg.createRow(0).createCell(0).setCellValue(SapModelMacroLinks.currentBase());
        cfg.createRow(1).createCell(0).setCellValue("");
        workbook.setSheetVisibility(workbook.getSheetIndex(cfg), SheetVisibility.VERY_HIDDEN);
    }

    private static void requireSapModelHeaders(String kind, Parsed parsed) {
        if (!"sapmodel".equals(kind) || parsed == null) {
            return;
        }
        if (!isSapModelFourHeaderList(parsed.headers)) {
            throw new IllegalArgumentException("前十行十列里找不到机种-PC、机种-MC、PC、MC");
        }
    }

    private static void requireSapModelMc(String kind, Parsed parsed) {
        if (!"sapmodel".equals(kind) || parsed == null) {
            return;
        }
        Set<String> names = new LinkedHashSet<String>();
        boolean anyData = false;
        if (parsed.rows != null) {
            for (List<String> row : parsed.rows) {
                if (sapModelRowBlank(row)) {
                    continue;
                }
                anyData = true;
                String mc = sapModelCell(row, 3);
                if (mc.isEmpty()) {
                    throw new IllegalArgumentException("MC 不能为空");
                }
                names.add(mc);
            }
        }
        if (!anyData) {
            throw new IllegalArgumentException("上传内容里没有数据");
        }
        if (names.size() != 1) {
            throw new IllegalArgumentException("一份上传里 MC 只能是同一个人");
        }
    }

    private static String sapModelOwner(String kind, Parsed parsed, String username) {
        if (!"sapmodel".equals(kind) || parsed == null) {
            return username;
        }
        String mc = sapModelVersionMc(parsed.rows);
        return mc.isEmpty() ? username : mc;
    }

    private static String trimHeader(String value) {
        return value == null ? "" : value.trim();
    }

    private Map<String, Object> insert(String kind, String fileName, String remark, Parsed parsed, String username,
                                      byte[] original) {
        Integer max = mapper.selectMaxVersion(kind);
        int next = (max == null ? 0 : max) + 1;
        DeliveryRateVersion row = new DeliveryRateVersion();
        row.setKind(kind);
        row.setVersionNo(next);
        row.setFileName(trim(fileName, 260));
        row.setRemark(trim(remark, 500));
        row.setCreatedBy(trim(username, 120));
        row.setRowCount(parsed.rows.size());
        row.setCreatedAt(LocalDateTime.now());
        if (original != null && original.length > 0) {
            row.setFileBytes(original);
            row.setFileSize(original.length);
        }
        try {
            row.setHeadersJson(JSON.writeValueAsString(parsed.headers));
            if (parsed.colWidths != null || parsed.styleMap != null) {
                Map<String, Object> packed = new LinkedHashMap<>();
                packed.put("v", 2);
                packed.put("originRow", parsed.originRow);
                packed.put("colWidths", parsed.colWidths);
                packed.put("rowHeights", parsed.rowHeights);
                packed.put("merges", parsed.merges);
                packed.put("grid", parsed.rows);
                packed.put("styleMap", parsed.styleMap);
                packed.put("styleGrid", parsed.styleGrid);
                row.setRowsJson(JSON.writeValueAsString(packed));
            } else {
                row.setRowsJson(JSON.writeValueAsString(parsed.rows));
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("表格转存失败");
        }
        mapper.insertVersion(row);
        if (row.getId() == null) {
            for (DeliveryRateVersion saved : mapper.selectMetaByKind(kind)) {
                if (saved.getVersionNo() != null && saved.getVersionNo() == next) {
                    row.setId(saved.getId());
                    break;
                }
            }
        }
        Map<String, Object> data = meta(row);
        data.put("headers", parsed.headers);
        data.put("rows", parsed.rows);
        data.put("originRow", parsed.originRow);
        data.put("colWidths", parsed.colWidths);
        data.put("rowHeights", parsed.rowHeights);
        data.put("merges", parsed.merges);
        data.put("styleMap", parsed.styleMap);
        data.put("styleGrid", parsed.styleGrid);
        return data;
    }

    /**
     * 机种维护：在可见表的前十行、前十列里找机种-PC、机种-MC、PC、MC，读这四列下面的数据。
     */
    private static Parsed parseSapModelSheet(byte[] bytes) throws Exception {
        DataFormatter formatter = new DataFormatter();
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            if (workbook.getNumberOfSheets() <= 0) {
                throw new IllegalArgumentException("工作簿是空的");
            }
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            Sheet sheet = null;
            int headerRow = -1;
            int[] cols = null;
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                if (workbook.getSheetVisibility(i) != SheetVisibility.VISIBLE) {
                    continue;
                }
                Sheet candidate = workbook.getSheetAt(i);
                int[] found = findSapModelHeaders(candidate, formatter, evaluator);
                if (found != null) {
                    sheet = candidate;
                    headerRow = found[0];
                    cols = new int[] { found[1], found[2], found[3], found[4] };
                    break;
                }
            }
            if (sheet == null || cols == null) {
                throw new IllegalArgumentException("前十行十列里找不到机种-PC、机种-MC、PC、MC");
            }
            int last = sheet.getLastRowNum();
            int lastData = headerRow;
            for (int r = headerRow + 1; r <= last; r++) {
                if (!sapModelExcelRowBlank(sheet, r, cols, formatter, evaluator)) {
                    lastData = r;
                }
            }
            List<List<String>> rows = new ArrayList<List<String>>();
            for (int r = headerRow + 1; r <= lastData; r++) {
                List<String> line = new ArrayList<String>();
                for (int c = 0; c < cols.length; c++) {
                    line.add(cellText(cell(sheet, r, cols[c]), formatter, evaluator));
                }
                rows.add(line);
            }
            Parsed parsed = new Parsed(sapModelHeaderList(), rows);
            parsed.originRow = headerRow;
            List<Integer> colWidths = new ArrayList<Integer>();
            for (int c = 0; c < cols.length; c++) {
                colWidths.add(columnWidthPx(sheet, cols[c]));
            }
            parsed.colWidths = colWidths;
            List<Integer> rowHeights = new ArrayList<Integer>();
            rowHeights.add(rowHeightPx(sheet, headerRow));
            for (int r = headerRow + 1; r <= lastData; r++) {
                rowHeights.add(rowHeightPx(sheet, r));
            }
            parsed.rowHeights = rowHeights;
            return parsed;
        }
    }

    /** 前十行、前十列里找四个表头。找到则返回 {行, 机种-PC列, 机种-MC列, PC列, MC列}。 */
    private static int[] findSapModelHeaders(Sheet sheet, DataFormatter formatter, FormulaEvaluator evaluator) {
        String[] names = sapModelHeaderNames();
        int[] headerRows = new int[] { -1, -1, -1, -1 };
        int[] headerCols = new int[] { -1, -1, -1, -1 };
        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                String text = cellText(cell(sheet, r, c), formatter, evaluator).trim();
                for (int i = 0; i < names.length; i++) {
                    if (names[i].equals(text) && headerRows[i] < 0) {
                        headerRows[i] = r;
                        headerCols[i] = c;
                    }
                }
            }
        }
        for (int i = 0; i < names.length; i++) {
            if (headerRows[i] < 0) {
                return null;
            }
        }
        for (int i = 0; i < names.length; i++) {
            for (int j = i + 1; j < names.length; j++) {
                if (headerCols[i] == headerCols[j]) {
                    return null;
                }
            }
        }
        int headerRow = headerRows[0];
        for (int i = 1; i < names.length; i++) {
            if (headerRows[i] != headerRow) {
                throw new IllegalArgumentException("机种-PC、机种-MC、PC、MC 要在同一行");
            }
        }
        return new int[] { headerRow, headerCols[0], headerCols[1], headerCols[2], headerCols[3] };
    }

    private static String[] sapModelHeaderNames() {
        return new String[] { "机种-PC", "机种-MC", "PC", "MC" };
    }

    private static List<String> sapModelHeaderList() {
        List<String> headers = new ArrayList<String>();
        String[] names = sapModelHeaderNames();
        for (int i = 0; i < names.length; i++) {
            headers.add(names[i]);
        }
        return headers;
    }

    private static boolean isSapModelFourHeaderList(List<String> headers) {
        String[] names = sapModelHeaderNames();
        if (headers == null || headers.size() != names.length) {
            return false;
        }
        for (int i = 0; i < names.length; i++) {
            if (!names[i].equals(trimHeader(headers.get(i)))) {
                return false;
            }
        }
        return true;
    }

    private boolean isSapModelFourHeaders(String headersJson) {
        if (headersJson == null || headersJson.trim().isEmpty()) {
            return false;
        }
        try {
            return isSapModelFourHeaderList(JSON.readValue(headersJson, HEADER_TYPE));
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean sapModelExcelRowBlank(Sheet sheet, int row, int[] cols, DataFormatter formatter,
                                                FormulaEvaluator evaluator) {
        for (int i = 0; i < cols.length; i++) {
            if (!cellText(cell(sheet, row, cols[i]), formatter, evaluator).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static boolean sapModelRowBlank(List<String> row) {
        for (int i = 0; i < 4; i++) {
            if (!sapModelCell(row, i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String sapModelCell(List<String> row, int index) {
        if (row == null || row.size() <= index || row.get(index) == null) {
            return "";
        }
        return row.get(index).trim();
    }

    @SuppressWarnings("unchecked")
    private static List<String> castHeaders(Object raw) {
        if (raw instanceof List) {
            return (List<String>) raw;
        }
        return null;
    }

    private List<List<String>> mergeSapModelLatest(boolean personal, String me) {
        List<List<String>> merged = new ArrayList<List<String>>();
        Set<String> seenMc = new LinkedHashSet<String>();
        for (DeliveryRateVersion metaRow : mapper.selectMetaWithHeadersByKind("sapmodel")) {
            if (!isSapModelFourHeaders(metaRow.getHeadersJson())) {
                continue;
            }
            DeliveryRateVersion detail = mapper.selectDetail(metaRow.getId());
            if (detail == null) {
                continue;
            }
            List<List<String>> rows = readSapModelRows(detail);
            String mc = sapModelVersionMc(rows);
            if (mc.isEmpty() || seenMc.contains(mc)) {
                continue;
            }
            seenMc.add(mc);
            if (personal && !me.equals(mc)) {
                continue;
            }
            for (List<String> row : rows) {
                merged.add(padSapModelRow(row));
            }
        }
        return merged;
    }

    private List<List<String>> readSapModelRows(DeliveryRateVersion row) {
        try {
            JsonNode body = JSON.readTree(row.getRowsJson());
            if (body != null && body.isObject() && body.has("grid")) {
                return JSON.convertValue(body.get("grid"), ROW_TYPE);
            }
            return JSON.convertValue(body, ROW_TYPE);
        } catch (Exception e) {
            throw new IllegalArgumentException("版本数据损坏");
        }
    }

    private static String sapModelVersionMc(List<List<String>> rows) {
        if (rows == null) {
            return "";
        }
        for (List<String> row : rows) {
            String mc = sapModelCell(row, 3);
            if (!mc.isEmpty()) {
                return mc;
            }
        }
        return "";
    }

    private static List<String> padSapModelRow(List<String> row) {
        List<String> line = new ArrayList<String>();
        for (int i = 0; i < 4; i++) {
            line.add(row != null && row.size() > i && row.get(i) != null ? row.get(i) : "");
        }
        return line;
    }

    private static Parsed parseFirstSheet(byte[] bytes) throws Exception {
        DataFormatter formatter = new DataFormatter();
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            if (workbook.getNumberOfSheets() <= 0) {
                throw new IllegalArgumentException("工作簿是空的");
            }
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            Sheet sheet = workbook.getSheetAt(0);
            Bounds bounds = valuedBounds(sheet, formatter, evaluator);
            if (bounds.maxCol < 0 || bounds.minCol == Integer.MAX_VALUE) {
                throw new IllegalArgumentException("第一张表没有内容");
            }
            List<Integer> cols = new ArrayList<>();
            for (int c = bounds.minCol; c <= bounds.maxCol; c++) {
                if (!sheet.isColumnHidden(c)) {
                    cols.add(c);
                }
            }
            List<Integer> excelRows = new ArrayList<>();
            for (int r = bounds.minRow; r <= bounds.maxRow; r++) {
                Row row = sheet.getRow(r);
                if (row != null && row.getZeroHeight()) {
                    continue;
                }
                excelRows.add(r);
            }
            if (cols.isEmpty() || excelRows.isEmpty()) {
                throw new IllegalArgumentException("第一张表没有内容");
            }
            if (cols.size() > MAX_COLUMNS) {
                throw new IllegalArgumentException("有内容的列有 " + cols.size() + " 列，超过 " + MAX_COLUMNS + " 列上限");
            }
            if (excelRows.size() > MAX_ROWS) {
                throw new IllegalArgumentException("有内容的行有 " + excelRows.size() + " 行，超过 " + MAX_ROWS + " 行上限");
            }
            Map<Integer, Integer> colIndex = new HashMap<>();
            for (int i = 0; i < cols.size(); i++) {
                colIndex.put(cols.get(i), i);
            }
            Map<Integer, Integer> rowIndex = new HashMap<>();
            for (int i = 0; i < excelRows.size(); i++) {
                rowIndex.put(excelRows.get(i), i);
            }
            List<List<String>> grid = new ArrayList<>();
            List<Integer> rowHeights = new ArrayList<>();
            List<Map<String, Object>> styleMap = new ArrayList<>();
            Map<String, Integer> styleIds = new HashMap<>();
            List<Integer> styleGrid = new ArrayList<>();
            for (int excelRow : excelRows) {
                List<String> line = new ArrayList<>();
                for (int excelCol : cols) {
                    Cell source = cell(sheet, excelRow, excelCol);
                    line.add(cellText(source, formatter, evaluator));
                    styleGrid.add(styleId(workbook, source, styleMap, styleIds));
                }
                grid.add(line);
                rowHeights.add(rowHeightPx(sheet, excelRow));
            }
            placeMergeText(sheet, formatter, evaluator, rowIndex, colIndex, grid);
            List<Integer> colWidths = new ArrayList<>();
            for (int excelCol : cols) {
                colWidths.add(columnWidthPx(sheet, excelCol));
            }
            List<Map<String, Integer>> merges = visibleMerges(sheet, rowIndex, colIndex);
            List<String> headers = new ArrayList<>(grid.get(0));
            List<List<String>> rows = new ArrayList<>();
            if (grid.size() > 1) {
                rows.addAll(grid.subList(1, grid.size()));
            }
            Parsed parsed = new Parsed(headers, rows);
            parsed.originRow = excelRows.get(0);
            parsed.colWidths = colWidths;
            parsed.rowHeights = rowHeights;
            parsed.merges = merges;
            parsed.styleMap = styleMap;
            parsed.styleGrid = styleGrid;
            return parsed;
        }
    }

    private static Parsed normalizeGrid(List<String> rawHeaders, List<List<String>> rawRows) {
        if (rawHeaders == null || rawHeaders.isEmpty()) {
            throw new IllegalArgumentException("没有表头");
        }
        List<String> headers = new ArrayList<>();
        for (String header : rawHeaders) {
            headers.add(clip(header));
        }
        while (!headers.isEmpty() && headers.get(headers.size() - 1).isEmpty()) {
            headers.remove(headers.size() - 1);
        }
        if (headers.isEmpty()) {
            throw new IllegalArgumentException("没有表头");
        }
        if (headers.size() > MAX_COLUMNS) {
            throw new IllegalArgumentException("列数超过 " + MAX_COLUMNS + " 列上限");
        }
        fillHeaderNames(headers);
        List<List<String>> rows = new ArrayList<>();
        if (rawRows != null) {
            for (List<String> raw : rawRows) {
                List<String> cells = new ArrayList<>();
                boolean any = false;
                for (int c = 0; c < headers.size(); c++) {
                    String value = raw == null || c >= raw.size() ? "" : clip(raw.get(c));
                    if (!value.isEmpty()) {
                        any = true;
                    }
                    cells.add(value);
                }
                if (!any) {
                    continue;
                }
                rows.add(cells);
                if (rows.size() > MAX_ROWS) {
                    throw new IllegalArgumentException("数据超过 " + MAX_ROWS + " 行");
                }
            }
        }
        return new Parsed(headers, rows);
    }

    private static void fillHeaderNames(List<String> headers) {
        Map<String, Integer> seen = new HashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            String name = headers.get(i).isEmpty() ? ("列" + (i + 1)) : headers.get(i);
            int count = seen.getOrDefault(name, 0) + 1;
            seen.put(name, count);
            headers.set(i, count == 1 ? name : name + "(" + count + ")");
        }
    }

    /** 只有真正有内容的单元格才扩展行列。格式刷过的空格子、空合并区域都不算。 */
    private static Bounds valuedBounds(Sheet sheet, DataFormatter formatter, FormulaEvaluator evaluator) {
        Bounds bounds = new Bounds();
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (cell == null || cell.getCellType() == CellType.BLANK) {
                    continue;
                }
                if (cellText(cell, formatter, evaluator).isEmpty()) {
                    continue;
                }
                int rowIndex = cell.getRowIndex();
                bounds.minRow = Math.min(bounds.minRow, rowIndex);
                bounds.maxRow = Math.max(bounds.maxRow, rowIndex);
                bounds.minCol = Math.min(bounds.minCol, cell.getColumnIndex());
                bounds.maxCol = Math.max(bounds.maxCol, cell.getColumnIndex());
            }
        }
        return bounds;
    }

    /**
     * 前若干行里，非空单元格最多的那一行当表头。
     * 标题行通常只有一格，真正的表头会盖过它；并列时取更靠上的一行。
     */
    private static int findHeaderRow(Sheet sheet, Bounds bounds, int width,
                                     DataFormatter formatter, FormulaEvaluator evaluator,
                                     Map<Long, String> merged) {
        int scanEnd = Math.min(bounds.maxRow, bounds.minRow + HEADER_SCAN_ROWS - 1);
        int bestRow = bounds.minRow;
        int bestCount = -1;
        for (int r = bounds.minRow; r <= scanEnd; r++) {
            int count = 0;
            for (int c = 0; c < width; c++) {
                if (!cellAt(sheet, r, c, formatter, evaluator, merged).isEmpty()) {
                    count++;
                }
            }
            if (count > bestCount) {
                bestCount = count;
                bestRow = r;
            }
        }
        if (bestCount <= 0) {
            throw new IllegalArgumentException("第一张表没有内容");
        }
        return bestRow;
    }

    /** 合并单元格只有左上角有值。铺开时停在已有内容的行列里，不把空的合并区算进行列。 */
    private static Map<Long, String> mergeLookup(Sheet sheet, DataFormatter formatter, FormulaEvaluator evaluator,
                                                 Bounds bounds) {
        Map<Long, String> map = new HashMap<>();
        for (CellRangeAddress region : sheet.getMergedRegions()) {
            String text = cellText(cell(sheet, region.getFirstRow(), region.getFirstColumn()), formatter, evaluator);
            if (text.isEmpty()) {
                continue;
            }
            int rowStart = Math.max(region.getFirstRow(), bounds.minRow);
            int rowEnd = Math.min(region.getLastRow(), bounds.maxRow);
            int colEnd = Math.min(region.getLastColumn(), bounds.maxCol);
            for (int r = rowStart; r <= rowEnd; r++) {
                for (int c = region.getFirstColumn(); c <= colEnd; c++) {
                    map.put(key(r, c), text);
                }
            }
        }
        return map;
    }

    private static final class Bounds {
        private int minRow = Integer.MAX_VALUE;
        private int maxRow = -1;
        private int minCol = Integer.MAX_VALUE;
        private int maxCol = -1;
    }

    private static String cellAt(Sheet sheet, int rowIndex, int colIndex,
                                 DataFormatter formatter, FormulaEvaluator evaluator,
                                 Map<Long, String> merged) {
        String direct = cellText(cell(sheet, rowIndex, colIndex), formatter, evaluator);
        if (!direct.isEmpty()) {
            return direct;
        }
        String filled = merged.get(key(rowIndex, colIndex));
        return filled == null ? "" : filled;
    }

    private static Cell cell(Sheet sheet, int rowIndex, int colIndex) {
        Row row = sheet.getRow(rowIndex);
        return row == null ? null : row.getCell(colIndex);
    }

    private static long key(int rowIndex, int colIndex) {
        return (((long) rowIndex) << 32) | (colIndex & 0xffffffffL);
    }

    private static String cellText(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (cell == null) {
            return "";
        }
        try {
            if (evaluator != null && cell.getCellType() == CellType.FORMULA) {
                return clip(formatter.formatCellValue(cell, evaluator));
            }
            return clip(formatter.formatCellValue(cell));
        } catch (Exception e) {
            try {
                return clip(formatter.formatCellValue(cell));
            } catch (Exception ignored) {
                return "";
            }
        }
    }

    /** 合并区只有左上角有字。落到可见格子上，其余格子保持空白，展示时再用跨行跨列铺开。 */
    private static void placeMergeText(Sheet sheet, DataFormatter formatter, FormulaEvaluator evaluator,
                                       Map<Integer, Integer> rowIndex, Map<Integer, Integer> colIndex,
                                       List<List<String>> grid) {
        for (CellRangeAddress region : sheet.getMergedRegions()) {
            String text = cellText(cell(sheet, region.getFirstRow(), region.getFirstColumn()), formatter, evaluator);
            if (text.isEmpty()) {
                continue;
            }
            Integer row = null;
            Integer col = null;
            for (int r = region.getFirstRow(); r <= region.getLastRow() && row == null; r++) {
                row = rowIndex.get(r);
            }
            for (int c = region.getFirstColumn(); c <= region.getLastColumn() && col == null; c++) {
                col = colIndex.get(c);
            }
            if (row == null || col == null) {
                continue;
            }
            List<String> line = grid.get(row);
            if (line.get(col).isEmpty()) {
                line.set(col, text);
            }
        }
    }

    private static List<Map<String, Integer>> visibleMerges(Sheet sheet, Map<Integer, Integer> rowIndex,
                                                            Map<Integer, Integer> colIndex) {
        List<Map<String, Integer>> merges = new ArrayList<>();
        for (CellRangeAddress region : sheet.getMergedRegions()) {
            int rowStart = -1;
            int rowSpan = 0;
            for (int r = region.getFirstRow(); r <= region.getLastRow(); r++) {
                if (!rowIndex.containsKey(r)) {
                    continue;
                }
                if (rowStart < 0) {
                    rowStart = rowIndex.get(r);
                }
                rowSpan++;
            }
            int colStart = -1;
            int colSpan = 0;
            for (int c = region.getFirstColumn(); c <= region.getLastColumn(); c++) {
                if (!colIndex.containsKey(c)) {
                    continue;
                }
                if (colStart < 0) {
                    colStart = colIndex.get(c);
                }
                colSpan++;
            }
            if (rowStart < 0 || colStart < 0 || (rowSpan <= 1 && colSpan <= 1)) {
                continue;
            }
            Map<String, Integer> merge = new LinkedHashMap<>();
            merge.put("r", rowStart);
            merge.put("c", colStart);
            merge.put("rs", rowSpan);
            merge.put("cs", colSpan);
            merges.add(merge);
        }
        return merges;
    }

    private static int columnWidthPx(Sheet sheet, int col) {
        double chars = sheet.getColumnWidth(col) / 256.0;
        int px = (int) Math.floor(((256 * chars + Math.floor(128 / 7.0)) / 256.0) * 7) + 8;
        if (px < 36) {
            return 36;
        }
        return Math.min(px, 480);
    }

    private static int rowHeightPx(Sheet sheet, int rowIndex) {
        Row row = sheet.getRow(rowIndex);
        float points = row == null ? sheet.getDefaultRowHeightInPoints() : row.getHeightInPoints();
        if (points <= 0) {
            points = sheet.getDefaultRowHeightInPoints();
        }
        int px = Math.round(points * 96f / 72f);
        if (px < 18) {
            return 18;
        }
        return Math.min(px, 160);
    }

    private static Parsed keepGrid(List<String> rawHeaders, List<List<String>> rawRows, Map<String, Object> layout) {
        if (rawHeaders == null || rawHeaders.isEmpty()) {
            throw new IllegalArgumentException("没有表头");
        }
        List<String> headers = new ArrayList<>();
        for (String header : rawHeaders) {
            headers.add(clip(header));
        }
        if (headers.size() > MAX_COLUMNS) {
            throw new IllegalArgumentException("列数超过 " + MAX_COLUMNS + " 列上限");
        }
        List<List<String>> rows = new ArrayList<>();
        if (rawRows != null) {
            for (List<String> raw : rawRows) {
                List<String> cells = new ArrayList<>();
                for (int c = 0; c < headers.size(); c++) {
                    cells.add(raw == null || c >= raw.size() ? "" : clip(raw.get(c)));
                }
                rows.add(cells);
                if (rows.size() > MAX_ROWS) {
                    throw new IllegalArgumentException("数据超过 " + MAX_ROWS + " 行");
                }
            }
        }
        Parsed parsed = new Parsed(headers, rows);
        parsed.colWidths = JSON.convertValue(layout.get("colWidths"), new TypeReference<List<Integer>>() {
        });
        parsed.rowHeights = JSON.convertValue(layout.get("rowHeights"), new TypeReference<List<Integer>>() {
        });
        parsed.merges = JSON.convertValue(layout.get("merges"), new TypeReference<List<Map<String, Integer>>>() {
        });
        parsed.styleMap = JSON.convertValue(layout.get("styleMap"), new TypeReference<List<Map<String, Object>>>() {
        });
        parsed.styleGrid = JSON.convertValue(layout.get("styleGrid"), new TypeReference<List<Integer>>() {
        });
        Object origin = layout.get("originRow");
        if (origin instanceof Number) {
            parsed.originRow = ((Number) origin).intValue();
        }
        return parsed;
    }

    private static int styleId(Workbook workbook, Cell cell, List<Map<String, Object>> styleMap, Map<String, Integer> known) {
        Map<String, Object> style = readStyle(workbook, cell);
        if (style == null) {
            return 0;
        }
        String key = String.valueOf(style.get("bg")) + "|" + style.get("color") + "|" + style.get("bold")
                + "|" + style.get("size") + "|" + style.get("font") + "|" + style.get("align");
        Integer id = known.get(key);
        if (id != null) {
            return id;
        }
        styleMap.add(style);
        id = styleMap.size();
        known.put(key, id);
        return id;
    }

    private static Map<String, Object> readStyle(Workbook workbook, Cell cell) {
        if (cell == null) {
            return null;
        }
        CellStyle style = cell.getCellStyle();
        if (style == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        String bg = fillHex(style);
        if (bg != null && !"FFFFFF".equalsIgnoreCase(bg)) {
            out.put("bg", "#" + bg);
        }
        Font font = workbook.getFontAt(style.getFontIndex());
        if (font != null) {
            if (font.getBold()) {
                out.put("bold", Boolean.TRUE);
            }
            String color = fontHex(font);
            if (color != null && !"000000".equalsIgnoreCase(color)) {
                out.put("color", "#" + color);
            }
            short points = font.getFontHeightInPoints();
            if (points > 0 && points != 11) {
                out.put("size", Math.max(10, Math.round(points * 96f / 72f)));
            }
            String name = font.getFontName();
            if (name != null && !name.isEmpty() && !"Calibri".equalsIgnoreCase(name) && !"等线".equals(name)) {
                out.put("font", name);
            }
        }
        HorizontalAlignment align = style.getAlignment();
        if (align == HorizontalAlignment.CENTER) {
            out.put("align", "center");
        } else if (align == HorizontalAlignment.RIGHT) {
            out.put("align", "right");
        }
        return out.isEmpty() ? null : out;
    }

    private static String fillHex(CellStyle style) {
        if (!(style instanceof XSSFCellStyle) || style.getFillPattern() != FillPatternType.SOLID_FOREGROUND) {
            return null;
        }
        return xssfHex(((XSSFCellStyle) style).getFillForegroundColorColor());
    }

    private static String fontHex(Font font) {
        if (!(font instanceof XSSFFont)) {
            return null;
        }
        return xssfHex(((XSSFFont) font).getXSSFColor());
    }

    private static String xssfHex(XSSFColor color) {
        if (color == null) {
            return null;
        }
        byte[] rgb = color.getRGBWithTint();
        if (rgb == null || rgb.length < 3) {
            rgb = color.getRGB();
        }
        if (rgb == null || rgb.length < 3) {
            return null;
        }
        return String.format("%02X%02X%02X", rgb[0] & 255, rgb[1] & 255, rgb[2] & 255);
    }

    private static String clip(String value) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        if (text.length() > MAX_CELL) {
            return text.substring(0, MAX_CELL);
        }
        return text;
    }

    private static String trim(String value, int max) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        if (text.isEmpty()) {
            return null;
        }
        return text.length() > max ? text.substring(0, max) : text;
    }

    private static String requireKind(String kind) {
        String text = kind == null ? "" : kind.trim().toLowerCase();
        if (!"smt".equals(text) && !"pcb".equals(text) && !"inventory".equals(text) && !"outsource".equals(text) && !"expiry".equals(text) && !"projbom".equals(text) && !"reqmgmt".equals(text) && !"plancalc".equals(text) && !"orderdlv".equals(text) && !"bnboard".equals(text) && !"sapmodel".equals(text)) {
            throw new IllegalArgumentException("页面类型无效");
        }
        return text;
    }

    private static Map<String, Object> meta(DeliveryRateVersion row) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", row.getId());
        data.put("kind", row.getKind());
        data.put("versionNo", row.getVersionNo());
        data.put("fileName", row.getFileName());
        data.put("rowCount", row.getRowCount() == null ? 0 : row.getRowCount());
        data.put("remark", row.getRemark());
        data.put("createdBy", row.getCreatedBy());
        LocalDateTime createdAt = row.getCreatedAt();
        data.put("createdAt", createdAt == null ? "" : TIME_FMT.format(createdAt));
        data.put("hasOriginal", row.getFileSize() != null && row.getFileSize() > 0);
        return data;
    }

    private static final class Parsed {
        private final List<String> headers;
        private final List<List<String>> rows;
        private int originRow;
        private List<Integer> colWidths;
        private List<Integer> rowHeights;
        private List<Map<String, Integer>> merges;
        private List<Map<String, Object>> styleMap;
        private List<Integer> styleGrid;

        private Parsed(List<String> headers, List<List<String>> rows) {
            this.headers = headers;
            this.rows = rows;
        }
    }
}
