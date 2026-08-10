package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 公式版集成：将输出表关键单元格公式落盘到 {@code logs/bottleneck-formula-latest.log}，
 * 便于下次排障直接读文件（不依赖 Excel 打开或控制台）。
 */
public final class BottleneckIntegrateFormulaFileLog {

    private static final Logger LOG = LoggerFactory.getLogger(BottleneckIntegrateFormulaFileLog.class);
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static final String LATEST_FILE = "bottleneck-formula-latest.log";
    public static final String HISTORY_FILE = "bottleneck-formula.log";

    private static final int SPOT_MAT_BLOCKS = 8;
    private static final int MAX_FORMULA_CHARS = 2000;

    private static final String[] BAD_PATTERNS = {
            "INDEX(d,,8)",
            "INDEX(_xlpm.d,,8)",
            "_L1Meta!$V:$V",
            "_L1Meta!$Y:$Y",
            "letPlanLookup",
    };

    private static final ThreadLocal<StringBuilder> SESSION = new ThreadLocal<>();

    private BottleneckIntegrateFormulaFileLog() {
    }

    public static Path logDir() {
        return Paths.get(System.getProperty("user.dir", "."), "logs");
    }

    public static Path latestPath() {
        return logDir().resolve(LATEST_FILE);
    }

    public static Path historyPath() {
        return logDir().resolve(HISTORY_FILE);
    }

    public static boolean isActive() {
        return SESSION.get() != null;
    }

    public static void beginSession(String title) {
        StringBuilder sb = new StringBuilder(32_768);
        SESSION.set(sb);
        sb.append("========== ").append(title == null ? "瓶颈公式集成" : title)
                .append(' ').append(LocalDateTime.now().format(TS))
                .append(" ==========\n");
        sb.append("latest=").append(latestPath().toAbsolutePath()).append('\n');
        sb.append("history=").append(historyPath().toAbsolutePath()).append("\n\n");
    }

    public static void line(String category, String message) {
        StringBuilder sb = SESSION.get();
        if (sb == null || message == null) {
            return;
        }
        String cat = category == null ? "log" : category;
        String msg = message.replace("\r\n", "\n").replace('\r', '\n');
        for (String part : msg.split("\n", -1)) {
            sb.append('[').append(cat).append("] ").append(part).append('\n');
        }
    }

    /** 集成完成后扫描工作簿，记录抽检行公式与违规模式 */
    public static void auditWorkbook(Workbook wb, BottleneckIntegrateContext ctx) {
        if (wb == null || !isActive()) {
            return;
        }
        BottleneckOutputColumnMap cols = ctx != null && ctx.getOutCols() != null
                ? ctx.getOutCols() : BottleneckOutputColumnMap.resolve(ctx);
        int outputSheets = 0;
        int formulaCells = 0;
        int badHits = 0;
        List<String> badLines = new ArrayList<>();

        for (int si = 0; si < wb.getNumberOfSheets(); si++) {
            Sheet sh = wb.getSheetAt(si);
            if (!BottleneckSheetResolver.isOutputSheet(sh)) {
                continue;
            }
            outputSheets++;
            String sheetName = sh.getSheetName();
            line("sheet", "── 输出表「" + sheetName + "」──");

            int hdrRow = BottleneckConstants.OUT_ROW_DATA_START;
            logSpotRow(sh, sheetName, hdrRow, cols, "PCBA组头", true);

            int matRow = hdrRow + BottleneckConstants.GROUP_HDR_ROWS;
            int blocks = 0;
            int lastRow = sh.getLastRowNum() + 1;
            for (int r = matRow; r <= lastRow && blocks < SPOT_MAT_BLOCKS; r += BottleneckConstants.BLOCK_SIZE) {
                if (!hasPnOnRow(sh, r - 1, cols.pn() - 1)) {
                    continue;
                }
                blocks++;
                logSpotRow(sh, sheetName, r, cols, "料号块#" + blocks, false);
            }

            int sheetFormulas = BottleneckExcelUtils.countFormulaCells(sh, 0);
            formulaCells += sheetFormulas;
            for (int r = sh.getFirstRowNum(); r <= sh.getLastRowNum(); r++) {
                Row row = sh.getRow(r);
                if (row == null) {
                    continue;
                }
                short lastCell = row.getLastCellNum();
                for (int c = 0; c < lastCell; c++) {
                    Cell cell = row.getCell(c);
                    if (!BottleneckExcelUtils.isFormulaCell(cell)) {
                        continue;
                    }
                    String f = BottleneckExcelUtils.cellFormulaText(cell);
                    String bad = firstBadPattern(f);
                    if (bad != null) {
                        badHits++;
                        String addr = BottleneckExcelUtils.colLetter(c + 1) + (r + 1);
                        badLines.add(sheetName + "!" + addr + " hit=" + bad);
                    }
                }
            }
        }

        line("summary", "outputSheets=" + outputSheets + " formulaCells=" + formulaCells
                + " badPatternHits=" + badHits);
        for (String bad : badLines) {
            line("BAD", bad);
        }
        if (badHits > 0) {
            line("warn", "发现 " + badHits + " 处疑似旧版/错误公式模式，请对照 [BAD] 行");
        }
    }

    private static void logSpotRow(Sheet sh, String sheetName, int row1, BottleneckOutputColumnMap cols,
                                    String label, boolean groupHeader) {
        int r0 = row1 - 1;
        line("spot", sheetName + " R" + row1 + " " + label);
        logSpotCell(sh, sheetName, row1, cols.shared(), "C公用专用", r0, groupHeader);
        logSpotCell(sh, sheetName, row1, cols.supp(), "L供应商", r0, groupHeader);
        logSpotCell(sh, sheetName, row1, cols.item(), "Q项目机种", r0, groupHeader);
        logSpotCell(sh, sheetName, row1, cols.qty(), "R用量", r0, groupHeader);
        logSpotCell(sh, sheetName, row1, cols.overIssue(), "N超领", r0, groupHeader);
        logSpotCell(sh, sheetName, row1, cols.rdStk(), "ORD库存1000", r0, groupHeader);
        logSpotCell(sh, sheetName, row1, cols.rdStkM5000(), "E库存5000", r0, groupHeader);
    }

    private static void logSpotCell(Sheet sh, String sheetName, int row1, int col1, String colLabel,
                                     int r0, boolean groupHeader) {
        if (col1 < 1) {
            return;
        }
        int c0 = col1 - 1;
        String addr = BottleneckExcelUtils.colLetter(col1) + row1;
        Cell cell = sh.getRow(r0) == null ? null : sh.getRow(r0).getCell(c0);
        if (BottleneckExcelUtils.isFormulaCell(cell)) {
            String f = abbreviate(BottleneckExcelUtils.cellFormulaText(cell));
            String bad = firstBadPattern(f);
            line("formula", addr + " " + colLabel + (bad != null ? " [BAD:" + bad + "]" : "")
                    + " =" + f);
            return;
        }
        String v = BottleneckExcelUtils.cellString(sh, r0, c0);
        if (groupHeader && (colLabel.startsWith("C") || colLabel.startsWith("L")
                || colLabel.startsWith("R") || colLabel.startsWith("N"))) {
            line("value", addr + " " + colLabel + " =(空) ok");
        } else if (!v.isEmpty()) {
            line("value", addr + " " + colLabel + " =" + abbreviate(v));
        } else {
            line("value", addr + " " + colLabel + " =(空)");
        }
    }

    private static boolean hasPnOnRow(Sheet sh, int r0, int pnCol0) {
        return !BottleneckExcelUtils.cellString(sh, r0, pnCol0).trim().isEmpty();
    }

    private static String firstBadPattern(String formula) {
        if (formula == null || formula.isEmpty()) {
            return null;
        }
        String up = formula.toUpperCase(Locale.ROOT);
        for (String p : BAD_PATTERNS) {
            if (up.contains(p.toUpperCase(Locale.ROOT))) {
                return p;
            }
        }
        if (formula.contains("公用") && formula.contains("COUNTIFS") && !formula.contains("proj")) {
            return "C列未用proj动态取BOM项目";
        }
        return null;
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        String one = s.replace('\n', ' ').replace('\r', ' ').trim();
        if (one.length() <= MAX_FORMULA_CHARS) {
            return one;
        }
        return one.substring(0, MAX_FORMULA_CHARS) + "…(truncated)";
    }

    public static void endSession(String status, String summary) {
        StringBuilder sb = SESSION.get();
        if (sb == null) {
            return;
        }
        sb.append("\n========== 结束 status=").append(status == null ? "OK" : status);
        if (summary != null && !summary.isEmpty()) {
            sb.append(" summary=").append(summary);
        }
        sb.append(" ==========\n");
        flush(sb.toString());
        SESSION.remove();
    }

    private static void flush(String content) {
        try {
            Files.createDirectories(logDir());
            Files.writeString(latestPath(), content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            Files.writeString(historyPath(), content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOG.warn("写入公式集成日志失败: {}", e.toString());
        }
    }
}
