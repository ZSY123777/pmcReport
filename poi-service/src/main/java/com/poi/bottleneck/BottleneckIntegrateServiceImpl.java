package com.poi.bottleneck;

import com.poi.bottleneck.integrate.BottleneckBomAltGroupRunner;
import com.poi.bottleneck.integrate.BottleneckColumnMapResolver;
import com.poi.bottleneck.integrate.BottleneckHeapDiag;
import com.poi.bottleneck.integrate.BottleneckIntegrateContext;
import com.poi.bottleneck.integrate.BottleneckIntegrateFileLog;
import com.poi.bottleneck.integrate.BottleneckIntegrateFormulaEngine;
import com.poi.bottleneck.integrate.BottleneckIntegrateModelRunner;
import com.poi.bottleneck.integrate.BottleneckIntegrateProgressTracker;
import com.poi.bottleneck.integrate.BottleneckIntegrateResult;
import com.poi.bottleneck.integrate.BottleneckIntegrateValueEngine;
import com.poi.bottleneck.integrate.BottleneckLayoutEmbedEnsurer;
import com.poi.bottleneck.integrate.BottleneckSheetResolver;
import com.poi.bottleneck.integrate.BottleneckXlsmMacroPreserver;
import com.poi.entity.ExcelFile;
import com.poi.mapper.ExcelFileMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.util.IOUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.io.ByteArrayInputStream;

@Slf4j
@Service
public class BottleneckIntegrateServiceImpl implements BottleneckIntegrateService {

    private static final long MAX_FILE_SIZE = 50 * 1024 * 1024;
    private static final DateTimeFormatter INTEGRATE_TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private ExcelFileMapper excelFileMapper;

    @Autowired
    private BottleneckIntegrateFormulaEngine formulaEngine;

    @Autowired
    private BottleneckIntegrateValueEngine valueEngine;

    @Autowired
    private BottleneckIntegrateModelRunner modelRunner;

    @Override
    public Map<String, Object> integrateFormulaAndSave(MultipartFile file, List<String> selectedModels) throws Exception {
        validateUpload(file);
        return integrateAndSave(file.getBytes(), file.getOriginalFilename(), true, selectedModels, true);
    }

    @Override
    public Map<String, Object> integrateFormulaAndSave(MultipartFile file) throws Exception {
        return integrateFormulaAndSave(file, null);
    }

    @Override
    public Map<String, Object> integrateFormulaAndSave(byte[] input, String origFileName) throws Exception {
        return integrateFormulaAndSave(input, origFileName, null, true);
    }

    @Override
    public Map<String, Object> integrateFormulaAndSave(byte[] input, String origFileName,
                                                        List<String> selectedModels) throws Exception {
        return integrateFormulaAndSave(input, origFileName, selectedModels, true);
    }

    @Override
    public Map<String, Object> integrateFormulaAndSave(byte[] input, String origFileName,
                                                        List<String> selectedModels,
                                                        boolean mergePnColumn) throws Exception {
        return integrateAndSave(input, origFileName, true, selectedModels, mergePnColumn);
    }

    @Override
    public Map<String, Object> integrateValueAndSave(MultipartFile file, List<String> selectedModels) throws Exception {
        validateUpload(file);
        return integrateAndSave(file.getBytes(), file.getOriginalFilename(), false, selectedModels, true);
    }

    @Override
    public Map<String, Object> integrateValueAndSave(MultipartFile file) throws Exception {
        return integrateValueAndSave(file, null);
    }

    @Override
    public Map<String, Object> integrateValueAndSave(byte[] input, String origFileName) throws Exception {
        return integrateValueAndSave(input, origFileName, null);
    }

    @Override
    public Map<String, Object> integrateValueAndSave(byte[] input, String origFileName,
                                                      List<String> selectedModels) throws Exception {
        return integrateAndSave(input, origFileName, false, selectedModels, true);
    }

    @Override
    public Map<String, Object> previewIntegratableModels(MultipartFile file) throws Exception {
        validateUpload(file);
        byte[] input = file.getBytes();
        IOUtils.setByteArrayMaxOverride(512 * 1024 * 1024);
        Map<String, Object> meta = new LinkedHashMap<>();
        List<Map<String, Object>> candidates = new ArrayList<>();
        try (ByteArrayInputStream in = new ByteArrayInputStream(input);
             Workbook wb = WorkbookFactory.create(in)) {
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            BottleneckSheetResolver.resolve(ctx);
            BottleneckLayoutEmbedEnsurer.ensureReady(ctx);
            BottleneckLayoutEmbedEnsurer.requireForIntegrate(ctx);
            BottleneckSheetResolver.validateForIntegrate(ctx);
            int[] bomStats = new int[3];
            String bomErr = BottleneckBomAltGroupRunner.run(ctx.getWsBom(), bomStats);
            if (bomErr != null && !bomErr.isEmpty()) {
                throw new IllegalStateException("BOM替代组分组失败：" + bomErr);
            }
            BottleneckColumnMapResolver.prepareAll(ctx);
            StringBuilder planSkipLog = new StringBuilder();
            List<String> models = modelRunner.prepareIntegratableModels(ctx, planSkipLog);
            for (String model : models) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", model);
                item.put("defaultChecked", true);
                candidates.add(item);
            }
            meta.put("model_candidates", candidates);
            meta.put("model_count", models.size());
            if (planSkipLog.length() > 0) {
                meta.put("skip_log", planSkipLog.toString());
            }
            if (models.isEmpty()) {
                meta.put("hint", modelRunner.buildNoIntegratableModelsMsg(ctx, planSkipLog));
            } else {
                meta.put("hint", "识别到 " + models.size() + " 个可集成机种，默认全部勾选。");
            }
        }
        return meta;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> clearIntegrateHistory() {
        int formulaDeleted = excelFileMapper.deleteByCategory(FILE_CATEGORY);
        int formulaUnmergeDeleted = excelFileMapper.deleteByCategory(FILE_CATEGORY_FORMULA_UNMERGE_PN);
        int valueDeleted = excelFileMapper.deleteByCategory(FILE_CATEGORY_VALUE);
        boolean logsCleared = BottleneckIntegrateFileLog.clearHistoryFiles();

        log.info("瓶颈集成历史已清空 formula={} formulaUnmerge={} value={} logs={}",
                formulaDeleted, formulaUnmergeDeleted, valueDeleted, logsCleared);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("deleted_formula", formulaDeleted);
        meta.put("deleted_formula_unmerge", formulaUnmergeDeleted);
        meta.put("deleted_value", valueDeleted);
        meta.put("deleted_total", formulaDeleted + formulaUnmergeDeleted + valueDeleted);
        meta.put("logs_cleared", logsCleared);
        return meta;
    }

    private Map<String, Object> integrateAndSave(byte[] input, String origFileName, boolean formulaMode) throws Exception {
        return integrateAndSave(input, origFileName, formulaMode, null, true);
    }

    private Map<String, Object> integrateAndSave(byte[] input, String origFileName, boolean formulaMode,
                                                    List<String> selectedModels) throws Exception {
        return integrateAndSave(input, origFileName, formulaMode, selectedModels, true);
    }

    private Map<String, Object> integrateAndSave(byte[] input, String origFileName, boolean formulaMode,
                                                    List<String> selectedModels, boolean mergePnColumn) throws Exception {
        if (input == null || input.length == 0) {
            throw new IllegalArgumentException("文件不能为空");
        }
        String mode = formulaMode
                ? (mergePnColumn ? "formula" : "formula-unmerge")
                : "value";
        long heapRunId = BottleneckHeapDiag.begin(mode, input.length);
        long startedAtNs = System.nanoTime();
        BottleneckIntegrateResult result;
        try {
            BottleneckHeapDiag.mark("BEFORE_ENGINE");
            result = formulaMode
                    ? formulaEngine.integrate(input, selectedModels, mergePnColumn)
                    : valueEngine.integrate(input, selectedModels);
            BottleneckHeapDiag.mark("AFTER_ENGINE",
                    "outBytes=" + (result.getWorkbookBytes() == null ? 0 : result.getWorkbookBytes().length));

            byte[] outBytes = result.getWorkbookBytes();
            String outName = buildOutputFileName(origFileName, formulaMode, mergePnColumn);
            if (outName.toLowerCase().endsWith(".xlsm")) {
                BottleneckHeapDiag.mark("BEFORE_MACRO_RESTORE");
                outBytes = BottleneckXlsmMacroPreserver.restoreMacroProjectIfMissing(input, outBytes);
                BottleneckHeapDiag.mark("AFTER_MACRO_RESTORE", "outBytes=" + outBytes.length);
            }
            BottleneckExcelUtils.assertOoxmlZipPackage(outBytes);
            BottleneckHeapDiag.mark("BEFORE_VALIDATE_OPEN");
            validateIntegrateOutputReadable(outBytes);
            BottleneckHeapDiag.mark("AFTER_VALIDATE_OPEN");

            String category = !formulaMode
                    ? FILE_CATEGORY_VALUE
                    : (mergePnColumn ? FILE_CATEGORY : FILE_CATEGORY_FORMULA_UNMERGE_PN);

            LocalDateTime integrateTime = LocalDateTime.now();
            int elapsedMs = (int) Math.min(Integer.MAX_VALUE,
                    Math.max(0L, (System.nanoTime() - startedAtNs) / 1_000_000L));
            String elapsedText = formatElapsedText(elapsedMs);

            ExcelFile excelFile = new ExcelFile();
            excelFile.setFileName(outName);
            excelFile.setContentType(resolveContentType(outName));
            excelFile.setFileData(outBytes);
            excelFile.setUploadTime(integrateTime);
            excelFile.setFileCategory(category);
            excelFile.setElapsedMs(elapsedMs);
            BottleneckIntegrateProgressTracker.onStep("落盘", "正在保存结果到数据库…");
            BottleneckHeapDiag.mark("BEFORE_DB_INSERT", "outBytes=" + outBytes.length);
            excelFileMapper.insert(excelFile);
            BottleneckHeapDiag.mark("AFTER_DB_INSERT");

            String modeLabel = !formulaMode
                    ? "数值版"
                    : (mergePnColumn ? "公式版" : "不合并单元格公式版");
            String integrateTimeText = integrateTime.format(INTEGRATE_TIME_FMT);
            log.info("瓶颈集成({})完成 fileId={} integrateTime={} elapsed={} models={} blocks={}",
                    modeLabel, excelFile.getId(), integrateTimeText, elapsedText,
                    result.getModelsDone(), result.getMaterialsIntegrated());

            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("file_id", excelFile.getId());
            meta.put("file_name", outName);
            meta.put("file_category", category);
            meta.put("merge_pn_column", mergePnColumn);
            meta.put("integrate_time", integrateTimeText);
            meta.put("elapsed_ms", elapsedMs);
            meta.put("elapsed_text", elapsedText);
            meta.put("summary", result.getSummary());
            meta.put("skip_log", result.getSkipLog());
            meta.put("models_done", result.getModelsDone());
            meta.put("materials_integrated", result.getMaterialsIntegrated());
            meta.put("output_sheets", result.getOutputSheetNames());
            meta.put("heap_run_id", heapRunId);
            BottleneckHeapDiag.end(heapRunId, mode, true,
                    "fileId=" + excelFile.getId() + " elapsedMs=" + elapsedMs);
            return meta;
        } catch (Exception e) {
            if (!BottleneckIntegrateProgressTracker.snapshot().isFinished()) {
                BottleneckIntegrateProgressTracker.end(false, e.getMessage());
            }
            BottleneckHeapDiag.end(heapRunId, mode, false,
                    e.getClass().getSimpleName() + ": " + e.getMessage());
            throw e;
        } catch (Error e) {
            BottleneckHeapDiag.end(heapRunId, mode, false,
                    e.getClass().getSimpleName() + ": " + e.getMessage());
            throw e;
        }
    }

    static String formatElapsedText(int elapsedMs) {
        if (elapsedMs < 1000) {
            return elapsedMs + " 毫秒";
        }
        double sec = elapsedMs / 1000.0;
        if (sec < 60) {
            return String.format(java.util.Locale.ROOT, "%.1f 秒", sec);
        }
        int min = elapsedMs / 60000;
        int remSec = Math.round((elapsedMs % 60000) / 1000f);
        if (remSec > 0) {
            return min + " 分 " + remSec + " 秒";
        }
        return min + " 分";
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

    private static String buildOutputFileName(String origName, boolean formulaMode, boolean mergePnColumn) {
        String base = origName == null ? "瓶颈明细汇总" : origName;
        String ext = resolveOutputExtension(origName);
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        if (base.isEmpty()) {
            base = "瓶颈明细汇总";
        }
        String tag;
        if (!formulaMode) {
            tag = "集成数值";
        } else if (mergePnColumn) {
            tag = "集成公式";
        } else {
            tag = "集成公式不合并";
        }
        return base + "_" + tag + "_" + BottleneckExcelUtils.outStamp() + ext;
    }

    /** 输出扩展名与上传文件一致；.xls 上传时 POI 只能落 OOXML，故用 .xlsx */
    static String resolveOutputExtension(String origName) {
        if (origName == null || origName.isEmpty()) {
            return ".xlsx";
        }
        String lower = origName.toLowerCase();
        if (lower.endsWith(".xlsm")) {
            return ".xlsm";
        }
        if (lower.endsWith(".xlsx")) {
            return ".xlsx";
        }
        if (lower.endsWith(".xls")) {
            return ".xlsx";
        }
        return ".xlsx";
    }

    private static String resolveContentType(String fileName) {
        if (fileName != null && fileName.toLowerCase().endsWith(".xlsm")) {
            return "application/vnd.ms-excel.sheet.macroEnabled.12";
        }
        return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    }

    /** 落库前确认 POI 能打开，避免损坏 xlsx 被写入数据库 */
    private static void validateIntegrateOutputReadable(byte[] bytes) throws Exception {
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            if (wb.getNumberOfSheets() < 1) {
                throw new IllegalStateException("集成输出无工作表");
            }
        }
    }
}
