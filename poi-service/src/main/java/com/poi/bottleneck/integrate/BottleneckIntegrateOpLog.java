package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * 集成过程操作日志，对齐 VBA {@code modOperationLog.bas}，写入「操作日志」Sheet。
 */
public class BottleneckIntegrateOpLog {

    private static final Logger log = LoggerFactory.getLogger(BottleneckIntegrateOpLog.class);
    private static final int LOG_DETAIL_MAX = 2000;
    /** 服务进程启动时间（用于输出累计运行时长） */
    private static final long APP_START_NS = System.nanoTime();

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Workbook workbook;
    /** 诊断日志仅写文件/控制台，不再生成工作簿内「操作日志」Sheet */
    private final boolean writeToWorkbook;
    private Sheet logSheet;
    private boolean active;
    private boolean ended;
    private String opName = "";
    private int seq;
    private long sessionStartMs;
    private long stepStartMs;

    public BottleneckIntegrateOpLog(Workbook workbook) {
        this(workbook, false);
    }

    public BottleneckIntegrateOpLog(Workbook workbook, boolean writeToWorkbook) {
        this.workbook = workbook;
        this.writeToWorkbook = writeToWorkbook;
    }

    public void beginOp(String opName) {
        ensureLogSheet();
        this.opName = opName == null ? "" : opName.trim();
        this.active = true;
        this.ended = false;
        this.seq = 0;
        this.sessionStartMs = System.nanoTime();
        this.stepStartMs = sessionStartMs;
        appendRow(0, opName, "开始", opName, 0, "进行中");
    }

    public void step(String stepName, String detail) {
        step(stepName, detail, "OK");
    }

    public void step(String stepName, String detail, String status) {
        if (!active) {
            beginOp(stepName);
        }
        long now = System.nanoTime();
        double elapsed = roundSec((now - stepStartMs) / 1_000_000_000.0);
        seq++;
        appendRow(seq, opName, stepName, detail, elapsed, status == null ? "OK" : status);
        BottleneckIntegrateFileLog.step(stepName, detail, status);
        BottleneckIntegrateProgressTracker.onStep(stepName, detail);
        // 过程明细只写文件日志 + debug；控制台默认不刷屏（需排查时开 com.poi.bottleneck=debug）
        if (log.isDebugEnabled()) {
            String st = status == null ? "OK" : status;
            log.debug("[瓶颈集成] op={} step={} status={} elapsed={}s uptime={} detail={}",
                    opName, stepName, st,
                    String.format(Locale.ROOT, "%.3f", elapsed),
                    formatUptime(),
                    truncateForLog(detail));
        }
        stepStartMs = now;
    }

    public void warn(String stepName, String detail) {
        step(stepName, detail, "警告");
    }

    public void fail(String stepName, String detail) {
        step(stepName, detail, "失败");
        endOp("失败", detail);
    }

    public void endOp(String status, String detail) {
        if (!active || ended) {
            return;
        }
        double total = roundSec((System.nanoTime() - sessionStartMs) / 1_000_000_000.0);
        String msg = (detail == null || detail.isEmpty())
                ? String.format(Locale.ROOT, "总耗时 %.3f秒", total)
                : detail;
        seq++;
        appendRow(seq, opName, "完成", msg, total, status == null ? "OK" : status);
        BottleneckIntegrateFileLog.line("完成", (status == null ? "OK" : status) + " | " + msg);
        boolean ok = status == null || "OK".equalsIgnoreCase(status) || "SUM".equalsIgnoreCase(status);
        // 成功结束由 Controller 在落库后调用 Tracker.end，便于前端在 DB 写入阶段仍显示「落盘」
        if (!ok) {
            BottleneckIntegrateProgressTracker.end(false, msg);
        }
        if (log.isDebugEnabled()) {
            log.debug("[瓶颈集成] op={} step=完成 status={} total={}s uptime={} detail={}",
                    opName, status == null ? "OK" : status,
                    String.format(Locale.ROOT, "%.3f", total),
                    formatUptime(),
                    truncateForLog(msg));
        }
        active = false;
        ended = true;
    }

    private static String truncateForLog(String detail) {
        if (detail == null) {
            return "";
        }
        String t = detail.replace('\r', ' ').replace('\n', ' ');
        if (t.length() <= LOG_DETAIL_MAX) {
            return t;
        }
        return t.substring(0, LOG_DETAIL_MAX) + "…";
    }

    public boolean isActive() {
        return active;
    }

    public boolean isEnded() {
        return ended;
    }

    private void ensureLogSheet() {
        if (!writeToWorkbook) {
            return;
        }
        if (logSheet != null) {
            return;
        }
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet ws = workbook.getSheetAt(i);
            String marker = BottleneckExcelUtils.cellString(ws, 0, BottleneckConstants.OP_LOG_MARKER_COL - 1);
            if (BottleneckConstants.OP_LOG_SHEET_MARKER.equals(marker)) {
                logSheet = ws;
                break;
            }
        }
        if (logSheet == null) {
            logSheet = workbook.getSheet(BottleneckConstants.OP_LOG_SHEET_NAME);
        }
        if (logSheet == null) {
            logSheet = workbook.createSheet(BottleneckConstants.OP_LOG_SHEET_NAME);
            BottleneckExcelUtils.setCellString(logSheet, 0, BottleneckConstants.OP_LOG_MARKER_COL - 1,
                    BottleneckConstants.OP_LOG_SHEET_MARKER);
            initHeaders(logSheet);
        } else if (BottleneckExcelUtils.cellString(logSheet,
                BottleneckConstants.OP_LOG_HDR_ROW - 1, BottleneckConstants.OP_LOG_COL_SEQ - 1).isEmpty()) {
            initHeaders(logSheet);
        }
        if (BottleneckExcelUtils.cellString(logSheet, 0, BottleneckConstants.OP_LOG_MARKER_COL - 1).isEmpty()) {
            BottleneckExcelUtils.setCellString(logSheet, 0, BottleneckConstants.OP_LOG_MARKER_COL - 1,
                    BottleneckConstants.OP_LOG_SHEET_MARKER);
        }
    }

    private static void initHeaders(Sheet ws) {
        int hr = BottleneckConstants.OP_LOG_HDR_ROW - 1;
        BottleneckExcelUtils.setCellString(ws, hr, BottleneckConstants.OP_LOG_COL_SEQ - 1, "序号");
        BottleneckExcelUtils.setCellString(ws, hr, BottleneckConstants.OP_LOG_COL_TIME - 1, "时间");
        BottleneckExcelUtils.setCellString(ws, hr, BottleneckConstants.OP_LOG_COL_OP - 1, "操作");
        BottleneckExcelUtils.setCellString(ws, hr, BottleneckConstants.OP_LOG_COL_STEP - 1, "步骤");
        BottleneckExcelUtils.setCellString(ws, hr, BottleneckConstants.OP_LOG_COL_DETAIL - 1, "详情");
        BottleneckExcelUtils.setCellString(ws, hr, BottleneckConstants.OP_LOG_COL_ELAPSED - 1, "耗时秒");
        BottleneckExcelUtils.setCellString(ws, hr, BottleneckConstants.OP_LOG_COL_STATUS - 1, "状态");
    }

    private int nextLogRow() {
        int last = BottleneckConstants.OP_LOG_DATA_START - 1;
        for (int r = BottleneckConstants.OP_LOG_DATA_START - 1; r <= logSheet.getLastRowNum(); r++) {
            Row row = logSheet.getRow(r);
            if (row != null && !BottleneckExcelUtils.cellString(logSheet, r, BottleneckConstants.OP_LOG_COL_SEQ - 1).isEmpty()) {
                last = r;
            }
        }
        if (last < BottleneckConstants.OP_LOG_DATA_START - 1) {
            return BottleneckConstants.OP_LOG_DATA_START - 1;
        }
        int next = last + 1;
        if (next - (BottleneckConstants.OP_LOG_DATA_START - 1) >= BottleneckConstants.OP_LOG_MAX_ROWS) {
            logSheet.shiftRows(BottleneckConstants.OP_LOG_DATA_START - 1, last, -1);
            next = last;
        }
        return next;
    }

    private void appendRow(int rowSeq, String op, String step, String detail, double elapsedSec, String status) {
        if (writeToWorkbook) {
            ensureLogSheet();
            int r = nextLogRow();
            BottleneckExcelUtils.setCellString(logSheet, r, BottleneckConstants.OP_LOG_COL_SEQ - 1,
                    rowSeq > 0 ? String.valueOf(rowSeq) : "-");
            BottleneckExcelUtils.setCellString(logSheet, r, BottleneckConstants.OP_LOG_COL_TIME - 1,
                    LocalDateTime.now().format(TIME_FMT));
            BottleneckExcelUtils.setCellString(logSheet, r, BottleneckConstants.OP_LOG_COL_OP - 1, op);
            BottleneckExcelUtils.setCellString(logSheet, r, BottleneckConstants.OP_LOG_COL_STEP - 1, step);
            BottleneckExcelUtils.setCellString(logSheet, r, BottleneckConstants.OP_LOG_COL_DETAIL - 1, detail);
            if (elapsedSec > 0 || rowSeq > 0) {
                BottleneckExcelUtils.setCellString(logSheet, r, BottleneckConstants.OP_LOG_COL_ELAPSED - 1,
                        String.format(Locale.ROOT, "%.3f", elapsedSec));
            }
            BottleneckExcelUtils.setCellString(logSheet, r, BottleneckConstants.OP_LOG_COL_STATUS - 1, status);
        }
    }

    private static double roundSec(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }

    private static String formatUptime() {
        long sec = Math.max(0L, (System.nanoTime() - APP_START_NS) / 1_000_000_000L);
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        long s = sec % 60;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", h, m, s);
    }
}
