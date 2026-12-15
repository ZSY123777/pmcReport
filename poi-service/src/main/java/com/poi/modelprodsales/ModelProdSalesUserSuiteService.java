package com.poi.modelprodsales;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.entity.ExcelFile;
import com.poi.entity.ModelProdSalesUserSuiteRow;
import com.poi.entity.ModelProdSalesUserSuiteVersion;
import com.poi.mapper.ExcelFileMapper;
import com.poi.mapper.ModelProdSalesUserSuiteMapper;
import com.poi.mtrpart.MtrProjectMirrorService;
import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesGroupCheckColumnSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesHistoryLockSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesUserSuiteSheetSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesUserSuiteSheetSupport.ApplyCount;
import com.poi.modelprodsales.integrate.ModelProdSalesUserSuiteSheetSupport.Suite;
import com.poi.service.FileVaultAuthService;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 每人一套项目信息：库里可查可改，再按套键填回选定的 Excel。
 */
@Service
public class ModelProdSalesUserSuiteService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<LinkedHashMap<String, String>> FIELD_MAP =
            new TypeReference<LinkedHashMap<String, String>>() {
            };

    private static final List<String> READ_CATEGORIES = Arrays.asList(
            ModelProdSalesService.FILE_CATEGORY_PUBLIC,
            ModelProdSalesService.FILE_CATEGORY_MASTER,
            ModelProdSalesService.FILE_CATEGORY_PERSONAL,
            ModelProdSalesService.FILE_CATEGORY_PERSONAL_HIST,
            ModelProdSalesService.FILE_CATEGORY_PERSONAL_BUNDLE,
            ModelProdSalesService.FILE_CATEGORY_FORMULA,
            ModelProdSalesService.FILE_CATEGORY_DATA,
            ModelProdSalesService.FILE_CATEGORY_EDITED,
            ModelProdSalesService.FILE_CATEGORY_CONFIRMED,
            ModelProdSalesService.FILE_CATEGORY_ROLLUP
    );

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String[] STARTED_FIELDS = {
            "部门", "速率", "量产PC", "项目号", "RD/智禾 PC", "SM/MM", "平台",
            "大机种", "机种-DP/MRP", "客户", "配置", "上月未开工单",
            "WIP(换算成模块产出)", "Module 库存", "VIM库存", "未清销售PO",
            "总生产周期", "PIC版本", "倍数"
    };

    private static final byte[] REQUIRED_YELLOW = new byte[] {(byte) 0xFF, (byte) 0xF2, (byte) 0xCC};

    private static final int REQUIRED_BLANK_ROWS = 15;

    private static final List<String> WRITE_CATEGORIES = Arrays.asList(
            ModelProdSalesService.FILE_CATEGORY_PERSONAL,
            ModelProdSalesService.FILE_CATEGORY_PERSONAL_BUNDLE,
            ModelProdSalesService.FILE_CATEGORY_FORMULA,
            ModelProdSalesService.FILE_CATEGORY_DATA,
            ModelProdSalesService.FILE_CATEGORY_EDITED,
            ModelProdSalesService.FILE_CATEGORY_CONFIRMED,
            ModelProdSalesService.FILE_CATEGORY_ROLLUP
    );

    @Autowired
    private ModelProdSalesUserSuiteMapper suiteMapper;

    @Autowired
    private ExcelFileMapper excelFileMapper;

    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    public Map<String, Object> load(String username, Long versionId) {
        String actor = requireUser(username);
        ModelProdSalesUserSuiteVersion current = suiteMapper.selectCurrentVersion(actor);
        ModelProdSalesUserSuiteVersion shown = versionId == null ? current : requireVersion(actor, versionId);
        return envelope(actor, shown, current);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> save(String username, Long versionId, List<Map<String, Object>> suites) {
        return saveLabeled(username, suites, "页面更新");
    }

    private Map<String, Object> saveLabeled(String username, List<Map<String, Object>> suites, String label) {
        String actor = requireUser(username);
        List<Suite> parsed = parseIncoming(suites);
        String gap = requiredGapOfMaps(requiredFields(), mapsOf(parsed));
        if (gap != null) {
            throw new IllegalArgumentException(gap);
        }
        ModelProdSalesUserSuiteVersion version = insertVersion(actor, label, null, true);
        replaceSuites(actor, version.getId(), parsed);
        Map<String, Object> meta = load(actor, version.getId());
        meta.put("name_warnings", projectNameWarnings(parsed));
        return meta;
    }

    /**
     * 把某一版项目信息，或一张空表，写成可在线打开的 xlsx。
     * 只含产销配置里的项目信息列（约 A~T），表头在第 1 行；不含类别与周/月列。
     */
    public byte[] buildWorkbook(String username, Long versionId, boolean empty, YearMonth period) throws java.io.IOException {
        requireUser(username);
        List<Map<String, String>> projects = new ArrayList<Map<String, String>>();
        if (!empty) {
            String actor = requireUser(username);
            ModelProdSalesUserSuiteVersion version = versionId == null
                    ? suiteMapper.selectCurrentVersion(actor)
                    : requireVersion(actor, versionId);
            if (version != null) {
                for (Suite suite : suitesOf(version.getId())) {
                    if (suite == null || suite.deleted || suite.fields == null) {
                        continue;
                    }
                    projects.add(suite.fields);
                }
            }
        }
        return paintRequiredColumns(ModelProdSalesPersonalDateTemplateSupport.buildSuiteInfoWorkbook(projects));
    }

    /** 在线空表首次保存：另存为新版本。必填列空着则不记版本。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importWorkbook(String username, byte[] data) {
        return importWorkbook(username, data, null);
    }

    /**
     * 在线表保存。传了 versionId 就改这一版内容，不新增版本；
     * 没传则另存为新版本（空表首次保存）。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importWorkbook(String username, byte[] data, Long versionId) {
        if (data == null || data.length < 4) {
            throw new IllegalArgumentException("文件是空的");
        }
        String gap = requiredGap(data);
        if (gap != null) {
            throw new IllegalArgumentException(gap);
        }
        ExcelFile file = new ExcelFile();
        file.setFileData(data);
        file.setFileName("项目信息.xlsx");
        List<Suite> suites = readSuites(file);
        if (versionId != null) {
            return overwriteVersion(username, versionId, suites);
        }
        return save(username, null, toMaps(suites));
    }

    /**
     * 宏把当前工作簿的项目表记成这个人项目信息区的新一版，并标成当前。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importFromMacro(String username, byte[] data) {
        if (data == null || data.length < 4) {
            throw new IllegalArgumentException("文件是空的");
        }
        String gap = requiredGap(data);
        if (gap != null) {
            throw new IllegalArgumentException(gap);
        }
        ExcelFile file = new ExcelFile();
        file.setFileData(data);
        file.setFileName("项目信息.xlsm");
        return saveLabeled(username, toMaps(readSuites(file)), "宏同步");
    }

    /** 覆盖已有版本的项目信息。不改「当前」；要改当前请点项目信息区「定版」。 */
    private Map<String, Object> overwriteVersion(String username, Long versionId, List<Suite> suites) {
        String actor = requireUser(username);
        ModelProdSalesUserSuiteVersion version = requireVersion(actor, versionId);
        replaceSuites(actor, version.getId(), suites);
        suiteMapper.touchVersion(version.getId(), actor, "在线编辑保存");
        Map<String, Object> meta = load(actor, version.getId());
        meta.put("name_warnings", projectNameWarnings(suites));
        meta.put("overwrote", Boolean.TRUE);
        return meta;
    }

    /** 必填列表头和下面待填的格子铺浅黄。生成模板那条旧路径不走这里。 */
    private static byte[] paintRequiredColumns(byte[] bytes) throws java.io.IOException {
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(bytes, "项目信息必填底色")) {
            Sheet sheet = ModelProdSalesUserSuiteSheetSupport.findInfoSheet(wb);
            if (sheet == null) {
                return bytes;
            }
            int header0 = headerRow(sheet);
            if (header0 < 0) {
                return bytes;
            }
            String[] requiredFields = requiredFields();
            if (requiredFields.length == 0) {
                return bytes;
            }
            int[] cols = columnsOf(sheet, header0, requiredFields);
            XSSFColor yellow = new XSSFColor(REQUIRED_YELLOW, null);
            XSSFCellStyle headerYellow = null;
            XSSFCellStyle blankYellow = yellowBlank(wb, yellow);
            int paintEnd = Math.max(sheet.getLastRowNum(), header0 + REQUIRED_BLANK_ROWS);
            int contentLast = lastStartedRow(sheet, header0, paintEnd);
            if (contentLast > header0) {
                paintEnd = Math.max(paintEnd, contentLast);
            }
            for (int c : cols) {
                if (c < 0) {
                    continue;
                }
                Row headerRow = sheet.getRow(header0);
                Cell headerCell = headerRow == null ? null : headerRow.getCell(c);
                if (headerCell != null) {
                    if (headerYellow == null) {
                        headerYellow = (XSSFCellStyle) wb.createCellStyle();
                        if (headerCell.getCellStyle() != null) {
                            headerYellow.cloneStyleFrom(headerCell.getCellStyle());
                        }
                        ModelProdSalesBorderSupport.applyAllBlack(headerYellow);
                        headerYellow.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                        headerYellow.setFillForegroundColor(yellow);
                    }
                    headerCell.setCellStyle(headerYellow);
                }
                for (int r = header0 + 1; r <= paintEnd; r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) {
                        row = sheet.createRow(r);
                    }
                    Cell cell = row.getCell(c);
                    if (cell == null) {
                        cell = row.createCell(c);
                        cell.setCellStyle(blankYellow);
                        continue;
                    }
                    if (cell.getCellType() == CellType.FORMULA) {
                        continue;
                    }
                    XSSFCellStyle painted = (XSSFCellStyle) wb.createCellStyle();
                    if (cell.getCellStyle() != null) {
                        painted.cloneStyleFrom(cell.getCellStyle());
                    }
                    ModelProdSalesBorderSupport.applyAllBlack(painted);
                    painted.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                    painted.setFillForegroundColor(yellow);
                    cell.setCellStyle(painted);
                }
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ModelProdSalesWorkbookFinish.writePlain(wb, bos);
            return bos.toByteArray();
        }
    }

    /** 有人开始填的行，必填列必须都有字。一整张都没填也过不去。 */
    private static String requiredGap(byte[] data) {
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(data, "核对项目信息必填")) {
            Sheet sheet = ModelProdSalesUserSuiteSheetSupport.findInfoSheet(wb);
            if (sheet == null) {
                return "这份表里没有项目信息";
            }
            int header0 = headerRow(sheet);
            if (header0 < 0) {
                return "找不到项目信息表头";
            }
            String[] requiredFields = requiredFields();
            if (requiredFields.length == 0) {
                return null;
            }
            int[] required = columnsOf(sheet, header0, requiredFields);
            StringBuilder missingNames = new StringBuilder();
            for (int i = 0; i < requiredFields.length; i++) {
                if (required[i] >= 0) {
                    continue;
                }
                if (missingNames.length() > 0) {
                    missingNames.append("、");
                }
                missingNames.append(ModelProdSalesHeaderNames.canonical(requiredFields[i]));
            }
            if (missingNames.length() > 0) {
                return "表头里没有必填列：" + missingNames;
            }
            int last = sheet.getLastRowNum();
            boolean any = false;
            StringBuilder gaps = new StringBuilder();
            for (int r = header0 + 1; r <= last; r++) {
                if (!rowStarted(sheet, header0, r)) {
                    continue;
                }
                any = true;
                StringBuilder rowGap = new StringBuilder();
                for (int i = 0; i < required.length; i++) {
                    if (!plainText(sheet, r, required[i]).isEmpty()) {
                        continue;
                    }
                    if (rowGap.length() > 0) {
                        rowGap.append("、");
                    }
                    rowGap.append(headerText(sheet, header0, required[i], requiredFields[i]));
                }
                if (rowGap.length() == 0) {
                    continue;
                }
                if (gaps.length() > 0) {
                    gaps.append("；");
                }
                gaps.append("第").append(r + 1).append("行还没填：").append(rowGap);
            }
            if (!any) {
                StringBuilder names = new StringBuilder();
                for (int i = 0; i < required.length; i++) {
                    if (names.length() > 0) {
                        names.append("、");
                    }
                    names.append(headerText(sheet, header0, required[i], requiredFields[i]));
                }
                return "必填还没填：" + names;
            }
            return gaps.length() == 0 ? null : gaps.toString();
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("读取项目信息失败：" + ex.getMessage());
        }
    }

    private static int headerRow(Sheet sheet) {
        int found = -1;
        int last = Math.min(sheet.getLastRowNum(), 40);
        for (int r = 0; r <= last; r++) {
            if (colOf(sheet, r, "项目号") >= 0) {
                found = r;
            }
        }
        return found;
    }

    private static int colOf(Sheet sheet, int header0, String name) {
        if (sheet == null || header0 < 0 || name == null) {
            return -1;
        }
        Row row = sheet.getRow(header0);
        if (row == null) {
            return -1;
        }
        short n = row.getLastCellNum();
        for (int c = 0; c < n; c++) {
            Cell cell = row.getCell(c);
            if (cell != null && cell.getCellType() == CellType.FORMULA) {
                continue;
            }
            String text = ModelProdSalesCellReader.read(sheet, header0, c);
            if (text != null && ModelProdSalesHeaderNames.same(name, text)) {
                return c;
            }
        }
        return -1;
    }

    private static int[] columnsOf(Sheet sheet, int header0, String[] names) {
        int[] cols = new int[names.length];
        for (int i = 0; i < names.length; i++) {
            cols[i] = colOf(sheet, header0, names[i]);
        }
        return cols;
    }

    private static int lastStartedRow(Sheet sheet, int header0, int limit) {
        int found = header0;
        int last = Math.min(sheet.getLastRowNum(), limit);
        for (int r = header0 + 1; r <= last; r++) {
            if (rowStarted(sheet, header0, r)) {
                found = r;
            }
        }
        return found;
    }

    private static boolean rowStarted(Sheet sheet, int header0, int row0) {
        for (int i = 0; i < STARTED_FIELDS.length; i++) {
            int col = colOf(sheet, header0, STARTED_FIELDS[i]);
            if (col >= 0 && !plainText(sheet, row0, col).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static String plainText(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col);
        if (cell == null || cell.getCellType() == CellType.FORMULA || cell.getCellType() == CellType.BLANK) {
            return "";
        }
        String text = ModelProdSalesCellReader.read(sheet, row0, col);
        return text == null ? "" : text.trim();
    }

    private static String headerText(Sheet sheet, int header0, int col, String fallback) {
        String text = plainText(sheet, header0, col);
        if (!text.isEmpty()) {
            return text;
        }
        String name = ModelProdSalesHeaderNames.canonical(fallback);
        return name == null || name.isEmpty() ? fallback : name;
    }

    private static XSSFCellStyle yellowBlank(Workbook wb, XSSFColor yellow) {
        XSSFCellStyle style = (XSSFCellStyle) wb.createCellStyle();
        style.setDataFormat(wb.createDataFormat().getFormat("@"));
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        ModelProdSalesBorderSupport.applyAllBlack(style);
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setFillForegroundColor(yellow);
        return style;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> syncFromFile(String username, Integer fileId) {
        String actor = requireUser(username);
        ExcelFile file = loadReadable(fileId, actor);
        List<Suite> suites = readSuites(file);
        String label = "同步 · " + (StringUtils.hasText(file.getFileName()) ? file.getFileName() : ("文件 " + file.getId()));
        ModelProdSalesUserSuiteVersion version = insertVersion(actor, label, file.getId(), true);
        replaceSuites(actor, version.getId(), suites);
        return load(actor, version.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> restore(String username, Long versionId) {
        String actor = requireUser(username);
        ModelProdSalesUserSuiteVersion version = requireVersion(actor, versionId);
        suiteMapper.clearCurrent(actor);
        suiteMapper.markCurrent(version.getId(), actor);
        return load(actor, version.getId());
    }

    /** 取某一版（或当前版）未删除的项目信息行，供生成填写模板。 */
    public List<Map<String, String>> projectRowsOf(String username, Long versionId) {
        String actor = requireUser(username);
        ModelProdSalesUserSuiteVersion version = versionId == null
                ? suiteMapper.selectCurrentVersion(actor)
                : requireVersion(actor, versionId);
        if (version == null) {
            throw new IllegalArgumentException("请先在项目信息区定版一份「当前」");
        }
        List<Map<String, String>> out = new ArrayList<Map<String, String>>();
        for (Suite suite : suitesOf(version.getId())) {
            if (suite == null || suite.deleted || suite.fields == null || suite.fields.isEmpty()) {
                continue;
            }
            out.add(new LinkedHashMap<String, String>(suite.fields));
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException("当前项目信息没有可生成的行");
        }
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> delete(String username, Long versionId) {
        String actor = requireUser(username);
        ModelProdSalesUserSuiteVersion version = requireVersion(actor, versionId);
        boolean wasCurrent = Boolean.TRUE.equals(version.getIsCurrent());
        suiteMapper.deleteByVersionId(version.getId());
        suiteMapper.deleteVersion(version.getId(), actor);
        if (!wasCurrent) {
            ModelProdSalesUserSuiteVersion current = suiteMapper.selectCurrentVersion(actor);
            return envelope(actor, current, current);
        }
        List<ModelProdSalesUserSuiteVersion> left = suiteMapper.selectVersions(actor);
        if (left.isEmpty()) {
            return envelope(actor, null, null);
        }
        ModelProdSalesUserSuiteVersion next = left.get(0);
        suiteMapper.markCurrent(next.getId(), actor);
        return load(actor, next.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveIntoFile(String username, Integer fileId, List<Map<String, Object>> suites) {
        String actor = requireUser(username);
        ExcelFile file = loadWritable(fileId, actor);
        YearMonth anchor = anchorOf(file);
        List<Suite> incoming = new ArrayList<Suite>();
        if (suites != null) {
            for (Map<String, Object> raw : suites) {
                if (raw == null) {
                    continue;
                }
                Suite suite = new Suite();
                Object row = raw.get("sheet_row");
                suite.sheetRow0 = row instanceof Number ? ((Number) row).intValue() : -1;
                Object uid = raw.get("uid");
                suite.uid = uid == null ? "" : String.valueOf(uid).trim();
                suite.fields = fieldMap(raw.get("fields"));
                incoming.add(suite);
            }
        }
        String gap = requiredGapOfMaps(requiredFields(), mapsOf(incoming));
        if (gap != null) {
            throw new IllegalArgumentException(gap);
        }
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(file.getFileData(), "修改项目信息");
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            ApplyCount count = ModelProdSalesUserSuiteSheetSupport.editFile(wb, incoming, anchor);
            ModelProdSalesWorkbookFinish.write(wb, bos);
            ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(
                    bos.toByteArray(), file.getFileName());
            file.setFileData(xlsm.bytes);
            file.setFileName(xlsm.fileName);
            file.setContentType("application/vnd.ms-excel.sheet.macroEnabled.12");
            excelFileMapper.updateById(file);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("file_id", file.getId());
            out.put("file_name", file.getFileName());
            out.put("updated", Integer.valueOf(count.updated));
            out.put("appended", Integer.valueOf(count.appended));
            out.put("deleted", Integer.valueOf(count.deleted));
            out.put("name_warnings", projectNameWarnings(incoming));
            return out;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("写回 Excel 失败：" + ex.getMessage());
        } finally {
            ModelProdSalesCellReader.clearCaches();
        }
    }

    public Map<String, Object> readFromFile(String username, Integer fileId) {
        String actor = requireUser(username);
        ExcelFile file = loadReadable(fileId, actor);
        List<Suite> suites = readSuites(file);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("file_id", file.getId());
        out.put("file_name", file.getFileName());
        out.put("headers", Arrays.asList(ModelProdSalesHeaderCatalog.masterFixedHeaders()));
        out.put("header_labels", ModelProdSalesHeaderNames.currentLabels("master"));
        out.put("header_label_scope", "master");
        out.put("header_label_scopes", ModelProdSalesHeaderNames.labelScopes());
        out.put("suites", toMaps(suites));
        out.put("suite_count", Integer.valueOf(suites.size()));
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> applyToFiles(String username, List<Integer> fileIds) {
        String actor = requireUser(username);
        if (fileIds == null || fileIds.isEmpty()) {
            throw new IllegalArgumentException("请选择要填入的 Excel");
        }
        List<Suite> stored = loadSuites(actor);
        if (stored.isEmpty()) {
            throw new IllegalArgumentException("还没有个人项目信息，请先保存");
        }
        List<Map<String, Object>> files = new ArrayList<Map<String, Object>>();
        for (Integer fileId : fileIds) {
            if (fileId == null) {
                continue;
            }
            ExcelFile file = loadWritable(fileId, actor);
            YearMonth anchor = anchorOf(file);
            try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(file.getFileData(), "填入项目信息");
                 ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                ApplyCount count = ModelProdSalesUserSuiteSheetSupport.apply(wb, stored, anchor);
                ModelProdSalesWorkbookFinish.write(wb, bos);
                ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(
                        bos.toByteArray(), file.getFileName());
                file.setFileData(xlsm.bytes);
                file.setFileName(xlsm.fileName);
                file.setContentType("application/vnd.ms-excel.sheet.macroEnabled.12");
                excelFileMapper.updateById(file);
                Map<String, Object> one = new LinkedHashMap<String, Object>();
                one.put("file_id", file.getId());
                one.put("file_name", file.getFileName());
                one.put("updated", Integer.valueOf(count.updated));
                one.put("appended", Integer.valueOf(count.appended));
                one.put("deleted", Integer.valueOf(count.deleted));
                files.add(one);
            } catch (IllegalArgumentException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new IllegalArgumentException("填入失败：" + file.getFileName() + "：" + ex.getMessage());
            } finally {
                ModelProdSalesCellReader.clearCaches();
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("files", files);
        return out;
    }

    /** 生成产销时按套键比对，并把套键写进隐藏表。不改历史格子。 */
    public Stamp stampGenerated(String username, byte[] bytes, YearMonth anchor) {
        Stamp stamp = new Stamp();
        stamp.bytes = bytes;
        stamp.warnings = new ArrayList<String>();
        if (!StringUtils.hasText(username) || bytes == null || bytes.length == 0) {
            return stamp;
        }
        List<Suite> stored = loadSuites(username.trim());
        if (stored.isEmpty()) {
            return stamp;
        }
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(bytes, "项目信息比对");
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            stamp.warnings.addAll(ModelProdSalesUserSuiteSheetSupport.stamp(wb, stored));
            ModelProdSalesHistoryLockSupport.clearSheetProtection(wb);
            ModelProdSalesGroupCheckColumnSupport.apply(wb, anchor);
            ModelProdSalesWorkbookFinish.write(wb, bos);
            stamp.bytes = bos.toByteArray();
        } catch (Exception ex) {
            stamp.warnings.add("个人项目信息比对未完成：" + ex.getMessage());
        } finally {
            ModelProdSalesCellReader.clearCaches();
        }
        return stamp;
    }

    public static final class Stamp {
        public byte[] bytes;
        public List<String> warnings;
    }

    private List<Suite> loadSuites(String username) {
        ModelProdSalesUserSuiteVersion current = suiteMapper.selectCurrentVersion(username);
        if (current == null) {
            return new ArrayList<Suite>();
        }
        return suitesOf(current.getId());
    }

    private List<Suite> suitesOf(Long versionId) {
        List<ModelProdSalesUserSuiteRow> rows = versionId == null ? null : suiteMapper.selectByVersionId(versionId);
        List<Suite> out = new ArrayList<Suite>();
        if (rows == null) {
            return out;
        }
        for (ModelProdSalesUserSuiteRow row : rows) {
            if (row == null) {
                continue;
            }
            Suite suite = new Suite();
            suite.uid = row.getSuiteUid();
            suite.sortNo = row.getSortNo() == null ? out.size() : row.getSortNo().intValue();
            suite.deleted = Boolean.TRUE.equals(row.getDeleteMark());
            suite.fields = readJson(row.getFieldsJson());
            suite.origin = readJson(row.getOriginJson());
            if (suite.origin.isEmpty()) {
                suite.origin = new LinkedHashMap<String, String>(suite.fields);
            }
            out.add(suite);
        }
        return out;
    }

    private void replaceSuites(String username, Long versionId, List<Suite> parsed) {
        suiteMapper.deleteByVersionId(versionId);
        int sort = 0;
        for (Suite suite : parsed) {
            ModelProdSalesUserSuiteRow row = new ModelProdSalesUserSuiteRow();
            row.setUsername(username);
            row.setVersionId(versionId);
            row.setSuiteUid(suite.uid);
            row.setSortNo(Integer.valueOf(sort++));
            row.setDeleteMark(Boolean.valueOf(suite.deleted));
            row.setFieldsJson(writeJson(suite.fields));
            row.setOriginJson(writeJson(suite.origin == null || suite.origin.isEmpty() ? suite.fields : suite.origin));
            suiteMapper.insert(row);
            suite.sortNo = sort - 1;
        }
    }

    private ModelProdSalesUserSuiteVersion insertVersion(String username, String label, Integer fileId, boolean current) {
        if (current) {
            suiteMapper.clearCurrent(username);
        }
        Integer max = suiteMapper.selectMaxVersionNo(username);
        int next = (max == null ? 0 : max.intValue()) + 1;
        ModelProdSalesUserSuiteVersion version = new ModelProdSalesUserSuiteVersion();
        version.setUsername(username);
        version.setVersionNo(Integer.valueOf(next));
        version.setSourceLabel(label);
        version.setSourceFileId(fileId);
        version.setIsCurrent(Boolean.valueOf(current));
        suiteMapper.insertVersion(version);
        return version;
    }

    private ModelProdSalesUserSuiteVersion requireVersion(String username, Long versionId) {
        if (versionId == null) {
            throw new IllegalArgumentException("请选择一个版本");
        }
        ModelProdSalesUserSuiteVersion version = suiteMapper.selectVersion(versionId, username);
        if (version == null) {
            throw new IllegalArgumentException("版本不存在");
        }
        return version;
    }

    private List<Suite> readSuites(ExcelFile file) {
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(file.getFileData(), "读取项目信息")) {
            List<Suite> suites = ModelProdSalesUserSuiteSheetSupport.extract(wb);
            for (Suite suite : suites) {
                if (suite.uid == null || suite.uid.isEmpty()) {
                    suite.uid = ModelProdSalesUserSuiteSheetSupport.newUid();
                }
                suite.origin = new LinkedHashMap<String, String>(suite.fields);
            }
            return suites;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("读取项目信息失败：" + ex.getMessage());
        } finally {
            ModelProdSalesCellReader.clearCaches();
        }
    }

    private Map<String, Object> envelope(String username, ModelProdSalesUserSuiteVersion shown,
                                         ModelProdSalesUserSuiteVersion current) {
        List<ModelProdSalesUserSuiteVersion> versions = suiteMapper.selectVersions(username);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("headers", Arrays.asList(ModelProdSalesHeaderCatalog.masterFixedHeaders()));
        out.put("header_labels", ModelProdSalesHeaderNames.currentLabels("master"));
        out.put("header_label_scope", "master");
        out.put("header_label_scopes", ModelProdSalesHeaderNames.labelScopes());
        out.put("required_headers", Arrays.asList(requiredFields()));
        out.put("suites", toMaps(shown == null ? new ArrayList<Suite>() : suitesOf(shown.getId())));
        out.put("version_id", shown == null ? null : shown.getId());
        out.put("current_version_id", current == null ? null : current.getId());
        out.put("versions", versionMaps(versions, suiteCounts(username)));
        return out;
    }

    /**
     * 有内容的套，按产销配置里勾了必填的列检查。空套跳过。
     * 名字用配置里的现名，改名后仍能对上旧键。
     */
    static String requiredGapOfMaps(String[] required, List<Map<String, String>> rows) {
        if (required == null || required.length == 0 || rows == null) {
            return null;
        }
        StringBuilder gaps = new StringBuilder();
        int n = 0;
        for (Map<String, String> fields : rows) {
            if (!rowHasText(fields)) {
                continue;
            }
            n++;
            StringBuilder miss = new StringBuilder();
            for (String name : required) {
                if (name == null || name.trim().isEmpty()) {
                    continue;
                }
                if (!fieldText(fields, name).isEmpty()) {
                    continue;
                }
                if (miss.length() > 0) {
                    miss.append('、');
                }
                miss.append(name.trim());
            }
            if (miss.length() == 0) {
                continue;
            }
            if (gaps.length() > 0) {
                gaps.append('；');
            }
            gaps.append('第').append(n).append("套还没填：").append(miss);
        }
        return gaps.length() == 0 ? null : gaps.toString();
    }

    private static List<Map<String, String>> mapsOf(List<Suite> suites) {
        List<Map<String, String>> out = new ArrayList<Map<String, String>>();
        if (suites == null) {
            return out;
        }
        for (Suite suite : suites) {
            if (suite == null || suite.deleted) {
                continue;
            }
            out.add(suite.fields);
        }
        return out;
    }

    private static boolean rowHasText(Map<String, String> fields) {
        if (fields == null) {
            return false;
        }
        for (String value : fields.values()) {
            if (value != null && !value.trim().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static String fieldText(Map<String, String> fields, String name) {
        String value = ModelProdSalesConstants.fixedFieldValue(fields, name);
        return value == null ? "" : value.trim();
    }

    /** 必填列名来自产销表头配置（master.is_required），表头改名后跟现名。 */
    private static String[] requiredFields() {
        String[] headers = ModelProdSalesHeaderCatalog.suiteRequiredHeaders();
        return headers == null ? new String[0] : headers;
    }

    /** 项目信息的创建人是当时保存的登录人。条数是这一版里的全部套。 */
    private Map<Long, Integer> suiteCounts(String username) {
        Map<Long, Integer> out = new HashMap<Long, Integer>();
        List<Map<String, Object>> rows = suiteMapper.countSuitesByVersion(username);
        if (rows == null) {
            return out;
        }
        for (Map<String, Object> row : rows) {
            Long id = longValue(mapValue(row, "versionId"));
            if (id == null) {
                continue;
            }
            Integer count = intValue(mapValue(row, "suiteCount"));
            out.put(id, Integer.valueOf(count == null ? 0 : count.intValue()));
        }
        return out;
    }

    private static Object mapValue(Map<String, Object> row, String name) {
        if (row == null || name == null) {
            return null;
        }
        if (row.containsKey(name)) {
            return row.get(name);
        }
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static Long longValue(Object value) {
        if (value instanceof Number) {
            return Long.valueOf(((Number) value).longValue());
        }
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Long.valueOf(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Integer intValue(Object value) {
        if (value instanceof Number) {
            return Integer.valueOf(((Number) value).intValue());
        }
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static List<Map<String, Object>> versionMaps(List<ModelProdSalesUserSuiteVersion> versions,
                                                         Map<Long, Integer> counts) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (versions == null) {
            return out;
        }
        for (ModelProdSalesUserSuiteVersion version : versions) {
            if (version == null || version.getId() == null) {
                continue;
            }
            Integer count = counts == null ? null : counts.get(version.getId());
            if (count == null) {
                count = Integer.valueOf(0);
            }
            Map<String, Object> one = new LinkedHashMap<String, Object>();
            one.put("id", version.getId());
            one.put("version_no", version.getVersionNo());
            one.put("source_label", version.getSourceLabel());
            one.put("source_file_id", version.getSourceFileId());
            one.put("suite_count", Integer.valueOf(count == null ? 0 : count.intValue()));
            one.put("current", Boolean.TRUE.equals(version.getIsCurrent()));
            one.put("created_at", formatTime(version.getCreatedAt()));
            one.put("updated_at", formatTime(version.getUpdatedAt()));
            out.add(one);
        }
        return out;
    }

    private static String formatTime(LocalDateTime time) {
        return time == null ? "" : STAMP.format(time);
    }

    private static List<Map<String, Object>> projectNameWarnings(List<Suite> suites) {
        List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
        if (suites != null) {
            for (int i = 0; i < suites.size(); i++) {
                Suite suite = suites.get(i);
                if (suite == null || suite.deleted) {
                    continue;
                }
                rows.add(suite.fields);
            }
        }
        return MtrProjectMirrorService.nameWarnings(rows);
    }

    private List<Suite> parseIncoming(List<Map<String, Object>> suites) {
        List<Suite> out = new ArrayList<Suite>();
        if (suites == null) {
            return out;
        }
        for (Map<String, Object> raw : suites) {
            if (raw == null) {
                continue;
            }
            Suite suite = new Suite();
            Object uid = raw.get("uid");
            suite.uid = uid == null ? "" : String.valueOf(uid).trim();
            if (suite.uid.isEmpty()) {
                suite.uid = ModelProdSalesUserSuiteSheetSupport.newUid();
            }
            suite.deleted = truth(raw.get("deleted"));
            suite.fields = fieldMap(raw.get("fields"));
            suite.origin = fieldMap(raw.get("origin"));
            if (!suite.deleted) {
                String no = ModelProdSalesConstants.fixedFieldValue(suite.fields, "项目号");
                String model = ModelProdSalesConstants.fixedFieldValue(suite.fields, "机种-DP/MRP");
                boolean noBlank = no == null || no.trim().isEmpty();
                boolean modelBlank = model == null || model.trim().isEmpty();
                if (noBlank && modelBlank) {
                    throw new IllegalArgumentException("每一套至少填写"
                            + ModelProdSalesHeaderNames.canonical("项目号") + "或"
                            + ModelProdSalesHeaderNames.canonical("机种-DP/MRP"));
                }
            }
            out.add(suite);
        }
        return out;
    }

    private ExcelFile loadReadable(Integer fileId, String actor) {
        ExcelFile file = loadFile(fileId);
        String category = file.getFileCategory();
        if (!READ_CATEGORIES.contains(category)) {
            throw new IllegalArgumentException("这类 Excel 不能用来读取项目信息");
        }
        if (!ModelProdSalesService.FILE_CATEGORY_ROLLUP.equals(category)) {
            requireOwner(file, actor);
        }
        if (file.getFileData() == null || file.getFileData().length == 0) {
            throw new IllegalArgumentException("文件内容为空");
        }
        return file;
    }

    private ExcelFile loadWritable(Integer fileId, String actor) {
        ExcelFile file = loadFile(fileId);
        if (!WRITE_CATEGORIES.contains(file.getFileCategory())) {
            throw new IllegalArgumentException("这类 Excel 不能填入项目信息");
        }
        requireOwner(file, actor);
        if (file.getFileData() == null || file.getFileData().length == 0) {
            throw new IllegalArgumentException("文件内容为空");
        }
        return file;
    }

    private ExcelFile loadFile(Integer fileId) {
        if (fileId == null) {
            throw new IllegalArgumentException("文件 ID 无效");
        }
        ExcelFile file = excelFileMapper.selectWithDataById(fileId);
        if (file == null || "被删除".equals(file.getDeleteStatus())) {
            throw new IllegalArgumentException("文件不存在或已删除");
        }
        return file;
    }

    private void requireOwner(ExcelFile file, String actor) {
        if (fileVaultAuthService != null && fileVaultAuthService.isManager(actor)) {
            return;
        }
        String owner = file.getUploaderUsername() == null ? "" : file.getUploaderUsername().trim();
        if (!actor.equalsIgnoreCase(owner)) {
            throw new IllegalArgumentException("只能改本人的 Excel");
        }
    }

    private static YearMonth anchorOf(ExcelFile file) {
        String sheet = file.getSheetName();
        if (sheet != null) {
            String text = sheet.trim();
            int cut = text.indexOf('|');
            if (cut > 0) {
                text = text.substring(0, cut);
            }
            try {
                return YearMonth.parse(text);
            } catch (Exception ignored) {
                // 文件名上没有月版本时用当前月
            }
        }
        return YearMonth.now();
    }

    private static String requireUser(String username) {
        if (!StringUtils.hasText(username)) {
            throw new IllegalArgumentException("请先登录");
        }
        return username.trim();
    }

    private static boolean truth(Object value) {
        if (value instanceof Boolean) {
            return ((Boolean) value).booleanValue();
        }
        if (value == null) {
            return false;
        }
        String text = String.valueOf(value).trim();
        return "1".equals(text) || "true".equalsIgnoreCase(text) || "是".equals(text);
    }

    private static LinkedHashMap<String, String> fieldMap(Object raw) {
        LinkedHashMap<String, String> out = new LinkedHashMap<String, String>();
        if (!(raw instanceof Map)) {
            return out;
        }
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) raw).entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            out.put(String.valueOf(entry.getKey()), entry.getValue() == null ? "" : String.valueOf(entry.getValue()));
        }
        return out;
    }

    private static String writeJson(Map<String, String> fields) {
        try {
            return JSON.writeValueAsString(fields == null ? new LinkedHashMap<String, String>() : fields);
        } catch (Exception ex) {
            throw new IllegalArgumentException("项目信息无法保存");
        }
    }

    private static LinkedHashMap<String, String> readJson(String json) {
        if (!StringUtils.hasText(json)) {
            return new LinkedHashMap<String, String>();
        }
        try {
            LinkedHashMap<String, String> map = JSON.readValue(json, FIELD_MAP);
            return map == null ? new LinkedHashMap<String, String>() : map;
        } catch (Exception ex) {
            return new LinkedHashMap<String, String>();
        }
    }

    private static List<Map<String, Object>> toMaps(List<Suite> suites) {
        String[] headers = ModelProdSalesHeaderCatalog.masterFixedHeaders();
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Suite suite : suites) {
            Map<String, Object> one = new LinkedHashMap<String, Object>();
            one.put("uid", suite.uid);
            one.put("sort_no", Integer.valueOf(suite.sortNo));
            one.put("deleted", Boolean.valueOf(suite.deleted));
            one.put("fields", alignFields(suite.fields, headers));
            Map<String, String> origin = suite.origin == null ? suite.fields : suite.origin;
            one.put("origin", alignFields(origin, headers));
            one.put("sheet_row", Integer.valueOf(suite.sheetRow0));
            out.add(one);
        }
        return out;
    }

    /** 按当前项目表头的名字和顺序排格子。旧名字里的值挪到改名后的列，不改数字和文字。 */
    static LinkedHashMap<String, String> alignFields(Map<String, String> fields, String[] headers) {
        LinkedHashMap<String, String> out = new LinkedHashMap<String, String>();
        if (headers == null) {
            return out;
        }
        for (int i = 0; i < headers.length; i++) {
            String header = headers[i];
            if (header == null) {
                continue;
            }
            String name = header.trim();
            if (name.isEmpty() || out.containsKey(name)) {
                continue;
            }
            out.put(name, valueForHeader(fields, name));
        }
        return out;
    }

    private static String valueForHeader(Map<String, String> fields, String header) {
        if (fields == null || fields.isEmpty()) {
            return "";
        }
        String exact = fields.get(header);
        if (exact != null && !exact.trim().isEmpty()) {
            return exact;
        }
        String fallback = exact == null ? "" : exact;
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            String key = entry.getKey();
            if (key == null || header.equals(key.trim())) {
                continue;
            }
            if (!ModelProdSalesHeaderNames.same(header, key)) {
                continue;
            }
            String value = entry.getValue() == null ? "" : entry.getValue();
            if (!value.trim().isEmpty()) {
                return value;
            }
            if (fallback.isEmpty()) {
                fallback = value;
            }
        }
        return fallback;
    }
}
