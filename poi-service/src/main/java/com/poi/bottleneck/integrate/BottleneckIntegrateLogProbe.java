package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 从集成输出工作簿提取「操作日志」与公式统计，供测试/排障写入报告文件。
 */
public final class BottleneckIntegrateLogProbe {

    private BottleneckIntegrateLogProbe() {
    }

    public static String buildReport(byte[] xlsxBytes) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("=== 瓶颈集成日志探测 ").append(LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
                .append(" ===\n");
        sb.append("fileBytes=").append(xlsxBytes == null ? 0 : xlsxBytes.length).append('\n');
        if (xlsxBytes == null || xlsxBytes.length == 0) {
            return sb.toString();
        }
        sb.append("xmlFormulaTags=").append(countFormulaTagsInZip(xlsxBytes)).append('\n');
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(xlsxBytes))) {
            sb.append("sheets=").append(wb.getNumberOfSheets()).append('\n');
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sh = wb.getSheetAt(i);
                String name = sh.getSheetName();
                int fc = BottleneckExcelUtils.countFormulaCells(sh, 0);
                int let = BottleneckExcelUtils.countLetFormulaCells(sh, 0);
                sb.append(" - ").append(name).append(" formula=").append(fc).append(" LET=").append(let);
                if (BottleneckSheetResolver.isOutputSheet(sh) && fc > 0) {
                    String week = BottleneckExcelUtils.cellFormulaText(sh,
                            BottleneckConstants.OUT_ROW_DATA_START - 1,
                            Math.max(0, BottleneckConstants.COL_WEEK_START - 1));
                    if (week.length() > 120) {
                        week = week.substring(0, 120) + "…";
                    }
                    sb.append(" 周列样例=").append(week.isEmpty() ? "(空)" : week);
                }
                sb.append('\n');
            }
            sb.append("\n--- 操作日志 Sheet ---\n");
            sb.append(readOpLogSheet(wb));
        }
        return sb.toString();
    }

    public static Path writeReport(byte[] xlsxBytes, Path path) throws Exception {
        String report = buildReport(xlsxBytes);
        Files.createDirectories(path.getParent() == null ? Paths.get(".") : path.getParent());
        Files.write(path, report.getBytes(StandardCharsets.UTF_8));
        return path;
    }

    private static String readOpLogSheet(Workbook wb) {
        Sheet log = wb.getSheet(BottleneckConstants.OP_LOG_SHEET_NAME);
        if (log == null) {
            return "(无操作日志 Sheet)\n";
        }
        StringBuilder sb = new StringBuilder();
        int last = log.getLastRowNum();
        for (int r = BottleneckConstants.OP_LOG_DATA_START - 1; r <= last; r++) {
            String step = BottleneckExcelUtils.cellString(log, r, BottleneckConstants.OP_LOG_COL_STEP - 1);
            if (step.isEmpty()) {
                continue;
            }
            String detail = BottleneckExcelUtils.cellString(log, r, BottleneckConstants.OP_LOG_COL_DETAIL - 1);
            String status = BottleneckExcelUtils.cellString(log, r, BottleneckConstants.OP_LOG_COL_STATUS - 1);
            sb.append(step).append(" | ").append(status).append(" | ").append(detail).append('\n');
        }
        return sb.toString();
    }

    private static int countFormulaTagsInZip(byte[] xlsx) throws Exception {
        int count = 0;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (e.getName().startsWith("xl/worksheets/sheet") && e.getName().endsWith(".xml")) {
                    String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                    int idx = 0;
                    while ((idx = xml.indexOf("<f", idx)) >= 0) {
                        count++;
                        idx += 2;
                    }
                }
            }
        }
        return count;
    }
}
