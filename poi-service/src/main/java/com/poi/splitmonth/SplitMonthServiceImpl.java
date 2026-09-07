package com.poi.splitmonth;

import com.poi.bottleneck.BottleneckExcelUtils;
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

import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
public class SplitMonthServiceImpl implements SplitMonthService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private ExcelFileMapper excelFileMapper;

    @Override
    public Map<String, Object> splitFirstMonthToWeekAndSave(byte[] input,
                                                             String origFileName,
                                                             java.util.List<String> selectedSheets) throws Exception {
        if (input == null || input.length == 0) {
            throw new IllegalArgumentException("文件不能为空");
        }
        long startedAtNs = System.nanoTime();
        IOUtils.setByteArrayMaxOverride(512 * 1024 * 1024);
        SplitMonthDevTiming.begin("拆月成周 file=" + (origFileName == null ? "?" : origFileName)
                + " bytes=" + input.length
                + " selectedSheets=" + (selectedSheets == null ? "[]" : selectedSheets));
        Map<String, Object> splitMeta;
        byte[] outBytes;
        try {
            long tOpen = SplitMonthDevTiming.start();
            try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(input))) {
                SplitMonthDevTiming.elapsed("打开Workbook sheets=" + wb.getNumberOfSheets(), tOpen);
                long tSplit = SplitMonthDevTiming.start();
                splitMeta = FirstMonthToWeekSplitter.split(wb, selectedSheets);
                SplitMonthDevTiming.elapsed("算法拆月合计 changed=" + splitMeta.get("changed_sheets"), tSplit);
                java.nio.file.Path tmp = java.nio.file.Files.createTempFile("split-month-", ".bin");
                try {
                    long tWrite = SplitMonthDevTiming.start();
                    try (java.io.OutputStream fos = java.nio.file.Files.newOutputStream(tmp)) {
                        wb.write(fos);
                    }
                    outBytes = java.nio.file.Files.readAllBytes(tmp);
                    SplitMonthDevTiming.elapsed("wb.write+读回 outBytes=" + outBytes.length, tWrite);
                } finally {
                    try {
                        java.nio.file.Files.deleteIfExists(tmp);
                    } catch (Exception ignored) {
                        // ignore
                    }
                }
            }
            if (origFileName != null && origFileName.toLowerCase().endsWith(".xlsm")) {
                long tMacro = SplitMonthDevTiming.start();
                outBytes = BottleneckXlsmMacroPreserver.restoreMacroProjectIfMissing(input, outBytes);
                SplitMonthDevTiming.elapsed("xlsm宏补回", tMacro);
            }
            BottleneckExcelUtils.assertOoxmlZipPackage(outBytes);
            long tCheck = SplitMonthDevTiming.start();
            try (Workbook check = WorkbookFactory.create(new ByteArrayInputStream(outBytes))) {
                if (check.getNumberOfSheets() < 1) {
                    throw new IllegalStateException("拆月成周输出无工作表");
                }
            }
            SplitMonthDevTiming.elapsed("输出校验再打开", tCheck);
        } catch (Exception e) {
            SplitMonthDevTiming.line("失败: " + e.getMessage());
            SplitMonthDevTiming.end("FAIL");
            throw e;
        }

        String outName = buildOutputFileName(origFileName);
        LocalDateTime doneAt = LocalDateTime.now();
        int elapsedMs = (int) Math.min(Integer.MAX_VALUE,
                Math.max(0L, (System.nanoTime() - startedAtNs) / 1_000_000L));
        String elapsedText = formatElapsedText(elapsedMs);

        long tDb = SplitMonthDevTiming.start();
        ExcelFile excelFile = new ExcelFile();
        excelFile.setFileName(outName);
        excelFile.setContentType(resolveContentType(outName));
        excelFile.setFileData(outBytes);
        excelFile.setUploadTime(doneAt);
        excelFile.setFileCategory(FILE_CATEGORY);
        excelFile.setElapsedMs(elapsedMs);
        excelFileMapper.insert(excelFile);
        SplitMonthDevTiming.elapsed("入库 fileId=" + excelFile.getId(), tDb);
        SplitMonthDevTiming.line("TOTAL " + elapsedMs + " ms (" + elapsedText + ")");
        SplitMonthDevTiming.end("OK");

        log.info("拆月成周完成 fileId={} elapsed={} summary={}",
                excelFile.getId(), elapsedText, splitMeta.get("summary"));

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("file_id", excelFile.getId());
        meta.put("file_name", outName);
        meta.put("file_category", FILE_CATEGORY);
        meta.put("integrate_time", doneAt.format(TIME_FMT));
        meta.put("elapsed_ms", elapsedMs);
        meta.put("elapsed_text", elapsedText);
        meta.put("summary", splitMeta.get("summary"));
        meta.put("hint", splitMeta.get("hint"));
        meta.put("plan_first_month", splitMeta.get("plan_first_month"));
        meta.put("plan_col", splitMeta.get("plan_col"));
        meta.put("plan_week_headers", splitMeta.get("plan_week_headers"));
        meta.put("arrive_first_month", splitMeta.get("arrive_first_month"));
        meta.put("arrive_col", splitMeta.get("arrive_col"));
        meta.put("arrive_week_headers", splitMeta.get("arrive_week_headers"));
        meta.put("changed_sheets", splitMeta.get("changed_sheets"));
        meta.put("output_sheets", splitMeta.get("changed_sheets"));
        return meta;
    }

    @Override
    public Map<String, Object> inspectFirstMonth(byte[] input) throws Exception {
        if (input == null || input.length == 0) {
            throw new IllegalArgumentException("文件不能为空");
        }
        IOUtils.setByteArrayMaxOverride(512 * 1024 * 1024);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(input))) {
            return FirstMonthToWeekSplitter.inspect(wb);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> clearHistory() {
        int neu = excelFileMapper.deleteByCategory(FILE_CATEGORY);
        int legacy = excelFileMapper.deleteByCategory(FILE_CATEGORY_LEGACY);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("deleted_split_month", neu);
        meta.put("deleted_legacy", legacy);
        meta.put("deleted_total", neu + legacy);
        log.info("拆月成周历史已清空 new={} legacy={}", neu, legacy);
        return meta;
    }

    private static String buildOutputFileName(String origName) {
        String base = origName == null ? "拆月成周" : origName;
        String ext = ".xlsx";
        String lower = base.toLowerCase();
        if (lower.endsWith(".xlsm")) {
            ext = ".xlsm";
        } else if (lower.endsWith(".xlsx") || lower.endsWith(".xls")) {
            ext = ".xlsx";
        }
        int dot = base.lastIndexOf('.');
        if (dot > 0) {
            base = base.substring(0, dot);
        }
        if (base.isEmpty()) {
            base = "拆月成周";
        }
        return base + "_拆月成周_" + BottleneckExcelUtils.outStamp() + ext;
    }

    private static String resolveContentType(String fileName) {
        if (fileName != null && fileName.toLowerCase().endsWith(".xlsm")) {
            return "application/vnd.ms-excel.sheet.macroEnabled.12";
        }
        return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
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
}
