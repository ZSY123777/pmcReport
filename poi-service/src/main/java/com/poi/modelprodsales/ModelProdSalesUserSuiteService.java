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
import org.apache.poi.ss.usermodel.Workbook;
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
        String actor = requireUser(username);
        List<Suite> parsed = parseIncoming(suites);
        ModelProdSalesUserSuiteVersion version = insertVersion(actor, "页面更新", null, true);
        replaceSuites(actor, version.getId(), parsed);
        Map<String, Object> meta = load(actor, version.getId());
        meta.put("name_warnings", projectNameWarnings(parsed));
        return meta;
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
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(file.getFileData(), "修改项目信息");
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            ApplyCount count = ModelProdSalesUserSuiteSheetSupport.editFile(wb, incoming, anchor);
            ModelProdSalesWorkbookFinish.write(wb, bos);
            file.setFileData(bos.toByteArray());
            String macroName = ModelProdSalesWorkbookFinish.macroFileName(file.getFileName());
            file.setFileName(macroName);
            if (macroName != null && macroName.toLowerCase(java.util.Locale.ROOT).endsWith(".xlsm")) {
                file.setContentType("application/vnd.ms-excel.sheet.macroEnabled.12");
            }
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
                file.setFileData(bos.toByteArray());
                String macroName = ModelProdSalesWorkbookFinish.macroFileName(file.getFileName());
                file.setFileName(macroName);
                if (macroName != null && macroName.toLowerCase(java.util.Locale.ROOT).endsWith(".xlsm")) {
                    file.setContentType("application/vnd.ms-excel.sheet.macroEnabled.12");
                }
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
        out.put("suites", toMaps(shown == null ? new ArrayList<Suite>() : suitesOf(shown.getId())));
        out.put("version_id", shown == null ? null : shown.getId());
        out.put("current_version_id", current == null ? null : current.getId());
        out.put("versions", versionMaps(versions, ownSuiteCounts(username)));
        return out;
    }

    /** 版本条数只计「RD/智禾 PC」等于本人登录名的套。整份同步进来的别人的套不计入。 */
    private Map<Long, Integer> ownSuiteCounts(String username) {
        Map<Long, Integer> out = new HashMap<Long, Integer>();
        List<ModelProdSalesUserSuiteRow> rows = suiteMapper.selectActiveFieldsByUsername(username);
        if (rows == null) {
            return out;
        }
        String me = username == null ? "" : username.trim();
        for (ModelProdSalesUserSuiteRow row : rows) {
            if (row == null || row.getVersionId() == null || !ownsSuite(me, row.getFieldsJson())) {
                continue;
            }
            Integer count = out.get(row.getVersionId());
            out.put(row.getVersionId(), Integer.valueOf(count == null ? 1 : count.intValue() + 1));
        }
        return out;
    }

    private static boolean ownsSuite(String username, String fieldsJson) {
        if (!StringUtils.hasText(username)) {
            return false;
        }
        String pc = "";
        for (Map.Entry<String, String> entry : readJson(fieldsJson).entrySet()) {
            if (!ModelProdSalesHeaderNames.same(entry.getKey(), "RD/智禾 PC")) {
                continue;
            }
            pc = entry.getValue() == null ? "" : entry.getValue().trim();
            break;
        }
        return username.equalsIgnoreCase(pc);
    }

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
            if (version == null) {
                continue;
            }
            Integer count = counts == null ? null : counts.get(version.getId());
            if (count == null || count.intValue() <= 0) {
                continue;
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
