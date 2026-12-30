package com.poi.modelprodsales;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.entity.ExcelFile;
import com.poi.entity.ModelProdSalesCapacityRow;
import com.poi.entity.ModelProdSalesCapacityVersion;
import com.poi.mapper.ExcelFileMapper;
import com.poi.mapper.ModelProdSalesCapacityMapper;
import com.poi.modelprodsales.integrate.ModelProdSalesCapacityCaptureSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesCapacityCaptureSupport.ApplyResult;
import com.poi.modelprodsales.integrate.ModelProdSalesCapacityCaptureSupport.Captured;
import com.poi.service.FileVaultAuthService;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 产能版本：上传分厂表读出两行数量，再按版本填回终表、直接生成、手改。
 */
@Service
public class ModelProdSalesCapacityService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<LinkedHashMap<String, String>> TEXT_MAP =
            new TypeReference<LinkedHashMap<String, String>>() {
            };
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final List<String> FILL_CATEGORIES = Arrays.asList(
            ModelProdSalesService.FILE_CATEGORY_FORMULA,
            ModelProdSalesService.FILE_CATEGORY_DATA,
            ModelProdSalesService.FILE_CATEGORY_EDITED,
            ModelProdSalesService.FILE_CATEGORY_ROLLUP
    );

    @Autowired
    private ModelProdSalesCapacityMapper capacityMapper;

    @Autowired
    private ExcelFileMapper excelFileMapper;

    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    @Autowired
    private ModelProdSalesService modelProdSalesService;

    public Map<String, Object> load(Long versionId) {
        return load(versionId, null);
    }

    public Map<String, Object> load(Long versionId, String username) {
        List<ModelProdSalesCapacityVersion> versions = capacityMapper.selectVersions();
        ModelProdSalesCapacityVersion current = capacityMapper.selectCurrentVersion();
        ModelProdSalesCapacityVersion shown = versionId == null ? current : requireVersion(versionId);
        if (shown == null && versions != null && !versions.isEmpty()) {
            shown = versions.get(0);
        }
        Map<String, Object> out = envelope(versions, shown);
        out.put("can_maintain", Boolean.valueOf(canMaintain(username)));
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> upload(String username, MultipartFile file) throws Exception {
        String actor = requireManager(username);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择要上传的 Excel");
        }
        String name = file.getOriginalFilename();
        List<Captured> captured;
        try (Workbook workbook = ModelProdSalesPoiBootstrap.openWorkbook(file.getBytes(), "产能上传")) {
            com.poi.modelprodsales.integrate.ModelProdSalesPeriodHeaderStandardizeSupport.normalizeWorkbook(workbook);
            captured = ModelProdSalesCapacityCaptureSupport.read(workbook);
        }
        if (captured.isEmpty()) {
            throw new IllegalArgumentException("没有读到「瓶颈投产-产能」或「模块-产能」。请确认是分厂表，并且表头能认出月和周。");
        }
        String label = StringUtils.hasText(name) ? name.trim() : "上传的 Excel";
        ModelProdSalesCapacityVersion version = insertVersion(actor, label);
        int sort = 1;
        for (Captured item : captured) {
            ModelProdSalesCapacityRow row = new ModelProdSalesCapacityRow();
            row.setVersionId(version.getId());
            row.setSortNo(Integer.valueOf(sort++));
            row.setPlantName(item.plant);
            row.setProjectNo(item.projectNo);
            row.setMajorModel(item.majorModel);
            row.setModelName(item.model);
            row.setCustomerName(item.customer);
            row.setConfigText(item.config);
            row.setCategory(item.category);
            row.setMonthsJson(JSON.writeValueAsString(item.months));
            row.setWeeksJson(JSON.writeValueAsString(item.weeks));
            capacityMapper.insertRow(row);
        }
        Map<String, Object> meta = load(version.getId(), actor);
        meta.put("message", "已读取 " + captured.size() + " 行，存为版本 " + version.getVersionNo());
        return meta;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> restore(String username, Long versionId) {
        requireManager(username);
        ModelProdSalesCapacityVersion version = requireVersion(versionId);
        capacityMapper.clearCurrent();
        capacityMapper.markCurrent(version.getId());
        return load(version.getId(), username);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> delete(String username, Long versionId) {
        requireManager(username);
        ModelProdSalesCapacityVersion version = requireVersion(versionId);
        boolean current = Boolean.TRUE.equals(version.getIsCurrent());
        capacityMapper.deleteByVersionId(version.getId());
        capacityMapper.deleteVersion(version.getId());
        if (current) {
            List<ModelProdSalesCapacityVersion> left = capacityMapper.selectVersions();
            if (left != null && !left.isEmpty()) {
                capacityMapper.clearCurrent();
                capacityMapper.markCurrent(left.get(0).getId());
            }
        }
        return load(null, username);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> save(String username, Long versionId, List<Map<String, Object>> rows) throws Exception {
        requireManager(username);
        ModelProdSalesCapacityVersion version = requireVersion(versionId);
        List<ModelProdSalesCapacityRow> stored = capacityMapper.selectByVersionId(version.getId());
        Map<Long, ModelProdSalesCapacityRow> byId = new LinkedHashMap<Long, ModelProdSalesCapacityRow>();
        if (stored != null) {
            for (ModelProdSalesCapacityRow row : stored) {
                if (row != null && row.getId() != null) {
                    byId.put(row.getId(), row);
                }
            }
        }
        Set<Long> kept = new LinkedHashSet<Long>();
        int sort = 1;
        if (rows != null) {
            for (Map<String, Object> incoming : rows) {
                if (incoming == null || blankRow(incoming)) {
                    continue;
                }
                Long id = longOrNull(incoming.get("id"));
                ModelProdSalesCapacityRow target = id == null ? null : byId.get(id);
                if (target == null) {
                    target = new ModelProdSalesCapacityRow();
                    target.setVersionId(version.getId());
                    target.setMonthsJson("{}");
                    copyEditable(target, incoming);
                    target.setSortNo(Integer.valueOf(sort++));
                    capacityMapper.insertRow(target);
                } else {
                    copyEditable(target, incoming);
                    target.setSortNo(Integer.valueOf(sort++));
                    capacityMapper.updateRow(target);
                    kept.add(target.getId());
                }
            }
        }
        for (Long id : byId.keySet()) {
            if (!kept.contains(id)) {
                capacityMapper.deleteRow(id, version.getId());
            }
        }
        Map<String, Object> meta = load(version.getId(), username);
        meta.put("message", "已保存 " + (sort - 1) + " 行");
        return meta;
    }

    public Map<String, Object> compare(String username, Integer fileId, Long versionId) throws Exception {
        FillContext ctx = openFill(username, fileId, versionId);
        ApplyResult applied;
        try (Workbook workbook = ModelProdSalesPoiBootstrap.openWorkbook(ctx.file.getFileData(), "比对产能")) {
            applied = ModelProdSalesCapacityCaptureSupport.compare(workbook, ctx.rows);
        } finally {
            com.poi.modelprodsales.integrate.ModelProdSalesCellReader.clearCaches();
        }
        return fillMeta(ctx.file, ctx.version, applied, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> apply(String username, Integer fileId, Long versionId) throws Exception {
        FillContext ctx = openFill(username, fileId, versionId);
        ExcelFile file = ctx.file;
        ApplyResult applied;
        try (Workbook workbook = ModelProdSalesPoiBootstrap.openWorkbook(file.getFileData(), "填充产能");
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            applied = ModelProdSalesCapacityCaptureSupport.apply(workbook, ctx.rows);
            ModelProdSalesWorkbookFinish.writeValues(workbook, bos);
            ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(
                    bos.toByteArray(), file.getFileName());
            file.setFileData(xlsm.bytes);
            file.setFileName(xlsm.fileName);
            file.setContentType("application/vnd.ms-excel.sheet.macroEnabled.12");
            excelFileMapper.updateById(file);
        } finally {
            com.poi.modelprodsales.integrate.ModelProdSalesCellReader.clearCaches();
        }
        return fillMeta(file, ctx.version, applied, true);
    }

    private FillContext openFill(String username, Integer fileId, Long versionId) {
        String actor = requireUser(username);
        ExcelFile file = loadFillable(fileId, actor);
        ModelProdSalesCapacityVersion version = versionId == null
                ? capacityMapper.selectCurrentVersion()
                : requireVersion(versionId);
        if (version == null) {
            throw new IllegalArgumentException("还没有产能版本");
        }
        List<Captured> rows = toCaptured(capacityMapper.selectByVersionId(version.getId()));
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("这个版本没有可填充的产能");
        }
        FillContext ctx = new FillContext();
        ctx.file = file;
        ctx.version = version;
        ctx.rows = rows;
        return ctx;
    }

    private Map<String, Object> fillMeta(ExcelFile file, ModelProdSalesCapacityVersion version,
                                         ApplyResult applied, boolean wroteFile) {
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("file_id", file.getId());
        meta.put("file_name", file.getFileName());
        meta.put("version_id", version.getId());
        meta.put("version_no", version.getVersionNo());
        List<Long> matchedIds = new ArrayList<Long>();
        List<Long> missedIds = new ArrayList<Long>();
        for (Map.Entry<String, List<Long>> entry : applied.idsByKey.entrySet()) {
            if (applied.hitKeys.contains(entry.getKey())) {
                matchedIds.addAll(entry.getValue());
            } else {
                missedIds.addAll(entry.getValue());
            }
        }
        int missedProjects = 0;
        for (String key : applied.missKeys) {
            if (!applied.hitKeys.contains(key)) {
                missedProjects++;
            }
        }
        String message = "匹配到 " + applied.hitKeys.size() + " 个项目，未匹配 " + missedProjects + " 个项目。";
        meta.put("written", Integer.valueOf(applied.written));
        meta.put("matched_rows", Integer.valueOf(applied.matchedRows));
        meta.put("matched_projects", Integer.valueOf(applied.hitKeys.size()));
        meta.put("missed_projects", Integer.valueOf(missedProjects));
        meta.put("matched_ids", matchedIds);
        meta.put("missed_ids", missedIds);
        meta.put("missed", applied.missedRows);
        meta.put("missed_count", Integer.valueOf(applied.missedRows.size()));
        meta.put("message", wroteFile ? "已填入。" + message : message);
        return meta;
    }

    private static final class FillContext {
        private ExcelFile file;
        private ModelProdSalesCapacityVersion version;
        private List<Captured> rows;
    }

    private Map<String, Object> envelope(List<ModelProdSalesCapacityVersion> versions,
                                         ModelProdSalesCapacityVersion shown) {
        Map<Long, Integer> counts = counts();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("versions", versionMaps(versions, counts));
        out.put("header_labels", ModelProdSalesHeaderNames.currentLabels("plant"));
        out.put("header_label_scope", "plant");
        out.put("key_headers", capacityKeyHeaders());
        if (shown == null) {
            out.put("version_id", null);
            out.put("month_headers", new ArrayList<String>());
            out.put("week_headers", new ArrayList<String>());
            out.put("rows", new ArrayList<Map<String, Object>>());
            return out;
        }
        List<ModelProdSalesCapacityRow> stored = capacityMapper.selectByVersionId(shown.getId());
        Set<String> weeks = new LinkedHashSet<String>();
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (stored != null) {
            for (ModelProdSalesCapacityRow row : stored) {
                Map<String, String> weekMap = readMap(row.getWeeksJson());
                weeks.addAll(weekMap.keySet());
                Map<String, Object> one = new LinkedHashMap<String, Object>();
                one.put("id", row.getId());
                one.put("plant", row.getPlantName());
                one.put("project_no", row.getProjectNo());
                one.put("major_model", row.getMajorModel());
                one.put("model", row.getModelName());
                one.put("customer", row.getCustomerName());
                one.put("config", row.getConfigText());
                one.put("category", row.getCategory());
                one.put("weeks", weekMap);
                rows.add(one);
            }
        }
        out.put("version_id", shown.getId());
        out.put("month_headers", new ArrayList<String>());
        out.put("week_headers", new ArrayList<String>(weeks));
        out.put("rows", rows);
        return out;
    }

    private static List<String> capacityKeyHeaders() {
        Map<String, String> labels = ModelProdSalesHeaderNames.currentLabels("plant");
        List<String> keys = new ArrayList<String>();
        keys.add("厂别名称");
        keys.add(labels.get("项目号"));
        keys.add(labels.get("大机种"));
        keys.add(labels.get("机种-DP/MRP"));
        keys.add(labels.get("客户"));
        keys.add(labels.get("配置"));
        keys.add(labels.get("类别"));
        return keys;
    }

    private List<Captured> toCaptured(List<ModelProdSalesCapacityRow> stored) {
        List<Captured> out = new ArrayList<Captured>();
        if (stored == null) {
            return out;
        }
        for (ModelProdSalesCapacityRow row : stored) {
            Captured item = new Captured();
            item.plant = text(row.getPlantName());
            item.projectNo = text(row.getProjectNo());
            item.majorModel = text(row.getMajorModel());
            item.model = text(row.getModelName());
            item.customer = text(row.getCustomerName());
            item.config = text(row.getConfigText());
            String rawCategory = text(row.getCategory());
            String canonCategory = ModelProdSalesCapacityCaptureSupport.canonicalCategory(rawCategory);
            item.category = canonCategory.isEmpty() ? rawCategory : canonCategory;
            item.id = row.getId();
            item.months.putAll(readMap(row.getMonthsJson()));
            item.weeks.putAll(readMap(row.getWeeksJson()));
            out.add(item);
        }
        return out;
    }

    private ModelProdSalesCapacityVersion insertVersion(String actor, String label) {
        Integer max = capacityMapper.selectMaxVersionNo();
        int next = (max == null ? 0 : max.intValue()) + 1;
        capacityMapper.clearCurrent();
        ModelProdSalesCapacityVersion version = new ModelProdSalesCapacityVersion();
        version.setVersionNo(Integer.valueOf(next));
        version.setSourceLabel(label);
        version.setCreatedBy(actor);
        version.setIsCurrent(Boolean.TRUE);
        capacityMapper.insertVersion(version);
        return version;
    }

    private ModelProdSalesCapacityVersion requireVersion(Long versionId) {
        if (versionId == null) {
            throw new IllegalArgumentException("请选择版本");
        }
        ModelProdSalesCapacityVersion version = capacityMapper.selectVersion(versionId);
        if (version == null) {
            throw new IllegalArgumentException("版本不存在");
        }
        return version;
    }

    private ExcelFile loadFillable(Integer fileId, String actor) {
        if (fileId == null) {
            throw new IllegalArgumentException("文件 ID 无效");
        }
        ExcelFile file = excelFileMapper.selectWithDataById(fileId);
        if (file == null || "被删除".equals(file.getDeleteStatus())) {
            throw new IllegalArgumentException("文件不存在或已删除");
        }
        if (!FILL_CATEGORIES.contains(file.getFileCategory())) {
            throw new IllegalArgumentException("只能填进终表、直接生成区或手改区的 Excel");
        }
        if (fileVaultAuthService == null || !fileVaultAuthService.isManager(actor)) {
            String owner = file.getUploaderUsername() == null ? "" : file.getUploaderUsername().trim();
            if (!actor.equalsIgnoreCase(owner)) {
                throw new IllegalArgumentException("只能填本人的 Excel");
            }
        }
        if (file.getFileData() == null || file.getFileData().length == 0) {
            throw new IllegalArgumentException("文件内容为空");
        }
        return file;
    }

    private Map<Long, Integer> counts() {
        Map<Long, Integer> out = new LinkedHashMap<Long, Integer>();
        List<Map<String, Object>> raw = capacityMapper.countRowsByVersion();
        if (raw == null) {
            return out;
        }
        for (Map<String, Object> row : raw) {
            if (row == null || row.get("versionId") == null) {
                continue;
            }
            long id = ((Number) row.get("versionId")).longValue();
            Object rawCount = row.get("cnt");
            if (rawCount == null) {
                rawCount = row.get("CNT");
            }
            int count = rawCount == null ? 0 : ((Number) rawCount).intValue();
            out.put(Long.valueOf(id), Integer.valueOf(count));
        }
        return out;
    }

    private List<Map<String, Object>> versionMaps(List<ModelProdSalesCapacityVersion> versions,
                                                  Map<Long, Integer> counts) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (versions == null) {
            return out;
        }
        for (ModelProdSalesCapacityVersion version : versions) {
            if (version == null) {
                continue;
            }
            Integer count = counts.get(version.getId());
            Map<String, Object> one = new LinkedHashMap<String, Object>();
            one.put("id", version.getId());
            one.put("version_no", version.getVersionNo());
            one.put("source_label", version.getSourceLabel());
            one.put("created_by", version.getCreatedBy());
            one.put("row_count", Integer.valueOf(count == null ? 0 : count.intValue()));
            one.put("current", Boolean.TRUE.equals(version.getIsCurrent()));
            one.put("created_at", formatTime(version.getCreatedAt()));
            out.add(one);
        }
        return out;
    }

    private Map<String, String> readMap(String json) {
        if (!StringUtils.hasText(json)) {
            return new LinkedHashMap<String, String>();
        }
        try {
            Map<String, String> map = JSON.readValue(json, TEXT_MAP);
            return map == null ? new LinkedHashMap<String, String>() : map;
        } catch (Exception ex) {
            return new LinkedHashMap<String, String>();
        }
    }

    private String requireUser(String username) {
        if (!StringUtils.hasText(username)) {
            throw new IllegalArgumentException("请先登录");
        }
        return username.trim();
    }

    /**
     * 与产销页管理用户同一套：门户「产销汇总（管理）」或超级管理员。
     * 不能只认文件库超管，否则 PC 管理会被拒绝。
     */
    private boolean canMaintain(String username) {
        if (!StringUtils.hasText(username) || modelProdSalesService == null) {
            return false;
        }
        try {
            Map<String, Object> me = modelProdSalesService.getPageManagerMe(username.trim());
            return me != null && Boolean.TRUE.equals(me.get("isPageManager"));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private String requireManager(String username) {
        String actor = requireUser(username);
        if (!canMaintain(actor)) {
            throw new IllegalArgumentException("只有管理用户可以维护产能版本");
        }
        return actor;
    }

    private void copyEditable(ModelProdSalesCapacityRow target, Map<String, Object> incoming) throws Exception {
        target.setPlantName(text(incoming.get("plant")));
        target.setProjectNo(text(incoming.get("project_no")));
        target.setMajorModel(text(incoming.get("major_model")));
        target.setModelName(text(incoming.get("model")));
        target.setCustomerName(text(incoming.get("customer")));
        target.setConfigText(text(incoming.get("config")));
        target.setCategory(categoryText(text(incoming.get("category"))));
        target.setWeeksJson(JSON.writeValueAsString(weekMap(incoming.get("weeks"))));
    }

    private static String categoryText(String value) {
        String canon = ModelProdSalesCapacityCaptureSupport.canonicalCategory(value);
        return StringUtils.hasText(canon) ? canon : value;
    }

    private static boolean blankRow(Map<String, Object> incoming) {
        if (StringUtils.hasText(text(incoming.get("plant")))) return false;
        if (StringUtils.hasText(text(incoming.get("project_no")))) return false;
        if (StringUtils.hasText(text(incoming.get("major_model")))) return false;
        if (StringUtils.hasText(text(incoming.get("model")))) return false;
        if (StringUtils.hasText(text(incoming.get("customer")))) return false;
        if (StringUtils.hasText(text(incoming.get("config")))) return false;
        if (StringUtils.hasText(text(incoming.get("category")))) return false;
        return weekMap(incoming.get("weeks")).isEmpty();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> weekMap(Object raw) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (!(raw instanceof Map)) {
            return out;
        }
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) raw).entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            String key = String.valueOf(entry.getKey()).trim();
            String value = text(entry.getValue());
            if (!key.isEmpty() && !value.isEmpty()) {
                out.put(key, value);
            }
        }
        return out;
    }

    private static Long longOrNull(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number) {
            return Long.valueOf(((Number) raw).longValue());
        }
        String text = String.valueOf(raw).trim();
        if (!text.matches("-?\\d+")) {
            return null;
        }
        return Long.valueOf(text);
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }

    private static String formatTime(LocalDateTime time) {
        return time == null ? "" : STAMP.format(time);
    }
}
