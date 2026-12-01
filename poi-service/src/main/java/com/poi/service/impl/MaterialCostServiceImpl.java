package com.poi.service.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.alibaba.fastjson.parser.Feature;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.poi.config.SecurityHardeningProperties;
import com.poi.entity.MaterialCostImportMaster;
import com.poi.mapper.MaterialCostImportMasterMapper;
import com.poi.service.ExcelFileService;
import com.poi.service.MaterialCostService;
import com.poi.service.ReportColumnSettingsService;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.util.IOUtils;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.hssf.util.HSSFColor;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

import org.apache.poi.ss.usermodel.DataFormatter;

/**
 * 物耗服务实现类
 */
@Slf4j
@Service
public class MaterialCostServiceImpl implements MaterialCostService {
    
    @Autowired
    private ExcelFileService excelFileService;
    
    @Autowired
    private MaterialCostImportMasterMapper importMasterMapper;
    
    @Autowired
    private ReportColumnSettingsService reportColumnSettingsService;

    @Autowired
    private SecurityHardeningProperties securityHardeningProperties;

    @Value("${pva.base-url:http://127.0.0.1:8082/pva-api}")
    private String pvaBaseUrl;

    /** 走代理，避免本类自调用跳过 importMaterialCost 的事务。 */
    @Autowired
    @Lazy
    private MaterialCostService materialCostServiceSelf;
    
    // 物耗报表类型常量
    private static final String REPORT_TYPE_MATERIAL_COST = "materialCost";
    static final String AUTO_PDM_REMARK_PREFIX = "AUTO_PDM:";
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importMaterialCost(MultipartFile file, Integer year, Integer month, String remarks) throws Exception {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        
        String fileName = file.getOriginalFilename();
        if (fileName == null || (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))) {
            throw new IllegalArgumentException("只支持Excel文件格式(.xlsx, .xls)");
        }
        
        if (year == null || month == null || month < 1 || month > 12) {
            throw new IllegalArgumentException("年份和月份不能为空，月份必须在1-12之间");
        }
        
        // 1. 自动生成版本号
        String version = generateNextVersion(year, month);
        
        // 2. 保存完整Excel文件到数据库（直接二进制存储）
        Integer fileId = null;
        try {
            fileId = excelFileService.uploadFile(file);
        } catch (Exception e) {
            log.warn("物耗导入：原文件保存失败，后续将无法导出原文件", e);
        }
        
        // 3. 读取Excel数据并转换为JSON（只解析第一个sheet）
        ExcelParseResult parseResult = readExcel(file);
        String dataJson = parseResult.dataJson;
        int dataRowCount = getJsonDataRowCount(dataJson);
        
        // 4. 保存导入记录到数据库（不再生成HTML文件路径）
        MaterialCostImportMaster master = new MaterialCostImportMaster();
        master.setYear(year);
        master.setMonth(month);
        master.setVersion(version);
        master.setRemarks(remarks);
        master.setFileId(fileId);
        master.setHtmlFilePath(null); // 不再生成HTML文件
        master.setDataJson(dataJson);
        master.setHeaderStyleJson(parseResult.headerStyleJson);
        master.setCreatedAt(LocalDateTime.now());
        
        importMasterMapper.insert(master);
        
        String result = String.format("导入成功！%d年%d月，版本：%s，导入ID：%d，数据行数：%d", 
            year, month, version, master.getImportId(), dataRowCount);
        
        // 返回结果，包含消息和文件ID
        Map<String, Object> resultMap = new HashMap<>();
        resultMap.put("message", result);
        resultMap.put("import_id", master.getImportId());
        if (fileId != null) {
            resultMap.put("file_id", fileId);
            resultMap.put("file_name", fileName);
            resultMap.put("file_saved", true);
        } else {
            resultMap.put("file_saved", false);
            resultMap.put("warning", "原文件未保存到数据库，将无法导出/查看原文件，请检查文件大小或联系管理员");
        }
        return resultMap;
    }

    @Override
    public Map<String, Object> importFromValueAnalysis(Integer year, Integer month) throws Exception {
        if (year == null || month == null || month < 1 || month > 12) {
            throw new IllegalArgumentException("年份和月份不能为空，月份必须在1-12之间");
        }
        String version = String.format("%04d%02d", year, month);
        MaterialCostImportMaster existing = findExistingValueAnalysisImport(year, month, version);
        if (existing != null) {
            Map<String, Object> already = new HashMap<>();
            already.put("message", "该版本已在物耗中");
            already.put("import_id", existing.getImportId());
            already.put("already_imported", true);
            return already;
        }
        Path tmp = null;
        try {
            DownloadedExcel downloaded = downloadRdConsumeExcel(version);
            tmp = downloaded.file;
            String fileName = materialCostFileName(downloaded.fileName);
            return materialCostServiceSelf.importMaterialCost(new FileBackedMultipartFile(fileName, tmp.toFile()),
                    year, month, "来自项目价值分析·研发物料消耗 " + version);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException e) {
                    log.warn("删除物耗同步临时文件失败 {}", tmp, e);
                }
            }
        }
    }

    /** 只查主键和备注，不把 data_json 读出来。 */
    private MaterialCostImportMaster findExistingValueAnalysisImport(Integer year, Integer month, String version) {
        LambdaQueryWrapper<MaterialCostImportMaster> wrapper = new LambdaQueryWrapper<>();
        wrapper.select(MaterialCostImportMaster::getImportId, MaterialCostImportMaster::getYear,
                MaterialCostImportMaster::getMonth, MaterialCostImportMaster::getVersion,
                MaterialCostImportMaster::getRemarks, MaterialCostImportMaster::getFileId);
        wrapper.eq(MaterialCostImportMaster::getYear, year);
        wrapper.eq(MaterialCostImportMaster::getMonth, month);
        wrapper.like(MaterialCostImportMaster::getRemarks, version);
        wrapper.orderByDesc(MaterialCostImportMaster::getImportId);
        wrapper.last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY");
        List<MaterialCostImportMaster> rows = importMasterMapper.selectList(wrapper);
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        return rows.get(0);
    }

    @Override
    public void syncUnparsedAnalysisSummaries() {
        List<String> versions;
        try {
            versions = fetchAnalysisSnapshotVersions();
        } catch (Exception e) {
            throw new IllegalStateException("读取分析汇总月份失败：" + e.getMessage(), e);
        }
        Set<String> done = parsedAnalysisVersions();
        int parsed = 0;
        int skipped = 0;
        for (String version : versions) {
            if (done.contains(version)) {
                skipped++;
                continue;
            }
            try {
                materialCostServiceSelf.saveParsedAnalysisSummary(version);
                parsed++;
                log.info("物耗已解析分析汇总 {}", version);
            } catch (Exception e) {
                log.warn("物耗解析分析汇总失败 {}: {}", version, e.getMessage());
            }
        }
        log.info("物耗分析汇总扫描结束：月份 {}，已解析过 {}，新解析 {}", versions.size(), skipped, parsed);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveParsedAnalysisSummary(String versionNo) throws Exception {
        String version = versionNo == null ? "" : versionNo.trim();
        if (!version.matches("\\d{6}")) {
            throw new IllegalArgumentException("版本号须为 YYYYMM");
        }
        int year = Integer.parseInt(version.substring(0, 4));
        int month = Integer.parseInt(version.substring(4, 6));
        if (month < 1 || month > 12) {
            throw new IllegalArgumentException("月份不合法：" + version);
        }
        if (findParsedAnalysis(version) != null) {
            return;
        }
        JSONObject report = fetchAnalysisSummary(version);
        JSONArray columns = report.getJSONArray("columns");
        JSONArray sourceRows = report.getJSONArray("rows");
        if (columns == null || sourceRows == null) {
            throw new IllegalArgumentException("分析汇总没有返回列或行：" + version);
        }
        List<String> columnOrder = new ArrayList<>();
        for (int i = 0; i < columns.size(); i++) {
            String name = columns.getString(i);
            if (name != null && !name.startsWith("_")) {
                columnOrder.add(name);
            }
        }
        JSONArray details = analysisDetailRows(sourceRows, columnOrder);
        MaterialCostImportMaster master = new MaterialCostImportMaster();
        master.setYear(year);
        master.setMonth(month);
        master.setVersion("PDM");
        master.setRemarks(AUTO_PDM_REMARK_PREFIX + version);
        master.setFileId(null);
        master.setHtmlFilePath(null);
        master.setDataJson(JSON.toJSONString(details));
        master.setHeaderStyleJson(buildHeaderStyleJson(Collections.<String, String>emptyMap(), columnOrder, Collections.<String, String>emptyMap()));
        master.setCreatedAt(LocalDateTime.now());
        importMasterMapper.insert(master);
    }

    private MaterialCostImportMaster findParsedAnalysis(String versionNo) {
        LambdaQueryWrapper<MaterialCostImportMaster> wrapper = new LambdaQueryWrapper<>();
        wrapper.select(MaterialCostImportMaster::getImportId, MaterialCostImportMaster::getRemarks);
        wrapper.eq(MaterialCostImportMaster::getRemarks, AUTO_PDM_REMARK_PREFIX + versionNo);
        wrapper.orderByDesc(MaterialCostImportMaster::getImportId);
        wrapper.last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY");
        List<MaterialCostImportMaster> rows = importMasterMapper.selectList(wrapper);
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        return rows.get(0);
    }

    private Set<String> parsedAnalysisVersions() {
        LambdaQueryWrapper<MaterialCostImportMaster> wrapper = new LambdaQueryWrapper<>();
        wrapper.select(MaterialCostImportMaster::getRemarks);
        wrapper.likeRight(MaterialCostImportMaster::getRemarks, AUTO_PDM_REMARK_PREFIX);
        List<MaterialCostImportMaster> rows = importMasterMapper.selectList(wrapper);
        Set<String> versions = new HashSet<>();
        if (rows == null) {
            return versions;
        }
        for (MaterialCostImportMaster row : rows) {
            String remarks = row.getRemarks() == null ? "" : row.getRemarks();
            if (remarks.startsWith(AUTO_PDM_REMARK_PREFIX)) {
                versions.add(remarks.substring(AUTO_PDM_REMARK_PREFIX.length()).trim());
            }
        }
        return versions;
    }

    private List<String> fetchAnalysisSnapshotVersions() throws IOException {
        JSONObject root = getPvaJson("/internal/analysis-summary-versions");
        JSONArray data = root.getJSONArray("data");
        List<String> versions = new ArrayList<>();
        if (data == null) {
            return versions;
        }
        for (int i = 0; i < data.size(); i++) {
            String version = data.getString(i);
            if (version != null && version.matches("\\d{6}")) {
                versions.add(version.trim());
            }
        }
        return versions;
    }

    private JSONObject fetchAnalysisSummary(String versionNo) throws IOException {
        JSONObject root = getPvaJson("/internal/analysis-summary?versionNo=" + versionNo);
        JSONObject data = root.getJSONObject("data");
        if (data == null) {
            throw new IllegalArgumentException("分析汇总是空的：" + versionNo);
        }
        return data;
    }

    private JSONObject getPvaJson(String pathAndQuery) throws IOException {
        String base = pvaBaseUrl == null ? "" : pvaBaseUrl.trim();
        if (base.isEmpty()) {
            throw new IllegalArgumentException("未配置价值分析地址");
        }
        String url = base.replaceAll("/+$", "") + pathAndQuery;
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(600000);
        conn.setRequestProperty("X-Pva-Internal", internalToken());
        conn.setRequestProperty("Accept", "application/json");
        int status = conn.getResponseCode();
        try {
            if (status < 200 || status >= 300) {
                String err = readLimited(conn.getErrorStream());
                throw new IllegalArgumentException("读取价值分析失败：" + status + (err.isEmpty() ? "" : " " + err));
            }
            String body;
            try (InputStream in = conn.getInputStream()) {
                body = new String(readAllBytes(in), StandardCharsets.UTF_8);
            }
            JSONObject root = JSON.parseObject(body);
            if (root == null || root.getIntValue("code") != 200) {
                String message = root == null ? "价值分析没有返回" : root.getString("message");
                throw new IllegalArgumentException(message == null ? "读取价值分析失败" : message);
            }
            return root;
        } finally {
            conn.disconnect();
        }
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        byte[] buf = new byte[8192];
        int n;
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        while ((n = in.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /** 丢掉分析汇总自己的合计行，只留项目明细，物耗页再按产品组折叠。 */
    private static JSONArray analysisDetailRows(JSONArray sourceRows, List<String> columnOrder) {
        Set<String> parentIds = new HashSet<>();
        for (int i = 0; i < sourceRows.size(); i++) {
            JSONObject row = sourceRows.getJSONObject(i);
            if (row == null) {
                continue;
            }
            String parent = textOf(row.get("_parent"));
            if (!parent.isEmpty()) {
                parentIds.add(parent);
            }
        }
        JSONArray details = new JSONArray();
        for (int i = 0; i < sourceRows.size(); i++) {
            JSONObject row = sourceRows.getJSONObject(i);
            if (row == null || !isAnalysisDetail(row, parentIds)) {
                continue;
            }
            JSONObject next = new JSONObject(true);
            for (String name : columnOrder) {
                next.put(name, row.get(name) == null ? "" : row.get(name));
            }
            details.add(next);
        }
        return details;
    }

    private static boolean isAnalysisDetail(JSONObject row, Set<String> parentIds) {
        String id = textOf(row.get("_id"));
        if (!id.isEmpty() && (parentIds.contains(id) || "total".equals(id) || "non-coherent".equals(id) || "coherent".equals(id))) {
            return false;
        }
        String name = textOf(row.get("项目清单"));
        String group = textOf(row.get("产品组"));
        if (name.isEmpty() || "合计".equals(name) || name.endsWith("汇总")) {
            return false;
        }
        return !"合计".equals(group) && !group.endsWith("汇总");
    }

    private static String textOf(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private DownloadedExcel downloadRdConsumeExcel(String version) throws IOException {
        String base = pvaBaseUrl == null ? "" : pvaBaseUrl.trim();
        if (base.isEmpty()) {
            throw new IllegalArgumentException("未配置价值分析地址");
        }
        String url = base.replaceAll("/+$", "") + "/internal/rd-consume-file?versionNo=" + version;
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(600000);
        conn.setRequestProperty("X-Pva-Internal", internalToken());
        conn.setRequestProperty("Accept", "*/*");
        int status = conn.getResponseCode();
        try {
            if (status < 200 || status >= 300) {
                String err = readLimited(conn.getErrorStream());
                throw new IllegalArgumentException("从价值分析取研发物料消耗失败：" + status
                        + (err.isEmpty() ? "" : " " + err));
            }
            String fileName = fileNameFromDisposition(conn.getHeaderField("Content-Disposition"),
                    "研发物料消耗_" + version + ".xlsx");
            String lower = fileName.toLowerCase();
            String ext = lower.endsWith(".xls") && !lower.endsWith(".xlsx") && !lower.endsWith(".xlsm")
                    ? ".xls" : ".xlsx";
            Path dir = Path.of(System.getProperty("user.dir"), "target", "import-tmp");
            Files.createDirectories(dir);
            Path tmp = Files.createTempFile(dir, "mc-pva-", ext);
            try (InputStream in = conn.getInputStream()) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            }
            if (Files.size(tmp) == 0) {
                Files.deleteIfExists(tmp);
                throw new IllegalArgumentException("价值分析返回的研发物料消耗文件是空的");
            }
            return new DownloadedExcel(fileName, tmp);
        } finally {
            conn.disconnect();
        }
    }

    private String internalToken() {
        String configured = securityHardeningProperties == null ? null : securityHardeningProperties.getInternalToken();
        return StringUtils.hasText(configured) ? configured.trim() : "rd-consume-sync";
    }

    private static String materialCostFileName(String fileName) {
        String name = fileName == null ? "" : fileName.trim();
        if (name.isEmpty()) {
            return "研发物料消耗.xlsx";
        }
        if (name.toLowerCase().endsWith(".xlsm")) {
            return name.substring(0, name.length() - 5) + ".xlsx";
        }
        return name;
    }

    private static String fileNameFromDisposition(String header, String fallback) {
        if (header == null || header.isEmpty()) {
            return fallback;
        }
        String lower = header.toLowerCase();
        int star = lower.indexOf("filename*=");
        if (star >= 0) {
            String value = header.substring(star + "filename*=".length()).trim();
            int semi = value.indexOf(';');
            if (semi >= 0) {
                value = value.substring(0, semi).trim();
            }
            int mark = value.indexOf("''");
            if (mark >= 0) {
                try {
                    String decoded = URLDecoder.decode(value.substring(mark + 2), StandardCharsets.UTF_8.name());
                    if (!decoded.isEmpty()) {
                        return decoded;
                    }
                } catch (Exception ignored) {
                    // 退回 filename=
                }
            }
        }
        int plain = lower.indexOf("filename=");
        if (plain >= 0) {
            String value = header.substring(plain + "filename=".length()).trim();
            int semi = value.indexOf(';');
            if (semi >= 0) {
                value = value.substring(0, semi).trim();
            }
            if (value.startsWith("\"") && value.endsWith("\"") && value.length() >= 2) {
                value = value.substring(1, value.length() - 1);
            }
            if (!value.isEmpty()) {
                return value;
            }
        }
        return fallback;
    }

    private static String readLimited(InputStream in) {
        if (in == null) {
            return "";
        }
        try (InputStream input = in) {
            byte[] buf = new byte[1024];
            int n = input.read(buf);
            if (n <= 0) {
                return "";
            }
            return new String(buf, 0, n, StandardCharsets.UTF_8).replace('\n', ' ').trim();
        } catch (IOException e) {
            return "";
        }
    }

    private static final class DownloadedExcel {
        private final String fileName;
        private final Path file;

        private DownloadedExcel(String fileName, Path file) {
            this.fileName = fileName;
            this.file = file;
        }
    }

    private static final class FileBackedMultipartFile implements MultipartFile {
        private final String fileName;
        private final File file;

        private FileBackedMultipartFile(String fileName, File file) {
            this.fileName = fileName;
            this.file = file;
        }

        @Override
        public String getName() {
            return "file";
        }

        @Override
        public String getOriginalFilename() {
            return fileName;
        }

        @Override
        public String getContentType() {
            return fileName.toLowerCase().endsWith(".xls") && !fileName.toLowerCase().endsWith(".xlsx")
                    ? "application/vnd.ms-excel"
                    : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        }

        @Override
        public boolean isEmpty() {
            return file.length() == 0;
        }

        @Override
        public long getSize() {
            return file.length();
        }

        @Override
        public byte[] getBytes() throws IOException {
            return Files.readAllBytes(file.toPath());
        }

        @Override
        public InputStream getInputStream() throws IOException {
            return new FileInputStream(file);
        }

        @Override
        public void transferTo(File dest) throws IOException {
            Files.copy(file.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
    
    /**
     * 根据年月自动生成下一个版本号
     * 格式：v1, v2, v3...
     */
    private String generateNextVersion(Integer year, Integer month) {
        String maxVersion = getMaxVersionByYearMonth(year, month);
        if (maxVersion == null || maxVersion.isEmpty()) {
            // 该年月下没有记录，返回v1
            return "v1";
        }
        
        // 提取版本号中的数字部分
        try {
            String versionNum = maxVersion.replaceAll("[^0-9]", "");
            if (versionNum.isEmpty()) {
                return "v1";
            }
            int nextVersionNum = Integer.parseInt(versionNum) + 1;
            return "v" + nextVersionNum;
        } catch (Exception e) {
            log.warn("解析版本号失败：{}，使用默认版本v1", maxVersion, e);
            return "v1";
        }
    }
    
    /**
     * 读取Excel文件并转换为JSON格式
     * 规则：
     * 1. 只读取第一个工作表（sheet[0]），其他sheet不解析，但会跟随原文件一起存储到数据库
     * 2. 第一行跳过（忽略）
     * 3. 第二行作为表头（key）
     * 4. 从第三行开始读取数据（value）
     * 格式：[{key1: value1, key2: value2, ...}, {key1: value3, key2: value4, ...}, ...]
     * 
     * 注意：此方法只解析第一个sheet用于数据导入，完整的Excel文件（包含所有sheet）会在importMaterialCost方法中
     * 通过excelFileService.uploadFile(file)原样保存到数据库，确保所有sheet都被保留。
     */
    private boolean isEffectivelyEmptyCellValue(String formattedValue) {
        if (formattedValue == null) {
            return true;
        }
        String s = formattedValue.trim();
        if (s.isEmpty() || "-".equals(s)) {
            return true;
        }
        String numericLike = s.replace(",", "").replace("，", "");
        return "0".equals(numericLike) || "0.0".equals(numericLike);
    }

    private boolean columnHasEffectiveValue(Sheet sheet, int columnIndex, DataFormatter dataFormatter) {
        for (int i = 2; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) {
                continue;
            }
            Cell cell = row.getCell(columnIndex);
            if (cell == null) {
                continue;
            }
            String formatted = dataFormatter.formatCellValue(cell);
            if (!isEffectivelyEmptyCellValue(formatted)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 包含有效表头或有数据的最后一列之前的所有列（含空表头列）
     */
    private List<Integer> resolveIncludedColumnIndices(List<String> headers, Sheet sheet, DataFormatter dataFormatter) {
        if (headers.isEmpty()) {
            return Collections.emptyList();
        }
        int lastMeaningful = -1;
        for (int j = 0; j < headers.size(); j++) {
            String header = headers.get(j);
            boolean hasNamedHeader = header != null && !header.isEmpty() && !header.matches("列\\d+");
            if (hasNamedHeader || columnHasEffectiveValue(sheet, j, dataFormatter)) {
                lastMeaningful = j;
            }
        }
        if (lastMeaningful < 0) {
            return Collections.emptyList();
        }
        List<Integer> included = new ArrayList<>();
        for (int j = 0; j <= lastMeaningful; j++) {
            included.add(j);
        }
        return included;
    }

    /** 空表头列使用唯一内部键，前端展示为空表头 */
    private String headerKeyForColumn(int columnIndex, String header) {
        if (header != null && !header.isEmpty() && !header.matches("列\\d+")) {
            return header;
        }
        return "__EMPTY_COL_" + columnIndex + "__";
    }

    private Object normalizeFullyEmptyColumnValue(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof BigDecimal) {
            return ((BigDecimal) value).compareTo(BigDecimal.ZERO) == 0 ? "" : value;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue() == 0.0d ? "" : value;
        }
        if (value instanceof String) {
            String s = ((String) value).trim();
            if (s.isEmpty() || "-".equals(s)) {
                return "";
            }
            String numericLike = s.replace(",", "").replace("，", "");
            if ("0".equals(numericLike) || "0.0".equals(numericLike)) {
                return "";
            }
        }
        return value;
    }

    private static class ExcelParseResult {
        private final String dataJson;
        private final String headerStyleJson;

        private ExcelParseResult(String dataJson, String headerStyleJson) {
            this.dataJson = dataJson;
            this.headerStyleJson = headerStyleJson;
        }
    }

    private String buildHeaderStyleJson(Map<String, String> headerColors, List<String> columnOrder,
                                        Map<String, String> parentHeaders) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("colors", headerColors != null ? headerColors : Collections.emptyMap());
        meta.put("columnOrder", columnOrder != null ? columnOrder : Collections.emptyList());
        meta.put("parentHeaders", parentHeaders != null ? parentHeaders : Collections.emptyMap());
        return JSON.toJSONString(meta);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseHeaderStyleMeta(String headerStyleJson) {
        Map<String, Object> fallback = new LinkedHashMap<>();
        fallback.put("colors", Collections.emptyMap());
        fallback.put("columnOrder", Collections.emptyList());
        fallback.put("parentHeaders", Collections.emptyMap());
        if (headerStyleJson == null || headerStyleJson.trim().isEmpty()) {
            return fallback;
        }
        try {
            Map<String, Object> parsed = JSON.parseObject(headerStyleJson, Feature.OrderedField);
            if (parsed == null || parsed.isEmpty()) {
                return fallback;
            }
            if (parsed.containsKey("colors") || parsed.containsKey("columnOrder") || parsed.containsKey("parentHeaders")) {
                if (!parsed.containsKey("colors")) {
                    parsed.put("colors", Collections.emptyMap());
                }
                if (!parsed.containsKey("columnOrder")) {
                    parsed.put("columnOrder", Collections.emptyList());
                }
                if (!parsed.containsKey("parentHeaders")) {
                    parsed.put("parentHeaders", Collections.emptyMap());
                }
                return parsed;
            }
            Map<String, Object> legacy = new LinkedHashMap<>();
            legacy.put("colors", parsed);
            legacy.put("columnOrder", Collections.emptyList());
            legacy.put("parentHeaders", Collections.emptyMap());
            return legacy;
        } catch (Exception e) {
            log.warn("解析表头样式元数据失败", e);
            return fallback;
        }
    }

    /**
     * 从单元格样式中提取背景色（#RRGGBB）
     */
    private String extractCellBackgroundHex(Cell cell, Workbook workbook) {
        if (cell == null || workbook == null) {
            return null;
        }
        try {
            CellStyle style = cell.getCellStyle();
            if (style == null) {
                return null;
            }
            FillPatternType fillPattern = style.getFillPattern();
            if (fillPattern == null || fillPattern == FillPatternType.NO_FILL) {
                return null;
            }

            Color fgColor = style.getFillForegroundColorColor();
            if (fgColor instanceof XSSFColor) {
                XSSFColor xssfColor = (XSSFColor) fgColor;
                byte[] rgb = xssfColor.getRGBWithTint();
                if (rgb == null) {
                    rgb = xssfColor.getRGB();
                }
                if (rgb != null && rgb.length >= 3) {
                    return String.format("#%02X%02X%02X",
                            rgb[0] & 0xFF, rgb[1] & 0xFF, rgb[2] & 0xFF);
                }
            }

            short colorIndex = style.getFillForegroundColor();
            if (colorIndex >= 0) {
                if (workbook instanceof HSSFWorkbook) {
                    HSSFColor hssfColor = ((HSSFWorkbook) workbook).getCustomPalette().getColor(colorIndex);
                    if (hssfColor != null) {
                        short[] triplet = hssfColor.getTriplet();
                        if (triplet != null && triplet.length >= 3) {
                            return String.format("#%02X%02X%02X", triplet[0], triplet[1], triplet[2]);
                        }
                    }
                }
                HSSFColor indexed = HSSFColor.getIndexHash().get((int) colorIndex);
                if (indexed != null) {
                    short[] triplet = indexed.getTriplet();
                    if (triplet != null && triplet.length >= 3) {
                        return String.format("#%02X%02X%02X", triplet[0], triplet[1], triplet[2]);
                    }
                }
            }
        } catch (Exception e) {
            log.debug("读取表头单元格背景色失败", e);
        }
        return null;
    }

    /** 读取 Excel 第 1 行（索引 0）合并单元格/单元格文本，作为子列的分组表头 */
    private String resolveParentHeaderLabel(Sheet sheet, Row parentRow, int columnIndex, DataFormatter dataFormatter) {
        if (parentRow == null) {
            return null;
        }
        try {
            for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
                CellRangeAddress region = sheet.getMergedRegion(i);
                if (region.getFirstRow() <= 0 && region.getLastRow() >= 0
                        && columnIndex >= region.getFirstColumn() && columnIndex <= region.getLastColumn()) {
                    Cell cell = parentRow.getCell(region.getFirstColumn());
                    if (cell != null) {
                        String value = dataFormatter.formatCellValue(cell);
                        if (value != null) {
                            value = value.trim();
                            if (!value.isEmpty()) {
                                return value;
                            }
                        }
                    }
                }
            }
            Cell cell = parentRow.getCell(columnIndex);
            if (cell != null) {
                String value = dataFormatter.formatCellValue(cell);
                if (value != null) {
                    value = value.trim();
                    if (!value.isEmpty()) {
                        return value;
                    }
                }
            }
        } catch (Exception e) {
            log.debug("读取物耗表头分组标签失败, columnIndex={}", columnIndex, e);
        }
        return null;
    }

    private ExcelParseResult readExcel(MultipartFile file) throws Exception {
        List<Map<String, Object>> dataList = new ArrayList<>();
        Map<String, String> headerColors = new LinkedHashMap<>();
        List<String> columnOrder = new ArrayList<>();
        Map<String, String> parentHeaders = new LinkedHashMap<>();
        DataFormatter dataFormatter = new DataFormatter();
        
        Workbook workbook = null;
        InputStream inputStream = null;
        
        try {
            inputStream = file.getInputStream();
            // 研发物料消耗里单个 ZIP 条目会超过 POI 默认 100MB，不抬上限就会同步失败
            IOUtils.setByteArrayMaxOverride(512 * 1024 * 1024);
            
            // 注意：WorkbookFactory.create()在创建Workbook时，对于XLSX文件会读取ZIP文件结构
            // 这包括所有sheet的元数据（sheet名称、索引等），但不会立即解析所有sheet的内容
            // 我们通过只访问第一个sheet来避免解析其他sheet的实际数据内容
            // 这是POI的限制，无法完全避免读取ZIP结构，但我们可以最小化影响
            workbook = WorkbookFactory.create(inputStream);
            
            // 只读取第一个工作表（索引0），其他sheet完全不处理
            Sheet sheet = workbook.getSheetAt(0);
            
            // 第 1 行（索引 0）为分组表头；第 2 行（索引 1）为列名
            Row parentHeaderRow = sheet.getRow(0);
            Row headerRow = sheet.getRow(1);
            if (headerRow == null) {
                return new ExcelParseResult("[]", "{}");
            }
            
            // 读取表头（第二行的所有列，作为key）
            List<String> headers = new ArrayList<>();
            // 记录哪些列是百分比格式（通过检查表头行的格式）
            Set<Integer> percentageColumnIndices = new HashSet<>();
            
            for (int j = 0; j < headerRow.getLastCellNum(); j++) {
                Cell cell = headerRow.getCell(j);
                String headerValue = dataFormatter.formatCellValue(cell);
                if (headerValue == null) {
                    headerValue = "";
                } else {
                    headerValue = headerValue.trim();
                }
                // 空表头不生成“列N”占位名，后续会跳过整列
                headers.add(headerValue);
                
                // 尝试读取单元格格式，检查是否为百分比格式
                if (cell != null) {
                    try {
                        CellStyle cellStyle = cell.getCellStyle();
                        if (cellStyle != null) {
                            String dataFormat = cellStyle.getDataFormatString();
                            // 如果格式字符串包含"%"或格式代码是百分比格式（如0.00%），则标记为百分比列
                            if (dataFormat != null && (dataFormat.contains("%") || 
                                dataFormat.matches(".*0+%.*") || 
                                dataFormat.matches(".*0\\.0+%.*"))) {
                                percentageColumnIndices.add(j);
                            }
                        }
                    } catch (Exception e) {
                        // 如果无法读取格式，忽略（后续在UI中硬编码处理）
                    }
                }
            }
            
            // 识别产品组列（查找包含"产品组"的列）
            Integer productGroupColumnIndex = null;
            for (int j = 0; j < headers.size(); j++) {
                String header = headers.get(j);
                if (isProductGroupHeader(header)) {
                    productGroupColumnIndex = j;
                    break;
                }
            }
            
            // 确定需要解析的列（有表头且该列至少有一个非空有效值）
            List<Integer> includedColumnIndices = resolveIncludedColumnIndices(headers, sheet, dataFormatter);
            if (includedColumnIndices.isEmpty()) {
                return new ExcelParseResult("[]", "{}");
            }

            Map<String, String> parsedHeaderColors = new LinkedHashMap<>();
            Map<String, String> parsedParentHeaders = new LinkedHashMap<>();
            List<String> parsedColumnOrder = new ArrayList<>();
            for (int j : includedColumnIndices) {
                String headerKey = headerKeyForColumn(j, headers.get(j));
                parsedColumnOrder.add(headerKey);
                Cell headerCell = headerRow.getCell(j);
                String bgHex = extractCellBackgroundHex(headerCell, workbook);
                if (bgHex != null) {
                    parsedHeaderColors.put(headerKey, bgHex);
                }
                String parentLabel = resolveParentHeaderLabel(sheet, parentHeaderRow, j, dataFormatter);
                if (parentLabel != null) {
                    String childLabel = headers.get(j);
                    boolean childHasName = childLabel != null && !childLabel.isEmpty() && !childLabel.matches("列\\d+");
                    if (childHasName && !parentLabel.equals(childLabel.trim())) {
                        parsedParentHeaders.put(headerKey, parentLabel);
                    }
                }
            }
            headerColors = parsedHeaderColors;
            columnOrder = parsedColumnOrder;
            parentHeaders = parsedParentHeaders;

            Set<Integer> fullyEmptyColumns = new HashSet<>();
            for (int j : includedColumnIndices) {
                if (!columnHasEffectiveValue(sheet, j, dataFormatter)) {
                    fullyEmptyColumns.add(j);
                }
            }
            
            // 读取数据行（从第三行开始，索引从2开始）
            List<Map<String, Object>> rawDataList = new ArrayList<>();
            for (int i = 2; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null) {
                    continue;
                }
                
                // 检查是否为空行（仅检查有效列）
                boolean isEmptyRow = true;
                for (int j : includedColumnIndices) {
                    Cell cell = row.getCell(j);
                    if (cell != null) {
                        String value = dataFormatter.formatCellValue(cell);
                        if (value != null && !value.trim().isEmpty()) {
                            isEmptyRow = false;
                            break;
                        }
                    }
                }
                
                // 如果是空行，跳过
                if (isEmptyRow) {
                    continue;
                }
                
                // 如果识别到产品组列，检查该行的产品组值
                if (productGroupColumnIndex != null) {
                    Cell productGroupCell = row.getCell(productGroupColumnIndex);
                    if (productGroupCell != null) {
                        // 读取产品组单元格的实际值（如果是公式，读取计算结果）
                        String productGroupValue = null;
                        try {
                            if (productGroupCell.getCellType() == CellType.FORMULA) {
                                // 公式类型：读取计算结果
                                CellType resultType = productGroupCell.getCachedFormulaResultType();
                                if (resultType == CellType.STRING) {
                                    productGroupValue = productGroupCell.getStringCellValue();
                                } else {
                                    productGroupValue = dataFormatter.formatCellValue(productGroupCell);
                                }
                            } else {
                                // 非公式类型：直接读取
                                productGroupValue = dataFormatter.formatCellValue(productGroupCell);
                                }
                            } catch (Exception e) {
                                productGroupValue = dataFormatter.formatCellValue(productGroupCell);
                            }
                        
                        // 去除产品组值的前后空格
                        if (productGroupValue != null) {
                            productGroupValue = productGroupValue.trim();
                        }
                        
                        // 如果产品组值为空，跳过该行（不读取到数据库）
                        if (productGroupValue == null || productGroupValue.isEmpty()) {
                            continue; // 跳过该行，不读取到数据库
                        }
                        
                        // 如果产品组列的值包含"汇总"，跳过该行（不读取到数据库）
                        // 特殊处理：产品组为"成研 汇总"或"成研汇总"的数据不过滤，需要导入
                        if (productGroupValue.contains("汇总")) {
                            // 检查是否为"成研 汇总"或"成研汇总"（支持有空格和没空格两种格式）
                            // 使用模糊匹配：同时包含"成研"和"汇总"
                            boolean isChengYanSummary = productGroupValue.contains("成研") && productGroupValue.contains("汇总");
                            if (isChengYanSummary) {
                                // 是"成研 汇总"或"成研汇总"，继续处理，不跳过
                                log.debug("保留成研汇总数据: {}", productGroupValue);
                            } else {
                                // 不是"成研 汇总"，跳过该行
                                continue; // 跳过该行，不读取到数据库
                            }
                        }
                    } else {
                        // 产品组单元格为null，跳过该行
                        continue; // 跳过该行，不读取到数据库
                    }
                }
                
                // 读取该行的数据（详情数据，不包含汇总行）
                
                // 读取该行的数据
                Map<String, Object> rowData = new LinkedHashMap<>();
                for (int j : includedColumnIndices) {
                    Cell cell = row.getCell(j);
                    Object value = null;
                    
                    if (cell != null) {
                        // 检查该列是否为百分比格式列
                        boolean isPercentageColumn = percentageColumnIndices.contains(j);
                        
                        if (isPercentageColumn) {
                            // 百分比列：读取原始数值（可能是0.856），转换为整数百分比（如：86%）
                            try {
                                if (cell.getCellType() == CellType.NUMERIC || 
                                    (cell.getCellType() == CellType.FORMULA && 
                                     cell.getCachedFormulaResultType() == CellType.NUMERIC)) {
                                    // 读取原始数值（Excel中百分比格式存储的是小数，如0.856表示85.6%）
                                    double numericValue = cell.getNumericCellValue();
                                    // 转换为百分比并四舍五入到整数（如：0.856 -> 86%）
                                    int percentageValue = (int) Math.round(numericValue * 100);
                                    value = percentageValue + "%";
                                } else {
                                    // 其他类型：使用格式化值
                                    String formattedValue = dataFormatter.formatCellValue(cell);
                                    value = formattedValue != null ? formattedValue : "";
                                }
                            } catch (Exception e) {
                                String formattedValue = dataFormatter.formatCellValue(cell);
                                value = formattedValue != null ? formattedValue : "";
                            }
                        } else {
                            // 非百分比列：根据单元格类型决定存储格式
                            switch (cell.getCellType()) {
                                case NUMERIC:
                                    // 数值类型：使用BigDecimal保留精度（财务数据）
                                    if (DateUtil.isCellDateFormatted(cell)) {
                                        // 日期类型：转换为字符串
                                        value = dataFormatter.formatCellValue(cell);
                                    } else {
                                        // 数值类型：使用BigDecimal保留精度
                                        double numericValue = cell.getNumericCellValue();
                                        value = BigDecimal.valueOf(numericValue);
                                    }
                                    break;
                            case STRING:
                                // 字符串类型：去除前后空格
                                String stringValue = cell.getStringCellValue();
                                if (stringValue != null) {
                                    stringValue = stringValue.trim();
                                }
                                value = (stringValue == null || stringValue.isEmpty()) ? "" : stringValue;
                                break;
                            case BOOLEAN:
                                // 布尔类型：转换为字符串
                                value = String.valueOf(cell.getBooleanCellValue());
                                break;
                                case FORMULA:
                                    // 公式类型：读取计算后的实际值，而不是公式本身
                                    try {
                                        // 获取公式计算后的结果类型
                                        CellType formulaResultType = cell.getCachedFormulaResultType();
                                        
                                        if (formulaResultType == CellType.NUMERIC) {
                                            // 数值结果：使用BigDecimal保留精度
                                            if (DateUtil.isCellDateFormatted(cell)) {
                                                // 日期类型：转换为字符串
                                                value = dataFormatter.formatCellValue(cell);
                                            } else {
                                                // 数值类型：使用BigDecimal保留精度
                                                double numericValue = cell.getNumericCellValue();
                                                value = BigDecimal.valueOf(numericValue);
                                            }
                                        } else if (formulaResultType == CellType.STRING) {
                                            // 字符串结果：直接使用
                                            value = cell.getStringCellValue();
                                            if (value == null) {
                                                value = "";
                                            }
                                        } else if (formulaResultType == CellType.BOOLEAN) {
                                            // 布尔结果：转换为字符串
                                            value = String.valueOf(cell.getBooleanCellValue());
                                        } else {
                                            // 其他类型：使用格式化值（这会获取计算后的值）
                                            value = dataFormatter.formatCellValue(cell);
                                            if (value == null) {
                                                value = "";
                                            }
                                        }
                                    } catch (Exception e) {
                                        // 使用DataFormatter会自动获取公式的计算结果
                                        value = dataFormatter.formatCellValue(cell);
                                        if (value == null) {
                                            value = "";
                                        }
                                    }
                                    break;
                                case BLANK:
                                    // 空白单元格：空字符串
                                    value = "";
                                    break;
                                default:
                                    // 其他类型：使用格式化值
                                    value = dataFormatter.formatCellValue(cell);
                                    if (value == null) {
                                        value = "";
                                    }
                                    break;
                            }
                        }
                    } else {
                        // 单元格为null：空字符串
                        value = "";
                    }
                    
                    String header = headerKeyForColumn(j, headers.get(j));
                    // 如果是产品组列，对值进行去空处理
                    if (productGroupColumnIndex != null && j == productGroupColumnIndex) {
                        if (value != null) {
                            // 转换为字符串并去除前后空格
                            String strValue = value.toString().trim();
                            if (strValue.isEmpty()) {
                                value = null; // 空值设为null，后续会被过滤
                            } else {
                                value = strValue; // 使用去空后的值
                            }
                        }
                    }
                    if (fullyEmptyColumns.contains(j)) {
                        value = normalizeFullyEmptyColumnValue(value);
                    }
                    rowData.put(header, value);
                }
                rawDataList.add(rowData);
            }
            
            dataList = rawDataList;
            
        } finally {
            // 尽快关闭workbook和inputStream，释放资源
            if (workbook != null) {
                try {
                    workbook.close();
                } catch (Exception e) {
                    log.warn("关闭workbook失败", e);
                }
            }
            if (inputStream != null) {
                try {
                    inputStream.close();
                } catch (Exception e) {
                    log.warn("关闭inputStream失败", e);
                }
            }
        }
        
        // 转换为JSON字符串
        return new ExcelParseResult(
                JSON.toJSONString(dataList),
                buildHeaderStyleJson(headerColors, columnOrder, parentHeaders)
        );
    }
    
    /**
     * 获取JSON数据中的行数
     */
    private int getJsonDataRowCount(String dataJson) {
        if (dataJson == null || dataJson.trim().isEmpty() || dataJson.equals("[]")) {
            return 0;
        }
        try {
            List<?> dataList = JSON.parseArray(dataJson);
            return dataList != null ? dataList.size() : 0;
        } catch (Exception e) {
            log.warn("解析JSON数据失败", e);
            return 0;
        }
    }
    
    @Override
    public List<MaterialCostImportMaster> getAllImports() {
        return importMasterMapper.selectList(null);
    }
    
    @Override
    public List<MaterialCostImportMaster> getVersionList(Integer year, Integer month) {
        // 按导入ID降序排序，获取最新版本
        LambdaQueryWrapper<MaterialCostImportMaster> wrapper = new LambdaQueryWrapper<>();
        if (year != null) {
            wrapper.eq(MaterialCostImportMaster::getYear, year);
        }
        if (month != null) {
            wrapper.eq(MaterialCostImportMaster::getMonth, month);
        }
        wrapper.select(MaterialCostImportMaster::getImportId, MaterialCostImportMaster::getYear,
                MaterialCostImportMaster::getMonth, MaterialCostImportMaster::getVersion,
                MaterialCostImportMaster::getRemarks, MaterialCostImportMaster::getFileId,
                MaterialCostImportMaster::getHtmlFilePath, MaterialCostImportMaster::getCreatedAt);
        wrapper.orderByDesc(MaterialCostImportMaster::getImportId);
        return importMasterMapper.selectList(wrapper);
    }
    
    @Override
    public String getMaxVersionByYearMonth(Integer year, Integer month) {
        return importMasterMapper.getMaxVersionByYearAndMonth(year, month);
    }
    
    private JSONArray parseDataJsonArray(String dataJson) {
        if (dataJson == null || dataJson.trim().isEmpty()) {
            return null;
        }
        Object parsed = JSON.parse(dataJson, Feature.OrderedField);
        if (parsed instanceof JSONArray) {
            return (JSONArray) parsed;
        }
        return null;
    }

    private List<String> extractColumnOrderFromDataJson(String dataJson) {
        if (dataJson == null || dataJson.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            JSONArray arr = parseDataJsonArray(dataJson);
            if (arr == null || arr.isEmpty()) {
                return Collections.emptyList();
            }
            Object first = arr.get(0);
            if (!(first instanceof JSONObject)) {
                return Collections.emptyList();
            }
            JSONObject row = (JSONObject) first;
            List<String> order = new ArrayList<>();
            for (String key : row.keySet()) {
                if (key != null && !key.startsWith("_")) {
                    order.add(key);
                }
            }
            return order;
        } catch (Exception e) {
            log.warn("从数据JSON提取列顺序失败", e);
            return Collections.emptyList();
        }
    }

    /**
     * 是否为产品组列（严格匹配，避免误匹配「产品xxx」其他列）
     */
    private boolean isProductGroupHeader(String header) {
        if (header == null || header.isEmpty()) {
            return false;
        }
        String h = header.trim();
        if (h.contains("产品组")) {
            return true;
        }
        String lower = h.toLowerCase(Locale.ROOT);
        return lower.contains("productgroup") || lower.equals("product group");
    }

    private List<LinkedHashMap<String, Object>> parseRowsPreservingOrder(String dataJson) {
        if (dataJson == null || dataJson.trim().isEmpty()) {
            return Collections.emptyList();
        }
        JSONArray arr = parseDataJsonArray(dataJson);
        if (arr == null || arr.isEmpty()) {
            return Collections.emptyList();
        }
        List<LinkedHashMap<String, Object>> rows = new ArrayList<>(arr.size());
        for (int i = 0; i < arr.size(); i++) {
            JSONObject obj = arr.getJSONObject(i);
            if (obj == null) {
                continue;
            }
            LinkedHashMap<String, Object> row = new LinkedHashMap<>();
            for (String key : obj.keySet()) {
                row.put(key, obj.get(key));
            }
            rows.add(row);
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteImport(Integer importId) {
        try {
            int result = importMasterMapper.deleteById(importId);
            return result > 0;
        } catch (Exception e) {
            return false;
        }
    }
    
    @Override
    public String getDataJsonByImportId(Integer importId) {
        try {
            MaterialCostImportMaster master = importMasterMapper.selectById(importId);
            if (master == null) {
                return null;
            }
            return master.getDataJson();
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public Map<String, Object> getDataByImportId(Integer importId) {
        try {
            MaterialCostImportMaster master = importMasterMapper.selectById(importId);
            if (master == null) {
                return null;
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("importId", master.getImportId());
            result.put("version", master.getVersion());
            result.put("year", master.getYear());
            result.put("month", master.getMonth());
            result.put("fileId", master.getFileId());
            String dataJson = master.getDataJson();
            if (dataJson == null || dataJson.trim().isEmpty()) {
                result.put("rows", Collections.emptyList());
            } else {
                result.put("rows", parseRowsPreservingOrder(dataJson));
            }
            Map<String, Object> headerMeta = parseHeaderStyleMeta(master.getHeaderStyleJson());
            result.put("headerColors", headerMeta.get("colors"));
            result.put("parentHeaders", headerMeta.get("parentHeaders"));
            @SuppressWarnings("unchecked")
            List<String> columnOrder = (List<String>) headerMeta.get("columnOrder");
            if (columnOrder == null || columnOrder.isEmpty()) {
                columnOrder = extractColumnOrderFromDataJson(dataJson);
            }
            result.put("columnOrder", columnOrder);
            return result;
        } catch (Exception e) {
            log.warn("查询物耗数据失败, importId={}", importId, e);
            return null;
        }
    }

    @Override
    public String renderStoredDataJson(Integer importId) {
        if (importId == null) {
            return null;
        }
        MaterialCostImportMaster master = importMasterMapper.selectById(importId);
        if (master == null) {
            return null;
        }
        String dataJson = master.getDataJson();
        if (dataJson == null || dataJson.trim().isEmpty() || !dataJson.trim().startsWith("[")) {
            dataJson = "[]";
        }
        Map<String, Object> headerMeta = parseHeaderStyleMeta(master.getHeaderStyleJson());
        StringBuilder body = new StringBuilder(dataJson.length() + 256);
        body.append("{\"code\":200,\"message\":\"查询成功\",\"data\":{");
        body.append("\"importId\":").append(master.getImportId());
        body.append(",\"version\":").append(JSON.toJSONString(master.getVersion()));
        body.append(",\"year\":").append(master.getYear() == null ? "null" : master.getYear());
        body.append(",\"month\":").append(master.getMonth() == null ? "null" : master.getMonth());
        body.append(",\"fileId\":").append(master.getFileId() == null ? "null" : master.getFileId());
        body.append(",\"rows\":").append(dataJson.trim());
        body.append(",\"headerColors\":").append(JSON.toJSONString(headerMeta.get("colors")));
        body.append(",\"parentHeaders\":").append(JSON.toJSONString(headerMeta.get("parentHeaders")));
        body.append(",\"columnOrder\":").append(JSON.toJSONString(headerMeta.get("columnOrder")));
        body.append("}}");
        return body.toString();
    }
    
    @Override
    public boolean saveSettings(Map<String, Object> settings) {
        // 调用通用服务，传入物耗报表类型
        return reportColumnSettingsService.saveSettings(REPORT_TYPE_MATERIAL_COST, settings);
    }
    
    @Override
    public Map<String, Object> loadSettings() {
        // 调用通用服务，传入物耗报表类型
        return reportColumnSettingsService.loadSettings(REPORT_TYPE_MATERIAL_COST);
    }
}

