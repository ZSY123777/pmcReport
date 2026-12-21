package com.poi.modelprodsales;

import com.poi.entity.ExcelFile;
import com.poi.mapper.ExcelFileMapper;
import com.poi.modelprodsales.integrate.ModelProdSalesBlockFormulaWriter;
import com.poi.modelprodsales.integrate.ModelProdSalesIntegrateEngine;
import com.poi.modelprodsales.integrate.ModelProdSalesIntegrateFileLog;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.portal.PortalPageCatalog;
import com.poi.service.FileVaultAuthService;
import com.poi.service.PortalAccessService;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.annotation.PreDestroy;

@Slf4j
@Service
public class ModelProdSalesServiceImpl implements ModelProdSalesService {

    private static final long MAX_FILE_SIZE = 50 * 1024 * 1024;

    /** 生成下月后台线程：与请求线程分离，刷新页面不中断任务 */
    private final ExecutorService rollNextExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "mps-roll-next");
        t.setDaemon(true);
        return t;
    });

    @Autowired
    private ExcelFileMapper excelFileMapper;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Autowired
    private ModelProdSalesIntegrateEngine integrateEngine;

    @Autowired
    private ModelProdSalesHeaderMetaSupport headerMetaSupport;

    @Autowired
    private ModelProdSalesPlantConfigSupport plantConfigSupport;

    @Autowired
    private ModelProdSalesSortMapSupport sortMapSupport;

    @Autowired
    private ModelProdSalesTopLayoutSupport topLayoutSupport;

    @Autowired
    private ModelProdSalesMacroConfigSupport macroConfigSupport;

    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    @Autowired
    private PortalAccessService portalAccessService;

    @Autowired(required = false)
    private ModelProdSalesUserSuiteService userSuiteService;

    @Override
    public Map<String, Object> headerMeta(String stepKey, String period) {
        java.time.YearMonth ym = null;
        if (StringUtils.hasText(period)) {
            try {
                ym = java.time.YearMonth.parse(period.trim());
            } catch (Exception e) {
                throw new IllegalArgumentException("月版本须为 yyyy-MM：" + period);
            }
        }
        return headerMetaSupport.buildStepMeta(stepKey, ym);
    }

    @Override
    public Map<String, Object> saveHeaderColEdits(List<Map<String, Object>> edits, List<Long> order) {
        return headerMetaSupport.saveColEdits(edits, order);
    }

    @Override
    public Map<String, Object> getPlantConfig() {
        Map<String, Object> view = plantConfigSupport.getConfigView();
        view.put("sortRows", sortMapSupport.viewRows());
        view.put("sortSource", sortMapSupport.source());
        view.putAll(topLayoutSupport.view());
        return view;
    }

    @Override
    public Map<String, Object> savePlantConfig(List<String> plantCodes,
                                               List<List<String>> formerCodes,
                                               List<Map<String, String>> sortRows,
                                               List<String> topGroupLabels,
                                               List<String> topDeptNames,
                                               List<String> topDeptLabels,
                                               String username) {
        String actor = requireManager(username, "仅管理用户可保存产销配置");
        plantConfigSupport.savePlantCodes(plantCodes, formerCodes, actor);
        if (sortRows != null) {
            sortMapSupport.replaceAll(sortRows, actor);
        }
        if (topGroupLabels != null || topDeptNames != null || topDeptLabels != null) {
            topLayoutSupport.replace(topGroupLabels, topDeptNames, topDeptLabels, actor);
        }
        return getPlantConfig();
    }

    @Override
    public Map<String, Object> savePlantConfigEach(List<String> plantCodes,
                                                   List<List<String>> formerCodes,
                                                   List<Map<String, String>> sortRows,
                                                   List<String> topGroupLabels,
                                                   List<String> topDeptNames,
                                                   List<List<String>> topDeptLabelSets,
                                                   String username) {
        String actor = requireManager(username, "仅管理用户可保存产销配置");
        plantConfigSupport.savePlantCodes(plantCodes, formerCodes, actor);
        if (sortRows != null) {
            sortMapSupport.replaceAll(sortRows, actor);
        }
        if (topDeptLabelSets != null) {
            topLayoutSupport.replaceEach(topGroupLabels, topDeptNames, topDeptLabelSets, actor);
        }
        return getPlantConfig();
    }

    @Override
    public Map<String, Object> getMacroConfig() {
        return macroConfigSupport.view();
    }

    @Override
    public Map<String, Object> integrateFormulaAndSave(MultipartFile file, String years) throws Exception {
        return integrateAndSave(file, true, years, false);
    }

    @Override
    public Map<String, Object> integrateDataAndSave(MultipartFile file, String years) throws Exception {
        return integrateAndSave(file, false, years, false);
    }

    @Override
    public Map<String, Object> generateTemplateAndSave(boolean formulaMode, String years,
            boolean includeSampleBlock) throws Exception {
        List<Integer> yearList = ModelProdSalesLayout.parseYears(years);
        ModelProdSalesIntegrateResult result = integrateEngine.generateTemplate(
                formulaMode, yearList, includeSampleBlock);
        return saveResult(result, null, formulaMode, yearList, true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> clearIntegrateHistory(String username) {
        requireManager(username);
        int formulaDeleted = excelFileMapper.deleteByCategory(FILE_CATEGORY_FORMULA);
        int dataDeleted = excelFileMapper.deleteByCategory(FILE_CATEGORY_DATA);

        log.info("机种产销历史已清空 formula={} data={} by={}", formulaDeleted, dataDeleted, username);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("deleted_formula", formulaDeleted);
        meta.put("deleted_data", dataDeleted);
        meta.put("deleted_total", formulaDeleted + dataDeleted);
        return meta;
    }

    @PreDestroy
    public void shutdownRollNextExecutor() {
        rollNextExecutor.shutdownNow();
    }

    @Override
    public List<Map<String, Object>> listIntegrateHistory(String username) {
        String actor = requireUsername(username);
        boolean manager = isManager(actor);
        List<Map<String, Object>> running = new ArrayList<>();
        running.addAll(ModelProdSalesFinalGenerateGuard.listRunningJobRows(
                ModelProdSalesFinalGenerateGuard.KIND_EXPORT_FINAL));
        // 生成下月·公式/数据：出现在直接生成区
        for (Map<String, Object> row : ModelProdSalesFinalGenerateGuard.listRunningJobRows(
                ModelProdSalesFinalGenerateGuard.KIND_ROLL_NEXT)) {
            String mode = row.get("mode") == null ? "" : String.valueOf(row.get("mode"));
            if (!"edited".equalsIgnoreCase(mode)) {
                running.add(row);
            }
        }
        List<Map<String, Object>> done = new ArrayList<>();
        appendHistoryCategory(done, FILE_CATEGORY_FORMULA);
        appendHistoryCategory(done, FILE_CATEGORY_DATA);
        done.sort((a, b) -> {
            String ta = a.get("upload_time") == null ? "" : String.valueOf(a.get("upload_time"));
            String tb = b.get("upload_time") == null ? "" : String.valueOf(b.get("upload_time"));
            return tb.compareTo(ta);
        });
        List<Map<String, Object>> out = new ArrayList<>(running.size() + done.size());
        out.addAll(running);
        out.addAll(done);
        out = filterOwnUploaderUnlessManager(out, actor, manager);
        if (out.size() > 80) {
            return out.subList(0, 80);
        }
        return out;
    }

    private void appendHistoryCategory(List<Map<String, Object>> out, String category) {
        List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategory(category);
        if (files == null) {
            return;
        }
        for (ExcelFile file : files) {
            if (file == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("file_id", file.getId());
            row.put("file_name", file.getFileName());
            row.put("file_category", file.getFileCategory());
            row.put("mode_label", FILE_CATEGORY_DATA.equals(category) ? "数据版" : "公式版");
            row.put("run_status", "done");
            row.put("upload_time", file.getUploadTime());
            row.put("elapsed_ms", file.getElapsedMs());
            row.put("uploader_username", file.getUploaderUsername());
            // 与落库 sheet_name=yyyy-MM 对齐，供前端「产销表产出」按月过滤
            String period = file.getSheetName();
            if (StringUtils.hasText(period)) {
                String trimmed = period.trim();
                row.put("sheet_name", trimmed);
                row.put("period", trimmed);
            }
            out.add(row);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadPublicWorkbook(MultipartFile file, String sheetName, String username)
            throws Exception {
        validateUpload(file);
        String actor = normalizeUsername(username);
        String slot = ModelProdSalesConstants.normalizePublicSheetSlot(sheetName);
        if (slot == null) {
            throw new IllegalArgumentException("无效的公共坑位 Sheet：" + sheetName);
        }
        ModelProdSalesPublicSheetSupport.SheetBlob blob = ModelProdSalesPublicSheetSupport
                .extractSheetForSlot(file.getBytes(), slot);
        excelFileMapper.deleteByCategoryAndSheetName(FILE_CATEGORY_PUBLIC, slot);
        ExcelFile saved = savePublicSheet(slot, blob.getBytes(), actor);
        log.info("机种产销公共坑位已覆盖 slot={} fileId={} user={}", slot, saved.getId(), actor);

        Map<String, Object> meta = toStoredFileMeta(saved, "坑位「" + slot + "」已覆盖上传");
        meta.put("slot_no", slotNoOf(slot));
        meta.put("slots", listPublicSheets());
        return meta;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadMasterWorkbook(MultipartFile file, String username) throws Exception {
        validateUpload(file);
        String actor = requireUsername(username);
        ExcelFile saved = saveUploadedWorkbook(file, FILE_CATEGORY_MASTER, actor,
                ModelProdSalesConstants.SHEET_MASTER_DATA);
        log.info("机种产销主数据模板已追加 fileId={} user={}", saved.getId(), actor);
        return toStoredFileMeta(saved, "主数据模板上传成功");
    }

    @Override
    public Map<String, Object> loadMasterGrid(String username) {
        String actor = requireUsername(username);
        String[] headers = ModelProdSalesHeaderCatalog.masterFixedHeaders();
        List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
        Integer fileId = null;
        ExcelFile latest = excelFileMapper.selectLatestWithDataByCategoryAndUploader(
                FILE_CATEGORY_MASTER, actor);
        if (latest != null && latest.getFileData() != null && latest.getFileData().length > 0) {
            fileId = latest.getId();
            try {
                rows = ModelProdSalesPersonalDateTemplateSupport.readMasterRows(latest.getFileData());
            } catch (Exception e) {
                throw new IllegalArgumentException("最新项目信息读不出来：" + e.getMessage());
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("headers", java.util.Arrays.asList(headers));
        out.put("rows", rows);
        out.put("file_id", fileId);
        return out;
    }

    @Override
    public Map<String, Object> saveMasterGrid(List<Map<String, String>> rows, String username) throws Exception {
        String actor = requireUsername(username);
        List<Map<String, String>> clean = new ArrayList<Map<String, String>>();
        String[] headers = ModelProdSalesHeaderCatalog.masterFixedHeaders();
        if (rows != null) {
            for (Map<String, String> raw : rows) {
                Map<String, String> rec = new LinkedHashMap<String, String>();
                boolean any = false;
                for (String h : headers) {
                    String v = raw == null ? "" : ModelProdSalesConstants.fixedFieldValue(raw, h).trim();
                    rec.put(h, v);
                    if (!v.isEmpty()) {
                        any = true;
                    }
                }
                if (!any) {
                    continue;
                }
                if (!StringUtils.hasText(ModelProdSalesConstants.fixedFieldValue(rec, "项目号"))
                        && !StringUtils.hasText(ModelProdSalesConstants.fixedFieldValue(rec, "机种-DP/MRP"))) {
                    throw new IllegalArgumentException("每一行至少填写「"
                            + ModelProdSalesHeaderNames.canonical("项目号") + "」或「"
                            + ModelProdSalesHeaderNames.canonical("机种-DP/MRP") + "」");
                }
                clean.add(rec);
            }
        }
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("请至少保留一行项目信息");
        }
        byte[] bytes = ModelProdSalesPersonalDateTemplateSupport.writeMasterGrid(clean);
        String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        String fileName = "项目信息-页面填写-" + clean.size() + "行-" + stamp + ".xlsx";
        ExcelFile saved = saveUploadedBytes(fileName, bytes, FILE_CATEGORY_MASTER, actor,
                ModelProdSalesConstants.SHEET_MASTER_DATA);
        log.info("机种产销项目信息已从页面保存 fileId={} user={} rows={}", saved.getId(), actor, clean.size());
        Map<String, Object> meta = toStoredFileMeta(saved, "项目信息已保存");
        meta.put("row_count", clean.size());
        return meta;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadPersonalWorkbook(MultipartFile file, String username, String period,
            boolean acceptHeaderMismatch, Integer overwriteFileId)
            throws Exception {
        validateUpload(file);
        if (!StringUtils.hasText(period)) {
            throw new IllegalArgumentException("请选择要上传到的月版本（每月表头不同，须与模板一致）");
        }
        String actor = requireUsername(username);
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        String periodLabel = ModelProdSalesPersonalCollectSupport.periodVersionLabel(ym);
        ModelProdSalesPersonalCollectSupport.ExtractResult extracted = ModelProdSalesPersonalCollectSupport
                .extractAndValidate(file.getBytes(), ym);

        if (!extracted.headerOk() && !acceptHeaderMismatch) {
            Map<String, Object> confirm = new java.util.LinkedHashMap<>();
            confirm.put("need_header_confirm", true);
            confirm.put("header_ok", false);
            // 前端只展示反推文案，不罗列缺列
            confirm.put("header_issues", java.util.Collections.emptyList());
            confirm.put("period", periodKey);
            confirm.put("period_label", periodLabel);
            confirm.put("data_row_count", extracted.dataRowCount);
            confirm.put("file_name", file.getOriginalFilename());
            confirm.put("overwrite_file_id", overwriteFileId);
            java.time.YearMonth suggested = extracted.suggestedPeriod;
            if (suggested != null) {
                confirm.put("suggested_period", ModelProdSalesPersonalCollectSupport.periodKey(suggested));
                confirm.put("suggested_period_label",
                        ModelProdSalesPersonalCollectSupport.periodVersionLabel(suggested));
            }
            confirm.put("message", ModelProdSalesPersonalCollectSupport.formatHeaderMismatchMessage(
                    ym, suggested));
            log.info("机种产销个人上传表头确认 period={} suggested={} issueCount={}",
                    periodKey, suggested, extracted.headerIssues == null ? 0 : extracted.headerIssues.size());
            return confirm;
        }

        String orig = file.getOriginalFilename();
        String safeName = (orig == null || orig.isBlank())
                ? ("产销数据_" + periodKey + ".xlsx")
                : orig;

        ExcelFile excelFile;
        boolean overwritten = false;
        if (overwriteFileId != null) {
            excelFile = overwritePersonalWorkbook(overwriteFileId, actor, periodKey, safeName,
                    extracted.singleSheetBytes);
            overwritten = true;
        } else {
            excelFile = new ExcelFile();
            excelFile.setFileName(safeName);
            excelFile.setContentType(resolveContentType(safeName));
            excelFile.setFileData(extracted.singleSheetBytes);
            excelFile.setUploadTime(LocalDateTime.now());
            excelFile.setFileCategory(FILE_CATEGORY_PERSONAL);
            excelFile.setUploaderUsername(actor);
            // sheet_name 存月版本；工作簿内 Sheet 名保持「项目」（或旧文件「产销数据」）
            excelFile.setSheetName(periodKey);
            insertExcelFileWithBlob(excelFile);
        }

        Map<String, Object> meta = toStoredFileMeta(excelFile, null);
        meta.put("need_header_confirm", false);
        meta.put("overwritten", overwritten);
        meta.put("period", periodKey);
        meta.put("period_label", periodLabel);
        meta.put("data_row_count", extracted.dataRowCount);
        meta.put("header_ok", extracted.headerOk());
        meta.put("header_issues", extracted.headerIssues);
        meta.put("header_forced", acceptHeaderMismatch && !extracted.headerOk());
        if (overwritten) {
            if (!extracted.headerOk()) {
                meta.put("message", "已覆盖「" + periodLabel
                        + "」本条记录（表头与模板不一致，已按确认入库；覆盖前版本可在历史记录查看）");
                meta.put("remark", String.join("；", extracted.headerIssues));
            } else {
                meta.put("message", "已覆盖「" + periodLabel + "」本条记录（覆盖前版本可在历史记录查看）");
                meta.put("remark", "");
            }
            log.info("机种产销个人产销数据已覆盖 fileId={} user={} period={} headerOk={} forced={}",
                    excelFile.getId(), actor, periodKey, extracted.headerOk(),
                    acceptHeaderMismatch && !extracted.headerOk());
        } else if (!extracted.headerOk()) {
            meta.put("message", "已上传到「" + periodLabel
                    + "」（表头与模板不一致，已按确认入库；建议修正后重传）");
            meta.put("remark", String.join("；", extracted.headerIssues));
            log.info("机种产销个人产销数据已追加 fileId={} user={} period={} headerOk={} forced={}",
                    excelFile.getId(), actor, periodKey, extracted.headerOk(),
                    acceptHeaderMismatch && !extracted.headerOk());
        } else {
            meta.put("message", "产销数据已上传到「" + periodLabel + "」");
            meta.put("remark", "");
            log.info("机种产销个人产销数据已追加 fileId={} user={} period={} headerOk={} forced={}",
                    excelFile.getId(), actor, periodKey, extracted.headerOk(),
                    acceptHeaderMismatch && !extracted.headerOk());
        }
        return meta;
    }

    /**
     * 覆盖本条个人记录：旧二进制写入历史分类，当前行原地更新（主列表仍一行）。
     */
    private ExcelFile overwritePersonalWorkbook(Integer overwriteFileId, String actor, String periodKey,
            String safeName, byte[] newBytes) {
        ExcelFile current = excelFileMapper.selectWithDataById(overwriteFileId);
        if (current == null) {
            throw new IllegalArgumentException("要覆盖的记录不存在或已删除");
        }
        if (!FILE_CATEGORY_PERSONAL.equals(current.getFileCategory())) {
            throw new IllegalArgumentException("只能覆盖个人产销数据记录");
        }
        requireOwnerOrManager(current, actor, "只能覆盖本人上传的产销数据");

        // 快照覆盖前版本
        ExcelFile hist = new ExcelFile();
        hist.setFileName(current.getFileName());
        hist.setContentType(current.getContentType());
        hist.setFileData(current.getFileData());
        hist.setUploadTime(current.getUploadTime() != null ? current.getUploadTime() : LocalDateTime.now());
        hist.setFileCategory(FILE_CATEGORY_PERSONAL_HIST);
        hist.setUploaderUsername(current.getUploaderUsername());
        hist.setSheetName(personalHistSheetName(
                StringUtils.hasText(current.getSheetName()) ? current.getSheetName() : periodKey,
                current.getId()));
        insertExcelFileWithBlob(hist);

        current.setFileName(safeName);
        current.setContentType(resolveContentType(safeName));
        current.setFileData(newBytes);
        current.setUploadTime(LocalDateTime.now());
        current.setSheetName(periodKey);
        excelFileMapper.updateById(current);
        return current;
    }

    private static String personalHistSheetName(String periodKey, Integer currentFileId) {
        return periodKey + "|c:" + currentFileId;
    }

    private static String personalHistSheetSuffix(Integer currentFileId) {
        return "|c:" + currentFileId;
    }

    @Override
    public List<Map<String, Object>> listPersonalOverwriteHistory(Integer fileId, String username) {
        String actor = requireUsername(username);
        if (fileId == null) {
            throw new IllegalArgumentException("文件 ID 无效");
        }
        ExcelFile current = excelFileMapper.selectById(fileId);
        if (current == null) {
            throw new IllegalArgumentException("文件不存在或已删除");
        }
        if (!FILE_CATEGORY_PERSONAL.equals(current.getFileCategory())) {
            throw new IllegalArgumentException("仅个人产销数据支持查看覆盖历史");
        }
        requireOwnerOrManager(current, actor, "只能查看本人上传文件的覆盖历史");
        List<Map<String, Object>> out = new ArrayList<>();
        List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategoryAndSheetSuffix(
                FILE_CATEGORY_PERSONAL_HIST, personalHistSheetSuffix(fileId));
        if (files == null) {
            return out;
        }
        for (ExcelFile file : files) {
            Map<String, Object> meta = toStoredFileMetaOrNull(file);
            if (meta == null) {
                continue;
            }
            String sn = file.getSheetName();
            String periodPart = sn;
            if (StringUtils.hasText(sn) && sn.contains("|c:")) {
                periodPart = sn.substring(0, sn.indexOf("|c:"));
            }
            if (StringUtils.hasText(periodPart)) {
                try {
                    java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(periodPart);
                    meta.put("period", ModelProdSalesPersonalCollectSupport.periodKey(ym));
                    meta.put("period_label", ModelProdSalesPersonalCollectSupport.periodVersionLabel(ym));
                } catch (Exception ignored) {
                    meta.put("period", periodPart);
                }
            }
            meta.put("current_file_id", fileId);
            out.add(meta);
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> integratePersonalPeriod(String period, String username,
            boolean acceptStandardHeader,
            List<Integer> selectedFileIds) throws Exception {
        String actor = requireUsername(username);
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        String periodLabel = ModelProdSalesPersonalCollectSupport.periodVersionLabel(ym);
        List<ExcelFile> all = excelFileMapper.selectListWithDataByCategoryAndSheet(
                FILE_CATEGORY_PERSONAL, periodKey);
        if (all == null || all.isEmpty()) {
            throw new IllegalArgumentException("「" + periodLabel + "」尚无个人产销数据可叠加");
        }
        boolean manager = isManager(actor);
        if (!manager) {
            List<ExcelFile> ownOnly = new ArrayList<>();
            for (ExcelFile file : all) {
                if (file != null && isOwnedBy(file, actor)) {
                    ownOnly.add(file);
                }
            }
            all = ownOnly;
            if (all.isEmpty()) {
                throw new IllegalArgumentException("「" + periodLabel + "」尚无本人产销数据可叠加");
            }
        }
        java.util.LinkedHashSet<Integer> selectedIds = new java.util.LinkedHashSet<>();
        if (selectedFileIds != null) {
            for (Integer id : selectedFileIds) {
                if (id != null) {
                    selectedIds.add(id);
                }
            }
        }
        if (selectedIds.isEmpty()) {
            throw new IllegalArgumentException("请先勾选本月要参与生成的个人数据区文件");
        }
        List<ExcelFile> chosen = new ArrayList<>();
        for (ExcelFile file : all) {
            if (file != null && file.getId() != null && selectedIds.contains(file.getId())) {
                chosen.add(file);
            }
        }
        if (chosen.isEmpty()) {
            throw new IllegalArgumentException("所选文件不存在、已删除，或不属于「" + periodLabel + "」");
        }
        if (chosen.size() != selectedIds.size()) {
            throw new IllegalArgumentException("所选文件中有部分不存在、已删除，或不属于当前月版本，请刷新后重试");
        }
        if (!manager) {
            for (ExcelFile file : chosen) {
                if (!isOwnedBy(file, actor)) {
                    throw new IllegalArgumentException("普通用户只能勾选本人上传的产销数据");
                }
            }
        }
        // 按上传时间从旧到新
        List<ExcelFile> chronological = new ArrayList<>(chosen);
        java.util.Collections.reverse(chronological);

        List<byte[]> blobs = new ArrayList<>();
        java.util.LinkedHashSet<String> uniqUsers = new java.util.LinkedHashSet<>();
        List<Map<String, Object>> headerFileIssues = new ArrayList<>();
        for (ExcelFile f : chronological) {
            if (f == null || f.getFileData() == null || f.getFileData().length == 0) {
                continue;
            }
            ModelProdSalesPersonalCollectSupport.ExtractResult checked = ModelProdSalesPersonalCollectSupport
                    .extractAndValidate(f.getFileData(), ym);
            if (!checked.headerOk()) {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("file_id", f.getId());
                one.put("file_name", f.getFileName());
                one.put("uploader_username", f.getUploaderUsername());
                one.put("header_issues", checked.headerIssues);
                headerFileIssues.add(one);
            }
            blobs.add(f.getFileData());
            String u = normalizeUsername(f.getUploaderUsername());
            if (StringUtils.hasText(u)) {
                uniqUsers.add(u.toLowerCase(java.util.Locale.ROOT));
            }
        }
        if (blobs.isEmpty()) {
            throw new IllegalArgumentException("「" + periodLabel + "」文件内容为空，无法叠加");
        }
        if (!headerFileIssues.isEmpty() && !acceptStandardHeader) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("need_header_confirm", true);
            meta.put("period", periodKey);
            meta.put("period_label", periodLabel);
            meta.put("header_file_issues", headerFileIssues);
            meta.put("bad_file_count", headerFileIssues.size());
            meta.put("message", "「" + periodLabel + "」有 "
                    + headerFileIssues.size()
                    + " 个上传 Excel 的表头与该月标准表头不一致。是否仍按标准表头去集成数据？");
            log.info("机种产销月集成表头确认 period={} badFiles={}", periodKey, headerFileIssues.size());
            return meta;
        }

        ModelProdSalesPersonalCollectSupport.StackResult stacked = ModelProdSalesPersonalCollectSupport
                .stackPeriodFiles(blobs, ym);

        ExcelFile latestBundle = findLatestPersonalBundle(periodKey);
        if (latestBundle != null && latestBundle.getFileData() != null
                && java.util.Arrays.equals(latestBundle.getFileData(), stacked.bytes)) {
            Map<String, Object> meta = toStoredFileMeta(latestBundle,
                    "「" + periodLabel + "」源数据未变，沿用已有月集成（"
                            + stacked.setCount + " 套 / " + stacked.sourceFileCount + " 份上传）");
            meta.put("period", periodKey);
            meta.put("period_label", periodLabel);
            meta.put("contributor_count", uniqUsers.size());
            meta.put("contributors", new ArrayList<>(uniqUsers));
            meta.put("source_file_count", stacked.sourceFileCount);
            meta.put("data_row_count", stacked.dataRowCount);
            meta.put("set_count", stacked.setCount);
            meta.put("selected_file_ids", new ArrayList<>(selectedIds));
            meta.put("need_header_confirm", false);
            meta.put("header_forced", acceptStandardHeader && !headerFileIssues.isEmpty());
            meta.put("header_file_issues", headerFileIssues);
            meta.put("reused", true);
            log.info("机种产销月集成复用 period={} fileId={}（同月源数据未变）",
                    periodKey, latestBundle.getId());
            return meta;
        }

        String outName = ModelProdSalesDownloadFileNames.forBundle(ym);
        ModelProdSalesRefreshMacroInject.Named xlsm;
        try {
            xlsm = ModelProdSalesRefreshMacroInject.named(stacked.bytes, outName);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("写入刷新宏失败", ex);
        }
        outName = xlsm.fileName;
        ExcelFile saved = new ExcelFile();
        saved.setFileName(outName);
        saved.setContentType(resolveContentType(outName));
        saved.setFileData(xlsm.bytes);
        saved.setUploadTime(LocalDateTime.now());
        saved.setFileCategory(FILE_CATEGORY_PERSONAL_BUNDLE);
        saved.setUploaderUsername(actor);
        saved.setSheetName(periodKey);
        insertExcelFileWithBlob(saved);
        // 同月版本只保留最近 3 条集成历史
        prunePersonalBundles(periodKey, 3);

        Map<String, Object> meta = toStoredFileMeta(saved, outName + " 已生成（"
                + stacked.setCount + " 套 / " + stacked.dataRowCount + " 行 / "
                + stacked.sourceFileCount + " 份上传）");
        meta.put("period", periodKey);
        meta.put("period_label", periodLabel);
        meta.put("contributor_count", uniqUsers.size());
        meta.put("contributors", new ArrayList<>(uniqUsers));
        meta.put("source_file_count", stacked.sourceFileCount);
        meta.put("data_row_count", stacked.dataRowCount);
        meta.put("set_count", stacked.setCount);
        meta.put("selected_file_ids", new ArrayList<>(selectedIds));
        meta.put("need_header_confirm", false);
        meta.put("header_forced", acceptStandardHeader && !headerFileIssues.isEmpty());
        meta.put("header_file_issues", headerFileIssues);
        meta.put("reused", false);
        log.info("机种产销月集成完成 period={} fileId={} sets={} rows={} files={} headerForced={}",
                periodKey, saved.getId(), stacked.setCount, stacked.dataRowCount, stacked.sourceFileCount,
                acceptStandardHeader && !headerFileIssues.isEmpty());
        return meta;
    }

    @Override
    public ExcelFileWithAccess buildPersonalNextMonthWorkbook(Integer fileId, String username) throws Exception {
        String actor = requireUsername(username);
        if (fileId == null) {
            throw new IllegalArgumentException("文件 ID 无效");
        }
        ExcelFile source = excelFileMapper.selectWithDataById(fileId);
        if (source == null) {
            throw new IllegalArgumentException("文件不存在或已删除");
        }
        String category = source.getFileCategory();
        if (!FILE_CATEGORY_PERSONAL.equals(category) && !FILE_CATEGORY_PERSONAL_HIST.equals(category)) {
            throw new IllegalArgumentException("仅个人产销数据（含覆盖前历史）支持滚动生成下月");
        }
        requireOwnerOrManager(source, actor, "只能基于本人上传的产销数据滚动生成下月");
        if (source.getFileData() == null || source.getFileData().length == 0) {
            throw new IllegalArgumentException("源文件内容为空");
        }
        java.time.YearMonth srcYm = resolveStoredPeriod(source);
        ModelProdSalesPersonalRollSupport.RollResult rolled = ModelProdSalesPersonalRollSupport
                .rollForwardOneMonth(source.getFileData(), srcYm);
        String outName = ModelProdSalesDownloadFileNames.forProdFillTemplate(rolled.targetPeriod);
        log.info("机种产销滚动下月已生成(仅下载) sourceFileId={} {}→{} rows={} by={}",
                fileId,
                ModelProdSalesPersonalCollectSupport.periodKey(rolled.sourcePeriod),
                ModelProdSalesPersonalCollectSupport.periodKey(rolled.targetPeriod),
                rolled.dataRowCount, actor);
        ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(
                rolled.bytes, outName);
        return new ExcelFileWithAccess(xlsm.bytes, xlsm.fileName, resolveContentType(xlsm.fileName));
    }

    @Override
    public ExcelFileWithAccess buildFinalNextMonthWorkbook(Integer fileId, String username) throws Exception {
        String actor = requireUsername(username);
        if (fileId == null) {
            throw new IllegalArgumentException("文件 ID 无效");
        }
        ExcelFile source = excelFileMapper.selectWithDataById(fileId);
        if (source == null) {
            throw new IllegalArgumentException("文件不存在或已删除");
        }
        String category = source.getFileCategory();
        if (!FILE_CATEGORY_FORMULA.equals(category)
                && !FILE_CATEGORY_DATA.equals(category)
                && !FILE_CATEGORY_EDITED.equals(category)) {
            throw new IllegalArgumentException("仅「生成产销表」或「手改 Excel」支持滚动生成下月");
        }
        requireOwnerOrManager(source, actor, "只能基于本人生成或上传的表滚动生成下月");
        if (source.getFileData() == null || source.getFileData().length == 0) {
            throw new IllegalArgumentException("源文件内容为空");
        }
        java.time.YearMonth srcYm = resolveStoredPeriod(source);
        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled = ModelProdSalesFinalWorkbookRollSupport
                .rollForwardOneMonth(source.getFileData(), srcYm);
        boolean formulaMode = !FILE_CATEGORY_DATA.equals(category);
        String outName = ModelProdSalesDownloadFileNames.forFormulaOrData(rolled.targetPeriod, formulaMode);
        log.info("机种产销表滚动下月已生成(仅下载) sourceFileId={} category={} {}→{} sheets={} by={}",
                fileId, category,
                ModelProdSalesPersonalCollectSupport.periodKey(rolled.sourcePeriod),
                ModelProdSalesPersonalCollectSupport.periodKey(rolled.targetPeriod),
                rolled.rolledSheetCount, actor);
        ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(
                rolled.bytes, outName);
        return new ExcelFileWithAccess(xlsm.bytes, xlsm.fileName, resolveContentType(xlsm.fileName));
    }

    /**
     * 异步滚动生成下月：校验后立即入队；真正入库成功才回调 onSuccess（非「刚受理」）。
     * 刷新页面不中断；列表 Guard 仍可见「生成中」。
     */
    @Override
    public void enqueueRollFinalNextMonth(Integer fileId, String username,
            java.util.function.Consumer<Map<String, Object>> onSuccess,
            java.util.function.Consumer<String> onError) {
        String actor = requireUsername(username);
        if (fileId == null) {
            throw new IllegalArgumentException("文件 ID 无效");
        }
        ExcelFile source = excelFileMapper.selectWithDataById(fileId);
        if (source == null) {
            throw new IllegalArgumentException("文件不存在或已删除");
        }
        String category = source.getFileCategory();
        if (!FILE_CATEGORY_FORMULA.equals(category)
                && !FILE_CATEGORY_DATA.equals(category)
                && !FILE_CATEGORY_EDITED.equals(category)) {
            throw new IllegalArgumentException("仅「生成产销表」或「手改 Excel」支持滚动生成下月");
        }
        requireOwnerOrManager(source, actor, "只能基于本人生成或上传的表滚动生成下月");
        if (source.getFileData() == null || source.getFileData().length == 0) {
            throw new IllegalArgumentException("源文件内容为空");
        }

        java.time.YearMonth srcYm = resolveStoredPeriod(source);
        String sourcePeriodKey = ModelProdSalesPersonalCollectSupport.periodKey(srcYm);
        String sourcePeriodLabel = ModelProdSalesPersonalCollectSupport.periodVersionLabel(srcYm);
        java.time.YearMonth targetYm = srcYm.plusMonths(1);
        String targetPeriodKey = ModelProdSalesPersonalCollectSupport.periodKey(targetYm);
        String targetPeriodLabel = ModelProdSalesPersonalCollectSupport.periodVersionLabel(targetYm);
        String saveCategory = category;
        if (!FILE_CATEGORY_FORMULA.equals(saveCategory)
                && !FILE_CATEGORY_DATA.equals(saveCategory)
                && !FILE_CATEGORY_EDITED.equals(saveCategory)) {
            saveCategory = FILE_CATEGORY_FORMULA;
        }
        String modeKey = FILE_CATEGORY_EDITED.equals(saveCategory) ? "edited"
                : (FILE_CATEGORY_DATA.equals(saveCategory) ? "data" : "formula");
        String destLabel = FILE_CATEGORY_EDITED.equals(saveCategory) ? "手改区" : "直接生成区";
        String modeLabel = FILE_CATEGORY_DATA.equals(saveCategory) ? "数据版"
                : (FILE_CATEGORY_EDITED.equals(saveCategory) ? "手改上传" : "公式版");
        String runningName = targetPeriodKey + " 生成下月中…";
        String jobId = ModelProdSalesFinalGenerateGuard.begin(
                ModelProdSalesFinalGenerateGuard.KIND_ROLL_NEXT, actor, modeKey, targetPeriodKey, runningName);

        final byte[] sourceBytes = source.getFileData();
        final String finalSaveCategory = saveCategory;
        final java.time.YearMonth finalSrcYm = srcYm;
        rollNextExecutor.execute(() -> {
            try {
                ModelProdSalesFinalWorkbookRollSupport.RollResult rolled = ModelProdSalesFinalWorkbookRollSupport
                        .rollForwardOneMonth(sourceBytes, finalSrcYm);
                boolean formulaMode = !FILE_CATEGORY_DATA.equals(finalSaveCategory);
                String outName = ModelProdSalesDownloadFileNames.forFormulaOrData(
                        rolled.targetPeriod, formulaMode);
                ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(
                        rolled.bytes, outName);
                String storedName = xlsm.fileName;
                byte[] outBytes = xlsm.bytes;
                // 生成下月只改列组合。置灰+保护路径已停用；落盘时会拆掉旧保护。
                List<String> bnDpWarnings = Collections.emptyList();
                byte[] storedBytes = outBytes;
                ExcelFile saved = saveUploadedBytes(storedName, storedBytes,
                        finalSaveCategory, actor, targetPeriodKey);
                String msg = "已滚动生成「" + targetPeriodLabel + "」并写入" + destLabel;
                if (!bnDpWarnings.isEmpty()) {
                    msg = msg + "（瓶颈超限 " + bnDpWarnings.size() + " 处，已标红）";
                }
                Map<String, Object> meta = toStoredFileMeta(saved, msg);
                meta.put("run_status", "done");
                meta.put("job_id", jobId);
                meta.put("period", targetPeriodKey);
                meta.put("period_label", targetPeriodLabel);
                meta.put("source_period", sourcePeriodKey);
                meta.put("source_period_label", sourcePeriodLabel);
                meta.put("source_file_id", fileId);
                meta.put("mode", modeKey);
                meta.put("mode_label", modeLabel);
                meta.put("dest_label", destLabel);
                meta.put("warnings", bnDpWarnings);
                if (FILE_CATEGORY_EDITED.equals(finalSaveCategory)) {
                    meta.put("source_type", "edited_upload");
                    meta.put("source_label", "手改上传");
                }
                log.info("机种产销表滚动下月已入库 jobId={} sourceFileId={} newFileId={} category={} {}→{} bnDp={} by={}",
                        jobId, fileId, saved.getId(), finalSaveCategory,
                        sourcePeriodKey, targetPeriodKey, bnDpWarnings.size(), actor);
                if (onSuccess != null) {
                    onSuccess.accept(meta);
                }
            } catch (Throwable t) {
                log.error("机种产销表滚动下月异步失败 jobId={} sourceFileId={} by={}",
                        jobId, fileId, actor, t);
                String msg = t.getMessage() == null || t.getMessage().isBlank()
                        ? "生成下月失败"
                        : t.getMessage();
                if (onError != null) {
                    onError.accept(msg);
                }
            } finally {
                ModelProdSalesFinalGenerateGuard.end(jobId);
            }
        });
    }

    /** sheet_name=yyyy-MM；覆盖历史为 yyyy-MM|c:{id} */
    private static java.time.YearMonth resolveStoredPeriod(ExcelFile source) {
        String sn = source == null ? null : source.getSheetName();
        if (StringUtils.hasText(sn) && sn.contains("|c:")) {
            sn = sn.substring(0, sn.indexOf("|c:"));
        }
        return ModelProdSalesPersonalCollectSupport.parsePeriod(sn);
    }

    private ExcelFile findLatestPersonalBundle(String periodKey) {
        List<ExcelFile> bundles = excelFileMapper.selectListWithDataByCategoryAndSheet(
                FILE_CATEGORY_PERSONAL_BUNDLE, periodKey);
        if (bundles == null || bundles.isEmpty()) {
            return null;
        }
        return bundles.get(0);
    }

    @Override
    public List<Map<String, Object>> listPublicSheets() {
        List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategory(FILE_CATEGORY_PUBLIC);
        Map<String, ExcelFile> bySheet = new LinkedHashMap<>();
        if (files != null) {
            for (ExcelFile file : files) {
                if (file == null || !StringUtils.hasText(file.getSheetName())) {
                    continue;
                }
                String key = file.getSheetName().trim();
                // 同名保留最新（列表已按 upload_time DESC）
                bySheet.putIfAbsent(key.toLowerCase(), file);
            }
        }

        List<Map<String, Object>> out = new ArrayList<>();
        String[] slots = ModelProdSalesConstants.PUBLIC_SHEET_SLOTS;
        for (int i = 0; i < slots.length; i++) {
            String slot = slots[i];
            ExcelFile file = bySheet.get(slot.toLowerCase());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("slot_no", i + 1);
            row.put("sheet_name", slot);
            row.put("label", slot);
            row.put("filled", file != null);
            if (file != null) {
                row.put("file_id", file.getId());
                row.put("file_name", file.getFileName());
                row.put("file_category", file.getFileCategory());
                row.put("upload_time", file.getUploadTime());
                row.put("uploader_username", file.getUploaderUsername());
            } else {
                row.put("file_id", null);
                row.put("file_name", null);
                row.put("file_category", FILE_CATEGORY_PUBLIC);
                row.put("upload_time", null);
                row.put("uploader_username", null);
            }
            out.add(row);
        }
        return out;
    }

    @Override
    public ExcelFileWithAccess buildPublicSlotTemplate(String sheetName) {
        String slot = ModelProdSalesConstants.normalizePublicSheetSlot(sheetName);
        if (slot == null) {
            throw new IllegalArgumentException("无效的公共坑位 Sheet：" + sheetName);
        }
        String[] headers = headersForPublicSlot(slot);
        if (headers == null || headers.length == 0) {
            throw new IllegalArgumentException("坑位「" + slot + "」尚未配置模板表头");
        }
        try {
            byte[] bytes = ModelProdSalesPublicSheetSupport.buildHeaderOnlyWorkbook(slot, headers);
            String fileName = ModelProdSalesDownloadFileNames.forPublic(slot);
            ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(bytes, fileName);
            return new ExcelFileWithAccess(xlsm.bytes, xlsm.fileName, resolveContentType(xlsm.fileName));
        } catch (Exception e) {
            throw new IllegalStateException("生成坑位模板失败：" + e.getMessage(), e);
        }
    }

    @Override
    public ExcelFileWithAccess buildMasterTemplate() {
        try {
            byte[] bytes = ModelProdSalesPersonalDateTemplateSupport.buildEmptyMasterTemplate();
            String fileName = ModelProdSalesDownloadFileNames.forMasterBlankTemplate();
            ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(bytes, fileName);
            return new ExcelFileWithAccess(xlsm.bytes, xlsm.fileName, resolveContentType(xlsm.fileName));
        } catch (Exception e) {
            throw new IllegalStateException("生成主数据模板失败：" + e.getMessage(), e);
        }
    }

    @Override
    public ExcelFileWithAccess buildMasterDateTemplate(String username, String years, Integer fileId,
            String period, boolean headerOnly,
            boolean aggregateAll) {
        return buildMasterDateTemplate(username, years, fileId, null, period, headerOnly, aggregateAll);
    }

    @Override
    public ExcelFileWithAccess buildMasterDateTemplate(String username, String years, Integer fileId,
            Long suiteVersionId, String period, boolean headerOnly, boolean aggregateAll) {
        requireUsername(username);
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        try {
            if (headerOnly) {
                byte[] bytes = ModelProdSalesPersonalDateTemplateSupport.buildHeaderOnlyDateTemplate(ym);
                String fileName = ModelProdSalesDownloadFileNames.forProdFillTemplate(ym);
                return withRefreshMacros(bytes, fileName, null);
            }
            // 生成模板不读公共 PCS_DP_DETAIL，项目信息按已定版内容原样写出。
            byte[] pcsBytes = null;
            if (suiteVersionId != null) {
                if (userSuiteService == null) {
                    throw new IllegalStateException("项目信息版本服务不可用");
                }
                List<Map<String, String>> rows = userSuiteService.projectRowsOf(username, suiteVersionId);
                ModelProdSalesPersonalDateTemplateSupport.DateTemplateBuildResult built = ModelProdSalesPersonalDateTemplateSupport
                        .buildDateTemplateFromMasterRows(rows, pcsBytes, years, ym);
                String fileName = ModelProdSalesDownloadFileNames.forProdFillTemplate(ym);
                return withRefreshMacros(built.getBytes(), fileName, built.getWarningMessage());
            }
            if (aggregateAll) {
                List<Map<String, String>> merged = loadAggregatedMasterRows();
                if (merged.isEmpty()) {
                    throw new IllegalArgumentException("请先上传至少一份有效主数据");
                }
                ModelProdSalesPersonalDateTemplateSupport.DateTemplateBuildResult built = ModelProdSalesPersonalDateTemplateSupport
                        .buildDateTemplateFromMasterRows(
                                merged, pcsBytes, years, ym);
                String fileName = ModelProdSalesDownloadFileNames.forProdFillTemplate(ym);
                return withRefreshMacros(built.getBytes(), fileName, built.getWarningMessage());
            }
            ExcelFile master;
            if (fileId != null) {
                master = excelFileMapper.selectWithDataById(fileId);
                if (master == null) {
                    throw new IllegalArgumentException("主数据文件不存在或已删除");
                }
                if (!FILE_CATEGORY_MASTER.equals(master.getFileCategory())) {
                    throw new IllegalArgumentException("所选文件不是主数据");
                }
            } else {
                master = excelFileMapper.selectLatestWithDataByCategory(FILE_CATEGORY_MASTER);
            }
            if (master == null || master.getFileData() == null || master.getFileData().length == 0) {
                throw new IllegalArgumentException("请先上传主数据，或选择「空模板（仅表头）」");
            }
            ModelProdSalesPersonalDateTemplateSupport.DateTemplateBuildResult built = ModelProdSalesPersonalDateTemplateSupport
                    .buildDateTemplate(
                            master.getFileData(), pcsBytes, years, ym);
            String fileName = ModelProdSalesDownloadFileNames.forProdFillTemplate(ym);
            return withRefreshMacros(built.getBytes(), fileName, built.getWarningMessage());
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("生成产销数据模板失败：" + e.getMessage(), e);
        }
    }

    /** 项目模板生成的结果表带上同一套宏，文件名改为 xlsm。不改填写副本那一套宏。 */
    private ExcelFileWithAccess withRefreshMacros(byte[] bytes, String fileName, String warning)
            throws Exception {
        byte[] stored = ModelProdSalesRefreshMacroInject.inject(bytes);
        String name = ModelProdSalesRefreshMacroInject.xlsmName(fileName);
        return new ExcelFileWithAccess(stored, name, resolveContentType(name), warning);
    }

    @Override
    public ExcelFileWithAccess buildFillMacroDateTemplate(String username, String years, Integer fileId,
            String period, boolean headerOnly, boolean aggregateAll) {
        return buildFillMacroDateTemplate(username, years, fileId, null, period, headerOnly, aggregateAll);
    }

    @Override
    public ExcelFileWithAccess buildFillMacroDateTemplate(String username, String years, Integer fileId,
            Long suiteVersionId, String period, boolean headerOnly, boolean aggregateAll) {
        requireUsername(username);
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        try {
            List<java.util.Map<String, String>> masters = java.util.Collections.emptyList();
            byte[] pcsBytes = null;
            if (!headerOnly) {
                if (suiteVersionId != null) {
                    if (userSuiteService == null) {
                        throw new IllegalStateException("项目信息版本服务不可用");
                    }
                    masters = userSuiteService.projectRowsOf(username, suiteVersionId);
                } else if (aggregateAll) {
                    masters = loadAggregatedMasterRows();
                    if (masters.isEmpty()) {
                        throw new IllegalArgumentException("请先上传至少一份有效主数据");
                    }
                } else {
                    ExcelFile master;
                    if (fileId != null) {
                        master = excelFileMapper.selectWithDataById(fileId);
                        if (master == null) {
                            throw new IllegalArgumentException("主数据文件不存在或已删除");
                        }
                        if (!FILE_CATEGORY_MASTER.equals(master.getFileCategory())) {
                            throw new IllegalArgumentException("所选文件不是主数据");
                        }
                    } else {
                        master = excelFileMapper.selectLatestWithDataByCategory(FILE_CATEGORY_MASTER);
                    }
                    if (master == null || master.getFileData() == null || master.getFileData().length == 0) {
                        throw new IllegalArgumentException("请先上传主数据，或选择「空模板（仅表头）」");
                    }
                    masters = ModelProdSalesPersonalDateTemplateSupport.readMasterRows(master.getFileData());
                }
            }
            byte[] bytes = ModelProdSalesFillMacroTemplateSupport.build(ym, masters, pcsBytes);
            String fileName = ModelProdSalesDownloadFileNames.forFillMacroTemplate(ym);
            return new ExcelFileWithAccess(bytes, fileName, resolveContentType(fileName));
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("生成填写副本模板失败：" + e.getMessage(), e);
        }
    }

    /**
     * 汇总全部主数据行：按上传时间从旧到新<strong>原样追加</strong>，不按唯一键去重/覆盖。
     * 唯一键 = 全部主数据列，仅作身份标识。
     */
    private List<Map<String, String>> loadAggregatedMasterRows() throws Exception {
        List<ExcelFile> files = excelFileMapper.selectListWithDataByCategory(FILE_CATEGORY_MASTER);
        List<Map<String, String>> out = new ArrayList<>();
        if (files != null) {
            for (ExcelFile file : files) {
                if (file == null || file.getFileData() == null || file.getFileData().length == 0) {
                    continue;
                }
                List<Map<String, String>> rows = ModelProdSalesPersonalDateTemplateSupport
                        .readMasterRows(file.getFileData());
                if (rows != null && !rows.isEmpty()) {
                    out.addAll(rows);
                }
            }
        }
        return out;
    }

    private void prunePersonalBundles(String periodKey, int keepLatest) {
        if (!StringUtils.hasText(periodKey) || keepLatest <= 0) {
            return;
        }
        List<ExcelFile> list = excelFileMapper.selectListWithoutFileDataByCategoryAndSheet(
                FILE_CATEGORY_PERSONAL_BUNDLE, periodKey);
        if (list == null || list.size() <= keepLatest) {
            return;
        }
        for (int i = keepLatest; i < list.size(); i++) {
            ExcelFile old = list.get(i);
            if (old != null && old.getId() != null) {
                excelFileMapper.markDeletedById(old.getId());
                log.info("机种产销月集成历史超出保留数已软删 fileId={} period={}", old.getId(), periodKey);
            }
        }
    }

    private static String[] headersForPublicSlot(String slot) {
        if (ModelProdSalesConstants.SHEET_PCS_DP_DETAIL.equalsIgnoreCase(slot)) {
            return ModelProdSalesHeaderCatalog.publicPcsHeaders();
        }
        if (ModelProdSalesConstants.SHEET_PUBLIC_5001.equalsIgnoreCase(slot)) {
            return ModelProdSalesConstants.PUBLIC_5001_HEADERS;
        }
        return null;
    }

    @Override
    public List<Map<String, Object>> listMasterFiles(String username) {
        requireUsername(username);
        return listCategoryFileMetas(FILE_CATEGORY_MASTER);
    }

    @Override
    public List<Map<String, Object>> listPersonalFiles(String username, String period) {
        String actor = requireUsername(username);
        if (StringUtils.hasText(period)) {
            return listPersonalFilesByPeriod(period, actor);
        }
        return filterOwnUploaderUnlessManager(
                listCategoryFileMetas(FILE_CATEGORY_PERSONAL), actor, isManager(actor));
    }

    @Override
    public List<Map<String, Object>> listPersonalFilesByPeriod(String period, String username) {
        String actor = requireUsername(username);
        boolean manager = isManager(actor);
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        List<Map<String, Object>> out = new ArrayList<>();
        List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategoryAndSheet(
                FILE_CATEGORY_PERSONAL, periodKey);
        if (files == null) {
            return out;
        }
        for (ExcelFile file : files) {
            Map<String, Object> meta = toStoredFileMetaOrNull(file);
            if (meta != null) {
                meta.put("period", periodKey);
                meta.put("period_label", ModelProdSalesPersonalCollectSupport.periodVersionLabel(ym));
                out.add(meta);
            }
        }
        return filterOwnUploaderUnlessManager(out, actor, manager);
    }

    @Override
    public List<Map<String, Object>> listPersonalBundles(String username) {
        String actor = requireUsername(username);
        boolean manager = isManager(actor);
        List<Map<String, Object>> out = new ArrayList<>();
        List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategory(FILE_CATEGORY_PERSONAL_BUNDLE);
        if (files == null) {
            return out;
        }
        for (ExcelFile file : files) {
            Map<String, Object> meta = toStoredFileMetaOrNull(file);
            if (meta != null) {
                String pk = file.getSheetName();
                if (StringUtils.hasText(pk)) {
                    try {
                        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(pk);
                        meta.put("period", ModelProdSalesPersonalCollectSupport.periodKey(ym));
                        meta.put("period_label", ModelProdSalesPersonalCollectSupport.periodVersionLabel(ym));
                    } catch (Exception ignored) {
                        meta.put("period", pk);
                    }
                }
                out.add(meta);
            }
        }
        return filterOwnUploaderUnlessManager(out, actor, manager);
    }

    @Override
    public Map<String, Object> pageRevision(String period, String username) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("public", revisionToken(excelFileMapper.selectRevisionByCategory(FILE_CATEGORY_PUBLIC)));
        out.put("master", revisionToken(excelFileMapper.selectRevisionByCategory(FILE_CATEGORY_MASTER)));
        String collectToken = "0|0|";
        if (StringUtils.hasText(period)) {
            try {
                java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
                String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
                collectToken = revisionToken(
                        excelFileMapper.selectRevisionByCategoryAndSheet(FILE_CATEGORY_PERSONAL, periodKey));
            } catch (Exception ignored) {
                collectToken = "0|0|";
            }
        }
        out.put("collect", collectToken);
        // 生成产销表区：公式/数据历史 + 月中间集成
        String formula = revisionToken(excelFileMapper.selectRevisionByCategory(FILE_CATEGORY_FORMULA));
        String data = revisionToken(excelFileMapper.selectRevisionByCategory(FILE_CATEGORY_DATA));
        String bundle = revisionToken(excelFileMapper.selectRevisionByCategory(FILE_CATEGORY_PERSONAL_BUNDLE));
        out.put("export", formula + "#" + data + "#" + bundle);
        String edited = revisionToken(excelFileMapper.selectRevisionByCategory(FILE_CATEGORY_EDITED));
        String confirmed = revisionToken(excelFileMapper.selectRevisionByCategory(FILE_CATEGORY_CONFIRMED));
        String rollup = revisionToken(excelFileMapper.selectRevisionByCategory(FILE_CATEGORY_ROLLUP));
        out.put("confirm", confirmed);
        out.put("rollup", edited + "#" + confirmed + "#" + rollup);
        out.put("period", period == null ? "" : period.trim());
        return out;
    }

    private static String revisionToken(Map<String, Object> row) {
        if (row == null || row.isEmpty()) {
            return "0|0|";
        }
        Object cnt = firstNonNull(row, "cnt", "CNT");
        Object maxId = firstNonNull(row, "max_id", "MAX_ID");
        Object maxTime = firstNonNull(row, "max_time", "MAX_TIME");
        return String.valueOf(cnt == null ? 0 : cnt)
                + "|"
                + String.valueOf(maxId == null ? 0 : maxId)
                + "|"
                + String.valueOf(maxTime == null ? "" : maxTime);
    }

    private static Object firstNonNull(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            if (row.containsKey(key) && row.get(key) != null) {
                return row.get(key);
            }
        }
        return null;
    }

    private List<Map<String, Object>> listCategoryFileMetas(String category) {
        List<Map<String, Object>> out = new ArrayList<>();
        List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategory(category);
        if (files == null) {
            return out;
        }
        for (ExcelFile file : files) {
            Map<String, Object> meta = toStoredFileMetaOrNull(file);
            if (meta != null) {
                out.add(meta);
            }
        }
        return out;
    }

    /** @deprecated 全员可见后请用 {@link #listCategoryFileMetas(String)} */
    private List<Map<String, Object>> listUploaderFileMetas(String category, String username) {
        return listCategoryFileMetas(category);
    }

    private static List<Map<String, Object>> filterByPeriod(List<Map<String, Object>> all, String period) {
        if (all == null || all.isEmpty()) {
            return all == null ? new ArrayList<>() : all;
        }
        if (!StringUtils.hasText(period)) {
            return all;
        }
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> meta : all) {
            if (meta == null) {
                continue;
            }
            Object sn = meta.get("sheet_name");
            if (sn != null && periodKey.equals(String.valueOf(sn).trim())) {
                out.add(meta);
            }
        }
        return out;
    }

    @Override
    public Map<String, Object> getLatestMasterWorkbookMeta(String username) {
        List<Map<String, Object>> list = listMasterFiles(username);
        return list.isEmpty() ? null : list.get(0);
    }

    @Override
    public Map<String, Object> getLatestPersonalWorkbookMeta(String username) {
        List<Map<String, Object>> list = listPersonalFiles(username, null);
        return list.isEmpty() ? null : list.get(0);
    }

    @Override
    public Map<String, Object> exportFinalReportAndSave(String mode, Integer bundleFileId, String username)
            throws Exception {
        String actor = requireUsername(username);
        if (bundleFileId == null) {
            throw new IllegalArgumentException("请选择月集成文件后再生成产销表");
        }
        ExcelFile bundle = excelFileMapper.selectWithDataById(bundleFileId);
        if (bundle == null || bundle.getFileData() == null || bundle.getFileData().length == 0) {
            throw new IllegalArgumentException("月集成文件不存在或内容为空");
        }
        if (!FILE_CATEGORY_PERSONAL_BUNDLE.equals(bundle.getFileCategory())) {
            throw new IllegalArgumentException("所选文件不是月集成，请从月集成列表中选择");
        }
        requireOwnerOrManager(bundle, actor, "只能基于本人月集成生成产销表");
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(bundle.getSheetName());
        String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        String periodLabel = ModelProdSalesPersonalCollectSupport.periodVersionLabel(ym);
        List<Integer> yearList = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(ym);
        boolean formulaMode = !ModelProdSalesConstants.isDataMode(mode);
        // 页面上的公式版、数据版都走落点周写入。A/B/C 只留给仍显式传入的旧入口。
        // 数据版与公式版同一套公式，生成后再把厂别周格固化成数值。
        ModelProdSalesBlockFormulaWriter.DpTestVariant dpVariant;
        String modeKey;
        String runningName;
        if (ModelProdSalesConstants.isFormulaDpTestCMode(mode)) {
            dpVariant = ModelProdSalesBlockFormulaWriter.DpTestVariant.C;
            modeKey = ModelProdSalesConstants.MODE_FORMULA_DP_TEST_C;
            runningName = periodKey + " DP测试C生成中…";
        } else if (ModelProdSalesConstants.isFormulaDpTestBMode(mode)) {
            dpVariant = ModelProdSalesBlockFormulaWriter.DpTestVariant.B;
            modeKey = ModelProdSalesConstants.MODE_FORMULA_DP_TEST_B;
            runningName = periodKey + " DP测试B生成中…";
        } else if (ModelProdSalesConstants.isFormulaDpTestMode(mode)) {
            dpVariant = ModelProdSalesBlockFormulaWriter.DpTestVariant.A;
            modeKey = ModelProdSalesConstants.MODE_FORMULA_DP_TEST;
            runningName = periodKey + " DP测试A生成中…";
        } else {
            dpVariant = ModelProdSalesBlockFormulaWriter.DpTestVariant.W;
            modeKey = formulaMode ? "formula" : "data";
            runningName = periodKey + (formulaMode ? " 公式版生成中…" : " 数据版生成中…");
        }
        boolean namedDpTest = dpVariant == ModelProdSalesBlockFormulaWriter.DpTestVariant.A
                || dpVariant == ModelProdSalesBlockFormulaWriter.DpTestVariant.B
                || dpVariant == ModelProdSalesBlockFormulaWriter.DpTestVariant.C;
        String jobId = ModelProdSalesFinalGenerateGuard.begin(
                ModelProdSalesFinalGenerateGuard.KIND_EXPORT_FINAL, actor, modeKey, periodKey, runningName);
        ModelProdSalesFinalGenerateGuard.planExportFinalSteps(!formulaMode);
        try {
            XSSFWorkbook adaptedWb = null;
            ModelProdSalesIntegrateResult result;
            try {
                long stage = System.currentTimeMillis();
                ModelProdSalesFinalGenerateGuard.noteCurrent("月集成适配");
                adaptedWb = ModelProdSalesBundleSourceAdapter.adaptToWorkbook(bundle.getFileData(), yearList);
                log.info("[机种产销][耗时] 月集成适配 {} ms，{} bytes",
                        System.currentTimeMillis() - stage, bundle.getFileData().length);
                ModelProdSalesLayout.setPeriodAnchor(ym);
                ModelProdSalesBlockFormulaWriter.setDpTestVariant(dpVariant);
                stage = System.currentTimeMillis();
                ModelProdSalesFinalGenerateGuard.noteCurrent("集成写表");
                result = integrateEngine.integrate(adaptedWb, formulaMode, yearList, false);
                log.info("[机种产销][耗时] 集成写表 {} ms，模式 {}",
                        System.currentTimeMillis() - stage, formulaMode ? "公式版" : "数据版");
                adaptedWb = null;
            } finally {
                ModelProdSalesBlockFormulaWriter.clearDpTestVariant();
                ModelProdSalesLayout.clearPeriodAnchor();
                if (adaptedWb != null) {
                    try {
                        adaptedWb.close();
                    } catch (Exception ignoreClose) {
                        // ignore
                    }
                }
            }
            if (!namedDpTest && result != null && result.getWorkbookBytes() != null) {
                String category = formulaMode ? FILE_CATEGORY_FORMULA : FILE_CATEGORY_DATA;
                ExcelFile previous = excelFileMapper.selectLatestWithDataByCategorySheetUploader(
                        category, periodKey, actor);
                if (previous != null && previous.getFileData() != null && previous.getFileData().length > 0) {
                    try {
                        long reconcileStart = System.currentTimeMillis();
                        ModelProdSalesFinalGenerateGuard.noteCurrent("按项目信息增量对齐");
                        byte[] merged = com.poi.modelprodsales.integrate.ModelProdSalesOutputReconcileSupport
                                .reconcile(previous.getFileData(), result.getWorkbookBytes());
                        log.info("[机种产销][耗时] 按项目信息增量对齐 {} ms（用本次整本，不改旧文件）",
                                System.currentTimeMillis() - reconcileStart);
                        if (merged != null && merged.length > 0) {
                            result.setWorkbookBytes(merged);
                        }
                    } catch (Exception reconcileError) {
                        log.warn("按项目信息增量生成失败，改用整本重算: {}", reconcileError.getMessage());
                    }
                }
            }
            String outBase = stripExcelExt(ModelProdSalesPersonalCollectSupport.periodBundleFileName(ym))
                    + "_生成产销表.xlsx";
            String outNameOverride = null;
            String modeLabelOverride = null;
            if (dpVariant == ModelProdSalesBlockFormulaWriter.DpTestVariant.C) {
                outNameOverride = ModelProdSalesDownloadFileNames.forFormulaDpTestC(ym);
                modeLabelOverride = "公式版·DP测试C";
            } else if (dpVariant == ModelProdSalesBlockFormulaWriter.DpTestVariant.B) {
                outNameOverride = ModelProdSalesDownloadFileNames.forFormulaDpTestB(ym);
                modeLabelOverride = "公式版·DP测试B";
            } else if (dpVariant == ModelProdSalesBlockFormulaWriter.DpTestVariant.A) {
                outNameOverride = ModelProdSalesDownloadFileNames.forFormulaDpTest(ym);
                modeLabelOverride = "公式版·DP测试A";
            }
            long saveStart = System.currentTimeMillis();
            ModelProdSalesFinalGenerateGuard.noteCurrent("保存结果");
            stampIntegrateResult(result, actor, periodKey);
            if (result != null && result.getWorkbookBytes() != null) {
                String baseName = outNameOverride != null
                        ? outNameOverride
                        : ModelProdSalesDownloadFileNames.forFormulaOrData(ym, formulaMode);
                ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(
                        result.getWorkbookBytes(), baseName);
                result.setWorkbookBytes(xlsm.bytes);
                outNameOverride = xlsm.fileName;
            }
            Map<String, Object> meta = persistIntegrateResult(result, outBase, formulaMode, yearList,
                    false, actor, periodKey, outNameOverride, modeLabelOverride);
            log.info("[机种产销][耗时] 保存结果 {} ms", System.currentTimeMillis() - saveStart);
            meta.put("bundle_file_id", bundle.getId());
            meta.put("bundle_file_name", bundle.getFileName());
            meta.put("period", periodKey);
            meta.put("period_label", periodLabel);
            meta.put("personal_file_count", 1);
            meta.put("dp_variant", namedDpTest ? String.valueOf(dpVariant) : "prod");
            return meta;
        } finally {
            ModelProdSalesFinalGenerateGuard.end(jobId);
        }
    }

    @Override
    public List<Map<String, Object>> listRollupSources(String period, String username) {
        return listRollupSources(period, username, false);
    }

    @Override
    public List<Map<String, Object>> listRollupSources(String period, String username, boolean skipConfirm) {
        String actor = requireUsername(username);
        boolean manager = isManager(actor);
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        List<Map<String, Object>> out = new ArrayList<>();
        if (skipConfirm) {
            // 临时「非权限汇总」：第三步产销表存储（直接生成 + 手改），不要求定版
            appendRollupSourceCategory(out, FILE_CATEGORY_FORMULA, periodKey, "history_formula", "直接生成·公式版");
            appendRollupSourceCategory(out, FILE_CATEGORY_DATA, periodKey, "history_data", "直接生成·数据版");
            appendRollupSourceCategory(out, FILE_CATEGORY_EDITED, periodKey, "edited_upload", "手改上传");
        } else {
            // 生成下月·手改：进行中任务顶置在手改区
            for (Map<String, Object> row : ModelProdSalesFinalGenerateGuard.listRunningJobRows(
                    ModelProdSalesFinalGenerateGuard.KIND_ROLL_NEXT)) {
                String mode = row.get("mode") == null ? "" : String.valueOf(row.get("mode"));
                String jobPeriod = row.get("period") == null ? "" : String.valueOf(row.get("period"));
                if ("edited".equalsIgnoreCase(mode) && periodKey.equals(jobPeriod)) {
                    out.add(row);
                }
            }
            // 已确认：汇总勾选；手改也进列表（弹窗仍只滤 confirmed）
            appendRollupSourceCategory(out, FILE_CATEGORY_CONFIRMED, periodKey, "confirmed", "已定版");
            appendRollupSourceCategory(out, FILE_CATEGORY_EDITED, periodKey, "edited_upload", "手改上传");
        }
        out.sort((a, b) -> {
            boolean ra = "running".equals(String.valueOf(a.get("run_status")));
            boolean rb = "running".equals(String.valueOf(b.get("run_status")));
            if (ra != rb) {
                return ra ? -1 : 1;
            }
            String ta = a.get("upload_time") == null ? "" : String.valueOf(a.get("upload_time"));
            String tb = b.get("upload_time") == null ? "" : String.valueOf(b.get("upload_time"));
            return tb.compareTo(ta);
        });
        return filterOwnUploaderUnlessManager(out, actor, manager);
    }

    @Override
    public List<Map<String, Object>> listConfirmCandidates(String period, String username) {
        String actor = requireUsername(username);
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        List<Map<String, Object>> out = new ArrayList<>();
        appendConfirmCandidateCategory(out, FILE_CATEGORY_FORMULA, periodKey, actor, "history_formula", "直接生成·公式版");
        appendConfirmCandidateCategory(out, FILE_CATEGORY_DATA, periodKey, actor, "history_data", "直接生成·数据版");
        appendConfirmCandidateCategory(out, FILE_CATEGORY_EDITED, periodKey, actor, "edited_upload", "手改上传");
        out.sort((a, b) -> {
            String ta = a.get("upload_time") == null ? "" : String.valueOf(a.get("upload_time"));
            String tb = b.get("upload_time") == null ? "" : String.valueOf(b.get("upload_time"));
            return tb.compareTo(ta);
        });
        return out;
    }

    private void appendConfirmCandidateCategory(List<Map<String, Object>> out, String category, String periodKey,
            String username, String sourceType, String sourceLabel) {
        List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategoryAndSheet(category, periodKey);
        if (files == null) {
            return;
        }
        Map<Integer, String> splitSourceNames = new HashMap<Integer, String>();
        for (ExcelFile file : files) {
            if (file == null) {
                continue;
            }
            String up = readableUploader(file);
            if (!ModelProdSalesMacroUserCodec.same(username, up)) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("file_id", file.getId());
            row.put("file_name", file.getFileName());
            row.put("file_category", file.getFileCategory());
            row.put("period", periodKey);
            row.put("source_type", sourceType);
            row.put("upload_time", file.getUploadTime());
            row.put("uploader_username", up);
            if (FILE_CATEGORY_EDITED.equals(category)) {
                applySplitSourceFields(row, file, sourceLabel, splitSourceNames);
            } else {
                row.put("source_label", sourceLabel);
                row.put("mode_label", sourceLabel);
                row.put("split_mark", Boolean.FALSE);
            }
            out.add(row);
        }
    }

    @Override
    public Map<String, Object> getMyConfirmed(String period, String username) {
        String actor = requireUsername(username);
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategorySheetUploader(
                FILE_CATEGORY_CONFIRMED, periodKey, actor);
        ExcelFile file = files == null || files.isEmpty() ? null : files.get(0);
        if (file == null) {
            file = confirmedMatching(periodKey, actor);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("period", periodKey);
        out.put("confirmed", false);
        if (file != null) {
            out.put("confirmed", true);
            out.put("file_id", file.getId());
            out.put("file_name", file.getFileName());
            out.put("upload_time", file.getUploadTime());
            out.put("uploader_username", readableUploader(file));
            out.put("file_category", FILE_CATEGORY_CONFIRMED);
            out.put("source_type", "confirmed");
            out.put("source_label", "已定版");
            // 确认副本用 elapsed_ms 存源文件 id，供前端禁用「同一源文件再次确认」
            if (file.getElapsedMs() != null && file.getElapsedMs() > 0) {
                out.put("source_file_id", file.getElapsedMs());
            }
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> confirmProdSales(Integer sourceFileId, String username) throws Exception {
        String actor = requireUsername(username);
        if (sourceFileId == null) {
            throw new IllegalArgumentException("请选择要定版的产销表");
        }
        ExcelFile source = excelFileMapper.selectWithDataById(sourceFileId);
        if (source == null || source.getFileData() == null || source.getFileData().length == 0) {
            throw new IllegalArgumentException("源文件不存在或已删除");
        }
        String cat = source.getFileCategory();
        if (!FILE_CATEGORY_FORMULA.equals(cat)
                && !FILE_CATEGORY_DATA.equals(cat)
                && !FILE_CATEGORY_EDITED.equals(cat)) {
            throw new IllegalArgumentException("只能定版「直接生成」或「手改」产销表");
        }
        String up = readableUploader(source);
        if (!ModelProdSalesMacroUserCodec.same(actor, up)) {
            throw new IllegalArgumentException("只能定版本人生成或上传的产销表");
        }
        String periodKey = source.getSheetName() == null ? "" : source.getSheetName().trim();
        if (periodKey.isEmpty()) {
            throw new IllegalArgumentException("源文件缺少月版本，无法定版");
        }
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(periodKey);
        periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);

        // 人+月唯一：已有确认则报错（其它源文件点确认会走到这里）；禁止静默替换
        List<ExcelFile> existing = excelFileMapper.selectListWithoutFileDataByCategorySheetUploader(
                FILE_CATEGORY_CONFIRMED, periodKey, actor);
        if (existing == null || existing.isEmpty()) {
            ExcelFile matched = confirmedMatching(periodKey, actor);
            if (matched != null) {
                existing = java.util.Collections.singletonList(matched);
            }
        }
        if (existing != null && !existing.isEmpty()) {
            ExcelFile cur = existing.get(0);
            Integer curSrc = cur == null ? null : cur.getElapsedMs();
            if (curSrc != null && curSrc.equals(sourceFileId)) {
                throw new IllegalArgumentException("该文件本月已定版，不能再次定版");
            }
            throw new IllegalArgumentException(
                    "本人「"
                            + ModelProdSalesPersonalCollectSupport.periodVersionLabel(ym)
                            + "」已定版过其它产销表（人+月唯一），请先到第四步取消定版后再定版");
        }

        // 功能隔离：定版不做上传手改那套表头/目标月反推校验；月版本以源文件已落库的 sheet_name 为准

        boolean formulaMode = !FILE_CATEGORY_DATA.equals(source.getFileCategory());
        String outName = ModelProdSalesDownloadFileNames.forFormulaOrData(ym, formulaMode);
        String sourceName = source.getFileName() == null ? "" : source.getFileName().toLowerCase(java.util.Locale.ROOT);
        if (sourceName.endsWith(".xlsm")) {
            outName = ModelProdSalesRefreshMacroInject.xlsmName(outName);
        }
        ExcelFile saved = new ExcelFile();
        saved.setFileName(outName);
        saved.setContentType(resolveContentType(outName));
        saved.setFileData(source.getFileData());
        saved.setUploadTime(java.time.LocalDateTime.now());
        saved.setFileCategory(FILE_CATEGORY_CONFIRMED);
        saved.setUploaderUsername(actor);
        saved.setSheetName(periodKey);
        // 借用 elapsed_ms 记录源文件 id（确认表无耗时语义）
        saved.setElapsedMs(sourceFileId);
        insertExcelFileWithBlob(saved);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("file_id", saved.getId());
        meta.put("file_name", outName);
        meta.put("file_category", FILE_CATEGORY_CONFIRMED);
        meta.put("period", periodKey);
        meta.put("period_label", ModelProdSalesPersonalCollectSupport.periodVersionLabel(ym));
        meta.put("source_file_id", sourceFileId);
        meta.put("source_file_name", source.getFileName());
        meta.put("uploader_username", actor);
        meta.put("confirmed", true);
        meta.put("message", "已定版本月产销表（人+月唯一）");
        return meta;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> unconfirmProdSales(String period, String username) {
        String actor = requireUsername(username);
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        int deleted = excelFileMapper.deleteByCategorySheetUploader(
                FILE_CATEGORY_CONFIRMED, periodKey, actor);
        if (deleted == 0) {
            deleted = deleteConfirmedMatchingUser(periodKey, actor);
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("period", periodKey);
        meta.put("deleted", deleted);
        meta.put("confirmed", false);
        meta.put("message", deleted > 0 ? "已取消定版" : "本月尚无定版记录");
        return meta;
    }

    /** 把头里错读的中文名还原，并写回这一行，避免下次仍按乱码比对。 */
    private String readableUploader(ExcelFile file) {
        String stored = file == null || file.getUploaderUsername() == null ? "" : file.getUploaderUsername();
        String readable = ModelProdSalesMacroUserCodec.readable(stored);
        if (file != null && file.getId() != null && !readable.isEmpty() && !readable.equals(stored.trim())) {
            excelFileMapper.updateUploaderUsername(file.getId(), readable);
            file.setUploaderUsername(readable);
        }
        return readable;
    }

    private ExcelFile confirmedMatching(String periodKey, String actor) {
        List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategoryAndSheet(
                FILE_CATEGORY_CONFIRMED, periodKey);
        if (files == null) {
            return null;
        }
        for (ExcelFile file : files) {
            if (file != null && ModelProdSalesMacroUserCodec.same(actor, file.getUploaderUsername())) {
                readableUploader(file);
                return file;
            }
        }
        return null;
    }

    private int deleteConfirmedMatchingUser(String periodKey, String actor) {
        List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategoryAndSheet(
                FILE_CATEGORY_CONFIRMED, periodKey);
        if (files == null) {
            return 0;
        }
        boolean any = false;
        for (ExcelFile file : files) {
            if (file == null || file.getId() == null) {
                continue;
            }
            if (!ModelProdSalesMacroUserCodec.same(actor, file.getUploaderUsername())) {
                continue;
            }
            if (!actor.equals(file.getUploaderUsername())) {
                excelFileMapper.updateUploaderUsername(file.getId(), actor);
            }
            any = true;
        }
        if (!any) {
            return 0;
        }
        return excelFileMapper.deleteByCategorySheetUploader(FILE_CATEGORY_CONFIRMED, periodKey, actor);
    }

    private void appendRollupSourceCategory(List<Map<String, Object>> out, String category, String periodKey,
            String sourceType, String sourceLabel) {
        List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategoryAndSheet(category, periodKey);
        if (files == null) {
            return;
        }
        Map<Integer, String> splitSourceNames = new HashMap<Integer, String>();
        for (ExcelFile file : files) {
            if (file == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("file_id", file.getId());
            row.put("file_name", file.getFileName());
            row.put("file_category", file.getFileCategory());
            row.put("period", periodKey);
            row.put("source_type", sourceType);
            row.put("upload_time", file.getUploadTime());
            row.put("uploader_username", readableUploader(file));
            applySplitSourceFields(row, file, sourceLabel, splitSourceNames);
            out.add(row);
        }
    }

    /**
     * 拆分表用 elapsed_ms 记来源终表 id。列表要带上源文件名，方便对照是哪一份汇总拆出来的。
     */
    private void applySplitSourceFields(Map<String, Object> row, ExcelFile file, String fallbackLabel,
            Map<Integer, String> sourceNames) {
        boolean split = isSplitFileName(file == null ? null : file.getFileName());
        row.put("split_mark", Boolean.valueOf(split));
        if (!split) {
            row.put("source_label", fallbackLabel);
            row.put("mode_label", fallbackLabel);
            return;
        }
        Integer sourceId = file.getElapsedMs();
        String sourceName = null;
        if (sourceId != null && sourceId.intValue() > 0) {
            row.put("source_file_id", sourceId);
            if (sourceNames != null && sourceNames.containsKey(sourceId)) {
                sourceName = sourceNames.get(sourceId);
            } else {
                ExcelFile source = excelFileMapper.selectById(sourceId);
                sourceName = source == null ? null : source.getFileName();
                if (sourceNames != null) {
                    sourceNames.put(sourceId, sourceName == null ? "" : sourceName);
                }
            }
            if (StringUtils.hasText(sourceName)) {
                row.put("source_file_name", sourceName);
                String label = "拆分自「" + sourceName + "」";
                row.put("source_label", label);
                row.put("mode_label", label);
                return;
            }
            String label = "拆分自#" + sourceId;
            row.put("source_label", label);
            row.put("mode_label", label);
            return;
        }
        row.put("source_label", "拆分");
        row.put("mode_label", "拆分");
    }

    private static boolean isSplitFileName(String name) {
        return name != null && name.startsWith("拆分_");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadRollupEditedWorkbook(MultipartFile file, String username, String period,
            boolean acceptBnDpWarning)
            throws Exception {
        return uploadRollupEditedWorkbook(file, username, period, acceptBnDpWarning, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadRollupEditedWorkbook(MultipartFile file, String username, String period,
            boolean acceptBnDpWarning, String preferredName)
            throws Exception {
        validateUpload(file);
        String name = preferredUploadName(preferredName);
        if (!StringUtils.hasText(name)) {
            name = file.getOriginalFilename();
        }
        return storeEditedWorkbookBytes(name, file.getBytes(), username, period, acceptBnDpWarning);
    }

    /** 宏上传单独带的显示名：去掉路径，过长则截断。空则仍用上传件原名。 */
    private static String preferredUploadName(String preferredName) {
        if (!StringUtils.hasText(preferredName)) {
            return null;
        }
        String t = preferredName.trim().replace('\\', '/');
        int slash = t.lastIndexOf('/');
        if (slash >= 0 && slash < t.length() - 1) {
            t = t.substring(slash + 1);
        }
        if (!StringUtils.hasText(t) || ".".equals(t) || "..".equals(t)) {
            return null;
        }
        if (t.length() > 180) {
            t = t.substring(t.length() - 180);
        }
        return t;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveHandEditFromPreview(Integer fileId, String period, String username,
            boolean acceptBnDpWarning, List<Map<String, Object>> changes) throws Exception {
        if (fileId == null) {
            throw new IllegalArgumentException("缺少文件");
        }
        ExcelFileWithAccess src = getDownloadableFile(fileId, username);
        byte[] patched = applyPreviewCellEdits(src.getFileData(), changes);
        String name = src.getFileName();
        if (name == null || !name.toLowerCase(Locale.ROOT).matches(".*\\.(xlsx|xlsm|xls)$")) {
            name = "手改产销表.xlsx";
        }
        name = ModelProdSalesRefreshMacroInject.xlsmName(name);
        Map<String, Object> meta = storeEditedWorkbookBytes(name, patched, username, period, acceptBnDpWarning);
        meta.put("message", "已保存到手改产销表");
        meta.put("source_label", "表格保存");
        return meta;
    }

    /** 只改 Luckysheet 里发生变化的格子，其余公式和样式保持原文件。 */
    private byte[] applyPreviewCellEdits(byte[] source, List<Map<String, Object>> changes) throws Exception {
        if (changes == null || changes.isEmpty()) {
            throw new IllegalArgumentException("没有可保存的修改");
        }
        if (changes.size() > 8000) {
            throw new IllegalArgumentException("一次改动过多（" + changes.size()
                    + " 格），请分次保存，或下载后用 Excel 修改再上传手改");
        }
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(source, "手改预览保存");
                ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            for (Map<String, Object> change : changes) {
                applyOnePreviewCell(wb, change);
            }
            ModelProdSalesWorkbookFinish.write(wb, bos);
            return ModelProdSalesRefreshMacroInject.inject(bos.toByteArray());
        }
    }

    private static void applyOnePreviewCell(Workbook wb, Map<String, Object> change) {
        if (change == null) {
            return;
        }
        String sheetName = change.get("sheet") == null ? "" : String.valueOf(change.get("sheet")).trim();
        Sheet sheet = wb.getSheet(sheetName);
        if (sheet == null) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                if (sheetName.equalsIgnoreCase(wb.getSheetName(i))) {
                    sheet = wb.getSheetAt(i);
                    break;
                }
            }
        }
        if (sheet == null) {
            throw new IllegalArgumentException("找不到工作表「" + sheetName + "」");
        }
        int rowIndex = previewIndex(change.get("r"), "行");
        int colIndex = previewIndex(change.get("c"), "列");
        Row row = sheet.getRow(rowIndex);
        if (row == null) {
            row = sheet.createRow(rowIndex);
        }
        Cell cell = row.getCell(colIndex);
        if (cell == null) {
            cell = row.createCell(colIndex);
        }
        String where = sheet.getSheetName() + "!" + new CellReference(rowIndex, colIndex).formatAsString();
        String type = change.get("t") == null ? "" : String.valueOf(change.get("t"));
        try {
            if ("f".equals(type)) {
                String formula = change.get("f") == null ? "" : String.valueOf(change.get("f")).trim();
                if (formula.startsWith("=")) {
                    formula = formula.substring(1);
                }
                if (formula.isEmpty()) {
                    cell.setBlank();
                } else {
                    cell.setCellFormula(formula);
                }
                return;
            }
            if ("empty".equals(type)) {
                cell.setBlank();
                return;
            }
            if ("n".equals(type)) {
                cell.setCellValue(previewDouble(change.get("v")));
                return;
            }
            if ("b".equals(type)) {
                cell.setCellValue(Boolean.parseBoolean(String.valueOf(change.get("v"))));
                return;
            }
            cell.setCellValue(change.get("v") == null ? "" : String.valueOf(change.get("v")));
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException(where + " 写不进去：" + ex.getMessage(), ex);
        }
    }

    private static int previewIndex(Object value, String label) {
        int index;
        if (value instanceof Number) {
            index = ((Number) value).intValue();
        } else {
            try {
                index = Integer.parseInt(String.valueOf(value).trim());
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException(label + "号无效");
            }
        }
        if (index < 0 || index > 20000) {
            throw new IllegalArgumentException(label + "号超出范围");
        }
        return index;
    }

    private static double previewDouble(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("数值无效：" + value);
        }
    }

    private Map<String, Object> storeEditedWorkbookBytes(String fileName, byte[] bytes, String username,
            String period, boolean acceptBnDpWarning) throws Exception {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("文件不能为空");
        }
        if (bytes.length > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("文件大小不能超过50MB");
        }
        // acceptBnDpWarning 保留入参兼容旧前端；手改上传不再做厂别/BN-DP/月格公式校验
        long tAll = System.currentTimeMillis();
        String actor = requireUsername(username);
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        int sheetCount = 0;
        long openMs;
        long headerMs;
        try (org.apache.poi.ss.usermodel.Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(bytes, "手改产销表校验")) {
            openMs = System.currentTimeMillis() - tAll;
            sheetCount = wb.getNumberOfSheets();
            long t1 = System.currentTimeMillis();
            com.poi.modelprodsales.rollup.ModelProdSalesRollupHeaderValidator.ValidateResult vr = com.poi.modelprodsales.rollup.ModelProdSalesRollupHeaderValidator
                    .validateDetailed(
                            wb, fileName, ym);
            headerMs = System.currentTimeMillis() - t1;
            // 全周表没有「窗口起点」可反推：以用户选的目标月为准。
            // 表头对所选月通过就入库；对不上只报表头不对，不再弹「上传到X月去」。
            if (!vr.issues.isEmpty()) {
                throw new com.poi.modelprodsales.rollup.ModelProdSalesRollupHeaderException(
                        vr.issues, ym, null);
            }
        } catch (com.poi.modelprodsales.rollup.ModelProdSalesRollupHeaderException hex) {
            throw new IllegalArgumentException(formatRollupHeaderMessage(hex), hex);
        }
        long tDb = System.currentTimeMillis();
        ExcelFile saved = saveUploadedBytes(fileName, bytes,
                FILE_CATEGORY_EDITED, actor, periodKey);
        long dbMs = System.currentTimeMillis() - tDb;
        log.info("手改上传耗时拆分 period={} file={} bytes={} sheets={} open={}ms header={}ms dbInsert={}ms total={}ms",
                periodKey, fileName, bytes.length, sheetCount,
                openMs, headerMs, dbMs, System.currentTimeMillis() - tAll);
        Map<String, Object> meta = toStoredFileMeta(saved, "手改产销表已上传");
        meta.put("period", periodKey);
        meta.put("source_type", "edited_upload");
        meta.put("source_label", "手改上传");
        meta.put("need_bn_dp_confirm", false);
        meta.put("warnings", java.util.Collections.emptyList());
        meta.put("formula_warnings", java.util.Collections.emptyList());
        meta.put("bn_dp_accepted", false);
        return meta;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> rollupProdSalesAndSave(String period, List<Integer> selectedFileIds, String username,
            String mode)
            throws Exception {
        return rollupProdSalesAndSave(period, selectedFileIds, username, mode, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> rollupProdSalesAndSave(String period, List<Integer> selectedFileIds, String username,
            String mode, boolean skipConfirm)
            throws Exception {
        String actor = requireManager(username);
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        String periodLabel = ModelProdSalesPersonalCollectSupport.periodVersionLabel(ym);
        // 页面已去掉「带公式 / 纯数据」选项：汇总固定保留公式叠表
        boolean keepFormulas = true;
        String modeLabel = skipConfirm ? "非权限汇总" : "产销汇总";
        String modeKey = "formula";
        if (mode != null && "data".equalsIgnoreCase(mode.trim())) {
            log.info("汇总请求仍带 mode=data，已忽略，按保留公式执行 period={}", period);
        }
        if (selectedFileIds == null || selectedFileIds.isEmpty()) {
            throw new IllegalArgumentException("请至少勾选一份产销表");
        }
        String runningName = periodKey + " " + modeLabel + "生成中…";
        String jobId = ModelProdSalesFinalGenerateGuard.begin(
                ModelProdSalesFinalGenerateGuard.KIND_ROLLUP, actor, modeKey, periodKey, runningName);
        try {
            List<com.poi.modelprodsales.rollup.ModelProdSalesRollupEngine.NamedBytes> sources = new ArrayList<>();
            List<String> sourceNames = new ArrayList<>();
            for (Integer fileId : selectedFileIds) {
                if (fileId == null) {
                    continue;
                }
                ExcelFile file = excelFileMapper.selectWithDataById(fileId);
                if (file == null || file.getFileData() == null || file.getFileData().length == 0) {
                    throw new IllegalArgumentException("产销表不存在或内容为空：fileId=" + fileId);
                }
                String cat = file.getFileCategory();
                if (skipConfirm) {
                    if (!FILE_CATEGORY_FORMULA.equals(cat)
                            && !FILE_CATEGORY_DATA.equals(cat)
                            && !FILE_CATEGORY_EDITED.equals(cat)) {
                        throw new IllegalArgumentException(
                                "文件「" + file.getFileName() + "」不在第三步产销表存储（公式/数据/手改），无法非权限汇总");
                    }
                } else if (!FILE_CATEGORY_CONFIRMED.equals(cat)) {
                    throw new IllegalArgumentException(
                            "文件「" + file.getFileName() + "」不是已定版产销表，请先在第四步定版后再汇总");
                }
                if (StringUtils.hasText(file.getSheetName()) && !periodKey.equals(file.getSheetName().trim())) {
                    throw new IllegalArgumentException("文件「" + file.getFileName() + "」不属于月版本 " + periodLabel);
                }
                String label = (file.getFileName() == null ? ("#" + fileId) : file.getFileName());
                // refreshTop=false：不对账、不写底部返修（最终汇总不要这两行）
                byte[] aligned = com.poi.modelprodsales.integrate.ModelProdSalesLegacyConfigAlignSupport
                        .alignBytes(file.getFileData(), false, false, ym);
                sources.add(new com.poi.modelprodsales.rollup.ModelProdSalesRollupEngine.NamedBytes(
                        label, aligned));
                sourceNames.add(label);
            }
            if (sources.isEmpty()) {
                throw new IllegalArgumentException("请至少勾选一份有效的产销表");
            }

            List<ExcelFile> publicSheets = excelFileMapper.selectListWithDataByCategory(FILE_CATEGORY_PUBLIC);
            List<byte[]> publicBytes = new ArrayList<>();
            if (publicSheets != null) {
                for (ExcelFile pub : publicSheets) {
                    if (pub != null && pub.getFileData() != null && pub.getFileData().length > 0) {
                        publicBytes.add(pub.getFileData());
                    }
                }
            }
            byte[] publicMerged = null;
            if (!publicBytes.isEmpty()) {
                publicMerged = ModelProdSalesPublicSheetSupport.mergePublicSheets(publicBytes);
            }

            com.poi.modelprodsales.rollup.ModelProdSalesRollupResult result;
            try {
                ModelProdSalesLayout.setPeriodAnchor(ym);
                result = com.poi.modelprodsales.rollup.ModelProdSalesRollupEngine.rollup(
                        sources, ym, publicMerged, keepFormulas);
            } finally {
                ModelProdSalesLayout.clearPeriodAnchor();
            }

            byte[] rollupBytes = ModelProdSalesRefreshMacroInject.inject(result.getBytes());
            String outName = ModelProdSalesRefreshMacroInject.xlsmName(
                    ModelProdSalesDownloadFileNames.forRollup(ym));
            ExcelFile excelFile = new ExcelFile();
            excelFile.setFileName(outName);
            excelFile.setContentType(resolveContentType(outName));
            excelFile.setFileData(rollupBytes);
            excelFile.setUploadTime(LocalDateTime.now());
            excelFile.setFileCategory(FILE_CATEGORY_ROLLUP);
            excelFile.setUploaderUsername(normalizeUsername(actor));
            excelFile.setSheetName(periodKey);
            insertExcelFileWithBlob(excelFile);

            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("file_id", excelFile.getId());
            meta.put("file_name", outName);
            meta.put("file_category", FILE_CATEGORY_ROLLUP);
            meta.put("uploader_username", excelFile.getUploaderUsername());
            meta.put("mode", keepFormulas ? "formula" : "data");
            meta.put("mode_label", modeLabel);
            meta.put("skip_confirm", Boolean.valueOf(skipConfirm));
            meta.put("period", periodKey);
            meta.put("period_label", periodLabel);
            meta.put("source_file_count", sources.size());
            meta.put("source_files", sourceNames);
            meta.put("output_sheets", result.getSheetNames());
            meta.put("set_counts", result.getSetCounts());
            meta.put("warnings", result.getWarnings());
            meta.put("formula_warnings", java.util.Collections.emptyList());
            return meta;
        } catch (com.poi.modelprodsales.rollup.ModelProdSalesRollupHeaderException hex) {
            throw new IllegalArgumentException(formatRollupHeaderMessage(hex), hex);
        } finally {
            ModelProdSalesFinalGenerateGuard.end(jobId);
        }
    }

    private static String formatRollupHeaderMessage(
            com.poi.modelprodsales.rollup.ModelProdSalesRollupHeaderException hex) {
        String msg = hex.getMessage();
        return msg == null || msg.isBlank() ? "该文件的表头不对。" : msg;
    }

    @Override
    public Map<String, Object> getPageManagerMe(String username) {
        String actor = requireUsername(username);
        boolean global = isGlobalManager(actor);
        boolean pageManager = isManager(actor);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("isPageManager", pageManager);
        out.put("roleLabel", pageManager ? "管理用户" : "普通用户");
        out.put("isGlobalManager", global);
        out.put("hasOrdinaryPage", global
                || (portalAccessService != null
                        && portalAccessService.userHasPageKey(actor, PortalPageCatalog.PAGE_MODEL_PROD_SALES)));
        out.put("hasManagerPage", global
                || (portalAccessService != null
                        && portalAccessService.userHasPageKey(actor, PortalPageCatalog.PAGE_MODEL_PROD_SALES_MANAGER)));
        return out;
    }

    @Override
    public List<Map<String, Object>> listRollupHistory(String period) {
        String periodKey = null;
        if (StringUtils.hasText(period)) {
            java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
            periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        }
        List<Map<String, Object>> running = ModelProdSalesFinalGenerateGuard.listRunningJobRows(
                ModelProdSalesFinalGenerateGuard.KIND_ROLLUP);
        if (periodKey != null) {
            final String pk = periodKey;
            running = running.stream()
                    .filter(row -> pk.equals(String.valueOf(row.get("period") == null ? "" : row.get("period"))))
                    .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        }
        List<Map<String, Object>> done = new ArrayList<>();
        if (periodKey != null) {
            List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategoryAndSheet(
                    FILE_CATEGORY_ROLLUP, periodKey);
            appendRollupHistoryRows(done, files, periodKey);
        } else {
            List<ExcelFile> files = excelFileMapper.selectListWithoutFileDataByCategory(FILE_CATEGORY_ROLLUP);
            appendRollupHistoryRows(done, files, null);
        }
        done.sort((a, b) -> {
            String ta = a.get("upload_time") == null ? "" : String.valueOf(a.get("upload_time"));
            String tb = b.get("upload_time") == null ? "" : String.valueOf(b.get("upload_time"));
            return tb.compareTo(ta);
        });
        List<Map<String, Object>> out = new ArrayList<>(running.size() + done.size());
        out.addAll(running);
        out.addAll(done);
        if (out.size() > 80) {
            return out.subList(0, 80);
        }
        return out;
    }

    private void appendRollupHistoryRows(List<Map<String, Object>> out, List<ExcelFile> files, String periodKey) {
        if (files == null) {
            return;
        }
        for (ExcelFile file : files) {
            if (file == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("file_id", file.getId());
            row.put("file_name", file.getFileName());
            row.put("file_category", file.getFileCategory());
            row.put("mode_label", rollupModeLabelFromFileName(file.getFileName()));
            row.put("run_status", "done");
            row.put("period", file.getSheetName() != null ? file.getSheetName() : periodKey);
            row.put("upload_time", file.getUploadTime());
            row.put("uploader_username", file.getUploaderUsername());
            out.add(row);
        }
    }

    private static String rollupModeLabelFromFileName(String fileName) {
        if (fileName == null) {
            return "产销汇总";
        }
        if (fileName.contains("纯数据")) {
            return "汇总（纯数据）";
        }
        if (fileName.contains("带公式")) {
            return "汇总（带公式）";
        }
        return "产销汇总";
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deleteUploadedFile(Integer fileId, String username) {
        String actor = requireUsername(username);
        if (fileId == null) {
            throw new IllegalArgumentException("文件 ID 无效");
        }
        ExcelFile file = excelFileMapper.selectById(fileId);
        if (file == null) {
            throw new IllegalArgumentException("文件不存在或已删除");
        }
        String category = file.getFileCategory();
        if (FILE_CATEGORY_CONFIRMED.equals(category)) {
            throw new IllegalArgumentException("已定版产销表不可直接删除，请先到第四步「取消定版」");
        }
        if (FILE_CATEGORY_PUBLIC.equals(category)
                || FILE_CATEGORY_MASTER.equals(category)
                || FILE_CATEGORY_PERSONAL.equals(category)
                || FILE_CATEGORY_PERSONAL_BUNDLE.equals(category)
                || FILE_CATEGORY_FORMULA.equals(category)
                || FILE_CATEGORY_DATA.equals(category)
                || FILE_CATEGORY_EDITED.equals(category)
                || FILE_CATEGORY_ROLLUP.equals(category)) {
            // 公共/主数据：登录用户可删；其余个人相关与终表：本人或管理用户
            if (!FILE_CATEGORY_PUBLIC.equals(category) && !FILE_CATEGORY_MASTER.equals(category)) {
                requireOwnerOrManager(file, actor, "只能删除本人上传或生成的文件");
            }
        } else {
            throw new IllegalArgumentException("该文件类型不支持删除");
        }
        if (isSoftDeleted(file)) {
            throw new IllegalArgumentException("文件不存在或已删除");
        }
        // 直接生成 / 手改若已被确认为源文件，禁止删（须先取消确认）
        if (FILE_CATEGORY_FORMULA.equals(category)
                || FILE_CATEGORY_DATA.equals(category)
                || FILE_CATEGORY_EDITED.equals(category)) {
            int confirmedRefs = excelFileMapper.countByCategoryAndElapsedMs(FILE_CATEGORY_CONFIRMED, fileId);
            if (confirmedRefs > 0) {
                throw new IllegalArgumentException("该文件已定版，请先到第四步「取消定版」后再删除");
            }
        }
        int histDeleted = 0;
        if (FILE_CATEGORY_PERSONAL.equals(category)) {
            histDeleted = excelFileMapper.markDeletedByCategoryAndSheetSuffix(
                    FILE_CATEGORY_PERSONAL_HIST, personalHistSheetSuffix(fileId));
        }
        // 删公式版/数据版时，同月同人的中间集成一并软删，列表不再展示
        int bundleDeleted = 0;
        if ((FILE_CATEGORY_FORMULA.equals(category) || FILE_CATEGORY_DATA.equals(category))
                && StringUtils.hasText(file.getSheetName())
                && StringUtils.hasText(file.getUploaderUsername())) {
            bundleDeleted = excelFileMapper.markDeletedByCategorySheetUploader(
                    FILE_CATEGORY_PERSONAL_BUNDLE, file.getSheetName(), file.getUploaderUsername());
        }
        int n = excelFileMapper.markDeletedById(fileId);
        if (n <= 0) {
            throw new IllegalStateException("删除失败");
        }
        log.info("机种产销文件已软删 fileId={} category={} sheet={} histDeleted={} bundleDeleted={} by={}",
                fileId, category, file.getSheetName(), histDeleted, bundleDeleted, actor);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("deleted", true);
        meta.put("delete_status", "被删除");
        meta.put("file_id", fileId);
        meta.put("file_category", category);
        meta.put("sheet_name", file.getSheetName());
        if (histDeleted > 0) {
            meta.put("hist_deleted", histDeleted);
        }
        if (bundleDeleted > 0) {
            meta.put("bundle_deleted", bundleDeleted);
        }
        if (FILE_CATEGORY_PUBLIC.equals(category)) {
            meta.put("slots", listPublicSheets());
        }
        return meta;
    }

    private static boolean isSoftDeleted(ExcelFile file) {
        return file != null && "被删除".equals(file.getDeleteStatus());
    }

    @Override
    public ExcelFileWithAccess getDownloadableFile(Integer fileId, String username) {
        ExcelFile file = excelFileMapper.selectWithDataById(fileId);
        if (file == null || isSoftDeleted(file)) {
            throw new IllegalArgumentException("文件不存在或已删除");
        }
        String actor = requireUsername(username);
        String category = file.getFileCategory();
        if (!FILE_CATEGORY_PUBLIC.equals(category)
                && !FILE_CATEGORY_MASTER.equals(category)
                && !FILE_CATEGORY_PERSONAL.equals(category)
                && !FILE_CATEGORY_PERSONAL_HIST.equals(category)
                && !FILE_CATEGORY_PERSONAL_BUNDLE.equals(category)
                && !FILE_CATEGORY_FORMULA.equals(category)
                && !FILE_CATEGORY_DATA.equals(category)
                && !FILE_CATEGORY_EDITED.equals(category)
                && !FILE_CATEGORY_CONFIRMED.equals(category)
                && !FILE_CATEGORY_ROLLUP.equals(category)) {
            throw new IllegalArgumentException("文件类型不支持下载");
        }
        // 公共/主数据/产销汇总终表：登录用户均可下载；其余仅本人或管理用户
        if (!FILE_CATEGORY_PUBLIC.equals(category)
                && !FILE_CATEGORY_MASTER.equals(category)
                && !FILE_CATEGORY_ROLLUP.equals(category)) {
            requireOwnerOrManager(file, actor, "只能下载本人上传或生成的文件");
        }
        String downloadName = ModelProdSalesDownloadFileNames.forStoredFile(
                category, file.getUploaderUsername(), file.getSheetName(), file.getFileName());
        return new ExcelFileWithAccess(file.getFileData(), downloadName, file.getContentType());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadFinalRollup(MultipartFile file, String username, String period) throws Exception {
        String actor = requireManager(username);
        validateUpload(file);
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(period);
        String periodKey = ModelProdSalesPersonalCollectSupport.periodKey(ym);
        byte[] bytes = file.getBytes();
        try (org.apache.poi.ss.usermodel.Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(bytes, "上传终表")) {
            if (wb.getNumberOfSheets() <= 0) {
                throw new IllegalArgumentException("Excel 里没有工作表");
            }
        }
        String original = file.getOriginalFilename();
        String outName = StringUtils.hasText(original) ? original.trim() : ModelProdSalesDownloadFileNames.forRollup(ym);
        ExcelFile saved = saveUploadedBytes(outName, bytes, FILE_CATEGORY_ROLLUP, actor, periodKey);
        Map<String, Object> meta = toStoredFileMeta(saved, "终表已上传");
        meta.put("period", periodKey);
        meta.put("file_category", FILE_CATEGORY_ROLLUP);
        return meta;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> rebuildRollupTopTotalAndGroup(Integer fileId, String username) throws Exception {
        String actor = requireManager(username);
        if (fileId == null) {
            throw new IllegalArgumentException("请选择终表");
        }
        ExcelFile rollup = excelFileMapper.selectWithDataById(fileId);
        if (rollup == null || rollup.getFileData() == null || rollup.getFileData().length == 0) {
            throw new IllegalArgumentException("终表不存在或内容为空");
        }
        if (!FILE_CATEGORY_ROLLUP.equals(rollup.getFileCategory())) {
            throw new IllegalArgumentException("只能对终表重建上部 Total / 集团汇总");
        }
        String periodKey = rollup.getSheetName() == null ? "" : rollup.getSheetName().trim();
        if (!StringUtils.hasText(periodKey)) {
            throw new IllegalArgumentException("这份终表没有月版本");
        }
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(periodKey);
        String srcName = rollup.getFileName() == null ? "终表.xlsx" : rollup.getFileName().trim();
        byte[] rebuilt = com.poi.modelprodsales.integrate.ModelProdSalesRollupTopRebuildSupport
                .rebuild(rollup.getFileData(), ym, false);
        String base = srcName.replaceAll("(?i)\\.(xlsx|xlsm)$", "");
        if (base.startsWith("上部Total_")) {
            base = base.substring("上部Total_".length());
        }
        ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(
                rebuilt, "上部Total_" + base + ".xlsx");
        ExcelFile saved = saveUploadedBytes(xlsm.fileName, xlsm.bytes, FILE_CATEGORY_ROLLUP, actor, periodKey);
        Map<String, Object> meta = toStoredFileMeta(saved, "已重写分厂上部 Total 并重建集团汇总（另存，未改原文件）");
        meta.put("period", periodKey);
        meta.put("file_category", FILE_CATEGORY_ROLLUP);
        meta.put("source_file_id", fileId);
        meta.put("source_file_name", srcName);
        return meta;
    }

    @Override
    public Map<String, Object> splitRollupToEdited(Integer fileId, String username) throws Exception {
        requireManager(username);
        if (fileId == null) {
            throw new IllegalArgumentException("请选择要拆分的终表");
        }
        ExcelFile rollup = excelFileMapper.selectWithDataById(fileId);
        if (rollup == null || rollup.getFileData() == null || rollup.getFileData().length == 0) {
            throw new IllegalArgumentException("终表不存在或内容为空");
        }
        if (!FILE_CATEGORY_ROLLUP.equals(rollup.getFileCategory())) {
            throw new IllegalArgumentException("只能拆分终表");
        }
        String periodKey = rollup.getSheetName() == null ? "" : rollup.getSheetName().trim();
        if (!StringUtils.hasText(periodKey)) {
            throw new IllegalArgumentException("这份终表没有月版本");
        }
        java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(periodKey);
        com.poi.modelprodsales.integrate.ModelProdSalesFinalPcSplitEngine.Outcome outcome;
        com.poi.modelprodsales.integrate.ModelProdSalesLayout.setPeriodAnchor(ym);
        try {
            byte[] source = rollup.getFileData();
            try {
                source = com.poi.modelprodsales.integrate.ModelProdSalesLegacyConfigAlignSupport
                        .alignBytes(rollup.getFileData(), true, false, ym);
            } catch (Exception ignored) {
                source = rollup.getFileData();
            }
            outcome = com.poi.modelprodsales.integrate.ModelProdSalesFinalPcSplitEngine.split(source);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("按「RD/智禾 PC」拆分失败：" + ex.getMessage(), ex);
        } finally {
            com.poi.modelprodsales.integrate.ModelProdSalesLayout.clearPeriodAnchor();
            com.poi.modelprodsales.integrate.ModelProdSalesCellReader.clearCaches();
        }
        if (outcome == null || (outcome.ok.isEmpty() && outcome.fail.isEmpty())) {
            throw new IllegalArgumentException("终表里没有可拆的「RD/智禾 PC」");
        }
        if (outcome.ok.isEmpty()) {
            StringBuilder reasons = new StringBuilder();
            for (int i = 0; i < outcome.fail.size(); i++) {
                com.poi.modelprodsales.integrate.ModelProdSalesFinalPcSplitEngine.Failure one = outcome.fail.get(i);
                if (i > 0) {
                    reasons.append("；");
                }
                reasons.append(one.pc).append("：").append(one.reason);
            }
            throw new IllegalArgumentException("拆分全部失败：" + reasons);
        }
        return persistSplitOutcome(rollup, outcome, periodKey);
    }

    /**
     * 只入库成功份；每份独立事务，互不回滚。
     * 算表期间不占数据库连接。
     */
    private Map<String, Object> persistSplitOutcome(ExcelFile rollup,
            com.poi.modelprodsales.integrate.ModelProdSalesFinalPcSplitEngine.Outcome outcome,
            String periodKey) {
        List<ExcelFile> edited = excelFileMapper.selectListWithoutFileDataByCategoryAndSheet(
                FILE_CATEGORY_EDITED, periodKey);
        List<Map<String, Object>> saved = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> failed = new ArrayList<Map<String, Object>>();
        org.springframework.transaction.support.TransactionTemplate tx =
                new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        for (int i = 0; i < outcome.ok.size(); i++) {
            final com.poi.modelprodsales.integrate.ModelProdSalesFinalPcSplitEngine.Piece piece = outcome.ok.get(i);
            String pc = piece.pc == null ? "" : piece.pc.trim();
            if (!StringUtils.hasText(pc)) {
                continue;
            }
            try {
                Map<String, Object> one = tx.execute(status -> persistOneSplitPiece(
                        rollup, piece, periodKey, edited));
                if (one != null) {
                    saved.add(one);
                }
            } catch (RuntimeException ex) {
                Map<String, Object> failRow = new LinkedHashMap<String, Object>();
                failRow.put("pc", pc);
                failRow.put("reason", ex.getMessage() == null ? "入库失败" : ex.getMessage());
                failed.add(failRow);
            }
        }
        for (int i = 0; i < outcome.fail.size(); i++) {
            com.poi.modelprodsales.integrate.ModelProdSalesFinalPcSplitEngine.Failure one = outcome.fail.get(i);
            Map<String, Object> failRow = new LinkedHashMap<String, Object>();
            failRow.put("pc", one.pc);
            failRow.put("reason", one.reason);
            failed.add(failRow);
        }
        if (saved.isEmpty()) {
            throw new IllegalArgumentException("拆分结果未能入库");
        }
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        meta.put("file_id", rollup.getId());
        meta.put("source_file_id", rollup.getId());
        meta.put("source_file_name", rollup.getFileName());
        meta.put("period", periodKey);
        meta.put("count", Integer.valueOf(saved.size()));
        meta.put("pieces", saved);
        meta.put("failed", failed);
        meta.put("fail_count", Integer.valueOf(failed.size()));
        String sourceHint = StringUtils.hasText(rollup.getFileName())
                ? ("，来源「" + rollup.getFileName() + "」")
                : "";
        StringBuilder msg = new StringBuilder();
        msg.append("已按「RD/智禾 PC」拆成 ").append(saved.size()).append(" 份，放入手改产销表并标为拆分")
                .append(sourceHint);
        msg.append("（对账返修不写；非相关 sheet 原样保留）");
        if (!failed.isEmpty()) {
            msg.append("；另有 ").append(failed.size()).append(" 个 PC 失败：");
            for (int i = 0; i < failed.size(); i++) {
                if (i > 0) {
                    msg.append("；");
                }
                msg.append(failed.get(i).get("pc")).append("（").append(failed.get(i).get("reason")).append("）");
            }
        }
        meta.put("message", msg.toString());
        return meta;
    }

    @Override
    public List<String> listRollupSplitPeople(Integer fileId, String username) throws Exception {
        requireUsername(username);
        ExcelFile rollup = loadRollupForSplit(fileId);
        try {
            return com.poi.modelprodsales.integrate.ModelProdSalesFinalPcSplitEngine.listPeople(
                    rollup.getFileData());
        } finally {
            com.poi.modelprodsales.integrate.ModelProdSalesCellReader.clearCaches();
        }
    }

    @Override
    public ExcelFileWithAccess downloadRollupSplit(Integer fileId, String pc, String username)
            throws Exception {
        requireUsername(username);
        ExcelFile rollup = loadRollupForSplit(fileId);
        String person = pc == null ? "" : pc.trim();
        if (!StringUtils.hasText(person)) {
            throw new IllegalArgumentException("请选择一个人");
        }
        byte[] bytes;
        try {
            bytes = com.poi.modelprodsales.integrate.ModelProdSalesFinalPcSplitEngine.splitLikeMacro(
                    rollup.getFileData(), person);
        } finally {
            com.poi.modelprodsales.integrate.ModelProdSalesCellReader.clearCaches();
        }
        String sourceName = StringUtils.hasText(rollup.getFileName()) ? rollup.getFileName() : "终表.xlsx";
        String outName = "拆分_" + safeFilePart(person) + "_" + sourceName;
        long macroStart = System.nanoTime();
        ExcelFileWithAccess file = withRefreshMacros(bytes, outName, null);
        log.warn("拆分耗时 装宏 {} {}ms", person,
                Long.valueOf((System.nanoTime() - macroStart) / 1000000L));
        return file;
    }

    @Override
    public ExcelFileWithAccess downloadRollupSplitAll(Integer fileId, String username) throws Exception {
        return downloadRollupSplitAll(fileId, username, false);
    }

    @Override
    public ExcelFileWithAccess downloadRollupSplitAll(Integer fileId, String username, boolean saveEachPerson)
            throws Exception {
        requireUsername(username);
        ExcelFile rollup = loadRollupForSplit(fileId);
        String periodKey = rollup.getSheetName() == null ? "" : rollup.getSheetName().trim();
        if (saveEachPerson && !StringUtils.hasText(periodKey)) {
            throw new IllegalArgumentException("这份终表没有月版本");
        }
        List<com.poi.modelprodsales.integrate.ModelProdSalesFinalPcSplitEngine.SplitOutcome> pieces;
        try {
            pieces = com.poi.modelprodsales.integrate.ModelProdSalesFinalPcSplitEngine.splitAllLikeMacro(
                    rollup.getFileData());
        } finally {
            com.poi.modelprodsales.integrate.ModelProdSalesCellReader.clearCaches();
        }
        String sourceName = StringUtils.hasText(rollup.getFileName()) ? rollup.getFileName() : "终表.xlsx";
        List<ExcelFile> edited = java.util.Collections.emptyList();
        org.springframework.transaction.support.TransactionTemplate tx = null;
        if (saveEachPerson) {
            List<ExcelFile> loaded = excelFileMapper.selectListWithoutFileDataByCategoryAndSheet(
                    FILE_CATEGORY_EDITED, periodKey);
            edited = loaded == null ? new ArrayList<ExcelFile>() : loaded;
            tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        }
        final List<ExcelFile> editedRows = edited;
        final org.springframework.transaction.support.TransactionTemplate saveTx = tx;
        java.util.zip.ZipOutputStream zip = null;
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        int ok = 0;
        StringBuilder failed = new StringBuilder();
        long macroMs = 0L;
        long packStart = System.nanoTime();
        try {
            zip = new java.util.zip.ZipOutputStream(bos);
            for (int i = 0; i < pieces.size(); i++) {
                com.poi.modelprodsales.integrate.ModelProdSalesFinalPcSplitEngine.SplitOutcome piece = pieces.get(i);
                String pc = piece.pc == null ? "" : piece.pc;
                if (piece.bytes == null) {
                    if (failed.length() > 0) {
                        failed.append('；');
                    }
                    failed.append(pc).append("：").append(piece.error == null ? "拆分失败" : piece.error);
                    continue;
                }
                long one = System.nanoTime();
                byte[] stored;
                try {
                    stored = ModelProdSalesRefreshMacroInject.inject(piece.bytes);
                } catch (Exception ex) {
                    if (failed.length() > 0) {
                        failed.append('；');
                    }
                    failed.append(pc).append("：").append(ex.getMessage() == null ? "写入刷新宏失败" : ex.getMessage());
                    continue;
                }
                macroMs += (System.nanoTime() - one) / 1000000L;
                if (saveEachPerson) {
                    final String person = pc;
                    final byte[] toStore = stored;
                    try {
                        saveTx.execute(status -> {
                            persistMacroSplitPerson(rollup, person, toStore, periodKey, editedRows);
                            return null;
                        });
                    } catch (RuntimeException ex) {
                        if (failed.length() > 0) {
                            failed.append('；');
                        }
                        failed.append(pc).append("：写入手改区失败");
                    }
                }
                String entry = ModelProdSalesRefreshMacroInject.xlsmName(
                        "拆分_" + safeFilePart(pc) + "_" + sourceName);
                java.util.zip.ZipEntry zipEntry = new java.util.zip.ZipEntry(uniqueZipEntry(entry, i));
                zip.putNextEntry(zipEntry);
                zip.write(stored);
                zip.closeEntry();
                ok++;
            }
            if (failed.length() > 0) {
                java.util.zip.ZipEntry note = new java.util.zip.ZipEntry("失败.txt");
                zip.putNextEntry(note);
                zip.write(failed.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } finally {
            if (zip != null) {
                zip.close();
            }
        }
        long packMs = (System.nanoTime() - packStart) / 1000000L;
        log.warn("拆分耗时 全部 人数={} 成功={} 装宏={}ms 打包={}ms",
                Integer.valueOf(pieces.size()), Integer.valueOf(ok),
                Long.valueOf(macroMs), Long.valueOf(packMs));
        if (ok < 1) {
            throw new IllegalArgumentException(failed.length() == 0 ? "没有拆出文件" : failed.toString());
        }
        String zipName = "拆分_全部_" + sourceName;
        int dot = zipName.lastIndexOf('.');
        if (dot > 0) {
            zipName = zipName.substring(0, dot);
        }
        zipName = zipName + ".zip";
        String warning = failed.length() == 0 ? null : failed.toString();
        return new ExcelFileWithAccess(bos.toByteArray(), zipName, "application/zip", warning);
    }

    private static String uniqueZipEntry(String name, int index) {
        String text = name == null || name.trim().isEmpty() ? ("拆分_" + index + ".xlsm") : name.trim();
        return text.replace('\\', '_').replace('/', '_');
    }

    private ExcelFile loadRollupForSplit(Integer fileId) {
        if (fileId == null) {
            throw new IllegalArgumentException("请选择要拆分的终表");
        }
        ExcelFile rollup = excelFileMapper.selectWithDataById(fileId);
        if (rollup == null || rollup.getFileData() == null || rollup.getFileData().length == 0) {
            throw new IllegalArgumentException("终表不存在或内容为空");
        }
        if (!FILE_CATEGORY_ROLLUP.equals(rollup.getFileCategory())) {
            throw new IllegalArgumentException("只能拆分终表");
        }
        return rollup;
    }

    private Map<String, Object> persistOneSplitPiece(ExcelFile rollup,
            com.poi.modelprodsales.integrate.ModelProdSalesFinalPcSplitEngine.Piece piece,
            String periodKey, List<ExcelFile> edited) {
        String pc = piece.pc == null ? "" : piece.pc.trim();
        byte[] stored;
        try {
            stored = ModelProdSalesRefreshMacroInject.inject(piece.bytes);
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("写入刷新宏失败", ex);
        }
        String outName = "拆分_" + safeFilePart(pc) + ".xlsm";
        ExcelFile existing = findSplitCopy(edited, pc, rollup.getId());
        if (existing != null && existing.getId() != null) {
            existing.setFileName(outName);
            existing.setContentType(resolveContentType(outName));
            existing.setFileData(stored);
            existing.setUploadTime(LocalDateTime.now());
            existing.setSheetName(periodKey);
            existing.setUploaderUsername(pc);
            existing.setElapsedMs(rollup.getId());
            excelFileMapper.updateById(existing);
        } else {
            ExcelFile row = new ExcelFile();
            row.setFileName(outName);
            row.setContentType(resolveContentType(outName));
            row.setFileData(stored);
            row.setUploadTime(LocalDateTime.now());
            row.setFileCategory(FILE_CATEGORY_EDITED);
            row.setUploaderUsername(pc);
            row.setSheetName(periodKey);
            row.setElapsedMs(rollup.getId());
            insertExcelFileWithBlob(row);
            existing = row;
            edited.add(row);
        }
        Map<String, Object> one = new LinkedHashMap<String, Object>();
        one.put("file_id", existing.getId());
        one.put("pc", pc);
        one.put("blocks", Integer.valueOf(piece.blocks));
        one.put("file_name", outName);
        one.put("source_file_id", rollup.getId());
        one.put("source_file_name", rollup.getFileName());
        one.put("source_label", StringUtils.hasText(rollup.getFileName())
                ? ("拆分自「" + rollup.getFileName() + "」")
                : "拆分");
        if (StringUtils.hasText(piece.styleNote)) {
            one.put("style_note", piece.styleNote);
        }
        return one;
    }

    /** 宏①拆出的一份。上传人是「RD/智禾 PC」，同一终表同一人覆盖上一份。 */
    private void persistMacroSplitPerson(ExcelFile rollup, String pc, byte[] stored, String periodKey,
            List<ExcelFile> edited) {
        String person = pc == null ? "" : pc.trim();
        if (!StringUtils.hasText(person)) {
            throw new IllegalArgumentException("没有「RD/智禾 PC」");
        }
        if (stored == null || stored.length == 0) {
            throw new IllegalArgumentException("拆分文件为空");
        }
        String outName = "拆分_" + safeFilePart(person) + ".xlsm";
        ExcelFile existing = findSplitCopy(edited, person, rollup.getId());
        if (existing != null && existing.getId() != null) {
            existing.setFileName(outName);
            existing.setContentType(resolveContentType(outName));
            existing.setFileData(stored);
            existing.setUploadTime(LocalDateTime.now());
            existing.setSheetName(periodKey);
            existing.setUploaderUsername(person);
            existing.setElapsedMs(rollup.getId());
            excelFileMapper.updateById(existing);
            excelFileMapper.upsertFileData(existing.getId().intValue(), stored);
            log.warn("拆分全部入库 覆盖 pc={} fileId={}", person, existing.getId());
            return;
        }
        ExcelFile row = new ExcelFile();
        row.setFileName(outName);
        row.setContentType(resolveContentType(outName));
        row.setFileData(stored);
        row.setUploadTime(LocalDateTime.now());
        row.setFileCategory(FILE_CATEGORY_EDITED);
        row.setUploaderUsername(person);
        row.setSheetName(periodKey);
        row.setElapsedMs(rollup.getId());
        insertExcelFileWithBlob(row);
        if (edited != null) {
            edited.add(row);
        }
        log.warn("拆分全部入库 pc={} fileId={}", person, row.getId());
    }

    private static ExcelFile findSplitCopy(List<ExcelFile> edited, String pc, Integer rollupId) {
        if (edited == null || rollupId == null) {
            return null;
        }
        for (int i = 0; i < edited.size(); i++) {
            ExcelFile file = edited.get(i);
            if (file == null || file.getUploaderUsername() == null) {
                continue;
            }
            if (!pc.equalsIgnoreCase(file.getUploaderUsername().trim())) {
                continue;
            }
            if (!rollupId.equals(file.getElapsedMs())) {
                continue;
            }
            if (!isSplitFileName(file.getFileName())) {
                continue;
            }
            return file;
        }
        return null;
    }

    private static String safeFilePart(String name) {
        String text = name == null ? "" : name.trim();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\\' || ch == '/' || ch == ':' || ch == '*' || ch == '?'
                    || ch == '"' || ch == '<' || ch == '>' || ch == '|') {
                sb.append('_');
            } else {
                sb.append(ch);
            }
        }
        String out = sb.toString().trim();
        return out.isEmpty() ? "未命名" : out;
    }

    private Map<String, Object> compareOriginToStep4(Integer fileId,
                                                     org.apache.poi.ss.usermodel.Workbook origin) throws Exception {
        ExcelFile current = excelFileMapper.selectWithDataById(fileId);
        String period = current == null || current.getSheetName() == null ? "" : current.getSheetName().trim();
        java.util.List<ExcelFile> confirmed = period.isEmpty()
                ? java.util.Collections.<ExcelFile>emptyList()
                : excelFileMapper.selectListWithDataByCategoryAndSheet(FILE_CATEGORY_CONFIRMED, period);
        java.util.Map<String, org.apache.poi.ss.usermodel.Workbook> reviewed =
                new java.util.LinkedHashMap<String, org.apache.poi.ss.usermodel.Workbook>();
        try {
            if (confirmed != null) {
                for (int i = 0; i < confirmed.size(); i++) {
                    ExcelFile one = confirmed.get(i);
                    if (one == null || one.getFileData() == null || one.getFileData().length == 0) {
                        continue;
                    }
                    String person = one.getUploaderUsername() == null ? "" : one.getUploaderUsername().trim();
                    reviewed.put(person, ModelProdSalesPoiBootstrap.openWorkbook(one.getFileData(), person));
                }
            }
            return com.poi.modelprodsales.integrate.ModelProdSalesSheetCheckSupport
                    .compareOriginToReviewed(origin, reviewed);
        } finally {
            for (org.apache.poi.ss.usermodel.Workbook wb : reviewed.values()) {
                if (wb != null) {
                    wb.close();
                }
            }
        }
    }

    @Override
    public Map<String, Object> checkSheets(Integer fileId, String kind, String username) {
        ExcelFileWithAccess file = getDownloadableFile(fileId, username);
        String mode = kind == null ? "" : kind.trim();
        try (org.apache.poi.ss.usermodel.Workbook wb =
                     ModelProdSalesPoiBootstrap.openWorkbook(file.getFileData(), "产销校验")) {
            Map<String, Object> result = "group".equals(mode)
                    ? com.poi.modelprodsales.integrate.ModelProdSalesSheetCheckSupport.compareGroupToPlants(wb)
                    : "review".equals(mode)
                    ? compareOriginToStep4(fileId, wb)
                    : com.poi.modelprodsales.integrate.ModelProdSalesSheetCheckSupport.compareProjectToPlants(wb);
            result.put("file_name", file.getFileName());
            return result;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("校验失败：" + e.getMessage());
        } finally {
            com.poi.modelprodsales.integrate.ModelProdSalesCellReader.clearCaches();
        }
    }

    @Override
    public ExcelFileWithAccess checkSheetsWorkbook(Integer fileId, String kind, String username) {
        ExcelFileWithAccess file = getDownloadableFile(fileId, username);
        String mode = kind == null ? "" : kind.trim();
        try (org.apache.poi.ss.usermodel.Workbook wb =
                     ModelProdSalesPoiBootstrap.openWorkbook(file.getFileData(), "产销校验")) {
            Map<String, Object> result = "group".equals(mode)
                    ? com.poi.modelprodsales.integrate.ModelProdSalesSheetCheckSupport.compareGroupToPlants(wb)
                    : "review".equals(mode)
                    ? compareOriginToStep4(fileId, wb)
                    : com.poi.modelprodsales.integrate.ModelProdSalesSheetCheckSupport.compareProjectToPlants(wb);
            byte[] bytes = com.poi.modelprodsales.integrate.ModelProdSalesCheckWorkbookSupport.toBytes(wb, result);
            String label = "group".equals(mode) ? "校验汇总" : ("review".equals(mode) ? "校验审核" : "对比项目");
            String summary = result.get("summary") == null ? "校验完成" : String.valueOf(result.get("summary"));
            String checkName = checkWorkbookName(file.getFileName(), label);
            ModelProdSalesRefreshMacroInject.Named xlsm = ModelProdSalesRefreshMacroInject.named(bytes, checkName);
            return new ExcelFileWithAccess(xlsm.bytes, xlsm.fileName, resolveContentType(xlsm.fileName), summary);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("校验失败：" + e.getMessage());
        } finally {
            com.poi.modelprodsales.integrate.ModelProdSalesCellReader.clearCaches();
        }
    }

    private static String checkWorkbookName(String original, String label) {
        String base = original == null ? "产销表" : original.trim();
        String lower = base.toLowerCase();
        if (lower.endsWith(".xlsx") || lower.endsWith(".xlsm") || lower.endsWith(".xls")) {
            base = base.substring(0, base.lastIndexOf('.'));
        }
        if (base.isEmpty()) {
            base = "产销表";
        }
        return "校验_" + label + "_" + base + ".xlsx";
    }

    private Map<String, Object> integrateAndSave(MultipartFile file, boolean formulaMode,
            String years, boolean includeSampleBlock) throws Exception {
        validateUpload(file);
        List<Integer> yearList = ModelProdSalesLayout.parseYears(years);
        byte[] input = file.getBytes();
        ModelProdSalesBlockFormulaWriter.setDpTestVariant(
                ModelProdSalesBlockFormulaWriter.DpTestVariant.W);
        ModelProdSalesIntegrateResult result;
        try {
            result = integrateEngine.integrate(
                    input, formulaMode, yearList, includeSampleBlock);
        } finally {
            ModelProdSalesBlockFormulaWriter.clearDpTestVariant();
        }
        return saveResult(result, file.getOriginalFilename(), formulaMode, yearList, false, null);
    }

    private Map<String, Object> saveResult(ModelProdSalesIntegrateResult result, String origName,
            boolean formulaMode, List<Integer> years,
            boolean templateOnly) throws Exception {
        return saveResult(result, origName, formulaMode, years, templateOnly, null, null);
    }

    private Map<String, Object> saveResult(ModelProdSalesIntegrateResult result, String origName,
            boolean formulaMode, List<Integer> years,
            boolean templateOnly, String uploaderUsername) throws Exception {
        return saveResult(result, origName, formulaMode, years, templateOnly, uploaderUsername, null);
    }

    private Map<String, Object> saveResult(ModelProdSalesIntegrateResult result, String origName,
            boolean formulaMode, List<Integer> years,
            boolean templateOnly, String uploaderUsername,
            String periodKey) throws Exception {
        return saveResult(result, origName, formulaMode, years, templateOnly, uploaderUsername,
                periodKey, null, null);
    }

    /** 旧入口：stamp 后直接入库。生成产销不再把公共坑位 5001 贴进结果。 */
    private Map<String, Object> saveResult(ModelProdSalesIntegrateResult result, String origName,
            boolean formulaMode, List<Integer> years,
            boolean templateOnly, String uploaderUsername,
            String periodKey, String outNameOverride,
            String modeLabelOverride) throws Exception {
        stampIntegrateResult(result, uploaderUsername, periodKey);
        return persistIntegrateResult(result, origName, formulaMode, years, templateOnly,
                uploaderUsername, periodKey, outNameOverride, modeLabelOverride);
    }

    /** 个人项目信息套键 stamp；不挂公共、不入库。 */
    private void stampIntegrateResult(ModelProdSalesIntegrateResult result, String uploaderUsername,
            String periodKey) {
        if (result == null || result.getWorkbookBytes() == null) {
            return;
        }
        if (userSuiteService == null || !StringUtils.hasText(uploaderUsername)) {
            return;
        }
        java.time.YearMonth periodYm = StringUtils.hasText(periodKey)
                ? ModelProdSalesPersonalCollectSupport.parsePeriod(periodKey)
                : java.time.YearMonth.now();
        ModelProdSalesUserSuiteService.Stamp stamped =
                userSuiteService.stampGenerated(uploaderUsername, result.getWorkbookBytes(), periodYm);
        if (stamped == null || stamped.bytes == null) {
            return;
        }
        result.setWorkbookBytes(stamped.bytes);
        // 暂时关闭：比对 notes 进 warnings（前端会套「瓶颈投产超限」标题）（2026-12-03）。
    }

    /** 只负责校验、入库、回 meta；不再 stamp、不挂公共。 */
    private Map<String, Object> persistIntegrateResult(ModelProdSalesIntegrateResult result, String origName,
            boolean formulaMode, List<Integer> years,
            boolean templateOnly, String uploaderUsername,
            String periodKey, String outNameOverride,
            String modeLabelOverride) throws Exception {
        byte[] outBytes = result == null ? null : result.getWorkbookBytes();
        java.time.YearMonth periodYm = StringUtils.hasText(periodKey)
                ? ModelProdSalesPersonalCollectSupport.parsePeriod(periodKey)
                : java.time.YearMonth.now();
        String outName = StringUtils.hasText(outNameOverride)
                ? outNameOverride.trim()
                : ModelProdSalesDownloadFileNames.forFormulaOrData(periodYm, formulaMode);
        validateIntegrateOutputReadable(outBytes);

        String category = formulaMode ? FILE_CATEGORY_FORMULA : FILE_CATEGORY_DATA;

        ExcelFile excelFile = new ExcelFile();
        excelFile.setFileName(outName);
        excelFile.setContentType(resolveContentType(outName));
        excelFile.setFileData(outBytes);
        excelFile.setUploadTime(LocalDateTime.now());
        excelFile.setFileCategory(category);
        excelFile.setUploaderUsername(normalizeUsername(uploaderUsername));
        if (StringUtils.hasText(periodKey)) {
            excelFile.setSheetName(periodKey.trim());
        }
        insertExcelFileWithBlob(excelFile);

        String modeLabel = StringUtils.hasText(modeLabelOverride)
                ? modeLabelOverride.trim()
                : (formulaMode ? "公式版" : "数据版");
        log.info("机种产销({})完成 fileId={} years={} sourceSheets={} outputSheets={}",
                modeLabel, excelFile.getId(), years,
                result == null ? 0 : result.getSourceSheetCount(),
                result == null ? null : result.getOutputSheetNames());

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("file_id", excelFile.getId());
        meta.put("file_name", outName);
        meta.put("file_category", category);
        meta.put("uploader_username", excelFile.getUploaderUsername());
        meta.put("mode_label", modeLabel);
        if (StringUtils.hasText(periodKey)) {
            meta.put("period", periodKey.trim());
        }
        meta.put("years", years);
        if (result != null) {
            meta.put("summary", result.getSummary());
            meta.put("skip_log", result.getSkipLog());
            meta.put("warnings", result.getWarnings());
            meta.put("integrate_log", result.getIntegrateLog());
            meta.put("integrate_stats", result.getIntegrateStats());
            meta.put("source_sheets", result.getSourceSheetNames());
            meta.put("source_sheet_count", result.getSourceSheetCount());
            meta.put("output_sheets", result.getOutputSheetNames());
        }
        meta.put("total_columns", ModelProdSalesLayout.totalColCount(years));
        meta.put("integrate_file_log", ModelProdSalesIntegrateFileLog.latestPath().toAbsolutePath().toString());
        return meta;
    }

    private ExcelFile saveUploadedWorkbook(MultipartFile file, String category, String uploaderUsername,
            String sheetName) throws Exception {
        return saveUploadedBytes(file.getOriginalFilename(), file.getBytes(), category, uploaderUsername, sheetName);
    }

    private ExcelFile saveUploadedBytes(String originalFileName, byte[] bytes, String category,
            String uploaderUsername, String sheetName) {
        ModelProdSalesPoiBootstrap.assertReadableExcelBytes(bytes,
                originalFileName == null ? "上传文件" : originalFileName);
        ExcelFile excelFile = new ExcelFile();
        String fileName = originalFileName;
        excelFile.setFileName(fileName);
        excelFile.setContentType(resolveContentType(fileName));
        excelFile.setFileData(bytes);
        excelFile.setUploadTime(LocalDateTime.now());
        excelFile.setFileCategory(category);
        excelFile.setUploaderUsername(normalizeUsername(uploaderUsername));
        if (StringUtils.hasText(sheetName)) {
            excelFile.setSheetName(sheetName.trim());
        }
        insertExcelFileWithBlob(excelFile);
        return excelFile;
    }

    private ExcelFile savePublicSheet(String sheetName, byte[] bytes, String uploaderUsername) {
        ExcelFile excelFile = new ExcelFile();
        String fileName = sheetName + ".xlsx";
        excelFile.setFileName(fileName);
        excelFile.setContentType(resolveContentType(fileName));
        excelFile.setFileData(bytes);
        excelFile.setUploadTime(LocalDateTime.now());
        excelFile.setFileCategory(FILE_CATEGORY_PUBLIC);
        excelFile.setUploaderUsername(normalizeUsername(uploaderUsername));
        excelFile.setSheetName(sheetName);
        insertExcelFileWithBlob(excelFile);
        return excelFile;
    }

    /**
     * 主表用 OUTPUT INSERTED.id 取主键，再写入 excel_file_data。
     * 不走 getGeneratedKeys / SCOPE_IDENTITY（SQL Server 上会丢主键）。
     */
    private void insertExcelFileWithBlob(ExcelFile excelFile) {
        if (excelFile == null) {
            throw new IllegalArgumentException("文件为空");
        }
        byte[] bytes = excelFile.getFileData();
        Integer id = excelFileMapper.insertMeta(excelFile);
        if (id == null) {
            throw new IllegalStateException("excel_files 已写入但没有主键，文件内容无法进入 excel_file_data");
        }
        excelFile.setId(id);
        if (bytes != null && bytes.length > 0) {
            excelFileMapper.upsertFileData(id.intValue(), bytes);
        }
    }

    private Map<String, Object> toStoredFileMeta(ExcelFile file, String message) {
        Map<String, Object> meta = toStoredFileMetaOrNull(file);
        if (meta != null && message != null) {
            meta.put("message", message);
        }
        return meta;
    }

    private Map<String, Object> toStoredFileMetaOrNull(ExcelFile file) {
        if (file == null || isSoftDeleted(file)) {
            return null;
        }
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("file_id", file.getId());
        meta.put("file_name", file.getFileName());
        meta.put("sheet_name", file.getSheetName());
        meta.put("file_category", file.getFileCategory());
        meta.put("upload_time", file.getUploadTime());
        meta.put("uploader_username", file.getUploaderUsername());
        if (FILE_CATEGORY_MASTER.equals(file.getFileCategory())) {
            String name = file.getFileName() == null ? "" : file.getFileName();
            boolean pageFill = name.contains("页面填写")
                    || "项目信息.xlsx".equalsIgnoreCase(name)
                    || "项目信息.xlsm".equalsIgnoreCase(name);
            meta.put("source_label", pageFill ? "页面填写" : "Excel上传");
        }
        if (FILE_CATEGORY_PERSONAL.equals(file.getFileCategory())
                || FILE_CATEGORY_PERSONAL_BUNDLE.equals(file.getFileCategory())) {
            String pk = file.getSheetName();
            if (StringUtils.hasText(pk)) {
                try {
                    java.time.YearMonth ym = ModelProdSalesPersonalCollectSupport.parsePeriod(pk);
                    meta.put("period", ModelProdSalesPersonalCollectSupport.periodKey(ym));
                    meta.put("period_label", ModelProdSalesPersonalCollectSupport.periodVersionLabel(ym));
                } catch (Exception ignored) {
                    meta.put("period", pk);
                }
            }
        }
        return meta;
    }

    private String requireUsername(String username) {
        String actor = normalizeUsername(username);
        if (!StringUtils.hasText(actor)) {
            throw new IllegalArgumentException("请先登录");
        }
        return actor;
    }

    private String requireManager(String username) {
        return requireManager(username, "仅管理用户可执行产销汇总或清空历史");
    }

    private String requireManager(String username, String denyMessage) {
        String actor = requireUsername(username);
        if (!isManager(actor)) {
            throw new IllegalArgumentException(
                    StringUtils.hasText(denyMessage) ? denyMessage : "仅管理用户可操作");
        }
        return actor;
    }

    /**
     * 机种产销页管理权限：
     * 超级管理员无限制；其余看门户是否授权「产销汇总（管理）」pageKey。
     */
    private boolean isManager(String username) {
        if (!StringUtils.hasText(username)) {
            return false;
        }
        if (isGlobalManager(username)) {
            return true;
        }
        try {
            return portalAccessService != null
                    && portalAccessService.userHasPageKey(
                            username.trim(), PortalPageCatalog.PAGE_MODEL_PROD_SALES_MANAGER);
        } catch (Exception e) {
            log.warn("查询机种产销管理 pageKey 失败 user={}: {}", username, e.getMessage());
            return false;
        }
    }

    private boolean isGlobalManager(String username) {
        return fileVaultAuthService != null && fileVaultAuthService.isManager(username);
    }

    private boolean isOwnedBy(ExcelFile file, String username) {
        if (file == null || !StringUtils.hasText(username)) {
            return false;
        }
        String up = normalizeUsername(file.getUploaderUsername());
        return StringUtils.hasText(up) && up.equalsIgnoreCase(username.trim());
    }

    private void requireOwnerOrManager(ExcelFile file, String actor, String denyMessage) {
        if (isManager(actor) || isOwnedBy(file, actor)) {
            return;
        }
        throw new IllegalArgumentException(
                StringUtils.hasText(denyMessage) ? denyMessage : "无权操作他人文件");
    }

    private List<Map<String, Object>> filterOwnUploaderUnlessManager(
            List<Map<String, Object>> rows, String actor, boolean manager) {
        if (manager || rows == null || rows.isEmpty()) {
            return rows == null ? new ArrayList<>() : rows;
        }
        String me = actor.trim().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            Object up = row.get("uploader_username");
            String u = up == null ? "" : String.valueOf(up).trim().toLowerCase(Locale.ROOT);
            if (me.equals(u)) {
                out.add(row);
            }
        }
        return out;
    }

    private String normalizeUsername(String username) {
        return username == null ? "" : username.trim();
    }

    private static int slotNoOf(String sheetName) {
        String[] slots = ModelProdSalesConstants.PUBLIC_SHEET_SLOTS;
        for (int i = 0; i < slots.length; i++) {
            if (slots[i].equalsIgnoreCase(sheetName)) {
                return i + 1;
            }
        }
        return -1;
    }

    private void validateUpload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("文件大小不能超过50MB");
        }
        String name = file.getOriginalFilename();
        if (name == null) {
            throw new IllegalArgumentException("文件名无效");
        }
        String lower = name.toLowerCase();
        if (!lower.endsWith(".xlsx") && !lower.endsWith(".xls") && !lower.endsWith(".xlsm")) {
            throw new IllegalArgumentException("只支持 Excel 格式（.xlsx / .xls / .xlsm）");
        }
    }

    private static String stripExcelExt(String name) {
        if (name == null) {
            return "";
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".xlsx") || lower.endsWith(".xlsm")) {
            return name.substring(0, name.length() - 5);
        }
        if (lower.endsWith(".xls")) {
            return name.substring(0, name.length() - 4);
        }
        return name;
    }

    private static String resolveContentType(String fileName) {
        if (fileName != null && fileName.toLowerCase().endsWith(".xlsm")) {
            return "application/vnd.ms-excel.sheet.macroEnabled.12";
        }
        return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    }

    private static void validateIntegrateOutputReadable(byte[] bytes) {
        if (bytes == null || bytes.length < 512) {
            throw new IllegalStateException("输出文件过小");
        }
        if (bytes[0] != 'P' || bytes[1] != 'K') {
            throw new IllegalStateException("输出非有效 xlsx 文件");
        }
    }
}
