package com.poi.bottleneck;

import com.poi.bottleneck.integrate.BottleneckHeapDiag;
import com.poi.bottleneck.integrate.BottleneckIntegrateFileLog;
import com.poi.bottleneck.integrate.BottleneckIntegrateFormulaEngine;
import com.poi.bottleneck.integrate.BottleneckIntegrateProgressTracker;
import com.poi.bottleneck.integrate.BottleneckIntegrateResult;
import com.poi.bottleneck.integrate.BottleneckIntegrateValueEngine;
import com.poi.bottleneck.integrate.BottleneckXlsmMacroPreserver;
import com.poi.entity.ExcelFile;
import com.poi.mapper.ExcelFileMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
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

    @Override
    public Map<String, Object> integrateFormulaAndSave(MultipartFile file) throws Exception {
        validateUpload(file);
        return integrateAndSave(file.getBytes(), file.getOriginalFilename(), true);
    }

    @Override
    public Map<String, Object> integrateFormulaAndSave(byte[] input, String origFileName) throws Exception {
        return integrateAndSave(input, origFileName, true);
    }

    @Override
    public Map<String, Object> integrateValueAndSave(MultipartFile file) throws Exception {
        validateUpload(file);
        return integrateAndSave(file.getBytes(), file.getOriginalFilename(), false);
    }

    @Override
    public Map<String, Object> integrateValueAndSave(byte[] input, String origFileName) throws Exception {
        return integrateAndSave(input, origFileName, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> clearIntegrateHistory() {
        int formulaDeleted = excelFileMapper.deleteByCategory(FILE_CATEGORY);
        int valueDeleted = excelFileMapper.deleteByCategory(FILE_CATEGORY_VALUE);
        boolean logsCleared = BottleneckIntegrateFileLog.clearHistoryFiles();

        log.info("瓶颈集成历史已清空 formula={} value={} logs={}",
                formulaDeleted, valueDeleted, logsCleared);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("deleted_formula", formulaDeleted);
        meta.put("deleted_value", valueDeleted);
        meta.put("deleted_total", formulaDeleted + valueDeleted);
        meta.put("logs_cleared", logsCleared);
        return meta;
    }

    private Map<String, Object> integrateAndSave(byte[] input, String origFileName, boolean formulaMode) throws Exception {
        if (input == null || input.length == 0) {
            throw new IllegalArgumentException("文件不能为空");
        }
        String mode = formulaMode ? "formula" : "value";
        long heapRunId = BottleneckHeapDiag.begin(mode, input.length);
        long startedAtNs = System.nanoTime();
        BottleneckIntegrateResult result;
        try {
            BottleneckHeapDiag.mark("BEFORE_ENGINE");
            result = formulaMode
                    ? formulaEngine.integrate(input)
                    : valueEngine.integrate(input);
            BottleneckHeapDiag.mark("AFTER_ENGINE",
                    "outBytes=" + (result.getWorkbookBytes() == null ? 0 : result.getWorkbookBytes().length));

            byte[] outBytes = result.getWorkbookBytes();
            String outName = buildOutputFileName(origFileName, formulaMode);
            if (outName.toLowerCase().endsWith(".xlsm")) {
                BottleneckHeapDiag.mark("BEFORE_MACRO_RESTORE");
                outBytes = BottleneckXlsmMacroPreserver.restoreMacroProjectIfMissing(input, outBytes);
                BottleneckHeapDiag.mark("AFTER_MACRO_RESTORE", "outBytes=" + outBytes.length);
            }
            BottleneckExcelUtils.assertOoxmlZipPackage(outBytes);
            BottleneckHeapDiag.mark("BEFORE_VALIDATE_OPEN");
            validateIntegrateOutputReadable(outBytes);
            BottleneckHeapDiag.mark("AFTER_VALIDATE_OPEN");

            String category = formulaMode ? FILE_CATEGORY : FILE_CATEGORY_VALUE;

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

            String modeLabel = formulaMode ? "公式版" : "数值版";
            String integrateTimeText = integrateTime.format(INTEGRATE_TIME_FMT);
            log.info("瓶颈集成({})完成 fileId={} integrateTime={} elapsed={} models={} blocks={}",
                    modeLabel, excelFile.getId(), integrateTimeText, elapsedText,
                    result.getModelsDone(), result.getMaterialsIntegrated());

            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("file_id", excelFile.getId());
            meta.put("file_name", outName);
            meta.put("file_category", category);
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

    private static String buildOutputFileName(String origName, boolean formulaMode) {
        String base = origName == null ? "瓶颈明细汇总" : origName;
        String ext = resolveOutputExtension(origName);
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        if (base.isEmpty()) {
            base = "瓶颈明细汇总";
        }
        String tag = formulaMode ? "集成公式" : "集成数值";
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
