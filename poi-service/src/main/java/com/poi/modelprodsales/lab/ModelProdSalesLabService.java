package com.poi.modelprodsales.lab;

import com.poi.entity.ExcelFile;
import com.poi.mapper.ExcelFileMapper;
import com.poi.modelprodsales.ModelProdSalesService;
import com.poi.service.FileVaultAuthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 产销试验区。默认关闭；打开后也只放行超级管理员。
 * 不写入正式的公式版、数据版、手改区、汇总分类。
 */
@Service
public class ModelProdSalesLabService {

    static final String CAT_TEMPLATE = "model_prod_sales_lab_template";
    static final String CAT_STYLED = "model_prod_sales_lab_styled";
    static final String CAT_ROLLUP = "model_prod_sales_lab_rollup";
    static final String CAT_SPLIT = "model_prod_sales_lab_split";

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    @Value("${model-prod-sales.lab.enabled:false}")
    private boolean enabled;

    @Autowired
    private ExcelFileMapper excelFileMapper;

    @Autowired(required = false)
    private FileVaultAuthService fileVaultAuthService;

    public Map<String, Object> status(String username) {
        boolean superAdmin = isSuperAdmin(username);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("enabled", Boolean.valueOf(enabled));
        out.put("superAdmin", Boolean.valueOf(superAdmin));
        out.put("visible", Boolean.valueOf(enabled && superAdmin));
        out.put("editRuleLater", "启动后：PC管理可上传，其他人只可查看和下载");
        if (!enabled || !superAdmin) {
            return out;
        }
        out.put("template", toMeta(latest(CAT_TEMPLATE)));
        out.put("templates", toMetaList(excelFileMapper.selectListWithoutFileDataByCategory(CAT_TEMPLATE)));
        out.put("styled", toMetaList(excelFileMapper.selectListWithoutFileDataByCategory(CAT_STYLED)));
        out.put("rollups", toMetaList(excelFileMapper.selectListWithoutFileDataByCategory(CAT_ROLLUP)));
        out.put("splits", toMetaList(excelFileMapper.selectListWithoutFileDataByCategory(CAT_SPLIT)));
        return out;
    }

    public byte[] downloadTemplate(String username) throws Exception {
        requireLab(username);
        ExcelFile current = latest(CAT_TEMPLATE);
        if (current != null && current.getFileData() != null && current.getFileData().length > 0) {
            return current.getFileData();
        }
        return ModelProdSalesLabTemplateFactory.buildSeed();
    }

    public String templateFileName(String username) {
        ExcelFile current = latest(CAT_TEMPLATE);
        if (current != null && StringUtils.hasText(current.getFileName())) {
            return current.getFileName();
        }
        return "产销试验模板.xlsx";
    }

    public Map<String, Object> uploadTemplate(MultipartFile file, String username) throws Exception {
        requireLab(username);
        byte[] bytes = readUpload(file);
        assertLayoutSheet(bytes);
        ExcelFile saved = insert(CAT_TEMPLATE, file.getOriginalFilename(), bytes, username, "template");
        Map<String, Object> meta = toMeta(saved);
        meta.put("message", "模板已另存。正式生成按钮不会用它。");
        return meta;
    }

    public Map<String, Object> applyToLatestGeneration(String username) throws Exception {
        requireLab(username);
        ExcelFile source = latestGeneration();
        if (source == null || source.getFileData() == null) {
            throw new IllegalArgumentException("还没有公式版或数据版生成结果，无法套用");
        }
        byte[] template = downloadTemplate(username);
        byte[] styled = ModelProdSalesLabStyleApplier.apply(template, source.getFileData());
        String name = "试验套用_" + safe(source.getFileName());
        ExcelFile saved = insert(CAT_STYLED, name, styled, username, source.getSheetName());
        Map<String, Object> meta = toMeta(saved);
        meta.put("source_file_id", source.getId());
        meta.put("source_file_name", source.getFileName());
        meta.put("message", "已按模板样式另存。原生成文件未改。");
        return meta;
    }

    public Map<String, Object> uploadRollup(MultipartFile file, String username) throws Exception {
        requireLab(username);
        byte[] bytes = readUpload(file);
        ExcelFile saved = insert(CAT_ROLLUP, file.getOriginalFilename(), bytes, username, "rollup");
        Map<String, Object> meta = toMeta(saved);
        meta.put("message", "已上传到试验区，没有替换正式汇总。");
        return meta;
    }

    public Map<String, Object> splitRollup(Integer fileId, String username) throws Exception {
        requireLab(username);
        if (fileId == null) {
            throw new IllegalArgumentException("请选择要拆分的试验汇总");
        }
        ExcelFile source = excelFileMapper.selectWithDataById(fileId);
        if (source == null || !CAT_ROLLUP.equals(source.getFileCategory())) {
            throw new IllegalArgumentException("只能拆分试验区上传的汇总，不能拆正式汇总");
        }
        List<ModelProdSalesLabSplitter.Piece> pieces =
                ModelProdSalesLabSplitter.split(source.getFileData());
        String stamp = LocalDateTime.now().format(STAMP);
        List<Map<String, Object>> saved = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < pieces.size(); i++) {
            ModelProdSalesLabSplitter.Piece piece = pieces.get(i);
            String pc = piece.pc;
            String name = "试验拆分_" + safe(pc) + "_" + stamp + ".xlsx";
            ExcelFile row = insert(CAT_SPLIT, name, piece.bytes, username, trimSheet(pc));
            Map<String, Object> meta = toMeta(row);
            meta.put("pc", pc);
            meta.put("blocks", Integer.valueOf(piece.blocks));
            meta.put("source_file_id", source.getId());
            meta.put("mark", "试验拆分 · 未进入正式手改区");
            saved.add(meta);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("source_file_id", source.getId());
        out.put("count", Integer.valueOf(saved.size()));
        out.put("files", saved);
        out.put("message", "已按 RD/智禾 PC 另存 " + saved.size() + " 份，未覆盖正式手改 Excel");
        return out;
    }

    public ExcelFile downloadOwned(Integer fileId, String username) {
        requireLab(username);
        ExcelFile file = excelFileMapper.selectWithDataById(fileId);
        if (file == null || !isLabCategory(file.getFileCategory())) {
            throw new IllegalArgumentException("文件不在试验区");
        }
        return file;
    }

    private ExcelFile latestGeneration() {
        ExcelFile formula = latest(ModelProdSalesService.FILE_CATEGORY_FORMULA);
        ExcelFile data = latest(ModelProdSalesService.FILE_CATEGORY_DATA);
        if (formula == null) {
            return data;
        }
        if (data == null) {
            return formula;
        }
        int formulaId = formula.getId() == null ? 0 : formula.getId().intValue();
        int dataId = data.getId() == null ? 0 : data.getId().intValue();
        return formulaId >= dataId ? formula : data;
    }

    private ExcelFile latest(String category) {
        return excelFileMapper.selectLatestWithDataByCategory(category);
    }

    private void assertLayoutSheet(byte[] bytes) throws Exception {
        org.apache.poi.xssf.usermodel.XSSFWorkbook wb =
                new org.apache.poi.xssf.usermodel.XSSFWorkbook(new ByteArrayInputStream(bytes));
        try {
            if (wb.getSheet(ModelProdSalesLabTemplateFactory.SHEET_LAYOUT) == null) {
                throw new IllegalArgumentException("模板必须包含名为「版式」的 Sheet");
            }
        } finally {
            wb.close();
        }
    }

    private ExcelFile insert(String category, String fileName, byte[] bytes, String username, String sheetName) {
        ExcelFile row = new ExcelFile();
        row.setFileName(StringUtils.hasText(fileName) ? fileName.trim() : "试验.xlsx");
        row.setContentType(XLSX);
        row.setFileData(bytes);
        row.setUploadTime(LocalDateTime.now());
        row.setFileCategory(category);
        row.setUploaderUsername(username == null ? "" : username.trim());
        row.setSheetName(trimSheet(sheetName));
        excelFileMapper.insert(row);
        return row;
    }

    private static byte[] readUpload(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择 xlsx 文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (!name.endsWith(".xlsx") && !name.endsWith(".xlsm")) {
            throw new IllegalArgumentException("只接收 xlsx");
        }
        return file.getBytes();
    }

    private void requireLab(String username) {
        if (!enabled) {
            throw new IllegalArgumentException("产销试验区未启动");
        }
        if (!isSuperAdmin(username)) {
            throw new IllegalArgumentException("试验阶段仅超级管理员可操作");
        }
    }

    private boolean isSuperAdmin(String username) {
        return fileVaultAuthService != null && fileVaultAuthService.isManager(username);
    }

    private static boolean isLabCategory(String category) {
        return CAT_TEMPLATE.equals(category) || CAT_STYLED.equals(category)
                || CAT_ROLLUP.equals(category) || CAT_SPLIT.equals(category);
    }

    private static String safe(String name) {
        String text = name == null ? "未命名" : name.trim();
        if (text.length() == 0) {
            text = "未命名";
        }
        text = text.replace('\\', '_').replace('/', '_').replace(':', '_')
                .replace('*', '_').replace('?', '_').replace('"', '_')
                .replace('<', '_').replace('>', '_').replace('|', '_');
        if (text.length() > 80) {
            text = text.substring(0, 80);
        }
        return text;
    }

    private static String trimSheet(String text) {
        if (text == null) {
            return "";
        }
        String value = text.trim();
        return value.length() > 100 ? value.substring(0, 100) : value;
    }

    private static List<Map<String, Object>> toMetaList(List<ExcelFile> files) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (files == null) {
            return out;
        }
        int limit = Math.min(files.size(), 30);
        for (int i = 0; i < limit; i++) {
            Map<String, Object> meta = toMeta(files.get(i));
            if (meta != null) {
                out.add(meta);
            }
        }
        return out;
    }

    private static Map<String, Object> toMeta(ExcelFile file) {
        if (file == null || file.getId() == null) {
            return null;
        }
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("file_id", file.getId());
        meta.put("file_name", file.getFileName());
        meta.put("sheet_name", file.getSheetName());
        meta.put("file_category", file.getFileCategory());
        meta.put("upload_time", file.getUploadTime());
        meta.put("uploader_username", file.getUploaderUsername());
        if (CAT_SPLIT.equals(file.getFileCategory())) {
            meta.put("pc", file.getSheetName());
            meta.put("mark", "试验拆分 · 未进入正式手改区");
        }
        return meta;
    }
}
